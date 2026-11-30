package com.atoncode.app.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.database.CustomCommandEntity
import com.atoncode.app.core.database.McpServerEntity
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SkillEntity
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.data.preferences.UserPreferences
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.ReasoningEffort
import com.atoncode.app.domain.model.TerminalApprovalMode
import kotlin.math.roundToInt

@Composable
fun AgentSettingsDialog(
    prefs: UserPreferences,
    onDismiss: () -> Unit,
    onSave: (AgentMode, ReasoningEffort, Int, Int) -> Unit
) {
    var mode by remember { mutableStateOf(prefs.defaultAgentMode) }
    var effort by remember { mutableStateOf(prefs.reasoningEffort) }
    var iterations by remember { mutableFloatStateOf(prefs.maxAgentIterations.toFloat()) }
    var contextLimit by remember { mutableFloatStateOf(prefs.contextCompactionLimit.toFloat()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Agent Settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Default Mode", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AgentMode.entries.forEach {
                        FilterChip(
                            selected = mode == it,
                            onClick = { mode = it },
                            label = { Text(it.label) }
                        )
                    }
                }
                Text("Reasoning Effort", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReasoningEffort.entries.forEach {
                        FilterChip(
                            selected = effort == it,
                            onClick = { effort = it },
                            label = { Text(it.label) }
                        )
                    }
                }
                Text("Max Iterations: ${iterations.roundToInt()}", style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = iterations,
                    onValueChange = { iterations = it },
                    valueRange = 3f..50f
                )
                Text("Context Message Window: ${contextLimit.roundToInt()}", style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = contextLimit,
                    onValueChange = { contextLimit = it },
                    valueRange = 8f..80f
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            TextButton(onClick = {
                onSave(mode, effort, iterations.roundToInt(), contextLimit.roundToInt())
                onDismiss()
            }) { Text("Save") }
        }
    )
}

@Composable
fun DefaultModelDialog(
    providers: List<ProviderEntity>,
    currentProviderId: String,
    currentModelId: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var selectedProvider by remember { mutableStateOf(currentProviderId) }
    var modelInput by remember { mutableStateOf(currentModelId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Default Provider & Model") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LazyColumn(modifier = Modifier.height(180.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(providers, key = { it.id }) { p ->
                        val selected = p.id == selectedProvider
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedProvider = p.id
                                    if (p.defaultModelId.isNotBlank()) modelInput = p.defaultModelId
                                },
                            shape = MaterialTheme.shapes.small,
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = p.name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = modelInput,
                    onValueChange = { modelInput = it },
                    label = { Text("Default Model ID") },
                    placeholder = { Text("Exact model ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            TextButton(onClick = {
                onSave(selectedProvider, modelInput.trim())
                onDismiss()
            }) { Text("Save") }
        }
    )
}

@Composable
fun PermissionsManagerDialog(
    currentPermissionMode: PermissionMode,
    rules: List<PermissionRuleEntity>,
    onUpdatePermissionMode: (PermissionMode) -> Unit,
    onUpdateRule: (PermissionCategory, String, PermissionDecision) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Agent Permissions & Rules") },
        text = {
            LazyColumn(
                modifier = Modifier.height(360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Default Permission Mode", style = MaterialTheme.typography.titleSmall)
                            Text(
                                currentPermissionMode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            PermissionMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = currentPermissionMode == mode,
                                    onClick = { onUpdatePermissionMode(mode) },
                                    label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }
                items(PermissionCategory.entries) { cat ->
                    val existing = rules.firstOrNull { it.scope == "GLOBAL" && it.category == cat.name }
                    val currentDecision = runCatching {
                        PermissionDecision.valueOf(existing?.decision ?: PermissionDecision.ALLOW_ONCE.name)
                    }.getOrDefault(PermissionDecision.ALLOW_ONCE)

                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(cat.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                cat.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                PermissionDecision.entries.forEach { d ->
                                    FilterChip(
                                        selected = currentDecision == d,
                                        onClick = { onUpdateRule(cat, "GLOBAL", d) },
                                        label = { Text(d.label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
fun TerminalSettingsDialog(
    prefs: UserPreferences,
    defaultWorkspacePath: String,
    onSave: (
        defaultWorkingDir: String,
        approvalMode: TerminalApprovalMode,
        timeoutSeconds: Int,
        outputLineLimit: Int,
        fontSizeSp: Int,
        historyEnabled: Boolean,
        autoScroll: Boolean
    ) -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit
) {
    var workingDir by remember { mutableStateOf(prefs.terminalDefaultWorkingDir) }
    var approvalMode by remember { mutableStateOf(prefs.terminalApprovalMode) }
    var timeoutSeconds by remember { mutableFloatStateOf(prefs.terminalTimeoutSeconds.toFloat()) }
    var outputLineLimit by remember { mutableFloatStateOf(prefs.terminalOutputLineLimit.toFloat()) }
    var fontSizeSp by remember { mutableFloatStateOf(prefs.terminalFontSizeSp.toFloat()) }
    var historyEnabled by remember { mutableStateOf(prefs.terminalHistoryEnabled) }
    var autoScroll by remember { mutableStateOf(prefs.terminalAutoScroll) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Terminal Settings") },
        text = {
            LazyColumn(
                modifier = Modifier.height(380.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    OutlinedTextField(
                        value = workingDir,
                        onValueChange = { workingDir = it },
                        label = { Text("Default Working Directory (optional)") },
                        placeholder = { Text(defaultWorkspacePath) },
                        supportingText = { Text("Leave blank to use the app sandbox terminal workspace.") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    Text("Command Approval Policy", style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        approvalMode.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        TerminalApprovalMode.entries.forEach { mode ->
                            FilterChip(
                                selected = approvalMode == mode,
                                onClick = { approvalMode = mode },
                                label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
                item {
                    Text(
                        "Command Timeout: ${timeoutSeconds.roundToInt()}s",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Slider(
                        value = timeoutSeconds,
                        onValueChange = { timeoutSeconds = it },
                        valueRange = 5f..300f
                    )
                }
                item {
                    Text(
                        "Output Line Limit: ${outputLineLimit.roundToInt()} lines",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Slider(
                        value = outputLineLimit,
                        onValueChange = { outputLineLimit = it },
                        valueRange = 100f..5000f
                    )
                }
                item {
                    Text(
                        "Terminal Font Size: ${fontSizeSp.roundToInt()}sp",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Slider(
                        value = fontSizeSp,
                        onValueChange = { fontSizeSp = it },
                        valueRange = 10f..22f
                    )
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Save Command History", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Persist redacted command history in Room",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = historyEnabled, onCheckedChange = { historyEnabled = it })
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Scroll Output", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Follow newest lines automatically",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = autoScroll, onCheckedChange = { autoScroll = it })
                    }
                }
                item {
                    TextButton(
                        onClick = {
                            onResetDefaults()
                            onDismiss()
                        }
                    ) {
                        Text("Reset Terminal Defaults", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        workingDir,
                        approvalMode,
                        timeoutSeconds.roundToInt(),
                        outputLineLimit.roundToInt(),
                        fontSizeSp.roundToInt(),
                        historyEnabled,
                        autoScroll
                    )
                    onDismiss()
                }
            ) { Text("Save") }
        }
    )
}

