package com.atoncode.app.core.agent

import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.files.ProjectPathResolver
import com.atoncode.app.core.termux.TermuxAccessLevel
import com.atoncode.app.core.termux.TermuxAccessPolicy
import com.atoncode.app.core.termux.TermuxCommandDetector
import com.atoncode.app.core.termux.TermuxCommandSpec
import com.atoncode.app.core.termux.TermuxCommandStage
import com.atoncode.app.core.termux.TermuxDiagnostics
import com.atoncode.app.core.termux.TermuxEnvironmentStatus
import com.atoncode.app.core.termux.TermuxException
import com.atoncode.app.core.termux.TermuxOutputProcessor
import com.atoncode.app.core.termux.TermuxReleaseCheckResult
import com.atoncode.app.core.termux.TermuxRunResult
import com.atoncode.app.core.termux.TermuxStatus
import com.atoncode.app.core.termux.TermuxStrings
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import kotlinx.serialization.json.JsonObject
import java.util.UUID

interface TermuxAgentGateway {
    suspend fun checkStatus(workDir: String?, probe: Boolean = true): TermuxEnvironmentStatus
    suspend fun runCommand(
        command: String,
        workDir: String?,
        background: Boolean = true,
        timeoutSec: Int = 120
    ): TermuxRunResult

    fun openTermux(): Result<Unit>
    fun openTermuxWithCommand(command: String, workDir: String?): Result<Unit>
    suspend fun checkAppUpdate(): TermuxReleaseCheckResult
    suspend fun currentPrefs(): Pair<TermuxAccessLevel, Boolean>
    suspend fun appLanguage(): String
    suspend fun permissionRules(): List<PermissionRuleEntity>
    suspend fun notifyGuidedConnect(sessionId: String, status: TermuxEnvironmentStatus)
    suspend fun notifyInteractiveCommand(sessionId: String, command: String, workDir: String?)
    suspend fun notifyUpdateAvailable(sessionId: String, release: TermuxReleaseCheckResult)
    fun latestDiagnostics(): TermuxDiagnostics? = null
}

private fun formatTermuxToolFailure(
    toolName: String,
    summary: String,
    targetPath: String?,
    command: String,
    res: TermuxRunResult?,
    exception: TermuxException?,
    gatewayDiag: TermuxDiagnostics?,
    existingOutput: String = ""
): AgentToolResult {
    val diag = exception?.diagnostics ?: res?.diagnostics ?: gatewayDiag
    val stage = diag?.stage ?: if (exception != null) TermuxCommandStage.SEND else TermuxCommandStage.PARSE_RESULT
    val rawErr = when {
        exception != null -> diag?.whatThisMeans?.takeIf { it.isNotBlank() } ?: exception.message
        res != null -> res.errorMessage
            ?: diag?.whatThisMeans?.takeIf { it.isNotBlank() }
            ?: res.stderr.lines().firstOrNull { it.isNotBlank() }
            ?: "Command exited with ${TermuxOutputProcessor.describeExitCode(res.exitCode)}"
        else -> "Termux command failed."
    }
    val suggestedFix = diag?.suggestedFix?.takeIf { it.isNotBlank() } ?: when (exception?.kind) {
        TermuxException.Kind.NOT_INSTALLED -> "Install Termux from F-Droid or GitHub Releases."
        TermuxException.Kind.PERMISSION_MISSING -> "Grant 'Run commands in Termux environment' permission in Android Settings."
        TermuxException.Kind.EXTERNAL_APPS_OFF -> "Add 'allow-external-apps = true' to ~/.termux/termux.properties and restart Termux."
        TermuxException.Kind.NEVER_OPENED -> "Open Termux once until the prompt (~$) appears."
        TermuxException.Kind.WORKDIR_NOT_ACCESSIBLE -> "Run 'termux-setup-storage' in Termux or use an app-private workspace."
        TermuxException.Kind.TIMEOUT -> "Open Termux once and disable Battery optimization for Termux."
        else -> "Check stderr and Termux status in Settings."
    }
    val detailsOut = buildString {
        if (existingOutput.isNotBlank()) {
            appendLine(existingOutput)
            appendLine()
        }
        if (diag != null) {
            appendLine("[diagnostics]")
            append(diag.formatPlainTextLog())
        } else {
            appendLine("[diagnostics]")
            appendLine("Command: ${TermuxOutputProcessor.redactSecrets(command)}")
            appendLine("Stage: ${stage.label}")
            appendLine("Error: ${TermuxOutputProcessor.redactSecrets(rawErr)}")
            append("Suggested fix: ${TermuxOutputProcessor.redactSecrets(suggestedFix)}")
        }
    }.trim()
    return AgentToolResult(
        toolName = toolName,
        isSuccess = false,
        summary = summary,
        outputText = detailsOut,
        targetPath = targetPath,
        errorMessage = TermuxOutputProcessor.formatChatToolError(stage, rawErr, suggestedFix)
    )
}

