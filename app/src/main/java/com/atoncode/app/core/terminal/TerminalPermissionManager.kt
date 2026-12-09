package com.atoncode.app.core.terminal

import com.atoncode.app.core.agent.AgentPermissionManager
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.CommandRiskLevel
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.TerminalApprovalMode
import com.atoncode.app.domain.model.TerminalCommandCategory
import java.io.File
import java.nio.file.Files

object TerminalSecretRedactor {
    private val patterns = listOf(
        Regex("""(?:sk-[A-Za-z0-9_\-]{12,}|AIza[0-9A-Za-z_\-]{20,}|gh[pousr]_[A-Za-z0-9_]{12,}|github_pat_[A-Za-z0-9_]{16,}|xox[baprs]-[A-Za-z0-9\-]{10,})"""),
        Regex("""(?:Bearer|Basic)\s+[A-Za-z0-9._\-=+/]{10,}""", RegexOption.IGNORE_CASE),
        Regex("""(?i)\b(api[_-]?key|secret|token|password|passwd|auth(?:orization)?)\s*([=:])\s*([^\s'"]+|'[^']*'|"[^"]*")""")
    )

    fun redact(input: String): String {
        var result = patterns[0].replace(input, "[REDACTED]")
        result = patterns[1].replace(result, "[REDACTED_AUTH]")
        result = patterns[2].replace(result) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}[REDACTED]"
        }
        return result
    }
}

object ShellCommandParser {
    private val redirectionTokens = setOf(">", ">>", "<", "<<", "<<<", "1>", "1>>", "2>", "2>>", "&>", "&>>")
    private val chainingOperators = setOf(";", "&&", "||", "|", "&")

    fun parse(rawCommand: String): ParsedShellCommand {
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) {
            return ParsedShellCommand(rawCommand, emptyList(), parseError = "Command cannot be empty.")
        }
        if (trimmed.contains('\u0000')) {
            return ParsedShellCommand(rawCommand, emptyList(), parseError = "Null bytes are not permitted in commands.")
        }
        if (trimmed.contains('\n') || trimmed.contains('\r')) {
            return ParsedShellCommand(
                rawCommand = rawCommand,
                segments = emptyList(),
                hasNewlines = true,
                parseError = "Multiline shell scripts with embedded newlines are blocked for security; execute one validated command at a time."
            )
        }

        val rawTokens = mutableListOf<String>()
        val current = StringBuilder()
        var inSingleQuote = false
        var inDoubleQuote = false
        var escaped = false
        var hasCommandSubstitution = false
        var tokenStarted = false

        fun flushToken() {
            if (tokenStarted || current.isNotEmpty()) {
                rawTokens.add(current.toString())
                current.clear()
                tokenStarted = false
            }
        }

        var i = 0
        while (i < trimmed.length) {
            val c = trimmed[i]
            if (escaped) {
                current.append(c)
                tokenStarted = true
                escaped = false
                i++
                continue
            }

            if (inSingleQuote) {
                if (c == '\'') {
                    inSingleQuote = false
                } else {
                    current.append(c)
                }
                tokenStarted = true
                i++
                continue
            }

            if (c == '\\') {
                escaped = true
                tokenStarted = true
                i++
                continue
            }

            if (c == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote
                tokenStarted = true
                i++
                continue
            }

            if (c == '\'' && !inDoubleQuote) {
                inSingleQuote = true
                tokenStarted = true
                i++
                continue
            }

            // Detect command substitution / expansion outside single quotes
            if (c == '`' || (c == '$' && i + 1 < trimmed.length && (trimmed[i + 1] == '(' || trimmed[i + 1] == '{'))) {
                hasCommandSubstitution = true
            }
            if (!inDoubleQuote && (c == '<' || c == '>') && i + 1 < trimmed.length && trimmed[i + 1] == '(') {
                hasCommandSubstitution = true
            }

            if (!inDoubleQuote) {
                if (c.isWhitespace()) {
                    flushToken()
                    i++
                    continue
                }
                val twoChar = if (i + 1 < trimmed.length) trimmed.substring(i, i + 2) else ""
                if (twoChar == "&&" || twoChar == "||" || twoChar == ">>" || twoChar == "<<") {
                    flushToken()
                    rawTokens.add(twoChar)
                    i += 2
                    continue
                }
                if (c == ';' || c == '|' || c == '&' || c == '>' || c == '<') {
                    flushToken()
                    rawTokens.add(c.toString())
                    i++
                    continue
                }
            }

            current.append(c)
            tokenStarted = true
            i++
        }

        if (escaped) {
            return ParsedShellCommand(rawCommand, emptyList(), hasCommandSubstitution, parseError = "Trailing escape character in command.")
        }
        if (inSingleQuote || inDoubleQuote) {
            return ParsedShellCommand(rawCommand, emptyList(), hasCommandSubstitution, parseError = "Unclosed quote in command.")
        }
        flushToken()

        // Split tokens into segments across ; && || | &
        val segments = mutableListOf<ParsedShellSegment>()
        val segmentBuf = mutableListOf<String>()
        var hasChaining = false
        var anyRedirection = false

