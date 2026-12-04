package com.atoncode.app.feature.editor

import androidx.compose.ui.text.input.OffsetMapping

data class FoldRegion(
    val startLine: Int,
    val endLine: Int,
    val foldStartOffset: Int,
    val foldEndOffset: Int,
    val label: String
)

data class CollapsedFoldSpan(
    val startOffset: Int,
    val endOffset: Int,
    val startLine: Int,
    val endLine: Int,
    val hiddenLinesCount: Int
)

enum class DiagnosticSeverity {
    ERROR,
    WARNING,
    INFO
}

data class CodeDiagnostic(
    val lineNumber: Int,
    val column: Int = 1,
    val severity: DiagnosticSeverity,
    val message: String,
    val code: String = ""
)

enum class CompletionKind(val badge: String) {
    KEYWORD("K"),
    FUNCTION("F"),
    SYMBOL("V"),
    TAG("T"),
    ATTRIBUTE("A"),
    SNIPPET("S")
}

data class CompletionItem(
    val insertText: String,
    val label: String,
    val detail: String,
    val kind: CompletionKind,
    val cursorBackOffset: Int = 0
)

data class CompletionContext(
    val replaceStart: Int,
    val replaceEnd: Int,
    val prefix: String,
    val items: List<CompletionItem>
)

class FoldOffsetMapping(
    private val rawLength: Int,
    private val transLength: Int,
    private val spans: List<CollapsedFoldSpan>,
    private val placeholderLength: Int
) : OffsetMapping {

    override fun originalToTransformed(offset: Int): Int {
        val clamped = offset.coerceIn(0, rawLength)
        if (spans.isEmpty()) return clamped
        var origPos = 0
        var transPos = 0
        for (span in spans) {
            val transStart = transPos + (span.startOffset - origPos)
            if (clamped <= span.startOffset) {
                return (transPos + (clamped - origPos)).coerceIn(0, transLength)
            }
            if (clamped < span.endOffset) {
                val spanLen = (span.endOffset - span.startOffset).coerceAtLeast(1)
                val rel = ((clamped - span.startOffset).toLong() * placeholderLength / spanLen).toInt()
                return (transStart + rel).coerceIn(0, transLength)
            }
            origPos = span.endOffset
            transPos = transStart + placeholderLength
        }
        return (transPos + (clamped - origPos)).coerceIn(0, transLength)
    }

    override fun transformedToOriginal(offset: Int): Int {
        val clamped = offset.coerceIn(0, transLength)
        if (spans.isEmpty()) return clamped
        var origPos = 0
        var transPos = 0
        for (span in spans) {
            val transStart = transPos + (span.startOffset - origPos)
            val transEnd = transStart + placeholderLength
            if (clamped <= transStart) {
                return (origPos + (clamped - transPos)).coerceIn(0, rawLength)
            }
            if (clamped < transEnd) {
                val spanLen = span.endOffset - span.startOffset
                val rel = ((clamped - transStart).toLong() * spanLen / placeholderLength.coerceAtLeast(1)).toInt()
                return (span.startOffset + rel).coerceIn(0, rawLength)
            }
            origPos = span.endOffset
            transPos = transEnd
        }
        return (origPos + (clamped - transPos)).coerceIn(0, rawLength)
    }
}

object CodeFoldingEngine {

    const val FOLD_PLACEHOLDER = " ... "
    private const val MAX_FOLD_TEXT_LENGTH = 60_000

