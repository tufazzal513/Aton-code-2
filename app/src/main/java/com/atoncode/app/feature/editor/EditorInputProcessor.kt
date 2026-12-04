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

    private val htmlVoidTags = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input",
        "link", "meta", "param", "source", "track", "wbr"
    )

    private val openingHtmlTagRegex = Regex("""<([a-zA-Z][a-zA-Z0-9-]*)(?:\s[^>]*)?>$""")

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
                val after = nextText.substring(nextCursor)
                val unit = if (insertSpaces) " ".repeat(tabSize.coerceIn(1, 8)) else "\t"

                // Check for HTML opening tag (not self-closing, not closing, not void)
                val htmlMatch = if (!trimmedBefore.endsWith("/>")) {
                    openingHtmlTagRegex.find(trimmedBefore)
                } else null
                val openHtmlTag = htmlMatch?.groupValues?.getOrNull(1)?.lowercase()
                    ?.takeIf { it !in htmlVoidTags }

                // If pressing Enter directly between <tag> and </tag> -> expand onto indented middle line
                if (openHtmlTag != null && after.trimStart().startsWith("</$openHtmlTag", ignoreCase = true)) {
                    val before = nextText.substring(0, nextCursor)
                    val middleIndent = baseIndent + unit
                    val trimmedAfter = after.trimStart()
                    val updated = "$before$middleIndent\n$baseIndent$trimmedAfter"
                    return updated to (nextCursor + middleIndent.length)
                }

                val needsExtraIndent = trimmedBefore.endsWith("{") ||
                    trimmedBefore.endsWith("(") ||
                    trimmedBefore.endsWith("[") ||
                    trimmedBefore.endsWith(":") ||
                    openHtmlTag != null
                val extraIndent = if (needsExtraIndent) unit else ""
                val fullIndent = baseIndent + extraIndent
                if (fullIndent.isNotEmpty()) {
                    val before = nextText.substring(0, nextCursor)
                    return (before + fullIndent + after) to (nextCursor + fullIndent.length)
                }
                return nextText to nextCursor
            }

            if (autoCloseBrackets) {
                // HTML auto-close tag when typing '>' on an opening tag (non-void, non-self-closing)
                if (inserted == '>') {
                    val lineStart = nextText.lastIndexOf('\n', (nextCursor - 2).coerceAtLeast(0)).let {
                        if (it < 0) 0 else it + 1
                    }
                    val searchStart = maxOf(lineStart, (nextCursor - 256).coerceAtLeast(0))
                    val lastLt = nextText.lastIndexOf('<', (nextCursor - 1).coerceAtLeast(0))
                    if (lastLt >= searchStart) {
                        val tagSnippet = nextText.substring(lastLt, nextCursor)
                        val hasPreviousGt = tagSnippet.indexOf('>') in 0 until (tagSnippet.length - 1)
                        val isClosingOrDecl = tagSnippet.startsWith("</") ||
                            tagSnippet.startsWith("<!") ||
                            tagSnippet.startsWith("<?") ||
                            tagSnippet.endsWith("/>")
                        if (!hasPreviousGt && !isClosingOrDecl) {
                            val tagMatch = openingHtmlTagRegex.find(tagSnippet)
                            val tagName = tagMatch?.groupValues?.getOrNull(1)
                            if (tagName != null && tagName.lowercase() !in htmlVoidTags) {
                                val after = nextText.substring(nextCursor)
                                if (!after.startsWith("</$tagName>", ignoreCase = true)) {
                                    val before = nextText.substring(0, nextCursor)
                                    return (before + "</$tagName>" + after) to nextCursor
                                }
                            }
                        }
                    }
                }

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
