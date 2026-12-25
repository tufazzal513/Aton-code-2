package com.atoncode.app.core.command

import com.atoncode.app.core.agent.AgentPermissionManager
import com.atoncode.app.domain.model.CommandRiskLevel
import com.atoncode.app.domain.model.TerminalCommandCategory
import java.io.File

/**
 * The verdict for one command: its risk level, its category, a human-readable
 * reason, and whether it touches sensitive files (`.env`, keystores).
 */
data class CommandClassification(
    val riskLevel: CommandRiskLevel,
    val category: TerminalCommandCategory,
    val reason: String,
    val involvesSensitiveFile: Boolean = false
)

/**
 * Classifies a parsed command by risk before it is run, so the approval dialog
 * can show what a command actually does and an agent cannot silently hide it.
 */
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

    /**
     * App-private locations that must never be written into by the agent.
     *
     * IMPORTANT — honest wording: this block is text matching on the tokens of a
     * parsed command line, NOT a real sandbox or OS-level permission. Real
     * protection comes from the product shell only running under
     * [AgentCommandPolicy.PRODUCT_SHELL] plus the approval dialog.
     */
    private val appPrivatePaths = listOf(
        "com.atoncode.agent",
        "com.atoncode.app",
        "/data/data",
        "/data/user",
        "/data/user_de",
        "databases",
        "shared_prefs",
        "no_backup",
        "code_cache",
        "lib",
        "oat",
        "aton_trash",
        "write_backup_",
        "/proc/self"
    )

    private fun findAppPrivatePathViolation(token: String): String? {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) return null
        return appPrivatePaths.firstOrNull { trimmed.contains(it, ignoreCase = true) }?.let { hit ->
            "App-private path blocked: \"$hit\" (best-effort text matching, not a sandbox). Command token: $token"
        }
    }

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
            val appPrivateViolation = allPathCheckTokens.firstNotNullOfOrNull(::findAppPrivatePathViolation)
            if (appPrivateViolation != null) {
                return CommandClassification(
                    riskLevel = CommandRiskLevel.BLOCKED,
                    category = TerminalCommandCategory.SYSTEM_MODIFICATION,
                    reason = appPrivateViolation
                )
            }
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

    /**
     * Whether "always allow this category" may be offered for a classification.
     *
     * Sensitive files, high-risk and blocked commands can never be
     * blanket-approved, and nor can the categories that install packages, touch
     * the network, delete data, or modify the system.
     */
    fun isAlwaysAllowPermitted(classification: CommandClassification): Boolean {
        if (classification.involvesSensitiveFile) return false
        if (classification.riskLevel == CommandRiskLevel.HIGH_RISK ||
            classification.riskLevel == CommandRiskLevel.BLOCKED
        ) {
            return false
        }
        return classification.category !in setOf(
            TerminalCommandCategory.DESTRUCTIVE,
            TerminalCommandCategory.PACKAGE_INSTALL,
            TerminalCommandCategory.NETWORK,
            TerminalCommandCategory.SYSTEM_MODIFICATION
        )
    }
}
