package com.atoncode.app.core.command

import com.atoncode.app.domain.model.CommandRiskLevel
import com.atoncode.app.domain.model.TerminalCommandCategory
import java.io.File

/**
 * What ATON's agent is allowed to do with one command line.
 *
 * This is the single policy boundary for `run_command`: [com.atoncode.app.core.agent.AgentToolExecutor]
 * asks this object before an approval decision is made, and
 * [com.atoncode.app.core.agent.RunCommandTool] asks it again before starting a
 * process, so a direct tool call (tests, "Re-run") cannot bypass it either.
 */
enum class CommandPolicyDecision {
    /** Safe, project-contained read-only command; may run without asking. */
    AUTO_ALLOW,

    /** Supported and project-contained, but the user must explicitly approve it. */
    REQUIRE_APPROVAL,

    /** Never executed. [CommandPolicyVerdict.reason] explains why, honestly. */
    BLOCK
}

/** The verdict for one command line, with what the approval UI needs to explain it. */
data class CommandPolicyVerdict(
    val decision: CommandPolicyDecision,
    val riskLevel: CommandRiskLevel,
    val category: TerminalCommandCategory,
    val reason: String,
    val involvesSensitiveFile: Boolean = false,
    /** Command with secret-looking tokens masked, safe to show in chat/logs. */
    val redactedCommand: String
)

/**
 * The agent-side command policy (STEP 6).
 *
 * Design limits, deliberately narrow:
 * - The product shell is the phone's own `/system/bin/sh`. `/bin/sh` exists only
 *   so JVM unit tests can run on a desktop/CI Linux host; it is never chosen on
 *   an Android runtime.
 * - Only a short, explicit list of read-only commands may auto-run, and only
 *   when the whole line is a single segment with no redirection or chaining.
 * - Shells, wrappers, privilege tools, network/download tools, package managers,
 *   interpreters and build runtimes are hard-blocked. They are not on the phone
 *   anyway, and STEP 6 explicitly forbids downloading or running binaries.
 * - App-private locations (`com.atoncode.agent`, `com.atoncode.app`, `/data/data`, `/data/user`,
 *   `/data/user_de`, `databases`, `shared_prefs`, `no_backup`, `code_cache`, `lib`,
 *   `oat`, `aton_trash`, `write_backup_`, `/proc/self`) are hard-blocked as text
 *   tokens by [CommandRiskClassifier]. IMPORTANT — this block is best-effort text
 *   matching, NOT a real sandbox or OS-level permission. Real protection comes
 *   from the product shell only running under [AgentCommandPolicy.PRODUCT_SHELL]
 *   plus the approval dialog.
 * - Anything else the agent can run (file changes, delete, `sed -i`) needs the
 *   user's explicit approval; `autoApproveCommands` cannot cover it.
 */
object AgentCommandPolicy {

    /** The only shell ATON runs commands with on Android. */
    const val PRODUCT_SHELL = "/system/bin/sh"

    /** JVM test fixture only. Never selected on an Android runtime. */
    const val JVM_FIXTURE_SHELL = "/bin/sh"

    /**
     * Pure so it can be asserted in a JVM test: on Android the product shell is
     * used, and no other path is ever substituted.
     */
    fun shellBinaryFor(isAndroidRuntime: Boolean): String =
        if (isAndroidRuntime) PRODUCT_SHELL else JVM_FIXTURE_SHELL

    /** True on a real device (ART/Dalvik), false in JVM unit tests. */
    val isAndroidRuntime: Boolean
        get() = System.getProperty("java.vm.name").orEmpty().contains("Dalvik", ignoreCase = true) ||
            System.getProperty("java.runtime.name").orEmpty().contains("Android", ignoreCase = true)

    /** The shell this process must use to run a command. */
    fun shellBinary(): String = shellBinaryFor(isAndroidRuntime)

    /**
     * The complete read-only auto-allow list. Every entry is inspected by
     * [CommandRiskClassifier] as well; membership here is necessary, not sufficient.
     */
    val autoAllowExecutables: Set<String> = setOf(
        "pwd", "ls", "dir", "cat", "grep", "egrep", "fgrep", "find", "wc",
        "head", "tail", "stat", "echo", "printf", "file", "tree",
        "md5sum", "sha256sum", "diff", "cmp", "sort", "uniq", "cut", "tr",
        "nl", "od", "hexdump", "which", "basename", "dirname", "realpath",
        "true", "false", "test", "["
    )

