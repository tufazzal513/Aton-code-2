package com.atoncode.app.core.command


/**
 * Tokenises and segments a shell command line without executing it: quote
 * handling, redirections, chaining operators and command substitution detection.
 *
 * Lives in `core/command` because the v2 agent's `run_command` tool validates
 * and explains commands with the same parser.
 */
object ShellCommandParser {
    private val redirectionTokens = setOf(">", ">>", "<", "<<", "<<<", "1>", "1>>", "2>", "2>>", "&>", "&>>")
    private val chainingOperators = setOf(";", "&&", "||", "|", "&")

    fun parse(rawCommand: String): ParsedShellCommand {
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) {
            return ParsedShellCommand(rawCommand, emptyList(), parseError = "Command cannot be empty.")
        }
        if (trimmed.contains('\u0000')) {
            return ParsedShellCommand(rawCommand, emptyList(), parseError = "Null bytes are not permitted in commands.")
        }
        if (trimmed.contains('\n') || trimmed.contains('\r')) {
            return ParsedShellCommand(
                rawCommand = rawCommand,
                segments = emptyList(),
                hasNewlines = true,
                parseError = "Multiline shell scripts with embedded newlines are blocked for security; execute one validated command at a time."
            )
        }

        val rawTokens = mutableListOf<String>()
        val current = StringBuilder()
        var inSingleQuote = false
        var inDoubleQuote = false
        var escaped = false
        var hasCommandSubstitution = false
        var hasMetachar = false
        var hasBareDollar = false
        var hasParens = false
        var tokenStarted = false

        fun flushToken() {
            if (tokenStarted || current.isNotEmpty()) {
                rawTokens.add(current.toString())
                current.clear()
                tokenStarted = false
            }
        }

        var i = 0
        while (i < trimmed.length) {
            val c = trimmed[i]
            if (escaped) {
                current.append(c)
                tokenStarted = true
                escaped = false
                i++
                continue
            }

            if (inSingleQuote) {
                if (c == '\'') {
                    inSingleQuote = false
                } else {
                    current.append(c)
                }
                tokenStarted = true
                i++
                continue
            }

            if (c == '\\') {
                escaped = true
                tokenStarted = true
                i++
                continue
            }

            if (c == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote
                tokenStarted = true
                i++
                continue
            }

            if (c == '\'' && !inDoubleQuote) {
                inSingleQuote = true
                tokenStarted = true
                i++
                continue
            }

            // Detect command substitution / expansion outside single quotes
            if (c == '`' || (c == '$' && i + 1 < trimmed.length && (trimmed[i + 1] == '(' || trimmed[i + 1] == '{'))) {
                hasCommandSubstitution = true
            }
            if (!inDoubleQuote && (c == '<' || c == '>') && i + 1 < trimmed.length && trimmed[i + 1] == '(') {
                hasCommandSubstitution = true
            }
            // Bare metacharacters outside single quotes: wildcard, bare dollar, parens.
            // These are non-auto-approved so commands like `ls $HOME` or `cat *` fall
            // through to explicit approval instead of auto-allow.
            if (!inSingleQuote) {
                if (c == '*' || c == '?') {
                    hasMetachar = true
                }
                if (c == '$' && !escaped &&
                        !(i + 1 < trimmed.length && (trimmed[i + 1] == '(' || trimmed[i + 1] == '{'))) {
                    hasBareDollar = true
                }
                if (c == '(' || c == ')') {
                    hasParens = true
                }
            }

            if (!inDoubleQuote) {
                if (c.isWhitespace()) {
                    flushToken()
                    i++
                    continue
                }
                val twoChar = if (i + 1 < trimmed.length) trimmed.substring(i, i + 2) else ""
                if (twoChar == "&&" || twoChar == "||" || twoChar == ">>" || twoChar == "<<") {
                    flushToken()
                    rawTokens.add(twoChar)
                    i += 2
                    continue
                }
                if (c == ';' || c == '|' || c == '&' || c == '>' || c == '<') {
                    flushToken()
                    rawTokens.add(c.toString())
                    i++
                    continue
                }
            }

            current.append(c)
            tokenStarted = true
            i++
        }

        if (escaped) {
            return ParsedShellCommand(rawCommand, emptyList(), hasCommandSubstitution, false, false,
                hasMetachar = hasMetachar, hasBareDollar = hasBareDollar, hasParens = hasParens,
                parseError = "Trailing escape character in command.")
        }
        if (inSingleQuote || inDoubleQuote) {
            return ParsedShellCommand(rawCommand, emptyList(), hasCommandSubstitution, false, false,
                hasMetachar = hasMetachar, hasBareDollar = hasBareDollar, hasParens = hasParens,
                parseError = "Unclosed quote in command.")
        }
        flushToken()

        // Split tokens into segments across ; && || | &
        val segments = mutableListOf<ParsedShellSegment>()
        val segmentBuf = mutableListOf<String>()
        var hasChaining = false
        var anyRedirection = false

        fun finalizeSegment() {
            if (segmentBuf.isEmpty()) return
            val cmdTokens = mutableListOf<String>()
            val redirTargets = mutableListOf<String>()
            var segRedir = false
            var idx = 0
            while (idx < segmentBuf.size) {
                val tok = segmentBuf[idx]
                if (tok in redirectionTokens) {
                    segRedir = true
                    anyRedirection = true
                    if (idx + 1 < segmentBuf.size) {
                        redirTargets.add(segmentBuf[idx + 1])
                        idx += 2
                        continue
                    }
                } else if (tok.startsWith(">") || tok.startsWith("<")) {
                    segRedir = true
                    anyRedirection = true
                    redirTargets.add(tok.trimStart('>', '<'))
                } else {
                    cmdTokens.add(tok)
                }
                idx++
            }
            if (cmdTokens.isNotEmpty()) {
                val exe = cmdTokens.first()
                segments.add(
                    ParsedShellSegment(
                        tokens = cmdTokens,
                        executable = exe,
                        arguments = cmdTokens.drop(1),
                        hasRedirection = segRedir,
                        redirectionTargets = redirTargets
                    )
                )
            }
            segmentBuf.clear()
        }

        for (tok in rawTokens) {
            if (tok in chainingOperators) {
                hasChaining = true
                if (segmentBuf.isEmpty()) {
                    return ParsedShellCommand(rawCommand, emptyList(), hasCommandSubstitution, hasChaining, anyRedirection,
                        hasMetachar = hasMetachar, hasBareDollar = hasBareDollar, hasParens = hasParens,
                        parseError = "Unexpected operator '$tok'.")
                }
                finalizeSegment()
            } else {
                segmentBuf.add(tok)
            }
        }
        finalizeSegment()

        if (segments.isEmpty()) {
            return ParsedShellCommand(rawCommand, emptyList(), hasCommandSubstitution, hasChaining, anyRedirection,
                hasMetachar = hasMetachar, hasBareDollar = hasBareDollar, hasParens = hasParens,
                parseError = "No executable command found.")
        }

        return ParsedShellCommand(
            rawCommand = rawCommand,
            segments = segments,
            hasCommandSubstitution = hasCommandSubstitution,
            hasChainingOrPipe = hasChaining,
            hasRedirection = anyRedirection,
            hasMetachar = hasMetachar,
            hasBareDollar = hasBareDollar,
            hasParens = hasParens
        )
    }
}
