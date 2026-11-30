package com.atoncode.app.core.search

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Builds OkHttp requests and parses structured results for Tavily, Brave Search,
 * SearXNG, and Custom JSON search endpoints.
 */
object WebSearchProviderRegistry {

    private val json = Json { ignoreUnknownKeys = true }
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    fun buildRequest(
        config: WebSearchConfig,
        query: String,
        maxResults: Int
    ): Result<Request> = runCatching {
        val clampedCount = maxResults.coerceIn(1, 10)
        val trimmedUrl = config.apiUrl.trim()
        require(trimmedUrl.isNotBlank()) { "Web search API endpoint cannot be blank." }
        if (config.providerType.requiresApiKey && config.apiKey.isBlank()) {
            error("${config.providerType.displayName} requires an API key configured in Settings → Web Search.")
        }

        when (config.providerType) {
            WebSearchProviderType.TAVILY -> {
                val payload = buildJsonObject {
                    put("api_key", config.apiKey)
                    put("query", query)
                    put("max_results", clampedCount)
                    put("search_depth", "basic")
                }.toString()
                Request.Builder()
                    .url(trimmedUrl)
                    .post(payload.toRequestBody(JSON_MEDIA))
                    .header("Accept", "application/json")
                    .build()
            }

            WebSearchProviderType.BRAVE -> {
                val httpUrl = trimmedUrl.toHttpUrlOrNull()
                    ?.newBuilder()
                    ?.addQueryParameter("q", query)
                    ?.addQueryParameter("count", clampedCount.toString())
                    ?.build()
                    ?: error("Invalid Brave Search URL.")
                Request.Builder()
                    .url(httpUrl)
                    .get()
                    .header("Accept", "application/json")
                    .header("X-Subscription-Token", config.apiKey)
                    .build()
            }

            WebSearchProviderType.SEARXNG -> {
                val httpUrl = trimmedUrl.toHttpUrlOrNull()
                    ?.newBuilder()
                    ?.addQueryParameter("q", query)
                    ?.addQueryParameter("format", "json")
                    ?.build()
                    ?: error("Invalid SearXNG endpoint URL.")
                val builder = Request.Builder()
                    .url(httpUrl)
                    .get()
                    .header("Accept", "application/json")
                if (config.apiKey.isNotBlank()) {
                    builder.header("Authorization", "Bearer ${config.apiKey}")
                }
                builder.build()
            }

            WebSearchProviderType.CUSTOM -> {
                val httpUrl = trimmedUrl.toHttpUrlOrNull()
                    ?.newBuilder()
                    ?.addQueryParameter("q", query)
                    ?.addQueryParameter("limit", clampedCount.toString())
                    ?.build()
                    ?: error("Invalid custom search endpoint URL.")
                val builder = Request.Builder()
                    .url(httpUrl)
                    .get()
                    .header("Accept", "application/json")
                if (config.apiKey.isNotBlank()) {
                    builder.header("Authorization", "Bearer ${config.apiKey}")
                }
                builder.build()
            }
        }
    }

    fun parseResults(
        providerType: WebSearchProviderType,
        rawBody: String,
        maxResults: Int
    ): Result<List<WebSearchResultItem>> = runCatching {
        val root = json.parseToJsonElement(rawBody).jsonObject
        val itemsArray: JsonArray = when (providerType) {
            WebSearchProviderType.TAVILY -> root["results"]?.jsonArray ?: JsonArray(emptyList())
            WebSearchProviderType.BRAVE -> root["web"]?.jsonObject?.get("results")?.jsonArray
                ?: root["results"]?.jsonArray
                ?: JsonArray(emptyList())
            WebSearchProviderType.SEARXNG -> root["results"]?.jsonArray ?: JsonArray(emptyList())
            WebSearchProviderType.CUSTOM -> root["results"]?.jsonArray
                ?: root["items"]?.jsonArray
                ?: root["web"]?.jsonObject?.get("results")?.jsonArray
                ?: JsonArray(emptyList())
        }

        itemsArray.take(maxResults.coerceIn(1, 10)).mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val url = obj["url"].asStringOrNull() ?: obj["link"].asStringOrNull() ?: return@mapNotNull null
            val title = obj["title"].asStringOrNull()?.ifBlank { url } ?: url
            val snippet = (
                obj["content"].asStringOrNull()
                    ?: obj["description"].asStringOrNull()
                    ?: obj["snippet"].asStringOrNull()
                    ?: ""
                ).trim().take(600)
            val published = obj["published_date"].asStringOrNull()
                ?: obj["age"].asStringOrNull()
                ?: obj["publishedDate"].asStringOrNull()
            val score = (obj["score"] as? JsonPrimitive)?.doubleOrNull
            WebSearchResultItem(
                title = title.trim().take(200),
                url = url.trim(),
                snippet = snippet,
                publishedDate = published,
                score = score
            )
        }
    }

    private fun kotlinx.serialization.json.JsonElement?.asStringOrNull(): String? =
        (this as? JsonPrimitive)?.contentOrNull
}
