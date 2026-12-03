package com.atoncode.app.feature.providers

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.atoncode.app.core.ai.ProviderCatalog
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.ui.components.AtonTileTint
import com.atoncode.app.core.ui.components.ProviderBrandBadge
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.components.TintedIconTile
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.ConnectionStatus
import com.atoncode.app.domain.model.ProviderPreset
import kotlinx.coroutines.launch

@Composable
fun ConnectedProviderCard(
    provider: ProviderEntity,
    hasKeys: Boolean,
    isFetchingModels: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenKeys: () -> Unit,
    onFetchModels: () -> Unit,
    onOpenModels: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val status = runCatching { ConnectionStatus.valueOf(provider.connectionStatus) }
        .getOrDefault(ConnectionStatus.UNCONFIGURED)
    val typeLabel = if (provider.isCustom) "Custom" else provider.category
    val statusTone = when {
        status == ConnectionStatus.CONNECTED || hasKeys || provider.isLocal -> StatusChipTone.SUCCESS
        status == ConnectionStatus.RATE_LIMITED || status == ConnectionStatus.QUOTA_EXCEEDED -> StatusChipTone.WARNING
        status == ConnectionStatus.UNCONFIGURED -> StatusChipTone.NEUTRAL
        else -> StatusChipTone.ERROR
    }
    val statusLabel = when {
        status == ConnectionStatus.CONNECTED || hasKeys || provider.isLocal -> "Ready"
        status == ConnectionStatus.RATE_LIMITED || status == ConnectionStatus.QUOTA_EXCEEDED -> "Limited"
        status == ConnectionStatus.UNCONFIGURED -> "Needs key"
        else -> status.label
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("connected_provider_card_${provider.id}"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProviderBrandBadge(
                    providerId = provider.id,
                    name = provider.name,
                    isCustom = provider.isCustom,
                    isLocal = provider.isLocal,
                    isEnabled = provider.isEnabled,
                    size = 38.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = provider.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        StatusChip(
                            text = statusLabel,
                            tone = statusTone,
                            showDot = statusTone == StatusChipTone.SUCCESS
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "$typeLabel · ${provider.baseUrl}",
                        style = AtonMonoTypography.small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("edit_provider_btn_${provider.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit ${provider.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("delete_provider_btn_${provider.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete ${provider.name}",
                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.88f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Switch(
                    checked = provider.isEnabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("provider_switch_${provider.id}")
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (provider.isEnabled) "Active" else "Off",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (provider.isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onOpenKeys,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("provider_keys_btn_${provider.id}")
                ) {
                    Text(
                        text = "Keys",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                TextButton(
                    onClick = onOpenModels,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("provider_models_btn_${provider.id}")
                ) {
                    Text(
                        text = "Models",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                TextButton(
                    onClick = onFetchModels,
                    enabled = !isFetchingModels,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("provider_fetch_models_btn_${provider.id}")
                ) {
                    if (isFetchingModels) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Fetch models",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChooseProviderBottomSheet(
    onSelectPreset: (ProviderPreset) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val presets = remember(query) {
        val base = ProviderCatalog.allPresets.filter { !it.isCustom }
            .sortedBy { it.name.lowercase() }
        val q = query.trim().lowercase()
        if (q.isEmpty()) base else base.filter {
            it.name.lowercase().contains(q) || it.id.lowercase().contains(q)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "Choose provider",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search providers") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("choose_provider_search_input")
            )
            Spacer(modifier = Modifier.height(12.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
            ) {
                items(presets, key = { it.id }) { preset ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectPreset(preset) }
                            .padding(vertical = 12.dp)
                            .testTag("choose_provider_item_${preset.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ProviderBrandBadge(
                            providerId = preset.id,
                            name = preset.name,
                            isCustom = preset.isCustom,
                            isLocal = preset.isLocal,
                            size = 36.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = preset.id,
                                style = AtonMonoTypography.small,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomProviderDialog(
    editingProvider: ProviderEntity? = null,
    initialPreset: ProviderPreset? = null,
    initialModelIdsCsv: String = "",
    onDiscoverModels: suspend (
        baseUrl: String,
        protocol: ApiProtocol,
        rawApiKey: String,
        allowInsecureHttp: Boolean
    ) -> Result<List<String>>,
    onSave: (
        existingId: String?,
        presetId: String?,
        name: String,
        baseUrl: String,
        protocol: ApiProtocol,
        modelIdsCsv: String,
        rawApiKey: String,
        allowInsecureHttp: Boolean
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var name by remember(editingProvider?.id, initialPreset?.id) {
        mutableStateOf(editingProvider?.name ?: initialPreset?.name.orEmpty())
    }
    var baseUrl by remember(editingProvider?.id, initialPreset?.id) {
        mutableStateOf(editingProvider?.baseUrl ?: initialPreset?.baseUrl.orEmpty())
    }
    var modelIdsCsv by remember(editingProvider?.id, initialPreset?.id, initialModelIdsCsv) {
        val defaultExisting = editingProvider?.let {
            listOf(it.customModelId, it.defaultModelId).firstOrNull { m -> m.isNotBlank() }.orEmpty()
        }.orEmpty()
        mutableStateOf(initialModelIdsCsv.ifBlank { defaultExisting })
    }
    var apiKey by remember(editingProvider?.id, initialPreset?.id) { mutableStateOf("") }
    var hideKey by remember { mutableStateOf(false) }

    val initialProtocol = remember(editingProvider?.id, initialPreset?.id) {
        val pStr = editingProvider?.protocol ?: initialPreset?.protocol?.name
        pStr?.let { runCatching { ApiProtocol.valueOf(it) }.getOrNull() }
            ?: ApiProtocol.OPENAI_CHAT_COMPLETIONS
    }
    var apiStyle by remember(editingProvider?.id, initialPreset?.id) {
        mutableStateOf(
            if (initialProtocol == ApiProtocol.ANTHROPIC_MESSAGES) {
                ApiProtocol.ANTHROPIC_MESSAGES
            } else {
                ApiProtocol.OPENAI_CHAT_COMPLETIONS
            }
        )
    }
    var useOllamaProtocol by remember(editingProvider?.id, initialPreset?.id) {
        mutableStateOf(initialProtocol == ApiProtocol.OLLAMA_LOCAL)
    }
    var useGeminiProtocol by remember(editingProvider?.id, initialPreset?.id) {
        mutableStateOf(initialProtocol == ApiProtocol.GOOGLE_GEMINI)
    }

    var isFetching by remember { mutableStateOf(false) }
    var fetchStatus by remember { mutableStateOf<String?>(null) }
    var fetchError by remember { mutableStateOf(false) }

    val effectiveProtocol = when {
        useGeminiProtocol -> ApiProtocol.GOOGLE_GEMINI
        useOllamaProtocol && apiStyle != ApiProtocol.ANTHROPIC_MESSAGES && !baseUrl.trim().endsWith("/v1") ->
            ApiProtocol.OLLAMA_LOCAL
        else -> apiStyle
    }
    val allowInsecureHttp = baseUrl.trim().startsWith("http://", ignoreCase = true)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                Text(
                    text = when {
                        editingProvider != null -> "Edit provider"
                        initialPreset != null -> "Add ${initialPreset.name}"
                        else -> "Custom provider"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (editingProvider == null && initialPreset == null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = useOllamaProtocol && name.equals("Ollama", ignoreCase = true),
                            onClick = {
                                name = "Ollama"
                                baseUrl = "http://127.0.0.1:11434"
                                apiStyle = ApiProtocol.OPENAI_CHAT_COMPLETIONS
                                useOllamaProtocol = true
                                useGeminiProtocol = false
                                fetchStatus = null
                            },
                            shape = RoundedCornerShape(8.dp),
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            label = { Text("Ollama") }
                        )
                        FilterChip(
                            selected = name.equals("LM Studio", ignoreCase = true),
                            onClick = {
                                name = "LM Studio"
                                baseUrl = "http://127.0.0.1:1234/v1"
                                apiStyle = ApiProtocol.OPENAI_CHAT_COMPLETIONS
                                useOllamaProtocol = false
                                useGeminiProtocol = false
                                fetchStatus = null
                            },
                            shape = RoundedCornerShape(8.dp),
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            label = { Text("LM Studio") }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_provider_name_input")
                )

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = {
                        baseUrl = it
                        fetchStatus = null
                    },
                    label = { Text("Base URL") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = AtonMonoTypography.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_provider_url_input")
                )

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = modelIdsCsv,
                    onValueChange = { modelIdsCsv = it },
                    label = { Text("Model IDs (comma separated)") },
                    minLines = 1,
                    maxLines = 6,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = AtonMonoTypography.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_provider_models_input")
                )

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = {
                        Text(
                            if (editingProvider != null) "Add API key (optional)" else "API key (optional)"
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = AtonMonoTypography.small,
                    visualTransformation = if (hideKey) PasswordVisualTransformation() else VisualTransformation.None,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_provider_key_input")
                )

                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { hideKey = !hideKey }) {
                        Text(if (hideKey) "Show" else "Hide")
                    }
                    TextButton(onClick = {
                        val pasted = clipboard.getText()?.text?.trim().orEmpty()
                        if (pasted.isNotEmpty()) apiKey = pasted
                    }) {
                        Text("Paste")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        enabled = baseUrl.isNotBlank() && !isFetching,
                        onClick = {
                            scope.launch {
                                isFetching = true
                                fetchStatus = null
                                fetchError = false
                                onDiscoverModels(baseUrl, effectiveProtocol, apiKey, allowInsecureHttp).fold(
                                    onSuccess = { discovered ->
                                        isFetching = false
                                        if (discovered.isNotEmpty()) {
                                            modelIdsCsv = discovered.joinToString(", ")
                                        }
                                        fetchStatus = "${discovered.size} models found"
                                        fetchError = false
                                    },
                                    onFailure = { err ->
                                        isFetching = false
                                        fetchStatus = err.message ?: "Could not fetch models"
                                        fetchError = true
                                    }
                                )
                            }
                        },
                        modifier = Modifier.testTag("custom_provider_fetch_models_btn")
                    ) {
                        if (isFetching) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text("Fetch models")
                    }
                    if (!fetchStatus.isNullOrBlank()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = fetchStatus.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (fetchError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (!useGeminiProtocol) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "API style",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val openAiSelected = apiStyle == ApiProtocol.OPENAI_CHAT_COMPLETIONS
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (openAiSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        apiStyle = ApiProtocol.OPENAI_CHAT_COMPLETIONS
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    if (openAiSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                    }
                                    Text(
                                        text = "OpenAI-compatible",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (openAiSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (!openAiSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        apiStyle = ApiProtocol.ANTHROPIC_MESSAGES
                                        useOllamaProtocol = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    if (!openAiSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                    }
                                    Text(
                                        text = "Anthropic",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (!openAiSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        enabled = name.isNotBlank() && baseUrl.isNotBlank(),
                        onClick = {
                            onSave(
                                editingProvider?.id,
                                initialPreset?.id,
                                name.trim(),
                                baseUrl.trim(),
                                effectiveProtocol,
                                modelIdsCsv,
                                apiKey.trim(),
                                allowInsecureHttp
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("custom_provider_save_btn")
                    ) {
                        Text(if (editingProvider != null) "Save" else "Add")
                    }
                }
            }
        }
    }
}

@Composable
fun ProviderKeysDialog(
    provider: ProviderEntity,
    keys: List<ApiKeyMetadataEntity>,
    onAddKey: (String) -> Unit,
    onDeleteKey: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var newKeyInput by remember { mutableStateOf("") }
    var showNewKey by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TintedIconTile(
                        icon = Icons.Rounded.Lock,
                        tint = AtonTileTint.BLUE
                    )
                    Text(
                        text = provider.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "The key at the top is used first. When its credit / limit is finished, the app flags it and switches to the next key automatically. The flag clears by itself the next day.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (keys.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(keys, key = { _, k -> k.id }) { idx, key ->
                            val now = System.currentTimeMillis()
                            val isFlagged = key.cooldownUntilMs > now ||
                                key.connectionStatus == ConnectionStatus.RATE_LIMITED.name ||
                                key.connectionStatus == ConnectionStatus.QUOTA_EXCEEDED.name
                            val isInvalid = key.connectionStatus == ConnectionStatus.INVALID_API_KEY.name ||
                                key.connectionStatus == ConnectionStatus.ERROR.name

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "${idx + 1}. ${key.maskedPreview}",
                                            style = AtonMonoTypography.medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        StatusChip(
                                            text = when {
                                                isFlagged -> "Limit flagged"
                                                isInvalid -> key.lastError ?: "Error"
                                                else -> "Ready"
                                            },
                                            tone = when {
                                                isFlagged -> StatusChipTone.WARNING
                                                isInvalid -> StatusChipTone.ERROR
                                                else -> StatusChipTone.SUCCESS
                                            }
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteKey(key.id) },
                                        modifier = Modifier
                                            .size(44.dp)
                                            .testTag("dialog_delete_key_${key.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = "Delete key ${idx + 1}",
                                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.88f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = newKeyInput,
                    onValueChange = { newKeyInput = it },
                    label = { Text("New API key") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = AtonMonoTypography.small,
                    visualTransformation = if (showNewKey) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("provider_keys_new_input")
                )

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { showNewKey = !showNewKey }) {
                            Text(if (showNewKey) "Hide" else "Show")
                        }
                        TextButton(onClick = {
                            val pasted = clipboard.getText()?.text?.trim().orEmpty()
                            if (pasted.isNotEmpty()) newKeyInput = pasted
                        }) {
                            Text("Paste")
                        }
                    }
                    Button(
                        enabled = newKeyInput.isNotBlank(),
                        onClick = {
                            val trimmed = newKeyInput.trim()
                            if (trimmed.isNotEmpty()) {
                                onAddKey(trimmed)
                                newKeyInput = ""
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.testTag("provider_keys_add_btn")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add key")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("provider_keys_done_btn")
                    ) {
                        Text("Done")
                    }
                }
            }
        }
    }
}

data class FallbackModelChoice(
    val providerId: String,
    val providerName: String,
    val modelId: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChooseFallbackModelBottomSheet(
    choices: List<FallbackModelChoice>,
    onSelect: (FallbackModelChoice) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val filtered = remember(choices, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) choices else choices.filter {
            it.modelId.lowercase().contains(q) || it.providerName.lowercase().contains(q)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "Choose fallback model",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search models") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("choose_fallback_search_input")
            )
            Spacer(modifier = Modifier.height(12.dp))
            if (filtered.isEmpty()) {
                Text(
                    text = "No models available yet. Add a provider and tap \"Fetch models\" first.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 440.dp)
                ) {
                    items(filtered, key = { "${it.providerId}_${it.modelId}" }) { choice ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(choice) }
                                .padding(vertical = 12.dp)
                                .testTag("fallback_choice_${choice.providerId}_${choice.modelId}")
                        ) {
                            Text(
                                text = choice.modelId,
                                style = AtonMonoTypography.medium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = choice.providerName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        }
    }
}
