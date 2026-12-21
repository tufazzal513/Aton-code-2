package com.atoncode.app.core.command

import com.atoncode.app.domain.model.TerminalCommandCategory
import java.io.File

/**
 * STEP 6c — the small, pure mapping that turns a [CommandPolicyVerdict] into the
 * facts an approval card must show: the already-redacted command, a
 * project-relative working directory, the risk/category badge and the honest
 * "why is this being asked" lines.
 *
 * Everything here is display text only. Redaction is a display/log safeguard, it
 * is **not** an execution safeguard: [AgentCommandPolicy.evaluate] already
 * decided what may run, and `run_command` re-checks it right before starting a
 * process.
 */
object CommandApprovalDetails {

    /** Shown instead of a path when the caller could not resolve one. */
    const val UNKNOWN_WORKING_DIRECTORY = "(project root)"

    /**
     * Formats the working directory the way a user thinks about it: `.` for the
     * project root, `sub/dir` for a subfolder, and the absolute path only when it
     * is genuinely outside the project (which the policy would already have
     * refused for agent commands).
     */
    fun displayWorkingDirectory(workingDirectory: File?, projectRoot: File?): String {
        val dir = workingDirectory?.path?.trim()?.replace('\\', '/').orEmpty().trimEnd('/')
        if (dir.isEmpty()) return UNKNOWN_WORKING_DIRECTORY
        val root = projectRoot?.path?.trim()?.replace('\\', '/').orEmpty().trimEnd('/')
        if (root.isEmpty()) return dir
        if (dir == root) return "."
        if (dir.startsWith("$root/")) return dir.removePrefix("$root/")
        return dir
    }

    /** One-line badge text, e.g. `Moderate Risk · File & directory modification`. */
    fun riskBadge(verdict: CommandPolicyVerdict): String =
        "${verdict.riskLevel.label} · ${verdict.category.label}"

    /**
     * Explicit, category-driven reasons for the card. The classifier's own text is
     * shown separately, so this list is short, concrete and never speculative: it
     * only names what the category actually covers.
     */
    fun warningHighlights(verdict: CommandPolicyVerdict): List<String> = buildList {
        when (verdict.category) {
            TerminalCommandCategory.NETWORK ->
                add("Network access: this command can contact a remote host or download data.")
            TerminalCommandCategory.PACKAGE_INSTALL ->
                add("Package change: this command would install or modify software.")
            TerminalCommandCategory.FILE_MODIFICATION ->
                add("Writes files: this command can create, move or modify project files.")
            TerminalCommandCategory.DESTRUCTIVE ->
                add("Deletes data: this command can remove or overwrite files.")
            TerminalCommandCategory.SYSTEM_MODIFICATION ->
                add("System/process change: this command alters system or process state.")
            TerminalCommandCategory.GIT ->
                add("Git change: this command can modify the repository state.")
            TerminalCommandCategory.BUILD ->
                add("Build/runtime tool: this command runs a build or script.")
            TerminalCommandCategory.READ_ONLY -> Unit
        }
        if (verdict.involvesSensitiveFile) {
            add("Sensitive file: this command touches .env, keystore or credentials.")
        }
        if (verdict.reason.contains("pipe", ignoreCase = true) ||
            verdict.reason.contains("chaining", ignoreCase = true) ||
            verdict.reason.contains("redirection", ignoreCase = true)
        ) {
            add("Multiple steps: pipes, chaining or redirection are not inspected one by one.")
        }
        if (isEmpty()) {
            add("This command is not on the read-only allow-list, so it needs your explicit approval.")
        }
    }

    /**
     * Whether the card may offer `Always allow`.
     *
     * Only a command the classifier *and* the policy both treat as safe, read-only
     * and project-contained may be remembered; a write, delete, pipe, sensitive
     * file, blocked risk or any non read-only category never can.
     */
    fun allowAlwaysOption(verdict: CommandPolicyVerdict): Boolean =
        verdict.decision == CommandPolicyDecision.AUTO_ALLOW &&
            verdict.category == TerminalCommandCategory.READ_ONLY &&
            !verdict.involvesSensitiveFile
}
