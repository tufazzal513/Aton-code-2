package com.atoncode.app.feature.projects

import android.text.format.DateUtils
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.files.ProjectLineMatch
import com.atoncode.app.core.files.ProjectSearchEngine
import com.atoncode.app.core.files.ProjectSearchFileResult
import com.atoncode.app.core.ui.components.EmptyState
import com.atoncode.app.core.ui.components.FileTypeIcon
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens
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

enum class FindInFilesScope(val label: String) {
    PROJECT("In Project"),
    DIRECTORY("Directory"),
    OPEN_FILES("Open files")
}

data class SearchEverywhereAction(
    val id: String,
    val label: String,
    val subtitle: String,
    val onExecute: () -> Unit
)

private sealed interface SearchTopHit {
    data class FileHit(val node: FileNode) : SearchTopHit
    data class SymbolHit(val path: String, val symbol: OutlineSymbol) : SearchTopHit
    data class ActionHit(val action: SearchEverywhereAction) : SearchTopHit
}

@Composable
fun SearchEverywhereDialog(
    query: String,
    results: List<FileNode>,
    openSymbols: List<Pair<String, OutlineSymbol>> = emptyList(),
    actions: List<SearchEverywhereAction> = emptyList(),
    textResults: List<ProjectSearchFileResult> = emptyList(),
    isSearchingText: Boolean = false,
    includeIgnored: Boolean = false,
    onToggleIncludeIgnored: () -> Unit = {},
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

    val topHit: SearchTopHit? = remember(
        trimmedQ, scope, results, filteredSymbols, filteredActions
    ) {
        if (trimmedQ.isEmpty()) null
        else {
            val exactOrPrefixFile = if (showFiles) {
                results.firstOrNull {
                    it.name.equals(trimmedQ, ignoreCase = true) ||
                        it.name.startsWith(trimmedQ, ignoreCase = true)
                }
            } else null
            val exactSymbol = if (showSymbols) {
                filteredSymbols.firstOrNull { (_, sym) ->
                    sym.name.equals(trimmedQ, ignoreCase = true) ||
                        sym.name.startsWith(trimmedQ, ignoreCase = true)
                }
            } else null
            val exactAction = if (showActions) {
                filteredActions.firstOrNull {
                    it.label.equals(trimmedQ, ignoreCase = true) ||
                        it.label.startsWith(trimmedQ, ignoreCase = true)
                }
            } else null

            when {
                exactOrPrefixFile != null -> SearchTopHit.FileHit(exactOrPrefixFile)
                exactSymbol != null -> SearchTopHit.SymbolHit(exactSymbol.first, exactSymbol.second)
                exactAction != null -> SearchTopHit.ActionHit(exactAction)
                showFiles && results.isNotEmpty() -> SearchTopHit.FileHit(results.first())
                showSymbols && filteredSymbols.isNotEmpty() -> SearchTopHit.SymbolHit(
                    filteredSymbols.first().first,
                    filteredSymbols.first().second
                )
                showActions && filteredActions.isNotEmpty() -> SearchTopHit.ActionHit(filteredActions.first())
                else -> null
            }
        }
    }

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
                            .heightIn(max = 310.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (topHit != null) {
                            item(key = "__hdr_top_hit") {
                                Text(
                                    text = "Top hit",
                                    style = IdeTypography.statusBar.copy(fontWeight = FontWeight.SemiBold),
                                    color = ide.accentTextLight,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                            item(key = "__top_hit_card") {
                                when (topHit) {
                                    is SearchTopHit.FileHit -> SearchFileResultCard(
                                        node = topHit.node,
                                        query = trimmedQ,
                                        highlightedBorder = true,
                                        onClick = {
                                            onSelectFile(topHit.node)
                                            onDismiss()
                                        }
                                    )
                                    is SearchTopHit.SymbolHit -> SearchSymbolResultCard(
                                        path = topHit.path,
                                        symbol = topHit.symbol,
                                        query = trimmedQ,
                                        highlightedBorder = true,
                                        onClick = {
                                            onSelectLine(topHit.path, topHit.symbol.lineNumber)
                                            onDismiss()
                                        }
                                    )
                                    is SearchTopHit.ActionHit -> SearchActionResultCard(
                                        action = topHit.action,
                                        query = trimmedQ,
                                        highlightedBorder = true,
                                        onClick = {
                                            onDismiss()
                                            topHit.action.onExecute()
                                        }
                                    )
                                }
                            }
                        }

                        val remainingFiles = if (topHit is SearchTopHit.FileHit) {
                            results.filterNot { it.relativePath == topHit.node.relativePath }
                        } else results
                        if (showFiles && remainingFiles.isNotEmpty()) {
                            item(key = "__hdr_files") {
                                Text(
                                    text = if (trimmedQ.isEmpty()) "Recent files" else "Files",
                                    style = IdeTypography.statusBar,
                                    color = ide.muted,
                                    modifier = Modifier.padding(top = if (topHit != null) 6.dp else 2.dp)
                                )
                            }
                            items(remainingFiles.take(if (scope == SearchEverywhereScope.ALL) 10 else 40), key = { "file_${it.relativePath}" }) { node ->
                                SearchFileResultCard(
                                    node = node,
                                    query = trimmedQ,
                                    highlightedBorder = false,
                                    onClick = {
                                        onSelectFile(node)
                                        onDismiss()
                                    }
                                )
                            }
                        }

                        val remainingSymbols = if (topHit is SearchTopHit.SymbolHit) {
                            filteredSymbols.filterNot { (p, s) -> p == topHit.path && s == topHit.symbol }
                        } else filteredSymbols
                        if (showSymbols && remainingSymbols.isNotEmpty()) {
                            item(key = "__hdr_symbols") {
                                Text(
                                    text = "Symbols in open files",
                                    style = IdeTypography.statusBar,
                                    color = ide.muted,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                            items(
                                remainingSymbols.take(if (scope == SearchEverywhereScope.ALL) 8 else 30),
                                key = { (path, sym) -> "sym_${path}_${sym.lineNumber}_${sym.name}" }
                            ) { (path, sym) ->
                                SearchSymbolResultCard(
                                    path = path,
                                    symbol = sym,
                                    query = trimmedQ,
                                    highlightedBorder = false,
                                    onClick = {
                                        onSelectLine(path, sym.lineNumber)
                                        onDismiss()
                                    }
                                )
                            }
                        }

                        val remainingActions = if (topHit is SearchTopHit.ActionHit) {
                            filteredActions.filterNot { it.id == topHit.action.id }
                        } else filteredActions
                        if (showActions && remainingActions.isNotEmpty()) {
                            item(key = "__hdr_actions") {
                                Text(
                                    text = "Actions",
                                    style = IdeTypography.statusBar,
                                    color = ide.muted,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                            items(
                                remainingActions.take(if (scope == SearchEverywhereScope.ALL) 6 else 20),
                                key = { "act_${it.id}" }
                            ) { action ->
                                SearchActionResultCard(
                                    action = action,
                                    query = trimmedQ,
                                    highlightedBorder = false,
                                    onClick = {
                                        onDismiss()
                                        action.onExecute()
                                    }
                                )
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
                                            text = buildHighlightedMatchText(match.lineText, trimmedQ, ide.accentTextLight),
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

                // Footer option: Include ignored files/folders
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onToggleIncludeIgnored() }
                        .padding(horizontal = 2.dp, vertical = 2.dp)
                        .testTag("search_everywhere_include_ignored"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = includeIgnored,
                        onCheckedChange = { onToggleIncludeIgnored() },
                        colors = CheckboxDefaults.colors(
                            checkedColor = ide.accent,
                            uncheckedColor = ide.muted,
                            checkmarkColor = Color.White
                        )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Include ignored files (.git, build, node_modules)",
                        style = IdeTypography.statusBar,
                        color = ide.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = ide.muted) }
        }
    )
}

@Composable
private fun SearchFileResultCard(
    node: FileNode,
    query: String,
    highlightedBorder: Boolean,
    onClick: () -> Unit
) {
    val ide = IdeColors.current()
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (highlightedBorder) ide.selection.copy(alpha = 0.45f) else ide.editorBg,
        border = BorderStroke(1.dp, if (highlightedBorder) ide.accent.copy(alpha = 0.6f) else ide.border.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FileTypeIcon(fileNode = node, size = 18.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = buildHighlightedMatchText(node.name, query, ide.accentTextLight),
                    style = IdeTypography.tree,
                    color = ide.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildHighlightedMatchText(node.relativePath, query, ide.accentTextLight),
                    style = AtonMonoTypography.small,
                    color = ide.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SearchSymbolResultCard(
    path: String,
    symbol: OutlineSymbol,
    query: String,
    highlightedBorder: Boolean,
    onClick: () -> Unit
) {
    val ide = IdeColors.current()
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (highlightedBorder) ide.selection.copy(alpha = 0.45f) else ide.editorBg,
        border = BorderStroke(1.dp, if (highlightedBorder) ide.accent.copy(alpha = 0.6f) else ide.border.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StatusChip(text = symbol.kind, tone = StatusChipTone.INFO)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = buildHighlightedMatchText(symbol.name, query, ide.accentTextLight),
                    style = AtonMonoTypography.small.copy(fontWeight = FontWeight.Medium),
                    color = ide.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$path · Ln ${symbol.lineNumber}",
                    style = IdeTypography.statusBar,
                    color = ide.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SearchActionResultCard(
    action: SearchEverywhereAction,
    query: String,
    highlightedBorder: Boolean,
    onClick: () -> Unit
) {
    val ide = IdeColors.current()
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (highlightedBorder) ide.selection.copy(alpha = 0.45f) else ide.editorBg,
        border = BorderStroke(1.dp, if (highlightedBorder) ide.accent.copy(alpha = 0.6f) else ide.border.copy(alpha = 0.6f))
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
                    text = buildHighlightedMatchText(action.label, query, ide.accentTextLight),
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

internal fun buildHighlightedMatchText(
    text: String,
    query: String,
    highlightColor: Color
): AnnotatedString {
    val cleanQuery = query.trim()
    if (cleanQuery.isEmpty() || text.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        val style = SpanStyle(
            color = highlightColor,
            fontWeight = FontWeight.SemiBold,
            background = highlightColor.copy(alpha = 0.16f)
        )
        val directIdx = text.indexOf(cleanQuery, ignoreCase = true)
        if (directIdx >= 0) {
            addStyle(style, directIdx, (directIdx + cleanQuery.length).coerceAtMost(text.length))
        } else {
            // Subsequence fuzzy character highlight (e.g. "pvm" -> "ProjectsViewModel")
            var qi = 0
            var ti = 0
            val matchedIndices = ArrayList<Int>()
            while (qi < cleanQuery.length && ti < text.length) {
                if (cleanQuery[qi].equals(text[ti], ignoreCase = true)) {
                    matchedIndices.add(ti)
                    qi++
                }
                ti++
            }
            if (qi == cleanQuery.length) {
                matchedIndices.forEach { idx ->
                    addStyle(style, idx, idx + 1)
                }
            }
        }
    }
}

@Composable
private fun buildHighlightedSnippet(
    lineText: String,
    query: String,
    matchCase: Boolean,
    wholeWord: Boolean,
    isRegex: Boolean
): AnnotatedString {
    val themeTokens = LocalAtonTokens.current
    val highlightBg = themeTokens.accent.primary.copy(alpha = 0.22f)
    val highlightFg = themeTokens.accent.primary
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
    scope: FindInFilesScope = FindInFilesScope.PROJECT,
    directoryScopePath: String = "",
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
    onScopeChange: (FindInFilesScope) -> Unit = {},
    onDirectoryScopeChange: (String) -> Unit = {},
    onToggleMatchCase: () -> Unit,
    onToggleWholeWord: () -> Unit,
    onToggleRegex: () -> Unit,
    onRunSearch: () -> Unit,
    onReplaceInFiles: (targetPaths: List<String>) -> Unit,
    onLoadContextLines: (suspend (relativePath: String, centerLine: Int) -> List<Pair<Int, String>>)? = null,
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
    var selectedPreviewMatch by remember(results) {
        mutableStateOf(
            results.firstOrNull()?.let { f ->
                f.matches.firstOrNull()?.let { m -> f.relativePath to m }
            }
        )
    }
    var previewLines by remember(selectedPreviewMatch) {
        mutableStateOf<List<Pair<Int, String>>>(emptyList())
    }

    LaunchedEffect(selectedPreviewMatch, onLoadContextLines) {
        val target = selectedPreviewMatch
        if (target != null && onLoadContextLines != null) {
            previewLines = onLoadContextLines(target.first, target.second.lineNumber)
        } else {
            previewLines = emptyList()
        }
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
                // Scope chips: In Project | Directory | Open files
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FindInFilesScope.entries.forEach { s ->
                        FilterChip(
                            selected = scope == s,
                            onClick = { onScopeChange(s) },
                            label = { Text(s.label, style = IdeTypography.statusBar) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ide.selection,
                                selectedLabelColor = ide.accentTextLight,
                                labelColor = ide.muted
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = scope == s,
                                borderColor = ide.border,
                                selectedBorderColor = ide.accent
                            ),
                            modifier = Modifier.testTag("find_scope_${s.name}")
                        )
                    }
                }
                if (scope == FindInFilesScope.DIRECTORY) {
                    OutlinedTextField(
                        value = directoryScopePath,
                        onValueChange = onDirectoryScopeChange,
                        placeholder = { Text("Folder path (e.g. src/components)…", style = IdeTypography.tabs) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        textStyle = AtonMonoTypography.small,
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("find_in_files_dir_input")
                    )
                }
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
                        text = "Scanning (${scannedCount} files)…",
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
                        .heightIn(max = if (previewLines.isNotEmpty()) 195.dp else 260.dp),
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
                                        val isPreviewSelected = selectedPreviewMatch?.first == fileRes.relativePath &&
                                            selectedPreviewMatch?.second?.lineNumber == match.lineNumber &&
                                            selectedPreviewMatch?.second?.matchStartCol == match.matchStartCol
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
                                                .background(if (isPreviewSelected) ide.selection else Color.Transparent)
                                                .clickable {
                                                    if (onLoadContextLines != null && !isPreviewSelected) {
                                                        selectedPreviewMatch = fileRes.relativePath to match
                                                    } else {
                                                        onOpenMatch(fileRes.relativePath, match.lineNumber)
                                                        onDismiss()
                                                    }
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
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                // ±2 line context preview pane
                val activePreview = selectedPreviewMatch
                if (activePreview != null && previewLines.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ide.editorBg,
                        border = BorderStroke(1.dp, ide.border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onOpenMatch(activePreview.first, activePreview.second.lineNumber)
                                onDismiss()
                            }
                            .testTag("find_in_files_preview_pane")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${activePreview.first}:${activePreview.second.lineNumber}",
                                    style = IdeTypography.statusBar.copy(fontWeight = FontWeight.SemiBold),
                                    color = ide.accentTextLight,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = "Open",
                                        style = IdeTypography.statusBar,
                                        color = ide.accentTextLight
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = "Open match",
                                        tint = ide.accentTextLight,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                            HorizontalDivider(color = ide.border.copy(alpha = 0.6f))
                            previewLines.forEach { (ln, codeLine) ->
                                val isMatchLine = ln == activePreview.second.lineNumber
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (isMatchLine) ide.currentLine else Color.Transparent)
                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = ln.toString().padStart(3),
                                        style = AtonMonoTypography.small.copy(fontSize = 10.sp),
                                        color = if (isMatchLine) ide.accentTextLight else ide.muted
                                    )
                                    Text(
                                        text = if (isMatchLine) {
                                            buildHighlightedSnippet(
                                                lineText = codeLine,
                                                query = query,
                                                matchCase = matchCase,
                                                wholeWord = wholeWord,
                                                isRegex = isRegex
                                            )
                                        } else {
                                            AnnotatedString(codeLine)
                                        },
                                        style = AtonMonoTypography.small.copy(fontSize = 10.5.sp),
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
    var filterQuery by remember { mutableStateOf("") }
    var sortAlphabetical by remember { mutableStateOf(false) }
    var collapseChildren by remember { mutableStateOf(false) }

    val displayedSymbols = remember(symbols, filterQuery, sortAlphabetical, collapseChildren) {
        val cleanQ = filterQuery.trim()
        val afterCollapse = if (collapseChildren) symbols.filter { it.depth == 0 } else symbols
        val afterFilter = if (cleanQ.isEmpty()) afterCollapse
        else afterCollapse.filter {
            it.name.contains(cleanQ, ignoreCase = true) || it.kind.contains(cleanQ, ignoreCase = true)
        }
        if (sortAlphabetical) afterFilter.sortedBy { it.name.lowercase() } else afterFilter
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
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    FileTypeIcon(name = fileName, size = 20.dp)
                    Column {
                        Text("Structure", style = IdeTypography.toolbarTitle, color = ide.text)
                        Text(
                            text = "$fileName · ${displayedSymbols.size}/${symbols.size} symbol(s)",
                            style = IdeTypography.statusBar,
                            color = ide.muted
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = sortAlphabetical,
                        onClick = { sortAlphabetical = !sortAlphabetical },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.SortByAlpha,
                                contentDescription = "Sort alphabetically",
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        label = { Text(if (sortAlphabetical) "A–Z" else "Order", style = IdeTypography.statusBar) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ide.selection,
                            selectedLabelColor = ide.accentTextLight,
                            labelColor = ide.muted
                        ),
                        modifier = Modifier.testTag("structure_sort_chip")
                    )
                    FilterChip(
                        selected = collapseChildren,
                        onClick = { collapseChildren = !collapseChildren },
                        leadingIcon = {
                            Icon(
                                imageVector = if (collapseChildren) Icons.Rounded.UnfoldMore else Icons.Rounded.UnfoldLess,
                                contentDescription = "Toggle top-level symbols only",
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        label = { Text(if (collapseChildren) "Top" else "All", style = IdeTypography.statusBar) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ide.selection,
                            selectedLabelColor = ide.accentTextLight,
                            labelColor = ide.muted
                        ),
                        modifier = Modifier.testTag("structure_collapse_chip")
                    )
                }
            }
            if (symbols.isNotEmpty()) {
                OutlinedTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    placeholder = { Text("Filter symbols…", style = IdeTypography.tabs) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    textStyle = IdeTypography.tabs,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = ide.text,
                        unfocusedTextColor = ide.text,
                        cursorColor = ide.accent,
                        focusedBorderColor = ide.accent,
                        unfocusedBorderColor = ide.border,
                        focusedLeadingIconColor = ide.accentTextLight,
                        unfocusedLeadingIconColor = ide.muted,
                        focusedPlaceholderColor = ide.muted,
                        unfocusedPlaceholderColor = ide.muted
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("structure_filter_input")
                )
            }
            HorizontalDivider(color = ide.border)
            if (displayedSymbols.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyState(
                        icon = Icons.Rounded.Code,
                        title = if (symbols.isEmpty()) "No symbols found" else "No matching symbols",
                        subtitle = if (symbols.isEmpty()) {
                            "Structure supports Kotlin, Java, Python, JS/TS, HTML, CSS, JSON, and Markdown."
                        } else {
                            "Clear the filter or expand nested children."
                        }
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(displayedSymbols, key = { "${it.lineNumber}_${it.name}_${it.kind}" }) { sym ->
                        val kindBadgeColor = when (sym.kind.lowercase()) {
                            "class", "interface", "object", "type", "tag" -> ide.warning
                            "fun", "fn", "function", "def", "method", "call" -> ide.accentTextLight
                            "val", "var", "const", "let", "key", "prop", "field" -> ide.symbolBadge
                            else -> ide.ok
                        }
                        val badgeChar = sym.kind.trim().firstOrNull()?.uppercase() ?: "S"
                        val startIndentDp = if (sortAlphabetical || collapseChildren) 0.dp else (sym.depth * 14).dp
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = startIndentDp)
                                .minimumInteractiveComponentSize()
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
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(kindBadgeColor.copy(alpha = 0.22f))
                                    ) {
                                        Text(
                                            text = badgeChar,
                                            fontSize = 10.sp,
                                            lineHeight = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = kindBadgeColor
                                        )
                                    }
                                    Text(
                                        text = buildHighlightedMatchText(sym.name, filterQuery, ide.accentTextLight),
                                        style = AtonMonoTypography.medium.copy(fontWeight = FontWeight.Medium),
                                        color = ide.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    StatusChip(
                                        text = sym.kind,
                                        tone = StatusChipTone.INFO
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
