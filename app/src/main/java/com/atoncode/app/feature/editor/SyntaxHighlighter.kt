package com.atoncode.app.feature.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

enum class CodeLanguage(val label: String, val extensions: Set<String>) {
    KOTLIN("Kotlin", setOf("kt", "kts")),
    JAVA("Java", setOf("java")),
    PYTHON("Python", setOf("py")),
    JAVASCRIPT("JavaScript", setOf("js", "mjs", "cjs", "jsx")),
    TYPESCRIPT("TypeScript", setOf("ts", "tsx")),
    HTML("HTML", setOf("html", "htm")),
    CSS("CSS", setOf("css", "scss")),
    JSON("JSON", setOf("json")),
    XML("XML", setOf("xml", "svg")),
    PHP("PHP", setOf("php")),
    GO("Go", setOf("go")),
    RUST("Rust", setOf("rs")),
    C("C", setOf("c", "h")),
    CPP("C++", setOf("cpp", "cc", "cxx", "hpp")),
    SQL("SQL", setOf("sql")),
    YAML("YAML", setOf("yaml", "yml")),
    MARKDOWN("Markdown", setOf("md", "markdown")),
    TEXT("Plain Text", setOf("txt", "log", "env", "gitignore", "properties", "toml", "gradle"));

    companion object {
        fun fromExtension(ext: String): CodeLanguage {
            val clean = ext.trim().lowercase().removePrefix(".")
            return entries.firstOrNull { clean in it.extensions } ?: TEXT
        }

        val PREVIEWABLE_EXTENSIONS: Set<String> = entries.flatMap { it.extensions }.toSet() + setOf("sh", "bat", "conf", "ini")
    }
}

data class SyntaxThemePalette(
    val keyword: Color,
    val string: Color,
    val comment: Color,
    val number: Color,
    val typeOrTag: Color,
    val searchHighlightBg: Color,
    val activeMatchBg: Color,
    val whitespace: Color = Color(0x55868A91),
    val bracketMatchBg: Color = Color(0xFF43454A),
    val function: Color = Color(0xFF56A8F5),
    val property: Color = Color(0xFFC77DBB),
    val htmlTag: Color = Color(0xFFD5B778),
    val attributeOrAnnotation: Color = Color(0xFFB3AE60),
    val defaultText: Color = Color(0xFFBCBEC4),
    val todo: Color = Color(0xFF56A8F5)
) {
    companion object {
        fun forDarkMode(isDark: Boolean): SyntaxThemePalette = if (isDark) {
            // New Darcula dark palette
            SyntaxThemePalette(
                keyword = Color(0xFFCF8E6D),
                string = Color(0xFF6AAB73),
                comment = Color(0xFF7A7E85),
                number = Color(0xFF2AACB8),
                typeOrTag = Color(0xFFD5B778),
                searchHighlightBg = Color(0x55F2C55C),
                activeMatchBg = Color(0xAAF2C55C),
                whitespace = Color(0x55868A91),
                bracketMatchBg = Color(0xFF43454A),
                function = Color(0xFF56A8F5),
                property = Color(0xFFC77DBB),
                htmlTag = Color(0xFFD5B778),
                attributeOrAnnotation = Color(0xFFB3AE60),
                defaultText = Color(0xFFBCBEC4),
                todo = Color(0xFF56A8F5)
            )
        } else {
            // IntelliJ Light palette
            SyntaxThemePalette(
                keyword = Color(0xFF0033B3),
                string = Color(0xFF067D17),
                comment = Color(0xFF8C8C8C),
                number = Color(0xFF1750EB),
                typeOrTag = Color(0xFF0033B3),
                searchHighlightBg = Color(0x55F59E0B),
                activeMatchBg = Color(0x99F59E0B),
                whitespace = Color(0x556C707E),
                bracketMatchBg = Color(0xFFDBEAFE),
                function = Color(0xFF00627A),
                property = Color(0xFF871094),
                htmlTag = Color(0xFF0033B3),
                attributeOrAnnotation = Color(0xFF174AD4),
                defaultText = Color(0xFF080808),
                todo = Color(0xFF008DDE)
            )
        }
        fun darcula(): SyntaxThemePalette = SyntaxThemePalette(
            keyword = Color(0xFFCC7832),
            string = Color(0xFF6A8759),
            comment = Color(0xFF808080),
            number = Color(0xFF6897BB),
            typeOrTag = Color(0xFFE8BF6A),
            searchHighlightBg = Color(0x55BE9117),
            activeMatchBg = Color(0xAABE9117),
            whitespace = Color(0x55808080),
            bracketMatchBg = Color(0xFF3B514D),
            function = Color(0xFFFFC66D),
            property = Color(0xFF9876AA),
            htmlTag = Color(0xFFE8BF6A),
            attributeOrAnnotation = Color(0xFFBBB529),
            defaultText = Color(0xFFA9B7C6),
            todo = Color(0xFFA8C023)
        )

        fun forScheme(
            scheme: com.atoncode.app.domain.model.EditorColorScheme,
            systemIsDark: Boolean
        ): SyntaxThemePalette = when (scheme) {
            com.atoncode.app.domain.model.EditorColorScheme.AUTO -> forDarkMode(systemIsDark)
            com.atoncode.app.domain.model.EditorColorScheme.ATON_DARK -> forDarkMode(true)
            com.atoncode.app.domain.model.EditorColorScheme.DARCULA -> darcula()
            com.atoncode.app.domain.model.EditorColorScheme.INTELLI_LIGHT -> forDarkMode(false)
        }

        /**
         * Builds the editor highlight palette from the active theme tokens, so
         * syntax colours follow the theme instead of a fixed scheme.
         */
        fun fromTokens(tokens: com.atoncode.app.core.ui.theme.AtonSyntaxColors): SyntaxThemePalette =
            SyntaxThemePalette(
                keyword = tokens.keyword,
                string = tokens.string,
                comment = tokens.comment,
                number = tokens.number,
                typeOrTag = tokens.tag,
                searchHighlightBg = tokens.keyword.copy(alpha = 0.30f),
                activeMatchBg = tokens.keyword.copy(alpha = 0.55f),
                whitespace = tokens.comment.copy(alpha = 0.45f),
                bracketMatchBg = tokens.comment.copy(alpha = 0.22f),
                function = tokens.function,
                property = tokens.property,
                htmlTag = tokens.tag,
                attributeOrAnnotation = tokens.attribute,
                defaultText = tokens.defaultText,
                todo = tokens.todo
            )
    }
}

