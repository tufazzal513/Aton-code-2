package com.atoncode.app.core.shell

import com.atoncode.app.core.terminal.DetectedExecutable
import com.atoncode.app.core.terminal.TerminalBackend
import com.atoncode.app.core.terminal.TerminalBackendOutcome
import com.atoncode.app.core.terminal.TerminalCommand
import com.atoncode.app.core.terminal.TerminalEnvironmentInfo
import com.atoncode.app.core.terminal.TerminalEvent
import com.atoncode.app.core.terminal.TerminalProcessHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * The app's terminal, running on the native Termux pty instead of PRoot.
 *
 * PRoot is still supported — this class is just the other implementation of
 * [TerminalBackend], selected when a relocated Termux prefix is installed and
 * `libtermux.so` is present. It has no `ptrace` and no root: `libtermux.so`
 * opens `/dev/ptmx`, forks, and `execvp`s `$PREFIX/bin/bash` (see the upstream
 * `termux.c`). That is why `targetSdk` must stay at 28 — Android 10+ only lets an
 * app `execve()` its own data files in the `untrusted_app_27` SELinux domain.
 *
 * ## One bash, kept alive
 *
 * A fresh `ProcessBuilder` per command is fine for one-shots but throws away the
 * shell's state. This backend runs one long-lived `bash` per UI session and
 * feeds it commands, so `cd`, `export`, aliases and `apt-get`'s interactive
 * prompts all behave as a developer expects.
 *
 * ## How a command's result is read back
 *
 * `bash` is interactive, so its `stdin` is a tty and the line discipline echoes
 * every byte written to it. Reading "raw bytes since I wrote the command" would
 * therefore return the command twice. Instead each command is wrapped by
 * [ShellSessionCommands.envWrap], which prints a begin marker, the command's
 * output, then a breadcrumb carrying `<exit>:<pwd>`. [ShellSessionCommands.extractOutput]
 * takes the text strictly between the markers, which excludes both the echo and
 * the prompt. A [TerminalProcessHandle] is published so Ctrl-C from the UI
 * reaches the foreground job.
 */
