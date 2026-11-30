package com.atoncode.app.feature.editor

import androidx.compose.ui.text.TextRange

data class EditorSnapshot(
    val text: String,
    val selection: TextRange
)

/**
 * Bounded Undo/Redo history stack for the mobile code editor.
 */
class EditorHistoryManager(
    initialText: String,
    private val maxDepth: Int = 80
) {
    private val undoStack = ArrayDeque<EditorSnapshot>()
    private val redoStack = ArrayDeque<EditorSnapshot>()
    private var current = EditorSnapshot(initialText, TextRange.Zero)

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun reset(newText: String) {
        undoStack.clear()
        redoStack.clear()
        current = EditorSnapshot(newText, TextRange.Zero)
    }

    fun recordEdit(newText: String, selection: TextRange) {
        if (newText == current.text) {
            current = current.copy(selection = selection)
            return
        }
        undoStack.addLast(current)
        if (undoStack.size > maxDepth) {
            undoStack.removeFirst()
        }
        redoStack.clear()
        current = EditorSnapshot(newText, selection)
    }

    fun undo(): EditorSnapshot? {
        if (undoStack.isEmpty()) return null
        redoStack.addLast(current)
        current = undoStack.removeLast()
        return current
    }

    fun redo(): EditorSnapshot? {
        if (redoStack.isEmpty()) return null
        undoStack.addLast(current)
        current = redoStack.removeLast()
        return current
    }
}