    private val htmlVoidTags = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input",
        "link", "meta", "param", "source", "track", "wbr"
    )

    fun detectFoldRegions(text: String, language: CodeLanguage): List<FoldRegion> {
        if (text.isEmpty() || text.length > MAX_FOLD_TEXT_LENGTH) return emptyList()
        val lineStarts = computeLineStarts(text)
        val regions = when (language) {
            CodeLanguage.PYTHON, CodeLanguage.YAML -> detectIndentFolds(text, lineStarts)
            CodeLanguage.HTML, CodeLanguage.XML -> detectHtmlAndCommentFolds(text, lineStarts)
            CodeLanguage.MARKDOWN, CodeLanguage.TEXT -> emptyList()
            else -> detectBraceAndCommentFolds(text, lineStarts)
        }
        return regions
            .distinctBy { it.startLine }
            .sortedBy { it.startLine }
    }

    fun resolveCollapsedSpans(
        regions: List<FoldRegion>,
        foldedStartLines: Set<Int>
    ): List<CollapsedFoldSpan> {
        if (regions.isEmpty() || foldedStartLines.isEmpty()) return emptyList()
        val selected = regions
            .filter { it.startLine in foldedStartLines && it.foldEndOffset > it.foldStartOffset }
            .sortedBy { it.foldStartOffset }
        val result = ArrayList<CollapsedFoldSpan>(selected.size)
        var lastEnd = -1
        for (region in selected) {
            if (region.foldStartOffset < lastEnd) continue
            result.add(
                CollapsedFoldSpan(
                    startOffset = region.foldStartOffset,
                    endOffset = region.foldEndOffset,
                    startLine = region.startLine,
                    endLine = region.endLine,
                    hiddenLinesCount = (region.endLine - region.startLine).coerceAtLeast(1)
                )
            )
            lastEnd = region.foldEndOffset
        }
        return result
    }

    fun hiddenLineIndices(spans: List<CollapsedFoldSpan>): Set<Int> {
        if (spans.isEmpty()) return emptySet()
        val hidden = HashSet<Int>()
        for (span in spans) {
            for (ln in (span.startLine + 1)..span.endLine) {
                hidden.add(ln)
            }
        }
        return hidden
    }

    private fun detectBraceAndCommentFolds(text: String, lineStarts: IntArray): List<FoldRegion> {
        val regions = ArrayList<FoldRegion>()
        val braceStack = ArrayDeque<Int>()
        var i = 0
        val len = text.length
        while (i < len) {
            val ch = text[i]
            if (ch == '"' || ch == '\'') {
                i++
                while (i < len) {
                    val c = text[i]
                    if (c == '\\') {
                        i += 2
                        continue
                    }
                    if (c == ch || c == '\n') {
                        i++
                        break
                    }
                    i++
                }
                continue
            }
            if (ch == '/' && i + 1 < len && text[i + 1] == '/') {
                val nl = text.indexOf('\n', i + 2)
                i = if (nl >= 0) nl + 1 else len
                continue
            }
            if (ch == '/' && i + 1 < len && text[i + 1] == '*') {
                val close = text.indexOf("*/", i + 2)
                val closeIdx = if (close >= 0) close else len
                val startLine = lineOfOffset(lineStarts, i)
                val endLine = lineOfOffset(lineStarts, closeIdx)
                if (endLine - startLine >= 2 && closeIdx > i + 2) {
                    regions.add(
                        FoldRegion(
                            startLine = startLine,
                            endLine = endLine,
                            foldStartOffset = i + 2,
                            foldEndOffset = closeIdx,
                            label = "/*...*/"
                        )
                    )
                }
                i = if (close >= 0) close + 2 else len
                continue
            }
            if (ch == '{') {
                braceStack.addLast(i)
            } else if (ch == '}' && braceStack.isNotEmpty()) {
                val openIdx = braceStack.removeLast()
                val startLine = lineOfOffset(lineStarts, openIdx)
                val endLine = lineOfOffset(lineStarts, i)
                if (endLine - startLine >= 2 && i > openIdx + 1) {
                    regions.add(
                        FoldRegion(
                            startLine = startLine,
                            endLine = endLine,
                            foldStartOffset = openIdx + 1,
                            foldEndOffset = i,
                            label = "{...}"
                        )
                    )
                }
            }
            i++
        }
        return regions
    }

    private fun detectHtmlAndCommentFolds(text: String, lineStarts: IntArray): List<FoldRegion> {
        val regions = ArrayList<FoldRegion>()
        val tagStack = ArrayDeque<Pair<String, Int>>() // tagName to offset after '>'
        var i = 0
        val len = text.length
        while (i < len) {
            if (text.startsWith("<!--", i)) {
                val close = text.indexOf("-->", i + 4)
                val closeIdx = if (close >= 0) close else len
                val startLine = lineOfOffset(lineStarts, i)
                val endLine = lineOfOffset(lineStarts, closeIdx)
                if (endLine - startLine >= 2 && closeIdx > i + 4) {
                    regions.add(
                        FoldRegion(
                            startLine = startLine,
                            endLine = endLine,
                            foldStartOffset = i + 4,
                            foldEndOffset = closeIdx,
                            label = "<!--...-->"
                        )
                    )
                }
                i = if (close >= 0) close + 3 else len
                continue
            }
            if (text[i] == '<' && i + 1 < len) {
                val isClosing = text[i + 1] == '/'
                val nameStart = if (isClosing) i + 2 else i + 1
                if (nameStart < len && text[nameStart].isLetter()) {
                    var nameEnd = nameStart
                    while (nameEnd < len && (text[nameEnd].isLetterOrDigit() || text[nameEnd] == '-' || text[nameEnd] == ':')) {
                        nameEnd++
                    }
                    val tagName = text.substring(nameStart, nameEnd).lowercase()
                    val gt = text.indexOf('>', nameEnd)
                    if (gt > nameEnd) {
                        val selfClosing = text[gt - 1] == '/' || tagName in htmlVoidTags
                        if (isClosing) {
                            while (tagStack.isNotEmpty()) {
                                val top = tagStack.removeLast()
                                if (top.first == tagName) {
                                    val startLine = lineOfOffset(lineStarts, top.second - 1)
                                    val endLine = lineOfOffset(lineStarts, i)
                                    if (endLine - startLine >= 2 && i > top.second) {
                                        regions.add(
                                            FoldRegion(
                                                startLine = startLine,
                                                endLine = endLine,
                                                foldStartOffset = top.second,
                                                foldEndOffset = i,
                                                label = "<$tagName>...</$tagName>"
                                            )
                                        )
                                    }
                                    break
                                }
                            }
                        } else if (!selfClosing) {
                            tagStack.addLast(tagName to (gt + 1))
                        }
                        i = gt + 1
                        continue
                    }
                }
            }
            i++
        }
        return regions
    }

    private fun detectIndentFolds(text: String, lineStarts: IntArray): List<FoldRegion> {
        val regions = ArrayList<FoldRegion>()
        val totalLines = lineStarts.size
        fun lineEnd(lineIdx: Int): Int = if (lineIdx < totalLines - 1) lineStarts[lineIdx + 1] - 1 else text.length
        fun indentOf(lineIdx: Int): Int {
            val start = lineStarts[lineIdx]
            val end = lineEnd(lineIdx)
            var p = start
            var spaces = 0
            while (p < end && (text[p] == ' ' || text[p] == '\t')) {
                spaces += if (text[p] == '\t') 4 else 1
                p++
            }
            return if (p == end || text[p] == '#') -1 else spaces
        }

        for (lineIdx in 0 until totalLines - 1) {
            val start = lineStarts[lineIdx]
            val end = lineEnd(lineIdx)
            val indent = indentOf(lineIdx)
            if (indent < 0) continue
            val trimmed = text.substring(start, end).trimEnd()
            if (!trimmed.endsWith(":")) continue

            var lastChildLine = -1
            for (j in (lineIdx + 1) until totalLines) {
                val childIndent = indentOf(j)
                if (childIndent < 0) continue
                if (childIndent > indent) {
                    lastChildLine = j
                } else {
                    break
                }
            }
            if (lastChildLine - lineIdx >= 2) {
                val foldEnd = lineEnd(lastChildLine)
                if (foldEnd > end) {
                    regions.add(
                        FoldRegion(
                            startLine = lineIdx,
                            endLine = lastChildLine,
                            foldStartOffset = end,
                            foldEndOffset = foldEnd,
                            label = "..."
                        )
                    )
                }
            }
        }
        return regions
    }

    internal fun computeLineStarts(text: String): IntArray {
        val starts = ArrayList<Int>(64)
        starts.add(0)
        for (i in text.indices) {
            if (text[i] == '\n') starts.add(i + 1)
        }
        return starts.toIntArray()
    }

    internal fun lineOfOffset(lineStarts: IntArray, offset: Int): Int {
        var low = 0
        var high = lineStarts.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val s = lineStarts[mid]
            if (s <= offset) {
                if (mid == lineStarts.lastIndex || lineStarts[mid + 1] > offset) return mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return 0
    }
}

