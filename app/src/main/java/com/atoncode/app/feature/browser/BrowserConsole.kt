package com.atoncode.app.feature.browser

/** One captured `console.*` call (or a blocked/error notice) from the WebView. */
data class BrowserConsoleEntry(
    val id: Long,
    val level: ConsoleLevel,
    val message: String,
    val sourceLine: String? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

enum class ConsoleLevel { LOG, INFO, WARNING, ERROR }

/**
 * Bounded, in-memory console buffer. JavaScript is untrusted input, so the
 * buffer is capped (oldest entries dropped) and every message is trimmed and
 * length-clamped before it is stored — a page cannot exhaust memory by spamming
 * `console.log` with megabyte strings.
 */
class BrowserConsole(
    private val maxEntries: Int = MAX_ENTRIES,
    private val maxMessageChars: Int = MAX_MESSAGE_CHARS
) {
    private var nextId = 0L
    private val entries = ArrayDeque<BrowserConsoleEntry>()

    val snapshot: List<BrowserConsoleEntry>
        get() = entries.toList()

    fun add(level: ConsoleLevel, message: String, sourceLine: String? = null): BrowserConsoleEntry {
        val safe = message
            .replace('\u0000', ' ')
            .take(maxMessageChars)
        val entry = BrowserConsoleEntry(
            id = nextId++,
            level = level,
            message = safe,
            sourceLine = sourceLine?.take(120)
        )
        entries.addLast(entry)
        while (entries.size > maxEntries) {
            entries.removeFirst()
        }
        return entry
    }

    fun clear() = entries.clear()

    companion object {
        const val MAX_ENTRIES = 300
        const val MAX_MESSAGE_CHARS = 2000
    }
}
