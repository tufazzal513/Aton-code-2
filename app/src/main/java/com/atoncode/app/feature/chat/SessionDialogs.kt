package com.atoncode.app.feature.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.font.FontWeight
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.ContextStrategy
import com.atoncode.app.domain.model.PermissionMode
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentModePickerDialog(
    currentMode: AgentMode,
    onSelectMode: (AgentMode) -> Unit,
    onDismiss: () -> Unit
) {
    var agentSearch by remember { mutableStateOf("") }
    val modes = listOf(
        AgentMode.BUILD to ("Build" to "Full access agent for development work"),
        AgentMode.PLAN to ("Plan" to "Read-only agent for exploring the codebase and planning")
    )
    val filtered = modes.filter { (_, textPair) ->
        agentSearch.isBlank() ||
            textPair.first.contains(agentSearch, ignoreCase = true) ||
            textPair.second.contains(agentSearch, ignoreCase = true)
    }

    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Choose agent",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            OutlinedTextField(
                value = agentSearch,
                onValueChange = { agentSearch = it },
                placeholder = { Text("Search…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("choose_agent_search_input")
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                filtered.forEach { (mode, pair) ->
                    val (title, subtitle) = pair
                    val selected = mode == currentMode
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSelectMode(mode)
                                onDismiss()
                            }
                            .padding(vertical = 12.dp, horizontal = 6.dp)
                            .testTag("choose_agent_${mode.name.lowercase()}")
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CopyFromProjectChatDialog(
    initialSourceFolder: String = "",
    onDismiss: () -> Unit,
    onStart: (sourceFolder: String, whatToCopy: String) -> Unit
) {
    var sourceFolder by remember { mutableStateOf(initialSourceFolder) }
    var whatToCopy by remember { mutableStateOf("") }

    val sourcePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val docId = runCatching { android.provider.DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
            sourceFolder = if (!docId.isNullOrBlank()) {
                if (docId.startsWith("primary:")) "/storage/emulated/0/${docId.removePrefix("primary:")}" else docId
            } else {
                uri.lastPathSegment?.substringAfterLast(':')?.let { "/storage/emulated/0/$it" } ?: uri.toString()
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Copy from another project",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                androidx.compose.material3.FilledTonalButton(
                    onClick = { sourcePicker.launch(null) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Choose source project")
                }

                OutlinedTextField(
                    value = sourceFolder,
                    onValueChange = { sourceFolder = it },
                    label = { Text("Source project folder") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = whatToCopy,
                    onValueChange = { whatToCopy = it },
                    label = { Text("What to copy (empty = everything)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "The agent studies this project (read-only), then rebuilds the features, UI and logic inside the current project, following the current project's structure, naming, theme and dependencies.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            TextButton(
                onClick = { onStart(sourceFolder.trim(), whatToCopy.trim()) },
                enabled = sourceFolder.isNotBlank()
            ) {
                Text("Start", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            }
        }
    )
}


@Composable
fun ProviderModelPickerDialog(
    providers: List<ProviderEntity>,
    apiKeys: List<ApiKeyMetadataEntity>,
    models: List<ModelEntity>,
    initialProviderId: String,
    initialModelId: String,
    initialPreferredKeyId: String?,
    onOpenModels: (String) -> Unit,
    onApply: (providerId: String, modelId: String, preferredApiKeyId: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val safeInitialProvider = remember(providers, initialProviderId) {
        providers.firstOrNull { it.id == initialProviderId }?.id
            ?: providers.firstOrNull()?.id.orEmpty()
    }
    var selectedProviderId by remember(safeInitialProvider) { mutableStateOf(safeInitialProvider) }
    var customModelInput by remember { mutableStateOf(initialModelId) }
    var selectedKeyId by remember { mutableStateOf(initialPreferredKeyId) }

    val providerKeys = remember(apiKeys, selectedProviderId) {
        apiKeys.filter { it.providerId == selectedProviderId && it.isEnabled }
    }
    val providerModels = remember(models, selectedProviderId) {
        models.filter { it.providerId == selectedProviderId }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Provider, Key & Model") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (providers.isEmpty()) {
                    Text(
                        text = "No enabled providers configured. Add and enable a provider in Settings first.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(providers, key = { it.id }) { p ->
                            val isSelected = p.id == selectedProviderId
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedProviderId = p.id
                                        selectedKeyId = null
                                        val fallbackModel = p.customModelId.ifBlank { p.defaultModelId }
                                        if (fallbackModel.isNotBlank()) {
                                            customModelInput = fallbackModel
                                        }
                                    },
                                shape = MaterialTheme.shapes.small,
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(p.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        p.connectionStatus,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (providerKeys.isNotEmpty()) {
                        Text("API Key Selection", style = MaterialTheme.typography.titleSmall)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = selectedKeyId == null,
                                onClick = { selectedKeyId = null },
                                label = { Text("Auto / Default") }
                            )
                            providerKeys.forEach { k ->
                                FilterChip(
                                    selected = selectedKeyId == k.id,
                                    onClick = { selectedKeyId = k.id },
                                    label = { Text("${k.label} (${k.maskedPreview})") }
                                )
                            }
                        }
                    }

                    if (providerModels.isNotEmpty()) {
                        Text("Available Models", style = MaterialTheme.typography.titleSmall)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            providerModels.take(12).forEach { m ->
                                FilterChip(
                                    selected = customModelInput == m.modelId,
                                    onClick = { customModelInput = m.modelId },
                                    label = { Text(m.modelId) }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = customModelInput,
                        onValueChange = { customModelInput = it },
                        label = { Text("Model ID") },
                        placeholder = { Text("Enter exact provider model ID") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("session_model_input")
                    )
                }
            }
        },
        dismissButton = {
            Row {
                if (selectedProviderId.isNotBlank()) {
                    TextButton(
                        onClick = {
                            onDismiss()
                            onOpenModels(selectedProviderId)
                        }
                    ) { Text("Discover") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onApply(selectedProviderId, customModelInput.trim(), selectedKeyId)
                    onDismiss()
                },
                enabled = selectedProviderId.isNotBlank() && customModelInput.isNotBlank(),
                modifier = Modifier.testTag("apply_session_model_button")
            ) { Text("Apply") }
        }
    )
}

@Composable
fun ChatContextDialog(
    currentStrategy: ContextStrategy,
    currentLimit: Int,
    currentMaxOutputTokens: Int = 1024,
    currentTemperature: Float = 0.2f,
    knownContextWindow: Int?,
    totalMessages: Int,
    isSummarizing: Boolean,
    onSetStrategy: (ContextStrategy) -> Unit,
    onSetLimit: (Int) -> Unit,
    onSetMaxOutputTokens: (Int) -> Unit = {},
    onSetTemperature: (Float) -> Unit = {},
    onSummarizeOlder: () -> Unit,
    onDismiss: () -> Unit
) {
    var sliderVal by remember(currentLimit) { mutableFloatStateOf(currentLimit.toFloat()) }
    var tempVal by remember(currentTemperature) { mutableFloatStateOf(currentTemperature.coerceIn(0.0f, 1.5f)) }
    var maxTokensVal by remember(currentMaxOutputTokens) { mutableFloatStateOf(currentMaxOutputTokens.coerceIn(0, 8192).toFloat()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Conversation Context") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (knownContextWindow != null) {
                        "Model context window: $knownContextWindow tokens · History: $totalMessages messages"
                    } else {
                        "Model context window: not reported by provider · History: $totalMessages messages"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text("Context Strategy", style = MaterialTheme.typography.titleSmall)
                ContextStrategy.entries.forEach { strategy ->
                    val selected = strategy == currentStrategy
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSetStrategy(strategy) },
                        shape = MaterialTheme.shapes.small,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else LocalAtonColors.current.subtleBorder
                        )
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(strategy.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                strategy.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Column {
                    Text(
                        text = "Max recent messages sent: ${sliderVal.roundToInt()}",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Slider(
                        value = sliderVal,
                        onValueChange = { sliderVal = it },
                        onValueChangeFinished = { onSetLimit(sliderVal.roundToInt()) },
                        valueRange = 4f..60f
                    )
                }

                Column {
                    Text(
                        text = "Temperature (OpenAI-compatible): ${String.format(Locale.US, "%.2f", tempVal)}",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Slider(
                        value = tempVal,
                        onValueChange = { raw ->
                            tempVal = ((raw / 0.05f).roundToInt() * 0.05f).coerceIn(0.0f, 1.5f)
                        },
                        onValueChangeFinished = {
                            onSetTemperature(tempVal.coerceIn(0.0f, 1.5f))
                        },
                        valueRange = 0.0f..1.5f,
                        steps = 29,
                        modifier = Modifier.testTag("context_temperature_slider")
                    )
                }

                Column {
                    val snappedTokens = ((maxTokensVal / 128f).roundToInt() * 128).coerceIn(0, 8192)
                    Text(
                        text = if (snappedTokens == 0) {
                            "Max output tokens: Server default (0)"
                        } else {
                            "Max output tokens: $snappedTokens"
                        },
                        style = MaterialTheme.typography.titleSmall
                    )
                    Slider(
                        value = maxTokensVal,
                        onValueChange = { raw ->
                            maxTokensVal = ((raw / 128f).roundToInt() * 128).coerceIn(0, 8192).toFloat()
                        },
                        onValueChangeFinished = {
                            val snapped = ((maxTokensVal / 128f).roundToInt() * 128).coerceIn(0, 8192)
                            onSetMaxOutputTokens(snapped)
                        },
                        valueRange = 0f..8192f,
                        steps = 63,
                        modifier = Modifier.testTag("context_max_tokens_slider")
                    )
                    Text(
                        text = "Applies to OpenAI-compatible providers. Set 0 for server default.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (totalMessages > 6) {
                    OutlinedButton(
                        onClick = onSummarizeOlder,
                        enabled = !isSummarizing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("summarize_context_button")
                    ) {
                        if (isSummarizing) {
                            CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp).size(16.dp), strokeWidth = 2.dp)
                            Text("Summarizing via AI…")
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                            Text("Summarize Earlier Turns")
                        }
                    }
                    Text(
                        text = "Uses your active AI provider to create a summary note without deleting history.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
fun PermissionModePickerDialog(
    currentMode: PermissionMode,
    onSelectMode: (PermissionMode) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Permission Mode") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PermissionMode.entries.forEach { mode ->
                    val selected = mode == currentMode
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectMode(mode)
                                onDismiss()
                            }
                            .testTag("permission_mode_option_${mode.name.lowercase()}"),
                        shape = MaterialTheme.shapes.medium,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else LocalAtonColors.current.subtleBorder
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(mode.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                mode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun SelectTextDialog(
    text: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select text") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                SelectionContainer {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
fun EditMessageDialog(
    initialText: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var draft by remember(initialText) { mutableStateOf(initialText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit message") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_message_input")
                )
                Text(
                    text = "Saving re-runs from this message and removes replies after it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmed = draft.trim()
                    if (trimmed.isNotEmpty()) {
                        onSave(trimmed)
                        onDismiss()
                    }
                },
                enabled = draft.isNotBlank(),
                modifier = Modifier.testTag("save_edited_message_button")
            ) {
                Text("Save & Send", fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