object CodeDiagnosticsAnalyzer {

    private const val MAX_ANALYZE_LENGTH = 60_000
    private const val MAX_DIAGNOSTICS = 100
    private val todoRegex = Regex("\\b(TODO|FIXME)\\b", RegexOption.IGNORE_CASE)
    private val jsonTrailingCommaRegex = Regex(",\\s*[}\\]]")
    private val strictJson = kotlinx.serialization.json.Json { isLenient = false }
    private val cssEmptyBlockRegex = Regex("\\{\\s*(?:/\\*[\\s\\S]*?\\*/\\s*)*\\}")
    private val htmlVoidTags = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input",
        "link", "meta", "param", "source", "track", "wbr"
    )

    fun analyze(text: String, language: CodeLanguage): List<CodeDiagnostic> {
        if (text.isEmpty() || text.length > MAX_ANALYZE_LENGTH) return emptyList()
        val diagnostics = ArrayList<CodeDiagnostic>()

        fun addDiagnostic(diag: CodeDiagnostic) {
            if (diagnostics.size < MAX_DIAGNOSTICS) diagnostics.add(diag)
        }

        // 1. Scan TODO / FIXME markers across lines
        val lines = text.split('\n')
        lines.forEachIndexed { idx, line ->
            val m = todoRegex.find(line)
            if (m != null) {
                val token = m.value.uppercase()
                val severity = if (token == "FIXME") DiagnosticSeverity.WARNING else DiagnosticSeverity.INFO
                val excerpt = line.substring(m.range.first).trim().take(80)
                addDiagnostic(
                    CodeDiagnostic(
                        lineNumber = idx + 1,
                        column = m.range.first + 1,
                        severity = severity,
                        message = excerpt,
                        code = token
                    )
                )
            }
        }

        if (language == CodeLanguage.TEXT || language == CodeLanguage.MARKDOWN) {
            return diagnostics.sortedWith(compareBy({ it.lineNumber }, { it.severity }))
        }

        // 2. JSON trailing comma detection
        if (language == CodeLanguage.JSON) {
            val lineStarts = CodeFoldingEngine.computeLineStarts(text)
            jsonTrailingCommaRegex.findAll(text).forEach { match ->
                val ln = CodeFoldingEngine.lineOfOffset(lineStarts, match.range.first) + 1
                val col = match.range.first - lineStarts[ln - 1] + 1
                addDiagnostic(
                    CodeDiagnostic(
                        lineNumber = ln,
                        column = col,
                        severity = DiagnosticSeverity.ERROR,
                        message = "Trailing comma is not allowed in JSON",
                        code = "JSON_TRAILING_COMMA"
                    )
                )
            }
        }

        // 3. Linear bracket & string balance scan
        data class BracketEntry(val ch: Char, val line: Int, val col: Int)
        val stack = ArrayDeque<BracketEntry>()
        val pairs = mapOf(')' to '(', ']' to '[', '}' to '{')
        val lineStarts = CodeFoldingEngine.computeLineStarts(text)
        val checkSingleQuotes = language !in setOf(CodeLanguage.HTML, CodeLanguage.XML)
        val supportsTripleQuotes = language == CodeLanguage.KOTLIN || language == CodeLanguage.PYTHON
        val supportsBackticks = language == CodeLanguage.JAVASCRIPT || language == CodeLanguage.TYPESCRIPT
        val hashComments = language == CodeLanguage.PYTHON || language == CodeLanguage.YAML
        val sqlComments = language == CodeLanguage.SQL
        val htmlComments = language == CodeLanguage.HTML || language == CodeLanguage.XML

        var i = 0
        val len = text.length
        while (i < len && diagnostics.size < MAX_DIAGNOSTICS) {
            val ch = text[i]
            if (htmlComments && text.startsWith("<!--", i)) {
                val close = text.indexOf("-->", i + 4)
                if (close < 0) {
                    val ln = CodeFoldingEngine.lineOfOffset(lineStarts, i) + 1
                    addDiagnostic(CodeDiagnostic(ln, 1, DiagnosticSeverity.ERROR, "Unclosed HTML comment '<!--'", "UNCLOSED_COMMENT"))
                    break
                }
                i = close + 3
                continue
            }
            if (!htmlComments && !hashComments && !sqlComments && text.startsWith("//", i)) {
                val nl = text.indexOf('\n', i + 2)
                i = if (nl >= 0) nl + 1 else len
                continue
            }
            if (!htmlComments && !hashComments && !sqlComments && text.startsWith("/*", i)) {
                val close = text.indexOf("*/", i + 2)
                if (close < 0) {
                    val ln = CodeFoldingEngine.lineOfOffset(lineStarts, i) + 1
                    addDiagnostic(CodeDiagnostic(ln, 1, DiagnosticSeverity.ERROR, "Unclosed block comment '/*'", "UNCLOSED_COMMENT"))
                    break
                }
                i = close + 2
                continue
            }
            if (hashComments && ch == '#') {
                val nl = text.indexOf('\n', i + 1)
                i = if (nl >= 0) nl + 1 else len
                continue
            }
            if (sqlComments && text.startsWith("--", i)) {
                val nl = text.indexOf('\n', i + 2)
                i = if (nl >= 0) nl + 1 else len
                continue
            }
            if (supportsTripleQuotes && (text.startsWith("\"\"\"", i) || (language == CodeLanguage.PYTHON && text.startsWith("'''", i)))) {
                val delim = text.substring(i, i + 3)
                val close = text.indexOf(delim, i + 3)
                if (close < 0) {
                    val ln = CodeFoldingEngine.lineOfOffset(lineStarts, i) + 1
                    addDiagnostic(CodeDiagnostic(ln, 1, DiagnosticSeverity.ERROR, "Unterminated multi-line string", "UNCLOSED_STRING"))
                    break
                }
                i = close + 3
                continue
            }
            if (supportsBackticks && ch == '`') {
                var j = i + 1
                var closed = false
                while (j < len) {
                    if (text[j] == '\\') {
                        j += 2
                        continue
                    }
                    if (text[j] == '`') {
                        closed = true
                        j++
                        break
                    }
                    j++
                }
                if (!closed) {
                    val ln = CodeFoldingEngine.lineOfOffset(lineStarts, i) + 1
                    addDiagnostic(CodeDiagnostic(ln, 1, DiagnosticSeverity.ERROR, "Unterminated template literal '`'", "UNCLOSED_STRING"))
                    break
                }
                i = j
                continue
            }
            if (ch == '"' || (ch == '\'' && checkSingleQuotes)) {
                val openLn = CodeFoldingEngine.lineOfOffset(lineStarts, i) + 1
                val openCol = i - lineStarts[openLn - 1] + 1
                var j = i + 1
                var closed = false
                while (j < len) {
                    val c = text[j]
                    if (c == '\\') {
                        j += 2
                        continue
                    }
                    if (c == ch) {
                        closed = true
                        j++
                        break
                    }
                    if (c == '\n') {
                        break
                    }
                    j++
                }
                if (!closed) {
                    addDiagnostic(
                        CodeDiagnostic(
                            lineNumber = openLn,
                            column = openCol,
                            severity = DiagnosticSeverity.ERROR,
                            message = "Unterminated string literal",
                            code = "UNCLOSED_STRING"
                        )
                    )
                }
                i = j
                continue
            }

            if (ch == '(' || ch == '[' || ch == '{') {
                val ln = CodeFoldingEngine.lineOfOffset(lineStarts, i) + 1
                val col = i - lineStarts[ln - 1] + 1
                stack.addLast(BracketEntry(ch, ln, col))
            } else if (ch == ')' || ch == ']' || ch == '}') {
                val expected = pairs[ch]
                val ln = CodeFoldingEngine.lineOfOffset(lineStarts, i) + 1
                val col = i - lineStarts[ln - 1] + 1
                if (stack.isEmpty()) {
                    addDiagnostic(
                        CodeDiagnostic(
                            lineNumber = ln,
                            column = col,
                            severity = DiagnosticSeverity.ERROR,
                            message = "Unmatched closing '$ch'",
                            code = "UNMATCHED_CLOSING"
                        )
                    )
                } else if (stack.last().ch != expected) {
                    val top = stack.removeLast()
                    addDiagnostic(
                        CodeDiagnostic(
                            lineNumber = ln,
                            column = col,
                            severity = DiagnosticSeverity.ERROR,
                            message = "Expected closing match for '${top.ch}' (line ${top.line}), found '$ch'",
                            code = "MISMATCHED_BRACKET"
                        )
                    )
                } else {
                    stack.removeLast()
                }
            }
            i++
        }

        while (stack.isNotEmpty() && diagnostics.size < MAX_DIAGNOSTICS) {
            val unclosed = stack.removeLast()
            addDiagnostic(
                CodeDiagnostic(
                    lineNumber = unclosed.line,
                    column = unclosed.col,
                    severity = DiagnosticSeverity.ERROR,
                    message = "Unclosed '${unclosed.ch}' opened on line ${unclosed.line}",
                    code = "UNCLOSED_BRACKET"
                )
            )
        }

        // 4. Malformed JSON check when basic scan found no syntax errors
        if (language == CodeLanguage.JSON && diagnostics.none { it.severity == DiagnosticSeverity.ERROR }) {
            val trimmed = text.trim()
            if (trimmed.isNotEmpty()) {
                runCatching { strictJson.parseToJsonElement(trimmed) }.onFailure { err ->
                    val rawMsg = err.message ?: "Invalid JSON syntax"
                    val offsetMatch = Regex("offset\\s+(\\d+)").find(rawMsg)
                    val offset = offsetMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, text.length)
                    val ln = if (offset != null) CodeFoldingEngine.lineOfOffset(lineStarts, offset) + 1 else 1
                    val col = if (offset != null) (offset - lineStarts[ln - 1] + 1).coerceAtLeast(1) else 1
                    addDiagnostic(
                        CodeDiagnostic(
                            lineNumber = ln,
                            column = col,
                            severity = DiagnosticSeverity.ERROR,
                            message = rawMsg.lineSequence().firstOrNull()?.take(110) ?: "Invalid JSON syntax",
                            code = "JSON_SYNTAX_ERROR"
                        )
                    )
                }
            }
        }

        // 5. HTML / XML unclosed or mismatched tag check
        if ((language == CodeLanguage.HTML || language == CodeLanguage.XML) && diagnostics.size < MAX_DIAGNOSTICS) {
            checkHtmlXmlTags(text, lineStarts, isHtml = language == CodeLanguage.HTML, addDiagnostic = ::addDiagnostic)
        }

        // 6. CSS empty rule block check
        if (language == CodeLanguage.CSS && diagnostics.size < MAX_DIAGNOSTICS) {
            cssEmptyBlockRegex.findAll(text).forEach { match ->
                val ln = CodeFoldingEngine.lineOfOffset(lineStarts, match.range.first) + 1
                val col = (match.range.first - lineStarts[ln - 1] + 1).coerceAtLeast(1)
                addDiagnostic(
                    CodeDiagnostic(
                        lineNumber = ln,
                        column = col,
                        severity = DiagnosticSeverity.WARNING,
                        message = "Empty CSS rule block '{}'",
                        code = "CSS_EMPTY_BLOCK"
                    )
                )
            }
        }

        return diagnostics.sortedWith(compareBy({ it.lineNumber }, { it.severity }, { it.column }))
    }

    private fun checkHtmlXmlTags(
        text: String,
        lineStarts: IntArray,
        isHtml: Boolean,
        addDiagnostic: (CodeDiagnostic) -> Unit
    ) {
        data class OpenTag(val name: String, val line: Int, val col: Int)
        val stack = ArrayDeque<OpenTag>()
        val len = text.length
        var i = 0
        while (i < len) {
            val ch = text[i]
            if (ch != '<') {
                i++
                continue
            }
            if (text.startsWith("<!--", i)) {
                val close = text.indexOf("-->", i + 4)
                if (close < 0) break
                i = close + 3
                continue
            }
            if (text.startsWith("<![CDATA[", i)) {
                val close = text.indexOf("]]>", i + 9)
                if (close < 0) break
                i = close + 3
                continue
            }
            if (text.startsWith("<!", i) || text.startsWith("<?", i)) {
                val close = text.indexOf('>', i + 2)
                if (close < 0) break
                i = close + 1
                continue
            }
            val isClosing = i + 1 < len && text[i + 1] == '/'
            var cursor = if (isClosing) i + 2 else i + 1
            while (cursor < len && text[cursor].isWhitespace()) cursor++
            val nameStart = cursor
            while (cursor < len) {
                val nc = text[cursor]
                if (nc.isLetterOrDigit() || nc == '-' || nc == '_' || nc == ':') cursor++ else break
            }
            if (cursor == nameStart) {
                i++
                continue
            }
            val rawName = text.substring(nameStart, cursor)
            val normName = if (isHtml) rawName.lowercase() else rawName

            var quote: Char? = null
            var closeGt = -1
            var j = cursor
            while (j < len) {
                val tc = text[j]
                if (quote != null) {
                    if (tc == quote) quote = null
                } else {
                    if (tc == '"' || tc == '\'') quote = tc
                    else if (tc == '>') {
                        closeGt = j
                        break
                    }
                }
                j++
            }
            if (closeGt < 0) break

            val ln = CodeFoldingEngine.lineOfOffset(lineStarts, i) + 1
            val col = (i - lineStarts[ln - 1] + 1).coerceAtLeast(1)

            // Skip raw text bodies inside <script> and <style>
            var trimmedBack = closeGt - 1
            while (trimmedBack > cursor && text[trimmedBack].isWhitespace()) trimmedBack--
            val selfClosing = !isClosing && trimmedBack >= cursor && text[trimmedBack] == '/'

            if (!isClosing) {
                if (!selfClosing && !(isHtml && normName in htmlVoidTags)) {
                    if (isHtml && (normName == "script" || normName == "style")) {
                        val endMarker = text.indexOf("</$normName", closeGt + 1, ignoreCase = true)
                        if (endMarker >= 0) {
                            val endGt = text.indexOf('>', endMarker + 2 + normName.length)
                            if (endGt >= 0) {
                                i = endGt + 1
                                continue
                            }
                        }
                    }
                    stack.addLast(OpenTag(normName, ln, col))
                }
            } else {
                val matchIdx = stack.indexOfLast { it.name == normName }
                if (matchIdx < 0) {
                    addDiagnostic(
                        CodeDiagnostic(
                            lineNumber = ln,
                            column = col,
                            severity = DiagnosticSeverity.ERROR,
                            message = "Unmatched closing tag '</$rawName>'",
                            code = "HTML_UNMATCHED_CLOSING"
                        )
                    )
                } else {
                    while (stack.size - 1 > matchIdx) {
                        val unclosed = stack.removeLast()
                        addDiagnostic(
                            CodeDiagnostic(
                                lineNumber = unclosed.line,
                                column = unclosed.col,
                                severity = DiagnosticSeverity.ERROR,
                                message = "Unclosed tag '<${unclosed.name}>'",
                                code = "HTML_UNCLOSED_TAG"
                            )
                        )
                    }
                    stack.removeLast()
                }
            }
            i = closeGt + 1
        }
        while (stack.isNotEmpty()) {
            val unclosed = stack.removeLast()
            addDiagnostic(
                CodeDiagnostic(
                    lineNumber = unclosed.line,
                    column = unclosed.col,
                    severity = DiagnosticSeverity.ERROR,
                    message = "Unclosed tag '<${unclosed.name}>' opened on line ${unclosed.line}",
                    code = "HTML_UNCLOSED_TAG"
                )
            )
        }
    }
}

