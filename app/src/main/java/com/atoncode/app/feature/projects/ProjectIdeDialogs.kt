package com.atoncode.app.feature.projects

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.files.ProjectSearchEngine
import com.atoncode.app.core.files.ProjectSearchFileResult
import com.atoncode.app.core.ui.components.EmptyState
import com.atoncode.app.core.ui.components.FileTypeIcon
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.IdeColors
import com.atoncode.app.core.ui.theme.IdeDimensions
import com.atoncode.app.core.ui.theme.IdeTypography
import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.feature.editor.CodeDiffDialog
import com.atoncode.app.feature.editor.LocalHistorySnapshot
import com.atoncode.app.feature.editor.OutlineSymbol
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SearchEverywhereScope(val label: String) {
    ALL("All"),
    FILES("Files"),
    SYMBOLS("Symbols"),
    ACTIONS("Actions"),
    TEXT("Text")
}

data class SearchEverywhereAction(
    val id: String,
    val label: String,
    val subtitle: String,
    val onExecute: () -> Unit
)

@Composable
fun SearchEverywhereDialog(
    query: String,
    results: List<FileNode>,
    openSymbols: List<Pair<String, OutlineSymbol>> = emptyList(),
    actions: List<SearchEverywhereAction> = emptyList(),
    textResults: List<ProjectSearchFileResult> = emptyList(),
    isSearchingText: Boolean = false,
    onQueryChange: (String) -> Unit,
    onSearchText: (String) -> Unit = {},
    onSelectFile: (FileNode) -> Unit,
    onSelectLine: (relativePath: String, lineNumber: Int) -> Unit = { _, _ -> },
    initialScope: SearchEverywhereScope = SearchEverywhereScope.ALL,
    onDismiss: () -> Unit
) {
    var localQuery by remember { mutableStateOf(query) }
    var scope by remember(initialScope) { mutableStateOf(initialScope) }

    LaunchedEffect(localQuery, scope) {
        delay(150)
        onQueryChange(localQuery)
        if (scope == SearchEverywhereScope.ALL || scope == SearchEverywhereScope.TEXT) {
            onSearchText(localQuery)
        }
    }

    val trimmedQ = localQuery.trim()
    val filteredSymbols = remember(openSymbols, trimmedQ) {
        val base = if (trimmedQ.isEmpty()) openSymbols
        else openSymbols.filter { (path, sym) ->
            sym.name.contains(trimmedQ, ignoreCase = true) ||
                path.contains(trimmedQ, ignoreCase = true)
        }
        base.take(30)
    }
    val filteredActions = remember(actions, trimmedQ) {
        val base = if (trimmedQ.isEmpty()) actions
        else actions.filter {
            it.label.contains(trimmedQ, ignoreCase = true) ||
                it.subtitle.contains(trimmedQ, ignoreCase = true)
        }
        base.take(20)
    }

    val showFiles = scope == SearchEverywhereScope.ALL || scope == SearchEverywhereScope.FILES
    val showSymbols = scope == SearchEverywhereScope.ALL || scope == SearchEverywhereScope.SYMBOLS
    val showActions = scope == SearchEverywhereScope.ALL || scope == SearchEverywhereScope.ACTIONS
    val showText = scope == SearchEverywhereScope.ALL || scope == SearchEverywhereScope.TEXT

    val ide = IdeColors.current()
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = ide.text,
        unfocusedTextColor = ide.text,
        cursorColor = ide.accent,
        focusedBorderColor = ide.accent,
        unfocusedBorderColor = ide.border,
        focusedLeadingIconColor = ide.accentTextLight,
        unfocusedLeadingIconColor = ide.muted,
        focusedPlaceholderColor = ide.muted,
        unfocusedPlaceholderColor = ide.muted
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(IdeDimensions.SheetCorner),
        containerColor = ide.popupBg,
        titleContentColor = ide.text,
        textContentColor = ide.text,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.TravelExplore, contentDescription = null, tint = ide.accentTextLight)
                Text("Search everywhere", style = IdeTypography.toolbarTitle, color = ide.text)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = localQuery,
                    onValueChange = { localQuery = it },
                    placeholder = { Text("Files, symbols, actions, text…", style = IdeTypography.tabs) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    textStyle = IdeTypography.tabs,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_everywhere_input")
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SearchEverywhereScope.entries.forEach { tab ->
                        FilterChip(
                            selected = scope == tab,
                            onClick = { scope = tab },
                            label = { Text(tab.label, style = IdeTypography.statusBar) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ide.selection,
                                selectedLabelColor = ide.accentTextLight,
                                labelColor = ide.muted
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = scope == tab,
                                borderColor = ide.border,
                                selectedBorderColor = ide.accent
                            )
                        )
                    }
                }
                if (isSearchingText && showText) {
                    LinearProgressIndicator(
                        color = ide.accent,
                        trackColor = ide.border,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                val hasAnyResult =
                    (showFiles && results.isNotEmpty()) ||
                        (showSymbols && filteredSymbols.isNotEmpty()) ||
                        (showActions && filteredActions.isNotEmpty()) ||
                        (showText && textResults.isNotEmpty())

                if (!hasAnyResult) {
                    Text(
                        text = if (trimmedQ.isBlank()) "Start typing to search files, symbols, actions, or project text."
                        else "No matches for \"$trimmedQ\".",
                        style = IdeTypography.tabs,
                        color = ide.muted
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (showFiles && results.isNotEmpty()) {
                            item(key = "__hdr_files") {
                                Text(
                                    text = "Files",
                                    style = IdeTypography.statusBar,
                                    color = ide.muted,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                            items(results.take(if (scope == SearchEverywhereScope.ALL) 10 else 40), key = { "file_${it.relativePath}" }) { node ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            onSelectFile(node)
                                            onDismiss()
                                        },
                                    shape = RoundedCornerShape(8.dp),
                                    color = ide.editorBg,
                                    border = BorderStroke(1.dp, ide.border.copy(alpha = 0.6f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        FileTypeIcon(fileNode = node, size = 18.dp)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = node.name,
                                                style = IdeTypography.tree,
                                                color = ide.text,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = node.relativePath,
                                                style = AtonMonoTypography.small,
                                                color = ide.muted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (showSymbols && filteredSymbols.isNotEmpty()) {
                            item(key = "__hdr_symbols") {
                                Text(
                                    text = "Symbols in open files",
                                    style = IdeTypography.statusBar,
                                    color = ide.muted,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                            items(
                                filteredSymbols.take(if (scope == SearchEverywhereScope.ALL) 8 else 30),
                                key = { (path, sym) -> "sym_${path}_${sym.lineNumber}_${sym.name}" }
                            ) { (path, sym) ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            onSelectLine(path, sym.lineNumber)
                                            onDismiss()
                                        },
                                    shape = RoundedCornerShape(8.dp),
                                    color = ide.editorBg,
                                    border = BorderStroke(1.dp, ide.border.copy(alpha = 0.6f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        StatusChip(text = sym.kind, tone = StatusChipTone.INFO)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = sym.name,
                                                style = AtonMonoTypography.small.copy(fontWeight = FontWeight.Medium),
                                                color = ide.text,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "$path · Ln ${sym.lineNumber}",
                                                style = IdeTypography.statusBar,
                                                color = ide.muted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (showActions && filteredActions.isNotEmpty()) {
                            item(key = "__hdr_actions") {
                                Text(
                                    text = "Actions",
                                    style = IdeTypography.statusBar,
                                    color = ide.muted,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                            items(
                                filteredActions.take(if (scope == SearchEverywhereScope.ALL) 6 else 20),
                                key = { "act_${it.id}" }
                            ) { action ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            onDismiss()
                                            action.onExecute()
                                        },
                                    shape = RoundedCornerShape(8.dp),
                                    color = ide.editorBg,
                                    border = BorderStroke(1.dp, ide.border.copy(alpha = 0.6f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Bolt,
                                            contentDescription = null,
                                            tint = ide.accentTextLight,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = action.label,
                                                style = IdeTypography.tabs.copy(fontWeight = FontWeight.Medium),
                                                color = ide.text,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = action.subtitle,
                                                style = IdeTypography.statusBar,
                                                color = ide.muted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (showText && textResults.isNotEmpty()) {
                            item(key = "__hdr_text") {
                                Text(
                                    text = "Project text",
                                    style = IdeTypography.statusBar,
                                    color = ide.muted,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                            val flatHits = textResults.flatMap { fileRes ->
                                fileRes.matches.take(3).map { m -> fileRes to m }
                            }.take(if (scope == SearchEverywhereScope.ALL) 10 else 40)
                            items(
                                flatHits,
                                key = { (f, m) -> "txt_${f.relativePath}_${m.lineNumber}_${m.matchStartCol}" }
                            ) { (fileRes, match) ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            onSelectLine(fileRes.relativePath, match.lineNumber)
                                            onDismiss()
                                        },
                                    shape = RoundedCornerShape(8.dp),
                                    color = ide.editorBg,
                                    border = BorderStroke(1.dp, ide.border.copy(alpha = 0.6f))
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            FileTypeIcon(name = fileRes.fileName, size = 14.dp)
                                            Text(
                                                text = "${fileRes.relativePath}:${match.lineNumber}",
                                                style = IdeTypography.statusBar.copy(fontWeight = FontWeight.SemiBold),
                                                color = ide.accentTextLight,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = match.lineText,
                                            style = AtonMonoTypography.small,
                                            color = ide.text,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = ide.muted) }
        }
    )
}

@Composable
private fun buildHighlightedSnippet(
    lineText: String,
    query: String,
    matchCase: Boolean,
    wholeWord: Boolean,
    isRegex: Boolean
): AnnotatedString {
    val highlightBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val highlightFg = MaterialTheme.colorScheme.primary
    if (query.isEmpty() || lineText.isEmpty()) return AnnotatedString(lineText)
    val ranges = ProjectSearchEngine.findAllInText(
        text = lineText,
        query = query,
        matchCase = matchCase,
        wholeWord = wholeWord,
        isRegex = isRegex,
        maxMatches = 20
    ).matches
    if (ranges.isEmpty()) return AnnotatedString(lineText)
    return buildAnnotatedString {
        append(lineText)
        for (r in ranges) {
            val start = r.first.coerceIn(0, lineText.length)
            val end = (r.last + 1).coerceIn(start, lineText.length)
            if (start < end) {
                addStyle(
                    SpanStyle(
                        background = highlightBg,
                        color = highlightFg,
                        fontWeight = FontWeight.SemiBold
                    ),
                    start,
                    end
                )
            }
        }
    }
}

@Composable
fun FindReplaceInFilesDialog(
    initialReplaceMode: Boolean,
    query: String,
    replaceText: String,
    fileFilterGlobs: String,
    matchCase: Boolean,
    wholeWord: Boolean,
    isRegex: Boolean,
    isSearching: Boolean,
    scannedCount: Int,
    results: List<ProjectSearchFileResult>,
    skippedIgnoredCount: Int = 0,
    errorMessage: String?,
    onQueryChange: (String) -> Unit,
    onReplaceTextChange: (String) -> Unit,
    onFileFilterChange: (String) -> Unit,
    onToggleMatchCase: () -> Unit,
    onToggleWholeWord: () -> Unit,
    onToggleRegex: () -> Unit,
    onRunSearch: () -> Unit,
    onReplaceInFiles: (targetPaths: List<String>) -> Unit,
    onOpenMatch: (relativePath: String, lineNumber: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val ide = IdeColors.current()
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = ide.text,
        unfocusedTextColor = ide.text,
        cursorColor = ide.accent,
        focusedBorderColor = ide.accent,
        unfocusedBorderColor = ide.border,
        focusedPlaceholderColor = ide.muted,
        unfocusedPlaceholderColor = ide.muted
    )
    var replaceMode by remember(initialReplaceMode) { mutableStateOf(initialReplaceMode) }
    var showConfirmReplaceAll by remember { mutableStateOf(false) }
    var expandedFiles by remember(results) {
        mutableStateOf(results.take(6).map { it.relativePath }.toSet())
    }

    val totalMatches = remember(results) { results.sumOf { it.matches.size } }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(IdeDimensions.SheetCorner),
        containerColor = ide.popupBg,
        titleContentColor = ide.text,
        textContentColor = ide.text,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        if (replaceMode) Icons.Rounded.FindReplace else Icons.Rounded.Search,
                        contentDescription = null,
                        tint = ide.accentTextLight
                    )
                    Text(
                        if (replaceMode) "Replace in files" else "Find in files",
                        style = IdeTypography.toolbarTitle,
                        color = ide.text
                    )
                }
                TextButton(onClick = { replaceMode = !replaceMode }) {
                    Text(if (replaceMode) "Find only" else "Replace", color = ide.accentTextLight)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Search text or pattern…", style = IdeTypography.tabs) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    textStyle = IdeTypography.tabs,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("find_in_files_query")
                )
                if (replaceMode) {
                    OutlinedTextField(
                        value = replaceText,
                        onValueChange = onReplaceTextChange,
                        placeholder = { Text("Replace with…", style = IdeTypography.tabs) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        textStyle = IdeTypography.tabs,
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("replace_in_files_input")
                    )
                }
                OutlinedTextField(
                    value = fileFilterGlobs,
                    onValueChange = onFileFilterChange,
                    placeholder = { Text("File mask (e.g. *.kt, *.xml) — optional", style = IdeTypography.tabs) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    textStyle = AtonMonoTypography.small,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = matchCase,
                        onClick = onToggleMatchCase,
                        label = { Text("Aa", style = AtonMonoTypography.small) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ide.selection,
                            selectedLabelColor = ide.accentTextLight,
                            labelColor = ide.muted
                        )
                    )
                    FilterChip(
                        selected = wholeWord,
                        onClick = onToggleWholeWord,
                        label = { Text("\\b", style = AtonMonoTypography.small) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ide.selection,
                            selectedLabelColor = ide.accentTextLight,
                            labelColor = ide.muted
                        )
                    )
                    FilterChip(
                        selected = isRegex,
                        onClick = onToggleRegex,
                        label = { Text(".*", style = AtonMonoTypography.small) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ide.selection,
                            selectedLabelColor = ide.accentTextLight,
                            labelColor = ide.muted
                        )
                    )
                    Spacer(modifier = Modifier.weight(1f, fill = false))
                    Button(
                        onClick = onRunSearch,
                        enabled = query.isNotEmpty() && !isSearching,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ide.accent, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Find")
                    }
                }
                if (isSearching) {
                    LinearProgressIndicator(
                        color = ide.accent,
                        trackColor = ide.border,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Scanning project ($scannedCount files)…",
                        style = IdeTypography.statusBar,
                        color = ide.muted
                    )
                }
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = IdeTypography.statusBar,
                        color = ide.error
                    )
                } else if (!isSearching && (results.isNotEmpty() || skippedIgnoredCount > 0)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            if (results.isNotEmpty()) {
                                Text(
                                    text = "$totalMatches match(es) in ${results.size} file(s)",
                                    style = IdeTypography.statusBar,
                                    color = ide.accentTextLight
                                )
                            }
                            if (skippedIgnoredCount > 0) {
                                Text(
                                    text = "Skipped $skippedIgnoredCount ignored folder(s)",
                                    style = IdeTypography.statusBar,
                                    color = ide.muted
                                )
                            }
                        }
                        if (replaceMode && results.isNotEmpty()) {
                            TextButton(onClick = { showConfirmReplaceAll = true }) {
                                Text("Replace all ($totalMatches)", color = ide.accentTextLight)
                            }
                        }
                    }
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(results, key = { it.relativePath }) { fileRes ->
                        val isExpanded = fileRes.relativePath in expandedFiles
                        val ext = fileRes.fileName.substringAfterLast('.', "")
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = ide.editorBg,
                            border = BorderStroke(1.dp, ide.border.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable {
                                            expandedFiles = if (isExpanded) {
                                                expandedFiles - fileRes.relativePath
                                            } else {
                                                expandedFiles + fileRes.relativePath
                                            }
                                        }
                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = if (isExpanded) "Collapse file matches" else "Expand file matches",
                                        tint = ide.muted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    FileTypeIcon(
                                        name = fileRes.fileName,
                                        extension = ext,
                                        size = 16.dp
                                    )
                                    Text(
                                        text = fileRes.relativePath,
                                        style = IdeTypography.tabs.copy(fontWeight = FontWeight.SemiBold),
                                        color = ide.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    StatusChip(
                                        text = "${fileRes.matches.size}",
                                        tone = StatusChipTone.INFO
                                    )
                                }
                                if (isExpanded) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    fileRes.matches.take(8).forEach { match ->
                                        val highlightedLine = buildHighlightedSnippet(
                                            lineText = match.lineText,
                                            query = query,
                                            matchCase = matchCase,
                                            wholeWord = wholeWord,
                                            isRegex = isRegex
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable {
                                                    onOpenMatch(fileRes.relativePath, match.lineNumber)
                                                    onDismiss()
                                                }
                                                .padding(horizontal = 6.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${match.lineNumber}:",
                                                style = AtonMonoTypography.small,
                                                color = ide.muted
                                            )
                                            Text(
                                                text = highlightedLine,
                                                style = AtonMonoTypography.small,
                                                color = ide.text,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = ide.muted) }
        }
    )

    if (showConfirmReplaceAll) {
        AlertDialog(
            onDismissRequest = { showConfirmReplaceAll = false },
            shape = RoundedCornerShape(IdeDimensions.SheetCorner),
            containerColor = ide.popupBg,
            title = { Text("Replace in ${results.size} file(s)?", style = IdeTypography.toolbarTitle, color = ide.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Replace $totalMatches occurrence(s) across ${results.size} file(s). Backups will be saved to Local History.",
                        style = IdeTypography.tabs,
                        color = ide.muted
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ide.editorBg,
                        border = BorderStroke(1.dp, ide.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "- $query",
                                style = AtonMonoTypography.small,
                                color = ide.error,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "+ $replaceText",
                                style = AtonMonoTypography.small,
                                color = ide.ok,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                                color = ide.border
                            )
                            results.take(6).forEach { fileRes ->
                                Text(
                                    text = "• ${fileRes.relativePath} (${fileRes.matches.size})",
                                    style = AtonMonoTypography.small,
                                    color = ide.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (results.size > 6) {
                                Text(
                                    text = "…and ${results.size - 6} more file(s)",
                                    style = IdeTypography.statusBar,
                                    color = ide.muted
                                )
                            }
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmReplaceAll = false }) { Text("Cancel", color = ide.muted) }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmReplaceAll = false
                        onReplaceInFiles(results.map { it.relativePath })
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ide.accent, contentColor = Color.White)
                ) { Text("Replace all") }
            }
        )
    }
}

@Composable
fun GoToLineDialog(
    maxLine: Int,
    currentLine: Int,
    onJumpToLine: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val ide = IdeColors.current()
    var input by remember(currentLine) { mutableStateOf(currentLine.toString()) }
    val parsed = input.trim().toIntOrNull()
    val valid = parsed != null && parsed in 1..maxLine.coerceAtLeast(1)

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(IdeDimensions.SheetCorner),
        containerColor = ide.popupBg,
        title = { Text("Go to line", style = IdeTypography.toolbarTitle, color = ide.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Enter a line number between 1 and ${maxLine.coerceAtLeast(1)}.",
                    style = IdeTypography.tabs,
                    color = ide.muted
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { raw -> input = raw.filter { it.isDigit() } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = input.isNotEmpty() && !valid,
                    shape = RoundedCornerShape(10.dp),
                    textStyle = AtonMonoTypography.body,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = ide.text,
                        unfocusedTextColor = ide.text,
                        cursorColor = ide.accent,
                        focusedBorderColor = ide.accent,
                        unfocusedBorderColor = ide.border,
                        errorBorderColor = ide.error
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("goto_line_input")
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = ide.muted) }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (valid && parsed != null) {
                        onJumpToLine(parsed)
                        onDismiss()
                    }
                },
                enabled = valid,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ide.accent, contentColor = Color.White)
            ) { Text("Go") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodeStructureBottomSheet(
    fileName: String,
    symbols: List<OutlineSymbol>,
    onJumpToLine: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val ide = IdeColors.current()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ide.popupBg,
        contentColor = ide.text,
        shape = RoundedCornerShape(topStart = IdeDimensions.SheetCorner, topEnd = IdeDimensions.SheetCorner)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FileTypeIcon(name = fileName, size = 20.dp)
                Column {
                    Text("Structure", style = IdeTypography.toolbarTitle, color = ide.text)
                    Text(
                        text = "$fileName · ${symbols.size} symbol(s)",
                        style = IdeTypography.statusBar,
                        color = ide.muted
                    )
                }
            }
            HorizontalDivider(color = ide.border)
            if (symbols.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyState(
                        icon = Icons.Rounded.Code,
                        title = "No symbols found",
                        subtitle = "Structure supports Kotlin, Java, Python, JS/TS, HTML, CSS, JSON, and Markdown."
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(symbols, key = { "${it.lineNumber}_${it.name}_${it.kind}" }) { sym ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (sym.depth * 14).dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    onJumpToLine(sym.lineNumber)
                                    onDismiss()
                                },
                            shape = RoundedCornerShape(8.dp),
                            color = ide.editorBg,
                            border = BorderStroke(1.dp, ide.border.copy(alpha = 0.6f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    StatusChip(
                                        text = sym.kind,
                                        tone = StatusChipTone.INFO
                                    )
                                    Text(
                                        text = sym.name,
                                        style = AtonMonoTypography.medium.copy(fontWeight = FontWeight.Medium),
                                        color = ide.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "Ln ${sym.lineNumber}",
                                    style = IdeTypography.statusBar,
                                    color = ide.muted
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalHistoryBottomSheet(
    fileName: String,
    currentContent: String,
    snapshots: List<LocalHistorySnapshot>,
    onLoadSnapshotContent: suspend (LocalHistorySnapshot) -> String?,
    onRestoreContent: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val ide = IdeColors.current()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var diffTargetSnapshot by remember { mutableStateOf<LocalHistorySnapshot?>(null) }
    var diffSnapshotText by remember { mutableStateOf<String?>(null) }
    var restoreConfirmTarget by remember { mutableStateOf<Pair<LocalHistorySnapshot, String>?>(null) }
    val timeFormatter = remember { SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()) }

    diffTargetSnapshot?.let { snap ->
        LaunchedEffect(snap.id) {
            diffSnapshotText = onLoadSnapshotContent(snap)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ide.popupBg,
        contentColor = ide.text,
        shape = RoundedCornerShape(topStart = IdeDimensions.SheetCorner, topEnd = IdeDimensions.SheetCorner)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FileTypeIcon(name = fileName, size = 20.dp)
                Column {
                    Text("Local History", style = IdeTypography.toolbarTitle, color = ide.text)
                    Text(
                        text = "$fileName · ${snapshots.size} saved revision(s)",
                        style = IdeTypography.statusBar,
                        color = ide.muted
                    )
                }
            }
            HorizontalDivider(color = ide.border)
            if (snapshots.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyState(
                        icon = Icons.Rounded.History,
                        title = "No local revisions yet",
                        subtitle = "Snapshots are created automatically whenever you save changes to this file."
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(snapshots, key = { it.id }) { snap ->
                        val rel = DateUtils.getRelativeTimeSpanString(
                            snap.timestampMs,
                            System.currentTimeMillis(),
                            DateUtils.MINUTE_IN_MILLIS
                        ).toString()
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = ide.editorBg,
                            border = BorderStroke(1.dp, ide.border.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = timeFormatter.format(Date(snap.timestampMs)),
                                        style = IdeTypography.tabs.copy(fontWeight = FontWeight.Medium),
                                        color = ide.text
                                    )
                                    Text(
                                        text = "$rel · ${ProjectFileManager.formatFileSize(snap.sizeBytes)}",
                                        style = IdeTypography.statusBar,
                                        color = ide.muted
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    TextButton(onClick = {
                                        diffSnapshotText = null
                                        diffTargetSnapshot = snap
                                    }) {
                                        Icon(Icons.Rounded.Difference, contentDescription = null, tint = ide.accentTextLight, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Diff", color = ide.accentTextLight)
                                    }
                                    TextButton(onClick = {
                                        scope.launch {
                                            val text = onLoadSnapshotContent(snap)
                                            if (text != null) {
                                                restoreConfirmTarget = snap to text
                                            }
                                        }
                                    }) {
                                        Icon(Icons.Rounded.Restore, contentDescription = null, tint = ide.accentTextLight, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Restore", color = ide.accentTextLight)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    diffTargetSnapshot?.let { snap ->
        val snapContent = diffSnapshotText
        if (snapContent != null) {
            CodeDiffDialog(
                title = "Revision ${timeFormatter.format(Date(snap.timestampMs))}",
                filePath = fileName,
                beforeContent = currentContent,
                afterContent = snapContent,
                onDismiss = { diffTargetSnapshot = null }
            )
        }
    }

    restoreConfirmTarget?.let { (snap, snapText) ->
        AlertDialog(
            onDismissRequest = { restoreConfirmTarget = null },
            shape = RoundedCornerShape(IdeDimensions.SheetCorner),
            containerColor = ide.popupBg,
            title = { Text("Restore revision?", style = IdeTypography.toolbarTitle, color = ide.text) },
            text = {
                Text(
                    text = "Replace the current editor contents of $fileName with the revision from ${timeFormatter.format(Date(snap.timestampMs))}?",
                    style = IdeTypography.tabs,
                    color = ide.muted
                )
            },
            dismissButton = {
                TextButton(onClick = { restoreConfirmTarget = null }) { Text("Cancel", color = ide.muted) }
            },
            confirmButton = {
                Button(
                    onClick = {
                        restoreConfirmTarget = null
                        onRestoreContent(snapText)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ide.accent, contentColor = Color.White)
                ) { Text("Restore") }
            }
        )
    }
}
