package com.atoncode.app.feature.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.commands.CommandTemplateParser
import com.atoncode.app.core.database.BackgroundTaskEntity
import com.atoncode.app.core.database.BackgroundTaskStatus
import com.atoncode.app.core.database.CustomCommandEntity
import com.atoncode.app.core.database.McpServerEntity
import com.atoncode.app.core.database.SkillEntity
import com.atoncode.app.core.mcp.McpConnectionState
import com.atoncode.app.core.mcp.McpPromptDescriptor
import com.atoncode.app.core.mcp.McpResourceDescriptor
import com.atoncode.app.core.mcp.McpRuntimeSnapshot
import com.atoncode.app.core.mcp.McpToolDescriptor
import com.atoncode.app.core.mcp.McpToolPermissionOverride
import com.atoncode.app.core.mcp.McpToolRegistry
import com.atoncode.app.core.mcp.McpTransportType
import com.atoncode.app.core.search.WebSearchProviderType
import com.atoncode.app.core.skills.SkillLoader
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.app.data.preferences.UserPreferences
import kotlin.math.roundToInt

@Composable
fun CustomCommandsDialog(
    commands: List<CustomCommandEntity>,
    onSave: (id: String?, name: String, desc: String, instructions: String, enabled: Boolean) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    var editingId by remember { mutableStateOf<String?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    val sampleArg by remember { mutableStateOf("AuthRepository.kt") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = themeTokens.surface.surfaceHigh,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Custom slash commands", style = MaterialTheme.typography.titleLarge)
                IconButton(
                    onClick = {
                        editingId = null; name = ""; desc = ""; prompt = ""
                        showForm = !showForm
                    },
                    modifier = Modifier.testTag("commands_add_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add command")
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showForm) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Command (e.g. /lint)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        textStyle = AtonMonoTypography.medium,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        label = { Text("Description") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        label = { Text("Instructions (supports {{args}}, {{input}}, {{project}})") },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (prompt.isNotBlank()) {
                        val preview = CommandTemplateParser.expand(prompt, sampleArg, "Project", "Build")
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = themeTokens.surface.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Preview: ${preview.take(180)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = themeTokens.text.secondary,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { showForm = false; editingId = null }) { Text("Cancel") }
                        Button(
                            onClick = {
                                if (name.isNotBlank() && prompt.isNotBlank()) {
                                    onSave(editingId, name, desc, prompt, true)
                                    editingId = null; name = ""; desc = ""; prompt = ""; showForm = false
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = themeTokens.fill.primary,
                                contentColor = themeTokens.fill.onPrimary
                            ),
                        ) { Text(if (editingId == null) "Create command" else "Save changes") }
                    }
                }
                LazyColumn(modifier = Modifier.height(250.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(commands, key = { it.id }) { cmd ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = themeTokens.surface.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cmd.name,
                                        style = AtonMonoTypography.medium,
                                        color = themeTokens.accent.primary
                                    )
                                    Text(
                                        cmd.description.ifBlank { cmd.promptInstructions },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = themeTokens.text.secondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = {
                                    editingId = cmd.id
                                    name = cmd.name
                                    desc = cmd.description
                                    prompt = cmd.promptInstructions
                                    showForm = true
                                }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit command")
                                }
                                Switch(
                                    checked = cmd.isEnabled,
                                    onCheckedChange = { onSave(cmd.id, cmd.name, cmd.description, cmd.promptInstructions, it) }
                                )
                                IconButton(onClick = { onDelete(cmd.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete command", tint = themeTokens.status.danger)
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
            ) { Text("Close") }
        }
    )
}

@Composable
fun SkillsManagerDialog(
    skills: List<SkillEntity>,
    onSave: (
        id: String?,
        name: String,
        desc: String,
        instructions: String,
        enabled: Boolean,
        priority: Int,
        triggersText: String,
        tokenBudgetChars: Int
    ) -> Unit,
    onImportMarkdown: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    val context = LocalContext.current
    var showForm by remember { mutableStateOf(false) }
    var importMode by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var instructions by remember { mutableStateOf("") }
    var triggersText by remember { mutableStateOf("") }
    var priority by remember { mutableFloatStateOf(50f) }
    var markdownInput by remember { mutableStateOf("") }

    val markdownPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { text ->
                if (text.isNotBlank()) {
                    onImportMarkdown(text)
                    importMode = false
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = themeTokens.surface.surfaceHigh,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("AI skills", style = MaterialTheme.typography.titleLarge)
                Row {
                    IconButton(
                        onClick = {
                            importMode = !importMode
                            showForm = false
                        },
                        modifier = Modifier.testTag("skills_import_md_button")
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = "Import Markdown skill")
                    }
                    IconButton(
                        onClick = {
                            editingId = null; name = ""; desc = ""; instructions = ""; triggersText = ""; priority = 50f
                            importMode = false
                            showForm = !showForm
                        },
                        modifier = Modifier.testTag("skills_add_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add skill")
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (importMode) {
                    Text(
                        "Paste Markdown skill (supports YAML frontmatter: name, description, priority, triggers, budget) or pick a .md file.",
                        style = MaterialTheme.typography.bodySmall,
                        color = themeTokens.text.secondary
                    )
                    OutlinedTextField(
                        value = markdownInput,
                        onValueChange = { markdownInput = it },
                        label = { Text("Markdown skill content") },
                        minLines = 4,
                        maxLines = 6,
                        shape = RoundedCornerShape(12.dp),
                        textStyle = AtonMonoTypography.small,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { markdownPicker.launch(arrayOf("text/markdown", "text/plain")) }) {
                            Text("Pick .md file")
                        }
                        Button(
                            onClick = {
                                if (markdownInput.isNotBlank()) {
                                    onImportMarkdown(markdownInput)
                                    markdownInput = ""
                                    importMode = false
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = themeTokens.fill.primary,
                                contentColor = themeTokens.fill.onPrimary
                            ),
                        ) { Text("Import") }
                    }
                } else if (showForm) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Skill name") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        label = { Text("Description") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = triggersText,
                        onValueChange = { triggersText = it },
                        label = { Text("Triggers (comma-separated, blank = always active)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = instructions,
                        onValueChange = { instructions = it },
                        label = { Text("Reusable instructions") },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Priority: ${priority.roundToInt()}", style = MaterialTheme.typography.labelMedium)
                    Slider(value = priority, onValueChange = { priority = it }, valueRange = 0f..100f)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { showForm = false; editingId = null }) { Text("Cancel") }
                        Button(
                            onClick = {
                                if (name.isNotBlank() && instructions.isNotBlank()) {
                                    onSave(editingId, name, desc, instructions, true, priority.roundToInt(), triggersText, 2400)
                                    editingId = null; name = ""; desc = ""; instructions = ""; triggersText = ""; showForm = false
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = themeTokens.fill.primary,
                                contentColor = themeTokens.fill.onPrimary
                            ),
                        ) { Text("Save skill") }
                    }
                }

                if (skills.isEmpty() && !showForm && !importMode) {
                    Text(
                        "No skills created yet. Tap + to create a skill or the upload icon to import Markdown.",
                        style = MaterialTheme.typography.bodySmall,
                        color = themeTokens.text.secondary
                    )
                } else {
                    LazyColumn(modifier = Modifier.height(220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(skills, key = { it.id }) { skill ->
                            val parsedTriggers = remember(skill.triggersJson) { SkillLoader.parseTriggersJson(skill.triggersJson) }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = themeTokens.surface.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(skill.name, style = MaterialTheme.typography.titleSmall)
                                            StatusChip(text = "P${skill.priority}", tone = StatusChipTone.INFO, monospace = true)
                                            if (!skill.isValid) {
                                                StatusChip(text = "Invalid", tone = StatusChipTone.ERROR)
                                            }
                                        }
                                        val sub = buildString {
                                            if (skill.description.isNotBlank()) append(skill.description)
                                            if (parsedTriggers.isNotEmpty()) {
                                                if (isNotEmpty()) append(" · ")
                                                append("Triggers: ${parsedTriggers.joinToString(", ")}")
                                            }
                                        }
                                        if (sub.isNotBlank()) {
                                            Text(
                                                sub,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = themeTokens.text.secondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(onClick = {
                                        editingId = skill.id
                                        name = skill.name
                                        desc = skill.description
                                        instructions = skill.instructions
                                        triggersText = parsedTriggers.joinToString(", ")
                                        priority = skill.priority.toFloat()
                                        importMode = false
                                        showForm = true
                                    }) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Edit skill")
                                    }
                                    Switch(
                                        checked = skill.isEnabled,
                                        onCheckedChange = {
                                            onSave(
                                                skill.id,
                                                skill.name,
                                                skill.description,
                                                skill.instructions,
                                                it,
                                                skill.priority,
                                                parsedTriggers.joinToString(", "),
                                                skill.tokenBudgetChars
                                            )
                                        }
                                    )
                                    IconButton(onClick = { onDelete(skill.id) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete skill", tint = themeTokens.status.danger)
                                    }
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
            ) { Text("Close") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun McpServersDialog(
    servers: List<McpServerEntity>,
    snapshots: Map<String, McpRuntimeSnapshot>,
    mcpToolRegistry: McpToolRegistry,
    inspectOutput: String?,
    onClearInspectOutput: () -> Unit,
    onSave: (
        id: String?,
        name: String,
        endpoint: String,
        transport: McpTransportType,
        authHeader: String,
        clearAuthHeader: Boolean,
        enabled: Boolean,
        allowLocalNetwork: Boolean
    ) -> Unit,
    onConnect: (String) -> Unit,
    onDisconnect: (String) -> Unit,
    onSetToolPermission: (serverId: String, toolName: String, override: McpToolPermissionOverride) -> Unit,
    onReadResource: (serverId: String, uri: String) -> Unit,
    onPreviewPrompt: (serverId: String, promptName: String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    var showForm by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var endpoint by remember { mutableStateOf("https://") }
    var transport by remember { mutableStateOf(McpTransportType.STREAMABLE_HTTP) }
    var auth by remember { mutableStateOf("") }
    var existingPreview by remember { mutableStateOf("") }
    var clearAuth by remember { mutableStateOf(false) }
    var allowLocal by remember { mutableStateOf(false) }
    var inspectServerId by remember { mutableStateOf<String?>(null) }

    val inspectedServer = inspectServerId?.let { id -> servers.firstOrNull { it.id == id } }
    if (inspectedServer != null) {
        val snap = snapshots[inspectedServer.id]
        val tools: List<McpToolDescriptor> = snap?.tools?.takeIf { it.isNotEmpty() }
            ?: mcpToolRegistry.decodeTools(inspectedServer.discoveredToolsJson)
        val overrides = mcpToolRegistry.decodePermissions(inspectedServer.toolPermissionsJson)
        val resources: List<McpResourceDescriptor> = snap?.resources.orEmpty()
        val prompts: List<McpPromptDescriptor> = snap?.prompts.orEmpty()

        AlertDialog(
            onDismissRequest = { inspectServerId = null; onClearInspectOutput() },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("${inspectedServer.name} capabilities", style = MaterialTheme.typography.titleLarge) },
            text = {
                LazyColumn(modifier = Modifier.height(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (inspectedServer.protocolVersion.isNotBlank() || inspectedServer.serverNameRemote.isNotBlank()) {
                        item {
                            Text(
                                "Remote: ${inspectedServer.serverNameRemote.ifBlank { inspectedServer.name }} ${inspectedServer.serverVersion} · Protocol ${inspectedServer.protocolVersion}",
                                style = MaterialTheme.typography.bodySmall,
                                color = themeTokens.text.secondary
                            )
                        }
                    }
                    if (!inspectOutput.isNullOrBlank()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = themeTokens.accent.primaryContainer.copy(alpha = 0.4f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("Preview output", style = MaterialTheme.typography.labelMedium, color = themeTokens.accent.primary)
                                    Text(inspectOutput.take(800), style = AtonMonoTypography.small)
                                }
                            }
                        }
                    }
                    item {
                        Text("Tools (${tools.size})", style = MaterialTheme.typography.titleSmall)
                    }
                    if (tools.isEmpty()) {
                        item { Text("No tools discovered yet. Tap Connect on the server first.", style = MaterialTheme.typography.bodySmall) }
                    } else {
                        items(tools, key = { it.name }) { tool ->
                            val currentOverride = overrides[tool.name] ?: McpToolPermissionOverride.DEFAULT
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = themeTokens.surface.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(tool.name, style = AtonMonoTypography.medium)
                                    if (tool.description.isNotBlank()) {
                                        Text(tool.description, style = MaterialTheme.typography.bodySmall, color = themeTokens.text.secondary)
                                    }
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        McpToolPermissionOverride.entries.forEach { ov ->
                                            FilterChip(
                                                selected = currentOverride == ov,
                                                onClick = { onSetToolPermission(inspectedServer.id, tool.name, ov) },
                                                shape = RoundedCornerShape(8.dp),
                                                border = null,
                                                colors = FilterChipDefaults.filterChipColors(
                                                    containerColor = themeTokens.surface.surface,
                                                    selectedContainerColor = themeTokens.accent.primaryContainer,
                                                    selectedLabelColor = themeTokens.accent.onPrimaryContainer
                                                ),
                                                label = { Text(ov.label, style = MaterialTheme.typography.labelSmall) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (resources.isNotEmpty()) {
                        item { Text("Resources (${resources.size})", style = MaterialTheme.typography.titleSmall) }
                        items(resources, key = { it.uri }) { res ->
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(res.name.ifBlank { res.uri }, style = MaterialTheme.typography.bodyMedium)
                                    Text(res.uri, style = AtonMonoTypography.small, color = themeTokens.text.secondary)
                                }
                                TextButton(onClick = { onReadResource(inspectedServer.id, res.uri) }) { Text("Read") }
                            }
                        }
                    }
                    if (prompts.isNotEmpty()) {
                        item { Text("Prompts (${prompts.size})", style = MaterialTheme.typography.titleSmall) }
                        items(prompts, key = { it.name }) { pr ->
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pr.name, style = MaterialTheme.typography.bodyMedium)
                                    if (pr.description.isNotBlank()) {
                                        Text(pr.description, style = MaterialTheme.typography.labelSmall, color = themeTokens.text.secondary)
                                    }
                                }
                                TextButton(onClick = { onPreviewPrompt(inspectedServer.id, pr.name) }) { Text("Preview") }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { inspectServerId = null; onClearInspectOutput() },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.primary,
                        contentColor = themeTokens.fill.onPrimary
                    ),
                ) { Text("Back") }
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = themeTokens.surface.surfaceHigh,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("MCP servers", style = MaterialTheme.typography.titleLarge)
                IconButton(
                    onClick = {
                        editingId = null; name = ""; endpoint = "https://"; auth = ""; existingPreview = ""
                        clearAuth = false; allowLocal = false; transport = McpTransportType.STREAMABLE_HTTP
                        showForm = !showForm
                    },
                    modifier = Modifier.testTag("mcp_add_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add MCP server")
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showForm) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Server name") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        McpTransportType.entries.forEach { t ->
                            FilterChip(
                                selected = transport == t,
                                onClick = { transport = t },
                                shape = RoundedCornerShape(8.dp),
                                border = null,
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = themeTokens.surface.surface,
                                    selectedContainerColor = themeTokens.accent.primaryContainer,
                                    selectedLabelColor = themeTokens.accent.onPrimaryContainer
                                ),
                                label = { Text(t.label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = endpoint,
                        onValueChange = { endpoint = it },
                        label = { Text(if (transport == McpTransportType.STDIO) "Command line (gated)" else "HTTPS endpoint URL") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        textStyle = AtonMonoTypography.medium,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = auth,
                        onValueChange = { auth = it; if (it.isNotBlank()) clearAuth = false },
                        label = {
                            Text(
                                if (existingPreview.isNotBlank() && !clearAuth) {
                                    "Auth header/token (Stored: $existingPreview)"
                                } else {
                                    "Auth header / Bearer token (Keystore-encrypted)"
                                }
                            )
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (transport == McpTransportType.STDIO) "Allow local stdio (explicit opt-in)" else "Allow local/LAN HTTP",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Switch(checked = allowLocal, onCheckedChange = { allowLocal = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { showForm = false; editingId = null }) { Text("Cancel") }
                        if (existingPreview.isNotBlank() && !clearAuth) {
                            TextButton(onClick = { clearAuth = true; auth = "" }) { Text("Clear token") }
                        }
                        Button(
                            onClick = {
                                if (name.isNotBlank() && endpoint.isNotBlank()) {
                                    onSave(editingId, name, endpoint, transport, auth, clearAuth, true, allowLocal)
                                    editingId = null; name = ""; endpoint = "https://"; auth = ""; showForm = false
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = themeTokens.fill.primary,
                                contentColor = themeTokens.fill.onPrimary
                            ),
                        ) { Text(if (editingId == null) "Add server" else "Save") }
                    }
                }

                if (servers.isEmpty() && !showForm) {
                    Text(
                        "No MCP servers configured. Supports Streamable HTTP and HTTP+SSE network endpoints cleanly (with Keystore-encrypted auth tokens).",
                        style = MaterialTheme.typography.bodySmall,
                        color = themeTokens.text.secondary
                    )
                } else {
                    LazyColumn(modifier = Modifier.height(240.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(servers, key = { it.id }) { srv ->
                            val snap = snapshots[srv.id]
                            val connState = snap?.state ?: if (srv.isConnected) McpConnectionState.CONNECTED else McpConnectionState.DISCONNECTED
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = themeTokens.surface.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(srv.name, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                "${connState.label} · ${srv.discoveredToolsCount} tool(s) · ${McpTransportType.fromStored(srv.transport).label}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = when (connState) {
                                                    McpConnectionState.CONNECTED -> themeTokens.accent.primary
                                                    McpConnectionState.ERROR -> themeTokens.status.danger
                                                    else -> themeTokens.text.secondary
                                                }
                                            )
                                            Text(
                                                srv.endpoint,
                                                style = AtonMonoTypography.small,
                                                color = themeTokens.text.secondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val err = snap?.lastError ?: srv.lastError
                                            if (!err.isNullOrBlank()) {
                                                Text(err, style = MaterialTheme.typography.labelSmall, color = themeTokens.status.danger, maxLines = 2)
                                            }
                                        }
                                        Switch(
                                            checked = srv.isEnabled,
                                            onCheckedChange = { enabled ->
                                                onSave(
                                                    srv.id, srv.name, srv.endpoint,
                                                    McpTransportType.fromStored(srv.transport),
                                                    "", false, enabled, srv.allowLocalNetwork
                                                )
                                            }
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (connState == McpConnectionState.CONNECTING) {
                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        } else if (connState == McpConnectionState.CONNECTED) {
                                            TextButton(onClick = { onDisconnect(srv.id) }) {
                                                Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Disconnect")
                                            }
                                        } else {
                                            TextButton(onClick = { onConnect(srv.id) }, enabled = srv.isEnabled) {
                                                Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Connect")
                                            }
                                        }
                                        TextButton(onClick = { inspectServerId = srv.id }) {
                                            Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Inspect")
                                        }
                                        IconButton(onClick = {
                                            editingId = srv.id
                                            name = srv.name
                                            endpoint = srv.endpoint
                                            transport = McpTransportType.fromStored(srv.transport)
                                            existingPreview = srv.authHeaderPreview
                                            auth = ""
                                            clearAuth = false
                                            allowLocal = srv.allowLocalNetwork
                                            showForm = true
                                        }) {
                                            Icon(Icons.Rounded.Edit, contentDescription = "Edit MCP server")
                                        }
                                        IconButton(onClick = { onDelete(srv.id) }) {
                                            Icon(Icons.Rounded.Delete, contentDescription = "Delete MCP server", tint = themeTokens.status.danger)
                                        }
                                    }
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
            ) { Text("Close") }
        }
    )
}

@Composable
fun WebSearchConfigDialog(
    prefs: UserPreferences,
    isTesting: Boolean,
    testStatus: String?,
    onTestConnection: (provider: String, apiUrl: String, candidateApiKey: String?, maxResults: Int) -> Unit,
    onSave: (enabled: Boolean, provider: String, apiUrl: String, newRawApiKey: String?, clearApiKey: Boolean, maxResults: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    var enabled by remember { mutableStateOf(prefs.webSearchEnabled) }
    var selectedType by remember { mutableStateOf(WebSearchProviderType.fromLabel(prefs.webSearchProvider)) }
    var provider by remember { mutableStateOf(prefs.webSearchProvider) }
    var apiUrl by remember { mutableStateOf(prefs.webSearchApiUrl) }
    var apiKeyInput by remember { mutableStateOf("") }
    var clearKey by remember { mutableStateOf(false) }
    var maxResults by remember { mutableFloatStateOf(prefs.webSearchMaxResults.toFloat()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = themeTokens.surface.surfaceHigh,
        title = { Text("Web search configuration", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Enable web search tool", style = MaterialTheme.typography.titleSmall)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WebSearchProviderType.entries.forEach { pt ->
                        FilterChip(
                            selected = selectedType == pt,
                            onClick = {
                                selectedType = pt
                                provider = pt.displayName
                                if (pt.defaultEndpoint.isNotBlank()) apiUrl = pt.defaultEndpoint
                            },
                            shape = RoundedCornerShape(8.dp),
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = themeTokens.surface.surface,
                                selectedContainerColor = themeTokens.accent.primaryContainer,
                                selectedLabelColor = themeTokens.accent.onPrimaryContainer
                            ),
                            label = { Text(pt.displayName, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                OutlinedTextField(
                    value = apiUrl,
                    onValueChange = { apiUrl = it },
                    label = { Text("Search API endpoint (HTTPS)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = AtonMonoTypography.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it; if (it.isNotBlank()) clearKey = false },
                    label = {
                        Text(
                            if (prefs.webSearchApiKeyPreview.isNotBlank() && !clearKey) {
                                "API key (Stored: ${prefs.webSearchApiKeyPreview})"
                            } else if (selectedType.requiresApiKey) {
                                "API key (Keystore-encrypted)"
                            } else {
                                "API key (optional)"
                            }
                        )
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (prefs.webSearchApiKeyPreview.isNotBlank() && !clearKey) {
                    TextButton(onClick = { clearKey = true; apiKeyInput = "" }) {
                        Text("Clear stored API key", color = themeTokens.status.danger)
                    }
                }
                Text("Max results per query: ${maxResults.roundToInt()}", style = MaterialTheme.typography.labelMedium)
                Slider(value = maxResults, onValueChange = { maxResults = it }, valueRange = 1f..10f)

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = { onTestConnection(provider.trim(), apiUrl.trim(), apiKeyInput.takeIf { it.isNotBlank() }, maxResults.roundToInt()) },
                        enabled = !isTesting
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isTesting) "Testing…" else "Test connection")
                    }
                    if (isTesting) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                }
                if (!testStatus.isNullOrBlank()) {
                    Text(testStatus, style = MaterialTheme.typography.bodySmall, color = themeTokens.accent.primary)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                onClick = {
                    onSave(enabled, provider.trim(), apiUrl.trim(), apiKeyInput.takeIf { it.isNotBlank() }, clearKey, maxResults.roundToInt())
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
fun BackgroundTasksDialog(
    tasks: List<BackgroundTaskEntity>,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onCancelTask: (String) -> Unit,
    onClearCompleted: () -> Unit,
    onDismiss: () -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = themeTokens.surface.surfaceHigh,
        title = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Background tasks", style = MaterialTheme.typography.titleLarge)
                if (tasks.any { it.status != BackgroundTaskStatus.RUNNING && it.status != BackgroundTaskStatus.QUEUED }) {
                    TextButton(onClick = onClearCompleted) { Text("Clear done") }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!hasNotificationPermission) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = themeTokens.status.dangerContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Notification permission is off; status shade updates are hidden.",
                                style = MaterialTheme.typography.bodySmall,
                                color = themeTokens.status.onDangerContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onRequestNotificationPermission) { Text("Allow") }
                        }
                    }
                }
                if (tasks.isEmpty()) {
                    Text(
                        "No background agent tasks recorded yet. When enabled, agent runs use a Foreground Service (dataSync) + WorkManager supervision while observing Android battery & process limits.",
                        style = MaterialTheme.typography.bodySmall,
                        color = themeTokens.text.secondary
                    )
                } else {
                    LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(tasks, key = { it.id }) { t ->
                            val isActive = t.status == BackgroundTaskStatus.RUNNING || t.status == BackgroundTaskStatus.QUEUED
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = themeTokens.surface.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(t.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            if (t.iteration > 0) "${t.status} · step ${t.iteration}" else t.status,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isActive) themeTokens.accent.primary else themeTokens.text.secondary
                                        )
                                        if (t.progressText.isNotBlank()) {
                                            Text(t.progressText, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                        if (!t.errorMessage.isNullOrBlank()) {
                                            Text(t.errorMessage, style = MaterialTheme.typography.labelSmall, color = themeTokens.status.danger, maxLines = 2)
                                        }
                                    }
                                    if (isActive) {
                                        IconButton(onClick = { onCancelTask(t.id) }) {
                                            Icon(Icons.Rounded.Cancel, contentDescription = "Cancel background task", tint = themeTokens.status.danger)
                                        }
                                    }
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
            ) { Text("Close") }
        }
    )
}