object CodeCompletionEngine {

    private val identifierRegex = Regex("\\b[A-Za-z_][A-Za-z0-9_]{2,48}\\b")

    private val kotlinKeywords = listOf(
        "fun", "val", "var", "class", "data class", "sealed class", "interface", "object",
        "enum class", "when", "if", "else", "for", "while", "return", "suspend", "override",
        "private", "internal", "protected", "companion object", "remember", "LaunchedEffect",
        "mutableStateListOf", "Modifier", "Composable", "StateFlow", "MutableStateFlow",
        "viewModelScope", "collectAsStateWithLifecycle", "println", "listOf", "mapOf",
        "mutableStateOf", "TODO"
    )

    private val javaKeywords = listOf(
        "public", "private", "protected", "class", "interface", "enum", "record", "static",
        "final", "void", "return", "if", "else", "for", "while", "switch", "case", "try",
        "catch", "finally", "throw", "throws", "import", "package", "String", "List", "Map",
        "ArrayList", "HashMap", "Override", "System.out.println"
    )

    private val jsTsKeywords = listOf(
        "const", "let", "var", "function", "async", "await", "return", "export", "import",
        "from", "default", "class", "interface", "type", "enum", "if", "else", "switch",
        "for", "while", "try", "catch", "finally", "throw", "window", "fetch", "console.log",
        "console.error", "document", "document.getElementById", "querySelector",
        "addEventListener", "JSON.stringify", "JSON.parse", "Promise", "useState", "useEffect", "useMemo"
    )

