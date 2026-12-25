package com.atoncode.app.feature.github

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.github.GitHubApprovalDecision
import com.atoncode.app.core.github.GitHubApprovalRequest
import com.atoncode.app.core.github.GitHubRiskLevel
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens

@Composable
fun GitHubApprovalDialog(
    request: GitHubApprovalRequest,
    onDecision: (GitHubApprovalDecision) -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    val riskColor = when (request.riskLevel) {
        GitHubRiskLevel.CRITICAL, GitHubRiskLevel.HIGH -> themeTokens.status.danger
        GitHubRiskLevel.MEDIUM -> themeTokens.status.warning
        GitHubRiskLevel.LOW, GitHubRiskLevel.READ_ONLY -> themeTokens.accent.primary
    }
    val riskTone = when (request.riskLevel) {
        GitHubRiskLevel.CRITICAL, GitHubRiskLevel.HIGH -> StatusChipTone.ERROR
        GitHubRiskLevel.MEDIUM -> StatusChipTone.WARNING
        GitHubRiskLevel.LOW, GitHubRiskLevel.READ_ONLY -> StatusChipTone.INFO
    }

    AlertDialog(
        onDismissRequest = { onDecision(GitHubApprovalDecision.DENY) },
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = themeTokens.surface.surfaceHigh,
        icon = {
            Icon(
                imageVector = if (request.riskLevel == GitHubRiskLevel.CRITICAL || request.riskLevel == GitHubRiskLevel.HIGH) {
                    Icons.Rounded.Warning
                } else {
                    Icons.Rounded.Shield
                },
                contentDescription = "GitHub operation risk warning",
                tint = riskColor
            )
        },
        title = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(request.actionTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                StatusChip(
                    text = "${request.category.label} · ${request.riskLevel.label}",
                    tone = riskTone
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(request.actionSummary, style = MaterialTheme.typography.bodyMedium)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = themeTokens.surface.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Repository: ${request.repoFullName}",
                            style = AtonMonoTypography.small.copy(fontWeight = FontWeight.Medium)
                        )
                        request.targetBranch?.let {
                            Text(
                                text = "Branch: $it",
                                style = AtonMonoTypography.small,
                                color = themeTokens.text.secondary
                            )
                        }
                        Text(
                            text = "Target: ${request.affectedTarget}",
                            style = AtonMonoTypography.small,
                            color = themeTokens.text.secondary
                        )
                    }
                }
                if (!request.allowAlwaysOption) {
                    Text(
                        text = "High-impact or destructive GitHub actions always require explicit per-action confirmation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = themeTokens.text.secondary
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (request.allowAlwaysOption) {
                    Button(
                        onClick = { onDecision(GitHubApprovalDecision.ALLOW_CATEGORY_ALWAYS) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = themeTokens.surface.card,
                            contentColor = themeTokens.text.primary
                        ),
                        modifier = Modifier.testTag("github_approve_always_btn")
                    ) {
                        Text("Always")
                    }
                }
                Button(
                    onClick = { onDecision(GitHubApprovalDecision.APPROVE_ONCE) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("github_approve_once_btn"),
                    colors = if (request.riskLevel == GitHubRiskLevel.CRITICAL || request.riskLevel == GitHubRiskLevel.HIGH) {
                        ButtonDefaults.buttonColors(
                            containerColor = themeTokens.fill.destructive,
                            contentColor = themeTokens.fill.onDestructive
                        )
                    } else {
                        ButtonDefaults.buttonColors(
                            containerColor = themeTokens.fill.primary,
                            contentColor = themeTokens.fill.onPrimary
                        )
                    }
                ) {
                    Text("Approve")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = { onDecision(GitHubApprovalDecision.DENY) },
                modifier = Modifier.testTag("github_deny_btn")
            ) {
                Text("Deny")
            }
        }
    )
}
