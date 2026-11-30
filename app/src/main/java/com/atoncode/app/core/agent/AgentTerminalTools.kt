package com.atoncode.app.core.agent

import com.atoncode.app.core.terminal.TerminalApprovalDecision
import com.atoncode.app.core.terminal.TerminalEngine
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * Factory creating the 7 AI-accessible terminal tools wired strictly through [TerminalEngine]
 * and [com.atoncode.app.core.terminal.TerminalPermissionManager].
 */
fun createTerminalTools(terminalEngine: TerminalEngine): List<AgentTool> = listOf(
    TerminalGetEnvironmentTool(terminalEngine),
    TerminalGetWorkingDirectoryTool(terminalEngine),
    TerminalListDirectoryTool(terminalEngine),
    TerminalRunCommandTool(terminalEngine),
    TerminalGetProcessStatusTool(terminalEngine),
    TerminalGetCommandOutputTool(terminalEngine),
    TerminalStopProcessTool(terminalEngine)
)

private class TerminalGetEnvironmentTool(
    private val engine: TerminalEngine
) : AgentTool {
    override val name = "terminal_get_environment"
    override val description =
        "Detect real Android terminal runtime environment (shell path, shell version, UID, available POSIX utilities, git/python/node availability, writable workspace, and platform limitations)."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema: JsonObject = schemaObject {
        put("sessionId", propString("Optional terminal session ID to update/inspect."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = Result.success(Unit)
    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()
    override fun summarizeCall(args: JsonObject): String = "Inspect terminal environment"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val sessionId = args.str("sessionId")?.takeIf { it.isNotBlank() }
            ?: engine.activeSessionId.value
            ?: engine.getOrCreateDefaultSession(context.projectId).id
        val info = engine.detectEnvironment(sessionId)
        val availUtils = info.utilities.filter { it.isAvailable }.map { it.name }
        val availDev = info.devTools.filter { it.isAvailable }.map { dt ->
            if (!dt.version.isNullOrBlank()) "${dt.name} (${dt.version})" else dt.name
        }
        val missingDev = info.devTools.filter { !it.isAvailable }.map { it.name }
        val output = buildString {
            appendLine("Shell: ${info.shellPath ?: "Unavailable"}${info.shellVersion?.let { " ($it)" } ?: ""}")
            appendLine("UID Summary: ${info.androidUidSummary}")
            appendLine("Current Directory: ${info.currentWorkingDirectory}")
            appendLine("Default Workspace: ${info.defaultWorkspaceDirectory}")
            appendLine("Cache / Temp Dir: ${info.appCacheDirectory}")
            appendLine("Available Utilities (${availUtils.size}): ${availUtils.joinToString(", ").ifBlank { "none" }}")
            appendLine("Dev Tools Present (${availDev.size}): ${availDev.joinToString(", ").ifBlank { "none" }}")
            appendLine("Missing Common Dev Tools: ${missingDev.joinToString(", ").ifBlank { "none" }}")
            if (info.limitations.isNotEmpty()) {
                appendLine("Limitations:")
                info.limitations.forEach { appendLine("- $it") }
            }
        }.trim()
        return AgentToolResult(
            toolName = name,
            isSuccess = info.isShellAvailable,
            summary = "Terminal environment inspected (${availUtils.size} utilities, ${availDev.size} dev tools)",
            outputText = output,
            targetPath = info.currentWorkingDirectory,
            errorMessage = if (!info.isShellAvailable) "No executable Android POSIX shell binary was found on this device." else null
        )
    }
}

private class TerminalGetWorkingDirectoryTool(
    private val engine: TerminalEngine
) : AgentTool {
    override val name = "terminal_get_working_directory"
    override val description =
        "Resolve current terminal POSIX working directory and report whether active project uses SAF content:// URIs or direct POSIX filesystem paths."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema: JsonObject = schemaObject {
        put("sessionId", propString("Optional terminal session ID."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = Result.success(Unit)
    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()
    override fun summarizeCall(args: JsonObject): String = "Resolve terminal working directory"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val sessionId = args.str("sessionId")?.takeIf { it.isNotBlank() }
        val resolution = engine.getWorkingDirectoryInfo(sessionId = sessionId, projectId = context.projectId)
        val out = buildString {
            appendLine("Working Directory: ${resolution.displayPath}")
            appendLine("Project Directly POSIX-Accessible: ${resolution.isProjectPosixAccessible}")
            resolution.safLimitationNotice?.let {
                appendLine("SAF Notice: $it")
            }
            resolution.errorMessage?.let {
                appendLine("Error: $it")
            }
        }.trim()
        return AgentToolResult(
            toolName = name,
            isSuccess = resolution.resolvedDir != null,
            summary = "CWD: ${resolution.displayPath}",
            outputText = out,
            targetPath = resolution.displayPath,
            errorMessage = resolution.errorMessage
        )
    }
}

private class TerminalListDirectoryTool(
    private val engine: TerminalEngine
) : AgentTool {
    override val name = "terminal_list_directory"
    override val description =
        "List files inside the validated terminal working directory or an allowed subdirectory inside the terminal sandbox roots."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema: JsonObject = schemaObject {
        put("path", propString("Optional directory path (relative to terminal CWD or within allowed terminal roots). Defaults to current CWD."))
        put("sessionId", propString("Optional terminal session ID."))
        put("includeHidden", propBoolean("Include dotfiles (default false)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = Result.success(Unit)
    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()
    override fun summarizeCall(args: JsonObject): String {
        val p = args.str("path")?.takeIf { it.isNotBlank() } ?: "."
        return "List terminal directory $p"
    }

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val path = args.str("path")?.takeIf { it.isNotBlank() }
        val sessionId = args.str("sessionId")?.takeIf { it.isNotBlank() }
        val includeHidden = args.optBool("includeHidden", default = false)
        val res = engine.listDirectory(
            sessionId = sessionId,
            path = path,
            projectId = context.projectId,
            includeHidden = includeHidden
        )
        return res.fold(
            onSuccess = { entries ->
                val listing = if (entries.isEmpty()) {
                    "(directory is empty)"
                } else {
                    entries.take(200).joinToString("\n") { f ->
                        if (f.isDirectory) "[DIR]  ${f.name}/" else "[FILE] ${f.name} (${f.length()} B)"
                    }
                }
                AgentToolResult(
                    toolName = name,
                    isSuccess = true,
                    summary = "Listed ${entries.size} entry(ies) in ${path ?: "CWD"}",
                    outputText = listing,
                    targetPath = path
                )
            },
            onFailure = { err ->
                AgentToolResult(
                    toolName = name,
                    isSuccess = false,
                    summary = "Terminal list directory failed",
                    outputText = "",
                    targetPath = path,
                    errorMessage = err.message ?: "Unable to list terminal directory."
                )
            }
        )
    }
}

private class TerminalRunCommandTool(
    private val engine: TerminalEngine
) : AgentTool {
    override val name = "terminal_run_command"
    override val description =
        "Execute a real shell command inside ATON CODE's validated Android terminal sandbox. Blocked in Plan Mode and Read Only permission mode. Subject to TerminalPermissionManager rules and user approval."
    override val operationKind = ToolOperationKind.COMMAND
    override val parametersSchema: JsonObject = schemaObject(required = listOf("command")) {
        put("command", propString("Single-line shell command to run (e.g., 'pwd', 'ls -la', 'sh script.sh')."))
        put("workingDirectory", propString("Optional validated working directory override."))
        put("timeoutSeconds", propInt("Execution timeout in seconds (5–300, default uses settings)."))
        put("sessionId", propString("Optional terminal session ID."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> {
        args.reqStr("command").onFailure { return Result.failure(it) }
        val rawTimeout = (args["timeoutSeconds"] as? JsonPrimitive)?.intOrNull
        if (rawTimeout != null && rawTimeout !in 5..300) {
            return Result.failure(IllegalArgumentException("'timeoutSeconds' must be between 5 and 300."))
        }
        return Result.success(Unit)
    }

    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()

    override fun summarizeCall(args: JsonObject): String {
        val cmd = args.str("command")?.trim().orEmpty().take(80)
        return "Run command: $cmd"
    }

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val command = args.reqStr("command").getOrThrow()
        val workingDir = args.str("workingDirectory")?.takeIf { it.isNotBlank() }
        val timeoutSec = (args["timeoutSeconds"] as? JsonPrimitive)?.intOrNull
        val sessionId = args.str("sessionId")?.takeIf { it.isNotBlank() }

        val result = engine.executeCommand(
            rawCommand = command,
            terminalSessionId = sessionId,
            workingDirectoryOverride = workingDir,
            projectId = context.projectId,
            timeoutSecondsOverride = timeoutSec,
            initiatedByAgent = true,
            agentSessionId = context.sessionId,
            agentTaskId = context.taskId,
            agentMode = context.agentMode,
            agentPermissionMode = context.permissionMode,
            approvalRequester = context.terminalApprovalRequester ?: { TerminalApprovalDecision.REJECT }
        )

        val formattedOutput = buildString {
            appendLine("Command: ${result.commandText}")
            appendLine("Terminal Session: ${result.terminalSessionId}")
            appendLine("Working Directory: ${result.workingDirectory}")
            appendLine("Status: ${result.status} | Risk: ${result.riskLevel.label} | Category: ${result.commandCategory.label}")
            if (result.exitCode != null) {
                appendLine("Exit Code: ${result.exitCode}")
            }
            appendLine("Duration: ${result.durationMs} ms")
            if (result.stdout.isNotBlank()) {
                appendLine("--- stdout ---")
                appendLine(result.stdout)
            }
            if (result.stderr.isNotBlank()) {
                appendLine("--- stderr ---")
                appendLine(result.stderr)
            }
            result.truncationNotice?.let {
                appendLine("Notice: $it")
            }
            result.errorMessage?.let {
                appendLine("Error: $it")
            }
        }.trim()

        val succeeded = result.status == com.atoncode.app.core.database.TerminalExecutionStatus.COMPLETED &&
            (result.exitCode == null || result.exitCode == 0)

        return AgentToolResult(
            toolName = name,
            isSuccess = succeeded,
            summary = if (succeeded) {
                "Command completed (exit ${result.exitCode ?: 0}): ${result.commandText.take(48)}"
            } else {
                "Command ${result.status.lowercase()}${result.exitCode?.let { " (exit $it)" } ?: ""}: ${result.commandText.take(48)}"
            },
            outputText = formattedOutput,
            targetPath = result.workingDirectory,
            errorMessage = if (succeeded) null else (result.errorMessage ?: "Command exited with status ${result.status} (code ${result.exitCode}).")
        )
    }
}

private class TerminalGetProcessStatusTool(
    private val engine: TerminalEngine
) : AgentTool {
    override val name = "terminal_get_process_status"
    override val description = "Inspect whether a command is currently running in a terminal session."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema: JsonObject = schemaObject {
        put("sessionId", propString("Optional terminal session ID (defaults to active terminal session)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = Result.success(Unit)
    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()
    override fun summarizeCall(args: JsonObject): String = "Check running terminal process status"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val sessionId = args.str("sessionId")?.takeIf { it.isNotBlank() }
        val status = engine.getProcessStatus(sessionId)
        val out = if (status == null) {
            "No process currently running."
        } else {
            val elapsedMs = (System.currentTimeMillis() - status.startedAt).coerceAtLeast(0L)
            buildString {
                appendLine("Running Process: YES")
                appendLine("Session ID: ${status.terminalSessionId}")
                appendLine("Command ID: ${status.commandId}")
                appendLine("Command: ${status.commandText}")
                appendLine("Working Directory: ${status.workingDirectory}")
                appendLine("Elapsed: ${elapsedMs} ms")
            }.trim()
        }
        return AgentToolResult(
            toolName = name,
            isSuccess = true,
            summary = if (status == null) "No running process" else "Running: ${status.commandText.take(48)}",
            outputText = out,
            targetPath = status?.workingDirectory
        )
    }
}

private class TerminalGetCommandOutputTool(
    private val engine: TerminalEngine
) : AgentTool {
    override val name = "terminal_get_command_output"
    override val description = "Retrieve captured stdout/stderr and exit status for a command or the latest terminal session command."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema: JsonObject = schemaObject {
        put("sessionId", propString("Optional terminal session ID."))
        put("commandId", propString("Optional command ID (defaults to active or most recent command)."))
        put("tailLines", propInt("Maximum trailing lines to return (1–2000, default 200)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = Result.success(Unit)
    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()
    override fun summarizeCall(args: JsonObject): String = "Read terminal command output"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val sessionId = args.str("sessionId")?.takeIf { it.isNotBlank() }
        val commandId = args.str("commandId")?.takeIf { it.isNotBlank() }
        val tailLines = args.optInt("tailLines", default = 200, min = 1, max = 2000)

        val lookup = engine.getCommandOutput(
            sessionId = sessionId,
            commandId = commandId,
            tailLines = tailLines
        )
        if (!lookup.found) {
            return AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "Command output unavailable",
                outputText = "",
                errorMessage = lookup.errorMessage ?: "No matching command output found."
            )
        }
        val out = buildString {
            lookup.commandId?.let { appendLine("Command ID: $it") }
            lookup.commandText?.let { appendLine("Command: $it") }
            lookup.status?.let { appendLine("Status: $it${lookup.exitCode?.let { c -> " (exit $c)" } ?: ""}") }
            if (lookup.stdout.isNotBlank()) {
                appendLine("--- stdout ---")
                appendLine(lookup.stdout)
            }
            if (lookup.stderr.isNotBlank()) {
                appendLine("--- stderr ---")
                appendLine(lookup.stderr)
            }
            lookup.truncationNotice?.let { appendLine("Notice: $it") }
            lookup.errorMessage?.let { appendLine("Error: $it") }
        }.trim()

        return AgentToolResult(
            toolName = name,
            isSuccess = true,
            summary = "Retrieved output for ${lookup.commandText ?: "session"}",
            outputText = out
        )
    }
}

private class TerminalStopProcessTool(
    private val engine: TerminalEngine
) : AgentTool {
    override val name = "terminal_stop_process"
    override val description = "Terminate the currently running process in a terminal session."
    override val operationKind = ToolOperationKind.COMMAND
    override val parametersSchema: JsonObject = schemaObject {
        put("sessionId", propString("Optional terminal session ID (defaults to active terminal session)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = Result.success(Unit)
    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()
    override fun summarizeCall(args: JsonObject): String = "Stop active terminal process"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val sessionId = args.str("sessionId")?.takeIf { it.isNotBlank() }
        val stopped = engine.stopProcess(sessionId)
        return AgentToolResult(
            toolName = name,
            isSuccess = true,
            summary = if (stopped) "Stopped running terminal process" else "No running process to stop",
            outputText = if (stopped) {
                "Process termination requested for terminal session ${sessionId ?: engine.activeSessionId.value ?: "active"}."
            } else {
                "No running process found for the target terminal session."
            }
        )
    }
}
