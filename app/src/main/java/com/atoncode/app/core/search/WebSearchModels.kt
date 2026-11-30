package com.atoncode.app.core.search

enum class WebSearchProviderType(
    val displayName: String,
    val defaultEndpoint: String,
    val requiresApiKey: Boolean
) {
    TAVILY("Tavily", "https://api.tavily.com/search", requiresApiKey = true),
    BRAVE("Brave", "https://api.search.brave.com/res/v1/web/search", requiresApiKey = true),
    SEARXNG("SearXNG", "https://searx.be/search", requiresApiKey = false),
    CUSTOM("Custom", "", requiresApiKey = false);

    companion object {
        fun fromLabel(label: String): WebSearchProviderType {
            val norm = label.trim().lowercase()
            return when {
                norm.contains("tavily") -> TAVILY
                norm.contains("brave") -> BRAVE
                norm.contains("searx") -> SEARXNG
                else -> CUSTOM
            }
        }
    }
}

data class WebSearchConfig(
    val enabled: Boolean,
    val providerType: WebSearchProviderType,
    val providerLabel: String,
    val apiUrl: String,
    val apiKey: String,
    val maxResults: Int = 5,
    val allowLocalNetwork: Boolean = false
)

data class WebSearchResultItem(
    val title: String,
    val url: String,
    val snippet: String,
    val publishedDate: String? = null,
    val score: Double? = null
)

data class WebSearchResponse(
    val provider: String,
    val query: String,
    val results: List<WebSearchResultItem>,
    val latencyMs: Long,
    val truncated: Boolean = false
)
