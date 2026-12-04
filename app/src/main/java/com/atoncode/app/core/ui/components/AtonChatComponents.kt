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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.contentOrNull
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.JetBrainsMonoFontFamily
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.ToolExecutionStatus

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
fun GroupedToolExecutionsBlock(
    executions: List<ToolExecutionEntity>,
    isRunningGroup: Boolean,
    onAnswerQuestion: ((questionId: String, answer: String) -> Unit)? = null,
    onOpenInTermux: ((command: String, workingDirectory: String?) -> Unit)? = null,
    onRerunTermuxCommand: ((command: String, workingDirectory: String?) -> Unit)? = null,
    onOpenFileInEditor: ((relativePath: String, lineNumber: Int?) -> Unit)? = null,
    onCopied: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (executions.isEmpty()) return

    val segments = remember(executions) {
        com.atoncode.app.feature.chat.partitionTurnToolSegments(executions)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        segments.forEachIndexed { segIdx, segment ->
            when (segment) {
                is com.atoncode.app.feature.chat.TurnToolSegment.CommandSegment -> {
                    CommandExecutionCard(
                        execution = segment.execution,
                        onOpenInTermux = onOpenInTermux,
                        onRerunTermuxCommand = onRerunTermuxCommand,
                        onCopied = onCopied
                    )
                }
                is com.atoncode.app.feature.chat.TurnToolSegment.QuestionSegment -> {
                    val qExec = segment.execution
                    val isWaiting = qExec.status != ToolExecutionStatus.COMPLETED.name &&
                        qExec.resultText.isBlank()
                    if (isWaiting && onAnswerQuestion != null) {
                        val (prompt, options) = remember(qExec.argumentsJson) {
                            parseQuestionArguments(qExec.argumentsJson)
                        }
                        QuestionCard(
                            prompt = prompt,
                            options = options.take(com.atoncode.app.feature.chat.MAX_QUESTION_OPTION_CHIPS),
                            onSelectOption = { chosen -> onAnswerQuestion(qExec.id, chosen) },
                            onSubmitCustomAnswer = { custom -> onAnswerQuestion(qExec.id, custom) },
                            onSkip = { onAnswerQuestion(qExec.id, "The user dismissed the question.") }
                        )
                    } else {
                        AnsweredQuestionSummaryRow(execution = qExec)
                    }
                }
                is com.atoncode.app.feature.chat.TurnToolSegment.ToolGroupSegment -> {
                    val isTrailingActive = isRunningGroup && segIdx == segments.lastIndex
                    ToolGroupSegmentView(
                        segment = segment,
                        isRunningTrailingGroup = isTrailingActive,
                        onAnswerQuestion = onAnswerQuestion,
                        onOpenInTermux = onOpenInTermux,
                        onRerunTermuxCommand = onRerunTermuxCommand,
                        onOpenFileInEditor = onOpenFileInEditor,
                        onCopied = onCopied
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolGroupSegmentView(
    segment: com.atoncode.app.feature.chat.TurnToolSegment.ToolGroupSegment,
    isRunningTrailingGroup: Boolean,
    onAnswerQuestion: ((questionId: String, answer: String) -> Unit)? = null,
    onOpenInTermux: ((command: String, workingDirectory: String?) -> Unit)? = null,
    onRerunTermuxCommand: ((command: String, workingDirectory: String?) -> Unit)? = null,
    onOpenFileInEditor: ((relativePath: String, lineNumber: Int?) -> Unit)? = null,
    onCopied: ((String) -> Unit)? = null
) {
    val items = segment.items
    if (items.isEmpty()) return

    if (items.size == 1 && items.first().repeatCount == 1) {
        val single = items.first().primary
        ToolExecutionCard(
            execution = single,
            repeatCount = 1,
            onAnswerQuestion = { answer -> onAnswerQuestion?.invoke(single.id, answer) },
            onOpenInTermux = onOpenInTermux,
            onRerunTermuxCommand = onRerunTermuxCommand,
            onOpenFileInEditor = onOpenFileInEditor,
            onCopied = onCopied
        )
        return
    }

    val collapsedItems = if (isRunningTrailingGroup) items.dropLast(1) else items
    val activeTrailing = if (isRunningTrailingGroup) items.lastOrNull() else null
    val collapsedStepCount = collapsedItems.sumOf { it.repeatCount }
    val firstKey = items.firstOrNull()?.stableKey.orEmpty()
    val anyFailed = collapsedItems.any { item ->
        item.primary.status == ToolExecutionStatus.FAILED.name || !item.primary.errorMessage.isNullOrBlank()
    }
    var groupExpanded by remember(firstKey) { mutableStateOf(false) }
    var showAllRows by remember(firstKey) { mutableStateOf(false) }
    val atonColors = LocalAtonColors.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (collapsedItems.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("grouped_tools_block")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { groupExpanded = !groupExpanded }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (anyFailed) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (anyFailed) MaterialTheme.colorScheme.error else atonColors.success,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Worked on $collapsedStepCount step${if (collapsedStepCount == 1) "" else "s"}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = if (groupExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = if (groupExpanded) "Collapse steps" else "Expand steps",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    AnimatedVisibility(visible = groupExpanded) {
                        val (visibleItems, totalItemsCount) = remember(collapsedItems, showAllRows) {
                            com.atoncode.app.feature.chat.visibleRecentRows(collapsedItems, showAllRows)
                        }
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                if (totalItemsCount > 0) {
                                    TextButton(
                                        onClick = { showAllRows = true },
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("show_all_tool_steps_button")
                                    ) {
                                        Text(
                                            text = "Show all $totalItemsCount",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                visibleItems.forEach { item ->
                                    ToolExecutionCard(
                                        execution = item.primary,
                                        repeatCount = item.repeatCount,
                                        embeddedInGroup = true,
                                        onAnswerQuestion = { answer -> onAnswerQuestion?.invoke(item.primary.id, answer) },
                                        onOpenInTermux = onOpenInTermux,
                                        onRerunTermuxCommand = onRerunTermuxCommand,
                                        onOpenFileInEditor = onOpenFileInEditor,
                                        onCopied = onCopied
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (activeTrailing != null) {
            ToolExecutionCard(
                execution = activeTrailing.primary,
                repeatCount = activeTrailing.repeatCount,
                onAnswerQuestion = { answer -> onAnswerQuestion?.invoke(activeTrailing.primary.id, answer) },
                onOpenInTermux = onOpenInTermux,
                onRerunTermuxCommand = onRerunTermuxCommand,
                onOpenFileInEditor = onOpenFileInEditor,
                onCopied = onCopied
            )
        }
    }
}

@Composable
private fun AnsweredQuestionSummaryRow(
    execution: ToolExecutionEntity,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    val (prompt, _) = remember(execution.argumentsJson) {
        parseQuestionArguments(execution.argumentsJson)
    }
    val answerPreview = remember(execution.resultText) {
        execution.resultText.trim().lineSequence().firstOrNull()?.take(90)?.ifBlank { "Skipped" } ?: "Answered"
    }
    var expanded by remember(execution.id) { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .testTag("answered_question_summary_${execution.id}")
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = atonColors.success,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Answered: $answerPreview",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = execution.resultText.ifBlank { "Dismissed" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun CommandExecutionCard(
    execution: ToolExecutionEntity,
    onOpenInTermux: ((command: String, workingDirectory: String?) -> Unit)? = null,
    onRerunTermuxCommand: ((command: String, workingDirectory: String?) -> Unit)? = null,
    onCopied: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val atonColors = LocalAtonColors.current
    val isInProgress = execution.status == ToolExecutionStatus.RUNNING_COMMAND.name ||
        execution.status == ToolExecutionStatus.THINKING.name ||
        execution.status == ToolExecutionStatus.WAITING_APPROVAL.name
    val isSuccess = execution.status == ToolExecutionStatus.COMPLETED.name ||
        (!isInProgress && execution.status != ToolExecutionStatus.FAILED.name && execution.errorMessage.isNullOrBlank())

    var liveElapsedSec by remember(execution.id, isInProgress) {
        mutableLongStateOf(((System.currentTimeMillis() - execution.createdAt).coerceAtLeast(0L)) / 1000L)
    }
    LaunchedEffect(execution.id, isInProgress) {
        while (isInProgress) {
            liveElapsedSec = ((System.currentTimeMillis() - execution.createdAt).coerceAtLeast(0L)) / 1000L
            delay(1000L)
        }
    }

    val commandInfo = remember(execution.toolName, execution.argumentsJson, execution.targetPath) {
        if (execution.toolName.equals("termux_update_packages", ignoreCase = true)) {
            "pkg upgrade -y" to execution.targetPath
        } else {
            parseShellCommandArguments(execution.argumentsJson, execution.targetPath)
        }
    }
    val commandText = commandInfo?.first ?: execution.summary.ifBlank { execution.toolName }
    val workingDir = commandInfo?.second
    val parsedExitCode = remember(execution.resultText) {
        Regex("""Exit Code:\s*(-?\d+)""").find(execution.resultText)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }
    val durationLabel = remember(isInProgress, liveElapsedSec, execution.durationMs) {
        val dur = execution.durationMs ?: 0L
        when {
            isInProgress -> "${liveElapsedSec}s"
            dur >= 1000L -> "${dur / 1000L}s"
            dur > 0L -> "${dur}ms"
            else -> null
        }
    }
    val fullOutputText = remember(execution.resultText, execution.errorMessage) {
        buildString {
            if (execution.resultText.isNotBlank()) append(execution.resultText)
            val err = execution.errorMessage?.trim().orEmpty()
            if (err.isNotEmpty() && !execution.resultText.contains(err)) {
                if (isNotEmpty()) append("\n\n")
                append("[stderr]\n$err")
            }
        }
    }
    val (displayOutputText, _) = remember(fullOutputText) {
        com.atoncode.app.feature.chat.truncateOutputForDisplay(fullOutputText)
    }
    val (parsedStdout, parsedStderr) = remember(displayOutputText) {
        splitTermuxOutputStreams(displayOutputText)
    }
    val scrollState = rememberScrollState()
    LaunchedEffect(displayOutputText.length, isInProgress) {
        if (isInProgress && scrollState.maxValue > 0) {
            scrollState.scrollTo(scrollState.maxValue)
        }
    }

    var commandExpanded by remember(execution.id) { mutableStateOf(false) }
    var showFullDialog by remember(execution.id) { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tool_execution_card_${execution.id}"),
        shape = RoundedCornerShape(12.dp),
        color = atonColors.codeSurface,
        border = BorderStroke(
            1.dp,
            if (!isInProgress && !isSuccess) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
            else atonColors.subtleBorder
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { commandExpanded = !commandExpanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isInProgress) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(15.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = null,
                        tint = if (isSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = if (execution.toolName.equals("termux_run", ignoreCase = true)) {
                        "Ran in Termux"
                    } else if (execution.toolName.equals("termux_update_packages", ignoreCase = true)) {
                        "Updated Termux"
                    } else {
                        "Ran command"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (durationLabel != null) {
                    Text(
                        text = durationLabel,
                        style = AtonMonoTypography.small,
                        color = if (isInProgress) MaterialTheme.colorScheme.primary else atonColors.mutedText
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                if (parsedExitCode != null) {
                    StatusChip(
                        text = "exit $parsedExitCode",
                        tone = if (parsedExitCode == 0) StatusChipTone.SUCCESS else StatusChipTone.ERROR
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (commandExpanded) Modifier.heightIn(max = 260.dp)
                        else Modifier.heightIn(max = 150.dp)
                    )
                    .verticalScroll(scrollState)
                    .horizontalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "$ $commandText",
                    style = AtonMonoTypography.medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (commandExpanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (displayOutputText.isNotBlank()) {
                    if (parsedStdout != null || parsedStderr != null) {
                        if (!parsedStdout.isNullOrBlank()) {
                            Text(
                                text = parsedStdout,
                                style = AtonMonoTypography.small,
                                color = atonColors.mutedText,
                                maxLines = if (commandExpanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!parsedStderr.isNullOrBlank()) {
                            Text(
                                text = "[stderr]\n$parsedStderr",
                                style = AtonMonoTypography.small,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = if (commandExpanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Text(
                            text = displayOutputText,
                            style = AtonMonoTypography.small,
                            color = if (!isInProgress && !isSuccess) MaterialTheme.colorScheme.error else atonColors.mutedText,
                            maxLines = if (commandExpanded) Int.MAX_VALUE else 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else if (isInProgress) {
                    Text(
                        text = "Streaming output…",
                        style = MaterialTheme.typography.bodySmall,
                        color = atonColors.mutedText
                    )
                }
            }

            HorizontalDivider(color = atonColors.subtleBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(fullOutputText.ifBlank { commandText }))
                        onCopied?.invoke(if (fullOutputText.isNotBlank()) "Output copied" else "Command copied")
                    },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("copy_command_${execution.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Copy", style = MaterialTheme.typography.labelSmall)
                }
                if (fullOutputText.isNotBlank()) {
                    TextButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(fullOutputText))
                            onCopied?.invoke("Output copied")
                        },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("copy_output_${execution.id}")
                    ) {
                        Text("Copy output", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(
                        onClick = { showFullDialog = true },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("expand_output_${execution.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text("Expand", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                if (!isInProgress && onRerunTermuxCommand != null && execution.toolName.startsWith("termux_")) {
                    TextButton(
                        onClick = { onRerunTermuxCommand(commandText, workingDir) },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("rerun_termux_button_${execution.id}")
                    ) {
                        Text("Re-run", style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (onOpenInTermux != null && execution.toolName.startsWith("termux_")) {
                    TextButton(
                        onClick = { onOpenInTermux(commandText, workingDir) },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("open_in_termux_button_${execution.id}")
                    ) {
                        Text("Termux", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }

    if (showFullDialog) {
        AlertDialog(
            onDismissRequest = { showFullDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = commandText,
                    style = AtonMonoTypography.medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Text(
                    text = fullOutputText.ifBlank { "No output" },
                    style = AtonMonoTypography.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(fullOutputText))
                        onCopied?.invoke("Output copied")
                        showFullDialog = false
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Copy output") }
            },
            dismissButton = {
                TextButton(onClick = { showFullDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
fun ToolExecutionCard(
    execution: ToolExecutionEntity,
    repeatCount: Int = 1,
    embeddedInGroup: Boolean = false,
    onAnswerQuestion: ((String) -> Unit)? = null,
    onOpenInTermux: ((command: String, workingDirectory: String?) -> Unit)? = null,
    onRerunTermuxCommand: ((command: String, workingDirectory: String?) -> Unit)? = null,
    onOpenFileInEditor: ((relativePath: String, lineNumber: Int?) -> Unit)? = null,
    onCopied: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var expanded by remember(execution.id) { mutableStateOf(false) }
    val isQuestionTool = execution.toolName == "question" || execution.toolName == "ask_question"
    val isCompleted = execution.status == ToolExecutionStatus.COMPLETED.name || execution.resultText.isNotBlank()

    // If it's a question tool waiting for user response, render the Interactive Question Card
    if (isQuestionTool && !isCompleted && onAnswerQuestion != null) {
        val (prompt, options) = remember(execution.argumentsJson) {
            parseQuestionArguments(execution.argumentsJson)
        }
        QuestionCard(
            prompt = prompt,
            options = options.take(com.atoncode.app.feature.chat.MAX_QUESTION_OPTION_CHIPS),
            onSelectOption = { chosen -> onAnswerQuestion(chosen) },
            onSubmitCustomAnswer = { custom -> onAnswerQuestion(custom) },
            onSkip = { onAnswerQuestion("The user dismissed the question.") },
            modifier = modifier
        )
        return
    }

    val isRunningCmd = execution.status == ToolExecutionStatus.RUNNING_COMMAND.name
    val isInProgress = isRunningCmd ||
        execution.status == ToolExecutionStatus.THINKING.name ||
        execution.status == ToolExecutionStatus.READING_FILE.name ||
        execution.status == ToolExecutionStatus.SEARCHING_PROJECT.name ||
        execution.status == ToolExecutionStatus.WRITING_FILE.name ||
        execution.status == ToolExecutionStatus.EDITING_FILE.name ||
        execution.status == ToolExecutionStatus.WAITING_APPROVAL.name
    var liveElapsedSec by remember(execution.id, isInProgress) {
        mutableLongStateOf(((System.currentTimeMillis() - execution.createdAt).coerceAtLeast(0L)) / 1000L)
    }
    LaunchedEffect(execution.id, isRunningCmd) {
        while (isRunningCmd) {
            liveElapsedSec = ((System.currentTimeMillis() - execution.createdAt).coerceAtLeast(0L)) / 1000L
            delay(1000L)
        }
    }

    val isSuccess = execution.status == ToolExecutionStatus.COMPLETED.name ||
        (!isInProgress && execution.status != ToolExecutionStatus.FAILED.name && execution.errorMessage.isNullOrBlank())

    val atonColors = LocalAtonColors.current
    val statusIcon = if (isSuccess) Icons.Rounded.Check else Icons.Rounded.Close
    val statusTint = if (isSuccess) atonColors.success else MaterialTheme.colorScheme.error

    val formattedArgs = remember(execution.argumentsJson) {
        prettyPrintJsonOrRaw(execution.argumentsJson)
    }
    val (displayResultText, _) = remember(execution.resultText) {
        com.atoncode.app.feature.chat.truncateOutputForDisplay(execution.resultText)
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
    val (parsedStdout, parsedStderr) = remember(displayResultText) {
        splitTermuxOutputStreams(displayResultText)
    }

    val displayToolName = remember(execution.toolName) {
        formatToolDisplayName(execution.toolName)
    }

    val targetOrSummary = remember(execution.targetPath, execution.summary, shellCommandInfo, execution.argumentsJson, repeatCount) {
        val base = when {
            shellCommandInfo != null -> shellCommandInfo.first
            else -> com.atoncode.app.feature.chat.formatMergedToolTarget(execution)
        }
        if (repeatCount > 1 && base.isNotBlank()) "$base x$repeatCount" else base
    }
    val isEditableFileTool = execution.toolName in FILE_EDITOR_TOOL_NAMES
    val editorTargetPath = remember(execution.toolName, execution.targetPath, isEditableFileTool) {
        if (isEditableFileTool) execution.targetPath?.trim()?.takeIf { it.isNotEmpty() } else null
    }
    val editorTargetLine = remember(execution.argumentsJson, isEditableFileTool) {
        if (!isEditableFileTool) null
        else runCatching {
            val obj = kotlinx.serialization.json.Json.parseToJsonElement(execution.argumentsJson) as? kotlinx.serialization.json.JsonObject
            (obj?.get("start_line") as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.toIntOrNull()
                ?: (obj?.get("line_number") as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.toIntOrNull()
        }.getOrNull()
    }
    val diffPreviewLines = remember(execution.toolName, execution.resultText, isSuccess) {
        if (isSuccess && execution.toolName in FILE_DIFF_TOOL_NAMES) {
            extractDiffPreviewLines(execution.resultText)
        } else {
            emptyList()
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tool_execution_card_${execution.id}"),
        shape = RoundedCornerShape(if (embeddedInGroup) 8.dp else 12.dp),
        color = if (embeddedInGroup) Color.Transparent else MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = if (embeddedInGroup) 4.dp else 14.dp,
                vertical = if (embeddedInGroup) 7.dp else 10.dp
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isInProgress) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = statusTint,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = displayToolName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (targetOrSummary.isNotBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = targetOrSummary,
                        style = AtonMonoTypography.medium,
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
                        style = AtonMonoTypography.small,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else if (parsedExitCode != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    StatusChip(
                        text = "exit $parsedExitCode",
                        tone = if (parsedExitCode == 0) StatusChipTone.SUCCESS else StatusChipTone.ERROR,
                        monospace = true
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = atonColors.mutedText,
                    modifier = Modifier.size(16.dp)
                )
            }

            if (diffPreviewLines.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = atonColors.codeSurface,
                    border = BorderStroke(1.dp, atonColors.subtleBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .testTag("tool_diff_preview_${execution.id}")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        diffPreviewLines.forEach { diffLine ->
                            val lineColor = when {
                                diffLine.startsWith("+") -> atonColors.success
                                diffLine.startsWith("-") -> MaterialTheme.colorScheme.error
                                diffLine.startsWith("@@") -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Text(
                                text = diffLine,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 11.sp,
                                color = lineColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (!isInProgress && editorTargetPath != null && onOpenFileInEditor != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = { onOpenFileInEditor(editorTargetPath, editorTargetLine) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("open_in_editor_${execution.id}")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (editorTargetLine != null) "Open in editor · L$editorTargetLine" else "Open in editor",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            val isTermuxTool = execution.toolName.startsWith("termux_", ignoreCase = true)
            val isTermuxFailure = isTermuxTool && !isInProgress && !isSuccess
            if (isTermuxFailure) {
                val parsedTermuxErr = remember(execution.errorMessage, execution.resultText) {
                    parseTermuxToolError(
                        errorMessage = execution.errorMessage,
                        resultText = execution.resultText
                    )
                }
                var showTermuxDetails by remember(execution.id) { mutableStateOf(false) }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .testTag("termux_tool_error_banner_${execution.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (!parsedTermuxErr.stage.isNullOrBlank()) {
                            Text(
                                text = "Stage: ${parsedTermuxErr.stage}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Text(
                            text = parsedTermuxErr.error,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!parsedTermuxErr.suggestedFix.isNullOrBlank()) {
                            Text(
                                text = "Suggested fix: ${parsedTermuxErr.suggestedFix}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { showTermuxDetails = !showTermuxDetails },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                modifier = Modifier.testTag("termux_tool_error_details_toggle_${execution.id}")
                            ) {
                                Text(
                                    text = if (showTermuxDetails) "Hide details" else "Details",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = if (showTermuxDetails) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = if (showTermuxDetails) "Hide details" else "Show details",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            if (shellCommandInfo != null && onRerunTermuxCommand != null) {
                                TextButton(
                                    onClick = { onRerunTermuxCommand(shellCommandInfo.first, shellCommandInfo.second) },
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text("Re-run", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }

                        AnimatedVisibility(visible = showTermuxDetails) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = atonColors.codeSurface,
                                border = BorderStroke(1.dp, atonColors.subtleBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("termux_tool_error_details_body_${execution.id}")
                            ) {
                                Text(
                                    text = displayResultText.ifBlank {
                                        execution.errorMessage ?: "No diagnostic details recorded."
                                    },
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 11.sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 240.dp)
                                        .verticalScroll(rememberScrollState())
                                        .horizontalScroll(rememberScrollState())
                                        .padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                    } else if (displayResultText.isNotBlank()) {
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
                                text = displayResultText,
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
 * Compact interactive Question Card:
 * Question prompt, up to 3 option chips, compact text input + Send + Skip.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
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
    val visibleOptions = remember(options) {
        options.take(com.atoncode.app.feature.chat.MAX_QUESTION_OPTION_CHIPS)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("interactive_question_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = prompt,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (visibleOptions.isNotEmpty()) {
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    visibleOptions.forEach { option ->
                        Surface(
                            onClick = { onSelectOption(option) },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .testTag("question_option_${option.take(15).lowercase().replace(" ", "_")}")
                        ) {
                            Text(
                                text = option,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 14.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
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
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("question_custom_input"),
                        decorationBox = { innerTextField ->
                            if (customAnswer.isEmpty()) {
                                Text(
                                    text = "Custom answer…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = atonColors.mutedText
                                )
                            }
                            innerTextField()
                        }
                    )
                }

                Button(
                    onClick = {
                        if (customAnswer.isNotBlank()) {
                            onSubmitCustomAnswer(customAnswer.trim())
                            customAnswer = ""
                        }
                    },
                    enabled = customAnswer.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("question_send_button")
                ) {
                    Text("Send", style = MaterialTheme.typography.labelLarge)
                }

                TextButton(
                    onClick = onSkip,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("question_skip_button")
                ) {
                    Text(
                        text = "Skip",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

fun formatToolDisplayName(toolName: String): String = when (toolName.lowercase()) {
    "read_file" -> "Read"
    "read_file_range" -> "Read"
    "read_multiple_files" -> "Read"
    "get_file_metadata" -> "Inspected"
    "analyze_file" -> "Analyzed"
    "inspect_imports" -> "Inspected imports"
    "find_references" -> "Searched refs"
    "detect_possible_errors" -> "Checked"
    "write_file" -> "Edited"
    "create_file" -> "Created"
    "create_directory" -> "Created folder"
    "replace_text" -> "Edited"
    "insert_text" -> "Edited"
    "delete_file" -> "Deleted"
    "rename_file" -> "Renamed"
    "list_directory" -> "Listed"
    "list_project_files" -> "Listed"
    "list_dir_external" -> "Listed external"
    "get_project_structure" -> "Mapped tree"
    "get_project_info" -> "Project info"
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
    "import_project" -> "Imported project"
    else -> toolName
}

private fun extractCompactArgHint(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    return runCatching {
        val json = kotlinx.serialization.json.Json.parseToJsonElement(trimmed) as? kotlinx.serialization.json.JsonObject
            ?: return@runCatching null
        val keys = listOf("path", "filePath", "source_path", "query", "pattern", "command", "url", "name")
        for (k in keys) {
            val v = (json[k] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.trim()
            if (!v.isNullOrBlank()) {
                return@runCatching v.substringAfterLast('/').ifBlank { v }.take(60)
            }
        }
        null
    }.getOrNull()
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

private data class ParsedTermuxToolError(
    val stage: String?,
    val error: String,
    val suggestedFix: String?
)

private fun parseTermuxToolError(
    errorMessage: String?,
    resultText: String
): ParsedTermuxToolError {
    val lines = errorMessage.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }
    var stage: String? = null
    var errorLine: String? = null
    var fixLine: String? = null
    val otherLines = mutableListOf<String>()

    for (line in lines) {
        when {
            line.startsWith("Stage:", ignoreCase = true) ->
                stage = line.substringAfter(':').trim().takeIf { it.isNotEmpty() }
            line.startsWith("Error:", ignoreCase = true) ->
                errorLine = line.substringAfter(':').trim().takeIf { it.isNotEmpty() }
            line.startsWith("Fix:", ignoreCase = true) || line.startsWith("Suggested fix:", ignoreCase = true) ->
                fixLine = line.substringAfter(':').trim().takeIf { it.isNotEmpty() }
            else -> otherLines.add(line)
        }
    }

    if (stage == null && resultText.isNotBlank()) {
        stage = Regex("""Stage:\s*([^\n]+)""").find(resultText)?.groupValues?.getOrNull(1)?.trim()
    }
    if (fixLine == null && resultText.isNotBlank()) {
        fixLine = Regex("""Suggested fix:\s*([^\n]+)""").find(resultText)?.groupValues?.getOrNull(1)?.trim()
    }

    val resolvedError = errorLine
        ?: otherLines.joinToString(" ").takeIf { it.isNotBlank() }
        ?: "Termux command failed."
    return ParsedTermuxToolError(
        stage = stage,
        error = resolvedError,
        suggestedFix = fixLine
    )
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

private val FILE_EDITOR_TOOL_NAMES = setOf(
    "read_file", "read_file_range", "write_file", "create_file", "replace_text", "insert_text"
)

private val FILE_DIFF_TOOL_NAMES = setOf(
    "write_file", "create_file", "replace_text", "insert_text"
)

internal fun extractDiffPreviewLines(resultText: String, maxLines: Int = 12): List<String> {
    if (resultText.isBlank()) return emptyList()
    return resultText.lineSequence()
        .filter { line ->
            line.startsWith("@@") ||
                (line.startsWith("+") && !line.startsWith("+++")) ||
                (line.startsWith("-") && !line.startsWith("---"))
        }
        .take(maxLines)
        .toList()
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
            shape = MaterialTheme.shapes.large,
            color = when {
                message.isError -> MaterialTheme.colorScheme.errorContainer
                isUser -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                else -> MaterialTheme.colorScheme.surface
            }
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
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = LocalAtonColors.current.warning
            )
        },
        title = {
            Text(
                text = "Permission required",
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
                        shape = RoundedCornerShape(8.dp),
                        color = LocalAtonColors.current.codeSurface,
                        border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder)
                    ) {
                        Text(
                            text = targetDetail,
                            style = AtonMonoTypography.small,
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
                Button(
                    onClick = { onDecision(PermissionDecision.ALWAYS_ALLOW) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("permission_always_allow_button")
                ) {
                    Text("Always allow")
                }
            }
        }
    )
}
