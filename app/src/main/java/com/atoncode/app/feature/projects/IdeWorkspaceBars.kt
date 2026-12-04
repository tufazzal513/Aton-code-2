package com.atoncode.app.feature.projects

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.rounded.Forum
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.database.SessionEntity
import com.atoncode.app.core.files.GitFileStatus
import com.atoncode.app.core.files.IdeRunConfig
import com.atoncode.app.core.files.IdeRunLogLine
import com.atoncode.app.core.github.GitHubWorkspaceSyncStatus
import com.atoncode.app.core.terminal.TerminalSessionSnapshot
import com.atoncode.app.core.ui.components.FileTypeIcon
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.IdeColors
import com.atoncode.app.core.ui.theme.IdeDimensions
import com.atoncode.app.core.ui.theme.IdeTypography
import com.atoncode.app.domain.model.FileSortOrder
import com.atoncode.app.domain.model.LineEnding
import com.atoncode.app.feature.editor.CodeDiagnostic
import com.atoncode.app.feature.editor.DiagnosticSeverity
import com.atoncode.app.feature.editor.EditorTabState

enum class IdeBottomToolTab(val label: String) {
    RUN("Run"),
    TERMINAL("Terminal"),
    PROBLEMS("Problems"),
    GIT("Git"),
    ATON("ATON")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IdeTopToolbar(
    project: ProjectEntity?,
    allProjects: List<ProjectEntity>,
    gitBranch: String?,
    activeTab: EditorTabState?,
    showIgnoredFiles: Boolean,
    sortOrder: FileSortOrder,
    wordWrap: Boolean,
    showWhitespace: Boolean,
    showLineNumbers: Boolean,
    runConfigLabel: String,
    isRunActive: Boolean = false,
    onMenuClick: () -> Unit,
    onSwitchProject: (String) -> Unit,
    onBackToProjects: () -> Unit,
    onOpenProjectInfo: () -> Unit,
    onOpenProjectSessions: () -> Unit,
    onRunClick: () -> Unit,
    onStopRunClick: () -> Unit = {},
    onRunConfigChipClick: () -> Unit,
    onSearchEverywhere: () -> Unit,
    onSaveActiveTab: () -> Unit,
    onNewFile: () -> Unit,
    onNewFolder: () -> Unit,
    onFindInFiles: () -> Unit,
    onReplaceInFiles: () -> Unit,
    onGoToLine: () -> Unit,
    onReloadFromDisk: () -> Unit,
    onToggleShowIgnored: () -> Unit,
    onChangeSortOrder: (FileSortOrder) -> Unit,
    onExportZip: () -> Unit,
    onOpenGitHub: () -> Unit,
    onOpenSettings: () -> Unit,
    onFindInActiveFile: () -> Unit,
    onReplaceInActiveFile: () -> Unit,
    onToggleWordWrap: () -> Unit,
    onToggleShowWhitespace: () -> Unit,
    onToggleLineNumbers: () -> Unit,
    onFormatJson: (Boolean) -> Unit,
    onReformatCode: () -> Unit = { onFormatJson(true) },
    onToggleMarkdownPreview: () -> Unit,
    onOpenStructure: () -> Unit,
    onOpenLocalHistory: () -> Unit,
    onToggleReadOnly: () -> Unit,
    onShareActiveFile: () -> Unit,
    onCloseActiveTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    var showProjectSwitcher by remember { mutableStateOf(false) }
    var showProjectLongPressMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

    val projectName = project?.name ?: "Project"
    val badgeLetter = projectName.trim().firstOrNull()?.uppercase() ?: "P"

    Surface(
        color = ide.panelBg,
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IdeDimensions.ToolbarHeight)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onMenuClick,
                    modifier = Modifier.testTag("ide_menu_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "Toggle Project tool window",
                        tint = ide.text,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Box(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .combinedClickable(
                                onClick = { showProjectSwitcher = true },
                                onLongClick = { showProjectLongPressMenu = true }
                            )
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                            .testTag("ide_project_switcher_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(ide.accent)
                        ) {
                            Text(
                                text = badgeLetter,
                                style = IdeTypography.toolbarTitle.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                ),
                                color = Color.White
                            )
                        }
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = projectName,
                                    style = IdeTypography.toolbarTitle,
                                    color = ide.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Switch project",
                                    tint = ide.muted,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccountTree,
                                    contentDescription = null,
                                    tint = ide.muted,
                                    modifier = Modifier.size(10.dp)
                                )
                                Text(
                                    text = gitBranch?.takeIf { it.isNotBlank() } ?: "no git",
                                    style = IdeTypography.statusBar,
                                    color = ide.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    DropdownMenu(
                        expanded = showProjectSwitcher,
                        onDismissRequest = { showProjectSwitcher = false },
                        shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
                        containerColor = ide.popupBg
                    ) {
                        allProjects.forEach { proj ->
                            val selected = proj.id == project?.id
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = proj.name,
                                        color = if (selected) ide.accentTextLight else ide.text,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Folder,
                                        contentDescription = null,
                                        tint = if (selected) ide.accent else ide.folderIcon
                                    )
                                },
                                trailingIcon = if (selected) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, tint = ide.accent, modifier = Modifier.size(16.dp)) }
                                } else null,
                                onClick = {
                                    showProjectSwitcher = false
                                    if (!selected) onSwitchProject(proj.id)
                                }
                            )
                        }
                        if (allProjects.isNotEmpty()) {
                            HorizontalDivider(color = ide.border)
                        }
                        DropdownMenuItem(
                            text = { Text("All projects", color = ide.text) },
                            leadingIcon = {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = null,
                                    tint = ide.muted
                                )
                            },
                            onClick = {
                                showProjectSwitcher = false
                                onBackToProjects()
                            }
                        )
                    }

                    DropdownMenu(
                        expanded = showProjectLongPressMenu,
                        onDismissRequest = { showProjectLongPressMenu = false },
                        shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
                        containerColor = ide.popupBg
                    ) {
                        DropdownMenuItem(
                            text = { Text("Project info", color = ide.text) },
                            leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null, tint = ide.muted) },
                            onClick = {
                                showProjectLongPressMenu = false
                                onOpenProjectInfo()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Project sessions (ATON)", color = ide.text) },
                            leadingIcon = { Icon(Icons.Rounded.Forum, contentDescription = null, tint = ide.muted) },
                            onClick = {
                                showProjectLongPressMenu = false
                                onOpenProjectSessions()
                            }
                        )
                    }
                }

                if (activeTab != null && activeTab.isModified && !activeTab.isReadOnlyLocked) {
                    IconButton(
                        onClick = onSaveActiveTab,
                        modifier = Modifier.testTag("editor_save_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = "Save changes",
                            tint = ide.accentTextLight,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                // Run configuration chip
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ide.runChipBg,
                    border = BorderStroke(1.dp, ide.border),
                    modifier = Modifier
                        .height(30.dp)
                        .testTag("ide_run_config_chip")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 6.dp, end = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = if (isRunActive) onStopRunClick else onRunClick)
                                .padding(2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isRunActive) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = if (isRunActive) "Stop active run" else "Run configuration",
                                tint = if (isRunActive) ide.error else ide.ok,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(3.dp))
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(onClick = onRunConfigChipClick)
                                .padding(horizontal = 3.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = runConfigLabel,
                                style = IdeTypography.tabs.copy(
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = ide.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 88.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Select run configuration",
                                tint = ide.muted,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onSearchEverywhere,
                    modifier = Modifier.testTag("ide_search_everywhere_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search everywhere",
                        tint = ide.text,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Box {
                    IconButton(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier.testTag("ide_overflow_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "More IDE actions",
                            tint = ide.text,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false },
                        shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
                        containerColor = ide.popupBg
                    ) {
                        if (activeTab != null) {
                            val extLower = activeTab.fileNode.extension.lowercase()
                            val isMarkdown = extLower == "md" || extLower == "markdown"
                            val isJson = extLower == "json"
                            if (activeTab.isModified && !activeTab.isReadOnlyLocked) {
                                DropdownMenuItem(
                                    text = { Text("Save", color = ide.accentTextLight, fontWeight = FontWeight.SemiBold) },
                                    leadingIcon = { Icon(Icons.Rounded.Save, contentDescription = null, tint = ide.accentTextLight) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onSaveActiveTab()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Find", color = ide.text) },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = ide.muted) },
                                onClick = {
                                    showOverflowMenu = false
                                    onFindInActiveFile()
                                }
                            )
                            if (!activeTab.isReadOnlyLocked) {
                                DropdownMenuItem(
                                    text = { Text("Replace", color = ide.text) },
                                    leadingIcon = { Icon(Icons.Rounded.FindReplace, contentDescription = null, tint = ide.muted) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onReplaceInActiveFile()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Structure / Outline", color = ide.text) },
                                leadingIcon = { Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = ide.muted) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenStructure()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Local History", color = ide.text) },
                                leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null, tint = ide.muted) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenLocalHistory()
                                }
                            )
                            if (!activeTab.isReadOnlyLocked &&
                                com.atoncode.app.feature.editor.CodeFormatter.supportsExtension(extLower)
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Reformat code", color = ide.text) },
                                    leadingIcon = { Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = ide.muted) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onReformatCode()
                                    }
                                )
                            }
                            if (isJson && !activeTab.isReadOnlyLocked) {
                                DropdownMenuItem(
                                    text = { Text("Compact JSON", color = ide.text) },
                                    leadingIcon = { Icon(Icons.Rounded.Compress, contentDescription = null, tint = ide.muted) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onFormatJson(false)
                                    }
                                )
                            }
                            if (isMarkdown) {
                                DropdownMenuItem(
                                    text = { Text(if (activeTab.isMarkdownPreview) "Edit Markdown" else "Markdown preview", color = ide.text) },
                                    leadingIcon = {
                                        Icon(
                                            if (activeTab.isMarkdownPreview) Icons.Rounded.Edit else Icons.Rounded.Preview,
                                            contentDescription = null,
                                            tint = ide.muted
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onToggleMarkdownPreview()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Word wrap", color = ide.text) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.WrapText, contentDescription = null, tint = ide.muted) },
                                trailingIcon = if (wordWrap) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, tint = ide.accent, modifier = Modifier.size(16.dp)) }
                                } else null,
                                onClick = {
                                    showOverflowMenu = false
                                    onToggleWordWrap()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Show whitespace", color = ide.text) },
                                leadingIcon = { Icon(Icons.Rounded.SpaceBar, contentDescription = null, tint = ide.muted) },
                                trailingIcon = if (showWhitespace) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, tint = ide.accent, modifier = Modifier.size(16.dp)) }
                                } else null,
                                onClick = {
                                    showOverflowMenu = false
                                    onToggleShowWhitespace()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Line numbers", color = ide.text) },
                                leadingIcon = { Icon(Icons.Rounded.FormatListNumbered, contentDescription = null, tint = ide.muted) },
                                trailingIcon = if (showLineNumbers) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, tint = ide.accent, modifier = Modifier.size(16.dp)) }
                                } else null,
                                onClick = {
                                    showOverflowMenu = false
                                    onToggleLineNumbers()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (activeTab.isReadOnlyLocked) "Unlock editing" else "Lock read-only", color = ide.text) },
                                leadingIcon = {
                                    Icon(
                                        if (activeTab.isReadOnlyLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = ide.muted
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onToggleReadOnly()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Share file", color = ide.text) },
                                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null, tint = ide.muted) },
                                onClick = {
                                    showOverflowMenu = false
                                    onShareActiveFile()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Close tab", color = ide.text) },
                                leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, tint = ide.muted) },
                                onClick = {
                                    showOverflowMenu = false
                                    onCloseActiveTab()
                                }
                            )
                            HorizontalDivider(color = ide.border)
                        }

                        // Core Phase 1 required overflow actions
                        DropdownMenuItem(
                            text = { Text("New file", color = ide.text) },
                            leadingIcon = { Icon(Icons.Rounded.NoteAdd, contentDescription = null, tint = ide.muted) },
                            onClick = {
                                showOverflowMenu = false
                                onNewFile()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("New folder", color = ide.text) },
                            leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, tint = ide.muted) },
                            onClick = {
                                showOverflowMenu = false
                                onNewFolder()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Find in Files", color = ide.text) },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = ide.muted) },
                            onClick = {
                                showOverflowMenu = false
                                onFindInFiles()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Replace in Files", color = ide.text) },
                            leadingIcon = { Icon(Icons.Rounded.FindReplace, contentDescription = null, tint = ide.muted) },
                            onClick = {
                                showOverflowMenu = false
                                onReplaceInFiles()
                            }
                        )
                        if (activeTab != null) {
                            DropdownMenuItem(
                                text = { Text("Go to line", color = ide.text) },
                                leadingIcon = { Icon(Icons.Rounded.FormatListNumbered, contentDescription = null, tint = ide.muted) },
                                onClick = {
                                    showOverflowMenu = false
                                    onGoToLine()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Reload from Disk", color = ide.text) },
                            leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null, tint = ide.muted) },
                            onClick = {
                                showOverflowMenu = false
                                onReloadFromDisk()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Show ignored files", color = ide.text) },
                            leadingIcon = {
                                Icon(
                                    if (showIgnoredFiles) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                    contentDescription = null,
                                    tint = ide.muted
                                )
                            },
                            trailingIcon = if (showIgnoredFiles) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, tint = ide.accent, modifier = Modifier.size(16.dp)) }
                            } else null,
                            onClick = {
                                showOverflowMenu = false
                                onToggleShowIgnored()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Sort (${sortOrder.label})", color = ide.text) },
                            leadingIcon = { Icon(Icons.Rounded.Sort, contentDescription = null, tint = ide.muted) },
                            onClick = {
                                showOverflowMenu = false
                                showSortMenu = true
                            }
                        )
                        HorizontalDivider(color = ide.border)
                        DropdownMenuItem(
                            text = { Text("Export ZIP", color = ide.text) },
                            leadingIcon = { Icon(Icons.Rounded.Archive, contentDescription = null, tint = ide.muted) },
                            onClick = {
                                showOverflowMenu = false
                                onExportZip()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Project info", color = ide.text) },
                            leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null, tint = ide.muted) },
                            onClick = {
                                showOverflowMenu = false
                                onOpenProjectInfo()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Project sessions", color = ide.text) },
                            leadingIcon = { Icon(Icons.Rounded.Forum, contentDescription = null, tint = ide.muted) },
                            onClick = {
                                showOverflowMenu = false
                                onOpenProjectSessions()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("GitHub", color = ide.text) },
                            leadingIcon = { Icon(Icons.Rounded.Code, contentDescription = null, tint = ide.muted) },
                            onClick = {
                                showOverflowMenu = false
                                onOpenGitHub()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Settings", color = ide.text) },
                            leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null, tint = ide.muted) },
                            onClick = {
                                showOverflowMenu = false
                                onOpenSettings()
                            }
                        )
                        HorizontalDivider(color = ide.border)
                        DropdownMenuItem(
                            text = { Text("Back to Projects", color = ide.text) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = ide.muted) },
                            onClick = {
                                showOverflowMenu = false
                                onBackToProjects()
                            }
                        )
                    }

                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false },
                        shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
                        containerColor = ide.popupBg
                    ) {
                        FileSortOrder.entries.forEach { order ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = order.label,
                                        color = if (sortOrder == order) ide.accentTextLight else ide.text
                                    )
                                },
                                trailingIcon = if (sortOrder == order) {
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
            }
            HorizontalDivider(thickness = 1.dp, color = ide.border)
        }
    }
}

