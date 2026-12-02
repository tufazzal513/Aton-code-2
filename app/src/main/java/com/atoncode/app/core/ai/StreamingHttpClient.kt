package com.atoncode.app.core.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSource
import java.io.IOException
import java.util.concurrent.TimeUnit

data class HttpTextResponse(
    val code: Int,
    val body: String,
    val retryAfterHeader: String?,
    val isSuccessful: Boolean
)

data class SseFrame(
    val event: String?,
    val data: String
)

sealed interface StreamLineEvent {
    data class Sse(val frame: SseFrame) : StreamLineEvent
    data class Ndjson(val line: String) : StreamLineEvent
    data class Failure(val error: ProviderError) : StreamLineEvent
    data object Completed : StreamLineEvent
}

/**
 * Reusable coroutine-based OkHttp client supporting bounded JSON requests,
 * Server-Sent Events (SSE), and NDJSON streaming with clean cancellation.
 * Never logs Authorization or API key headers.
 */
class StreamingHttpClient(
    val okHttpClient: OkHttpClient = defaultClient()
) {
    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private const val MAX_ERROR_BODY_BYTES = 16 * 1024

        // Long generations (slow / self-hosted / CPU-only servers) can take many minutes.
        // The default client keeps short timeouts for quick calls (model discovery, tests),
        // while streaming and chat completions use the relaxed limits below.
        // A call timeout of 0 means "no overall cap"; the per-read timeout still detects a dead socket.
        private const val STREAM_READ_TIMEOUT_SECONDS = 600L
        private const val COMPLETION_CALL_TIMEOUT_SECONDS = 900L

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(120, TimeUnit.SECONDS)
            .build()
    }

    /** Streaming calls: no overall call timeout (it used to cut every answer at 120 s). */
    private val streamClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .readTimeout(STREAM_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    /** Non-streaming chat completions can also be slow; give them a generous cap. */
    private val completionClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .callTimeout(COMPLETION_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(COMPLETION_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap()
    ): Result<HttpTextResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val builder = Request.Builder().url(url).get()
            headers.forEach { (k, v) -> builder.header(k, v) }
            executeBounded(builder.build())
        }
    }

    suspend fun postJson(
        url: String,
        jsonBody: String,
        headers: Map<String, String> = emptyMap()
    ): Result<HttpTextResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val builder = Request.Builder()
                .url(url)
                .post(jsonBody.toRequestBody(JSON_MEDIA))
            headers.forEach { (k, v) -> builder.header(k, v) }
            executeBounded(builder.build(), completionClient)
        }
    }

    private suspend fun executeBounded(request: Request, client: OkHttpClient = okHttpClient): HttpTextResponse =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use { res ->
                            val retryAfter = res.header("Retry-After")
                            val bodyStr = res.body?.string().orEmpty()
                            if (continuation.isActive) {
                                continuation.resume(
                                    HttpTextResponse(
                                        code = res.code,
                                        body = bodyStr,
                                        retryAfterHeader = retryAfter,
                                        isSuccessful = res.isSuccessful
                                    )
                                )
                            }
                        }
                    } catch (t: Throwable) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(t)
                        }
                    }
                }
            })
        }

    fun streamSse(
        url: String,
        jsonBody: String,
        headers: Map<String, String> = emptyMap()
    ): Flow<StreamLineEvent> = streamLines(url, jsonBody, headers, isNdjson = false)

    fun streamNdjson(
        url: String,
        jsonBody: String,
        headers: Map<String, String> = emptyMap()
    ): Flow<StreamLineEvent> = streamLines(url, jsonBody, headers, isNdjson = true)

    private fun streamLines(
        url: String,
        jsonBody: String,
        headers: Map<String, String>,
        isNdjson: Boolean
    ): Flow<StreamLineEvent> = callbackFlow {
        val builder = Request.Builder()
            .url(url)
            .post(jsonBody.toRequestBody(JSON_MEDIA))
            .header("Accept", if (isNdjson) "application/x-ndjson, application/json" else "text/event-stream")
            .header("Cache-Control", "no-cache")
        headers.forEach { (k, v) -> builder.header(k, v) }

        val call = streamClient.newCall(builder.build())
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                // Always report the failure. When the collector itself was cancelled (user pressed Stop)
                // the channel is already closed and trySend is a harmless no-op. Previously failures were
                // dropped whenever call.isCanceled() was true, which also happens for OkHttp's own
                // timeouts, so the UI only saw a silent "Connection closed unexpectedly".
                trySend(StreamLineEvent.Failure(ProviderErrorClassifier.classifyThrowable(e)))
                close()
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    if (!res.isSuccessful) {
                        val errBody = readSmallError(res)
                        val err = ProviderErrorClassifier.classifyHttpError(
                            httpCode = res.code,
                            bodyText = errBody,
                            retryAfterHeader = res.header("Retry-After")
                        )
                        trySend(StreamLineEvent.Failure(err))
                        close()
                        return
                    }

                    val source = res.body?.source()
                    if (source == null) {
                        trySend(StreamLineEvent.Failure(ProviderError(ProviderErrorType.ENDPOINT_ERROR, "Empty streaming response body.")))
                        close()
                        return
                    }

                    try {
                        if (isNdjson) {
                            readNdjson(source) { line ->
                                trySend(StreamLineEvent.Ndjson(line))
                            }
                        } else {
                            readSseFrames(source) { frame ->
                                trySend(StreamLineEvent.Sse(frame))
                            }
                        }
                        trySend(StreamLineEvent.Completed)
                    } catch (e: Exception) {
                        // See onFailure: never swallow mid-stream failures (timeouts, resets, cancels by OkHttp).
                        trySend(StreamLineEvent.Failure(ProviderErrorClassifier.classifyThrowable(e)))
                    } finally {
                        close()
                    }
                }
            }
        })

        awaitClose { call.cancel() }
    }.flowOn(Dispatchers.IO)

    private fun readSmallError(res: Response): String {
        return runCatching {
            val source = res.body?.source() ?: return ""
            source.request(MAX_ERROR_BODY_BYTES.toLong())
            val buffer = source.buffer
            val len = minOf(buffer.size, MAX_ERROR_BODY_BYTES.toLong())
            buffer.clone().readString(len, Charsets.UTF_8)
        }.getOrDefault("")
    }

    private fun readNdjson(source: BufferedSource, onLine: (String) -> Unit) {
        while (!source.exhausted()) {
            val line = source.readUtf8Line() ?: break
            val trimmed = line.trim()
            if (trimmed.isNotEmpty()) onLine(trimmed)
        }
    }

    private fun readSseFrames(source: BufferedSource, onFrame: (SseFrame) -> Unit) {
        var currentEvent: String? = null
        val dataLines = mutableListOf<String>()

        while (!source.exhausted()) {
            val line = source.readUtf8Line() ?: break
            if (line.isEmpty()) {
                if (dataLines.isNotEmpty()) {
                    onFrame(SseFrame(currentEvent, dataLines.joinToString("\n")))
                    dataLines.clear()
                }
                currentEvent = null
                continue
            }
            if (line.startsWith(":")) continue // SSE keep-alive comment
            when {
                line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                line.startsWith("data:") -> dataLines.add(line.removePrefix("data:").trimStart())
            }
        }
        if (dataLines.isNotEmpty()) {
            onFrame(SseFrame(currentEvent, dataLines.joinToString("\n")))
        }
    }
}
