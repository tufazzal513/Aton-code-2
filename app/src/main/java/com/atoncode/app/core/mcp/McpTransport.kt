package com.atoncode.app.core.mcp

import com.atoncode.app.core.network.RemoteEndpointValidator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSource
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

interface McpTransport {
    val transportType: McpTransportType
    suspend fun connect(): Result<Unit>
    suspend fun sendRequest(method: String, params: JsonObject? = null): Result<JsonElement>
    suspend fun sendNotification(method: String, params: JsonObject? = null): Result<Unit>
    fun isConnected(): Boolean
    fun close()
}

internal object McpHeaderParser {
    fun parseHeaders(rawAuthHeader: String): List<Pair<String, String>> {
        val lines = rawAuthHeader.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()

        if (lines.size == 1 && !lines[0].contains(':')) {
            val trimmed = lines[0]
            val value = if (trimmed.startsWith("Bearer ", ignoreCase = true) || trimmed.startsWith("Basic ", ignoreCase = true)) {
                trimmed
            } else {
                "Bearer $trimmed"
            }
            return listOf("Authorization" to value)
        }

        val headers = mutableListOf<Pair<String, String>>()
        for (line in lines) {
            val colon = line.indexOf(':')
            if (colon > 0) {
                val k = line.substring(0, colon).trim().replace("\r", "").replace("\n", "")
                val v = line.substring(colon + 1).trim().replace("\r", "").replace("\n", "")
                if (k.isNotEmpty() && v.isNotEmpty() && !k.any { it.isWhitespace() }) {
                    headers.add(k to v)
                }
            }
        }
        return headers
    }

    fun parseAuthHeader(rawAuthHeader: String): Pair<String, String>? =
        parseHeaders(rawAuthHeader).firstOrNull()
}

internal object McpJsonRpcHelper {
    val json = Json { ignoreUnknownKeys = true }
    val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    const val MAX_BODY_BYTES = 512 * 1024L

    fun buildRequestJson(id: Long, method: String, params: JsonObject?): String {
        return buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", method)
            if (params != null) {
                put("params", params)
            }
        }.toString()
    }

    fun buildNotificationJson(method: String, params: JsonObject?): String {
        return buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", method)
            if (params != null) {
                put("params", params)
            }
        }.toString()
    }

    fun parseRpcEnvelope(rawJson: String): Pair<Long?, Result<JsonElement>> {
        val obj = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrElse { err ->
            return null to Result.failure(IOException("Malformed JSON-RPC payload: ${err.message}"))
        }
        val id = (obj["id"] as? JsonPrimitive)?.longOrNull
        val errorObj = obj["error"] as? JsonObject
        if (errorObj != null) {
            val code = (errorObj["code"] as? JsonPrimitive)?.intOrNull ?: -32000
            val msg = (errorObj["message"] as? JsonPrimitive)?.contentOrNull ?: "MCP JSON-RPC error"
            return id to Result.failure(IOException("MCP error $code: $msg"))
        }
        val resultElem = obj["result"] ?: JsonObject(emptyMap())
        return id to Result.success(resultElem)
    }
}

/**
 * MCP Streamable HTTP transport (`POST` JSON-RPC with `Mcp-Session-Id` and JSON or SSE responses).
 */
