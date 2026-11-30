package com.atoncode.app.feature.terminal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.terminal.TerminalApprovalDecision
import com.atoncode.app.core.terminal.TerminalApprovalRequest
import com.atoncode.app.core.ui.theme.JetBrainsMonoFontFamily
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.CommandRiskLevel

@Composable
fun TerminalApprovalDialog(
    request: TerminalApprovalRequest,
    onDecision: (TerminalApprovalDecision) -> Unit
) {
    val atonColors = LocalAtonColors.current
    val riskColor = when (request.riskLevel) {
        CommandRiskLevel.SAFE -> atonColors.success
        CommandRiskLevel.LOW_RISK -> MaterialTheme.colorScheme.primary
        CommandRiskLevel.MODERATE_RISK -> atonColors.warning
        CommandRiskLevel.HIGH_RISK, CommandRiskLevel.BLOCKED -> MaterialTheme.colorScheme.error
    }

    AlertDialog(
        onDismissRequest = { onDecision(TerminalApprovalDecision.CANCEL) },
        icon = {
            Icon(
                imageVector = if (request.riskLevel == CommandRiskLevel.HIGH_RISK) Icons.Rounded.WarningAmber else Icons.Rounded.Security,
                contentDescription = null,
                tint = riskColor
            )
        },
        title = {
            Text(
                text = "Approve Terminal Command?",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.extraSmall,
                        color = riskColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, riskColor.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = request.riskLevel.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = riskColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Surface(
                        shape = MaterialTheme.shapes.extraSmall,
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = request.category.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (request.initiatedByAgent) {
                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "AI Agent",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = atonColors.codeSurface,
                    border = BorderStroke(1.dp, atonColors.subtleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "$ ${request.sanitizedCommand}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp)
                    )
                }

                Text(
                    text = "Working Directory: ${request.workingDirectory}",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )

                Text(
                    text = request.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = { onDecision(TerminalApprovalDecision.REJECT) },
                modifier = Modifier.testTag("terminal_approval_reject_button")
            ) {
                Text("Reject", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = { onDecision(TerminalApprovalDecision.ALLOW_ONCE) },
                    modifier = Modifier.testTag("terminal_approval_allow_once_button")
                ) {
                    Text("Allow Once")
                }
                if (request.allowAlwaysOption) {
                    TextButton(
                        onClick = { onDecision(TerminalApprovalDecision.ALLOW_CATEGORY_ALWAYS) },
                        modifier = Modifier.testTag("terminal_approval_always_button")
                    ) {
                        Text("Always Allow")
                    }
                }
            }
        }
    )
}
