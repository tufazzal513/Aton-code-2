package com.atoncode.app.core.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.contentOrNull
import com.atoncode.app.core.database.FileChangeEntity
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.core.ui.theme.JetBrainsMonoFontFamily
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.ToolExecutionStatus
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle

@Composable
fun CodeBlock(
    code: String,
    language: String = "code",
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    val atonColors = LocalAtonColors.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = atonColors.codeSurface,
        border = BorderStroke(1.dp, atonColors.subtleBorder)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = language.lowercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = "Copy code",
                        tint = if (copied) atonColors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            Text(
                text = code,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
            )
        }
    }
}

@Composable
fun ToolExecutionCard(
    execution: ToolExecutionEntity,
    associatedFileChange: FileChangeEntity? = null,
    onAnswerQuestion: ((String) -> Unit)? = null,
    onOpenInTermux: ((command: String, workingDirectory: String?) -> Unit)? = null,
    onRerunTermuxCommand: ((command: String, workingDirectory: String?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val isQuestionTool = execution.toolName == "question" || execution.toolName == "ask_question"
    val isCompleted = execution.status == ToolExecutionStatus.COMPLETED.name || execution.resultText.isNotBlank()

    // If it's a question tool waiting for user response, render the Interactive Question Card (Screenshot 51)
    if (isQuestionTool && !isCompleted && onAnswerQuestion != null) {
        val (prompt, options) = remember(execution.argumentsJson) {
            parseQuestionArguments(execution.argumentsJson)
        }
        QuestionCard(
            prompt = prompt,
            options = options,
            onSelectOption = { chosen -> onAnswerQuestion(chosen) },
            onSubmitCustomAnswer = { custom -> onAnswerQuestion(custom) },
            onSkip = { onAnswerQuestion("The user dismissed the question.") },
            modifier = modifier
        )
        return
    }

    val isRunningCmd = execution.status == ToolExecutionStatus.RUNNING_COMMAND.name
    var liveElapsedSec by remember(execution.id, execution.status) {
        mutableLongStateOf(((System.currentTimeMillis() - execution.createdAt).coerceAtLeast(0L)) / 1000L)
    }
    LaunchedEffect(execution.id, isRunningCmd) {
        while (isRunningCmd) {
            liveElapsedSec = ((System.currentTimeMillis() - execution.createdAt).coerceAtLeast(0L)) / 1000L
            delay(1000L)
        }
    }

    val isSuccess = execution.status == ToolExecutionStatus.COMPLETED.name ||
        (execution.status != ToolExecutionStatus.FAILED.name && execution.errorMessage.isNullOrBlank())

    val atonColors = LocalAtonColors.current
    val statusIcon = if (isRunningCmd) Icons.Rounded.HourglassTop else if (isSuccess) Icons.Rounded.Check else Icons.Rounded.Close
    val statusTint = if (isRunningCmd) MaterialTheme.colorScheme.primary else if (isSuccess) atonColors.success else MaterialTheme.colorScheme.error

    val formattedArgs = remember(execution.argumentsJson) {
        prettyPrintJsonOrRaw(execution.argumentsJson)
    }
    val shellCommandInfo = remember(execution.toolName, execution.argumentsJson, execution.targetPath) {
        if (execution.toolName.equals("termux_run", ignoreCase = true) ||
            execution.toolName.equals("termux_update_packages", ignoreCase = true) ||
            execution.toolName.equals("terminal_run_command", ignoreCase = true) ||
            execution.toolName.equals("run_command", ignoreCase = true)
        ) {
            if (execution.toolName.equals("termux_update_packages", ignoreCase = true)) {
                "pkg upgrade -y" to execution.targetPath
            } else {
                parseShellCommandArguments(execution.argumentsJson, execution.targetPath)
            }
        } else {
            null
        }
    }
    val parsedExitCode = remember(execution.resultText) {
        Regex("""Exit Code:\s*(-?\d+)""").find(execution.resultText)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }
    val (parsedStdout, parsedStderr) = remember(execution.resultText) {
        splitTermuxOutputStreams(execution.resultText)
    }

    val diffCounts = remember(associatedFileChange?.id, associatedFileChange?.diffText, associatedFileChange?.addedLines, associatedFileChange?.removedLines) {
        val change = associatedFileChange
        if (change == null) {
            null
        } else if (change.addedLines > 0 || change.removedLines > 0) {
            change.addedLines to change.removedLines
        } else {
            val diffText = change.diffText
            if (diffText.isBlank()) {
                null
            } else {
                var added = 0
                var removed = 0
                diffText.lineSequence().forEach { line ->
                    when {
                        line.startsWith("+") && !line.startsWith("+++") -> added++
                        line.startsWith("-") && !line.startsWith("---") -> removed++
                    }
                }
                added to removed
            }
        }
    }

    val displayToolName = remember(execution.toolName) {
        formatToolDisplayName(execution.toolName)
    }

    val targetOrSummary = remember(execution.targetPath, execution.summary, shellCommandInfo) {
        when {
            shellCommandInfo != null -> shellCommandInfo.first
            !execution.targetPath.isNullOrBlank() -> execution.targetPath
            execution.summary.isNotBlank() && execution.summary != execution.toolName -> execution.summary
            else -> ""
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tool_execution_card_${execution.id}"),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, atonColors.subtleBorder)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = statusIcon,
                    contentDescription = null,
                    tint = statusTint,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = displayToolName,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.secondary
                )
                if (targetOrSummary.isNotBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = targetOrSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                if (isRunningCmd) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${liveElapsedSec}s",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else if (parsedExitCode != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (parsedExitCode == 0) atonColors.successContainer else MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = "Exit $parsedExitCode",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (parsedExitCode == 0) atonColors.success else MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                } else if (diffCounts != null && (diffCounts.first > 0 || diffCounts.second > 0)) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (diffCounts.first > 0) {
                            Text(
                                text = "+${diffCounts.first}",
                                style = MaterialTheme.typography.labelSmall,
                                color = atonColors.success
                            )
                        }
                        if (diffCounts.second > 0) {
                            Text(
                                text = "-${diffCounts.second}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFE57373)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val diffText = associatedFileChange?.diffText.orEmpty()
                    if (diffText.isNotBlank()) {
                        Text(
                            text = "diff",
                            style = MaterialTheme.typography.labelSmall,
                            color = atonColors.mutedText
                        )
                        val annotatedDiff = remember(diffText) {
                            buildAnnotatedString {
                                diffText.lines().take(120).forEach { line ->
                                    val color = when {
                                        line.startsWith("+") && !line.startsWith("+++") -> atonColors.success
                                        line.startsWith("-") && !line.startsWith("---") -> Color(0xFFE57373)
                                        line.startsWith("@@") -> atonColors.planAccent
                                        else -> Color.Unspecified
                                    }
                                    if (color != Color.Unspecified) {
                                        withStyle(SpanStyle(color = color)) { append(line) }
                                    } else {
                                        append(line)
                                    }
                                    append("\n")
                                }
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = atonColors.codeSurface,
                            border = BorderStroke(1.dp, atonColors.subtleBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = annotatedDiff,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(10.dp)
                            )
                        }
                    }
                    if (formattedArgs.isNotBlank() && formattedArgs != "{}") {
                        Text(
                            text = "input",
                            style = MaterialTheme.typography.labelSmall,
                            color = atonColors.mutedText
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = atonColors.codeSurface,
                            border = BorderStroke(1.dp, atonColors.subtleBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = formattedArgs,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(10.dp)
                            )
                        }
                    }

                    if (parsedStdout != null || parsedStderr != null) {
                        var showStdout by remember(execution.id) { mutableStateOf(true) }
                        var showStderr by remember(execution.id) { mutableStateOf(!parsedStderr.isNullOrBlank()) }
                        if (!parsedStdout.isNullOrBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showStdout = !showStdout },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("stdout", style = MaterialTheme.typography.labelSmall, color = atonColors.mutedText)
                                Text(if (showStdout) "Hide" else "Show", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            if (showStdout) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = atonColors.codeSurface,
                                    border = BorderStroke(1.dp, atonColors.subtleBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = parsedStdout,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 12.sp,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(10.dp)
                                    )
                                }
                            }
                        }
                        if (!parsedStderr.isNullOrBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showStderr = !showStderr },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("stderr", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                Text(if (showStderr) "Hide" else "Show", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            if (showStderr) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = atonColors.codeSurface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = parsedStderr,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        fontSize = 12.sp,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(10.dp)
                                    )
                                }
                            }
                        }
                    } else if (execution.resultText.isNotBlank()) {
                        Text(
                            text = "output",
                            style = MaterialTheme.typography.labelSmall,
                            color = atonColors.mutedText
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = atonColors.codeSurface,
                            border = BorderStroke(1.dp, atonColors.subtleBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = execution.resultText,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(10.dp)
                            )
                        }
                    }

                    if (!execution.errorMessage.isNullOrBlank()) {
                        Text(
                            text = "error",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = execution.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                    if (shellCommandInfo != null && (onOpenInTermux != null || onRerunTermuxCommand != null)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (onRerunTermuxCommand != null) {
                                TextButton(
                                    onClick = { onRerunTermuxCommand(shellCommandInfo.first, shellCommandInfo.second) },
                                    modifier = Modifier.testTag("rerun_termux_button_${execution.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Re-run")
                                }
                            }
                            if (onOpenInTermux != null) {
                                TextButton(
                                    onClick = { onOpenInTermux(shellCommandInfo.first, shellCommandInfo.second) },
                                    modifier = Modifier.testTag("open_in_termux_button_${execution.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Terminal,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Open in Termux")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Interactive Question Card matching Screenshot 51:
 * Question prompt, selectable option pills, custom write-in field with Send button, and Skip button.
 */
@Composable
fun QuestionCard(
    prompt: String,
    options: List<String>,
    onSelectOption: (String) -> Unit,
    onSubmitCustomAnswer: (String) -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    var customAnswer by remember { mutableStateOf("") }
    val atonColors = LocalAtonColors.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("interactive_question_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, atonColors.subtleBorder)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = prompt,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )

            // Selectable option pills
            options.forEach { option ->
                Surface(
                    onClick = { onSelectOption(option) },
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("question_option_${option.take(15).lowercase().replace(" ", "_")}")
                ) {
                    Text(
                        text = option,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp, horizontal = 16.dp)
                    )
                }
            }

            // Custom write-in row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.weight(1f)
                ) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = customAnswer,
                        onValueChange = { customAnswer = it },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                            .testTag("question_custom_input"),
                        decorationBox = { innerTextField ->
                            if (customAnswer.isEmpty()) {
                                Text(
                                    text = "Your answer…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = atonColors.mutedText
                                )
                            }
                            innerTextField()
                        }
                    )
                }

                androidx.compose.material3.Button(
                    onClick = {
                        if (customAnswer.isNotBlank()) {
                            onSubmitCustomAnswer(customAnswer.trim())
                            customAnswer = ""
                        }
                    },
                    enabled = customAnswer.isNotBlank(),
                    shape = RoundedCornerShape(20.dp),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("question_send_button")
                ) {
                    Text("Send", style = MaterialTheme.typography.labelLarge)
                }
            }

            // Skip button
            TextButton(
                onClick = onSkip,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .testTag("question_skip_button")
            ) {
                Text(
                    text = "Skip",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

fun formatToolDisplayName(toolName: String): String = when (toolName.lowercase()) {
    "read_file" -> "Read"
    "read_file_range" -> "Read"
    "write_file" -> "Edited"
    "create_file" -> "Created"
    "replace_text" -> "Edited"
    "insert_text" -> "Edited"
    "delete_file" -> "Deleted"
    "rename_file" -> "Renamed"
    "list_directory" -> "Listed"
    "list_project_files" -> "Listed"
    "search_project_files" -> "Searched"
    "find_text_in_files" -> "Searched"
    "terminal_run_command" -> "Ran command"
    "run_command" -> "Ran command"
    "termux_run" -> "Ran in Termux"
    "termux_logs" -> "Read Termux logs"
    "termux_stop" -> "Stopped Termux process"
    "termux_update_packages" -> "Updated Termux packages"
    "termux_status" -> "Checked Termux"
    "termux_connect" -> "Connect Termux"
    "termux_open" -> "Opened Termux"
    "termux_check_app_update" -> "Checked Termux update"
    "android_permission_help" -> "Permission help"
    "create_project" -> "Created project"
    else -> toolName
}

private fun splitTermuxOutputStreams(raw: String): Pair<String?, String?> {
    if (raw.isBlank() || ("[stdout]" !in raw && "[stderr]" !in raw)) return null to null
    val stdoutIdx = raw.indexOf("[stdout]")
    val stderrIdx = raw.indexOf("[stderr]")
    val stdoutText = if (stdoutIdx >= 0) {
        val after = raw.substring(stdoutIdx + "[stdout]".length)
        val clipped = if (stderrIdx > stdoutIdx) after.substring(0, stderrIdx - (stdoutIdx + "[stdout]".length)) else after
        clipped.trim().takeIf { it.isNotEmpty() }
    } else null
    val stderrText = if (stderrIdx >= 0) {
        raw.substring(stderrIdx + "[stderr]".length).trim().takeIf { it.isNotEmpty() }
    } else null
    return stdoutText to stderrText
}

private fun prettyPrintJsonOrRaw(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    return runCatching {
        val element = kotlinx.serialization.json.Json.parseToJsonElement(trimmed)
        val pretty = kotlinx.serialization.json.Json { prettyPrint = true }
        pretty.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), element)
    }.getOrDefault(trimmed)
}

private fun parseQuestionArguments(raw: String): Pair<String, List<String>> {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return "Question" to emptyList()
    return runCatching {
        val json = kotlinx.serialization.json.Json.parseToJsonElement(trimmed) as? kotlinx.serialization.json.JsonObject
            ?: return@runCatching ("Question" to emptyList<String>())
        val qArray = json["questions"] as? kotlinx.serialization.json.JsonArray
        val firstQ = qArray?.firstOrNull() as? kotlinx.serialization.json.JsonObject
        val question = (firstQ?.get("question") as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
            ?: (firstQ?.get("header") as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
            ?: (json["question"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
            ?: (json["prompt"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
            ?: (json["header"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
            ?: "Please choose an option:"
        val optionsList = mutableListOf<String>()
        val opts = (firstQ?.get("options") ?: json["options"]) as? kotlinx.serialization.json.JsonArray
        opts?.forEach { opt ->
            when (opt) {
                is kotlinx.serialization.json.JsonPrimitive -> opt.contentOrNull?.let { optionsList.add(it) }
                is kotlinx.serialization.json.JsonObject -> {
                    val label = (opt["label"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
                        ?: (opt["text"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
                    label?.let { optionsList.add(it) }
                }
                else -> {}
            }
        }
        question to optionsList
    }.getOrDefault("Question" to emptyList())
}

private fun parseShellCommandArguments(raw: String, fallbackDir: String?): Pair<String, String?>? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    return runCatching {
        val json = kotlinx.serialization.json.Json.parseToJsonElement(trimmed) as? kotlinx.serialization.json.JsonObject
            ?: return@runCatching null
        val cmd = (json["command"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.trim()
            ?: return@runCatching null
        if (cmd.isEmpty()) return@runCatching null
        val dir = (json["workingDirectory"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() } ?: fallbackDir
        cmd to dir
    }.getOrNull()
}

@Composable
fun ChatMessage(
    message: MessageEntity,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isUser = message.role == "user"
    val clipboard = LocalClipboardManager.current
    val atonColors = LocalAtonColors.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("chat_message_${message.id}"),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(if (isUser) 0.88f else 0.98f),
            shape = MaterialTheme.shapes.medium,
            color = when {
                message.isError -> MaterialTheme.colorScheme.errorContainer
                isUser -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                else -> MaterialTheme.colorScheme.surface
            },
            border = BorderStroke(
                1.dp,
                if (message.isError) MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                else atonColors.subtleBorder
            )
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isUser) "You" else "ATON CODE",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                    )
                    Row {
                        IconButton(
                            onClick = { clipboard.setText(AnnotatedString(message.content)) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy message",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        if (onRetry != null && !isUser) {
                            IconButton(
                                onClick = onRetry,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Retry",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (message.isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
fun PermissionDialog(
    category: PermissionCategory,
    actionSummary: String,
    targetDetail: String,
    onDecision: (PermissionDecision) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = LocalAtonColors.current.warning
            )
        },
        title = {
            Text(
                text = "Permission Required",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${category.label}: $actionSummary",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (targetDetail.isNotBlank()) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder)
                    ) {
                        Text(
                            text = targetDetail,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = { onDecision(PermissionDecision.DENY) },
                    modifier = Modifier.testTag("permission_deny_button")
                ) {
                    Text("Deny", color = MaterialTheme.colorScheme.error)
                }
                TextButton(
                    onClick = { onDecision(PermissionDecision.ALLOW_ONCE) },
                    modifier = Modifier.testTag("permission_allow_once_button")
                ) {
                    Text("Allow once")
                }
                TextButton(
                    onClick = { onDecision(PermissionDecision.ALWAYS_ALLOW) },
                    modifier = Modifier.testTag("permission_always_allow_button")
                ) {
                    Text("Always allow")
                }
            }
        }
    )
}
