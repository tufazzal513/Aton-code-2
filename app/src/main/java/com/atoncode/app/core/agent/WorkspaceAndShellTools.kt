package com.atoncode.app.core.agent

import com.atoncode.app.core.files.ProjectPathResolver
import com.atoncode.app.core.files.ProjectWorkspaceManager
import com.atoncode.app.core.files.WorkingDirResolution
import com.atoncode.app.core.command.AgentCommandPolicy
import com.atoncode.app.core.command.CommandPolicyDecision
import com.atoncode.app.core.command.OutputSanitizer
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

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
    companion object {
        private const val MAX_CAPTURE_BYTES = 64 * 1024
        private const val POLL_INTERVAL_MS = 40L
    }

    override val name = "run_command"
    override val description = "Run a non-interactive read-only command with the phone's own " +
        "/system/bin/sh inside the active local project workspace and capture bounded stdout/stderr. " +
        "Only basic toolbox commands are available: pwd, ls, cat, grep, find, wc, head, tail, stat, echo. " +
        "There is no shell nesting, no piped download, no package manager and no git/python/node/apt on the device."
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
        val cmd = args.str("command")?.trim().orEmpty().take(80)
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

        val timeoutSeconds = ((args["timeoutSeconds"] as? JsonPrimitive)?.intOrNull
            ?: context.commandTimeoutSeconds).coerceIn(5, 300)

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

        return withContext(Dispatchers.IO) {
            var process: Process? = null
            try {
                val shellBin = AgentCommandPolicy.shellBinary()
                val pb = ProcessBuilder(shellBin, "-c", command)
                    .directory(workingDir)
                process = pb.start()
                runCatching { process.outputStream.close() }

                val remainingBytes = java.util.concurrent.atomic.AtomicInteger(MAX_CAPTURE_BYTES)
                val truncatedFlag = java.util.concurrent.atomic.AtomicBoolean(false)
                val liveStdout = ByteArrayOutputStream()
                val liveStderr = ByteArrayOutputStream()
                val streamLock = Any()

                coroutineScope {
                    val stdoutDeferred = async(Dispatchers.IO) {
                        readBoundedStream(process.inputStream, remainingBytes, truncatedFlag, liveStdout, streamLock)
                    }
                    val stderrDeferred = async(Dispatchers.IO) {
                        readBoundedStream(process.errorStream, remainingBytes, truncatedFlag, liveStderr, streamLock)
                    }

                    val deadlineMs = System.currentTimeMillis() + (timeoutSeconds * 1000L)
                    var finished = false
                    var lastPushedSize = 0
                    while (!finished) {
                        currentCoroutineContext().ensureActive()
                        if (process.waitFor(POLL_INTERVAL_MS, TimeUnit.MILLISECONDS)) {
                            finished = true
                            break
                        }
                        val partialOutCallback = context.onToolPartialOutput
                        val execId = context.currentExecutionId
                        if (partialOutCallback != null && execId != null) {
                            val snapshot = synchronized(streamLock) {
                                val outLen = liveStdout.size() + liveStderr.size()
                                if (outLen != lastPushedSize) {
                                    lastPushedSize = outLen
                                    val sOut = OutputSanitizer.redactSecrets(
                                        String(liveStdout.toByteArray(), StandardCharsets.UTF_8)
                                    )
                                    val sErr = OutputSanitizer.redactSecrets(
                                        String(liveStderr.toByteArray(), StandardCharsets.UTF_8)
                                    )
                                    buildLivePartialOutputText(workingDir.absolutePath, sOut, sErr)
                                } else null
                            }
                            if (snapshot != null) {
                                partialOutCallback.invoke(execId, snapshot)
                            }
                        }
                        if (System.currentTimeMillis() >= deadlineMs) {
                            break
                        }
                    }

                    if (!finished) {
                        destroyProcessTree(process)
                        val partialOut = runCatching { stdoutDeferred.await() }.getOrDefault("")
                        val partialErr = runCatching { stderrDeferred.await() }.getOrDefault("")
                        val safeOut = OutputSanitizer.redactSecrets(partialOut)
                        val safeErr = OutputSanitizer.redactSecrets(partialErr)
                        val formatted = buildOutputText(
                            exitCode = -1,
                            workDir = workingDir.absolutePath,
                            stdout = safeOut,
                            stderr = safeErr,
                            truncated = truncatedFlag.get(),
                            timedOutSeconds = timeoutSeconds
                        )
                        return@coroutineScope AgentToolResult(
                            toolName = name,
                            isSuccess = false,
                            summary = "Command timed out after ${timeoutSeconds}s",
                            outputText = formatted,
                            targetPath = workingDir.absolutePath,
                            errorMessage = "Command timed out after ${timeoutSeconds}s in '${workingDir.absolutePath}'."
                        )
                    }

                    val exitCode = process.exitValue()
                    val stdoutText = OutputSanitizer.redactSecrets(stdoutDeferred.await())
                    val stderrText = OutputSanitizer.redactSecrets(stderrDeferred.await())
                    val formatted = buildOutputText(
                        exitCode = exitCode,
                        workDir = workingDir.absolutePath,
                        stdout = stdoutText,
                        stderr = stderrText,
                        truncated = truncatedFlag.get(),
                        timedOutSeconds = null
                    )
                    AgentToolResult(
                        toolName = name,
                        isSuccess = exitCode == 0,
                        summary = if (exitCode == 0) "Exit 0: ${command.take(50)}" else "Exit $exitCode: ${command.take(50)}",
                        outputText = formatted,
                        targetPath = workingDir.absolutePath,
                        errorMessage = if (exitCode == 0) null else "Command exited with code $exitCode in '${workingDir.absolutePath}'."
                    )
                }
            } catch (ce: CancellationException) {
                process?.let { destroyProcessTree(it) }
                throw ce
            } catch (t: Throwable) {
                process?.let { destroyProcessTree(it) }
                val safeMsg = t.message?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                    ?: "Failed to execute shell command (${t::class.java.simpleName})."
                AgentToolResult(
                    toolName = name,
                    isSuccess = false,
                    summary = "Command error",
                    outputText = "",
                    targetPath = workingDir.absolutePath,
                    errorMessage = safeMsg
                )
            }
        }
    }

    private fun readBoundedStream(
        stream: InputStream,
        remainingBytes: java.util.concurrent.atomic.AtomicInteger,
        truncatedFlag: java.util.concurrent.atomic.AtomicBoolean,
        out: ByteArrayOutputStream,
        lock: Any
    ): String {
        val buf = ByteArray(4096)
        try {
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                while (true) {
                    val avail = remainingBytes.get()
                    if (avail <= 0) {
                        truncatedFlag.set(true)
                        break
                    }
                    val toWrite = minOf(read, avail)
                    if (remainingBytes.compareAndSet(avail, avail - toWrite)) {
                        synchronized(lock) {
                            out.write(buf, 0, toWrite)
                        }
                        if (toWrite < read) truncatedFlag.set(true)
                        break
                    }
                }
            }
        } catch (_: Throwable) {
            // Stream closed on process termination
        }
        return synchronized(lock) { String(out.toByteArray(), StandardCharsets.UTF_8) }
    }

    private fun buildLivePartialOutputText(
        workDir: String,
        stdout: String,
        stderr: String
    ): String = buildString {
        appendLine("Working Directory: $workDir")
        if (stdout.isNotBlank()) {
            appendLine("[stdout]")
            appendLine(stdout.trimEnd())
        }
        if (stderr.isNotBlank()) {
            appendLine("[stderr]")
            appendLine(stderr.trimEnd())
        }
    }.trim()

    private fun buildOutputText(
        exitCode: Int,
        workDir: String,
        stdout: String,
        stderr: String,
        truncated: Boolean,
        timedOutSeconds: Int?
    ): String = buildString {
        appendLine("Exit Code: $exitCode")
        appendLine("Working Directory: $workDir")
        if (timedOutSeconds != null) {
            appendLine("Status: Timed out after ${timedOutSeconds}s and terminated process tree.")
        }
        if (truncated) {
            appendLine("Note: Output exceeded 64 KB cap and was truncated.")
        }
        if (stdout.isNotBlank()) {
            appendLine("[stdout]")
            appendLine(stdout.trimEnd())
        }
        if (stderr.isNotBlank()) {
            appendLine("[stderr]")
            appendLine(stderr.trimEnd())
        }
        if (stdout.isBlank() && stderr.isBlank()) {
            appendLine("(no output)")
        }
    }.trim()
}

