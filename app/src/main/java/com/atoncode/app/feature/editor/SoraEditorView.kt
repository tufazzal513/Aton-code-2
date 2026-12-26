package com.atoncode.app.feature.editor

import android.graphics.Typeface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import com.atoncode.app.core.ui.theme.AtonTokens
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.event.EventReceiver
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme as SoraColorScheme

/**
 * Editor E1: thin Compose wrapper around sora-editor (`io.github.rosemoe:editor`).
 *
 * E1 only OPENS and READS a file in the new editor surface: the user can type
 * and the existing tab state records the edit, but save, undo and tabs still
 * come from the old chrome and arrive in E2. The old `CodeEditorPane` stays
 * untouched and takes over whenever the Settings switch "নতুন এডিটর" (new
 * editor) is switched off, so both editors can be compared on the phone.
 *
 * The library is used unmodified as a normal Gradle dependency (LGPL 2.1).
 * Colours come from `LocalAtonTokens` only (no literals — ThemeGuardTest).
 */
@Composable
fun SoraCodeEditorPane(
    fileKey: String,
    content: String,
    isReadOnly: Boolean,
    fontSizeSp: Int,
    tabSize: Int,
    wordWrap: Boolean,
    showLineNumbers: Boolean,
    onContentChange: (String) -> Unit,
    onCursorMetricsChange: (line: Int, col: Int, selLen: Int) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val tokens = LocalAtonTokens.current
    val editorHolder = remember { arrayOfNulls<CodeEditor>(1) }
    // The newest text the editor has produced, so re-binding (theme / font /
    // word wrap change) never throws away unsaved edits.
    var latestText by remember(fileKey) { mutableStateOf(content) }
    // Last values applied to the view, so `update` only touches what changed.
    val applied = remember {
        AppliedEditorState(
            textSizeSp = fontSizeSp,
            tabSize = tabSize,
            wordWrap = wordWrap,
            lineNumbers = showLineNumbers,
            readOnly = isReadOnly,
            tokens = tokens
        )
    }

    // New file or a change from outside (disk reload, Aton tool, old chrome
    // undo) -> replace the editor text only when it really differs.
    LaunchedEffect(fileKey, content) {
        if (content != latestText) {
            latestText = content
            val editor = editorHolder[0]
            if (editor != null && editor.text.toString() != content) {
                editor.setText(content)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                CodeEditor(ctx).apply {
                    typefaceText = Typeface.MONOSPACE
                    typefaceLineNumber = Typeface.MONOSPACE
                    setTextSize(fontSizeSp.toFloat())
                    setTabWidth(tabSize.coerceAtLeast(1))
                    setWordwrap(wordWrap)
                    setLineNumberEnabled(showLineNumbers)
                    setEditable(!isReadOnly)
                    setUndoEnabled(true)
                    setHighlightBracketPair(true)
                    setCursorBlinkPeriod(500)
                    setScrollBarEnabled(true)
                    setColorScheme(buildSoraColorScheme(tokens))
                    setText(latestText)
                    subscribeEvent(
                        ContentChangeEvent::class.java,
                        EventReceiver<ContentChangeEvent> { event, _ ->
                            if (event.action != ContentChangeEvent.ACTION_SET_NEW_TEXT) {
                                val updated = this@apply.text.toString()
                                latestText = updated
                                onContentChange(updated)
                            }
                        }
                    )
                    subscribeEvent(
                        SelectionChangeEvent::class.java,
                        EventReceiver<SelectionChangeEvent> { event, _ ->
                            val selLen = kotlin.math.abs(event.right.index - event.left.index)
                            onCursorMetricsChange(
                                event.left.line + 1,
                                event.left.column + 1,
                                selLen
                            )
                        }
                    )
                    editorHolder[0] = this
                }
            },
            update = { editor ->
                if (fontSizeSp != applied.textSizeSp) {
                    applied.textSizeSp = fontSizeSp
                    editor.setTextSize(fontSizeSp.toFloat())
                }
                if (tabSize != applied.tabSize) {
                    applied.tabSize = tabSize
                    editor.setTabWidth(tabSize.coerceAtLeast(1))
                }
                if (wordWrap != applied.wordWrap) {
                    applied.wordWrap = wordWrap
                    editor.setWordwrap(wordWrap)
                }
                if (showLineNumbers != applied.lineNumbers) {
                    applied.lineNumbers = showLineNumbers
                    editor.setLineNumberEnabled(showLineNumbers)
                }
                if (isReadOnly != applied.readOnly) {
                    applied.readOnly = isReadOnly
                    editor.setEditable(!isReadOnly)
                }
                if (tokens != applied.tokens) {
                    applied.tokens = tokens
                    editor.setColorScheme(buildSoraColorScheme(tokens))
                }
                val desired = latestText
                if (editor.text.toString() != desired) {
                    editor.setText(desired)
                }
            },
            onRelease = { editor ->
                if (editorHolder[0] === editor) editorHolder[0] = null
                runCatching { editor.release() }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** Values already pushed into the live [CodeEditor] instance. */
private class AppliedEditorState(
    var textSizeSp: Int,
    var tabSize: Int,
    var wordWrap: Boolean,
    var lineNumbers: Boolean,
    var readOnly: Boolean,
    var tokens: AtonTokens
)

/**
 * Maps our theme tokens to sora-editor's colour slots so the new editor
 * matches the active Aton theme. Syntax slots + TextMate spans follow in E3.
 */
private fun buildSoraColorScheme(tokens: AtonTokens): SoraColorScheme {
    val editor = tokens.editor
    val scheme = SoraColorScheme()
    scheme.setColor(SoraColorScheme.WHOLE_BACKGROUND, editor.background.toArgb())
    scheme.setColor(SoraColorScheme.TEXT_NORMAL, editor.text.toArgb())
    scheme.setColor(SoraColorScheme.LINE_NUMBER_BACKGROUND, editor.gutter.toArgb())
    scheme.setColor(SoraColorScheme.LINE_NUMBER, editor.muted.toArgb())
    scheme.setColor(SoraColorScheme.LINE_NUMBER_CURRENT, editor.gutterActive.toArgb())
    scheme.setColor(SoraColorScheme.LINE_DIVIDER, tokens.line.border.toArgb())
    scheme.setColor(SoraColorScheme.CURRENT_LINE, editor.currentLine.toArgb())
    scheme.setColor(SoraColorScheme.SELECTED_TEXT_BACKGROUND, editor.selection.toArgb())
    scheme.setColor(SoraColorScheme.MATCHED_TEXT_BACKGROUND, editor.matchedBracket.toArgb())
    scheme.setColor(SoraColorScheme.SCROLL_BAR_TRACK, editor.panel.toArgb())
    scheme.setColor(SoraColorScheme.SCROLL_BAR_THUMB, editor.gutterActive.toArgb())
    scheme.setColor(SoraColorScheme.LINE_NUMBER_PANEL, editor.panel.toArgb())
    scheme.setColor(SoraColorScheme.LINE_NUMBER_PANEL_TEXT, editor.text.toArgb())
    scheme.setColor(SoraColorScheme.BLOCK_LINE, editor.currentLine.toArgb())
    scheme.setColor(SoraColorScheme.BLOCK_LINE_CURRENT, editor.gutterActive.toArgb())
    scheme.setColor(SoraColorScheme.HIGHLIGHTED_DELIMITERS_FOREGROUND, editor.matchedBracket.toArgb())
    scheme.setColor(SoraColorScheme.HIGHLIGHTED_DELIMITERS_BACKGROUND, editor.currentLine.toArgb())
    scheme.setColor(SoraColorScheme.HIGHLIGHTED_DELIMITERS_BORDER, editor.matchedBracket.toArgb())
    scheme.setColor(SoraColorScheme.UNDERLINE, editor.text.toArgb())
    return scheme
}
