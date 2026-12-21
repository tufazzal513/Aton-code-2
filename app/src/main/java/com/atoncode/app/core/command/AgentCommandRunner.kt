package com.atoncode.app.core.command

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** How one native shell command really ended. Never guessed: derived from the real process state. */
enum class CommandTerminationState {
    /** The shell process exited on its own; [CommandRunResult.exitCode] is its real exit code. */
    EXITED,

    /** The timeout elapsed and ATON tried to stop the process tree. */
    TIMED_OUT,

    /** The process could not be started (missing cwd, start error, ...). */
    FAILED
}

/** The honest outcome of one [AgentCommandRunner.run] call. */
data class CommandRunResult(
    val termination: CommandTerminationState,
    /** Real exit code, only for [CommandTerminationState.EXITED]. */
    val exitCode: Int?,
    /** Captured stdout, UTF-8 decoded and secret-redacted. */
    val stdout: String,
    /** Captured stderr, UTF-8 decoded and secret-redacted. */
    val stderr: String,
    /** True when stdout+stderr together exceeded the shared capture cap. */
    val truncated: Boolean,
    /** One-line honest termination description for the model and the result card. */
    val terminationDetail: String,
    val workingDirectory: String,
    val errorMessage: String?,
    /** The same `Exit Code:` / `[stdout]` / `[stderr]` text the chat UI parses. */
    val outputText: String
) {
    val isSuccess: Boolean
        get() = termination == CommandTerminationState.EXITED && exitCode == 0
}

/**
 * Minimal environment a child process must start with (STEP 6d, part d).
 *
 * The previous implementation was `ProcessBuilder(argv).directory(dir).start()` — it inherited
 * whatever environment the JVM had (including user secrets, e.g. `AWS_*`, `API_KEY`,
 * `HOME`, `PATH` containing user-added entries). This helper clears everything and then only
 * sets the few variables the child actually needs:
 *   - `PATH` = `/system/bin:/system/xbin` (Android system binaries only)
 *   - `HOME` = the working directory of the agent project (no leaking of user home)
 * It is pure (no process started) so it can be unit-tested directly.
 *
 * Callers pass the result to `ProcessBuilder.environment(env)` before `.start()` — never
 * use `.environment().clear()` inside [ProcessBuilder] since some JVM mocks may not support it.
 */
fun buildChildProcessEnvironment(workingDirectory: File): Map<String, String> {
    val pb = ProcessBuilder()
    val env = pb.environment()
    env.clear()
    env["PATH"] = "/system/bin:/system/xbin"
    env["HOME"] = workingDirectory.absolutePath
    return env
}

/**
 * STEP 6b — the one place that actually starts a native shell process.
 *
 * Contract:
 * - Runs exactly `<shell> -c <command>` with stdin closed, in a resolved local
 *   working directory. The product shell is `/system/bin/sh`; `/bin/sh` is only
 *   the JVM test fixture ([AgentCommandPolicy.JVM_FIXTURE_SHELL]).
 * - stdout and stderr share one capture budget (64 KiB by default), are decoded
 *   as UTF-8, secret-redacted with [OutputSanitizer] and marked truncated.
 * - Timeout and coroutine cancellation stop the whole process tree,
 *   descendant-first. The result says honestly whether the process stopped.
 * - This runner does NOT decide policy. [AgentCommandPolicy] is checked by the
 *   tool and executor before [run] is ever called.
 */
