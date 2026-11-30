package com.atoncode.app.feature.chat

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.agent.DiffEngine
import com.atoncode.app.core.agent.FileDiffSummary
import com.atoncode.app.core.database.AgentTaskEntity
import com.atoncode.app.core.database.FileChangeEntity
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.PermissionMode

@Composable
fun AgentTaskHistoryDialog(
    tasks: List<AgentTaskEntity>,
    fileChanges: List<FileChangeEntity>,
    onUndoChange: (String) -> Unit,
    onRollbackTask: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val atonColors = LocalAtonColors.current
    var expandedChangeId by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Agent Tasks & File Changes") },
        text = {
            if (tasks.isEmpty() && fileChanges.isEmpty()) {
                Text(
                    text = "No agent tasks or file changes recorded in this session yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(tasks, key = { it.id }) { task ->
                        val taskChanges = fileChanges.filter { it.taskId == task.id }
                        val activeTaskChanges = taskChanges.filter { !it.isUndone }
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, atonColors.subtleBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${task.mode} · ${task.status}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${task.iterationsUsed} steps · ${task.toolCallsCount} tools",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = task.taskDescription,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                task.errorSummary?.let { err ->
                                    Text(
                                        text = err,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }

                                taskChanges.forEach { change ->
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, atonColors.subtleBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                expandedChangeId = if (expandedChangeId == change.id) null else change.id
                                            }
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "${change.operationType}: ${change.filePath}${change.newFilePath?.let { " → $it" }.orEmpty()}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = if (change.isUndone) "Undone" else "+${change.addedLines} -${change.removedLines} ~${change.modifiedLines}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (change.isUndone) MaterialTheme.colorScheme.onSurfaceVariant else atonColors.success
                                                    )
                                                }
                                                if (!change.isUndone) {
                                                    TextButton(
                                                        onClick = { onUndoChange(change.id) },
                                                        modifier = Modifier.testTag("undo_change_${change.id}")
                                                    ) {
                                                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo", modifier = Modifier.size(14.dp))
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text("Undo")
                                                    }
                                                }
                                            }
                                            if (expandedChangeId == change.id && change.diffText.isNotBlank()) {
                                                UnifiedDiffBox(
                                                    diff = FileDiffSummary(
                                                        filePath = change.filePath,
                                                        newFilePath = change.newFilePath,
                                                        operationType = change.operationType,
                                                        addedLines = change.addedLines,
                                                        removedLines = change.removedLines,
                                                        modifiedLines = change.modifiedLines,
                                                        unifiedDiff = change.diffText,
                                                        beforePreview = null,
                                                        afterPreview = null,
                                                        beforeHash = change.previousHash,
                                                        afterHash = change.newHash
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }

                                if (activeTaskChanges.isNotEmpty()) {
                                    OutlinedButton(
                                        onClick = { onRollbackTask(task.id) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("rollback_task_${task.id}")
                                    ) {
                                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Rollback Task (${activeTaskChanges.size} changes)")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun PermissionModePickerDialog(
    currentMode: PermissionMode,
    onSelectMode: (PermissionMode) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Agent Permission Mode") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PermissionMode.entries.forEach { mode ->
                    val selected = mode == currentMode
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectMode(mode)
                                onDismiss()
                            }
                            .testTag("permission_mode_option_${mode.name.lowercase()}"),
                        shape = MaterialTheme.shapes.medium,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else LocalAtonColors.current.subtleBorder
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(mode.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                mode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
