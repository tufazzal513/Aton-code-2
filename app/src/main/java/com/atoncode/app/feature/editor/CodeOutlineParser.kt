package com.atoncode.app.feature.editor

data class OutlineSymbol(
    val name: String,
    val kind: String,
    val lineNumber: Int,
    val depth: Int = 0
)

/**
 * Linear O(n) code & structure outline parser without catastrophic-backtracking regexes.
 * Supports Kotlin, Java, Python, JS/TS, HTML, CSS/SCSS, Markdown, and JSON.
 */
object CodeOutlineParser {

    fun parse(text: String, extension: String): List<OutlineSymbol> {
        if (text.isBlank()) return emptyList()
        val ext = extension.trim().lowercase().removePrefix(".")
        val lines = text.split('\n')
        return when (ext) {
            "kt", "kts" -> parseKotlin(lines)
            "java" -> parseJava(lines)
            "py" -> parsePython(lines)
            "js", "mjs", "cjs", "jsx", "ts", "tsx" -> parseJsTs(lines)
            "html", "htm" -> parseHtml(lines)
            "css", "scss" -> parseCss(lines)
            "md", "markdown" -> parseMarkdown(lines)
            "json" -> parseJson(lines)
            else -> emptyList()
        }
    }

    private fun isIdentStart(c: Char, allowDollar: Boolean = false): Boolean =
        c.isLetter() || c == '_' || (allowDollar && c == '$')

    private fun isIdentPart(c: Char, allowDollar: Boolean = false): Boolean =
        c.isLetterOrDigit() || c == '_' || (allowDollar && c == '$')

    private fun readWord(s: String, start: Int, allowDollar: Boolean = false): Pair<String, Int>? {
        if (start >= s.length || !isIdentStart(s[start], allowDollar)) return null
        var i = start + 1
        while (i < s.length && isIdentPart(s[i], allowDollar)) i++
        return s.substring(start, i) to i
    }

    private fun skipSpaces(s: String, start: Int): Int {
        var i = start
        while (i < s.length && (s[i] == ' ' || s[i] == '\t')) i++
        return i
    }

