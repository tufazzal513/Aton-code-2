package com.atoncode.app.feature.github

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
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
import com.atoncode.app.core.ui.theme.LocalAtonColors

@Composable
fun GitHubApprovalDialog(
    request: GitHubApprovalRequest,
    onDecision: (GitHubApprovalDecision) -> Unit
) {
    val semantic = LocalAtonColors.current
    val riskColor = when (request.riskLevel) {
        GitHubRiskLevel.CRITICAL, GitHubRiskLevel.HIGH -> MaterialTheme.colorScheme.error
        GitHubRiskLevel.MEDIUM -> semantic.warning
        GitHubRiskLevel.LOW, GitHubRiskLevel.READ_ONLY -> MaterialTheme.colorScheme.primary
    }

    AlertDialog(
        onDismissRequest = { onDecision(GitHubApprovalDecision.DENY) },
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
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(request.actionTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = riskColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, riskColor.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = "${request.category.label} · ${request.riskLevel.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = riskColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(request.actionSummary, style = MaterialTheme.typography.bodyMedium)
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, semantic.subtleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Repository: ${request.repoFullName}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium
                        )
                        request.targetBranch?.let {
                            Text("Branch: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            text = "Target: ${request.affectedTarget}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!request.allowAlwaysOption) {
                    Text(
                        text = "High-impact or destructive GitHub actions always require explicit per-action confirmation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (request.allowAlwaysOption) {
                    OutlinedButton(
                        onClick = { onDecision(GitHubApprovalDecision.ALLOW_CATEGORY_ALWAYS) },
                        modifier = Modifier.testTag("github_approve_always_btn")
                    ) {
                        Text("Always")
                    }
                }
                Button(
                    onClick = { onDecision(GitHubApprovalDecision.APPROVE_ONCE) },
                    modifier = Modifier.testTag("github_approve_once_btn"),
                    colors = if (request.riskLevel == GitHubRiskLevel.CRITICAL || request.riskLevel == GitHubRiskLevel.HIGH) {
                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.buttonColors()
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
