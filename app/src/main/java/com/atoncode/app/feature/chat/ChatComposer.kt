package com.atoncode.app.feature.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.ai.ChatImageAttachment
import com.atoncode.app.core.ai.ImageSupportAssessment
import com.atoncode.app.core.database.CustomCommandEntity
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionMode

@Composable
fun ChatComposer(
    inputText: String,
    onInputChange: (String) -> Unit,
    isStreaming: Boolean,
    pendingAttachments: List<ChatImageAttachment>,
    imageSupport: ImageSupportAssessment,
    attachmentWarning: String?,
    fallbackNotice: String?,
    commands: List<CustomCommandEntity>,
    projectFiles: List<String> = emptyList(),
    modelLabel: String = "",
    onOpenModelPicker: (() -> Unit)? = null,
    agentMode: AgentMode = AgentMode.BUILD,
    permissionMode: PermissionMode = PermissionMode.ASK_EVERY_TIME,
    onOpenAgentModePicker: (() -> Unit)? = null,
    onOpenPermissionModePicker: (() -> Unit)? = null,
    onPickImage: () -> Unit,
    onOpenCopyFromProject: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onDismissAttachmentWarning: () -> Unit,
    onDismissFallbackNotice: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val themeTokens = LocalAtonTokens.current
    val canSend = !isStreaming && (inputText.isNotBlank() || pendingAttachments.isNotEmpty())
    var showAddMenu by remember { mutableStateOf(false) }

    // Design pack: subtle fade behind the footer (transparent → background) so
    // the floating capsule reads as detached from the scrolled messages.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        themeTokens.surface.background.copy(alpha = 0f),
                        themeTokens.surface.background
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            fallbackNotice?.let { notice ->
                NoticeBanner(
                    text = notice,
                    icon = Icons.Rounded.SwapHoriz,
                    containerColor = themeTokens.status.warningContainer,
                    contentColor = themeTokens.status.warning,
                    onDismiss = onDismissFallbackNotice,
                    testTag = "fallback_notice_banner"
                )
            }

            attachmentWarning?.let { warning ->
                NoticeBanner(
                    text = warning,
                    icon = Icons.Rounded.Info,
                    containerColor = themeTokens.status.dangerContainer,
                    contentColor = themeTokens.status.onDangerContainer,
                    onDismiss = onDismissAttachmentWarning,
                    testTag = "attachment_warning_banner"
                )
            }

            if (pendingAttachments.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = themeTokens.surface.surfaceVariant,
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .testTag("attached_images_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = null,
                            tint = themeTokens.status.warning,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${pendingAttachments.size} image${if (pendingAttachments.size == 1) "" else "s"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = themeTokens.text.primary
                        )
                        IconButton(
                            onClick = { pendingAttachments.forEach { onRemoveAttachment(it.id) } },
                            modifier = Modifier.size(22.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Remove attached images",
                                modifier = Modifier.size(14.dp),
                                tint = themeTokens.text.secondary
                            )
                        }
                    }
                }
            }

            // Slash command popup & active command preview
            if (inputText.startsWith("/") && commands.isNotEmpty()) {
                val firstToken = inputText.trim().substringBefore(' ')
                val exactMatch = commands.firstOrNull { it.name.equals(firstToken, ignoreCase = true) }
                if (exactMatch != null && inputText.contains(' ')) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .testTag("active_slash_command_preview"),
                        shape = RoundedCornerShape(12.dp),
                        color = themeTokens.accent.primaryContainer.copy(alpha = 0.45f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = exactMatch.name,
                                style = AtonMonoTypography.medium,
                                color = themeTokens.accent.accentText
                            )
                            Text(
                                text = exactMatch.description.ifBlank { "Custom slash command ready" },
                                style = MaterialTheme.typography.bodySmall,
                                color = themeTokens.text.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                } else {
                    val matches = commands.filter {
                        it.name.contains(firstToken, ignoreCase = true)
                    }
                    if (matches.isNotEmpty()) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = themeTokens.surface.surfaceHigh
                        ) {
                            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                matches.take(5).forEach { cmd ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onInputChange("${cmd.name} ") }
                                            .padding(horizontal = 14.dp, vertical = 10.dp)
                                            .testTag("slash_command_option_${cmd.name.removePrefix("/")}"),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = cmd.name,
                                            style = AtonMonoTypography.medium,
                                            color = themeTokens.accent.accentText
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = cmd.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = themeTokens.text.secondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // @ file mention searchable popup
            val activeMention = remember(inputText) { extractActiveAtMention(inputText) }
            if (activeMention != null && projectFiles.isNotEmpty()) {
                val q = activeMention.second
                val matchedFiles = remember(projectFiles, q) {
                    if (q.isBlank()) {
                        projectFiles.take(10)
                    } else {
                        val lower = q.lowercase()
                        projectFiles
                            .filter { it.lowercase().contains(lower) }
                            .sortedWith(
                                compareByDescending<String> {
                                    it.substringAfterLast('/').lowercase().startsWith(lower)
                                }.thenBy { it.length }.thenBy { it }
                            )
                            .take(10)
                    }
                }
                if (matchedFiles.isNotEmpty()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .testTag("at_mention_popup"),
                        shape = RoundedCornerShape(16.dp),
                        color = themeTokens.surface.surfaceHigh
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .padding(vertical = 4.dp)
                        ) {
                            itemsIndexed(matchedFiles) { index, path ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val prefix = inputText.substring(0, activeMention.first)
                                            onInputChange("$prefix@$path ")
                                        }
                                        .padding(horizontal = 14.dp, vertical = 9.dp)
                                        .testTag("at_mention_option_$index"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Description,
                                        contentDescription = null,
                                        tint = themeTokens.accent.accentText,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = path,
                                        style = AtonMonoTypography.small,
                                        color = themeTokens.text.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Mode & Access chips above the pill composer
            if (onOpenAgentModePicker != null || onOpenPermissionModePicker != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 4.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onOpenAgentModePicker != null) {
                        val isPlan = agentMode == AgentMode.PLAN
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isPlan) themeTokens.status.planContainer else themeTokens.surface.surfaceVariant,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !isStreaming, onClick = onOpenAgentModePicker)
                                .testTag("composer_agent_mode_chip")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (isPlan) "Plan" else "Act",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isPlan) themeTokens.status.plan else themeTokens.text.primary
                                )
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Choose agent mode",
                                    tint = if (isPlan) themeTokens.status.plan else themeTokens.text.secondary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

                    if (onOpenPermissionModePicker != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = themeTokens.surface.surfaceVariant,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenPermissionModePicker)
                                .testTag("composer_permission_mode_chip")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = themeTokens.text.secondary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = permissionMode.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = themeTokens.text.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Design pack: floating capsule composer — 24 dp radius, small gap
            // from the screen edges (12 dp), 48 dp action row.
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = themeTokens.chat.inputBackground,
                border = BorderStroke(1.dp, themeTokens.chat.inputBorder),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("chat_composer_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        IconButton(
                            onClick = { showAddMenu = true },
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("chat_composer_add_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Add attachment or project context",
                                tint = themeTokens.text.secondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showAddMenu,
                            onDismissRequest = { showAddMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Attach image") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Image,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showAddMenu = false
                                    onPickImage()
                                },
                                modifier = Modifier.testTag("chat_attach_image_button")
                            )
                            DropdownMenuItem(
                                text = { Text("Copy from another project…") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showAddMenu = false
                                    onOpenCopyFromProject()
                                },
                                modifier = Modifier.testTag("chat_copy_from_project_button")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(2.dp))

                    if (onOpenModelPicker != null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = themeTokens.surface.surfaceHigh,
                            modifier = Modifier
                                .widthIn(max = 128.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(enabled = !isStreaming, onClick = onOpenModelPicker)
                                .minimumInteractiveComponentSize()
                                .testTag("model_selector_pill")
                        ) {
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = if (modelLabel.isBlank()) "choose model" else modelLabel,
                                    style = AtonMonoTypography.small,
                                    color = themeTokens.text.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Choose model",
                                    modifier = Modifier.size(14.dp),
                                    tint = themeTokens.text.secondary
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = "Message ATON…",
                                style = MaterialTheme.typography.bodyLarge,
                                color = themeTokens.text.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = inputText,
                            onValueChange = onInputChange,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = themeTokens.text.primary
                            ),
                            cursorBrush = SolidColor(themeTokens.accent.primary),
                            maxLines = 5,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chat_prompt_input")
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    // Design pack: 32 dp round send/stop inside a 48 dp touch target.
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isStreaming) {
                            Surface(
                                shape = CircleShape,
                                color = themeTokens.status.dangerContainer,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onStop)
                                    .testTag("chat_stop_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = "Stop generation",
                                        tint = themeTokens.status.onDangerContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = if (canSend) themeTokens.fill.primary else themeTokens.surface.surfaceHigh,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = canSend, onClick = onSend)
                                    .testTag("chat_send_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowUpward,
                                        contentDescription = "Send prompt",
                                        tint = if (canSend) themeTokens.fill.onPrimary else themeTokens.text.muted,
                                        modifier = Modifier.size(16.dp)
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

@Composable
private fun NoticeBanner(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    containerColor: Color,
    contentColor: Color,
    onDismiss: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Dismiss notice",
                    tint = contentColor,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

private fun extractActiveAtMention(input: String): Pair<Int, String>? {
    val atIdx = input.lastIndexOf('@')
    if (atIdx < 0) return null
    if (atIdx > 0 && !input[atIdx - 1].isWhitespace()) return null
    val token = input.substring(atIdx + 1)
    if (token.any { it.isWhitespace() }) return null
    return atIdx to token
}