    private val pythonKeywords = listOf(
        "def", "async def", "class", "import", "from", "as", "if", "elif", "else", "for",
        "while", "in", "return", "yield", "with", "try", "except", "finally", "raise",
        "lambda", "pass", "break", "continue", "self", "None", "True", "False", "print",
        "enumerate", "len", "range", "__init__", "isinstance", "dict", "list"
    )

    private val htmlTagSnippets = listOf(
        CompletionItem("div", "<div>", "Container block", CompletionKind.TAG),
        CompletionItem("section", "<section>", "Section element", CompletionKind.TAG),
        CompletionItem("header", "<header>", "Header landmark", CompletionKind.TAG),
        CompletionItem("main", "<main>", "Main landmark", CompletionKind.TAG),
        CompletionItem("footer", "<footer>", "Footer landmark", CompletionKind.TAG),
        CompletionItem("span", "<span>", "Inline container", CompletionKind.TAG),
        CompletionItem("button", "<button>", "Interactive button", CompletionKind.TAG),
        CompletionItem("input", "<input>", "Form input", CompletionKind.TAG),
        CompletionItem("form", "<form>", "Form wrapper", CompletionKind.TAG),
        CompletionItem("script", "<script>", "JavaScript block", CompletionKind.TAG),
        CompletionItem("style", "<style>", "CSS block", CompletionKind.TAG),
        CompletionItem("link", "<link>", "External resource", CompletionKind.TAG),
        CompletionItem("meta", "<meta>", "Metadata tag", CompletionKind.TAG),
        CompletionItem("ul", "<ul>", "Unordered list", CompletionKind.TAG),
        CompletionItem("li", "<li>", "List item", CompletionKind.TAG),
        CompletionItem("a", "<a>", "Hyperlink", CompletionKind.TAG),
        CompletionItem("img", "<img>", "Image element", CompletionKind.TAG)
    )

