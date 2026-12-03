package com.atoncode.app.feature.chat

sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class CodeFence(val language: String, val code: String, val isClosed: Boolean = true) : MarkdownBlock
    data class Blockquote(val lines: List<String>) : MarkdownBlock
    data class ListBlock(val ordered: Boolean, val items: List<MarkdownListItem>) : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data object Divider : MarkdownBlock
}

data class MarkdownListItem(
    val indentLevel: Int,
    val marker: String,
    val text: String
)

sealed interface InlineSpan {
    data class Text(val text: String) : InlineSpan
    data class Bold(val text: String) : InlineSpan
    data class Italic(val text: String) : InlineSpan
    data class BoldItalic(val text: String) : InlineSpan
    data class Strikethrough(val text: String) : InlineSpan
    data class Code(val text: String) : InlineSpan
    data class Link(val label: String, val url: String) : InlineSpan
}

/**
 * Pure-Kotlin safe Markdown parser supporting headings, fenced code blocks (including unclosed
 * streaming fences), lists, tables, blockquotes, horizontal rules, inline code, emphasis,
 * strikethrough, and http/https links. Does not interpret or execute raw HTML.
 */
object MarkdownParser {

    private const val MAX_MARKDOWN_PARSE_LENGTH = 80_000
    private const val MAX_INLINE_PARSE_LENGTH = 20_000

    private val headingRegex = Regex("^(#{1,6})\\s+(.+)$")
    private val dividerRegex = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")
    private val orderedListRegex = Regex("^(\\s*)(\\d+[.)])\\s+(.*)$")
    private val unorderedListRegex = Regex("^(\\s*)[-+*]\\s+(.*)$")
    private val tableSeparatorRegex = Regex("^\\s*\\|?(\\s*:?-{3,}:?\\s*\\|)+(\\s*:?-{3,}:?\\s*\\|?)?\\s*$")

    fun parseBlocks(markdown: String): List<MarkdownBlock> {
        if (markdown.isEmpty()) return emptyList()
        if (markdown.length > MAX_MARKDOWN_PARSE_LENGTH) {
            return markdown.chunked(20_000).map { MarkdownBlock.Paragraph(it) }
        }
        return runCatching {
            parseBlocksInternal(markdown)
        }.getOrElse {
            listOf(MarkdownBlock.Paragraph(markdown))
        }
    }

    private fun parseBlocksInternal(markdown: String): List<MarkdownBlock> {
        val lines = markdown.replace("\r\n", "\n").split("\n")
        val blocks = mutableListOf<MarkdownBlock>()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // 1. Fenced code block (``` or ~~~), including unclosed during streaming
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                val fenceChar = if (trimmed.startsWith("```")) '`' else '~'
                val fenceLen = trimmed.takeWhile { it == fenceChar }.length
                val lang = trimmed.drop(fenceLen).trim()
                val codeLines = mutableListOf<String>()
                i++
                var closed = false
                while (i < lines.size) {
                    val cur = lines[i].trim()
                    if (cur.startsWith(fenceChar.toString().repeat(fenceLen)) && cur.dropWhile { it == fenceChar }.isBlank()) {
                        closed = true
                        i++
                        break
                    }
                    codeLines.add(lines[i])
                    i++
                }
                blocks.add(MarkdownBlock.CodeFence(language = lang, code = codeLines.joinToString("\n"), isClosed = closed))
                continue
            }

            // 2. Heading
            val headingMatch = headingRegex.matchEntire(trimmed)
            if (headingMatch != null) {
                val level = headingMatch.groupValues[1].length
                val text = headingMatch.groupValues[2].trimEnd('#').trim()
                blocks.add(MarkdownBlock.Heading(level, text))
                i++
                continue
            }

            // 3. Divider
            if (dividerRegex.matches(trimmed)) {
                blocks.add(MarkdownBlock.Divider)
                i++
                continue
            }

