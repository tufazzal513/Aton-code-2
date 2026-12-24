package com.atoncode.app.core.search

/**
 * Snapshot of the Web Search preference fields `core/search` needs.
 *
 * Persistence (DataStore) lives in `data.preferences`; this pure Kotlin
 * snapshot lets [WebSearchRepository] stay independent of that layer.
 */
data class WebSearchPreferences(
    val enabled: Boolean = false,
    val provider: String = "Tavily",
    val apiUrl: String = "https://api.tavily.com/search",
    val apiKeyPreview: String = "",
    val maxResults: Int = 5
)

/**
 * Narrow contract for reading and writing Web Search preferences from
 * `core/search`. Implemented by `data.preferences.UserPreferencesRepository`.
 */
interface WebSearchPreferencesSource {
    suspend fun readWebSearchPreferences(): WebSearchPreferences

    suspend fun setWebSearchConfig(
        enabled: Boolean,
        provider: String,
        apiUrl: String,
        apiKeyPreview: String? = null,
        maxResults: Int = 5
    )
}
