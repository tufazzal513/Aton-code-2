package com.atoncode.app.core.search

import com.atoncode.app.core.network.RemoteEndpointValidator
import com.atoncode.app.core.security.SecureKeyStore
import com.atoncode.app.data.preferences.UserPreferences
import com.atoncode.app.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.flow.first

/**
 * Coordinates Web Search preferences, Keystore-encrypted API keys, and outbound search requests.
 */
class WebSearchRepository(
    private val preferencesRepository: UserPreferencesRepository,
    private val keyStore: SecureKeyStore,
    private val client: WebSearchClient = WebSearchClient()
) {
    companion object {
        const val WEB_SEARCH_KEY_ID = "web_search_api_key"
    }

    suspend fun currentConfig(): WebSearchConfig {
        val prefs = preferencesRepository.preferencesFlow.first()
        return configFromPreferences(prefs)
    }

    fun configFromPreferences(prefs: UserPreferences): WebSearchConfig {
        val type = WebSearchProviderType.fromLabel(prefs.webSearchProvider)
        val rawKey = keyStore.retrieveSecret(WEB_SEARCH_KEY_ID)
        val effectiveUrl = prefs.webSearchApiUrl.trim().ifBlank { type.defaultEndpoint }
        val allowLocal = RemoteEndpointValidator.isPrivateOrLoopbackHostLiteral(
            runCatching { java.net.URI(effectiveUrl).host.orEmpty() }.getOrDefault("")
        )
        return WebSearchConfig(
            enabled = prefs.webSearchEnabled,
            providerType = type,
            providerLabel = prefs.webSearchProvider.ifBlank { type.displayName },
            apiUrl = effectiveUrl,
            apiKey = rawKey,
            maxResults = prefs.webSearchMaxResults,
            allowLocalNetwork = allowLocal && type == WebSearchProviderType.SEARXNG
        )
    }

    suspend fun saveConfiguration(
        enabled: Boolean,
        provider: String,
        apiUrl: String,
        newRawApiKey: String?,
        clearApiKey: Boolean = false,
        maxResults: Int = 5
    ): Result<String> = runCatching {
        val type = WebSearchProviderType.fromLabel(provider)
        val normalizedUrl = apiUrl.trim().ifBlank { type.defaultEndpoint }
        if (normalizedUrl.isNotBlank()) {
            val allowLocal = type == WebSearchProviderType.SEARXNG &&
                RemoteEndpointValidator.isPrivateOrLoopbackHostLiteral(
                    runCatching { java.net.URI(normalizedUrl).host.orEmpty() }.getOrDefault("")
                )
            val validation = RemoteEndpointValidator.validateHttpEndpoint(
                rawUrl = normalizedUrl,
                allowLocalNetwork = allowLocal,
                requireHttpsForPublic = true,
                resolveDns = false
            )
            require(validation.isValid) { validation.errorMessage ?: "Invalid search endpoint." }
        } else if (enabled) {
            error("Search endpoint URL is required when Web Search is enabled.")
        }

        val currentPrefs = preferencesRepository.preferencesFlow.first()
        var nextPreview = currentPrefs.webSearchApiKeyPreview
        val trimmedKey = newRawApiKey?.trim().orEmpty()
        if (clearApiKey) {
            keyStore.deleteSecret(WEB_SEARCH_KEY_ID)
            nextPreview = ""
        } else if (trimmedKey.isNotEmpty()) {
            check(keyStore.storeSecret(WEB_SEARCH_KEY_ID, trimmedKey)) {
                "Unable to encrypt Web Search API key in Android Keystore."
            }
            nextPreview = keyStore.maskKey(trimmedKey)
        }

        preferencesRepository.setWebSearchConfig(
            enabled = enabled,
            provider = provider.trim().ifBlank { type.displayName },
            apiUrl = normalizedUrl,
            apiKeyPreview = nextPreview,
            maxResults = maxResults
        )
        if (nextPreview.isNotBlank()) {
            "Web search settings saved ($nextPreview)"
        } else {
            "Web search settings saved"
        }
    }

    suspend fun search(query: String, maxResults: Int? = null): Result<WebSearchResponse> {
        val cfg = currentConfig()
        return client.search(cfg, query, maxResults ?: cfg.maxResults)
    }

    suspend fun testConnection(
        provider: String,
        apiUrl: String,
        candidateApiKey: String?,
        maxResults: Int = 3
    ): Result<WebSearchResponse> {
        val type = WebSearchProviderType.fromLabel(provider)
        val effectiveKey = candidateApiKey?.trim()?.takeIf { it.isNotEmpty() }
            ?: keyStore.retrieveSecret(WEB_SEARCH_KEY_ID)
        val normalizedUrl = apiUrl.trim().ifBlank { type.defaultEndpoint }
        val allowLocal = type == WebSearchProviderType.SEARXNG &&
            RemoteEndpointValidator.isPrivateOrLoopbackHostLiteral(
                runCatching { java.net.URI(normalizedUrl).host.orEmpty() }.getOrDefault("")
            )
        val tempConfig = WebSearchConfig(
            enabled = true,
            providerType = type,
            providerLabel = provider.trim().ifBlank { type.displayName },
            apiUrl = normalizedUrl,
            apiKey = effectiveKey,
            maxResults = maxResults,
            allowLocalNetwork = allowLocal
        )
        return client.search(tempConfig, "kotlin coroutines documentation", maxResults = 2)
    }
}
