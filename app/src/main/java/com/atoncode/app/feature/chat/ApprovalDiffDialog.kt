package com.atoncode.app.feature.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.agent.FileDiffSummary
import com.atoncode.app.core.agent.PendingApprovalRequest
import com.atoncode.app.core.ui.theme.JetBrainsMonoFontFamily
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.PermissionDecision

@Composable
fun ApprovalDiffDialog(
    request: PendingApprovalRequest,
    onDecision: (PermissionDecision) -> Unit
) {
    val atonColors = LocalAtonColors.current
    AlertDialog(
        onDismissRequest = { onDecision(PermissionDecision.DENY) },
        icon = {
            Icon(
                imageVector = if (request.isSensitivePath || request.isBulkOperation) Icons.Rounded.WarningAmber else Icons.Rounded.Security,
                contentDescription = null,
                tint = if (request.isSensitivePath) MaterialTheme.colorScheme.error else atonColors.warning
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
                        color = atonColors.warningContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Multi-file / bulk change inside this task. Review carefully before approving.",
                            style = MaterialTheme.typography.labelSmall,
                            color = atonColors.warning,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }

                if (request.targetPaths.isNotEmpty()) {
                    Text(
                        text = "Targets: ${request.targetPaths.joinToString(", ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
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
                    TextButton(
                        onClick = { onDecision(PermissionDecision.ALWAYS_ALLOW) },
                        modifier = Modifier.testTag("approval_always_allow_button")
                    ) {
                        Text("Always allow")
                    }
                }
            }
        }
    )
}

@Composable
fun UnifiedDiffBox(
    diff: FileDiffSummary,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    val annotated = buildAnnotatedString {
        diff.unifiedDiff.lines().take(120).forEach { line ->
            val color: Color = when {
                line.startsWith("+") && !line.startsWith("+++") -> atonColors.success
                line.startsWith("-") && !line.startsWith("---") -> Color(0xFFE57373)
                line.startsWith("@@") -> atonColors.planAccent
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
        color = atonColors.codeSurface,
        border = BorderStroke(1.dp, atonColors.subtleBorder)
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
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            )
        }
    }
}