    private val htmlAttributeSnippets = listOf(
        CompletionItem("class=\"\"", "class", "HTML attr", CompletionKind.ATTRIBUTE, cursorBackOffset = 1),
        CompletionItem("id=\"\"", "id", "HTML attr", CompletionKind.ATTRIBUTE, cursorBackOffset = 1),
        CompletionItem("href=\"\"", "href", "HTML attr", CompletionKind.ATTRIBUTE, cursorBackOffset = 1),
        CompletionItem("src=\"\"", "src", "HTML attr", CompletionKind.ATTRIBUTE, cursorBackOffset = 1),
        CompletionItem("type=\"\"", "type", "HTML attr", CompletionKind.ATTRIBUTE, cursorBackOffset = 1),
        CompletionItem("name=\"\"", "name", "HTML attr", CompletionKind.ATTRIBUTE, cursorBackOffset = 1),
        CompletionItem("value=\"\"", "value", "HTML attr", CompletionKind.ATTRIBUTE, cursorBackOffset = 1),
        CompletionItem("placeholder=\"\"", "placeholder", "HTML attr", CompletionKind.ATTRIBUTE, cursorBackOffset = 1),
        CompletionItem("style=\"\"", "style", "HTML attr", CompletionKind.ATTRIBUTE, cursorBackOffset = 1),
        CompletionItem("alt=\"\"", "alt", "HTML attr", CompletionKind.ATTRIBUTE, cursorBackOffset = 1),
        CompletionItem("title=\"\"", "title", "HTML attr", CompletionKind.ATTRIBUTE, cursorBackOffset = 1),
        CompletionItem("role=\"\"", "role", "HTML attr", CompletionKind.ATTRIBUTE, cursorBackOffset = 1),
        CompletionItem("aria-label=\"\"", "aria-label", "HTML attr", CompletionKind.ATTRIBUTE, cursorBackOffset = 1),
        CompletionItem("disabled", "disabled", "HTML attr", CompletionKind.ATTRIBUTE),
        CompletionItem("onclick=\"\"", "onclick", "HTML attr", CompletionKind.ATTRIBUTE, cursorBackOffset = 1),
        CompletionItem("rel=\"\"", "rel", "HTML attr", CompletionKind.ATTRIBUTE, cursorBackOffset = 1),
        CompletionItem("target=\"\"", "target", "HTML attr", CompletionKind.ATTRIBUTE, cursorBackOffset = 1)
    )

