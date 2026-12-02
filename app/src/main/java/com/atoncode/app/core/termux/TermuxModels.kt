package com.atoncode.app.core.termux

import java.nio.charset.StandardCharsets

enum class TermuxStatus(val label: String) {
    NOT_INSTALLED("Not installed"),
    INSTALLED_NO_PERMISSION("Permission missing"),
    INSTALLED_NOT_ALLOWED("External apps disabled"),
    READY("Connected")
}

enum class TermuxAccessLevel(
    val label: String,
    val shortChip: String,
    val description: String
) {
    READ_ONLY(
        label = "Read-only",
        shortChip = "R/O",
        description = "Only inspection commands (ls, cat, grep, git status, versions). Writes, installs, and builds are blocked."
    ),
    READ_WRITE(
        label = "Read & write",
        shortChip = "R/W",
        description = "Read/write inside active project, run scripts/tests/builds, pkg/pip/npm install, git add/commit/pull/clone."
    ),
    FULL_ACCESS(
        label = "Full access",
        shortChip = "Full",
        description = "All shell commands allowed, subject to the Always-Ask safety list."
    )
}

enum class TermuxInstallSource(val label: String) {
    PLAY_STORE("Google Play Store"),
    F_DROID("F-Droid"),
    GITHUB("GitHub / Direct APK"),
    SIDELOAD_OR_UNKNOWN("Manual / Unknown source")
}

enum class TermuxDiagnosisStep {
    NONE,
    INSTALL_TERMUX,
    OPEN_TERMUX_ONCE,
    GRANT_PERMISSION,
    ALLOW_EXTERNAL_APPS,
    ALLOW_STORAGE,
    INSTALL_PACKAGES,
    READY
}

data class TermuxLastSendDebug(
    val commandPreview: String = "",
    val sentAccepted: Boolean = false,
    val sendError: String? = null,
    val callbackReceived: Boolean = false,
    val exitCode: Int? = null,
    val internalErr: Int? = null,
    val errmsg: String? = null,
    val timestampMs: Long = 0L
) {
    fun formatSummary(): String {
        if (timestampMs <= 0L) return "Last send: none yet"
        val sentPart = if (sentAccepted) "yes" else "no${sendError?.let { " ($it)" } ?: ""}"
        val callbackPart = if (callbackReceived) "yes" else "no"
        val exitPart = exitCode?.toString() ?: "none"
        val errPart = internalErr?.takeIf { it != 0 }?.let { " · err=$it" } ?: ""
        return "Last send: sent=$sentPart · callback=$callbackPart · exit=$exitPart$errPart"
    }
}

data class TermuxEnvironmentStatus(
    val status: TermuxStatus,
    val diagnosisStep: TermuxDiagnosisStep,
    val versionName: String? = null,
    val versionCode: Long = 0L,
    val installerPackage: String? = null,
    val installSource: TermuxInstallSource = TermuxInstallSource.SIDELOAD_OR_UNKNOWN,
    val playStoreWarning: Boolean = false,
    val sourceNote: String? = null,
    val detailMessage: String = "",
    val errorCode: Int? = null,
    val hasAllFilesAccess: Boolean = false,
    val storageNeedsSetup: Boolean = false,
    val checkedWorkDir: String? = null,
    val pythonAvailable: Boolean = false,
    val pythonVersion: String? = null,
    val lastSendDebug: TermuxLastSendDebug? = null,
    val checkedAtMs: Long = System.currentTimeMillis()
)

class TermuxException(
    val kind: Kind,
    override val message: String,
    cause: Throwable? = null
) : Exception(message, cause) {
    enum class Kind {
        NOT_INSTALLED,
        PERMISSION_MISSING,
        EXTERNAL_APPS_OFF,
        NEVER_OPENED,
        WORKDIR_NOT_ACCESSIBLE,
        TIMEOUT,
        TERMUX_CRASHED,
        INTERACTIVE_COMMAND,
        EXECUTION_FAILED
    }
}

data class TermuxRunResult(
    val stdout: String,
    val stderr: String,
    val exitCode: Int?,
    val internalErr: Int = 0,
    val errorMessage: String? = null,
    val truncated: Boolean = false,
    val pid: Int? = null,
    val logPath: String? = null,
    val interactiveRedirectRequired: Boolean = false
) {
    val isSuccess: Boolean
        get() = internalErr == 0 && (exitCode == null || exitCode == 0) && errorMessage.isNullOrBlank()
}

