package com.atoncode.app.core.terminal

import com.atoncode.app.core.command.ShellCommandParser
import com.atoncode.app.core.command.TerminalSecretRedactor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Real Android / POSIX shell execution backend built on [ProcessBuilder].
 * - Discovers available shell and tools honestly without fabricating availability.
 * - Scrubs sensitive environment variables before spawning child processes.
 * - Streams stdout and stderr in real time, supports stdin, timeouts, and full cleanup.
 */
class AndroidShellBackend(
    private val customSearchPaths: List<String> = emptyList()
) : TerminalBackend {

    override val backendName: String = "Android POSIX ProcessBuilder"
    override val supportsPersistentShellState: Boolean = false

    private class JvmProcessHandle(
        private val process: Process
    ) : TerminalProcessHandle {
        override val handleId: String = UUID.randomUUID().toString()
        private val writer = BufferedWriter(OutputStreamWriter(process.outputStream, StandardCharsets.UTF_8))

        override fun isAlive(): Boolean = process.isAlive

        @Synchronized
        override fun writeStdin(input: String): Boolean {
            if (!process.isAlive) return false
            return try {
                if (input == "\u0004") {
                    writer.close()
                    return true
                }
                writer.write(input)
                val isControlOnly = input.length == 1 && input[0].code < 32 && input != "\n" && input != "\r"
                if (!isControlOnly && !input.endsWith("\n")) {
                    writer.newLine()
                }
                writer.flush()
                true
            } catch (_: IOException) {
                false
            }
        }

        @Synchronized
        override fun closeStdin() {
            runCatching { writer.close() }
            runCatching { process.outputStream.close() }
        }

        override fun terminate(graceMs: Long) {
            runCatching { closeStdin() }
            if (process.isAlive) {
                runCatching { process.destroy() }
                runCatching { process.waitFor(graceMs, TimeUnit.MILLISECONDS) }
            }
            if (process.isAlive) {
                runCatching { process.destroyForcibly() }
                runCatching { process.waitFor(200, TimeUnit.MILLISECONDS) }
            }
        }
    }

    override suspend fun detectEnvironment(
        workingDir: File,
        appFilesDir: File,
        appCacheDir: File
    ): TerminalEnvironmentInfo = withContext(Dispatchers.IO) {
        val searchDirs = buildSearchDirectories(appFilesDir)
        val shellFile = findShellExecutable(searchDirs)
        val shellVersion = if (shellFile != null) probeShellVersion(shellFile) else null

        val commonUtilityNames = listOf(
            "ls", "cat", "head", "tail", "grep", "find", "mkdir", "cp", "mv",
            "rm", "touch", "pwd", "echo", "whoami", "wc", "sort", "diff", "sed", "awk", "toybox"
        )
        val utilities = commonUtilityNames.map { name ->
            val exe = findExecutable(name, searchDirs)
            if (exe != null) {
                DetectedExecutable(name = name, path = exe.absolutePath, isAvailable = true)
            } else {
                // On Android many coreutils are applets inside toybox
                val toybox = findExecutable("toybox", searchDirs)
                if (toybox != null && name != "toybox") {
                    DetectedExecutable(
                        name = name,
                        path = "${toybox.absolutePath} ($name)",
                        isAvailable = checkToyboxApplet(toybox, name),
                        notes = "Toybox applet check"
                    )
                } else {
                    DetectedExecutable(name = name, isAvailable = false, notes = "Not found in PATH")
                }
            }
        }

        val devToolCandidates = listOf(
            "git" to listOf("--version"),
            "python3" to listOf("--version"),
            "python" to listOf("--version"),
            "java" to listOf("-version"),
            "gradle" to listOf("--version"),
            "node" to listOf("--version"),
            "kotlinc" to listOf("-version")
        )

        val devTools = devToolCandidates.map { (name, verArgs) ->
            val exe = findExecutable(name, searchDirs)
            if (exe != null) {
                val version = probeToolVersion(exe, verArgs)
                DetectedExecutable(
                    name = name,
                    path = exe.absolutePath,
                    isAvailable = true,
                    version = version,
                    notes = if (version == null) "Executable present (version probe returned no output)" else ""
                )
            } else {
                DetectedExecutable(
                    name = name,
                    isAvailable = false,
                    notes = "Not installed or not executable in Android app sandbox"
                )
            }
        }

        val uidInfo = runCatching {
            val user = System.getProperty("user.name")?.takeIf { it.isNotBlank() } ?: "app"
            "Sandbox user: $user (non-root Android application UID)"
        }.getOrDefault("Non-root Android application UID")

        val limitations = listOf(
            "Commands execute within ATON CODE's unprivileged Android application UID sandbox; root access is unavailable.",
            "Each command runs as an isolated single-process execution (no persistent background shell daemon; working directory changes are tracked by ATON CODE).",
            "Android Storage Access Framework (content://) folders cannot always be passed as POSIX paths to child binaries unless backed by a readable filesystem directory.",
            "Tools like git, python, node, java, gradle, or kotlinc are only available if actually present and executable on this device."
        )

        TerminalEnvironmentInfo(
            shellPath = shellFile?.absolutePath,
            shellName = shellFile?.name ?: "unavailable",
            shellVersion = shellVersion,
            isShellAvailable = shellFile != null,
            currentWorkingDirectory = workingDir.absolutePath,
            defaultWorkspaceDirectory = File(appFilesDir, "terminal_workspace").absolutePath,
            appFilesDirectory = appFilesDir.absolutePath,
            appCacheDirectory = appCacheDir.absolutePath,
            androidUidSummary = uidInfo,
            utilities = utilities,
            devTools = devTools,
            limitations = limitations
        )
    }

    override suspend fun execute(
        command: TerminalCommand,
        validatedWorkingDir: File,
        onHandleCreated: (TerminalProcessHandle) -> Unit,
        onEvent: suspend (TerminalEvent) -> Unit
    ): TerminalBackendOutcome = withContext(Dispatchers.IO) {
        val searchDirs = buildSearchDirectories(validatedWorkingDir)
        val shellFile = findShellExecutable(searchDirs)
            ?: return@withContext TerminalBackendOutcome(
                exitCode = null,
                unavailableExecutable = true,
                errorMessage = "No Android-compatible POSIX shell executable (/system/bin/sh or /bin/sh) is available on this device."
            )

        val parsed = ShellCommandParser.parse(command.rawCommand)
        if (parsed.parseError != null) {
            return@withContext TerminalBackendOutcome(
                errorMessage = parsed.parseError
            )
        }

        val pb = ProcessBuilder(shellFile.absolutePath, "-c", command.rawCommand)
        pb.directory(validatedWorkingDir)
        pb.redirectErrorStream(false)
        sanitizeEnvironment(pb.environment(), validatedWorkingDir, command.environmentOverrides)

        val startedAt = System.currentTimeMillis()
        val process: Process = try {
            pb.start()
        } catch (e: IOException) {
            val msg = "Failed to launch shell process: ${e.message ?: "executable unavailable or permission denied"}"
            onEvent(TerminalEvent.ProcessFailed(command.terminalSessionId, command.id, msg))
            return@withContext TerminalBackendOutcome(
                unavailableExecutable = true,
                errorMessage = msg
            )
        } catch (se: SecurityException) {
            val msg = "Process execution blocked by OS security policy: ${se.message}"
            onEvent(TerminalEvent.ProcessFailed(command.terminalSessionId, command.id, msg))
            return@withContext TerminalBackendOutcome(errorMessage = msg)
        }

        val handle = JvmProcessHandle(process)
        onHandleCreated(handle)
        onEvent(
            TerminalEvent.ProcessStarted(
                terminalSessionId = command.terminalSessionId,
                commandId = command.id,
                commandText = TerminalSecretRedactor.redact(command.rawCommand),
                workingDirectory = validatedWorkingDir.absolutePath,
                timestamp = startedAt
            )
        )

        var timedOut = false
        var wasCancelled = false

        try {
            coroutineScope {
                val stdoutJob = async(Dispatchers.IO) {
                    readStreamLines(
                        reader = BufferedReader(InputStreamReader(process.inputStream, StandardCharsets.UTF_8))
                    ) { line ->
                        onEvent(TerminalEvent.StdoutChunk(command.terminalSessionId, command.id, line))
                    }
                }
                val stderrJob = async(Dispatchers.IO) {
                    readStreamLines(
                        reader = BufferedReader(InputStreamReader(process.errorStream, StandardCharsets.UTF_8))
                    ) { line ->
                        onEvent(TerminalEvent.StderrChunk(command.terminalSessionId, command.id, line))
                    }
                }
                val timeoutJob: Job = launch {
                    delay(command.timeoutMs)
                    if (process.isAlive) {
                        timedOut = true
                        onEvent(TerminalEvent.TimedOut(command.terminalSessionId, command.id, command.timeoutMs))
                        handle.terminate()
                    }
                }

                val exitCode = try {
                    process.waitFor()
                } finally {
                    timeoutJob.cancel()
                }

                stdoutJob.await()
                stderrJob.await()

                val duration = System.currentTimeMillis() - startedAt
                if (timedOut) {
                    TerminalBackendOutcome(
                        exitCode = exitCode,
                        timedOut = true,
                        errorMessage = "Command timed out after ${command.timeoutMs / 1000}s."
                    )
                } else {
                    onEvent(TerminalEvent.ProcessExited(command.terminalSessionId, command.id, exitCode, duration))
                    TerminalBackendOutcome(
                        exitCode = exitCode,
                        unavailableExecutable = exitCode == 127
                    )
                }
            }
        } catch (ce: CancellationException) {
            wasCancelled = true
            handle.terminate()
            throw ce
        } catch (t: Throwable) {
            handle.terminate()
            val msg = "Process error: ${t.message ?: "unexpected termination"}"
            onEvent(TerminalEvent.ProcessFailed(command.terminalSessionId, command.id, msg))
            TerminalBackendOutcome(errorMessage = msg)
        } finally {
            if (!wasCancelled && process.isAlive) {
                handle.terminate()
            }
            runCatching { process.inputStream.close() }
            runCatching { process.errorStream.close() }
            runCatching { process.outputStream.close() }
        }
    }

    private suspend fun readStreamLines(
        reader: BufferedReader,
        onLine: suspend (String) -> Unit
    ) {
        try {
            reader.use { br ->
                while (true) {
                    val line = br.readLine() ?: break
                    onLine(line)
                }
            }
        } catch (_: IOException) {
            // Broken pipe or closed stream when process stops/terminates
        }
    }

    private fun buildSearchDirectories(baseDir: File): List<File> {
        val pathEnv = System.getenv("PATH").orEmpty()
            .split(File.pathSeparatorChar)
            .filter { it.isNotBlank() }
        val defaults = listOf(
            "/system/bin",
            "/system/xbin",
            "/vendor/bin",
            "/bin",
            "/usr/bin",
            "/usr/local/bin",
            File(baseDir, "bin").absolutePath
        )
        return (customSearchPaths + pathEnv + defaults)
            .distinct()
            .map(::File)
            .filter { it.exists() && it.isDirectory }
    }

    private fun findShellExecutable(searchDirs: List<File>): File? {
        val candidates = listOf(
            "/system/bin/sh",
            "/bin/sh",
            "/system/bin/mksh",
            "/usr/bin/sh"
        )
        for (path in candidates) {
            val f = File(path)
            if (f.exists() && f.isFile && f.canExecute()) return f
        }
        return findExecutable("sh", searchDirs) ?: findExecutable("mksh", searchDirs)
    }

    private fun findExecutable(name: String, searchDirs: List<File>): File? {
        for (dir in searchDirs) {
            val f = File(dir, name)
            if (f.exists() && f.isFile && f.canExecute()) return f
        }
        return null
    }

    private fun checkToyboxApplet(toybox: File, applet: String): Boolean {
        return runCatching {
            val p = ProcessBuilder(toybox.absolutePath, "--list").redirectErrorStream(true).start()
            val finished = p.waitFor(1200, TimeUnit.MILLISECONDS)
            if (!finished) {
                p.destroyForcibly()
                return@runCatching false
            }
            val output = p.inputStream.bufferedReader().readText()
            output.lineSequence().any { it.trim() == applet }
        }.getOrDefault(false)
    }

    private fun probeShellVersion(shellFile: File): String? {
        val ksh = runCatching {
            val p = ProcessBuilder(shellFile.absolutePath, "-c", "echo \${KSH_VERSION:-}").redirectErrorStream(true).start()
            if (p.waitFor(1200, TimeUnit.MILLISECONDS)) {
                p.inputStream.bufferedReader().readText().trim().takeIf { it.isNotBlank() }
            } else {
                p.destroyForcibly()
                null
            }
        }.getOrNull()
        if (ksh != null) return ksh

        return probeToolVersion(shellFile, listOf("--version"))
    }

    private fun probeToolVersion(exe: File, args: List<String>): String? {
        return runCatching {
            val p = ProcessBuilder(listOf(exe.absolutePath) + args)
                .redirectErrorStream(true)
                .start()
            val ok = p.waitFor(1500, TimeUnit.MILLISECONDS)
            if (!ok) {
                p.destroyForcibly()
                return@runCatching null
            }
            p.inputStream.bufferedReader().readLines()
                .firstOrNull { it.isNotBlank() }
                ?.trim()
                ?.take(120)
        }.getOrNull()
    }

    private fun sanitizeEnvironment(
        env: MutableMap<String, String>,
        workingDir: File,
        sessionOverrides: Map<String, String> = emptyMap()
    ) {
        val sensitiveKeyNeedles = listOf("KEY", "SECRET", "TOKEN", "PASSWORD", "PASSWD", "AUTH", "CREDENTIAL", "GEMINI", "OPENAI", "ANTHROPIC")
        val keysToRemove = env.keys.filter { key ->
            val upper = key.uppercase()
            sensitiveKeyNeedles.any { upper.contains(it) }
        }
        keysToRemove.forEach { env.remove(it) }
        env["TERM"] = "xterm-256color"
        env["HOME"] = workingDir.absolutePath
        env["PWD"] = workingDir.absolutePath
        val tmp = File(workingDir, ".aton_tmp")
        if (!tmp.exists()) runCatching { tmp.mkdirs() }
        if (tmp.exists() && tmp.isDirectory) {
            env["TMPDIR"] = tmp.absolutePath
        }
        sessionOverrides.forEach { (k, v) ->
            val upper = k.uppercase()
            if (sensitiveKeyNeedles.none { upper.contains(it) }) {
                env[k] = v
            }
        }
    }
}
