package com.atoncode.app.core.terminal

import android.net.Uri
import com.atoncode.app.core.command.ShellCommandParser
import com.atoncode.app.core.command.TerminalSecretRedactor
import com.atoncode.app.core.command.WorkingDirectoryValidator
import com.atoncode.app.core.database.TerminalExecutionStatus
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.CommandRiskLevel
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.TerminalApprovalMode
import com.atoncode.app.domain.model.TerminalCommandCategory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class TerminalApprovalDecision {
    ALLOW_ONCE,
    ALLOW_CATEGORY_ALWAYS,
    REJECT,
    CANCEL
}

data class TerminalApprovalRequest(
    val approvalId: String = UUID.randomUUID().toString(),
    val terminalSessionId: String,
    val commandText: String,
    val sanitizedCommand: String,
    val workingDirectory: String,
    val riskLevel: CommandRiskLevel,
    val category: TerminalCommandCategory,
    val reason: String,
    val allowAlwaysOption: Boolean,
    val initiatedByAgent: Boolean
)

data class TerminalEngineConfig(
    val defaultWorkingDir: String = "",
    val timeoutSeconds: Int = 30,
    val outputLineLimit: Int = 1000,
    val historyEnabled: Boolean = true,
    val approvalMode: TerminalApprovalMode = TerminalApprovalMode.ASK_EVERY_TIME
)

data class CommandOutputLookupResult(
    val found: Boolean,
    val commandId: String? = null,
    val commandText: String? = null,
    val status: String? = null,
    val exitCode: Int? = null,
    val stdout: String = "",
    val stderr: String = "",
    val truncationNotice: String? = null,
    val errorMessage: String? = null
)

/**
 * Central coordinator for terminal sessions, environment inspection, SAF-aware POSIX
 * working directory resolution, permission enforcement, real process execution, and persistence.
 *
 * After the PIVOT there is exactly one production backend:
 * [AndroidShellBackend] (the platform `/system/bin/sh`). The parameter stays
 * injectable so tests can substitute a fake; no backend *selection* happens here.
 */