    /** Supported commands that always need explicit approval. */
    private val approvalOnlyExecutables: Set<String> = setOf(
        "cp", "mv", "mkdir", "touch", "ln", "tee",
        "rm", "rmdir", "unlink", "truncate",
        "sed",
        // Harmless but pointless without approval; keeps the timeout path testable.
        "sleep"
    )

    /**
     * Hard-blocked: shells and wrappers that re-interpret their arguments, root
     * and process tools, network/download tools, package managers, language
     * runtimes and build tools, and text tools that can spawn processes.
     */
    private val blockedExecutables: Set<String> = setOf(
        // Shells / indirection: they would hide what actually runs.
        "sh", "bash", "zsh", "ash", "dash", "ksh", "mksh", "busybox", "toybox",
        "eval", "exec", "source", ".", "command", "xargs", "env", "nohup",
        "setsid", "timeout", "watch", "awk", "gawk", "mawk",
        // Privilege, processes and system state.
        "su", "sudo", "doas", "magisk", "tsu", "pkexec", "run-as", "chroot",
        "nsenter", "mount", "umount", "insmod", "rmmod", "modprobe",
        "setenforce", "reboot", "shutdown", "poweroff", "halt", "mkfs", "fdisk", "dd",
        "kill", "killall", "pkill", "chmod", "chown", "chgrp", "ulimit", "export", "unset",
        // Network and downloads.
        "curl", "wget", "nc", "ncat", "netcat", "ssh", "scp", "sftp", "ftp",
        "telnet", "ping", "ping6", "dig", "nslookup", "host", "traceroute",
        "rsync", "aria2c", "tftp", "adb",
        // Package managers.
        "pip", "pip3", "pkg", "apt", "apt-get", "dpkg", "apk", "apk-add",
        "gem", "conda", "brew", "yum", "dnf",
        // Runtimes and build tools.
        "git", "python", "python3", "node", "nodejs", "npm", "npx", "yarn",
        "pnpm", "java", "javac", "kotlinc", "gradle", "gradlew", "mvn",
        "make", "cmake", "go", "rustc", "cargo", "pytest", "perl", "ruby",
        "php", "lua", "tclsh"
    )

    private val supportedExecutables: Set<String> = autoAllowExecutables + approvalOnlyExecutables