class StreamableHttpMcpTransport(
    private val endpointUrl: String,
    private val rawAuthHeader: String = "",
    private val allowLocalNetwork: Boolean = false,
    private val okHttpClient: OkHttpClient = defaultMcpHttpClient()
) : McpTransport {
    override val transportType: McpTransportType = McpTransportType.STREAMABLE_HTTP

    private val requestId = AtomicLong(1L)
    private val connected = AtomicBoolean(false)
    @Volatile
    private var sessionId: String? = null

    companion object {
        fun defaultMcpHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(50, TimeUnit.SECONDS)
            .build()
    }

    override suspend fun connect(): Result<Unit> = withContext(Dispatchers.IO) {
        val check = RemoteEndpointValidator.validateHttpEndpoint(
            rawUrl = endpointUrl,
            allowLocalNetwork = allowLocalNetwork,
            requireHttpsForPublic = true,
            resolveDns = !allowLocalNetwork
        )
        if (!check.isValid) {
            return@withContext Result.failure(SecurityException(check.errorMessage ?: "Invalid MCP endpoint."))
        }
        connected.set(true)
        Result.success(Unit)
    }

    override suspend fun sendRequest(method: String, params: JsonObject?): Result<JsonElement> = withContext(Dispatchers.IO) {
        val id = requestId.getAndIncrement()
        val payload = McpJsonRpcHelper.buildRequestJson(id, method, params)
        val reqBuilder = Request.Builder()
            .url(endpointUrl)
            .post(payload.toRequestBody(McpJsonRpcHelper.JSON_MEDIA))
            .header("Accept", "application/json, text/event-stream")
            .header("Content-Type", "application/json")
        McpHeaderParser.parseHeaders(rawAuthHeader).forEach { (k, v) -> reqBuilder.header(k, v) }
        sessionId?.let { reqBuilder.header("Mcp-Session-Id", it) }

        try {
            okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                response.header("Mcp-Session-Id")?.takeIf { it.isNotBlank() }?.let { sessionId = it }
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IOException("MCP HTTP ${response.code} for '$method': ${readBounded(response.body?.source(), 1024)}")
                    )
                }
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                val rawBody = readBounded(response.body?.source(), McpJsonRpcHelper.MAX_BODY_BYTES)
                if (contentType.contains("text/event-stream")) {
                    extractResponseFromSse(rawBody, id)
                } else {
                    McpJsonRpcHelper.parseRpcEnvelope(rawBody).second
                }
            }
        } catch (t: Throwable) {
            Result.failure(IOException("MCP transport error on '$method': ${t.message ?: t::class.simpleName}"))
        }
    }

    override suspend fun sendNotification(method: String, params: JsonObject?): Result<Unit> = withContext(Dispatchers.IO) {
        val payload = McpJsonRpcHelper.buildNotificationJson(method, params)
        val reqBuilder = Request.Builder()
            .url(endpointUrl)
            .post(payload.toRequestBody(McpJsonRpcHelper.JSON_MEDIA))
            .header("Accept", "application/json, text/event-stream")
            .header("Content-Type", "application/json")
        McpHeaderParser.parseHeaders(rawAuthHeader).forEach { (k, v) -> reqBuilder.header(k, v) }
        sessionId?.let { reqBuilder.header("Mcp-Session-Id", it) }

        runCatching {
            okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                response.header("Mcp-Session-Id")?.takeIf { it.isNotBlank() }?.let { sessionId = it }
                if (!response.isSuccessful && response.code != 202 && response.code != 204) {
                    throw IOException("MCP notification HTTP ${response.code}")
                }
            }
        }
    }

    override fun isConnected(): Boolean = connected.get()

    override fun close() {
        connected.set(false)
        sessionId = null
    }

    private fun extractResponseFromSse(sseText: String, targetId: Long): Result<JsonElement> {
        val frames = mutableListOf<String>()
        val dataBuf = mutableListOf<String>()
        sseText.lines().forEach { line ->
            if (line.isBlank()) {
                if (dataBuf.isNotEmpty()) {
                    frames.add(dataBuf.joinToString("\n"))
                    dataBuf.clear()
                }
            } else if (line.startsWith("data:")) {
                dataBuf.add(line.removePrefix("data:").trimStart())
            }
        }
        if (dataBuf.isNotEmpty()) frames.add(dataBuf.joinToString("\n"))

        var fallback: Result<JsonElement>? = null
        for (frame in frames) {
            val (msgId, parsed) = McpJsonRpcHelper.parseRpcEnvelope(frame)
            if (msgId == targetId) return parsed
            if (fallback == null) fallback = parsed
        }
        return fallback ?: Result.failure(IOException("SSE stream ended without a JSON-RPC response."))
    }

    private fun readBounded(source: BufferedSource?, maxBytes: Long): String {
        if (source == null) return ""
        source.request(maxBytes)
        val len = minOf(source.buffer.size, maxBytes)
        return source.buffer.clone().readString(len, Charsets.UTF_8)
    }
}

