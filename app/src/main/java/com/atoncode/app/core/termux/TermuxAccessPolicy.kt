package com.atoncode.app.core.termux

import com.atoncode.app.core.agent.AgentPermissionManager
import com.atoncode.app.core.agent.PermissionCheckOutcome
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import java.io.File

enum class TermuxCommandKind {
    READ_ONLY,
    READ_WRITE,
    FULL_ACCESS_GENERAL,
    ALWAYS_ASK,
    ACCESS_LEVEL_CHANGE_REQUEST
}

data class TermuxPolicyEvaluation(
    val outcome: PermissionCheckOutcome,
    val kind: TermuxCommandKind,
    val reason: String,
    val alwaysAskReason: String? = null,
    val requestedAccessChange: TermuxAccessLevel? = null,
    val allowAlwaysOption: Boolean = true
)

/**
 * Pure-JVM policy & classifier enforced inside ATON CODE before any command is sent to Termux.
 * Termux itself does not enforce ATON access levels — ATON enforces them here.
 */
object TermuxAccessPolicy {

    private enum class PathScope {
        INSIDE_PROJECT,
        OUTSIDE_PROJECT,
        AMBIGUOUS
    }

    private data class CommandSegment(
        val text: String,
        val precedingOperator: String
    )

    private data class AccessLimitOutcome(
        val allowed: Boolean,
        val requiresApprovalInReadWrite: Boolean = false,
        val denyReason: String? = null,
        val approvalReason: String? = null,
        val kind: TermuxCommandKind
    )

    private val envAssignRegex = Regex("""^[A-Za-z_][A-Za-z0-9_]*=.*$""")
    private val wrapperCommands = setOf("command", "exec", "builtin", "nohup", "time", "env")

    private val readOnlyCommands = setOf(
        "ls", "ll", "la", "dir", "cat", "head", "tail", "grep", "egrep", "fgrep", "rg",
        "find", "wc", "pwd", "env", "printenv", "which", "whereis", "type",
        "uname", "whoami", "id", "date", "df", "du", "stat", "file", "tree", "ps", "uptime",
        "readlink", "realpath", "basename", "dirname", "echo", "printf", "true", "false",
        "test", "[", "cd", "pushd", "popd"
    )

    private val readOnlyGitSubcommands = setOf(
        "status", "log", "diff", "show", "branch", "tag", "rev-parse", "remote", "ls-files", "describe", "config"
    )

    private val readWriteGitSubcommands = setOf(
        "add", "commit", "pull", "clone", "checkout", "switch", "fetch", "merge", "stash", "init", "restore", "reset"
    )

    private val mutatingFileCommands = setOf(
        "rm", "rmdir", "mv", "cp", "mkdir", "touch", "ln", "chmod", "chown", "install", "truncate"
    )

    private val shellExecutables = setOf("sh", "bash", "zsh", "dash", "ash")

    private val alwaysAskCredentialRegexes = listOf(
        Regex("""(?i)(?:^|[\s/'"`])\.env(?:\.[a-z0-9_-]+)?(?:$|[\s'"`])"""),
        Regex("""(?i)(?:^|[\s/'"`])id_rsa(?:\.pub)?(?:$|[\s'"`])"""),
        Regex("""(?i)(?:^|[\s/'"`])id_ed25519(?:\.pub)?(?:$|[\s'"`])"""),
        Regex("""(?i)[A-Za-z0-9._/\-]+\.(?:pem|key|keystore|jks|p12|pfx)(?:$|[\s'"`])"""),
        Regex("""(?i)(?:^|[\s/'"`])(?:secrets\.properties|google-services\.json|service-account\.json|local\.properties)(?:$|[\s'"`])"""),
        Regex("""(?i)(?:^|[\s/'"`])(?:~/|\${'$'}HOME/)?\.ssh/(?:id_|config|authorized_keys|known_hosts)""")
    )

    private val sensitiveDotfileWriteTargets = listOf(
        "~/.ssh", "\$HOME/.ssh", "/.ssh/",
        "~/.termux", "\$HOME/.termux", "/.termux/",
        "~/.bashrc", "\$HOME/.bashrc",
        "~/.profile", "\$HOME/.profile",
        "~/.zshrc", "\$HOME/.zshrc",
        "~/.bash_profile", "\$HOME/.bash_profile"
    )

    /**
     * Detects plain-language user requests in chat to change ATON's Termux access level.
     * Used ONLY for direct user-typed chat prompts — never on file contents or tool outputs.
     */
    fun detectChatAccessLevelIntent(userMessage: String): TermuxAccessLevel? {
        val lower = userMessage.trim().lowercase()
        if (lower.isEmpty() || lower.length > 140) return null
        val mentionsTermuxOrAccess = "termux" in lower || "access" in lower || "টার্মাক্স" in lower
        if (!mentionsTermuxOrAccess) return null
        val hasChangeVerb = listOf("make", "set", "switch", "change", "give", "allow", "করো", "দাও", "সেট").any { it in lower }
        if (!hasChangeVerb) return null

        return when {
            "read-only" in lower || "read only" in lower || "readonly" in lower -> TermuxAccessLevel.READ_ONLY
            "full access" in lower || "full-access" in lower || ("full" in lower && "termux" in lower) -> TermuxAccessLevel.FULL_ACCESS
            "read & write" in lower || "read and write" in lower || "read-write" in lower || "readwrite" in lower ->
                TermuxAccessLevel.READ_WRITE
            else -> null
        }
    }

    /**
     * Detects shell commands attempting to tamper with ATON preferences or change access levels.
     */
    fun detectAccessLevelTamperAttempt(command: String): TermuxAccessLevel? {
        val lower = command.lowercase()
        if ("termux_access_level" in lower || "aton_preferences" in lower || ("com.atoncode.app" in lower && "shared_prefs" in lower)) {
            return when {
                "read_only" in lower -> TermuxAccessLevel.READ_ONLY
                "full_access" in lower -> TermuxAccessLevel.FULL_ACCESS
                else -> TermuxAccessLevel.READ_WRITE
            }
        }
        return null
    }

    fun detectAlwaysAskReason(command: String, workDir: String? = null): String? {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()

        if (detectAccessLevelTamperAttempt(trimmed) != null) {
            return "Command attempts to alter ATON access level or app preferences."
        }

        // 1. curl|sh / wget|sh piping and base64 -d | shell
        if (Regex("""(?i)\b(?:curl|wget)\b[^|;\n]*\|\s*(?:sudo\s+)?(?:ba|z|da|a)?sh\b""").containsMatchIn(trimmed)) {
            return "Piping remote download directly into a shell (curl|sh / wget|sh) always requires approval."
        }
        if (hasBase64DecodePipedToShell(trimmed)) {
            return "Piping decoded base64 directly into a shell always requires approval."
        }

        // Split into segments and track cd cwd for accurate rm / dotfile / nested script checks
        val segments = splitCommandSegments(trimmed)
        val projectRoot = workDir?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("content://") }
        var currentDir = projectRoot

