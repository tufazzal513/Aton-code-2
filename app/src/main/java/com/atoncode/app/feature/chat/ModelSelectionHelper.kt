package com.atoncode.app.feature.chat

import com.atoncode.app.core.ai.ProviderValidator
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.domain.model.ConnectionStatus

data class ModelEntry(
    val providerId: String,
    val providerName: String,
    val modelId: String
)

object ModelSelectionHelper {

    fun filterEnabledProviders(
        providers: List<ProviderEntity>,
        apiKeys: List<ApiKeyMetadataEntity>
    ): List<ProviderEntity> {
        val enabledKeysByProvider = apiKeys
            .filter { it.isEnabled }
            .groupBy { it.providerId }

        return providers
            .filter { provider ->
                if (!provider.isEnabled) return@filter false
                if (provider.connectionStatus == ConnectionStatus.UNCONFIGURED.name) return@filter false
                val endpointOk = ProviderValidator.validateEndpoint(
                    rawUrl = provider.baseUrl,
                    allowInsecureHttpForRemote = provider.allowInsecureHttp
                ).isValid
                if (!endpointOk) return@filter false

                val hasEnabledKey = !enabledKeysByProvider[provider.id].isNullOrEmpty()
                hasEnabledKey || provider.isLocal
            }
            .sortedWith(compareBy<ProviderEntity> { it.name.lowercase() }.thenBy { it.id.lowercase() })
    }

    fun buildCombinedModels(
        enabledProviders: List<ProviderEntity>,
        models: List<ModelEntity>
    ): List<ModelEntry> {
        if (enabledProviders.isEmpty()) return emptyList()
        val providerById = enabledProviders.associateBy { it.id }
        val seenKeys = HashSet<Pair<String, String>>()
        val result = mutableListOf<ModelEntry>()

        models.forEach { model ->
            val provider = providerById[model.providerId] ?: return@forEach
            val cleanModelId = model.modelId.trim()
            if (cleanModelId.isEmpty()) return@forEach
            val pair = provider.id to cleanModelId
            if (seenKeys.add(pair)) {
                result.add(
                    ModelEntry(
                        providerId = provider.id,
                        providerName = provider.name.ifBlank { provider.id },
                        modelId = cleanModelId
                    )
                )
            }
        }

        enabledProviders.forEach { provider ->
            listOf(provider.customModelId, provider.defaultModelId).forEach { candidate ->
                val cleanModelId = candidate.trim()
                if (cleanModelId.isNotEmpty()) {
                    val pair = provider.id to cleanModelId
                    if (seenKeys.add(pair)) {
                        result.add(
                            ModelEntry(
                                providerId = provider.id,
                                providerName = provider.name.ifBlank { provider.id },
                                modelId = cleanModelId
                            )
                        )
                    }
                }
            }
        }

        return result.sortedWith(
            compareBy<ModelEntry>(
                { it.modelId.lowercase() },
                { it.providerName.lowercase() },
                { it.providerId.lowercase() }
            )
        )
    }

    fun filterModels(
        allModels: List<ModelEntry>,
        query: String
    ): List<ModelEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return allModels
        return allModels.filter { entry ->
            entry.modelId.lowercase().contains(q) ||
                entry.providerName.lowercase().contains(q) ||
                entry.providerId.lowercase().contains(q)
        }
    }

    fun resolveModelForProviderChip(
        provider: ProviderEntity,
        allModels: List<ModelEntry>,
        lastModelPerProvider: Map<String, String>
    ): String {
        val remembered = lastModelPerProvider[provider.id]?.trim().orEmpty()
        if (remembered.isNotEmpty()) return remembered

        val firstDiscoveredOrManual = allModels.firstOrNull { it.providerId == provider.id }?.modelId.orEmpty()
        if (firstDiscoveredOrManual.isNotEmpty()) return firstDiscoveredOrManual

        return provider.customModelId.trim().ifBlank { provider.defaultModelId.trim() }
    }

    fun resolveApiKeyIdForProvider(
        providerId: String,
        currentSessionProviderId: String?,
        currentPreferredKeyId: String?,
        apiKeys: List<ApiKeyMetadataEntity>
    ): String? {
        val enabledKeys = apiKeys
            .filter { it.providerId == providerId && it.isEnabled }
            .sortedWith(compareByDescending<ApiKeyMetadataEntity> { it.isDefault }.thenBy { it.createdAt })
        if (enabledKeys.isEmpty()) return null

        if (providerId == currentSessionProviderId && !currentPreferredKeyId.isNullOrBlank()) {
            enabledKeys.firstOrNull { it.id == currentPreferredKeyId }?.let { return it.id }
        }
        return enabledKeys.firstOrNull { it.isDefault }?.id ?: enabledKeys.first().id
    }
}
