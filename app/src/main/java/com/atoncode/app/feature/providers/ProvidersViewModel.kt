package com.atoncode.app.feature.providers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.atoncode.app.core.ai.ProviderValidator
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.ProviderConnectionEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.data.repository.AtonRepository
import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.ConnectionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProvidersListUiState(
    val providers: List<ProviderEntity> = emptyList(),
    val keyCounts: Map<String, Int> = emptyMap(),
    val searchQuery: String = "",
    val selectedCategory: String = "All"
)

class ProvidersViewModel(
    private val repository: AtonRepository
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val selectedCategory = MutableStateFlow("All")

    val uiState: StateFlow<ProvidersListUiState> = combine(
        repository.providers,
        repository.allApiKeys,
        searchQuery,
        selectedCategory
    ) { providers, keys, query, category ->
        val categoryFiltered = if (category == "All") {
            providers
        } else {
            providers.filter { it.category.equals(category, ignoreCase = true) }
        }
        val filtered = if (query.isBlank()) categoryFiltered else {
            val q = query.trim().lowercase()
            categoryFiltered.filter {
                it.name.lowercase().contains(q) ||
                    it.category.lowercase().contains(q) ||
                    it.baseUrl.lowercase().contains(q) ||
                    it.defaultModelId.lowercase().contains(q)
            }
        }
        val counts = keys.groupBy { it.providerId }.mapValues { it.value.size }
        ProvidersListUiState(
            providers = filtered,
            keyCounts = counts,
            searchQuery = query,
            selectedCategory = category
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ProvidersListUiState()
    )

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun selectCategory(category: String) {
        selectedCategory.value = category
    }

    fun toggleProviderEnabled(provider: ProviderEntity, enabled: Boolean) {
        viewModelScope.launch {
            repository.setProviderEnabled(provider, enabled)
        }
    }

    fun deleteProvider(providerId: String) {
        viewModelScope.launch {
            repository.deleteProvider(providerId)
        }
    }

    class Factory(private val repository: AtonRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ProvidersViewModel(repository) as T
        }
    }
}

data class ProviderDetailUiState(
    val provider: ProviderEntity? = null,
    val keys: List<ApiKeyMetadataEntity> = emptyList(),
    val models: List<ModelEntity> = emptyList(),
    val connection: ProviderConnectionEntity? = null,
    val isTesting: Boolean = false,
    val testingKeyId: String? = null,
    val testMessage: String? = null,
    val testSuccess: Boolean? = null
)

private data class DetailAsyncState(
    val isTesting: Boolean = false,
    val testingKeyId: String? = null,
    val testMessage: String? = null,
    val testSuccess: Boolean? = null
)

