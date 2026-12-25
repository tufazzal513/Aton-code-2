package com.atoncode.app.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.app.data.preferences.UserPreferences
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.ReasoningEffort
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgentSettingsDialog(
    prefs: UserPreferences,
    onDismiss: () -> Unit,
    onSave: (AgentMode, ReasoningEffort, Int) -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    var mode by remember { mutableStateOf(prefs.defaultAgentMode) }
    var effort by remember { mutableStateOf(prefs.reasoningEffort) }
    var contextLimit by remember { mutableFloatStateOf(prefs.contextCompactionLimit.toFloat()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = themeTokens.surface.surfaceHigh,
        title = { Text("Agent settings", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Default mode", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AgentMode.entries.forEach {
                        FilterChip(
                            selected = mode == it,
                            onClick = { mode = it },
                            shape = RoundedCornerShape(8.dp),
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = themeTokens.surface.cardLow,
                                selectedContainerColor = themeTokens.accent.primaryContainer,
                                selectedLabelColor = themeTokens.accent.onPrimaryContainer
                            ),
                            label = { Text(it.label) }
                        )
                    }
                }
                Text("Reasoning effort", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReasoningEffort.entries.forEach {
                        FilterChip(
                            selected = effort == it,
                            onClick = { effort = it },
                            shape = RoundedCornerShape(8.dp),
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = themeTokens.surface.cardLow,
                                selectedContainerColor = themeTokens.accent.primaryContainer,
                                selectedLabelColor = themeTokens.accent.onPrimaryContainer
                            ),
                            label = { Text(it.label) }
                        )
                    }
                }
                Text("Context message window: ${contextLimit.roundToInt()}", style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = contextLimit,
                    onValueChange = { contextLimit = it },
                    valueRange = 8f..80f
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                onClick = {
                    onSave(mode, effort, contextLimit.roundToInt())
                    onDismiss()
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeTokens.fill.primary,
                    contentColor = themeTokens.fill.onPrimary
                ),
            ) { Text("Save") }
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
    val themeTokens = LocalAtonTokens.current
    var selectedProvider by remember { mutableStateOf(currentProviderId) }
    var modelInput by remember { mutableStateOf(currentModelId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = themeTokens.surface.surfaceHigh,
        title = { Text("Default provider & model", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LazyColumn(modifier = Modifier.height(180.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(providers, key = { it.id }) { p ->
                        val selected = p.id == selectedProvider
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    selectedProvider = p.id
                                    if (p.defaultModelId.isNotBlank()) modelInput = p.defaultModelId
                                },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) themeTokens.accent.primaryContainer else themeTokens.surface.cardLow
                        ) {
                            Text(
                                text = p.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (selected) themeTokens.accent.onPrimaryContainer else themeTokens.text.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = modelInput,
                    onValueChange = { modelInput = it },
                    label = { Text("Default model ID") },
                    placeholder = { Text("Exact model ID") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = AtonMonoTypography.medium,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                onClick = {
                    onSave(selectedProvider, modelInput.trim())
                    onDismiss()
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeTokens.fill.primary,
                    contentColor = themeTokens.fill.onPrimary
                ),
            ) { Text("Save") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PermissionsManagerDialog(
    currentPermissionMode: PermissionMode,
    rules: List<PermissionRuleEntity>,
    onUpdatePermissionMode: (PermissionMode) -> Unit,
    onUpdateRule: (PermissionCategory, String, PermissionDecision) -> Unit,
    onDismiss: () -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = themeTokens.surface.surfaceHigh,
        title = { Text("Agent permissions & rules", style = MaterialTheme.typography.titleLarge) },
        text = {
            LazyColumn(
                modifier = Modifier.height(360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = themeTokens.surface.cardLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Default permission mode", style = MaterialTheme.typography.titleSmall)
                            Text(
                                currentPermissionMode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = themeTokens.text.secondary
                            )
                            PermissionMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = currentPermissionMode == mode,
                                    onClick = { onUpdatePermissionMode(mode) },
                                    shape = RoundedCornerShape(8.dp),
                                    border = null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = themeTokens.surface.surface,
                                        selectedContainerColor = themeTokens.accent.primaryContainer,
                                        selectedLabelColor = themeTokens.accent.onPrimaryContainer
                                    ),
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
                        shape = RoundedCornerShape(12.dp),
                        color = themeTokens.surface.cardLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(cat.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                cat.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = themeTokens.text.secondary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                PermissionDecision.entries.forEach { d ->
                                    FilterChip(
                                        selected = currentDecision == d,
                                        onClick = { onUpdateRule(cat, "GLOBAL", d) },
                                        shape = RoundedCornerShape(8.dp),
                                        border = null,
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = themeTokens.surface.surface,
                                            selectedContainerColor = themeTokens.accent.primaryContainer,
                                            selectedLabelColor = themeTokens.accent.onPrimaryContainer
                                        ),
                                        label = { Text(d.label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeTokens.fill.primary,
                    contentColor = themeTokens.fill.onPrimary
                ),
            ) { Text("Done") }
        }
    )
}
