package com.atoncode.app.core.agent

import com.atoncode.app.core.database.AtonDatabase
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.data.repository.ChatStore
import com.atoncode.app.data.repository.RoomChatStore
import kotlinx.coroutines.flow.first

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

class RoomAgentStore(
    private val db: AtonDatabase,
    private val preferencesRepository: UserPreferencesRepository? = null,
    private val chatDelegate: RoomChatStore = RoomChatStore(db, preferencesRepository)
) : AgentStore, ChatStore by chatDelegate {

    override suspend fun getProject(projectId: String): ProjectEntity? =
        db.projectDao().getById(projectId)

    override suspend fun getPermissionRules(): List<PermissionRuleEntity> =
        db.permissionRuleDao().observeAll().first()

    override suspend fun upsertPermissionRule(rule: PermissionRuleEntity) =
        db.permissionRuleDao().upsert(rule)

    override suspend fun upsertToolExecution(execution: ToolExecutionEntity) =
        db.toolExecutionDao().upsert(execution)

    override suspend fun getToolExecutionsForTask(taskId: String): List<ToolExecutionEntity> =
        db.toolExecutionDao().getForTask(taskId)
}