class SyntaxVisualTransformation(
    private val language: CodeLanguage,
    private val palette: SyntaxThemePalette,
    private val searchQuery: String = "",
    private val activeMatchIndex: Int = -1,
    private val showWhitespace: Boolean = false,
    private val searchMatchesOverride: List<IntRange>? = null,
    private val matchedBrackets: Pair<Int, Int>? = null,
    private val collapsedFolds: List<CollapsedFoldSpan> = emptyList()
) : VisualTransformation {
    private var cachedRawText: String? = null
    private var cachedBaseHighlighted: AnnotatedString? = null

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val base = if (cachedRawText == raw && cachedBaseHighlighted != null) {
            cachedBaseHighlighted!!
        } else {
            SyntaxHighlighter.highlight(
                code = raw,
                language = language,
                palette = palette,
                searchQuery = "",
                activeMatchIndex = -1,
                showWhitespace = showWhitespace,
                searchMatchesOverride = emptyList(),
                matchedBrackets = null
            ).also {
                cachedRawText = raw
                cachedBaseHighlighted = it
            }
        }
        val highlighted = SyntaxHighlighter.applyOverlaysOnly(
            base = base,
            code = raw,
            query = searchQuery,
            activeMatchIndex = activeMatchIndex,
            palette = palette,
            searchMatchesOverride = searchMatchesOverride,
            matchedBrackets = matchedBrackets
        )
        if (collapsedFolds.isEmpty()) {
            return TransformedText(highlighted, OffsetMapping.Identity)
        }
        val validFolds = collapsedFolds.filter {
            it.startOffset in 0..raw.length && it.endOffset in (it.startOffset + 1)..raw.length
        }
        if (validFolds.isEmpty()) {
            return TransformedText(highlighted, OffsetMapping.Identity)
        }
        val placeholder = CodeFoldingEngine.FOLD_PLACEHOLDER
        val folded = buildAnnotatedString {
            var cursor = 0
            for (span in validFolds) {
                if (span.startOffset < cursor) continue
                if (span.startOffset > cursor) {
                    append(highlighted.subSequence(cursor, span.startOffset))
                }
                val phStart = length
                append(placeholder)
                addStyle(
                    SpanStyle(
                        color = palette.comment,
                        background = palette.bracketMatchBg,
                        fontStyle = FontStyle.Italic
                    ),
                    phStart,
                    phStart + placeholder.length
                )
                cursor = span.endOffset
            }
            if (cursor < highlighted.length) {
                append(highlighted.subSequence(cursor, highlighted.length))
            }
        }
        val mapping = FoldOffsetMapping(
            rawLength = raw.length,
            transLength = folded.length,
            spans = validFolds,
            placeholderLength = placeholder.length
        )
        return TransformedText(folded, mapping)
    }
}

