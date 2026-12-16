package com.atoncode.app.core.agent

import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.files.PathSanitizer
import com.atoncode.app.core.files.ProtectedPaths
import com.atoncode.app.core.files.ProjectFileTransfer
import com.atoncode.app.core.files.ProjectPathResolver
import com.atoncode.app.core.files.TransferLocation
import com.atoncode.app.core.mcp.McpToolPermissionOverride
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode

enum class PermissionCheckOutcome {
    ALLOW,
    REQUIRE_APPROVAL,
    DENY
}

data class PermissionEvaluation(
    val outcome: PermissionCheckOutcome,
    val category: PermissionCategory,
    val reason: String,
    val isSensitivePath: Boolean = false,
    val isBulkOperation: Boolean = false
)

/**
 * Enforces agent execution permissions strictly at the executor layer.
 * Respects AgentMode (PLAN blocks all mutations), PermissionMode, per-project & global rules,
 * sensitive file path protection, bulk-change confirmation, and Phase 5 shell-execution lock.
 */
class AgentPermissionManager(
    private val rulesProvider: suspend () -> List<PermissionRuleEntity>,
    private val ruleSaver: suspend (PermissionRuleEntity) -> Unit,
    private val gitHubPermissionManager: com.atoncode.app.core.github.GitHubPermissionManager? = null,
    private val gitHubPermissionModeProvider: suspend () -> com.atoncode.app.core.github.GitHubPermissionMode = {
        com.atoncode.app.core.github.GitHubPermissionMode.ASK_EVERY_TIME
    },
    private val projectRulesProvider: suspend (String?) -> List<PermissionRuleEntity> = { emptyList() }
) {
    companion object {
        const val DENIED_BY_RULE_MESSAGE = "Denied by permission rule"

        val SUPPORTED_WILDCARD_KEYS = setOf(
            "shell",
            "edit",
            "read",
            "webfetch",
            "websearch",
            "mcp",
            "external_directory"
        )

        private val SENSITIVE_EXACT_NAMES = setOf(
            ".env",
            ".env.local",
            ".env.production",
            ".env.development",
            "local.properties",
            "google-services.json",
            "secrets.properties",
            "service-account.json",
            "id_rsa",
            "id_ed25519"
        )

        private val SENSITIVE_EXTENSIONS = setOf(
            "keystore", "jks", "p12", "pfx", "pem", "key", "secret"
        )

        fun isSensitiveProjectPath(relativePath: String): Boolean {
            val segments = PathSanitizer.sanitizeRelativePath(relativePath) ?: return true
            if (segments.isEmpty()) return false
            if (segments.any { it.equals(".git", ignoreCase = true) }) return true
            val fileName = segments.last().lowercase()
            if (fileName in SENSITIVE_EXACT_NAMES || fileName.startsWith(".env.")) return true
            val ext = fileName.substringAfterLast('.', "")
            if (ext in SENSITIVE_EXTENSIONS) return true
            if (fileName.contains("keystore") || fileName.contains("credential")) return true
            return false
        }

        fun extractWildcardRule(rule: PermissionRuleEntity): Pair<String, String>? {
            val scope = rule.scope.trim()
            val colonIdx = scope.indexOf(':')
            if (colonIdx > 0) {
                val key = scope.substring(0, colonIdx).trim().lowercase()
                val pat = scope.substring(colonIdx + 1).trim()
                if (key in SUPPORTED_WILDCARD_KEYS && pat.isNotEmpty()) {
                    return key to pat
                }
            }
            val catLower = rule.category.trim().lowercase()
            if (catLower in SUPPORTED_WILDCARD_KEYS && scope.isNotEmpty()) {
                return catLower to scope
            }
            return null
        }

        fun matchesWildcard(pattern: String, candidate: String, isPath: Boolean): Boolean {
            val cleanPattern = pattern.trim().let { if (isPath) it.replace('\\', '/').removePrefix("./") else it }
            val cleanCandidate = candidate.trim().let { if (isPath) it.replace('\\', '/').removePrefix("./") else it }
            if (cleanPattern.isEmpty()) return false
            if (cleanPattern == "*" || cleanPattern == "**") return true

            val hasSlash = '/' in cleanPattern
            val regex = globToRegex(cleanPattern, crossSlashSingleStar = !isPath)
            if (regex.matches(cleanCandidate)) return true
            if (isPath && !hasSlash) {
                val baseName = cleanCandidate.substringAfterLast('/')
                if (regex.matches(baseName)) return true
            }
            return false
        }

        private fun globToRegex(pattern: String, crossSlashSingleStar: Boolean): Regex {
            val sb = StringBuilder("^")
            var i = 0
            while (i < pattern.length) {
                when {
                    pattern.startsWith("/**/", i) -> {
                        sb.append("(?:/|/.*/)")
                        i += 4
                    }
                    pattern.startsWith("**", i) -> {
                        sb.append(".*")
                        i += 2
                    }
                    pattern[i] == '*' -> {
                        sb.append(if (crossSlashSingleStar) ".*" else "[^/]*")
                        i++
                    }
                    pattern[i] == '?' -> {
                        sb.append(if (crossSlashSingleStar) "." else "[^/]")
                        i++
                    }
                    else -> {
                        sb.append(Regex.escape(pattern[i].toString()))
                        i++
                    }
                }
            }
            sb.append("$")
            return Regex(sb.toString())
        }

        fun findLastMatchingWildcardRule(
            rules: List<PermissionRuleEntity>,
            toolKey: String,
            candidates: List<String>,
            isPath: Boolean
        ): PermissionRuleEntity? {
            if (candidates.isEmpty()) return null
            val targetKey = toolKey.lowercase()
            return rules.lastOrNull { rule ->
                val (ruleKey, pattern) = extractWildcardRule(rule) ?: return@lastOrNull false
                ruleKey == targetKey && candidates.any { cand -> matchesWildcard(pattern, cand, isPath) }
            }
        }
    }

    suspend fun evaluate(
        tool: AgentTool,
        targetPaths: List<String>,
        agentMode: AgentMode,
        permissionMode: PermissionMode,
        projectId: String?,
        sessionApprovedCategories: Set<PermissionCategory> = emptySet(),
        mutatedFilesInTaskCount: Int = 0,
        commandText: String? = null,
        projectDisplayPath: String? = null
    ): PermissionEvaluation {
        val kind = tool.operationKind
        val category = kind.defaultCategory
        val combinedRules = projectRulesProvider(projectId) + rulesProvider()

        // 1. Shell command execution rules
        if (kind == ToolOperationKind.COMMAND || category == PermissionCategory.EXECUTE_COMMANDS) {
            val shellCandidates = (listOfNotNull(commandText?.trim()?.takeIf { it.isNotEmpty() }) + targetPaths).distinct()
            val shellRule = findLastMatchingWildcardRule(combinedRules, "shell", shellCandidates, isPath = false)
            if (shellRule != null) {
                if (agentMode == AgentMode.PLAN) {
                    return PermissionEvaluation(
                        outcome = PermissionCheckOutcome.DENY,
                        category = category,
                        reason = "Plan Mode is read-only and cannot execute mutating actions (${tool.name})."
                    )
                }
                return when (shellRule.decision) {
                    PermissionDecision.DENY.name -> PermissionEvaluation(
                        outcome = PermissionCheckOutcome.DENY,
                        category = category,
                        reason = DENIED_BY_RULE_MESSAGE
                    )
                    PermissionDecision.ALLOW_ONCE.name -> PermissionEvaluation(
                        outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                        category = category,
                        reason = "Shell command requires approval by permission rule."
                    )
                    PermissionDecision.ALWAYS_ALLOW.name -> {
                        if (permissionMode == PermissionMode.ALLOW_READ_ONLY) {
                            PermissionEvaluation(PermissionCheckOutcome.DENY, category, "Permission mode is Read Only.")
                        } else {
                            PermissionEvaluation(PermissionCheckOutcome.ALLOW, category, "Allowed by shell permission rule.")
                        }
                    }
                    else -> PermissionEvaluation(
                        outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                        category = category,
                        reason = "Confirm shell command."
                    )
                }
            }
            if (shellCandidates.isEmpty()) {
                return PermissionEvaluation(
                    outcome = PermissionCheckOutcome.DENY,
                    category = category,
                    reason = "No command text was provided to execute (${tool.name})."
                )
            }
            if (agentMode == AgentMode.PLAN) {
                return PermissionEvaluation(
                    outcome = PermissionCheckOutcome.DENY,
                    category = category,
                    reason = "Plan Mode is read-only and cannot execute mutating actions (${tool.name})."
                )
            }
            val cmdCategoryRule = findEffectiveRule(combinedRules, PermissionCategory.EXECUTE_COMMANDS, projectId)
            if (cmdCategoryRule?.decision == PermissionDecision.DENY.name) {
                return PermissionEvaluation(
                    outcome = PermissionCheckOutcome.DENY,
                    category = category,
                    reason = DENIED_BY_RULE_MESSAGE
                )
            }
            if (cmdCategoryRule?.decision == PermissionDecision.ALWAYS_ALLOW.name &&
                permissionMode != PermissionMode.ALLOW_READ_ONLY
            ) {
                return PermissionEvaluation(
                    outcome = PermissionCheckOutcome.ALLOW,
                    category = category,
                    reason = "Command execution auto-approved by rule."
                )
            }
        }

        // 2. Plan Mode strictly forbids all file modifications, creations, renames, or deletions.
        if (agentMode == AgentMode.PLAN && kind.isMutating) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.DENY,
                category = category,
                reason = "Plan Mode is read-only and cannot execute mutating actions (${tool.name})."
            )
        }

        // 2A. GitHub remote/API tools: evaluate using dedicated GitHubPermissionManager + agent permission mode
        if (tool is com.atoncode.app.core.github.GitHubAgentTool) {
            return evaluateGitHubTool(
                tool = tool,
                targetPaths = targetPaths,
                agentMode = agentMode,
                permissionMode = permissionMode,
                projectId = projectId,
                sessionApprovedCategories = sessionApprovedCategories,
                rules = combinedRules
            )
        }

        // 2B. External Network / MCP tools do not target project filesystem paths; evaluate dedicated policy
        if (kind == ToolOperationKind.WEB_SEARCH || kind == ToolOperationKind.MCP_READ || kind == ToolOperationKind.MCP_ACTION) {
            return evaluateExternalTool(
                tool = tool,
                kind = kind,
                category = category,
                targetPaths = targetPaths,
                permissionMode = permissionMode,
                projectId = projectId,
                sessionApprovedCategories = sessionApprovedCategories,
                rules = combinedRules
            )
        }

        // 3. Check external_directory wildcard rules & confine project paths cleanly inside root.
        val isExternalReadOnlyAllowedTool =
            tool.name == "list_dir_external" || tool.name == "import_project"
        val isExternalTransferTool =
            tool.name == "move_file" || tool.name == "copy_file" || tool.name == "file_stat"
        // Absolute paths that actually point inside the active local project are normalized
        // back to project-relative paths so only truly external transfer paths leave the sandbox.
        val policyTargetPaths = if (isExternalTransferTool) {
            targetPaths.map { normalizeTransferTargetPath(it, projectDisplayPath) }
        } else {
            targetPaths
        }
        val hasUnsafePath = policyTargetPaths.any { PathSanitizer.sanitizeRelativePath(it) == null }
        if (hasUnsafePath) {
            // STEP 5d: Android/data and Android/obb are blocked by Android itself, not by a rule.
            // Always answer with the honest limit message (what, why, do not retry, use SAF).
            val androidPrivateAttempt = policyTargetPaths.firstOrNull { candidate ->
                val attempted = ProjectPathResolver.resolveAttemptedAbsolutePath(projectDisplayPath, candidate)
                ProtectedPaths.isAndroidPrivateStoragePath(candidate) ||
                    ProtectedPaths.isAndroidPrivateStoragePath(attempted)
            }
            if (androidPrivateAttempt != null) {
                val attempted = ProjectPathResolver.resolveAttemptedAbsolutePath(projectDisplayPath, androidPrivateAttempt)
                return PermissionEvaluation(
                    outcome = PermissionCheckOutcome.DENY,
                    category = PermissionCategory.EXTERNAL_FILES,
                    reason = ProtectedPaths.androidPrivateStorageMessage(attempted)
                )
            }
            val badRawPath = policyTargetPaths.firstOrNull { PathSanitizer.sanitizeRelativePath(it) == null }.orEmpty()
            val attemptedAbs = ProjectPathResolver.resolveAttemptedAbsolutePath(projectDisplayPath, badRawPath)
            val sandboxRootLabel = projectDisplayPath?.takeIf { it.isNotBlank() }?.let { " ('$it')" }.orEmpty()
            val blockedMsg = "Blocked path '$attemptedAbs': outside active project sandbox$sandboxRootLabel. Use import_project to copy it into the workspace."
            val extRule = findLastMatchingWildcardRule(combinedRules, "external_directory", policyTargetPaths, isPath = true)
            val hasParentTraversal = targetPaths.any { raw ->
                raw.contains('\u0000') || raw.replace('\\', '/').split('/').any { it == ".." }
            }
            if (isExternalReadOnlyAllowedTool) {
                if (hasParentTraversal) {
                    return PermissionEvaluation(
                        outcome = PermissionCheckOutcome.DENY,
                        category = PermissionCategory.EXTERNAL_FILES,
                        reason = blockedMsg
                    )
                }
                if (extRule?.decision == PermissionDecision.DENY.name) {
                    return PermissionEvaluation(
                        outcome = PermissionCheckOutcome.DENY,
                        category = PermissionCategory.EXTERNAL_FILES,
                        reason = DENIED_BY_RULE_MESSAGE
                    )
                }
                if (extRule?.decision == PermissionDecision.ALLOW_ONCE.name) {
                    return PermissionEvaluation(
                        outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                        category = PermissionCategory.EXTERNAL_FILES,
                        reason = "External directory read requires approval by permission rule."
                    )
                }
                return PermissionEvaluation(
                    outcome = PermissionCheckOutcome.ALLOW,
                    category = PermissionCategory.EXTERNAL_FILES,
                    reason = if (tool.name == "import_project") {
                        "Read-only source import into workspace allowed."
                    } else {
                        "Read-only external directory listing allowed."
                    }
                )
            }
            // 3A. STEP 5c: move_file / copy_file / file_stat may target an external device path,
            // but never silently: explicit user approval is required unless a rule allows or denies it.
            if (isExternalTransferTool) {
                if (hasParentTraversal) {
                    return PermissionEvaluation(
                        outcome = PermissionCheckOutcome.DENY,
                        category = PermissionCategory.EXTERNAL_FILES,
                        reason = blockedMsg
                    )
                }
                if (kind.isMutating && permissionMode == PermissionMode.ALLOW_READ_ONLY) {
                    return PermissionEvaluation(
                        outcome = PermissionCheckOutcome.DENY,
                        category = PermissionCategory.EXTERNAL_FILES,
                        reason = "Permission mode is set to Read Only; external ${category.label} is blocked."
                    )
                }
                if (extRule?.decision == PermissionDecision.DENY.name) {
                    return PermissionEvaluation(
                        outcome = PermissionCheckOutcome.DENY,
                        category = PermissionCategory.EXTERNAL_FILES,
                        reason = DENIED_BY_RULE_MESSAGE
                    )
                }
                if (extRule?.decision == PermissionDecision.ALWAYS_ALLOW.name) {
                    return PermissionEvaluation(
                        outcome = PermissionCheckOutcome.ALLOW,
                        category = PermissionCategory.EXTERNAL_FILES,
                        reason = "External directory allowed by permission rule."
                    )
                }
                return PermissionEvaluation(
                    outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                    category = PermissionCategory.EXTERNAL_FILES,
                    reason = "External file access requires explicit approval: an argument path is outside the active project sandbox."
                )
            }
            if (extRule != null) {
                return when (extRule.decision) {
                    PermissionDecision.DENY.name -> PermissionEvaluation(
                        outcome = PermissionCheckOutcome.DENY,
                        category = PermissionCategory.EXTERNAL_FILES,
                        reason = DENIED_BY_RULE_MESSAGE
                    )
                    PermissionDecision.ALLOW_ONCE.name -> if (!hasParentTraversal) {
                        PermissionEvaluation(
                            outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                            category = PermissionCategory.EXTERNAL_FILES,
                            reason = "External directory access requires approval by permission rule."
                        )
                    } else {
                        PermissionEvaluation(PermissionCheckOutcome.DENY, PermissionCategory.EXTERNAL_FILES, blockedMsg)
                    }
                    PermissionDecision.ALWAYS_ALLOW.name -> if (!hasParentTraversal && (permissionMode != PermissionMode.ALLOW_READ_ONLY || !kind.isMutating)) {
                        PermissionEvaluation(
                            outcome = PermissionCheckOutcome.ALLOW,
                            category = PermissionCategory.EXTERNAL_FILES,
                            reason = "External directory allowed by permission rule."
                        )
                    } else {
                        PermissionEvaluation(PermissionCheckOutcome.DENY, PermissionCategory.EXTERNAL_FILES, blockedMsg)
                    }
                    else -> PermissionEvaluation(PermissionCheckOutcome.DENY, PermissionCategory.EXTERNAL_FILES, blockedMsg)
                }
            }
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.DENY,
                category = PermissionCategory.EXTERNAL_FILES,
                reason = blockedMsg
            )
        }

        val isSensitive = policyTargetPaths.any { isSensitiveProjectPath(it) }
        val isBulk = kind.isMutating && (policyTargetPaths.size > 1 || mutatedFilesInTaskCount >= 3)

        // 4. Read-Only Permission Mode strictly forbids all mutations.
        if (permissionMode == PermissionMode.ALLOW_READ_ONLY && kind.isMutating) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.DENY,
                category = category,
                reason = "Permission mode is set to Read Only; ${category.label} is blocked."
            )
        }

        // 4B. Consult wildcard rules (edit / read) — LAST matching rule wins.
        val wildcardToolKey = when {
            kind.isMutating -> "edit"
            tool.name != "question" -> "read"
            else -> null
        }
        val wildcardRule = if (wildcardToolKey != null && policyTargetPaths.isNotEmpty()) {
            findLastMatchingWildcardRule(combinedRules, wildcardToolKey, policyTargetPaths, isPath = true)
        } else {
            null
        }
        if (wildcardRule != null) {
            when (wildcardRule.decision) {
                PermissionDecision.DENY.name -> return PermissionEvaluation(
                    outcome = PermissionCheckOutcome.DENY,
                    category = category,
                    reason = DENIED_BY_RULE_MESSAGE,
                    isSensitivePath = isSensitive,
                    isBulkOperation = isBulk
                )
                PermissionDecision.ALLOW_ONCE.name -> return PermissionEvaluation(
                    outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                    category = category,
                    reason = "Requires approval by permission rule.",
                    isSensitivePath = isSensitive,
                    isBulkOperation = isBulk
                )
                PermissionDecision.ALWAYS_ALLOW.name -> return PermissionEvaluation(
                    outcome = PermissionCheckOutcome.ALLOW,
                    category = category,
                    reason = "Allowed by permission rule.",
                    isSensitivePath = isSensitive,
                    isBulkOperation = isBulk
                )
            }
        }

        // 5. Consult explicit project-scoped category rules first, then global rules (DENY always takes effect).
        val effectiveRule = findEffectiveRule(combinedRules, category, projectId)
            ?: if (category in setOf(PermissionCategory.CREATE_FILES, PermissionCategory.EDIT_FILES, PermissionCategory.RENAME_FILES)) {
                findEffectiveRule(combinedRules, PermissionCategory.WRITE_FILES, projectId)
            } else {
                null
            }

        if (effectiveRule?.decision == PermissionDecision.DENY.name) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.DENY,
                category = category,
                reason = DENIED_BY_RULE_MESSAGE,
                isSensitivePath = isSensitive,
                isBulkOperation = isBulk
            )
        }

        // 6. Sensitive paths & deletions ALWAYS require explicit confirmation unless explicitly denied above.
        if (isSensitive && kind.isMutating) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                category = category,
                reason = "Modifying protected/sensitive file requires explicit confirmation.",
                isSensitivePath = true,
                isBulkOperation = isBulk
            )
        }

        if (kind == ToolOperationKind.DELETE) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                category = PermissionCategory.DELETE_FILES,
                reason = "Delete operations always require explicit confirmation.",
                isSensitivePath = isSensitive,
                isBulkOperation = isBulk
            )
        }

        // 7. Sensitive files read protection (credentials/keystores/env files require approval even on read)
        if (isSensitive && !kind.isMutating) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                category = PermissionCategory.READ_FILES,
                reason = "Reading sensitive credential/config file requires explicit confirmation.",
                isSensitivePath = true
            )
        }

        // 8. Bulk mutations require confirmation unless Full Project Access is explicitly selected
        if (isBulk && permissionMode != PermissionMode.FULL_PROJECT_ACCESS) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                category = category,
                reason = "Bulk modification across multiple project files requires approval.",
                isBulkOperation = true
            )
        }

        // 9. Session-scoped "Always allow" grants from current task
        if (category in sessionApprovedCategories && permissionMode != PermissionMode.ASK_EVERY_TIME) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.ALLOW,
                category = category,
                reason = "Allowed for this session."
            )
        }

        // 10. Mode-specific default decision + rule overrides
        return when (permissionMode) {
            PermissionMode.ALLOW_READ_ONLY -> {
                if (effectiveRule?.decision == PermissionDecision.ALLOW_ONCE.name && !kind.isMutating) {
                    PermissionEvaluation(PermissionCheckOutcome.ALLOW, category, "Read allowed in Read-Only mode.")
                } else if (!kind.isMutating) {
                    PermissionEvaluation(PermissionCheckOutcome.ALLOW, category, "Read/search allowed in Read-Only mode.")
                } else {
                    PermissionEvaluation(PermissionCheckOutcome.DENY, category, "Read-Only mode blocks modifications.")
                }
            }
            PermissionMode.ASK_EVERY_TIME -> {
                if (effectiveRule?.decision == PermissionDecision.ALWAYS_ALLOW.name) {
                    PermissionEvaluation(PermissionCheckOutcome.ALLOW, category, "${category.label} rule is set to Always Allow.")
                } else {
                    PermissionEvaluation(
                        outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                        category = category,
                        reason = "Ask Every Time requires confirmation for ${category.label}."
                    )
                }
            }
            PermissionMode.ALLOW_FILE_EDITING -> {
                PermissionEvaluation(
                    outcome = PermissionCheckOutcome.ALLOW,
                    category = category,
                    reason = "${category.label} allowed under Allow File Editing mode."
                )
            }
            PermissionMode.FULL_PROJECT_ACCESS -> {
                PermissionEvaluation(
                    outcome = PermissionCheckOutcome.ALLOW,
                    category = category,
                    reason = "${category.label} allowed under Full Project Access."
                )
            }
        }
    }

    private fun evaluateExternalTool(
        tool: AgentTool,
        kind: ToolOperationKind,
        category: PermissionCategory,
        targetPaths: List<String>,
        permissionMode: PermissionMode,
        projectId: String?,
        sessionApprovedCategories: Set<PermissionCategory>,
        rules: List<PermissionRuleEntity>
    ): PermissionEvaluation {
        if (permissionMode == PermissionMode.ALLOW_READ_ONLY && kind.isMutating) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.DENY,
                category = category,
                reason = "Permission mode is set to Read Only; ${category.label} action '${tool.name}' is blocked."
            )
        }

        val mcpOverride = (tool as? McpAgentTool)?.registered?.permissionOverride
        if (mcpOverride == McpToolPermissionOverride.DENY) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.DENY,
                category = category,
                reason = "MCP tool '${tool.name}' is explicitly denied in MCP tool permissions."
            )
        }

        val wildcardToolKey = when {
            kind == ToolOperationKind.MCP_READ || kind == ToolOperationKind.MCP_ACTION -> "mcp"
            tool.name.contains("fetch", ignoreCase = true) -> "webfetch"
            else -> "websearch"
        }
        val candidates = buildList {
            targetPaths.forEach { path ->
                add(path)
                if (path.startsWith("web_search:")) {
                    add(path.removePrefix("web_search:"))
                }
            }
            if (tool is McpAgentTool) {
                add(tool.registered.remoteTool.name)
                add(tool.registered.agentToolName)
                add(tool.registered.serverName)
                add(tool.name)
            } else if (isEmpty()) {
                add(tool.name)
            }
        }.distinct()
        val wildcardRule = findLastMatchingWildcardRule(rules, wildcardToolKey, candidates, isPath = false)
        if (wildcardRule != null) {
            when (wildcardRule.decision) {
                PermissionDecision.DENY.name -> return PermissionEvaluation(
                    outcome = PermissionCheckOutcome.DENY,
                    category = category,
                    reason = DENIED_BY_RULE_MESSAGE
                )
                PermissionDecision.ALLOW_ONCE.name -> return PermissionEvaluation(
                    outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                    category = category,
                    reason = "Confirm external ${category.label} call: ${tool.name}."
                )
                PermissionDecision.ALWAYS_ALLOW.name -> return PermissionEvaluation(
                    outcome = PermissionCheckOutcome.ALLOW,
                    category = category,
                    reason = "${category.label} allowed by permission rule."
                )
            }
        }

        val effectiveRule = findEffectiveRule(rules, category, projectId)
        if (effectiveRule?.decision == PermissionDecision.DENY.name) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.DENY,
                category = category,
                reason = DENIED_BY_RULE_MESSAGE
            )
        }

        if (mcpOverride == McpToolPermissionOverride.ALWAYS_ALLOW) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.ALLOW,
                category = category,
                reason = "Allowed by per-tool MCP permission setting."
            )
        }

        if (category in sessionApprovedCategories && permissionMode != PermissionMode.ASK_EVERY_TIME) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.ALLOW,
                category = category,
                reason = "Allowed for this session."
            )
        }

        if (effectiveRule?.decision == PermissionDecision.ALWAYS_ALLOW.name &&
            permissionMode != PermissionMode.ASK_EVERY_TIME
        ) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.ALLOW,
                category = category,
                reason = "${category.label} rule is set to Always Allow."
            )
        }

        return when (permissionMode) {
            PermissionMode.FULL_PROJECT_ACCESS -> PermissionEvaluation(
                outcome = PermissionCheckOutcome.ALLOW,
                category = category,
                reason = "${category.label} allowed under Full Project Access."
            )
            PermissionMode.ASK_EVERY_TIME -> {
                if (effectiveRule?.decision == PermissionDecision.ALWAYS_ALLOW.name) {
                    PermissionEvaluation(PermissionCheckOutcome.ALLOW, category, "${category.label} rule is Always Allow.")
                } else {
                    PermissionEvaluation(
                        outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                        category = category,
                        reason = "Confirm external ${category.label} call: ${tool.name}."
                    )
                }
            }
            PermissionMode.ALLOW_FILE_EDITING, PermissionMode.ALLOW_READ_ONLY -> {
                if (effectiveRule?.decision == PermissionDecision.ALWAYS_ALLOW.name && !kind.isMutating) {
                    PermissionEvaluation(PermissionCheckOutcome.ALLOW, category, "${category.label} rule is Always Allow.")
                } else {
                    PermissionEvaluation(
                        outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                        category = category,
                        reason = "External ${category.label} invocation requires confirmation."
                    )
                }
            }
        }
    }

    private suspend fun evaluateGitHubTool(
        tool: com.atoncode.app.core.github.GitHubAgentTool,
        targetPaths: List<String>,
        agentMode: AgentMode,
        permissionMode: PermissionMode,
        projectId: String?,
        sessionApprovedCategories: Set<PermissionCategory>,
        rules: List<PermissionRuleEntity>
    ): PermissionEvaluation {
        val kind = tool.operationKind
        val category = kind.defaultCategory
        val ghCat = tool.githubCategory
        val forceExplicit = tool.name == "github_delete_branch" || ghCat.alwaysRequireExplicitApproval

        if (agentMode == AgentMode.PLAN && (kind.isMutating || ghCat.isMutating)) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.DENY,
                category = category,
                reason = "Plan Mode is read-only and blocks ${tool.name}."
            )
        }

        if (permissionMode == PermissionMode.ALLOW_READ_ONLY && (kind.isMutating || ghCat.isMutating)) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.DENY,
                category = category,
                reason = "Agent Permission Mode is Read Only; ${ghCat.label} is blocked."
            )
        }

        val effectiveAgentRule = findEffectiveRule(rules, category, projectId)
        if (effectiveAgentRule?.decision == PermissionDecision.DENY.name) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.DENY,
                category = category,
                reason = DENIED_BY_RULE_MESSAGE
            )
        }

        val repoFullName = targetPaths.firstOrNull()
            ?.substringBefore(':')
            ?.substringBefore('#')
            ?.takeIf { '/' in it && !it.startsWith("gist:") }
            ?.split('/')
            ?.take(2)
            ?.joinToString("/")

        val ghMode = gitHubPermissionModeProvider()
        val ghMgr = gitHubPermissionManager
        if (ghMgr != null) {
            val ghResult = ghMgr.evaluate(
                category = ghCat,
                repoFullName = repoFullName,
                mode = ghMode,
                agentMode = agentMode,
                forceExplicitApproval = forceExplicit
            )
            return when (ghResult.outcome) {
                com.atoncode.app.core.github.GitHubPermissionOutcome.DENY -> PermissionEvaluation(
                    outcome = PermissionCheckOutcome.DENY,
                    category = category,
                    reason = ghResult.reason,
                    isSensitivePath = !ghResult.allowAlwaysOption
                )
                com.atoncode.app.core.github.GitHubPermissionOutcome.REQUIRE_APPROVAL -> PermissionEvaluation(
                    outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                    category = category,
                    reason = ghResult.reason,
                    isSensitivePath = !ghResult.allowAlwaysOption
                )
                com.atoncode.app.core.github.GitHubPermissionOutcome.ALLOW -> PermissionEvaluation(
                    outcome = PermissionCheckOutcome.ALLOW,
                    category = category,
                    reason = ghResult.reason
                )
            }
        }

        if (!ghCat.isMutating) {
            return PermissionEvaluation(PermissionCheckOutcome.ALLOW, category, "GitHub read allowed.")
        }
        if (forceExplicit || permissionMode == PermissionMode.ASK_EVERY_TIME) {
            return PermissionEvaluation(
                outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
                category = category,
                reason = "GitHub operation '${tool.name}' requires explicit user confirmation.",
                isSensitivePath = forceExplicit
            )
        }
        if (category in sessionApprovedCategories || effectiveAgentRule?.decision == PermissionDecision.ALWAYS_ALLOW.name) {
            return PermissionEvaluation(PermissionCheckOutcome.ALLOW, category, "GitHub category pre-approved.")
        }
        return PermissionEvaluation(
            outcome = PermissionCheckOutcome.REQUIRE_APPROVAL,
            category = category,
            reason = "Confirm GitHub action: ${tool.name}."
        )
    }

    suspend fun persistRuleDecision(
        category: PermissionCategory,
        scope: String,
        decision: PermissionDecision
    ) {
        val ruleId = "${scope.lowercase()}_${category.name.lowercase()}"
        ruleSaver(
            PermissionRuleEntity(
                id = ruleId,
                category = category.name,
                scope = scope,
                decision = decision.name
            )
        )
    }

    private fun findEffectiveRule(
        rules: List<PermissionRuleEntity>,
        category: PermissionCategory,
        projectId: String?
    ): PermissionRuleEntity? {
        if (!projectId.isNullOrBlank()) {
            rules.lastOrNull { it.scope == projectId && it.category == category.name }?.let { return it }
        }
        return rules.lastOrNull { it.scope == "GLOBAL" && it.category == category.name }
    }
}

private fun normalizeTransferTargetPath(rawPath: String, projectDisplayPath: String?): String {
    val trimmed = rawPath.trim()
    if (trimmed.isEmpty()) return rawPath
    val location = ProjectFileTransfer.classify(trimmed).getOrNull() ?: return rawPath
    if (location is TransferLocation.ProjectRelative) return location.relativePath
    if (location is TransferLocation.DevicePath) {
        val resolved = ProjectFileTransfer.resolveForProject(location, projectDisplayPath).getOrNull()
        if (resolved is TransferLocation.ProjectRelative) return resolved.relativePath
        return location.absolutePath
    }
    return rawPath
}
