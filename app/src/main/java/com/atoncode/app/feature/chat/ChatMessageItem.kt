package com.atoncode.app.feature.chat

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.MessageStatus
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.core.ui.components.GroupedToolExecutionsBlock
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.example.BuildConfig
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.net.URI
import java.time.Instant
import java.util.Locale

fun extractThinkingAndCleanContent(raw: String): Pair<String, String> {
    if (raw.isEmpty()) return "" to raw
    return runCatching {
        val startTag = "<think>"
        val endTag = "</think>"
        val startIdx = raw.indexOf(startTag, ignoreCase = true)
        if (startIdx < 0) return@runCatching "" to raw
        val contentStart = startIdx + startTag.length
        val endIdx = raw.indexOf(endTag, startIndex = contentStart, ignoreCase = true)
        if (endIdx < 0) {
            "" to raw
        } else {
            val thinking = raw.substring(contentStart, endIdx).trim()
            val clean = (raw.substring(0, startIdx) + raw.substring(endIdx + endTag.length)).trim()
            thinking to clean
        }
    }.getOrElse { "" to raw }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun ChatMessageItem(
    message: MessageEntity,
    providerDisplayName: String?,
    isLatestAssistant: Boolean,
    isStreamingActive: Boolean,
    liveStreamingText: String = "",
    liveReasoningText: String = "",
    liveThinkingElapsedSeconds: Int = 0,
    streamingStartedAtMs: Long? = null,
    firstTokenAtMs: Long? = null,
    streamingPrefixChars: Int = 0,
    providerBaseUrl: String? = null,
    errorElapsedSeconds: Long? = null,
    associatedTools: List<ToolExecutionEntity> = emptyList(),
    fallbackNotices: List<String> = emptyList(),
    onAnswerQuestion: ((questionId: String, answer: String) -> Unit)? = null,
    onOpenInTermux: ((command: String, workingDirectory: String?) -> Unit)? = null,
    onRerunTermuxCommand: ((command: String, workingDirectory: String?) -> Unit)? = null,
    onOpenFileInEditor: ((relativePath: String, lineNumber: Int?) -> Unit)? = null,
    onCopied: (String) -> Unit,
    onRetry: (() -> Unit)? = null,
    onContinue: (() -> Unit)? = null,
    onRegenerate: (() -> Unit)? = null,
    onEdit: ((String) -> Unit)? = null,
    onSelectText: ((String) -> Unit)? = null,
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

    val parsedMetadata = remember(message.requestMetadataJson) {
        runCatching {
            val json = Json.parseToJsonElement(message.requestMetadataJson.orEmpty()) as? JsonObject
            val notices = mutableListOf<String>()
            val notice = (json?.get("fallbackNotice") as? JsonPrimitive)?.contentOrNull
            if (!notice.isNullOrBlank()) notices.add(notice)
            val arr = json?.get("fallbackNotices") as? JsonArray
            arr?.forEach { (it as? JsonPrimitive)?.contentOrNull?.let { n -> notices.add(n) } }
            val metaThinking = (json?.get("thinkingText") as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val metaThinkingSec = (json?.get("thinkingSeconds") as? JsonPrimitive)?.intOrNull ?: 0
            Triple(notices.toList(), metaThinking, metaThinkingSec)
        }.getOrDefault(Triple(emptyList(), "", 0))
    }

    val reasoningToShow = when {
        isLiveBubble && liveReasoningText.isNotBlank() -> liveReasoningText
        extractedThinking.isNotBlank() -> extractedThinking
        parsedMetadata.second.isNotBlank() -> parsedMetadata.second
        else -> ""
    }
    val reasoningSeconds = if (isLiveBubble) liveThinkingElapsedSeconds else parsedMetadata.third
    val textToRender = if (extractedThinking.isNotBlank()) cleanContent else rawDisplayContent

    val clipboard = LocalClipboardManager.current
    val atonColors = LocalAtonColors.current
    var copiedMessage by remember { mutableStateOf(false) }
    var userToggledReasoning by remember(message.id) { mutableStateOf<Boolean?>(null) }
    var showMessageMenu by remember { mutableStateOf(false) }

    LaunchedEffect(copiedMessage) {
        if (copiedMessage) {
            delay(1800)
            copiedMessage = false
        }
    }

    val parsedFallbackNotices = remember(parsedMetadata.first, fallbackNotices) {
        (fallbackNotices + parsedMetadata.first).distinct()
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
        // ----------------- USER MESSAGE -----------------
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.End
        ) {
            Box {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .combinedClickable(
                            onClick = {},
                            onLongClick = { showMessageMenu = true }
                        )
                        .testTag("chat_message_${message.id}")
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(
                            text = message.content,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onPrimary
                        )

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
                                    tint = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = message.attachmentSummary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                                )
                            }
                        }
                    }
                }

                DropdownMenu(
                    expanded = showMessageMenu,
                    onDismissRequest = { showMessageMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Copy") },
                        leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                        onClick = {
                            showMessageMenu = false
                            clipboard.setText(AnnotatedString(message.content))
                            onCopied("Message copied to clipboard")
                        }
                    )
                    if (onSelectText != null) {
                        DropdownMenuItem(
                            text = { Text("Select text") },
                            leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null) },
                            onClick = {
                                showMessageMenu = false
                                onSelectText(message.content)
                            }
                        )
                    }
                    if (onEdit != null) {
                        DropdownMenuItem(
                            text = { Text("Edit") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = {
                                showMessageMenu = false
                                onEdit(message.content)
                            }
                        )
                    }
                }
            }
        }
    } else if (message.isError && (rawDisplayContent == message.errorMessage || message.content.isBlank())) {
        // ----------------- ASSISTANT ERROR -----------------
        val cleanErrorText = message.errorMessage
            ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            ?: message.content.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            ?: "Request failed."

        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = {},
                        onLongClick = { showMessageMenu = true }
                    )
                    .testTag("chat_message_${message.id}"),
                horizontalAlignment = Alignment.Start
            ) {
                // Associated tools remain visible even if this assistant turn later failed
                if (associatedTools.isNotEmpty()) {
                    GroupedToolExecutionsBlock(
                        executions = associatedTools,
                        isRunningGroup = false,
                        onAnswerQuestion = onAnswerQuestion,
                        onOpenInTermux = onOpenInTermux,
                        onRerunTermuxCommand = onRerunTermuxCommand,
                        onOpenFileInEditor = onOpenFileInEditor,
                        onCopied = onCopied
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = cleanErrorText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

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

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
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

            DropdownMenu(
                expanded = showMessageMenu,
                onDismissRequest = { showMessageMenu = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Copy") },
                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                    onClick = {
                        showMessageMenu = false
                        clipboard.setText(AnnotatedString(cleanErrorText))
                        onCopied("Copied")
                    }
                )
                if (onSelectText != null) {
                    DropdownMenuItem(
                        text = { Text("Select text") },
                        leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null) },
                        onClick = {
                            showMessageMenu = false
                            onSelectText(cleanErrorText)
                        }
                    )
                }
                if (onRetry != null) {
                    DropdownMenuItem(
                        text = { Text("Retry") },
                        leadingIcon = { Icon(Icons.Rounded.Replay, contentDescription = null) },
                        onClick = {
                            showMessageMenu = false
                            onRetry()
                        }
                    )
                }
            }
        }
    } else {
        // ----------------- ASSISTANT NORMAL / STREAMING / SYSTEM MESSAGE -----------------
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = {},
                        onLongClick = { if (!isLiveBubble) showMessageMenu = true }
                    )
                    .testTag("chat_message_${message.id}"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.Start
            ) {
                // 1) Strictly single collapsible Thinking row per turn
                if (reasoningToShow.isNotBlank()) {
                    val isActivelyThinking = isLiveBubble && textToRender.isBlank() && associatedTools.isEmpty()
                    val showReasoning = userToggledReasoning ?: isActivelyThinking
                    val thinkingHeaderLabel = when {
                        isActivelyThinking && reasoningSeconds > 0 -> "Thinking… ${reasoningSeconds}s"
                        isActivelyThinking -> "Thinking…"
                        reasoningSeconds > 0 -> "Thought for ${reasoningSeconds}s"
                        else -> "Thought"
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("assistant_thinking_row_${message.id}")
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { userToggledReasoning = !showReasoning },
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
                                        tint = atonColors.mutedText,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = thinkingHeaderLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = if (showReasoning) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = if (showReasoning) "Collapse" else "Expand",
                                    tint = atonColors.mutedText,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            AnimatedVisibility(visible = showReasoning) {
                                Text(
                                    text = reasoningToShow,
                                    style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 200.dp)
                                        .verticalScroll(rememberScrollState())
                                        .padding(top = 8.dp, bottom = 4.dp)
                                )
                            }
                        }
                    }
                }

                // 2) Tool executions (Grouped tools / Command cards / Questions) BEFORE final answer
                if (associatedTools.isNotEmpty()) {
                    GroupedToolExecutionsBlock(
                        executions = associatedTools,
                        isRunningGroup = isLiveBubble,
                        onAnswerQuestion = onAnswerQuestion,
                        onOpenInTermux = onOpenInTermux,
                        onRerunTermuxCommand = onRerunTermuxCommand,
                        onOpenFileInEditor = onOpenFileInEditor,
                        onCopied = onCopied
                    )
                }

                // 3) Answer Markdown (no duplicate Thinking placeholder if Thinking row or tools already shown)
                if (textToRender.isNotBlank()) {
                    MarkdownRenderer(
                        markdown = textToRender,
                        textColor = MaterialTheme.colorScheme.onBackground,
                        onCodeCopied = onCopied
                    )
                } else if (isLiveBubble && reasoningToShow.isBlank() && associatedTools.isEmpty()) {
                    Text(
                        text = "Thinking…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                    // If partial text had a trailing error callout
                    val cleanTrailingError = message.errorMessage
                        ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                    if (message.isError && cleanTrailingError != null && textToRender != cleanTrailingError) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = cleanTrailingError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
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
                                style = com.atoncode.app.core.ui.theme.AtonMonoTypography.small,
                                color = atonColors.mutedText,
                                modifier = Modifier.testTag("streaming_live_status")
                            )
                        }
                    }

                    // 5) Model label
                    if (!message.modelId.isNullOrBlank()) {
                        Text(
                            text = message.modelId,
                            style = com.atoncode.app.core.ui.theme.AtonMonoTypography.small,
                            color = atonColors.mutedText
                        )
                    }

                    // 6) Fallback notices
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
                                    style = com.atoncode.app.core.ui.theme.AtonMonoTypography.small,
                                    color = atonColors.mutedText,
                                    modifier = Modifier.testTag("message_usage_${message.id}")
                                )
                            } else {
                                Spacer(modifier = Modifier.width(1.dp))
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.End),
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
                                            .size(40.dp)
                                            .testTag("copy_message_${message.id}")
                                    ) {
                                        Icon(
                                            imageVector = if (copiedMessage) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                            contentDescription = "Copy message",
                                            tint = if (copiedMessage) atonColors.success else atonColors.mutedText,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                if (onDelete != null && !isLiveBubble) {
                                    IconButton(
                                        onClick = onDelete,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(40.dp)
                                            .testTag("delete_message_${message.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete message",
                                            tint = atonColors.mutedText,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (!isLiveBubble) {
                DropdownMenu(
                    expanded = showMessageMenu,
                    onDismissRequest = { showMessageMenu = false }
                ) {
                    if (textToRender.isNotBlank()) {
                        DropdownMenuItem(
                            text = { Text("Copy") },
                            leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                            onClick = {
                                showMessageMenu = false
                                clipboard.setText(AnnotatedString(textToRender))
                                onCopied("Message copied to clipboard")
                            }
                        )
                        if (onSelectText != null) {
                            DropdownMenuItem(
                                text = { Text("Select text") },
                                leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null) },
                                onClick = {
                                    showMessageMenu = false
                                    onSelectText(textToRender)
                                }
                            )
                        }
                    }
                    val retryAction = onRetry ?: if (isLatestAssistant) onRegenerate else null
                    if (retryAction != null) {
                        DropdownMenuItem(
                            text = { Text("Retry") },
                            leadingIcon = { Icon(Icons.Rounded.Replay, contentDescription = null) },
                            onClick = {
                                showMessageMenu = false
                                retryAction()
                            }
                        )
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