object SyntaxHighlighter {

    private val commonKeywords = mapOf(
        CodeLanguage.KOTLIN to Regex("\\b(package|import|class|interface|object|data|sealed|enum|fun|val|var|if|else|when|for|while|return|suspend|override|private|public|internal|protected|companion|null|true|false|this|super|try|catch|finally|throw|in|is|as|by|init)\\b"),
        CodeLanguage.JAVA to Regex("\\b(package|import|class|interface|enum|public|private|protected|static|final|void|int|long|boolean|double|float|String|if|else|switch|case|for|while|return|new|null|true|false|this|super|try|catch|finally|throw|extends|implements)\\b"),
        CodeLanguage.PYTHON to Regex("\\b(def|class|import|from|as|if|elif|else|for|while|in|return|yield|with|try|except|finally|raise|pass|break|continue|lambda|async|await|None|True|False|and|or|not|is|self)\\b"),
        CodeLanguage.JAVASCRIPT to Regex("\\b(const|let|var|function|return|if|else|for|while|switch|case|break|continue|import|export|from|default|class|extends|new|this|async|await|try|catch|finally|throw|null|undefined|true|false|typeof)\\b"),
        CodeLanguage.TYPESCRIPT to Regex("\\b(const|let|var|function|return|if|else|for|while|switch|case|import|export|from|default|class|interface|type|enum|implements|extends|new|this|async|await|try|catch|null|undefined|true|false|readonly|private|public)\\b"),
        CodeLanguage.GO to Regex("\\b(package|import|func|type|struct|interface|var|const|if|else|for|range|switch|case|default|return|go|defer|select|chan|map|nil|true|false|make|len)\\b"),
        CodeLanguage.RUST to Regex("\\b(fn|let|mut|const|struct|enum|impl|trait|pub|mod|use|crate|if|else|match|for|while|loop|return|async|await|Some|None|Ok|Err|true|false|self|Self)\\b"),
        CodeLanguage.C to Regex("\\b(#include|#define|int|long|short|char|float|double|void|struct|typedef|enum|const|static|if|else|for|while|switch|case|return|sizeof|NULL)\\b"),
        CodeLanguage.CPP to Regex("\\b(#include|#define|class|struct|namespace|using|template|typename|auto|const|constexpr|void|int|long|bool|double|std|if|else|for|while|switch|case|return|nullptr|true|false|public|private|virtual|override)\\b"),
        CodeLanguage.PHP to Regex("\\b(function|class|interface|trait|namespace|use|public|private|protected|static|return|if|elseif|else|foreach|for|while|echo|new|null|true|false|array)\\b"),
        CodeLanguage.SQL to Regex("(?i)\\b(SELECT|FROM|WHERE|INSERT|INTO|VALUES|UPDATE|SET|DELETE|CREATE|TABLE|ALTER|DROP|JOIN|LEFT|RIGHT|INNER|ON|GROUP|BY|ORDER|LIMIT|AS|AND|OR|NOT|NULL|PRIMARY|KEY|DEFAULT)\\b"),
        CodeLanguage.CSS to Regex("\\b(display|flex|grid|color|background|margin|padding|border|width|height|position|font|align|justify|important|none|auto|solid)\\b"),
        CodeLanguage.JSON to Regex("\\b(true|false|null)\\b"),
        CodeLanguage.YAML to Regex("\\b(true|false|null|yes|no)\\b")
    )

