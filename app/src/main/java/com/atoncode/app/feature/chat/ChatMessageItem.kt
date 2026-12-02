package com.atoncode.app.feature.chat

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.database.FileChangeEntity
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.MessageStatus
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.core.ui.components.AtonLogoMark
import com.atoncode.app.core.ui.components.ToolExecutionCard
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.example.BuildConfig
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.URI
import java.time.Instant
import java.util.Date
import java.util.Locale

private val THINK_REGEX = Regex("<think>([\\s\\S]*?)</think>", RegexOption.IGNORE_CASE)

fun extractThinkingAndCleanContent(raw: String): Pair<String, String> {
    val match = THINK_REGEX.find(raw)
    return if (match != null) {
        val thinking = match.groupValues[1].trim()
        val clean = raw.replace(match.value, "").trim()
        thinking to clean
    } else {
        "" to raw
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatMessageItem(
    message: MessageEntity,
    providerDisplayName: String?,
    isLatestAssistant: Boolean,
    isStreamingActive: Boolean,
    liveStreamingText: String = "",
    liveReasoningText: String = "",
    streamingStartedAtMs: Long? = null,
    firstTokenAtMs: Long? = null,
    streamingPrefixChars: Int = 0,
    providerBaseUrl: String? = null,
    errorElapsedSeconds: Long? = null,
    associatedTools: List<ToolExecutionEntity> = emptyList(),
    associatedFileChanges: List<FileChangeEntity> = emptyList(),
    fallbackNotices: List<String> = emptyList(),
    onAnswerQuestion: ((questionId: String, answer: String) -> Unit)? = null,
    onOpenInTermux: ((command: String, workingDirectory: String?) -> Unit)? = null,
    onRerunTermuxCommand: ((command: String, workingDirectory: String?) -> Unit)? = null,
    onCopied: (String) -> Unit,
    onRetry: (() -> Unit)? = null,
    onContinue: (() -> Unit)? = null,
    onRegenerate: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onOpenProviders: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isUser = message.role == "user"
    val isSystem = message.role == "system"
    val isLiveBubble = message.status == MessageStatus.STREAMING && isStreamingActive
    val rawDisplayContent = if (isLiveBubble) liveStreamingText else message.content

    val (extractedThinking, cleanContent) = remember(rawDisplayContent) {
        extractThinkingAndCleanContent(rawDisplayContent)
    }

    val reasoningToShow = if (isLiveBubble && liveReasoningText.isNotBlank()) {
        liveReasoningText
    } else {
        extractedThinking
    }

    val textToRender = if (extractedThinking.isNotBlank()) cleanContent else rawDisplayContent

    val clipboard = LocalClipboardManager.current
    val atonColors = LocalAtonColors.current
    var copiedMessage by remember { mutableStateOf(false) }
    var showReasoning by remember { mutableStateOf(false) }

    LaunchedEffect(copiedMessage) {
        if (copiedMessage) {
            delay(1800)
            copiedMessage = false
        }
    }

    val formattedTime = remember(message.createdAt) {
        DateFormat.format("HH:mm", Date(message.createdAt)).toString()
    }

    val parsedFallbackNotices = remember(message.requestMetadataJson, fallbackNotices) {
        val fromJson = runCatching {
            val json = Json.parseToJsonElement(message.requestMetadataJson.orEmpty()) as? JsonObject
            val list = mutableListOf<String>()
            val notice = (json?.get("fallbackNotice") as? JsonPrimitive)?.contentOrNull
            if (!notice.isNullOrBlank()) list.add(notice)
            val arr = json?.get("fallbackNotices") as? JsonArray
            arr?.forEach { (it as? JsonPrimitive)?.contentOrNull?.let { n -> list.add(n) } }
            list
        }.getOrDefault(emptyList())
        (fallbackNotices + fromJson).distinct()
    }

    val hasUsage = message.inputTokens != null || message.outputTokens != null || message.totalTokens != null
    val canContinue = !isUser && !isSystem &&
        (message.status == MessageStatus.ERROR || message.status == MessageStatus.STOPPED) &&
        message.content.isNotBlank() &&
        !(message.isError && message.content == message.errorMessage) &&
        !(message.status == MessageStatus.STOPPED && message.content == "Generation stopped.") &&
        onContinue != null

    val showActionsRow = !isLiveBubble && !isUser &&
        (hasUsage || message.isError || canContinue || (isLatestAssistant && onRegenerate != null))

    if (isUser) {
        // ----------------- USER MESSAGE (Screenshot 49) -----------------
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.End
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF1D72F2), // Vibrant Royal Blue
                modifier = Modifier
                    .widthIn(max = 340.dp)
                    .testTag("chat_message_${message.id}")
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White
                    )

                    // Image attachment badge (Screenshot 49)
                    if (!message.attachmentSummary.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = null,
                                tint = Color(0xFFFFD54F),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = message.attachmentSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    } else if (message.isError && (rawDisplayContent == message.errorMessage || message.content.isBlank())) {
        // ----------------- ASSISTANT ERROR (Screenshot 49) -----------------
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .testTag("chat_message_${message.id}"),
            horizontalAlignment = Alignment.Start
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Assistant Avatar
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    AtonLogoMark(size = 16.dp)
                }

                Column(modifier = Modifier.weight(1f)) {
                    // Crimson Error Container (Screenshot 49)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFFA50E0E), // Crimson
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = message.errorMessage
                                    ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                                    ?: message.content.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                                    ?: "Request failed.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White
                            )
                        }
                    }

                    // Model name label underneath (Screenshot 49)
                    if (!message.modelId.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = message.modelId,
                            style = MaterialTheme.typography.labelSmall,
                            color = atonColors.mutedText
                        )
                    }

                    // Fallback warning notice (Screenshot 49)
                    parsedFallbackNotices.forEach { notice ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = atonColors.warning,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = notice,
                                style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                                color = atonColors.warning
                            )
                        }
                    }

                    // Action buttons
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (canContinue) {
                            TextButton(
                                onClick = onContinue,
                                modifier = Modifier.testTag("continue_message_${message.id}")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Continue", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (onRetry != null) {
                            TextButton(
                                onClick = onRetry,
                                modifier = Modifier.testTag("retry_message_${message.id}")
                            ) {
                                Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Retry", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (onOpenProviders != null) {
                            TextButton(
                                onClick = onOpenProviders,
                                modifier = Modifier.testTag("configure_provider_from_error")
                            ) {
                                Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Providers", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        TextButton(
                            onClick = {
                                val details = buildErrorDetailsText(
                                    message = message,
                                    providerName = providerDisplayName?.takeIf { it.isNotBlank() } ?: message.providerId ?: "unknown",
                                    providerHost = extractSafeHost(providerBaseUrl),
                                    elapsedSeconds = errorElapsedSeconds
                                )
                                clipboard.setText(AnnotatedString(details))
                                onCopied("Copied")
                            },
                            modifier = Modifier.testTag("copy_error_details_${message.id}")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Copy details", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    } else {
        // ----------------- ASSISTANT NORMAL / STREAMING / SYSTEM MESSAGE (Screenshots 50, 52, 53, 56, 57, 58, 60, 61) -----------------
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .testTag("chat_message_${message.id}"),
            horizontalAlignment = Alignment.Start
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Assistant Avatar
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    AtonLogoMark(size = 16.dp)
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // 1) Collapsible Thinking Block (Screenshots 50, 52, 53, 56, 59, 61)
                    if (reasoningToShow.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, atonColors.subtleBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { showReasoning = !showReasoning },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Info,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "Thinking",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(
                                        imageVector = if (showReasoning) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = if (showReasoning) "Collapse" else "Expand",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                AnimatedVisibility(visible = showReasoning) {
                                    Text(
                                        text = reasoningToShow,
                                        style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 2) Body Content (Markdown flat on background)
                    if (isLiveBubble && textToRender.isBlank()) {
                        Text(
                            text = "Connecting to ${providerDisplayName ?: message.providerId ?: "provider"}…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (textToRender.isNotBlank()) {
                        MarkdownRenderer(
                            markdown = textToRender,
                            textColor = MaterialTheme.colorScheme.onBackground,
                            onCodeCopied = onCopied
                        )
                    }

                    // 3) Associated tool executions (Screenshots 50, 52, 57, 58, 60, 61)
                    associatedTools.forEach { toolExec ->
                        val matchingChange = associatedFileChanges.firstOrNull { ch ->
                            ch.taskId == toolExec.taskId &&
                                !toolExec.targetPath.isNullOrBlank() &&
                                ch.filePath == toolExec.targetPath
                        }
                        ToolExecutionCard(
                            execution = toolExec,
                            associatedFileChange = matchingChange,
                            onAnswerQuestion = { answer -> onAnswerQuestion?.invoke(toolExec.id, answer) },
                            onOpenInTermux = onOpenInTermux,
                            onRerunTermuxCommand = onRerunTermuxCommand
                        )
                    }

                    // If partial text had a trailing error callout
                    val cleanTrailingError = message.errorMessage
                        ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                    if (message.isError && cleanTrailingError != null && textToRender != cleanTrailingError) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFA50E0E),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = cleanTrailingError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    // 4) Live streaming progress indicator & token stats
                    if (isLiveBubble) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

                        if (streamingStartedAtMs != null) {
                            var nowMs by remember(streamingStartedAtMs) { mutableLongStateOf(System.currentTimeMillis()) }
                            LaunchedEffect(isLiveBubble, streamingStartedAtMs) {
                                while (isLiveBubble) {
                                    nowMs = System.currentTimeMillis()
                                    delay(1000L)
                                }
                            }
                            val totalSec = ((nowMs - streamingStartedAtMs).coerceAtLeast(0L) / 1000L)
                            val receivedChars = (rawDisplayContent.length - streamingPrefixChars).coerceAtLeast(0)
                            val statusLine = if (firstTokenAtMs == null || receivedChars == 0) {
                                "Waiting for the model… ${totalSec}s"
                            } else {
                                val secSinceFirst = ((nowMs - firstTokenAtMs).coerceAtLeast(1000L)) / 1000.0
                                val tokPerSec = (receivedChars / 4.0) / secSinceFirst
                                String.format(Locale.US, "Writing… %ds · ≈%.1f tok/s", totalSec, tokPerSec)
                            }
                            Text(
                                text = statusLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = atonColors.mutedText,
                                modifier = Modifier.testTag("streaming_live_status")
                            )
                        }
                    }

                    // 5) Model label (Screenshots 49, 50, 51, 56)
                    if (!message.modelId.isNullOrBlank()) {
                        Text(
                            text = message.modelId,
                            style = MaterialTheme.typography.labelSmall,
                            color = atonColors.mutedText
                        )
                    }

                    // 6) Fallback notices (Screenshots 50, 52, 58, 59)
                    parsedFallbackNotices.forEach { notice ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = atonColors.warning,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = notice,
                                style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                                color = atonColors.warning
                            )
                        }
                    }

                    // 7) Action bar row (Continue, Regenerate, Copy, Delete)
                    if (showActionsRow || textToRender.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (hasUsage) {
                                val parts = buildList {
                                    message.inputTokens?.let { add("${it} in") }
                                    message.outputTokens?.let { add("${it} out") }
                                    message.totalTokens?.let { add("${it} tok") }
                                }.joinToString(" · ")
                                Text(
                                    text = parts,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = atonColors.mutedText,
                                    modifier = Modifier.testTag("message_usage_${message.id}")
                                )
                            } else {
                                Spacer(modifier = Modifier.width(1.dp))
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                                verticalArrangement = Arrangement.Center
                            ) {
                                if (canContinue) {
                                    TextButton(
                                        onClick = onContinue,
                                        modifier = Modifier.testTag("continue_message_${message.id}")
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Continue", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                if (message.isError && onRetry != null) {
                                    TextButton(
                                        onClick = onRetry,
                                        modifier = Modifier.testTag("retry_message_${message.id}")
                                    ) {
                                        Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Retry", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                if (!message.isError && isLatestAssistant && onRegenerate != null) {
                                    TextButton(
                                        onClick = onRegenerate,
                                        modifier = Modifier.testTag("regenerate_response_button")
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Regenerate", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                if (textToRender.isNotBlank()) {
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(textToRender))
                                            copiedMessage = true
                                            onCopied("Message copied to clipboard")
                                        },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(36.dp)
                                            .testTag("copy_message_${message.id}")
                                    ) {
                                        Icon(
                                            imageVector = if (copiedMessage) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                            contentDescription = "Copy message",
                                            tint = if (copiedMessage) atonColors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                                if (onDelete != null && !isLiveBubble) {
                                    IconButton(
                                        onClick = onDelete,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(36.dp)
                                            .testTag("delete_message_${message.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete message",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(15.dp)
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
}

private fun extractSafeHost(rawUrl: String?): String {
    val trimmed = rawUrl?.trim().orEmpty()
    if (trimmed.isEmpty()) return "unknown"
    return runCatching {
        val uri = URI(trimmed)
        uri.host?.takeIf { it.isNotBlank() }
            ?: trimmed.substringAfter("://")
                .substringBefore("/")
                .substringBefore("?")
                .substringBefore("#")
                .substringAfter("@")
                .substringBefore(":")
                .takeIf { it.isNotBlank() }
            ?: "unknown"
    }.getOrDefault("unknown")
}

private fun buildErrorDetailsText(
    message: MessageEntity,
    providerName: String,
    providerHost: String,
    elapsedSeconds: Long?
): String {
    val timeIso = Instant.ofEpochMilli(message.createdAt).toString()
    val receivedChars = if (message.content.isNotBlank() && message.content != message.errorMessage) {
        message.content.length
    } else {
        0
    }
    return buildString {
        appendLine("Time: $timeIso")
        appendLine("App version: ${BuildConfig.VERSION_NAME}")
        appendLine("Provider: $providerName")
        appendLine("Host: $providerHost")
        appendLine("Model: ${message.modelId?.ifBlank { null } ?: "unknown"}")
        appendLine("Error type: ${message.errorType?.ifBlank { null } ?: "UNKNOWN"}")
        appendLine("Error message: ${message.errorMessage?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) } ?: "Unknown error"}")
        if (elapsedSeconds != null) {
            appendLine("Elapsed: ${elapsedSeconds}s")
        }
        append("Chars received: $receivedChars")
    }
}
