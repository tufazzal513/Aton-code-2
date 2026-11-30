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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.ToolExecutionEntity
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
fun ToolExecutionCard(
    execution: ToolExecutionEntity,
    onAnswerQuestion: ((String) -> Unit)? = null,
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

    val isSuccess = execution.status == ToolExecutionStatus.COMPLETED.name ||
        (execution.status != ToolExecutionStatus.FAILED.name && execution.errorMessage.isNullOrBlank())

    val atonColors = LocalAtonColors.current
    val statusIcon = if (isSuccess) Icons.Rounded.Check else Icons.Rounded.Close
    val statusTint = if (isSuccess) atonColors.success else MaterialTheme.colorScheme.error

    val displayToolName = remember(execution.toolName) {
        formatToolDisplayName(execution.toolName)
    }

    val targetOrSummary = remember(execution.targetPath, execution.summary) {
        when {
            !execution.targetPath.isNullOrBlank() -> execution.targetPath
            execution.summary.isNotBlank() && execution.summary != execution.toolName -> execution.summary
            else -> ""
        }
    }

    val formattedArgs = remember(execution.argumentsJson) {
        prettyPrintJsonOrRaw(execution.argumentsJson)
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
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.secondary
                )
                if (targetOrSummary.isNotBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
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
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 8.dp),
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

                    if (execution.resultText.isNotBlank()) {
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
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}

fun formatToolDisplayName(toolName: String): String = when (toolName.lowercase()) {
    "read_file" -> "read"
    "read_file_range" -> "read_range"
    "write_file" -> "write"
    "create_file" -> "create"
    "replace_text" -> "replace"
    "insert_text" -> "insert"
    "delete_file" -> "delete"
    "list_directory" -> "list_dir"
    "list_project_files" -> "list_files"
    "search_project_files" -> "search"
    "find_text_in_files" -> "find"
    "terminal_run_command" -> "shell"
    else -> toolName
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
