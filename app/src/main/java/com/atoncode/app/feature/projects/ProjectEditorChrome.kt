package com.atoncode.app.feature.projects

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.ui.components.FileTypeIcon
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.IdeColors
import com.atoncode.app.core.ui.theme.IdeDimensions
import com.atoncode.app.core.ui.theme.IdeTypography
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileSizeMode
import com.atoncode.app.feature.chat.MarkdownRenderer
import com.atoncode.app.feature.editor.EditorTabState

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EditorTabRow(
    tabs: List<EditorTabState>,
    activePath: String?,
    onSelectTab: (String) -> Unit,
    onPinTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onCloseOtherTabs: (String) -> Unit,
    onCloseAllTabs: () -> Unit,
    onCopyTabPath: (String) -> Unit,
    onRevealTabInTree: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (tabs.isEmpty()) return
    val ide = IdeColors.current()
    val scrollState = rememberScrollState()

    Surface(
        color = ide.panelBg,
        modifier = modifier
            .fillMaxWidth()
            .testTag("editor_tab_row")
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IdeDimensions.EditorTabRowHeight)
                    .horizontalScroll(scrollState),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { tab ->
                    val isActive = tab.relativePath == activePath
                    var menuOpen by remember(tab.relativePath) { mutableStateOf(false) }

                    Box {
                        Column(
                            modifier = Modifier
                                .width(IntrinsicSize.Max)
                                .height(IdeDimensions.EditorTabRowHeight)
                                .background(if (isActive) ide.editorBg else ide.panelBg)
                                .combinedClickable(
                                    onClick = { onSelectTab(tab.relativePath) },
                                    onDoubleClick = { onPinTab(tab.relativePath) },
                                    onLongClick = { menuOpen = true }
                                )
                                .testTag("editor_tab_${tab.relativePath}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 10.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FileTypeIcon(
                                    fileNode = tab.fileNode,
                                    size = 16.dp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tab.fileNode.name,
                                    style = IdeTypography.tabs.copy(
                                        fontStyle = if (tab.isPreview) FontStyle.Italic else FontStyle.Normal,
                                        fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal
                                    ),
                                    color = if (isActive) ide.text else ide.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                if (tab.isModified) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .clickable { onCloseTab(tab.relativePath) }
                                            .testTag("editor_tab_close_${tab.relativePath}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(ide.accent)
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { onCloseTab(tab.relativePath) }
                                            .testTag("editor_tab_close_${tab.relativePath}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Close ${tab.fileNode.name}",
                                            modifier = Modifier.size(13.dp),
                                            tint = ide.muted
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .background(if (isActive) ide.accent else Color.Transparent)
                            )
                        }

                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
                            containerColor = ide.popupBg
                        ) {
                            if (tab.isPreview) {
                                DropdownMenuItem(
                                    text = { Text("Keep tab open", color = ide.text) },
                                    leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null, tint = ide.muted) },
                                    onClick = {
                                        menuOpen = false
                                        onPinTab(tab.relativePath)
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Close", color = ide.text) },
                                onClick = {
                                    menuOpen = false
                                    onCloseTab(tab.relativePath)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Close others", color = ide.text) },
                                enabled = tabs.size > 1,
                                onClick = {
                                    menuOpen = false
                                    onCloseOtherTabs(tab.relativePath)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Close all", color = ide.text) },
                                onClick = {
                                    menuOpen = false
                                    onCloseAllTabs()
                                }
                            )
                            HorizontalDivider(color = ide.border)
                            DropdownMenuItem(
                                text = { Text("Copy path", color = ide.text) },
                                onClick = {
                                    menuOpen = false
                                    onCopyTabPath(tab.relativePath)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Reveal in tree", color = ide.text) },
                                leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = ide.muted) },
                                onClick = {
                                    menuOpen = false
                                    onRevealTabInTree(tab.relativePath)
                                }
                            )
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = ide.border)
        }
    }
}

@Composable
fun ExternalChangeBanner(
    tab: EditorTabState,
    onReloadFromDisk: () -> Unit,
    onKeepMine: () -> Unit,
    onShowDiff: () -> Unit,
    onDismissAtonBanner: () -> Unit
) {
    when {
        tab.hasExternalConflict -> {
            val ide = IdeColors.current()
            Surface(
                color = ide.error.copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = ide.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "File modified on disk while you have unsaved edits.",
                                style = MaterialTheme.typography.labelSmall,
                                color = ide.text
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(onClick = onShowDiff) {
                                Text("Diff", color = ide.accentTextLight)
                            }
                            TextButton(onClick = onReloadFromDisk) {
                                Text("Reload", color = ide.error)
                            }
                            TextButton(onClick = onKeepMine) {
                                Text("Keep mine", color = ide.text)
                            }
                        }
                    }
                    HorizontalDivider(color = ide.border)
                }
            }
        }
        tab.updatedByAtonToolName != null -> {
            val ide = IdeColors.current()
            val bannerBg = ide.atonBannerBg
            val bannerFg = ide.atonBannerFg
            val accentColor = ide.warning
            Surface(
                color = bannerBg,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_aton_updated_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Updated by ATON (${tab.updatedByAtonToolName})",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = bannerFg
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onShowDiff) {
                            Icon(
                                Icons.Rounded.Difference,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Show diff", color = bannerFg)
                        }
                        IconButton(
                            onClick = onDismissAtonBanner,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Dismiss",
                                tint = bannerFg,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LargeFileChunkBanner(
    tab: EditorTabState,
    onLoadChunkStartLine: (Int) -> Unit
) {
    val rr = tab.readResult
    if (!rr.isChunked && tab.fileSizeMode != FileSizeMode.READ_ONLY_CHUNKED) return
    val start = rr.chunkStartLine.coerceAtLeast(1)
    val end = rr.chunkEndLine.coerceAtLeast(start)
    val totalLabel = if (rr.totalLineCount > 0) "of ${rr.totalLineCount}" else "(streaming)"
    val canPrev = start > 1
    val canNext = if (rr.totalLineCount > 0) end < rr.totalLineCount else (end - start + 1) >= 500

    val ide = IdeColors.current()
    Surface(
        color = ide.panelBg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Read-only (${ProjectFileManager.formatFileSize(tab.fileNode.sizeBytes)}) · Lines $start–$end $totalLabel",
                    style = IdeTypography.tabs.copy(fontSize = androidx.compose.ui.unit.TextUnit.Unspecified).let {
                        MaterialTheme.typography.labelSmall
                    },
                    color = ide.text,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onLoadChunkStartLine((start - 500).coerceAtLeast(1)) },
                        enabled = canPrev,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            Icons.Rounded.ChevronLeft,
                            contentDescription = "Previous 500 lines",
                            tint = if (canPrev) ide.text else ide.muted.copy(alpha = 0.45f)
                        )
                    }
                    IconButton(
                        onClick = { onLoadChunkStartLine(end + 1) },
                        enabled = canNext,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = "Next 500 lines",
                            tint = if (canNext) ide.text else ide.muted.copy(alpha = 0.45f)
                        )
                    }
                }
            }
            HorizontalDivider(color = ide.border)
        }
    }
}