        fun finalizeSegment() {
            if (segmentBuf.isEmpty()) return
            val cmdTokens = mutableListOf<String>()
            val redirTargets = mutableListOf<String>()
            var segRedir = false
            var idx = 0
            while (idx < segmentBuf.size) {
                val tok = segmentBuf[idx]
                if (tok in redirectionTokens) {
                    segRedir = true
                    anyRedirection = true
                    if (idx + 1 < segmentBuf.size) {
                        redirTargets.add(segmentBuf[idx + 1])
                        idx += 2
                        continue
                    }
                } else if (tok.startsWith(">") || tok.startsWith("<")) {
                    segRedir = true
                    anyRedirection = true
                    redirTargets.add(tok.trimStart('>', '<'))
                } else {
                    cmdTokens.add(tok)
                }
                idx++
            }
            if (cmdTokens.isNotEmpty()) {
                val exe = cmdTokens.first()
                segments.add(
                    ParsedShellSegment(
                        tokens = cmdTokens,
                        executable = exe,
                        arguments = cmdTokens.drop(1),
                        hasRedirection = segRedir,
                        redirectionTargets = redirTargets
                    )
                )
            }
            segmentBuf.clear()
        }

        for (tok in rawTokens) {
            if (tok in chainingOperators) {
                hasChaining = true
                if (segmentBuf.isEmpty()) {
                    return ParsedShellCommand(rawCommand, emptyList(), hasCommandSubstitution, hasChaining, anyRedirection, parseError = "Unexpected operator '$tok'.")
                }
                finalizeSegment()
            } else {
                segmentBuf.add(tok)
            }
        }
        finalizeSegment()

        if (segments.isEmpty()) {
            return ParsedShellCommand(rawCommand, emptyList(), hasCommandSubstitution, hasChaining, anyRedirection, parseError = "No executable command found.")
        }

        return ParsedShellCommand(
            rawCommand = rawCommand,
            segments = segments,
            hasCommandSubstitution = hasCommandSubstitution,
            hasChainingOrPipe = hasChaining,
            hasRedirection = anyRedirection
        )
    }
}

object WorkingDirectoryValidator {
    private val alwaysBlockedSystemPrefixes = listOf(
        "/system", "/vendor", "/product", "/apex", "/proc", "/sys", "/dev",
        "/etc", "/root", "/sbin", "/mnt/runtime",
        "/data/app", "/data/misc", "/data/system", "/data/local"
    )

    private val appDataContainerPrefixes = listOf(
        "/data/data", "/data/user", "/data/user_de"
    )

    private val blockedAppPrivateSegments = setOf(
        "shared_prefs", "databases", "no_backup", "code_cache", "lib", "oat"
    )

    fun isProtectedPathString(rawPath: String): Boolean {
        val norm = rawPath.trim().replace('\\', '/')
        if (norm.isEmpty()) return false
        if (norm == "/" || norm == "~" || norm.startsWith("~/")) return norm == "/"
        val lower = norm.lowercase()
        if (alwaysBlockedSystemPrefixes.any { prefix -> lower == prefix || lower.startsWith("$prefix/") }) {
            return true
        }
        if (appDataContainerPrefixes.any { prefix -> lower == prefix || lower.startsWith("$prefix/") }) {
            return true
        }
        val segs = lower.split('/').filter { it.isNotEmpty() }
        if (segs.any { it in blockedAppPrivateSegments }) return true
        return false
    }

    private fun isAlwaysBlockedSystemPath(rawPath: String): Boolean {
        val norm = rawPath.trim().replace('\\', '/')
        if (norm.isEmpty()) return false
        if (norm == "/") return true
        val lower = norm.lowercase()
        if (alwaysBlockedSystemPrefixes.any { prefix -> lower == prefix || lower.startsWith("$prefix/") }) {
            return true
        }
        val segs = lower.split('/').filter { it.isNotEmpty() }
        return segs.any { it in blockedAppPrivateSegments }
    }

    private fun isValidAllowedRoot(canonicalRoot: File): Boolean {
        val norm = canonicalRoot.path.replace('\\', '/').lowercase()
        if (isAlwaysBlockedSystemPath(norm)) return false
        // Never treat broad /data/user or /data/data containers themselves as allowed roots
        if (appDataContainerPrefixes.any { prefix -> norm == prefix }) return false
        val segs = norm.split('/').filter { it.isNotEmpty() }
        if (norm.startsWith("/data/data/") && segs.size < 4) return false
        if ((norm.startsWith("/data/user/") || norm.startsWith("/data/user_de/")) && segs.size < 5) return false
        return true
    }

    private fun isInsideValidAllowedRoots(canonicalFile: File, canonicalRoots: List<File>): Boolean {
        val filePath = canonicalFile.toPath().normalize()
        return canonicalRoots.any { root ->
            isValidAllowedRoot(root) && filePath.startsWith(root.toPath().normalize())
        }
    }