    private val cssProperties = listOf(
        "display", "flex-direction", "justify-content", "align-items", "gap", "grid-template-columns",
        "background", "background-color", "color", "border", "border-radius", "padding", "margin",
        "width", "height", "max-width", "min-height", "position", "font-size", "font-weight",
        "line-height", "overflow", "box-shadow", "transition", "z-index"
    )

    private val memberCompletions = listOf(
        "length", "size", "isEmpty()", "isNotEmpty()", "forEach", "map", "filter", "firstOrNull()",
        "toString()", "trim()", "split()", "joinToString()", "contains()", "add()", "remove()",
        "let", "apply", "also", "run", "push()", "pop()", "querySelector()", "addEventListener()", "then()"
    )

    private fun isInsideHtmlOpenTag(text: String, wordStart: Int): Boolean {
        if (wordStart <= 0) return false
        val scanMin = (wordStart - 300).coerceAtLeast(0)
        val ltIdx = text.lastIndexOf('<', wordStart - 1)
        if (ltIdx < scanMin) return false
        val gtIdx = text.lastIndexOf('>', wordStart - 1)
        if (gtIdx > ltIdx) return false
        val between = text.substring(ltIdx, wordStart)
        if (between.startsWith("</") || between.startsWith("<!") || between.startsWith("<?")) return false
        return between.any { it.isWhitespace() }
    }

