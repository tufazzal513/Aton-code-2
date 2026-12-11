package com.atoncode.app.feature.projects

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atoncode.app.core.files.GitFileStatus
import com.atoncode.app.core.files.NewFileTemplate
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.files.ProjectTreeEngine
import com.atoncode.app.core.files.TreeFileCategory
import com.atoncode.app.core.files.TreeNodeRow
import com.atoncode.app.core.ui.components.AtonTileTint
import com.atoncode.app.core.ui.components.FileTypeIcon
import com.atoncode.app.core.ui.components.LoadingIndicator
import com.atoncode.app.core.ui.theme.IdeColors
import com.atoncode.app.core.ui.theme.IdeDimensions
import com.atoncode.app.core.ui.theme.IdeTypography
import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileSortOrder
import com.atoncode.app.domain.model.ProjectTreeViewMode

data class TreeNodeMenuActions(
    val hasClipboard: Boolean = false,
    val clipboardIsCut: Boolean = false,
    val clipboardCount: Int = 0,
    val onPrepareMenuForNode: (FileNode) -> Unit = {},
    val onOpenFile: (FileNode) -> Unit,
    val onNewFile: (FileNode) -> Unit,
    val onNewFolder: (FileNode) -> Unit,
    val onNewFromTemplate: (FileNode, NewFileTemplate) -> Unit,
    val onCut: (FileNode) -> Unit,
    val onCopy: (FileNode) -> Unit,
    val onPasteHere: (FileNode) -> Unit,
    val onDuplicate: (FileNode) -> Unit,
    val onRename: (FileNode) -> Unit,
    val onMoveTo: (FileNode) -> Unit,
    val onAskAton: (FileNode) -> Unit,
    val onViewGitDiff: (FileNode) -> Unit,
    val onOpenLocalHistory: (FileNode) -> Unit,
    val onShare: (FileNode) -> Unit,
    val onExportZip: (FileNode) -> Unit,
    val onOpenInTerminal: (FileNode) -> Unit,
    val onRevealInFilesApp: (FileNode) -> Unit,
    val onCopyAbsolutePath: (FileNode) -> Unit,
    val onCopyRelativePath: (FileNode) -> Unit,
    val onShowProperties: (FileNode) -> Unit,
    val onStartMultiSelect: (FileNode) -> Unit,
    val onDelete: (FileNode) -> Unit
)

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
    val ide = IdeColors.current()
    val isDark = ide.isDark || isSystemInDarkTheme()
    if (node.isDirectory) {
        // Directory/ignored chrome follows the active theme.
        return if (isIgnored) ide.ignored else ide.folderIcon
    }
    if (isIgnored) {
        return ide.ignored
    }
    // Per-language tints below are brand colours (HTML is orange, Kotlin purple,
    // …) and intentionally do NOT follow the theme — same allow-list as
    // `FileTypeIcon`. They only pick a dark/light variant.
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
    changedFiles: List<FileNode> = emptyList(),
    allFiles: List<FileNode> = emptyList(),
    folderChildCounts: Map<String, Int> = emptyMap(),
    projectDisplayPath: String? = null,
    totalFileCount: Int = 0,
    totalSizeBytes: Long = 0L,
    isRootExpanded: Boolean = true,
    onToggleRootExpanded: () -> Unit = {},
    onNewFile: (() -> Unit)? = null,
    onNewFolder: (() -> Unit)? = null,
    onExportZip: (() -> Unit)? = null,
    onOpenProjectInfo: (() -> Unit)? = null,
    onOpenProjectSessions: (() -> Unit)? = null,
    onHideClick: (() -> Unit)? = null,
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
    nodeMenuActions: TreeNodeMenuActions? = null,
    onToggleSelectNode: (FileNode) -> Unit,
    onShowMoreInFolder: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    var showViewMenu by remember { mutableStateOf(false) }
    var showCreateMenu by remember { mutableStateOf(false) }
    var showOptionsMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

    val folderGitStatuses = remember(gitStatuses) {
        if (gitStatuses.isEmpty()) emptyMap()
        else buildMap {
            gitStatuses.forEach { (filePath, status) ->
                ProjectTreeEngine.ancestorPaths(filePath).forEach { folder ->
                    val existing = this[folder]
                    if (existing == null || (existing == GitFileStatus.NEW && status == GitFileStatus.MODIFIED)) {
                        this[folder] = status
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ide.panelBg)
    ) {
        // Android Studio-style Project Tool Window Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 42.dp)
                .padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(modifier = Modifier.weight(1f, fill = false)) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { showViewMenu = true }
                        .minimumInteractiveComponentSize()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("project_tree_view_mode_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = viewMode.label,
                        style = IdeTypography.toolbarTitle.copy(fontSize = 13.sp),
                        color = ide.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Switch view mode",
                        tint = ide.muted,
                        modifier = Modifier.size(16.dp)
                    )
                }
                DropdownMenu(
                    expanded = showViewMenu,
                    onDismissRequest = { showViewMenu = false },
                    shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
                    containerColor = ide.popupBg
                ) {
                    ProjectTreeViewMode.entries.forEach { mode ->
                        val selected = mode == viewMode
                        val label = if (mode == ProjectTreeViewMode.CHANGES && gitStatuses.isNotEmpty()) {
                            "${mode.label} (${gitStatuses.size})"
                        } else {
                            mode.label
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = label,
                                    color = if (selected) ide.accentTextLight else ide.text,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            trailingIcon = if (selected) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, tint = ide.accent, modifier = Modifier.size(16.dp)) }
                            } else null,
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
                                tint = ide.text,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showCreateMenu,
                            onDismissRequest = { showCreateMenu = false },
                            shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
                            containerColor = ide.popupBg
                        ) {
                            onNewFile?.let { createFile ->
                                DropdownMenuItem(
                                    text = { Text("New file", color = ide.text) },
                                    leadingIcon = { Icon(Icons.Rounded.NoteAdd, contentDescription = null, tint = ide.muted) },
                                    onClick = {
                                        showCreateMenu = false
                                        createFile()
                                    }
                                )
                            }
                            onNewFolder?.let { createFolder ->
                                DropdownMenuItem(
                                    text = { Text("New folder", color = ide.text) },
                                    leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, tint = ide.muted) },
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
                    enabled = activeFilePath != null,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("tree_locate_opened_file")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = "Locate current file",
                        tint = if (activeFilePath != null) ide.text else ide.muted.copy(alpha = 0.4f),
                        modifier = Modifier.size(17.dp)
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
                            tint = ide.text,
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
                            tint = ide.text,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showOptionsMenu,
                        onDismissRequest = { showOptionsMenu = false },
                        shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
                        containerColor = ide.popupBg
                    ) {
                        onNewFile?.let { createFile ->
                            DropdownMenuItem(
                                text = { Text("New file", color = ide.text) },
                                leadingIcon = { Icon(Icons.Rounded.NoteAdd, contentDescription = null, tint = ide.muted) },
                                onClick = {
                                    showOptionsMenu = false
                                    createFile()
                                }
                            )
                        }
                        onNewFolder?.let { createFolder ->
                            DropdownMenuItem(
                                text = { Text("New folder", color = ide.text) },
                                leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, tint = ide.muted) },
                                onClick = {
                                    showOptionsMenu = false
                                    createFolder()
                                }
                            )
                        }
                        if (onNewFile != null || onNewFolder != null) {
                            HorizontalDivider(color = ide.border)
                        }
                        DropdownMenuItem(
                            text = { Text(if (showHidden) "Hide ignored files" else "Show ignored files", color = ide.text) },
                            leadingIcon = {
                                Icon(
                                    if (showHidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = null,
                                    tint = ide.muted
                                )
                            },
                            trailingIcon = if (showHidden) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, tint = ide.accent, modifier = Modifier.size(16.dp)) }
                            } else null,
                            onClick = {
                                showOptionsMenu = false
                                onToggleShowHidden()
                            }
                        )
                        if (viewMode == ProjectTreeViewMode.PROJECT) {
                            DropdownMenuItem(
                                text = { Text("Expand all", color = ide.text) },
                                leadingIcon = { Icon(Icons.Rounded.UnfoldMore, contentDescription = null, tint = ide.muted) },
                                onClick = {
                                    showOptionsMenu = false
                                    onExpandAll()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Sort (${sortOrder.label})", color = ide.text) },
                            leadingIcon = { Icon(Icons.Rounded.Sort, contentDescription = null, tint = ide.muted) },
                            onClick = {
                                showOptionsMenu = false
                                showSortMenu = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (showDetails) "Compact rows (30dp)" else "Show size & time", color = ide.text) },
                            trailingIcon = if (showDetails) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, tint = ide.accent, modifier = Modifier.size(16.dp)) }
                            } else null,
                            onClick = {
                                showOptionsMenu = false
                                onToggleShowDetails()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Reload from disk", color = ide.text) },
                            leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null, tint = ide.muted) },
                            onClick = {
                                showOptionsMenu = false
                                onRefresh()
                            }
                        )
                        if (onExportZip != null || onOpenProjectInfo != null || onOpenProjectSessions != null) {
                            HorizontalDivider(color = ide.border)
                        }
                        onExportZip?.let { exportZip ->
                            DropdownMenuItem(
                                text = { Text("Export ZIP", color = ide.text) },
                                leadingIcon = { Icon(Icons.Rounded.Archive, contentDescription = null, tint = ide.muted) },
                                onClick = {
                                    showOptionsMenu = false
                                    exportZip()
                                }
                            )
                        }
                        onOpenProjectInfo?.let { openInfo ->
                            DropdownMenuItem(
                                text = { Text("Project info", color = ide.text) },
                                leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null, tint = ide.muted) },
                                onClick = {
                                    showOptionsMenu = false
                                    openInfo()
                                }
                            )
                        }
                        onOpenProjectSessions?.let { openSessions ->
                            DropdownMenuItem(
                                text = { Text("Project sessions", color = ide.text) },
                                leadingIcon = { Icon(Icons.Rounded.Forum, contentDescription = null, tint = ide.muted) },
                                onClick = {
                                    showOptionsMenu = false
                                    openSessions()
                                }
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false },
                        shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
                        containerColor = ide.popupBg
                    ) {
                        FileSortOrder.entries.forEach { order ->
                            val selected = order == sortOrder
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = order.label,
                                        color = if (selected) ide.accentTextLight else ide.text,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                },
                                trailingIcon = if (selected) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, tint = ide.accent, modifier = Modifier.size(16.dp)) }
                                } else null,
                                onClick = {
                                    showSortMenu = false
                                    onChangeSortOrder(order)
                                }
                            )
                        }
                    }
                }
                if (onHideClick != null) {
                    IconButton(
                        onClick = onHideClick,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("tree_hide_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Hide Project panel",
                            tint = ide.muted,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }

        // Segmented Project / Files / Recent / Changes mode strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(ide.editorBg)
                .border(1.dp, ide.border, RoundedCornerShape(8.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            ProjectTreeViewMode.entries.forEach { mode ->
                val selected = mode == viewMode
                val label = when (mode) {
                    ProjectTreeViewMode.PROJECT -> "Project"
                    ProjectTreeViewMode.FILES -> "Files"
                    ProjectTreeViewMode.RECENT_FILES -> "Recent"
                    ProjectTreeViewMode.CHANGES -> if (gitStatuses.isNotEmpty()) "Changes (${gitStatuses.size})" else "Changes"
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) ide.selection else Color.Transparent)
                        .then(
                            if (selected) Modifier.border(1.dp, ide.accent.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                            else Modifier
                        )
                        .clickable { onChangeViewMode(mode) }
                        .testTag("tree_segment_${mode.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = IdeTypography.tabs.copy(
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) ide.text else ide.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }

        HorizontalDivider(color = ide.border)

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
                    IdeTreeEmptyState(
                        icon = Icons.Rounded.LockReset,
                        title = "Folder Access Revoked",
                        subtitle = errorMessage ?: "Re-grant folder access via Android's folder picker.",
                        actionLabel = "Re-grant Access",
                        onAction = onRegrantPermission,
                        testTag = "permission_revoked_state"
                    )
                }
                errorMessage != null && treeRows.isEmpty() -> {
                    IdeTreeEmptyState(
                        icon = Icons.Rounded.Folder,
                        title = "Unable to read project",
                        subtitle = errorMessage,
                        actionLabel = "Retry",
                        onAction = onRefresh
                    )
                }
                viewMode == ProjectTreeViewMode.FILES -> {
                    val flatFiles = remember(allFiles, treeRows, showHidden, sortOrder) {
                        if (allFiles.isNotEmpty()) allFiles
                        else {
                            val fromTree = treeRows.mapNotNull { it.node }.filter { !it.isDirectory }
                            com.atoncode.app.core.files.ProjectStorageOperations.sortNodes(fromTree, sortOrder)
                        }
                    }
                    if (flatFiles.isEmpty()) {
                        IdeTreeEmptyState(
                            icon = Icons.Rounded.Description,
                            title = "No project files",
                            subtitle = "Files inside this workspace appear here."
                        )
                    } else {
                        val filesListState = rememberLazyListState()
                        LazyColumn(
                            state = filesListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .drawVerticalScrollbar(filesListState, ide.muted.copy(alpha = 0.45f))
                                .testTag("project_files_list"),
                            contentPadding = PaddingValues(vertical = 4.dp)
                        ) {
                            items(flatFiles, key = { "file:${it.relativePath}" }) { node ->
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
                                    folderGitStatus = null,
                                    childCount = null,
                                    subtitleOverride = node.relativePath.substringBeforeLast('/', "").ifBlank { projectName },
                                    onClick = {
                                        if (isMultiSelectMode) onToggleSelectNode(node)
                                        else onOpenFile(node)
                                    },
                                    onLongClick = { onNodeLongPress(node) },
                                    onMenuClick = { onNodeMenuClick(node) },
                                    nodeMenuActions = nodeMenuActions
                                )
                            }
                        }
                    }
                }
                viewMode == ProjectTreeViewMode.RECENT_FILES -> {
                    if (recentFiles.isEmpty()) {
                        IdeTreeEmptyState(
                            icon = Icons.Rounded.Description,
                            title = "No recent files",
                            subtitle = "Files you open or modify in this project appear here."
                        )
                    } else {
                        val recentListState = rememberLazyListState()
                        LazyColumn(
                            state = recentListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .drawVerticalScrollbar(recentListState, ide.muted.copy(alpha = 0.45f)),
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
                                    folderGitStatus = null,
                                    childCount = null,
                                    subtitleOverride = node.relativePath.substringBeforeLast('/', "").ifBlank { projectName },
                                    onClick = {
                                        if (isMultiSelectMode) onToggleSelectNode(node)
                                        else onOpenFile(node)
                                    },
                                    onLongClick = { onNodeLongPress(node) },
                                    onMenuClick = { onNodeMenuClick(node) },
                                    nodeMenuActions = nodeMenuActions
                                )
                            }
                        }
                    }
                }
                viewMode == ProjectTreeViewMode.CHANGES -> {
                    val effectiveChanged = remember(changedFiles, gitStatuses, treeRows, recentFiles) {
                        if (changedFiles.isNotEmpty()) changedFiles
                        else if (gitStatuses.isEmpty()) emptyList()
                        else {
                            val byPath = LinkedHashMap<String, FileNode>()
                            treeRows.mapNotNull { it.node }.forEach { if (!it.isDirectory) byPath[it.relativePath] = it }
                            recentFiles.forEach { byPath.putIfAbsent(it.relativePath, it) }
                            gitStatuses.keys.sortedBy { it.lowercase() }.map { rel ->
                                byPath[rel] ?: FileNode(
                                    name = rel.substringAfterLast('/'),
                                    relativePath = rel,
                                    uriString = "",
                                    isDirectory = false,
                                    sizeBytes = 0L,
                                    extension = rel.substringAfterLast('.', ""),
                                    lastModified = 0L
                                )
                            }
                        }
                    }
                    if (effectiveChanged.isEmpty()) {
                        IdeTreeEmptyState(
                            icon = Icons.Rounded.AccountTree,
                            title = "No local changes",
                            subtitle = "Modified and untracked files in this Git repository appear here."
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("project_changes_list"),
                            contentPadding = PaddingValues(vertical = 4.dp)
                        ) {
                            items(effectiveChanged, key = { "change:${it.relativePath}" }) { node ->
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
                                    folderGitStatus = null,
                                    subtitleOverride = node.relativePath.substringBeforeLast('/', "").ifBlank { projectName },
                                    onClick = {
                                        if (isMultiSelectMode) onToggleSelectNode(node)
                                        else onOpenFile(node)
                                    },
                                    onLongClick = { onNodeLongPress(node) },
                                    onMenuClick = { onNodeMenuClick(node) },
                                    nodeMenuActions = nodeMenuActions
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
                                .drawVerticalScrollbar(listState, ide.muted.copy(alpha = 0.45f))
                                .testTag("project_tree_list"),
                            contentPadding = PaddingValues(vertical = 4.dp)
                        ) {
                            item(key = "__project_root__") {
                                ProjectRootTreeRow(
                                    projectName = projectName,
                                    projectDisplayPath = projectDisplayPath,
                                    gitBranch = gitBranch,
                                    hasGitChanges = gitStatuses.isNotEmpty(),
                                    isExpanded = isRootExpanded,
                                    onClick = onToggleRootExpanded
                                )
                            }
                            if (isRootExpanded) {
                                if (treeRows.isEmpty()) {
                                    item(key = "__empty_tree__") {
                                        Text(
                                            text = "Empty folder — tap + to create a file",
                                            style = IdeTypography.tabs.copy(fontSize = 12.sp),
                                            color = ide.muted,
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
                                                        style = IdeTypography.tabs.copy(fontSize = 12.sp),
                                                        color = ide.accentTextLight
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
                                                folderGitStatus = if (node.isDirectory) folderGitStatuses[node.relativePath] else null,
                                                childCount = if (node.isDirectory && !row.isExpanded) folderChildCounts[node.relativePath] else null,
                                                subtitleOverride = null,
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
                                                onMenuClick = { onNodeMenuClick(node) },
                                                nodeMenuActions = nodeMenuActions
                                            )
                                        }
                                    }
                                }
                            }
                        }
                }
            }
        }

        // Footer bar: file count, total size, Show ignored toggle
        HorizontalDivider(color = ide.border)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp)
                .background(ide.panelBg)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (totalFileCount > 0 || totalSizeBytes > 0L) {
                    "$totalFileCount files · ${ProjectFileManager.formatFileSize(totalSizeBytes)}"
                } else {
                    "${treeRows.count { it.node?.isDirectory == false }} items"
                },
                style = IdeTypography.statusBar.copy(fontSize = 10.5.sp),
                color = ide.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onToggleShowHidden)
                    .minimumInteractiveComponentSize()
                    .testTag("tree_show_ignored_switch"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (showHidden) ide.selection else ide.editorBg)
                        .border(
                            1.dp,
                            if (showHidden) ide.accent.copy(alpha = 0.7f) else ide.border,
                            RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        contentDescription = if (showHidden) "Hide ignored files" else "Show ignored files",
                        tint = if (showHidden) ide.accentTextLight else ide.muted,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (showHidden) "Ignored: On" else "Ignored",
                        style = IdeTypography.statusBar.copy(
                            fontSize = 10.sp,
                            fontWeight = if (showHidden) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (showHidden) ide.text else ide.muted,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun IdeTreeEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    testTag: String? = null
) {
    val ide = IdeColors.current()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
            .let { base -> if (testTag != null) base.testTag(testTag) else base },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.widthIn(max = 240.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ide.editorBg)
                    .border(1.dp, ide.border, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = ide.muted,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = title,
                style = IdeTypography.toolbarTitle.copy(fontSize = 13.sp),
                color = ide.text,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                style = IdeTypography.tabs.copy(fontSize = 11.5.sp),
                color = ide.muted,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ide.accent,
                        contentColor = Color.White
                    )
                ) {
                    Text(actionLabel, style = IdeTypography.tabs.copy(fontWeight = FontWeight.SemiBold))
                }
            }
        }
    }
}

