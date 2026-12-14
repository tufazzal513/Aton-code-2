package com.atoncode.app.core.terminal

import com.atoncode.app.core.agent.AgentPermissionManager
import com.atoncode.app.core.command.CommandClassification
import com.atoncode.app.core.command.CommandRiskClassifier
import com.atoncode.app.core.command.ShellCommandParser
import com.atoncode.app.core.command.TerminalSecretRedactor
import com.atoncode.app.core.command.WorkingDirectoryValidator
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.CommandRiskLevel
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.TerminalApprovalMode
import com.atoncode.app.domain.model.TerminalCommandCategory
import java.io.File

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
