package com.atoncode.app.core.terminal

import com.atoncode.app.core.command.TerminalSecretRedactor
import java.util.UUID

enum class TerminalOutputType {
    COMMAND_INPUT,
    STDOUT,
    STDERR,
    SYSTEM,
    STATUS
}

data class TerminalOutputLine(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val type: TerminalOutputType,
    val text: String
)

/**
 * Bounded streaming output collector with secret redaction and explicit truncation notices.
 * Prevents unbounded memory growth while ensuring truncation is always surfaced to the user & AI.
 */
class TerminalOutputCollector(
    private var maxLines: Int = 1000,
    private var maxBytes: Int = 256 * 1024
) {
    private val lock = Any()
    private val lines = ArrayDeque<TerminalOutputLine>()
    private var currentBytes = 0
    private var truncated = false
    private var droppedLineCount = 0
    private var truncationNoticeEmitted = false

    fun updateLimits(newMaxLines: Int, newMaxBytes: Int = 256 * 1024) {
        synchronized(lock) {
            maxLines = newMaxLines.coerceIn(100, 5000)
            maxBytes = newMaxBytes.coerceIn(16 * 1024, 2 * 1024 * 1024)
            trimIfNeeded()
        }
    }

    fun append(type: TerminalOutputType, rawText: String): TerminalOutputLine {
        val redacted = TerminalSecretRedactor.redact(rawText)
        val line = TerminalOutputLine(type = type, text = redacted)
        synchronized(lock) {
            lines.addLast(line)
            currentBytes += redacted.toByteArray(Charsets.UTF_8).size + 1
            trimIfNeeded()
        }
        return line
    }

    private fun trimIfNeeded() {
        while (lines.size > maxLines || currentBytes > maxBytes) {
            val removed = lines.removeFirstOrNull() ?: break
            currentBytes = (currentBytes - (removed.text.toByteArray(Charsets.UTF_8).size + 1)).coerceAtLeast(0)
            droppedLineCount++
            truncated = true
        }
    }

    fun markTruncatedIfNeeded(): String? {
        synchronized(lock) {
            if (!truncated || truncationNoticeEmitted) return null
            truncationNoticeEmitted = true
            val notice = "[Output truncated: dropped $droppedLineCount earlier line(s) to enforce the $maxLines-line / ${maxBytes / 1024}KB safety limit.]"
            lines.addLast(TerminalOutputLine(type = TerminalOutputType.SYSTEM, text = notice))
            return notice
        }
    }

    fun clear() {
        synchronized(lock) {
            lines.clear()
            currentBytes = 0
            truncated = false
            droppedLineCount = 0
            truncationNoticeEmitted = false
        }
    }

    fun snapshotLines(): List<TerminalOutputLine> = synchronized(lock) { lines.toList() }

    fun snapshotForType(type: TerminalOutputType): String = synchronized(lock) {
        lines.filter { it.type == type }.joinToString("\n") { it.text }
    }

    fun snapshotCombinedText(): String = synchronized(lock) {
        lines.joinToString("\n") { line ->
            when (line.type) {
                TerminalOutputType.COMMAND_INPUT -> "$ ${line.text}"
                TerminalOutputType.STDERR -> "[stderr] ${line.text}"
                TerminalOutputType.SYSTEM -> "[system] ${line.text}"
                TerminalOutputType.STATUS -> "[status] ${line.text}"
                TerminalOutputType.STDOUT -> line.text
            }
        }
    }

    fun isTruncated(): Boolean = synchronized(lock) { truncated }

    fun truncationNotice(): String? = synchronized(lock) {
        if (!truncated) null
        else "Output truncated ($droppedLineCount earlier line(s) dropped; keeping latest ${lines.size} lines)."
    }
}

/**
 * Per-command bounded capture buffer so command exit results and Room summaries remain accurate
 * even across multi-command sessions.
 */
class CommandScopedOutputBuffer(
    private val maxLines: Int = 1000,
    private val maxBytes: Int = 256 * 1024
) {
    private val stdoutLines = ArrayDeque<String>()
    private val stderrLines = ArrayDeque<String>()
    private var totalBytes = 0
    private var droppedLines = 0
    var wasTruncated: Boolean = false
        private set

    @Synchronized
    fun addStdout(raw: String): String {
        val safe = TerminalSecretRedactor.redact(raw)
        stdoutLines.addLast(safe)
        totalBytes += safe.toByteArray(Charsets.UTF_8).size + 1
        enforceCaps()
        return safe
    }

    @Synchronized
    fun addStderr(raw: String): String {
        val safe = TerminalSecretRedactor.redact(raw)
        stderrLines.addLast(safe)
        totalBytes += safe.toByteArray(Charsets.UTF_8).size + 1
        enforceCaps()
        return safe
    }

    private fun enforceCaps() {
        while ((stdoutLines.size + stderrLines.size) > maxLines || totalBytes > maxBytes) {
            wasTruncated = true
            droppedLines++
            val removed = if (stdoutLines.size >= stderrLines.size) {
                stdoutLines.removeFirstOrNull()
            } else {
                stderrLines.removeFirstOrNull()
            } ?: break
            totalBytes = (totalBytes - (removed.toByteArray(Charsets.UTF_8).size + 1)).coerceAtLeast(0)
        }
    }

    @Synchronized
    fun stdoutText(): String = stdoutLines.joinToString("\n")

    @Synchronized
    fun stderrText(): String = stderrLines.joinToString("\n")

    @Synchronized
    fun truncationMessage(): String? = if (!wasTruncated) null else {
        "Output truncated: omitted $droppedLines earlier line(s) due to $maxLines-line / ${maxBytes / 1024}KB output limit."
    }
}