    private const val MAX_HIGHLIGHT_LENGTH = 25_000

    private val numberRegex = Regex("\\b\\d+(\\.\\d+)?\\b")
    private val hashCommentRegex = Regex("#.*")
    private val tagRegex = Regex("</?[a-zA-Z0-9_:-]+|/?>")
    private val htmlAttrRegex = Regex("\\b([a-zA-Z_:][a-zA-Z0-9_.:-]*)\\s*=")
    private val mdHeadingRegex = Regex("(?m)^#{1,6}\\s.*$")
    private val annotationRegex = Regex("@[A-Za-z_][A-Za-z0-9_]*")
    private val functionCallRegex = Regex("\\b([A-Za-z_][A-Za-z0-9_]*)\\s*(?=\\()")
    private val propertyAccessRegex = Regex("\\.([A-Za-z_][A-Za-z0-9_]*)\\b")
    private val jsonKeyRegex = Regex("\"([^\"\\\\\\n]{1,120})\"\\s*:")
    private val todoRegex = Regex("\\b(TODO|FIXME)\\b", RegexOption.IGNORE_CASE)

    fun highlight(
        code: String,
        language: CodeLanguage,
        palette: SyntaxThemePalette,
        searchQuery: String = "",
        activeMatchIndex: Int = -1,
        showWhitespace: Boolean = false,
        searchMatchesOverride: List<IntRange>? = null,
        matchedBrackets: Pair<Int, Int>? = null
    ): AnnotatedString {
        if (code.isEmpty()) return AnnotatedString("")
        val displayCode = if (!showWhitespace) {
            code
        } else {
            buildString(code.length) {
                for (ch in code) {
                    when (ch) {
                        ' ' -> append('·')
                        '\t' -> append('→')
                        else -> append(ch)
                    }
                }
            }
        }
        // Guard very large inputs so typing and chat scrolling stay fast and stack-safe
        if (code.length > MAX_HIGHLIGHT_LENGTH) {
            return applyOverlayHighlights(
                base = AnnotatedString(displayCode),
                code = code,
                query = searchQuery,
                activeMatchIndex = activeMatchIndex,
                palette = palette,
                searchMatchesOverride = searchMatchesOverride,
                matchedBrackets = matchedBrackets
            )
        }

        val base = runCatching {
            val builder = AnnotatedString.Builder(displayCode)
            builder.addStyle(SpanStyle(color = palette.defaultText), 0, displayCode.length)

            when (language) {
                CodeLanguage.MARKDOWN -> {
                    mdHeadingRegex.findAll(code).forEach {
                        builder.addStyle(
                            SpanStyle(color = palette.keyword, fontWeight = FontWeight.SemiBold),
                            it.range.first,
                            it.range.last + 1
                        )
                    }
                }
                CodeLanguage.HTML, CodeLanguage.XML -> {
                    htmlAttrRegex.findAll(code).forEach { match ->
                        val g = match.groups[1]
                        if (g != null) {
                            builder.addStyle(
                                SpanStyle(color = palette.attributeOrAnnotation),
                                g.range.first,
                                g.range.last + 1
                            )
                        }
                    }
                    tagRegex.findAll(code).forEach {
                        builder.addStyle(SpanStyle(color = palette.htmlTag), it.range.first, it.range.last + 1)
                    }
                }
                CodeLanguage.JSON -> {
                    commonKeywords[language]?.findAll(code)?.forEach {
                        builder.addStyle(
                            SpanStyle(color = palette.keyword, fontWeight = FontWeight.Medium),
                            it.range.first,
                            it.range.last + 1
                        )
                    }
                }
                else -> {
                    propertyAccessRegex.findAll(code).forEach { match ->
                        val g = match.groups[1]
                        if (g != null) {
                            builder.addStyle(
                                SpanStyle(color = palette.property),
                                g.range.first,
                                g.range.last + 1
                            )
                        }
                    }
                    functionCallRegex.findAll(code).forEach { match ->
                        val g = match.groups[1]
                        if (g != null) {
                            builder.addStyle(
                                SpanStyle(color = palette.function),
                                g.range.first,
                                g.range.last + 1
                            )
                        }
                    }
                    commonKeywords[language]?.findAll(code)?.forEach {
                        builder.addStyle(
                            SpanStyle(color = palette.keyword, fontWeight = FontWeight.Medium),
                            it.range.first,
                            it.range.last + 1
                        )
                    }
                    annotationRegex.findAll(code).forEach {
                        builder.addStyle(
                            SpanStyle(color = palette.attributeOrAnnotation),
                            it.range.first,
                            it.range.last + 1
                        )
                    }
                }
            }

            numberRegex.findAll(code).forEach {
                builder.addStyle(SpanStyle(color = palette.number), it.range.first, it.range.last + 1)
            }
            scanQuotedStringRanges(code).forEach { range ->
                builder.addStyle(SpanStyle(color = palette.string), range.first, range.last + 1)
            }
            if (language == CodeLanguage.JSON) {
                jsonKeyRegex.findAll(code).forEach { match ->
                    val g = match.groups[1]
                    if (g != null) {
                        builder.addStyle(
                            SpanStyle(color = palette.property),
                            (g.range.first - 1).coerceAtLeast(0),
                            (g.range.last + 2).coerceAtMost(code.length)
                        )
                    }
                }
            }

            val commentRanges: List<IntRange> = when (language) {
                CodeLanguage.PYTHON, CodeLanguage.YAML ->
                    hashCommentRegex.findAll(code).map { it.range }.toList()
                CodeLanguage.SQL ->
                    scanLineAndBlockCommentRanges(code, linePrefix = "--")
                CodeLanguage.HTML, CodeLanguage.XML ->
                    scanDelimitedRanges(code, "<!--", "-->")
                CodeLanguage.JSON, CodeLanguage.MARKDOWN, CodeLanguage.TEXT ->
                    emptyList()
                else ->
                    scanLineAndBlockCommentRanges(code, linePrefix = "//")
            }
            commentRanges.forEach { range ->
                builder.addStyle(
                    SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic),
                    range.first,
                    range.last + 1
                )
                val slice = code.substring(range.first, range.last + 1)
                todoRegex.findAll(slice).forEach { todoMatch ->
                    builder.addStyle(
                        SpanStyle(
                            color = palette.todo,
                            fontWeight = FontWeight.Bold,
                            fontStyle = FontStyle.Italic
                        ),
                        range.first + todoMatch.range.first,
                        range.first + todoMatch.range.last + 1
                    )
                }
            }

            if (showWhitespace) {
                var i = 0
                while (i < code.length) {
                    val ch = code[i]
                    if (ch == ' ' || ch == '\t') {
                        val start = i
                        while (i < code.length && (code[i] == ' ' || code[i] == '\t')) i++
                        builder.addStyle(SpanStyle(color = palette.whitespace), start, i)
                    } else {
                        i++
                    }
                }
            }

            builder.toAnnotatedString()
        }.getOrElse {
            AnnotatedString(displayCode)
        }
        return applyOverlayHighlights(
            base = base,
            code = code,
            query = searchQuery,
            activeMatchIndex = activeMatchIndex,
            palette = palette,
            searchMatchesOverride = searchMatchesOverride,
            matchedBrackets = matchedBrackets
        )
    }

    private fun scanQuotedStringRanges(code: String): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        var i = 0
        val len = code.length
        while (i < len) {
            val ch = code[i]
            if (ch == '"' || ch == '\'') {
                val start = i
                i++
                var closed = false
                while (i < len) {
                    val cur = code[i]
                    if (cur == '\\') {
                        i += 2
                        continue
                    }
                    if (cur == ch) {
                        ranges.add(start..i)
                        i++
                        closed = true
                        break
                    }
                    if (cur == '\n') {
                        break
                    }
                    i++
                }
                if (!closed) {
                    ranges.add(start until i)
                }
            } else {
                i++
            }
        }
        return ranges
    }

    private fun scanLineAndBlockCommentRanges(code: String, linePrefix: String): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        var i = 0
        val len = code.length
        while (i < len) {
            val ch = code[i]
            if (ch == '"' || ch == '\'') {
                i++
                while (i < len) {
                    val cur = code[i]
                    if (cur == '\\') {
                        i += 2
                        continue
                    }
                    if (cur == ch || cur == '\n') {
                        i++
                        break
                    }
                    i++
                }
                continue
            }
            if (code.startsWith(linePrefix, startIndex = i)) {
                val start = i
                val nl = code.indexOf('\n', startIndex = i + linePrefix.length)
                val endExclusive = if (nl >= 0) nl else len
                if (endExclusive > start) {
                    ranges.add(start until endExclusive)
                }
                i = endExclusive
                continue
            }
            if (code.startsWith("/*", startIndex = i)) {
                val start = i
                val closeIdx = code.indexOf("*/", startIndex = i + 2)
                val endExclusive = if (closeIdx >= 0) closeIdx + 2 else len
                ranges.add(start until endExclusive)
                i = endExclusive
                continue
            }
            i++
        }
        return ranges
    }

    private fun scanDelimitedRanges(code: String, openToken: String, closeToken: String): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        var i = 0
        val len = code.length
        while (i < len) {
            val start = code.indexOf(openToken, startIndex = i)
            if (start < 0) break
            val closeIdx = code.indexOf(closeToken, startIndex = start + openToken.length)
            val endExclusive = if (closeIdx >= 0) closeIdx + closeToken.length else len
            ranges.add(start until endExclusive)
            i = endExclusive
        }
        return ranges
    }

    fun applyOverlaysOnly(
        base: AnnotatedString,
        code: String,
        query: String,
        activeMatchIndex: Int,
        palette: SyntaxThemePalette,
        searchMatchesOverride: List<IntRange>?,
        matchedBrackets: Pair<Int, Int>?
    ): AnnotatedString = applyOverlayHighlights(
        base = base,
        code = code,
        query = query,
        activeMatchIndex = activeMatchIndex,
        palette = palette,
        searchMatchesOverride = searchMatchesOverride,
        matchedBrackets = matchedBrackets
    )

    private fun applyOverlayHighlights(
        base: AnnotatedString,
        code: String,
        query: String,
        activeMatchIndex: Int,
        palette: SyntaxThemePalette,
        searchMatchesOverride: List<IntRange>?,
        matchedBrackets: Pair<Int, Int>?
    ): AnnotatedString {
        val matches = searchMatchesOverride ?: if (query.isEmpty()) emptyList() else findMatchRanges(code, query)
        if (matches.isEmpty() && matchedBrackets == null) return base
        return buildAnnotatedString {
            append(base)
            matches.forEachIndexed { idx, range ->
                val safeStart = range.first.coerceIn(0, code.length)
                val safeEnd = (range.last + 1).coerceIn(safeStart, code.length)
                if (safeStart < safeEnd) {
                    val bg = if (idx == activeMatchIndex) palette.activeMatchBg else palette.searchHighlightBg
                    addStyle(SpanStyle(background = bg), safeStart, safeEnd)
                }
            }
            matchedBrackets?.let { (firstIdx, secondIdx) ->
                if (firstIdx in code.indices) {
                    addStyle(
                        SpanStyle(background = palette.bracketMatchBg, fontWeight = FontWeight.Bold),
                        firstIdx,
                        firstIdx + 1
                    )
                }
                if (secondIdx in code.indices) {
                    addStyle(
                        SpanStyle(background = palette.bracketMatchBg, fontWeight = FontWeight.Bold),
                        secondIdx,
                        secondIdx + 1
                    )
                }
            }
        }
    }

    fun findMatchRanges(text: String, query: String, ignoreCase: Boolean = true): List<IntRange> {
        if (query.isEmpty()) return emptyList()
        val results = mutableListOf<IntRange>()
        var start = 0
        while (start <= text.length - query.length) {
            val idx = text.indexOf(query, startIndex = start, ignoreCase = ignoreCase)
            if (idx < 0) break
            results.add(idx until (idx + query.length))
            start = idx + maxOf(1, query.length)
        }
        return results
    }
}
