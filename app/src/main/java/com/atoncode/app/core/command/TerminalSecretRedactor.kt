package com.atoncode.app.core.command

/**
 * Masks secret-like tokens (API keys, bearer tokens, `password=` style values)
 * inside a command string or shell output before it is stored, logged, shown in
 * chat, or returned to the AI.
 *
 * Kept in `core/command` rather than the terminal engine package because the v2
 * agent runs commands through the phone's own `/system/bin/sh` (`run_command`)
 * and still needs the same redaction.
 */
object TerminalSecretRedactor {
    private val patterns = listOf(
        Regex("""(?:sk-[A-Za-z0-9_\-]{12,}|AIza[0-9A-Za-z_\-]{20,}|gh[pousr]_[A-Za-z0-9_]{12,}|github_pat_[A-Za-z0-9_]{16,}|xox[baprs]-[A-Za-z0-9\-]{10,})"""),
        Regex("""(?:Bearer|Basic)\s+[A-Za-z0-9._\-=+/]{10,}""", RegexOption.IGNORE_CASE),
        Regex("""(?i)\b(api[_-]?key|secret|token|password|passwd|auth(?:orization)?)\s*([=:])\s*([^\s'"]+|'[^']*'|"[^"]*")""")
    )

    fun redact(input: String): String {
        var result = patterns[0].replace(input, "[REDACTED]")
        result = patterns[1].replace(result, "[REDACTED_AUTH]")
        result = patterns[2].replace(result) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}[REDACTED]"
        }
        return result
    }
}