data class TermuxCommandSpec(
    val packageName: String = TERMUX_PACKAGE_NAME,
    val serviceClassName: String = TERMUX_RUN_COMMAND_SERVICE,
    val action: String = ACTION_RUN_COMMAND,
    val executablePath: String = TERMUX_BASH_PATH,
    val arguments: List<String>,
    val workDir: String?,
    val background: Boolean,
    val sessionAction: String? = if (background) null else "0"
) {
    companion object {
        const val TERMUX_PACKAGE_NAME = "com.termux"
        const val TERMUX_RUN_COMMAND_SERVICE = "com.termux.app.RunCommandService"
        const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
        const val PERMISSION_RUN_COMMAND = "com.termux.permission.RUN_COMMAND"
        const val TERMUX_BASH_PATH = "/data/data/com.termux/files/usr/bin/bash"
        const val TERMUX_SH_PATH = "/data/data/com.termux/files/usr/bin/sh"
        const val TERMUX_HOME_PATH = "/data/data/com.termux/files/home"

        const val EXTRA_COMMAND_PATH = "com.termux.RUN_COMMAND_PATH"
        const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
        const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
        const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
        const val EXTRA_SESSION_ACTION = "com.termux.RUN_COMMAND_SESSION_ACTION"
        const val EXTRA_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT"

        const val EXTERNAL_APPS_ENABLE_CMD =
            """mkdir -p ~/.termux && echo "allow-external-apps = true" >> ~/.termux/termux.properties"""
        const val STORAGE_SETUP_CMD = "termux-setup-storage"
        const val DEFAULT_DEV_PACKAGES_CMD = "pkg install -y python git nodejs"
        const val TEST_PROBE_CMD = "echo aton_ok"

        fun forShellCommand(
            command: String,
            workDir: String?,
            background: Boolean = true
        ): TermuxCommandSpec {
            return TermuxCommandSpec(
                arguments = listOf("-c", command),
                workDir = workDir?.takeIf { it.isNotBlank() && !it.startsWith("content://") },
                background = background,
                sessionAction = if (background) null else "0"
            )
        }
    }
}

data class TermuxReleaseCheckResult(
    val installedVersion: String?,
    val latestVersion: String?,
    val updateAvailable: Boolean,
    val apkDownloadUrl: String? = null,
    val apkFileName: String? = null,
    val releasePageUrl: String = "https://github.com/termux/termux-app/releases/latest",
    val installSource: TermuxInstallSource = TermuxInstallSource.SIDELOAD_OR_UNKNOWN,
    val signatureMismatchWarning: Boolean = false,
    val mismatchMessage: String? = null,
    val errorMessage: String? = null
)

object TermuxOutputProcessor {
    const val MAX_OUTPUT_BYTES = 64 * 1024

    private val ansiEscapeRegex = Regex(
        """\u001B\[[0-9;?]*[ -/]*[@-~]|\u001B\][^\u0007\u001B]*(?:\u0007|\u001B\\)|\u001B[@-Z\\-_]"""
    )

    private val secretPatterns = listOf(
        Regex("""sk-[A-Za-z0-9_\-]{12,}"""),
        Regex("""AIza[0-9A-Za-z_\-]{20,}"""),
        Regex("""gh[pousr]_[A-Za-z0-9]{16,}"""),
        Regex("""github_pat_[A-Za-z0-9_]{20,}"""),
        Regex("""xox[baprs]-[A-Za-z0-9\-]{10,}"""),
        Regex("""(?i)Bearer\s+[A-Za-z0-9._\-]{12,}"""),
        Regex("""(?i)(?:api[_-]?key|secret|token|password|passwd|auth[_-]?header|private[_-]?key)\s*[:=]\s*['"]?[A-Za-z0-9._/+=\-]{8,}['"]?"""),
        Regex("""-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----[\s\S]*?-----END [A-Z0-9 ]*PRIVATE KEY-----""")
    )

    fun stripAnsi(text: String): String {
        if (text.isEmpty()) return text
        return ansiEscapeRegex.replace(text, "").replace("\r\n", "\n").replace('\r', '\n')
    }