        for (seg in segments) {
            val rawTokens = TermuxCommandDetector.tokenizeWhitespace(seg.text)
            if (rawTokens.isEmpty()) continue
            val stripped = stripLeadingWrappers(rawTokens)
            if (stripped.isEmpty()) continue
            val exe = stripped.first().substringAfterLast('/').lowercase()
            val args = stripped.drop(1)

            // Update simulated cwd on cd
            if (exe == "cd") {
                val target = args.firstOrNull { !it.startsWith("-") } ?: "~"
                currentDir = resolveNormalizedPath(target, currentDir, projectRoot)
                continue
            }

            // Recursive check inside bash -c / sh -c
            if (exe in shellExecutables && hasInlineCodeFlag(args, "-c")) {
                val inlineCmd = extractFlagValue(args, "-c")
                if (!inlineCmd.isNullOrBlank()) {
                    detectAlwaysAskReason(inlineCmd, currentDir ?: projectRoot)?.let { return it }
                }
            }

            // Recursive check inside sudo / su -c
            if (exe == "sudo" || exe == "su") {
                val inner = if (exe == "su") {
                    extractFlagValue(args, "-c")
                } else {
                    args.dropWhile { it.startsWith("-") }.joinToString(" ")
                }
                if (!inner.isNullOrBlank()) {
                    detectAlwaysAskReason(inner, currentDir ?: projectRoot)?.let { return it }
                }
            }

            // 2. rm -rf / delete outside project folder / find -delete / shred
            if (exe == "rm" || (exe == "xargs" && args.any { it.substringAfterLast('/').lowercase() == "rm" })) {
                val hasRecursiveForce = args.any { arg ->
                    arg == "--recursive" || arg == "-rf" || arg == "-fr" ||
                        (arg.startsWith("-") && !arg.startsWith("--") && 'r' in arg.lowercase() && 'f' in arg.lowercase())
                } || (args.any { it == "-r" || it == "-R" || it == "--recursive" } && args.any { it == "-f" || it == "--force" })
                if (hasRecursiveForce) {
                    return "Recursive forced deletion (rm -rf) always requires explicit approval."
                }
                val pathArgs = args.filterNot { it.startsWith("-") || it == "rm" }
                if (pathArgs.any { classifyPath(it, currentDir, projectRoot) == PathScope.OUTSIDE_PROJECT }) {
                    return "Deleting paths outside the active project folder always requires approval."
                }
            }
            if (exe == "find" && args.any { it == "-delete" }) {
                return "Bulk/irreversible deletion (find -delete) always requires explicit approval."
            }
            if (exe == "shred") {
                return "Bulk/irreversible deletion (shred) always requires explicit approval."
            }

            // 3. git push (especially --force)
            if (exe == "git") {
                val sub = extractGitSubcommand(args)
                if (sub == "push") {
                    val segLower = seg.text.lowercase()
                    return if ("--force" in segLower || Regex("""\s-f(?:\s|$)""").containsMatchIn(segLower) || "--force-with-lease" in segLower) {
                        "Force-pushing git history (git push --force) always requires approval."
                    } else {
                        "Pushing commits to a remote repository (git push) always requires approval."
                    }
                }
            }

            // 4. chmod / chown -R
            if ((exe == "chmod" || exe == "chown") && args.any { arg ->
                    arg == "--recursive" || (arg.startsWith("-") && !arg.startsWith("--") && 'R' in arg)
                }
            ) {
                return "Recursive permission/ownership changes (chmod/chown -R) always require approval."
            }

            // 5. dd, mkfs, disk partitioning
            if (exe in setOf("dd", "fdisk", "parted", "wipefs") || exe == "mkfs" || exe.startsWith("mkfs.")) {
                return "Low-level disk or filesystem commands (dd/mkfs) always require approval."
            }

            // 6. kill -9 / killall -9 / pkill -9
            if (exe in setOf("kill", "killall", "pkill") &&
                args.any { it == "-9" || it.equals("-SIGKILL", ignoreCase = true) || it.equals("KILL", ignoreCase = true) }
            ) {
                return "Force-killing processes (kill -9) always requires approval."
            }

            // 7. reboot / shutdown
            if (exe in setOf("reboot", "shutdown", "poweroff", "halt") || (exe == "init" && args.firstOrNull() in setOf("0", "6"))) {
                return "System reboot/shutdown commands always require approval."
            }

            // 10. scp, remote rsync, curl -T / -F
            if (exe == "scp") {
                return "Transferring files with scp always requires approval."
            }
            if (exe == "rsync" && (args.any { Regex("""\S+@\S+:""").containsMatchIn(it) || "rsync://" in it || "::" in it })) {
                return "Transferring files to/from remote hosts with rsync always requires approval."
            }
            if (exe == "curl" && args.any {
                    it == "-T" || it == "-F" || it == "--upload-file" || it == "--form" ||
                        (it.startsWith("-") && !it.startsWith("--") && ('T' in it || 'F' in it))
                }
            ) {
                return "Uploading files with curl (-T / -F) always requires approval."
            }
        }

        // 8. Writing under ~/.ssh, ~/.termux, ~/.bashrc, ~/.profile, ~/.zshrc
        val hasWriteOp = extractRedirectionTargets(trimmed).isNotEmpty() ||
            Regex("""(?i)\b(?:tee|cp|mv|ln|install|sed\s+[^\n;|&]*-i|touch|mkdir|rm)\b""").containsMatchIn(trimmed)
        if (hasWriteOp && sensitiveDotfileWriteTargets.any { it.lowercase() in lower }) {
            return "Modifying shell startup or credential directories (~/.ssh, ~/.termux, ~/.bashrc, ~/.profile) always requires approval."
        }

        // 9. Reading or printing credential files
        if (alwaysAskCredentialRegexes.any { it.containsMatchIn(trimmed) }) {
            return "Accessing credential or private key files (.env, id_rsa, *.pem, *.key) always requires approval."
        }

