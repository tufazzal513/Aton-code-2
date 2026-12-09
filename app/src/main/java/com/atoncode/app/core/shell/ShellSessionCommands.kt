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
     *
     * The marker is built from the control characters above *in the command
     * text*, which is fine for a pipe or a log but wrong for a pty, where the
     * line discipline echoes the whole command back. A pty caller must use
     * [envWrap] instead.
     */
    fun wrap(command: String): String =
        "$command\n__aton_ec=\$?\nprintf '%s%s:%s:%s%s\\n' '$RECORD_START' '$SENTINEL_PREFIX' " +
            "\"\$__aton_ec\" \"\$PWD\" '$RECORD_END'"

    // --- pty form ----------------------------------------------------------
    // On a pty the line discipline **echoes** everything written to stdin, so a
    // marker placed literally in the command text would come back in the echo
    // and could be mistaken for the real breadcrumb. These constants name
    // environment variables instead: the command text only ever contains
    // `$ATON_…`, which the echo shows verbatim, while the shell expands the
    // real marker at run time.
    //
    // The markers are deliberately *printable* (no `\u001E`/`\u001F`): Termux's
    // emulator drops bare C0 control characters, so a control-char sentinel
    // would never survive into `screen.transcriptText`.

    /** Env var holding the end marker that [envWrap] prints. */
    const val MARK_ENV: String = "ATON_SESSION_MARK"

    /** Env var holding the end-of-record marker that [envWrap] prints. */
    const val END_ENV: String = "ATON_SESSION_END"

    /** Env var holding the start-of-output marker that [envWrap] prints. */
    const val BEGIN_ENV: String = "ATON_SESSION_BEGIN"

    /** Tokens normal command output never contains, and the screen can store. */
    const val BREADCRUMB_BEGIN: String = "__ATON_OUT__"
    const val BREADCRUMB_MARK: String = "__ATON_DONE__"
    const val BREADCRUMB_END: String = "__ATON_END__"

    /**
     * The environment entries a pty session needs so [envWrap] can expand its
     * markers. Add these to the child's own environment.
     */
    fun markerEnvironment(): Map<String, String> = mapOf(
        BEGIN_ENV to BREADCRUMB_BEGIN,
        MARK_ENV to BREADCRUMB_MARK,
        END_ENV to BREADCRUMB_END
    )

    /**
     * [wrap], but for a real pty: the markers come from the environment (see
     * [markerEnvironment]) so the command's own echo cannot be mistaken for the
     * breadcrumb.
     *
     * The output is delimited by [BREADCRUMB_BEGIN] and [BREADCRUMB_MARK], so a
     * caller can take the text strictly between them without having to strip a
     * prompt or the echoed command line. The exit status and final directory
     * follow the end marker as `:<exit>:<pwd>`.
     */
    fun envWrap(command: String): String =
        "printf '\\n%s\\n' \"\$$BEGIN_ENV\" ; $command ; __aton_ec=\$? ; " +
            "printf '\\n%s:%s:%s%s\\n' \"\$$MARK_ENV\" \"\$__aton_ec\" \"\$PWD\" \"\$$END_ENV\""

    /**
     * Parses a breadcrumb line produced by [wrap] or [envWrap].
     *
     * Returns `` when [line] is ordinary output, so callers can forward it
     * to the UI unchanged. Both the printable markers ([envWrap], used on a real
     * pty) and the legacy control-char form ([wrap]) are recognised.
     */
    fun parseSentinel(line: String): SentinelMarker? {
        val printable = line.indexOf(BREADCRUMB_MARK)
        if (printable >= 0) {
            val body = line.substring(printable + BREADCRUMB_MARK.length)
            val end = body.indexOf(BREADCRUMB_END)
            if (end < 0) return null
            return parseBreadcrumb(body.substring(0, end))
        }
        val legacy = line.indexOf(RECORD_START + SENTINEL_PREFIX)
        if (legacy < 0) return null
        val body = line.substring(legacy + 1 + SENTINEL_PREFIX.length)
        val end = body.indexOf(RECORD_END)
        if (end < 0) return null
        return parseBreadcrumb(body.substring(0, end))
    }

    /** `:<exit>:<pwd>` (the part after the marker) -> [SentinelMarker]. */
    fun parseBreadcrumb(body: String): SentinelMarker? {
        val trimmed = body.removePrefix(":")
        val first = trimmed.indexOf(':')
        if (first <= 0) return null
        val exitCode = trimmed.substring(0, first).trim().toIntOrNull() ?: return null
        return SentinelMarker(exitCode = exitCode, workingDirectory = trimmed.substring(first + 1))
    }

    /** Decides whether the sentinel was cut in half by the stream buffer. */
    fun looksLikePartialSentinel(line: String): Boolean {
        val printable = line.lastIndexOf(BREADCRUMB_MARK)
        if (printable >= 0) {
            val tail = line.substring(printable)
            return tail.length <= BREADCRUMB_MARK.length + 1 && BREADCRUMB_MARK.startsWith(tail)
        }
        val idx = line.lastIndexOf(RECORD_START)
        if (idx < 0) return line.endsWith(SENTINEL_PREFIX.take(3))
        val tail = line.substring(idx)
        return tail.length <= SENTINEL_PREFIX.length + 1 &&
            SENTINEL_PREFIX.startsWith(tail.removePrefix(RECORD_START))
    }

    /**
     * Takes the command's output out of a pty transcript.
     *
     * Everything between [BREADCRUMB_BEGIN] and [BREADCRUMB_MARK] is the real
     * output; the echoed command line and any prompt live outside that window.
     * Returns null until the breadcrumb is complete, so a caller can poll.
     *
     * @param fromIndex ignore everything before this offset. The pty transcript
     *   keeps every previous command, so without it the *previous* command's
     *   breadcrumb would be read back as if it belonged to this one.
     */
    fun extractOutput(transcript: String, fromIndex: Int = 0): PtyCommandOutput? {
        val window = transcript.substring(fromIndex.coerceIn(0, transcript.length))
        // The pty transcript keeps every previous command, so the *last*
        // begin-marker is the one belonging to the command just sent.
        val begin = window.lastIndexOf(BREADCRUMB_BEGIN)
        if (begin < 0) return null
        val afterBegin = window.substring(begin + BREADCRUMB_BEGIN.length)
        val mark = afterBegin.indexOf(BREADCRUMB_MARK)
        if (mark < 0) return null
        val output = afterBegin.substring(0, mark).trim('\n', '\r')
        val afterMark = afterBegin.substring(mark + BREADCRUMB_MARK.length)
        val end = afterMark.indexOf(BREADCRUMB_END)
        if (end < 0) return null
        val marker = parseBreadcrumb(afterMark.substring(0, end)) ?: return null
        return PtyCommandOutput(output = output, exitCode = marker.exitCode, workingDirectory = marker.workingDirectory)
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

/** The command output taken from a pty transcript, with its breadcrumb. */
data class PtyCommandOutput(
    val output: String,
    val exitCode: Int,
    val workingDirectory: String
)
