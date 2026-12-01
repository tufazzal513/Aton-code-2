package com.atoncode.app.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.ConnectionStatus

@Composable
fun SettingsCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
fun SettingsItemRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    trailingText: String? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    showDivider: Boolean = true,
    testTag: String = "settings_row_${title.lowercase().replace(" ", "_")}",
    onClick: (() -> Unit)? = null
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .then(
                    if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = iconTint.copy(alpha = 0.12f),
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier
                            .padding(7.dp)
                            .size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (trailingContent != null) {
                Spacer(modifier = Modifier.width(8.dp))
                trailingContent()
            } else if (!trailingText.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = trailingText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onClick != null && trailingContent == null) {
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 1.dp,
                color = LocalAtonColors.current.subtleBorder.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
fun connectionStatusColor(status: ConnectionStatus): Color {
    val atonColors = LocalAtonColors.current
    return when (status) {
        ConnectionStatus.CONNECTED -> atonColors.success
        ConnectionStatus.CONFIGURED,
        ConnectionStatus.CONNECTING -> MaterialTheme.colorScheme.primary
        ConnectionStatus.RATE_LIMITED,
        ConnectionStatus.QUOTA_EXCEEDED -> atonColors.warning
        ConnectionStatus.INVALID_API_KEY,
        ConnectionStatus.MODEL_UNAVAILABLE,
        ConnectionStatus.NETWORK_ERROR,
        ConnectionStatus.ENDPOINT_ERROR,
        ConnectionStatus.UNSUPPORTED_PROTOCOL,
        ConnectionStatus.ERROR -> MaterialTheme.colorScheme.error
        ConnectionStatus.UNCONFIGURED -> atonColors.mutedText
    }
}

@Composable
fun ProviderBrandBadge(
    providerId: String,
    name: String,
    isCustom: Boolean = false,
    isLocal: Boolean = false,
    isEnabled: Boolean = true,
    size: Dp = 42.dp
) {
    val atonColors = LocalAtonColors.current
    val (monogram, accent, iconVector) = when (providerId.lowercase()) {
        "openai" -> Triple("OA", Color(0xFF10A37F), null)
        "anthropic" -> Triple("AN", Color(0xFFD97757), null)
        "gemini" -> Triple("GM", Color(0xFF4285F4), null)
        "openrouter" -> Triple("OR", Color(0xFF6366F1), Icons.Rounded.Hub)
        "groq" -> Triple("GQ", Color(0xFFF97316), Icons.Rounded.Bolt)
        "deepseek" -> Triple("DS", Color(0xFF3B82F6), null)
        "mistral" -> Triple("MS", Color(0xFFEA580C), null)
        "xai" -> Triple("xA", Color(0xFF38BDF8), null)
        "together" -> Triple("TG", Color(0xFF8B5CF6), null)
        "cerebras" -> Triple("CB", Color(0xFFEC4899), Icons.Rounded.Bolt)
        "fireworks" -> Triple("FW", Color(0xFFA855F7), null)
        "perplexity" -> Triple("PX", Color(0xFF14B8A6), Icons.Rounded.Public)
        "huggingface" -> Triple("HF", Color(0xFFEAB308), null)
        "ollama" -> Triple("OL", Color(0xFF22C55E), Icons.Rounded.Storage)
        "lmstudio" -> Triple("LM", Color(0xFF06B6D4), Icons.Rounded.Storage)
        else -> when {
            isLocal -> Triple("LC", Color(0xFF06B6D4), Icons.Rounded.Storage)
            isCustom -> Triple("CU", MaterialTheme.colorScheme.tertiary, Icons.Rounded.Tune)
            else -> Triple(
                name.trim().take(2).uppercase().ifEmpty { "AI" },
                MaterialTheme.colorScheme.primary,
                Icons.Rounded.Memory
            )
        }
    }

    val effectiveTint = if (isEnabled) accent else atonColors.mutedText
    Surface(
        shape = MaterialTheme.shapes.small,
        color = effectiveTint.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, effectiveTint.copy(alpha = 0.32f)),
        modifier = Modifier.size(size)
    ) {
        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
            if (iconVector != null && (providerId in setOf("openrouter", "perplexity", "ollama", "lmstudio") || isCustom || isLocal)) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = name,
                    tint = effectiveTint,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Text(
                    text = monogram,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = effectiveTint
                )
            }
        }
    }
}

@Composable
fun ProviderCard(
    provider: ProviderEntity,
    keyCount: Int,
    onClick: () -> Unit,
    onToggleEnabled: ((Boolean) -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    val status = runCatching { ConnectionStatus.valueOf(provider.connectionStatus) }
        .getOrDefault(ConnectionStatus.UNCONFIGURED)
    val statusColor = connectionStatusColor(status)
    val activeModel = provider.customModelId.ifBlank { provider.defaultModelId }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag("provider_card_${provider.id}"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, atonColors.subtleBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProviderBrandBadge(
                    providerId = provider.id,
                    name = provider.name,
                    isCustom = provider.isCustom,
                    isLocal = provider.isLocal,
                    isEnabled = provider.isEnabled
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = provider.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (provider.isEnabled) MaterialTheme.colorScheme.onSurface else atonColors.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = provider.category,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = buildString {
                            if (activeModel.isNotBlank()) {
                                append(activeModel)
                            } else {
                                append(provider.baseUrl.removePrefix("https://").removePrefix("http://"))
                            }
                            append(" • $keyCount key${if (keyCount == 1) "" else "s"}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    color = statusColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = if (provider.isEnabled) status.label else "Disabled",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (provider.isEnabled) statusColor else atonColors.mutedText,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            if (onToggleEnabled != null || onRemove != null) {
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (provider.isEnabled) "Active" else "Disabled",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (onRemove != null) {
                            IconButton(
                                onClick = onRemove,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("remove_provider_${provider.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove ${provider.name}",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        if (onToggleEnabled != null) {
                            Switch(
                                checked = provider.isEnabled,
                                onCheckedChange = onToggleEnabled,
                                modifier = Modifier.testTag("toggle_provider_${provider.id}")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProjectCard(
    project: ProjectEntity,
    onClick: () -> Unit,
    sessionCount: Int = 0,
    onStartSession: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    val relativeTime = remember(project.lastOpenedAt) {
        if (project.lastOpenedAt <= 0L) "" else android.text.format.DateUtils.getRelativeTimeSpanString(
            project.lastOpenedAt,
            System.currentTimeMillis(),
            android.text.format.DateUtils.MINUTE_IN_MILLIS
        ).toString()
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag("project_card_${project.id}"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, atonColors.subtleBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                modifier = Modifier.size(42.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = project.name,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(9.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (project.templateType.isNotBlank()) {
                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = project.templateType.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = project.displayPath,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val metaText = buildString {
                    if (project.fileCount > 0) append("${project.fileCount} files")
                    if (sessionCount > 0) {
                        if (isNotEmpty()) append(" • ")
                        append(if (sessionCount == 1) "1 session" else "$sessionCount sessions")
                    }
                    if (relativeTime.isNotBlank()) {
                        if (isNotEmpty()) append(" • ")
                        append(relativeTime)
                    }
                }
                if (metaText.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = metaText,
                        style = MaterialTheme.typography.labelSmall,
                        color = atonColors.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (onStartSession != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.small)
                        .clickable(onClick = onStartSession)
                        .testTag("project_start_session_${project.id}")
                ) {
                    Text(
                        text = "Code",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ModelSelector(
    providerName: String,
    modelId: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "model_selector"
) {
    Surface(
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (modelId.isNotBlank()) "$providerName · $modelId" else "$providerName · Select model",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "Select model",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
