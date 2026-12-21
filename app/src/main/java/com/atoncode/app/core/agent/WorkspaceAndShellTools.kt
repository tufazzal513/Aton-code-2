package com.atoncode.app.core.agent

import com.atoncode.app.core.files.ProjectPathResolver
import com.atoncode.app.core.files.ProjectWorkspaceManager
import com.atoncode.app.core.files.WorkingDirResolution
import com.atoncode.app.core.command.AgentCommandPolicy
import com.atoncode.app.core.command.AgentCommandRunner
import com.atoncode.app.core.command.CommandPolicyDecision
import com.atoncode.app.core.command.CommandTerminationState
import com.atoncode.app.core.command.TerminalSecretRedactor
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.io.File

fun createWorkspaceAndShellTools(): List<AgentTool> = listOf(
    CreateProjectTool(),
    ImportProjectTool(),
    ListExternalDirTool(),
    RunCommandTool()
)

private class CreateProjectTool : AgentTool {
    override val name = "create_project"
    override val description = "Create a new app-managed local project workspace and link it to the current chat session."
    override val operationKind = ToolOperationKind.CREATE
    override val parametersSchema = schemaObject(required = listOf("name")) {
        put("name", propString("Project folder name (e.g. my-python-app)"))
        put("template", propString("Optional template: EMPTY, PYTHON, NODEJS, STATIC_WEB, ANDROID_COMPOSE"))
        put("description", propString("Optional short description of the project"))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = args.reqStr("name").map { }

    override fun extractTargetPaths(args: JsonObject): List<String> =
        listOfNotNull(args.str("name")?.trim()?.takeIf { it.isNotEmpty() })

    override fun summarizeCall(args: JsonObject): String {
        val name = args.str("name")?.trim().orEmpty()
        val template = args.str("template")?.trim()?.takeIf { it.isNotEmpty() }
        return if (template != null) "Create project $name ($template)" else "Create project $name"
    }

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        if (context.agentMode == AgentMode.PLAN) {
            return AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "Blocked in Plan Mode",
                outputText = "",
                errorMessage = "Plan Mode is read-only; switch to Act Mode before creating a project."
            )
        }
        val creator = context.projectCreator
            ?: return AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "Project creator unavailable",
                outputText = "",
                errorMessage = "Project creation callback is not configured in this runtime."
            )
        val projectName = args.reqStr("name").getOrElse {
            return AgentToolResult(name, false, "Invalid project name", "", errorMessage = it.message)
        }
        val template = args.str("template")?.trim()?.takeIf { it.isNotEmpty() }
        val desc = args.str("description")?.trim()?.takeIf { it.isNotEmpty() }

        return creator(projectName, template, desc).fold(
            onSuccess = { created ->
                val out = buildString {
                    appendLine("Created and linked project workspace:")
                    appendLine("- Project ID: ${created.projectId}")
                    appendLine("- Name: ${created.projectName}")
                    appendLine("- Path: ${created.projectDisplayPath}")
                    if (created.projectDescription.isNotBlank()) {
                        appendLine("- Description: ${created.projectDescription}")
                    }
                }.trim()
                AgentToolResult(
                    toolName = name,
                    isSuccess = true,
                    summary = "Created project ${created.projectName}",
                    outputText = out,
                    targetPath = created.projectDisplayPath
                )
            },
            onFailure = { err ->
                AgentToolResult(
                    toolName = name,
                    isSuccess = false,
                    summary = "Create project failed",
                    outputText = "",
                    errorMessage = err.message ?: "Unable to create project."
                )
            }
        )
    }
}

