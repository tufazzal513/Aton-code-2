package com.atoncode.app.feature.projects

import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.files.ProjectTreeEngine
import com.atoncode.app.core.files.TreeFileCategory
import com.atoncode.app.core.files.TreeNodeRow
import com.atoncode.app.core.ui.components.AtonTileTint
import com.atoncode.app.core.ui.components.EmptyState
import com.atoncode.app.core.ui.components.LoadingIndicator
import com.atoncode.app.core.ui.components.TintedIconTile
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileSortOrder
import com.atoncode.app.domain.model.ProjectTreeViewMode

fun iconForFileNode(node: FileNode, isExpanded: Boolean = false): ImageVector {
    if (node.isDirectory) {
        return if (isExpanded) Icons.Rounded.FolderOpen else Icons.Rounded.Folder
    }
    return iconForExtension(node.extension)
}

fun iconForExtension(extension: String): ImageVector {
    return when (ProjectTreeEngine.classifyExtension(extension)) {
        TreeFileCategory.FOLDER -> Icons.Rounded.Folder
        TreeFileCategory.KOTLIN_JAVA, TreeFileCategory.PYTHON -> Icons.Rounded.Code
        TreeFileCategory.WEB -> Icons.Rounded.Language
        TreeFileCategory.SCRIPT -> Icons.Rounded.Terminal
        TreeFileCategory.CONFIG -> Icons.Rounded.DataObject
        TreeFileCategory.MARKDOWN, TreeFileCategory.TEXT -> Icons.Rounded.Description
        TreeFileCategory.IMAGE -> Icons.Rounded.Image
        TreeFileCategory.ARCHIVE -> Icons.Rounded.Archive
    }
}

fun tileTintForFileNode(node: FileNode): AtonTileTint {
    if (node.isDirectory) return AtonTileTint.AMBER
    return tileTintForExtension(node.extension)
}

