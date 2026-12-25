package com.atoncode.app.feature.settings

/*
 * AI-category settings cards (Step 4, part E4).
 *
 * Moved out of SettingsExtrasComponents.kt by line range; the bodies are
 * byte-for-byte the old ones — same composable names, same parameters, same
 * defaults, same test tags. Only the file changed.
 *
 * ReasoningEffortCard, McpServersSectionCard and AddMcpServerSimpleDialog
 * (reasoning tab) and SkillsSectionCard and SkillSimpleDialog (skills tab).
 */

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.database.McpServerEntity
import com.atoncode.app.core.database.SkillEntity
import com.atoncode.app.core.files.ProjectConfigLoader
import com.atoncode.app.core.mcp.McpConnectionState
import com.atoncode.app.core.mcp.McpRuntimeSnapshot
import com.atoncode.app.core.ui.components.AtonTileTint
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.components.TintedIconTile
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.app.domain.model.AiResponseLanguage
import com.atoncode.app.domain.model.ContextStrategy
import com.atoncode.app.domain.model.ReasoningEffort
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ReasoningEffortCard(
    currentEffort: ReasoningEffort,
    onSelectEffort: (ReasoningEffort) -> Unit,
    maxOutputTokens: Int = 1024,
    onMaxOutputTokensChange: (Int) -> Unit = {},
    temperature: Float = 0.2f,
    onTemperatureChange: (Float) -> Unit = {},
    contextLimit: Int = 12,
    onContextLimitChange: (Int) -> Unit = {},
    contextStrategy: ContextStrategy = ContextStrategy.SLIDING_WINDOW,
    onContextStrategyChange: (ContextStrategy) -> Unit = {},
    aiResponseLanguage: AiResponseLanguage = AiResponseLanguage.AUTO,
    onAiResponseLanguageChange: (AiResponseLanguage) -> Unit = {}
) {
    val themeTokens = LocalAtonTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = LocalAtonTokens.current.surface.surface
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TintedIconTile(
                        icon = Icons.Rounded.AutoAwesome,
                        tint = AtonTileTint.PURPLE
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Reasoning",
                            style = MaterialTheme.typography.titleMedium,
                            color = LocalAtonTokens.current.text.primary
                        )
                        Text(
                            text = "Effort, output tokens, temperature, context",
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalAtonTokens.current.text.secondary
                        )
                    }
                }
                Text(
                    text = "Reasoning effort (default)",
                    style = MaterialTheme.typography.titleSmall,
                    color = LocalAtonTokens.current.text.primary
                )
                SegmentedPillSelector(
                    options = ReasoningEffort.entries,
                    selectedOption = currentEffort,
                    labelFor = { it.label },
                    onSelect = onSelectEffort,
                    testTagPrefix = "reasoning_effort"
                )
                Text(
                    text = "Applies to reasoning models only (GPT-5/o-series, Gemini, Claude extended thinking). Use /effort low|medium|high in chat to change it for that session only.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalAtonTokens.current.text.secondary
                )

                HorizontalDivider(color = themeTokens.line.border.copy(alpha = 0.6f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Max output tokens",
                        style = MaterialTheme.typography.titleSmall,
                        color = LocalAtonTokens.current.text.primary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (maxOutputTokens <= 0) "Auto" else "$maxOutputTokens",
                        style = AtonMonoTypography.medium.copy(fontWeight = FontWeight.SemiBold),
                        color = LocalAtonTokens.current.accent.accentText
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(512, 1024, 2048, 4096, 8192).forEach { preset ->
                        FilterChip(
                            selected = maxOutputTokens == preset,
                            onClick = { onMaxOutputTokensChange(preset) },
                            shape = RoundedCornerShape(8.dp),
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = LocalAtonTokens.current.surface.surface,
                                selectedContainerColor = LocalAtonTokens.current.accent.primaryContainer,
                                selectedLabelColor = LocalAtonTokens.current.accent.onPrimaryContainer
                            ),
                            label = {
                                Text(
                                    text = "$preset",
                                    style = AtonMonoTypography.small
                                )
                            },
                            modifier = Modifier.testTag("settings_max_tokens_$preset")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Temperature",
                        style = MaterialTheme.typography.titleSmall,
                        color = LocalAtonTokens.current.text.primary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f", temperature),
                        style = AtonMonoTypography.medium.copy(fontWeight = FontWeight.SemiBold),
                        color = LocalAtonTokens.current.accent.accentText
                    )
                }
                Slider(
                    value = temperature.coerceIn(0f, 1.5f),
                    onValueChange = { raw ->
                        val snapped = (raw * 10f).roundToInt() / 10f
                        onTemperatureChange(snapped)
                    },
                    valueRange = 0f..1.5f,
                    steps = 14,
                    modifier = Modifier.testTag("settings_temperature_slider")
                )

                HorizontalDivider(color = themeTokens.line.border.copy(alpha = 0.6f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Conversation context",
                        style = MaterialTheme.typography.titleSmall,
                        color = LocalAtonTokens.current.text.primary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "$contextLimit msgs",
                        style = AtonMonoTypography.medium.copy(fontWeight = FontWeight.SemiBold),
                        color = LocalAtonTokens.current.accent.accentText
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(6, 12, 24, 40, 60).forEach { limit ->
                        FilterChip(
                            selected = contextLimit == limit,
                            onClick = { onContextLimitChange(limit) },
                            shape = RoundedCornerShape(8.dp),
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = LocalAtonTokens.current.surface.surface,
                                selectedContainerColor = LocalAtonTokens.current.accent.primaryContainer,
                                selectedLabelColor = LocalAtonTokens.current.accent.onPrimaryContainer
                            ),
                            label = {
                                Text(
                                    text = "$limit msgs",
                                    style = AtonMonoTypography.small
                                )
                            },
                            modifier = Modifier.testTag("settings_context_limit_$limit")
                        )
                    }
                }
                SegmentedPillSelector(
                    options = ContextStrategy.entries,
                    selectedOption = contextStrategy,
                    labelFor = { if (it == ContextStrategy.SLIDING_WINDOW) "Sliding" else "Token budget" },
                    onSelect = onContextStrategyChange,
                    testTagPrefix = "context_strategy"
                )

                HorizontalDivider(color = themeTokens.line.border.copy(alpha = 0.6f))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TintedIconTile(
                        icon = Icons.Rounded.Language,
                        tint = AtonTileTint.GREEN
                    )
                    Text(
                        text = "AI response language",
                        style = MaterialTheme.typography.titleMedium,
                        color = LocalAtonTokens.current.text.primary
                    )
                }
                SegmentedPillSelector(
                    options = AiResponseLanguage.entries,
                    selectedOption = aiResponseLanguage,
                    labelFor = { it.label },
                    onSelect = onAiResponseLanguageChange,
                    testTagPrefix = "ai_response_language"
                )
                Text(
                    text = "Applies only to AI replies, questions, and summaries; app UI stays unchanged.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalAtonTokens.current.text.secondary
                )
            }
        }
    }
}

