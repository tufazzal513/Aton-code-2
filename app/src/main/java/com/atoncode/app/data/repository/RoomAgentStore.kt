package com.atoncode.app.data.repository

import com.atoncode.app.core.agent.AgentStore
import com.atoncode.app.core.agent.ChatStore
import com.atoncode.app.core.database.AtonDatabase
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.flow.first

/**
 * Room-backed [AgentStore] used by `AtonRepository` to wire the AI Agent
 * Engine; chat persistence is delegated to [RoomChatStore].
 */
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
