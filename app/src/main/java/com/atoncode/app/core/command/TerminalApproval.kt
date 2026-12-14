package com.atoncode.app.core.command

import com.atoncode.app.domain.model.CommandRiskLevel
import com.atoncode.app.domain.model.TerminalCommandCategory
import java.util.UUID

/** The user's answer to a [TerminalApprovalRequest]. */
enum class TerminalApprovalDecision {
    ALLOW_ONCE,
    ALLOW_CATEGORY_ALWAYS,
    REJECT,
    CANCEL
}

/**
 * A command waiting for the user's approval, with everything the dialog needs to
 * explain it: the redacted command, the working directory, the risk level, and
 * why the classifier flagged it.
 */
data class TerminalApprovalRequest(
    val approvalId: String = UUID.randomUUID().toString(),
    val terminalSessionId: String,
    val commandText: String,
    val sanitizedCommand: String,
    val workingDirectory: String,
    val riskLevel: CommandRiskLevel,
    val category: TerminalCommandCategory,
    val reason: String,
    val allowAlwaysOption: Boolean,
    val initiatedByAgent: Boolean
)
