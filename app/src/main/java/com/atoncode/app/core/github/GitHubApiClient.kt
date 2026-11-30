package com.atoncode.app.core.github

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

data class GitHubHttpResponse(
    val statusCode: Int,
    val bodyText: String,
    val headers: Map<String, String>,
    val rateLimit: GitHubRateLimitInfo,
    val pagination: GitHubPagination,
    val oauthScopes: List<String>
)

data class GitHubBinaryResponse(
    val statusCode: Int,
    val bytes: ByteArray,
    val contentType: String,
    val rateLimit: GitHubRateLimitInfo
)

/**
 * Shared OkHttp REST client for GitHub API v3 (2022-11-28) & OAuth endpoints.
 * Handles strict API headers, rate-limit extraction, Link pagination, bounded payloads,
 * safe cross-origin redirects without Authorization leakage, and structured error mapping.
 */
class GitHubApiClient(
    val apiBaseUrl: String = DEFAULT_API_BASE_URL,
    val oauthBaseUrl: String = DEFAULT_OAUTH_BASE_URL,
    private val client: OkHttpClient = defaultOkHttpClient()
) {
    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    suspend fun getJson(
        pathOrUrl: String,
        token: String?,
        currentPage: Int = 1
    ): Result<Pair<JsonElement, GitHubHttpResponse>> = executeTextRequest(
        method = "GET",
        url = resolveApiUrl(pathOrUrl),
        token = token,
        jsonBody = null,
        currentPage = currentPage
    )

    suspend fun postJson(
        pathOrUrl: String,
        token: String?,
        body: JsonObject
    ): Result<Pair<JsonElement, GitHubHttpResponse>> = executeTextRequest(
        method = "POST",
        url = resolveApiUrl(pathOrUrl),
        token = token,
        jsonBody = body.toString()
    )

    suspend fun putJson(
        pathOrUrl: String,
        token: String?,
        body: JsonObject
    ): Result<Pair<JsonElement, GitHubHttpResponse>> = executeTextRequest(
        method = "PUT",
        url = resolveApiUrl(pathOrUrl),
        token = token,
        jsonBody = body.toString()
    )

    suspend fun patchJson(
        pathOrUrl: String,
        token: String?,
        body: JsonObject
    ): Result<Pair<JsonElement, GitHubHttpResponse>> = executeTextRequest(
        method = "PATCH",
        url = resolveApiUrl(pathOrUrl),
        token = token,
        jsonBody = body.toString()
    )

    suspend fun deleteJson(
        pathOrUrl: String,
        token: String?,
        body: JsonObject? = null
    ): Result<GitHubHttpResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val url = resolveApiUrl(pathOrUrl)
            val reqBuilder = Request.Builder()
                .url(url)
                .applyGitHubHeaders(token)
            val reqBody = body?.toString()?.toRequestBody(JSON_MEDIA_TYPE)
            reqBuilder.delete(reqBody)
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw mapHttpError(resp.code, text, resp)
                }
                toHttpResponse(resp, text, 1)
            }
        }
    }

    suspend fun postFormOrJsonToOAuth(
        path: String,
        body: JsonObject
    ): Result<Pair<JsonElement, GitHubHttpResponse>> = executeTextRequest(
        method = "POST",
        url = oauthBaseUrl.trimEnd('/') + "/" + path.trimStart('/'),
        token = null,
        jsonBody = body.toString(),
        acceptHeader = "application/json",
        includeApiVersion = false
    )

    suspend fun downloadBytes(
        pathOrUrl: String,
        token: String?,
        maxBytes: Int = MAX_BINARY_DOWNLOAD_BYTES
    ): Result<GitHubBinaryResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val startUrl = resolveApiUrl(pathOrUrl)
            val noAutoRedirectClient = client.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build()

            var currentUrl = startUrl
            var includeAuth = !token.isNullOrBlank()
            var hops = 0
            while (hops < 5) {
                val reqBuilder = Request.Builder()
                    .url(currentUrl)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", USER_AGENT)
                    .header("X-GitHub-Api-Version", API_VERSION)
                if (includeAuth && !token.isNullOrBlank()) {
                    reqBuilder.header("Authorization", "Bearer $token")
                }
                noAutoRedirectClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.isRedirect) {
                        val location = resp.header("Location")
                            ?: throw GitHubException(GitHubHttpErrorType.NETWORK_ERROR, resp.code, "Redirect missing Location header.")
                        val isSameOrigin = sameOrigin(currentUrl, location)
                        currentUrl = location
                        if (!isSameOrigin) {
                            // Never forward GitHub Bearer token to pre-signed CDN/blob download hosts.
                            includeAuth = false
                        }
                        hops++
                        return@use
                    }
                    if (!resp.isSuccessful) {
                        val errText = resp.body?.string().orEmpty()
                        throw mapHttpError(resp.code, errText, resp)
                    }
                    val bytes = readBoundedBytes(resp, maxBytes)
                    return@runCatching GitHubBinaryResponse(
                        statusCode = resp.code,
                        bytes = bytes,
                        contentType = resp.header("Content-Type").orEmpty(),
                        rateLimit = parseRateLimit(resp)
                    )
                }
            }
            throw GitHubException(GitHubHttpErrorType.NETWORK_ERROR, 0, "Too many redirects while downloading GitHub resource.")
        }
    }

    suspend fun uploadBinary(
        uploadUrl: String,
        token: String,
        contentType: String,
        bytes: ByteArray
    ): Result<Pair<JsonElement, GitHubHttpResponse>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(uploadUrl)
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer $token")
                .header("User-Agent", USER_AGENT)
                .header("X-GitHub-Api-Version", API_VERSION)
                .post(bytes.toRequestBody(contentType.toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw mapHttpError(resp.code, text, resp)
                }
                val parsed = if (text.isBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(text)
                parsed to toHttpResponse(resp, text, 1)
            }
        }
    }

    private suspend fun executeTextRequest(
        method: String,
        url: String,
        token: String?,
        jsonBody: String?,
        currentPage: Int = 1,
        acceptHeader: String = "application/vnd.github+json",
        includeApiVersion: Boolean = true
    ): Result<Pair<JsonElement, GitHubHttpResponse>> = withContext(Dispatchers.IO) {
        runCatching {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Accept", acceptHeader)
                .header("User-Agent", USER_AGENT)
            if (includeApiVersion) {
                reqBuilder.header("X-GitHub-Api-Version", API_VERSION)
            }
            if (!token.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer $token")
            }

            val body: RequestBody? = jsonBody?.toRequestBody(JSON_MEDIA_TYPE)
            when (method) {
                "GET" -> reqBuilder.get()
                "POST" -> reqBuilder.post(body ?: EMPTY_JSON_BODY)
                "PUT" -> reqBuilder.put(body ?: EMPTY_JSON_BODY)
                "PATCH" -> reqBuilder.patch(body ?: EMPTY_JSON_BODY)
                else -> throw IllegalArgumentException("Unsupported HTTP method: $method")
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw mapHttpError(resp.code, text, resp)
                }
                val parsed = if (text.isBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(text)
                parsed to toHttpResponse(resp, text, currentPage)
            }
        }
    }

    private fun Request.Builder.applyGitHubHeaders(token: String?): Request.Builder {
        header("Accept", "application/vnd.github+json")
        header("User-Agent", USER_AGENT)
        header("X-GitHub-Api-Version", API_VERSION)
        if (!token.isNullOrBlank()) {
            header("Authorization", "Bearer $token")
        }
        return this
    }

    private fun resolveApiUrl(pathOrUrl: String): String {
        if (pathOrUrl.startsWith("http://") || pathOrUrl.startsWith("https://")) {
            return pathOrUrl
        }
        return apiBaseUrl.trimEnd('/') + "/" + pathOrUrl.trimStart('/')
    }

    private fun toHttpResponse(resp: Response, text: String, currentPage: Int): GitHubHttpResponse {
        val headerMap = mutableMapOf<String, String>()
        for (name in resp.headers.names()) {
            headerMap[name.lowercase()] = resp.header(name).orEmpty()
        }
        val scopesHeader = resp.header("X-OAuth-Scopes").orEmpty()
        val scopes = scopesHeader.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return GitHubHttpResponse(
            statusCode = resp.code,
            bodyText = text,
            headers = headerMap,
            rateLimit = parseRateLimit(resp),
            pagination = parseLinkHeader(resp.header("Link"), currentPage),
            oauthScopes = scopes
        )
    }

    private fun parseRateLimit(resp: Response): GitHubRateLimitInfo {
        val limit = resp.header("X-RateLimit-Limit")?.toIntOrNull() ?: 0
        val remaining = resp.header("X-RateLimit-Remaining")?.toIntOrNull() ?: 0
        val reset = resp.header("X-RateLimit-Reset")?.toLongOrNull() ?: 0L
        val retryAfter = resp.header("Retry-After")?.toLongOrNull()
        return GitHubRateLimitInfo(
            limit = limit,
            remaining = remaining,
            resetEpochSeconds = reset,
            retryAfterSeconds = retryAfter
        )
    }

    private fun mapHttpError(code: Int, bodyText: String, resp: Response): GitHubException {
        val rate = parseRateLimit(resp)
        val rawMsg = runCatching {
            val obj = json.parseToJsonElement(bodyText) as? JsonObject
            obj?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull() ?: bodyText.take(240).ifBlank { "HTTP $code from GitHub" }
        val safeMsg = GitHubSecretRedactor.redact(rawMsg)

        val lower = safeMsg.lowercase()
        val type = when {
            code == 401 -> GitHubHttpErrorType.UNAUTHORIZED
            code == 429 || (code == 403 && (rate.remaining == 0 || rate.retryAfterSeconds != null || "rate limit" in lower || "secondary rate" in lower)) ->
                GitHubHttpErrorType.RATE_LIMITED
            code == 403 -> GitHubHttpErrorType.FORBIDDEN_OR_SCOPE
            code == 404 || code == 410 -> GitHubHttpErrorType.NOT_FOUND
            code == 409 -> GitHubHttpErrorType.CONFLICT_SHA
            code == 422 -> GitHubHttpErrorType.VALIDATION_ERROR
            else -> GitHubHttpErrorType.UNKNOWN
        }
        return GitHubException(
            errorType = type,
            statusCode = code,
            message = safeMsg,
            retryAfterSeconds = rate.retryAfterSeconds,
            rateLimitRemaining = rate.remaining
        )
    }

    private fun readBoundedBytes(resp: Response, maxBytes: Int): ByteArray {
        val stream = resp.body?.byteStream() ?: return ByteArray(0)
        val buffer = ByteArray(8192)
        val out = java.io.ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw GitHubException(
                    errorType = GitHubHttpErrorType.BINARY_OR_LARGE_FILE,
                    statusCode = resp.code,
                    message = "GitHub resource exceeds maximum download limit ($maxBytes bytes)."
                )
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun sameOrigin(urlA: String, urlB: String): Boolean {
        val uriA = runCatching { java.net.URI(urlA) }.getOrNull() ?: return false
        val uriB = runCatching { java.net.URI(urlB) }.getOrNull() ?: return false
        return uriA.scheme.equals(uriB.scheme, ignoreCase = true) &&
            uriA.host.equals(uriB.host, ignoreCase = true) &&
            uriA.port == uriB.port
    }

    companion object {
        const val DEFAULT_API_BASE_URL = "https://api.github.com"
        const val DEFAULT_OAUTH_BASE_URL = "https://github.com"
        const val API_VERSION = "2022-11-28"
        const val USER_AGENT = "AtonCode-Android/1.0"
        const val MAX_BINARY_DOWNLOAD_BYTES = 16 * 1024 * 1024
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val EMPTY_JSON_BODY = "{}".toRequestBody(JSON_MEDIA_TYPE)

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        fun urlEncode(value: String): String =
            URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

        fun encodeRepoPath(path: String): String =
            path.trim('/').split('/')
                .filter { it.isNotEmpty() }
                .joinToString("/") { urlEncode(it) }

        fun parseLinkHeader(linkHeader: String?, currentPage: Int): GitHubPagination {
            if (linkHeader.isNullOrBlank()) {
                return GitHubPagination(currentPage = currentPage)
            }
            val relToPage = mutableMapOf<String, Int>()
            val regex = Regex("""<[^>]*[?&]page=(\d+)[^>]*>\s*;\s*rel="([^"]+)"""")
            regex.findAll(linkHeader).forEach { match ->
                val page = match.groupValues[1].toIntOrNull()
                val rel = match.groupValues[2]
                if (page != null) {
                    relToPage[rel] = page
                }
            }
            return GitHubPagination(
                currentPage = currentPage,
                hasNext = "next" in relToPage,
                hasPrev = "prev" in relToPage,
                nextPage = relToPage["next"],
                lastPage = relToPage["last"]
            )
        }
    }
}

object GitHubSecretRedactor {
    private val authPattern = Regex("""(?:Authorization:\s*(?:Bearer|token)\s+|Bearer\s+)[A-Za-z0-9._\-=+/]{10,}""", RegexOption.IGNORE_CASE)
    private val tokenPattern = Regex("""(?:gh[pousr]_[A-Za-z0-9_]{12,}|github_pat_[A-Za-z0-9_]{16,})""")
    private val userCodePattern = Regex("""\b[A-Z0-9]{4}-[A-Z0-9]{4}\b""")
    private val deviceCodePattern = Regex("""\b(?:ghd_[A-Za-z0-9_]{16,}|device_code=[A-Za-z0-9_-]{20,})\b""")

    fun redact(text: String): String {
        var out = text
        out = authPattern.replace(out, "[REDACTED_AUTH]")
        out = tokenPattern.replace(out, "[REDACTED_GITHUB_TOKEN]")
        out = userCodePattern.replace(out, "[REDACTED_USER_CODE]")
        out = deviceCodePattern.replace(out, "[REDACTED_DEVICE_CODE]")
        return out
    }
}
