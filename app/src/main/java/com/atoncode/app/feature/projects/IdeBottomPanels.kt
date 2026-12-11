package com.atoncode.app.feature.projects

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WrapText
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atoncode.app.core.files.GitFileStatus
import com.atoncode.app.core.files.IdeRunConfig
import com.atoncode.app.core.files.IdeRunLogLine
import com.atoncode.app.core.files.IdeRunTargetType
import com.atoncode.app.core.github.GitHubWorkspaceSyncStatus
import com.atoncode.app.core.shell.KeyModifier
import com.atoncode.app.core.shell.TerminalExtraKeys
import com.atoncode.app.core.terminal.TerminalAnsiParser
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.app.core.terminal.TerminalApprovalDecision
import com.atoncode.app.core.terminal.TerminalApprovalRequest
import com.atoncode.app.core.terminal.TerminalOutputType
import com.atoncode.app.core.terminal.TerminalSessionSnapshot
import com.atoncode.app.core.ui.components.FileTypeIcon
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.IdeColors
import com.atoncode.app.core.ui.theme.IdeDimensions
import com.atoncode.app.core.ui.theme.IdeTypography
import com.atoncode.app.domain.model.CommandRiskLevel
import com.atoncode.app.feature.editor.CodeDiagnostic
import com.atoncode.app.feature.editor.DiagnosticSeverity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class ProblemsScopeFilter { ALL_FILES, CURRENT_FILE }
private enum class ProblemsSeverityFilter { ALL, ERRORS_ONLY, WARNINGS_PLUS, TODO_ONLY }

private val runOutputUrlRegex = Regex("https?://[^\\s<>\"'\\)\\]]+")