private class ImportProjectTool : AgentTool {
    override val name = "import_project"
    override val description = "Copy a project folder or .zip archive from any readable device path into /storage/emulated/0/AtonCodeProjects/<name>, register it in Room, and make it the active workspace project. Skips build/, node_modules/, .gradle/ (and .git/objects/ only if skip_git_objects=true)."
    override val operationKind = ToolOperationKind.CREATE
    override val parametersSchema = schemaObject(required = listOf("source_path")) {
        put("source_path", propString("Absolute folder or .zip archive path on device to import into AtonCodeProjects."))
        put("new_name", propString("Optional destination project folder name inside AtonCodeProjects."))
        put("skip_git_objects", propBoolean("Skip .git/objects/ during copy (default false; only enable if requested)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = args.reqStr("source_path").map { }

    override fun extractTargetPaths(args: JsonObject): List<String> =
        listOfNotNull(args.str("source_path")?.trim()?.takeIf { it.isNotEmpty() })

    override fun summarizeCall(args: JsonObject): String {
        val src = args.str("source_path")?.trim().orEmpty()
        val label = src.substringAfterLast('/').ifBlank { src }
        return "Import project $label"
    }

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        if (context.agentMode == AgentMode.PLAN) {
            return AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "Blocked in Plan Mode",
                outputText = "",
                errorMessage = "Plan Mode is read-only; switch to Act Mode before importing a project."
            )
        }
        val rawSource = args.reqStr("source_path").getOrElse {
            return AgentToolResult(name, false, "Missing source_path", "", errorMessage = it.message)
        }
        val resolvedSource = ProjectPathResolver.resolveAbsolutePath(rawSource) ?: rawSource
        val workspaceRoot = context.workspaceRootProvider?.invoke()
            ?: ProjectPathResolver.DEFAULT_WORKSPACE_ROOT_PATH
        val normalizedProject = context.projectDisplayPath?.let { ProjectPathResolver.resolveAbsolutePath(it) }

        val newName = args.str("new_name")?.trim()?.takeIf { it.isNotEmpty() }
        val skipGitObjects = args.optBool("skip_git_objects", false)

        if (ProjectPathResolver.isInsideWorkspace(resolvedSource, workspaceRoot) &&
            (normalizedProject == null || resolvedSource.trimEnd('/') == normalizedProject.trimEnd('/'))
        ) {
            return AgentToolResult(
                toolName = name,
                isSuccess = true,
                summary = "Already in workspace",
                outputText = "It is already in the workspace at '$resolvedSource'. Continuing in this workspace.",
                targetPath = resolvedSource
            )
        }

        val importer = context.projectImporter
            ?: return AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "Project importer unavailable",
                outputText = "",
                targetPath = resolvedSource,
                errorMessage = "Project import callback is not configured in this runtime."
            )

        return withContext(Dispatchers.IO) {
            importer(resolvedSource, newName, skipGitObjects).fold(
                onSuccess = { imported ->
                    val out = if (imported.alreadyInWorkspace) {
                        "It is already in the workspace at '${imported.projectDisplayPath}' (Project ID: ${imported.projectId}, Name: ${imported.projectName})."
                    } else {
                        buildString {
                            appendLine("Imported project into workspace and set active:")
                            appendLine("- Project ID: ${imported.projectId}")
                            appendLine("- Name: ${imported.projectName}")
                            appendLine("- Workspace Path: ${imported.projectDisplayPath}")
                            appendLine("- Files Copied: ${imported.filesCopied}")
                        }.trim()
                    }
                    AgentToolResult(
                        toolName = name,
                        isSuccess = true,
                        summary = if (imported.alreadyInWorkspace) {
                            "Already in workspace: ${imported.projectName}"
                        } else {
                            "Imported ${imported.projectName} (${imported.filesCopied} files)"
                        },
                        outputText = out,
                        targetPath = imported.projectDisplayPath
                    )
                },
                onFailure = { err ->
                    val reason = err.message?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                        ?: "unable to import project"
                    val fullMsg = if (reason.contains(resolvedSource)) {
                        reason
                    } else {
                        "Cannot import '$resolvedSource': $reason"
                    }
                    AgentToolResult(
                        toolName = name,
                        isSuccess = false,
                        summary = "Import failed",
                        outputText = "",
                        targetPath = resolvedSource,
                        errorMessage = fullMsg
                    )
                }
            )
        }
    }
}

