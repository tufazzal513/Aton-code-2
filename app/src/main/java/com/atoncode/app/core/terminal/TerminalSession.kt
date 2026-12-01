package com.atoncode.app.core.terminal

import com.atoncode.app.core.database.TerminalExecutionStatus
import com.atoncode.app.domain.model.TerminalCommandCategory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.Collections

data class TerminalSessionSnapshot(
    val id: String,
    val title: String,
    val projectId: String?,
    val currentWorkingDirectory: String,
    val workingDirectoryResolution: WorkingDirectoryResolution? = null,
    val outputLines: List<TerminalOutputLine> = emptyList(),
    val isRunning: Boolean = false,
    val activeCommandId: String? = null,
    val activeCommandText: String? = null,
    val lastExitCode: Int? = null,
    val lastCommandStatus: String? = null,
    val environmentInfo: TerminalEnvironmentInfo? = null,
    val outputTruncated: Boolean = false,
    val truncationNotice: String? = null,
    val sessionApprovedCategories: Set<TerminalCommandCategory> = emptySet(),
    val commandHistory: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val lastUpdatedAt: Long = System.currentTimeMillis()
)

/**
 * In-memory reactive state container for a single terminal session tab.
 * Survives UI navigation and keeps bounded output history, CWD state, and session grants.
 */