@Composable
fun IdeToolWindowBar(
    isProjectOpen: Boolean,
    isFindOpen: Boolean,
    activeBottomTab: IdeBottomToolTab?,
    problemsCount: Int,
    gitChangesCount: Int,
    onProjectClick: () -> Unit,
    onFindClick: () -> Unit,
    onBottomTabClick: (IdeBottomToolTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    Surface(
        color = ide.panelBg,
        modifier = modifier
            .fillMaxWidth()
            .testTag("ide_tool_window_bar")
    ) {
        Column {
            HorizontalDivider(thickness = 1.dp, color = ide.border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IdeDimensions.ToolWindowBarHeight),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToolWindowBarItem(
                    icon = Icons.Rounded.Folder,
                    label = "Project",
                    selected = isProjectOpen,
                    onClick = onProjectClick,
                    testTag = "tool_bar_project",
                    modifier = Modifier.weight(1f)
                )
                ToolWindowBarItem(
                    icon = Icons.Rounded.Search,
                    label = "Find",
                    selected = isFindOpen,
                    onClick = onFindClick,
                    testTag = "tool_bar_find",
                    modifier = Modifier.weight(1f)
                )
                ToolWindowBarItem(
                    icon = Icons.Rounded.PlayArrow,
                    label = "Run",
                    selected = activeBottomTab == IdeBottomToolTab.RUN,
                    onClick = { onBottomTabClick(IdeBottomToolTab.RUN) },
                    testTag = "tool_bar_run",
                    modifier = Modifier.weight(1f)
                )
                ToolWindowBarItem(
                    icon = Icons.Rounded.Terminal,
                    label = "Terminal",
                    selected = activeBottomTab == IdeBottomToolTab.TERMINAL,
                    onClick = { onBottomTabClick(IdeBottomToolTab.TERMINAL) },
                    testTag = "tool_bar_terminal",
                    modifier = Modifier.weight(1f)
                )
                ToolWindowBarItem(
                    icon = Icons.Rounded.ErrorOutline,
                    label = "Problems",
                    selected = activeBottomTab == IdeBottomToolTab.PROBLEMS,
                    badgeCount = problemsCount,
                    badgeColor = ide.error,
                    onClick = { onBottomTabClick(IdeBottomToolTab.PROBLEMS) },
                    testTag = "tool_bar_problems",
                    modifier = Modifier.weight(1f)
                )
                ToolWindowBarItem(
                    icon = Icons.Rounded.AccountTree,
                    label = "Git",
                    selected = activeBottomTab == IdeBottomToolTab.GIT,
                    badgeCount = gitChangesCount,
                    badgeColor = ide.gitModified,
                    onClick = { onBottomTabClick(IdeBottomToolTab.GIT) },
                    testTag = "tool_bar_git",
                    modifier = Modifier.weight(1f)
                )
                ToolWindowBarItem(
                    icon = Icons.Rounded.AutoAwesome,
                    label = "ATON",
                    selected = activeBottomTab == IdeBottomToolTab.ATON,
                    onClick = { onBottomTabClick(IdeBottomToolTab.ATON) },
                    testTag = "tool_bar_aton",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ToolWindowBarItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    badgeCount: Int = 0,
    badgeColor: Color = Color.Unspecified,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    val tint = if (selected) ide.accentTextLight else ide.muted
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(0.62f)
                    .height(2.dp)
                    .background(ide.accent)
            )
        }
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(18.dp)
                )
                if (badgeCount > 0) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 7.dp, y = (-3).dp)
                            .clip(CircleShape)
                            .background(badgeColor)
                            .padding(horizontal = 4.dp, vertical = 0.5.dp)
                    ) {
                        Text(
                            text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                            fontSize = 8.sp,
                            lineHeight = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = IdeTypography.toolWindowLabel,
                color = tint,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip
            )
        }
    }
}

