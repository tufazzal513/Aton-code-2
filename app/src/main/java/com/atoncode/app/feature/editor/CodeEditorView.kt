package com.atoncode.app.feature.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCopy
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atoncode.app.core.files.GitFileStatus
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.files.ProjectSearchEngine
import com.atoncode.app.core.ui.components.EmptyState
import com.atoncode.app.core.ui.components.PrimaryButton
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.IdeColors
import com.atoncode.app.core.ui.theme.IdeDimensions
import com.atoncode.app.core.ui.theme.IdeTypography
import com.atoncode.app.core.ui.theme.JetBrainsMonoFontFamily
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.app.domain.model.FileReadResult
import com.atoncode.app.feature.projects.EditorStatusBar
import com.atoncode.app.feature.projects.GoToLineDialog
import com.atoncode.app.feature.projects.MarkdownPreviewPane
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

enum class EditorMenuCommand {
    UNDO,
    REDO,
    FIND,
    REPLACE,
    GO_TO_LINE
}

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

@OptIn(ExperimentalMaterial3Api::class)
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
    onReformatCode: (() -> Unit)? = null,
    onOpenHtmlInBrowser: (() -> Unit)? = null,
    onOpenOutline: () -> Unit = {},
    onOpenLocalHistory: () -> Unit = {},
    onToggleEncodingBom: () -> Unit = {},
    onToggleLineEnding: () -> Unit = {},
    onToggleIndentStyle: () -> Unit = {},
    onAskAtonSelection: ((actionLabel: String?, selectedCode: String, startLine: Int, endLine: Int) -> Unit)? = null,
    onCursorOrScrollChange: (cursorIndex: Int, scrollOffset: Int) -> Unit = { _, _ -> },
    lineChangeMarkers: Map<Int, GitFileStatus> = emptyMap(),
    externalCommand: Pair<EditorMenuCommand, Int>? = null,
    onExternalCommandConsumed: () -> Unit = {},
    showInlineTopToolbar: Boolean = true,
    showBottomStatusBar: Boolean = true,
    applyWindowInsets: Boolean = true,
    showFoldArrows: Boolean = true,
    editorColorScheme: com.atoncode.app.domain.model.EditorColorScheme = com.atoncode.app.domain.model.EditorColorScheme.AUTO,
    extraCompletionSources: List<String> = emptyList(),
    onCursorMetricsChange: (line: Int, col: Int, selectionLength: Int) -> Unit = { _, _, _ -> },
    onDiagnosticsChange: (List<CodeDiagnostic>) -> Unit = {},
    onOpenProblems: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ideColors = IdeColors.current()
    val themeTokens = LocalAtonTokens.current
    val clipboard = LocalClipboardManager.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val language = remember(extension) { CodeLanguage.fromExtension(extension) }
    // Keyed on the token tree itself, not just its dark/light flag: switching
    // between two dark themes must still rebuild the syntax palette.
    val palette = remember(editorColorScheme, themeTokens) {
        if (editorColorScheme == com.atoncode.app.domain.model.EditorColorScheme.AUTO) {
            // AUTO follows the active app theme (for both dark and light themes).
            SyntaxThemePalette.fromTokens(themeTokens.syntax)
        } else {
            // An explicit scheme (Darcula / IntelliJ Light) stays an override.
            SyntaxThemePalette.forScheme(editorColorScheme, themeTokens.isDark)
        }
    }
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
    var showReplaceField by remember { mutableStateOf(true) }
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
    var activeDiagnosticTooltip by remember(fileKey) { mutableStateOf<CodeDiagnostic?>(null) }

    var collapsedStartLines by remember(fileKey) { mutableStateOf<Set<Int>>(emptySet()) }
    var autocompleteDismissed by remember(fileKey) { mutableStateOf(false) }
    var autocompleteSelectedIdx by remember(fileKey) { mutableIntStateOf(0) }
    var lastEditedCursorForAutocomplete by remember(fileKey) { mutableIntStateOf(-1) }

    val lineStarts = remember(textFieldValue.text) {
        val text = textFieldValue.text
        val starts = ArrayList<Int>(64)
        starts.add(0)
        for (i in text.indices) {
            if (text[i] == '\n') starts.add(i + 1)
        }
        starts
    }

    val foldRegions = remember(textFieldValue.text, language) {
        CodeFoldingEngine.detectFoldRegions(textFieldValue.text, language)
    }
    val foldRegionsByStartLine = remember(foldRegions) {
        foldRegions.associateBy { it.startLine }
    }
    val collapsedFolds = remember(foldRegions, collapsedStartLines) {
        CodeFoldingEngine.resolveCollapsedSpans(foldRegions, collapsedStartLines)
    }
    val validCollapsedFolds = remember(textFieldValue.text, collapsedFolds) {
        val len = textFieldValue.text.length
        collapsedFolds.filter { it.startOffset in 0..len && it.endOffset in (it.startOffset + 1)..len }
    }
    val hiddenLines = remember(validCollapsedFolds) {
        CodeFoldingEngine.hiddenLineIndices(validCollapsedFolds)
    }
    val foldOffsetMapping = remember(textFieldValue.text.length, validCollapsedFolds) {
        if (validCollapsedFolds.isEmpty()) {
            OffsetMapping.Identity
        } else {
            val removed = validCollapsedFolds.sumOf { it.endOffset - it.startOffset }
            val added = validCollapsedFolds.size * CodeFoldingEngine.FOLD_PLACEHOLDER.length
            val transLen = (textFieldValue.text.length - removed + added).coerceAtLeast(0)
            FoldOffsetMapping(
                rawLength = textFieldValue.text.length,
                transLength = transLen,
                spans = validCollapsedFolds,
                placeholderLength = CodeFoldingEngine.FOLD_PLACEHOLDER.length
            )
        }
    }

    val diagnostics = remember(textFieldValue.text, language) {
        CodeDiagnosticsAnalyzer.analyze(textFieldValue.text, language)
    }
    LaunchedEffect(fileKey, diagnostics) {
        onDiagnosticsChange(diagnostics)
    }
    val diagnosticsByLine = remember(diagnostics) {
        val map = HashMap<Int, DiagnosticSeverity>()
        for (diag in diagnostics) {
            val prev = map[diag.lineNumber]
            if (prev == null || diag.severity.ordinal < prev.ordinal) {
                map[diag.lineNumber] = diag.severity
            }
        }
        map
    }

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
    val searchMatchLines = remember(matches, lineStarts) {
        if (matches.isEmpty() || lineStarts.isEmpty()) emptyList()
        else {
            val lineArr = lineStarts.toIntArray()
            matches.take(120).map { CodeFoldingEngine.lineOfOffset(lineArr, it.first) + 1 }.distinct()
        }
    }

    val matchedBrackets = remember(textFieldValue.text, textFieldValue.selection.start) {
        EditorTextTransforms.findMatchingBracketIndices(textFieldValue.text, textFieldValue.selection.start)
    }

    val visualTransformation = remember(
        language,
        palette,
        searchQuery,
        safeMatchIdx,
        showWhitespace,
        matches,
        matchedBrackets,
        validCollapsedFolds
    ) {
        SyntaxVisualTransformation(
            language = language,
            palette = palette,
            searchQuery = searchQuery,
            activeMatchIndex = safeMatchIdx,
            showWhitespace = showWhitespace,
            searchMatchesOverride = if (searchQuery.isNotEmpty()) matches else null,
            matchedBrackets = matchedBrackets,
            collapsedFolds = validCollapsedFolds
        )
    }

    val vScroll = rememberScrollState(initial = initialScrollOffset.coerceAtLeast(0))
    val hScroll = rememberScrollState()

    fun unfoldLineIfHidden(line1Based: Int) {
        val targetLine0 = line1Based - 1
        if (targetLine0 in hiddenLines) {
            val containing = validCollapsedFolds.filter { targetLine0 in (it.startLine + 1)..it.endLine }
            if (containing.isNotEmpty()) {
                collapsedStartLines = collapsedStartLines - containing.map { it.startLine }.toSet()
            }
        }
    }

    fun scrollToOffset(offset: Int) {
        val layout = textLayoutResult ?: return
        val maxTrans = layout.layoutInput.text.length
        val transOffset = foldOffsetMapping.originalToTransformed(offset).coerceIn(0, maxTrans)
        val visLine = layout.getLineForOffset(transOffset)
        val topPx = layout.getLineTop(visLine).toInt().coerceAtLeast(0)
        scope.launch {
            vScroll.animateScrollTo((topPx - 80).coerceAtLeast(0))
        }
    }

    fun jumpToLine(line1Based: Int) {
        unfoldLineIfHidden(line1Based)
        val offset = EditorTextTransforms.offsetForLine(textFieldValue.text, line1Based)
        textFieldValue = textFieldValue.copy(selection = TextRange(offset))
        scrollToOffset(offset)
    }

    fun applyTransformedEdit(updated: String, nextRange: TextRange, triggerAutocomplete: Boolean = false) {
        val finalVal = TextFieldValue(updated, nextRange)
        historyManager.recordEdit(finalVal.text, finalVal.selection)
        textFieldValue = finalVal
        if (triggerAutocomplete && finalVal.selection.collapsed) {
            autocompleteDismissed = false
            autocompleteSelectedIdx = 0
            lastEditedCursorForAutocomplete = finalVal.selection.start
        } else {
            lastEditedCursorForAutocomplete = -1
        }
        onContentChange(finalVal.text)
    }

    var completionContext by remember(fileKey) { mutableStateOf<CompletionContext?>(null) }
    LaunchedEffect(
        textFieldValue.text,
        textFieldValue.selection,
        lastEditedCursorForAutocomplete,
        autocompleteDismissed,
        isReadOnly,
        isMarkdownPreview,
        language,
        extraCompletionSources
    ) {
        if (autocompleteDismissed || isReadOnly || isMarkdownPreview ||
            !textFieldValue.selection.collapsed ||
            textFieldValue.selection.start != lastEditedCursorForAutocomplete
        ) {
            completionContext = null
            return@LaunchedEffect
        }
        delay(90L)
        val snapshotText = textFieldValue.text
        val snapshotCursor = textFieldValue.selection.start
        val sourcesSnapshot = extraCompletionSources
        completionContext = withContext(Dispatchers.Default) {
            CodeCompletionEngine.suggest(
                text = snapshotText,
                cursorIndex = snapshotCursor,
                language = language,
                extraSourceTexts = sourcesSnapshot
            )
        }
    }

    fun applyCompletion(item: CompletionItem) {
        val ctx = completionContext ?: return
        val before = textFieldValue.text.substring(0, ctx.replaceStart)
        val after = textFieldValue.text.substring(ctx.replaceEnd)
        val backOffset = when {
            item.cursorBackOffset > 0 -> item.cursorBackOffset
            item.insertText.endsWith("\"\"") -> 1
            else -> 0
        }
        val updated = before + item.insertText + after
        val nextCursor = (ctx.replaceStart + item.insertText.length - backOffset).coerceIn(0, updated.length)
        autocompleteDismissed = true
        applyTransformedEdit(updated, TextRange(nextCursor), triggerAutocomplete = false)
    }

    LaunchedEffect(requestedLineJump, textLayoutResult) {
        val req = requestedLineJump ?: return@LaunchedEffect
        unfoldLineIfHidden(req.first)
        val targetOffset = EditorTextTransforms.offsetForLine(textFieldValue.text, req.first)
        textFieldValue = textFieldValue.copy(selection = TextRange(targetOffset))
        val layout = textLayoutResult
        val maxTrans = layout?.layoutInput?.text?.length ?: -1
        if (layout != null && maxTrans >= 0) {
            val transOffset = foldOffsetMapping.originalToTransformed(targetOffset).coerceIn(0, maxTrans)
            val visLine = layout.getLineForOffset(transOffset)
            val topPx = layout.getLineTop(visLine).toInt().coerceAtLeast(0)
            vScroll.animateScrollTo((topPx - 80).coerceAtLeast(0))
            onLineJumpConsumed()
        }
    }

    LaunchedEffect(fileKey, textFieldValue.selection.start, vScroll.value) {
        onCursorOrScrollChange(textFieldValue.selection.start, vScroll.value)
    }

    LaunchedEffect(externalCommand) {
        val cmd = externalCommand?.first ?: return@LaunchedEffect
        when (cmd) {
            EditorMenuCommand.UNDO -> {
                if (!isReadOnly && !isMarkdownPreview) {
                    historyManager.undo()?.let { snap ->
                        textFieldValue = TextFieldValue(snap.text, snap.selection)
                        onContentChange(snap.text)
                    }
                }
            }
            EditorMenuCommand.REDO -> {
                if (!isReadOnly && !isMarkdownPreview) {
                    historyManager.redo()?.let { snap ->
                        textFieldValue = TextFieldValue(snap.text, snap.selection)
                        onContentChange(snap.text)
                    }
                }
            }
            EditorMenuCommand.FIND -> {
                showFindReplace = true
                showReplaceField = false
            }
            EditorMenuCommand.REPLACE -> {
                showFindReplace = true
                showReplaceField = true
            }
            EditorMenuCommand.GO_TO_LINE -> {
                showGoToLineDialog = true
            }
        }
        onExternalCommandConsumed()
    }

    val (cursorLine, cursorCol) = remember(textFieldValue.text, textFieldValue.selection.start) {
        EditorTextTransforms.computeLineAndColumn(textFieldValue.text, textFieldValue.selection.start)
    }
    val activeLogicalLine = (cursorLine - 1).coerceIn(0, (lineStarts.size - 1).coerceAtLeast(0))

    val codeFontSize = if (fontSizeSp == 13) 12.5.sp else fontSizeSp.coerceIn(10, 24).sp
    val codeLineHeight = if (fontSizeSp == 13) 22.sp else (fontSizeSp.coerceIn(10, 24) * 1.65f).sp
    val currentLineBg = ideColors.currentLine
    val indentGuideColor = ideColors.border.copy(alpha = 0.7f)

    LaunchedEffect(fileKey, cursorLine, cursorCol, textFieldValue.selection.length) {
        onCursorMetricsChange(cursorLine, cursorCol, textFieldValue.selection.length)
    }

    val containerModifier = if (applyWindowInsets) {
        modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding()
    } else {
        modifier.fillMaxSize()
    }

    Column(
        modifier = containerModifier
    ) {
        if (showInlineTopToolbar) {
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
        }

        // IDE-styled Selection Action Bar
        if (!textFieldValue.selection.collapsed && !isMarkdownPreview) {
            val sel = textFieldValue.selection
            val selCode = textFieldValue.text.substring(sel.min, sel.max)
            val startLn = EditorTextTransforms.computeLineAndColumn(textFieldValue.text, sel.min).first
            val endLn = EditorTextTransforms.computeLineAndColumn(textFieldValue.text, sel.max).first
            IdeEditorSelectionActionBar(
                isReadOnly = isReadOnly,
                startLine = startLn,
                endLine = endLn,
                hasAskAton = onAskAtonSelection != null,
                onCut = {
                    clipboard.setText(AnnotatedString(selCode))
                    val updated = textFieldValue.text.removeRange(sel.min, sel.max)
                    applyTransformedEdit(updated, TextRange(sel.min))
                },
                onCopy = { clipboard.setText(AnnotatedString(selCode)) },
                onPaste = {
                    val pasted = clipboard.getText()?.text ?: return@IdeEditorSelectionActionBar
                    val updated = textFieldValue.text.substring(0, sel.min) +
                        pasted + textFieldValue.text.substring(sel.max)
                    applyTransformedEdit(updated, TextRange(sel.min + pasted.length))
                },
                onToggleComment = {
                    val (u, r) = EditorTextTransforms.toggleLineComment(
                        textFieldValue.text,
                        sel.start,
                        sel.end,
                        extension
                    )
                    applyTransformedEdit(u, r)
                },
                onDuplicateLine = {
                    val (u, r) = EditorTextTransforms.duplicateLine(textFieldValue.text, sel.start, sel.end)
                    applyTransformedEdit(u, r)
                },
                onAskAton = { action ->
                    onAskAtonSelection?.invoke(action, selCode, startLn, endLn)
                },
                onMoreActions = { showTextOpsMenu = true }
            )
        }

        // IDE-styled Find & Replace Panel
        AnimatedVisibility(visible = showFindReplace) {
            Surface(
                color = ideColors.panelBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val fieldColors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = ideColors.text,
                        unfocusedTextColor = ideColors.text,
                        focusedContainerColor = ideColors.editorBg,
                        unfocusedContainerColor = ideColors.editorBg,
                        focusedBorderColor = ideColors.accent,
                        unfocusedBorderColor = ideColors.border,
                        cursorColor = ideColors.accent,
                        focusedPlaceholderColor = ideColors.muted,
                        unfocusedPlaceholderColor = ideColors.muted
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = {
                                searchQuery = it
                                activeMatchIdx = 0
                            },
                            placeholder = { Text("Find in $fileName…", style = IdeTypography.tabs) },
                            singleLine = true,
                            isError = findResult.error != null,
                            textStyle = IdeTypography.tabs,
                            colors = fieldColors,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("editor_find_input")
                        )
                        Text(
                            text = if (matches.isEmpty()) "0" else "${safeMatchIdx + 1}/${matches.size}",
                            style = IdeTypography.statusBar,
                            color = ideColors.muted,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        IconButton(
                            onClick = {
                                if (matches.isNotEmpty()) {
                                    val nextIdx = (safeMatchIdx - 1 + matches.size) % matches.size
                                    activeMatchIdx = nextIdx
                                    val range = matches[nextIdx]
                                    val ln = EditorTextTransforms.computeLineAndColumn(textFieldValue.text, range.first).first
                                    unfoldLineIfHidden(ln)
                                    textFieldValue = textFieldValue.copy(
                                        selection = TextRange(range.first, range.last + 1)
                                    )
                                    scrollToOffset(range.first)
                                }
                            },
                            enabled = matches.isNotEmpty()
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match", tint = ideColors.text)
                        }
                        IconButton(
                            onClick = {
                                if (matches.isNotEmpty()) {
                                    val nextIdx = (safeMatchIdx + 1) % matches.size
                                    activeMatchIdx = nextIdx
                                    val range = matches[nextIdx]
                                    val ln = EditorTextTransforms.computeLineAndColumn(textFieldValue.text, range.first).first
                                    unfoldLineIfHidden(ln)
                                    textFieldValue = textFieldValue.copy(
                                        selection = TextRange(range.first, range.last + 1)
                                    )
                                    scrollToOffset(range.first)
                                }
                            },
                            enabled = matches.isNotEmpty()
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match", tint = ideColors.text)
                        }
                        if (!isReadOnly) {
                            IconButton(
                                onClick = { showReplaceField = !showReplaceField },
                                modifier = Modifier.testTag("editor_find_replace_toggle")
                            ) {
                                Icon(
                                    Icons.Rounded.FindReplace,
                                    contentDescription = if (showReplaceField) "Hide replace" else "Show replace",
                                    tint = if (showReplaceField) ideColors.accentTextLight else ideColors.muted
                                )
                            }
                        }
                        IconButton(
                            onClick = { showFindReplace = false },
                            modifier = Modifier.testTag("editor_find_close_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close find and replace", tint = ideColors.muted)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        @Composable
                        fun FindFlagPill(label: String, selected: Boolean, onClick: () -> Unit) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (selected) ideColors.selection else ideColors.keycapBg,
                                border = BorderStroke(1.dp, if (selected) ideColors.accent else ideColors.border),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = onClick)
                            ) {
                                Text(
                                    text = label,
                                    style = AtonMonoTypography.small,
                                    color = if (selected) ideColors.accentTextLight else ideColors.text,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        FindFlagPill("Aa", matchCase) { matchCase = !matchCase; activeMatchIdx = 0 }
                        FindFlagPill("\\b", wholeWord) { wholeWord = !wholeWord; activeMatchIdx = 0 }
                        FindFlagPill(".*", isRegex) { isRegex = !isRegex; activeMatchIdx = 0 }
                        if (!textFieldValue.selection.collapsed || searchInSelection) {
                            FindFlagPill("In selection", searchInSelection) {
                                if (!searchInSelection) {
                                    val sel = textFieldValue.selection
                                    selectionScopeRange = if (!sel.collapsed) sel.min until sel.max else null
                                    searchInSelection = selectionScopeRange != null
                                } else {
                                    searchInSelection = false
                                    selectionScopeRange = null
                                }
                                activeMatchIdx = 0
                            }
                        }
                    }

                    findResult.error?.let { err ->
                        Text(
                            text = err,
                            style = IdeTypography.tabs,
                            color = ideColors.error
                        )
                    }

                    if (!isReadOnly && showReplaceField) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = replaceQuery,
                                onValueChange = { replaceQuery = it },
                                placeholder = { Text("Replace with…", style = IdeTypography.tabs) },
                                singleLine = true,
                                textStyle = IdeTypography.tabs,
                                colors = fieldColors,
                                shape = RoundedCornerShape(8.dp),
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
                                Text("Replace", color = ideColors.accentTextLight)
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
                                Text("All", color = ideColors.accentTextLight)
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = ideColors.border)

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

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(ideColors.editorBg)
            ) {
                val viewportWidthPx = with(density) { maxWidth.toPx() }
                val viewportHeightPx = with(density) { maxHeight.toPx() }

                Row(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .then(pinchZoomModifier)
                            .verticalScroll(vScroll)
                            .padding(vertical = 8.dp)
                    ) {
                        if (showLineNumbers) {
                            IdeEditorGutter(
                                lineStarts = lineStarts,
                                textLength = textFieldValue.text.length,
                                activeLogicalLine = activeLogicalLine,
                                wordWrap = wordWrap,
                                textLayoutResult = textLayoutResult,
                                offsetMapping = foldOffsetMapping,
                                foldRegionsByStartLine = foldRegionsByStartLine,
                                collapsedStartLines = collapsedStartLines,
                                hiddenLines = hiddenLines,
                                lineChangeMarkers = lineChangeMarkers,
                                diagnosticsByLine = diagnosticsByLine,
                                codeFontSize = codeFontSize,
                                codeLineHeight = codeLineHeight,
                                showFoldArrows = showFoldArrows,
                                onToggleFold = { startLine ->
                                    collapsedStartLines = if (startLine in collapsedStartLines) {
                                        collapsedStartLines - startLine
                                    } else {
                                        collapsedStartLines + startLine
                                    }
                                },
                                onGutterLineClick = { line1Based ->
                                    jumpToLine(line1Based)
                                    activeDiagnosticTooltip = diagnostics.firstOrNull { it.lineNumber == line1Based }
                                }
                            )
                        }

                        val hScrollModifier = if (wordWrap) Modifier else Modifier.horizontalScroll(hScroll)
                        val highlightModifier = Modifier.drawBehind {
                            val layout = textLayoutResult
                            val text = textFieldValue.text
                            val transLen = layout?.layoutInput?.text?.length ?: -1
                            if (layout != null && transLen >= 0) {
                                // Current line highlight
                                val rawLineStart = lineStarts.getOrElse(activeLogicalLine) { 0 }.coerceIn(0, text.length)
                                val rawLineEnd = if (activeLogicalLine < lineStarts.lastIndex) {
                                    (lineStarts[activeLogicalLine + 1] - 1).coerceIn(rawLineStart, text.length)
                                } else {
                                    text.length
                                }
                                val transLineStart = foldOffsetMapping.originalToTransformed(rawLineStart).coerceIn(0, transLen)
                                val transLineEnd = foldOffsetMapping.originalToTransformed(rawLineEnd).coerceIn(transLineStart, transLen)
                                val firstVis = layout.getLineForOffset(transLineStart)
                                val lastVis = layout.getLineForOffset(transLineEnd)
                                val top = layout.getLineTop(firstVis)
                                val bottom = layout.getLineBottom(lastVis)
                                drawRect(
                                    color = currentLineBg,
                                    topLeft = Offset(0f, top),
                                    size = Size(size.width, (bottom - top).coerceAtLeast(1f))
                                )

                                // Diagnostic underlines (errors & warnings)
                                diagnostics.forEach { diag ->
                                    if (diag.severity == DiagnosticSeverity.ERROR || diag.severity == DiagnosticSeverity.WARNING) {
                                        val diagLineIdx = diag.lineNumber - 1
                                        if (diagLineIdx in lineStarts.indices && diagLineIdx !in hiddenLines) {
                                            val ls = lineStarts[diagLineIdx].coerceIn(0, text.length)
                                            val le = if (diagLineIdx < lineStarts.lastIndex) {
                                                (lineStarts[diagLineIdx + 1] - 1).coerceIn(ls, text.length)
                                            } else {
                                                text.length
                                            }
                                            var firstNonWs = ls
                                            while (firstNonWs < le && (text[firstNonWs] == ' ' || text[firstNonWs] == '\t')) {
                                                firstNonWs++
                                            }
                                            if (firstNonWs < le) {
                                                val tStart = foldOffsetMapping.originalToTransformed(firstNonWs).coerceIn(0, transLen)
                                                val tEnd = foldOffsetMapping.originalToTransformed((le - 1).coerceAtLeast(firstNonWs)).coerceIn(tStart, transLen)
                                                val vis = layout.getLineForOffset(tStart)
                                                val startBox = layout.getBoundingBox(tStart.coerceAtMost((transLen - 1).coerceAtLeast(0)))
                                                val endBox = layout.getBoundingBox(tEnd.coerceAtMost((transLen - 1).coerceAtLeast(0)))
                                                val y = layout.getLineBottom(vis) - 2f
                                                val underlineColor = if (diag.severity == DiagnosticSeverity.ERROR) ideColors.error else ideColors.warning
                                                val xStart = startBox.left.coerceAtLeast(0f)
                                                val xEnd = endBox.right.coerceAtLeast(xStart + 12f)
                                                drawLine(
                                                    color = underlineColor,
                                                    start = Offset(xStart, y),
                                                    end = Offset(xEnd, y),
                                                    strokeWidth = 1.6.dp.toPx()
                                                )
                                            }
                                        }
                                    }
                                }

                                // Indent guides (spaces / tabs leading guides)
                                val safeTabSize = tabSize.coerceIn(2, 8)
                                val approxCharWidth = if (transLen > 0 && layout.layoutInput.text[0] != '\n') {
                                    layout.getBoundingBox(0).width.takeIf { it > 0.5f } ?: (codeFontSize.toPx() * 0.6f)
                                } else {
                                    codeFontSize.toPx() * 0.6f
                                }
                                val basePadX = 6.dp.toPx()
                                val maxLinesToDraw = minOf(lineStarts.size, 600)
                                for (idx in 0 until maxLinesToDraw) {
                                    if (idx in hiddenLines) continue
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
                                        val transStart = foldOffsetMapping.originalToTransformed(start.coerceIn(0, text.length)).coerceIn(0, transLen)
                                        val vis = layout.getLineForOffset(transStart)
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
                                val edited = processedText != textFieldValue.text
                                val editedLine = EditorTextTransforms.computeLineAndColumn(processedText, finalSelection.start).first
                                unfoldLineIfHidden(editedLine)
                                applyTransformedEdit(
                                    updated = processedText,
                                    nextRange = finalSelection,
                                    triggerAutocomplete = edited && finalSelection.collapsed
                                )
                            },
                            onTextLayout = { textLayoutResult = it },
                            textStyle = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = codeFontSize,
                                lineHeight = codeLineHeight,
                                color = palette.defaultText
                            ),
                            visualTransformation = visualTransformation,
                            cursorBrush = SolidColor(ideColors.accent),
                            modifier = Modifier
                                .weight(1f)
                                .then(hScrollModifier)
                                .then(highlightModifier)
                                .onPreviewKeyEvent { evt ->
                                    if (evt.type == KeyEventType.KeyDown) {
                                        val activeComp = completionContext
                                        when {
                                            activeComp != null && evt.key == Key.Escape -> {
                                                autocompleteDismissed = true
                                                true
                                            }
                                            activeComp != null && evt.key == Key.DirectionDown -> {
                                                autocompleteSelectedIdx = (autocompleteSelectedIdx + 1) % activeComp.items.size
                                                true
                                            }
                                            activeComp != null && evt.key == Key.DirectionUp -> {
                                                autocompleteSelectedIdx = (autocompleteSelectedIdx - 1 + activeComp.items.size) % activeComp.items.size
                                                true
                                            }
                                            activeComp != null && (evt.key == Key.Tab || evt.key == Key.Enter) -> {
                                                val item = activeComp.items[autocompleteSelectedIdx.coerceIn(0, activeComp.items.lastIndex)]
                                                applyCompletion(item)
                                                true
                                            }
                                            evt.key == Key.S && evt.isCtrlPressed && !isReadOnly -> {
                                                onSave()
                                                true
                                            }
                                            evt.key == Key.F && evt.isCtrlPressed && !evt.isShiftPressed && !evt.isAltPressed -> {
                                                showFindReplace = true
                                                showReplaceField = false
                                                true
                                            }
                                            evt.key == Key.R && evt.isCtrlPressed && !evt.isShiftPressed && !evt.isAltPressed && !isReadOnly -> {
                                                showFindReplace = true
                                                showReplaceField = true
                                                true
                                            }
                                            evt.key == Key.G && evt.isCtrlPressed && !evt.isShiftPressed && !evt.isAltPressed -> {
                                                showGoToLineDialog = true
                                                true
                                            }
                                            evt.key == Key.L && evt.isCtrlPressed && evt.isAltPressed && !isReadOnly -> {
                                                if (onReformatCode != null) {
                                                    onReformatCode()
                                                } else if (CodeFormatter.supportsExtension(extension)) {
                                                    CodeFormatter.format(textFieldValue.text, extension, tabSize).onSuccess { formatted ->
                                                        applyTransformedEdit(formatted, TextRange.Zero)
                                                    }
                                                }
                                                true
                                            }
                                            evt.key == Key.Slash && evt.isCtrlPressed && !isReadOnly -> {
                                                val sel = textFieldValue.selection
                                                val (u, r) = EditorTextTransforms.toggleLineComment(textFieldValue.text, sel.start, sel.end, extension)
                                                applyTransformedEdit(u, r)
                                                true
                                            }
                                            evt.key == Key.D && evt.isCtrlPressed && !evt.isShiftPressed && !isReadOnly -> {
                                                val sel = textFieldValue.selection
                                                val (u, r) = EditorTextTransforms.duplicateLine(textFieldValue.text, sel.start, sel.end)
                                                applyTransformedEdit(u, r)
                                                true
                                            }
                                            evt.key == Key.Y && evt.isCtrlPressed && !evt.isShiftPressed && !isReadOnly -> {
                                                val sel = textFieldValue.selection
                                                val (u, r) = EditorTextTransforms.deleteLine(textFieldValue.text, sel.start, sel.end)
                                                applyTransformedEdit(u, r)
                                                true
                                            }
                                            evt.key == Key.DirectionUp && evt.isAltPressed && !evt.isCtrlPressed && !isReadOnly -> {
                                                val sel = textFieldValue.selection
                                                val (u, r) = EditorTextTransforms.moveLineUp(textFieldValue.text, sel.start, sel.end)
                                                applyTransformedEdit(u, r)
                                                true
                                            }
                                            evt.key == Key.DirectionDown && evt.isAltPressed && !evt.isCtrlPressed && !isReadOnly -> {
                                                val sel = textFieldValue.selection
                                                val (u, r) = EditorTextTransforms.moveLineDown(textFieldValue.text, sel.start, sel.end)
                                                applyTransformedEdit(u, r)
                                                true
                                            }
                                            evt.key == Key.Minus && evt.isCtrlPressed && evt.isShiftPressed -> {
                                                collapsedStartLines = foldRegions.map { it.startLine }.toSet()
                                                true
                                            }
                                            (evt.key == Key.Equals || evt.key == Key.Plus) && evt.isCtrlPressed && evt.isShiftPressed -> {
                                                collapsedStartLines = emptySet()
                                                true
                                            }
                                            evt.key == Key.F12 && evt.isCtrlPressed -> {
                                                onOpenOutline()
                                                true
                                            }
                                            evt.key == Key.Tab && !evt.isCtrlPressed && !evt.isAltPressed && !isReadOnly -> {
                                                val sel = textFieldValue.selection
                                                if (evt.isShiftPressed) {
                                                    val (updated, range) = EditorTextTransforms.unindentLines(
                                                        text = textFieldValue.text,
                                                        selStart = sel.start,
                                                        selEnd = sel.end,
                                                        tabSize = tabSize
                                                    )
                                                    applyTransformedEdit(updated, range)
                                                } else if (!sel.collapsed && textFieldValue.text.substring(sel.min, sel.max).contains('\n')) {
                                                    val (updated, range) = EditorTextTransforms.indentLines(
                                                        text = textFieldValue.text,
                                                        selStart = sel.start,
                                                        selEnd = sel.end,
                                                        tabSize = tabSize,
                                                        insertSpaces = insertSpaces
                                                    )
                                                    applyTransformedEdit(updated, range)
                                                } else {
                                                    val (updated, cursor) = EditorInputProcessor.insertTabAtCursor(
                                                        text = textFieldValue.text,
                                                        selStart = sel.start,
                                                        selEnd = sel.end,
                                                        tabSize = tabSize,
                                                        insertSpaces = insertSpaces
                                                    )
                                                    applyTransformedEdit(updated, TextRange(cursor))
                                                }
                                                true
                                            }
                                            else -> false
                                        }
                                    } else false
                                }
                                .padding(start = 6.dp, end = 24.dp, bottom = 64.dp)
                                .testTag("code_editor_input")
                        )
                    }

                    // 8dp Error Stripe along the right edge
                    IdeErrorStripe(
                        totalLines = lineStarts.size,
                        activeLine = cursorLine,
                        diagnostics = diagnostics,
                        lineChangeMarkers = lineChangeMarkers,
                        searchMatchLines = searchMatchLines,
                        onJumpToLine = { targetLine ->
                            jumpToLine(targetLine)
                            activeDiagnosticTooltip = diagnostics.firstOrNull { it.lineNumber == targetLine }
                        }
                    )
                }

                // Diagnostic Tooltip Banner on gutter / stripe tap
                activeDiagnosticTooltip?.let { tip ->
                    IdeDiagnosticTooltipBanner(
                        diagnostic = tip,
                        onDismiss = { activeDiagnosticTooltip = null },
                        onViewInProblems = onOpenProblems,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }

                // Top-Right Inspection Widget (Errors / Warnings / OK / Folds)
                IdeInspectionBadge(
                    diagnostics = diagnostics,
                    hasFoldRegions = foldRegions.isNotEmpty(),
                    hasCollapsedFolds = collapsedStartLines.isNotEmpty(),
                    onJumpToLine = { targetLine -> jumpToLine(targetLine) },
                    onFoldAll = { collapsedStartLines = foldRegions.map { it.startLine }.toSet() },
                    onUnfoldAll = { collapsedStartLines = emptySet() },
                    onOpenProblems = onOpenProblems,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = IdeDimensions.ErrorStripeWidth + 8.dp)
                )

                // Floating Autocomplete Popup anchored near cursor
                val activeCompletionPopup = completionContext
                if (activeCompletionPopup != null) {
                    val layout = textLayoutResult
                    val cursorRect = if (layout != null) {
                        val transMax = layout.layoutInput.text.length
                        val transCursor = foldOffsetMapping.originalToTransformed(textFieldValue.selection.start)
                            .coerceIn(0, transMax)
                        runCatching { layout.getCursorRect(transCursor) }.getOrNull()
                    } else null
                    val gutterPx = if (showLineNumbers) {
                        with(density) {
                            (IdeDimensions.GutterLineNumbersWidth + IdeDimensions.GutterFoldColumnWidth + IdeDimensions.GutterGitBarWidth).toPx()
                        }
                    } else 0f
                    val popupWidthPx = with(density) { 260.dp.toPx() }
                    val popupHeightPx = with(density) { 210.dp.toPx() }
                    val rawX = if (cursorRect != null) {
                        (gutterPx + cursorRect.left - hScroll.value + with(density) { 6.dp.toPx() })
                    } else {
                        gutterPx + with(density) { 12.dp.toPx() }
                    }
                    val rawY = if (cursorRect != null) {
                        val belowY = cursorRect.bottom - vScroll.value + with(density) { 10.dp.toPx() }
                        if (belowY + popupHeightPx > viewportHeightPx && cursorRect.top - vScroll.value - popupHeightPx > 0f) {
                            cursorRect.top - vScroll.value - popupHeightPx
                        } else {
                            belowY
                        }
                    } else {
                        with(density) { 32.dp.toPx() }
                    }
                    val clampedX = rawX.coerceIn(
                        with(density) { 8.dp.toPx() },
                        (viewportWidthPx - popupWidthPx - with(density) { 16.dp.toPx() }).coerceAtLeast(0f)
                    )
                    val clampedY = rawY.coerceIn(
                        with(density) { 8.dp.toPx() },
                        (viewportHeightPx - popupHeightPx - with(density) { 8.dp.toPx() }).coerceAtLeast(0f)
                    )
                    IdeAutocompletePopup(
                        completionContext = activeCompletionPopup,
                        selectedIndex = autocompleteSelectedIdx,
                        onSelectItem = { item -> applyCompletion(item) },
                        onDismiss = { autocompleteDismissed = true },
                        modifier = Modifier.offset {
                            IntOffset(clampedX.roundToInt(), clampedY.roundToInt())
                        }
                    )
                }

                // Fallback anchor for Code menu when read-only (symbols bar hidden)
                if (isReadOnly) {
                    Box(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                        IdeCodeMenuPopup(
                            expanded = showTextOpsMenu,
                            isReadOnly = true,
                            hasSelection = !textFieldValue.selection.collapsed,
                            hasAnyFolds = foldRegions.isNotEmpty(),
                            wordWrap = wordWrap,
                            supportsReformat = false,
                            hasAskAton = onAskAtonSelection != null,
                            onDismiss = { showTextOpsMenu = false },
                            onFind = {
                                showFindReplace = true
                                showReplaceField = false
                            },
                            onReplace = {},
                            onGoToLine = { showGoToLineDialog = true },
                            onReformatCode = {},
                            onToggleComment = {},
                            onDuplicateLine = {},
                            onDeleteLine = {},
                            onMoveLineUp = {},
                            onMoveLineDown = {},
                            onWrapSelection = { _, _ -> },
                            onTransformCase = {},
                            onLineAction = {},
                            onFoldAll = { collapsedStartLines = foldRegions.map { it.startLine }.toSet() },
                            onUnfoldAll = { collapsedStartLines = emptySet() },
                            onOpenStructure = onOpenOutline,
                            onOpenLocalHistory = onOpenLocalHistory,
                            onToggleWordWrap = onToggleWordWrap,
                            onAskAton = { action ->
                                val sel = textFieldValue.selection
                                val targetRange = if (!sel.collapsed) sel else EditorTextTransforms.selectLineAt(
                                    textFieldValue.text,
                                    sel.start,
                                    sel.end
                                )
                                val snippet = if (!targetRange.collapsed) {
                                    textFieldValue.text.substring(targetRange.min, targetRange.max)
                                } else ""
                                val sLn = EditorTextTransforms.computeLineAndColumn(textFieldValue.text, targetRange.min).first
                                val eLn = EditorTextTransforms.computeLineAndColumn(textFieldValue.text, targetRange.max).first
                                onAskAtonSelection?.invoke(action, snippet, sLn, eLn)
                            }
                        )
                    }
                }
            }
        }

        // Extra Keys / Symbols Bar (editable code only)
        if (!isReadOnly && !isMarkdownPreview) {
            HorizontalDivider(color = ideColors.border)
            Surface(
                color = ideColors.panelBg,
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
                            shape = RoundedCornerShape(6.dp),
                            color = if (enabled) ideColors.keycapBg else ideColors.keycapBg.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, ideColors.border.copy(alpha = if (enabled) 0.8f else 0.35f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = enabled, onClick = onClick)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = AtonMonoTypography.small.copy(fontWeight = FontWeight.Medium),
                                    color = if (enabled) ideColors.text else ideColors.muted.copy(alpha = 0.5f)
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
                        val activeComp = completionContext
                        if (activeComp != null) {
                            val item = activeComp.items[autocompleteSelectedIdx.coerceIn(0, activeComp.items.lastIndex)]
                            applyCompletion(item)
                        } else {
                            val sel = textFieldValue.selection
                            if (!sel.collapsed && textFieldValue.text.substring(sel.min, sel.max).contains('\n')) {
                                val (updated, range) = EditorTextTransforms.indentLines(
                                    textFieldValue.text,
                                    sel.start,
                                    sel.end,
                                    tabSize,
                                    insertSpaces
                                )
                                applyTransformedEdit(updated, range)
                            } else {
                                val (updated, cursor) = EditorInputProcessor.insertTabAtCursor(
                                    textFieldValue.text,
                                    sel.start,
                                    sel.end,
                                    tabSize,
                                    insertSpaces
                                )
                                applyTransformedEdit(updated, TextRange(cursor))
                            }
                        }
                    }
                    KeyChip("<-Tab") {
                        val (updated, range) = EditorTextTransforms.unindentLines(
                            textFieldValue.text,
                            textFieldValue.selection.start,
                            textFieldValue.selection.end,
                            tabSize
                        )
                        applyTransformedEdit(updated, range)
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
                            shape = RoundedCornerShape(6.dp),
                            color = ideColors.selection,
                            border = BorderStroke(1.dp, ideColors.accent.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { showTextOpsMenu = true }
                                .testTag("editor_actions_more")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.MoreHoriz,
                                    contentDescription = "Code menu",
                                    tint = ideColors.accentTextLight,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        IdeCodeMenuPopup(
                            expanded = showTextOpsMenu,
                            isReadOnly = isReadOnly,
                            hasSelection = !textFieldValue.selection.collapsed,
                            hasAnyFolds = foldRegions.isNotEmpty(),
                            wordWrap = wordWrap,
                            supportsReformat = CodeFormatter.supportsExtension(extension),
                            hasAskAton = onAskAtonSelection != null,
                            onDismiss = { showTextOpsMenu = false },
                            onFind = {
                                showFindReplace = true
                                showReplaceField = false
                            },
                            onReplace = {
                                showFindReplace = true
                                showReplaceField = true
                            },
                            onGoToLine = { showGoToLineDialog = true },
                            onReformatCode = {
                                if (onReformatCode != null) {
                                    onReformatCode()
                                } else {
                                    CodeFormatter.format(textFieldValue.text, extension, tabSize).onSuccess { formatted ->
                                        applyTransformedEdit(formatted, TextRange.Zero)
                                    }
                                }
                            },
                            onToggleComment = {
                                val sel = textFieldValue.selection
                                val (u, r) = EditorTextTransforms.toggleLineComment(textFieldValue.text, sel.start, sel.end, extension)
                                applyTransformedEdit(u, r)
                            },
                            onDuplicateLine = {
                                val sel = textFieldValue.selection
                                val (u, r) = EditorTextTransforms.duplicateLine(textFieldValue.text, sel.start, sel.end)
                                applyTransformedEdit(u, r)
                            },
                            onDeleteLine = {
                                val sel = textFieldValue.selection
                                val (u, r) = EditorTextTransforms.deleteLine(textFieldValue.text, sel.start, sel.end)
                                applyTransformedEdit(u, r)
                            },
                            onMoveLineUp = {
                                val sel = textFieldValue.selection
                                val (u, r) = EditorTextTransforms.moveLineUp(textFieldValue.text, sel.start, sel.end)
                                applyTransformedEdit(u, r)
                            },
                            onMoveLineDown = {
                                val sel = textFieldValue.selection
                                val (u, r) = EditorTextTransforms.moveLineDown(textFieldValue.text, sel.start, sel.end)
                                applyTransformedEdit(u, r)
                            },
                            onWrapSelection = { open, close ->
                                val (u, r) = EditorTextTransforms.wrapSelectionWith(
                                    textFieldValue.text,
                                    textFieldValue.selection.start,
                                    textFieldValue.selection.end,
                                    open,
                                    close
                                )
                                applyTransformedEdit(u, r)
                            },
                            onTransformCase = { mode ->
                                val (u, r) = EditorTextTransforms.transformCase(
                                    textFieldValue.text,
                                    textFieldValue.selection.start,
                                    textFieldValue.selection.end,
                                    mode
                                )
                                applyTransformedEdit(u, r)
                            },
                            onLineAction = { label ->
                                val sel = textFieldValue.selection
                                val (u, r) = when (label) {
                                    "Join lines" -> EditorTextTransforms.joinLines(textFieldValue.text, sel.start, sel.end)
                                    "Indent" -> EditorTextTransforms.indentLines(textFieldValue.text, sel.start, sel.end, tabSize, insertSpaces)
                                    "Unindent" -> EditorTextTransforms.unindentLines(textFieldValue.text, sel.start, sel.end, tabSize)
                                    else -> EditorTextTransforms.sortLinesAscending(textFieldValue.text, sel.start, sel.end)
                                }
                                applyTransformedEdit(u, r)
                            },
                            onFoldAll = { collapsedStartLines = foldRegions.map { it.startLine }.toSet() },
                            onUnfoldAll = { collapsedStartLines = emptySet() },
                            onOpenStructure = onOpenOutline,
                            onOpenLocalHistory = onOpenLocalHistory,
                            onToggleWordWrap = onToggleWordWrap,
                            onAskAton = { action ->
                                val sel = textFieldValue.selection
                                val targetRange = if (!sel.collapsed) sel else EditorTextTransforms.selectLineAt(
                                    textFieldValue.text,
                                    sel.start,
                                    sel.end
                                )
                                val snippet = if (!targetRange.collapsed) {
                                    textFieldValue.text.substring(targetRange.min, targetRange.max)
                                } else ""
                                val sLn = EditorTextTransforms.computeLineAndColumn(textFieldValue.text, targetRange.min).first
                                val eLn = EditorTextTransforms.computeLineAndColumn(textFieldValue.text, targetRange.max).first
                                onAskAtonSelection?.invoke(action, snippet, sLn, eLn)
                            }
                        )
                    }
                }
            }
        }

        if (showBottomStatusBar) {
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
                isModified = isModified,
                onLineColumnClick = { showGoToLineDialog = true },
                onEncodingClick = onToggleEncodingBom,
                onLineEndingClick = onToggleLineEnding,
                onIndentClick = onToggleIndentStyle
            )
        }
    }

    if (showGoToLineDialog) {
        GoToLineDialog(
            maxLine = lineStarts.size,
            currentLine = cursorLine,
            onJumpToLine = { line -> jumpToLine(line) },
            onDismiss = { showGoToLineDialog = false }
        )
    }
}
