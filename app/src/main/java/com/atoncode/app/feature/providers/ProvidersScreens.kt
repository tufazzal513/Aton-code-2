package com.atoncode.app.feature.providers

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.ai.ProviderCatalog
import com.atoncode.app.core.ai.ProviderValidator
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.ui.components.EmptyState
import com.atoncode.app.core.ui.components.PrimaryButton
import com.atoncode.app.core.ui.components.ProviderBrandBadge
import com.atoncode.app.core.ui.components.ProviderCard
import com.atoncode.app.core.ui.components.SecondaryButton
import com.atoncode.app.core.ui.components.SectionLabel
import com.atoncode.app.core.ui.components.SettingsCard
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.app.domain.model.ApiProtocol

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProvidersListScreen(
    viewModel: ProvidersViewModel,
    onBack: () -> Unit,
    onOpenProvider: (String) -> Unit,
    onOpenAddProvider: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var removeTarget by remember { mutableStateOf<ProviderEntity?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("providers_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("AI providers", style = MaterialTheme.typography.headlineLarge)
                        Text(
                            text = "${uiState.providers.size} provider(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = { onOpenAddProvider(null) },
                        modifier = Modifier.testTag("add_provider_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = viewModel::updateSearchQuery,
                placeholder = { Text("Search Anthropic, OpenAI, Gemini, Ollama…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("providers_search_input")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProviderCatalog.categories.forEach { category ->
                    FilterChip(
                        selected = uiState.selectedCategory == category,
                        onClick = { viewModel.selectCategory(category) },
                        shape = RoundedCornerShape(8.dp),
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        label = { Text(category) },
                        modifier = Modifier.testTag("provider_category_${category.lowercase().replace(" ", "_")}")
                    )
                }
            }

            if (uiState.providers.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.Rounded.Memory,
                        title = "No matching providers",
                        subtitle = "Adjust your search filter or add a new built-in or custom endpoint.",
                        actionLabel = "Add provider",
                        onAction = { onOpenAddProvider(null) }
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uiState.providers, key = { it.id }) { provider ->
                        ProviderCard(
                            provider = provider,
                            keyCount = uiState.keyCounts[provider.id] ?: 0,
                            onClick = { onOpenProvider(provider.id) },
                            onToggleEnabled = { enabled ->
                                viewModel.toggleProviderEnabled(provider, enabled)
                            },
                            onRemove = { removeTarget = provider }
                        )
                    }
                }
            }
        }
    }

    removeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Remove provider?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text("Remove '${target.name}' and delete its ${uiState.keyCounts[target.id] ?: 0} encrypted API key(s) from this device?")
            },
            dismissButton = { TextButton(onClick = { removeTarget = null }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteProvider(target.id)
                        removeTarget = null
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Remove")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderDetailScreen(
    viewModel: ProviderDetailViewModel,
    onBack: () -> Unit,
    onOpenModels: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val provider = uiState.provider
    val preset = provider?.let { ProviderCatalog.findPreset(it.id) }

    var name by remember(provider?.id) { mutableStateOf(provider?.name.orEmpty()) }
    var baseUrl by remember(provider?.id) { mutableStateOf(provider?.baseUrl.orEmpty()) }
    var defaultModel by remember(provider?.id) { mutableStateOf(provider?.defaultModelId.orEmpty()) }
    var customModel by remember(provider?.id) { mutableStateOf(provider?.customModelId.orEmpty()) }
    var customHeaders by remember(provider?.id) { mutableStateOf(provider?.customHeadersJson.orEmpty()) }
    var isEnabled by remember(provider?.id) { mutableStateOf(provider?.isEnabled ?: true) }
    var allowInsecureHttp by remember(provider?.id) { mutableStateOf(provider?.allowInsecureHttp ?: false) }
    var supportsStreaming by remember(provider?.id) { mutableStateOf(provider?.supportsStreaming ?: true) }
    var supportsToolCalling by remember(provider?.id) { mutableStateOf(provider?.supportsToolCalling ?: true) }
    var protocol by remember(provider?.id) {
        mutableStateOf(
            runCatching { ApiProtocol.valueOf(provider?.protocol.orEmpty()) }
                .getOrDefault(ApiProtocol.OPENAI_CHAT_COMPLETIONS)
        )
    }

    LaunchedEffect(provider?.id) {
        if (provider != null) {
            name = provider.name
            baseUrl = provider.baseUrl
            defaultModel = provider.defaultModelId
            customModel = provider.customModelId
            customHeaders = provider.customHeadersJson
            isEnabled = provider.isEnabled
            allowInsecureHttp = provider.allowInsecureHttp
            supportsStreaming = provider.supportsStreaming
            supportsToolCalling = provider.supportsToolCalling
            protocol = runCatching { ApiProtocol.valueOf(provider.protocol) }
                .getOrDefault(ApiProtocol.OPENAI_CHAT_COMPLETIONS)
        }
    }

    var showAddKeyDialog by remember { mutableStateOf(false) }
    var editKeyTarget by remember { mutableStateOf<ApiKeyMetadataEntity?>(null) }
    var deleteKeyTarget by remember { mutableStateOf<ApiKeyMetadataEntity?>(null) }
    var showRemoveProviderDialog by remember { mutableStateOf(false) }

    val availableProtocols = preset?.supportedProtocols ?: if (provider?.isCustom == true) {
        listOf(ApiProtocol.OPENAI_CHAT_COMPLETIONS, ApiProtocol.OPENAI_RESPONSES, ApiProtocol.ANTHROPIC_MESSAGES)
    } else {
        listOf(protocol)
    }
    val endpointCheck = remember(baseUrl, allowInsecureHttp) {
        ProviderValidator.validateEndpoint(baseUrl, allowInsecureHttp)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (provider != null) {
                            ProviderBrandBadge(
                                providerId = provider.id,
                                name = provider.name,
                                isCustom = provider.isCustom,
                                isLocal = provider.isLocal,
                                isEnabled = provider.isEnabled,
                                size = 34.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                        }
                        Column {
                            Text(provider?.name ?: "Provider", style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = provider?.connectionStatus ?: "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (provider != null) {
                        IconButton(
                            onClick = { onOpenModels(provider.id) },
                            modifier = Modifier.testTag("open_provider_models_button")
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = "Manage models")
                        }
                        IconButton(
                            onClick = { showRemoveProviderDialog = true },
                            modifier = Modifier.testTag("delete_provider_button")
                        ) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = "Remove provider",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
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
            uiState.connection?.let { conn ->
                if (conn.diagnosticMessage.isNotBlank()) {
                    item {
                        SettingsCard(title = "Connection diagnostics") {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = conn.diagnosticMessage,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                val meta = listOfNotNull(
                                    conn.latencyMs?.let { "${it}ms latency" },
                                    conn.discoveredModelsCount?.let { "$it models" },
                                    conn.errorType?.let { "Error: $it" }
                                )
                                if (meta.isNotEmpty()) {
                                    Text(
                                        text = meta.joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                conn.lastFallbackNotice?.let { notice ->
                                    Text(
                                        text = notice,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LocalAtonTokens.current.status.warning
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                SettingsCard(title = "Connection & protocol") {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Enable provider", style = MaterialTheme.typography.titleSmall)
                            Switch(checked = isEnabled, onCheckedChange = { isEnabled = it })
                        }
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Provider name") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = baseUrl,
                            onValueChange = { baseUrl = it },
                            label = { Text("API base URL") },
                            isError = baseUrl.isNotBlank() && !endpointCheck.isValid,
                            supportingText = {
                                val msg = endpointCheck.errorMessage ?: endpointCheck.securityWarning
                                if (msg != null) Text(msg)
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            textStyle = AtonMonoTypography.medium,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (baseUrl.trim().lowercase().startsWith("http://") && !endpointCheck.isLocalHost) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Allow insecure HTTP", style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = allowInsecureHttp, onCheckedChange = { allowInsecureHttp = it })
                            }
                        }
                        if (availableProtocols.size > 1) {
                            Text("Protocol", style = MaterialTheme.typography.titleSmall)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                availableProtocols.forEach { p ->
                                    FilterChip(
                                        selected = protocol == p,
                                        onClick = { protocol = p },
                                        shape = RoundedCornerShape(8.dp),
                                        border = null,
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        ),
                                        label = { Text(p.label) }
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Protocol: ${protocol.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedTextField(
                            value = defaultModel,
                            onValueChange = { defaultModel = it },
                            label = { Text("Default model ID") },
                            placeholder = { Text("Exact model ID from provider") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            textStyle = AtonMonoTypography.medium,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = customModel,
                            onValueChange = { customModel = it },
                            label = { Text("Custom model ID (optional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            textStyle = AtonMonoTypography.medium,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = customHeaders,
                            onValueChange = { customHeaders = it },
                            label = { Text("Optional custom headers") },
                            placeholder = { Text("JSON or Key: Value lines") },
                            minLines = 1,
                            maxLines = 3,
                            shape = RoundedCornerShape(12.dp),
                            textStyle = AtonMonoTypography.small,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Streaming responses", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = supportsStreaming, onCheckedChange = { supportsStreaming = it })
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Tool calling", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = supportsToolCalling, onCheckedChange = { supportsToolCalling = it })
                        }
                        if (!provider?.capabilitiesNotes.isNullOrBlank()) {
                            Text(
                                text = provider?.capabilitiesNotes.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SecondaryButton(
                                text = if (uiState.isTesting) "Testing…" else "Test connection",
                                enabled = !uiState.isTesting,
                                onClick = {
                                    viewModel.saveProviderConfig(
                                        name, baseUrl, defaultModel, customModel, customHeaders,
                                        protocol, isEnabled, allowInsecureHttp, supportsStreaming, supportsToolCalling
                                    ) { ok, _ ->
                                        if (ok) viewModel.testConnection()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                testTag = "test_provider_connection_button"
                            )
                            PrimaryButton(
                                text = "Save",
                                onClick = {
                                    viewModel.saveProviderConfig(
                                        name, baseUrl, defaultModel, customModel, customHeaders,
                                        protocol, isEnabled, allowInsecureHttp, supportsStreaming, supportsToolCalling
                                    )
                                },
                                modifier = Modifier.weight(1f),
                                testTag = "save_provider_button"
                            )
                        }

                        if (provider != null) {
                            SecondaryButton(
                                text = "Models & discovery (${uiState.models.size} cached)",
                                onClick = { onOpenModels(provider.id) },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "provider_detail_models_button"
                            )
                        }

                        uiState.testMessage?.let { msg ->
                            val isOk = uiState.testSuccess == true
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
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isOk) LocalAtonTokens.current.status.success else MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionLabel(text = "API keys (Keystore encrypted)")
                    TextButton(
                        onClick = { showAddKeyDialog = true },
                        modifier = Modifier.testTag("add_api_key_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add key")
                    }
                }
            }

            if (uiState.keys.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (provider?.isLocal == true) {
                                "Optional for local servers unless authentication is enabled."
                            } else {
                                "No API keys added yet. Keys are encrypted with Android Keystore AES-256-GCM and sent directly to ${provider?.name ?: "the provider"}."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(uiState.keys, key = { it.id }) { key ->
                    ApiKeyMetadataCard(
                        key = key,
                        isTestingThisKey = uiState.testingKeyId == key.id,
                        onSetDefault = { viewModel.setDefaultKey(key.id) },
                        onToggleEnabled = { viewModel.toggleKey(key, it) },
                        onTestKey = { viewModel.testSingleKey(key) },
                        onEditKey = { editKeyTarget = key },
                        onDeleteKey = { deleteKeyTarget = key }
                    )
                }
            }
        }
    }

    if (showAddKeyDialog) {
        AddApiKeyDialog(
            isFirstKey = uiState.keys.isEmpty(),
            onDismiss = { showAddKeyDialog = false },
            onSave = { label, rawKey, makeDefault ->
                viewModel.addApiKey(label, rawKey, makeDefault)
                showAddKeyDialog = false
            }
        )
    }

    editKeyTarget?.let { target ->
        EditApiKeyDialog(
            key = target,
            onDismiss = { editKeyTarget = null },
            onSave = { label, newSecret ->
                viewModel.updateApiKey(target.id, label, newSecret)
                editKeyTarget = null
            }
        )
    }

    deleteKeyTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteKeyTarget = null },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Delete API key?", style = MaterialTheme.typography.titleLarge) },
            text = { Text("Delete '${target.label}' (${target.maskedPreview}) from encrypted storage?") },
            dismissButton = { TextButton(onClick = { deleteKeyTarget = null }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteKey(target.id)
                        deleteKeyTarget = null
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text("Delete") }
            }
        )
    }

    if (showRemoveProviderDialog && provider != null) {
        AlertDialog(
            onDismissRequest = { showRemoveProviderDialog = false },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Remove ${provider.name}?", style = MaterialTheme.typography.titleLarge) },
            text = { Text("This removes the provider configuration and deletes all associated encrypted API keys.") },
            dismissButton = { TextButton(onClick = { showRemoveProviderDialog = false }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    onClick = {
                        showRemoveProviderDialog = false
                        viewModel.deleteProvider(onBack)
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text("Remove") }
            }
        )
    }
}