    fun redactSecrets(text: String): String {
        if (text.isEmpty()) return text
        var redacted = text
        for (regex in secretPatterns) {
            redacted = regex.replace(redacted) { match ->
                val raw = match.value
                val eqIdx = raw.indexOfAny(charArrayOf('=', ':'))
                if (eqIdx > 0 && !raw.startsWith("-----BEGIN") && !raw.startsWith("Bearer", ignoreCase = true)) {
                    raw.substring(0, eqIdx + 1) + " [REDACTED]"
                } else {
                    "[REDACTED]"
                }
            }
        }
        return redacted
    }

    /**
     * Keeps the trailing [maxBytes] bytes of UTF-8 text safely without splitting surrogate/UTF-8 sequences.
     */
    fun truncateLastBytes(text: String, maxBytes: Int = MAX_OUTPUT_BYTES): Pair<String, Boolean> {
        if (text.isEmpty()) return "" to false
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        if (bytes.size <= maxBytes) return text to false

        var start = (bytes.size - maxBytes).coerceAtLeast(0)
        // Advance past UTF-8 continuation bytes (10xxxxxx)
        while (start < bytes.size && (bytes[start].toInt() and 0b1100_0000) == 0b1000_0000) {
            start++
        }
        val sliced = String(bytes, start, bytes.size - start, StandardCharsets.UTF_8)
        return "[truncated to last 64 KB]\n$sliced" to true
    }

    fun processOutput(raw: String?): Pair<String, Boolean> {
        if (raw.isNullOrEmpty()) return "" to false
        val cleaned = redactSecrets(stripAnsi(raw))
        return truncateLastBytes(cleaned, MAX_OUTPUT_BYTES)
    }

    fun parseResultBundleData(
        stdout: String?,
        stderr: String?,
        exitCode: Int?,
        internalErr: Int,
        errmsg: String?
    ): TermuxRunResult {
        val (outText, outTrunc) = processOutput(stdout)
        val (errText, errTrunc) = processOutput(stderr)
        val cleanedMsg = errmsg
            ?.let { redactSecrets(stripAnsi(it.trim())) }
            ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }

        val finalErr = when {
            cleanedMsg != null && internalErr != 0 -> "Error code $internalErr: $cleanedMsg"
            cleanedMsg != null -> cleanedMsg
            internalErr != 0 -> "Error code $internalErr: Termux did not complete the command."
            else -> null
        }

        return TermuxRunResult(
            stdout = outText,
            stderr = errText,
            exitCode = exitCode,
            internalErr = internalErr,
            errorMessage = finalErr,
            truncated = outTrunc || errTrunc
        )
    }

    fun classifyCommandFailure(
        internalErr: Int,
        errmsg: String?,
        timedOut: Boolean
    ): TermuxException.Kind {
        if (timedOut) return TermuxException.Kind.TIMEOUT
        val lower = errmsg?.lowercase().orEmpty()
        return when {
            "allow-external-apps" in lower || "external app" in lower || "termux.properties" in lower ->
                TermuxException.Kind.EXTERNAL_APPS_OFF
            "permission denied" in lower && "run_command" in lower ->
                TermuxException.Kind.PERMISSION_MISSING
            "not a valid executable" in lower || "bootstrap" in lower ||
                ("/data/data/com.termux/files/usr/bin/bash" in lower && "no such file" in lower) ->
                TermuxException.Kind.NEVER_OPENED
            "workdir" in lower || "not readable" in lower || "not writable" in lower ||
                ("permission denied" in lower && "/storage/" in lower) ->
                TermuxException.Kind.WORKDIR_NOT_ACCESSIBLE
            "crash" in lower || "died" in lower || "killed" in lower ->
                TermuxException.Kind.TERMUX_CRASHED
            internalErr != 0 -> TermuxException.Kind.EXECUTION_FAILED
            else -> TermuxException.Kind.EXECUTION_FAILED
        }
    }
}

object TermuxCommandDetector {

    private val interactiveFullCommandNames = setOf(
        "vim", "vi", "nvim", "nano", "emacs", "pico", "joe",
        "less", "more", "top", "htop", "btop", "man", "tmux", "screen",
        "gdb", "lldb", "tig", "ranger", "mc", "ncdu", "fzf", "nmtui"
    )

    private val bareReplNames = setOf(
        "python", "python3", "node", "nodejs", "irb", "ruby",
        "lua", "php", "sqlite3", "psql", "mysql", "bash", "sh", "zsh", "fish"
    )