@Composable
fun IdeStatusBar(
    gitBranch: String?,
    hasActiveTab: Boolean,
    lineNumber: Int,
    columnNumber: Int,
    selectionLength: Int,
    lineEndingLabel: String,
    encodingLabel: String,
    indentLabel: String,
    isReadOnly: Boolean,
    isModified: Boolean,
    errorCount: Int,
    insertSpaces: Boolean = true,
    tabSize: Int = 4,
    onLineColumnClick: () -> Unit,
    onLineEndingClick: () -> Unit,
    onEncodingClick: () -> Unit,
    onIndentClick: () -> Unit,
    onSelectLineEnding: ((LineEnding) -> Unit)? = null,
    onSelectEncodingBom: ((Boolean) -> Unit)? = null,
    onSelectIndent: ((insertSpaces: Boolean, tabSize: Int) -> Unit)? = null,
    onErrorsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    var showLineEndingMenu by remember { mutableStateOf(false) }
    var showEncodingMenu by remember { mutableStateOf(false) }
    var showIndentMenu by remember { mutableStateOf(false) }

    Surface(
        color = ide.panelBg,
        modifier = modifier
            .fillMaxWidth()
            .testTag("ide_status_bar")
    ) {
        Column {
            HorizontalDivider(thickness = 1.dp, color = ide.border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IdeDimensions.StatusBarHeight)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountTree,
                            contentDescription = "Git branch",
                            tint = ide.muted,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = gitBranch?.takeIf { it.isNotBlank() } ?: "no git",
                            style = IdeTypography.statusBar,
                            color = ide.muted
                        )
                    }

                    if (hasActiveTab) {
                        Text(
                            text = buildString {
                                append("$lineNumber:$columnNumber")
                                if (selectionLength > 0) append(" ($selectionLength)")
                            },
                            style = IdeTypography.statusBar,
                            color = ide.text,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(onClick = onLineColumnClick)
                                .padding(horizontal = 3.dp, vertical = 2.dp)
                                .testTag("status_bar_ln_col")
                        )
                    }

                    Box {
                        Text(
                            text = lineEndingLabel,
                            style = IdeTypography.statusBar,
                            color = ide.muted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(enabled = hasActiveTab && !isReadOnly) {
                                    if (onSelectLineEnding != null) showLineEndingMenu = true
                                    else onLineEndingClick()
                                }
                                .padding(horizontal = 3.dp, vertical = 2.dp)
                                .testTag("status_bar_line_ending")
                        )
                        DropdownMenu(
                            expanded = showLineEndingMenu,
                            onDismissRequest = { showLineEndingMenu = false },
                            shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
                            containerColor = ide.popupBg
                        ) {
                            LineEnding.entries.forEach { ending ->
                                val selected = ending.label == lineEndingLabel
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (ending == LineEnding.LF) "LF (Unix / macOS)" else "CRLF (Windows)",
                                            color = if (selected) ide.accentTextLight else ide.text,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    },
                                    trailingIcon = if (selected) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null, tint = ide.accent, modifier = Modifier.size(16.dp)) }
                                    } else null,
                                    onClick = {
                                        showLineEndingMenu = false
                                        onSelectLineEnding?.invoke(ending)
                                    }
                                )
                            }
                        }
                    }

                    Box {
                        Text(
                            text = encodingLabel,
                            style = IdeTypography.statusBar,
                            color = ide.muted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(enabled = hasActiveTab && !isReadOnly) {
                                    if (onSelectEncodingBom != null) showEncodingMenu = true
                                    else onEncodingClick()
                                }
                                .padding(horizontal = 3.dp, vertical = 2.dp)
                                .testTag("status_bar_encoding")
                        )
                        DropdownMenu(
                            expanded = showEncodingMenu,
                            onDismissRequest = { showEncodingMenu = false },
                            shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
                            containerColor = ide.popupBg
                        ) {
                            listOf(false to "UTF-8", true to "UTF-8 BOM").forEach { (useBom, label) ->
                                val selected = encodingLabel == label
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
                                        showEncodingMenu = false
                                        onSelectEncodingBom?.invoke(useBom)
                                    }
                                )
                            }
                        }
                    }

                    Box {
                        Text(
                            text = indentLabel,
                            style = IdeTypography.statusBar,
                            color = ide.muted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable {
                                    if (onSelectIndent != null) showIndentMenu = true
                                    else onIndentClick()
                                }
                                .padding(horizontal = 3.dp, vertical = 2.dp)
                                .testTag("status_bar_indent")
                        )
                        DropdownMenu(
                            expanded = showIndentMenu,
                            onDismissRequest = { showIndentMenu = false },
                            shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
                            containerColor = ide.popupBg
                        ) {
                            listOf(
                                Triple(true, 2, "2 spaces"),
                                Triple(true, 4, "4 spaces"),
                                Triple(false, 2, "Tabs (width 2)"),
                                Triple(false, 4, "Tabs (width 4)")
                            ).forEach { (spaces, size, label) ->
                                val selected = insertSpaces == spaces && tabSize == size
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
                                        showIndentMenu = false
                                        onSelectIndent?.invoke(spaces, size)
                                    }
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (hasActiveTab && !isReadOnly) {
                        Text(
                            text = if (isModified) "Modified" else "Saved",
                            style = IdeTypography.statusBar,
                            color = if (isModified) ide.warning else ide.ok,
                            modifier = Modifier.testTag("status_bar_modified_state")
                        )
                    } else if (hasActiveTab && isReadOnly) {
                        Text(
                            text = "RO",
                            style = IdeTypography.statusBar.copy(fontWeight = FontWeight.Bold),
                            color = ide.error
                        )
                    }
                    if (!hasActiveTab && errorCount == 0) {
                        Text(
                            text = "No file open",
                            style = IdeTypography.statusBar,
                            color = ide.muted,
                            modifier = Modifier.testTag("status_bar_no_file_open")
                        )
                    } else {
                        Text(
                            text = if (errorCount == 1) "1 error" else "$errorCount errors",
                            style = IdeTypography.statusBar,
                            color = if (errorCount > 0) ide.error else ide.muted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(onClick = onErrorsClick)
                                .padding(horizontal = 3.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun IdeBottomToolPanel(
    activeTab: IdeBottomToolTab,
    panelHeightDp: Float,
    minHeightDp: Float,
    maxHeightDp: Float,
    onHeightChange: (Float) -> Unit,
    onSelectTab: (IdeBottomToolTab) -> Unit,
    onClose: () -> Unit,
    projectName: String,
    projectPath: String,
    gitBranch: String?,
    isGitRepo: Boolean,
    hasPosixGitBinary: Boolean,
    gitStatuses: Map<String, GitFileStatus>,
    gitHubSyncStatus: GitHubWorkspaceSyncStatus?,
    gitCommitMessageDraft: String,
    isGitActionBusy: Boolean,
    sessions: List<SessionEntity>,
    activeTabPath: String?,
    onStartNewSession: () -> Unit,
    onOpenSession: (String) -> Unit,
    onAskAtonAboutProjectOrFile: () -> Unit,
    onAskAtonAboutPath: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    onOpenInTermux: () -> Unit,
    activeDiagnostics: List<CodeDiagnostic> = emptyList(),
    projectDiagnostics: List<ProjectDiagnosticItem> = emptyList(),
    projectDiagnosticsScannedFiles: Int = 0,
    projectDiagnosticsScanning: Boolean = false,
    onRefreshProblems: () -> Unit = {},
    onOpenProblemLocation: (String, Int) -> Unit = { path, _ -> onOpenFile(path) },
    runConfigs: List<IdeRunConfig> = emptyList(),
    selectedRunConfig: IdeRunConfig? = null,
    runOutputLines: List<IdeRunLogLine> = emptyList(),
    isRunActive: Boolean = false,
    runStartedAtMs: Long? = null,
    runExitCode: Int? = null,
    runDurationMs: Long? = null,
    termuxConnected: Boolean = true,
    onOpenRunConfigDialog: () -> Unit = {},
    onRunSelectedConfig: () -> Unit = {},
    onRerunSelectedConfig: () -> Unit = { onRunSelectedConfig() },
    onStopActiveRun: () -> Unit = {},
    onClearRunOutput: () -> Unit = {},
    onCopyRunOutput: (String) -> Unit = {},
    terminalSnapshot: TerminalSessionSnapshot? = null,
    terminalCommandInput: String = "",
    terminalStdinInput: String = "",
    onTerminalCommandInputChange: (String) -> Unit = {},
    onTerminalStdinInputChange: (String) -> Unit = {},
    onRunTerminalCommand: (String?) -> Unit = {},
    onSendTerminalStdin: () -> Unit = {},
    onStopTerminalCommand: () -> Unit = {},
    onSendTerminalCtrlC: () -> Unit = {},
    onTerminalHistoryUp: () -> Unit = {},
    onTerminalHistoryDown: () -> Unit = {},
    onClearTerminalOutput: () -> Unit = {},
    onGitCommitMessageChange: (String) -> Unit = {},
    onRefreshGit: () -> Unit = {},
    onViewGitDiff: (String) -> Unit = {},
    onLoadInlineGitDiff: (suspend (String) -> String)? = null,
    onStageAndCommitLocalGit: (String) -> Unit = {},
    onStageAndCommitSelectedGit: (String, Set<String>) -> Unit = { msg, _ -> onStageAndCommitLocalGit(msg) },
    onPushGitHubSync: (String) -> Unit = {},
    onCommitAndPushGit: (String, Set<String>) -> Unit = { msg, _ -> onPushGitHubSync(msg) },
    onOpenGitHub: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    val density = LocalDensity.current
    val clampedHeight = panelHeightDp.coerceIn(minHeightDp, maxHeightDp.coerceAtLeast(minHeightDp))
    val combinedProblemsCount = remember(activeTabPath, activeDiagnostics, projectDiagnostics) {
        if (activeTabPath == null) projectDiagnostics.size
        else projectDiagnostics.count { it.relativePath != activeTabPath } + activeDiagnostics.size
    }

    Surface(
        color = ide.panelBg,
        modifier = modifier
            .fillMaxWidth()
            .height(clampedHeight.dp)
            .testTag("ide_bottom_tool_panel")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Drag handle + tab header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .background(ide.panelBg)
                    .pointerInput(minHeightDp, maxHeightDp) {
                        detectVerticalDragGestures { _, dragAmount ->
                            val deltaDp = with(density) { dragAmount.toDp().value }
                            onHeightChange((clampedHeight - deltaDp).coerceIn(minHeightDp, maxHeightDp))
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = ide.border,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(ide.border)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IdeBottomToolTab.entries.forEach { tab ->
                        val selected = tab == activeTab
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onSelectTab(tab) }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = when (tab) {
                                    IdeBottomToolTab.RUN -> if (isRunActive) "Run •" else "Run"
                                    IdeBottomToolTab.PROBLEMS -> if (combinedProblemsCount > 0) "Problems ($combinedProblemsCount)" else "Problems"
                                    IdeBottomToolTab.GIT -> if (gitStatuses.isNotEmpty()) "Git (${gitStatuses.size})" else "Git"
                                    IdeBottomToolTab.ATON -> if (sessions.isNotEmpty()) "ATON (${sessions.size})" else "ATON"
                                    else -> tab.label
                                },
                                style = IdeTypography.tabs.copy(
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (selected) ide.text else ide.muted
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Box(
                                modifier = Modifier
                                    .width(24.dp)
                                    .height(2.dp)
                                    .background(if (selected) ide.accent else Color.Transparent)
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            val next = if (clampedHeight < maxHeightDp * 0.6f) maxHeightDp * 0.72f else minHeightDp * 1.6f
                            onHeightChange(next.coerceIn(minHeightDp, maxHeightDp))
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = if (clampedHeight < maxHeightDp * 0.6f) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Resize bottom tool panel",
                            tint = ide.muted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(30.dp)
                            .testTag("bottom_panel_close")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close bottom tool panel",
                            tint = ide.muted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = ide.border)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(ide.editorBg)
            ) {
                when (activeTab) {
                    IdeBottomToolTab.ATON -> {
                        AtonToolWindowContent(
                            projectName = projectName,
                            sessions = sessions,
                            activeTabPath = activeTabPath,
                            onStartNewSession = onStartNewSession,
                            onOpenSession = onOpenSession,
                            onAskAtonAboutProjectOrFile = onAskAtonAboutProjectOrFile
                        )
                    }
                    IdeBottomToolTab.GIT -> {
                        GitToolWindowContent(
                            gitBranch = gitBranch,
                            isGitRepo = isGitRepo,
                            hasPosixGitBinary = hasPosixGitBinary,
                            gitStatuses = gitStatuses,
                            gitHubSyncStatus = gitHubSyncStatus,
                            commitMessageDraft = gitCommitMessageDraft,
                            isBusy = isGitActionBusy,
                            onCommitMessageChange = onGitCommitMessageChange,
                            onRefreshGit = onRefreshGit,
                            onOpenFile = onOpenFile,
                            onViewDiff = onViewGitDiff,
                            onAskAtonAboutFile = onAskAtonAboutPath,
                            onStageAndCommitLocal = onStageAndCommitLocalGit,
                            onPushGitHubSync = onPushGitHubSync,
                            onOpenGitHub = onOpenGitHub,
                            onOpenInTermux = onOpenInTermux,
                            onLoadInlineDiff = onLoadInlineGitDiff,
                            onStageAndCommitSelected = onStageAndCommitSelectedGit,
                            onCommitAndPush = onCommitAndPushGit
                        )
                    }
                    IdeBottomToolTab.TERMINAL -> {
                        TerminalToolWindowContent(
                            projectPath = projectPath,
                            snapshot = terminalSnapshot,
                            commandInput = terminalCommandInput,
                            stdinInput = terminalStdinInput,
                            onCommandInputChange = onTerminalCommandInputChange,
                            onStdinInputChange = onTerminalStdinInputChange,
                            onRunCommand = onRunTerminalCommand,
                            onSendStdin = onSendTerminalStdin,
                            onStopCommand = onStopTerminalCommand,
                            onSendCtrlC = onSendTerminalCtrlC,
                            onHistoryUp = onTerminalHistoryUp,
                            onHistoryDown = onTerminalHistoryDown,
                            onClearOutput = onClearTerminalOutput,
                            onOpenInTermux = onOpenInTermux
                        )
                    }
                    IdeBottomToolTab.RUN -> {
                        RunToolWindowContent(
                            projectName = projectName,
                            runConfigs = runConfigs,
                            selectedRunConfig = selectedRunConfig,
                            runOutputLines = runOutputLines,
                            isRunActive = isRunActive,
                            runExitCode = runExitCode,
                            runDurationMs = runDurationMs,
                            onOpenConfigDialog = onOpenRunConfigDialog,
                            onRunSelected = onRunSelectedConfig,
                            onStopRun = onStopActiveRun,
                            onClearOutput = onClearRunOutput,
                            onCopyOutput = onCopyRunOutput,
                            runStartedAtMs = runStartedAtMs,
                            termuxConnected = termuxConnected,
                            onRerunSelected = onRerunSelectedConfig,
                            onOpenInTermux = onOpenInTermux
                        )
                    }
                    IdeBottomToolTab.PROBLEMS -> {
                        ProblemsToolWindowContent(
                            activeTabPath = activeTabPath,
                            activeDiagnostics = activeDiagnostics,
                            projectDiagnostics = projectDiagnostics,
                            scannedFileCount = projectDiagnosticsScannedFiles,
                            isScanning = projectDiagnosticsScanning,
                            onRefreshScan = onRefreshProblems,
                            onOpenProblemLocation = onOpenProblemLocation
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AtonToolWindowContent(
    projectName: String,
    sessions: List<SessionEntity>,
    activeTabPath: String?,
    onStartNewSession: () -> Unit,
    onOpenSession: (String) -> Unit,
    onAskAtonAboutProjectOrFile: () -> Unit
) {
    val ide = IdeColors.current()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "ATON Sessions · $projectName",
                style = IdeTypography.tabs.copy(fontWeight = FontWeight.SemiBold),
                color = ide.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onAskAtonAboutProjectOrFile) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = ide.accentTextLight, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (activeTabPath != null) "Ask @file" else "Ask ATON",
                        color = ide.accentTextLight,
                        fontSize = 11.5.sp
                    )
                }
                Button(
                    onClick = onStartNewSession,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ide.accent,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("aton_new_session_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New session here", fontSize = 11.5.sp)
                }
            }
        }

        if (sessions.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No ATON sessions in this project yet. Tap \"New session here\" to start.",
                    style = IdeTypography.tabs.copy(fontSize = 12.sp),
                    color = ide.muted
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(sessions, key = { it.id }) { session ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ide.panelBg,
                        border = BorderStroke(1.dp, ide.border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onOpenSession(session.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = session.title,
                                    style = IdeTypography.tabs.copy(fontWeight = FontWeight.Medium),
                                    color = ide.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (session.lastActivitySummary.isNotBlank()) {
                                    Text(
                                        text = session.lastActivitySummary,
                                        style = IdeTypography.breadcrumb,
                                        color = ide.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = ide.selection
                            ) {
                                Text(
                                    text = session.agentMode,
                                    style = IdeTypography.statusBar,
                                    color = ide.accentTextLight,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