@Composable
fun LargeFileDecisionCard(
    node: FileNode,
    mode: FileSizeMode,
    onLoadFirst500Lines: () -> Unit,
    onOpenWithOtherApp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ide.editorBg)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(IdeDimensions.SheetCorner),
            color = ide.panelBg,
            border = BorderStroke(1.dp, ide.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = ide.warning,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = if (mode == FileSizeMode.TOO_LARGE_READ_ONLY) {
                        "File exceeds 10 MB"
                    } else {
                        "Large file (${ProjectFileManager.formatFileSize(node.sizeBytes)})"
                    },
                    style = IdeTypography.toolbarTitle,
                    color = ide.text
                )
                Text(
                    text = if (mode == FileSizeMode.TOO_LARGE_READ_ONLY) {
                        "${node.name} is ${ProjectFileManager.formatFileSize(node.sizeBytes)}. Open the first 500 lines in read-only mode to inspect it safely."
                    } else {
                        "${node.name} is over 1 MB and opens in chunked read-only mode (500 lines per page)."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = ide.muted
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onLoadFirst500Lines,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ide.accent,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (mode == FileSizeMode.TOO_LARGE_READ_ONLY) "Open first 500 lines (read-only)"
                            else "Load 500-line chunk"
                        )
                    }
                    TextButton(onClick = onOpenWithOtherApp) {
                        Text("Open external", color = ide.accentTextLight)
                    }
                }
            }
        }
    }
}

@Composable
fun MarkdownPreviewPane(
    markdown: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        MarkdownRenderer(markdown = markdown)
        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
fun EditorStatusBar(
    lineNumber: Int,
    columnNumber: Int,
    selectionLength: Int,
    encodingLabel: String,
    lineEndingLabel: String,
    indentLabel: String,
    languageLabel: String,
    isReadOnly: Boolean,
    isModified: Boolean = false,
    onLineColumnClick: () -> Unit,
    onEncodingClick: () -> Unit,
    onLineEndingClick: () -> Unit,
    onIndentClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .testTag("editor_status_bar")
    ) {
        Column {
            HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.7f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onLineColumnClick)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                        .testTag("status_bar_ln_col"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = buildString {
                            append("Ln $lineNumber, Col $columnNumber")
                            if (selectionLength > 0) append(" ($selectionLength sel)")
                        },
                        style = AtonMonoTypography.small,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = !isReadOnly, onClick = onEncodingClick)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = encodingLabel,
                        style = AtonMonoTypography.small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = !isReadOnly, onClick = onLineEndingClick)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = lineEndingLabel,
                        style = AtonMonoTypography.small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onIndentClick)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = indentLabel,
                        style = AtonMonoTypography.small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = languageLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (!isReadOnly) {
                    val statusTint = if (isModified) {
                        if (atonColors.isDark) androidx.compose.ui.graphics.Color(0xFFFBBF24) else androidx.compose.ui.graphics.Color(0xFFD97706)
                    } else {
                        if (atonColors.isDark) androidx.compose.ui.graphics.Color(0xFF4ADE80) else androidx.compose.ui.graphics.Color(0xFF16A34A)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.testTag("status_bar_modified_state")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(statusTint)
                        )
                        Text(
                            text = if (isModified) "Modified" else "Saved",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = statusTint
                        )
                    }
                }
                if (isReadOnly) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = "RO",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }
        }
    }
}

