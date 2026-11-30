package com.atoncode.app.core.agent

import com.atoncode.app.core.database.AgentTaskEntity
import com.atoncode.app.core.database.AtonDatabase
import com.atoncode.app.core.database.FileChangeEntity
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.data.repository.ChatStore
import com.atoncode.app.data.repository.RoomChatStore
import kotlinx.coroutines.flow.first

/**
 * Persistence contract for the AI Agent Engine (sessions, messages, providers/keys/models via ChatStore,
 * plus projects, permission rules, agent tasks, tool executions, and file change snapshots).
 */
interface AgentStore : ChatStore {
    suspend fun getProject(projectId: String): ProjectEntity?
    suspend fun getPermissionRules(): List<PermissionRuleEntity>
    suspend fun upsertPermissionRule(rule: PermissionRuleEntity)

    suspend fun upsertAgentTask(task: AgentTaskEntity)
    suspend fun getAgentTask(taskId: String): AgentTaskEntity?
    suspend fun getAgentTasksForSession(sessionId: String): List<AgentTaskEntity>

    suspend fun upsertToolExecution(execution: ToolExecutionEntity)
    suspend fun getToolExecutionsForTask(taskId: String): List<ToolExecutionEntity>

    suspend fun insertFileChange(change: FileChangeEntity)
    suspend fun getFileChangeById(changeId: String): FileChangeEntity?
    suspend fun getActiveFileChangesForTask(taskId: String): List<FileChangeEntity>
    suspend fun getLatestActiveFileChangeForSession(sessionId: String): FileChangeEntity?
    suspend fun setFileChangeUndone(changeId: String, undone: Boolean = true)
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

    override suspend fun upsertAgentTask(task: AgentTaskEntity) =
        db.agentTaskDao().upsert(task)

    override suspend fun getAgentTask(taskId: String): AgentTaskEntity? =
        db.agentTaskDao().getById(taskId)

    override suspend fun getAgentTasksForSession(sessionId: String): List<AgentTaskEntity> =
        db.agentTaskDao().getForSession(sessionId)

    override suspend fun upsertToolExecution(execution: ToolExecutionEntity) =
        db.toolExecutionDao().upsert(execution)

    override suspend fun getToolExecutionsForTask(taskId: String): List<ToolExecutionEntity> =
        db.toolExecutionDao().getForTask(taskId)

    override suspend fun insertFileChange(change: FileChangeEntity) =
        db.fileChangeDao().insert(change)

    override suspend fun getFileChangeById(changeId: String): FileChangeEntity? =
        db.fileChangeDao().getById(changeId)

    override suspend fun getActiveFileChangesForTask(taskId: String): List<FileChangeEntity> =
        db.fileChangeDao().getActiveForTask(taskId)

    override suspend fun getLatestActiveFileChangeForSession(sessionId: String): FileChangeEntity? =
        db.fileChangeDao().getLatestActiveForSession(sessionId)

    override suspend fun setFileChangeUndone(changeId: String, undone: Boolean) =
        db.fileChangeDao().setUndone(changeId, undone)
}
