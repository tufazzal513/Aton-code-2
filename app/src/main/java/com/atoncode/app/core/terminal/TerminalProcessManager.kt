package com.atoncode.app.core.terminal

import com.atoncode.app.core.command.TerminalSecretRedactor
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

data class RunningProcessSnapshot(
    val terminalSessionId: String,
    val commandId: String,
    val commandText: String,
    val workingDirectory: String,
    val startedAt: Long,
    val isAlive: Boolean
)

/**
 * Tracks active terminal processes, provides stdin injection, graceful/forced termination,
 * and ensures zero orphaned processes remain when sessions close.
 */
class TerminalProcessManager {
    private data class ActiveEntry(
        val snapshot: RunningProcessSnapshot,
        val handle: TerminalProcessHandle?,
        val job: Job?
    )

    private val entries = ConcurrentHashMap<String, ActiveEntry>()

    private val _runningProcesses = MutableStateFlow<Map<String, RunningProcessSnapshot>>(emptyMap())
    val runningProcesses: StateFlow<Map<String, RunningProcessSnapshot>> = _runningProcesses.asStateFlow()

    fun registerJob(
        sessionId: String,
        commandId: String,
        commandText: String,
        workingDirectory: String,
        job: Job
    ) {
        val snap = RunningProcessSnapshot(
            terminalSessionId = sessionId,
            commandId = commandId,
            commandText = TerminalSecretRedactor.redact(commandText),
            workingDirectory = workingDirectory,
            startedAt = System.currentTimeMillis(),
            isAlive = true
        )
        entries[sessionId] = ActiveEntry(snap, handle = null, job = job)
        publish()
    }

    fun attachHandle(sessionId: String, commandId: String, handle: TerminalProcessHandle) {
        entries.computeIfPresent(sessionId) { _, existing ->
            if (existing.snapshot.commandId == commandId) {
                existing.copy(handle = handle)
            } else {
                handle.terminate()
                existing
            }
        }
        publish()
    }

    fun sendInput(sessionId: String, text: String): Boolean {
        val handle = entries[sessionId]?.handle ?: return false
        return handle.writeStdin(text)
    }

    fun isRunning(sessionId: String): Boolean {
        val entry = entries[sessionId] ?: return false
        return entry.job?.isActive == true || entry.handle?.isAlive() == true
    }

    fun statusForSession(sessionId: String): RunningProcessSnapshot? = entries[sessionId]?.snapshot

    fun stopProcess(sessionId: String): Boolean {
        val entry = entries.remove(sessionId) ?: return false
        runCatching { entry.handle?.terminate() }
        runCatching { entry.job?.cancel() }
        publish()
        return true
    }

    fun clearFinished(sessionId: String, commandId: String) {
        entries.computeIfPresent(sessionId) { _, existing ->
            if (existing.snapshot.commandId == commandId) null else existing
        }
        publish()
    }

    fun stopAll() {
        val keys = entries.keys.toList()
        keys.forEach { stopProcess(it) }
    }

    private fun publish() {
        _runningProcesses.update {
            entries.mapValues { (_, entry) ->
                entry.snapshot.copy(isAlive = entry.handle?.isAlive() ?: (entry.job?.isActive == true))
            }
        }
    }
}
