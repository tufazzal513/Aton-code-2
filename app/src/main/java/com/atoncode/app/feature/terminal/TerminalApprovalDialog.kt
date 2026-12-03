package com.atoncode.app.feature.terminal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.terminal.TerminalApprovalDecision
import com.atoncode.app.core.terminal.TerminalApprovalRequest
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.CommandRiskLevel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TerminalApprovalDialog(
    request: TerminalApprovalRequest,
    onDecision: (TerminalApprovalDecision) -> Unit
) {
    val atonColors = LocalAtonColors.current
    val riskTone = when (request.riskLevel) {
        CommandRiskLevel.SAFE -> StatusChipTone.SUCCESS
        CommandRiskLevel.LOW_RISK -> StatusChipTone.INFO
        CommandRiskLevel.MODERATE_RISK -> StatusChipTone.WARNING
        CommandRiskLevel.HIGH_RISK, CommandRiskLevel.BLOCKED -> StatusChipTone.ERROR
    }
    val riskColor = when (request.riskLevel) {
        CommandRiskLevel.SAFE -> atonColors.success
        CommandRiskLevel.LOW_RISK -> MaterialTheme.colorScheme.primary
        CommandRiskLevel.MODERATE_RISK -> atonColors.warning
        CommandRiskLevel.HIGH_RISK, CommandRiskLevel.BLOCKED -> MaterialTheme.colorScheme.error
    }

    AlertDialog(
        onDismissRequest = { onDecision(TerminalApprovalDecision.CANCEL) },
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Icon(
                imageVector = if (request.riskLevel == CommandRiskLevel.HIGH_RISK) Icons.Rounded.WarningAmber else Icons.Rounded.Security,
                contentDescription = null,
                tint = riskColor
            )
        },
        title = {
            Text(
                text = "Approve terminal command?",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusChip(
                        text = request.riskLevel.label,
                        tone = riskTone
                    )
                    StatusChip(
                        text = request.category.label,
                        tone = StatusChipTone.NEUTRAL
                    )
                    if (request.initiatedByAgent) {
                        StatusChip(
                            text = "AI Agent",
                            tone = StatusChipTone.INFO
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = atonColors.codeSurface,
                    border = BorderStroke(1.dp, atonColors.subtleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "$ ${request.sanitizedCommand}",
                        style = AtonMonoTypography.body,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp)
                    )
                }

                Text(
                    text = "Working directory: ${request.workingDirectory}",
                    style = AtonMonoTypography.small,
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onDecision(TerminalApprovalDecision.ALLOW_ONCE) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier.testTag("terminal_approval_allow_once_button")
                ) {
                    Text("Allow once")
                }
                if (request.allowAlwaysOption) {
                    Button(
                        onClick = { onDecision(TerminalApprovalDecision.ALLOW_CATEGORY_ALWAYS) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("terminal_approval_always_button")
                    ) {
                        Text("Always allow")
                    }
                }
            }
        }
    )
}