fun createTermuxTools(gateway: TermuxAgentGateway): List<AgentTool> = listOf(
    TermuxStatusTool(gateway),
    TermuxConnectTool(gateway),
    TermuxOpenTool(gateway),
    TermuxRunTool(gateway),
    TermuxLogsTool(gateway),
    TermuxStopTool(gateway),
    TermuxUpdatePackagesTool(gateway),
    TermuxCheckAppUpdateTool(gateway),
    AndroidPermissionHelpTool(gateway)
)

internal fun resolveProjectWorkDir(requestedWorkDir: String?, context: AgentExecutionContext): String? {
    val explicitRaw = requestedWorkDir?.trim()?.takeIf { it.isNotBlank() }
    val baseResolved = ProjectPathResolver.resolveTermuxWorkDir(context.projectDisplayPath, null).resolvedPath
    if (explicitRaw == null) {
        return baseResolved ?: TermuxCommandSpec.TERMUX_HOME_PATH
    }
    if (explicitRaw.startsWith("/") ||
        explicitRaw.startsWith("~") ||
        explicitRaw.startsWith("primary:", ignoreCase = true) ||
        explicitRaw.startsWith("content://", ignoreCase = true)
    ) {
        return ProjectPathResolver.resolveTermuxWorkDir(context.projectDisplayPath, explicitRaw).resolvedPath
            ?: TermuxCommandSpec.TERMUX_HOME_PATH
    }
    if (baseResolved != null) {
        val cleanRel = explicitRaw.trimStart('/').removePrefix("./")
        val combined = if (cleanRel.isBlank() || cleanRel == ".") baseResolved else "${baseResolved.trimEnd('/')}/$cleanRel"
        return ProjectPathResolver.normalizePosixPath(combined)
    }
    return ProjectPathResolver.normalizePosixPath(explicitRaw)
}