    fun validateDirectory(targetDir: File, allowedRoots: List<File>): Result<File> = runCatching {
        require(allowedRoots.isNotEmpty()) { "No allowed working directory roots configured." }
        val pathStr = targetDir.path
        require(!pathStr.contains('\u0000')) { "Invalid path characters." }
        if (isAlwaysBlockedSystemPath(pathStr)) {
            throw SecurityException("Access to protected system or private app directory is blocked: $pathStr")
        }

        val canonicalTarget = targetDir.canonicalFile
        if (isAlwaysBlockedSystemPath(canonicalTarget.path)) {
            throw SecurityException("Resolved directory points to a protected path: ${canonicalTarget.path}")
        }

        val canonicalRoots = allowedRoots.map { it.canonicalFile }.filter { isValidAllowedRoot(it) }
        val matchingRoot = canonicalRoots.firstOrNull { root ->
            canonicalTarget.toPath().normalize().startsWith(root.toPath().normalize())
        } ?: throw SecurityException("Working directory '${targetDir.path}' is outside allowed project/workspace roots.")

        require(targetDir.exists() && targetDir.isDirectory) { "Directory does not exist: $pathStr" }

        // Walk segments from matching root to target checking for symlinks
        val rel = matchingRoot.toPath().normalize().relativize(canonicalTarget.toPath().normalize())
        var cursor = matchingRoot
        if (Files.isSymbolicLink(cursor.toPath())) {
            throw SecurityException("Symbolic link working directory root is not allowed.")
        }
        for (part in rel) {
            val seg = part.toString()
            if (seg.isEmpty() || seg == ".") continue
            cursor = File(cursor, seg)
            if (Files.isSymbolicLink(cursor.toPath())) {
                throw SecurityException("Symbolic links are not permitted in working directory path: ${cursor.path}")
            }
            if (seg.lowercase() in blockedAppPrivateSegments) {
                throw SecurityException("Access to protected app directory '$seg' is blocked.")
            }
        }
        canonicalTarget
    }

    /**
     * Checks command arguments and redirection targets to ensure none reference protected system paths,
     * app private directories, or escape allowedRoots via .. traversal or symlinks.
     */
    fun findPathViolationInArguments(
        tokens: List<String>,
        workingDir: File,
        allowedRoots: List<File>
    ): String? {
        val canonicalRoots = allowedRoots.map { it.canonicalFile }.filter { isValidAllowedRoot(it) }
        val canonicalWorkDir = workingDir.canonicalFile

        for (rawTok in tokens) {
            val candidates = extractPathCandidates(rawTok)
            for (candidate in candidates) {
                if (candidate.isEmpty()) continue
                if (candidate.contains('\u0000')) return "Null byte detected in path argument."
                if (candidate == "~" || candidate.startsWith("~/")) {
                    return "Home directory shortcut '$candidate' outside allowed workspace is blocked."
                }
                if (isAlwaysBlockedSystemPath(candidate)) {
                    return "Blocked access to protected path: $candidate"
                }

                // Resolve absolute or relative path candidates containing slashes or traversal markers
                if (candidate.startsWith("/") || candidate.contains("..")) {
                    val resolved = if (candidate.startsWith("/")) {
                        File(candidate)
                    } else {
                        File(canonicalWorkDir, candidate)
                    }
                    val canonical = runCatching { resolved.canonicalFile }.getOrNull()
                        ?: return "Unable to resolve path safely: $candidate"
                    if (isAlwaysBlockedSystemPath(canonical.path)) {
                        return "Resolved path targets protected directory: ${canonical.path}"
                    }
                    if (!isInsideValidAllowedRoots(canonical, canonicalRoots)) {
                        return "Path '$candidate' escapes allowed workspace/project boundaries."
                    }
                    if (Files.isSymbolicLink(resolved.toPath())) {
                        return "Symbolic link target is blocked: $candidate"
                    }
                } else {
                    if (isProtectedPathString(candidate)) {
                        return "Blocked access to protected path: $candidate"
                    }
                    // Check even single-segment symlink inside workingDir (e.g. `cat secret_link`)
                    val localFile = File(canonicalWorkDir, candidate)
                    if (Files.isSymbolicLink(localFile.toPath())) {
                        val targetCanon = runCatching { localFile.canonicalFile }.getOrNull()
                        val inside = targetCanon != null && isInsideValidAllowedRoots(targetCanon, canonicalRoots)
                        if (!inside) {
                            return "Symbolic link '$candidate' points outside allowed roots."
                        }
                    }
                }
            }
        }
        return null
    }

    private fun extractPathCandidates(token: String): List<String> {
        if (token.isEmpty()) return emptyList()
        if (token == "-" || token == "--") return emptyList()
        if (token.startsWith("-") && token.contains('=')) {
            return listOf(token.substringAfter('='))
        }
        if (token.startsWith("-")) {
            // Flag like -rf or -la (except if it has / like -I/system/...)
            val slashIdx = token.indexOf('/')
            return if (slashIdx >= 0) listOf(token.substring(slashIdx)) else emptyList()
        }
        return listOf(token)
    }
}

data class CommandClassification(
    val riskLevel: CommandRiskLevel,
    val category: TerminalCommandCategory,
    val reason: String,
    val involvesSensitiveFile: Boolean = false
)

object CommandRiskClassifier {
    private val blockedExecutables = setOf(
        "su", "sudo", "doas", "magisk", "tsu", "pkexec", "run-as",
        "chroot", "nsenter", "mount", "umount", "insmod", "rmmod", "modprobe",
        "setenforce", "reboot", "shutdown", "poweroff", "halt", "mkfs", "fdisk", "dd"
    )

    /**
     * Shells and shell builtins that can run arbitrary code from a string, which
     * would hide what actually executes from this classifier.
     *
     * An agent must never get them: it could turn `bash -c "rm -rf /"` into a
     * single "moderate" command. A human at the terminal is different — it is
     * their own machine and the interactive terminal genuinely needs `bash`.
     * Those are returned as [CommandRiskLevel.HIGH_RISK] so the normal approval
     * dialog is shown instead of a dead end.
     */
    private val shellExecutables = setOf("sh", "bash", "zsh", "ash", "dash", "ksh", "mksh")

