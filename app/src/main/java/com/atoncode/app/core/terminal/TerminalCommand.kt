package com.atoncode.app.core.terminal

import com.atoncode.app.domain.model.CommandRiskLevel
import com.atoncode.app.domain.model.TerminalCommandCategory
import java.io.File
import java.util.UUID

data class DetectedExecutable(
    val name: String,
    val path: String? = null,
    val isAvailable: Boolean = false,
    val version: String? = null,
    val notes: String = ""
)

data class TerminalEnvironmentInfo(
    val shellPath: String?,
    val shellName: String,
    val shellVersion: String?,
    val isShellAvailable: Boolean,
    val currentWorkingDirectory: String,
    val defaultWorkspaceDirectory: String,
    val appFilesDirectory: String,
    val appCacheDirectory: String,
    val androidUidSummary: String,
    val utilities: List<DetectedExecutable>,
    val devTools: List<DetectedExecutable>,
    val limitations: List<String>,
    val detectedAt: Long = System.currentTimeMillis()
)

data class ParsedShellSegment(
    val tokens: List<String>,
    val executable: String,
    val arguments: List<String>,
    val hasRedirection: Boolean = false,
    val redirectionTargets: List<String> = emptyList()
)

data class ParsedShellCommand(
    val rawCommand: String,
    val segments: List<ParsedShellSegment>,
    val hasCommandSubstitution: Boolean = false,
    val hasChainingOrPipe: Boolean = false,
    val hasRedirection: Boolean = false,
    val hasNewlines: Boolean = false,
    val parseError: String? = null
)

data class WorkingDirectoryResolution(
    val resolvedDir: File?,
    val displayPath: String,
    val isProjectPosixAccessible: Boolean,
    val safLimitationNotice: String? = null,
    val errorMessage: String? = null
)

data class TerminalCommand(
    val id: String = UUID.randomUUID().toString(),
    val terminalSessionId: String,
    val rawCommand: String,
    val workingDirectory: String,
    val projectId: String? = null,
    val timeoutMs: Long = 30_000L,
    val maxOutputLines: Int = 1000,
    val maxOutputBytes: Int = 256 * 1024,
    val initiatedByAgent: Boolean = false,
    val agentSessionId: String? = null,
    val agentTaskId: String? = null,
    val environmentOverrides: Map<String, String> = emptyMap()
)

data class TerminalPermissionEvaluation(
    val outcome: TerminalPermissionOutcome,
    val riskLevel: CommandRiskLevel,
    val category: TerminalCommandCategory,
    val reason: String,
    val workingDirectory: String,
    val sanitizedCommand: String,
    val allowAlwaysOption: Boolean = false
)

enum class TerminalPermissionOutcome {
    ALLOW,
    REQUIRE_APPROVAL,
    DENY,
    BLOCKED
}