internal fun destroyProcessTree(process: Process) {
    val rootPid = extractUnixPid(process)
    if (rootPid != null && rootPid > 0) {
        val descendants = collectDescendantPids(rootPid)
        descendants.asReversed().forEach { pid ->
            killPidForce(pid)
        }
        killPidForce(rootPid)
    }
    runCatching { process.destroyForcibly() }
    runCatching { process.waitFor(250, TimeUnit.MILLISECONDS) }
}

private fun extractUnixPid(process: Process): Int? = runCatching {
    var cls: Class<*>? = process.javaClass
    while (cls != null) {
        val field = runCatching { cls.getDeclaredField("pid") }.getOrNull()
        if (field != null) {
            field.isAccessible = true
            val v = field.get(process)
            return@runCatching when (v) {
                is Number -> v.toInt()
                else -> null
            }
        }
        cls = cls.superclass
    }
    null
}.getOrNull()

internal fun parseProcStatParentPid(statContent: String): Pair<Int, Int>? {
    val closeParen = statContent.lastIndexOf(')')
    if (closeParen <= 0) return null
    val pid = statContent.substringBefore(' ').toIntOrNull() ?: return null
    val afterComm = statContent.substring(closeParen + 1).trim()
    val tokens = afterComm.split(Regex("""\s+"""))
    // tokens[0] = state, tokens[1] = ppid
    val ppid = tokens.getOrNull(1)?.toIntOrNull() ?: return null
    return pid to ppid
}

