package com.atoncode.app.core.terminal

sealed interface TerminalEvent {
    val terminalSessionId: String
    val commandId: String

    data class ProcessStarted(
        override val terminalSessionId: String,
        override val commandId: String,
        val commandText: String,
        val workingDirectory: String,
        val timestamp: Long = System.currentTimeMillis()
    ) : TerminalEvent

    data class StdoutChunk(
        override val terminalSessionId: String,
        override val commandId: String,
        val text: String
    ) : TerminalEvent

    data class StderrChunk(
        override val terminalSessionId: String,
        override val commandId: String,
        val text: String
    ) : TerminalEvent

    data class SystemMessage(
        override val terminalSessionId: String,
        override val commandId: String,
        val text: String
    ) : TerminalEvent

    data class OutputTruncated(
        override val terminalSessionId: String,
        override val commandId: String,
        val notice: String
    ) : TerminalEvent

    data class ProcessExited(
        override val terminalSessionId: String,
        override val commandId: String,
        val exitCode: Int,
        val durationMs: Long
    ) : TerminalEvent

    data class TimedOut(
        override val terminalSessionId: String,
        override val commandId: String,
        val timeoutMs: Long
    ) : TerminalEvent

    data class Cancelled(
        override val terminalSessionId: String,
        override val commandId: String
    ) : TerminalEvent

    data class ProcessFailed(
        override val terminalSessionId: String,
        override val commandId: String,
        val errorMessage: String
    ) : TerminalEvent
}
