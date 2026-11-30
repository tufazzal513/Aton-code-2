package com.atoncode.app.core.agent

/**
 * Pure-Kotlin lightweight static analyzer for code analysis tools.
 * Reports exact parsed symbols, imports, and delimiter/literal checks without pretending
 * a full compiler or build verification ran.
 */
object CodeAnalysisHelper {

    private val packageRegex = Regex("^\\s*(?:package)\\s+([A-Za-z0-9_.]+)")
    private val importRegex = Regex("^\\s*(?:import\\s+.+|from\\s+\\S+\\s+import\\s+.+|#include\\s+.+)$")
    private val declRegex = Regex(
        "^\\s*(?:(?:public|private|internal|protected|open|abstract|sealed|data|enum|annotation|value|suspend|inline|override|async|export)\\s+)*" +
            "(class|interface|object|enum\\s+class|struct|typealias|fun|function|def|const\\s+fun)\\s+([A-Za-z_][A-Za-z0-9_]*)"
    )

    fun analyzeFile(path: String, content: String): String {
        val lines = content.replace("\r\n", "\n").split("\n")
        val pkg = lines.firstNotNullOfOrNull { packageRegex.find(it)?.groupValues?.get(1) }
        val imports = extractImports(content)
        val declarations = mutableListOf<String>()
        val todos = mutableListOf<String>()

        lines.forEachIndexed { idx, line ->
            val ln = idx + 1
            declRegex.find(line)?.let { m ->
                declarations.add("L$ln: ${m.groupValues[1]} ${m.groupValues[2]}")
            }
            if (line.contains("TODO", ignoreCase = true) || line.contains("FIXME", ignoreCase = true)) {
                todos.add("L$ln: ${line.trim().take(120)}")
            }
        }

        return buildString {
            appendLine("File: $path")
            appendLine("Lines: ${lines.size} (${content.length} chars)")
            pkg?.let { appendLine("Package/Namespace: $it") }
            appendLine("Imports: ${imports.size}")
            appendLine("Top/Member Declarations (${declarations.size}):")
            if (declarations.isEmpty()) {
                appendLine("  (none detected)")
            } else {
                declarations.take(80).forEach { appendLine("  - $it") }
                if (declarations.size > 80) appendLine("  ... (${declarations.size - 80} more)")
            }
            if (todos.isNotEmpty()) {
                appendLine("Markers (${todos.size}):")
                todos.take(20).forEach { appendLine("  - $it") }
            }
        }.trimEnd()
    }

    fun extractImports(content: String): List<String> {
        return content.replace("\r\n", "\n")
            .split("\n")
            .mapIndexedNotNull { idx, line ->
                val trimmed = line.trim()
                if (importRegex.matches(trimmed)) "L${idx + 1}: $trimmed" else null
            }
    }

    fun detectPossibleErrors(path: String, content: String): String {
        val findings = mutableListOf<String>()
        val ext = path.substringAfterLast('.', "").lowercase()
        val lines = content.replace("\r\n", "\n").split("\n")

        // Track (), {}, [] outside string literals & line/block comments (best-effort static heuristic)
        data class Bracket(val ch: Char, val line: Int)
        val stack = ArrayDeque<Bracket>()
        var inBlockComment = false

        lines.forEachIndexed { lineIdx, raw ->
            val lineNum = lineIdx + 1
            var i = 0
            var inSingleQuote = false
            var inDoubleQuote = false
            var escaped = false

            while (i < raw.length) {
                val c = raw[i]
                val next = if (i + 1 < raw.length) raw[i + 1] else '\u0000'

                if (inBlockComment) {
                    if (c == '*' && next == '/') {
                        inBlockComment = false
                        i += 2
                        continue
                    }
                    i++
                    continue
                }
                if (inDoubleQuote) {
                    if (escaped) {
                        escaped = false
                    } else if (c == '\\') {
                        escaped = true
                    } else if (c == '"') {
                        inDoubleQuote = false
                    }
                    i++
                    continue
                }
                if (inSingleQuote) {
                    if (escaped) {
                        escaped = false
                    } else if (c == '\\') {
                        escaped = true
                    } else if (c == '\'') {
                        inSingleQuote = false
                    }
                    i++
                    continue
                }

                if (c == '/' && next == '/') break
                if (ext == "py" && c == '#') break
                if (c == '/' && next == '*') {
                    inBlockComment = true
                    i += 2
                    continue
                }
                if (c == '"') {
                    // Skip triple quotes check cleanly
                    if (i + 2 < raw.length && raw[i + 1] == '"' && raw[i + 2] == '"') {
                        i += 3
                        continue
                    }
                    inDoubleQuote = true
                    i++
                    continue
                }
                if (c == '\'' && ext !in setOf("kt", "kts", "java", "c", "cpp")) {
                    inSingleQuote = true
                    i++
                    continue
                }

                when (c) {
                    '(', '{', '[' -> stack.addLast(Bracket(c, lineNum))
                    ')', '}', ']' -> {
                        val expectedOpen = when (c) {
                            ')' -> '('
                            '}' -> '{'
                            else -> '['
                        }
                        if (stack.isEmpty()) {
                            findings.add("L$lineNum: Unexpected closing '$c' with no matching '$expectedOpen'.")
                        } else {
                            val top = stack.removeLast()
                            if (top.ch != expectedOpen) {
                                findings.add("L$lineNum: Mismatched closing '$c' (expected closing for '${top.ch}' opened at L${top.line}).")
                            }
                        }
                    }
                }
                i++
            }
            if (inDoubleQuote && !raw.trimEnd().endsWith("\"\"\"")) {
                findings.add("L$lineNum: Possible unclosed string literal.")
            }
        }

        if (inBlockComment) {
            findings.add("EOF: Unclosed block comment /* ... */.")
        }
        while (stack.isNotEmpty()) {
            val unclosed = stack.removeFirst()
            findings.add("L${unclosed.line}: Unclosed '${unclosed.ch}'.")
        }

        if (ext == "json") {
            runCatching {
                kotlinx.serialization.json.Json.parseToJsonElement(content)
            }.onFailure { err ->
                findings.add("JSON syntax error: ${err.message}")
            }
        }

        return buildString {
            appendLine("Static heuristic check for $path (not a full compiler run):")
            if (findings.isEmpty()) {
                appendLine("No structural syntax or delimiter issues detected.")
            } else {
                findings.take(40).forEach { appendLine("- $it") }
            }
        }.trimEnd()
    }
}
