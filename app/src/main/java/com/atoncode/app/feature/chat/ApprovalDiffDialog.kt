package com.atoncode.app.feature.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.agent.FileDiffSummary
import com.atoncode.app.core.agent.PendingApprovalRequest
import com.atoncode.app.core.command.CommandApprovalDetails
import com.atoncode.app.core.command.CommandPolicyDecision
import com.atoncode.app.core.command.CommandPolicyVerdict
import com.atoncode.app.core.ui.theme.AtonLegibleMonoFontFamily
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.app.domain.model.CommandRiskLevel
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.TerminalCommandCategory
import com.atoncode.app.domain.model.PermissionDecision

@Composable
fun ApprovalDiffDialog(
    request: PendingApprovalRequest,
    onDecision: (PermissionDecision) -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    AlertDialog(
        onDismissRequest = { onDecision(PermissionDecision.DENY) },
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Icon(
                imageVector = if (request.isSensitivePath || request.isBulkOperation) Icons.Rounded.WarningAmber else Icons.Rounded.Security,
                contentDescription = null,
                tint = if (request.isSensitivePath) MaterialTheme.colorScheme.error else themeTokens.status.warning
            )
        },
        title = {
            Text(
                text = "Approve ${request.category.label}?",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = request.actionSummary,
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Tool: ${request.toolName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (request.isSensitivePath) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Protected or sensitive path detected (.env, keystore, credentials, or .git). Explicit confirmation required.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }

                if (request.isBulkOperation) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = themeTokens.status.warningContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Multi-file / bulk change inside this task. Review carefully before approving.",
                            style = MaterialTheme.typography.labelSmall,
                            color = themeTokens.status.warning,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }

                if (request.targetPaths.isNotEmpty()) {
                    Text(
                        text = "Targets: ${request.targetPaths.joinToString(", ")}",
                        style = com.atoncode.app.core.ui.theme.AtonMonoTypography.small,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // STEP 6c — command approval contract: redacted full command,
                // project-relative working directory, risk badge and honest reason.
                val redactedCommand = request.redactedCommand?.trim().orEmpty()
                if (redactedCommand.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Command: $redactedCommand",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = AtonLegibleMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val cwd = request.workingDirectory?.takeIf { it.isNotBlank() }
                        Text(
                            text = "Working directory: ${cwd ?: CommandApprovalDetails.UNKNOWN_WORKING_DIRECTORY}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val risk = request.riskLevel?.label ?: "Risk unknown"
                        val categoryLabel = request.commandCategory?.label ?: ""
                        Text(
                            text = "Risk: ${risk}${if (categoryLabel.isNotBlank()) " · $categoryLabel" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (request.riskLevel == CommandRiskLevel.HIGH_RISK || request.riskLevel == CommandRiskLevel.BLOCKED) MaterialTheme.colorScheme.error else themeTokens.status.warning
                        )
                        if (request.isSensitivePath) {
                            Text(
                                text = "Sensitive path: this command touches credentials or protected project files.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        val reason = request.policyReason?.trim().orEmpty()
                        if (reason.isNotBlank()) {
                            Text(
                                text = "Why: $reason",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val highlights = CommandApprovalDetails.warningHighlights(CommandPolicyVerdict(
                            decision = if (request.allowAlwaysOption) CommandPolicyDecision.AUTO_ALLOW else CommandPolicyDecision.REQUIRE_APPROVAL,
                            riskLevel = request.riskLevel ?: CommandRiskLevel.MODERATE_RISK,
                            category = request.commandCategory ?: TerminalCommandCategory.READ_ONLY,
                            reason = reason,
                            redactedCommand = redactedCommand,
                            involvesSensitiveFile = request.isSensitivePath
                        ))
                        for (highlight in highlights) {
                            Text(
                                text = "⚠️ $highlight",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                request.diffPreview?.let { diff ->
                    UnifiedDiffBox(diff = diff)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = { onDecision(PermissionDecision.DENY) },
                    modifier = Modifier.testTag("approval_deny_button")
                ) {
                    Text("Deny", color = MaterialTheme.colorScheme.error)
                }
                TextButton(
                    onClick = { onDecision(PermissionDecision.ALLOW_ONCE) },
                    modifier = Modifier.testTag("approval_allow_once_button")
                ) {
                    Text("Allow once")
                }
                if (request.allowAlwaysOption) {
                    Button(
                        onClick = { onDecision(PermissionDecision.ALWAYS_ALLOW) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("approval_always_allow_button")
                    ) {
                        Text("Always allow")
                    }
                }
            }
        }
    )
}

enum class AutoApproveOption(
    val label: String,
    val categories: List<PermissionCategory>
) {
    READ_FILES(
        label = "Read files",
        categories = listOf(PermissionCategory.READ_FILES, PermissionCategory.SEARCH_FILES)
    ),
    EDIT_FILES(
        label = "Edit files",
        categories = listOf(
            PermissionCategory.EDIT_FILES,
            PermissionCategory.CREATE_FILES,
            PermissionCategory.WRITE_FILES,
            PermissionCategory.RENAME_FILES
        )
    ),
    EXECUTE_COMMANDS(
        label = "Execute commands",
        categories = listOf(PermissionCategory.EXECUTE_COMMANDS)
    ),
    MCP_TOOLS(
        label = "MCP tools",
        categories = listOf(PermissionCategory.MCP_TOOLS)
    )
}

@Composable
fun InlineApprovalCard(
    request: PendingApprovalRequest,
    enabledAutoApproveOptions: Set<AutoApproveOption>,
    onToggleAutoApprove: (AutoApproveOption, Boolean) -> Unit,
    onDecision: (PermissionDecision) -> Unit,
    modifier: Modifier = Modifier
) {
    val themeTokens = LocalAtonTokens.current
    var showAutoApproveMenu by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("inline_approval_card"),
        shape = RoundedCornerShape(16.dp),
        color = if (request.isSensitivePath) {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
        } else {
            MaterialTheme.colorScheme.surface
        }
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = when {
                            request.isSensitivePath || request.isBulkOperation -> Icons.Rounded.WarningAmber
                            request.category == PermissionCategory.EXECUTE_COMMANDS -> Icons.Rounded.Terminal
                            else -> Icons.Rounded.Security
                        },
                        contentDescription = null,
                        tint = if (request.isSensitivePath) MaterialTheme.colorScheme.error else themeTokens.status.warning,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Approve ${request.category.label}?",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Tool: ${request.toolName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Box {
                    TextButton(
                        onClick = { showAutoApproveMenu = true },
                        modifier = Modifier.testTag("auto_approve_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Auto-approve settings",
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Auto-approve", style = MaterialTheme.typography.labelMedium)
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    AutoApproveDropdownMenu(
                        expanded = showAutoApproveMenu,
                        enabledOptions = enabledAutoApproveOptions,
                        onToggleOption = onToggleAutoApprove,
                        onDismiss = { showAutoApproveMenu = false }
                    )
                }
            }

            Text(
                text = request.actionSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            // STEP 6c — command approval contract for the inline card too.
            val inlineRedacted = request.redactedCommand?.trim().orEmpty()
            if (inlineRedacted.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Command: $inlineRedacted",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = AtonLegibleMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Working directory: ${request.workingDirectory ?: CommandApprovalDetails.UNKNOWN_WORKING_DIRECTORY}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Risk: ${request.riskLevel?.label ?: "Risk unknown"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = themeTokens.status.warning
                    )
                    if (request.isSensitivePath) {
                        Text(
                            text = "Sensitive path: credentials or protected project files may be touched.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    val inlineReason = request.policyReason?.trim().orEmpty()
                    if (inlineReason.isNotBlank()) {
                        Text(
                            text = "Why: $inlineReason",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    val inlineHighlights = CommandApprovalDetails.warningHighlights(CommandPolicyVerdict(
                        decision = if (request.allowAlwaysOption) CommandPolicyDecision.AUTO_ALLOW else CommandPolicyDecision.REQUIRE_APPROVAL,
                        riskLevel = request.riskLevel ?: CommandRiskLevel.MODERATE_RISK,
                        category = request.commandCategory ?: TerminalCommandCategory.READ_ONLY,
                        reason = inlineReason,
                        redactedCommand = inlineRedacted,
                        involvesSensitiveFile = request.isSensitivePath
                    ))
                    for (inlineHighlight in inlineHighlights) {
                        Text(
                            text = "⚠️ $inlineHighlight",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            if (request.isSensitivePath) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Protected or sensitive path detected (.env, keystore, credentials, or .git). Explicit confirmation required.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            if (request.isBulkOperation) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = themeTokens.status.warningContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Multi-file / bulk change inside this task. Review carefully before approving.",
                        style = MaterialTheme.typography.labelSmall,
                        color = themeTokens.status.warning,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            if (request.targetPaths.isNotEmpty()) {
                Text(
                    text = "Targets: ${request.targetPaths.joinToString(", ")}",
                    style = com.atoncode.app.core.ui.theme.AtonMonoTypography.small,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            request.diffPreview?.let { diff ->
                UnifiedDiffBox(
                    diff = diff,
                    modifier = Modifier.heightIn(max = 260.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { onDecision(PermissionDecision.DENY) },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("approval_deny_button")
                ) {
                    Text("Reject")
                }
                if (request.allowAlwaysOption) {
                    TextButton(
                        onClick = { onDecision(PermissionDecision.ALWAYS_ALLOW) },
                        modifier = Modifier.testTag("approval_always_allow_button")
                    ) {
                        Text("Always")
                    }
                }
                Button(
                    onClick = { onDecision(PermissionDecision.ALLOW_ONCE) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("approval_allow_once_button")
                ) {
                    Text("Approve")
                }
            }
        }
    }
}

@Composable
fun AutoApproveDropdownMenu(
    expanded: Boolean,
    enabledOptions: Set<AutoApproveOption>,
    onToggleOption: (AutoApproveOption, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        AutoApproveOption.entries.forEach { option ->
            val enabled = option in enabledOptions
            DropdownMenuItem(
                text = { Text(option.label) },
                leadingIcon = {
                    if (enabled) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Enabled",
                            tint = LocalAtonTokens.current.status.success,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Spacer(modifier = Modifier.size(18.dp))
                    }
                },
                onClick = {
                    onToggleOption(option, !enabled)
                },
                modifier = Modifier.testTag("auto_approve_option_${option.name.lowercase()}")
            )
        }
    }
}

@Composable
fun UnifiedDiffBox(
    diff: FileDiffSummary,
    modifier: Modifier = Modifier
) {
    val themeTokens = LocalAtonTokens.current
    val annotated = buildAnnotatedString {
        diff.unifiedDiff.lines().take(120).forEach { line ->
            val color: Color = when {
                line.startsWith("+") && !line.startsWith("+++") -> themeTokens.status.success
                line.startsWith("-") && !line.startsWith("---") -> MaterialTheme.colorScheme.error
                line.startsWith("@@") -> themeTokens.status.plan
                else -> Color.Unspecified
            }
            if (color != Color.Unspecified) {
                withStyle(SpanStyle(color = color)) { append(line) }
            } else {
                append(line)
            }
            append("\n")
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = themeTokens.code.background,
        border = BorderStroke(1.dp, themeTokens.line.border)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = diff.operationType,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "+${diff.addedLines}  -${diff.removedLines}  ~${diff.modifiedLines}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.size(4.dp))
            Text(
                text = annotated,
                fontFamily = AtonLegibleMonoFontFamily,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            )
        }
    }
}
