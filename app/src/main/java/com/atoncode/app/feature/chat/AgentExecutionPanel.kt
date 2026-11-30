package com.atoncode.app.feature.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.agent.AgentPhase
import com.atoncode.app.core.agent.AgentState
import com.atoncode.app.core.database.AgentTaskEntity
import com.atoncode.app.core.database.AgentTaskStatus
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.PermissionMode

@Composable
fun AgentExecutionPanel(
    agentState: AgentState,
    permissionMode: PermissionMode,
    activeChangesCount: Int,
    tasksCount: Int,
    latestPlanTask: AgentTaskEntity?,
    onStopAgent: () -> Unit,
    onUndoLast: () -> Unit,
    onOpenTaskHistory: () -> Unit,
    onOpenPermissionModePicker: () -> Unit,
    onApprovePlanAndBuild: (AgentTaskEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    val showStatusStrip = agentState.isRunning ||
        agentState.phase != AgentPhase.IDLE ||
        activeChangesCount > 0 ||
        tasksCount > 0

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (showStatusStrip) {
            val borderColor = when {
                agentState.isRunning -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                agentState.phase == AgentPhase.FAILED -> MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                else -> atonColors.subtleBorder
            }
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("agent_execution_panel")
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (agentState.isRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = if (agentState.phase == AgentPhase.FAILED) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = if (agentState.phase == AgentPhase.FAILED) MaterialTheme.colorScheme.error else atonColors.success,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = agentState.statusText.ifBlank { "Agent ready (${agentState.mode.label})" },
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (agentState.isRunning) {
                            TextButton(
                                onClick = onStopAgent,
                                modifier = Modifier.testTag("stop_agent_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = "Stop agent",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Stop", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (agentState.currentIteration > 0) {
                            Text(
                                text = "Step ${agentState.currentIteration}/${agentState.maxIterations}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (agentState.inspectedFiles.isNotEmpty()) {
                            Text(
                                text = "Read ${agentState.inspectedFiles.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (agentState.modifiedFiles.isNotEmpty()) {
                            Text(
                                text = "Edited ${agentState.modifiedFiles.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = atonColors.success
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))

                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.extraSmall)
                                .clickable(onClick = onOpenPermissionModePicker)
                                .testTag("permission_mode_chip")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = "Permission mode",
                                    modifier = Modifier.size(12.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = permissionMode.label,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }

                        if (activeChangesCount > 0 && !agentState.isRunning) {
                            Surface(
                                shape = MaterialTheme.shapes.extraSmall,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.extraSmall)
                                    .clickable(onClick = onUndoLast)
                                    .testTag("undo_last_change_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                                        contentDescription = "Undo last change",
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Undo", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        if (tasksCount > 0) {
                            Surface(
                                shape = MaterialTheme.shapes.extraSmall,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.extraSmall)
                                    .clickable(onClick = onOpenTaskHistory)
                                    .testTag("open_task_history_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = "Tasks and diffs",
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Tasks ($tasksCount)", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = !agentState.isRunning &&
                latestPlanTask != null &&
                latestPlanTask.status == AgentTaskStatus.PLAN_READY
        ) {
            latestPlanTask?.let { planTask ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = atonColors.planContainer,
                    border = BorderStroke(1.dp, atonColors.planAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Plan Ready (Read-Only Verified)",
                                style = MaterialTheme.typography.titleSmall,
                                color = atonColors.planAccent
                            )
                            Text(
                                text = "Approve this plan to switch to Build Mode and apply changes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { onApprovePlanAndBuild(planTask) },
                            modifier = Modifier.testTag("approve_plan_build_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Build,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Build")
                        }
                    }
                }
            }
        }
    }
}
