package com.atoncode.app.core.shell

import android.os.Build
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import java.io.File

/**
 * Runs a real command through `libtermux.so`'s pseudo-terminal.
 *
 * This is the S2-9 feasibility spike, and it is the load-bearing question for
 * the whole native-prefix plan: Termux's PTY is created by calling `fork()` and
 * `setsid()` **inside the app's own process** (see the upstream `termux.c`),
 * not through `Runtime.exec()`. Android answers `fork()` in an app process with
 * `ENOSYS` only when it goes through the zygote's unsupported wrappers; a direct
 * `fork()` from JNI works, which is exactly why Termux can run a shell with no
 * PRoot and no root.
 *
 * What this class deliberately does *not* do:
 *
 *  * no session persistence — a session lives as long as this object;
 *  * no tying to the prefix being installed (the probe runs `/system/bin/sh`).
 *
 * Keeping those out means the answer to "does the PTY work on this phone" is
 * not entangled with "is the prefix extracted", which is the point of a spike.
 */
class NativePtyProbe {

    data class Result(
        /** True when the PTY was created and the child ran. */
        val ptyCreated: Boolean,
        /** Child pid, 0 when the PTY could not be created. */
        val pid: Int = 0,
        val exitCode: Int? = null,
        /** The child's output as the terminal emulator rendered it (no escapes). */
        val output: String = "",
        /** Exception that stopped the probe, if any. */
        val error: String? = null
    ) {
        val isSuccess: Boolean get() = ptyCreated && error == null && exitCode == 0
    }

    /**
     * Starts [shellPath] on a PTY, sends [command], and waits up to [timeoutMs].
     *
     * Blocking: call from a background thread. [TerminalSession.updateSize] is
     * what actually calls `createSubprocess()`, and the exit polling must not
     * run on the main thread.
     */
    fun run(
        shellPath: String = DEFAULT_SHELL,
        cwd: String = "/",
        command: String = DEFAULT_COMMAND,
        timeoutMs: Long = 15_000L,
        columns: Int = 80,
        rows: Int = 24
    ): Result {
        if (!File(shellPath).canExecute()) {
            return Result(ptyCreated = false, error = "Shell not executable: $shellPath")
        }
        val client = RecordingClient()
        val session = try {
            TerminalSession(
                shellPath,
                cwd,
                // argv[0] must be the shell itself: libtermux.so execvp()s
                // argv[0], not the separate `cmd` string (that one is only used
                // in the exec-failure message).
                arrayOf(shellPath),
                environment(cwd),
                TRANSCRIPT_ROWS,
                client
            )
        } catch (t: Throwable) {
            // A missing libtermux.so lands here as UnsatisfiedLinkError. That is
            // the answer "this build cannot do native PTY", not a crash.
            return Result(ptyCreated = false, error = describe(t))
        }

        return try {
            // The call that actually forks.
            session.updateSize(columns, rows, 0, 0)
            val pid = session.getPid()
            if (pid <= 0) {
                return Result(
                    ptyCreated = false,
                    pid = pid,
                    output = client.transcript(session),
                    error = "createSubprocess() did not return a pid (got $pid)"
                )
            }

            session.write((command + "\nexit\n").toByteArray(Charsets.UTF_8))

            val deadline = System.currentTimeMillis() + timeoutMs
            while (session.isRunning && System.currentTimeMillis() < deadline) {
                Thread.sleep(POLL_INTERVAL_MS)
            }
            val stillRunning = session.isRunning
            val exitCode = if (stillRunning) null else session.getExitStatus()
            // A shell outlived by its command still holds the pty open; kill it
            // rather than leaking the process for the life of the app.
            if (stillRunning) runCatching { session.finishIfRunning() }

            Result(
                ptyCreated = true,
                pid = pid,
                exitCode = exitCode,
                output = client.transcript(session),
                error = if (stillRunning) "Timed out after ${timeoutMs}ms" else null
            )
        } catch (t: Throwable) {
            runCatching { session.finishIfRunning() }
            Result(ptyCreated = false, output = client.transcript(session), error = describe(t))
        }
    }

    /**
     * Environment for the child. libtermux.so calls `clearenv()` before
     * `putenv()`-ing exactly these, so the child inherits nothing from the app —
     * including `LD_LIBRARY_PATH`, which would otherwise point at the APK's
     * library directory and break a prefix's own linker.
     */
    private fun environment(cwd: String): Array<String> = buildList {
        add("HOME=$cwd")
        add("PWD=$cwd")
        add("TMPDIR=${System.getProperty("java.io.tmpdir") ?: "/data/local/tmp"}")
        add("PATH=/system/bin:/system/xbin")
        add("TERM=xterm-256color")
        add("LANG=en_US.UTF-8")
        add("ANDROID_DATA=${System.getenv("ANDROID_DATA") ?: "/data"}")
        add("ANDROID_ROOT=${System.getenv("ANDROID_ROOT") ?: "/system"}")
    }.toTypedArray()

