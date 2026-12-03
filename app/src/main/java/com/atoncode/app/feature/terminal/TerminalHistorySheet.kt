package com.atoncode.app.feature.terminal

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.database.TerminalExecutionStatus
import com.atoncode.app.core.database.TerminalHistoryEntity
import com.atoncode.app.core.terminal.TerminalEnvironmentInfo
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalHistorySheet(
    historyEntries: List<TerminalHistoryEntity>,
    onRerunCommand: (String) -> Unit,
    onCopiedCommand: (String) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Terminal history",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${historyEntries.size} recorded command(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (historyEntries.isNotEmpty()) {
                    TextButton(
                        onClick = onClearHistory,
                        modifier = Modifier.testTag("terminal_clear_history_button")
                    ) {
                        Icon(
                            Icons.Rounded.DeleteSweep,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                        Text("Clear", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (historyEntries.isEmpty()) {
                Text(
                    text = "No commands executed yet, or history persistence is disabled in Settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(historyEntries, key = { it.id }) { entry ->
                        val statusTone = when (entry.status) {
                            TerminalExecutionStatus.COMPLETED -> StatusChipTone.SUCCESS
                            TerminalExecutionStatus.RUNNING -> StatusChipTone.INFO
                            TerminalExecutionStatus.TIMED_OUT, TerminalExecutionStatus.CANCELLED -> StatusChipTone.WARNING
                            else -> StatusChipTone.ERROR
                        }
                        val relTime = DateUtils.getRelativeTimeSpanString(
                            entry.startedAt,
                            System.currentTimeMillis(),
                            DateUtils.MINUTE_IN_MILLIS
                        ).toString()

                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "$ ${entry.commandText}",
                                        style = AtonMonoTypography.body.copy(fontWeight = FontWeight.Medium),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row {
                                        IconButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(entry.commandText))
                                                onCopiedCommand("Copied command")
                                            }
                                        ) {
                                            Icon(
                                                Icons.Rounded.ContentCopy,
                                                contentDescription = "Copy command",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                onRerunCommand(entry.commandText)
                                                onDismiss()
                                            }
                                        ) {
                                            Icon(
                                                Icons.Rounded.PlayArrow,
                                                contentDescription = "Re-run command",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusChip(
                                        text = buildString {
                                            append(entry.status.lowercase().replaceFirstChar { it.uppercase() })
                                            entry.exitCode?.let { append(" ($it)") }
                                        },
                                        tone = statusTone
                                    )
                                    Text(
                                        text = entry.riskLevel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = relTime,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (entry.outputSummary.isNotBlank()) {
                                    Text(
                                        text = entry.outputSummary,
                                        style = AtonMonoTypography.small,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TerminalEnvironmentDialog(
    info: TerminalEnvironmentInfo?,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val atonColors = LocalAtonColors.current

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Terminal environment", style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onRefresh, modifier = Modifier.testTag("refresh_env_button")) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh environment")
                }
            }
        },
        text = {
            if (info == null) {
                Text("Detecting Android shell capabilities…", style = MaterialTheme.typography.bodySmall)
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val availUtils = info.utilities.filter { it.isAvailable }.map { it.name }
                    val availDev = info.devTools.filter { it.isAvailable }
                    val missingDev = info.devTools.filter { !it.isAvailable }.map { it.name }

                    Text(
                        text = "Shell: ${info.shellPath ?: "Unavailable"}${info.shellVersion?.let { "\nVersion: $it" } ?: ""}",
                        style = AtonMonoTypography.small
                    )
                    Text(
                        text = "${info.androidUidSummary}\nCWD: ${info.currentWorkingDirectory}\nWorkspace: ${info.defaultWorkspaceDirectory}\nCache: ${info.appCacheDirectory}",
                        style = AtonMonoTypography.small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text("POSIX utilities (${availUtils.size})", style = MaterialTheme.typography.titleSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        availUtils.forEach { util ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest
                            ) {
                                Text(
                                    text = util,
                                    style = AtonMonoTypography.small,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Text("Dev tools detected", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = if (availDev.isEmpty()) {
                            "None detected in standard Android PATH"
                        } else {
                            availDev.joinToString(", ") { dt ->
                                if (!dt.version.isNullOrBlank()) "${dt.name} (${dt.version})" else dt.name
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (availDev.isEmpty()) atonColors.warning else atonColors.success
                    )

                    if (missingDev.isNotEmpty()) {
                        Text(
                            text = "Unavailable on device: ${missingDev.joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (info.limitations.isNotEmpty()) {
                        Text("Platform sandbox notes", style = MaterialTheme.typography.titleSmall)
                        info.limitations.forEach { note ->
                            Text(
                                text = "• $note",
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
