package com.atoncode.app.core.shell

/**
 * Command shapes for persistent shells.
 *
 * Every `TerminalBackend.execute()` currently spawns a fresh process, so a
 * shell's state (`cd`, exported variables, job control) dies with it. Running a
 * real shell is what fixes that; this object holds the *commands* for it so the
 * behaviour is testable and the backend only has to wire up I/O.
 *
 * A sentinel is the standard way to learn a command's exit status and final
 * directory from a shell whose stdout is a stream: print a delimiter that plain
 * output is extremely unlikely to contain, and read until it appears.
 */
object ShellSessionCommands {

    /** ASCII record/unit separators — never produced by normal tools. */
    const val RECORD_START: String = "\u001E"
    const val RECORD_END: String = "\u001F"

    /** Marker printed once at the end of every command. */
    const val SENTINEL_PREFIX: String = "ATON-DONE"

    /**
     * A prompt that cannot be mistaken for output: a blank line, the working
     * directory, then `$`. `PS1` itself is not read by the host; the sentinel
     * below is what reports completion.
     */
    fun promptCommand(): String = "PS1='\\n\\w\\n\\$ '"

    /**
     * Wraps [command] so the shell reports completion explicitly:
     * `__aton_ec=$?` then a sentinel line holding status and `$PWD`.
     */
    fun wrap(command: String): String =
        "$command\n__aton_ec=\$?\nprintf '%s%s:%s:%s%s\\n' '$RECORD_START' '$SENTINEL_PREFIX' " +
            "\"\$__aton_ec\" \"\$PWD\" '$RECORD_END'"

    /**
     * Parses a breadcrumb line produced by [wrap].
     *
     * Returns `null` when [line] is ordinary output, so callers can forward it
     * to the UI unchanged.
     */
    fun parseSentinel(line: String): SentinelMarker? {
        val start = line.indexOf(RECORD_START + SENTINEL_PREFIX)
        if (start < 0) return null
        val body = line.substring(start + 1 + SENTINEL_PREFIX.length)
        val end = body.indexOf(RECORD_END)
        if (end < 0) return null
        // body looks like ":<exit>:<pwd>"
        val trimmed = body.substring(0, end).removePrefix(":")
        val first = trimmed.indexOf(':')
        if (first <= 0) return null
        val exitCode = trimmed.substring(0, first).trim().toIntOrNull() ?: return null
        return SentinelMarker(exitCode = exitCode, workingDirectory = trimmed.substring(first + 1))
    }

    /** Decides whether the sentinel was cut in half by the stream buffer. */
    fun looksLikePartialSentinel(line: String): Boolean {
        val idx = line.lastIndexOf(RECORD_START)
        if (idx < 0) return line.endsWith(SENTINEL_PREFIX.take(3))
        val tail = line.substring(idx)
        return tail.length <= SENTINEL_PREFIX.length + 1 &&
            SENTINEL_PREFIX.startsWith(tail.removePrefix(RECORD_START))
    }

    /** tmux session name for a terminal session; one shell per app session. */
    fun tmuxSessionName(terminalSessionId: String): String {
        val safe = terminalSessionId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
        val trimmed = safe.takeIf { it.isNotBlank() } ?: "default"
        return "aton-$trimmed"
    }

    /**
     * Attaches to (or creates) the tmux session, so the shell survives the app
     * being backgrounded or the process dying.
     */
    fun tmuxAttachCommand(sessionName: String, workingDir: String): String =
        "tmux new-session -A -s '$sessionName' -c '${workingDir.replace("'", "'\\''")}'"

    /** True when the user asked to keep working in a named tmux session. */
    fun isTmuxAttach(persist: Boolean): Boolean = persist
}

/** Exit status and final directory reported by the wrapped shell. */
data class SentinelMarker(val exitCode: Int, val workingDirectory: String)