    private fun countBraceDeltaOutsideStrings(line: String): Int {
        var delta = 0
        var inSingle = false
        var inDouble = false
        var escaped = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (escaped) {
                escaped = false
                i++
                continue
            }
            if ((inSingle || inDouble) && c == '\\') {
                escaped = true
                i++
                continue
            }
            if (!inSingle && c == '"') {
                inDouble = !inDouble
            } else if (!inDouble && c == '\'') {
                inSingle = !inSingle
            } else if (!inSingle && !inDouble) {
                if (c == '/' && i + 1 < line.length && line[i + 1] == '/') break
                if (c == '{') delta++
                else if (c == '}') delta--
            }
            i++
        }
        return delta
    }

    private fun parseKotlin(lines: List<String>): List<OutlineSymbol> {
        val out = ArrayList<OutlineSymbol>()
        val modifiers = setOf(
            "public", "private", "internal", "protected", "open", "abstract", "sealed",
            "data", "enum", "value", "annotation", "final", "override", "suspend",
            "inline", "operator", "tailrec", "const", "lateinit", "actual", "expect", "inner"
        )
        val typeKeywords = setOf("class", "interface", "object")
        var braceDepth = 0
        var inBlockComment = false

        lines.forEachIndexed { idx, line ->
            val trimmed = line.trimStart()
            if (inBlockComment) {
                val endIdx = trimmed.indexOf("*/")
                if (endIdx >= 0) inBlockComment = false
                return@forEachIndexed
            }
            if (trimmed.startsWith("/*")) {
                if (trimmed.indexOf("*/", startIndex = 2) < 0) inBlockComment = true
                return@forEachIndexed
            }
            if (trimmed.isEmpty() || trimmed.startsWith("//") || trimmed.startsWith("*")) {
                return@forEachIndexed
            }

            var pos = 0
            var seenEnum = false
            while (pos < trimmed.length) {
                pos = skipSpaces(trimmed, pos)
                val w = readWord(trimmed, pos) ?: break
                val word = w.first
                if (word == "enum") {
                    seenEnum = true
                    pos = w.second
                    continue
                }
                if (word in modifiers) {
                    pos = w.second
                    continue
                }
                if (word in typeKeywords) {
                    val kind = if (seenEnum && word == "class") "enum class" else word
                    val namePos = skipSpaces(trimmed, w.second)
                    val nameWord = readWord(trimmed, namePos)
                    if (nameWord != null) {
                        out.add(OutlineSymbol(nameWord.first, kind, idx + 1, braceDepth.coerceAtMost(3)))
                    }
                } else if (word == "fun") {
                    var fnPos = skipSpaces(trimmed, w.second)
                    // Skip optional type parameter <T, U>
                    if (fnPos < trimmed.length && trimmed[fnPos] == '<') {
                        var angleDepth = 1
                        fnPos++
                        while (fnPos < trimmed.length && angleDepth > 0) {
                            when (trimmed[fnPos]) {
                                '<' -> angleDepth++
                                '>' -> angleDepth--
                            }
                            fnPos++
                        }
                        fnPos = skipSpaces(trimmed, fnPos)
                    }
                    // Read identifier (possibly receiver.method)
                    var candidate = readWord(trimmed, fnPos)
                    while (candidate != null) {
                        var after = skipSpaces(trimmed, candidate.second)
                        // Skip receiver generic args if any: List<String>.foo(
                        if (after < trimmed.length && trimmed[after] == '<') {
                            var angleDepth = 1
                            after++
                            while (after < trimmed.length && angleDepth > 0) {
                                when (trimmed[after]) {
                                    '<' -> angleDepth++
                                    '>' -> angleDepth--
                                }
                                after++
                            }
                            after = skipSpaces(trimmed, after)
                        }
                        if (after < trimmed.length && trimmed[after] == '?') {
                            after = skipSpaces(trimmed, after + 1)
                        }
                        if (after < trimmed.length && trimmed[after] == '.') {
                            val nextStart = skipSpaces(trimmed, after + 1)
                            candidate = readWord(trimmed, nextStart)
                            continue
                        }
                        if (after < trimmed.length && trimmed[after] == '(') {
                            out.add(OutlineSymbol("${candidate.first}()", "fun", idx + 1, braceDepth.coerceAtMost(3)))
                        }
                        break
                    }
                } else if (braceDepth <= 1 && (word == "val" || word == "var")) {
                    val propPos = skipSpaces(trimmed, w.second)
                    val propWord = readWord(trimmed, propPos)
                    if (propWord != null) {
                        val after = skipSpaces(trimmed, propWord.second)
                        if (after < trimmed.length && (trimmed[after] == ':' || trimmed[after] == '=')) {
                            out.add(OutlineSymbol(propWord.first, word, idx + 1, braceDepth.coerceAtMost(3)))
                        }
                    }
                }
                break
            }

            braceDepth = (braceDepth + countBraceDeltaOutsideStrings(trimmed)).coerceAtLeast(0)
        }
        return out
    }

    private fun parseJava(lines: List<String>): List<OutlineSymbol> {
        val out = ArrayList<OutlineSymbol>()
        val classMods = setOf("public", "private", "protected", "abstract", "final", "static", "strictfp", "sealed", "non-sealed")
        val typeKeywords = setOf("class", "interface", "enum", "record")
        val excludedNames = setOf("if", "for", "while", "switch", "catch", "return", "new", "super", "this", "throw", "synchronized", "assert")
        var braceDepth = 0
        var inBlockComment = false

        lines.forEachIndexed { idx, line ->
            val trimmed = line.trimStart()
            if (inBlockComment) {
                if (trimmed.contains("*/")) inBlockComment = false
                return@forEachIndexed
            }
            if (trimmed.startsWith("/*")) {
                if (trimmed.indexOf("*/", startIndex = 2) < 0) inBlockComment = true
                return@forEachIndexed
            }
            if (trimmed.isEmpty() || trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("@")) {
                return@forEachIndexed
            }

            var pos = 0
            var matchedType = false
            while (pos < trimmed.length) {
                pos = skipSpaces(trimmed, pos)
                val w = readWord(trimmed, pos) ?: break
                if (w.first in classMods) {
                    pos = w.second
                    continue
                }
                if (w.first in typeKeywords) {
                    val namePos = skipSpaces(trimmed, w.second)
                    val nameWord = readWord(trimmed, namePos)
                    if (nameWord != null) {
                        out.add(OutlineSymbol(nameWord.first, w.first, idx + 1, braceDepth.coerceAtMost(3)))
                        matchedType = true
                    }
                }
                break
            }

            if (!matchedType && !trimmed.contains('=')) {
                val parenIdx = trimmed.indexOf('(')
                if (parenIdx > 0) {
                    var endName = parenIdx - 1
                    while (endName >= 0 && trimmed[endName].isWhitespace()) endName--
                    var startName = endName
                    while (startName >= 0 && isIdentPart(trimmed[startName])) startName--
                    startName++
                    if (startName <= endName && isIdentStart(trimmed[startName])) {
                        val methodName = trimmed.substring(startName, endName + 1)
                        val before = trimmed.substring(0, startName).trim()
                        if (methodName !in excludedNames && before.isNotEmpty() && !before.endsWith('.')) {
                            out.add(OutlineSymbol("$methodName()", "method", idx + 1, braceDepth.coerceAtMost(3)))
                        }
                    }
                }
            }

            braceDepth = (braceDepth + countBraceDeltaOutsideStrings(trimmed)).coerceAtLeast(0)
        }
        return out
    }

    private fun parsePython(lines: List<String>): List<OutlineSymbol> {
        val out = ArrayList<OutlineSymbol>()
        lines.forEachIndexed { idx, line ->
            var indentSpaces = 0
            var i = 0
            while (i < line.length && (line[i] == ' ' || line[i] == '\t')) {
                indentSpaces += if (line[i] == '\t') 4 else 1
                i++
            }
            if (i >= line.length || line[i] == '#') return@forEachIndexed
            val depth = (indentSpaces / 4).coerceAtMost(3)
            val firstWord = readWord(line, i) ?: return@forEachIndexed
            if (firstWord.first == "class") {
                val namePos = skipSpaces(line, firstWord.second)
                readWord(line, namePos)?.let { name ->
                    out.add(OutlineSymbol(name.first, "class", idx + 1, depth))
                }
            } else {
                var defWord = firstWord
                if (firstWord.first == "async") {
                    val nextPos = skipSpaces(line, firstWord.second)
                    defWord = readWord(line, nextPos) ?: return@forEachIndexed
                }
                if (defWord.first == "def") {
                    val namePos = skipSpaces(line, defWord.second)
                    val name = readWord(line, namePos)
                    if (name != null) {
                        val after = skipSpaces(line, name.second)
                        if (after < line.length && line[after] == '(') {
                            out.add(OutlineSymbol("${name.first}()", "def", idx + 1, depth))
                        }
                    }
                }
            }
        }
        return out
    }

    private fun parseJsTs(lines: List<String>): List<OutlineSymbol> {
        val out = ArrayList<OutlineSymbol>()
        val typeKeywords = setOf("class", "interface", "type", "enum")
        var braceDepth = 0
        var inBlockComment = false

        lines.forEachIndexed { idx, line ->
            val trimmed = line.trimStart()
            if (inBlockComment) {
                if (trimmed.contains("*/")) inBlockComment = false
                return@forEachIndexed
            }
            if (trimmed.startsWith("/*")) {
                if (trimmed.indexOf("*/", startIndex = 2) < 0) inBlockComment = true
                return@forEachIndexed
            }
            if (trimmed.isEmpty() || trimmed.startsWith("//") || trimmed.startsWith("*")) {
                return@forEachIndexed
            }

            var pos = 0
            var w = readWord(trimmed, pos, allowDollar = true)
            if (w != null && w.first == "export") {
                pos = skipSpaces(trimmed, w.second)
                w = readWord(trimmed, pos, allowDollar = true)
                if (w != null && w.first == "default") {
                    pos = skipSpaces(trimmed, w.second)
                    w = readWord(trimmed, pos, allowDollar = true)
                }
            }
            if (w != null && w.first == "async") {
                val nextPos = skipSpaces(trimmed, w.second)
                val nextW = readWord(trimmed, nextPos, allowDollar = true)
                if (nextW != null && nextW.first == "function") {
                    w = nextW
                }
            }

            if (w != null) {
                when {
                    w.first in typeKeywords -> {
                        val namePos = skipSpaces(trimmed, w.second)
                        readWord(trimmed, namePos, allowDollar = true)?.let { name ->
                            out.add(OutlineSymbol(name.first, w.first, idx + 1, braceDepth.coerceAtMost(3)))
                        }
                    }
                    w.first == "function" -> {
                        val namePos = skipSpaces(trimmed, w.second)
                        readWord(trimmed, namePos, allowDollar = true)?.let { name ->
                            val after = skipSpaces(trimmed, name.second)
                            if (after < trimmed.length && trimmed[after] == '(') {
                                out.add(OutlineSymbol("${name.first}()", "function", idx + 1, braceDepth.coerceAtMost(3)))
                            }
                        }
                    }
                    w.first == "const" || w.first == "let" || w.first == "var" -> {
                        val namePos = skipSpaces(trimmed, w.second)
                        val name = readWord(trimmed, namePos, allowDollar = true)
                        if (name != null) {
                            val eqPos = skipSpaces(trimmed, name.second)
                            if (eqPos < trimmed.length && trimmed[eqPos] == '=' &&
                                (trimmed.indexOf("=>", eqPos + 1) > eqPos || trimmed.indexOf("function", eqPos + 1) > eqPos)
                            ) {
                                out.add(OutlineSymbol("${name.first}()", w.first, idx + 1, braceDepth.coerceAtMost(3)))
                            }
                        }
                    }
                }
            }

            braceDepth = (braceDepth + countBraceDeltaOutsideStrings(trimmed)).coerceAtLeast(0)
        }
        return out
    }

    private fun parseHtml(lines: List<String>): List<OutlineSymbol> {
        val out = ArrayList<OutlineSymbol>()
        val structuralTags = setOf(
            "html", "head", "body", "header", "nav", "main",
            "section", "article", "aside", "footer", "form", "div", "script", "style"
        )
        lines.forEachIndexed { idx, line ->
            val lt = line.indexOf('<')
            if (lt < 0 || lt + 1 >= line.length) return@forEachIndexed
            val first = line[lt + 1]
            if (first == '/' || first == '!' || first == '?') return@forEachIndexed
            var endTag = lt + 1
            while (endTag < line.length && (line[endTag].isLetterOrDigit() || line[endTag] == '-')) endTag++
            if (endTag == lt + 1) return@forEachIndexed
            val tag = line.substring(lt + 1, endTag).lowercase()
            val closeGt = line.indexOf('>', endTag)
            if (closeGt < 0) return@forEachIndexed
            val attrs = line.substring(endTag, closeGt)
            val idValue = extractHtmlId(attrs)
            if (tag in structuralTags || !idValue.isNullOrEmpty()) {
                val label = if (!idValue.isNullOrEmpty()) "<$tag #$idValue>" else "<$tag>"
                val indent = (lt / 2).coerceIn(0, 3)
                out.add(OutlineSymbol(label, "tag", idx + 1, indent))
            }
        }
        return out
    }

    private fun extractHtmlId(attrs: String): String? {
        var i = 0
        while (i < attrs.length - 3) {
            if ((i == 0 || attrs[i - 1].isWhitespace()) &&
                attrs[i].equals('i', ignoreCase = true) &&
                attrs[i + 1].equals('d', ignoreCase = true)
            ) {
                var p = skipSpaces(attrs, i + 2)
                if (p < attrs.length && attrs[p] == '=') {
                    p = skipSpaces(attrs, p + 1)
                    if (p < attrs.length && (attrs[p] == '"' || attrs[p] == '\'')) {
                        val quote = attrs[p]
                        val endQ = attrs.indexOf(quote, p + 1)
                        if (endQ > p + 1) return attrs.substring(p + 1, endQ)
                    }
                }
            }
            i++
        }
        return null
    }

    private fun parseCss(lines: List<String>): List<OutlineSymbol> {
        val out = ArrayList<OutlineSymbol>()
        lines.forEachIndexed { idx, line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("/*") || trimmed.startsWith("*")) return@forEachIndexed
            val firstChar = trimmed[0]
            if (firstChar == '.' || firstChar == '#' || firstChar == '@' || firstChar.isLetter()) {
                val braceIdx = trimmed.indexOf('{')
                if (braceIdx in 1..85) {
                    val semiIdx = trimmed.indexOf(';')
                    if (semiIdx < 0 || semiIdx > braceIdx) {
                        val selector = trimmed.substring(0, braceIdx).trim()
                        if (selector.isNotEmpty()) {
                            out.add(OutlineSymbol(selector, "rule", idx + 1, 0))
                        }
                    }
                }
            }
        }
        return out
    }

    private fun parseMarkdown(lines: List<String>): List<OutlineSymbol> {
        val out = ArrayList<OutlineSymbol>()
        var inFence = false
        lines.forEachIndexed { idx, line ->
            val trimmedStart = line.trimStart()
            if (trimmedStart.startsWith("```") || trimmedStart.startsWith("~~~")) {
                inFence = !inFence
                return@forEachIndexed
            }
            if (!inFence && line.startsWith("#")) {
                var hashes = 0
                while (hashes < line.length && hashes < 6 && line[hashes] == '#') hashes++
                if (hashes in 1..6 && hashes < line.length && line[hashes] == ' ') {
                    val title = line.substring(hashes + 1).trim()
                    if (title.isNotEmpty()) {
                        out.add(OutlineSymbol(title, "H$hashes", idx + 1, (hashes - 1).coerceIn(0, 4)))
                    }
                }
            }
        }
        return out
    }

    private fun parseJson(lines: List<String>): List<OutlineSymbol> {
        val out = ArrayList<OutlineSymbol>()
        var objectDepth = 0
        val maxSymbols = 500
        lines.forEachIndexed { idx, line ->
            if (out.size >= maxSymbols) return@forEachIndexed
            var i = 0
            var inString = false
            var escaped = false
            while (i < line.length) {
                val c = line[i]
                if (escaped) {
                    escaped = false
                    i++
                    continue
                }
                if (inString) {
                    if (c == '\\') {
                        escaped = true
                    } else if (c == '"') {
                        inString = false
                    }
                    i++
                    continue
                }
                when (c) {
                    '{' -> {
                        objectDepth++
                        i++
                    }
                    '}' -> {
                        objectDepth = (objectDepth - 1).coerceAtLeast(0)
                        i++
                    }
                    '"' -> {
                        // Read string literal and check if followed by ':'
                        val strStart = i + 1
                        var j = strStart
                        var strEsc = false
                        while (j < line.length) {
                            val sc = line[j]
                            if (strEsc) {
                                strEsc = false
                            } else if (sc == '\\') {
                                strEsc = true
                            } else if (sc == '"') {
                                break
                            }
                            j++
                        }
                        if (j < line.length && line[j] == '"') {
                            val afterQuote = skipSpaces(line, j + 1)
                            if (afterQuote < line.length && line[afterQuote] == ':') {
                                val keyName = line.substring(strStart, j)
                                if (keyName.isNotEmpty() && out.size < maxSymbols) {
                                    out.add(
                                        OutlineSymbol(
                                            name = keyName,
                                            kind = "key",
                                            lineNumber = idx + 1,
                                            depth = (objectDepth - 1).coerceIn(0, 4)
                                        )
                                    )
                                }
                            }
                            i = j + 1
                        } else {
                            inString = true
                            i = line.length
                        }
                    }
                    else -> i++
                }
            }
        }
        return out
    }
}
