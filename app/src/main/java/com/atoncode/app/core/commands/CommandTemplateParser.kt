package com.atoncode.app.core.commands

/**
 * Single-pass template parser for slash-command instructions.
 * Supports `{{args}}`, `{{input}}`, `{{project}}`, `{{mode}}`, and positional `{{1}}`, `{{2}}`, ...
 * Never re-scans substituted values, preventing recursive template injection from user arguments.
 */
object CommandTemplateParser {

    private val BRACE_PLACEHOLDER_REGEX = Regex("\\{\\{\\s*([a-zA-Z0-9_]+)\\s*\\}\\}")
    private val DOLLAR_PLACEHOLDER_REGEX = Regex("\\$(ARGUMENTS|[1-9][0-9]*)\\b")
    private val COMBINED_PLACEHOLDER_REGEX = Regex("\\{\\{\\s*([a-zA-Z0-9_]+)\\s*\\}\\}|\\$(ARGUMENTS|[1-9][0-9]*)\\b")

    fun extractPlaceholders(template: String): List<String> =
        COMBINED_PLACEHOLDER_REGEX.findAll(template)
            .map { match ->
                val brace = match.groupValues[1]
                val dollar = match.groupValues[2]
                if (brace.isNotEmpty()) brace.lowercase() else dollar.lowercase()
            }
            .distinct()
            .toList()

    fun expand(
        template: String,
        rawArgs: String,
        projectName: String? = null,
        agentModeLabel: String? = null
    ): String {
        val trimmedArgs = rawArgs.trim()
        val tokens = if (trimmedArgs.isEmpty()) emptyList() else trimmedArgs.split(Regex("\\s+"))
        val replacements = mutableMapOf(
            "args" to trimmedArgs,
            "arguments" to trimmedArgs,
            "input" to trimmedArgs,
            "project" to (projectName?.takeIf { it.isNotBlank() } ?: "No linked project"),
            "mode" to (agentModeLabel?.takeIf { it.isNotBlank() } ?: "Build")
        )
        tokens.forEachIndexed { idx, tok ->
            replacements[(idx + 1).toString()] = tok
        }

        val hasArgsPlaceholder = COMBINED_PLACEHOLDER_REGEX.containsMatchIn(template)
        val substituted = COMBINED_PLACEHOLDER_REGEX.replace(template) { match ->
            val key = match.groupValues[1].ifEmpty { match.groupValues[2] }.lowercase()
            replacements[key] ?: ""
        }.trim()

        return if (!hasArgsPlaceholder && trimmedArgs.isNotEmpty()) {
            "$substituted\n\nUser target / arguments:\n$trimmedArgs"
        } else {
            substituted
        }
    }

    fun normalizeCommandName(rawName: String): String {
        val cleaned = rawName.trim()
            .removePrefix("/")
            .replace(Regex("\\s+"), "-")
            .replace(Regex("[^a-zA-Z0-9_-]"), "")
            .lowercase()
        return if (cleaned.isBlank()) "" else "/$cleaned"
    }
}