/**
 * Legacy MCP HTTP + SSE transport (`GET` SSE stream for `endpoint` & responses + `POST` requests).
 */
class HttpSseMcpTransport(
    private val sseEndpointUrl: String,
    private val rawAuthHeader: String = "",
    private val allowLocalNetwork: Boolean = false,
    private val okHttpClient: OkHttpClient = StreamableHttpMcpTransport.defaultMcpHttpClient()
) : McpTransport {
    override val transportType: McpTransportType = McpTransportType.HTTP_SSE

    private val requestId = AtomicLong(1L)
    private val connected = AtomicBoolean(false)
    private val pending = ConcurrentHashMap<Long, CompletableDeferred<Result<JsonElement>>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var sseCall: Call? = null
    @Volatile
    private var readerJob: Job? = null
    @Volatile
    private var postEndpointUrl: String? = null

    override suspend fun connect(): Result<Unit> = withContext(Dispatchers.IO) {
        val check = RemoteEndpointValidator.validateHttpEndpoint(
            rawUrl = sseEndpointUrl,
            allowLocalNetwork = allowLocalNetwork,
            requireHttpsForPublic = true,
            resolveDns = !allowLocalNetwork
        )
        if (!check.isValid) {
            return@withContext Result.failure(SecurityException(check.errorMessage ?: "Invalid MCP SSE endpoint."))
        }

        val endpointReady = CompletableDeferred<Result<String>>()
        val reqBuilder = Request.Builder()
            .url(check.normalizedUrl)
            .get()
            .header("Accept", "text/event-stream")
            .header("Cache-Control", "no-cache")
        McpHeaderParser.parseHeaders(rawAuthHeader).forEach { (k, v) -> reqBuilder.header(k, v) }

        val call = okHttpClient.newBuilder()
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .build()
            .newCall(reqBuilder.build())
        sseCall = call

        readerJob = scope.launch {
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val err = IOException("MCP SSE HTTP ${response.code}")
                        if (!endpointReady.isCompleted) endpointReady.complete(Result.failure(err))
                        failAllPending(err)
                        return@launch
                    }
                    val source = response.body?.source()
                    if (source == null) {
                        val err = IOException("Empty MCP SSE stream.")
                        if (!endpointReady.isCompleted) endpointReady.complete(Result.failure(err))
                        failAllPending(err)
                        return@launch
                    }
                    connected.set(true)
                    readSseLoop(source, check.normalizedUrl, endpointReady)
                }
            } catch (t: Throwable) {
                if (!endpointReady.isCompleted) {
                    endpointReady.complete(Result.failure(IOException("MCP SSE connection failed: ${t.message}")))
                }
                failAllPending(IOException("MCP SSE closed: ${t.message}"))
            } finally {
                connected.set(false)
            }
        }

        try {
            val resolvedPost = withTimeout(10_000L) { endpointReady.await() }
            resolvedPost.fold(
                onSuccess = { url ->
                    postEndpointUrl = url
                    Result.success(Unit)
                },
                onFailure = { err ->
                    close()
                    Result.failure(err)
                }
            )
        } catch (t: Throwable) {
            close()
            Result.failure(IOException("Timed out waiting for MCP SSE 'endpoint' event: ${t.message}"))
        }
    }

    private fun readSseLoop(
        source: BufferedSource,
        baseUrl: String,
        endpointReady: CompletableDeferred<Result<String>>
    ) {
        var currentEvent: String? = null
        val dataLines = mutableListOf<String>()

        while (!source.exhausted() && scope.isActive) {
            val line = source.readUtf8Line() ?: break
            if (line.isEmpty()) {
                if (dataLines.isNotEmpty()) {
                    val data = dataLines.joinToString("\n")
                    handleSseFrame(currentEvent, data, baseUrl, endpointReady)
                    dataLines.clear()
                }
                currentEvent = null
                continue
            }
            if (line.startsWith(":")) continue
            when {
                line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                line.startsWith("data:") -> dataLines.add(line.removePrefix("data:").trimStart())
            }
        }
        if (!endpointReady.isCompleted) {
            endpointReady.complete(Result.failure(IOException("MCP SSE stream closed before endpoint handshake.")))
        }
    }

    private fun handleSseFrame(
        event: String?,
        data: String,
        baseUrl: String,
        endpointReady: CompletableDeferred<Result<String>>
    ) {
        if (event.equals("endpoint", ignoreCase = true) || (!endpointReady.isCompleted && !data.trimStart().startsWith("{"))) {
            val resolved = runCatching { resolveSameOriginPostUrl(baseUrl, data.trim()) }
            if (!endpointReady.isCompleted) endpointReady.complete(resolved)
            return
        }
        val (msgId, rpcResult) = McpJsonRpcHelper.parseRpcEnvelope(data)
        if (msgId != null) {
            pending.remove(msgId)?.complete(rpcResult)
        }
    }

    private fun resolveSameOriginPostUrl(baseUrl: String, advertised: String): String {
        val baseUri = URI(baseUrl)
        val resolved = baseUri.resolve(advertised)
        if (!resolved.scheme.equals(baseUri.scheme, ignoreCase = true) ||
            !resolved.host.equals(baseUri.host, ignoreCase = true) ||
            resolved.port != baseUri.port
        ) {
            throw SecurityException("MCP SSE endpoint event tried to redirect POSTs to a different origin.")
        }
        return resolved.toString()
    }

    override suspend fun sendRequest(method: String, params: JsonObject?): Result<JsonElement> = withContext(Dispatchers.IO) {
        val target = postEndpointUrl ?: return@withContext Result.failure(IllegalStateException("MCP SSE transport is not connected."))
        val id = requestId.getAndIncrement()
        val deferred = CompletableDeferred<Result<JsonElement>>()
        pending[id] = deferred

        val payload = McpJsonRpcHelper.buildRequestJson(id, method, params)
        val reqBuilder = Request.Builder()
            .url(target)
            .post(payload.toRequestBody(McpJsonRpcHelper.JSON_MEDIA))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
        McpHeaderParser.parseHeaders(rawAuthHeader).forEach { (k, v) -> reqBuilder.header(k, v) }

        try {
            okHttpClient.newCall(reqBuilder.build()).execute().use { res ->
                if (!res.isSuccessful && res.code != 202 && res.code != 204) {
                    pending.remove(id)
                    return@withContext Result.failure(IOException("MCP SSE POST HTTP ${res.code} on '$method'"))
                }
                val body = res.body?.string().orEmpty().trim()
                if (body.startsWith("{")) {
                    pending.remove(id)
                    return@withContext McpJsonRpcHelper.parseRpcEnvelope(body).second
                }
            }
            withTimeout(25_000L) { deferred.await() }
        } catch (t: Throwable) {
            pending.remove(id)
            Result.failure(IOException("MCP SSE request '$method' failed: ${t.message}"))
        }
    }

    override suspend fun sendNotification(method: String, params: JsonObject?): Result<Unit> = withContext(Dispatchers.IO) {
        val target = postEndpointUrl ?: return@withContext Result.failure(IllegalStateException("MCP SSE transport not connected."))
        val payload = McpJsonRpcHelper.buildNotificationJson(method, params)
        val reqBuilder = Request.Builder()
            .url(target)
            .post(payload.toRequestBody(McpJsonRpcHelper.JSON_MEDIA))
            .header("Content-Type", "application/json")
        McpHeaderParser.parseHeaders(rawAuthHeader).forEach { (k, v) -> reqBuilder.header(k, v) }

        runCatching {
            okHttpClient.newCall(reqBuilder.build()).execute().use { res ->
                if (!res.isSuccessful && res.code != 202 && res.code != 204) {
                    throw IOException("MCP SSE notification HTTP ${res.code}")
                }
            }
        }
    }

    override fun isConnected(): Boolean = connected.get()

    override fun close() {
        connected.set(false)
        sseCall?.cancel()
        readerJob?.cancel()
        scope.cancel()
        failAllPending(IOException("MCP SSE transport closed."))
    }

    private fun failAllPending(err: Throwable) {
        pending.keys.toList().forEach { key ->
            pending.remove(key)?.complete(Result.failure(err))
        }
    }
}

