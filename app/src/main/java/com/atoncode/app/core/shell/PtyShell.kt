package com.atoncode.app.core.shell

import com.atoncode.app.core.terminal.TerminalBackendOutcome
import com.atoncode.app.core.terminal.TerminalCommand
import com.atoncode.app.core.terminal.TerminalEvent
import com.atoncode.app.core.terminal.TerminalProcessHandle
import com.atoncode.app.core.terminal.TerminalSecretRedactor
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * One live `bash` on a native pty, plus the logic to run a command in it and
 * read the result back.
 *
 * Commands are serialised by [commandLock]: a pty has a single foreground job,
 * and two writers interleaving bytes on it would corrupt both. The engine runs
 * one `execute()` at a time per session anyway, but a Stop-then-type race must
 * not be able to write the second command before the first has unwound.
 *
 * The child is a normal interactive shell, so it can outlive the command that
 * started it: `cd`, `export` and `alias` all persist, which is the whole point
 * of [NativePtyTerminalBackend.supportsPersistentShellState].
 */
internal class PtyShell private constructor(val pty: LocalPtySession) {

    private val commandLock = Mutex()

    /**
     * Sends [command] on the pty and suspends until its breadcrumb appears.
     *
     * The exit code and final directory come from [ShellSessionCommands.envWrap]'s
     * breadcrumb, not from the raw byte stream: an interactive shell echoes
     * stdin, so "everything printed after I wrote" would include the command
     * itself.
     */
    suspend fun runCommand(
        command: TerminalCommand,
        onHandleCreated: (TerminalProcessHandle) -> Unit,
        onEvent: suspend (TerminalEvent) -> Unit
    ): TerminalBackendOutcome = commandLock.withLock {
        if (!pty.isRunning) {
            throw IllegalStateException("The native shell has exited.")
        }

        val startedAt = System.currentTimeMillis()
        // Ctrl-C from the UI must reach the foreground job; the handle carries
        // the control byte straight to this pty.
        val handle = PtyProcessHandle(pty)
        onHandleCreated(handle)
        onEvent(
            TerminalEvent.ProcessStarted(
                terminalSessionId = command.terminalSessionId,
                commandId = command.id,
                commandText = TerminalSecretRedactor.redact(command.rawCommand),
                workingDirectory = command.workingDirectory,
                timestamp = startedAt
            )
        )

        val raw = command.rawCommand.ifBlank { ":" }
        // Remember where the transcript ended *before* this command: the
        // previous command's breadcrumb is still in the scrollback, and without
        // this baseline the first poll would match that stale breadcrumb and
        // report the previous exit code.
        val baseline = pty.read().length
        pty.write(ShellSessionCommands.envWrap(raw) + "\r")

        val deadline = System.currentTimeMillis() + command.timeoutMs
        while (true) {
            val transcript = pty.read()
            // Only the bytes since the baseline belong to this command. If the
            // emulator trimmed the scrollback the offset is meaningless, so
            // fall back to the whole transcript rather than mis-slicing it.
            val fresh = if (transcript.length >= baseline) transcript.substring(baseline) else transcript
            val parsed = ShellSessionCommands.extractOutput(fresh)
            if (parsed != null) {
                val duration = System.currentTimeMillis() - startedAt
                if (parsed.output.isNotBlank()) {
                    onEvent(TerminalEvent.StdoutChunk(command.terminalSessionId, command.id, parsed.output))
                }
                handle.markExited(parsed.exitCode)
                onEvent(TerminalEvent.ProcessExited(command.terminalSessionId, command.id, parsed.exitCode, duration))
                return@withLock TerminalBackendOutcome(
                    exitCode = parsed.exitCode,
                    unavailableExecutable = parsed.exitCode == 127
                )
            }

            if (!pty.isRunning) {
                // The shell died before printing a breadcrumb (crash, `exit`).
                val exit = pty.exitStatus
                return@withLock TerminalBackendOutcome(
                    exitCode = exit,
                    errorMessage = "The native shell exited before the command reported a status."
                )
            }

            if (System.currentTimeMillis() > deadline) {
                // Interrupt the foreground job; the shell stays usable.
                pty.sendControl('C')
                onEvent(TerminalEvent.TimedOut(command.terminalSessionId, command.id, command.timeoutMs))
                return@withLock TerminalBackendOutcome(
                    timedOut = true,
                    errorMessage = "Command timed out after ${command.timeoutMs / 1000}s."
                )
            }

            delay(POLL_INTERVAL_MS)
        }
        // Unreachable: every branch inside the loop returns. Kotlin does not
        // treat `while (true)` as the block's value, so the return type needs an
        // explicit terminal expression.
        error("unreachable")
    }

    fun close() {
        runCatching { pty.close() }
    }

    companion object {
        private const val POLL_INTERVAL_MS = 40L

        fun start(shellPath: String, cwd: String, environment: Array<String>): PtyShell {
            val pty = LocalPtySession.start(
                shellPath = shellPath,
                cwd = cwd,
                environment = environment,
                // libtermux.so execvp()s argv[0], so the shell path must be the
                // first argument; the separate name is only for error messages.
                args = arrayOf(shellPath)
            )
            return PtyShell(pty)
        }
    }
}

/**
 * The [TerminalProcessHandle] for a command running inside a persistent shell.
 *
 * Crucially [terminate] sends `Ctrl-C` rather than killing the pty: the user
 * pressed Stop to abort the *command*, not to throw away the shell and its
 * `cd`/environment.
 */
internal class PtyProcessHandle(
    private val pty: LocalPtySession
) : TerminalProcessHandle {

    override val handleId: String = UUID.randomUUID().toString()

    @Volatile
    private var exited: Boolean = false

    fun markExited(exitCode: Int) {
        exited = true
    }

    override fun isAlive(): Boolean = !exited && pty.isRunning

    override fun writeStdin(input: String): Boolean {
        if (!isAlive()) return false
        pty.write(input)
        return true
    }

    override fun closeStdin() {
        // Ctrl-D: EOF for the program reading stdin, without ending bash.
        runCatching { pty.write("\u0004") }
    }

    override fun terminate(graceMs: Long) {
        runCatching { pty.sendControl('C') }
    }
}
