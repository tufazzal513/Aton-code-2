package com.atoncode.app.core.terminal

import com.atoncode.app.core.linux.BindMount
import com.atoncode.app.core.linux.LinuxBootstrap
import com.atoncode.app.core.linux.LinuxEnvironmentManager
import com.atoncode.app.core.linux.ProotCommandBuilder
import kotlinx.coroutines.CancellationException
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
 * Runs commands inside the bundled Debian rootfs through PRoot.
 *
 * Why this exists rather than reusing [AndroidShellBackend]: Android's toybox
 * gives `ls`, `grep` and `sed`, but no `apt`, `git`, `python3`, `node` or a
 * compiler. A real Debian userland gives the agent every tool it expects.
 *
 * How it stays legal on `targetSdk 36`: PRoot itself is executed from
 * `nativeLibraryDir` (the one location Android still allows), and it loads
 * guest binaries through its own loader stub via `mmap(PROT_EXEC)` instead of
 * `execve()`. The kernel never sees an exec of a file in app storage.
 *
 * Falls back to [fallback] whenever the guest is not installed, when PRoot is
 * missing from the build, or when the environment cannot start — so the app
 * keeps working (with toybox) instead of showing an empty terminal.
 */
class ProotTerminalBackend(
    private val environmentManager: LinuxEnvironmentManager,
    private val fallback: TerminalBackend = AndroidShellBackend()
) : TerminalBackend {

    override val backendName: String = "Linux (PRoot/Debian)"
    override val supportsPersistentShellState: Boolean = true

    private class GuestProcessHandle(private val process: Process) : TerminalProcessHandle {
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
                if (!isControlOnly && !input.endsWith("\n")) writer.newLine()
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

    private fun canUseGuest(): Boolean {
        val paths = environmentManager.paths
        return ProotCommandBuilder.runtimeIsUsable(paths) && environmentManager.isInstalled()
    }

    override suspend fun detectEnvironment(
        workingDir: File,
        appFilesDir: File,
        appCacheDir: File
    ): TerminalEnvironmentInfo = withContext(Dispatchers.IO) {
        if (!canUseGuest()) {
            return@withContext fallback.detectEnvironment(workingDir, appFilesDir, appCacheDir)
        }

        val paths = environmentManager.paths
        val runner = environmentManager.runner()

        val probe = runner.run(
            command = buildString {
                appendLine("echo SHELL_PATH=$(command -v bash || echo /bin/bash)")
                appendLine("echo OS_NAME=$(. /etc/os-release 2>/dev/null && echo \"\$PRETTY_NAME\")")
                appendLine("echo BASH_VER=\$(bash --version 2>/dev/null | head -1)")
                listOf("ls", "cat", "grep", "find", "sed", "awk", "tar", "git", "python3", "pip3",
                    "node", "npm", "gcc", "make", "curl", "wget", "apt-get", "dpkg")
                    .forEach { tool ->
                        appendLine("if command -v $tool >/dev/null 2>&1; then echo TOOL:$tool=\$(command -v $tool); fi")
                    }
            },
            guestWorkingDir = "/",
            timeoutMs = 45_000L
        )

        val output = probe.stdout
        fun value(key: String): String? =
            output.lineSequence().firstOrNull { it.startsWith("$key=") }?.substringAfter('=')?.trim()
                ?.takeIf { it.isNotBlank() && it != "$key=" }

        val foundTools = output.lineSequence()
            .filter { it.startsWith("TOOL:") }
            .associate { line ->
                val body = line.removePrefix("TOOL:")
                val idx = body.indexOf('=')
                if (idx <= 0) body to "" else body.substring(0, idx) to body.substring(idx + 1)
            }

        val utilities = listOf(
            "ls", "cat", "head", "tail", "grep", "find", "mkdir", "cp", "mv",
            "rm", "touch", "pwd", "echo", "wc", "sort", "diff", "sed", "awk", "tar"
        ).map { name ->
            val path = foundTools[name]
            DetectedExecutable(name = name, path = path, isAvailable = path != null)
        }

        val devTools = listOf(
            "git" to "--version",
            "python3" to "--version",
            "node" to "--version",
            "gcc" to "--version",
            "make" to "--version",
            "curl" to "--version",
            "apt-get" to "--version"
        ).map { (name, _) ->
            val path = foundTools[name]
            DetectedExecutable(
                name = name,
                path = path,
                isAvailable = path != null,
                notes = if (path == null) "Install with: apt-get install $name" else ""
            )
        }

        TerminalEnvironmentInfo(
            shellPath = value("SHELL_PATH") ?: "/bin/bash",
            shellName = (value("OS_NAME") ?: "Debian") + " (PRoot, in-app)",
            shellVersion = value("BASH_VER") ?: value("OS_NAME"),
            isShellAvailable = probe.isSuccess,
            currentWorkingDirectory = "/root",
            defaultWorkspaceDirectory = "/root",
            appFilesDirectory = paths.rootfsDir.absolutePath,
            appCacheDirectory = paths.tmpDir.absolutePath,
            androidUidSummary = "PRoot user-space emulation of uid 0 inside a Debian rootfs " +
                "(the app itself remains an unprivileged Android UID)",
            utilities = utilities,
            devTools = devTools,
            limitations = listOf(
                "This is a Debian userland running under PRoot, not a virtual machine: binary emulation " +
                    "is the host CPU's own ABI (${architectureSummary()}), so it is native speed minus " +
                    "PRoot's syscall interception (typically 2-10x slower than bare metal).",
                "There is no real root: uid 0 inside the guest is emulated by PRoot. Kernel modules, " +
                    "mounting, and ring-0 operations are unavailable.",
                "Android blocks raw fork() for app processes, so tools that fork directly (some BusyBox " +
                    "applets) may fail; glibc programs use clone and work normally.",
                "Android's app-private storage forbids exec of uploaded binaries. Scripts and " +
                    "interpreted languages work; running a compiled binary you copied in may not."
            )
        )
    }

    private fun architectureSummary(): String = runCatching {
        android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
    }.getOrDefault("unknown")

    override suspend fun execute(
        command: TerminalCommand,
        validatedWorkingDir: File,
        onHandleCreated: (TerminalProcessHandle) -> Unit,
        onEvent: suspend (TerminalEvent) -> Unit
    ): TerminalBackendOutcome {
        if (!canUseGuest()) {
            // Be explicit about why the fallback is used instead of silently
            // degrading — otherwise the user sees toybox output and cannot
            // tell why `apt` is suddenly missing.
            val reason = when {
                ProotCommandBuilder.missingRuntimeComponents(environmentManager.paths).isNotEmpty() ->
                    "PRoot runtime missing from this build (" +
                        ProotCommandBuilder.missingRuntimeComponents(environmentManager.paths)
                            .joinToString(", ") + ")"
                !environmentManager.isInstalled() -> "Linux environment is not installed yet"
                else -> "Linux environment is unavailable"
            }
            onEvent(
                TerminalEvent.StderrChunk(
                    command.terminalSessionId,
                    command.id,
                    "[ATON] $reason — running this command with Android's built-in shell instead."
                )
            )
            return fallback.execute(command, validatedWorkingDir, onHandleCreated, onEvent)
        }

        val paths = environmentManager.paths
        val parsed = ShellCommandParser.parse(command.rawCommand)
        if (parsed.parseError != null) {
            return TerminalBackendOutcome(errorMessage = parsed.parseError)
        }

        // Map the validated host directory into the guest. Project folders live
        // in shared storage, which the guest cannot see unless it is bound in.
        val bindGuestPath = "/workspace"
        val binds = mutableListOf<BindMount>()
        val hostWorkDir = validatedWorkingDir
        // `-w /workspace` must only be used when that bind actually exists;
        // PRoot aborts with "chdir: No such file or directory" otherwise.
        val workspaceBound = hostWorkDir.exists() && hostWorkDir.isDirectory
        if (workspaceBound) {
            binds += BindMount(hostWorkDir.absolutePath, bindGuestPath)
        } else {
            binds += BindMount(paths.guestRoot.absolutePath, "/root")
        }

        val guestEnv = LinuxBootstrapEnvironment.merge(
            base = LinuxBootstrap.tlsEnvironment(paths),
            overrides = command.environmentOverrides
        )

        val invocation = ProotCommandBuilder.build(
            paths = paths,
            command = command.rawCommand,
            binds = binds,
            env = guestEnv,
            guestWorkingDir = if (hostWorkDir.exists()) bindGuestPath else "/root"
        )

        val startedAt = System.currentTimeMillis()
        val process: Process = try {
            ProcessBuilder(invocation.argv)
                .directory(invocation.workingDir)
                .redirectErrorStream(false)
                .apply {
                    environment().clear()
                    environment().putAll(invocation.environment)
                }
                .start()
        } catch (e: IOException) {
            val msg = "Failed to start PRoot: ${e.message ?: "unavailable or permission denied"}"
            onEvent(TerminalEvent.ProcessFailed(command.terminalSessionId, command.id, msg))
            return TerminalBackendOutcome(unavailableExecutable = true, errorMessage = msg)
        } catch (se: SecurityException) {
            val msg = "Starting the Linux environment was blocked by OS security policy: ${se.message}"
            onEvent(TerminalEvent.ProcessFailed(command.terminalSessionId, command.id, msg))
            return TerminalBackendOutcome(errorMessage = msg)
        }

        val handle = GuestProcessHandle(process)
        onHandleCreated(handle)
        onEvent(
            TerminalEvent.ProcessStarted(
                terminalSessionId = command.terminalSessionId,
                commandId = command.id,
                commandText = TerminalSecretRedactor.redact(command.rawCommand),
                workingDirectory = invocation.argv.firstOrNull { it == "/workspace" }
                    ?: validatedWorkingDir.absolutePath,
                timestamp = startedAt
            )
        )

        var timedOut = false
        var wasCancelled = false
        // This is the last expression of the function, so it has to be
        // returned explicitly. Written as a bare statement it compiled to
        // Unit, and the declared TerminalBackendOutcome return type then had
        // no value to give back on any path that reached here.
        return try {
            coroutineScope {
                val stdoutJob = async(Dispatchers.IO) {
                    readLines(process.inputStream.bufferedReader(StandardCharsets.UTF_8)) { line ->
                        onEvent(TerminalEvent.StdoutChunk(command.terminalSessionId, command.id, line))
                    }
                }
                val stderrJob = async(Dispatchers.IO) {
                    readLines(process.errorStream.bufferedReader(StandardCharsets.UTF_8)) { line ->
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
                    return@coroutineScope TerminalBackendOutcome(
                        exitCode = exitCode,
                        timedOut = true,
                        errorMessage = "Command timed out after ${command.timeoutMs / 1000}s."
                    )
                }
                onEvent(TerminalEvent.ProcessExited(command.terminalSessionId, command.id, exitCode, duration))
                TerminalBackendOutcome(exitCode = exitCode, unavailableExecutable = exitCode == 127)
            }
        } catch (ce: CancellationException) {
            wasCancelled = true
            handle.terminate()
            throw ce
        } catch (t: Throwable) {
            handle.terminate()
            val msg = "Linux process error: ${t.message ?: "unexpected termination"}"
            onEvent(TerminalEvent.ProcessFailed(command.terminalSessionId, command.id, msg))
            TerminalBackendOutcome(errorMessage = msg)
        } finally {
            if (!wasCancelled && process.isAlive) handle.terminate()
            runCatching { process.inputStream.close() }
            runCatching { process.errorStream.close() }
            runCatching { process.outputStream.close() }
        }
    }

    private suspend fun readLines(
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
            // Broken pipe when the process is terminated.
        }
    }
}

/** Small helpers that keep [ProotTerminalBackend] readable. */
internal object LinuxBootstrapEnvironment {
    fun merge(base: Map<String, String>, overrides: Map<String, String>): Map<String, String> {
        val sensitiveKeyNeedles = listOf(
            "KEY", "SECRET", "TOKEN", "PASSWORD", "PASSWD", "AUTH", "CREDENTIAL",
            "GEMINI", "OPENAI", "ANTHROPIC"
        )
        val filtered = overrides.filterKeys { key ->
            val upper = key.uppercase()
            sensitiveKeyNeedles.none { upper.contains(it) }
        }
        return base + filtered
    }
}
