package com.atoncode.app.feature.projects

import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Terminal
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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atoncode.app.core.files.GitFileStatus
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.files.ProjectTreeEngine
import com.atoncode.app.core.files.TreeFileCategory
import com.atoncode.app.core.files.TreeNodeRow
import com.atoncode.app.core.ui.components.AtonTileTint
import com.atoncode.app.core.ui.components.EmptyState
import com.atoncode.app.core.ui.components.FileTypeIcon
import com.atoncode.app.core.ui.components.LoadingIndicator
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.IdeColors
import com.atoncode.app.core.ui.theme.IdeDimensions
import com.atoncode.app.core.ui.theme.IdeTypography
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

@Composable
fun treeIconColorForNode(node: FileNode, isIgnored: Boolean): Color {
    val isDark = LocalAtonColors.current.isDark || isSystemInDarkTheme()
    if (node.isDirectory) {
        return if (isIgnored) {
            if (isDark) Color(0xFF64748B) else Color(0xFF94A3B8)
        } else {
            if (isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
        }
    }
    if (isIgnored) {
        return if (isDark) Color(0xFF64748B) else Color(0xFF94A3B8)
    }
    return when (node.extension.lowercase()) {
        "html", "htm" -> if (isDark) Color(0xFFF59E0B) else Color(0xFFD97706)
        "css", "scss", "sass", "less" -> if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
        "js", "mjs", "cjs", "jsx", "ts", "tsx" -> if (isDark) Color(0xFFFACC15) else Color(0xFFCA8A04)
        "md", "markdown", "mdx" -> if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
        "json" -> if (isDark) Color(0xFF4ADE80) else Color(0xFF16A34A)
        "svg" -> if (isDark) Color(0xFFC084FC) else Color(0xFF9333EA)
        "kt", "kts", "java" -> if (isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED)
        "py", "pyw" -> if (isDark) Color(0xFF34D399) else Color(0xFF059669)
        "xml", "yaml", "yml", "toml", "properties", "gradle" -> if (isDark) Color(0xFF22D3EE) else Color(0xFF0891B2)
        "png", "jpg", "jpeg", "webp", "gif", "ico" -> if (isDark) Color(0xFFF472B6) else Color(0xFFDB2777)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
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
    gitBranch: String? = null,
    gitStatuses: Map<String, GitFileStatus> = emptyMap(),
    totalFileCount: Int = 0,
    totalSizeBytes: Long = 0L,
    isRootExpanded: Boolean = true,
    onToggleRootExpanded: () -> Unit = {},
    onNewFile: (() -> Unit)? = null,
    onNewFolder: (() -> Unit)? = null,
    onExportZip: (() -> Unit)? = null,
    onOpenProjectInfo: (() -> Unit)? = null,
    onOpenProjectSessions: (() -> Unit)? = null,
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
    val ide = IdeColors.current()
    var showViewMenu by remember { mutableStateOf(false) }
    var showCreateMenu by remember { mutableStateOf(false) }
    var showOptionsMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ide.panelBg)
    ) {
        // Android Studio-style Project Tool Window Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 2.dp, top = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(modifier = Modifier.weight(1f, fill = false)) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showViewMenu = true }
                        .minimumInteractiveComponentSize()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("project_tree_view_mode_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = viewMode.label,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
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
                if (onNewFile != null || onNewFolder != null) {
                    Box {
                        IconButton(
                            onClick = { showCreateMenu = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("tree_new_entry_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "New file or folder",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showCreateMenu,
                            onDismissRequest = { showCreateMenu = false }
                        ) {
                            onNewFile?.let { createFile ->
                                DropdownMenuItem(
                                    text = { Text("New file") },
                                    leadingIcon = { Icon(Icons.Rounded.NoteAdd, contentDescription = null) },
                                    onClick = {
                                        showCreateMenu = false
                                        createFile()
                                    }
                                )
                            }
                            onNewFolder?.let { createFolder ->
                                DropdownMenuItem(
                                    text = { Text("New folder") },
                                    leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                                    onClick = {
                                        showCreateMenu = false
                                        createFolder()
                                    }
                                )
                            }
                        }
                    }
                }
                IconButton(
                    onClick = onLocateOpenedFile,
                    enabled = activeFilePath != null && viewMode == ProjectTreeViewMode.PROJECT,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("tree_locate_opened_file")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = "Locate current file",
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (viewMode == ProjectTreeViewMode.PROJECT) {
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
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Project tool window menu",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showOptionsMenu,
                        onDismissRequest = { showOptionsMenu = false }
                    ) {
                        onNewFile?.let { createFile ->
                            DropdownMenuItem(
                                text = { Text("New file") },
                                leadingIcon = { Icon(Icons.Rounded.NoteAdd, contentDescription = null) },
                                onClick = {
                                    showOptionsMenu = false
                                    createFile()
                                }
                            )
                        }
                        onNewFolder?.let { createFolder ->
                            DropdownMenuItem(
                                text = { Text("New folder") },
                                leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                                onClick = {
                                    showOptionsMenu = false
                                    createFolder()
                                }
                            )
                        }
                        if (onNewFile != null || onNewFolder != null) {
                            HorizontalDivider()
                        }
                        DropdownMenuItem(
                            text = { Text(if (showHidden) "Hide ignored files" else "Show ignored files") },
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
                        if (viewMode == ProjectTreeViewMode.PROJECT) {
                            DropdownMenuItem(
                                text = { Text("Expand all") },
                                leadingIcon = { Icon(Icons.Rounded.UnfoldMore, contentDescription = null) },
                                onClick = {
                                    showOptionsMenu = false
                                    onExpandAll()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Sort (${sortOrder.label})") },
                            leadingIcon = { Icon(Icons.Rounded.Sort, contentDescription = null) },
                            onClick = {
                                showOptionsMenu = false
                                showSortMenu = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (showDetails) "Compact rows (34dp)" else "Show size & time") },
                            onClick = {
                                showOptionsMenu = false
                                onToggleShowDetails()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Reload from disk") },
                            leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                            onClick = {
                                showOptionsMenu = false
                                onRefresh()
                            }
                        )
                        if (onExportZip != null || onOpenProjectInfo != null || onOpenProjectSessions != null) {
                            HorizontalDivider()
                        }
                        onExportZip?.let { exportZip ->
                            DropdownMenuItem(
                                text = { Text("Export ZIP") },
                                leadingIcon = { Icon(Icons.Rounded.Archive, contentDescription = null) },
                                onClick = {
                                    showOptionsMenu = false
                                    exportZip()
                                }
                            )
                        }
                        onOpenProjectInfo?.let { openInfo ->
                            DropdownMenuItem(
                                text = { Text("Project info") },
                                leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                                onClick = {
                                    showOptionsMenu = false
                                    openInfo()
                                }
                            )
                        }
                        onOpenProjectSessions?.let { openSessions ->
                            DropdownMenuItem(
                                text = { Text("Project sessions") },
                                leadingIcon = { Icon(Icons.Rounded.Forum, contentDescription = null) },
                                onClick = {
                                    showOptionsMenu = false
                                    openSessions()
                                }
                            )
                        }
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

        // Segmented Project / Recent mode strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ProjectTreeViewMode.entries.forEach { mode ->
                val selected = mode == viewMode
                val label = if (mode == ProjectTreeViewMode.RECENT_FILES) "Recent" else mode.label
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.surface else Color.Transparent
                        )
                        .clickable { onChangeViewMode(mode) }
                        .testTag("tree_segment_${mode.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }

        HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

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
                            contentPadding = PaddingValues(vertical = 4.dp)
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
                                    gitStatus = gitStatuses[node.relativePath],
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
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("project_tree_list"),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        item(key = "__project_root__") {
                            ProjectRootTreeRow(
                                projectName = projectName,
                                gitBranch = gitBranch,
                                isExpanded = isRootExpanded,
                                onClick = onToggleRootExpanded
                            )
                        }
                        if (isRootExpanded) {
                            if (treeRows.isEmpty()) {
                                item(key = "__empty_tree__") {
                                    Text(
                                        text = "Empty folder — tap + to create a file",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = atonColors.mutedText,
                                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp)
                                    )
                                }
                            } else {
                                items(treeRows, key = { it.key }) { row ->
                                    if (row.isMorePlaceholder) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = (14 + (row.depth + 1) * 14).dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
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
                                            depth = row.depth + 1,
                                            isExpanded = row.isExpanded,
                                            isLoadingChildren = row.isLoadingChildren,
                                            isActive = isActive,
                                            isSelected = isSelected,
                                            isMultiSelectMode = isMultiSelectMode,
                                            showDetails = showDetails,
                                            gitStatus = if (node.isDirectory) null else gitStatuses[node.relativePath],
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

        // Footer bar: file count, total size, Show ignored switch
        HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (totalFileCount > 0 || totalSizeBytes > 0L) {
                    "$totalFileCount files · ${ProjectFileManager.formatFileSize(totalSizeBytes)}"
                } else {
                    "${treeRows.count { it.node?.isDirectory == false }} items"
                },
                style = MaterialTheme.typography.labelSmall,
                color = atonColors.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onToggleShowHidden)
                    .minimumInteractiveComponentSize()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Show ignored",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Switch(
                    checked = showHidden,
                    onCheckedChange = { onToggleShowHidden() },
                    modifier = Modifier
                        .scale(0.72f)
                        .testTag("tree_show_ignored_switch")
                )
            }
        }
    }
}

@Composable
private fun ProjectRootTreeRow(
    projectName: String,
    gitBranch: String?,
    isExpanded: Boolean,
    onClick: () -> Unit
) {
    val isDark = LocalAtonColors.current.isDark || isSystemInDarkTheme()
    val folderTint = if (isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .heightIn(min = 34.dp)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag("tree_project_root_row"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = if (isExpanded) "Collapse project" else "Expand project",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Icon(
            imageVector = if (isExpanded) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
            contentDescription = null,
            tint = folderTint,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = projectName,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.5.sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!gitBranch.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest
            ) {
                Text(
                    text = gitBranch,
                    style = AtonMonoTypography.small.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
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
    gitStatus: GitFileStatus?,
    subtitleOverride: String?,
    guideColor: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenuClick: () -> Unit
) {
    val ide = IdeColors.current()
    val indentWidthDp = 14.dp
    val startPadDp = 8.dp
    val isIgnored = remember(node.name, node.isDirectory, node.relativePath) {
        ProjectTreeEngine.isHiddenOrIgnored(node) || ProjectTreeEngine.isHiddenOrIgnoredPath(node.relativePath)
    }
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
        isSelected -> ide.selection
        isActive -> ide.selection.copy(alpha = 0.7f)
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(rowBackground)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .heightIn(min = IdeDimensions.TreeRowHeight)
            .drawBehind {
                if (depth > 0) {
                    val baseOffsetPx = startPadDp.toPx()
                    val stepPx = indentWidthDp.toPx()
                    val strokeColor = ide.border.copy(alpha = 0.7f)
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
                top = if (showDetails) 3.dp else 1.dp,
                bottom = if (showDetails) 3.dp else 1.dp
            )
            .testTag("tree_entry_${node.relativePath}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isMultiSelectMode) {
            Icon(
                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = if (isSelected) "Selected" else "Not selected",
                tint = if (isSelected) ide.accent else ide.muted,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(16.dp)
            )
        } else if (node.isDirectory) {
            Box(
                modifier = Modifier.size(18.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isLoadingChildren) {
                    CircularProgressIndicator(
                        strokeWidth = 1.5.dp,
                        modifier = Modifier.size(11.dp)
                    )
                } else {
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = if (isExpanded) "Collapse folder" else "Expand folder",
                        tint = ide.muted,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.width(18.dp))
        }

        FileTypeIcon(
            fileNode = node,
            isExpanded = isExpanded,
            isIgnored = isIgnored,
            size = 16.dp
        )

        Spacer(modifier = Modifier.width(7.dp))

        val nameColor = when {
            !node.canRead -> ide.error
            isIgnored -> ide.ignored
            gitStatus == GitFileStatus.MODIFIED -> ide.gitModified
            gitStatus == GitFileStatus.NEW -> ide.gitAdded
            isActive -> ide.text
            else -> ide.text
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = node.name,
                style = IdeTypography.tree.copy(
                    fontWeight = if (isActive || node.isDirectory) FontWeight.Medium else FontWeight.Normal
                ),
                color = nameColor,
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
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (node.canRead) ide.muted else ide.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (gitStatus != null) {
            val statusLetter = when (gitStatus) {
                GitFileStatus.MODIFIED -> "M"
                GitFileStatus.NEW -> "A"
            }
            val dotColor = when (gitStatus) {
                GitFileStatus.MODIFIED -> ide.gitModified
                GitFileStatus.NEW -> ide.gitAdded
            }
            Text(
                text = statusLetter,
                style = AtonMonoTypography.small.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = dotColor,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .testTag("tree_git_status_${node.relativePath}")
            )
        }

        if (!isMultiSelectMode) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onMenuClick)
                    .size(width = 28.dp, height = 28.dp)
                    .testTag("tree_entry_more_${node.relativePath}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "More actions for ${node.name}",
                    tint = ide.muted.copy(alpha = 0.75f),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
fun EditorBreadcrumbBar(
    projectName: String,
    relativePath: String,
    currentSymbolName: String? = null,
    onRevealFolderInTree: (folderPath: String) -> Unit,
    onLocateCurrentFile: (() -> Unit)? = null,
    onSymbolClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    val segments = remember(relativePath) {
        relativePath.trim('/').split('/').filter { it.isNotEmpty() }
    }

    Surface(
        color = ide.editorBg,
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IdeDimensions.BreadcrumbHeight)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { onRevealFolderInTree("") }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = projectName.ifBlank { "project" },
                        style = IdeTypography.breadcrumb,
                        color = ide.muted
                    )
                }
                segments.forEachIndexed { index, segment ->
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = ide.muted,
                        modifier = Modifier.size(12.dp)
                    )
                    val targetPath = segments.take(index + 1).joinToString("/")
                    val isFileSegment = index == segments.lastIndex
                    val highlightSegment = isFileSegment && currentSymbolName.isNullOrBlank()
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable {
                                if (isFileSegment && onLocateCurrentFile != null) {
                                    onLocateCurrentFile()
                                } else {
                                    onRevealFolderInTree(targetPath)
                                }
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = segment,
                            style = IdeTypography.breadcrumb.copy(
                                fontWeight = if (highlightSegment) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (highlightSegment) ide.text else ide.muted
                        )
                    }
                }
                if (!currentSymbolName.isNullOrBlank()) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = ide.muted,
                        modifier = Modifier.size(12.dp)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(enabled = onSymbolClick != null) { onSymbolClick?.invoke() }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                            .testTag("editor_breadcrumb_symbol"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = currentSymbolName,
                            style = IdeTypography.breadcrumb.copy(fontWeight = FontWeight.Medium),
                            color = ide.accentTextLight,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = ide.border)
        }
    }
}