private class ListExternalDirTool : AgentTool {
    override val name = "list_dir_external"
    override val description = "Read-only directory listing for locating external folders or ZIP archives outside the active project before calling import_project."
    override val operationKind = ToolOperationKind.SEARCH
    override val parametersSchema = schemaObject(required = listOf("path")) {
        put("path", propString("Absolute device directory path to inspect (e.g. /storage/emulated/0/Download)."))
        put("max_results", propInt("Maximum entries to list (1..200, default 100)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = args.reqStr("path").map { }

    override fun extractTargetPaths(args: JsonObject): List<String> =
        listOfNotNull(args.str("path")?.trim()?.takeIf { it.isNotEmpty() })

    override fun summarizeCall(args: JsonObject): String {
        val raw = args.str("path")?.trim().orEmpty()
        return "List external $raw"
    }

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val rawPath = args.reqStr("path").getOrElse {
            return AgentToolResult(name, false, "Missing path", "", errorMessage = it.message)
        }
        val resolved = ProjectPathResolver.resolveAbsolutePath(rawPath) ?: rawPath
        val maxResults = args.optInt("max_results", 100, 1, 200)
        return ProjectWorkspaceManager.listExternalDirectory(resolved, maxResults).fold(
            onSuccess = { entries ->
                val text = if (entries.isEmpty()) {
                    "Directory '$resolved' is empty."
                } else {
                    entries.joinToString("\n") { entry ->
                        if (entry.isDirectory) "[DIR]  ${entry.name}/ (${entry.absolutePath})"
                        else "[FILE] ${entry.name} (${entry.sizeBytes} bytes) (${entry.absolutePath})"
                    }
                }
                AgentToolResult(
                    toolName = name,
                    isSuccess = true,
                    summary = "Listed ${entries.size} entries in $resolved",
                    outputText = text,
                    targetPath = resolved
                )
            },
            onFailure = { err ->
                val msg = err.message?.takeIf { it.isNotBlank() } ?: "not accessible"
                AgentToolResult(
                    toolName = name,
                    isSuccess = false,
                    summary = "Cannot list external folder",
                    outputText = "",
                    targetPath = resolved,
                    errorMessage = if (msg.contains(resolved)) msg else "Cannot access '$resolved': $msg"
                )
            }
        )
    }
}

private class RunCommandTool : AgentTool {
    override val name = "run_command"
    override val description = "Run a non-interactive shell command with the phone's own /system/bin/sh inside the active local project workspace and capture bounded stdout/stderr. Only the basic toolbox is allowed (pwd, ls, cat, grep, find, wc, head, tail, stat, echo, ...). Pipes, redirection and chaining are blocked. Git, Python, Node, curl/wget, apt/pip and other package installs, su/sudo, script interpreters and any downloaded or binary executable are unavailable: they will never be downloaded or run on the device. Auto-approval only covers the safe read-only allow-list; any other command asks you first, and the approval dialog shows the redacted command, project-relative working directory, risk level and classifier reason. No command-line secrets may reach logs, UI or Room, and redaction is only a display safeguard, not an execution safety. The real result (exit code, timeout, truncation notice, redacted output) is reported honestly — never claim a build or test passed without a real command result."
    override val operationKind = ToolOperationKind.COMMAND
    override val parametersSchema = schemaObject(required = listOf("command")) {
        put("command", propString("Non-interactive shell command to run via /system/bin/sh -c"))
        put("workingDirectory", propString("Optional relative subdirectory inside the active project root"))
        put("timeoutSeconds", propInt("Optional timeout in seconds (5..300; defaults to user command timeout preference)"))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = args.reqStr("command").map { }

    override fun extractTargetPaths(args: JsonObject): List<String> =
        listOfNotNull(args.str("workingDirectory")?.trim()?.takeIf { it.isNotEmpty() })

    override fun summarizeCall(args: JsonObject): String {
        val cmd = TerminalSecretRedactor.redact(args.str("command").orEmpty().trim()).take(80)
        return "Run: $cmd"
    }

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        if (context.agentMode == AgentMode.PLAN) {
            return AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "Blocked in Plan Mode",
                outputText = "",
                errorMessage = "Plan Mode is strictly read-only and blocks run_command."
            )
        }
        val command = args.reqStr("command").getOrElse {
            return AgentToolResult(name, false, "Missing command", "", errorMessage = it.message)
        }
        val projectId = context.projectId
        val displayPath = context.projectDisplayPath?.trim()
        if (projectId.isNullOrBlank() || displayPath.isNullOrBlank()) {
            return AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "No project linked",
                outputText = "",
                errorMessage = "No active project is linked to this chat. Create or attach a project before calling run_command."
            )
        }

        val requestedSubdir = args.str("workingDirectory")?.trim().orEmpty()
        val workingDir = when (
            val resolved = ProjectPathResolver.resolveLocalWorkingDirectory(
                projectDisplayPath = displayPath,
                requestedSubdir = requestedSubdir,
                createProjectRootIfMissing = true
            )
        ) {
            is WorkingDirResolution.Ready -> resolved.directory
            is WorkingDirResolution.Failure -> {
                return AgentToolResult(
                    toolName = name,
                    isSuccess = false,
                    summary = resolved.summary,
                    outputText = "",
                    targetPath = resolved.attemptedPath,
                    errorMessage = resolved.errorMessage
                )
            }
        }

        val timeoutSeconds = AgentCommandRunner.resolveTimeoutSeconds(
            requested = (args["timeoutSeconds"] as? JsonPrimitive)?.intOrNull,
            preferred = context.commandTimeoutSeconds
        )

        // STEP 6a — the tool re-checks the same policy boundary, so a direct call
        // (unit test or a future Re-run path) cannot start a blocked command even
        // if it never went through the executor's approval branch.
        val projectRoot = displayPath
            .let { ProjectPathResolver.resolveAbsolutePath(it) }
            ?.let { runCatching { File(it).canonicalFile }.getOrNull() }
            ?: workingDir
        val policyVerdict = AgentCommandPolicy.evaluate(
            rawCommand = command,
            workingDirectory = workingDir,
            allowedRoots = listOf(projectRoot)
        )
        if (policyVerdict.decision == CommandPolicyDecision.BLOCK) {
            return AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "Command blocked by policy",
                outputText = "",
                targetPath = workingDir.absolutePath,
                errorMessage = policyVerdict.reason
            )
        }
        // Read-only permission mode must never start a command that needs approval,
        // even when called directly without the executor.
        if (context.permissionMode == PermissionMode.ALLOW_READ_ONLY &&
            policyVerdict.decision == CommandPolicyDecision.REQUIRE_APPROVAL
        ) {
            return AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "Command needs approval",
                outputText = "",
                targetPath = workingDir.absolutePath,
                errorMessage = "Permission mode is Read Only, and '${policyVerdict.redactedCommand}' is not " +
                    "on the read-only command list. Switch mode to run it with approval."
            )
        }

        // STEP 6b — process execution, capture budget, timeout and process-tree
        // termination live in AgentCommandRunner (core/command). This tool only maps
        // the runner's honest result onto the agent tool result.
        val partialCallback = context.onToolPartialOutput
        val execId = context.currentExecutionId
        val partialForward: (suspend (String) -> Unit)? =
            if (partialCallback != null && execId != null) {
                { snapshot -> partialCallback.invoke(execId, snapshot) }
            } else {
                null
            }
        val runResult = AgentCommandRunner().run(
            command = command,
            workingDirectory = workingDir,
            timeoutMillis = timeoutSeconds * 1000L,
            onPartialOutput = partialForward
        )
        return when (runResult.termination) {
            CommandTerminationState.TIMED_OUT -> AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "Command timed out after ${timeoutSeconds}s",
                outputText = runResult.outputText,
                targetPath = workingDir.absolutePath,
                errorMessage = runResult.errorMessage
                    ?: "Command timed out after ${timeoutSeconds}s in '${workingDir.absolutePath}'."
            )
            CommandTerminationState.FAILED -> AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "Command error",
                outputText = runResult.outputText,
                targetPath = workingDir.absolutePath,
                errorMessage = runResult.errorMessage ?: "Failed to execute shell command."
            )
            CommandTerminationState.EXITED -> {
                val exitCode = runResult.exitCode ?: -1
                AgentToolResult(
                    toolName = name,
                    isSuccess = exitCode == 0,
                    summary = if (exitCode == 0) "Exit 0: ${command.take(50)}" else "Exit $exitCode: ${command.take(50)}",
                    outputText = runResult.outputText,
                    targetPath = workingDir.absolutePath,
                    errorMessage = if (exitCode == 0) null else "Command exited with code $exitCode in '${workingDir.absolutePath}'."
                )
            }
        }
    }
}
