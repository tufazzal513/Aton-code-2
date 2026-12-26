package com.atoncode.app.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreVert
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
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.app.domain.model.ConnectionStatus

enum class StatusChipTone {
    NEUTRAL,
    SUCCESS,
    WARNING,
    ERROR,
    INFO
}

enum class AtonTileTint {
    BLUE,
    CYAN,
    PURPLE,
    GREEN,
    AMBER,
    NEUTRAL
}

@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    val themeTokens = LocalAtonTokens.current
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
        color = themeTokens.text.secondary,
        modifier = modifier.padding(horizontal = 4.dp, vertical = 6.dp)
    )
}

@Composable
fun StatusChip(
    text: String,
    modifier: Modifier = Modifier,
    tone: StatusChipTone = StatusChipTone.NEUTRAL,
    showDot: Boolean = false,
    leadingIcon: ImageVector? = null,
    monospace: Boolean = false
) {
    val themeTokens = LocalAtonTokens.current
    val (containerColor, contentColor, dotColor) = when (tone) {
        StatusChipTone.SUCCESS -> Triple(
            themeTokens.status.successContainer,
            themeTokens.status.success,
            themeTokens.status.success
        )
        StatusChipTone.WARNING -> Triple(
            themeTokens.status.warningContainer,
            themeTokens.status.warning,
            themeTokens.status.warning
        )
        StatusChipTone.ERROR -> Triple(
            themeTokens.status.dangerContainer,
            themeTokens.status.danger,
            themeTokens.status.danger
        )
        StatusChipTone.INFO -> Triple(
            themeTokens.accent.primaryContainer,
            themeTokens.accent.primary,
            themeTokens.accent.primary
        )
        StatusChipTone.NEUTRAL -> Triple(
            themeTokens.surface.card,
            themeTokens.text.secondary,
            themeTokens.text.secondary
        )
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            } else if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = text,
                style = if (monospace) AtonMonoTypography.small.copy(fontWeight = FontWeight.Medium)
                else MaterialTheme.typography.labelSmall,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun resolveTileTintColors(tint: AtonTileTint): Pair<Color, Color> {
    val themeTokens = LocalAtonTokens.current
    return when (tint) {
        AtonTileTint.BLUE -> themeTokens.accent.primaryContainer to themeTokens.accent.primary
        AtonTileTint.CYAN -> themeTokens.status.infoContainer to themeTokens.status.info
        AtonTileTint.PURPLE -> themeTokens.status.planContainer to themeTokens.status.plan
        AtonTileTint.GREEN -> themeTokens.status.successContainer to themeTokens.status.success
        AtonTileTint.AMBER -> themeTokens.status.warningContainer to themeTokens.status.warning
        AtonTileTint.NEUTRAL -> themeTokens.surface.card to themeTokens.text.secondary
    }
}

@Composable
fun TintedIconTile(
    icon: ImageVector,
    tint: AtonTileTint = AtonTileTint.BLUE,
    modifier: Modifier = Modifier,
    size: Dp = 34.dp,
    iconSize: Dp = 18.dp,
    cornerRadius: Dp = 10.dp,
    contentDescription: String? = null
) {
    val (container, iconColor) = resolveTileTintColors(tint)
    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = container,
        modifier = modifier.size(size)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconColor,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
fun TintedIconTile(
    icon: ImageVector,
    iconTint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 34.dp,
    iconSize: Dp = 18.dp,
    cornerRadius: Dp = 10.dp,
    contentDescription: String? = null
) {
    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = iconTint.copy(alpha = 0.14f),
        modifier = modifier.size(size)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Design pack (Settings): grouped rows use a small coloured dot as the leading
 * marker instead of a big coloured tile. The dot uses the same tint mapping as
 * [TintedIconTile] so existing [AtonTileTint] call sites keep their meaning.
 */
@Composable
fun SettingsIconDot(
    tint: AtonTileTint = AtonTileTint.BLUE,
    modifier: Modifier = Modifier,
    size: Dp = 12.dp
) {
    val (_, dotColor) = resolveTileTintColors(tint)
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(dotColor)
    )
}

@Composable
fun SettingsCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    Column(modifier = modifier.fillMaxWidth()) {
        if (!title.isNullOrBlank()) {
            SectionLabel(text = title)
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = themeTokens.surface.surface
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
    iconTint: Color = LocalAtonTokens.current.accent.primary,
    tileTint: AtonTileTint? = null,
    leadingDot: Boolean = false,
    trailingText: String? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    showDivider: Boolean = true,
    testTag: String = "settings_row_${title.lowercase().replace(" ", "_")}",
    onClick: (() -> Unit)? = null
) {
    val themeTokens = LocalAtonTokens.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .then(
                    if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
                )
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                if (leadingDot) {
                    SettingsIconDot(
                        tint = tileTint ?: AtonTileTint.BLUE,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                } else if (tileTint != null) {
                    TintedIconTile(icon = icon, tint = tileTint, size = 34.dp, iconSize = 18.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                } else {
                    TintedIconTile(icon = icon, iconTint = iconTint, size = 34.dp, iconSize = 18.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = themeTokens.text.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = themeTokens.text.secondary,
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
                    color = themeTokens.text.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onClick != null && trailingContent == null) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = themeTokens.text.secondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = themeTokens.line.border.copy(alpha = 0.55f)
            )
        }
    }
}

@Composable
fun connectionStatusColor(status: ConnectionStatus): Color {
    val themeTokens = LocalAtonTokens.current
    return when (status) {
        ConnectionStatus.CONNECTED -> themeTokens.status.success
        ConnectionStatus.CONFIGURED,
        ConnectionStatus.CONNECTING -> themeTokens.accent.primary
        ConnectionStatus.RATE_LIMITED,
        ConnectionStatus.QUOTA_EXCEEDED -> themeTokens.status.warning
        ConnectionStatus.INVALID_API_KEY,
        ConnectionStatus.MODEL_UNAVAILABLE,
        ConnectionStatus.NETWORK_ERROR,
        ConnectionStatus.ENDPOINT_ERROR,
        ConnectionStatus.UNSUPPORTED_PROTOCOL,
        ConnectionStatus.ERROR -> themeTokens.status.danger
        ConnectionStatus.UNCONFIGURED -> themeTokens.text.muted
    }
}

fun connectionStatusTone(status: ConnectionStatus, isEnabled: Boolean): StatusChipTone {
    if (!isEnabled) return StatusChipTone.NEUTRAL
    return when (status) {
        ConnectionStatus.CONNECTED -> StatusChipTone.SUCCESS
        ConnectionStatus.CONFIGURED,
        ConnectionStatus.CONNECTING -> StatusChipTone.INFO
        ConnectionStatus.RATE_LIMITED,
        ConnectionStatus.QUOTA_EXCEEDED -> StatusChipTone.WARNING
        ConnectionStatus.INVALID_API_KEY,
        ConnectionStatus.MODEL_UNAVAILABLE,
        ConnectionStatus.NETWORK_ERROR,
        ConnectionStatus.ENDPOINT_ERROR,
        ConnectionStatus.UNSUPPORTED_PROTOCOL,
        ConnectionStatus.ERROR -> StatusChipTone.ERROR
        ConnectionStatus.UNCONFIGURED -> StatusChipTone.NEUTRAL
    }
}

@Composable
fun ProviderBrandBadge(
    providerId: String,
    name: String,
    isCustom: Boolean = false,
    isLocal: Boolean = false,
    isEnabled: Boolean = true,
    size: Dp = 40.dp
) {
    val themeTokens = LocalAtonTokens.current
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
            isCustom -> Triple("CU", themeTokens.accent.tertiary, Icons.Rounded.Tune)
            else -> Triple(
                name.trim().take(2).uppercase().ifEmpty { "AI" },
                themeTokens.accent.primary,
                Icons.Rounded.Memory
            )
        }
    }

    val effectiveTint = if (isEnabled) accent else themeTokens.text.muted
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = effectiveTint.copy(alpha = 0.14f),
        modifier = Modifier.size(size)
    ) {
        Box(contentAlignment = Alignment.Center) {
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
    val themeTokens = LocalAtonTokens.current
    val status = runCatching { ConnectionStatus.valueOf(provider.connectionStatus) }
        .getOrDefault(ConnectionStatus.UNCONFIGURED)
    val activeModel = provider.customModelId.ifBlank { provider.defaultModelId }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("provider_card_${provider.id}"),
        shape = RoundedCornerShape(16.dp),
        color = themeTokens.surface.surface
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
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
                            color = if (provider.isEnabled) themeTokens.text.primary else themeTokens.text.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        StatusChip(
                            text = provider.category,
                            tone = StatusChipTone.NEUTRAL
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (activeModel.isNotBlank()) activeModel else provider.baseUrl.removePrefix("https://").removePrefix("http://"),
                            style = AtonMonoTypography.small,
                            color = themeTokens.text.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Text(
                            text = "• $keyCount key${if (keyCount == 1) "" else "s"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = themeTokens.text.secondary,
                            maxLines = 1
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                StatusChip(
                    text = if (provider.isEnabled) status.label else "Disabled",
                    tone = connectionStatusTone(status, provider.isEnabled)
                )
            }
            if (onToggleEnabled != null || onRemove != null) {
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = themeTokens.line.border.copy(alpha = 0.55f)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (provider.isEnabled) "Active" else "Disabled",
                        style = MaterialTheme.typography.bodySmall,
                        color = themeTokens.text.secondary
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
                                    tint = themeTokens.status.danger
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

private fun templateBadgeMeta(templateType: String): Pair<String, AtonTileTint> {
    val norm = templateType.lowercase()
    return when {
        norm.contains("html") || norm.contains("web") || norm.contains("static") -> "HTML" to AtonTileTint.AMBER
        norm.contains("kotlin") || norm.contains("android") || norm.contains("compose") -> "KT" to AtonTileTint.PURPLE
        norm.contains("python") || norm.contains("py") -> "PY" to AtonTileTint.GREEN
        norm.contains("node") || norm.contains("js") || norm.contains("ts") || norm.contains("react") -> "JS" to AtonTileTint.CYAN
        norm.contains("rust") -> "RS" to AtonTileTint.AMBER
        norm.contains("go") -> "GO" to AtonTileTint.CYAN
        else -> "PRJ" to AtonTileTint.BLUE
    }
}

private fun formatShortProjectPath(displayPath: String): String {
    val clean = displayPath.trim()
    if (clean.isBlank()) return ""
    val prefix = "/storage/emulated/0/"
    return if (clean.startsWith(prefix)) {
        "../${clean.removePrefix(prefix)}"
    } else {
        clean
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProjectCard(
    project: ProjectEntity,
    onClick: () -> Unit,
    sessionCount: Int = 0,
    gitBranch: String? = null,
    onMoreClick: (() -> Unit)? = null,
    onStartSession: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val themeTokens = LocalAtonTokens.current
    val relativeTime = remember(project.lastOpenedAt) {
        if (project.lastOpenedAt <= 0L) "" else android.text.format.DateUtils.getRelativeTimeSpanString(
            project.lastOpenedAt,
            System.currentTimeMillis(),
            android.text.format.DateUtils.MINUTE_IN_MILLIS
        ).toString()
    }
    val (badgeLabel, badgeTint) = remember(project.templateType) { templateBadgeMeta(project.templateType) }
    val (badgeContainer, badgeTextColor) = resolveTileTintColors(badgeTint)
    val shortPath = remember(project.displayPath) { formatShortProjectPath(project.displayPath) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("project_card_${project.id}"),
        shape = RoundedCornerShape(16.dp),
        color = themeTokens.surface.surface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = badgeContainer,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = badgeTextColor
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = themeTokens.text.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (onMoreClick != null) {
                        IconButton(
                            onClick = onMoreClick,
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("project_more_${project.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "More actions for ${project.name}",
                                tint = themeTokens.text.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                if (shortPath.isNotBlank()) {
                    Text(
                        text = shortPath,
                        style = AtonMonoTypography.small,
                        color = themeTokens.text.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (project.templateType.isNotBlank() || !gitBranch.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (project.templateType.isNotBlank()) {
                            StatusChip(
                                text = project.templateType.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
                                tone = StatusChipTone.NEUTRAL
                            )
                        }
                        if (!gitBranch.isNullOrBlank()) {
                            StatusChip(
                                text = gitBranch,
                                tone = StatusChipTone.NEUTRAL,
                                monospace = true
                            )
                        }
                    }
                }
                val metaText = buildString {
                    append("${project.fileCount} ${if (project.fileCount == 1) "file" else "files"}")
                    append(" • ")
                    append(if (sessionCount == 1) "1 session" else "$sessionCount sessions")
                    if (relativeTime.isNotBlank()) {
                        append(" • ")
                        append(relativeTime)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = metaText,
                        style = MaterialTheme.typography.bodySmall,
                        color = themeTokens.text.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (onStartSession != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = themeTokens.accent.primaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onStartSession)
                                .testTag("project_start_session_${project.id}")
                        ) {
                            Text(
                                text = "Code",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = themeTokens.accent.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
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
    val themeTokens = LocalAtonTokens.current
    Surface(
        modifier = modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(8.dp),
        color = themeTokens.surface.card
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = themeTokens.accent.primary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (modelId.isNotBlank()) "$providerName · $modelId" else "$providerName · Select model",
                style = AtonMonoTypography.medium,
                color = themeTokens.text.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "Select model",
                tint = themeTokens.text.secondary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
