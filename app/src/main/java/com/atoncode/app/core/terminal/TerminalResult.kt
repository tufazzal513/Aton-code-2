package com.atoncode.app.core.terminal

import com.atoncode.app.domain.model.CommandRiskLevel
import com.atoncode.app.domain.model.TerminalCommandCategory

data class TerminalResult(
    val commandId: String,
    val terminalSessionId: String,
    val commandText: String,
    val workingDirectory: String,
    val status: String,
    val exitCode: Int? = null,
    val stdout: String = "",
    val stderr: String = "",
    val combinedOutput: String = "",
    val durationMs: Long = 0L,
    val timedOut: Boolean = false,
    val wasCancelled: Boolean = false,
    val outputTruncated: Boolean = false,
    val truncationNotice: String? = null,
    val errorMessage: String? = null,
    val riskLevel: CommandRiskLevel = CommandRiskLevel.SAFE,
    val commandCategory: TerminalCommandCategory = TerminalCommandCategory.READ_ONLY
) {
    val isSuccess: Boolean
        get() = status == com.atoncode.app.core.database.TerminalExecutionStatus.COMPLETED && exitCode == 0
}