fun tileTintForExtension(extension: String): AtonTileTint {
    return when (ProjectTreeEngine.classifyExtension(extension)) {
        TreeFileCategory.FOLDER -> AtonTileTint.AMBER
        TreeFileCategory.KOTLIN_JAVA -> AtonTileTint.PURPLE
        TreeFileCategory.PYTHON -> AtonTileTint.GREEN
        TreeFileCategory.WEB -> AtonTileTint.BLUE
        TreeFileCategory.SCRIPT -> AtonTileTint.GREEN
        TreeFileCategory.CONFIG -> AtonTileTint.CYAN
        TreeFileCategory.MARKDOWN -> AtonTileTint.BLUE
        TreeFileCategory.IMAGE -> AtonTileTint.GREEN
        TreeFileCategory.ARCHIVE -> AtonTileTint.AMBER
        TreeFileCategory.TEXT -> AtonTileTint.NEUTRAL
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectToolWindowPanel(
    projectName: String,
    treeRows: List<TreeNodeRow>,
    recentFiles: List<FileNode>,
    viewMode: ProjectTreeViewMode,
    sortOrder: FileSortOrder,
    showHidden: Boolean,
    showDetails: Boolean,
    isLoading: Boolean,
    isRefreshing: Boolean,
    isPermissionRevoked: Boolean,
    errorMessage: String?,
    activeFilePath: String?,
    selectedPaths: Set<String>,
    isMultiSelectMode: Boolean,
    listState: LazyListState = rememberLazyListState(),
    onChangeViewMode: (ProjectTreeViewMode) -> Unit,
    onChangeSortOrder: (FileSortOrder) -> Unit,
    onToggleShowHidden: () -> Unit,
    onToggleShowDetails: () -> Unit,
    onLocateOpenedFile: () -> Unit,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
    onRefresh: () -> Unit,
    onRegrantPermission: () -> Unit,
    onToggleFolder: (FileNode) -> Unit,
    onOpenFile: (FileNode) -> Unit,
    onNodeLongPress: (FileNode) -> Unit,
    onNodeMenuClick: (FileNode) -> Unit,
    onToggleSelectNode: (FileNode) -> Unit,
    onShowMoreInFolder: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    var showViewMenu by remember { mutableStateOf(false) }
    var showOptionsMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        // Android Studio-style Project Tool Window Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(modifier = Modifier.weight(1f, fill = false)) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showViewMenu = true }
                        .minimumInteractiveComponentSize()
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("project_tree_view_mode_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = viewMode.label,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Switch view mode",
                        modifier = Modifier.size(16.dp)
                    )
                }
                DropdownMenu(
                    expanded = showViewMenu,
                    onDismissRequest = { showViewMenu = false }
                ) {
                    ProjectTreeViewMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = {
                                Text(if (mode == viewMode) "✓ ${mode.label}" else mode.label)
                            },
                            onClick = {
                                showViewMenu = false
                                onChangeViewMode(mode)
                            }
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                IconButton(
                    onClick = onLocateOpenedFile,
                    enabled = activeFilePath != null && viewMode == ProjectTreeViewMode.PROJECT,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("tree_locate_opened_file")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = "Select opened file",
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (viewMode == ProjectTreeViewMode.PROJECT) {
                    IconButton(
                        onClick = onExpandAll,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("tree_expand_all")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.UnfoldMore,
                            contentDescription = "Expand all folders",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onCollapseAll,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("tree_collapse_all")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.UnfoldLess,
                            contentDescription = "Collapse all folders",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Box {
                    IconButton(
                        onClick = { showOptionsMenu = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("tree_options_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Tree view options",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showOptionsMenu,
                        onDismissRequest = { showOptionsMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Sort (${sortOrder.label})") },
                            onClick = {
                                showOptionsMenu = false
                                showSortMenu = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (showHidden) "Hide dotfiles & ignored" else "Show hidden/ignored files") },
                            leadingIcon = {
                                Icon(
                                    if (showHidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showOptionsMenu = false
                                onToggleShowHidden()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (showDetails) "Hide size & modified time" else "Show size & modified time") },
                            onClick = {
                                showOptionsMenu = false
                                onToggleShowDetails()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Refresh tree") },
                            leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                            onClick = {
                                showOptionsMenu = false
                                onRefresh()
                            }
                        )
                    }
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false }
                    ) {
                        FileSortOrder.entries.forEach { order ->
                            DropdownMenuItem(
                                text = {
                                    Text(if (order == sortOrder) "✓ ${order.label}" else order.label)
                                },
                                onClick = {
                                    showSortMenu = false
                                    onChangeSortOrder(order)
                                }
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.7f))

        // Tree body
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.weight(1f)
        ) {
            when {
                isLoading && treeRows.isEmpty() -> {
                    LoadingIndicator("Loading project tree…")
                }
                isPermissionRevoked -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(
                            icon = Icons.Rounded.LockReset,
                            title = "Folder Access Revoked",
                            subtitle = errorMessage ?: "Re-grant folder access via Android's folder picker.",
                            actionLabel = "Re-grant Access",
                            onAction = onRegrantPermission,
                            testTag = "permission_revoked_state"
                        )
                    }
                }
                errorMessage != null && treeRows.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(
                            icon = Icons.Rounded.Folder,
                            title = "Unable to read project",
                            subtitle = errorMessage,
                            actionLabel = "Retry",
                            onAction = onRefresh
                        )
                    }
                }
                viewMode == ProjectTreeViewMode.RECENT_FILES -> {
                    if (recentFiles.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            EmptyState(
                                icon = Icons.Rounded.Description,
                                title = "No recent files",
                                subtitle = "Files you open or modify in this project appear here."
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            items(recentFiles, key = { "recent:${it.relativePath}" }) { node ->
                                val isActive = node.relativePath == activeFilePath
                                val isSelected = node.relativePath in selectedPaths
                                TreeFileRowItem(
                                    node = node,
                                    depth = 0,
                                    isExpanded = false,
                                    isLoadingChildren = false,
                                    isActive = isActive,
                                    isSelected = isSelected,
                                    isMultiSelectMode = isMultiSelectMode,
                                    showDetails = showDetails,
                                    subtitleOverride = node.relativePath.substringBeforeLast('/', "").ifBlank { projectName },
                                    guideColor = atonColors.subtleBorder,
                                    onClick = {
                                        if (isMultiSelectMode) onToggleSelectNode(node)
                                        else onOpenFile(node)
                                    },
                                    onLongClick = { onNodeLongPress(node) },
                                    onMenuClick = { onNodeMenuClick(node) }
                                )
                            }
                        }
                    }
                }
                treeRows.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(
                            icon = Icons.Rounded.Folder,
                            title = "Project folder is empty",
                            subtitle = "Create a new file or folder from the toolbar menu."
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("project_tree_list"),
                        contentPadding = PaddingValues(vertical = 6.dp)
                    ) {
                        items(treeRows, key = { it.key }) { row ->
                            if (row.isMorePlaceholder) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = (12 + row.depth * 14).dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = { onShowMoreInFolder(row.parentPath) },
                                        modifier = Modifier.testTag("tree_show_more_${row.parentPath}")
                                    ) {
                                        Text(
                                            text = "Show more (${row.remainingCount} hidden)",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                }
                            } else {
                                val node = row.node ?: return@items
                                val isActive = !node.isDirectory && node.relativePath == activeFilePath
                                val isSelected = node.relativePath in selectedPaths
                                TreeFileRowItem(
                                    node = node,
                                    depth = row.depth,
                                    isExpanded = row.isExpanded,
                                    isLoadingChildren = row.isLoadingChildren,
                                    isActive = isActive,
                                    isSelected = isSelected,
                                    isMultiSelectMode = isMultiSelectMode,
                                    showDetails = showDetails,
                                    subtitleOverride = null,
                                    guideColor = atonColors.subtleBorder,
                                    onClick = {
                                        if (isMultiSelectMode) {
                                            onToggleSelectNode(node)
                                        } else if (node.isDirectory) {
                                            onToggleFolder(node)
                                        } else {
                                            onOpenFile(node)
                                        }
                                    },
                                    onLongClick = { onNodeLongPress(node) },
                                    onMenuClick = { onNodeMenuClick(node) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TreeFileRowItem(
    node: FileNode,
    depth: Int,
    isExpanded: Boolean,
    isLoadingChildren: Boolean,
    isActive: Boolean,
    isSelected: Boolean,
    isMultiSelectMode: Boolean,
    showDetails: Boolean,
    subtitleOverride: String?,
    guideColor: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenuClick: () -> Unit
) {
    val atonColors = LocalAtonColors.current
    val indentWidthDp = 14.dp
    val startPadDp = 8.dp
    val isIgnored = remember(node.name, node.isDirectory) { ProjectTreeEngine.isHiddenOrIgnored(node) }
    val modifiedText = remember(node.lastModified, showDetails) {
        if (!showDetails || node.lastModified <= 0L) "" else {
            DateUtils.getRelativeTimeSpanString(
                node.lastModified,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE
            ).toString()
        }
    }

    val rowBackground = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        isActive -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBackground)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .drawBehind {
                if (depth > 0) {
                    val baseOffsetPx = startPadDp.toPx()
                    val stepPx = indentWidthDp.toPx()
                    val strokeColor = guideColor.copy(alpha = 0.45f)
                    for (level in 0 until depth) {
                        val x = baseOffsetPx + level * stepPx + stepPx * 0.5f
                        drawLine(
                            color = strokeColor,
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                }
            }
            .padding(
                start = startPadDp + (indentWidthDp * depth),
                end = 2.dp,
                top = if (showDetails) 5.dp else 4.dp,
                bottom = if (showDetails) 5.dp else 4.dp
            )
            .testTag("tree_entry_${node.relativePath}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isMultiSelectMode) {
            Icon(
                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = if (isSelected) "Selected" else "Not selected",
                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(18.dp)
            )
        } else if (node.isDirectory) {
            Box(
                modifier = Modifier.size(20.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isLoadingChildren) {
                    CircularProgressIndicator(
                        strokeWidth = 1.5.dp,
                        modifier = Modifier.size(12.dp)
                    )
                } else {
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = if (isExpanded) "Collapse folder" else "Expand folder",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.width(20.dp))
        }

        TintedIconTile(
            icon = iconForFileNode(node, isExpanded = isExpanded),
            tint = tileTintForFileNode(node),
            size = 26.dp,
            iconSize = 15.dp,
            cornerRadius = 7.dp
        )

        Spacer(modifier = Modifier.width(8.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = node.name,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (isActive || node.isDirectory) FontWeight.Medium else FontWeight.Normal
                ),
                color = when {
                    !node.canRead -> MaterialTheme.colorScheme.error
                    isIgnored -> atonColors.mutedText
                    isActive -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (showDetails || subtitleOverride != null || !node.canRead) {
                val subtitle = buildString {
                    if (!subtitleOverride.isNullOrBlank()) {
                        append(subtitleOverride)
                    }
                    if (showDetails && !node.isDirectory) {
                        if (isNotEmpty()) append(" · ")
                        append(ProjectFileManager.formatFileSize(node.sizeBytes))
                    }
                    if (modifiedText.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(modifiedText)
                    }
                    if (!node.canRead) {
                        if (isNotEmpty()) append(" · ")
                        append("Inaccessible")
                    }
                }
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (node.canRead) atonColors.mutedText else MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (!isMultiSelectMode) {
            IconButton(
                onClick = onMenuClick,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("tree_entry_more_${node.relativePath}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "More actions for ${node.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun EditorBreadcrumbBar(
    projectName: String,
    relativePath: String,
    onRevealFolderInTree: (folderPath: String) -> Unit,
    onLocateCurrentFile: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    val segments = remember(relativePath) {
        relativePath.trim('/').split('/').filter { it.isNotEmpty() }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onRevealFolderInTree("") }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = projectName.ifBlank { "project" },
                    style = AtonMonoTypography.small,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            segments.forEachIndexed { index, segment ->
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = atonColors.mutedText,
                    modifier = Modifier.size(14.dp)
                )
                val targetPath = segments.take(index + 1).joinToString("/")
                val isLast = index == segments.lastIndex
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            if (isLast && onLocateCurrentFile != null) {
                                onLocateCurrentFile()
                            } else {
                                onRevealFolderInTree(targetPath)
                            }
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = segment,
                        style = AtonMonoTypography.small.copy(
                            fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = if (isLast) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
