package com.atoncode.app.feature.providers

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.atoncode.app.core.ai.ProviderCatalog
import com.atoncode.app.core.ai.ProviderValidator
import com.atoncode.app.core.ui.components.PrimaryButton
import com.atoncode.app.core.ui.components.ProviderBrandBadge
import com.atoncode.app.core.ui.components.SecondaryButton
import com.atoncode.app.core.ui.components.SettingsCard
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.app.data.repository.AtonRepository
import com.atoncode.app.domain.model.ApiProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AddProviderUiState(
    val selectedPresetId: String = ProviderCatalog.CUSTOM_OPENAI_PRESET_ID,
    val name: String = "",
    val apiKey: String = "",
    val baseUrl: String = "https://",
    val protocol: ApiProtocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS,
    val defaultModelId: String = "",
    val customModelId: String = "",
    val customHeadersInput: String = "",
    val allowInsecureHttp: Boolean = false,
    val supportsStreaming: Boolean = true,
    val supportsToolCalling: Boolean = true,
    val isTesting: Boolean = false,
    val isSaving: Boolean = false,
    val statusMessage: String? = null,
    val statusSuccess: Boolean? = null
)

class AddProviderViewModel(
    initialPresetId: String?,
    private val repository: AtonRepository
) : ViewModel() {

    private val initialPreset = initialPresetId?.let { ProviderCatalog.findPreset(it) }
        ?: ProviderCatalog.findPreset("openai")!!

    private val _uiState = MutableStateFlow(
        AddProviderUiState(
            selectedPresetId = initialPreset.id,
            name = if (initialPreset.isCustom) "" else initialPreset.name,
            baseUrl = initialPreset.baseUrl,
            protocol = initialPreset.protocol,
            allowInsecureHttp = initialPreset.isLocal,
            supportsStreaming = initialPreset.supportsStreaming,
            supportsToolCalling = initialPreset.supportsToolCalling
        )
    )
    val uiState: StateFlow<AddProviderUiState> = _uiState.asStateFlow()

    fun selectPreset(presetId: String) {
        val preset = ProviderCatalog.findPreset(presetId) ?: return
        _uiState.value = _uiState.value.copy(
            selectedPresetId = preset.id,
            name = if (preset.isCustom) "" else preset.name,
            baseUrl = preset.baseUrl,
            protocol = preset.protocol,
            allowInsecureHttp = preset.isLocal,
            supportsStreaming = preset.supportsStreaming,
            supportsToolCalling = preset.supportsToolCalling,
            statusMessage = null,
            statusSuccess = null
        )
    }

    fun updateName(v: String) { _uiState.value = _uiState.value.copy(name = v, statusMessage = null) }
    fun updateApiKey(v: String) { _uiState.value = _uiState.value.copy(apiKey = v, statusMessage = null) }
    fun updateBaseUrl(v: String) { _uiState.value = _uiState.value.copy(baseUrl = v, statusMessage = null) }
    fun updateProtocol(v: ApiProtocol) { _uiState.value = _uiState.value.copy(protocol = v, statusMessage = null) }
    fun updateDefaultModelId(v: String) { _uiState.value = _uiState.value.copy(defaultModelId = v, statusMessage = null) }
    fun updateCustomModelId(v: String) { _uiState.value = _uiState.value.copy(customModelId = v, statusMessage = null) }
    fun updateCustomHeaders(v: String) { _uiState.value = _uiState.value.copy(customHeadersInput = v, statusMessage = null) }
    fun updateAllowInsecureHttp(v: Boolean) { _uiState.value = _uiState.value.copy(allowInsecureHttp = v, statusMessage = null) }
    fun updateSupportsStreaming(v: Boolean) { _uiState.value = _uiState.value.copy(supportsStreaming = v) }
    fun updateSupportsToolCalling(v: Boolean) { _uiState.value = _uiState.value.copy(supportsToolCalling = v) }

    fun testConnection() {
        val s = _uiState.value
        viewModelScope.launch {
            _uiState.value = s.copy(isTesting = true, statusMessage = null, statusSuccess = null)
            repository.testUnsavedProviderConnection(
                presetId = s.selectedPresetId,
                name = s.name,
                baseUrl = s.baseUrl,
                protocol = s.protocol,
                defaultModelId = s.defaultModelId,
                customModelId = s.customModelId,
                customHeadersInput = s.customHeadersInput,
                allowInsecureHttp = s.allowInsecureHttp,
                supportsStreaming = s.supportsStreaming,
                supportsToolCalling = s.supportsToolCalling,
                rawApiKey = s.apiKey
            ).fold(
                onSuccess = { res ->
                    _uiState.value = _uiState.value.copy(
                        isTesting = false,
                        statusMessage = res.message,
                        statusSuccess = true
                    )
                },
                onFailure = { err ->
                    _uiState.value = _uiState.value.copy(
                        isTesting = false,
                        statusMessage = err.message ?: "Connection failed.",
                        statusSuccess = false
                    )
                }
            )
        }
    }

    fun saveProvider(onSaved: (String) -> Unit) {
        val s = _uiState.value
        viewModelScope.launch {
            _uiState.value = s.copy(isSaving = true, statusMessage = null)
            repository.upsertProviderFromForm(
                existingId = null,
                presetId = s.selectedPresetId,
                name = s.name,
                baseUrl = s.baseUrl,
                protocol = s.protocol,
                defaultModelId = s.defaultModelId,
                customModelId = s.customModelId,
                customHeadersInput = s.customHeadersInput,
                allowInsecureHttp = s.allowInsecureHttp,
                supportsStreaming = s.supportsStreaming,
                supportsToolCalling = s.supportsToolCalling,
                rawApiKey = s.apiKey
            ).fold(
                onSuccess = { entity ->
                    _uiState.value = _uiState.value.copy(isSaving = false)
                    onSaved(entity.id)
                },
                onFailure = { err ->
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        statusMessage = err.message ?: "Invalid provider configuration.",
                        statusSuccess = false
                    )
                }
            )
        }
    }

    class Factory(
        private val initialPresetId: String?,
        private val repository: AtonRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AddProviderViewModel(initialPresetId, repository) as T
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddProviderScreen(
    viewModel: AddProviderViewModel,
    onCancel: () -> Unit,
    onSaved: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val preset = ProviderCatalog.findPreset(uiState.selectedPresetId)
    val endpointCheck = remember(uiState.baseUrl, uiState.allowInsecureHttp) {
        ProviderValidator.validateEndpoint(uiState.baseUrl, uiState.allowInsecureHttp)
    }
    val availableProtocols = preset?.supportedProtocols ?: ApiProtocol.entries
    var showAdvancedHeaders by remember { mutableStateOf(uiState.customHeadersInput.isNotBlank()) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = onCancel, modifier = Modifier.testTag("add_provider_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("Add AI provider", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = preset?.category ?: "Custom",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                SettingsCard(title = "Provider template") {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ProviderCatalog.allPresets.forEach { p ->
                                FilterChip(
                                    selected = p.id == uiState.selectedPresetId,
                                    onClick = { viewModel.selectPreset(p.id) },
                                    shape = RoundedCornerShape(8.dp),
                                    border = null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    label = { Text(p.name) },
                                    modifier = Modifier.testTag("preset_chip_${p.id}")
                                )
                            }
                        }
                        preset?.let {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ProviderBrandBadge(
                                    providerId = it.id,
                                    name = it.name,
                                    isCustom = it.isCustom,
                                    isLocal = it.isLocal,
                                    size = 36.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = it.capabilitiesNotes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item {
                SettingsCard(title = "Endpoint & credentials") {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = uiState.name,
                            onValueChange = viewModel::updateName,
                            label = { Text("Provider name") },
                            placeholder = { Text("e.g. OpenAI, vLLM Local, Anthropic Proxy") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("add_provider_name_input")
                        )

                        OutlinedTextField(
                            value = uiState.apiKey,
                            onValueChange = viewModel::updateApiKey,
                            label = {
                                Text(
                                    if (preset?.requiresApiKey == false) "API key (optional, Keystore encrypted)"
                                    else "API key (Keystore encrypted)"
                                )
                            },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            textStyle = AtonMonoTypography.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("add_provider_api_key_input")
                        )

                        OutlinedTextField(
                            value = uiState.baseUrl,
                            onValueChange = viewModel::updateBaseUrl,
                            label = { Text("Base URL") },
                            placeholder = { Text("https://api.example.com/v1") },
                            isError = uiState.baseUrl.isNotBlank() && !endpointCheck.isValid,
                            supportingText = {
                                val msg = endpointCheck.errorMessage ?: endpointCheck.securityWarning
                                if (msg != null) Text(msg)
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            textStyle = AtonMonoTypography.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("add_provider_base_url_input")
                        )

                        if (uiState.baseUrl.trim().lowercase().startsWith("http://") && !endpointCheck.isLocalHost) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Allow insecure HTTP", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Only enable for trusted private servers without TLS",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = LocalAtonTokens.current.status.warning
                                    )
                                }
                                Switch(
                                    checked = uiState.allowInsecureHttp,
                                    onCheckedChange = viewModel::updateAllowInsecureHttp
                                )
                            }
                        }

                        Text("API protocol", style = MaterialTheme.typography.titleSmall)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            availableProtocols.forEach { p ->
                                FilterChip(
                                    selected = uiState.protocol == p,
                                    onClick = { viewModel.updateProtocol(p) },
                                    shape = RoundedCornerShape(8.dp),
                                    border = null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    label = { Text(p.label) },
                                    modifier = Modifier.testTag("protocol_chip_${p.name.lowercase()}")
                                )
                            }
                        }

                        OutlinedTextField(
                            value = uiState.defaultModelId,
                            onValueChange = viewModel::updateDefaultModelId,
                            label = { Text("Default model ID") },
                            placeholder = { Text("e.g. gpt-4o, claude-3-7-sonnet-latest, llama3.2") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            textStyle = AtonMonoTypography.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("add_provider_default_model_input")
                        )

                        OutlinedTextField(
                            value = uiState.customModelId,
                            onValueChange = viewModel::updateCustomModelId,
                            label = { Text("Custom model ID override (optional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            textStyle = AtonMonoTypography.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("add_provider_custom_model_input")
                        )
                    }
                }
            }

            item {
                SettingsCard(title = "Capabilities & headers") {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Streaming responses", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Disable if custom proxy only supports non-streaming JSON",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = uiState.supportsStreaming,
                                onCheckedChange = viewModel::updateSupportsStreaming
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Tool calling", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Disable for models or gateways without function calling",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = uiState.supportsToolCalling,
                                onCheckedChange = viewModel::updateSupportsToolCalling
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Optional custom headers", style = MaterialTheme.typography.titleSmall)
                            Switch(
                                checked = showAdvancedHeaders,
                                onCheckedChange = { showAdvancedHeaders = it }
                            )
                        }
                        if (showAdvancedHeaders) {
                            OutlinedTextField(
                                value = uiState.customHeadersInput,
                                onValueChange = viewModel::updateCustomHeaders,
                                label = { Text("Headers (JSON object or 'Key: Value' lines)") },
                                placeholder = { Text("X-Title: ATON CODE") },
                                minLines = 2,
                                maxLines = 4,
                                shape = RoundedCornerShape(12.dp),
                                textStyle = AtonMonoTypography.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("add_provider_headers_input")
                            )
                        }
                    }
                }
            }

            uiState.statusMessage?.let { msg ->
                item {
                    val isOk = uiState.statusSuccess == true
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isOk) LocalAtonTokens.current.status.successContainer else MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isOk) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = if (isOk) LocalAtonTokens.current.status.success else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isOk) LocalAtonTokens.current.status.success else MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            if (endpointCheck.securityWarning != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = LocalAtonTokens.current.status.warningContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = LocalAtonTokens.current.status.warning,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = endpointCheck.securityWarning,
                                style = MaterialTheme.typography.bodySmall,
                                color = LocalAtonTokens.current.status.warning
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SecondaryButton(
                        text = if (uiState.isTesting) "Testing…" else "Test connection",
                        enabled = !uiState.isTesting && !uiState.isSaving,
                        onClick = viewModel::testConnection,
                        modifier = Modifier.weight(1f),
                        testTag = "add_provider_test_button"
                    )
                    PrimaryButton(
                        text = if (uiState.isSaving) "Saving…" else "Save provider",
                        enabled = !uiState.isSaving && !uiState.isTesting,
                        onClick = { viewModel.saveProvider(onSaved) },
                        modifier = Modifier.weight(1f),
                        testTag = "add_provider_save_button"
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                SecondaryButton(
                    text = "Cancel",
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "add_provider_cancel_button"
                )
            }
        }
    }
}
