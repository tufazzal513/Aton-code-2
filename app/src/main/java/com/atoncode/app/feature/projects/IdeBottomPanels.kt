package com.atoncode.app.feature.projects

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atoncode.app.core.files.GitFileStatus
import com.atoncode.app.core.github.GitHubWorkspaceSyncStatus
import com.atoncode.app.core.ui.components.FileTypeIcon
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.IdeColors
import com.atoncode.app.core.ui.theme.IdeTypography
import com.atoncode.app.feature.editor.CodeDiagnostic
import com.atoncode.app.feature.editor.DiagnosticSeverity
import kotlinx.coroutines.launch

private enum class ProblemsScopeFilter { ALL_FILES, CURRENT_FILE }
private enum class ProblemsSeverityFilter { ALL, ERRORS_ONLY, WARNINGS_PLUS, TODO_ONLY }

@Composable
fun ProblemsToolWindowContent(
    activeTabPath: String?,
    activeDiagnostics: List<CodeDiagnostic>,
    projectDiagnostics: List<ProjectDiagnosticItem>,
    scannedFileCount: Int,
    isScanning: Boolean,
    onRefreshScan: () -> Unit,
    onOpenProblemLocation: (relativePath: String, lineNumber: Int) -> Unit
) {
    val ide = IdeColors.current()
    var scopeFilter by remember { mutableStateOf(ProblemsScopeFilter.ALL_FILES) }
    var severityFilter by remember { mutableStateOf(ProblemsSeverityFilter.ALL) }

    val mergedProblems = remember(activeTabPath, activeDiagnostics, projectDiagnostics) {
        if (activeTabPath == null) {
            projectDiagnostics
        } else {
            val withoutActive = projectDiagnostics.filterNot { it.relativePath == activeTabPath }
            val liveActive = activeDiagnostics.map { ProjectDiagnosticItem(activeTabPath, it) }
            (liveActive + withoutActive).sortedWith(
                compareBy<ProjectDiagnosticItem>(
                    { it.diagnostic.severity.ordinal },
                    { it.relativePath != activeTabPath },
                    { it.relativePath },
                    { it.diagnostic.lineNumber }
                )
            )
        }
    }

    val filteredProblems = remember(mergedProblems, scopeFilter, severityFilter, activeTabPath) {
        mergedProblems.filter { item ->
            val scopeMatch = when (scopeFilter) {
                ProblemsScopeFilter.ALL_FILES -> true
                ProblemsScopeFilter.CURRENT_FILE -> activeTabPath != null && item.relativePath == activeTabPath
            }
            val sevMatch = when (severityFilter) {
                ProblemsSeverityFilter.ALL -> true
                ProblemsSeverityFilter.ERRORS_ONLY -> item.diagnostic.severity == DiagnosticSeverity.ERROR
                ProblemsSeverityFilter.WARNINGS_PLUS ->
                    item.diagnostic.severity == DiagnosticSeverity.ERROR ||
                        item.diagnostic.severity == DiagnosticSeverity.WARNING
                ProblemsSeverityFilter.TODO_ONLY ->
                    item.diagnostic.code.equals("TODO", ignoreCase = true) ||
                        item.diagnostic.code.equals("FIXME", ignoreCase = true)
            }
            scopeMatch && sevMatch
        }
    }

    val groupedProblems = remember(filteredProblems) {
        filteredProblems.groupBy { it.relativePath }.entries.toList()
    }
    val collapsedFiles = remember { mutableStateMapOf<String, Boolean>() }

    val errCount = mergedProblems.count { it.diagnostic.severity == DiagnosticSeverity.ERROR }
    val warnCount = mergedProblems.count { it.diagnostic.severity == DiagnosticSeverity.WARNING }
    val todoCount = mergedProblems.count {
        it.diagnostic.code.equals("TODO", ignoreCase = true) || it.diagnostic.code.equals("FIXME", ignoreCase = true)
    }
    val infoCount = mergedProblems.size - errCount - warnCount

    Column(modifier = Modifier.fillMaxSize()) {
        // Header + filters
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ide.panelBg)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterPill(
                    label = "Project (${mergedProblems.size})",
                    selected = scopeFilter == ProblemsScopeFilter.ALL_FILES,
                    onClick = { scopeFilter = ProblemsScopeFilter.ALL_FILES }
                )
                if (activeTabPath != null) {
                    FilterPill(
                        label = "Current File (${activeDiagnostics.size})",
                        selected = scopeFilter == ProblemsScopeFilter.CURRENT_FILE,
                        onClick = { scopeFilter = ProblemsScopeFilter.CURRENT_FILE }
                    )
                }
                FilterPill(
                    label = "Errors ($errCount)",
                    selected = severityFilter == ProblemsSeverityFilter.ERRORS_ONLY,
                    onClick = {
                        severityFilter = if (severityFilter == ProblemsSeverityFilter.ERRORS_ONLY) {
                            ProblemsSeverityFilter.ALL
                        } else {
                            ProblemsSeverityFilter.ERRORS_ONLY
                        }
                    }
                )
                FilterPill(
                    label = "Warnings ($warnCount)",
                    selected = severityFilter == ProblemsSeverityFilter.WARNINGS_PLUS,
                    onClick = {
                        severityFilter = if (severityFilter == ProblemsSeverityFilter.WARNINGS_PLUS) {
                            ProblemsSeverityFilter.ALL
                        } else {
                            ProblemsSeverityFilter.WARNINGS_PLUS
                        }
                    }
                )
                FilterPill(
                    label = "TODO ($todoCount)",
                    selected = severityFilter == ProblemsSeverityFilter.TODO_ONLY,
                    onClick = {
                        severityFilter = if (severityFilter == ProblemsSeverityFilter.TODO_ONLY) {
                            ProblemsSeverityFilter.ALL
                        } else {
                            ProblemsSeverityFilter.TODO_ONLY
                        }
                    }
                )
            }
            if (isScanning) {
                CircularProgressIndicator(
                    strokeWidth = 1.8.dp,
                    color = ide.accentTextLight,
                    modifier = Modifier.size(15.dp)
                )
            } else {
                IconButton(
                    onClick = onRefreshScan,
                    modifier = Modifier
                        .size(28.dp)
                        .testTag("problems_refresh_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Rescan project problems", tint = ide.muted, modifier = Modifier.size(15.dp))
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = ide.border)

        Text(
            text = "$errCount error(s), $warnCount warning(s), $infoCount note(s) · $scannedFileCount files scanned",
            style = IdeTypography.statusBar,
            color = ide.muted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
        )

        if (filteredProblems.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "0 problems match current filter",
                    style = IdeTypography.tabs.copy(fontWeight = FontWeight.SemiBold),
                    color = ide.ok
                )
                Text(
                    text = "Checked JSON, HTML tags, CSS blocks, brackets, strings, and TODO/FIXME markers across $scannedFileCount files.",
                    style = IdeTypography.tabs.copy(fontSize = 11.5.sp),
                    color = ide.muted
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                groupedProblems.forEach { (filePath, fileItems) ->
                    val isCollapsed = collapsedFiles[filePath] == true
                    item(key = "header_$filePath") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(ide.panelBg.copy(alpha = 0.7f))
                                .clickable { collapsedFiles[filePath] = !isCollapsed }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isCollapsed) Icons.Rounded.ChevronRight else Icons.Rounded.ExpandMore,
                                contentDescription = if (isCollapsed) "Expand $filePath" else "Collapse $filePath",
                                tint = ide.muted,
                                modifier = Modifier.size(16.dp)
                            )
                            FileTypeIcon(name = filePath.substringAfterLast('/'), size = 15.dp)
                            Text(
                                text = filePath,
                                style = IdeTypography.tabs.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                                color = ide.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${fileItems.size}",
                                style = IdeTypography.statusBar,
                                color = ide.muted
                            )
                        }
                    }
                    if (!isCollapsed) {
                        items(
                            items = fileItems,
                            key = { "${it.relativePath}:${it.diagnostic.lineNumber}:${it.diagnostic.column}:${it.diagnostic.code}:${it.diagnostic.message}" }
                        ) { item ->
                            val diag = item.diagnostic
                            val tint = when (diag.severity) {
                                DiagnosticSeverity.ERROR -> ide.error
                                DiagnosticSeverity.WARNING -> ide.warning
                                DiagnosticSeverity.INFO -> ide.accentTextLight
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onOpenProblemLocation(item.relativePath, diag.lineNumber) }
                                    .padding(start = 28.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(tint)
                                )
                                Text(
                                    text = "Ln ${diag.lineNumber}:${diag.column}",
                                    style = AtonMonoTypography.small.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                    color = ide.accentTextLight,
                                    modifier = Modifier.width(64.dp)
                                )
                                Text(
                                    text = diag.message,
                                    style = IdeTypography.tabs.copy(fontSize = 11.5.sp),
                                    color = ide.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = diag.code,
                                    style = IdeTypography.statusBar,
                                    color = ide.muted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val ide = IdeColors.current()
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = if (selected) ide.selection else ide.editorBg,
        border = BorderStroke(1.dp, if (selected) ide.accent else ide.border),
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = IdeTypography.statusBar.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = if (selected) ide.accentTextLight else ide.muted,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun GitToolWindowContent(
    gitBranch: String?,
    isGitRepo: Boolean,
    gitStatuses: Map<String, GitFileStatus>,
    gitHubSyncStatus: GitHubWorkspaceSyncStatus?,
    commitMessageDraft: String,
    isBusy: Boolean,
    onCommitMessageChange: (String) -> Unit,
    onRefreshGit: () -> Unit,
    onOpenFile: (String) -> Unit,
    onViewDiff: (String) -> Unit,
    onAskAtonAboutFile: (String) -> Unit,
    onStageAndCommitLocal: (String) -> Unit,
    onPushGitHubSync: (String) -> Unit,
    onOpenGitHub: () -> Unit,
    onLoadInlineDiff: (suspend (String) -> String)? = null,
    onStageAndCommitSelected: (String, Set<String>) -> Unit = { msg, _ -> onStageAndCommitLocal(msg) },
    onCommitAndPush: (String, Set<String>) -> Unit = { msg, _ -> onPushGitHubSync(msg) }
) {
    val ide = IdeColors.current()
    val scope = rememberCoroutineScope()
    val localEntries = remember(gitStatuses) { gitStatuses.entries.sortedBy { it.key } }
    val githubSynced = gitHubSyncStatus?.isSynced == true
    val githubEntries = remember(gitHubSyncStatus) {
        if (gitHubSyncStatus == null || !gitHubSyncStatus.isSynced) emptyList()
        else {
            gitHubSyncStatus.modifiedPaths.map { it to GitFileStatus.MODIFIED } +
                gitHubSyncStatus.addedPaths.map { it to GitFileStatus.NEW }
        }
    }
    val displayEntries = remember(localEntries, githubEntries) {
        if (localEntries.isNotEmpty()) localEntries.map { it.key to it.value } else githubEntries
    }

    var selectedPaths by remember(displayEntries) {
        mutableStateOf(displayEntries.map { it.first }.toSet())
    }
    val expandedDiffs = remember { mutableStateMapOf<String, String>() }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ide.panelBg)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = ide.accentTextLight, modifier = Modifier.size(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        !gitBranch.isNullOrBlank() -> "Branch: $gitBranch · ${displayEntries.size} change(s)"
                        githubSynced -> "GitHub: ${gitHubSyncStatus?.owner}/${gitHubSyncStatus?.repo} (${gitHubSyncStatus?.branch})"
                        else -> "No local .git or linked GitHub repo"
                    },
                    style = IdeTypography.tabs.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                    color = ide.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (githubSynced && !gitHubSyncStatus?.summary.isNullOrBlank()) {
                    Text(
                        text = gitHubSyncStatus?.summary.orEmpty(),
                        style = IdeTypography.statusBar,
                        color = ide.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (isBusy) {
                CircularProgressIndicator(strokeWidth = 1.8.dp, color = ide.accentTextLight, modifier = Modifier.size(15.dp))
            } else {
                IconButton(
                    onClick = onRefreshGit,
                    modifier = Modifier
                        .size(28.dp)
                        .testTag("git_refresh_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh git status", tint = ide.muted, modifier = Modifier.size(15.dp))
                }
            }
            TextButton(
                onClick = onOpenGitHub,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier
                    .height(28.dp)
                    .testTag("git_open_github_button")
            ) {
                Text("GitHub", style = IdeTypography.statusBar, color = ide.accentTextLight)
            }
        }
        HorizontalDivider(thickness = 1.dp, color = ide.border)

        if (displayEntries.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (isGitRepo || githubSynced) "Working tree clean." else "No changed files detected.",
                    style = IdeTypography.tabs.copy(fontSize = 12.sp),
                    color = ide.muted
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onOpenGitHub) {
                        Text("Open GitHub Sync", color = ide.accentTextLight, fontSize = 11.5.sp)
                    }
                }
            }
        } else {
            val allSelected = displayEntries.all { it.first in selectedPaths }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ide.panelBg.copy(alpha = 0.5f))
                    .padding(horizontal = 10.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${selectedPaths.size} of ${displayEntries.size} selected",
                    style = IdeTypography.statusBar,
                    color = ide.muted
                )
                TextButton(
                    onClick = {
                        selectedPaths = if (allSelected) emptySet() else displayEntries.map { it.first }.toSet()
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(22.dp)
                ) {
                    Text(
                        text = if (allSelected) "Clear all" else "Select all",
                        style = IdeTypography.statusBar,
                        color = ide.accentTextLight
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(displayEntries, key = { it.first }) { (path, status) ->
                    val statusLetter = if (status == GitFileStatus.NEW) "A" else "M"
                    val statusColor = if (status == GitFileStatus.NEW) ide.gitAdded else ide.gitModified
                    val isChecked = path in selectedPaths
                    val inlineDiffText = expandedDiffs[path]

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onOpenFile(path) }
                                .padding(horizontal = 4.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    selectedPaths = if (checked) selectedPaths + path else selectedPaths - path
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = ide.accent,
                                    uncheckedColor = ide.muted,
                                    checkmarkColor = Color.White
                                ),
                                modifier = Modifier.size(26.dp)
                            )
                            IconButton(
                                onClick = {
                                    if (inlineDiffText != null) {
                                        expandedDiffs.remove(path)
                                    } else if (onLoadInlineDiff != null) {
                                        expandedDiffs[path] = "Loading diff…"
                                        scope.launch {
                                            expandedDiffs[path] = onLoadInlineDiff(path)
                                                .ifBlank { "No textual changes" }
                                        }
                                    } else {
                                        onViewDiff(path)
                                    }
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = if (inlineDiffText != null) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                                    contentDescription = "Toggle inline diff for $path",
                                    tint = ide.muted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            FileTypeIcon(name = path.substringAfterLast('/'), size = 15.dp)
                            Text(
                                text = path,
                                style = AtonMonoTypography.small.copy(fontSize = 11.5.sp),
                                color = ide.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = statusLetter,
                                style = AtonMonoTypography.small.copy(fontWeight = FontWeight.Bold),
                                color = statusColor
                            )
                            IconButton(
                                onClick = { onViewDiff(path) },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CompareArrows,
                                    contentDescription = "View diff dialog for $path",
                                    tint = ide.accentTextLight,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            IconButton(
                                onClick = { onAskAtonAboutFile(path) },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = "Ask ATON about $path",
                                    tint = ide.muted,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }

                        if (inlineDiffText != null) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = ide.panelBg,
                                border = BorderStroke(1.dp, ide.border),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 32.dp, end = 6.dp, bottom = 6.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    inlineDiffText.lineSequence().take(80).forEach { diffLine ->
                                        val color = when {
                                            diffLine.startsWith("+") && !diffLine.startsWith("+++") -> ide.gitAdded
                                            diffLine.startsWith("-") && !diffLine.startsWith("---") -> ide.error
                                            diffLine.startsWith("@@") -> ide.accentTextLight
                                            else -> ide.muted
                                        }
                                        Text(
                                            text = diffLine,
                                            style = AtonMonoTypography.small.copy(fontSize = 10.5.sp, lineHeight = 14.sp),
                                            color = color
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Commit / Push bar (local git CLI commits return in STEP 8)
        val canGitHubPush = githubSynced
        if (canGitHubPush) {
            HorizontalDivider(thickness = 1.dp, color = ide.border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ide.panelBg)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(ide.editorBg)
                        .border(1.dp, ide.border, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    BasicTextField(
                        value = commitMessageDraft,
                        onValueChange = onCommitMessageChange,
                        singleLine = true,
                        textStyle = IdeTypography.tabs.copy(fontSize = 11.5.sp, color = ide.text),
                        cursorBrush = SolidColor(ide.accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("git_commit_message_input"),
                        decorationBox = { inner ->
                            if (commitMessageDraft.isEmpty()) {
                                Text("Commit message…", style = IdeTypography.tabs.copy(fontSize = 11.5.sp), color = ide.muted)
                            }
                            inner()
                        }
                    )
                }
                Button(
                    onClick = { onCommitAndPush(commitMessageDraft, selectedPaths) },
                    enabled = commitMessageDraft.isNotBlank() && !isBusy,
                    shape = RoundedCornerShape(6.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ide.ok, contentColor = Color.White),
                    modifier = Modifier
                        .height(30.dp)
                        .testTag("git_github_push_button")
                ) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Commit & Push", fontSize = 11.sp)
                }
            }
        } else if (isGitRepo) {
            HorizontalDivider(thickness = 1.dp, color = ide.border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ide.panelBg)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Install git in the device shell to commit locally, or use Commit & Push for GitHub.",
                    style = IdeTypography.statusBar,
                    color = ide.muted,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
