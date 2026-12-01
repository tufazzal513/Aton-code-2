package com.atoncode.app.core.termux

import com.atoncode.app.core.agent.AgentPermissionManager
import com.atoncode.app.core.agent.PermissionCheckOutcome
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode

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

    private val readOnlyCommands = setOf(
        "ls", "ll", "la", "dir", "cat", "head", "tail", "grep", "egrep", "fgrep", "rg",
        "find", "wc", "pwd", "env", "printenv", "which", "whereis", "type", "command",
        "uname", "whoami", "id", "date", "df", "du", "stat", "file", "tree", "ps", "uptime",
        "readlink", "realpath", "basename", "dirname", "echo", "printf", "true", "false"
    )

    private val readOnlyGitSubcommands = setOf(
        "status", "log", "diff", "show", "branch", "tag", "rev-parse", "remote", "ls-files", "describe", "config"
    )

    private val readWriteGitSubcommands = setOf(
        "add", "commit", "pull", "clone", "checkout", "switch", "fetch", "merge", "stash", "init", "restore", "reset"
    )

    private val alwaysAskCredentialRegexes = listOf(
        Regex("""(?i)(?:^|[\s/'"`])\.env(?:\.[a-z0-9_-]+)?(?:$|[\s'"`])"""),
        Regex("""(?i)(?:^|[\s/'"`])id_rsa(?:\.pub)?(?:$|[\s'"`])"""),
        Regex("""(?i)(?:^|[\s/'"`])id_ed25519(?:\.pub)?(?:$|[\s'"`])"""),
        Regex("""(?i)[A-Za-z0-9._/\-]+\.(?:pem|key|keystore|jks|p12|pfx)(?:$|[\s'"`])"""),
        Regex("""(?i)(?:^|[\s/'"`])(?:secrets\.properties|google-services\.json|service-account\.json|local\.properties)(?:$|[\s'"`])"""),
        Regex("""(?i)(?:^|[\s/'"`])~/\.ssh/(?:id_|config|authorized_keys|known_hosts)""")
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
            "full access" in lower || "full-access" in lower || "full" in lower && "termux" in lower -> TermuxAccessLevel.FULL_ACCESS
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
        if ("termux_access_level" in lower || "aton_preferences" in lower || "com.atoncode.app" in lower && "shared_prefs" in lower) {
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

        // 1. curl|sh / wget|sh piping
        if (Regex("""(?i)\b(?:curl|wget)\b[^|]*\|\s*(?:sudo\s+)?(?:ba|z|da|a)?sh\b""").containsMatchIn(trimmed)) {
            return "Piping remote download directly into a shell (curl|sh / wget|sh) always requires approval."
        }

        // 2. rm -rf / delete outside project folder / find -delete / shred
        if (Regex("""(?i)\brm\b""").containsMatchIn(trimmed)) {
            val hasRecursiveForce = Regex("""(?i)\brm\s+[^;&|]*(?:-[a-z]*r[a-z]*f|-[a-z]*f[a-z]*r|--recursive\s+--force|--force\s+--recursive)""").containsMatchIn(trimmed)
            if (hasRecursiveForce) {
                return "Recursive forced deletion (rm -rf) always requires explicit approval."
            }
            if (Regex("""(?i)\brm\b[^;&|]*(?:\s/|^\s*~|\.\./)""").containsMatchIn(trimmed)) {
                val resolvedWorkDir = workDir?.trim()?.trimEnd('/')
                val tokens = TermuxCommandDetector.tokenizeWhitespace(trimmed)
                val pathArgs = tokens.dropWhile { it != "rm" }.drop(1).filterNot { it.startsWith("-") }
                val escapesWorkDir = pathArgs.any { arg ->
                    arg == "/" || arg == "~" || arg.startsWith("~/") || arg.contains("..") ||
                        (arg.startsWith("/") && (resolvedWorkDir.isNullOrBlank() || !arg.startsWith("$resolvedWorkDir/")))
                }
                if (escapesWorkDir) {
                    return "Deleting paths outside the active project folder always requires approval."
                }
            }
        }
        if (Regex("""(?i)\bfind\b[^;&|]*-delete\b|\bshred\b""").containsMatchIn(trimmed)) {
            return "Bulk/irreversible deletion always requires explicit approval."
        }

        // 3. git push (especially --force)
        if (Regex("""(?i)\bgit\s+(?:-[Cc]\s+\S+\s+)*push\b""").containsMatchIn(trimmed)) {
            return if ("--force" in lower || Regex("""\s-f(?:\s|$)""").containsMatchIn(lower) || "--force-with-lease" in lower) {
                "Force-pushing git history (git push --force) always requires approval."
            } else {
                "Pushing commits to a remote repository (git push) always requires approval."
            }
        }

        // 4. chmod / chown -R
        if (Regex("""(?i)\b(?:chmod|chown)\b[^;&|]*(?:\s-[a-zA-Z]*R|\s--recursive)""").containsMatchIn(trimmed)) {
            return "Recursive permission/ownership changes (chmod/chown -R) always require approval."
        }

        // 5. dd, mkfs, disk partitioning
        if (Regex("""(?i)(?:^|[;&|]\s*)(?:sudo\s+)?(?:dd|mkfs(?:\.[a-z0-9]+)?|fdisk|parted|wipefs)\b""").containsMatchIn(trimmed)) {
            return "Low-level disk or filesystem commands (dd/mkfs) always require approval."
        }

        // 6. kill -9 / killall -9
        if (Regex("""(?i)\b(?:kill|killall|pkill)\b[^;&|]*(?:-9|-SIGKILL|--signal\s+KILL)""").containsMatchIn(trimmed)) {
            return "Force-killing processes (kill -9) always requires approval."
        }

        // 7. reboot / shutdown
        if (Regex("""(?i)(?:^|[;&|]\s*)(?:sudo\s+)?(?:reboot|shutdown|poweroff|halt|init\s+[06])\b""").containsMatchIn(trimmed)) {
            return "System reboot/shutdown commands always require approval."
        }

        // 8. Writing under ~/.ssh, ~/.termux, ~/.bashrc, ~/.profile, ~/.zshrc
        val hasWriteOp = ">" in trimmed || ">>" in trimmed ||
            Regex("""(?i)\b(?:tee|cp|mv|ln|install|sed\s+-i|touch|mkdir|rm)\b""").containsMatchIn(trimmed)
        if (hasWriteOp && sensitiveDotfileWriteTargets.any { it.lowercase() in lower }) {
            return "Modifying shell startup or credential directories (~/.ssh, ~/.termux, ~/.bashrc, ~/.profile) always requires approval."
        }

        // 9. Reading or printing credential files
        if (alwaysAskCredentialRegexes.any { it.containsMatchIn(trimmed) }) {
            return "Accessing credential or private key files (.env, id_rsa, *.pem, *.key) always requires approval."
        }

        // 10. Sending files to remote hosts (scp, rsync remote, curl -T/-F/--upload-file)
        if (Regex("""(?i)(?:^|[;&|]\s*)scp\b""").containsMatchIn(trimmed)) {
            return "Transferring files with scp always requires approval."
        }
        if (Regex("""(?i)(?:^|[;&|]\s*)rsync\b""").containsMatchIn(trimmed) &&
            (Regex("""\S+@\S+:""").containsMatchIn(trimmed) || "rsync://" in lower || "::" in trimmed)
        ) {
            return "Transferring files to/from remote hosts with rsync always requires approval."
        }
        if (Regex("""(?i)\bcurl\b[^;&|]*(?:\s-[A-Za-z]*[TF]\b|--upload-file\b|--form\b|--data-binary\s+@)""").containsMatchIn(trimmed)) {
            return "Uploading files with curl (-T / -F) always requires approval."
        }

        return null
    }

    fun isReadOnlyCommand(rawCommand: String): Boolean {
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) return false
        // File redirection or in-place mutation disqualifies read-only
        if (containsOutputRedirection(trimmed)) return false

        val segments = trimmed.split(Regex("""&&|\|\||;|\|""")).map { it.trim() }.filter { it.isNotEmpty() }
        if (segments.isEmpty()) return false

        for (seg in segments) {
            val tokens = TermuxCommandDetector.tokenizeWhitespace(seg)
            if (tokens.isEmpty()) continue
            val exe = tokens.first().substringAfterLast('/').lowercase()
            val args = tokens.drop(1)
            when (exe) {
                in readOnlyCommands -> {
                    if (exe == "find" && args.any { it == "-delete" || it == "-exec" || it == "-execdir" || it == "-ok" }) {
                        return false
                    }
                    if (exe == "sed" || exe == "awk") return false
                }
                "git" -> {
                    val sub = args.firstOrNull { !it.startsWith("-") }?.lowercase() ?: return false
                    if (sub !in readOnlyGitSubcommands) return false
                }
                "python", "python3", "node", "nodejs", "java", "javac", "gcc", "clang", "rustc", "go", "cargo", "ruby", "php" -> {
                    if (!(args.size == 1 && (args[0] == "--version" || args[0] == "-v" || args[0] == "-V" || args[0] == "version"))) {
                        return false
                    }
                }
                "pip", "pip3" -> {
                    val sub = args.firstOrNull()?.lowercase() ?: return false
                    if (sub !in setOf("list", "show", "freeze", "check", "--version")) return false
                }
                "npm", "pnpm", "yarn" -> {
                    val sub = args.firstOrNull()?.lowercase() ?: return false
                    if (sub !in setOf("list", "ls", "view", "info", "outdated", "--version", "-v")) return false
                }
                "pkg", "apt", "apt-get" -> {
                    val sub = args.firstOrNull()?.lowercase() ?: return false
                    if (sub !in setOf("list-installed", "list-all", "search", "show", "list", "--version")) return false
                }
                else -> return false
            }
        }
        return true
    }

    fun isReadWriteCommand(rawCommand: String, workDir: String?): Boolean {
        if (isReadOnlyCommand(rawCommand)) return true
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase()

        // Any explicit path outside workDir with mutating intention requires Full access
        val resolvedWork = workDir?.trim()?.trimEnd('/')
        val tokens = TermuxCommandDetector.tokenizeWhitespace(trimmed)
        val accessesExternalAbsPath = tokens.any { tok ->
            tok.startsWith("/") &&
                !tok.startsWith("/data/data/com.termux/files/usr/") &&
                !tok.startsWith("/tmp") &&
                (resolvedWork.isNullOrBlank() || (tok != resolvedWork && !tok.startsWith("$resolvedWork/")))
        }
        if (accessesExternalAbsPath && (">" in trimmed || Regex("""(?i)\b(?:rm|mv|cp|mkdir|touch|tee|chmod|chown)\b""").containsMatchIn(trimmed))) {
            return false
        }

        val allowedReadWritePatterns = listOf(
            Regex("""(?i)\b(?:mkdir|touch|cp|mv|rm|tee|chmod|sed|awk)\b"""),
            Regex("""(?i)\b(?:pkg|apt|apt-get)\s+(?:install|update|upgrade|reinstall|search|show|list)\b"""),
            Regex("""(?i)\b(?:pip|pip3)\s+(?:install|uninstall|list|show|freeze|check)\b"""),
            Regex("""(?i)\b(?:npm|pnpm|yarn|bun)\s+(?:install|i|add|remove|uninstall|test|run|start|build|ci|init|exec)\b"""),
            Regex("""(?i)\b(?:npx|pytest|python|python3|node|nodejs|ruby|php|go|cargo|rustc|javac|java|make|cmake|gradle|\./gradlew|bash|sh)\b"""),
            Regex("""(?i)\bgit\s+(?:-[Cc]\s+\S+\s+)*(?:${(readOnlyGitSubcommands + readWriteGitSubcommands).joinToString("|")})\b"""),
            Regex("""(?i)\b(?:curl|wget)\b""")
        )
        if (allowedReadWritePatterns.any { it.containsMatchIn(lower) } || containsOutputRedirection(trimmed)) {
            // Disallow system-level admin commands under Read & write
            val systemAdminRegex = Regex("""(?i)\b(?:su|sudo|mount|umount|service|systemctl|iptables|ip|ifconfig|useradd|usermod|passwd)\b""")
            return !systemAdminRegex.containsMatchIn(trimmed)
        }
        return false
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

        // 0. Command attempting to alter ATON's access level -> always requires user approval card
        detectAccessLevelTamperAttempt(trimmed)?.let { targetLevel ->
            return TermuxPolicyEvaluation(
                outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                kind = TermuxCommandKind.ACCESS_LEVEL_CHANGE_REQUEST,
                reason = "Change Termux access to ${targetLevel.label}?",
                requestedAccessChange = targetLevel,
                allowAlwaysOption = false
            )
        }

        // 1. Check ALWAYS-ASK safety rules (active in EVERY access level, even if Auto-approve is ON!)
        val alwaysAskReason = detectAlwaysAskReason(trimmed, workDir)
        if (alwaysAskReason != null) {
            // User explicit DENY wildcard still wins and blocks
            val wildcard = AgentPermissionManager.findLastMatchingWildcardRule(
                rules = rules,
                toolKey = "shell",
                candidates = listOf(trimmed),
                isPath = false
            )
            if (wildcard?.decision == PermissionDecision.DENY.name) {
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

        // 2. Check user wildcard rules (shell:<pattern>) — higher priority than built-in defaults, last match wins
        val wildcardRule = AgentPermissionManager.findLastMatchingWildcardRule(
            rules = rules,
            toolKey = "shell",
            candidates = listOf(trimmed),
            isPath = false
        )
        if (wildcardRule != null) {
            when (wildcardRule.decision) {
                PermissionDecision.DENY.name -> return TermuxPolicyEvaluation(
                    outcome = PermissionCheckOutcome.DENY,
                    kind = classifyKind(trimmed, workDir),
                    reason = AgentPermissionManager.DENIED_BY_RULE_MESSAGE,
                    allowAlwaysOption = true
                )
                PermissionDecision.ALLOW_ONCE.name -> return TermuxPolicyEvaluation(
                    outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                    kind = classifyKind(trimmed, workDir),
                    reason = "Shell command requires approval by permission rule.",
                    allowAlwaysOption = true
                )
                PermissionDecision.ALWAYS_ALLOW.name -> {
                    if (accessLevel == TermuxAccessLevel.READ_ONLY && !isReadOnlyCommand(trimmed)) {
                        return TermuxPolicyEvaluation(
                            outcome = PermissionCheckOutcome.DENY,
                            kind = TermuxCommandKind.READ_WRITE,
                            reason = "Termux access is set to Read-only. Raise it to Read & write or Full access in Settings or ask in chat to allow this command.",
                            allowAlwaysOption = false
                        )
                    }
                    return TermuxPolicyEvaluation(
                        outcome = PermissionCheckOutcome.ALLOW,
                        kind = classifyKind(trimmed, workDir),
                        reason = "Allowed by shell wildcard permission rule.",
                        allowAlwaysOption = true
                    )
                }
            }
        }

        // 3. Enforce Termux access level
        val kind = classifyKind(trimmed, workDir)
        when (accessLevel) {
            TermuxAccessLevel.READ_ONLY -> {
                if (!isReadOnlyCommand(trimmed)) {
                    return TermuxPolicyEvaluation(
                        outcome = PermissionCheckOutcome.DENY,
                        kind = kind,
                        reason = "Termux access is Read-only; only inspection commands are allowed. Raise access to Read & write or Full access in Settings or ask in chat to change Termux access.",
                        allowAlwaysOption = false
                    )
                }
            }
            TermuxAccessLevel.READ_WRITE -> {
                if (!isReadWriteCommand(trimmed, workDir)) {
                    return TermuxPolicyEvaluation(
                        outcome = PermissionCheckOutcome.DENY,
                        kind = kind,
                        reason = "Termux access is Read & write; this system or out-of-workspace command requires Full access. Change Termux access in Settings or ask in chat.",
                        allowAlwaysOption = false
                    )
                }
            }
            TermuxAccessLevel.FULL_ACCESS -> {
                // Allowed subject to always-ask (checked above) and permission rules below
            }
        }

        // 4. Category permission rule / auto-approve mode for non-always-ask commands
        if (permissionMode == PermissionMode.ALLOW_READ_ONLY && kind != TermuxCommandKind.READ_ONLY) {
            return TermuxPolicyEvaluation(
                outcome = PermissionCheckOutcome.DENY,
                kind = kind,
                reason = "Agent permission mode is Read Only.",
                allowAlwaysOption = false
            )
        }

        val cmdCategoryRule = rules.lastOrNull { it.category == PermissionCategory.EXECUTE_COMMANDS.name }
        if (cmdCategoryRule?.decision == PermissionDecision.DENY.name) {
            return TermuxPolicyEvaluation(
                outcome = PermissionCheckOutcome.DENY,
                kind = kind,
                reason = AgentPermissionManager.DENIED_BY_RULE_MESSAGE,
                allowAlwaysOption = false
            )
        }

        // Inspection commands in any allowed access level run seamlessly without nagging unless rule says otherwise
        if (kind == TermuxCommandKind.READ_ONLY) {
            return TermuxPolicyEvaluation(
                outcome = PermissionCheckOutcome.ALLOW,
                kind = kind,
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
                kind = kind,
                reason = "Auto-approved within ${accessLevel.label} Termux access.",
                allowAlwaysOption = true
            )
        } else {
            TermuxPolicyEvaluation(
                outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                kind = kind,
                reason = "Approve Termux command (${accessLevel.label})?",
                allowAlwaysOption = true
            )
        }
    }

    private fun classifyKind(command: String, workDir: String?): TermuxCommandKind {
        return when {
            detectAccessLevelTamperAttempt(command) != null -> TermuxCommandKind.ACCESS_LEVEL_CHANGE_REQUEST
            detectAlwaysAskReason(command, workDir) != null -> TermuxCommandKind.ALWAYS_ASK
            isReadOnlyCommand(command) -> TermuxCommandKind.READ_ONLY
            isReadWriteCommand(command, workDir) -> TermuxCommandKind.READ_WRITE
            else -> TermuxCommandKind.FULL_ACCESS_GENERAL
        }
    }

    private fun containsOutputRedirection(cmd: String): Boolean {
        // Ignore harmless stderr redirection 2>&1 / 2>/dev/null
        val stripped = cmd
            .replace("2>&1", "")
            .replace("2>/dev/null", "")
            .replace("2> /dev/null", "")
        return Regex("""(?:^|[^0-9])>{1,2}""").containsMatchIn(stripped)
    }
}
