package com.atoncode.app.core.agent

import com.atoncode.app.core.termux.TermuxOutputProcessor
import com.atoncode.app.domain.model.AgentMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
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

private class RunCommandTool : AgentTool {
    companion object {
        private const val MAX_CAPTURE_BYTES = 64 * 1024
        private const val POLL_INTERVAL_MS = 40L
    }

    override val name = "run_command"
    override val description = "Run a non-interactive shell command inside the active local project workspace directory and capture bounded stdout/stderr."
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
        if (displayPath.startsWith("content://", ignoreCase = true)) {
            return AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "SAF folder cannot execute local shell",
                outputText = "",
                errorMessage = "This project uses a Storage Access Framework (content://) folder and does not expose a direct filesystem path for run_command. Create an app-managed workspace project or use native file tools."
            )
        }

        val projectRoot = runCatching { File(displayPath).canonicalFile }.getOrElse { err ->
            return AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "Invalid project path",
                outputText = "",
                errorMessage = err.message ?: "Unable to resolve project directory."
            )
        }
        if (!projectRoot.exists() || !projectRoot.isDirectory) {
            return AgentToolResult(
                toolName = name,
                isSuccess = false,
                summary = "Project folder missing",
                outputText = "",
                errorMessage = "Active project folder does not exist: ${projectRoot.absolutePath}"
            )
        }

        val requestedSubdir = args.str("workingDirectory")?.trim().orEmpty()
        val workingDir = if (requestedSubdir.isEmpty() || requestedSubdir == ".") {
            projectRoot
        } else {
            if (requestedSubdir.startsWith("/") || requestedSubdir.startsWith("\\")) {
                return AgentToolResult(
                    toolName = name,
                    isSuccess = false,
                    summary = "Unsafe workingDirectory",
                    outputText = "",
                    errorMessage = "workingDirectory must be a relative path inside the active project root."
                )
            }
            val candidate = runCatching { File(projectRoot, requestedSubdir).canonicalFile }.getOrNull()
                ?: return AgentToolResult(name, false, "Invalid workingDirectory", "", errorMessage = "Invalid workingDirectory '$requestedSubdir'.")
            val insideProject = candidate.path == projectRoot.path ||
                candidate.path.startsWith(projectRoot.path + File.separator)
            if (!insideProject) {
                return AgentToolResult(
                    toolName = name,
                    isSuccess = false,
                    summary = "workingDirectory escaped project root",
                    outputText = "",
                    errorMessage = "workingDirectory '$requestedSubdir' resolves outside the active project folder."
                )
            }
            if (!candidate.exists() || !candidate.isDirectory) {
                return AgentToolResult(
                    toolName = name,
                    isSuccess = false,
                    summary = "Subdirectory not found",
                    outputText = "",
                    errorMessage = "Subdirectory '$requestedSubdir' does not exist inside the project."
                )
            }
            candidate
        }

        val timeoutSeconds = ((args["timeoutSeconds"] as? JsonPrimitive)?.intOrNull
            ?: context.commandTimeoutSeconds).coerceIn(5, 300)

        return withContext(Dispatchers.IO) {
            var process: Process? = null
            try {
                val shellBin = if (File("/system/bin/sh").exists()) "/system/bin/sh" else "/bin/sh"
                val pb = ProcessBuilder(shellBin, "-c", command)
                    .directory(workingDir)
                process = pb.start()
                runCatching { process.outputStream.close() }

                val remainingBytes = java.util.concurrent.atomic.AtomicInteger(MAX_CAPTURE_BYTES)
                val truncatedFlag = java.util.concurrent.atomic.AtomicBoolean(false)

                coroutineScope {
                    val stdoutDeferred = async(Dispatchers.IO) {
                        readBoundedStream(process.inputStream, remainingBytes, truncatedFlag)
                    }
                    val stderrDeferred = async(Dispatchers.IO) {
                        readBoundedStream(process.errorStream, remainingBytes, truncatedFlag)
                    }

                    val deadlineMs = System.currentTimeMillis() + (timeoutSeconds * 1000L)
                    var finished = false
                    while (!finished) {
                        currentCoroutineContext().ensureActive()
                        if (process.waitFor(POLL_INTERVAL_MS, TimeUnit.MILLISECONDS)) {
                            finished = true
                            break
                        }
                        if (System.currentTimeMillis() >= deadlineMs) {
                            break
                        }
                    }

                    if (!finished) {
                        destroyProcessTree(process)
                        val partialOut = runCatching { stdoutDeferred.await() }.getOrDefault("")
                        val partialErr = runCatching { stderrDeferred.await() }.getOrDefault("")
                        val safeOut = TermuxOutputProcessor.redactSecrets(partialOut)
                        val safeErr = TermuxOutputProcessor.redactSecrets(partialErr)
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
                            errorMessage = "Command timed out after ${timeoutSeconds}s."
                        )
                    }

                    val exitCode = process.exitValue()
                    val stdoutText = TermuxOutputProcessor.redactSecrets(stdoutDeferred.await())
                    val stderrText = TermuxOutputProcessor.redactSecrets(stderrDeferred.await())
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
                        errorMessage = if (exitCode == 0) null else "Command exited with code $exitCode."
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
        truncatedFlag: java.util.concurrent.atomic.AtomicBoolean
    ): String {
        val out = ByteArrayOutputStream()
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
                        out.write(buf, 0, toWrite)
                        if (toWrite < read) truncatedFlag.set(true)
                        break
                    }
                }
            }
        } catch (_: Throwable) {
            // Stream closed on process termination
        }
        return String(out.toByteArray(), StandardCharsets.UTF_8)
    }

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