/**
 * Explicitly gated local stdio MCP transport (disabled by default; requires explicit opt-in
 * and safe executable validation). Uses line-delimited JSON-RPC over stdin/stdout.
 */
class StdioMcpTransport(
    private val commandLine: String,
    private val allowLocalStdio: Boolean = false
) : McpTransport {
    override val transportType: McpTransportType = McpTransportType.STDIO

    private val requestId = AtomicLong(1L)
    @Volatile
    private var process: Process? = null
    @Volatile
    private var writer: BufferedWriter? = null
    @Volatile
    private var reader: BufferedReader? = null

    override suspend fun connect(): Result<Unit> = withContext(Dispatchers.IO) {
        if (!allowLocalStdio) {
            return@withContext Result.failure(
                UnsupportedOperationException(
                    "Local stdio MCP servers are gated for security and unsupported for arbitrary external binaries in Android sandbox; use Streamable HTTP or HTTP+SSE, or enable explicit local stdio."
                )
            )
        }
        val tokens = commandLine.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Stdio MCP command cannot be empty."))
        }
        runCatching {
            val proc = ProcessBuilder(tokens).start()
            process = proc
            writer = BufferedWriter(OutputStreamWriter(proc.outputStream, Charsets.UTF_8))
            reader = BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8))
            Unit
        }
    }

    override suspend fun sendRequest(method: String, params: JsonObject?): Result<JsonElement> = withContext(Dispatchers.IO) {
        val w = writer ?: return@withContext Result.failure(IllegalStateException("Stdio MCP process is not running."))
        val r = reader ?: return@withContext Result.failure(IllegalStateException("Stdio MCP reader unavailable."))
        val id = requestId.getAndIncrement()
        val payload = McpJsonRpcHelper.buildRequestJson(id, method, params)
        runCatching {
            synchronized(this@StdioMcpTransport) {
                w.write(payload)
                w.newLine()
                w.flush()
                while (true) {
                    val line = r.readLine() ?: throw IOException("Stdio MCP process closed stdout unexpectedly.")
                    if (line.isBlank()) continue
                    val (msgId, res) = McpJsonRpcHelper.parseRpcEnvelope(line)
                    if (msgId == id || msgId == null) {
                        return@synchronized res.getOrThrow()
                    }
                }
            }
            JsonObject(emptyMap())
        }
    }

    override suspend fun sendNotification(method: String, params: JsonObject?): Result<Unit> = withContext(Dispatchers.IO) {
        val w = writer ?: return@withContext Result.failure(IllegalStateException("Stdio MCP process is not running."))
        val payload = McpJsonRpcHelper.buildNotificationJson(method, params)
        runCatching {
            synchronized(this@StdioMcpTransport) {
                w.write(payload)
                w.newLine()
                w.flush()
            }
        }
    }

    override fun isConnected(): Boolean = process?.isAlive == true

    override fun close() {
        runCatching { writer?.close() }
        runCatching { reader?.close() }
        runCatching { process?.destroy() }
        process = null
        writer = null
        reader = null
    }
}