    fun suggest(
        text: String,
        cursorIndex: Int,
        language: CodeLanguage,
        minPrefixLength: Int = 2,
        maxItems: Int = 5,
        extraSourceTexts: List<String> = emptyList()
    ): CompletionContext? {
        if (cursorIndex <= 0 || cursorIndex > text.length) return null

        var wordStart = cursorIndex
        while (wordStart > 0) {
            val c = text[wordStart - 1]
            if (c.isLetterOrDigit() || c == '_' || (language in setOf(CodeLanguage.CSS, CodeLanguage.HTML, CodeLanguage.XML) && c == '-')) {
                wordStart--
            } else {
                break
            }
        }
        val prefix = text.substring(wordStart, cursorIndex)
        val triggerChar = if (wordStart > 0) text[wordStart - 1] else null

        val isHtmlOrXml = language == CodeLanguage.HTML || language == CodeLanguage.XML
        val isHtmlTagContext = isHtmlOrXml && triggerChar == '<'
        val isHtmlAttrContext = isHtmlOrXml && !isHtmlTagContext && isInsideHtmlOpenTag(text, wordStart)
        val isMemberContext = triggerChar == '.' && language !in setOf(CodeLanguage.TEXT, CodeLanguage.MARKDOWN, CodeLanguage.CSS)

        if (!isHtmlTagContext && !isMemberContext && prefix.length < minPrefixLength) {
            return null
        }

        val candidates = LinkedHashMap<String, CompletionItem>()
        fun addCandidate(item: CompletionItem) {
            if (item.insertText == prefix || item.label == prefix) return
            candidates.putIfAbsent(item.insertText, item)
        }

        if (isHtmlTagContext) {
            htmlTagSnippets.forEach(::addCandidate)
        } else if (isHtmlAttrContext) {
            htmlAttributeSnippets.forEach(::addCandidate)
        } else {
            if (isMemberContext) {
                memberCompletions.forEach { member ->
                    val kind = if (member.endsWith("()")) CompletionKind.FUNCTION else CompletionKind.SYMBOL
                    addCandidate(CompletionItem(member, member, "member", kind))
                }
            }
            val langKeywords = when (language) {
                CodeLanguage.KOTLIN -> kotlinKeywords
                CodeLanguage.JAVA -> javaKeywords
                CodeLanguage.JAVASCRIPT, CodeLanguage.TYPESCRIPT -> jsTsKeywords
                CodeLanguage.PYTHON -> pythonKeywords
                CodeLanguage.CSS -> cssProperties
                CodeLanguage.HTML, CodeLanguage.XML -> listOf("class=\"\"", "id=\"\"", "href=\"\"", "src=\"\"", "type=\"\"")
                CodeLanguage.SQL -> listOf("SELECT", "FROM", "WHERE", "INSERT INTO", "UPDATE", "DELETE", "JOIN", "ORDER BY", "GROUP BY")
                CodeLanguage.JSON -> listOf("true", "false", "null")
                else -> emptyList()
            }
            langKeywords.forEach { kw ->
                val kind = when {
                    language == CodeLanguage.HTML || language == CodeLanguage.XML -> CompletionKind.ATTRIBUTE
                    kw.contains(' ') -> CompletionKind.SNIPPET
                    else -> CompletionKind.KEYWORD
                }
                addCandidate(CompletionItem(kw, kw, language.label, kind))
            }

            // Collect document identifiers (capped scan for speed)
            val scanSource = if (text.length > 30_000) text.substring(0, 30_000) else text
            identifierRegex.findAll(scanSource).forEach { match ->
                if (match.range.first == wordStart && match.range.last + 1 == cursorIndex) return@forEach
                val id = match.value
                val nextCh = scanSource.getOrNull(match.range.last + 1)
                val kind = if (nextCh == '(') CompletionKind.FUNCTION else CompletionKind.SYMBOL
                val insert = if (kind == CompletionKind.FUNCTION) "$id()" else id
                addCandidate(CompletionItem(insert, id, "in file", kind))
            }

            // Collect identifiers from other open tabs (capped for speed)
            extraSourceTexts.take(6).forEach { tabText ->
                val cappedTab = if (tabText.length > 15_000) tabText.substring(0, 15_000) else tabText
                identifierRegex.findAll(cappedTab).forEach { match ->
                    val id = match.value
                    val nextCh = cappedTab.getOrNull(match.range.last + 1)
                    val kind = if (nextCh == '(') CompletionKind.FUNCTION else CompletionKind.SYMBOL
                    val insert = if (kind == CompletionKind.FUNCTION) "$id()" else id
                    addCandidate(CompletionItem(insert, id, "open tab", kind))
                }
            }
        }

        val lowerPrefix = prefix.lowercase()
        val matched = candidates.values
            .filter { item ->
                if (lowerPrefix.isEmpty()) true
                else item.label.lowercase().startsWith(lowerPrefix) || item.insertText.lowercase().startsWith(lowerPrefix)
            }
            .sortedWith(
                compareBy<CompletionItem>(
                    { if (lowerPrefix.isNotEmpty() && it.label.startsWith(prefix)) 0 else 1 },
                    { when (it.kind) { CompletionKind.ATTRIBUTE -> 0; CompletionKind.FUNCTION -> 1; CompletionKind.SYMBOL -> 2; CompletionKind.TAG -> 3; else -> 4 } },
                    { it.label.length },
                    { it.label.lowercase() }
                )
            )
            .take(maxItems)

        if (matched.isEmpty()) return null
        return CompletionContext(
            replaceStart = wordStart,
            replaceEnd = cursorIndex,
            prefix = prefix,
            items = matched
        )
    }
}