class AgentCommandRunner(
    private val shellBinary: String = AgentCommandPolicy.shellBinary(),
    private val maxCaptureBytes: Int = DEFAULT_MAX_CAPTURE_BYTES,
    private val pollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS,
    private val processFactory: (argv: List<String>, workingDirectory: File) -> Process = { argv, dir ->
        if (AgentCommandPolicy.isAndroidRuntime) {
            val pb = ProcessBuilder(argv)
            val env = pb.environment()
            env.putAll(buildChildProcessEnvironment(dir))
            pb.directory(dir)
            pb.start()
        } else {
            ProcessBuilder(argv).directory(dir).start()
        }
    }
) {
    init {
        require(!AgentCommandPolicy.isAndroidRuntime || shellBinary == AgentCommandPolicy.PRODUCT_SHELL) {
            "On Android, ATON only runs commands with ${AgentCommandPolicy.PRODUCT_SHELL}."
        }
    }

    /**
     * Runs one command line and returns its honest outcome.
     *
     * @throws CancellationException after the process tree has been stopped when
     * the calling coroutine is cancelled (standard structured-concurrency contract).
     */
    suspend fun run(
        command: String,
        workingDirectory: File,
        timeoutMillis: Long,
        onPartialOutput: (suspend (String) -> Unit)? = null
    ): CommandRunResult {
        val workDirPath = workingDirectory.absolutePath
        if (!workingDirectory.isDirectory) {
            return failedResult(workDirPath, "Working directory does not exist: $workDirPath")
        }
        val effectiveTimeoutMs = timeoutMillis.coerceAtLeast(1L)
        var process: Process? = null
        try {
            return withContext(Dispatchers.IO) {
                val started = processFactory(listOf(shellBinary, "-c", command), workingDirectory)
                process = started
                runCatching { started.outputStream.close() }

                val remainingBytes = AtomicInteger(maxCaptureBytes)
                val truncatedFlag = AtomicBoolean(false)
                val liveStdout = ByteArrayOutputStream()
                val liveStderr = ByteArrayOutputStream()
                val streamLock = Any()

                // Plain daemon threads (not child coroutines): a blocking read cannot
                // delay cancellation, and a survivor holding the pipe cannot hang us.
                val stdoutReader = thread(name = "aton-cmd-stdout", isDaemon = true) {
                    readBoundedStream(started.inputStream, remainingBytes, truncatedFlag, liveStdout, streamLock)
                }
                val stderrReader = thread(name = "aton-cmd-stderr", isDaemon = true) {
                    readBoundedStream(started.errorStream, remainingBytes, truncatedFlag, liveStderr, streamLock)
                }

                try {
                    val deadlineMs = System.currentTimeMillis() + effectiveTimeoutMs
                    var finished = false
                    var lastPushedSize = 0
                    while (!finished) {
                        currentCoroutineContext().ensureActive()
                        if (started.waitFor(pollIntervalMs, TimeUnit.MILLISECONDS)) {
                            finished = true
                            break
                        }
                        if (onPartialOutput != null) {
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
                                    buildLivePartialOutputText(workDirPath, sOut, sErr)
                                } else null
                            }
                            if (snapshot != null) onPartialOutput.invoke(snapshot)
                        }
                        if (System.currentTimeMillis() >= deadlineMs) break
                    }

                    if (!finished) {
                        val stop = destroyProcessTree(started)
                        closeStreamsQuietly(started)
                        stdoutReader.join(READER_JOIN_MS)
                        stderrReader.join(READER_JOIN_MS)
                        val safeOut = OutputSanitizer.redactSecrets(snapshot(liveStdout, streamLock))
                        val safeErr = OutputSanitizer.redactSecrets(snapshot(liveStderr, streamLock))
                        val label = timeoutLabel(effectiveTimeoutMs)
                        val detail = if (stop.stopped) {
                            "Process tree terminated after timeout."
                        } else {
                            "The process did not exit after termination was requested; it may still be running."
                        }
                        val formatted = buildOutputText(
                            exitCode = -1,
                            workDir = workDirPath,
                            stdout = safeOut,
                            stderr = safeErr,
                            truncated = truncatedFlag.get(),
                            statusLine = "Timed out after $label. $detail",
                            captureLimitBytes = maxCaptureBytes
                        )
                        process = null
                        return@withContext CommandRunResult(
                            termination = CommandTerminationState.TIMED_OUT,
                            exitCode = null,
                            stdout = safeOut,
                            stderr = safeErr,
                            truncated = truncatedFlag.get(),
                            terminationDetail = detail,
                            workingDirectory = workDirPath,
                            errorMessage = "Command timed out after $label in '$workDirPath'. $detail",
                            outputText = formatted
                        )
                    }

                    val exitCode = started.exitValue()
                    // The shell exited; a surviving background child could still hold the
                    // pipe open, so wait only briefly for the readers and then close it.
                    stdoutReader.join(READER_JOIN_MS)
                    stderrReader.join(READER_JOIN_MS)
                    if (stdoutReader.isAlive || stderrReader.isAlive) closeStreamsQuietly(started)
                    val stdoutText = OutputSanitizer.redactSecrets(snapshot(liveStdout, streamLock))
                    val stderrText = OutputSanitizer.redactSecrets(snapshot(liveStderr, streamLock))
                    val formatted = buildOutputText(
                        exitCode = exitCode,
                        workDir = workDirPath,
                        stdout = stdoutText,
                        stderr = stderrText,
                        truncated = truncatedFlag.get(),
                        statusLine = null,
                        captureLimitBytes = maxCaptureBytes
                    )
                    process = null
                    CommandRunResult(
                        termination = CommandTerminationState.EXITED,
                        exitCode = exitCode,
                        stdout = stdoutText,
                        stderr = stderrText,
                        truncated = truncatedFlag.get(),
                        terminationDetail = "Exited with code $exitCode.",
                        workingDirectory = workDirPath,
                        errorMessage = if (exitCode == 0) null else "Command exited with code $exitCode in '$workDirPath'.",
                        outputText = formatted
                    )
                } catch (ce: CancellationException) {
                    destroyProcessTree(started)
                    closeStreamsQuietly(started)
                    stdoutReader.join(READER_JOIN_MS)
                    stderrReader.join(READER_JOIN_MS)
                    process = null
                    throw ce
                } catch (t: Throwable) {
                    destroyProcessTree(started)
                    closeStreamsQuietly(started)
                    stdoutReader.join(READER_JOIN_MS)
                    stderrReader.join(READER_JOIN_MS)
                    process = null
                    val safeMsg = t.message?.takeIf { it.isNotBlank() && !it.equals("", ignoreCase = true) }
                        ?: "Failed to execute shell command (${t::class.java.simpleName})."
                    return@withContext failedResult(workDirPath, safeMsg)
                }
            }
        } catch (ce: CancellationException) {
            process?.let { destroyProcessTree(it); closeQuietly(it) }
            throw ce
        } catch (t: Throwable) {
            process?.let { destroyProcessTree(it); closeQuietly(it) }
            val safeMsg = t.message?.takeIf { it.isNotBlank() && !it.equals("", ignoreCase = true) }
                ?: "Failed to execute shell command (${t::class.java.simpleName})."
            return failedResult(workDirPath, safeMsg)
        }
    }

    private fun closeStreamsQuietly(process: Process) {
        runCatching { process.inputStream.close() }
        runCatching { process.errorStream.close() }
        runCatching { process.outputStream.close() }
    }

    /** After a timeout/error path the runner no longer needs the pipes. */
    private fun closeQuietly(process: Process) {
        runCatching { process.outputStream.close() }
        runCatching { process.inputStream.close() }
        runCatching { process.errorStream.close() }
    }

    private fun snapshot(buffer: ByteArrayOutputStream, lock: Any): String =
        synchronized(lock) { String(buffer.toByteArray(), StandardCharsets.UTF_8) }

    private fun failedResult(workDirPath: String, message: String) = CommandRunResult(
        termination = CommandTerminationState.FAILED,
        exitCode = null,
        stdout = "",
        stderr = "",
        truncated = false,
        terminationDetail = message,
        workingDirectory = workDirPath,
        errorMessage = message,
        outputText = ""
    )

    companion object {
        const val DEFAULT_MAX_CAPTURE_BYTES = 64 * 1024
        const val DEFAULT_POLL_INTERVAL_MS = 40L
        const val MIN_TIMEOUT_SECONDS = 5
        const val MAX_TIMEOUT_SECONDS = 300
        const val DEFAULT_TIMEOUT_SECONDS = 60
        const val READER_JOIN_MS = 1_500L

        /** Keeps the user's timeout preference inside the supported 5..300 second range. */
        fun resolveTimeoutSeconds(requested: Int?, preferred: Int): Int =
            (requested ?: preferred).coerceIn(MIN_TIMEOUT_SECONDS, MAX_TIMEOUT_SECONDS)
    }
}

