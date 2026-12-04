package com.atoncode.app.feature.editor

data class OutlineSymbol(
    val name: String,
    val kind: String,
    val lineNumber: Int,
    val depth: Int = 0
)

object CodeOutlineParser {

    private val ktClassRegex = Regex("""^\s*(?:public|private|internal|protected|open|abstract|sealed|data|enum|value|annotation|final)?\s*(class|interface|object|enum\s+class)\s+([A-Za-z_][A-Za-z0-9_]*)""")
    private val ktFunRegex = Regex("""^\s*(?:public|private|internal|protected|override|suspend|inline|operator|tailrec|open)?\s*fun\s+(?:<[^>]+>\s*)?(?:[A-Za-z_][A-Za-z0-9_<>?]*\.)?([A-Za-z_][A-Za-z0-9_]*)\s*\(""")
    private val ktPropRegex = Regex("""^\s*(?:private|internal|protected|public|const|override|lateinit)?\s*(val|var)\s+([A-Za-z_][A-Za-z0-9_]*)\s*[:=]""")

    private val javaClassRegex = Regex("""^\s*(?:public|private|protected|abstract|final|static)?\s*(class|interface|enum|record)\s+([A-Za-z_][A-Za-z0-9_]*)""")
    private val javaMethodRegex = Regex("""^\s*(?:public|private|protected|static|final|synchronized|abstract|default|\s)+[A-Za-z_<>\[\]?]+\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(""")

    private val pyClassRegex = Regex("""^(\s*)class\s+([A-Za-z_][A-Za-z0-9_]*)""")
    private val pyDefRegex = Regex("""^(\s*)(?:async\s+)?def\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(""")

    private val jsClassRegex = Regex("""^\s*(?:export\s+(?:default\s+)?)?(class|interface|type|enum)\s+([A-Za-z_$][A-Za-z0-9_$]*)""")
    private val jsFnRegex = Regex("""^\s*(?:export\s+(?:default\s+)?)?(?:async\s+)?function\s+([A-Za-z_$][A-Za-z0-9_$]*)\s*\(""")
    private val jsConstFnRegex = Regex("""^\s*(?:export\s+)?(?:const|let|var)\s+([A-Za-z_$][A-Za-z0-9_$]*)\s*=\s*(?:async\s*)?(?:\([^)]*\)|[A-Za-z_$][A-Za-z0-9_$]*)\s*=>""")