class TerminalSession(
    val id: String,
    initialTitle: String,
    val projectId: String?,
    initialWorkingDirectory: File,
    initialResolution: WorkingDirectoryResolution? = null,
    maxOutputLines: Int = 1000,
    maxOutputBytes: Int = 256 * 1024
) {
    private val stateLock = Any()
    val outputCollector = TerminalOutputCollector(maxLines = maxOutputLines, maxBytes = maxOutputBytes)

    private var workingDir: File = initialWorkingDirectory
    private var resolution: WorkingDirectoryResolution? = initialResolution
    private val approvedCategories = Collections.synchronizedSet(mutableSetOf<TerminalCommandCategory>())
    private val commandBuffers = LinkedHashMap<String, CommandScopedOutputBuffer>()
    private val commandResults = LinkedHashMap<String, TerminalResult>()
    private val commandHistory = ArrayDeque<String>()
    private val envVars = linkedMapOf<String, String>()
    private var latestEnvInfo: TerminalEnvironmentInfo? = null

    private val createdAt = System.currentTimeMillis()
    private val _snapshot = MutableStateFlow(
        TerminalSessionSnapshot(
            id = id,
            title = initialTitle,
            projectId = projectId,
            currentWorkingDirectory = initialWorkingDirectory.absolutePath,
            workingDirectoryResolution = initialResolution,
            createdAt = createdAt,
            lastUpdatedAt = createdAt
        )
    )
    val snapshot: StateFlow<TerminalSessionSnapshot> = _snapshot.asStateFlow()

    fun updateTitle(newTitle: String) {
        synchronized(stateLock) {
            _snapshot.update { it.copy(title = newTitle.trim(), lastUpdatedAt = System.currentTimeMillis()) }
        }
    }

    fun currentWorkingDirectory(): File = synchronized(stateLock) { workingDir }

    fun currentResolution(): WorkingDirectoryResolution? = synchronized(stateLock) { resolution }

    fun updateWorkingDirectory(dir: File, newResolution: WorkingDirectoryResolution? = null) {
        synchronized(stateLock) {
            workingDir = dir
            if (newResolution != null) {
                resolution = newResolution
            } else {
                resolution = resolution?.copy(
                    resolvedDir = dir,
                    displayPath = dir.absolutePath
                ) ?: WorkingDirectoryResolution(
                    resolvedDir = dir,
                    displayPath = dir.absolutePath,
                    isProjectPosixAccessible = projectId == null
                )
            }
        }
        publishSnapshot()
    }

    fun setEnvVar(key: String, value: String) {
        synchronized(stateLock) {
            envVars[key] = value
        }
    }

    fun removeEnvVar(key: String) {
        synchronized(stateLock) {
            envVars.remove(key)
        }
    }

    fun snapshotEnvVars(): Map<String, String> = synchronized(stateLock) {
        envVars.toMap()
    }

    fun updateOutputLimits(maxLines: Int, maxBytes: Int = 256 * 1024) {
        outputCollector.updateLimits(maxLines, maxBytes)
        publishSnapshot()
    }

    fun setEnvironmentInfo(info: TerminalEnvironmentInfo) {
        synchronized(stateLock) {
            latestEnvInfo = info
        }
        publishSnapshot()
    }

    fun getEnvironmentInfo(): TerminalEnvironmentInfo? = synchronized(stateLock) { latestEnvInfo }

    fun grantCategoryApproval(category: TerminalCommandCategory) {
        approvedCategories.add(category)
        publishSnapshot()
    }

    fun getApprovedCategories(): Set<TerminalCommandCategory> = synchronized(approvedCategories) {
        approvedCategories.toSet()
    }

    fun recordCommandInput(rawCommand: String) {
        val redacted = TerminalSecretRedactor.redact(rawCommand.trim())
        if (redacted.isNotEmpty()) {
            synchronized(stateLock) {
                if (commandHistory.lastOrNull() != redacted) {
                    commandHistory.addLast(redacted)
                    while (commandHistory.size > 50) {
                        commandHistory.removeFirst()
                    }
                }
            }
        }
        outputCollector.append(TerminalOutputType.COMMAND_INPUT, rawCommand)
        publishSnapshot()
    }

    fun appendLine(type: TerminalOutputType, text: String) {
        outputCollector.append(type, text)
        publishSnapshot()
    }

    fun markCommandStarted(commandId: String, commandText: String, buffer: CommandScopedOutputBuffer) {
        val safeCmd = TerminalSecretRedactor.redact(commandText)
        synchronized(stateLock) {
            commandBuffers[commandId] = buffer
            while (commandBuffers.size > 20) {
                val oldestKey = commandBuffers.keys.firstOrNull() ?: break
                commandBuffers.remove(oldestKey)
            }
        }
        _snapshot.update { prev ->
            prev.copy(
                isRunning = true,
                activeCommandId = commandId,
                activeCommandText = safeCmd,
                lastUpdatedAt = System.currentTimeMillis()
            )
        }
        publishSnapshot()
    }

    fun handleTerminalEvent(event: TerminalEvent, buffer: CommandScopedOutputBuffer?) {
        when (event) {
            is TerminalEvent.ProcessStarted -> Unit
            is TerminalEvent.StdoutChunk -> {
                buffer?.addStdout(event.text)
                outputCollector.append(TerminalOutputType.STDOUT, event.text)
            }
            is TerminalEvent.StderrChunk -> {
                buffer?.addStderr(event.text)
                outputCollector.append(TerminalOutputType.STDERR, event.text)
            }
            is TerminalEvent.SystemMessage -> {
                outputCollector.append(TerminalOutputType.SYSTEM, event.text)
            }
            is TerminalEvent.OutputTruncated -> {
                outputCollector.append(TerminalOutputType.SYSTEM, event.notice)
            }
            is TerminalEvent.ProcessExited -> {
                val type = if (event.exitCode == 0) TerminalOutputType.STATUS else TerminalOutputType.STDERR
                outputCollector.append(type, "Process exited with code ${event.exitCode} (${event.durationMs}ms)")
            }
            is TerminalEvent.TimedOut -> {
                outputCollector.append(
                    TerminalOutputType.STDERR,
                    "Command timed out after ${event.timeoutMs / 1000}s and was terminated."
                )
            }
            is TerminalEvent.Cancelled -> {
                outputCollector.append(TerminalOutputType.SYSTEM, "Command cancelled by user.")
            }
            is TerminalEvent.ProcessFailed -> {
                outputCollector.append(TerminalOutputType.STDERR, event.errorMessage)
            }
        }
        val notice = outputCollector.markTruncatedIfNeeded()
        if (notice != null) {
            buffer?.truncationMessage()
        }
        publishSnapshot()
    }

    fun markCommandFinished(result: TerminalResult) {
        synchronized(stateLock) {
            commandResults[result.commandId] = result
            while (commandResults.size > 20) {
                val oldestKey = commandResults.keys.firstOrNull() ?: break
                commandResults.remove(oldestKey)
            }
        }
        _snapshot.update { prev ->
            prev.copy(
                isRunning = false,
                activeCommandId = null,
                activeCommandText = null,
                lastExitCode = result.exitCode ?: prev.lastExitCode,
                lastCommandStatus = result.status,
                lastUpdatedAt = System.currentTimeMillis()
            )
        }
        publishSnapshot()
    }

    fun clearOutput() {
        outputCollector.clear()
        publishSnapshot()
    }

    fun getCommandResult(commandId: String): TerminalResult? = synchronized(stateLock) {
        commandResults[commandId]
    }

    fun getCommandBuffer(commandId: String): CommandScopedOutputBuffer? = synchronized(stateLock) {
        commandBuffers[commandId]
    }

    fun latestCommandResult(): TerminalResult? = synchronized(stateLock) {
        commandResults.values.lastOrNull()
    }

    private fun publishSnapshot() {
        val dir: File
        val res: WorkingDirectoryResolution?
        val env: TerminalEnvironmentInfo?
        val hist: List<String>
        synchronized(stateLock) {
            dir = workingDir
            res = resolution
            env = latestEnvInfo
            hist = commandHistory.toList()
        }
        val lines = outputCollector.snapshotLines()
        val cats = getApprovedCategories()
        _snapshot.update { prev ->
            prev.copy(
                currentWorkingDirectory = dir.absolutePath,
                workingDirectoryResolution = res,
                outputLines = lines,
                environmentInfo = env,
                outputTruncated = outputCollector.isTruncated(),
                truncationNotice = outputCollector.truncationNotice(),
                sessionApprovedCategories = cats,
                commandHistory = hist,
                lastUpdatedAt = System.currentTimeMillis()
            )
        }
    }

    fun isCommandFailedStatus(status: String): Boolean =
        status == TerminalExecutionStatus.FAILED ||
            status == TerminalExecutionStatus.DENIED ||
            status == TerminalExecutionStatus.BLOCKED ||
            status == TerminalExecutionStatus.TIMED_OUT ||
            status == TerminalExecutionStatus.UNAVAILABLE
}
