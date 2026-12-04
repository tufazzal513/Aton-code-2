package com.atoncode.app.feature.editor

object EditorInputProcessor {

    private val bracketPairs = mapOf(
        '(' to ')',
        '[' to ']',
        '{' to '}',
        '"' to '"',
        '\'' to '\''
    )

    private val closingBrackets = setOf(')', ']', '}')

    fun processTextEdit(
        prevText: String,
        prevCursor: Int,
        nextText: String,
        nextCursor: Int,
        autoCloseBrackets: Boolean,
        tabSize: Int,
        insertSpaces: Boolean
    ): Pair<String, Int> {
        val delta = nextText.length - prevText.length
        if (delta == 1 && nextCursor == prevCursor + 1 && prevCursor in 0..prevText.length) {
            val inserted = nextText[prevCursor]

            // Auto-indent on Enter
            if (inserted == '\n') {
                val lineStart = prevText.lastIndexOf('\n', (prevCursor - 1).coerceAtLeast(0)).let {
                    if (prevCursor == 0 || it < 0) 0 else it + 1
                }
                val currentLinePrefix = prevText.substring(lineStart, prevCursor)
                val baseIndent = currentLinePrefix.takeWhile { it == ' ' || it == '\t' }
                val trimmedBefore = currentLinePrefix.trimEnd()
                val needsExtraIndent = trimmedBefore.endsWith("{") ||
                    trimmedBefore.endsWith("(") ||
                    trimmedBefore.endsWith("[") ||
                    trimmedBefore.endsWith(":")
                val unit = if (insertSpaces) " ".repeat(tabSize.coerceIn(1, 8)) else "\t"
                val extraIndent = if (needsExtraIndent) unit else ""
                val fullIndent = baseIndent + extraIndent
                if (fullIndent.isNotEmpty()) {
                    val before = nextText.substring(0, nextCursor)
                    val after = nextText.substring(nextCursor)
                    return (before + fullIndent + after) to (nextCursor + fullIndent.length)
                }
                return nextText to nextCursor
            }

            if (autoCloseBrackets) {
                // Skip over matching closing bracket if already present right after cursor
                if (inserted in closingBrackets && prevCursor < prevText.length && prevText[prevCursor] == inserted) {
                    return prevText to (prevCursor + 1)
                }

                // Auto-close opening brackets/quotes when followed by end, whitespace, or closing delimiter
                val closing = bracketPairs[inserted]
                if (closing != null) {
                    val nextChar = prevText.getOrNull(prevCursor)
                    val shouldAutoClose = nextChar == null ||
                        nextChar.isWhitespace() ||
                        nextChar in setOf(')', ']', '}', ',', ';', ':')
                    if (shouldAutoClose) {
                        val before = nextText.substring(0, nextCursor)
                        val after = nextText.substring(nextCursor)
                        return (before + closing + after) to nextCursor
                    }
                }
            }
        } else if (delta == -1 && autoCloseBrackets && nextCursor == prevCursor - 1 && nextCursor >= 0 && prevCursor < prevText.length) {
            // Delete matching empty pair on backspace
            val deletedChar = prevText[nextCursor]
            val expectedClosing = bracketPairs[deletedChar]
            val charAfter = prevText[prevCursor]
            if (expectedClosing != null && charAfter == expectedClosing) {
                val updated = nextText.removeRange(nextCursor, nextCursor + 1)
                return updated to nextCursor
            }
        }

        return nextText to nextCursor
    }

    fun insertTabAtCursor(
        text: String,
        selStart: Int,
        selEnd: Int,
        tabSize: Int,
        insertSpaces: Boolean
    ): Pair<String, Int> {
        val min = minOf(selStart, selEnd).coerceIn(0, text.length)
        val max = maxOf(selStart, selEnd).coerceIn(min, text.length)
        val indent = if (insertSpaces) " ".repeat(tabSize.coerceIn(1, 8)) else "\t"
        val updated = text.substring(0, min) + indent + text.substring(max)
        return updated to (min + indent.length)
    }
}