    private val backgroundServerPatterns = listOf(
        Regex("""(?i)\bpython[23]?\s+-m\s+http\.server\b"""),
        Regex("""(?i)\bflask\s+run\b"""),
        Regex("""(?i)\buvicorn\b"""),
        Regex("""(?i)\bgunicorn\b"""),
        Regex("""(?i)\b(?:npm|pnpm|yarn|bun)\s+(?:start|run\s+(?:dev|start|serve|preview|watch))\b"""),
        Regex("""(?i)\bvite\b"""),
        Regex("""(?i)\bnext\s+dev\b"""),
        Regex("""(?i)\bnodemon\b"""),
        Regex("""(?i)\bhugo\s+server\b"""),
        Regex("""(?i)\bphp\s+-S\b"""),
        Regex("""(?i)\btail\s+-f\b"""),
        Regex("""(?i)\blive-server\b"""),
        Regex("""(?i)\bhttp-server\b""")
    )

    fun isInteractiveCommand(rawCommand: String): Boolean {
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) return false
        // Split on pipes/semicolons/&& and inspect leading command token of each segment
        val segments = trimmed.split(Regex("""&&|\|\||;|\|""")).map { it.trim() }.filter { it.isNotEmpty() }
        for (seg in segments) {
            val tokens = tokenizeWhitespace(seg)
            if (tokens.isEmpty()) continue
            val first = tokens.first().substringAfterLast('/').lowercase()
            if (first in interactiveFullCommandNames) return true
            if (first == "read" && tokens.none { it == "<<<" }) return true
            if (first == "ssh") {
                // Interactive SSH login if there is no non-option command after host
                val nonFlags = tokens.drop(1).filterNot { it.startsWith("-") }
                if (nonFlags.size <= 1) return true
            }
            if (first in bareReplNames) {
                val args = tokens.drop(1)
                val hasScriptOrInline = args.any {
                    it == "-c" || it == "-e" || it == "-m" || it == "-V" || it == "--version" ||
                        it == "-h" || it == "--help" || !it.startsWith("-")
                }
                val hasPipedStdin = segments.size > 1 && seg != segments.first()
                if (!hasScriptOrInline && !hasPipedStdin && !trimmed.contains("<<")) {
                    return true
                }
            }
        }
        return false
    }

    fun isBackgroundServerOrWatcher(rawCommand: String, explicitFlag: Boolean = false): Boolean {
        if (explicitFlag) return true
        val trimmed = rawCommand.trim()
        if (trimmed.endsWith(" &")) return true
        return backgroundServerPatterns.any { it.containsMatchIn(trimmed) }
    }

    fun deriveLogName(rawCommand: String): String {
        val firstTokens = tokenizeWhitespace(rawCommand.trim())
            .take(3)
            .joinToString("_") { it.substringAfterLast('/') }
            .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
            .trim('_')
            .take(32)
        return firstTokens.ifBlank { "server" }
    }

    fun wrapBackgroundNoHup(rawCommand: String, requestedName: String? = null): Pair<String, String> {
        val safeName = (requestedName?.trim()?.takeIf { it.isNotEmpty() } ?: deriveLogName(rawCommand))
            .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
            .trim('_')
            .ifBlank { "process" }
        val logRelPath = ".aton/logs/$safeName.log"
        val cleanCmd = rawCommand.trim().removeSuffix("&").trim()
        val wrapped = "mkdir -p .aton/logs && nohup bash -lc ${shellSingleQuote(cleanCmd)} > $logRelPath 2>&1 < /dev/null & echo \$!"
        return wrapped to logRelPath
    }

    fun shellSingleQuote(value: String): String {
        return "'" + value.replace("'", "'\"'\"'") + "'"
    }

    internal fun tokenizeWhitespace(input: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        var escape = false
        for (ch in input) {
            when {
                escape -> {
                    cur.append(ch)
                    escape = false
                }
                ch == '\\' && quote != '\'' -> escape = true
                quote != null -> {
                    if (ch == quote) quote = null else cur.append(ch)
                }
                ch == '\'' || ch == '"' -> quote = ch
                ch.isWhitespace() -> {
                    if (cur.isNotEmpty()) {
                        out.add(cur.toString())
                        cur.clear()
                    }
                }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }
}