@Composable
private fun ProjectRootTreeRow(
    projectName: String,
    projectDisplayPath: String? = null,
    gitBranch: String?,
    hasGitChanges: Boolean = false,
    isExpanded: Boolean,
    onClick: () -> Unit
) {
    val ide = IdeColors.current()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .heightIn(min = 34.dp)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag("tree_project_root_row"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = if (isExpanded) "Collapse project" else "Expand project",
            tint = ide.muted,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Icon(
            imageVector = if (isExpanded) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
            contentDescription = null,
            tint = ide.folderIcon,
            modifier = Modifier.size(17.dp)
        )
        Spacer(modifier = Modifier.width(7.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = projectName,
                style = IdeTypography.tree.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                ),
                color = if (hasGitChanges) ide.gitModified else ide.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val shortPath = projectDisplayPath?.trim()?.takeIf { it.isNotBlank() }
                ?.let { p -> if (p.length > 26) "…/${p.takeLast(24)}" else p }
            if (shortPath != null) {
                Text(
                    text = shortPath,
                    style = IdeTypography.statusBar.copy(fontSize = 9.5.sp),
                    color = ide.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!gitBranch.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = ide.keycapBg,
                border = BorderStroke(1.dp, ide.border)
            ) {
                Text(
                    text = gitBranch,
                    style = IdeTypography.statusBar.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = ide.accentTextLight,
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
    folderGitStatus: GitFileStatus?,
    childCount: Int? = null,
    subtitleOverride: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenuClick: () -> Unit,
    nodeMenuActions: TreeNodeMenuActions? = null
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
                        color = ide.accent,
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

        val effectiveGitStatus = gitStatus ?: folderGitStatus
        val nameColor = when {
            !node.canRead -> ide.error
            isIgnored -> ide.ignored
            effectiveGitStatus == GitFileStatus.MODIFIED -> ide.gitModified
            effectiveGitStatus == GitFileStatus.NEW -> ide.gitAdded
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
                    if (showDetails && !node.isDirectory && node.sizeBytes > 0L) {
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
                        style = IdeTypography.statusBar.copy(fontSize = 10.sp),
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
                style = IdeTypography.statusBar.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = dotColor,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .testTag("tree_git_status_${node.relativePath}")
            )
        } else if (folderGitStatus != null && !isIgnored) {
            val dotColor = if (folderGitStatus == GitFileStatus.MODIFIED) ide.gitModified else ide.gitAdded
            Box(
                modifier = Modifier
                    .padding(horizontal = 5.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
                    .testTag("tree_folder_git_dot_${node.relativePath}")
            )
        }

        if (node.isDirectory && !isExpanded && childCount != null) {
            Text(
                text = childCount.toString(),
                style = IdeTypography.statusBar.copy(fontSize = 10.sp),
                color = ide.muted.copy(alpha = 0.78f),
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .testTag("tree_folder_count_${node.relativePath}")
            )
        }

        if (!isMultiSelectMode) {
            var menuExpanded by remember(node.relativePath) { mutableStateOf(false) }
            var newSubmenuExpanded by remember(node.relativePath) { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        if (nodeMenuActions != null) {
                            nodeMenuActions.onPrepareMenuForNode(node)
                            menuExpanded = true
                        } else {
                            onMenuClick()
                        }
                    }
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
                if (nodeMenuActions != null) {
                    TreeNodeAnchoredContextMenu(
                        node = node,
                        gitStatus = gitStatus,
                        expanded = menuExpanded,
                        newSubmenuExpanded = newSubmenuExpanded,
                        actions = nodeMenuActions,
                        onOpenNewSubmenu = { newSubmenuExpanded = true },
                        onDismissNewSubmenu = { newSubmenuExpanded = false },
                        onDismiss = {
                            menuExpanded = false
                            newSubmenuExpanded = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TreeNodeAnchoredContextMenu(
    node: FileNode,
    gitStatus: GitFileStatus?,
    expanded: Boolean,
    newSubmenuExpanded: Boolean,
    actions: TreeNodeMenuActions,
    onOpenNewSubmenu: () -> Unit,
    onDismissNewSubmenu: () -> Unit,
    onDismiss: () -> Unit
) {
    val ide = IdeColors.current()
    val popupShape = RoundedCornerShape(IdeDimensions.PopupMenuCorner)
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = popupShape,
        containerColor = ide.popupBg
    ) {
        if (!node.isDirectory) {
            DropdownMenuItem(
                text = { Text("Open", style = IdeTypography.tabs, color = ide.text) },
                leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null, tint = ide.accentTextLight, modifier = Modifier.size(16.dp)) },
                onClick = {
                    onDismiss()
                    actions.onOpenFile(node)
                }
            )
        }
        DropdownMenuItem(
            text = { Text("New", style = IdeTypography.tabs, color = ide.text) },
            leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp)) },
            trailingIcon = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp)) },
            onClick = {
                onOpenNewSubmenu()
            }
        )
        HorizontalDivider(color = ide.border)
        DropdownMenuItem(
            text = { Text("Cut", style = IdeTypography.tabs, color = ide.text) },
            leadingIcon = { Icon(Icons.Rounded.ContentCut, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp)) },
            onClick = { onDismiss(); actions.onCut(node) }
        )
        DropdownMenuItem(
            text = { Text("Copy", style = IdeTypography.tabs, color = ide.text) },
            leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp)) },
            onClick = { onDismiss(); actions.onCopy(node) }
        )
        if (actions.hasClipboard) {
            DropdownMenuItem(
                text = {
                    Text(
                        if (actions.clipboardIsCut) "Move ${actions.clipboardCount} item(s) here"
                        else "Paste ${actions.clipboardCount} item(s) here",
                        style = IdeTypography.tabs,
                        color = ide.accentTextLight
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.ContentPaste, contentDescription = null, tint = ide.accentTextLight, modifier = Modifier.size(16.dp)) },
                onClick = { onDismiss(); actions.onPasteHere(node) }
            )
        }
        DropdownMenuItem(
            text = { Text("Duplicate", style = IdeTypography.tabs, color = ide.text) },
            leadingIcon = { Icon(Icons.Rounded.FileCopy, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp)) },
            onClick = { onDismiss(); actions.onDuplicate(node) }
        )
        DropdownMenuItem(
            text = { Text("Rename", style = IdeTypography.tabs, color = ide.text) },
            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp)) },
            onClick = { onDismiss(); actions.onRename(node) }
        )
        DropdownMenuItem(
            text = { Text("Move to…", style = IdeTypography.tabs, color = ide.text) },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp)) },
            onClick = { onDismiss(); actions.onMoveTo(node) }
        )
        HorizontalDivider(color = ide.border)
        if (gitStatus != null) {
            DropdownMenuItem(
                text = { Text("Git ▸ Diff", style = IdeTypography.tabs, color = ide.gitModified) },
                leadingIcon = { Icon(Icons.Rounded.Difference, contentDescription = null, tint = ide.gitModified, modifier = Modifier.size(16.dp)) },
                onClick = { onDismiss(); actions.onViewGitDiff(node) }
            )
        }
        if (!node.isDirectory) {
            DropdownMenuItem(
                text = { Text("Local History", style = IdeTypography.tabs, color = ide.text) },
                leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp)) },
                onClick = { onDismiss(); actions.onOpenLocalHistory(node) }
            )
        }
        DropdownMenuItem(
            text = { Text("Ask ATON about this", style = IdeTypography.tabs, color = ide.accentTextLight) },
            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = ide.accentTextLight, modifier = Modifier.size(16.dp)) },
            onClick = { onDismiss(); actions.onAskAton(node) }
        )
        DropdownMenuItem(
            text = { Text("Select multiple…", style = IdeTypography.tabs, color = ide.text) },
            leadingIcon = { Icon(Icons.Rounded.CheckBox, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp)) },
            onClick = { onDismiss(); actions.onStartMultiSelect(node) }
        )
        HorizontalDivider(color = ide.border)
        DropdownMenuItem(
            text = { Text(if (node.isDirectory) "Share folder as ZIP" else "Share", style = IdeTypography.tabs, color = ide.text) },
            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp)) },
            onClick = { onDismiss(); actions.onShare(node) }
        )
        if (node.isDirectory) {
            DropdownMenuItem(
                text = { Text("Export ZIP", style = IdeTypography.tabs, color = ide.text) },
                leadingIcon = { Icon(Icons.Rounded.Archive, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp)) },
                onClick = { onDismiss(); actions.onExportZip(node) }
            )
        }
        DropdownMenuItem(
            text = { Text("Open in Terminal", style = IdeTypography.tabs, color = ide.text) },
            leadingIcon = { Icon(Icons.Rounded.Terminal, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp)) },
            onClick = { onDismiss(); actions.onOpenInTerminal(node) }
        )
        DropdownMenuItem(
            text = { Text("Reveal in Files", style = IdeTypography.tabs, color = ide.text) },
            leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp)) },
            onClick = { onDismiss(); actions.onRevealInFilesApp(node) }
        )
        DropdownMenuItem(
            text = { Text("Copy path (relative)", style = IdeTypography.tabs, color = ide.text) },
            leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp)) },
            onClick = { onDismiss(); actions.onCopyRelativePath(node) }
        )
        DropdownMenuItem(
            text = { Text("Copy path (absolute)", style = IdeTypography.tabs, color = ide.text) },
            leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp)) },
            onClick = { onDismiss(); actions.onCopyAbsolutePath(node) }
        )
        DropdownMenuItem(
            text = { Text("Properties", style = IdeTypography.tabs, color = ide.text) },
            leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp)) },
            onClick = { onDismiss(); actions.onShowProperties(node) }
        )
        HorizontalDivider(color = ide.border)
        DropdownMenuItem(
            text = { Text("Delete", style = IdeTypography.tabs, color = ide.error) },
            leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = ide.error, modifier = Modifier.size(16.dp)) },
            onClick = { onDismiss(); actions.onDelete(node) }
        )
    }

    // Nested "New >" submenu anchored alongside the row
    DropdownMenu(
        expanded = newSubmenuExpanded,
        onDismissRequest = onDismissNewSubmenu,
        shape = popupShape,
        containerColor = ide.popupBg
    ) {
        DropdownMenuItem(
            text = { Text("New file", style = IdeTypography.tabs, color = ide.text) },
            leadingIcon = { Icon(Icons.Rounded.NoteAdd, contentDescription = null, tint = ide.accentTextLight, modifier = Modifier.size(16.dp)) },
            onClick = {
                onDismiss()
                actions.onNewFile(node)
            }
        )
        DropdownMenuItem(
            text = { Text("New folder", style = IdeTypography.tabs, color = ide.text) },
            leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, tint = ide.folderIcon, modifier = Modifier.size(16.dp)) },
            onClick = {
                onDismiss()
                actions.onNewFolder(node)
            }
        )
        HorizontalDivider(color = ide.border)
        NewFileTemplate.entries.filter { it != NewFileTemplate.EMPTY }.forEach { tmpl ->
            DropdownMenuItem(
                text = { Text(tmpl.label, style = IdeTypography.tabs, color = ide.text) },
                leadingIcon = { Icon(Icons.Rounded.Code, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp)) },
                onClick = {
                    onDismiss()
                    actions.onNewFromTemplate(node, tmpl)
                }
            )
        }
    }
}

private fun Modifier.drawVerticalScrollbar(
    listState: LazyListState,
    thumbColor: Color
): Modifier = drawWithContent {
    drawContent()
    val layoutInfo = listState.layoutInfo
    val totalItems = layoutInfo.totalItemsCount
    val visibleItems = layoutInfo.visibleItemsInfo
    if (totalItems > visibleItems.size && visibleItems.isNotEmpty()) {
        val viewportHeight = size.height
        val firstIndex = visibleItems.first().index.toFloat()
        val visibleFraction = (visibleItems.size.toFloat() / totalItems.toFloat()).coerceIn(0.08f, 1f)
        val thumbHeight = (viewportHeight * visibleFraction).coerceAtLeast(18.dp.toPx())
        val progress = (firstIndex / (totalItems - visibleItems.size).coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        val thumbY = progress * (viewportHeight - thumbHeight)
        val barWidth = 3.dp.toPx()
        drawRoundRect(
            color = thumbColor,
            topLeft = Offset(size.width - barWidth - 2.dp.toPx(), thumbY),
            size = Size(barWidth, thumbHeight),
            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
        )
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