/** Human label for the capture budget: 64 KiB stays "64 KB", a tiny test cap stays explicit. */
internal fun captureLimitLabel(bytes: Int): String =
    if (bytes >= 1024 && bytes % 1024 == 0) "${bytes / 1024} KB" else "$bytes bytes"

/** Human label for a timeout: whole seconds stay "5s", sub-second tests show "500ms". */
internal fun timeoutLabel(timeoutMillis: Long): String =
    if (timeoutMillis >= 1000L && timeoutMillis % 1000L == 0L) {
        "${timeoutMillis / 1000L}s"
    } else {
        "${timeoutMillis}ms"
    }

/**
 * Reads one process stream into [out] while sharing the total byte budget
 * [remainingBytes] with the other stream. Once the budget is spent, further
 * bytes are dropped and [truncatedFlag] is set. Never throws.
 */
internal fun readBoundedStream(
    stream: InputStream,
    remainingBytes: AtomicInteger,
    truncatedFlag: AtomicBoolean,
    out: ByteArrayOutputStream,
    lock: Any
) {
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
}

/** Partial output snapshot pushed to the UI while the command is still running. */
internal fun buildLivePartialOutputText(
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

/**
 * The `Exit Code:` / `[stdout]` / `[stderr]` text the chat UI already parses.
 * [statusLine] carries an honest termination note (timeout) when there is one.
 */
internal fun buildOutputText(
    exitCode: Int,
    workDir: String,
    stdout: String,
    stderr: String,
    truncated: Boolean,
    statusLine: String?,
    captureLimitBytes: Int = AgentCommandRunner.DEFAULT_MAX_CAPTURE_BYTES
): String = buildString {
    appendLine("Exit Code: $exitCode")
    appendLine("Working Directory: $workDir")
    if (statusLine != null) {
        appendLine("Status: $statusLine")
    }
    if (truncated) {
        appendLine("Note: Output exceeded the capture limit (${captureLimitLabel(captureLimitBytes)}) and was truncated.")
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