private class TermuxStatusTool(private val gateway: TermuxAgentGateway) : AgentTool {
    override val name = "termux_status"
    override val description = "Checks whether the real Termux app is installed, permitted, configured (allow-external-apps, storage), and has Python/Git/Node."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema = schemaObject {
        put("workingDirectory", propString("Optional working directory to verify accessibility in Termux."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = Result.success(Unit)
    override fun extractTargetPaths(args: JsonObject): List<String> = listOfNotNull(args.str("workingDirectory"))
    override fun summarizeCall(args: JsonObject): String = "Checking Termux status"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val workDir = resolveProjectWorkDir(args.str("workingDirectory"), context)
        val status = gateway.checkStatus(workDir, probe = true)
        val (accessLevel, agentEnabled) = gateway.currentPrefs()
        val out = buildString {
            appendLine("Termux Status: ${status.status.label} (${status.status.name})")
            appendLine("Next Step: ${status.diagnosisStep.name}")
            appendLine("Detail: ${status.detailMessage}")
            status.versionName?.let { appendLine("Installed Version: $it (${status.versionCode})") }
            appendLine("Install Source: ${status.installSource.label}")
            if (status.playStoreWarning) {
                appendLine("WARNING: Google Play Store Termux build is outdated and broken; use F-Droid or GitHub Releases.")
            }
            appendLine("Storage Needs Setup: ${status.storageNeedsSetup}")
            appendLine("Python: ${status.pythonVersion ?: if (status.pythonAvailable) "Available" else "Not found"}")
            appendLine("Agent Shell in Termux Enabled: $agentEnabled")
            appendLine("Access Level (enforced by ATON): ${accessLevel.label}")
            if (!workDir.isNullOrBlank()) appendLine("Checked WorkDir: $workDir")
        }.trim()
        return AgentToolResult(
            toolName = name,
            isSuccess = true,
            summary = "Termux: ${status.status.label}",
            outputText = out,
            targetPath = workDir
        )
    }
}

private class TermuxConnectTool(private val gateway: TermuxAgentGateway) : AgentTool {
    override val name = "termux_connect"
    override val description = "Starts or refreshes the guided Termux connection flow in chat and returns the exact setup step needed."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema = schemaObject {
        put("workingDirectory", propString("Optional project directory to test."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = Result.success(Unit)
    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()
    override fun summarizeCall(args: JsonObject): String = "Connecting Termux"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val workDir = resolveProjectWorkDir(args.str("workingDirectory"), context)
        val status = gateway.checkStatus(workDir, probe = true)
        gateway.notifyGuidedConnect(context.sessionId, status)
        val text = buildString {
            appendLine("Termux guided setup step displayed in chat: ${status.diagnosisStep.name}")
            appendLine("Status: ${status.status.label} — ${status.detailMessage}")
        }.trim()
        return AgentToolResult(
            toolName = name,
            isSuccess = true,
            summary = "Termux connect: ${status.status.label}",
            outputText = text
        )
    }
}

private class TermuxOpenTool(private val gateway: TermuxAgentGateway) : AgentTool {
    override val name = "termux_open"
    override val description = "Opens the Termux app visibly on the user's screen, optionally opening a session in a directory or running an interactive command."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema = schemaObject {
        put("command", propString("Optional command to run in a visible Termux foreground session."))
        put("workingDirectory", propString("Optional working directory inside the workspace."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = Result.success(Unit)
    override fun extractTargetPaths(args: JsonObject): List<String> = listOfNotNull(args.str("workingDirectory"))
    override fun summarizeCall(args: JsonObject): String {
        val cmd = args.str("command")?.trim()
        return if (cmd.isNullOrBlank()) "Opening Termux" else "Opening Termux: $cmd"
    }

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val cmd = args.str("command")?.trim().orEmpty()
        val workDir = resolveProjectWorkDir(args.str("workingDirectory"), context)
        val res = if (cmd.isBlank()) gateway.openTermux() else gateway.openTermuxWithCommand(cmd, workDir)
        return res.fold(
            onSuccess = {
                AgentToolResult(
                    toolName = name,
                    isSuccess = true,
                    summary = "Opened Termux",
                    outputText = if (cmd.isBlank()) "Termux opened." else "Opened visible Termux session for: $cmd",
                    targetPath = workDir
                )
            },
            onFailure = { err ->
                val status = gateway.checkStatus(workDir, probe = false)
                gateway.notifyGuidedConnect(context.sessionId, status)
                formatTermuxToolFailure(
                    toolName = name,
                    summary = "Could not open Termux",
                    targetPath = workDir,
                    command = cmd.ifBlank { "open Termux" },
                    res = null,
                    exception = err as? TermuxException ?: TermuxException(
                        TermuxException.Kind.EXECUTION_FAILED,
                        err.message ?: "Termux is not installed.",
                        err
                    ),
                    gatewayDiag = gateway.latestDiagnostics()
                )
            }
        )
    }
}

private class TermuxRunTool(private val gateway: TermuxAgentGateway) : AgentTool {
    override val name = "termux_run"
    override val description = "Runs a non-interactive shell command inside the real Termux app (bash -lc) in the active project directory. Use -y/--yes flags. For servers/watchers set background_process=true so it runs with nohup and logs to .aton/logs/<name>.log."
    override val operationKind = ToolOperationKind.COMMAND
    override val parametersSchema = schemaObject(required = listOf("command")) {
        put("command", propString("Non-interactive bash command to execute inside Termux."))
        put("workingDirectory", propString("Optional working directory (defaults to active project folder)."))
        put("background_process", propBoolean("Set true for long-running servers or watchers to wrap with nohup into .aton/logs/<name>.log and return PID."))
        put("process_name", propString("Optional short log filename for background_process (e.g. 'dev_server')."))
        put("timeoutSeconds", propInt("Optional timeout in seconds (5..300, default 120)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = args.reqStr("command").map { }

    override fun extractTargetPaths(args: JsonObject): List<String> =
        listOfNotNull(args.str("workingDirectory")?.trim()?.takeIf { it.isNotEmpty() })

    override fun summarizeCall(args: JsonObject): String {
        val cmd = args.str("command")?.trim().orEmpty()
        return if (cmd.length > 72) cmd.take(69) + "…" else cmd
    }

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val rawCommand = args.reqStr("command").getOrElse {
            return AgentToolResult(name, false, "Invalid command", "", errorMessage = it.message)
        }
        if (context.agentMode == AgentMode.PLAN) {
            return AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "Blocked in Plan Mode",
                outputText = "",
                errorMessage = "Plan Mode is read-only; switch to Act Mode to run Termux commands."
            )
        }

        val (accessLevel, agentEnabled) = gateway.currentPrefs()
        if (!agentEnabled) {
            return AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "Termux agent disabled",
                outputText = "",
                errorMessage = "Running agent shell commands in Termux is turned off in Settings."
            )
        }

        val explicitArgWorkDir = args.str("workingDirectory")?.trim()?.takeIf { it.isNotEmpty() }
        val resolvedBaseDir = ProjectPathResolver.resolveTermuxWorkDir(context.projectDisplayPath, explicitArgWorkDir)
        if (resolvedBaseDir.isOpaqueContentUri && explicitArgWorkDir == null) {
            return AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "SAF URI unsupported in shell",
                outputText = "",
                errorMessage = "Active project uses a SAF content:// URI which Termux bash cannot cd into. Use a local app workspace or ATON's native file tools (read_file, write_file, replace_text)."
            )
        }
        val workDir = resolveProjectWorkDir(explicitArgWorkDir, context)

        // 1. Detect interactive commands — refuse background execution & show Open in Termux card
        if (TermuxCommandDetector.isInteractiveCommand(rawCommand)) {
            gateway.notifyInteractiveCommand(context.sessionId, rawCommand, workDir)
            return AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "Interactive command requires Termux",
                outputText = "Command '$rawCommand' is interactive and cannot run in the background. Shown an 'Open in Termux' card in chat so the user can run it directly.",
                targetPath = workDir,
                errorMessage = "Interactive command cannot run in background; user prompted with Open in Termux card."
            )
        }

        // 2. Enforce ATON access level, Always-Ask list, and wildcard permission rules
        val rules = gateway.permissionRules()
        val eval = TermuxAccessPolicy.evaluate(
            command = rawCommand,
            accessLevel = accessLevel,
            permissionMode = context.permissionMode,
            rules = rules,
            workDir = workDir
        )

        when (eval.outcome) {
            PermissionCheckOutcome.DENY -> {
                return AgentToolResult(
                    toolName = name,
                    isSuccess = false,
                    summary = "Denied (${accessLevel.label})",
                    outputText = "",
                    targetPath = workDir,
                    errorMessage = eval.reason
                )
            }
            PermissionCheckOutcome.REQUIRE_APPROVAL -> {
                val requester = context.termuxApprovalRequester
                if (requester == null) {
                    return AgentToolResult(
                        toolName = name,
                        isSuccess = false,
                        summary = "Approval required",
                        outputText = "",
                        targetPath = workDir,
                        errorMessage = eval.reason
                    )
                }
                val isAccessEscalation = eval.requestedAccessChange != null
                val summaryText = if (isAccessEscalation) {
                    "Change Termux access to ${eval.requestedAccessChange!!.label}?\n${eval.reason}"
                } else {
                    "${eval.reason}\nCommand: $rawCommand"
                }
                val req = PendingApprovalRequest(
                    approvalId = UUID.randomUUID().toString(),
                    sessionId = context.sessionId,
                    taskId = context.taskId,
                    toolName = name,
                    category = PermissionCategory.EXECUTE_COMMANDS,
                    actionSummary = summaryText,
                    targetPaths = listOfNotNull(workDir),
                    diffPreview = null,
                    isSensitivePath = !eval.allowAlwaysOption,
                    isBulkOperation = false,
                    allowAlwaysOption = eval.allowAlwaysOption
                )
                val decision = requester(req)
                if (decision == PermissionDecision.DENY) {
                    return AgentToolResult(
                        toolName = name,
                        isSuccess = false,
                        summary = "Denied by user",
                        outputText = "",
                        targetPath = workDir,
                        errorMessage = "User denied Termux command execution."
                    )
                }
                if (isAccessEscalation) {
                    return AgentToolResult(
                        toolName = name,
                        isSuccess = false,
                        summary = "Blocked preference tamper",
                        outputText = "",
                        targetPath = workDir,
                        errorMessage = "Direct shell modification of ATON preferences is disabled; change Termux access level in Settings or ask the user directly in chat."
                    )
                }
            }
            PermissionCheckOutcome.ALLOW -> Unit
        }

        // 3. Background server / watcher nohup wrapping
        val explicitBg = args.optBool("background_process", false)
        val requestedProcName = args.str("process_name")
        val isBgProcess = TermuxCommandDetector.isBackgroundServerOrWatcher(rawCommand, explicitBg)
        val (effectiveCommand, logRelPath) = if (isBgProcess) {
            TermuxCommandDetector.wrapBackgroundNoHup(rawCommand, requestedProcName)
        } else {
            rawCommand to null
        }

        val timeoutSec = args.optInt("timeoutSeconds", default = 120, min = 5, max = 300)

        var effectiveRunDir = workDir
        var fallbackNote: String? = resolvedBaseDir.note

        return try {
            val res = try {
                gateway.runCommand(
                    command = effectiveCommand,
                    workDir = effectiveRunDir,
                    background = true,
                    timeoutSec = timeoutSec
                )
            } catch (te: TermuxException) {
                val isSharedStorageWorkDir = effectiveRunDir != null &&
                    (effectiveRunDir.startsWith("/storage/", ignoreCase = true) ||
                        effectiveRunDir.startsWith("/sdcard", ignoreCase = true))
                val canFallBackToTermuxHome = te.kind == TermuxException.Kind.WORKDIR_NOT_ACCESSIBLE &&
                    isSharedStorageWorkDir &&
                    TermuxAccessPolicy.evaluate(
                        command = rawCommand,
                        accessLevel = accessLevel,
                        permissionMode = context.permissionMode,
                        rules = rules,
                        workDir = TermuxCommandSpec.TERMUX_HOME_PATH
                    ).outcome == PermissionCheckOutcome.ALLOW

                if (canFallBackToTermuxHome) {
                    fallbackNote = "Shared storage path '$effectiveRunDir' is unavailable in Termux (run '${TermuxCommandSpec.STORAGE_SETUP_CMD}' in Termux to grant shared storage access). Executed in Termux home: ${TermuxCommandSpec.TERMUX_HOME_PATH}"
                    effectiveRunDir = TermuxCommandSpec.TERMUX_HOME_PATH
                    gateway.runCommand(
                        command = effectiveCommand,
                        workDir = effectiveRunDir,
                        background = true,
                        timeoutSec = timeoutSec
                    )
                } else {
                    throw te
                }
            }
            val parsedPid = if (isBgProcess) {
                res.stdout.lines().lastOrNull { it.trim().all(Char::isDigit) && it.trim().isNotEmpty() }?.trim()?.toIntOrNull()
            } else {
                null
            }
            val formattedOut = buildString {
                appendLine("Command: $rawCommand")
                if (!effectiveRunDir.isNullOrBlank()) appendLine("Working Directory: $effectiveRunDir")
                if (!fallbackNote.isNullOrBlank()) appendLine("Note: $fallbackNote")
                appendLine("Exit Code: ${res.exitCode ?: 0}")
                if (parsedPid != null) appendLine("PID: $parsedPid")
                if (logRelPath != null) appendLine("Log File: $logRelPath")
                if (res.truncated) appendLine("Note: Output was truncated to the last 64 KB.")
                if (res.stdout.isNotBlank()) {
                    appendLine()
                    appendLine("[stdout]")
                    appendLine(res.stdout.trimEnd())
                }
                if (res.stderr.isNotBlank()) {
                    appendLine()
                    appendLine("[stderr]")
                    appendLine(res.stderr.trimEnd())
                }
            }.trim()

            val succeeded = res.isSuccess
            val summaryMsg = when {
                isBgProcess && parsedPid != null && succeeded -> "Started background PID $parsedPid ($logRelPath)"
                succeeded -> "Exit 0 · $rawCommand".take(80)
                else -> "Exit ${res.exitCode ?: res.internalErr} · $rawCommand".take(80)
            }

            if (succeeded) {
                AgentToolResult(
                    toolName = name,
                    isSuccess = true,
                    summary = summaryMsg,
                    outputText = formattedOut,
                    targetPath = effectiveRunDir,
                    errorMessage = null
                )
            } else {
                formatTermuxToolFailure(
                    toolName = name,
                    summary = summaryMsg,
                    targetPath = effectiveRunDir,
                    command = rawCommand,
                    res = res,
                    exception = null,
                    gatewayDiag = gateway.latestDiagnostics(),
                    existingOutput = formattedOut
                )
            }
        } catch (te: TermuxException) {
            if (te.kind in setOf(
                    TermuxException.Kind.NOT_INSTALLED,
                    TermuxException.Kind.PERMISSION_MISSING,
                    TermuxException.Kind.EXTERNAL_APPS_OFF,
                    TermuxException.Kind.NEVER_OPENED,
                    TermuxException.Kind.WORKDIR_NOT_ACCESSIBLE
                )
            ) {
                val envStatus = gateway.checkStatus(effectiveRunDir, probe = false)
                gateway.notifyGuidedConnect(context.sessionId, envStatus)
            }
            formatTermuxToolFailure(
                toolName = name,
                summary = if (te.kind == TermuxException.Kind.WORKDIR_NOT_ACCESSIBLE) "Working directory unavailable" else "Termux command failed",
                targetPath = effectiveRunDir,
                command = rawCommand,
                res = null,
                exception = te,
                gatewayDiag = gateway.latestDiagnostics()
            )
        }
    }
}

private class TermuxLogsTool(private val gateway: TermuxAgentGateway) : AgentTool {
    override val name = "termux_logs"
    override val description = "Reads the tail of a background server log file under .aton/logs/<name>.log started with termux_run(background_process=true)."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema = schemaObject {
        put("name", propString("Process log name (without .log) or relative log path under .aton/logs/."))
        put("tailLines", propInt("Number of trailing lines to read (default 80, max 400)."))
        put("workingDirectory", propString("Optional project directory (defaults to active project)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = Result.success(Unit)
    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()
    override fun summarizeCall(args: JsonObject): String =
        "Reading Termux logs (${args.str("name") ?: "latest"})"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val workDir = resolveProjectWorkDir(args.str("workingDirectory"), context)
        val rawName = args.str("name")?.trim()?.takeIf { it.isNotBlank() }
        val lines = args.optInt("tailLines", default = 80, min = 1, max = 400)
        val safePath = if (rawName != null) {
            val cleaned = rawName.removePrefix(".aton/logs/").removeSuffix(".log")
                .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
            ".aton/logs/$cleaned.log"
        } else {
            null
        }
        val cmd = if (safePath != null) {
            "if [ -f $safePath ]; then tail -n $lines $safePath; else echo 'Log file not found: $safePath'; ls -la .aton/logs 2>/dev/null || true; fi"
        } else {
            "LATEST=$(ls -t .aton/logs/*.log 2>/dev/null | head -n 1); if [ -n \"\$LATEST\" ]; then echo \"=== \$LATEST ===\"; tail -n $lines \"\$LATEST\"; else echo 'No logs found in .aton/logs'; fi"
        }

        return try {
            val res = gateway.runCommand(cmd, workDir, background = true, timeoutSec = 20)
            if (res.isSuccess) {
                AgentToolResult(
                    toolName = name,
                    isSuccess = true,
                    summary = "Logs (${safePath ?: "latest"})",
                    outputText = res.stdout.ifBlank { res.stderr },
                    targetPath = safePath ?: ".aton/logs",
                    errorMessage = null
                )
            } else {
                formatTermuxToolFailure(
                    toolName = name,
                    summary = "Logs (${safePath ?: "latest"}) failed",
                    targetPath = safePath ?: ".aton/logs",
                    command = cmd,
                    res = res,
                    exception = null,
                    gatewayDiag = gateway.latestDiagnostics(),
                    existingOutput = res.stdout.ifBlank { res.stderr }
                )
            }
        } catch (te: TermuxException) {
            val envStatus = gateway.checkStatus(workDir, probe = false)
            gateway.notifyGuidedConnect(context.sessionId, envStatus)
            formatTermuxToolFailure(
                toolName = name,
                summary = "Termux not connected",
                targetPath = safePath ?: ".aton/logs",
                command = cmd,
                res = null,
                exception = te,
                gatewayDiag = gateway.latestDiagnostics()
            )
        }
    }
}

private class TermuxStopTool(private val gateway: TermuxAgentGateway) : AgentTool {
    override val name = "termux_stop"
    override val description = "Gracefully stops (SIGTERM) a background process started via termux_run using its numeric PID."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema = schemaObject(required = listOf("pid")) {
        put("pid", propInt("Numeric PID of the background process to stop."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> {
        val pid = args.optInt("pid", default = -1, min = -1, max = Int.MAX_VALUE)
        return if (pid <= 1) Result.failure(IllegalArgumentException("pid must be a positive process ID > 1.")) else Result.success(Unit)
    }

    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()
    override fun summarizeCall(args: JsonObject): String = "Stopping PID ${args.str("pid") ?: ""}"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val pid = args.optInt("pid", default = -1, min = 2, max = Int.MAX_VALUE)
        val cmd = "kill -15 $pid 2>&1 || true"
        return try {
            val res = gateway.runCommand(cmd, null, background = true, timeoutSec = 15)
            if (res.isSuccess) {
                AgentToolResult(
                    toolName = name,
                    isSuccess = true,
                    summary = "Stopped PID $pid",
                    outputText = res.stdout.ifBlank { "Sent SIGTERM to PID $pid." },
                    errorMessage = null
                )
            } else {
                formatTermuxToolFailure(
                    toolName = name,
                    summary = "Failed to stop PID $pid",
                    targetPath = null,
                    command = cmd,
                    res = res,
                    exception = null,
                    gatewayDiag = gateway.latestDiagnostics(),
                    existingOutput = res.stdout.ifBlank { res.stderr }
                )
            }
        } catch (te: TermuxException) {
            formatTermuxToolFailure(
                toolName = name,
                summary = "Termux not connected",
                targetPath = null,
                command = cmd,
                res = null,
                exception = te,
                gatewayDiag = gateway.latestDiagnostics()
            )
        }
    }
}

private class TermuxUpdatePackagesTool(private val gateway: TermuxAgentGateway) : AgentTool {
    override val name = "termux_update_packages"
    override val description = "Updates Termux apt/pkg packages (`pkg update -y && pkg upgrade -y`) after asking user approval. Blocked in Read-only mode."
    override val operationKind = ToolOperationKind.COMMAND
    override val parametersSchema = schemaObject {
        put("packages", propString("Optional space-separated extra packages to install after upgrade."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = Result.success(Unit)
    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()
    override fun summarizeCall(args: JsonObject): String = "Update Termux packages"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val (accessLevel, agentEnabled) = gateway.currentPrefs()
        if (!agentEnabled) {
            return AgentToolResult(name, false, "Termux agent disabled", "", errorMessage = "Termux commands are disabled in Settings.")
        }
        if (accessLevel == TermuxAccessLevel.READ_ONLY) {
            return AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "Blocked in Read-only access",
                outputText = "",
                errorMessage = "Termux access is Read-only. Raise it to Read & write or Full access to update packages."
            )
        }
        val extraPkgs = args.str("packages")
            ?.split(Regex("""\s+"""))
            ?.map { it.trim() }
            ?.filter { it.matches(Regex("""[A-Za-z0-9.+_-]+""")) }
            .orEmpty()
        val cmd = if (extraPkgs.isEmpty()) {
            "pkg update -y && pkg upgrade -y"
        } else {
            "pkg update -y && pkg upgrade -y && pkg install -y ${extraPkgs.joinToString(" ")}"
        }

        val requester = context.termuxApprovalRequester
        if (requester != null) {
            val req = PendingApprovalRequest(
                approvalId = UUID.randomUUID().toString(),
                sessionId = context.sessionId,
                taskId = context.taskId,
                toolName = name,
                category = PermissionCategory.EXECUTE_COMMANDS,
                actionSummary = "Update Termux packages?\nCommand: $cmd",
                targetPaths = emptyList(),
                diffPreview = null,
                isSensitivePath = false,
                isBulkOperation = false,
                allowAlwaysOption = false
            )
            if (requester(req) == PermissionDecision.DENY) {
                return AgentToolResult(name, false, "Denied by user", "", errorMessage = "User denied Termux package update.")
            }
        }

        return try {
            val res = gateway.runCommand(cmd, TermuxCommandSpec.TERMUX_HOME_PATH, background = true, timeoutSec = 300)
            val pkgOut = buildString {
                appendLine("Command: $cmd")
                appendLine("Exit Code: ${res.exitCode ?: 0}")
                if (res.stdout.isNotBlank()) appendLine(res.stdout)
                if (res.stderr.isNotBlank()) appendLine(res.stderr)
            }.trim()
            if (res.isSuccess) {
                AgentToolResult(
                    toolName = name,
                    isSuccess = true,
                    summary = "Termux packages updated",
                    outputText = pkgOut,
                    errorMessage = null
                )
            } else {
                formatTermuxToolFailure(
                    toolName = name,
                    summary = "Package update failed",
                    targetPath = TermuxCommandSpec.TERMUX_HOME_PATH,
                    command = cmd,
                    res = res,
                    exception = null,
                    gatewayDiag = gateway.latestDiagnostics(),
                    existingOutput = pkgOut
                )
            }
        } catch (te: TermuxException) {
            val envStatus = gateway.checkStatus(null, probe = false)
            gateway.notifyGuidedConnect(context.sessionId, envStatus)
            formatTermuxToolFailure(
                toolName = name,
                summary = "Termux not connected",
                targetPath = TermuxCommandSpec.TERMUX_HOME_PATH,
                command = cmd,
                res = null,
                exception = te,
                gatewayDiag = gateway.latestDiagnostics()
            )
        }
    }
}

private class TermuxCheckAppUpdateTool(private val gateway: TermuxAgentGateway) : AgentTool {
    override val name = "termux_check_app_update"
    override val description = "Checks the installed Termux app version against the latest GitHub Release and warns about Play Store or F-Droid signing mismatches."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema = schemaObject {}

    override fun validateArguments(args: JsonObject): Result<Unit> = Result.success(Unit)
    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()
    override fun summarizeCall(args: JsonObject): String = "Checking Termux app update"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val rel = gateway.checkAppUpdate()
        gateway.notifyUpdateAvailable(context.sessionId, rel)
        val output = buildString {
            appendLine("Installed Version: ${rel.installedVersion ?: "Not installed"}")
            appendLine("Install Source: ${rel.installSource.label}")
            appendLine("Latest GitHub Release: ${rel.latestVersion ?: "Unknown"}")
            appendLine("Update Available: ${rel.updateAvailable}")
            rel.apkDownloadUrl?.let { appendLine("APK URL: $it") }
            if (rel.signatureMismatchWarning && !rel.mismatchMessage.isNullOrBlank()) {
                appendLine("SIGNING MISMATCH WARNING: ${rel.mismatchMessage}")
            }
            rel.errorMessage?.let { appendLine("Note: $it") }
        }.trim()
        return AgentToolResult(
            toolName = name,
            isSuccess = rel.errorMessage == null || rel.latestVersion != null,
            summary = if (rel.updateAvailable) "Termux update available: ${rel.latestVersion}" else "Termux version check",
            outputText = output,
            errorMessage = rel.errorMessage
        )
    }
}

private class AndroidPermissionHelpTool(private val gateway: TermuxAgentGateway) : AgentTool {
    override val name = "android_permission_help"
    override val description = "Returns exact manual steps (English or Bangla based on app language) to grant Android permissions that cannot be granted programmatically."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema = schemaObject(required = listOf("permission")) {
        put(
            "permission",
            propString("Permission key: storage_all_files | notifications | battery | termux_run_command | install_unknown_apps")
        )
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = args.reqStr("permission").map { }
    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()
    override fun summarizeCall(args: JsonObject): String =
        "Permission guide: ${args.str("permission").orEmpty()}"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val key = args.reqStr("permission").getOrElse {
            return AgentToolResult(name, false, "Missing permission key", "", errorMessage = it.message)
        }
        val lang = gateway.appLanguage()
        val text = TermuxStrings.permissionHelpText(key, lang)
        return AgentToolResult(
            toolName = name,
            isSuccess = true,
            summary = "Permission help: $key",
            outputText = text
        )
    }
}
