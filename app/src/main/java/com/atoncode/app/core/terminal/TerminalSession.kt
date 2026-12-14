package com.atoncode.app.core.terminal

import com.atoncode.app.core.command.TerminalSecretRedactor
import com.atoncode.app.domain.model.TerminalCommandCategory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class TerminalSessionSnapshot(
    val id: String,
    val title: String,
    val projectId: String? = null,
    val currentWorkingDirectory: String,
    val workingDirectoryResolution: WorkingDirectoryResolution? = null,
    val isRunning: Boolean = false,
    val activeCommandId: String? = null,
    val activeCommandText: String? = null,
    val lastCommandStatus: String? = null,
    val lastExitCode: Int? = null,
    val outputLines: List<TerminalOutputLine> = emptyList(),
    val outputTruncated: Boolean = false,
    val truncationNotice: String? = null,
    val environmentInfo: TerminalEnvironmentInfo? = null,
    val commandHistory: List<String> = emptyList()
)

class TerminalSession(
    val id: String,
    initialTitle: String,
    val projectId: String? = null,
    initialWorkingDirectory: File,
    initialResolution: WorkingDirectoryResolution? = null,
    maxOutputLines: Int = 1000
) {
    private val lock = Any()

    val outputCollector = TerminalOutputCollector(maxLines = maxOutputLines)

    private var title: String = initialTitle
    private var workingDir: File = initialWorkingDirectory
    private var resolution: WorkingDirectoryResolution? = initialResolution
    private var environmentInfo: TerminalEnvironmentInfo? = null
    private var isRunning: Boolean = false
    private var activeCommandId: String? = null
    private var activeCommandText: String? = null
    private var lastCommandStatus: String? = null
    private var lastExitCode: Int? = null

    private val commandHistory = mutableListOf<String>()
    private val envVars = ConcurrentHashMap<String, String>()
    private val approvedCategories = mutableSetOf<TerminalCommandCategory>()
    private val commandResults = ConcurrentHashMap<String, TerminalResult>()
    private val commandBuffers = ConcurrentHashMap<String, CommandScopedOutputBuffer>()
    private var latestResult: TerminalResult? = null

    private val _snapshot = MutableStateFlow(buildSnapshot())
    val snapshot: StateFlow<TerminalSessionSnapshot> = _snapshot.asStateFlow()

    fun updateOutputLimits(maxLines: Int, maxBytes: Int = 256 * 1024) {
        outputCollector.updateLimits(maxLines, maxBytes)
        publishSnapshot()
    }

    fun getEnvironmentInfo(): TerminalEnvironmentInfo? = synchronized(lock) { environmentInfo }

    fun setEnvironmentInfo(info: TerminalEnvironmentInfo) {
        synchronized(lock) {
            environmentInfo = info
        }
        publishSnapshot()
    }

    fun updateTitle(newTitle: String) {
        synchronized(lock) {
            title = newTitle
        }
        publishSnapshot()
    }

    fun currentWorkingDirectory(): File = synchronized(lock) { workingDir }

    fun currentResolution(): WorkingDirectoryResolution? = synchronized(lock) { resolution }

    fun updateWorkingDirectory(dir: File, resolution: WorkingDirectoryResolution? = null) {
        synchronized(lock) {
            workingDir = dir
            if (resolution != null) {
                this.resolution = resolution
            }
        }
        publishSnapshot()
    }

    fun recordCommandInput(rawCommand: String) {
        val redacted = TerminalSecretRedactor.redact(rawCommand.trim())
        synchronized(lock) {
            if (redacted.isNotEmpty()) {
                commandHistory.remove(redacted)
                commandHistory.add(redacted)
                while (commandHistory.size > MAX_COMMAND_HISTORY) {
                    commandHistory.removeAt(0)
                }
            }
        }
        outputCollector.append(TerminalOutputType.COMMAND_INPUT, redacted)
        publishSnapshot()
    }

    fun appendLine(type: TerminalOutputType, text: String) {
        outputCollector.append(type, text)
        publishSnapshot()
    }

    fun clearOutput() {
        outputCollector.clear()
        publishSnapshot()
    }

    fun markCommandStarted(
        commandId: String,
        commandText: String,
        buffer: CommandScopedOutputBuffer
    ) {
        commandBuffers[commandId] = buffer
        synchronized(lock) {
            isRunning = true
            activeCommandId = commandId
            activeCommandText = TerminalSecretRedactor.redact(commandText)
        }
        publishSnapshot()
    }

    fun handleTerminalEvent(event: TerminalEvent, commandBuffer: CommandScopedOutputBuffer) {
        when (event) {
            is TerminalEvent.ProcessStarted -> Unit
            is TerminalEvent.StdoutChunk -> {
                splitChunkLines(event.text).forEach { line ->
                    commandBuffer.addStdout(line)
                    outputCollector.append(TerminalOutputType.STDOUT, line)
                }
            }
            is TerminalEvent.StderrChunk -> {
                splitChunkLines(event.text).forEach { line ->
                    commandBuffer.addStderr(line)
                    outputCollector.append(TerminalOutputType.STDERR, line)
                }
            }
            is TerminalEvent.SystemMessage -> {
                outputCollector.append(TerminalOutputType.SYSTEM, event.text)
            }
            is TerminalEvent.OutputTruncated -> {
                outputCollector.append(TerminalOutputType.SYSTEM, event.notice)
            }
            is TerminalEvent.ProcessExited -> {
                synchronized(lock) {
                    lastExitCode = event.exitCode
                }
            }
            is TerminalEvent.TimedOut -> {
                outputCollector.append(
                    TerminalOutputType.STATUS,
                    "Command timed out after ${event.timeoutMs / 1000}s."
                )
            }
            is TerminalEvent.Cancelled -> {
                outputCollector.append(TerminalOutputType.STATUS, "Command cancelled.")
            }
            is TerminalEvent.ProcessFailed -> {
                outputCollector.append(TerminalOutputType.STDERR, event.errorMessage)
            }
        }
        publishSnapshot()
    }

    fun markCommandFinished(result: TerminalResult) {
        commandResults[result.commandId] = result
        commandBuffers.remove(result.commandId)
        outputCollector.markTruncatedIfNeeded()
        synchronized(lock) {
            latestResult = result
            isRunning = false
            activeCommandId = null
            activeCommandText = null
            lastCommandStatus = result.status
            lastExitCode = result.exitCode ?: lastExitCode
        }
        publishSnapshot()
    }

    fun snapshotEnvVars(): Map<String, String> = envVars.toMap()

    fun setEnvVar(key: String, value: String) {
        envVars[key] = value
    }

    fun removeEnvVar(key: String) {
        envVars.remove(key)
    }

    fun getApprovedCategories(): Set<TerminalCommandCategory> = synchronized(lock) {
        approvedCategories.toSet()
    }

    fun grantCategoryApproval(category: TerminalCommandCategory) {
        synchronized(lock) {
            approvedCategories.add(category)
        }
    }

    fun getCommandResult(commandId: String): TerminalResult? = commandResults[commandId]

    fun getCommandBuffer(commandId: String): CommandScopedOutputBuffer? = commandBuffers[commandId]

    fun latestCommandResult(): TerminalResult? = synchronized(lock) { latestResult }

    private fun splitChunkLines(text: String): List<String> {
        val raw = text.split('\n')
        return if (raw.size > 1 && raw.last().isEmpty()) raw.dropLast(1) else raw
    }

    private fun publishSnapshot() {
        _snapshot.value = buildSnapshot()
    }

    private fun buildSnapshot(): TerminalSessionSnapshot = synchronized(lock) {
        TerminalSessionSnapshot(
            id = id,
            title = title,
            projectId = projectId,
            currentWorkingDirectory = workingDir.absolutePath,
            workingDirectoryResolution = resolution,
            isRunning = isRunning,
            activeCommandId = activeCommandId,
            activeCommandText = activeCommandText,
            lastCommandStatus = lastCommandStatus,
            lastExitCode = lastExitCode,
            outputLines = outputCollector.snapshotLines(),
            outputTruncated = outputCollector.isTruncated(),
            truncationNotice = outputCollector.truncationNotice(),
            environmentInfo = environmentInfo,
            commandHistory = commandHistory.toList()
        )
    }

    companion object {
        private const val MAX_COMMAND_HISTORY = 200
    }
}
