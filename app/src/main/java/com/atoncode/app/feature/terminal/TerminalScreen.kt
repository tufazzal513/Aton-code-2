package com.atoncode.app.feature.terminal

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.database.TerminalExecutionStatus
import com.atoncode.app.core.terminal.TerminalForegroundService
import com.atoncode.app.core.terminal.TerminalSessionSnapshot
import com.atoncode.app.core.ui.theme.JetBrainsMonoFontFamily
import com.atoncode.app.core.ui.theme.LocalAtonColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TerminalScreen(
    viewModel: TerminalViewModel,
    onBack: () -> Unit,
    showBackButton: Boolean = false,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val atonColors = LocalAtonColors.current
    val active = uiState.activeSession
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val outputListState = rememberLazyListState()
    val inputFocusRequester = remember { FocusRequester() }

    var sessionForActions by remember { mutableStateOf<TerminalSessionSnapshot?>(null) }
    var renameDraft by remember { mutableStateOf("") }

    val isTermuxInstalled = remember(context) {
        runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo("com.termux", 0)
            true
        }.getOrDefault(false)
    }

    LaunchedEffect(uiState.sessions.size) {
        if (uiState.sessions.isNotEmpty()) {
            runCatching {
                TerminalForegroundService.startOrUpdate(context, uiState.sessions.size)
            }
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        modifier = modifier.fillMaxSize(),
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.width(292.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(vertical = 12.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Text(
                            text = "ATON Terminal",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${uiState.sessions.size} session(s) · Long press to rename or kill",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = atonColors.subtleBorder
                    )

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(uiState.sessions, key = { _, s -> s.id }) { idx, sess ->
                            val isSelected = sess.id == active?.id
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary else atonColors.subtleBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.medium)
                                    .combinedClickable(
                                        onClick = {
                                            viewModel.selectSession(sess.id)
                                            scope.launch { drawerState.close() }
                                        },
                                        onLongClick = {
                                            sessionForActions = sess
                                            renameDraft = sess.title
                                        }
                                    )
                                    .testTag("terminal_drawer_session_${sess.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        shape = MaterialTheme.shapes.extraSmall,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        }
                                    ) {
                                        Text(
                                            text = "[${idx + 1}]",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = sess.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = sess.currentWorkingDirectory,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (sess.isRunning) {
                                        Surface(
                                            shape = MaterialTheme.shapes.extraSmall,
                                            color = atonColors.success.copy(alpha = 0.2f)
                                        ) {
                                            Text(
                                                text = "RUN",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = atonColors.success,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = atonColors.subtleBorder
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    drawerState.close()
                                    inputFocusRequester.requestFocus()
                                    keyboardController?.show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("terminal_drawer_keyboard_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Keyboard,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Keyboard")
                        }
                        Button(
                            onClick = {
                                viewModel.createNewSession()
                                scope.launch { drawerState.close() }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("terminal_new_session_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("New")
                        }
                    }
                }
            }
        }
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    navigationIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (showBackButton) {
                                IconButton(
                                    onClick = onBack,
                                    modifier = Modifier.testTag("terminal_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Back"
                                    )
                                }
                            }
                            IconButton(
                                onClick = { scope.launch { drawerState.open() } },
                                modifier = Modifier.testTag("terminal_drawer_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Menu,
                                    contentDescription = "Terminal sessions drawer"
                                )
                            }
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
                        if (isTermuxInstalled) {
                            IconButton(
                                onClick = {
                                    val cwd = active?.currentWorkingDirectory
                                    if (!cwd.isNullOrBlank()) {
                                        clipboard.setText(AnnotatedString("cd \"$cwd\""))
                                    }
                                    val launchIntent = context.packageManager.getLaunchIntentForPackage("com.termux")
                                    if (launchIntent != null) {
                                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        runCatching { context.startActivity(launchIntent) }
                                            .onSuccess {
                                                viewModel.showMessage("Opened Termux (copied cd command)")
                                            }
                                            .onFailure { err ->
                                                viewModel.showMessage("Unable to open Termux: ${err.message}")
                                            }
                                    } else {
                                        viewModel.showMessage("Termux launcher activity unavailable.")
                                    }
                                },
                                modifier = Modifier.testTag("open_in_termux_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = "Open in Termux"
                                )
                            }
                        }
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
                    focusRequester = inputFocusRequester,
                    onCommandInputChange = viewModel::updateCommandInput,
                    onStdinInputChange = viewModel::updateStdinInput,
                    onRunCommand = { viewModel.runCommand() },
                    onSendStdin = viewModel::sendStdin,
                    onStopProcess = viewModel::stopActiveCommand,
                    onControlKey = viewModel::sendControlKey,
                    onPageUp = {
                        scope.launch {
                            val target = (outputListState.firstVisibleItemIndex - 12).coerceAtLeast(0)
                            outputListState.animateScrollToItem(target)
                        }
                    },
                    onPageDown = {
                        scope.launch {
                            val last = (uiState.outputLines.size - 1).coerceAtLeast(0)
                            val target = (outputListState.firstVisibleItemIndex + 12).coerceAtMost(last)
                            outputListState.animateScrollToItem(target)
                        }
                    },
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
                        onQuickCommand = { cmd -> viewModel.runCommand(cmd) },
                        listState = outputListState
                    )
                }
            }
        }
    }

    sessionForActions?.let { targetSess ->
        AlertDialog(
            onDismissRequest = { sessionForActions = null },
            title = { Text("Manage ${targetSess.title}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = renameDraft,
                        onValueChange = { renameDraft = it },
                        label = { Text("Session name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("terminal_session_rename_input")
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            viewModel.closeSession(targetSess.id)
                            sessionForActions = null
                        },
                        modifier = Modifier.testTag("terminal_session_kill_button")
                    ) {
                        Text("Kill", color = MaterialTheme.colorScheme.error)
                    }
                    Button(
                        onClick = {
                            viewModel.renameSession(targetSess.id, renameDraft)
                            sessionForActions = null
                        },
                        enabled = renameDraft.isNotBlank(),
                        modifier = Modifier.testTag("terminal_session_rename_save_button")
                    ) {
                        Text("Rename")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { sessionForActions = null }) {
                    Text("Cancel")
                }
            }
        )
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