    /**
     * Classifies a raw command line for the agent.
     *
     * @param rawCommand exactly what the model asked for, unmodified.
     * @param workingDirectory resolved project directory the process would start in.
     * @param allowedRoots the project/workspace roots a path may point into.
     */
    fun evaluate(
        rawCommand: String,
        workingDirectory: File,
        allowedRoots: List<File>
    ): CommandPolicyVerdict {
        val redactedCommand = TerminalSecretRedactor.redact(rawCommand)
        val parsed = ShellCommandParser.parse(rawCommand)

        if (parsed.parseError != null) {
            return CommandPolicyVerdict(
                decision = CommandPolicyDecision.BLOCK,
                riskLevel = CommandRiskLevel.BLOCKED,
                category = TerminalCommandCategory.SYSTEM_MODIFICATION,
                reason = parsed.parseError,
                redactedCommand = redactedCommand
            )
        }

        val classification = CommandRiskClassifier.classify(
            parsed = parsed,
            workingDir = workingDirectory,
            allowedRoots = allowedRoots,
            interactive = false
        )

        fun verdict(decision: CommandPolicyDecision, reason: String) = CommandPolicyVerdict(
            decision = decision,
            riskLevel = classification.riskLevel,
            category = classification.category,
            reason = reason,
            involvesSensitiveFile = classification.involvesSensitiveFile,
            redactedCommand = redactedCommand
        )

        if (classification.riskLevel == CommandRiskLevel.BLOCKED) {
            return verdict(CommandPolicyDecision.BLOCK, classification.reason)
        }

        val executableNames = parsed.segments.map { it.executable.substringAfterLast('/').lowercase() }

        val blocked = executableNames.firstOrNull { it in blockedExecutables }
        if (blocked != null) {
            return verdict(
                CommandPolicyDecision.BLOCK,
                "'$blocked' is not available to the AI. ATON only runs the phone's basic " +
                    "read-only file commands plus simple project file operations: there is no " +
                    "shell, download, package manager, git, Python, Node.js or other runtime on the device shell."
            )
        }

        // `find`/`sed` style tools can still spawn or rewrite things through their flags,
        // so the dangerous flags are blocked rather than merely flagged as high risk.
        val forbiddenFindFlag = setOf("-exec", "-execdir", "-ok", "-okdir", "-delete", "-fprint", "-fprintf", "-fls")
        val forbiddenFlag = parsed.segments.firstNotNullOfOrNull { segment ->
            val exe = segment.executable.substringAfterLast('/').lowercase()
            val lowerArgs = segment.arguments.map { it.lowercase() }
            val findFlag = lowerArgs.firstOrNull { it in forbiddenFindFlag }
            when {
                exe == "find" && findFlag != null -> "find $findFlag"
                exe == "sort" && lowerArgs.any { it == "-o" || it.startsWith("--output") } -> "sort -o"
                exe == "tree" && lowerArgs.contains("-o") -> "tree -o"
                else -> null
            }
        }
        if (forbiddenFlag != null) {
            return verdict(
                CommandPolicyDecision.BLOCK,
                "'$forbiddenFlag' can run other programs or write files, which is outside the " +
                    "read-only command set. Use the file tools for that."
            )
        }

        val unsupported = executableNames.firstOrNull { it !in supportedExecutables }
        if (unsupported != null) {
            return verdict(
                CommandPolicyDecision.BLOCK,
                "'$unsupported' is not on ATON's supported command list. Use the file tools " +
                    "(`read_file`, `write_file`, `replace_text`, `list_directory`, `search_project_files`) instead."
            )
        }

        if (classification.involvesSensitiveFile) {
            return verdict(
                CommandPolicyDecision.REQUIRE_APPROVAL,
                classification.reason
            )
        }

        if (parsed.hasRedirection || parsed.hasChainingOrPipe || parsed.segments.size > 1) {
            return verdict(
                CommandPolicyDecision.REQUIRE_APPROVAL,
                "Pipes, chaining and output redirection change more than one thing; each " +
                    "command line needs its own explicit approval."
            )
        }

        // Wildcards, bare dollars and parens can hide or expand to more than one path,
        // so they are never auto-allowed; explicit approval is required for each call.
        if (parsed.hasMetachar || parsed.hasBareDollar || parsed.hasParens) {
            return verdict(
                CommandPolicyDecision.REQUIRE_APPROVAL,
                "Wildcards, bare dollar expansion or parenthesised command lines need your " +
                    "explicit approval; they are not run without asking."
            )
        }

        // Supported file-changing tools are never auto-run, whatever `autoApproveCommands`
        // says: they can create, overwrite or delete project files.
        val approvalOnly = executableNames.firstOrNull { it in approvalOnlyExecutables }
        if (approvalOnly != null) {
            return verdict(
                CommandPolicyDecision.REQUIRE_APPROVAL,
                "'$approvalOnly' is not on the read-only command list, so each call needs your " +
                    "explicit approval."
            )
        }

        val needsApproval = when (classification.category) {
            TerminalCommandCategory.READ_ONLY -> false
            TerminalCommandCategory.FILE_MODIFICATION,
            TerminalCommandCategory.DESTRUCTIVE,
            TerminalCommandCategory.SYSTEM_MODIFICATION,
            TerminalCommandCategory.BUILD,
            TerminalCommandCategory.GIT,
            TerminalCommandCategory.NETWORK,
            TerminalCommandCategory.PACKAGE_INSTALL -> true
        }
        if (needsApproval || classification.riskLevel.severityOrder >= CommandRiskLevel.MODERATE_RISK.severityOrder) {
            return verdict(CommandPolicyDecision.REQUIRE_APPROVAL, classification.reason)
        }

        if (executableNames.all { it in autoAllowExecutables }) {
            return verdict(
                CommandPolicyDecision.AUTO_ALLOW,
                "Read-only command inside the project: ${classification.reason}"
            )
        }

        return verdict(CommandPolicyDecision.REQUIRE_APPROVAL, classification.reason)
    }
}
