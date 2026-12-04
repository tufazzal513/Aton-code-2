package com.atoncode.app.feature.projects

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.ui.components.FileTypeIcon
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.IdeColors
import com.atoncode.app.core.ui.theme.IdeTypography
import com.atoncode.app.domain.model.FileNode

@Composable
fun IdeStartPage(
    project: ProjectEntity?,
    gitBranch: String?,
    recentFiles: List<FileNode>,
    onSearchEverywhere: () -> Unit,
    onGoToFile: () -> Unit,
    onOpenRecentFiles: () -> Unit,
    onNewFile: () -> Unit,
    onOpenProjectTree: () -> Unit,
    onAskAton: () -> Unit,
    onOpenRecentFile: (FileNode) -> Unit,
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    val projectName = project?.name ?: "Project"
    val badgeLetter = projectName.trim().firstOrNull()?.uppercase() ?: "P"
    val pathText = project?.displayPath?.ifBlank { "Workspace" } ?: "Workspace"
    val metaSubtitle = remember(pathText, gitBranch) {
        buildString {
            append(pathText)
            if (!gitBranch.isNullOrBlank()) {
                append(" · ")
                append(gitBranch)
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ide.editorBg)
            .testTag("ide_start_page"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Project Header Card
        item {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .padding(bottom = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ide.accent)
                ) {
                    Text(
                        text = badgeLetter,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = projectName,
                    style = IdeTypography.toolbarTitle.copy(fontSize = 18.sp),
                    color = ide.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = metaSubtitle,
                    style = AtonMonoTypography.small.copy(fontSize = 11.sp),
                    color = ide.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // IDE Shortcut Rows
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ide.panelBg.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, ide.border),
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
            ) {
                Column {
                    StartShortcutRow(
                        icon = Icons.Rounded.Search,
                        label = "Search everywhere",
                        shortcut = "⇧⇧",
                        onClick = onSearchEverywhere,
                        testTag = "start_shortcut_search_everywhere"
                    )
                    HorizontalDivider(color = ide.border.copy(alpha = 0.6f))
                    StartShortcutRow(
                        icon = Icons.Rounded.Description,
                        label = "Go to file",
                        shortcut = "Ctrl+Shift+N",
                        onClick = onGoToFile,
                        testTag = "start_shortcut_go_to_file"
                    )
                    HorizontalDivider(color = ide.border.copy(alpha = 0.6f))
                    StartShortcutRow(
                        icon = Icons.Rounded.History,
                        label = "Recent files",
                        shortcut = "Ctrl+E",
                        onClick = onOpenRecentFiles,
                        testTag = "start_shortcut_recent_files"
                    )
                    HorizontalDivider(color = ide.border.copy(alpha = 0.6f))
                    StartShortcutRow(
                        icon = Icons.Rounded.NoteAdd,
                        label = "New file",
                        shortcut = "Alt+Ins",
                        onClick = onNewFile,
                        testTag = "start_shortcut_new_file"
                    )
                    HorizontalDivider(color = ide.border.copy(alpha = 0.6f))
                    StartShortcutRow(
                        icon = Icons.Rounded.AccountTree,
                        label = "Project tree",
                        shortcut = "Alt+1",
                        onClick = onOpenProjectTree,
                        testTag = "start_shortcut_project_tree"
                    )
                    HorizontalDivider(color = ide.border.copy(alpha = 0.6f))
                    StartShortcutRow(
                        icon = Icons.Rounded.AutoAwesome,
                        label = "Ask ATON about this project",
                        shortcut = "✦",
                        accentTint = ide.accentTextLight,
                        onClick = onAskAton,
                        testTag = "start_shortcut_ask_aton"
                    )
                }
            }
        }

        // Recent Files Section
        item {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .padding(top = 24.dp, bottom = 8.dp)
            ) {
                Text(
                    text = "Recent files",
                    style = IdeTypography.tabs.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = ide.muted
                )
            }
        }

        if (recentFiles.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ide.panelBg.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, ide.border),
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = ide.folderIcon,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "No recent files yet. Open Project tree or tap New file to begin.",
                            style = IdeTypography.tabs.copy(fontSize = 12.sp),
                            color = ide.muted
                        )
                    }
                }
            }
        } else {
            items(recentFiles.take(8), key = { it.relativePath }) { node ->
                val relativeTime = remember(node.lastModified) {
                    if (node.lastModified <= 0L) "" else {
                        DateUtils.getRelativeTimeSpanString(
                            node.lastModified,
                            System.currentTimeMillis(),
                            DateUtils.MINUTE_IN_MILLIS,
                            DateUtils.FORMAT_ABBREV_RELATIVE
                        ).toString()
                    }
                }
                Row(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenRecentFile(node) }
                        .padding(horizontal = 8.dp, vertical = 9.dp)
                        .testTag("start_recent_file_${node.relativePath}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FileTypeIcon(fileNode = node, size = 16.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = node.name,
                            style = IdeTypography.tree,
                            color = ide.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val parentDir = node.relativePath.substringBeforeLast('/', "")
                        if (parentDir.isNotEmpty()) {
                            Text(
                                text = parentDir,
                                style = AtonMonoTypography.small.copy(fontSize = 10.sp),
                                color = ide.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (relativeTime.isNotBlank()) {
                        Text(
                            text = relativeTime,
                            style = IdeTypography.statusBar,
                            color = ide.muted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StartShortcutRow(
    icon: ImageVector,
    label: String,
    shortcut: String,
    accentTint: Color? = null,
    onClick: () -> Unit,
    testTag: String
) {
    val ide = IdeColors.current()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentTint ?: ide.muted,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = label,
                style = IdeTypography.tree,
                color = ide.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(5.dp),
            color = ide.keycapBg
        ) {
            Text(
                text = shortcut,
                style = IdeTypography.statusBar.copy(fontSize = 10.5.sp),
                color = ide.muted,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
            )
        }
    }
}