    /**
     * Minimal [TerminalSessionClient]: the probe reads the rendered transcript
     * once at the end, so the callbacks only have to exist. `getScreen()` is an
     * insert-only transcript, which is why nothing here has to copy bytes.
     */
    private class RecordingClient : TerminalSessionClient {
        fun transcript(session: TerminalSession): String = runCatching {
            session.emulator?.screen?.transcriptText.orEmpty()
        }.getOrDefault("")

        override fun onTextChanged(changedSession: TerminalSession) = Unit
        override fun onTitleChanged(changedSession: TerminalSession) = Unit
        override fun onSessionFinished(finishedSession: TerminalSession) = Unit
        override fun onCopyTextToClipboard(session: TerminalSession, text: String?) = Unit
        override fun onPasteTextFromClipboard(session: TerminalSession) = Unit
        override fun onBell(session: TerminalSession) = Unit
        override fun onColorsChanged(session: TerminalSession) = Unit
        override fun onTerminalCursorStateChange(state: Boolean) = Unit
        // `TerminalEmulator.DEFAULT_TERMINAL_CURSOR_STYLE` is a block cursor (0).
        // The interface asks for an `Integer`, and the probe never draws, so the
        // value only has to be non-null.
        override fun getTerminalCursorStyle(): Integer = 0
        override fun logError(tag: String?, message: String?) = Unit
        override fun logWarn(tag: String?, message: String?) = Unit
        override fun logInfo(tag: String?, message: String?) = Unit
        override fun logDebug(tag: String?, message: String?) = Unit
        override fun logVerbose(tag: String?, message: String?) = Unit
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) = Unit
        override fun logStackTrace(tag: String?, e: Exception?) = Unit
    }

    private fun describe(t: Throwable): String =
        "${t::class.java.simpleName}: ${t.message ?: "no message"}"

    companion object {
        const val DEFAULT_SHELL = "/system/bin/sh"

        /**
         * One line that proves the child really ran a program on the PTY:
         * `id` needs `fork`+`exec`, `tty` proves stdio is a terminal, and
         * `uname -m` shows which ABI the shell came up in.
         */
        const val DEFAULT_COMMAND = "echo ATON_PTY_BEGIN; id; tty; uname -m; echo ATON_PTY_END"

        /** `TERMINAL_TRANSCRIPT_ROWS_MAX` is 50000 upstream; 2000 is plenty. */
        private const val TRANSCRIPT_ROWS = 2000
        private const val POLL_INTERVAL_MS = 25L
    }
}

/**
 * Reports the properties of the current process that decide whether the PTY can
 * work, so a failing probe can be diagnosed from the phone alone.
 *
 * Every field is a fact Android reports, not a guess: the ABI list is what the
 * device runs, [seccompMode] is read from the process status, and
 * [hasLibtermux] says whether the native library was packaged for this ABI.
 */
object PtyEnvironment {

    data class Report(
        val supportedAbis: List<String>,
        val primaryAbi: String,
        val sdkInt: Int,
        val is64Bit: Boolean,
        val hasLibtermux: Boolean,
        val libtermuxPath: String?,
        val seccompMode: Int
    ) {
        /** Seccomp mode 2 means a filter is installed (Android's normal case). */
        val isSeccompFiltered: Boolean get() = seccompMode == 2
    }

    /**
     * @param nativeLibDir `applicationInfo.nativeLibraryDir`; the only directory
     *   Android 10+ allows `execve()` from, and where Gradle unpacks `jniLibs`.
     */
    fun inspect(nativeLibDir: String?): Report {
        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val lib = findLibtermux(nativeLibDir)
        return Report(
            supportedAbis = abis,
            primaryAbi = abis.firstOrNull().orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            // A process is 64-bit when its primary ABI is; a 32-bit phone reports
            // only armeabi-v7a here, which is the case that matters for ATON.
            is64Bit = abis.firstOrNull()?.contains("64") ?: false,
            hasLibtermux = lib != null,
            libtermuxPath = lib?.absolutePath,
            seccompMode = seccompMode()
        )
    }

    /** True when this build packaged the PTY library for the current ABI. */
    fun hasLibtermux(nativeLibDir: String?): Boolean = findLibtermux(nativeLibDir) != null

    private fun findLibtermux(nativeLibDir: String?): File? {
        if (nativeLibDir.isNullOrBlank()) return null
        return File(nativeLibDir, "libtermux.so").takeIf { it.isFile }
    }

    /** Reads `Seccomp` out of `/proc/self/status`; returns -1 when absent. */
    private fun seccompMode(): Int = runCatching {
        File("/proc/self/status").useLines { lines ->
            lines.firstOrNull { it.startsWith("Seccomp:") }
                ?.substringAfter(':')?.trim()?.toIntOrNull()
                ?: -1
        }
    }.getOrDefault(-1)
}