    private val htmlTagRegex = Regex("""^\s*<([a-zA-Z][a-zA-Z0-9-]*)(?:[^>]*\bid=["']([^"']+)["'])?[^>]*>""")
    private val cssSelectorRegex = Regex("""^\s*([.#@a-zA-Z][^{};]{1,80})\{""")
    private val mdHeadingRegex = Regex("""^(#{1,6})\s+(.+?)\s*$""")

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
            else -> emptyList()
        }
    }

    private fun parseKotlin(lines: List<String>): List<OutlineSymbol> {
        val out = ArrayList<OutlineSymbol>()
        var braceDepth = 0
        lines.forEachIndexed { idx, line ->
            val trimmed = line.trim()
            if (!trimmed.startsWith("//") && !trimmed.startsWith("*")) {
                ktClassRegex.find(line)?.let { m ->
                    out.add(OutlineSymbol(m.groupValues[2], m.groupValues[1], idx + 1, braceDepth.coerceAtMost(3)))
                } ?: ktFunRegex.find(line)?.let { m ->
                    out.add(OutlineSymbol("${m.groupValues[1]}()", "fun", idx + 1, braceDepth.coerceAtMost(3)))
                } ?: if (braceDepth <= 1) {
                    ktPropRegex.find(line)?.let { m ->
                        out.add(OutlineSymbol(m.groupValues[2], m.groupValues[1], idx + 1, braceDepth.coerceAtMost(3)))
                    }
                } else Unit
                braceDepth += trimmed.count { it == '{' } - trimmed.count { it == '}' }
                if (braceDepth < 0) braceDepth = 0
            }
        }
        return out
    }

    private fun parseJava(lines: List<String>): List<OutlineSymbol> {
        val out = ArrayList<OutlineSymbol>()
        var braceDepth = 0
        lines.forEachIndexed { idx, line ->
            val trimmed = line.trim()
            if (!trimmed.startsWith("//") && !trimmed.startsWith("*")) {
                javaClassRegex.find(line)?.let { m ->
                    out.add(OutlineSymbol(m.groupValues[2], m.groupValues[1], idx + 1, braceDepth.coerceAtMost(3)))
                } ?: run {
                    val m = javaMethodRegex.find(line)
                    if (m != null) {
                        val name = m.groupValues[1]
                        if (name !in setOf("if", "for", "while", "switch", "catch", "return")) {
                            out.add(OutlineSymbol("$name()", "method", idx + 1, braceDepth.coerceAtMost(3)))
                        }
                    }
                }
                braceDepth += trimmed.count { it == '{' } - trimmed.count { it == '}' }
                if (braceDepth < 0) braceDepth = 0
            }
        }
        return out
    }

    private fun parsePython(lines: List<String>): List<OutlineSymbol> {
        val out = ArrayList<OutlineSymbol>()
        lines.forEachIndexed { idx, line ->
            pyClassRegex.find(line)?.let { m ->
                val depth = (m.groupValues[1].length / 4).coerceAtMost(3)
                out.add(OutlineSymbol(m.groupValues[2], "class", idx + 1, depth))
            } ?: pyDefRegex.find(line)?.let { m ->
                val depth = (m.groupValues[1].length / 4).coerceAtMost(3)
                out.add(OutlineSymbol("${m.groupValues[2]}()", "def", idx + 1, depth))
            }
        }
        return out
    }

    private fun parseJsTs(lines: List<String>): List<OutlineSymbol> {
        val out = ArrayList<OutlineSymbol>()
        var braceDepth = 0
        lines.forEachIndexed { idx, line ->
            val trimmed = line.trim()
            if (!trimmed.startsWith("//") && !trimmed.startsWith("*")) {
                jsClassRegex.find(line)?.let { m ->
                    out.add(OutlineSymbol(m.groupValues[2], m.groupValues[1], idx + 1, braceDepth.coerceAtMost(3)))
                } ?: jsFnRegex.find(line)?.let { m ->
                    out.add(OutlineSymbol("${m.groupValues[1]}()", "function", idx + 1, braceDepth.coerceAtMost(3)))
                } ?: jsConstFnRegex.find(line)?.let { m ->
                    out.add(OutlineSymbol("${m.groupValues[1]}()", "const", idx + 1, braceDepth.coerceAtMost(3)))
                }
                braceDepth += trimmed.count { it == '{' } - trimmed.count { it == '}' }
                if (braceDepth < 0) braceDepth = 0
            }
        }
        return out
    }

    private fun parseHtml(lines: List<String>): List<OutlineSymbol> {
        val out = ArrayList<OutlineSymbol>()
        val structuralTags = setOf("html", "head", "body", "header", "nav", "main", "section", "article", "aside", "footer", "form", "div", "script", "style")
        lines.forEachIndexed { idx, line ->
            htmlTagRegex.find(line)?.let { m ->
                val tag = m.groupValues[1].lowercase()
                val id = m.groupValues.getOrNull(2).orEmpty()
                if (tag in structuralTags || id.isNotEmpty()) {
                    val label = if (id.isNotEmpty()) "<$tag #$id>" else "<$tag>"
                    val indent = (line.indexOf('<') / 2).coerceIn(0, 3)
                    out.add(OutlineSymbol(label, "tag", idx + 1, indent))
                }
            }
        }
        return out
    }

    private fun parseCss(lines: List<String>): List<OutlineSymbol> {
        val out = ArrayList<OutlineSymbol>()
        lines.forEachIndexed { idx, line ->
            val trimmed = line.trim()
            if (!trimmed.startsWith("/*") && !trimmed.startsWith("*")) {
                cssSelectorRegex.find(line)?.let { m ->
                    out.add(OutlineSymbol(m.groupValues[1].trim(), "rule", idx + 1, 0))
                }
            }
        }
        return out
    }

    private fun parseMarkdown(lines: List<String>): List<OutlineSymbol> {
        val out = ArrayList<OutlineSymbol>()
        var inFence = false
        lines.forEachIndexed { idx, line ->
            if (line.trimStart().startsWith("```")) {
                inFence = !inFence
                return@forEachIndexed
            }
            if (!inFence) {
                mdHeadingRegex.find(line)?.let { m ->
                    val level = m.groupValues[1].length
                    out.add(OutlineSymbol(m.groupValues[2], "H$level", idx + 1, (level - 1).coerceIn(0, 4)))
                }
            }
        }
        return out
    }
}
