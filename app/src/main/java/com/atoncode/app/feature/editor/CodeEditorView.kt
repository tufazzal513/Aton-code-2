package com.atoncode.app.feature.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.files.ProjectSearchEngine
import com.atoncode.app.core.ui.components.EmptyState
import com.atoncode.app.core.ui.components.PrimaryButton
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.JetBrainsMonoFontFamily
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.FileReadResult
import com.atoncode.app.feature.projects.EditorStatusBar
import com.atoncode.app.feature.projects.GoToLineDialog
import com.atoncode.app.feature.projects.MarkdownPreviewPane
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun FilePreviewPane(
    readResult: FileReadResult,
    onSwitchToEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    val clipboard = LocalClipboardManager.current
    val node = readResult.node
    val language = remember(node.extension) { CodeLanguage.fromExtension(node.extension) }
    val palette = remember(atonColors.isDark) { SyntaxThemePalette.forDarkMode(atonColors.isDark) }

    when {
        readResult.isTooLarge -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Rounded.WarningAmber,
                    title = "File Too Large to Preview",
                    subtitle = "${node.name} (${ProjectFileManager.formatFileSize(node.sizeBytes)}) exceeds the safe mobile preview limit.",
                    testTag = "file_too_large_state"
                )
            }
        }
        readResult.isBinary -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Rounded.WarningAmber,
                    title = "Unsupported Binary File",
                    subtitle = "${node.name} (${node.extension.uppercase().ifBlank { "BINARY" }} • ${ProjectFileManager.formatFileSize(node.sizeBytes)}) cannot be displayed in the UTF-8 code preview.",
                    testTag = "binary_file_state"
                )
            }
        }
        else -> {
            val highlighted = remember(readResult.content, language, atonColors.isDark) {
                SyntaxHighlighter.highlight(readResult.content, language, palette)
            }
            val lines = remember(readResult.content) { readResult.content.split('\n') }

            Column(modifier = modifier.fillMaxSize()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.extraSmall,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = language.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                            Text(
                                text = "${lines.size} lines • ${readResult.encodingName} • ${ProjectFileManager.formatFileSize(node.sizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { clipboard.setText(AnnotatedString(readResult.content)) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy file content",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            if (node.canWrite) {
                                TextButton(
                                    onClick = onSwitchToEdit,
                                    modifier = Modifier.testTag("switch_to_editor_button")
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Edit")
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

                val vScroll = rememberScrollState()
                val hScroll = rememberScrollState()
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(atonColors.codeSurface)
                        .verticalScroll(vScroll)
                        .padding(vertical = 10.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(min = 38.dp)
                            .padding(horizontal = 8.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        lines.indices.forEach { idx ->
                            Text(
                                text = "${idx + 1}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                lineHeight = 19.sp,
                                color = atonColors.mutedText,
                                textAlign = TextAlign.End
                            )
                        }
                    }
                    SelectionContainer(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(hScroll)
                            .padding(end = 16.dp)
                    ) {
                        Text(
                            text = highlighted,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 12.5.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CodeEditorPane(
    fileKey: String,
    fileName: String,
    extension: String,
    content: String,
    isModified: Boolean,
    historyManager: EditorHistoryManager,
    onContentChange: (String) -> Unit,
    onSave: () -> Unit,
    fontSizeSp: Int = 13,
    tabSize: Int = 4,
    insertSpaces: Boolean = true,
    wordWrap: Boolean = false,
    showLineNumbers: Boolean = true,
    autoCloseBrackets: Boolean = true,
    showWhitespace: Boolean = false,
    isReadOnly: Boolean = false,
    isMarkdownPreview: Boolean = false,
    initialCursorIndex: Int = 0,
    initialScrollOffset: Int = 0,
    encodingLabel: String = "UTF-8",
    lineEndingLabel: String = "LF",
    requestedLineJump: Pair<Int, Int>? = null,
    onLineJumpConsumed: () -> Unit = {},
    onToggleWordWrap: () -> Unit = {},
    onToggleLineNumbers: () -> Unit = {},
    onToggleShowWhitespace: () -> Unit = {},
    onToggleReadOnly: () -> Unit = {},
    onFontSizeChange: (Int) -> Unit = {},
    onToggleMarkdownPreview: () -> Unit = {},
    onFormatJson: (pretty: Boolean) -> Unit = {},
    onOpenHtmlInBrowser: (() -> Unit)? = null,
    onOpenOutline: () -> Unit = {},
    onOpenLocalHistory: () -> Unit = {},
    onToggleEncodingBom: () -> Unit = {},
    onToggleLineEnding: () -> Unit = {},
    onToggleIndentStyle: () -> Unit = {},
    onAskAtonSelection: ((actionLabel: String?, selectedCode: String, startLine: Int, endLine: Int) -> Unit)? = null,
    onCursorOrScrollChange: (cursorIndex: Int, scrollOffset: Int) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val language = remember(extension) { CodeLanguage.fromExtension(extension) }
    val palette = remember(atonColors.isDark) { SyntaxThemePalette.forDarkMode(atonColors.isDark) }
    val extLower = remember(extension) { extension.trim().lowercase().removePrefix(".") }
    val isMarkdown = extLower == "md" || extLower == "markdown"
    val isJson = extLower == "json"
    val isHtml = extLower == "html" || extLower == "htm"

    var textFieldValue by remember(fileKey) {
        val safeCursor = initialCursorIndex.coerceIn(0, content.length)
        mutableStateOf(TextFieldValue(text = content, selection = TextRange(safeCursor)))
    }
    if (textFieldValue.text != content) {
        val clampedStart = textFieldValue.selection.start.coerceIn(0, content.length)
        val clampedEnd = textFieldValue.selection.end.coerceIn(0, content.length)
        textFieldValue = textFieldValue.copy(text = content, selection = TextRange(clampedStart, clampedEnd))
    }

    var showFindReplace by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var matchCase by remember { mutableStateOf(false) }
    var wholeWord by remember { mutableStateOf(false) }
    var isRegex by remember { mutableStateOf(false) }
    var searchInSelection by remember { mutableStateOf(false) }
    var selectionScopeRange by remember { mutableStateOf<IntRange?>(null) }
    var activeMatchIdx by remember { mutableIntStateOf(0) }
    var textLayoutResult by remember(fileKey) { mutableStateOf<TextLayoutResult?>(null) }
    var showGoToLineDialog by remember { mutableStateOf(false) }
    var showTextOpsMenu by remember { mutableStateOf(false) }

    val findResult = remember(
        textFieldValue.text,
        searchQuery,
        matchCase,
        wholeWord,
        isRegex,
        searchInSelection,
        selectionScopeRange
    ) {
        val scopeRange = if (searchInSelection) selectionScopeRange else null
        ProjectSearchEngine.findAllInText(
            text = textFieldValue.text,
            query = searchQuery,
            matchCase = matchCase,
            wholeWord = wholeWord,
            isRegex = isRegex,
            scopeRange = scopeRange
        )
    }
    val matches = findResult.matches
    val safeMatchIdx = if (matches.isEmpty()) -1 else activeMatchIdx.coerceIn(0, matches.lastIndex)

    val matchedBrackets = remember(textFieldValue.text, textFieldValue.selection.start) {
        EditorTextTransforms.findMatchingBracketIndices(textFieldValue.text, textFieldValue.selection.start)
    }

    val visualTransformation = remember(
        language,
        atonColors.isDark,
        searchQuery,
        safeMatchIdx,
        showWhitespace,
        matches,
        matchedBrackets
    ) {
        SyntaxVisualTransformation(
            language = language,
            palette = palette,
            searchQuery = searchQuery,
            activeMatchIndex = safeMatchIdx,
            showWhitespace = showWhitespace,
            searchMatchesOverride = if (searchQuery.isNotEmpty()) matches else null,
            matchedBrackets = matchedBrackets
        )
    }

    val vScroll = rememberScrollState(initial = initialScrollOffset.coerceAtLeast(0))
    val hScroll = rememberScrollState()

    fun scrollToOffset(offset: Int) {
        val layout = textLayoutResult ?: return
        val clamped = offset.coerceIn(0, layout.layoutInput.text.length)
        val visLine = layout.getLineForOffset(clamped)
        val topPx = layout.getLineTop(visLine).toInt().coerceAtLeast(0)
        scope.launch {
            vScroll.animateScrollTo((topPx - 80).coerceAtLeast(0))
        }
    }

    fun applyTransformedEdit(updated: String, nextRange: TextRange) {
        val finalVal = TextFieldValue(updated, nextRange)
        historyManager.recordEdit(finalVal.text, finalVal.selection)
        textFieldValue = finalVal
        onContentChange(finalVal.text)
    }

    LaunchedEffect(requestedLineJump, textLayoutResult) {
        val req = requestedLineJump ?: return@LaunchedEffect
        val targetOffset = EditorTextTransforms.offsetForLine(textFieldValue.text, req.first)
        textFieldValue = textFieldValue.copy(selection = TextRange(targetOffset))
        val layout = textLayoutResult
        if (layout != null && layout.layoutInput.text.length == textFieldValue.text.length) {
            val visLine = layout.getLineForOffset(targetOffset.coerceIn(0, layout.layoutInput.text.length))
            val topPx = layout.getLineTop(visLine).toInt().coerceAtLeast(0)
            vScroll.animateScrollTo((topPx - 80).coerceAtLeast(0))
            onLineJumpConsumed()
        }
    }

    LaunchedEffect(fileKey, textFieldValue.selection.start, vScroll.value) {
        onCursorOrScrollChange(textFieldValue.selection.start, vScroll.value)
    }

    val lineStarts = remember(textFieldValue.text) {
        val text = textFieldValue.text
        val starts = ArrayList<Int>(64)
        starts.add(0)
        for (i in text.indices) {
            if (text[i] == '\n') starts.add(i + 1)
        }
        starts
    }
    val (cursorLine, cursorCol) = remember(textFieldValue.text, textFieldValue.selection.start) {
        EditorTextTransforms.computeLineAndColumn(textFieldValue.text, textFieldValue.selection.start)
    }
    val activeLogicalLine = (cursorLine - 1).coerceIn(0, (lineStarts.size - 1).coerceAtLeast(0))

    val codeFontSize = fontSizeSp.coerceIn(10, 24).sp
    val codeLineHeight = (fontSizeSp.coerceIn(10, 24) * 1.48f).sp
    val currentLineBg = MaterialTheme.colorScheme.primary.copy(alpha = if (atonColors.isDark) 0.11f else 0.08f)
    val indentGuideColor = atonColors.subtleBorder.copy(alpha = if (atonColors.isDark) 0.45f else 0.55f)

    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Editor Toolbar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (!isReadOnly && !isMarkdownPreview) {
                    IconButton(
                        onClick = {
                            historyManager.undo()?.let { snap ->
                                textFieldValue = TextFieldValue(snap.text, snap.selection)
                                onContentChange(snap.text)
                            }
                        },
                        enabled = historyManager.canUndo,
                        modifier = Modifier.testTag("editor_undo_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                    }
                    IconButton(
                        onClick = {
                            historyManager.redo()?.let { snap ->
                                textFieldValue = TextFieldValue(snap.text, snap.selection)
                                onContentChange(snap.text)
                            }
                        },
                        enabled = historyManager.canRedo,
                        modifier = Modifier.testTag("editor_redo_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
                    }
                }
                IconButton(
                    onClick = { showFindReplace = !showFindReplace },
                    modifier = Modifier.testTag("editor_find_toggle")
                ) {
                    Icon(
                        if (showFindReplace) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = "Find and Replace"
                    )
                }
                IconButton(
                    onClick = onOpenOutline,
                    modifier = Modifier.testTag("editor_outline_button")
                ) {
                    Icon(Icons.Rounded.AccountTree, contentDescription = "Structure outline")
                }
                IconButton(
                    onClick = onOpenLocalHistory,
                    modifier = Modifier.testTag("editor_history_button")
                ) {
                    Icon(Icons.Rounded.History, contentDescription = "Local history")
                }
                IconButton(
                    onClick = {
                        val sel = textFieldValue.selection
                        val toCopy = if (!sel.collapsed) {
                            textFieldValue.text.substring(sel.min, sel.max)
                        } else {
                            textFieldValue.text
                        }
                        clipboard.setText(AnnotatedString(toCopy))
                    },
                    modifier = Modifier.testTag("editor_copy_button")
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy")
                }
                if (!isReadOnly && !isMarkdownPreview) {
                    IconButton(
                        onClick = {
                            val pasted = clipboard.getText()?.text ?: return@IconButton
                            val sel = textFieldValue.selection
                            val newText = buildString {
                                append(textFieldValue.text.substring(0, sel.min))
                                append(pasted)
                                append(textFieldValue.text.substring(sel.max))
                            }
                            applyTransformedEdit(newText, TextRange(sel.min + pasted.length))
                        },
                        modifier = Modifier.testTag("editor_paste_button")
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste")
                    }
                }
                IconButton(
                    onClick = {
                        textFieldValue = textFieldValue.copy(
                            selection = TextRange(0, textFieldValue.text.length)
                        )
                    },
                    modifier = Modifier.testTag("editor_select_all_button")
                ) {
                    Icon(Icons.Rounded.SelectAll, contentDescription = "Select all")
                }

                IconButton(
                    onClick = onToggleWordWrap,
                    modifier = Modifier.testTag("editor_wrap_toggle")
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.WrapText,
                        contentDescription = "Toggle word wrap",
                        tint = if (wordWrap) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onToggleLineNumbers,
                    modifier = Modifier.testTag("editor_line_numbers_toggle")
                ) {
                    Icon(
                        Icons.Rounded.FormatListNumbered,
                        contentDescription = "Toggle line numbers",
                        tint = if (showLineNumbers) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onToggleShowWhitespace,
                    modifier = Modifier.testTag("editor_whitespace_toggle")
                ) {
                    Icon(
                        Icons.Rounded.SpaceBar,
                        contentDescription = "Toggle whitespace characters",
                        tint = if (showWhitespace) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onToggleReadOnly,
                    modifier = Modifier.testTag("editor_readonly_toggle")
                ) {
                    Icon(
                        if (isReadOnly) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = if (isReadOnly) "Unlock read-only" else "Lock read-only",
                        tint = if (isReadOnly) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (isMarkdown) {
                    FilterChip(
                        selected = isMarkdownPreview,
                        onClick = onToggleMarkdownPreview,
                        leadingIcon = {
                            Icon(
                                if (isMarkdownPreview) Icons.Rounded.Edit else Icons.Rounded.Preview,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(if (isMarkdownPreview) "Edit" else "Preview") },
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                if (isJson && !isReadOnly) {
                    IconButton(onClick = { onFormatJson(true) }) {
                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = "Format JSON")
                    }
                    IconButton(onClick = { onFormatJson(false) }) {
                        Icon(Icons.Rounded.Compress, contentDescription = "Compact JSON")
                    }
                }

                if (isHtml && onOpenHtmlInBrowser != null) {
                    IconButton(onClick = onOpenHtmlInBrowser) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open in browser")
                    }
                }

                if (!isReadOnly) {
                    Spacer(modifier = Modifier.width(6.dp))
                    PrimaryButton(
                        text = if (isModified) "Save ●" else "Saved",
                        enabled = isModified,
                        onClick = onSave,
                        testTag = "editor_save_button",
                        leadingIcon = { Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
            }
        }

        // Selection Action Bar (Cut / Copy / Ask ATON / Explain / Fix / Refactor) when user selects text
        if (!textFieldValue.selection.collapsed && !isMarkdownPreview) {
            val sel = textFieldValue.selection
            val selCode = textFieldValue.text.substring(sel.min, sel.max)
            val startLn = EditorTextTransforms.computeLineAndColumn(textFieldValue.text, sel.min).first
            val endLn = EditorTextTransforms.computeLineAndColumn(textFieldValue.text, sel.max).first
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!isReadOnly) {
                        FilterChip(
                            selected = false,
                            onClick = {
                                clipboard.setText(AnnotatedString(selCode))
                                val updated = textFieldValue.text.removeRange(sel.min, sel.max)
                                applyTransformedEdit(updated, TextRange(sel.min))
                            },
                            leadingIcon = { Icon(Icons.Rounded.ContentCut, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            label = { Text("Cut", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                    FilterChip(
                        selected = false,
                        onClick = { clipboard.setText(AnnotatedString(selCode)) },
                        leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        label = { Text("Copy", style = MaterialTheme.typography.labelSmall) }
                    )
                    if (onAskAtonSelection != null) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "L$startLn–$endLn:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        listOf(null to "Ask ATON", "Explain" to "Explain", "Fix" to "Fix", "Refactor" to "Refactor").forEach { (action, label) ->
                            FilterChip(
                                selected = false,
                                onClick = { onAskAtonSelection(action, selCode, startLn, endLn) },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }
        }

        // Upgraded Find & Replace Panel
        AnimatedVisibility(visible = showFindReplace) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = {
                                searchQuery = it
                                activeMatchIdx = 0
                            },
                            placeholder = { Text("Find in $fileName…") },
                            singleLine = true,
                            isError = findResult.error != null,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("editor_find_input")
                        )
                        Text(
                            text = if (matches.isEmpty()) "0" else "${safeMatchIdx + 1}/${matches.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(
                            onClick = {
                                if (matches.isNotEmpty()) {
                                    val nextIdx = (safeMatchIdx - 1 + matches.size) % matches.size
                                    activeMatchIdx = nextIdx
                                    val range = matches[nextIdx]
                                    textFieldValue = textFieldValue.copy(
                                        selection = TextRange(range.first, range.last + 1)
                                    )
                                    scrollToOffset(range.first)
                                }
                            },
                            enabled = matches.isNotEmpty()
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match")
                        }
                        IconButton(
                            onClick = {
                                if (matches.isNotEmpty()) {
                                    val nextIdx = (safeMatchIdx + 1) % matches.size
                                    activeMatchIdx = nextIdx
                                    val range = matches[nextIdx]
                                    textFieldValue = textFieldValue.copy(
                                        selection = TextRange(range.first, range.last + 1)
                                    )
                                    scrollToOffset(range.first)
                                }
                            },
                            enabled = matches.isNotEmpty()
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match")
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = matchCase,
                            onClick = { matchCase = !matchCase; activeMatchIdx = 0 },
                            label = { Text("Aa", style = AtonMonoTypography.small) }
                        )
                        FilterChip(
                            selected = wholeWord,
                            onClick = { wholeWord = !wholeWord; activeMatchIdx = 0 },
                            label = { Text("\\b", style = AtonMonoTypography.small) }
                        )
                        FilterChip(
                            selected = isRegex,
                            onClick = { isRegex = !isRegex; activeMatchIdx = 0 },
                            label = { Text(".*", style = AtonMonoTypography.small) }
                        )
                        if (!textFieldValue.selection.collapsed || searchInSelection) {
                            FilterChip(
                                selected = searchInSelection,
                                onClick = {
                                    if (!searchInSelection) {
                                        val sel = textFieldValue.selection
                                        selectionScopeRange = if (!sel.collapsed) sel.min until sel.max else null
                                        searchInSelection = selectionScopeRange != null
                                    } else {
                                        searchInSelection = false
                                        selectionScopeRange = null
                                    }
                                    activeMatchIdx = 0
                                },
                                label = { Text("In selection") }
                            )
                        }
                    }

                    findResult.error?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    if (!isReadOnly) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = replaceQuery,
                                onValueChange = { replaceQuery = it },
                                placeholder = { Text("Replace with…") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("editor_replace_input")
                            )
                            TextButton(
                                enabled = matches.isNotEmpty() && safeMatchIdx >= 0,
                                onClick = {
                                    val range = matches[safeMatchIdx]
                                    val (updated, nextCursor) = ProjectSearchEngine.replaceRangeInText(
                                        textFieldValue.text,
                                        range,
                                        replaceQuery
                                    )
                                    applyTransformedEdit(updated, TextRange(nextCursor))
                                }
                            ) {
                                Text("Replace")
                            }
                            TextButton(
                                enabled = matches.isNotEmpty() && searchQuery.isNotEmpty(),
                                onClick = {
                                    val scopeRange = if (searchInSelection) selectionScopeRange else null
                                    ProjectSearchEngine.replaceAllInText(
                                        text = textFieldValue.text,
                                        query = searchQuery,
                                        replacement = replaceQuery,
                                        matchCase = matchCase,
                                        wholeWord = wholeWord,
                                        isRegex = isRegex,
                                        scopeRange = scopeRange
                                    ).onSuccess { (updated, _) ->
                                        applyTransformedEdit(updated, TextRange.Zero)
                                        selectionScopeRange = null
                                        searchInSelection = false
                                    }
                                }
                            ) {
                                Icon(Icons.Rounded.FindReplace, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("All")
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = atonColors.subtleBorder)

        if (isMarkdown && isMarkdownPreview) {
            MarkdownPreviewPane(
                markdown = textFieldValue.text,
                modifier = Modifier.weight(1f)
            )
        } else {
            // Two-finger pinch-to-zoom without interfering with single-finger vertical/horizontal scroll
            var currentFontFloat = fontSizeSp.toFloat()
            val pinchZoomModifier = Modifier.pointerInput(fontSizeSp) {
                awaitEachGesture {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } >= 2) {
                            val zoom = event.calculateZoom()
                            if (zoom != 1f && zoom.isFinite()) {
                                currentFontFloat = (currentFontFloat * zoom).coerceIn(10f, 24f)
                                val rounded = currentFontFloat.roundToInt()
                                if (rounded != fontSizeSp) {
                                    onFontSizeChange(rounded)
                                }
                                event.changes.forEach { it.consume() }
                            }
                        }
                        if (event.changes.none { it.pressed }) break
                    }
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(atonColors.codeSurface)
                    .then(pinchZoomModifier)
                    .verticalScroll(vScroll)
                    .padding(vertical = 10.dp)
            ) {
                if (showLineNumbers) {
                    val gutterColor = atonColors.mutedText
                    val activeGutterColor = MaterialTheme.colorScheme.primary
                    Column(
                        modifier = Modifier
                            .widthIn(min = 42.dp)
                            .padding(horizontal = 8.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        val layout = textLayoutResult
                        val textLen = textFieldValue.text.length
                        lineStarts.indices.forEach { idx ->
                            val startOffset = lineStarts[idx].coerceIn(0, textLen)
                            val endOffset = if (idx < lineStarts.lastIndex) {
                                (lineStarts[idx + 1] - 1).coerceIn(startOffset, textLen)
                            } else {
                                textLen
                            }
                            val visualRows = if (wordWrap && layout != null && layout.layoutInput.text.length == textLen) {
                                val firstVis = layout.getLineForOffset(startOffset)
                                val lastVis = layout.getLineForOffset(endOffset)
                                (lastVis - firstVis + 1).coerceAtLeast(1)
                            } else {
                                1
                            }
                            val label = if (visualRows <= 1) {
                                "${idx + 1}"
                            } else {
                                "${idx + 1}" + "\n".repeat(visualRows - 1)
                            }
                            val isActiveLine = idx == activeLogicalLine
                            Text(
                                text = label,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = codeFontSize,
                                lineHeight = codeLineHeight,
                                fontWeight = if (isActiveLine) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isActiveLine) activeGutterColor else gutterColor,
                                textAlign = TextAlign.End
                            )
                        }
                    }
                }

                val hScrollModifier = if (wordWrap) Modifier else Modifier.horizontalScroll(hScroll)
                val highlightModifier = Modifier.drawBehind {
                    val layout = textLayoutResult
                    val text = textFieldValue.text
                    if (layout != null && layout.layoutInput.text.length == text.length) {
                        // Current line highlight
                        val lineStart = lineStarts.getOrElse(activeLogicalLine) { 0 }.coerceIn(0, text.length)
                        val lineEnd = if (activeLogicalLine < lineStarts.lastIndex) {
                            (lineStarts[activeLogicalLine + 1] - 1).coerceIn(lineStart, text.length)
                        } else {
                            text.length
                        }
                        val firstVis = layout.getLineForOffset(lineStart)
                        val lastVis = layout.getLineForOffset(lineEnd)
                        val top = layout.getLineTop(firstVis)
                        val bottom = layout.getLineBottom(lastVis)
                        drawRect(
                            color = currentLineBg,
                            topLeft = Offset(0f, top),
                            size = Size(size.width, (bottom - top).coerceAtLeast(1f))
                        )

                        // Indent guides (spaces / tabs leading guides)
                        val safeTabSize = tabSize.coerceIn(2, 8)
                        val approxCharWidth = if (text.isNotEmpty() && text[0] != '\n') {
                            layout.getBoundingBox(0).width.takeIf { it > 0.5f } ?: (codeFontSize.toPx() * 0.6f)
                        } else {
                            codeFontSize.toPx() * 0.6f
                        }
                        val basePadX = if (showLineNumbers) 2.dp.toPx() else 12.dp.toPx()
                        val maxLinesToDraw = minOf(lineStarts.size, 600)
                        for (idx in 0 until maxLinesToDraw) {
                            val start = lineStarts[idx]
                            var spaces = 0
                            var pos = start
                            while (pos < text.length) {
                                when (text[pos]) {
                                    ' ' -> { spaces++; pos++ }
                                    '\t' -> { spaces += safeTabSize; pos++ }
                                    else -> break
                                }
                            }
                            val levels = spaces / safeTabSize
                            if (levels > 0 && pos < text.length && text[pos] != '\n') {
                                val vis = layout.getLineForOffset(start.coerceIn(0, text.length))
                                val yTop = layout.getLineTop(vis)
                                val yBottom = layout.getLineBottom(vis)
                                for (lvl in 1..levels.coerceAtMost(8)) {
                                    val x = basePadX + (lvl * safeTabSize) * approxCharWidth
                                    if (x < size.width) {
                                        drawLine(
                                            color = indentGuideColor,
                                            start = Offset(x, yTop),
                                            end = Offset(x, yBottom),
                                            strokeWidth = 1f
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                BasicTextField(
                    value = textFieldValue,
                    readOnly = isReadOnly,
                    onValueChange = { next ->
                        if (isReadOnly) return@BasicTextField
                        val (processedText, processedCursor) = EditorInputProcessor.processTextEdit(
                            prevText = textFieldValue.text,
                            prevCursor = textFieldValue.selection.start,
                            nextText = next.text,
                            nextCursor = next.selection.start,
                            autoCloseBrackets = autoCloseBrackets,
                            tabSize = tabSize,
                            insertSpaces = insertSpaces
                        )
                        val finalSelection = if (processedText != next.text || processedCursor != next.selection.start) {
                            TextRange(processedCursor)
                        } else {
                            next.selection
                        }
                        applyTransformedEdit(processedText, finalSelection)
                    },
                    onTextLayout = { textLayoutResult = it },
                    textStyle = TextStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = codeFontSize,
                        lineHeight = codeLineHeight,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    visualTransformation = visualTransformation,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .weight(1f)
                        .then(hScrollModifier)
                        .then(highlightModifier)
                        .onPreviewKeyEvent { evt ->
                            if (evt.type == KeyEventType.KeyDown) {
                                when {
                                    evt.key == Key.S && evt.isCtrlPressed && !isReadOnly -> {
                                        onSave()
                                        true
                                    }
                                    evt.key == Key.Tab && !evt.isCtrlPressed && !evt.isAltPressed && !isReadOnly -> {
                                        val (updated, cursor) = EditorInputProcessor.insertTabAtCursor(
                                            text = textFieldValue.text,
                                            selStart = textFieldValue.selection.start,
                                            selEnd = textFieldValue.selection.end,
                                            tabSize = tabSize,
                                            insertSpaces = insertSpaces
                                        )
                                        applyTransformedEdit(updated, TextRange(cursor))
                                        true
                                    }
                                    else -> false
                                }
                            } else false
                        }
                        .padding(start = if (showLineNumbers) 2.dp else 12.dp, end = 24.dp, bottom = 64.dp)
                        .testTag("code_editor_input")
                )
            }
        }

        // Extra Keys / Symbols Bar (editable code only)
        if (!isReadOnly && !isMarkdownPreview) {
            HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    @Composable
                    fun KeyChip(label: String, enabled: Boolean = true, onClick: () -> Unit) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
                            tonalElevation = if (enabled) 1.dp else 0.dp,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = enabled, onClick = onClick)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = AtonMonoTypography.small.copy(fontWeight = FontWeight.Medium),
                                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                )
                            }
                        }
                    }

                    KeyChip("Undo", enabled = historyManager.canUndo) {
                        historyManager.undo()?.let { snap ->
                            textFieldValue = TextFieldValue(snap.text, snap.selection)
                            onContentChange(snap.text)
                        }
                    }
                    KeyChip("Redo", enabled = historyManager.canRedo) {
                        historyManager.redo()?.let { snap ->
                            textFieldValue = TextFieldValue(snap.text, snap.selection)
                            onContentChange(snap.text)
                        }
                    }
                    KeyChip("Tab") {
                        val (updated, cursor) = EditorInputProcessor.insertTabAtCursor(
                            textFieldValue.text,
                            textFieldValue.selection.start,
                            textFieldValue.selection.end,
                            tabSize,
                            insertSpaces
                        )
                        applyTransformedEdit(updated, TextRange(cursor))
                    }
                    KeyChip("( )") {
                        val (u, r) = EditorTextTransforms.wrapSelectionWith(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end, "(", ")")
                        applyTransformedEdit(u, r)
                    }
                    KeyChip("{ }") {
                        val (u, r) = EditorTextTransforms.wrapSelectionWith(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end, "{", "}")
                        applyTransformedEdit(u, r)
                    }
                    KeyChip("[ ]") {
                        val (u, r) = EditorTextTransforms.wrapSelectionWith(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end, "[", "]")
                        applyTransformedEdit(u, r)
                    }
                    listOf("=", ";", ":", "\"", "'", "/", "\\", "<", ">", "+", "-", "*", "|", "&", "!", "?", "_", "#", "$", "%").forEach { sym ->
                        KeyChip(sym) {
                            if (sym == "\"" || sym == "'") {
                                val (u, r) = EditorTextTransforms.wrapSelectionWith(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end, sym, sym)
                                applyTransformedEdit(u, r)
                            } else {
                                val sel = textFieldValue.selection
                                val u = textFieldValue.text.substring(0, sel.min) + sym + textFieldValue.text.substring(sel.max)
                                applyTransformedEdit(u, TextRange(sel.min + sym.length))
                            }
                        }
                    }
                    KeyChip("<-") {
                        val pos = (textFieldValue.selection.start - 1).coerceAtLeast(0)
                        textFieldValue = textFieldValue.copy(selection = TextRange(pos))
                    }
                    KeyChip("->") {
                        val pos = (textFieldValue.selection.start + 1).coerceAtMost(textFieldValue.text.length)
                        textFieldValue = textFieldValue.copy(selection = TextRange(pos))
                    }
                    KeyChip("↑") {
                        val pos = EditorTextTransforms.moveCursorVertically(textFieldValue.text, textFieldValue.selection.start, -1)
                        textFieldValue = textFieldValue.copy(selection = TextRange(pos))
                        scrollToOffset(pos)
                    }
                    KeyChip("↓") {
                        val pos = EditorTextTransforms.moveCursorVertically(textFieldValue.text, textFieldValue.selection.start, 1)
                        textFieldValue = textFieldValue.copy(selection = TextRange(pos))
                        scrollToOffset(pos)
                    }
                    KeyChip("Home") {
                        val lineStart = lineStarts.getOrElse(activeLogicalLine) { 0 }
                        textFieldValue = textFieldValue.copy(selection = TextRange(lineStart))
                    }
                    KeyChip("End") {
                        val lineEnd = if (activeLogicalLine < lineStarts.lastIndex) {
                            (lineStarts[activeLogicalLine + 1] - 1).coerceAtLeast(0)
                        } else textFieldValue.text.length
                        textFieldValue = textFieldValue.copy(selection = TextRange(lineEnd))
                    }
                    KeyChip("//") {
                        val (u, r) = EditorTextTransforms.toggleLineComment(
                            textFieldValue.text,
                            textFieldValue.selection.start,
                            textFieldValue.selection.end,
                            extension
                        )
                        applyTransformedEdit(u, r)
                    }

                    Box {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showTextOpsMenu = true }
                                .testTag("editor_actions_more")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Rounded.MoreHoriz, contentDescription = "More editor actions", modifier = Modifier.size(16.dp))
                            }
                        }
                        DropdownMenu(
                            expanded = showTextOpsMenu,
                            onDismissRequest = { showTextOpsMenu = false }
                        ) {
                            if (!textFieldValue.selection.collapsed) {
                                DropdownMenuItem(
                                    text = { Text("Cut selection") },
                                    onClick = {
                                        showTextOpsMenu = false
                                        val sel = textFieldValue.selection
                                        clipboard.setText(AnnotatedString(textFieldValue.text.substring(sel.min, sel.max)))
                                        val updated = textFieldValue.text.removeRange(sel.min, sel.max)
                                        applyTransformedEdit(updated, TextRange(sel.min))
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Select word") },
                                onClick = {
                                    showTextOpsMenu = false
                                    val r = EditorTextTransforms.selectWordAt(textFieldValue.text, textFieldValue.selection.start)
                                    textFieldValue = textFieldValue.copy(selection = r)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Select line") },
                                onClick = {
                                    showTextOpsMenu = false
                                    val r = EditorTextTransforms.selectLineAt(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end)
                                    textFieldValue = textFieldValue.copy(selection = r)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Select all") },
                                onClick = {
                                    showTextOpsMenu = false
                                    textFieldValue = textFieldValue.copy(selection = TextRange(0, textFieldValue.text.length))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Expand selection") },
                                onClick = {
                                    showTextOpsMenu = false
                                    val nextSel = EditorTextTransforms.expandSelection(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end)
                                    textFieldValue = textFieldValue.copy(selection = nextSel)
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Wrap in ( )") },
                                onClick = {
                                    showTextOpsMenu = false
                                    val (u, r) = EditorTextTransforms.wrapSelectionWith(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end, "(", ")")
                                    applyTransformedEdit(u, r)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Wrap in { }") },
                                onClick = {
                                    showTextOpsMenu = false
                                    val (u, r) = EditorTextTransforms.wrapSelectionWith(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end, "{", "}")
                                    applyTransformedEdit(u, r)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Wrap in [ ]") },
                                onClick = {
                                    showTextOpsMenu = false
                                    val (u, r) = EditorTextTransforms.wrapSelectionWith(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end, "[", "]")
                                    applyTransformedEdit(u, r)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Wrap in \" \"") },
                                onClick = {
                                    showTextOpsMenu = false
                                    val (u, r) = EditorTextTransforms.wrapSelectionWith(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end, "\"", "\"")
                                    applyTransformedEdit(u, r)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Wrap in ' '") },
                                onClick = {
                                    showTextOpsMenu = false
                                    val (u, r) = EditorTextTransforms.wrapSelectionWith(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end, "'", "'")
                                    applyTransformedEdit(u, r)
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Toggle line comment") },
                                onClick = {
                                    showTextOpsMenu = false
                                    val (u, r) = EditorTextTransforms.toggleLineComment(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end, extension)
                                    applyTransformedEdit(u, r)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Duplicate line") },
                                onClick = {
                                    showTextOpsMenu = false
                                    val (u, r) = EditorTextTransforms.duplicateLine(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end)
                                    applyTransformedEdit(u, r)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete line") },
                                onClick = {
                                    showTextOpsMenu = false
                                    val (u, r) = EditorTextTransforms.deleteLine(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end)
                                    applyTransformedEdit(u, r)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Move line up") },
                                onClick = {
                                    showTextOpsMenu = false
                                    val (u, r) = EditorTextTransforms.moveLineUp(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end)
                                    applyTransformedEdit(u, r)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Move line down") },
                                onClick = {
                                    showTextOpsMenu = false
                                    val (u, r) = EditorTextTransforms.moveLineDown(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end)
                                    applyTransformedEdit(u, r)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Join lines") },
                                onClick = {
                                    showTextOpsMenu = false
                                    val (u, r) = EditorTextTransforms.joinLines(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end)
                                    applyTransformedEdit(u, r)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Indent lines") },
                                onClick = {
                                    showTextOpsMenu = false
                                    val (u, r) = EditorTextTransforms.indentLines(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end, tabSize, insertSpaces)
                                    applyTransformedEdit(u, r)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Unindent lines") },
                                onClick = {
                                    showTextOpsMenu = false
                                    val (u, r) = EditorTextTransforms.unindentLines(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end, tabSize)
                                    applyTransformedEdit(u, r)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Sort lines") },
                                onClick = {
                                    showTextOpsMenu = false
                                    val (u, r) = EditorTextTransforms.sortLinesAscending(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end)
                                    applyTransformedEdit(u, r)
                                }
                            )
                            HorizontalDivider()
                            CaseTransformMode.entries.forEach { mode ->
                                DropdownMenuItem(
                                    text = { Text(mode.label) },
                                    onClick = {
                                        showTextOpsMenu = false
                                        val (u, r) = EditorTextTransforms.transformCase(textFieldValue.text, textFieldValue.selection.start, textFieldValue.selection.end, mode)
                                        applyTransformedEdit(u, r)
                                    }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Go to line…") },
                                onClick = {
                                    showTextOpsMenu = false
                                    showGoToLineDialog = true
                                }
                            )
                        }
                    }
                }
            }
        }

        // IDE Bottom Status Bar
        EditorStatusBar(
            lineNumber = cursorLine,
            columnNumber = cursorCol,
            selectionLength = textFieldValue.selection.length,
            encodingLabel = encodingLabel,
            lineEndingLabel = lineEndingLabel,
            indentLabel = if (insertSpaces) "Spaces: $tabSize" else "Tabs",
            languageLabel = language.label,
            isReadOnly = isReadOnly,
            onLineColumnClick = { showGoToLineDialog = true },
            onEncodingClick = onToggleEncodingBom,
            onLineEndingClick = onToggleLineEnding,
            onIndentClick = onToggleIndentStyle
        )
    }

    if (showGoToLineDialog) {
        GoToLineDialog(
            maxLine = lineStarts.size,
            currentLine = cursorLine,
            onJumpToLine = { line ->
                val offset = EditorTextTransforms.offsetForLine(textFieldValue.text, line)
                textFieldValue = textFieldValue.copy(selection = TextRange(offset))
                scrollToOffset(offset)
            },
            onDismiss = { showGoToLineDialog = false }
        )
    }
}