    private val evalBuiltins = setOf("eval", "exec", "source", ".")

    private val safeReadOnly = setOf(
        "pwd", "echo", "printf", "ls", "dir", "whoami", "id", "uname", "date",
        "which", "command", "basename", "dirname", "realpath", "true", "false", "test", "["
    )

    private val lowRiskReadOnly = setOf(
        "cat", "head", "tail", "grep", "egrep", "fgrep", "rg", "wc", "sort", "uniq",
        "diff", "cmp", "stat", "file", "tree", "cut", "tr", "nl", "od", "hexdump", "md5sum", "sha256sum"
    )

    private val fileModificationCmds = setOf(
        "mkdir", "cp", "mv", "touch", "ln", "install", "tee"
    )

    private val destructiveCmds = setOf(
        "rm", "rmdir", "shred", "unlink", "truncate"
    )

    private val networkCmds = setOf(
        "curl", "wget", "nc", "ncat", "netcat", "ssh", "scp", "sftp", "ftp", "telnet",
        "ping", "ping6", "dig", "nslookup", "host", "traceroute", "rsync"
    )

    private val packageManagers = setOf(
        "pip", "pip3", "pkg", "apt", "apt-get", "dpkg", "apk", "gem", "conda", "brew", "yum", "dnf"
    )

    private val buildTools = setOf(
        "gradle", "gradlew", "./gradlew", "mvn", "kotlinc", "javac", "java",
        "python", "python3", "node", "npm", "npx", "yarn", "pnpm", "pytest", "cargo", "go", "make", "cmake"
    )

    private val systemModCmds = setOf(
        "chmod", "chown", "chgrp", "kill", "killall", "pkill", "export", "unset", "ulimit", "env", "printenv"
    )

