package com.atoncode.app.core.agent

import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.database.ToolExecutionEntity

/**
 * Persistence contract for the AI Agent Engine (sessions, messages, providers/keys/models via ChatStore,
 * plus projects, permission rules, and tool executions).
 */
interface AgentStore : ChatStore {
    suspend fun getProject(projectId: String): ProjectEntity?
    suspend fun getPermissionRules(): List<PermissionRuleEntity>
    suspend fun upsertPermissionRule(rule: PermissionRuleEntity)

    suspend fun upsertToolExecution(execution: ToolExecutionEntity)
    suspend fun getToolExecutionsForTask(taskId: String): List<ToolExecutionEntity>
}