        return null
    }

    fun isReadOnlyCommand(rawCommand: String): Boolean {
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) return false
        if (hasCommandSubstitution(trimmed)) return false
        if (extractRedirectionTargets(trimmed).isNotEmpty()) return false

        val segments = splitCommandSegments(trimmed)
        if (segments.isEmpty()) return false
        return segments.all { seg -> isSegmentReadOnly(seg.text) }
    }

    private fun isSegmentReadOnly(segText: String): Boolean {
        if (hasCommandSubstitution(segText)) return false
        if (extractRedirectionTargets(segText).isNotEmpty()) return false
        val rawTokens = TermuxCommandDetector.tokenizeWhitespace(segText)
        if (rawTokens.isEmpty()) return false

        // `command -v` / `command -V` is read-only lookup
        if (rawTokens.first().substringAfterLast('/').lowercase() == "command" &&
            rawTokens.getOrNull(1) in setOf("-v", "-V")
        ) {
            return true
        }

        val tokens = stripLeadingWrappers(rawTokens)
        if (tokens.isEmpty()) return false
        val exe = tokens.first().substringAfterLast('/').lowercase()
        val args = tokens.drop(1)

        // Any sudo/su/eval/xargs/tee is NOT read-only
        if (exe in setOf("sudo", "su", "eval", "xargs", "tee")) return false
        if (exe in shellExecutables && hasInlineCodeFlag(args, "-c")) return false

        return when (exe) {
            in readOnlyCommands -> {
                if (exe == "find" && args.any { it == "-delete" || it == "-exec" || it == "-execdir" || it == "-ok" }) {
                    false
                } else {
                    true
                }
            }
            "git" -> {
                val sub = extractGitSubcommand(args) ?: return false
                sub in readOnlyGitSubcommands
            }
            "python", "python3", "node", "nodejs", "java", "javac", "gcc", "clang", "rustc", "go", "cargo", "ruby", "php" -> {
                args.size == 1 && args[0] in setOf("--version", "-v", "-V", "version")
            }
            "pip", "pip3" -> {
                val sub = args.firstOrNull()?.lowercase() ?: return false
                sub in setOf("list", "show", "freeze", "check", "--version", "-V")
            }
            "npm", "pnpm", "yarn" -> {
                val sub = args.firstOrNull()?.lowercase() ?: return false
                sub in setOf("list", "ls", "view", "info", "outdated", "--version", "-v")
            }
            "pkg", "apt", "apt-get" -> {
                val sub = args.firstOrNull()?.lowercase() ?: return false
                sub in setOf("list-installed", "list-all", "search", "show", "list", "--version")
            }
            "sed" -> {
                !hasSedInPlaceFlag(args) && args.none { it.startsWith("-i") }
            }
            "base64" -> {
                args.none { it == "-o" || it == "--output" }
            }
            else -> false
        }
    }

    fun isReadWriteCommand(rawCommand: String, workDir: String?): Boolean {
        val eval = evaluateAccessLimits(rawCommand, TermuxAccessLevel.READ_WRITE, workDir)
        return eval.allowed && !eval.requiresApprovalInReadWrite
    }

    fun evaluate(
        command: String,
        accessLevel: TermuxAccessLevel,
        permissionMode: PermissionMode,
        rules: List<PermissionRuleEntity>,
        workDir: String? = null,
        sessionApprovedCategories: Set<PermissionCategory> = emptySet()
    ): TermuxPolicyEvaluation {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) {
            return TermuxPolicyEvaluation(
                outcome = PermissionCheckOutcome.DENY,
                kind = TermuxCommandKind.READ_ONLY,
                reason = "Command cannot be empty.",
                allowAlwaysOption = false
            )
        }

        // 0. Agent cannot alter ATON's access level or preferences -> always require user approval card
        detectAccessLevelTamperAttempt(trimmed)?.let { targetLevel ->
            return TermuxPolicyEvaluation(
                outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                kind = TermuxCommandKind.ACCESS_LEVEL_CHANGE_REQUEST,
                reason = "Change Termux access to ${targetLevel.label}?",
                requestedAccessChange = targetLevel,
                allowAlwaysOption = false
            )
        }

        // 1. Access-level limits FIRST (strictest result across all segments wins)
        val limitOutcome = evaluateAccessLimits(trimmed, accessLevel, workDir)
        if (!limitOutcome.allowed) {
            return TermuxPolicyEvaluation(
                outcome = PermissionCheckOutcome.DENY,
                kind = limitOutcome.kind,
                reason = limitOutcome.denyReason ?: "Blocked by Termux ${accessLevel.label} access level.",
                allowAlwaysOption = false
            )
        }

        // 2. Always-Ask safety rules (active in EVERY level where the command is allowed)
        val alwaysAskReason = detectAlwaysAskReason(trimmed, workDir)
        val wildcardRule = AgentPermissionManager.findLastMatchingWildcardRule(
            rules = rules,
            toolKey = "shell",
            candidates = listOf(trimmed),
            isPath = false
        )
        if (alwaysAskReason != null) {
            if (wildcardRule?.decision == PermissionDecision.DENY.name) {
                return TermuxPolicyEvaluation(
                    outcome = PermissionCheckOutcome.DENY,
                    kind = TermuxCommandKind.ALWAYS_ASK,
                    reason = AgentPermissionManager.DENIED_BY_RULE_MESSAGE,
                    alwaysAskReason = alwaysAskReason,
                    allowAlwaysOption = false
                )
            }
            return TermuxPolicyEvaluation(
                outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                kind = TermuxCommandKind.ALWAYS_ASK,
                reason = alwaysAskReason,
                alwaysAskReason = alwaysAskReason,
                allowAlwaysOption = false
            )
        }

        // 3. User wildcard rules (shell:<pattern>)
        if (wildcardRule != null) {
            when (wildcardRule.decision) {
                PermissionDecision.DENY.name -> return TermuxPolicyEvaluation(
                    outcome = PermissionCheckOutcome.DENY,
                    kind = limitOutcome.kind,
                    reason = AgentPermissionManager.DENIED_BY_RULE_MESSAGE,
                    allowAlwaysOption = true
                )
                PermissionDecision.ALLOW_ONCE.name -> return TermuxPolicyEvaluation(
                    outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                    kind = limitOutcome.kind,
                    reason = "Shell command requires approval by permission rule.",
                    allowAlwaysOption = true
                )
                PermissionDecision.ALWAYS_ALLOW.name -> return TermuxPolicyEvaluation(
                    outcome = PermissionCheckOutcome.ALLOW,
                    kind = limitOutcome.kind,
                    reason = "Allowed by shell wildcard permission rule.",
                    allowAlwaysOption = true
                )
            }
        }

        // 4. Write-capable commands in READ_WRITE whose target is not clearly inside the project
        if (accessLevel == TermuxAccessLevel.READ_WRITE && limitOutcome.requiresApprovalInReadWrite) {
            return TermuxPolicyEvaluation(
                outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                kind = limitOutcome.kind,
                reason = limitOutcome.approvalReason
                    ?: "Write-capable command in Read & write needs approval because its target is not verified inside the active project.",
                allowAlwaysOption = true
            )
        }

        // 5. PermissionMode and EXECUTE_COMMANDS category rules
        if (permissionMode == PermissionMode.ALLOW_READ_ONLY && limitOutcome.kind != TermuxCommandKind.READ_ONLY) {
            return TermuxPolicyEvaluation(
                outcome = PermissionCheckOutcome.DENY,
                kind = limitOutcome.kind,
                reason = "Agent permission mode is Read Only.",
                allowAlwaysOption = false
            )
        }

        val cmdCategoryRule = rules.lastOrNull { it.category == PermissionCategory.EXECUTE_COMMANDS.name }
        if (cmdCategoryRule?.decision == PermissionDecision.DENY.name) {
            return TermuxPolicyEvaluation(
                outcome = PermissionCheckOutcome.DENY,
                kind = limitOutcome.kind,
                reason = AgentPermissionManager.DENIED_BY_RULE_MESSAGE,
                allowAlwaysOption = false
            )
        }

        if (limitOutcome.kind == TermuxCommandKind.READ_ONLY) {
            return TermuxPolicyEvaluation(
                outcome = PermissionCheckOutcome.ALLOW,
                kind = limitOutcome.kind,
                reason = "Read-only inspection command.",
                allowAlwaysOption = true
            )
        }

        val autoApproved = permissionMode == PermissionMode.FULL_PROJECT_ACCESS ||
            PermissionCategory.EXECUTE_COMMANDS in sessionApprovedCategories ||
            cmdCategoryRule?.decision == PermissionDecision.ALWAYS_ALLOW.name

        return if (autoApproved) {
            TermuxPolicyEvaluation(
                outcome = PermissionCheckOutcome.ALLOW,
                kind = limitOutcome.kind,
                reason = "Auto-approved within ${accessLevel.label} Termux access.",
                allowAlwaysOption = true
            )
        } else {
            TermuxPolicyEvaluation(
                outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                kind = limitOutcome.kind,
                reason = "Approve Termux command (${accessLevel.label})?",
                allowAlwaysOption = true
            )
        }
    }

    private fun evaluateAccessLimits(
        command: String,
        accessLevel: TermuxAccessLevel,
        workDir: String?
    ): AccessLimitOutcome {
        val segments = splitCommandSegments(command)
        if (segments.isEmpty()) {
            return AccessLimitOutcome(
                allowed = false,
                denyReason = "Command cannot be empty.",
                kind = TermuxCommandKind.READ_ONLY
            )
        }

        val projectRoot = workDir?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("content://") }
        var currentDir = projectRoot

        // Cross-segment check: base64 -d piped to a shell
        val base64ToShell = hasBase64DecodePipedToShell(command)
        if (base64ToShell) {
            if (accessLevel == TermuxAccessLevel.READ_ONLY) {
                return AccessLimitOutcome(
                    allowed = false,
                    denyReason = readOnlyDenyMessage("Decoding base64 into a shell is blocked in Read-only mode."),
                    kind = TermuxCommandKind.READ_WRITE
                )
            }
            if (accessLevel == TermuxAccessLevel.READ_WRITE) {
                return AccessLimitOutcome(
                    allowed = true,
                    requiresApprovalInReadWrite = true,
                    approvalReason = "Piping base64 -d into a shell requires approval in Read & write mode.",
                    kind = TermuxCommandKind.READ_WRITE
                )
            }
        }

        var strictestKind = TermuxCommandKind.READ_ONLY
        var requiresApprovalInRw = false
        var approvalReason: String? = null

        for (seg in segments) {
            val segEval = evaluateSingleSegmentAccess(
                segText = seg.text,
                accessLevel = accessLevel,
                currentDir = currentDir,
                projectRoot = projectRoot
            )
            // Advance simulated cwd if segment starts with cd
            val rawTokens = TermuxCommandDetector.tokenizeWhitespace(seg.text)
            val stripped = stripLeadingWrappers(rawTokens)
            if (stripped.firstOrNull()?.substringAfterLast('/')?.lowercase() == "cd") {
                val target = stripped.drop(1).firstOrNull { !it.startsWith("-") } ?: "~"
                currentDir = resolveNormalizedPath(target, currentDir, projectRoot)
            }

            if (!segEval.allowed) {
                return segEval
            }
            if (segEval.kind.ordinal > strictestKind.ordinal) {
                strictestKind = segEval.kind
            }
            if (segEval.requiresApprovalInReadWrite) {
                requiresApprovalInRw = true
                if (approvalReason == null) approvalReason = segEval.approvalReason
            }
        }

        return AccessLimitOutcome(
            allowed = true,
            requiresApprovalInReadWrite = requiresApprovalInRw,
            approvalReason = approvalReason,
            kind = strictestKind
        )
    }

    private fun evaluateSingleSegmentAccess(
        segText: String,
        accessLevel: TermuxAccessLevel,
        currentDir: String?,
        projectRoot: String?
    ): AccessLimitOutcome {
        val rawTokens = TermuxCommandDetector.tokenizeWhitespace(segText)
        if (rawTokens.isEmpty()) {
            return AccessLimitOutcome(allowed = true, kind = TermuxCommandKind.READ_ONLY)
        }

        val hasSubshell = hasCommandSubstitution(segText)
        val redirectionTargets = extractRedirectionTargets(segText)
        val isCommandLookup = rawTokens.first().substringAfterLast('/').lowercase() == "command" &&
            rawTokens.getOrNull(1) in setOf("-v", "-V")

        val tokens = if (isCommandLookup) rawTokens else stripLeadingWrappers(rawTokens)
        if (tokens.isEmpty()) {
            return if (hasSubshell || redirectionTargets.isNotEmpty()) {
                evaluateRedirectionAndSubshell(accessLevel, hasSubshell, redirectionTargets, currentDir, projectRoot)
            } else {
                // Pure env assignment like FOO=bar
                AccessLimitOutcome(allowed = true, kind = TermuxCommandKind.READ_ONLY)
            }
        }

        val exe = tokens.first().substringAfterLast('/').lowercase()
        val args = tokens.drop(1)

        // Check redirections and command substitution FIRST
        if (hasSubshell || redirectionTargets.isNotEmpty()) {
            val redirEval = evaluateRedirectionAndSubshell(accessLevel, hasSubshell, redirectionTargets, currentDir, projectRoot)
            if (!redirEval.allowed) return redirEval
            if (accessLevel == TermuxAccessLevel.READ_ONLY) {
                return AccessLimitOutcome(
                    allowed = false,
                    denyReason = readOnlyDenyMessage("Redirections and command substitution are blocked in Read-only mode."),
                    kind = TermuxCommandKind.READ_WRITE
                )
            }
            if (accessLevel == TermuxAccessLevel.READ_WRITE && redirEval.requiresApprovalInReadWrite) {
                return redirEval
            }
        }

        // Write-capable explicit checks (item 2)
        val writeCapableReason = detectWriteCapableConstruct(exe, args)
        if (writeCapableReason != null) {
            if (accessLevel == TermuxAccessLevel.READ_ONLY) {
                return AccessLimitOutcome(
                    allowed = false,
                    denyReason = readOnlyDenyMessage("$writeCapableReason is blocked in Read-only mode."),
                    kind = TermuxCommandKind.READ_WRITE
                )
            }
            if (accessLevel == TermuxAccessLevel.READ_WRITE) {
                return evaluateWriteCapableInReadWrite(
                    exe = exe,
                    args = args,
                    label = writeCapableReason,
                    currentDir = currentDir,
                    projectRoot = projectRoot
                )
            }
            return AccessLimitOutcome(allowed = true, kind = TermuxCommandKind.FULL_ACCESS_GENERAL)
        }

        // Pure read-only inspection segment
        if (isSegmentReadOnly(segText)) {
            return AccessLimitOutcome(allowed = true, kind = TermuxCommandKind.READ_ONLY)
        }

        // Anything below here is non-read-only -> always DENY in READ_ONLY
        if (accessLevel == TermuxAccessLevel.READ_ONLY) {
            return AccessLimitOutcome(
                allowed = false,
                denyReason = readOnlyDenyMessage("Command '$exe' is not allowed in Read-only mode."),
                kind = TermuxCommandKind.READ_WRITE
            )
        }

        // Mutating file commands (rm, rmdir, mv, cp, mkdir, touch, ln, chmod, chown, install, truncate)
        if (exe in mutatingFileCommands) {
            if (accessLevel == TermuxAccessLevel.FULL_ACCESS) {
                return AccessLimitOutcome(allowed = true, kind = TermuxCommandKind.FULL_ACCESS_GENERAL)
            }
            val targetArgs = extractMutatingTargetArgs(exe, args)
            if (targetArgs.any { classifyPath(it, currentDir, projectRoot) == PathScope.OUTSIDE_PROJECT }) {
                return AccessLimitOutcome(
                    allowed = false,
                    denyReason = readWriteOutsideProjectDenyMessage(),
                    kind = TermuxCommandKind.FULL_ACCESS_GENERAL
                )
            }
            val anyAmbiguous = targetArgs.isEmpty() ||
                targetArgs.any { classifyPath(it, currentDir, projectRoot) == PathScope.AMBIGUOUS }
            if (anyAmbiguous) {
                return AccessLimitOutcome(
                    allowed = true,
                    requiresApprovalInReadWrite = true,
                    approvalReason = "Target path for '$exe' could not be verified inside the active project.",
                    kind = TermuxCommandKind.READ_WRITE
                )
            }
            return AccessLimitOutcome(allowed = true, kind = TermuxCommandKind.READ_WRITE)
        }

        // Allowed dev/package/git/script tools in READ_WRITE
        if (isAllowedReadWriteDevCommand(exe, args)) {
            if (accessLevel == TermuxAccessLevel.READ_WRITE) {
                // Even for allowed commands, reject explicit external destination writes (e.g., git clone url /sdcard/out)
                val explicitExternal = args.any { arg ->
                    !arg.startsWith("-") &&
                        !arg.startsWith("http://") &&
                        !arg.startsWith("https://") &&
                        !arg.startsWith("git@") &&
                        (arg.startsWith("/") || arg.startsWith("~") || arg.contains("..")) &&
                        !arg.startsWith("/data/data/com.termux/files/usr/") &&
                        classifyPath(arg, currentDir, projectRoot) == PathScope.OUTSIDE_PROJECT
                }
                if (explicitExternal && exe in setOf("git", "curl", "wget", "tar", "unzip", "zip")) {
                    return AccessLimitOutcome(
                        allowed = false,
                        denyReason = readWriteOutsideProjectDenyMessage(),
                        kind = TermuxCommandKind.FULL_ACCESS_GENERAL
                    )
                }
            }
            return AccessLimitOutcome(
                allowed = true,
                requiresApprovalInReadWrite = hasSubshell,
                approvalReason = if (hasSubshell) "Command substitution requires approval in Read & write mode." else null,
                kind = TermuxCommandKind.READ_WRITE
            )
        }

        // Read-only commands whose only write effect is a verified inside-project redirection (e.g. echo hi > out.txt)
        if (redirectionTargets.isNotEmpty() && exe in readOnlyCommands &&
            !(exe == "find" && args.any { it == "-delete" || it == "-exec" || it == "-execdir" || it == "-ok" })
        ) {
            return AccessLimitOutcome(allowed = true, kind = TermuxCommandKind.READ_WRITE)
        }

        // Anything else (system admin, unknown binaries, dd, mkfs, mount, etc.)
        if (accessLevel == TermuxAccessLevel.READ_WRITE) {
            return AccessLimitOutcome(
                allowed = false,
                denyReason = "Termux access is Read & write; '$exe' is outside project/dev tool scope and requires Full access. Raise Termux access to Full access in Settings or ask in chat.",
                kind = TermuxCommandKind.FULL_ACCESS_GENERAL
            )
        }

        return AccessLimitOutcome(allowed = true, kind = TermuxCommandKind.FULL_ACCESS_GENERAL)
    }

    private fun evaluateRedirectionAndSubshell(
        accessLevel: TermuxAccessLevel,
        hasSubshell: Boolean,
        redirectionTargets: List<String>,
        currentDir: String?,
        projectRoot: String?
    ): AccessLimitOutcome {
        if (accessLevel == TermuxAccessLevel.READ_ONLY) {
            return AccessLimitOutcome(
                allowed = false,
                denyReason = readOnlyDenyMessage("Output redirection and command substitution are blocked in Read-only mode."),
                kind = TermuxCommandKind.READ_WRITE
            )
        }
        if (accessLevel == TermuxAccessLevel.FULL_ACCESS) {
            return AccessLimitOutcome(allowed = true, kind = TermuxCommandKind.FULL_ACCESS_GENERAL)
        }
        // READ_WRITE: any target outside project -> DENY; subshell or ambiguous target -> REQUIRE_APPROVAL
        if (redirectionTargets.any { it.isNotEmpty() && classifyPath(it, currentDir, projectRoot) == PathScope.OUTSIDE_PROJECT }) {
            return AccessLimitOutcome(
                allowed = false,
                denyReason = readWriteOutsideProjectDenyMessage(),
                kind = TermuxCommandKind.FULL_ACCESS_GENERAL
            )
        }
        val needsApproval = hasSubshell ||
            redirectionTargets.any { it.isEmpty() || classifyPath(it, currentDir, projectRoot) != PathScope.INSIDE_PROJECT }
        return AccessLimitOutcome(
            allowed = true,
            requiresApprovalInReadWrite = needsApproval,
            approvalReason = if (needsApproval) {
                "Command substitution or redirection target could not be verified inside the active project."
            } else null,
            kind = TermuxCommandKind.READ_WRITE
        )
    }

    private fun detectWriteCapableConstruct(exe: String, args: List<String>): String? {
        return when {
            exe == "tee" -> "tee"
            exe == "sed" && hasSedInPlaceFlag(args) -> "sed -i"
            exe == "eval" -> "eval"
            exe in shellExecutables && hasInlineCodeFlag(args, "-c") -> "$exe -c"
            exe == "xargs" -> "xargs"
            exe in setOf("python", "python3") && hasInlineCodeFlag(args, "-c") -> "$exe -c"
            exe in setOf("node", "nodejs") && hasInlineCodeFlag(args, "-e") -> "$exe -e"
            exe == "sudo" || exe == "su" -> exe
            else -> null
        }
    }

    private fun evaluateWriteCapableInReadWrite(
        exe: String,
        args: List<String>,
        label: String,
        currentDir: String?,
        projectRoot: String?
    ): AccessLimitOutcome {
        when (exe) {
            "tee" -> {
                val targets = args.filterNot { it.startsWith("-") }
                if (targets.any { classifyPath(it, currentDir, projectRoot) == PathScope.OUTSIDE_PROJECT }) {
                    return AccessLimitOutcome(
                        allowed = false,
                        denyReason = readWriteOutsideProjectDenyMessage(),
                        kind = TermuxCommandKind.FULL_ACCESS_GENERAL
                    )
                }
                if (targets.isNotEmpty() && targets.all { classifyPath(it, currentDir, projectRoot) == PathScope.INSIDE_PROJECT }) {
                    return AccessLimitOutcome(allowed = true, kind = TermuxCommandKind.READ_WRITE)
                }
                return AccessLimitOutcome(
                    allowed = true,
                    requiresApprovalInReadWrite = true,
                    approvalReason = "Approve tee target in Read & write mode?",
                    kind = TermuxCommandKind.READ_WRITE
                )
            }
            "sed" -> {
                val fileTargets = extractSedTargetFiles(args)
                if (fileTargets.any { classifyPath(it, currentDir, projectRoot) == PathScope.OUTSIDE_PROJECT }) {
                    return AccessLimitOutcome(
                        allowed = false,
                        denyReason = readWriteOutsideProjectDenyMessage(),
                        kind = TermuxCommandKind.FULL_ACCESS_GENERAL
                    )
                }
                if (fileTargets.isNotEmpty() && fileTargets.all { classifyPath(it, currentDir, projectRoot) == PathScope.INSIDE_PROJECT }) {
                    return AccessLimitOutcome(allowed = true, kind = TermuxCommandKind.READ_WRITE)
                }
                return AccessLimitOutcome(
                    allowed = true,
                    requiresApprovalInReadWrite = true,
                    approvalReason = "Approve sed -i target in Read & write mode?",
                    kind = TermuxCommandKind.READ_WRITE
                )
            }
            in shellExecutables -> {
                val inlineCmd = extractFlagValue(args, "-c")
                if (!inlineCmd.isNullOrBlank()) {
                    val nestedEval = evaluateAccessLimits(inlineCmd, TermuxAccessLevel.READ_WRITE, currentDir ?: projectRoot)
                    if (!nestedEval.allowed) return nestedEval
                }
                return AccessLimitOutcome(
                    allowed = true,
                    requiresApprovalInReadWrite = true,
                    approvalReason = "$label runs inline shell code and requires approval in Read & write mode.",
                    kind = TermuxCommandKind.READ_WRITE
                )
            }
            else -> {
                // eval, xargs, python -c, node -e, sudo, su
                if (exe == "xargs") {
                    val invoked = args.dropWhile { it.startsWith("-") }
                    val subExe = invoked.firstOrNull()?.substringAfterLast('/')?.lowercase()
                    if (subExe != null && subExe in mutatingFileCommands) {
                        val targets = extractMutatingTargetArgs(subExe, invoked.drop(1))
                        if (targets.any { classifyPath(it, currentDir, projectRoot) == PathScope.OUTSIDE_PROJECT }) {
                            return AccessLimitOutcome(
                                allowed = false,
                                denyReason = readWriteOutsideProjectDenyMessage(),
                                kind = TermuxCommandKind.FULL_ACCESS_GENERAL
                            )
                        }
                    }
                }
                return AccessLimitOutcome(
                    allowed = true,
                    requiresApprovalInReadWrite = true,
                    approvalReason = "$label is write-capable without a verified project target and requires approval in Read & write mode.",
                    kind = TermuxCommandKind.READ_WRITE
                )
            }
        }
    }

    private fun isAllowedReadWriteDevCommand(exe: String, args: List<String>): Boolean {
        return when (exe) {
            "pkg", "apt", "apt-get" ->
                args.firstOrNull()?.lowercase() in setOf("install", "update", "upgrade", "reinstall", "search", "show", "list")
            "pip", "pip3" ->
                args.firstOrNull()?.lowercase() in setOf("install", "uninstall", "list", "show", "freeze", "check")
            "npm", "pnpm", "yarn", "bun" ->
                args.firstOrNull()?.lowercase() in setOf("install", "i", "add", "remove", "uninstall", "test", "run", "start", "build", "ci", "init", "exec")
            "npx", "pytest", "python", "python3", "node", "nodejs", "ruby", "php",
            "go", "cargo", "rustc", "javac", "java", "make", "cmake", "gradle", "gradlew",
            "curl", "wget", "tar", "unzip", "zip", "sed", "awk" -> true
            in shellExecutables -> !hasInlineCodeFlag(args, "-c")
            "git" -> {
                val sub = extractGitSubcommand(args) ?: return false
                sub in readOnlyGitSubcommands || sub in readWriteGitSubcommands
            }
            else -> false
        }
    }

    private fun readOnlyDenyMessage(detail: String): String =
        "Termux access is Read-only ($detail) Raise access to Read & write or Full access in Settings or ask in chat."

    private fun readWriteOutsideProjectDenyMessage(): String =
        "Termux access is Read & write; writes or deletes outside the active project folder are blocked. Raise Termux access to Full access in Settings or ask in chat."

    private fun splitCommandSegments(command: String): List<CommandSegment> {
        val out = mutableListOf<CommandSegment>()
        val cur = StringBuilder()
        var quote: Char? = null
        var escape = false
        var subshellDepth = 0
        var lastOp = ""
        var i = 0

        fun flush(op: String) {
            val seg = cur.toString().trim()
            if (seg.isNotEmpty()) {
                out.add(CommandSegment(seg, lastOp))
            }
            cur.clear()
            lastOp = op
        }

        while (i < command.length) {
            val ch = command[i]
            if (escape) {
                cur.append(ch)
                escape = false
                i++
                continue
            }
            if (ch == '\\' && quote != '\'') {
                cur.append(ch)
                escape = true
                i++
                continue
            }
            if (quote == '\'') {
                if (ch == '\'') quote = null
                cur.append(ch)
                i++
                continue
            }
            if (quote == '"') {
                if (ch == '"') quote = null
                cur.append(ch)
                i++
                continue
            }
            if (ch == '\'' || ch == '"') {
                quote = ch
                cur.append(ch)
                i++
                continue
            }
            if (ch == '$' && i + 1 < command.length && command[i + 1] == '(') {
                subshellDepth++
                cur.append("$(")
                i += 2
                continue
            }
            if (subshellDepth > 0) {
                if (ch == '(') subshellDepth++
                else if (ch == ')') subshellDepth--
                cur.append(ch)
                i++
                continue
            }

            when {
                ch == '\n' || ch == '\r' -> {
                    flush("\n")
                    i++
                }
                ch == ';' -> {
                    flush(";")
                    i++
                }
                ch == '&' && i + 1 < command.length && command[i + 1] == '&' -> {
                    flush("&&")
                    i += 2
                }
                ch == '|' && i + 1 < command.length && command[i + 1] == '|' -> {
                    flush("||")
                    i += 2
                }
                ch == '|' -> {
                    flush("|")
                    i++
                }
                else -> {
                    cur.append(ch)
                    i++
                }
            }
        }
        val tail = cur.toString().trim()
        if (tail.isNotEmpty()) {
            out.add(CommandSegment(tail, lastOp))
        }
        return out
    }

    private fun stripLeadingWrappers(tokens: List<String>): List<String> {
        var idx = 0
        while (idx < tokens.size) {
            val tok = tokens[idx]
            val lower = tok.substringAfterLast('/').lowercase()
            when {
                envAssignRegex.matches(tok) -> idx++
                lower == "env" -> {
                    idx++
                    while (idx < tokens.size && (tokens[idx].startsWith("-") || envAssignRegex.matches(tokens[idx]))) {
                        idx++
                    }
                }
                lower in wrapperCommands -> {
                    idx++
                    if (idx < tokens.size && tokens[idx] == "--") idx++
                }
                else -> break
            }
        }
        return if (idx >= tokens.size) emptyList() else tokens.subList(idx, tokens.size)
    }

    private fun hasCommandSubstitution(cmd: String): Boolean {
        var inSingle = false
        var escape = false
        var i = 0
        while (i < cmd.length) {
            val ch = cmd[i]
            if (escape) {
                escape = false
                i++
                continue
            }
            if (ch == '\\' && !inSingle) {
                escape = true
                i++
                continue
            }
            if (ch == '\'') {
                inSingle = !inSingle
                i++
                continue
            }
            if (!inSingle) {
                if (ch == '`') return true
                if (ch == '$' && i + 1 < cmd.length && cmd[i + 1] == '(') return true
            }
            i++
        }
        return false
    }

    private fun extractRedirectionTargets(segText: String): List<String> {
        val targets = mutableListOf<String>()
        var quote: Char? = null
        var escape = false
        var i = 0
        while (i < segText.length) {
            val ch = segText[i]
            if (escape) {
                escape = false
                i++
                continue
            }
            if (ch == '\\' && quote != '\'') {
                escape = true
                i++
                continue
            }
            if (quote != null) {
                if (ch == quote) quote = null
                i++
                continue
            }
            if (ch == '\'' || ch == '"') {
                quote = ch
                i++
                continue
            }
            if (ch == '>') {
                // Skip fd duplications like 2>&1, 1>&2, >&2
                var k = i + 1
                if (k < segText.length && (segText[k] == '>' || segText[k] == '|')) k++
                if (k < segText.length && segText[k] == '&') {
                    // Check if e.g. >&1 or >&2
                    val rest = segText.substring(k + 1).trimStart()
                    if (rest.isNotEmpty() && rest[0].isDigit()) {
                        i = k + 1
                        continue
                    }
                    k++
                }
                while (k < segText.length && segText[k].isWhitespace()) k++
                val tokenStart = k
                var tQuote: Char? = null
                val targetBuf = StringBuilder()
                while (k < segText.length) {
                    val tc = segText[k]
                    if (tQuote != null) {
                        if (tc == tQuote) tQuote = null else targetBuf.append(tc)
                    } else if (tc == '\'' || tc == '"') {
                        tQuote = tc
                    } else if (tc.isWhitespace() || tc == ';' || tc == '&' || tc == '|') {
                        break
                    } else {
                        targetBuf.append(tc)
                    }
                    k++
                }
                val target = targetBuf.toString()
                if (target != "/dev/null") {
                    targets.add(target)
                }
                i = maxOf(i + 1, if (k > tokenStart) k else i + 1)
                continue
            }
            i++
        }
        return targets
    }

    private fun hasBase64DecodePipedToShell(command: String): Boolean {
        val segments = splitCommandSegments(command)
        for (idx in 1 until segments.size) {
            if (segments[idx].precedingOperator == "|") {
                val prevTokens = stripLeadingWrappers(TermuxCommandDetector.tokenizeWhitespace(segments[idx - 1].text))
                val curTokens = stripLeadingWrappers(TermuxCommandDetector.tokenizeWhitespace(segments[idx].text))
                val prevExe = prevTokens.firstOrNull()?.substringAfterLast('/')?.lowercase()
                val prevArgs = prevTokens.drop(1)
                val isBase64Decode = prevExe == "base64" && prevArgs.any {
                    it == "-d" || it == "-D" || it == "--decode" ||
                        (it.startsWith("-") && !it.startsWith("--") && 'd' in it)
                }
                val curExe = curTokens.firstOrNull()?.substringAfterLast('/')?.lowercase()
                if (isBase64Decode && curExe in shellExecutables) {
                    return true
                }
            }
        }
        return false
    }

    private fun hasInlineCodeFlag(args: List<String>, flag: String): Boolean {
        val letter = flag.removePrefix("-").firstOrNull()
        return args.any { arg ->
            arg == flag || (letter != null && arg.startsWith("-") && !arg.startsWith("--") && letter in arg)
        }
    }

    private fun extractFlagValue(args: List<String>, flag: String): String? {
        for (i in args.indices) {
            if (args[i] == flag && i + 1 < args.size) {
                return args[i + 1]
            }
        }
        return null
    }

    private fun hasSedInPlaceFlag(args: List<String>): Boolean {
        return args.any { arg ->
            arg == "--in-place" || arg.startsWith("--in-place=") ||
                (arg.startsWith("-") && !arg.startsWith("--") && 'i' in arg)
        }
    }

    private fun extractSedTargetFiles(args: List<String>): List<String> {
        val nonFlag = mutableListOf<String>()
        var hasExplicitScriptFlag = false
        var i = 0
        while (i < args.size) {
            val a = args[i]
            when {
                a == "-e" || a == "-f" || a == "--expression" || a == "--file" -> {
                    hasExplicitScriptFlag = true
                    i += 2
                    continue
                }
                a.startsWith("-") -> i++
                else -> {
                    nonFlag.add(a)
                    i++
                }
            }
        }
        return if (hasExplicitScriptFlag) nonFlag else nonFlag.drop(1)
    }

    private fun extractGitSubcommand(args: List<String>): String? {
        var i = 0
        while (i < args.size) {
            val a = args[i]
            if (a == "-C" || a == "-c" || a == "--git-dir" || a == "--work-tree") {
                i += 2
                continue
            }
            if (a.startsWith("-")) {
                i++
                continue
            }
            return a.lowercase()
        }
        return null
    }

    private fun extractMutatingTargetArgs(exe: String, args: List<String>): List<String> {
        val nonFlag = args.filterNot { it.startsWith("-") }
        return when (exe) {
            // For cp/mv/ln, destination is the last arg (or -t <dir>)
            "cp", "mv", "ln" -> {
                val tDir = extractFlagValue(args, "-t")
                if (tDir != null) listOf(tDir) else listOfNotNull(nonFlag.lastOrNull())
            }
            "chmod", "chown" -> nonFlag.drop(1) // first non-flag is mode / owner
            else -> nonFlag
        }
    }

    private fun classifyPath(
        rawPath: String,
        currentDir: String?,
        projectRoot: String?
    ): PathScope {
        val clean = rawPath.trim()
        if (clean.isEmpty()) return PathScope.AMBIGUOUS

        // Unexpanded shell variables or subshells (other than $HOME or $PWD) cannot be statically trusted
        if (clean.contains('$') && !clean.startsWith("\$HOME") && !clean.startsWith("\${HOME}") &&
            !clean.startsWith("\$PWD") && !clean.startsWith("\${PWD}")
        ) {
            return PathScope.AMBIGUOUS
        }

        val normalizedTarget = resolveNormalizedPath(clean, currentDir, projectRoot)
        if (projectRoot.isNullOrBlank()) {
            // Without a project root, absolute / ~/ targets are outside project; relative ones are ambiguous
            return if (clean.startsWith("/") || clean.startsWith("~") || clean.startsWith("\$HOME") || normalizedTarget.startsWith("/data/data/com.termux/files/home")) {
                PathScope.OUTSIDE_PROJECT
            } else {
                PathScope.AMBIGUOUS
            }
        }

        val canonicalTarget = canonicalizeSafe(normalizedTarget)
        val canonicalProject = canonicalizeSafe(resolveNormalizedPath(projectRoot, null, projectRoot))

        val inside = canonicalTarget == canonicalProject || canonicalTarget.startsWith("$canonicalProject/")
        return if (inside) PathScope.INSIDE_PROJECT else PathScope.OUTSIDE_PROJECT
    }

    internal fun resolveNormalizedPath(
        rawPath: String,
        currentDir: String?,
        projectRoot: String?
    ): String {
        val trimmed = rawPath.trim()
        val expanded = when {
            trimmed == "~" -> TermuxCommandSpec.TERMUX_HOME_PATH
            trimmed.startsWith("~/") -> "${TermuxCommandSpec.TERMUX_HOME_PATH}/${trimmed.removePrefix("~/")}"
            trimmed == "\$HOME" || trimmed == "\${HOME}" -> TermuxCommandSpec.TERMUX_HOME_PATH
            trimmed.startsWith("\$HOME/") -> "${TermuxCommandSpec.TERMUX_HOME_PATH}/${trimmed.removePrefix("\$HOME/")}"
            trimmed.startsWith("\${HOME}/") -> "${TermuxCommandSpec.TERMUX_HOME_PATH}/${trimmed.removePrefix("\${HOME}/")}"
            trimmed == "\$PWD" || trimmed == "\${PWD}" -> currentDir ?: projectRoot ?: "/"
            trimmed.startsWith("\$PWD/") -> "${(currentDir ?: projectRoot ?: "").trimEnd('/')}/${trimmed.removePrefix("\$PWD/")}"
            trimmed.startsWith("\${PWD}/") -> "${(currentDir ?: projectRoot ?: "").trimEnd('/')}/${trimmed.removePrefix("\${PWD}/")}"
            else -> trimmed
        }

        val baseDir = if (expanded.startsWith("/")) "" else (currentDir ?: projectRoot ?: "")
        val combined = if (baseDir.isBlank()) expanded else "${baseDir.trimEnd('/')}/$expanded"

        val stack = ArrayDeque<String>()
        val isAbsolute = combined.startsWith("/")
        for (part in combined.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> {
                    if (stack.isNotEmpty() && stack.last() != "..") {
                        stack.removeLast()
                    } else if (!isAbsolute) {
                        stack.addLast("..")
                    }
                }
                else -> stack.addLast(part)
            }
        }
        return if (isAbsolute) {
            if (stack.isEmpty()) "/" else "/" + stack.joinToString("/")
        } else {
            if (stack.isEmpty()) "." else stack.joinToString("/")
        }
    }

    private fun canonicalizeSafe(normalizedAbsPath: String): String {
        if (!normalizedAbsPath.startsWith("/")) return normalizedAbsPath
        val parts = normalizedAbsPath.split('/').filter { it.isNotEmpty() }
        var prefixLen = parts.size
        while (prefixLen >= 0) {
            val candidate = if (prefixLen == 0) "/" else "/" + parts.take(prefixLen).joinToString("/")
            val file = File(candidate)
            if (file.exists()) {
                val canonicalBase = runCatching { file.canonicalPath.trimEnd('/') }.getOrDefault(candidate).ifEmpty { "/" }
                val tail = parts.drop(prefixLen)
                return if (tail.isEmpty()) {
                    canonicalBase
                } else {
                    val basePrefix = if (canonicalBase == "/") "" else canonicalBase
                    "$basePrefix/${tail.joinToString("/")}"
                }
            }
            prefixLen--
        }
        return normalizedAbsPath
    }
}
{�r�^