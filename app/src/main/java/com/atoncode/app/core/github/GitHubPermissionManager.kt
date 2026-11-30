package com.atoncode.app.core.github

import com.atoncode.app.core.database.GitHubOperationHistoryDao
import com.atoncode.app.core.database.GitHubOperationHistoryEntity
import com.atoncode.app.core.database.GitHubPermissionDao
import com.atoncode.app.core.database.GitHubPermissionEntity
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionDecision
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * Dedicated GitHub Operation Permission & Approval Manager.
 * Evaluates all 13 GitHubOperationCategory scopes, enforces AgentMode.PLAN read-only lock,
 * honors GitHubPermissionMode (Ask Every Time, Read Only, Allow Approved Categories, Manual Approval Only),
 * and ALWAYS requires interactive confirmation for high-risk/destructive operations.
 */
class GitHubPermissionManager(
    private val permissionDao: GitHubPermissionDao,
    private val historyDao: GitHubOperationHistoryDao
) {
    val rules: Flow<List<GitHubPermissionEntity>> = permissionDao.observeAll()
    val operationHistory: Flow<List<GitHubOperationHistoryEntity>> = historyDao.observeAll()

    suspend fun evaluate(
        category: GitHubOperationCategory,
        repoFullName: String?,
        mode: GitHubPermissionMode,
        agentMode: AgentMode? = null,
        sessionApprovedCategories: Set<GitHubOperationCategory> = emptySet(),
        forceExplicitApproval: Boolean = false
    ): GitHubPermissionCheckResult {
        val risk = category.riskLevel
        val allowAlways = !category.alwaysRequireExplicitApproval &&
            risk != GitHubRiskLevel.CRITICAL &&
            !forceExplicitApproval

        // 1. Plan Mode strictly forbids all mutating GitHub operations.
        if (agentMode == AgentMode.PLAN && category.isMutating) {
            return GitHubPermissionCheckResult(
                outcome = GitHubPermissionOutcome.DENY,
                category = category,
                riskLevel = risk,
                reason = "Plan Mode is read-only and blocks ${category.label}.",
                allowAlwaysOption = false
            )
        }

        // 2. Read Only mode blocks every mutating GitHub operation.
        if (mode == GitHubPermissionMode.ALLOW_READ_ONLY && category.isMutating) {
            return GitHubPermissionCheckResult(
                outcome = GitHubPermissionOutcome.DENY,
                category = category,
                riskLevel = risk,
                reason = "GitHub Permission Mode is Read Only; ${category.label} is blocked.",
                allowAlwaysOption = false
            )
        }

        // 3. Explicit per-repo or GLOBAL DENY always overrides any mode.
        val rulesList = permissionDao.getAll()
        val effectiveRule = findEffectiveRule(rulesList, category, repoFullName)
        if (effectiveRule?.decision == PermissionDecision.DENY.name) {
            return GitHubPermissionCheckResult(
                outcome = GitHubPermissionOutcome.DENY,
                category = category,
                riskLevel = risk,
                reason = "${category.label} is denied by your GitHub permission rule.",
                allowAlwaysOption = false
            )
        }

        // 4. Read operations are safe by default unless denied above or in Manual-with-explicit mode?
        // In Read Only and Approved/Ask modes, GITHUB_READ executes directly unless explicitly denied.
        if (!category.isMutating && !forceExplicitApproval) {
            return GitHubPermissionCheckResult(
                outcome = GitHubPermissionOutcome.ALLOW,
                category = category,
                riskLevel = risk,
                reason = "${category.label} is a read-only inspection operation.",
                allowAlwaysOption = true
            )
        }

        // 5. High-risk / destructive / security-sensitive operations ALWAYS require interactive approval.
        if (category.alwaysRequireExplicitApproval || forceExplicitApproval) {
            return GitHubPermissionCheckResult(
                outcome = GitHubPermissionOutcome.REQUIRE_APPROVAL,
                category = category,
                riskLevel = risk,
                reason = "${category.label} is a protected action requiring explicit user confirmation.",
                allowAlwaysOption = allowAlways
            )
        }

        // 6. Manual Approval Only & Ask Every Time always prompt before mutating.
        if (mode == GitHubPermissionMode.MANUAL_APPROVAL_ONLY || mode == GitHubPermissionMode.ASK_EVERY_TIME) {
            return GitHubPermissionCheckResult(
                outcome = GitHubPermissionOutcome.REQUIRE_APPROVAL,
                category = category,
                riskLevel = risk,
                reason = "${mode.label} requires confirmation for ${category.label}.",
                allowAlwaysOption = mode != GitHubPermissionMode.MANUAL_APPROVAL_ONLY && allowAlways
            )
        }

        // 7. ALLOW_APPROVED_CATEGORIES: auto-allow only if user approved in session or persisted rule.
        if (category in sessionApprovedCategories || effectiveRule?.decision == PermissionDecision.ALWAYS_ALLOW.name) {
            return GitHubPermissionCheckResult(
                outcome = GitHubPermissionOutcome.ALLOW,
                category = category,
                riskLevel = risk,
                reason = "${category.label} is pre-approved.",
                allowAlwaysOption = allowAlways
            )
        }

        return GitHubPermissionCheckResult(
            outcome = GitHubPermissionOutcome.REQUIRE_APPROVAL,
            category = category,
            riskLevel = risk,
            reason = "Approval required for ${category.label}.",
            allowAlwaysOption = allowAlways
        )
    }

    suspend fun persistRuleDecision(
        category: GitHubOperationCategory,
        repoScope: String,
        decision: PermissionDecision
    ) {
        val cleanScope = repoScope.trim().ifBlank { "GLOBAL" }
        val id = "${cleanScope.lowercase()}_${category.name.lowercase()}"
        permissionDao.upsert(
            GitHubPermissionEntity(
                id = id,
                category = category.name,
                scope = cleanScope,
                decision = decision.name,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun resetRule(id: String) = permissionDao.deleteById(id)

    suspend fun clearAllRules() = permissionDao.clearAll()

    suspend fun recordOperation(
        accountId: String?,
        repoFullName: String?,
        category: GitHubOperationCategory,
        operationName: String,
        targetSummary: String,
        status: String,
        approvalDecision: String?,
        errorMessage: String? = null
    ) {
        val safeSummary = GitHubSecretRedactor.redact(targetSummary).take(500)
        historyDao.upsert(
            GitHubOperationHistoryEntity(
                id = UUID.randomUUID().toString(),
                accountLogin = accountId.orEmpty(),
                repoFullName = repoFullName.orEmpty(),
                category = category.name,
                operationName = operationName,
                targetResource = safeSummary,
                summary = safeSummary,
                riskLevel = category.riskLevel.name,
                approvalStatus = approvalDecision ?: "AUTO_ALLOWED",
                executionStatus = status,
                errorMessage = errorMessage?.let { GitHubSecretRedactor.redact(it).take(500) },
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearOperationHistory() = historyDao.clearAll()

    private fun findEffectiveRule(
        rules: List<GitHubPermissionEntity>,
        category: GitHubOperationCategory,
        repoFullName: String?
    ): GitHubPermissionEntity? {
        if (!repoFullName.isNullOrBlank()) {
            rules.firstOrNull {
                it.scope.equals(repoFullName, ignoreCase = true) && it.category == category.name
            }?.let { return it }
        }
        return rules.firstOrNull { it.scope == "GLOBAL" && it.category == category.name }
    }
}