@Composable
fun RunToolWindowContent(
    projectName: String,
    runConfigs: List<IdeRunConfig>,
    selectedRunConfig: IdeRunConfig?,
    runOutputLines: List<IdeRunLogLine>,
    isRunActive: Boolean,
    runExitCode: Int?,
    runDurationMs: Long?,
    onOpenConfigDialog: () -> Unit,
    onRunSelected: () -> Unit,
    onStopRun: () -> Unit,
    onClearOutput: () -> Unit,
    onCopyOutput: (String) -> Unit,
    runStartedAtMs: Long? = null,
    onRerunSelected: () -> Unit = {
        if (isRunActive) onStopRun()
        onRunSelected()
    },
    onOpenInTerminal: () -> Unit = {}
) {
    val ide = IdeColors.current()
    val tokens = LocalAtonTokens.current
    val listState = rememberLazyListState()
    var autoScrollToEnd by remember { mutableStateOf(true) }
    var softWrapLines by remember { mutableStateOf(true) }
    var elapsedSec by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isRunActive, runStartedAtMs) {
        if (!isRunActive || runStartedAtMs == null) {
            elapsedSec = 0L
            return@LaunchedEffect
        }
        while (isRunActive) {
            elapsedSec = ((System.currentTimeMillis() - runStartedAtMs).coerceAtLeast(0L)) / 1000L
            delay(1000L)
        }
    }

    LaunchedEffect(runOutputLines.size, autoScrollToEnd) {
        if (autoScrollToEnd && runOutputLines.isNotEmpty()) {
            listState.animateScrollToItem(runOutputLines.lastIndex)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Control bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ide.panelBg)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = ide.runChipBg,
                border = BorderStroke(1.dp, ide.border),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onOpenConfigDialog)
                    .testTag("run_panel_config_picker")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Configure run profile",
                        tint = ide.muted,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = selectedRunConfig?.name ?: projectName,
                        style = IdeTypography.tabs.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                        color = ide.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 160.dp)
                    )
                    selectedRunConfig?.let { cfg ->
                        TargetBadgeChip(targetType = cfg.targetType)
                    }
                }
            }

            if (isRunActive) {
                Button(
                    onClick = onStopRun,
                    shape = RoundedCornerShape(6.dp),
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ide.error, contentColor = Color.White),
                    modifier = Modifier
                        .height(28.dp)
                        .testTag("run_panel_stop_button")
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Stop", fontSize = 11.sp)
                }
            } else {
                Button(
                    onClick = onRunSelected,
                    shape = RoundedCornerShape(6.dp),
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ide.ok, contentColor = Color.White),
                    modifier = Modifier
                        .height(28.dp)
                        .testTag("run_panel_execute_button")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Run", fontSize = 11.sp)
                }
            }

            IconButton(
                onClick = onRerunSelected,
                modifier = Modifier
                    .size(28.dp)
                    .testTag("run_panel_rerun_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Rerun configuration",
                    tint = ide.accentTextLight,
                    modifier = Modifier.size(16.dp)
                )
            }

            if (isRunActive) {
                val mm = elapsedSec / 60
                val ss = elapsedSec % 60
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = ide.accent.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = "%02d:%02d".format(mm, ss),
                        style = IdeTypography.statusBar,
                        color = ide.accentTextLight,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            } else if (runExitCode != null) {
                val ok = runExitCode == 0
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = (if (ok) ide.ok else ide.error).copy(alpha = 0.16f)
                ) {
                    Text(
                        text = buildString {
                            append("exit $runExitCode")
                            if (runDurationMs != null && runDurationMs > 0L) {
                                append(" · ${runDurationMs}ms")
                            }
                        },
                        style = IdeTypography.statusBar,
                        color = if (ok) ide.ok else ide.error,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            IconButton(
                onClick = { autoScrollToEnd = !autoScrollToEnd },
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (autoScrollToEnd) ide.selection else Color.Transparent)
                    .testTag("run_panel_autoscroll_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.VerticalAlignBottom,
                    contentDescription = if (autoScrollToEnd) "Auto-scroll enabled" else "Auto-scroll paused",
                    tint = if (autoScrollToEnd) ide.accentTextLight else ide.muted,
                    modifier = Modifier.size(15.dp)
                )
            }
            IconButton(
                onClick = { softWrapLines = !softWrapLines },
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (softWrapLines) ide.selection else Color.Transparent)
                    .testTag("run_panel_wrap_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.WrapText,
                    contentDescription = if (softWrapLines) "Soft wrap enabled" else "Soft wrap disabled",
                    tint = if (softWrapLines) ide.accentTextLight else ide.muted,
                    modifier = Modifier.size(15.dp)
                )
            }

            if (runOutputLines.isNotEmpty()) {
                IconButton(
                    onClick = {
                        onCopyOutput(runOutputLines.joinToString("\n") { it.text })
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy run output",
                        tint = ide.muted,
                        modifier = Modifier.size(15.dp)
                    )
                }
                IconButton(
                    onClick = onClearOutput,
                    modifier = Modifier
                        .size(28.dp)
                        .testTag("run_panel_clear_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ClearAll,
                        contentDescription = "Clear run console",
                        tint = ide.muted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = ide.border)

        if (runOutputLines.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val activeName = selectedRunConfig?.name ?: "Run"
                val activeCmd = selectedRunConfig?.command ?: "ls -la"
                Text(
                    text = "Ready: $activeName (${runConfigs.size} configuration${if (runConfigs.size == 1) "" else "s"} detected)",
                    style = IdeTypography.tabs.copy(fontWeight = FontWeight.SemiBold),
                    color = ide.text
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = ide.panelBg,
                    border = BorderStroke(1.dp, ide.border)
                ) {
                    Text(
                        text = if (selectedRunConfig?.targetType == IdeRunTargetType.HTML_PREVIEW) {
                            "Preview file: $activeCmd"
                        } else {
                            "$ $activeCmd"
                        },
                        style = AtonMonoTypography.small,
                        color = ide.accentTextLight,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onRunSelected,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ide.accent, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Run $activeName", fontSize = 12.sp)
                    }
                    TextButton(onClick = onOpenConfigDialog) {
                        Text("Configure…", color = ide.accentTextLight, fontSize = 12.sp)
                    }
                }
            }
        } else {
            val hScroll = rememberScrollState()
            val listMod = Modifier
                .weight(1f)
                .fillMaxWidth()
                .let { if (softWrapLines) it else it.horizontalScroll(hScroll) }
                .padding(horizontal = 10.dp, vertical = 6.dp)
            LazyColumn(
                state = listState,
                modifier = listMod,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(runOutputLines, key = { it.id }) { line ->
                    val lineColor = when {
                        line.isStderr -> ide.error
                        line.isSystem -> ide.accentTextLight
                        else -> ide.text
                    }
                    val rendered = remember(line.text, lineColor, ide.accentTextLight) {
                        annotateRunLineUrls(TerminalAnsiParser.parse(line.text, lineColor, tokens.terminal), ide.accentTextLight)
                    }
                    Text(
                        text = rendered,
                        style = AtonMonoTypography.small.copy(fontSize = 11.5.sp, lineHeight = 16.sp),
                        color = lineColor,
                        softWrap = softWrapLines
                    )
                }
            }
            if (!isRunActive && runExitCode != null) {
                HorizontalDivider(thickness = 1.dp, color = ide.border)
                Text(
                    text = "Process finished with exit code $runExitCode" +
                        (if (runDurationMs != null && runDurationMs > 0L) " (${runDurationMs}ms)" else ""),
                    style = IdeTypography.statusBar,
                    color = if (runExitCode == 0) ide.ok else ide.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ide.panelBg)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

private fun annotateRunLineUrls(base: AnnotatedString, linkColor: Color): AnnotatedString {
    val text = base.text
    val matches = runOutputUrlRegex.findAll(text).toList()
    if (matches.isEmpty()) return base
    return buildAnnotatedString {
        append(base)
        for (match in matches) {
            val url = match.value.trimEnd('.', ',', ';', ':')
            val end = match.range.first + url.length
            addLink(
                url = LinkAnnotation.Url(
                    url = url,
                    styles = TextLinkStyles(
                        style = SpanStyle(
                            color = linkColor,
                            textDecoration = TextDecoration.Underline
                        )
                    )
                ),
                start = match.range.first,
                end = end
            )
        }
    }
}

@Composable
private fun TargetBadgeChip(targetType: IdeRunTargetType) {
    val ide = IdeColors.current()
    val (label, tint) = when (targetType) {
        IdeRunTargetType.SHELL_COMMAND -> "Shell" to ide.accentTextLight
        IdeRunTargetType.HTML_PREVIEW -> "HTML" to ide.warning
    }
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = tint.copy(alpha = 0.16f)
    ) {
        Text(
            text = label,
            style = IdeTypography.statusBar.copy(fontWeight = FontWeight.SemiBold),
            color = tint,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
        )
    }
}

@Composable
fun TerminalToolWindowContent(
    projectPath: String,
    snapshot: TerminalSessionSnapshot?,
    commandInput: String,
    stdinInput: String,
    onCommandInputChange: (String) -> Unit,
    onStdinInputChange: (String) -> Unit,
    onRunCommand: (String?) -> Unit,
    onSendStdin: () -> Unit,
    onStopCommand: () -> Unit,
    onSendCtrlC: () -> Unit,
    onHistoryUp: () -> Unit,
    onHistoryDown: () -> Unit,
    onClearOutput: () -> Unit,
    /** Writes bytes (from the extra-keys bar) straight to the process stdin. */
    onSendSpecialKeys: (String) -> Unit = {}
) {
    val ide = IdeColors.current()
    val tokens = LocalAtonTokens.current
    val lines = snapshot?.outputLines.orEmpty()
    val listState = rememberLazyListState()
    val cwdLabel = snapshot?.currentWorkingDirectory?.ifBlank { projectPath } ?: projectPath
    val safNotice = snapshot?.workingDirectoryResolution?.safLimitationNotice
    val isRunning = snapshot?.isRunning == true

    // Extra-keys state: which modifier is armed, and whether the bar is shown.
    // Shown by default (a phone keyboard has no Ctrl/Alt/Tab/arrows at all); the
    // header "⌘" chip hides it when the user wants the screen space back.
    var extraKeysState by remember { mutableStateOf(TerminalExtraKeys.State()) }
    var extraKeysEnabled by remember { mutableStateOf(true) }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(extraKeysEnabled, extraKeysState) {
        // Keep the IME attached while a modifier is armed so the next key lands on the pty.
        if (extraKeysEnabled && (extraKeysState.ctrlArmed || extraKeysState.altArmed)) {
            keyboardController?.show()
        }
    }

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) {
            listState.animateScrollToItem(lines.lastIndex)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ide.panelBg)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = cwdLabel,
                style = IdeTypography.statusBar,
                color = ide.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isRunning) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = ide.error.copy(alpha = 0.16f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = onStopCommand)
                        .testTag("terminal_stop_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = "Stop command", tint = ide.error, modifier = Modifier.size(12.dp))
                        Text("Stop", style = IdeTypography.statusBar, color = ide.error)
                    }
                }
            }
            IconButton(
                onClick = onClearOutput,
                modifier = Modifier
                    .size(26.dp)
                    .testTag("terminal_clear_button")
            ) {
                Icon(Icons.Rounded.ClearAll, contentDescription = "Clear terminal", tint = ide.muted, modifier = Modifier.size(15.dp))
            }
            // Toggles the extra-keys bar so Ctrl/Alt/arrows are reachable while
            // typing a command (not only while one is running).
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = if (extraKeysEnabled) ide.accent.copy(alpha = 0.24f) else ide.editorBg,
                border = BorderStroke(1.dp, if (extraKeysEnabled) ide.accent else ide.border),
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable {
                        extraKeysEnabled = !extraKeysEnabled
                        if (extraKeysEnabled) keyboardController?.show()
                    }
                    .testTag("terminal_extra_keys_toggle")
            ) {
                Text(
                    text = "⌘",
                    style = AtonMonoTypography.small,
                    color = if (extraKeysEnabled) ide.accent else ide.muted,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }

        if (!safNotice.isNullOrBlank()) {
            Text(
                text = safNotice,
                style = IdeTypography.statusBar,
                color = ide.warning,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ide.warning.copy(alpha = 0.1f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }

        // Quick command chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ide.panelBg)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("pwd", "ls -la", "git status", "env", "python3 --version").forEach { quickCmd ->
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = ide.editorBg,
                    border = BorderStroke(1.dp, ide.border),
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { onRunCommand(quickCmd) }
                ) {
                    Text(
                        text = quickCmd,
                        style = IdeTypography.statusBar,
                        color = ide.muted,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = ide.border)

        // Output log
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (lines.isEmpty()) {
                item(key = "empty_hint") {
                    Text(
                        text = "ATON shell ready in $cwdLabel. Enter a command below.",
                        style = AtonMonoTypography.small.copy(fontSize = 11.5.sp),
                        color = ide.muted
                    )
                }
            } else {
                items(lines, key = { it.id }) { line ->
                    val defaultColor = when (line.type) {
                        TerminalOutputType.COMMAND_INPUT -> ide.accentTextLight
                        TerminalOutputType.STDERR -> ide.error
                        TerminalOutputType.SYSTEM, TerminalOutputType.STATUS -> ide.muted
                        TerminalOutputType.STDOUT -> ide.text
                    }
                    val rendered = if (line.type == TerminalOutputType.COMMAND_INPUT) {
                        "$ ${line.text}"
                    } else {
                        line.text
                    }
                    Text(
                        text = TerminalAnsiParser.parse(rendered, defaultColor),
                        style = AtonMonoTypography.small.copy(
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            fontWeight = if (line.type == TerminalOutputType.COMMAND_INPUT) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = defaultColor
                    )
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = ide.border)

        // Extra-keys bar: the phone keyboard has no Ctrl, Alt, Tab or arrows, so
        // bash line editing and vim are impossible without it. Auto-shown while a
        // command is running; a "⌘" toggle raises it for typed editing with Ctrl.
        if (isRunning || extraKeysEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ide.panelBg)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TerminalExtraKeys.visibleKeys(extraKeysState.ctrlArmed, extraKeysState.altArmed)
                    .forEach { key ->
                        val armed = when (key.modifier) {
                            KeyModifier.CTRL -> extraKeysState.ctrlArmed
                            KeyModifier.ALT -> extraKeysState.altArmed
                            KeyModifier.NONE -> false
                        }
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = if (armed) ide.accent.copy(alpha = 0.28f) else ide.editorBg,
                            border = BorderStroke(1.dp, if (armed) ide.accent else ide.border),
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable {
                                    val (next, payload) = TerminalExtraKeys.onKeyTap(key, extraKeysState)
                                    extraKeysState = next
                                    if (payload.isNotEmpty()) onSendSpecialKeys(payload)
                                }
                                .testTag("terminal_extra_key_${key.label}")
                        ) {
                            Text(
                                text = key.label,
                                style = AtonMonoTypography.small.copy(fontSize = 11.sp),
                                color = if (armed) ide.accent else ide.text,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
            }
            HorizontalDivider(thickness = 1.dp, color = ide.border)
        }

        // Input row (command or stdin while process is active)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ide.panelBg)
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (isRunning) {
                Text(
                    text = "stdin>",
                    style = AtonMonoTypography.small.copy(fontWeight = FontWeight.Bold),
                    color = ide.warning
                )
                BasicTextField(
                    value = stdinInput,
                    onValueChange = onStdinInputChange,
                    singleLine = true,
                    textStyle = AtonMonoTypography.small.copy(color = ide.text),
                    cursorBrush = SolidColor(ide.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSendStdin() }),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                        .testTag("terminal_stdin_input"),
                    decorationBox = { inner ->
                        if (stdinInput.isEmpty()) {
                            Text("Send line to stdin…", style = AtonMonoTypography.small, color = ide.muted)
                        }
                        inner()
                    }
                )
                TextButton(
                    onClick = onSendCtrlC,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text("^C", style = AtonMonoTypography.small, color = ide.error)
                }
                IconButton(
                    onClick = onSendStdin,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send stdin",
                        tint = ide.accentTextLight,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                Text(
                    text = "$",
                    style = AtonMonoTypography.small.copy(fontWeight = FontWeight.Bold),
                    color = ide.ok,
                    modifier = Modifier.padding(start = 2.dp)
                )
                BasicTextField(
                    value = commandInput,
                    onValueChange = onCommandInputChange,
                    singleLine = true,
                    textStyle = AtonMonoTypography.small.copy(color = ide.text),
                    cursorBrush = SolidColor(ide.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onRunCommand(null) }),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                        .testTag("terminal_ide_command_input"),
                    decorationBox = { inner ->
                        if (commandInput.isEmpty()) {
                            Text("Type shell command…", style = AtonMonoTypography.small, color = ide.muted)
                        }
                        inner()
                    }
                )
                IconButton(
                    onClick = onHistoryUp,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous command", tint = ide.muted, modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = onHistoryDown,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next command", tint = ide.muted, modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = { onRunCommand(null) },
                    enabled = commandInput.isNotBlank(),
                    modifier = Modifier
                        .size(30.dp)
                        .testTag("terminal_ide_run_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Execute command",
                        tint = if (commandInput.isNotBlank()) ide.ok else ide.muted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ProblemsToolWindowContent(
    activeTabPath: String?,
    activeDiagnostics: List<CodeDiagnostic>,
    projectDiagnostics: List<ProjectDiagnosticItem>,
    scannedFileCount: Int,
    isScanning: Boolean,
    onRefreshScan: () -> Unit,
    onOpenProblemLocation: (relativePath: String, lineNumber: Int) -> Unit
) {
    val ide = IdeColors.current()
    var scopeFilter by remember { mutableStateOf(ProblemsScopeFilter.ALL_FILES) }
    var severityFilter by remember { mutableStateOf(ProblemsSeverityFilter.ALL) }

    val mergedProblems = remember(activeTabPath, activeDiagnostics, projectDiagnostics) {
        if (activeTabPath == null) {
            projectDiagnostics
        } else {
            val withoutActive = projectDiagnostics.filterNot { it.relativePath == activeTabPath }
            val liveActive = activeDiagnostics.map { ProjectDiagnosticItem(activeTabPath, it) }
            (liveActive + withoutActive).sortedWith(
                compareBy<ProjectDiagnosticItem>(
                    { it.diagnostic.severity.ordinal },
                    { it.relativePath != activeTabPath },
                    { it.relativePath },
                    { it.diagnostic.lineNumber }
                )
            )
        }
    }

    val filteredProblems = remember(mergedProblems, scopeFilter, severityFilter, activeTabPath) {
        mergedProblems.filter { item ->
            val scopeMatch = when (scopeFilter) {
                ProblemsScopeFilter.ALL_FILES -> true
                ProblemsScopeFilter.CURRENT_FILE -> activeTabPath != null && item.relativePath == activeTabPath
            }
            val sevMatch = when (severityFilter) {
                ProblemsSeverityFilter.ALL -> true
                ProblemsSeverityFilter.ERRORS_ONLY -> item.diagnostic.severity == DiagnosticSeverity.ERROR
                ProblemsSeverityFilter.WARNINGS_PLUS ->
                    item.diagnostic.severity == DiagnosticSeverity.ERROR ||
                        item.diagnostic.severity == DiagnosticSeverity.WARNING
                ProblemsSeverityFilter.TODO_ONLY ->
                    item.diagnostic.code.equals("TODO", ignoreCase = true) ||
                        item.diagnostic.code.equals("FIXME", ignoreCase = true)
            }
            scopeMatch && sevMatch
        }
    }

    val groupedProblems = remember(filteredProblems) {
        filteredProblems.groupBy { it.relativePath }.entries.toList()
    }
    val collapsedFiles = remember { mutableStateMapOf<String, Boolean>() }

    val errCount = mergedProblems.count { it.diagnostic.severity == DiagnosticSeverity.ERROR }
    val warnCount = mergedProblems.count { it.diagnostic.severity == DiagnosticSeverity.WARNING }
    val todoCount = mergedProblems.count {
        it.diagnostic.code.equals("TODO", ignoreCase = true) || it.diagnostic.code.equals("FIXME", ignoreCase = true)
    }
    val infoCount = mergedProblems.size - errCount - warnCount

    Column(modifier = Modifier.fillMaxSize()) {
        // Header + filters
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ide.panelBg)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterPill(
                    label = "Project (${mergedProblems.size})",
                    selected = scopeFilter == ProblemsScopeFilter.ALL_FILES,
                    onClick = { scopeFilter = ProblemsScopeFilter.ALL_FILES }
                )
                if (activeTabPath != null) {
                    FilterPill(
                        label = "Current File (${activeDiagnostics.size})",
                        selected = scopeFilter == ProblemsScopeFilter.CURRENT_FILE,
                        onClick = { scopeFilter = ProblemsScopeFilter.CURRENT_FILE }
                    )
                }
                FilterPill(
                    label = "Errors ($errCount)",
                    selected = severityFilter == ProblemsSeverityFilter.ERRORS_ONLY,
                    onClick = {
                        severityFilter = if (severityFilter == ProblemsSeverityFilter.ERRORS_ONLY) {
                            ProblemsSeverityFilter.ALL
                        } else {
                            ProblemsSeverityFilter.ERRORS_ONLY
                        }
                    }
                )
                FilterPill(
                    label = "Warnings ($warnCount)",
                    selected = severityFilter == ProblemsSeverityFilter.WARNINGS_PLUS,
                    onClick = {
                        severityFilter = if (severityFilter == ProblemsSeverityFilter.WARNINGS_PLUS) {
                            ProblemsSeverityFilter.ALL
                        } else {
                            ProblemsSeverityFilter.WARNINGS_PLUS
                        }
                    }
                )
                FilterPill(
                    label = "TODO ($todoCount)",
                    selected = severityFilter == ProblemsSeverityFilter.TODO_ONLY,
                    onClick = {
                        severityFilter = if (severityFilter == ProblemsSeverityFilter.TODO_ONLY) {
                            ProblemsSeverityFilter.ALL
                        } else {
                            ProblemsSeverityFilter.TODO_ONLY
                        }
                    }
                )
            }
            if (isScanning) {
                CircularProgressIndicator(
                    strokeWidth = 1.8.dp,
                    color = ide.accentTextLight,
                    modifier = Modifier.size(15.dp)
                )
            } else {
                IconButton(
                    onClick = onRefreshScan,
                    modifier = Modifier
                        .size(28.dp)
                        .testTag("problems_refresh_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Rescan project problems", tint = ide.muted, modifier = Modifier.size(15.dp))
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = ide.border)

        Text(
            text = "$errCount error(s), $warnCount warning(s), $infoCount note(s) · $scannedFileCount files scanned",
            style = IdeTypography.statusBar,
            color = ide.muted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
        )

        if (filteredProblems.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "0 problems match current filter",
                    style = IdeTypography.tabs.copy(fontWeight = FontWeight.SemiBold),
                    color = ide.ok
                )
                Text(
                    text = "Checked JSON, HTML tags, CSS blocks, brackets, strings, and TODO/FIXME markers across $scannedFileCount files.",
                    style = IdeTypography.tabs.copy(fontSize = 11.5.sp),
                    color = ide.muted
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                groupedProblems.forEach { (filePath, fileItems) ->
                    val isCollapsed = collapsedFiles[filePath] == true
                    item(key = "header_$filePath") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(ide.panelBg.copy(alpha = 0.7f))
                                .clickable { collapsedFiles[filePath] = !isCollapsed }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isCollapsed) Icons.Rounded.ChevronRight else Icons.Rounded.ExpandMore,
                                contentDescription = if (isCollapsed) "Expand $filePath" else "Collapse $filePath",
                                tint = ide.muted,
                                modifier = Modifier.size(16.dp)
                            )
                            FileTypeIcon(name = filePath.substringAfterLast('/'), size = 15.dp)
                            Text(
                                text = filePath,
                                style = IdeTypography.tabs.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                                color = ide.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${fileItems.size}",
                                style = IdeTypography.statusBar,
                                color = ide.muted
                            )
                        }
                    }
                    if (!isCollapsed) {
                        items(
                            items = fileItems,
                            key = { "${it.relativePath}:${it.diagnostic.lineNumber}:${it.diagnostic.column}:${it.diagnostic.code}:${it.diagnostic.message}" }
                        ) { item ->
                            val diag = item.diagnostic
                            val tint = when (diag.severity) {
                                DiagnosticSeverity.ERROR -> ide.error
                                DiagnosticSeverity.WARNING -> ide.warning
                                DiagnosticSeverity.INFO -> ide.accentTextLight
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onOpenProblemLocation(item.relativePath, diag.lineNumber) }
                                    .padding(start = 28.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(tint)
                                )
                                Text(
                                    text = "Ln ${diag.lineNumber}:${diag.column}",
                                    style = AtonMonoTypography.small.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                    color = ide.accentTextLight,
                                    modifier = Modifier.width(64.dp)
                                )
                                Text(
                                    text = diag.message,
                                    style = IdeTypography.tabs.copy(fontSize = 11.5.sp),
                                    color = ide.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = diag.code,
                                    style = IdeTypography.statusBar,
                                    color = ide.muted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val ide = IdeColors.current()
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = if (selected) ide.selection else ide.editorBg,
        border = BorderStroke(1.dp, if (selected) ide.accent else ide.border),
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = IdeTypography.statusBar.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = if (selected) ide.accentTextLight else ide.muted,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun GitToolWindowContent(
    gitBranch: String?,
    isGitRepo: Boolean,
    hasPosixGitBinary: Boolean,
    gitStatuses: Map<String, GitFileStatus>,
    gitHubSyncStatus: GitHubWorkspaceSyncStatus?,
    commitMessageDraft: String,
    isBusy: Boolean,
    onCommitMessageChange: (String) -> Unit,
    onRefreshGit: () -> Unit,
    onOpenFile: (String) -> Unit,
    onViewDiff: (String) -> Unit,
    onAskAtonAboutFile: (String) -> Unit,
    onStageAndCommitLocal: (String) -> Unit,
    onPushGitHubSync: (String) -> Unit,
    onOpenGitHub: () -> Unit,
    onOpenInTerminal: () -> Unit,
    onLoadInlineDiff: (suspend (String) -> String)? = null,
    onStageAndCommitSelected: (String, Set<String>) -> Unit = { msg, _ -> onStageAndCommitLocal(msg) },
    onCommitAndPush: (String, Set<String>) -> Unit = { msg, _ -> onPushGitHubSync(msg) }
) {
    val ide = IdeColors.current()
    val scope = rememberCoroutineScope()
    val localEntries = remember(gitStatuses) { gitStatuses.entries.sortedBy { it.key } }
    val githubSynced = gitHubSyncStatus?.isSynced == true
    val githubEntries = remember(gitHubSyncStatus) {
        if (gitHubSyncStatus == null || !gitHubSyncStatus.isSynced) emptyList()
        else {
            gitHubSyncStatus.modifiedPaths.map { it to GitFileStatus.MODIFIED } +
                gitHubSyncStatus.addedPaths.map { it to GitFileStatus.NEW }
        }
    }
    val displayEntries = remember(localEntries, githubEntries) {
        if (localEntries.isNotEmpty()) localEntries.map { it.key to it.value } else githubEntries
    }

    var selectedPaths by remember(displayEntries) {
        mutableStateOf(displayEntries.map { it.first }.toSet())
    }
    val expandedDiffs = remember { mutableStateMapOf<String, String>() }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ide.panelBg)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = ide.accentTextLight, modifier = Modifier.size(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        !gitBranch.isNullOrBlank() -> "Branch: $gitBranch · ${displayEntries.size} change(s)"
                        githubSynced -> "GitHub: ${gitHubSyncStatus?.owner}/${gitHubSyncStatus?.repo} (${gitHubSyncStatus?.branch})"
                        else -> "No local .git or linked GitHub repo"
                    },
                    style = IdeTypography.tabs.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                    color = ide.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (githubSynced && !gitHubSyncStatus?.summary.isNullOrBlank()) {
                    Text(
                        text = gitHubSyncStatus?.summary.orEmpty(),
                        style = IdeTypography.statusBar,
                        color = ide.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (isBusy) {
                CircularProgressIndicator(strokeWidth = 1.8.dp, color = ide.accentTextLight, modifier = Modifier.size(15.dp))
            } else {
                IconButton(
                    onClick = onRefreshGit,
                    modifier = Modifier
                        .size(28.dp)
                        .testTag("git_refresh_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh git status", tint = ide.muted, modifier = Modifier.size(15.dp))
                }
            }
            TextButton(
                onClick = onOpenGitHub,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier
                    .height(28.dp)
                    .testTag("git_open_github_button")
            ) {
                Text("GitHub", style = IdeTypography.statusBar, color = ide.accentTextLight)
            }
        }
        HorizontalDivider(thickness = 1.dp, color = ide.border)

        if (displayEntries.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (isGitRepo || githubSynced) "Working tree clean." else "No changed files detected.",
                    style = IdeTypography.tabs.copy(fontSize = 12.sp),
                    color = ide.muted
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onOpenGitHub) {
                        Text("Open GitHub Sync", color = ide.accentTextLight, fontSize = 11.5.sp)
                    }
                }
            }
        } else {
            val allSelected = displayEntries.all { it.first in selectedPaths }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ide.panelBg.copy(alpha = 0.5f))
                    .padding(horizontal = 10.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${selectedPaths.size} of ${displayEntries.size} selected",
                    style = IdeTypography.statusBar,
                    color = ide.muted
                )
                TextButton(
                    onClick = {
                        selectedPaths = if (allSelected) emptySet() else displayEntries.map { it.first }.toSet()
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(22.dp)
                ) {
                    Text(
                        text = if (allSelected) "Clear all" else "Select all",
                        style = IdeTypography.statusBar,
                        color = ide.accentTextLight
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(displayEntries, key = { it.first }) { (path, status) ->
                    val statusLetter = if (status == GitFileStatus.NEW) "A" else "M"
                    val statusColor = if (status == GitFileStatus.NEW) ide.gitAdded else ide.gitModified
                    val isChecked = path in selectedPaths
                    val inlineDiffText = expandedDiffs[path]

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onOpenFile(path) }
                                .padding(horizontal = 4.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    selectedPaths = if (checked) selectedPaths + path else selectedPaths - path
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = ide.accent,
                                    uncheckedColor = ide.muted,
                                    checkmarkColor = Color.White
                                ),
                                modifier = Modifier.size(26.dp)
                            )
                            IconButton(
                                onClick = {
                                    if (inlineDiffText != null) {
                                        expandedDiffs.remove(path)
                                    } else if (onLoadInlineDiff != null) {
                                        expandedDiffs[path] = "Loading diff…"
                                        scope.launch {
                                            expandedDiffs[path] = onLoadInlineDiff(path)
                                                .ifBlank { "No textual changes" }
                                        }
                                    } else {
                                        onViewDiff(path)
                                    }
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = if (inlineDiffText != null) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                                    contentDescription = "Toggle inline diff for $path",
                                    tint = ide.muted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            FileTypeIcon(name = path.substringAfterLast('/'), size = 15.dp)
                            Text(
                                text = path,
                                style = AtonMonoTypography.small.copy(fontSize = 11.5.sp),
                                color = ide.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = statusLetter,
                                style = AtonMonoTypography.small.copy(fontWeight = FontWeight.Bold),
                                color = statusColor
                            )
                            IconButton(
                                onClick = { onViewDiff(path) },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CompareArrows,
                                    contentDescription = "View diff dialog for $path",
                                    tint = ide.accentTextLight,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            IconButton(
                                onClick = { onAskAtonAboutFile(path) },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = "Ask ATON about $path",
                                    tint = ide.muted,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }

                        if (inlineDiffText != null) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = ide.panelBg,
                                border = BorderStroke(1.dp, ide.border),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 32.dp, end = 6.dp, bottom = 6.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    inlineDiffText.lineSequence().take(80).forEach { diffLine ->
                                        val color = when {
                                            diffLine.startsWith("+") && !diffLine.startsWith("+++") -> ide.gitAdded
                                            diffLine.startsWith("-") && !diffLine.startsWith("---") -> ide.error
                                            diffLine.startsWith("@@") -> ide.accentTextLight
                                            else -> ide.muted
                                        }
                                        Text(
                                            text = diffLine,
                                            style = AtonMonoTypography.small.copy(fontSize = 10.5.sp, lineHeight = 14.sp),
                                            color = color
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Commit / Push bar
        val canLocalCommit = isGitRepo && hasPosixGitBinary && localEntries.isNotEmpty()
        val canGitHubPush = githubSynced
        if (canLocalCommit || canGitHubPush) {
            HorizontalDivider(thickness = 1.dp, color = ide.border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ide.panelBg)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(ide.editorBg)
                        .border(1.dp, ide.border, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    BasicTextField(
                        value = commitMessageDraft,
                        onValueChange = onCommitMessageChange,
                        singleLine = true,
                        textStyle = IdeTypography.tabs.copy(fontSize = 11.5.sp, color = ide.text),
                        cursorBrush = SolidColor(ide.accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("git_commit_message_input"),
                        decorationBox = { inner ->
                            if (commitMessageDraft.isEmpty()) {
                                Text("Commit message…", style = IdeTypography.tabs.copy(fontSize = 11.5.sp), color = ide.muted)
                            }
                            inner()
                        }
                    )
                }
                if (canLocalCommit) {
                    Button(
                        onClick = { onStageAndCommitSelected(commitMessageDraft, selectedPaths) },
                        enabled = commitMessageDraft.isNotBlank() && selectedPaths.isNotEmpty() && !isBusy,
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ide.accent, contentColor = Color.White),
                        modifier = Modifier
                            .height(30.dp)
                            .testTag("git_local_commit_button")
                    ) {
                        Text("Commit", fontSize = 11.sp)
                    }
                }
                Button(
                    onClick = { onCommitAndPush(commitMessageDraft, selectedPaths) },
                    enabled = commitMessageDraft.isNotBlank() && !isBusy,
                    shape = RoundedCornerShape(6.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ide.ok, contentColor = Color.White),
                    modifier = Modifier
                        .height(30.dp)
                        .testTag("git_github_push_button")
                ) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Commit & Push", fontSize = 11.sp)
                }
            }
        } else if (isGitRepo) {
            HorizontalDivider(thickness = 1.dp, color = ide.border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ide.panelBg)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Install git in the built-in Debian shell from the Terminal panel.",
                    style = IdeTypography.statusBar,
                    color = ide.muted,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                TextButton(
                    onClick = onOpenInTerminal,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier = Modifier.height(26.dp)
                ) {
                    Text("Open Terminal", style = IdeTypography.statusBar, color = ide.accentTextLight)
                }
            }
        }
    }
}

@Composable
fun RunConfigurationsDialog(
    configs: List<IdeRunConfig>,
    selectedConfigId: String?,
    onSelectConfig: (String) -> Unit,
    onRunSelected: () -> Unit,
    onAddCustomConfig: (name: String, command: String, workingDir: String, targetType: IdeRunTargetType) -> Unit,
    onDeleteCustomConfig: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val ide = IdeColors.current()
    var showAddForm by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newCommand by remember { mutableStateOf("") }
    var newWorkingDir by remember { mutableStateOf("") }
    var newTargetType by remember { mutableStateOf(IdeRunTargetType.SHELL_COMMAND) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(IdeDimensions.SheetCorner),
        containerColor = ide.popupBg,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Run Configurations", color = ide.text, style = MaterialTheme.typography.titleMedium)
                TextButton(
                    onClick = { showAddForm = !showAddForm },
                    modifier = Modifier.testTag("run_config_toggle_add_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = ide.accentTextLight, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(if (showAddForm) "List" else "Add", color = ide.accentTextLight)
                }
            }
        },
        text = {
            if (showAddForm) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Saved to ${com.atoncode.app.core.files.IdeRunConfigManager.RUN_CONFIG_PATH}",
                        style = IdeTypography.statusBar,
                        color = ide.muted
                    )
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Name") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = ide.text,
                            unfocusedTextColor = ide.text,
                            focusedBorderColor = ide.accent,
                            unfocusedBorderColor = ide.border
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("run_config_add_name_input")
                    )
                    OutlinedTextField(
                        value = newCommand,
                        onValueChange = { newCommand = it },
                        label = {
                            Text(
                                if (newTargetType == IdeRunTargetType.HTML_PREVIEW) "HTML relative path"
                                else "Command"
                            )
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = ide.text,
                            unfocusedTextColor = ide.text,
                            focusedBorderColor = ide.accent,
                            unfocusedBorderColor = ide.border
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("run_config_add_cmd_input")
                    )
                    if (newTargetType != IdeRunTargetType.HTML_PREVIEW) {
                        OutlinedTextField(
                            value = newWorkingDir,
                            onValueChange = { newWorkingDir = it },
                            label = { Text("Working subdir (optional)") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = ide.text,
                                unfocusedTextColor = ide.text,
                                focusedBorderColor = ide.accent,
                                unfocusedBorderColor = ide.border
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IdeRunTargetType.entries.forEach { target ->
                            val selected = newTargetType == target
                            val label = when (target) {
                                IdeRunTargetType.SHELL_COMMAND -> "Shell"
                                IdeRunTargetType.HTML_PREVIEW -> "HTML"
                            }
                            FilterPill(
                                label = label,
                                selected = selected,
                                onClick = { newTargetType = target }
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    configs.forEach { cfg ->
                        val isSelected = cfg.id == selectedConfigId
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) ide.selection.copy(alpha = 0.5f) else ide.panelBg,
                            border = BorderStroke(1.dp, if (isSelected) ide.accent else ide.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSelectConfig(cfg.id) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = if (isSelected) ide.accentTextLight else Color.Transparent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = cfg.name,
                                            style = IdeTypography.tabs.copy(fontWeight = FontWeight.SemiBold),
                                            color = ide.text,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        TargetBadgeChip(cfg.targetType)
                                    }
                                    Text(
                                        text = cfg.command,
                                        style = AtonMonoTypography.small,
                                        color = ide.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (cfg.isCustom) {
                                    IconButton(
                                        onClick = { onDeleteCustomConfig(cfg.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete configuration",
                                            tint = ide.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = ide.muted)
            }
        },
        confirmButton = {
            if (showAddForm) {
                Button(
                    onClick = {
                        onAddCustomConfig(newName, newCommand, newWorkingDir, newTargetType)
                        newName = ""
                        newCommand = ""
                        newWorkingDir = ""
                        showAddForm = false
                    },
                    enabled = newName.isNotBlank() && (newCommand.isNotBlank() || newTargetType == IdeRunTargetType.HTML_PREVIEW),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("run_config_save_button")
                ) {
                    Text("Save")
                }
            } else {
                Button(
                    onClick = {
                        onDismiss()
                        onRunSelected()
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ide.ok, contentColor = Color.White),
                    modifier = Modifier.testTag("run_config_run_now_button")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Run")
                }
            }
        }
    )
}

@Composable
fun IdeTerminalApprovalDialog(
    request: TerminalApprovalRequest,
    onDecision: (TerminalApprovalDecision) -> Unit
) {
    val ide = IdeColors.current()
    val riskColor = when (request.riskLevel) {
        CommandRiskLevel.SAFE -> ide.ok
        CommandRiskLevel.LOW_RISK -> ide.accentTextLight
        CommandRiskLevel.MODERATE_RISK -> ide.warning
        CommandRiskLevel.HIGH_RISK, CommandRiskLevel.BLOCKED -> ide.error
    }
    AlertDialog(
        onDismissRequest = { onDecision(TerminalApprovalDecision.CANCEL) },
        shape = RoundedCornerShape(IdeDimensions.SheetCorner),
        containerColor = ide.popupBg,
        icon = {
            Icon(
                imageVector = if (request.riskLevel == CommandRiskLevel.HIGH_RISK) Icons.Rounded.WarningAmber else Icons.Rounded.Security,
                contentDescription = null,
                tint = riskColor
            )
        },
        title = {
            Text("Approve shell command?", color = ide.text, style = MaterialTheme.typography.titleMedium)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(shape = RoundedCornerShape(4.dp), color = riskColor.copy(alpha = 0.16f)) {
                        Text(
                            text = request.riskLevel.label,
                            style = IdeTypography.statusBar,
                            color = riskColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Surface(shape = RoundedCornerShape(4.dp), color = ide.selection) {
                        Text(
                            text = request.category.label,
                            style = IdeTypography.statusBar,
                            color = ide.accentTextLight,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ide.editorBg,
                    border = BorderStroke(1.dp, ide.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "$ ${request.sanitizedCommand}",
                        style = AtonMonoTypography.small,
                        color = ide.text,
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp)
                    )
                }
                Text(
                    text = "cwd: ${request.workingDirectory}",
                    style = IdeTypography.statusBar,
                    color = ide.muted
                )
                Text(
                    text = request.reason,
                    style = IdeTypography.tabs.copy(fontSize = 11.5.sp),
                    color = ide.muted
                )
            }
        },
        dismissButton = {
            TextButton(onClick = { onDecision(TerminalApprovalDecision.REJECT) }) {
                Text("Reject", color = ide.error)
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = { onDecision(TerminalApprovalDecision.ALLOW_ONCE) },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ide.accent, contentColor = Color.White)
                ) {
                    Text("Allow once")
                }
                if (request.allowAlwaysOption) {
                    TextButton(onClick = { onDecision(TerminalApprovalDecision.ALLOW_CATEGORY_ALWAYS) }) {
                        Text("Always", color = ide.accentTextLight)
                    }
                }
            }
        }
    )
}