class TerminalEngine(
    private val appFilesDir: File,
    private val appCacheDir: File,
    val backend: TerminalBackend = AndroidShellBackend(),
    val permissionManager: TerminalPermissionManager,
    val processManager: TerminalProcessManager = TerminalProcessManager(),
    val historyRepository: TerminalHistoryRepository,
    private val historyStore: TerminalHistoryStore,
    val sessionManager: TerminalSessionManager = TerminalSessionManager(),
    private val configProvider: suspend () -> TerminalEngineConfig = { TerminalEngineConfig() },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val agentSessionToTerminalSessions = ConcurrentHashMap<String, MutableSet<String>>()

    val sessions: StateFlow<List<TerminalSessionSnapshot>> = sessionManager.sessions
    val activeSessionId: StateFlow<String?> = sessionManager.activeSessionId
    val runningProcesses: StateFlow<Map<String, RunningProcessSnapshot>> = processManager.runningProcesses

    fun defaultWorkspaceDir(): File {
        val dir = File(appFilesDir, "terminal_workspace")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    suspend fun currentConfig(): TerminalEngineConfig = configProvider()

    suspend fun allowedRoots(projectId: String? = null, extraRoots: List<File> = emptyList()): List<File> {
        val roots = linkedSetOf<File>()
        val workspace = defaultWorkspaceDir()
        roots.add(workspace)

        val customDefault = configProvider().defaultWorkingDir.trim()
        if (customDefault.isNotEmpty()) {
            val customFile = File(customDefault)
            if (customFile.exists() && customFile.isDirectory && !WorkingDirectoryValidator.isProtectedPathString(customFile.path)) {
                roots.add(customFile)
            }
        }

        if (!projectId.isNullOrBlank()) {
            val proj = historyStore.getProject(projectId)
            if (proj != null) {
                tryExtractPosixDirectory(proj.treeUri, proj.displayPath)?.let { dir ->
                    if (!WorkingDirectoryValidator.isProtectedPathString(dir.path)) {
                        roots.add(dir)
                    }
                }
            }
        }

        extraRoots.forEach { extra ->
            if (extra.exists() && extra.isDirectory && !WorkingDirectoryValidator.isProtectedPathString(extra.path)) {
                roots.add(extra)
            }
        }
        return roots.toList()
    }

    fun validateCustomDefaultDirectory(rawPath: String): Result<File> {
        val trimmed = rawPath.trim()
        if (trimmed.isEmpty()) {
            return Result.success(defaultWorkspaceDir())
        }
        val candidate = File(trimmed)
        return WorkingDirectoryValidator.validateDirectory(
            targetDir = candidate,
            allowedRoots = listOf(defaultWorkspaceDir(), candidate)
        )
    }

    suspend fun resolveWorkingDirectory(
        projectId: String? = null,
        requestedPath: String? = null,
        customDefaultDir: String? = null
    ): WorkingDirectoryResolution {
        val workspace = defaultWorkspaceDir()
        val roots = allowedRoots(projectId)

        if (!requestedPath.isNullOrBlank()) {
            val candidate = File(requestedPath.trim())
            val validated = WorkingDirectoryValidator.validateDirectory(candidate, roots)
            return validated.fold(
                onSuccess = { dir ->
                    WorkingDirectoryResolution(
                        resolvedDir = dir,
                        displayPath = dir.absolutePath,
                        isProjectPosixAccessible = true
                    )
                },
                onFailure = { err ->
                    WorkingDirectoryResolution(
                        resolvedDir = null,
                        displayPath = candidate.path,
                        isProjectPosixAccessible = false,
                        errorMessage = err.message ?: "Requested working directory is invalid or blocked."
                    )
                }
            )
        }

        if (!projectId.isNullOrBlank()) {
            val project = historyStore.getProject(projectId)
            if (project != null) {
                val posixProjectDir = tryExtractPosixDirectory(project.treeUri, project.displayPath)
                if (posixProjectDir != null) {
                    val validated = WorkingDirectoryValidator.validateDirectory(posixProjectDir, roots)
                    if (validated.isSuccess) {
                        val validDir = validated.getOrThrow()
                        return WorkingDirectoryResolution(
                            resolvedDir = validDir,
                            displayPath = validDir.absolutePath,
                            isProjectPosixAccessible = true
                        )
                    }
                }
                return WorkingDirectoryResolution(
                    resolvedDir = workspace,
                    displayPath = workspace.absolutePath,
                    isProjectPosixAccessible = false,
                    safLimitationNotice = "Project '${project.name}' uses Android Storage Access Framework (${project.displayPath}) with content:// URIs that POSIX shell commands cannot mount directly. Commands execute in the app sandbox workspace (${workspace.absolutePath}); use Project Tools for SAF project files."
                )
            }
        }

        val configuredDir = (customDefaultDir ?: configProvider().defaultWorkingDir).trim()
        if (configuredDir.isNotEmpty()) {
            val customFile = File(configuredDir)
            val validated = WorkingDirectoryValidator.validateDirectory(customFile, roots + customFile)
            if (validated.isSuccess) {
                val validDir = validated.getOrThrow()
                return WorkingDirectoryResolution(
                    resolvedDir = validDir,
                    displayPath = validDir.absolutePath,
                    isProjectPosixAccessible = projectId == null
                )
            }
        }

        return WorkingDirectoryResolution(
            resolvedDir = workspace,
            displayPath = workspace.absolutePath,
            isProjectPosixAccessible = projectId == null
        )
    }

    suspend fun getOrCreateDefaultSession(projectId: String? = null): TerminalSession {
        val cfg = configProvider()
        val res = resolveWorkingDirectory(projectId = projectId, customDefaultDir = cfg.defaultWorkingDir)
        val dir = res.resolvedDir ?: defaultWorkspaceDir()
        val session = sessionManager.getOrCreateDefaultSession(
            defaultDir = dir,
            resolution = res,
            projectId = projectId,
            maxOutputLines = cfg.outputLineLimit
        )
        session.updateOutputLimits(cfg.outputLineLimit)
        if (session.getEnvironmentInfo() == null) {
            detectEnvironment(session.id)
        }
        return session
    }

    suspend fun createNewSession(
        title: String? = null,
        projectId: String? = null,
        requestedWorkingDir: String? = null,
        sessionId: String? = null,
        makeActive: Boolean = true
    ): TerminalSession {
        val cfg = configProvider()
        val res = resolveWorkingDirectory(
            projectId = projectId,
            requestedPath = requestedWorkingDir,
            customDefaultDir = cfg.defaultWorkingDir
        )
        val dir = res.resolvedDir ?: defaultWorkspaceDir()
        val session = sessionManager.createSession(
            title = title,
            projectId = projectId,
            workingDir = dir,
            resolution = res,
            maxOutputLines = cfg.outputLineLimit,
            processManager = processManager,
            sessionId = sessionId,
            makeActive = makeActive
        )
        detectEnvironment(session.id)
        return session
    }

    /**
     * E5b: dedicated, non-active session for the standalone Terminal tab. Reuses the
     * same shell across visits (stable [TerminalSessionManager.STANDALONE_SESSION_ID])
     * and never touches the global active session, so the IDE terminal is unaffected.
     */
    suspend fun getOrCreateStandaloneSession(): TerminalSession {
        val cfg = configProvider()
        val res = resolveWorkingDirectory(projectId = null, customDefaultDir = cfg.defaultWorkingDir)
        val dir = res.resolvedDir ?: defaultWorkspaceDir()
        val session = sessionManager.getOrCreateStandaloneSession(
            defaultDir = dir,
            maxOutputLines = cfg.outputLineLimit,
            processManager = processManager
        )
        session.updateOutputLimits(cfg.outputLineLimit)
        if (session.getEnvironmentInfo() == null) {
            detectEnvironment(session.id)
        }
        return session
    }

    fun selectSession(sessionId: String): TerminalSession? = sessionManager.selectSession(sessionId)

    fun renameSession(sessionId: String, newTitle: String): Boolean {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return false
        val session = sessionManager.getSession(sessionId) ?: return false
        session.updateTitle(trimmed)
        sessionManager.publishSessions()
        return true
    }

    fun closeSession(sessionId: String): Boolean = sessionManager.closeSession(sessionId, processManager)

    suspend fun detectEnvironment(sessionId: String? = null): TerminalEnvironmentInfo {
        val session = sessionId?.let { sessionManager.getSession(it) }
        val workingDir = session?.currentWorkingDirectory() ?: defaultWorkspaceDir()
        val info = backend.detectEnvironment(
            workingDir = workingDir,
            appFilesDir = appFilesDir,
            appCacheDir = appCacheDir
        )
        session?.setEnvironmentInfo(info)
        return info
    }

    suspend fun getWorkingDirectoryInfo(
        sessionId: String? = null,
        projectId: String? = null
    ): WorkingDirectoryResolution {
        val session = sessionId?.let { sessionManager.getSession(it) }
        if (session != null) {
            val dir = session.currentWorkingDirectory()
            val existingRes = session.currentResolution()
            return existingRes?.copy(resolvedDir = dir, displayPath = dir.absolutePath)
                ?: WorkingDirectoryResolution(
                    resolvedDir = dir,
                    displayPath = dir.absolutePath,
                    isProjectPosixAccessible = projectId == null
                )
        }
        return resolveWorkingDirectory(projectId = projectId)
    }

    suspend fun listDirectory(
        sessionId: String? = null,
        path: String? = null,
        projectId: String? = null,
        includeHidden: Boolean = false
    ): Result<List<File>> = withContext(Dispatchers.IO) {
        runCatching {
            val session = if (sessionId != null) {
                sessionManager.getSession(sessionId) ?: getOrCreateDefaultSession(projectId)
            } else {
                getOrCreateDefaultSession(projectId)
            }
            val currentDir = session.currentWorkingDirectory()
            val roots = allowedRoots(projectId ?: session.projectId)
            val target = when {
                path.isNullOrBlank() -> currentDir
                path.trim().startsWith("/") -> File(path.trim())
                else -> File(currentDir, path.trim())
            }
            val validated = WorkingDirectoryValidator.validateDirectory(target, roots).getOrThrow()
            validated.listFiles()
                ?.asSequence()
                ?.filter { includeHidden || !it.name.startsWith(".") }
                ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
                ?.toList()
                ?: emptyList()
        }
    }

    suspend fun executeCommand(
        rawCommand: String,
        terminalSessionId: String? = null,
        workingDirectoryOverride: String? = null,
        projectId: String? = null,
        timeoutSecondsOverride: Int? = null,
        initiatedByAgent: Boolean = false,
        agentSessionId: String? = null,
        agentTaskId: String? = null,
        agentMode: AgentMode? = null,
        agentPermissionMode: PermissionMode? = null,
        onEvent: suspend (TerminalEvent) -> Unit = {},
        approvalRequester: suspend (TerminalApprovalRequest) -> TerminalApprovalDecision = { TerminalApprovalDecision.REJECT }
    ): TerminalResult {
        val cfg = configProvider()
        val session = if (!terminalSessionId.isNullOrBlank()) {
            sessionManager.getSession(terminalSessionId) ?: getOrCreateDefaultSession(projectId)
        } else {
            getOrCreateDefaultSession(projectId)
        }
        session.updateOutputLimits(cfg.outputLineLimit)

        val effectiveProjectId = projectId ?: session.projectId
        val roots = allowedRoots(effectiveProjectId)
        val timeoutMs = ((timeoutSecondsOverride ?: cfg.timeoutSeconds).coerceIn(5, 300)) * 1000L

        if (processManager.isRunning(session.id)) {
            val busyMsg = "Another command is already running in ${session.snapshot.value.title}. Stop it or wait for completion before starting a new command."
            return TerminalResult(
                commandId = UUID.randomUUID().toString(),
                terminalSessionId = session.id,
                commandText = TerminalSecretRedactor.redact(rawCommand.trim()),
                workingDirectory = session.currentWorkingDirectory().absolutePath,
                status = TerminalExecutionStatus.FAILED,
                errorMessage = busyMsg
            )
        }

        val targetWorkingDir = when {
            !workingDirectoryOverride.isNullOrBlank() -> {
                val rawOverride = workingDirectoryOverride.trim()
                if (rawOverride.startsWith("/")) File(rawOverride)
                else File(session.currentWorkingDirectory(), rawOverride)
            }
            else -> session.currentWorkingDirectory()
        }

        val dirCheck = WorkingDirectoryValidator.validateDirectory(targetWorkingDir, roots)
        if (dirCheck.isFailure) {
            val errMsg = dirCheck.exceptionOrNull()?.message ?: "Working directory validation failed."
            val blockedEval = TerminalPermissionEvaluation(
                outcome = TerminalPermissionOutcome.BLOCKED,
                riskLevel = CommandRiskLevel.BLOCKED,
                category = TerminalCommandCategory.SYSTEM_MODIFICATION,
                reason = errMsg,
                workingDirectory = targetWorkingDir.path,
                sanitizedCommand = TerminalSecretRedactor.redact(rawCommand.trim())
            )
            session.recordCommandInput(rawCommand)
            session.appendLine(TerminalOutputType.STDERR, errMsg)
            val result = TerminalResult(
                commandId = UUID.randomUUID().toString(),
                terminalSessionId = session.id,
                commandText = blockedEval.sanitizedCommand,
                workingDirectory = targetWorkingDir.path,
                status = TerminalExecutionStatus.BLOCKED,
                errorMessage = errMsg,
                riskLevel = CommandRiskLevel.BLOCKED,
                commandCategory = TerminalCommandCategory.SYSTEM_MODIFICATION
            )
            session.markCommandFinished(result)
            historyRepository.recordCompletion(
                command = TerminalCommand(
                    id = result.commandId,
                    terminalSessionId = session.id,
                    rawCommand = rawCommand,
                    workingDirectory = targetWorkingDir.path,
                    projectId = effectiveProjectId
                ),
                result = result,
                evaluation = blockedEval,
                approvalRequired = false,
                approvalDecision = null,
                historyEnabled = cfg.historyEnabled
            )
            return result
        }

        val validatedDir = dirCheck.getOrThrow()
        val parsed = ShellCommandParser.parse(rawCommand)

        // Built-in `cd` support (essential since ProcessBuilder spawns isolated single processes)
        if (parsed.parseError == null &&
            parsed.segments.size == 1 &&
            !parsed.hasChainingOrPipe &&
            !parsed.hasRedirection &&
            !parsed.hasCommandSubstitution &&
            parsed.segments[0].executable == "cd"
        ) {
            return handleBuiltinCd(
                rawCommand = rawCommand,
                cdArgs = parsed.segments[0].arguments,
                session = session,
                currentDir = validatedDir,
                allowedRoots = roots,
                projectId = effectiveProjectId,
                initiatedByAgent = initiatedByAgent,
                agentMode = agentMode,
                agentPermissionMode = agentPermissionMode,
                historyEnabled = cfg.historyEnabled
            )
        }

        // Built-in `export` / `unset` persistence across commands
        if (parsed.parseError == null &&
            parsed.segments.size == 1 &&
            !parsed.hasChainingOrPipe &&
            !parsed.hasRedirection &&
            !parsed.hasCommandSubstitution &&
            (parsed.segments[0].executable == "export" || parsed.segments[0].executable == "unset")
        ) {
            return handleBuiltinEnvMutation(
                rawCommand = rawCommand,
                executable = parsed.segments[0].executable,
                args = parsed.segments[0].arguments,
                session = session,
                currentDir = validatedDir,
                initiatedByAgent = initiatedByAgent,
                agentMode = agentMode,
                agentPermissionMode = agentPermissionMode
            )
        }

        val commandId = UUID.randomUUID().toString()
        val command = TerminalCommand(
            id = commandId,
            terminalSessionId = session.id,
            rawCommand = rawCommand.trim(),
            workingDirectory = validatedDir.absolutePath,
            projectId = effectiveProjectId,
            timeoutMs = timeoutMs,
            maxOutputLines = cfg.outputLineLimit,
            initiatedByAgent = initiatedByAgent,
            agentSessionId = agentSessionId,
            agentTaskId = agentTaskId,
            environmentOverrides = session.snapshotEnvVars()
        )

        val evaluation = permissionManager.evaluate(
            rawCommand = rawCommand,
            workingDir = validatedDir,
            allowedRoots = roots,
            approvalMode = cfg.approvalMode,
            agentMode = agentMode,
            agentPermissionMode = agentPermissionMode,
            projectId = effectiveProjectId,
            initiatedByAgent = initiatedByAgent,
            sessionApprovedCategories = session.getApprovedCategories()
        )

        session.recordCommandInput(rawCommand)

        when (evaluation.outcome) {
            TerminalPermissionOutcome.BLOCKED -> {
                session.appendLine(TerminalOutputType.STDERR, "Blocked: ${evaluation.reason}")
                val res = TerminalResult(
                    commandId = commandId,
                    terminalSessionId = session.id,
                    commandText = evaluation.sanitizedCommand,
                    workingDirectory = validatedDir.absolutePath,
                    status = TerminalExecutionStatus.BLOCKED,
                    errorMessage = evaluation.reason,
                    riskLevel = evaluation.riskLevel,
                    commandCategory = evaluation.category
                )
                session.markCommandFinished(res)
                historyRepository.recordCompletion(
                    command = command,
                    result = res,
                    evaluation = evaluation,
                    approvalRequired = false,
                    approvalDecision = "BLOCKED",
                    historyEnabled = cfg.historyEnabled
                )
                return res
            }

            TerminalPermissionOutcome.DENY -> {
                session.appendLine(TerminalOutputType.STDERR, "Denied: ${evaluation.reason}")
                val res = TerminalResult(
                    commandId = commandId,
                    terminalSessionId = session.id,
                    commandText = evaluation.sanitizedCommand,
                    workingDirectory = validatedDir.absolutePath,
                    status = TerminalExecutionStatus.DENIED,
                    errorMessage = evaluation.reason,
                    riskLevel = evaluation.riskLevel,
                    commandCategory = evaluation.category
                )
                session.markCommandFinished(res)
                historyRepository.recordCompletion(
                    command = command,
                    result = res,
                    evaluation = evaluation,
                    approvalRequired = false,
                    approvalDecision = PermissionDecision.DENY.name,
                    historyEnabled = cfg.historyEnabled
                )
                return res
            }

            TerminalPermissionOutcome.REQUIRE_APPROVAL -> {
                val request = TerminalApprovalRequest(
                    terminalSessionId = session.id,
                    commandText = rawCommand.trim(),
                    sanitizedCommand = evaluation.sanitizedCommand,
                    workingDirectory = validatedDir.absolutePath,
                    riskLevel = evaluation.riskLevel,
                    category = evaluation.category,
                    reason = evaluation.reason,
                    allowAlwaysOption = evaluation.allowAlwaysOption,
                    initiatedByAgent = initiatedByAgent
                )
                val decision = approvalRequester(request)
                if (decision == TerminalApprovalDecision.REJECT || decision == TerminalApprovalDecision.CANCEL) {
                    val status = if (decision == TerminalApprovalDecision.CANCEL) {
                        TerminalExecutionStatus.CANCELLED
                    } else {
                        TerminalExecutionStatus.DENIED
                    }
                    val notice = if (decision == TerminalApprovalDecision.CANCEL) {
                        "Command approval cancelled."
                    } else {
                        "Command rejected by user."
                    }
                    session.appendLine(TerminalOutputType.SYSTEM, notice)
                    val res = TerminalResult(
                        commandId = commandId,
                        terminalSessionId = session.id,
                        commandText = evaluation.sanitizedCommand,
                        workingDirectory = validatedDir.absolutePath,
                        status = status,
                        wasCancelled = decision == TerminalApprovalDecision.CANCEL,
                        errorMessage = notice,
                        riskLevel = evaluation.riskLevel,
                        commandCategory = evaluation.category
                    )
                    session.markCommandFinished(res)
                    historyRepository.recordCompletion(
                        command = command,
                        result = res,
                        evaluation = evaluation,
                        approvalRequired = true,
                        approvalDecision = decision.name,
                        historyEnabled = cfg.historyEnabled
                    )
                    return res
                }

                if (decision == TerminalApprovalDecision.ALLOW_CATEGORY_ALWAYS && evaluation.allowAlwaysOption) {
                    session.grantCategoryApproval(evaluation.category)
                    permissionManager.persistCategoryDecision(
                        category = evaluation.category,
                        scope = effectiveProjectId ?: "GLOBAL",
                        decision = PermissionDecision.ALWAYS_ALLOW
                    )
                }
                executeValidatedBackendCommand(
                    command = command,
                    validatedDir = validatedDir,
                    session = session,
                    evaluation = evaluation,
                    approvalRequired = true,
                    approvalDecision = decision.name,
                    historyEnabled = cfg.historyEnabled,
                    onEvent = onEvent
                )
            }

            TerminalPermissionOutcome.ALLOW -> {
                executeValidatedBackendCommand(
                    command = command,
                    validatedDir = validatedDir,
                    session = session,
                    evaluation = evaluation,
                    approvalRequired = false,
                    approvalDecision = PermissionDecision.ALLOW_ONCE.name,
                    historyEnabled = cfg.historyEnabled,
                    onEvent = onEvent
                )
            }
        }
        return session.getCommandResult(commandId) ?: TerminalResult(
            commandId = commandId,
            terminalSessionId = session.id,
            commandText = evaluation.sanitizedCommand,
            workingDirectory = validatedDir.absolutePath,
            status = TerminalExecutionStatus.FAILED,
            errorMessage = "Command finished without producing a result.",
            riskLevel = evaluation.riskLevel,
            commandCategory = evaluation.category
        )
    }

    private suspend fun executeValidatedBackendCommand(
        command: TerminalCommand,
        validatedDir: File,
        session: TerminalSession,
        evaluation: TerminalPermissionEvaluation,
        approvalRequired: Boolean,
        approvalDecision: String?,
        historyEnabled: Boolean,
        onEvent: suspend (TerminalEvent) -> Unit
    ) {
        val commandBuffer = CommandScopedOutputBuffer(
            maxLines = command.maxOutputLines,
            maxBytes = command.maxOutputBytes
        )
        session.markCommandStarted(command.id, evaluation.sanitizedCommand, commandBuffer)
        historyRepository.recordStart(
            command = command,
            evaluation = evaluation,
            approvalRequired = approvalRequired,
            historyEnabled = historyEnabled
        )

        if (!command.agentSessionId.isNullOrBlank()) {
            agentSessionToTerminalSessions
                .computeIfAbsent(command.agentSessionId) { ConcurrentHashMap.newKeySet() }
                .add(session.id)
        }

        val startedAt = System.currentTimeMillis()
        var finalResult: TerminalResult? = null

        try {
            coroutineScope {
                val job = coroutineContext.job
                processManager.registerJob(
                    sessionId = session.id,
                    commandId = command.id,
                    commandText = evaluation.sanitizedCommand,
                    workingDirectory = validatedDir.absolutePath,
                    job = job
                )

                val outcome = backend.execute(
                    command = command,
                    validatedWorkingDir = validatedDir,
                    onHandleCreated = { handle ->
                        processManager.attachHandle(session.id, command.id, handle)
                    },
                    onEvent = { ev ->
                        session.handleTerminalEvent(ev, commandBuffer)
                        onEvent(ev)
                    }
                )

                val duration = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
                val status = when {
                    outcome.unavailableExecutable && outcome.exitCode == null -> TerminalExecutionStatus.UNAVAILABLE
                    outcome.timedOut -> TerminalExecutionStatus.TIMED_OUT
                    outcome.cancelled -> TerminalExecutionStatus.CANCELLED
                    outcome.exitCode == 0 -> TerminalExecutionStatus.COMPLETED
                    else -> TerminalExecutionStatus.FAILED
                }
                val stdoutText = commandBuffer.stdoutText()
                val stderrText = commandBuffer.stderrText()
                val combined = buildString {
                    if (stdoutText.isNotBlank()) append(stdoutText)
                    if (stderrText.isNotBlank()) {
                        if (isNotEmpty()) append("\n")
                        append("[stderr]\n").append(stderrText)
                    }
                }
                val truncNotice = commandBuffer.truncationMessage() ?: session.outputCollector.truncationNotice()

                finalResult = TerminalResult(
                    commandId = command.id,
                    terminalSessionId = session.id,
                    commandText = evaluation.sanitizedCommand,
                    workingDirectory = validatedDir.absolutePath,
                    status = status,
                    exitCode = outcome.exitCode,
                    stdout = stdoutText,
                    stderr = stderrText,
                    combinedOutput = combined,
                    durationMs = duration,
                    timedOut = outcome.timedOut,
                    wasCancelled = outcome.cancelled,
                    outputTruncated = commandBuffer.wasTruncated || session.outputCollector.isTruncated(),
                    truncationNotice = truncNotice,
                    errorMessage = outcome.errorMessage?.let(TerminalSecretRedactor::redact),
                    riskLevel = evaluation.riskLevel,
                    commandCategory = evaluation.category
                )
            }
        } catch (ce: CancellationException) {
            withContext(NonCancellable) {
                processManager.stopProcess(session.id)
                val cancelEv = TerminalEvent.Cancelled(session.id, command.id)
                session.handleTerminalEvent(cancelEv, commandBuffer)
                runCatching { onEvent(cancelEv) }

                val duration = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
                val stdoutText = commandBuffer.stdoutText()
                val stderrText = commandBuffer.stderrText()
                val res = TerminalResult(
                    commandId = command.id,
                    terminalSessionId = session.id,
                    commandText = evaluation.sanitizedCommand,
                    workingDirectory = validatedDir.absolutePath,
                    status = TerminalExecutionStatus.CANCELLED,
                    stdout = stdoutText,
                    stderr = stderrText,
                    combinedOutput = listOf(stdoutText, stderrText).filter { it.isNotBlank() }.joinToString("\n"),
                    durationMs = duration,
                    wasCancelled = true,
                    outputTruncated = commandBuffer.wasTruncated,
                    truncationNotice = commandBuffer.truncationMessage(),
                    errorMessage = "Command cancelled by user.",
                    riskLevel = evaluation.riskLevel,
                    commandCategory = evaluation.category
                )
                finalResult = res
                session.markCommandFinished(res)
                historyRepository.recordCompletion(
                    command = command,
                    result = res,
                    evaluation = evaluation,
                    approvalRequired = approvalRequired,
                    approvalDecision = approvalDecision,
                    historyEnabled = historyEnabled
                )
            }
            throw ce
        } finally {
            processManager.clearFinished(session.id, command.id)
            if (!command.agentSessionId.isNullOrBlank()) {
                agentSessionToTerminalSessions[command.agentSessionId]?.remove(session.id)
            }
            finalResult?.let { res ->
                if (!res.wasCancelled) {
                    session.markCommandFinished(res)
                    withContext(NonCancellable) {
                        historyRepository.recordCompletion(
                            command = command,
                            result = res,
                            evaluation = evaluation,
                            approvalRequired = approvalRequired,
                            approvalDecision = approvalDecision,
                            historyEnabled = historyEnabled
                        )
                    }
                }
            }
        }
    }

    private suspend fun handleBuiltinCd(
        rawCommand: String,
        cdArgs: List<String>,
        session: TerminalSession,
        currentDir: File,
        allowedRoots: List<File>,
        projectId: String?,
        initiatedByAgent: Boolean,
        agentMode: AgentMode?,
        agentPermissionMode: PermissionMode?,
        historyEnabled: Boolean
    ): TerminalResult {
        val cmdId = UUID.randomUUID().toString()
        val safeCmd = TerminalSecretRedactor.redact(rawCommand.trim())
        session.recordCommandInput(rawCommand)

        if (initiatedByAgent && (agentMode == AgentMode.PLAN || agentPermissionMode == PermissionMode.ALLOW_READ_ONLY)) {
            val msg = if (agentMode == AgentMode.PLAN) {
                "Plan Mode is read-only and blocks terminal state changes."
            } else {
                "Agent permission mode is Read Only; directory state mutation is denied."
            }
            session.appendLine(TerminalOutputType.STDERR, msg)
            val res = TerminalResult(
                commandId = cmdId,
                terminalSessionId = session.id,
                commandText = safeCmd,
                workingDirectory = currentDir.absolutePath,
                status = TerminalExecutionStatus.DENIED,
                errorMessage = msg,
                riskLevel = CommandRiskLevel.LOW_RISK,
                commandCategory = TerminalCommandCategory.READ_ONLY
            )
            session.markCommandFinished(res)
            return res
        }

        val arg = cdArgs.firstOrNull()?.trim().orEmpty()
        val targetFile = when {
            arg.isEmpty() -> defaultWorkspaceDir()
            arg == "~" -> defaultWorkspaceDir()
            arg.startsWith("~/") -> {
                val msg = "Home directory shortcut '$arg' outside allowed workspace is blocked."
                session.appendLine(TerminalOutputType.STDERR, msg)
                val res = TerminalResult(
                    commandId = cmdId,
                    terminalSessionId = session.id,
                    commandText = safeCmd,
                    workingDirectory = currentDir.absolutePath,
                    status = TerminalExecutionStatus.BLOCKED,
                    errorMessage = msg,
                    riskLevel = CommandRiskLevel.BLOCKED,
                    commandCategory = TerminalCommandCategory.SYSTEM_MODIFICATION
                )
                session.markCommandFinished(res)
                return res
            }
            arg.startsWith("/") -> File(arg)
            else -> File(currentDir, arg)
        }

        val validation = WorkingDirectoryValidator.validateDirectory(targetFile, allowedRoots)
        if (validation.isFailure) {
            val msg = validation.exceptionOrNull()?.message ?: "Cannot change directory to '$arg'."
            session.appendLine(TerminalOutputType.STDERR, msg)
            val isSecurity = validation.exceptionOrNull() is SecurityException || msg.contains("blocked", ignoreCase = true)
            val res = TerminalResult(
                commandId = cmdId,
                terminalSessionId = session.id,
                commandText = safeCmd,
                workingDirectory = currentDir.absolutePath,
                status = if (isSecurity) TerminalExecutionStatus.BLOCKED else TerminalExecutionStatus.FAILED,
                exitCode = if (isSecurity) null else 1,
                stderr = msg,
                combinedOutput = msg,
                errorMessage = msg,
                riskLevel = if (isSecurity) CommandRiskLevel.BLOCKED else CommandRiskLevel.SAFE,
                commandCategory = TerminalCommandCategory.READ_ONLY
            )
            session.markCommandFinished(res)
            return res
        }

        val canonical = validation.getOrThrow()
        session.updateWorkingDirectory(canonical)
        session.appendLine(TerminalOutputType.STATUS, "Working directory: ${canonical.absolutePath}")
        val res = TerminalResult(
            commandId = cmdId,
            terminalSessionId = session.id,
            commandText = safeCmd,
            workingDirectory = canonical.absolutePath,
            status = TerminalExecutionStatus.COMPLETED,
            exitCode = 0,
            stdout = canonical.absolutePath,
            combinedOutput = canonical.absolutePath,
            riskLevel = CommandRiskLevel.SAFE,
            commandCategory = TerminalCommandCategory.READ_ONLY
        )
        session.markCommandFinished(res)
        historyRepository.recordCompletion(
            command = TerminalCommand(
                id = cmdId,
                terminalSessionId = session.id,
                rawCommand = rawCommand,
                workingDirectory = canonical.absolutePath,
                projectId = projectId,
                initiatedByAgent = initiatedByAgent
            ),
            result = res,
            evaluation = TerminalPermissionEvaluation(
                outcome = TerminalPermissionOutcome.ALLOW,
                riskLevel = CommandRiskLevel.SAFE,
                category = TerminalCommandCategory.READ_ONLY,
                reason = "Validated working directory change.",
                workingDirectory = canonical.absolutePath,
                sanitizedCommand = safeCmd
            ),
            approvalRequired = false,
            approvalDecision = PermissionDecision.ALLOW_ONCE.name,
            historyEnabled = historyEnabled
        )
        return res
    }

    private fun handleBuiltinEnvMutation(
        rawCommand: String,
        executable: String,
        args: List<String>,
        session: TerminalSession,
        currentDir: File,
        initiatedByAgent: Boolean,
        agentMode: AgentMode?,
        agentPermissionMode: PermissionMode?
    ): TerminalResult {
        val cmdId = UUID.randomUUID().toString()
        val safeCmd = TerminalSecretRedactor.redact(rawCommand.trim())
        session.recordCommandInput(rawCommand)

        if (initiatedByAgent && (agentMode == AgentMode.PLAN || agentPermissionMode == PermissionMode.ALLOW_READ_ONLY)) {
            val msg = "Plan/Read-Only mode blocks environment variable mutation."
            session.appendLine(TerminalOutputType.STDERR, msg)
            val res = TerminalResult(
                commandId = cmdId,
                terminalSessionId = session.id,
                commandText = safeCmd,
                workingDirectory = currentDir.absolutePath,
                status = TerminalExecutionStatus.DENIED,
                errorMessage = msg,
                riskLevel = CommandRiskLevel.LOW_RISK,
                commandCategory = TerminalCommandCategory.READ_ONLY
            )
            session.markCommandFinished(res)
            return res
        }

        if (args.isEmpty() && executable == "export") {
            val listing = session.snapshotEnvVars().entries.joinToString("\n") { (k, v) ->
                "export $k=$v"
            }.ifBlank { "(no custom session variables exported)" }
            session.appendLine(TerminalOutputType.STDOUT, listing)
            val res = TerminalResult(
                commandId = cmdId,
                terminalSessionId = session.id,
                commandText = safeCmd,
                workingDirectory = currentDir.absolutePath,
                status = TerminalExecutionStatus.COMPLETED,
                exitCode = 0,
                stdout = listing,
                combinedOutput = listing,
                riskLevel = CommandRiskLevel.SAFE,
                commandCategory = TerminalCommandCategory.READ_ONLY
            )
            session.markCommandFinished(res)
            return res
        }

        val updatedKeys = mutableListOf<String>()
        for (arg in args) {
            if (executable == "export") {
                val eq = arg.indexOf('=')
                if (eq > 0) {
                    val key = arg.substring(0, eq).trim()
                    val value = arg.substring(eq + 1)
                    if (key.matches(Regex("[A-Za-z_][A-Za-z0-9_]*"))) {
                        session.setEnvVar(key, value)
                        updatedKeys.add(key)
                    }
                }
            } else if (executable == "unset") {
                val key = arg.trim()
                if (key.isNotEmpty()) {
                    session.removeEnvVar(key)
                    updatedKeys.add(key)
                }
            }
        }
        val summary = if (updatedKeys.isEmpty()) {
            "No valid environment variables updated."
        } else {
            "${if (executable == "export") "Exported" else "Unset"}: ${updatedKeys.joinToString(", ")}"
        }
        session.appendLine(TerminalOutputType.STATUS, summary)
        val res = TerminalResult(
            commandId = cmdId,
            terminalSessionId = session.id,
            commandText = safeCmd,
            workingDirectory = currentDir.absolutePath,
            status = TerminalExecutionStatus.COMPLETED,
            exitCode = 0,
            stdout = summary,
            combinedOutput = summary,
            riskLevel = CommandRiskLevel.SAFE,
            commandCategory = TerminalCommandCategory.READ_ONLY
        )
        session.markCommandFinished(res)
        return res
    }

    fun sendInput(sessionId: String, text: String): Boolean {
        val sent = processManager.sendInput(sessionId, text)
        if (sent) {
            val redacted = TerminalSecretRedactor.redact(text)
            sessionManager.getSession(sessionId)?.appendLine(TerminalOutputType.STATUS, "[stdin] $redacted")
        }
        return sent
    }

    /**
     * Writes bytes straight to the running command's stdin, with no "[stdin]"
     * status line. This is for the terminal's extra-keys bar, where a single
     * arrow key, Tab or Ctrl-C would otherwise fill the transcript with noise.
     */
    fun sendRawInput(sessionId: String, data: String): Boolean = processManager.sendInput(sessionId, data)

    fun stopProcess(sessionId: String? = null): Boolean {
        val targetId = sessionId ?: activeSessionId.value ?: return false
        return processManager.stopProcess(targetId)
    }

    fun stopProcessesForAgentSession(agentSessionId: String) {
        val ids = agentSessionToTerminalSessions.remove(agentSessionId)?.toList().orEmpty()
        ids.forEach { termSessionId ->
            processManager.stopProcess(termSessionId)
        }
    }

    fun stopAll() {
        processManager.stopAll()
    }

    fun getProcessStatus(sessionId: String? = null): RunningProcessSnapshot? {
        val targetId = sessionId ?: activeSessionId.value ?: return null
        return processManager.statusForSession(targetId)
    }

    fun getCommandOutput(
        sessionId: String? = null,
        commandId: String? = null,
        tailLines: Int = 200
    ): CommandOutputLookupResult {
        val targetSession = sessionId?.let { sessionManager.getSession(it) }
            ?: activeSessionId.value?.let { sessionManager.getSession(it) }
            ?: return CommandOutputLookupResult(found = false, errorMessage = "No active terminal session found.")

        val snap = targetSession.snapshot.value
        val targetCmdId = commandId?.takeIf { it.isNotBlank() }
            ?: snap.activeCommandId
            ?: targetSession.latestCommandResult()?.commandId

        if (targetCmdId == null) {
            val combined = targetSession.outputCollector.snapshotCombinedText()
            val tail = combined.lines().takeLast(tailLines.coerceIn(1, 2000)).joinToString("\n")
            return CommandOutputLookupResult(
                found = tail.isNotBlank(),
                stdout = tail,
                truncationNotice = targetSession.outputCollector.truncationNotice(),
                errorMessage = if (tail.isBlank()) "No command output recorded in this session yet." else null
            )
        }

        val completed = targetSession.getCommandResult(targetCmdId)
        if (completed != null) {
            return CommandOutputLookupResult(
                found = true,
                commandId = completed.commandId,
                commandText = completed.commandText,
                status = completed.status,
                exitCode = completed.exitCode,
                stdout = completed.stdout.lines().takeLast(tailLines.coerceIn(1, 2000)).joinToString("\n"),
                stderr = completed.stderr.lines().takeLast(tailLines.coerceIn(1, 2000)).joinToString("\n"),
                truncationNotice = completed.truncationNotice,
                errorMessage = completed.errorMessage
            )
        }

        val liveBuffer = targetSession.getCommandBuffer(targetCmdId)
        if (liveBuffer != null) {
            return CommandOutputLookupResult(
                found = true,
                commandId = targetCmdId,
                commandText = snap.activeCommandText,
                status = TerminalExecutionStatus.RUNNING,
                stdout = liveBuffer.stdoutText().lines().takeLast(tailLines.coerceIn(1, 2000)).joinToString("\n"),
                stderr = liveBuffer.stderrText().lines().takeLast(tailLines.coerceIn(1, 2000)).joinToString("\n"),
                truncationNotice = liveBuffer.truncationMessage()
            )
        }

        return CommandOutputLookupResult(
            found = false,
            commandId = targetCmdId,
            errorMessage = "Command ID '$targetCmdId' was not found in active session memory."
        )
    }

    private fun tryExtractPosixDirectory(treeUriString: String, displayPath: String): File? {
        val parsed = runCatching { Uri.parse(treeUriString) }.getOrNull()
        if (parsed?.scheme == "file") {
            val f = parsed.path?.let(::File)
            if (f != null && f.exists() && f.isDirectory && f.canRead()) return f
        }
        val docId = parsed?.lastPathSegment.orEmpty()
        if (docId.startsWith("primary:", ignoreCase = true)) {
            val rel = docId.substringAfter(':').trimStart('/')
            val candidate = File("/storage/emulated/0", rel)
            if (candidate.exists() && candidate.isDirectory && candidate.canRead()) return candidate
        }
        if (displayPath.startsWith("/")) {
            val f = File(displayPath)
            if (f.exists() && f.isDirectory && f.canRead()) return f
        }
        return null
    }
}