    fun classify(
        parsed: ParsedShellCommand,
        workingDir: File,
        allowedRoots: List<File>,
        /**
         * True when a person typed the command in the terminal UI. Agent-issued
         * commands keep the stricter, non-negotiable rules.
         */
        interactive: Boolean = true
    ): CommandClassification {
        if (parsed.parseError != null) {
            return CommandClassification(
                riskLevel = CommandRiskLevel.BLOCKED,
                category = TerminalCommandCategory.SYSTEM_MODIFICATION,
                reason = parsed.parseError
            )
        }
        if (parsed.hasNewlines) {
            return CommandClassification(
                riskLevel = CommandRiskLevel.BLOCKED,
                category = TerminalCommandCategory.SYSTEM_MODIFICATION,
                reason = "Embedded newlines are blocked."
            )
        }
        if (parsed.hasCommandSubstitution) {
            return CommandClassification(
                riskLevel = CommandRiskLevel.BLOCKED,
                category = TerminalCommandCategory.SYSTEM_MODIFICATION,
                reason = "Command substitution (`...`, $(...), process substitution) is blocked to prevent permission bypass."
            )
        }

        var highestRisk = CommandRiskLevel.SAFE
        var primaryCategory = TerminalCommandCategory.READ_ONLY
        val reasons = mutableListOf<String>()
        var sensitiveHit = false

        fun bump(risk: CommandRiskLevel, cat: TerminalCommandCategory, reason: String) {
            if (risk.severityOrder > highestRisk.severityOrder) {
                highestRisk = risk
                primaryCategory = cat
            } else if (risk.severityOrder == highestRisk.severityOrder && cat == TerminalCommandCategory.DESTRUCTIVE) {
                primaryCategory = cat
            }
            reasons.add(reason)
        }

        for (seg in parsed.segments) {
            val allPathCheckTokens = seg.arguments + seg.redirectionTargets
            val pathViolation = WorkingDirectoryValidator.findPathViolationInArguments(
                tokens = allPathCheckTokens,
                workingDir = workingDir,
                allowedRoots = allowedRoots
            )
            if (pathViolation != null) {
                return CommandClassification(
                    riskLevel = CommandRiskLevel.BLOCKED,
                    category = TerminalCommandCategory.SYSTEM_MODIFICATION,
                    reason = pathViolation
                )
            }

            if (allPathCheckTokens.any { AgentPermissionManager.isSensitiveProjectPath(it.trimStart('/', '.').ifEmpty { it }) || it.contains(".env") || it.endsWith(".keystore") || it.endsWith(".jks") }) {
                sensitiveHit = true
            }

            val exeName = seg.executable.substringAfterLast('/').lowercase()
            val args = seg.arguments
            val lowerArgs = args.map { it.lowercase() }

            when {
                exeName in blockedExecutables || (exeName in evalBuiltins && !interactive) -> {
                    return CommandClassification(
                        riskLevel = CommandRiskLevel.BLOCKED,
                        category = TerminalCommandCategory.SYSTEM_MODIFICATION,
                        reason = "Blocked privileged or unsafe command '$exeName'."
                    )
                }

                exeName in evalBuiltins -> {
                    bump(
                        CommandRiskLevel.HIGH_RISK,
                        TerminalCommandCategory.SYSTEM_MODIFICATION,
                        "Shell builtin '$exeName' re-interprets its arguments as code; explicit confirmation required."
                    )
                }

                exeName in shellExecutables && !interactive -> {
                    return CommandClassification(
                        riskLevel = CommandRiskLevel.BLOCKED,
                        category = TerminalCommandCategory.SYSTEM_MODIFICATION,
                        reason = "Nested shell invocation ('$exeName') is blocked to preserve argument inspection."
                    )
                }

                exeName in shellExecutables -> {
                    // A person typed this: allow it through the approval dialog
                    // rather than refusing outright. Never auto-allowed (HIGH_RISK).
                    bump(
                        CommandRiskLevel.HIGH_RISK,
                        TerminalCommandCategory.SYSTEM_MODIFICATION,
                        "Shell '$exeName' runs further commands that are not inspected; explicit confirmation required."
                    )
                }

                exeName == "env" && args.any { !it.contains('=') && !it.startsWith("-") } -> {
                    return CommandClassification(
                        riskLevel = CommandRiskLevel.BLOCKED,
                        category = TerminalCommandCategory.SYSTEM_MODIFICATION,
                        reason = "Wrapping subcommands via 'env' is blocked."
                    )
                }

                exeName == "xargs" -> {
                    val nestedTarget = args.firstOrNull { !it.startsWith("-") }?.substringAfterLast('/')?.lowercase()
                    if (nestedTarget in destructiveCmds || nestedTarget in blockedExecutables || nestedTarget in shellExecutables) {
                        bump(CommandRiskLevel.HIGH_RISK, TerminalCommandCategory.DESTRUCTIVE, "xargs invoking '$nestedTarget' is high risk.")
                    } else {
                        bump(CommandRiskLevel.MODERATE_RISK, TerminalCommandCategory.FILE_MODIFICATION, "xargs executes dynamic arguments.")
                    }
                }

                exeName == "find" -> {
                    if (lowerArgs.any { it == "-exec" || it == "-execdir" || it == "-ok" || it == "-delete" }) {
                        bump(CommandRiskLevel.HIGH_RISK, TerminalCommandCategory.DESTRUCTIVE, "find with -exec/-delete can modify or delete files.")
                    } else {
                        bump(CommandRiskLevel.LOW_RISK, TerminalCommandCategory.READ_ONLY, "Read-only directory search (find).")
                    }
                }

                exeName in destructiveCmds -> {
                    if (args.any { it == "/" || it == "*" || it == "." || it == "./" || it == ".." }) {
                        return CommandClassification(
                            riskLevel = CommandRiskLevel.BLOCKED,
                            category = TerminalCommandCategory.DESTRUCTIVE,
                            reason = "Broad destructive target ('${args.joinToString(" ")}') is blocked."
                        )
                    }
                    bump(CommandRiskLevel.HIGH_RISK, TerminalCommandCategory.DESTRUCTIVE, "Destructive command '$exeName' requires confirmation.")
                }

                exeName in networkCmds -> {
                    bump(CommandRiskLevel.HIGH_RISK, TerminalCommandCategory.NETWORK, "Network command '$exeName' requires explicit approval.")
                }

                exeName in packageManagers -> {
                    val sub = lowerArgs.firstOrNull { !it.startsWith("-") }
                    if (sub in setOf("list", "show", "freeze", "info", "search", "--version", "-v")) {
                        bump(CommandRiskLevel.LOW_RISK, TerminalCommandCategory.READ_ONLY, "Read-only package inspection ($exeName $sub).")
                    } else {
                        bump(CommandRiskLevel.HIGH_RISK, TerminalCommandCategory.PACKAGE_INSTALL, "Package manager operation '$exeName' requires explicit approval.")
                    }
                }

                exeName == "git" -> {
                    val sub = lowerArgs.firstOrNull { !it.startsWith("-") } ?: ""
                    when {
                        sub in setOf("status", "log", "diff", "show", "rev-parse", "ls-files", "tag", "remote") -> {
                            bump(CommandRiskLevel.LOW_RISK, TerminalCommandCategory.GIT, "Read-only git command ($sub).")
                        }
                        sub == "branch" && !lowerArgs.contains("-d") && !lowerArgs.contains("-D") && !lowerArgs.contains("--delete") -> {
                            bump(CommandRiskLevel.LOW_RISK, TerminalCommandCategory.GIT, "Read-only git branch listing.")
                        }
                        sub in setOf("push", "pull", "fetch", "clone") -> {
                            bump(CommandRiskLevel.HIGH_RISK, TerminalCommandCategory.NETWORK, "Git network operation ($sub) requires explicit approval.")
                        }
                        sub == "clean" || (sub == "reset" && lowerArgs.contains("--hard")) || (sub == "branch" && lowerArgs.any { it == "-d" || it == "-D" }) -> {
                            bump(CommandRiskLevel.HIGH_RISK, TerminalCommandCategory.DESTRUCTIVE, "Destructive git operation ($sub) requires explicit approval.")
                        }
                        else -> {
                            bump(CommandRiskLevel.MODERATE_RISK, TerminalCommandCategory.GIT, "Git working-tree modification ($sub).")
                        }
                    }
                }

                exeName in setOf("npm", "yarn", "pnpm") -> {
                    val sub = lowerArgs.firstOrNull { !it.startsWith("-") } ?: ""
                    if (sub in setOf("install", "i", "add", "remove", "uninstall", "update", "upgrade", "publish")) {
                        bump(CommandRiskLevel.HIGH_RISK, TerminalCommandCategory.PACKAGE_INSTALL, "Package operation '$exeName $sub' requires explicit approval.")
                    } else {
                        bump(CommandRiskLevel.MODERATE_RISK, TerminalCommandCategory.BUILD, "Build tool command '$exeName $sub'.")
                    }
                }

                exeName in setOf("python", "python3", "node") -> {
                    if (lowerArgs.any { it == "-c" || it == "-e" || it == "--eval" }) {
                        bump(CommandRiskLevel.HIGH_RISK, TerminalCommandCategory.BUILD, "Inline code execution ($exeName) requires explicit approval.")
                    } else if (lowerArgs == listOf("--version") || lowerArgs == listOf("-v")) {
                        bump(CommandRiskLevel.SAFE, TerminalCommandCategory.READ_ONLY, "Runtime version check.")
                    } else {
                        bump(CommandRiskLevel.MODERATE_RISK, TerminalCommandCategory.BUILD, "Runtime script execution ($exeName).")
                    }
                }

                exeName in buildTools -> {
                    bump(CommandRiskLevel.MODERATE_RISK, TerminalCommandCategory.BUILD, "Build/compiler tool '$exeName'.")
                }

                exeName == "sed" -> {
                    if (lowerArgs.any { it == "-i" || it.startsWith("-i") || it == "--in-place" }) {
                        bump(CommandRiskLevel.MODERATE_RISK, TerminalCommandCategory.FILE_MODIFICATION, "In-place file edit (sed -i).")
                    } else {
                        bump(CommandRiskLevel.LOW_RISK, TerminalCommandCategory.READ_ONLY, "Stream read/transform (sed).")
                    }
                }

                exeName == "chmod" -> {
                    if (lowerArgs.any { it.contains("+s") || it.contains("47") || it.contains("27") }) {
                        return CommandClassification(
                            riskLevel = CommandRiskLevel.BLOCKED,
                            category = TerminalCommandCategory.SYSTEM_MODIFICATION,
                            reason = "Setuid/setgid chmod flags are blocked."
                        )
                    }
                    bump(CommandRiskLevel.MODERATE_RISK, TerminalCommandCategory.SYSTEM_MODIFICATION, "File permission modification (chmod).")
                }

                exeName in systemModCmds -> {
                    if (exeName in setOf("env", "printenv")) {
                        bump(CommandRiskLevel.LOW_RISK, TerminalCommandCategory.READ_ONLY, "Inspect sanitized environment variables.")
                    } else {
                        bump(CommandRiskLevel.HIGH_RISK, TerminalCommandCategory.SYSTEM_MODIFICATION, "System/process command '$exeName'.")
                    }
                }

                exeName in fileModificationCmds -> {
                    bump(CommandRiskLevel.MODERATE_RISK, TerminalCommandCategory.FILE_MODIFICATION, "File/directory modification ($exeName).")
                }

                exeName in lowRiskReadOnly -> {
                    bump(CommandRiskLevel.LOW_RISK, TerminalCommandCategory.READ_ONLY, "File/stream inspection ($exeName).")
                }

                exeName in safeReadOnly -> {
                    bump(CommandRiskLevel.SAFE, TerminalCommandCategory.READ_ONLY, "Safe read-only command ($exeName).")
                }

                else -> {
                    // If invoking a script inside allowedRoots (e.g. ./script.sh) -> MODERATE_RISK; otherwise HIGH_RISK
                    val isLocalPath = seg.executable.startsWith("./")
                    if (isLocalPath) {
                        bump(CommandRiskLevel.MODERATE_RISK, TerminalCommandCategory.BUILD, "Local workspace executable '${seg.executable}'.")
                    } else {
                        bump(CommandRiskLevel.HIGH_RISK, TerminalCommandCategory.SYSTEM_MODIFICATION, "Unrecognized executable '$exeName' requires explicit approval.")
                    }
                }
            }

            if (seg.hasRedirection && highestRisk.severityOrder < CommandRiskLevel.MODERATE_RISK.severityOrder) {
                bump(CommandRiskLevel.MODERATE_RISK, TerminalCommandCategory.FILE_MODIFICATION, "Output redirection modifies target files.")
            }
        }

        if (sensitiveHit && highestRisk.severityOrder < CommandRiskLevel.HIGH_RISK.severityOrder) {
            highestRisk = CommandRiskLevel.HIGH_RISK
            reasons.add("Targets sensitive file (.env, keystore, or credentials); explicit confirmation required.")
        }

        return CommandClassification(
            riskLevel = highestRisk,
            category = primaryCategory,
            reason = reasons.distinct().joinToString(" ").ifBlank { "Classified as ${highestRisk.label}." },
            involvesSensitiveFile = sensitiveHit
        )
    }
}

