package com.atoncode.app.feature.terminal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.database.TerminalExecutionStatus
import com.atoncode.app.core.terminal.TerminalSessionSnapshot
import com.atoncode.app.core.ui.theme.JetBrainsMonoFontFamily
import com.atoncode.app.core.ui.theme.LocalAtonColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalScreen(
    viewModel: TerminalViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val atonColors = LocalAtonColors.current
    val active = uiState.activeSession

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("terminal_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = active?.title ?: "Terminal",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            active?.let { sess ->
                                val statusColor = when {
                                    sess.isRunning -> MaterialTheme.colorScheme.primary
                                    sess.lastCommandStatus == TerminalExecutionStatus.COMPLETED -> atonColors.success
                                    sess.lastCommandStatus == TerminalExecutionStatus.TIMED_OUT ||
                                        sess.lastCommandStatus == TerminalExecutionStatus.CANCELLED -> atonColors.warning
                                    sess.lastCommandStatus != null -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                val badgeText = when {
                                    sess.isRunning -> "Running"
                                    sess.lastExitCode != null -> "Exit ${sess.lastExitCode}"
                                    sess.lastCommandStatus != null -> sess.lastCommandStatus
                                    else -> "Idle"
                                }
                                Surface(
                                    shape = MaterialTheme.shapes.extraSmall,
                                    color = statusColor.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = badgeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = statusColor,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        val shellSummary = uiState.environmentInfo?.shellPath ?: "POSIX Sandbox"
                        Text(
                            text = "$shellSummary · ${uiState.preferences.terminalApprovalMode.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.setEnvironmentDialogVisible(true) },
                        modifier = Modifier.testTag("terminal_environment_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = "Terminal environment info"
                        )
                    }
                    IconButton(
                        onClick = { viewModel.setHistorySheetVisible(true) },
                        modifier = Modifier.testTag("terminal_history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = "Command history"
                        )
                    }
                    IconButton(
                        onClick = viewModel::clearActiveOutput,
                        modifier = Modifier.testTag("terminal_clear_output_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ClearAll,
                            contentDescription = "Clear terminal output"
                        )
                    }
                    IconButton(
                        onClick = viewModel::createNewSession,
                        modifier = Modifier.testTag("terminal_new_session_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "New terminal session"
                        )
                    }
                }
            )
        },
        bottomBar = {
            TerminalCommandInput(
                commandInput = uiState.commandInput,
                stdinInput = uiState.stdinInput,
                isRunning = active?.isRunning == true,
                activeCommandText = active?.activeCommandText,
                hasCommandHistory = !active?.commandHistory.isNullOrEmpty(),
                onCommandInputChange = viewModel::updateCommandInput,
                onStdinInputChange = viewModel::updateStdinInput,
                onRunCommand = { viewModel.runCommand() },
                onSendStdin = viewModel::sendStdin,
                onStopProcess = viewModel::stopActiveCommand,
                onHistoryUp = viewModel::navigateHistoryUp,
                onHistoryDown = viewModel::navigateHistoryDown,
                onQuickShortcut = { cmd -> viewModel.runCommand(cmd) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Multi-session tabs
            if (uiState.sessions.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, atonColors.subtleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(uiState.sessions, key = { it.id }) { sess ->
                            TerminalSessionTabChip(
                                session = sess,
                                isSelected = sess.id == active?.id,
                                onSelect = { viewModel.selectSession(sess.id) },
                                onClose = { viewModel.closeSession(sess.id) }
                            )
                        }
                    }
                }
            }

            // Working directory + SAF notice banner
            active?.let { sess ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, atonColors.subtleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = sess.currentWorkingDirectory,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("terminal_cwd_text")
                            )
                        }
                        sess.workingDirectoryResolution?.safLimitationNotice?.let { safNotice ->
                            Text(
                                text = safNotice,
                                style = MaterialTheme.typography.labelSmall,
                                color = atonColors.warning,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                TerminalOutputView(
                    lines = uiState.outputLines,
                    fontSizeSp = uiState.preferences.terminalFontSizeSp,
                    autoScroll = uiState.preferences.terminalAutoScroll,
                    isTruncated = active?.outputTruncated == true,
                    truncationNotice = active?.truncationNotice,
                    onQuickCommand = { cmd -> viewModel.runCommand(cmd) }
                )
            }
        }
    }

    uiState.pendingApproval?.let { req ->
        TerminalApprovalDialog(
            request = req,
            onDecision = viewModel::resolveApproval
        )
    }

    if (uiState.showHistorySheet) {
        TerminalHistorySheet(
            historyEntries = uiState.historyEntries,
            onRerunCommand = { cmd -> viewModel.runCommand(cmd) },
            onCopiedCommand = viewModel::showMessage,
            onClearHistory = viewModel::clearPersistedHistory,
            onDismiss = { viewModel.setHistorySheetVisible(false) }
        )
    }

    if (uiState.showEnvironmentDialog) {
        TerminalEnvironmentDialog(
            info = uiState.environmentInfo,
            onRefresh = viewModel::refreshEnvironment,
            onDismiss = { viewModel.setEnvironmentDialogVisible(false) }
        )
    }
}

@Composable
private fun TerminalSessionTabChip(
    session: TerminalSessionSnapshot,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit
) {
    val atonColors = LocalAtonColors.current
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (isSelected) MaterialTheme.colorScheme.primary else atonColors.subtleBorder
        ),
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onSelect)
            .testTag("terminal_session_tab_${session.id}")
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (session.isRunning) {
                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(6.dp)
                ) {}
            }
            Text(
                text = session.title,
                style = MaterialTheme.typography.labelMedium,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Close ${session.title}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(16.dp)
                    .clickable(onClick = onClose)
                    .testTag("terminal_close_session_${session.id}")
            )
        }
    }
}