private fun collectDescendantPids(rootPid: Int): List<Int> {
    val procDir = File("/proc")
    if (!procDir.exists() || !procDir.isDirectory) return emptyList()
    val childrenByParent = HashMap<Int, MutableList<Int>>()
    val entries = procDir.listFiles() ?: return emptyList()
    for (entry in entries) {
        val pid = entry.name.toIntOrNull() ?: continue
        if (!entry.isDirectory) continue
        val statFile = File(entry, "stat")
        val content = runCatching { if (statFile.canRead()) statFile.readText() else null }.getOrNull() ?: continue
        val parsed = parseProcStatParentPid(content) ?: continue
        childrenByParent.getOrPut(parsed.second) { mutableListOf() }.add(parsed.first)
    }
    val ordered = mutableListOf<Int>()
    val visited = hashSetOf(rootPid)
    val queue = ArrayDeque<Int>()
    queue.add(rootPid)
    while (queue.isNotEmpty()) {
        val current = queue.removeFirst()
        val children = childrenByParent[current].orEmpty()
        for (child in children) {
            if (visited.add(child)) {
                ordered.add(child)
                queue.add(child)
            }
        }
    }
    return ordered
}

private fun killPidForce(pid: Int) {
    val sentViaAndroid = runCatching {
        val processClass = Class.forName("android.os.Process")
        val sendSignal = processClass.getMethod("sendSignal", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        sendSignal.invoke(null, pid, 9)
        true
    }.getOrDefault(false)
    if (!sentViaAndroid) {
        runCatching {
            val killBin = if (File("/system/bin/kill").exists()) "/system/bin/kill" else "kill"
            ProcessBuilder(killBin, "-9", pid.toString()).start().waitFor(200, TimeUnit.MILLISECONDS)
        }
    }
}
