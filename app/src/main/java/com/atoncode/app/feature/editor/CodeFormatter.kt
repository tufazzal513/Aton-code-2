package com.atoncode.app.feature.editor

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

object CodeFormatter {

    private val prettyJson = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    private val compactJson = Json {
        prettyPrint = false
    }

    private val VOID_HTML_TAGS = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input",
        "link", "meta", "param", "source", "track", "wbr"
    )

    private val RAW_HTML_TAGS = setOf("script", "style", "pre", "textarea")

    fun supportsExtension(extension: String): Boolean {
        return when (CodeLanguage.fromExtension(extension)) {
            CodeLanguage.JSON,
            CodeLanguage.HTML,
            CodeLanguage.XML,
            CodeLanguage.CSS,
            CodeLanguage.JAVASCRIPT,
            CodeLanguage.TYPESCRIPT,
            CodeLanguage.KOTLIN,
            CodeLanguage.JAVA -> true
            else -> false
        }
    }

    fun format(
        content: String,
        extension: String,
        indentSize: Int = 2,
        pretty: Boolean = true
    ): Result<String> {
        val lang = CodeLanguage.fromExtension(extension)
        val unit = " ".repeat(indentSize.coerceIn(2, 8))
        return when (lang) {
            CodeLanguage.JSON -> formatJson(content, pretty)
            CodeLanguage.HTML, CodeLanguage.XML -> Result.success(formatMarkup(content, unit))
            CodeLanguage.CSS -> Result.success(formatCss(content, unit))
            CodeLanguage.JAVASCRIPT,
            CodeLanguage.TYPESCRIPT,
            CodeLanguage.KOTLIN,
            CodeLanguage.JAVA -> Result.success(formatBraceCode(content, unit))
            else -> Result.failure(IllegalArgumentException("Formatting not supported for .${extension.ifBlank { "txt" }}"))
        }
    }

    fun formatJson(content: String, pretty: Boolean = true): Result<String> = runCatching {
        val element = Json.parseToJsonElement(content)
        if (pretty) {
            prettyJson.encodeToString(JsonElement.serializer(), element)
        } else {
            compactJson.encodeToString(JsonElement.serializer(), element)
        }
    }

    fun formatMarkup(content: String, indentUnit: String = "  "): String {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return content
        val tokens = tokenizeMarkup(content)
        if (tokens.isEmpty()) return content

        val out = ArrayList<String>(tokens.size)
        var depth = 0
        var insideRawTag: String? = null
        var i = 0
        while (i < tokens.size) {
            val tok = tokens[i]
            if (tok.startsWith("<")) {
                val lower = tok.lowercase()
                val isClosing = lower.startsWith("</")
                val tagName = extractMarkupTagName(tok)
                if (insideRawTag != null) {
                    if (isClosing && tagName == insideRawTag) {
                        depth = (depth - 1).coerceAtLeast(0)
                        insideRawTag = null
                        out.add(indentUnit.repeat(depth) + tok)
                    } else {
                        out.add(tok)
                    }
                    i++
                    continue
                }
                when {
                    lower.startsWith("<!") || lower.startsWith("<?") -> {
                        out.add(indentUnit.repeat(depth) + tok)
                    }
                    isClosing -> {
                        depth = (depth - 1).coerceAtLeast(0)
                        out.add(indentUnit.repeat(depth) + tok)
                    }
                    else -> {
                        val isSelfClosing = tok.endsWith("/>") || tagName in VOID_HTML_TAGS
                        val nextTok = tokens.getOrNull(i + 1)
                        val afterNext = tokens.getOrNull(i + 2)
                        // Keep short inline text tags like <h1>Title</h1> on one line
                        if (!isSelfClosing &&
                            nextTok != null && !nextTok.startsWith("<") &&
                            afterNext != null && afterNext.startsWith("</") &&
                            extractMarkupTagName(afterNext) == tagName &&
                            !nextTok.contains('\n') &&
                            nextTok.trim().length <= 60
                        ) {
                            out.add(indentUnit.repeat(depth) + tok + nextTok.trim() + afterNext)
                            i += 3
                            continue
                        }
                        out.add(indentUnit.repeat(depth) + tok)
                        if (!isSelfClosing) {
                            depth++
                            if (tagName in RAW_HTML_TAGS) {
                                insideRawTag = tagName
                            }
                        }
                    }
                }
            } else {
                if (insideRawTag != null) {
                    val rawLines = tok.trim('\n', '\r')
                    if (rawLines.isNotBlank()) {
                        rawLines.lines().forEach { line ->
                            val clean = line.trim()
                            if (clean.isNotEmpty()) {
                                out.add(indentUnit.repeat(depth) + clean)
                            }
                        }
                    }
                } else {
                    val collapsed = tok.trim()
                    if (collapsed.isNotEmpty()) {
                        collapsed.lines().forEach { ln ->
                            val t = ln.trim()
                            if (t.isNotEmpty()) out.add(indentUnit.repeat(depth) + t)
                        }
                    }
                }
            }
            i++
        }
        return out.joinToString("\n")
    }

    private fun tokenizeMarkup(content: String): List<String> {
        val tokens = ArrayList<String>()
        var i = 0
        val n = content.length
        while (i < n) {
            if (content[i] == '<') {
                val closeIdx = findTagEnd(content, i)
                tokens.add(content.substring(i, closeIdx + 1).trim())
                i = closeIdx + 1
            } else {
                val nextTag = content.indexOf('<', i).let { if (it < 0) n else it }
                val textSlice = content.substring(i, nextTag)
                if (textSlice.isNotBlank()) {
                    tokens.add(textSlice)
                }
                i = nextTag
            }
        }
        return tokens
    }

    private fun findTagEnd(content: String, start: Int): Int {
        if (content.startsWith("<!--", start)) {
            val endComment = content.indexOf("-->", start + 4)
            return if (endComment >= 0) endComment + 2 else content.lastIndex
        }
        var quote: Char? = null
        var i = start + 1
        while (i < content.length) {
            val ch = content[i]
            if (quote != null) {
                if (ch == quote) quote = null
            } else {
                when (ch) {
                    '"', '\'' -> quote = ch
                    '>' -> return i
                }
            }
            i++
        }
        return content.lastIndex
    }

    private fun extractMarkupTagName(tagToken: String): String {
        var i = 1
        if (i < tagToken.length && tagToken[i] == '/') i++
        val start = i
        while (i < tagToken.length) {
            val c = tagToken[i]
            if (c.isWhitespace() || c == '>' || c == '/') break
            i++
        }
        return tagToken.substring(start, i).lowercase()
    }

    fun formatCss(content: String, indentUnit: String = "  "): String {
        if (content.isBlank()) return content
        val out = StringBuilder(content.length + 32)
        var depth = 0
        var i = 0
        val n = content.length
        var quote: Char? = null
        val currentToken = StringBuilder()

        fun appendIndent() {
            repeat(depth) { out.append(indentUnit) }
        }

        fun flushLine(suffix: String = "") {
            val text = currentToken.toString().trim()
            currentToken.clear()
            if (text.isEmpty() && suffix.isEmpty()) return
            if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
            appendIndent()
            if (text.isNotEmpty()) out.append(text)
            if (suffix.isNotEmpty()) {
                if (text.isNotEmpty() && suffix == "{") out.append(' ')
                out.append(suffix)
            }
        }

        while (i < n) {
            val ch = content[i]
            if (quote != null) {
                currentToken.append(ch)
                if (ch == '\\' && i + 1 < n) {
                    i++
                    currentToken.append(content[i])
                } else if (ch == quote) {
                    quote = null
                }
                i++
                continue
            }
            if (ch == '/' && i + 1 < n && content[i + 1] == '*') {
                val end = content.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }
                flushLine()
                if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
                appendIndent()
                out.append(content.substring(i, end).trim())
                i = end
                continue
            }
            when (ch) {
                '"', '\'' -> {
                    quote = ch
                    currentToken.append(ch)
                }
                '{' -> {
                    flushLine("{")
                    depth++
                }
                '}' -> {
                    if (currentToken.isNotBlank()) flushLine()
                    depth = (depth - 1).coerceAtLeast(0)
                    if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
                    appendIndent()
                    out.append('}')
                    if (depth == 0) out.append('\n')
                }
                ';' -> {
                    currentToken.append(';')
                    flushLine()
                }
                '\n', '\r', '\t' -> {
                    if (currentToken.isNotEmpty() && currentToken.last() != ' ') {
                        currentToken.append(' ')
                    }
                }
                ' ' -> {
                    if (currentToken.isNotEmpty() && currentToken.last() != ' ') {
                        currentToken.append(' ')
                    }
                }
                else -> currentToken.append(ch)
            }
            i++
        }
        if (currentToken.isNotBlank()) {
            flushLine()
        }
        return out.toString().trim()
    }

    fun formatBraceCode(content: String, indentUnit: String = "  "): String {
        if (content.isBlank()) return content
        val normalized = content.replace("\r\n", "\n")
        val lines = normalized.split('\n')
        val out = ArrayList<String>(lines.size)
        var depth = 0
        var inBlockComment = false
        var lastBlank = false

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                if (!lastBlank && out.isNotEmpty()) {
                    out.add("")
                    lastBlank = true
                }
                continue
            }
            lastBlank = false

            var leadingClosers = 0
            for (c in trimmed) {
                if (c == '}' || c == ')' || c == ']') leadingClosers++ else break
            }
            val effectiveDepth = (depth - leadingClosers).coerceAtLeast(0)
            out.add(indentUnit.repeat(effectiveDepth) + trimmed)

            val delta = netBraceDelta(trimmed, inBlockComment)
            depth = (depth + delta.first).coerceAtLeast(0)
            inBlockComment = delta.second
        }
        return out.joinToString("\n").trimEnd()
    }

    private fun netBraceDelta(line: String, startInBlockComment: Boolean): Pair<Int, Boolean> {
        var inBlockComment = startInBlockComment
        var quote: Char? = null
        var delta = 0
        var i = 0
        val n = line.length
        while (i < n) {
            val ch = line[i]
            if (inBlockComment) {
                if (ch == '*' && i + 1 < n && line[i + 1] == '/') {
                    inBlockComment = false
                    i += 2
                } else {
                    i++
                }
                continue
            }
            if (quote != null) {
                if (ch == '\\' && i + 1 < n) {
                    i += 2
                    continue
                }
                if (ch == quote) quote = null
                i++
                continue
            }
            if (ch == '/' && i + 1 < n) {
                when (line[i + 1]) {
                    '/' -> break
                    '*' -> {
                        inBlockComment = true
                        i += 2
                        continue
                    }
                }
            }
            when (ch) {
                '"', '\'', '`' -> quote = ch
                '{', '(', '[' -> delta++
                '}', ')', ']' -> delta--
            }
            i++
        }
        return delta to inBlockComment
    }
}
