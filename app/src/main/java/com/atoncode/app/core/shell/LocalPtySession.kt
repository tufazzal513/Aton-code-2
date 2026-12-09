package com.atoncode.app.core.shell

import com.termux.terminal.TerminalSession
import kotlinx.coroutines.delay

/**
 * A real shell on Termux's native pseudo-terminal.
 *
 * `libtermux.so` creates the pty with `open("/dev/ptmx")` + `fork()` +
 * `setsid()` inside the app process (see the upstream `termux.c`). That is the
 * whole trick: no PRoot, no `ptrace`, no root — the child is an ordinary app
 * process, and everything it needs (the relocated `$PREFIX`, its own linker,
 * `/system/bin/sh`) it reaches directly.
 *
 * This class is the S2-2 deliverable: a working session, with the four things a
 * real terminal needs and a spike does not:
 *
 *  1. [resize] forwards window changes so `top`/`vim`/`nano` lay out right;
 *  2. [sendControl] maps the extra-keys row onto genuine control codes;
 *  3. [awaitExit] suspends instead of blocking a thread on `waitpid`;
 *  4. [kill] and [close] leave no child behind.
 *
 * Output comes from the emulator's transcript rather than the raw master fd.
 * The raw stream is what the screen must render, but it is full of escapes that
 * a caller wanting "what did the command print" has to strip; Termux's emulator
 * already does that faithfully, including reflow and wide characters. The
 * interactive terminal view uses the same session and draws the emulator's
 * screen instead of the transcript — see `readScreen()`.
 */
class LocalPtySession private constructor(
    private val session: TerminalSession
) : PtySession {

    override val pid: Int get() = session.pid

    override val isRunning: Boolean get() = session.isRunning

    /** The child's exit status once it has finished, or null while running. */
    val exitStatus: Int? get() = session.exitStatus

    override fun read(): String = runCatching {
        runOnMainLooper {
            session.emulator?.screen?.transcriptText.orEmpty()
        }
    }.getOrDefault("")

    /**
     * The rendered screen rather than the scrollback. Full-screen programs
     * (vim, top, an install prompt) draw on the visible screen, and their
     * output never reaches the transcript until they exit, so an interactive
     * view must read this instead of [read].
     */
    fun readScreen(): String = runCatching {
        runOnMainLooper {
            val emulator = session.emulator ?: return@runOnMainLooper ""
            val buffer = emulator.screen
            val rows = emulator.mRows
            val columns = emulator.mColumns
            buildString(rows * (columns + 1)) {
                for (row in 0 until rows) {
                    append(buffer.getSelectedText(0, row, columns - 1, row, false, false))
                    if (row != rows - 1) append('\n')
                }
            }
        }
    }.getOrDefault("")

    override fun write(text: String) {
        if (!session.isRunning) return
        session.write(text)
    }

    override fun sendControl(letter: Char) {
        // Ctrl-A is 0x01 .. Ctrl-Z is 0x1A. The uppercase fold makes the key
        // row work whether the shift key was latched or not.
        val code = letter.uppercaseChar().code - 'A'.code + 1
        if (code in 1..26) write(code.toChar().toString())
    }

    override fun resize(size: TerminalSize) {
        if (size.columns <= 0 || size.rows <= 0) return
        postOnMainLooper {
            runCatching { session.updateSize(size.columns, size.rows, 0, 0) }
        }
    }

    override suspend fun awaitExit(timeoutMillis: Long): Int? {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (session.isRunning && System.currentTimeMillis() < deadline) {
            delay(POLL_INTERVAL_MS)
        }
        return if (session.isRunning) null else session.exitStatus
    }

    override fun kill() {
        runCatching { session.finishIfRunning() }
    }

    /** Sends SIGKILL if still running and releases the pty. */
    fun close() {
        kill()
    }

    class StartException(message: String, cause: Throwable? = null) : Exception(message, cause)

    companion object {
        private const val POLL_INTERVAL_MS = 25L

        /**
         * Creates a session and forks the child.
         *
         * @param transcriptRows how much scrollback the emulator keeps; the
         *   emulator's own limits are 100..50000.
         */
        fun start(
            shellPath: String,
            cwd: String,
            environment: Array<String>,
            args: Array<String>,
            size: TerminalSize = TerminalSize.DEFAULT,
            transcriptRows: Int = DEFAULT_TRANSCRIPT_ROWS,
            onActivity: () -> Unit = {}
        ): LocalPtySession {
            val client = SessionClient(onActivity)
            val session = try {
                runOnMainLooper {
                    val s = TerminalSession(
                        shellPath,
                        cwd,
                        // libtermux.so execvp()s argv[0]; the separate `cmd`
                        // argument is only used in the exec-failure message, which
                        // is why argv must carry the shell as element zero.
                        args,
                        environment,
                        transcriptRows,
                        client
                    )
                    s.updateSize(size.columns, size.rows, 0, 0)
                    s
                }
            } catch (t: Throwable) {
                // A missing libtermux.so surfaces here as UnsatisfiedLinkError, and
                // a pty failure from updateSize()/createSubprocess() lands here too.
                throw StartException("Could not start the native terminal for $shellPath: ${t.message}", t)
            }
            if (session.pid <= 0) {
                throw StartException("The pty was created but the shell did not start (pid ${session.pid}).")
            }
            return LocalPtySession(session)
        }

        const val DEFAULT_TRANSCRIPT_ROWS = 2000
    }
}