            // 4. Table (header line + separator line)
            if (line.contains('|') && i + 1 < lines.size && tableSeparatorRegex.matches(lines[i + 1])) {
                val headers = splitTableRow(line)
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].contains('|') && lines[i].trim().isNotEmpty()) {
                    rows.add(splitTableRow(lines[i]))
                    i++
                }
                blocks.add(MarkdownBlock.Table(headers, rows))
                continue
            }

            // 5. Blockquote
            if (trimmed.startsWith(">")) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quoteLines.add(lines[i].trim().removePrefix(">").trimStart())
                    i++
                }
                blocks.add(MarkdownBlock.Blockquote(quoteLines))
                continue
            }

            // 6. Ordered list
            val orderedMatch = orderedListRegex.matchEntire(line)
            if (orderedMatch != null) {
                val items = mutableListOf<MarkdownListItem>()
                while (i < lines.size) {
                    val m = orderedListRegex.matchEntire(lines[i]) ?: break
                    val indent = m.groupValues[1].length / 2
                    items.add(MarkdownListItem(indent, m.groupValues[2], m.groupValues[3]))
                    i++
                }
                blocks.add(MarkdownBlock.ListBlock(ordered = true, items = items))
                continue
            }

            // 7. Unordered list
            val unorderedMatch = unorderedListRegex.matchEntire(line)
            if (unorderedMatch != null) {
                val items = mutableListOf<MarkdownListItem>()
                while (i < lines.size) {
                    val m = unorderedListRegex.matchEntire(lines[i]) ?: break
                    val indent = m.groupValues[1].length / 2
                    items.add(MarkdownListItem(indent, "•", m.groupValues[2]))
                    i++
                }
                blocks.add(MarkdownBlock.ListBlock(ordered = false, items = items))
                continue
            }

            // 8. Paragraph until next blank or block opener
            val paraLines = mutableListOf<String>()
            while (i < lines.size) {
                val cur = lines[i]
                val curTrim = cur.trim()
                if (paraLines.isNotEmpty()) {
                    if (curTrim.isEmpty()) break
                    if (curTrim.startsWith("```") || curTrim.startsWith("~~~")) break
                    if (headingRegex.matches(curTrim) || dividerRegex.matches(curTrim)) break
                    if (curTrim.startsWith(">")) break
                    if (orderedListRegex.matches(cur) || unorderedListRegex.matches(cur)) break
                    if (cur.contains('|') && i + 1 < lines.size && tableSeparatorRegex.matches(lines[i + 1])) break
                }
                paraLines.add(cur)
                i++
            }
            if (paraLines.isNotEmpty()) {
                blocks.add(MarkdownBlock.Paragraph(paraLines.joinToString("\n")))
            }
        }

        return blocks
    }

    private fun splitTableRow(row: String): List<String> {
        var trimmed = row.trim()
        if (trimmed.startsWith("|")) trimmed = trimmed.drop(1)
        if (trimmed.endsWith("|")) trimmed = trimmed.dropLast(1)
        return trimmed.split("|").map { it.trim() }
    }

    fun parseInline(text: String): List<InlineSpan> {
        if (text.isEmpty()) return emptyList()
        if (text.length > MAX_INLINE_PARSE_LENGTH) return listOf(InlineSpan.Text(text))
        return runCatching {
            parseInlineInternal(text)
        }.getOrElse {
            listOf(InlineSpan.Text(text))
        }
    }

    private fun parseInlineInternal(text: String): List<InlineSpan> {
        val spans = mutableListOf<InlineSpan>()
        var idx = 0
        val plain = StringBuilder()

        fun flushPlain() {
            if (plain.isNotEmpty()) {
                spans.add(InlineSpan.Text(plain.toString()))
                plain.clear()
            }
        }

        while (idx < text.length) {
            // Inline code `...`
            if (text[idx] == '`') {
                val end = text.indexOf('`', startIndex = idx + 1)
                if (end > idx + 1) {
                    flushPlain()
                    spans.add(InlineSpan.Code(text.substring(idx + 1, end)))
                    idx = end + 1
                    continue
                }
            }

            // Markdown link [label](url) - only permit http:// or https:// URLs
            if (text[idx] == '[') {
                val closeBracket = text.indexOf(']', startIndex = idx + 1)
                if (closeBracket > idx + 1 && closeBracket + 1 < text.length && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', startIndex = closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        val label = text.substring(idx + 1, closeBracket)
                        val url = text.substring(closeBracket + 2, closeParen).trim()
                        if (isSafeHttpUrl(url)) {
                            flushPlain()
                            spans.add(InlineSpan.Link(label, url))
                            idx = closeParen + 1
                            continue
                        }
                    }
                }
            }

            // Bold+Italic ***...***
            if (text.startsWith("***", idx)) {
                val end = text.indexOf("***", startIndex = idx + 3)
                if (end > idx + 3) {
                    flushPlain()
                    spans.add(InlineSpan.BoldItalic(text.substring(idx + 3, end)))
                    idx = end + 3
                    continue
                }
            }

            // Bold **...** or __...__
            if (text.startsWith("**", idx) || text.startsWith("__", idx)) {
                val marker = text.substring(idx, idx + 2)
                val end = text.indexOf(marker, startIndex = idx + 2)
                if (end > idx + 2) {
                    flushPlain()
                    spans.add(InlineSpan.Bold(text.substring(idx + 2, end)))
                    idx = end + 2
                    continue
                }
            }

            // Strikethrough ~~...~~
            if (text.startsWith("~~", idx)) {
                val end = text.indexOf("~~", startIndex = idx + 2)
                if (end > idx + 2) {
                    flushPlain()
                    spans.add(InlineSpan.Strikethrough(text.substring(idx + 2, end)))
                    idx = end + 2
                    continue
                }
            }

            // Italic *...* or _..._
            if (text[idx] == '*' || text[idx] == '_') {
                val marker = text[idx]
                val end = text.indexOf(marker, startIndex = idx + 1)
                if (end > idx + 1 && !text.substring(idx + 1, end).contains('\n')) {
                    flushPlain()
                    spans.add(InlineSpan.Italic(text.substring(idx + 1, end)))
                    idx = end + 1
                    continue
                }
            }

            plain.append(text[idx])
            idx++
        }
        flushPlain()
        return spans
    }

    fun isSafeHttpUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.startsWith("https://") || lower.startsWith("http://")
    }
}