class ProviderDetailViewModel(
    private val providerId: String,
    private val repository: AtonRepository
) : ViewModel() {

    private val asyncState = MutableStateFlow(DetailAsyncState())

    val uiState: StateFlow<ProviderDetailUiState> = combine(
        repository.observeProvider(providerId),
        repository.observeKeysForProvider(providerId),
        repository.observeModelsForProvider(providerId),
        repository.observeProviderConnection(providerId),
        asyncState
    ) { provider, keys, models, connection, async ->
        ProviderDetailUiState(
            provider = provider,
            keys = keys,
            models = models,
            connection = connection,
            isTesting = async.isTesting,
            testingKeyId = async.testingKeyId,
            testMessage = async.testMessage,
            testSuccess = async.testSuccess
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ProviderDetailUiState()
    )

    fun saveProviderConfig(
        name: String,
        baseUrl: String,
        defaultModelId: String,
        customModelId: String,
        customHeadersInput: String,
        protocol: ApiProtocol,
        isEnabled: Boolean,
        allowInsecureHttp: Boolean,
        supportsStreaming: Boolean,
        supportsToolCalling: Boolean,
        onSaved: ((Boolean, String) -> Unit)? = null
    ) {
        val current = uiState.value.provider ?: return
        viewModelScope.launch {
            val validation = ProviderValidator.validateProviderConfig(
                name = name,
                baseUrl = baseUrl,
                protocol = protocol,
                defaultModelId = defaultModelId,
                customModelId = customModelId,
                supportsModelDiscovery = current.supportsModelDiscovery,
                allowInsecureHttp = allowInsecureHttp,
                customHeadersInput = customHeadersInput
            )
            if (!validation.isValid) {
                val msg = validation.errors.joinToString("\n")
                asyncState.value = asyncState.value.copy(testMessage = msg, testSuccess = false)
                onSaved?.invoke(false, msg)
                return@launch
            }
            val urlChanged = current.baseUrl != validation.endpointValidation.normalizedUrl
            val protocolChanged = current.protocol != protocol.name
            val nextStatus = if ((urlChanged || protocolChanged) && current.connectionStatus == ConnectionStatus.CONNECTED.name) {
                ConnectionStatus.CONFIGURED.name
            } else {
                current.connectionStatus
            }
            repository.saveProvider(
                current.copy(
                    name = name.trim(),
                    baseUrl = validation.endpointValidation.normalizedUrl,
                    defaultModelId = defaultModelId.trim(),
                    customModelId = customModelId.trim(),
                    customHeadersJson = ProviderValidator.formatHeadersForStorage(customHeadersInput),
                    protocol = protocol.name,
                    isEnabled = isEnabled,
                    allowInsecureHttp = allowInsecureHttp,
                    supportsStreaming = supportsStreaming,
                    supportsToolCalling = supportsToolCalling,
                    connectionStatus = nextStatus
                )
            )
            val savedMsg = validation.endpointValidation.securityWarning ?: "Provider configuration saved."
            asyncState.value = asyncState.value.copy(testMessage = savedMsg, testSuccess = true)
            onSaved?.invoke(true, savedMsg)
        }
    }

    fun addApiKey(label: String, rawKey: String, makeDefault: Boolean) {
        viewModelScope.launch {
            runCatching {
                repository.addApiKey(providerId, label, rawKey, makeDefault)
            }.onFailure { err ->
                asyncState.value = asyncState.value.copy(
                    testMessage = err.message ?: "Failed to save encrypted API key.",
                    testSuccess = false
                )
            }
        }
    }

    fun updateApiKey(keyId: String, label: String, newRawKey: String?) {
        viewModelScope.launch {
            runCatching {
                repository.updateApiKey(keyId, label, newRawKey)
            }.onSuccess {
                asyncState.value = asyncState.value.copy(testMessage = "API key updated.", testSuccess = true)
            }.onFailure { err ->
                asyncState.value = asyncState.value.copy(
                    testMessage = err.message ?: "Failed to update API key.",
                    testSuccess = false
                )
            }
        }
    }

    fun toggleKey(key: ApiKeyMetadataEntity, enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleApiKey(key, enabled)
        }
    }

    fun setDefaultKey(keyId: String) {
        viewModelScope.launch {
            repository.setDefaultApiKey(providerId, keyId)
        }
    }

    fun deleteKey(keyId: String) {
        viewModelScope.launch {
            repository.deleteApiKey(keyId)
        }
    }

    fun testSingleKey(key: ApiKeyMetadataEntity) {
        val provider = uiState.value.provider ?: return
        viewModelScope.launch {
            asyncState.value = asyncState.value.copy(isTesting = true, testingKeyId = key.id, testMessage = null, testSuccess = null)
            repository.testSingleApiKey(provider, key).fold(
                onSuccess = { res ->
                    asyncState.value = asyncState.value.copy(
                        isTesting = false,
                        testingKeyId = null,
                        testMessage = "${key.label}: ${res.message}",
                        testSuccess = true
                    )
                },
                onFailure = { err ->
                    asyncState.value = asyncState.value.copy(
                        isTesting = false,
                        testingKeyId = null,
                        testMessage = "${key.label}: ${err.message ?: "Key verification failed"}",
                        testSuccess = false
                    )
                }
            )
        }
    }

    fun testConnection(autoFallbackEnabled: Boolean = true) {
        val provider = uiState.value.provider ?: return
        viewModelScope.launch {
            asyncState.value = asyncState.value.copy(isTesting = true, testingKeyId = null, testMessage = null, testSuccess = null)
            repository.testProviderConnection(provider, autoFallbackEnabled).fold(
                onSuccess = { msg ->
                    asyncState.value = asyncState.value.copy(isTesting = false, testMessage = msg, testSuccess = true)
                },
                onFailure = { err ->
                    asyncState.value = asyncState.value.copy(
                        isTesting = false,
                        testMessage = err.message ?: "Connection failed",
                        testSuccess = false
                    )
                }
            )
        }
    }

    fun deleteProvider(onDeleted: () -> Unit) {
        viewModelScope.launch {
            repository.deleteProvider(providerId)
            onDeleted()
        }
    }

    class Factory(
        private val providerId: String,
        private val repository: AtonRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ProviderDetailViewModel(providerId, repository) as T
        }
    }
}