class NativePtyTerminalBackend(
    private val prefixManager: PrefixManager,
    private val nativeLibDirPath: String? = null
) : TerminalBackend {

    override val backendName: String = "ATON native pty (Termux)"

    /**
     * State lives in a real shell, so this is true — up to the moment the child
     * dies. The engine still spawns one `execute()` per command; what persists is
     * the shell underneath.
     */
    override val supportsPersistentShellState: Boolean = true

    /** One interactive shell per terminal session. */
    private val sessions = ConcurrentHashMap<String, PtyShell>()

    private val layout get() = prefixManager.layout

    // ------------------------------------------------------------------ backend

    override suspend fun detectEnvironment(
        workingDir: File,
        appFilesDir: File,
        appCacheDir: File
    ): TerminalEnvironmentInfo = withContext(Dispatchers.IO) {
        val bash = layout.bash
        val shellAvailable = bash.isFile && bash.canExecute()
        val version = if (shellAvailable) probeVersion(bash) else null
        val hasLibtermux = nativeLibDirPath
            ?.let { File(it, "libtermux.so").isFile }
            ?: false

        val utilities = listOf(
            "bash", "sh", "ls", "cat", "grep", "find", "sed", "awk",
            "mkdir", "cp", "mv", "rm", "touch", "pwd", "echo", "env"
        ).map { name ->
            val file = File(layout.binDir, name)
            DetectedExecutable(
                name = name,
                path = file.takeIf { it.isFile }?.absolutePath,
                isAvailable = file.isFile && file.canExecute()
            )
        }
        val devTools = listOf(
            "git" to listOf("--version"),
            "python3" to listOf("--version"),
            "apt-get" to listOf("--version"),
            "clang" to listOf("--version"),
            "node" to listOf("--version")
        ).map { (name, args) ->
            val file = File(layout.binDir, name)
            val available = file.isFile && file.canExecute()
            DetectedExecutable(
                name = name,
                path = file.takeIf { it.isFile }?.absolutePath,
                isAvailable = available,
                version = if (available) probeVersion(file, args) else null,
                notes = if (available) "" else "Not installed in the Termux prefix"
            )
        }

        TerminalEnvironmentInfo(
            shellPath = bash.takeIf { shellAvailable }?.absolutePath,
            shellName = if (shellAvailable) "bash (Termux prefix)" else "unavailable",
            shellVersion = version,
            isShellAvailable = shellAvailable,
            currentWorkingDirectory = workingDir.absolutePath,
            defaultWorkspaceDirectory = layout.homeDir.absolutePath,
            appFilesDirectory = appFilesDir.absolutePath,
            appCacheDirectory = appCacheDir.absolutePath,
            androidUidSummary = "Unprivileged Android UID; the Termux prefix runs without PRoot or root.",
            utilities = utilities,
            devTools = devTools,
            limitations = listOf(
                "No root: the shell runs as ATON CODE's ordinary Android application UID.",
                "The prefix is ${prefixManager.packageName}-relocated Termux; install packages with apt-get.",
                "The Android Storage Access Framework cannot hand a content:// folder to a POSIX path; use Project Tools for those.",
                if (hasLibtermux) "libtermux.so: present" else "libtermux.so: missing for ${nativeLibDirPath ?: "unknown ABI"}"
            )
        )
    }

    override suspend fun execute(
        command: TerminalCommand,
        validatedWorkingDir: File,
        onHandleCreated: (TerminalProcessHandle) -> Unit,
        onEvent: suspend (TerminalEvent) -> Unit
    ): TerminalBackendOutcome = withContext(Dispatchers.IO) {
        val bash = layout.bash
        if (!bash.isFile || !bash.canExecute()) {
            return@withContext TerminalBackendOutcome(
                unavailableExecutable = true,
                errorMessage = "The Termux prefix is not installed (no ${bash.absolutePath}). " +
                    "Open Settings → Native shell → Install prefix."
            )
        }

        val shell = try {
            sessions.getOrPut(command.terminalSessionId) {
                PtyShell.start(
                    shellPath = bash.absolutePath,
                    cwd = validatedWorkingDir.absolutePath,
                    environment = prefixEnvironmentArrays()
                )
            }
        } catch (t: Throwable) {
            sessions.remove(command.terminalSessionId)
            val msg = "Could not start the native shell: ${t.message ?: t::class.java.simpleName}"
            onEvent(TerminalEvent.ProcessFailed(command.terminalSessionId, command.id, msg))
            return@withContext TerminalBackendOutcome(unavailableExecutable = true, errorMessage = msg)
        }

        try {
            shell.runCommand(
                command = command,
                onHandleCreated = onHandleCreated,
                onEvent = onEvent
            )
        } catch (ce: kotlinx.coroutines.CancellationException) {
            // The caller cancelled (Stop pressed / session closed). Do not turn
            // that into an error result: the engine installs its own Cancelled
            // event and result. The shell was Ctrl-C'd, so it stays reusable.
            throw ce
        } catch (t: Throwable) {
            // A dead child is not reusable: drop it so the next command forks a
            // fresh shell rather than writing into a closed pty.
            sessions.remove(command.terminalSessionId)
            runCatching { shell.pty.kill() }
            val msg = "Native shell error: ${t.message ?: t::class.java.simpleName}"
            onEvent(TerminalEvent.ProcessFailed(command.terminalSessionId, command.id, msg))
            TerminalBackendOutcome(errorMessage = msg)
        }
    }

    /** Kills every live shell; call when the app is being torn down. */
    fun closeAll() {
        sessions.values.forEach { runCatching { it.close() } }
        sessions.clear()
    }

    // --------------------------------------------------------------------- env

    /**
     * The child's environment, as the `NAME=value` array `libtermux.so` wants.
     * Built from [NativePtyProbe.prefixEnvironment] plus the marker variables
     * [ShellSessionCommands.envWrap] expands. `LD_LIBRARY_PATH` is deliberately
     * absent so Termux binaries resolve `$PREFIX/lib` via their relocated
     * `DT_RUNPATH`.
     */
    private fun prefixEnvironmentArrays(): Array<String> =
        NativePtyProbe.prefixEnvironment(
            prefixPath = layout.prefixDir.absolutePath,
            homePath = layout.homeDir.absolutePath
        ) + ShellSessionCommands.markerEnvironment().map { (k, v) -> "$k=$v" }

    /**
     * First non-blank line of `<exe> --version`, or null.
     *
     * A plain `ProcessBuilder` is correct here: at `targetSdk 28` the app's
     * `execve()` of its own data files is allowed (`untrusted_app_27`), which is
     * the same permission the pty relies on, so the probe cannot disagree with
     * the shell.
     */
    private fun probeVersion(exe: File, args: List<String> = listOf("--version")): String? =
        runCatching {
            val process = ProcessBuilder(listOf(exe.absolutePath) + args)
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(1500, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                return@runCatching null
            }
            process.inputStream.bufferedReader().readLines()
                .firstOrNull { it.isNotBlank() }
                ?.trim()
                ?.take(120)
        }.getOrNull()
}