@Composable
fun McpServersSectionCard(
    servers: List<McpServerEntity>,
    snapshots: Map<String, McpRuntimeSnapshot>,
    onToggleEnabled: (McpServerEntity, Boolean) -> Unit,
    onTestServer: (String) -> Unit,
    onDeleteServer: (String) -> Unit,
    onAddClick: () -> Unit,
    onInspectAllClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = LocalAtonTokens.current.surface.surface
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconTile(
                    icon = Icons.Rounded.Tune,
                    tint = AtonTileTint.CYAN
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "MCP servers",
                        style = MaterialTheme.typography.titleMedium,
                        color = LocalAtonTokens.current.text.primary
                    )
                    Text(
                        text = "Remote MCP servers (HTTP). Tools become available automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalAtonTokens.current.text.secondary
                    )
                }
            }

            if (servers.isEmpty()) {
                Text(
                    text = "No servers yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalAtonTokens.current.text.secondary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    servers.forEach { srv ->
                        val snap = snapshots[srv.id]
                        val connState = snap?.state ?: if (srv.isConnected) McpConnectionState.CONNECTED else McpConnectionState.DISCONNECTED
                        val toolsCount = snap?.tools?.size ?: srv.discoveredToolsCount
                        val err = snap?.lastError ?: srv.lastError

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onInspectAllClick)
                                .testTag("mcp_server_row_${srv.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = srv.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = LocalAtonTokens.current.text.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = srv.endpoint,
                                    style = AtonMonoTypography.small,
                                    color = LocalAtonTokens.current.text.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                when {
                                    connState == McpConnectionState.CONNECTING -> {
                                        StatusChip(text = "Testing…", tone = StatusChipTone.NEUTRAL)
                                    }
                                    !err.isNullOrBlank() -> {
                                        Text(
                                            text = err,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = LocalAtonTokens.current.status.danger,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    connState == McpConnectionState.CONNECTED -> {
                                        StatusChip(
                                            text = "$toolsCount tools",
                                            tone = StatusChipTone.SUCCESS,
                                            showDot = true
                                        )
                                    }
                                }
                            }
                            TextButton(
                                onClick = { onTestServer(srv.id) },
                                enabled = srv.isEnabled && connState != McpConnectionState.CONNECTING,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("mcp_test_${srv.id}")
                            ) {
                                Text("Test")
                            }
                            Switch(
                                checked = srv.isEnabled,
                                onCheckedChange = { onToggleEnabled(srv, it) },
                                modifier = Modifier.testTag("mcp_switch_${srv.id}")
                            )
                            IconButton(
                                onClick = { onDeleteServer(srv.id) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("mcp_delete_${srv.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "Delete MCP server",
                                    tint = LocalAtonTokens.current.status.danger.copy(alpha = 0.88f),
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onAddClick,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LocalAtonTokens.current.accent.primaryContainer,
                    contentColor = LocalAtonTokens.current.accent.onPrimaryContainer
                ),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .testTag("settings_add_mcp_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add MCP server")
            }
        }
    }
}

@Composable
fun AddMcpServerSimpleDialog(
    onAdd: (name: String, url: String, headers: String) -> Unit,
    onDismiss: () -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var headers by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = LocalAtonTokens.current.surface.surfaceHigh,
        title = { Text("MCP server", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (e.g. context7)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mcp_dialog_name_input")
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL") },
                    placeholder = { Text("https://mcp.context7.com/mcp") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = AtonMonoTypography.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mcp_dialog_url_input")
                )
                OutlinedTextField(
                    value = headers,
                    onValueChange = { headers = it },
                    label = { Text("Headers (optional)") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = AtonMonoTypography.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mcp_dialog_headers_input")
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && url.isNotBlank()) {
                        onAdd(name.trim(), url.trim(), headers.trim())
                        onDismiss()
                    }
                },
                enabled = name.isNotBlank() && url.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("mcp_dialog_add_btn"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeTokens.fill.primary,
                    contentColor = themeTokens.fill.onPrimary
                ),
            ) {
                Text("Add")
            }
        }
    )
}

