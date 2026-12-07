package com.atoncode.app.core.terminal

/**
 * Strips ANSI escape sequences and masks secret-like tokens from command output
 * before it is shown in chat or stored in diagnostics.
 */
object OutputSanitizer {
    private val ansiEscapeRegex = Regex(
        """\u001B\[[0-9;?]*[ -/]*[@-~]|\u001B\][^\u0007\u001B]*(?:\u0007|\u001B\\)|\u001B[@-Z\\-_]"""
    )

    private val secretPatterns = listOf(
        Regex("""sk-[A-Za-z0-9_\-]{12,}"""),
        Regex("""AIza[0-9A-Za-z_\-]{20,}"""),
        Regex("""gh[pousr]_[A-Za-z0-9]{16,}"""),
        Regex("""github_pat_[A-Za-z0-9_]{20,}"""),
        Regex("""xox[baprs]-[A-Za-z0-9\-]{10,}"""),
        Regex("""(?i)Bearer\s+[A-Za-z0-9._\-]{12,}"""),
        Regex("""(?i)(?:api[_-]?key|secret|token|password|passwd|auth[_-]?header|private[_-]?key)\s*[:=]\s*['"]?[A-Za-z0-9._/+=\-]{8,}['"]?"""),
        Regex("""-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----[\s\S]*?-----END [A-Z0-9 ]*PRIVATE KEY-----""")
    )

    fun stripAnsi(text: String): String {
        if (text.isEmpty()) return text
        return ansiEscapeRegex.replace(text, "").replace("\r\n", "\n").replace('\r', '\n')
    }

    fun redactSecrets(text: String): String {
        if (text.isEmpty()) return text
        var redacted = text
        for (regex in secretPatterns) {
            redacted = regex.replace(redacted) { match ->
                val raw = match.value
                val eqIdx = raw.indexOfAny(charArrayOf('=', ':'))
                if (eqIdx > 0 && !raw.startsWith("-----BEGIN") && !raw.startsWith("Bearer", ignoreCase = true)) {
                    raw.substring(0, eqIdx + 1) + " [REDACTED]"
                } else {
                    "[REDACTED]"
                }
            }
        }
        return redacted
    }
}
