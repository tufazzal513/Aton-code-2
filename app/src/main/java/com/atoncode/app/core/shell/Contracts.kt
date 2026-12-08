package com.atoncode.app.core.shell

import android.os.Handler
import android.os.Looper
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Runs [block] on Android's main looper and returns its result.
 *
 * `TerminalSession` creates `new MainThreadHandler()` in its constructor with
 * no `Looper` argument, so it binds to `Looper.myLooper()` of the calling
 * thread and later drives all terminal emulation (`mEmulator.append`) and
 * `onSessionFinished` callbacks on that looper. Calling the constructor from a
 * coroutine worker (`Dispatchers.IO`) throws `RuntimeException: Can't create
 * handler inside thread ... that has not called Looper.prepare()`.
 *
 * If the main looper is unavailable (plain JVM unit tests) or the caller is
 * already on the main thread, [block] runs directly without posting.
 */
internal fun <T> runOnMainLooper(timeoutMs: Long = 10_000L, block: () -> T): T {
    val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull()
    val currentLooper = runCatching { Looper.myLooper() }.getOrNull()
    if (mainLooper == null || currentLooper == mainLooper) {
        return block()
    }
    val latch = CountDownLatch(1)
    var value: Any? = null
    var failure: Throwable? = null
    val posted = Handler(mainLooper).post {
        try {
            value = block()
        } catch (t: Throwable) {
            failure = t
        } finally {
            latch.countDown()
        }
    }
    if (!posted) {
        throw IllegalStateException("Main looper rejected terminal operation")
    }
    if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
        throw IllegalStateException("Timed out waiting ${timeoutMs}ms for main looper")
    }
    failure?.let { throw it }
    @Suppress("UNCHECKED_CAST")
    return value as T
}

/**
 * Posts [block] to Android's main looper without blocking when off the main
 * thread, or runs it inline when already on the main thread.
 */
internal fun postOnMainLooper(block: () -> Unit) {
    val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull()
    val currentLooper = runCatching { Looper.myLooper() }.getOrNull()
    if (mainLooper == null || currentLooper == mainLooper) {
        block()
        return
    }
    Handler(mainLooper).post(block)
}

/**
 * The shell contract that the rest of the app talks to.
 *
 * It exists so the UI and the agent never learn whether a command ran through
 * PRoot, through the native Termux pty, or through a plain `ProcessBuilder` in
 * a unit test. The native implementation is [LocalPtySession]; the PRoot one is
 * the existing `ProotTerminalBackend`.
 */
interface ShellBackend {

    /** Starts a shell on a pty, or throws if the pty could not be created. */
    fun start(
        shellPath: String,
        cwd: String,
        environment: Map<String, String> = emptyMap(),
        args: List<String> = emptyList(),
        size: TerminalSize = TerminalSize.DEFAULT
    ): PtySession

    /** True when this backend can run on the current device. */
    fun isAvailable(): Boolean
}

/** A running pty and the two things callers need from it. */
interface PtySession {

    val pid: Int

    val isRunning: Boolean

    /** The emitted bytes as text. Not a screen: it is the raw stream. */
    fun read(): String

    /** Feeds a real keystroke stream; `\r` is Enter. */
    fun write(text: String)

    /** Sends `Ctrl-<letter>` (1..26), used by the extra-keys row. */
    fun sendControl(letter: Char)

    /** Resizes the pty so full-screen programs lay out correctly. */
    fun resize(size: TerminalSize)

    /** Exit status, or null while still running. */
    suspend fun awaitExit(timeoutMillis: Long): Int?

    fun kill()
}

data class TerminalSize(val columns: Int, val rows: Int) {
    companion object {
        val DEFAULT = TerminalSize(columns = 80, rows = 24)
    }
}

enum class SessionState { STARTING, RUNNING, EXITED, FAILED }

data class CommandResult(
    val exitCode: Int,
    val output: String,
    val timedOut: Boolean = false
)

/**
 * The [TerminalSessionClient] the session uses.
 *
 * Termux's callbacks are about drawing a screen, which is the UI's job, so they
 * are all no-ops here. The two logging families are wired to the platform log
 * because `Logger` in `terminal-emulator` writes through this interface, and a
 * null-callback crash inside a reader thread is otherwise invisible.
 *
 * The small progress callback lets an interactive caller (the terminal screen)
 * know that new bytes arrived without polling, while the one-shot
 * [runCommand] path reads the transcript once at the end.
 */
class SessionClient(
    private val onActivity: () -> Unit = {}
) : TerminalSessionClient {

    override fun onTextChanged(changedSession: TerminalSession) = onActivity()
    override fun onTitleChanged(changedSession: TerminalSession) = Unit
    override fun onSessionFinished(finishedSession: TerminalSession) = onActivity()
    override fun onCopyTextToClipboard(session: TerminalSession, text: String?) = Unit
    override fun onPasteTextFromClipboard(session: TerminalSession) = Unit
    override fun onBell(session: TerminalSession) = Unit
    override fun onColorsChanged(session: TerminalSession) = Unit
    override fun onTerminalCursorStateChange(state: Boolean) = Unit
    override fun getTerminalCursorStyle(): Int = 0

    // Kotlin sees android.util.Log's methods as returning Int; the interface
    // wants Unit, so these use block bodies rather than expression bodies.
    override fun logError(tag: String?, message: String?) {
        android.util.Log.e(tag.orEmpty(), message.orEmpty())
    }

    override fun logWarn(tag: String?, message: String?) {
        android.util.Log.w(tag.orEmpty(), message.orEmpty())
    }

    override fun logInfo(tag: String?, message: String?) {
        android.util.Log.i(tag.orEmpty(), message.orEmpty())
    }

    override fun logDebug(tag: String?, message: String?) {
        android.util.Log.d(tag.orEmpty(), message.orEmpty())
    }

    override fun logVerbose(tag: String?, message: String?) {
        android.util.Log.v(tag.orEmpty(), message.orEmpty())
    }

    override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {
        android.util.Log.e(tag.orEmpty(), message.orEmpty(), e)
    }

    override fun logStackTrace(tag: String?, e: Exception?) {
        android.util.Log.e(tag.orEmpty(), "stack trace", e)
    }
}