@Composable
fun SkillsSectionCard(
    skills: List<SkillEntity>,
    onAddSkillClick: () -> Unit,
    onEditSkillClick: (SkillEntity) -> Unit,
    onDeleteSkill: (String) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = LocalAtonTokens.current.surface.surface
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconTile(
                    icon = Icons.Rounded.Psychology,
                    tint = AtonTileTint.PURPLE
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Skills",
                        style = MaterialTheme.typography.titleMedium,
                        color = LocalAtonTokens.current.text.primary
                    )
                    Text(
                        text = "Reusable instructions loaded on demand (.aton/skills & .claude/skills)",
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalAtonTokens.current.text.secondary
                    )
                }
            }

            if (skills.isEmpty()) {
                Text(
                    text = "No skills yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalAtonTokens.current.text.secondary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    skills.forEach { skill ->
                        val isProject = ProjectConfigLoader.isProjectSkill(skill)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (!isProject) Modifier.clickable { onEditSkillClick(skill) } else Modifier)
                                .testTag("skill_row_${skill.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = skill.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = LocalAtonTokens.current.text.primary
                                    )
                                    if (isProject) {
                                        ProjectSourceBadge(testTag = "skill_project_badge_${skill.id}")
                                    }
                                }
                                val sub = skill.description.ifBlank { skill.instructions }
                                if (sub.isNotBlank()) {
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = LocalAtonTokens.current.text.secondary,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (!isProject) {
                                IconButton(
                                    onClick = { onDeleteSkill(skill.id) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("skill_delete_${skill.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "Delete skill",
                                        tint = LocalAtonTokens.current.status.danger.copy(alpha = 0.88f),
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onAddSkillClick,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LocalAtonTokens.current.accent.primaryContainer,
                    contentColor = LocalAtonTokens.current.accent.onPrimaryContainer
                ),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .testTag("settings_add_skill_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add skill")
            }
        }
    }
}

@Composable
fun SkillSimpleDialog(
    editingSkill: SkillEntity?,
    onSave: (id: String?, name: String, description: String, instructions: String, enabled: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    var name by remember(editingSkill?.id) { mutableStateOf(editingSkill?.name.orEmpty()) }
    var description by remember(editingSkill?.id) { mutableStateOf(editingSkill?.description.orEmpty()) }
    var instructions by remember(editingSkill?.id) { mutableStateOf(editingSkill?.instructions.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = LocalAtonTokens.current.surface.surfaceHigh,
        title = { Text("Skill", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (e.g. android-compose)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = AtonMonoTypography.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("skill_dialog_name_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("When to use it (description)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("skill_dialog_desc_input")
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text("Instructions") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("skill_dialog_instructions_input")
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && instructions.isNotBlank()) {
                        onSave(
                            editingSkill?.id,
                            name.trim(),
                            description.trim(),
                            instructions.trim(),
                            editingSkill?.isEnabled ?: true
                        )
                        onDismiss()
                    }
                },
                enabled = name.isNotBlank() && instructions.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("skill_dialog_save_btn"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeTokens.fill.primary,
                    contentColor = themeTokens.fill.onPrimary
                ),
            ) {
                Text("Save")
            }
        }
    )
}