/**
 * Combines AgentPermissionManager global/project EXECUTE_COMMANDS rules with command-level
 * parsing, risk classification, working directory confinement, and TerminalApprovalMode.
 */
class TerminalPermissionManager(
    private val rulesProvider: suspend () -> List<PermissionRuleEntity>,
    private val ruleSaver: suspend (PermissionRuleEntity) -> Unit,
    private val projectRulesProvider: suspend (String?) -> List<PermissionRuleEntity> = { emptyList() }
) {
    companion object {
        fun categoryRuleKey(category: TerminalCommandCategory): String = "TERM_${category.name}"

        fun isAlwaysAllowPermitted(classification: CommandClassification): Boolean {
            if (classification.involvesSensitiveFile) return false
            if (classification.riskLevel == CommandRiskLevel.HIGH_RISK || classification.riskLevel == CommandRiskLevel.BLOCKED) return false
            return classification.category !in setOf(
                TerminalCommandCategory.DESTRUCTIVE,
                TerminalCommandCategory.PACKAGE_INSTALL,
                TerminalCommandCategory.NETWORK,
                TerminalCommandCategory.SYSTEM_MODIFICATION
            )
        }
    }

    suspend fun evaluate(
        rawCommand: String,
        workingDir: File,
        allowedRoots: List<File>,
        approvalMode: TerminalApprovalMode,
        agentMode: AgentMode? = null,
        agentPermissionMode: PermissionMode? = null,
        projectId: String? = null,
        initiatedByAgent: Boolean = false,
        sessionApprovedCategories: Set<TerminalCommandCategory> = emptySet()
    ): TerminalPermissionEvaluation {
        val sanitizedCmd = TerminalSecretRedactor.redact(rawCommand.trim())

        // 1. Validate working directory first
        val dirValidation = WorkingDirectoryValidator.validateDirectory(workingDir, allowedRoots)
        if (dirValidation.isFailure) {
            val msg = dirValidation.exceptionOrNull()?.message ?: "Invalid working directory."
            return TerminalPermissionEvaluation(
                outcome = TerminalPermissionOutcome.BLOCKED,
                riskLevel = CommandRiskLevel.BLOCKED,
                category = TerminalCommandCategory.SYSTEM_MODIFICATION,
                reason = msg,
                workingDirectory = workingDir.path,
                sanitizedCommand = sanitizedCmd
            )
        }
        val canonicalDir = dirValidation.getOrThrow()

        // 2. Parse & classify command risk
        val parsed = ShellCommandParser.parse(rawCommand)
        val classification = CommandRiskClassifier.classify(
            parsed,
            canonicalDir,
            allowedRoots,
            // A person at the terminal is trusted with `bash`/`eval` (approval
            // still applies); an agent is not, because it hides what runs.
            interactive = !initiatedByAgent
        )

        if (classification.riskLevel == CommandRiskLevel.BLOCKED) {
            return TerminalPermissionEvaluation(
                outcome = TerminalPermissionOutcome.BLOCKED,
                riskLevel = CommandRiskLevel.BLOCKED,
                category = classification.category,
                reason = classification.reason,
                workingDirectory = canonicalDir.path,
                sanitizedCommand = sanitizedCmd
            )
        }

        // 3. Enforce AI Agent Plan Mode & Read-Only Mode boundaries
        if (initiatedByAgent && agentMode == AgentMode.PLAN) {
            return TerminalPermissionEvaluation(
                outcome = TerminalPermissionOutcome.DENY,
                riskLevel = classification.riskLevel,
                category = classification.category,
                reason = "Plan Mode is read-only and blocks terminal command execution.",
                workingDirectory = canonicalDir.path,
                sanitizedCommand = sanitizedCmd
            )
        }
        if (initiatedByAgent && agentPermissionMode == PermissionMode.ALLOW_READ_ONLY) {
            return TerminalPermissionEvaluation(
                outcome = TerminalPermissionOutcome.DENY,
                riskLevel = classification.riskLevel,
                category = classification.category,
                reason = "Agent permission mode is Read Only; command execution is denied.",
                workingDirectory = canonicalDir.path,
                sanitizedCommand = sanitizedCmd
            )
        }

        // 4. Consult shell:* wildcard rules + AgentPermissionManager EXECUTE_COMMANDS rule & category rules
        val rules = rulesProvider() + projectRulesProvider(projectId)
        val wildcardShellRule = AgentPermissionManager.findLastMatchingWildcardRule(
            rules = rules,
            toolKey = "shell",
            candidates = listOf(rawCommand.trim()),
            isPath = false
        )
        if (wildcardShellRule != null) {
            when (wildcardShellRule.decision) {
                PermissionDecision.DENY.name -> return TerminalPermissionEvaluation(
                    outcome = TerminalPermissionOutcome.DENY,
                    riskLevel = classification.riskLevel,
                    category = classification.category,
                    reason = AgentPermissionManager.DENIED_BY_RULE_MESSAGE,
                    workingDirectory = canonicalDir.path,
                    sanitizedCommand = sanitizedCmd
                )
                PermissionDecision.ALLOW_ONCE.name -> return TerminalPermissionEvaluation(
                    outcome = TerminalPermissionOutcome.REQUIRE_APPROVAL,
                    riskLevel = classification.riskLevel,
                    category = classification.category,
                    reason = "Command requires confirmation by permission rule.",
                    workingDirectory = canonicalDir.path,
                    sanitizedCommand = sanitizedCmd,
                    allowAlwaysOption = isAlwaysAllowPermitted(classification)
                )
                PermissionDecision.ALWAYS_ALLOW.name -> return TerminalPermissionEvaluation(
                    outcome = TerminalPermissionOutcome.ALLOW,
                    riskLevel = classification.riskLevel,
                    category = classification.category,
                    reason = "Allowed by shell permission rule.",
                    workingDirectory = canonicalDir.path,
                    sanitizedCommand = sanitizedCmd,
                    allowAlwaysOption = true
                )
            }
        }

        val execRule = findEffectiveRule(rules, PermissionCategory.EXECUTE_COMMANDS.name, projectId)
        if (execRule?.decision == PermissionDecision.DENY.name) {
            return TerminalPermissionEvaluation(
                outcome = TerminalPermissionOutcome.DENY,
                riskLevel = classification.riskLevel,
                category = classification.category,
                reason = AgentPermissionManager.DENIED_BY_RULE_MESSAGE,
                workingDirectory = canonicalDir.path,
                sanitizedCommand = sanitizedCmd
            )
        }

        val catRuleKey = categoryRuleKey(classification.category)
        val categoryRule = findEffectiveRule(rules, catRuleKey, projectId)
        if (categoryRule?.decision == PermissionDecision.DENY.name) {
            return TerminalPermissionEvaluation(
                outcome = TerminalPermissionOutcome.DENY,
                riskLevel = classification.riskLevel,
                category = classification.category,
                reason = AgentPermissionManager.DENIED_BY_RULE_MESSAGE,
                workingDirectory = canonicalDir.path,
                sanitizedCommand = sanitizedCmd
            )
        }

        val allowAlwaysOption = isAlwaysAllowPermitted(classification)

        // 5. High-risk, sensitive, destructive, package install, network, or system-mod ALWAYS require explicit approval
        if (!allowAlwaysOption) {
            return TerminalPermissionEvaluation(
                outcome = TerminalPermissionOutcome.REQUIRE_APPROVAL,
                riskLevel = classification.riskLevel,
                category = classification.category,
                reason = classification.reason,
                workingDirectory = canonicalDir.path,
                sanitizedCommand = sanitizedCmd,
                allowAlwaysOption = false
            )
        }

        // 6. Apply TerminalApprovalMode
        return when (approvalMode) {
            TerminalApprovalMode.MANUAL_APPROVAL_ONLY -> TerminalPermissionEvaluation(
                outcome = TerminalPermissionOutcome.REQUIRE_APPROVAL,
                riskLevel = classification.riskLevel,
                category = classification.category,
                reason = "Manual Approval Only requires explicit confirmation for every command.",
                workingDirectory = canonicalDir.path,
                sanitizedCommand = sanitizedCmd,
                allowAlwaysOption = false
            )

            TerminalApprovalMode.ASK_EVERY_TIME -> TerminalPermissionEvaluation(
                outcome = TerminalPermissionOutcome.REQUIRE_APPROVAL,
                riskLevel = classification.riskLevel,
                category = classification.category,
                reason = classification.reason,
                workingDirectory = canonicalDir.path,
                sanitizedCommand = sanitizedCmd,
                allowAlwaysOption = true
            )

            TerminalApprovalMode.ALLOW_SAFE_COMMANDS -> {
                val isSafeReadOnly = classification.category == TerminalCommandCategory.READ_ONLY &&
                    (classification.riskLevel == CommandRiskLevel.SAFE || classification.riskLevel == CommandRiskLevel.LOW_RISK)
                if (isSafeReadOnly) {
                    TerminalPermissionEvaluation(
                        outcome = TerminalPermissionOutcome.ALLOW,
                        riskLevel = classification.riskLevel,
                        category = classification.category,
                        reason = "Safe read-only command auto-allowed.",
                        workingDirectory = canonicalDir.path,
                        sanitizedCommand = sanitizedCmd,
                        allowAlwaysOption = true
                    )
                } else {
                    TerminalPermissionEvaluation(
                        outcome = TerminalPermissionOutcome.REQUIRE_APPROVAL,
                        riskLevel = classification.riskLevel,
                        category = classification.category,
                        reason = classification.reason,
                        workingDirectory = canonicalDir.path,
                        sanitizedCommand = sanitizedCmd,
                        allowAlwaysOption = true
                    )
                }
            }

            TerminalApprovalMode.ALLOW_APPROVED_CATEGORIES -> {
                val categoryAlwaysAllowed = classification.category in sessionApprovedCategories ||
                    categoryRule?.decision == PermissionDecision.ALWAYS_ALLOW.name ||
                    execRule?.decision == PermissionDecision.ALWAYS_ALLOW.name
                if (categoryAlwaysAllowed) {
                    TerminalPermissionEvaluation(
                        outcome = TerminalPermissionOutcome.ALLOW,
                        riskLevel = classification.riskLevel,
                        category = classification.category,
                        reason = "Category '${classification.category.label}' is pre-approved.",
                        workingDirectory = canonicalDir.path,
                        sanitizedCommand = sanitizedCmd,
                        allowAlwaysOption = true
                    )
                } else {
                    TerminalPermissionEvaluation(
                        outcome = TerminalPermissionOutcome.REQUIRE_APPROVAL,
                        riskLevel = classification.riskLevel,
                        category = classification.category,
                        reason = classification.reason,
                        workingDirectory = canonicalDir.path,
                        sanitizedCommand = sanitizedCmd,
                        allowAlwaysOption = true
                    )
                }
            }
        }
    }

    suspend fun persistCategoryDecision(
        category: TerminalCommandCategory,
        scope: String,
        decision: PermissionDecision
    ) {
        val key = categoryRuleKey(category)
        ruleSaver(
            PermissionRuleEntity(
                id = "${scope.lowercase()}_${key.lowercase()}",
                category = key,
                scope = scope,
                decision = decision.name
            )
        )
    }

    private fun findEffectiveRule(
        rules: List<PermissionRuleEntity>,
        categoryKey: String,
        projectId: String?
    ): PermissionRuleEntity? {
        if (!projectId.isNullOrBlank()) {
            rules.firstOrNull { it.scope == projectId && it.category == categoryKey }?.let { return it }
        }
        return rules.firstOrNull { it.scope == "GLOBAL" && it.category == categoryKey }
    }
}
