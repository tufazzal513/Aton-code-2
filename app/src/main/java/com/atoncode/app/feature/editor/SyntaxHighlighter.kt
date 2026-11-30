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
    val activeMatchBg: Color
) {
    companion object {
        fun forDarkMode(isDark: Boolean): SyntaxThemePalette = if (isDark) {
            SyntaxThemePalette(
                keyword = Color(0xFF93C5FD),
                string = Color(0xFF86EFAC),
                comment = Color(0xFF64748B),
                number = Color(0xFFFCD34D),
                typeOrTag = Color(0xFF67E8F9),
                searchHighlightBg = Color(0x55F59E0B),
                activeMatchBg = Color(0xAAF59E0B)
            )
        } else {
            SyntaxThemePalette(
                keyword = Color(0xFF1D4ED8),
                string = Color(0xFF15803D),
                comment = Color(0xFF64748B),
                number = Color(0xFFB45309),
                typeOrTag = Color(0xFF0E7490),
                searchHighlightBg = Color(0x55F59E0B),
                activeMatchBg = Color(0x99F59E0B)
            )
        }
    }
}

class SyntaxVisualTransformation(
    private val language: CodeLanguage,
    private val palette: SyntaxThemePalette,
    private val searchQuery: String = "",
    private val activeMatchIndex: Int = -1
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val highlighted = SyntaxHighlighter.highlight(
            code = text.text,
            language = language,
            palette = palette,
            searchQuery = searchQuery,
            activeMatchIndex = activeMatchIndex
        )
        return TransformedText(highlighted, OffsetMapping.Identity)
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

    private val stringRegex = Regex("\"([^\"\\\\]|\\\\.)*\"|'([^'\\\\]|\\\\.)*'")
    private val numberRegex = Regex("\\b\\d+(\\.\\d+)?\\b")
    private val slashCommentRegex = Regex("//.*|/\\*[\\s\\S]*?\\*/")
    private val hashCommentRegex = Regex("#.*")
    private val sqlCommentRegex = Regex("--.*|/\\*[\\s\\S]*?\\*/")
    private val tagRegex = Regex("</?[a-zA-Z0-9_:-]+|/?>")
    private val mdHeadingRegex = Regex("(?m)^#{1,6}\\s.*$")
    private val annotationRegex = Regex("@[A-Za-z_][A-Za-z0-9_]*")

    fun highlight(
        code: String,
        language: CodeLanguage,
        palette: SyntaxThemePalette,
        searchQuery: String = "",
        activeMatchIndex: Int = -1
    ): AnnotatedString {
        // Guard very large inputs so typing remains instantaneous
        if (code.length > 60_000) {
            return applySearchHighlights(AnnotatedString(code), code, searchQuery, activeMatchIndex, palette)
        }

        val builder = AnnotatedString.Builder(code)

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
                tagRegex.findAll(code).forEach {
                    builder.addStyle(SpanStyle(color = palette.typeOrTag), it.range.first, it.range.last + 1)
                }
                Regex("<!--([\\s\\S]*?)-->").findAll(code).forEach {
                    builder.addStyle(SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic), it.range.first, it.range.last + 1)
                }
            }
            else -> {
                commonKeywords[language]?.findAll(code)?.forEach {
                    builder.addStyle(
                        SpanStyle(color = palette.keyword, fontWeight = FontWeight.Medium),
                        it.range.first,
                        it.range.last + 1
                    )
                }
                annotationRegex.findAll(code).forEach {
                    builder.addStyle(SpanStyle(color = palette.typeOrTag), it.range.first, it.range.last + 1)
                }
            }
        }

        numberRegex.findAll(code).forEach {
            builder.addStyle(SpanStyle(color = palette.number), it.range.first, it.range.last + 1)
        }
        stringRegex.findAll(code).forEach {
            builder.addStyle(SpanStyle(color = palette.string), it.range.first, it.range.last + 1)
        }

        val commentMatcher = when (language) {
            CodeLanguage.PYTHON, CodeLanguage.YAML -> hashCommentRegex
            CodeLanguage.SQL -> sqlCommentRegex
            CodeLanguage.JSON, CodeLanguage.HTML, CodeLanguage.XML, CodeLanguage.MARKDOWN, CodeLanguage.TEXT -> null
            else -> slashCommentRegex
        }
        commentMatcher?.findAll(code)?.forEach {
            builder.addStyle(
                SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic),
                it.range.first,
                it.range.last + 1
            )
        }

        val base = builder.toAnnotatedString()
        return applySearchHighlights(base, code, searchQuery, activeMatchIndex, palette)
    }

    private fun applySearchHighlights(
        base: AnnotatedString,
        code: String,
        query: String,
        activeMatchIndex: Int,
        palette: SyntaxThemePalette
    ): AnnotatedString {
        if (query.isEmpty()) return base
        val matches = findMatchRanges(code, query)
        if (matches.isEmpty()) return base
        return buildAnnotatedString {
            append(base)
            matches.forEachIndexed { idx, range ->
                val bg = if (idx == activeMatchIndex) palette.activeMatchBg else palette.searchHighlightBg
                addStyle(SpanStyle(background = bg), range.first, range.last + 1)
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
