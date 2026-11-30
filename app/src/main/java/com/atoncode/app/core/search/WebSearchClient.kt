package com.atoncode.app.core.search

import com.atoncode.app.core.network.RemoteEndpointValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Executes bounded, SSRF-validated outbound web search requests via OkHttp.
 * Never logs Authorization headers or API keys.
 */
class WebSearchClient(
    private val okHttpClient: OkHttpClient = defaultClient()
) {
    companion object {
        private const val MAX_RESPONSE_BYTES = 256 * 1024L

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    suspend fun search(
        config: WebSearchConfig,
        query: String,
        maxResults: Int = config.maxResults
    ): Result<WebSearchResponse> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Search query cannot be empty."))
        }
        if (!config.enabled) {
            return@withContext Result.failure(IllegalStateException("Web Search is disabled in Settings → Web Search."))
        }

        val validation = RemoteEndpointValidator.validateHttpEndpoint(
            rawUrl = config.apiUrl,
            allowLocalNetwork = config.allowLocalNetwork,
            requireHttpsForPublic = true,
            resolveDns = !config.allowLocalNetwork
        )
        if (!validation.isValid) {
            return@withContext Result.failure(
                SecurityException(validation.errorMessage ?: "Search endpoint failed security validation.")
            )
        }

        val normalizedConfig = config.copy(apiUrl = validation.normalizedUrl)
        val request = WebSearchProviderRegistry.buildRequest(normalizedConfig, cleanQuery, maxResults)
            .getOrElse { return@withContext Result.failure(it) }

        val startMs = System.currentTimeMillis()
        try {
            okHttpClient.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - startMs
                val source = response.body?.source()
                var truncated = false
                val bodyText = if (source != null) {
                    source.request(MAX_RESPONSE_BYTES + 1)
                    val buffer = source.buffer
                    if (buffer.size > MAX_RESPONSE_BYTES) {
                        truncated = true
                        buffer.clone().readString(MAX_RESPONSE_BYTES, Charsets.UTF_8)
                    } else {
                        buffer.clone().readString(buffer.size, Charsets.UTF_8)
                    }
                } else {
                    ""
                }

                if (!response.isSuccessful) {
                    val hint = when (response.code) {
                        401, 403 -> "Authentication failed (HTTP ${response.code}). Verify your Web Search API key."
                        429 -> "Rate limit exceeded (HTTP 429) on ${normalizedConfig.providerLabel}."
                        in 500..599 -> "Search provider returned server error HTTP ${response.code}."
                        else -> "Search request failed with HTTP ${response.code}."
                    }
                    return@withContext Result.failure(IOException(hint))
                }

                val parsed = WebSearchProviderRegistry.parseResults(
                    providerType = normalizedConfig.providerType,
                    rawBody = bodyText,
                    maxResults = maxResults
                ).getOrElse { err ->
                    return@withContext Result.failure(
                        IOException("Unable to parse ${normalizedConfig.providerLabel} search response: ${err.message}")
                    )
                }

                Result.success(
                    WebSearchResponse(
                        provider = normalizedConfig.providerLabel,
                        query = cleanQuery,
                        results = parsed,
                        latencyMs = latency,
                        truncated = truncated
                    )
                )
            }
        } catch (t: Throwable) {
            Result.failure(IOException("Web search failed: ${t.message ?: t::class.simpleName}"))
        }
    }
}
