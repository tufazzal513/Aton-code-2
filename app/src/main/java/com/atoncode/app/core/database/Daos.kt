package com.atoncode.app.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE projectId = :projectId ORDER BY updatedAt DESC")
    fun observeForProject(projectId: String): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<SessionEntity?>

    @Query("SELECT * FROM sessions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: SessionEntity)

    @Query("UPDATE sessions SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun rename(id: String, title: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE sessions SET agentMode = :mode, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateAgentMode(id: String, mode: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE sessions SET providerId = :providerId, modelId = :modelId, preferredApiKeyId = :preferredApiKeyId, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateProviderModel(
        id: String,
        providerId: String,
        modelId: String,
        preferredApiKeyId: String? = null,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE sessions SET projectId = :projectId, projectName = :projectName, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateProjectLink(
        id: String,
        projectId: String?,
        projectName: String?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE sessions SET lastInputTokens = :inputTokens, lastOutputTokens = :outputTokens, totalTokensUsed = totalTokensUsed + :totalTokens, updatedAt = :updatedAt WHERE id = :id")
    suspend fun recordTokenUsage(
        id: String,
        inputTokens: Int,
        outputTokens: Int,
        totalTokens: Int,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM sessions")
    suspend fun clearAll()
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY createdAt ASC")
    fun observeForSession(sessionId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY createdAt ASC")
    suspend fun getForSession(sessionId: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: MessageEntity)

    @Query("UPDATE messages SET content = :content, status = :status WHERE id = :id")
    suspend fun updateStreamingContent(id: String, content: String, status: String)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM messages WHERE sessionId = :sessionId AND createdAt > :afterTimestamp")
    suspend fun deleteAfterTimestamp(sessionId: String, afterTimestamp: Long)

    @Query("DELETE FROM messages WHERE sessionId = :sessionId")
    suspend fun deleteForSession(sessionId: String)

    @Query("DELETE FROM messages")
    suspend fun clearAll()
}

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY lastOpenedAt DESC")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ProjectEntity?

    @Query("SELECT * FROM projects WHERE treeUri = :treeUri LIMIT 1")
    suspend fun getByTreeUri(treeUri: String): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(project: ProjectEntity)

    @Query("UPDATE projects SET name = :name, description = :description WHERE id = :id")
    suspend fun updateMetadata(id: String, name: String, description: String)

    @Query("UPDATE projects SET treeUri = :treeUri, displayPath = :displayPath, lastOpenedAt = :timestamp WHERE id = :id")
    suspend fun updateTreeUri(id: String, treeUri: String, displayPath: String, timestamp: Long = System.currentTimeMillis())

    @Query("SELECT * FROM projects WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun getByName(name: String): ProjectEntity?

    @Query("UPDATE projects SET fileCount = :fileCount, lastIndexedAt = :lastIndexedAt WHERE id = :id")
    suspend fun updateProjectStats(id: String, fileCount: Int, lastIndexedAt: Long)

    @Query("UPDATE projects SET lastOpenedAt = :timestamp WHERE id = :id")
    suspend fun touch(id: String, timestamp: Long = System.currentTimeMillis())

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ProviderDao {
    @Query("SELECT * FROM providers ORDER BY isCustom ASC, name ASC")
    fun observeAll(): Flow<List<ProviderEntity>>

    @Query("SELECT * FROM providers WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<ProviderEntity?>

    @Query("SELECT * FROM providers WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ProviderEntity?

    @Query("SELECT COUNT(*) FROM providers")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(provider: ProviderEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(providers: List<ProviderEntity>)

    @Query("DELETE FROM providers WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM providers WHERE id = :id AND isCustom = 1")
    suspend fun deleteCustomById(id: String)
}

@Dao
interface ApiKeyMetadataDao {
    @Query("SELECT * FROM api_key_metadata ORDER BY isDefault DESC, createdAt ASC")
    fun observeAll(): Flow<List<ApiKeyMetadataEntity>>

    @Query("SELECT * FROM api_key_metadata WHERE providerId = :providerId ORDER BY isDefault DESC, createdAt ASC")
    fun observeForProvider(providerId: String): Flow<List<ApiKeyMetadataEntity>>

    @Query("SELECT * FROM api_key_metadata WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ApiKeyMetadataEntity?

    @Query("SELECT * FROM api_key_metadata WHERE providerId = :providerId AND isEnabled = 1 ORDER BY isDefault DESC, createdAt ASC")
    suspend fun getEnabledForProvider(providerId: String): List<ApiKeyMetadataEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(apiKey: ApiKeyMetadataEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(apiKeys: List<ApiKeyMetadataEntity>)

    @Query("UPDATE api_key_metadata SET isDefault = CASE WHEN id = :keyId THEN 1 ELSE 0 END WHERE providerId = :providerId")
    suspend fun setDefaultKey(providerId: String, keyId: String)

    @Query("DELETE FROM api_key_metadata WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM api_key_metadata WHERE providerId = :providerId")
    suspend fun deleteForProvider(providerId: String)
}

@Dao
interface ModelDao {
    @Query("SELECT * FROM models ORDER BY isDefault DESC, displayName ASC")
    fun observeAll(): Flow<List<ModelEntity>>

    @Query("SELECT * FROM models WHERE providerId = :providerId ORDER BY isDefault DESC, isCustom DESC, displayName ASC")
    fun observeForProvider(providerId: String): Flow<List<ModelEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(model: ModelEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(models: List<ModelEntity>)

    @Query("UPDATE models SET isDefault = CASE WHEN modelId = :modelId THEN 1 ELSE 0 END WHERE providerId = :providerId")
    suspend fun setDefaultModel(providerId: String, modelId: String)

    @Query("DELETE FROM models WHERE providerId = :providerId AND isCustom = 0")
    suspend fun clearDiscoveredForProvider(providerId: String)

    @Query("UPDATE models SET contextWindow = :contextWindow WHERE id = :id")
    suspend fun updateContextWindow(id: String, contextWindow: Int?)

    @Query("DELETE FROM models WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ProviderConnectionDao {
    @Query("SELECT * FROM provider_connections ORDER BY lastTestedAt DESC")
    fun observeAll(): Flow<List<ProviderConnectionEntity>>

    @Query("SELECT * FROM provider_connections WHERE providerId = :providerId LIMIT 1")
    fun observeForProvider(providerId: String): Flow<ProviderConnectionEntity?>

    @Query("SELECT * FROM provider_connections WHERE providerId = :providerId LIMIT 1")
    suspend fun getForProvider(providerId: String): ProviderConnectionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(connection: ProviderConnectionEntity)

    @Query("DELETE FROM provider_connections WHERE providerId = :providerId")
    suspend fun deleteForProvider(providerId: String)
}

@Dao
interface AgentTaskDao {
    @Query("SELECT * FROM agent_tasks WHERE sessionId = :sessionId ORDER BY startedAt DESC")
    fun observeForSession(sessionId: String): Flow<List<AgentTaskEntity>>

    @Query("SELECT * FROM agent_tasks WHERE sessionId = :sessionId ORDER BY startedAt DESC")
    suspend fun getForSession(sessionId: String): List<AgentTaskEntity>

    @Query("SELECT * FROM agent_tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AgentTaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: AgentTaskEntity)

    @Query("DELETE FROM agent_tasks WHERE sessionId = :sessionId AND startedAt > :afterTimestamp")
    suspend fun deleteAfterTimestamp(sessionId: String, afterTimestamp: Long)

    @Query("DELETE FROM agent_tasks WHERE sessionId = :sessionId")
    suspend fun deleteForSession(sessionId: String)

    @Query("DELETE FROM agent_tasks")
    suspend fun clearAll()
}

@Dao
interface ToolExecutionDao {
    @Query("SELECT * FROM tool_executions WHERE sessionId = :sessionId ORDER BY createdAt ASC")
    fun observeForSession(sessionId: String): Flow<List<ToolExecutionEntity>>

    @Query("SELECT * FROM tool_executions WHERE taskId = :taskId ORDER BY createdAt ASC")
    suspend fun getForTask(taskId: String): List<ToolExecutionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(execution: ToolExecutionEntity)

    @Query("DELETE FROM tool_executions WHERE sessionId = :sessionId AND createdAt > :afterTimestamp")
    suspend fun deleteAfterTimestamp(sessionId: String, afterTimestamp: Long)

    @Query("DELETE FROM tool_executions WHERE sessionId = :sessionId")
    suspend fun deleteForSession(sessionId: String)

    @Query("DELETE FROM tool_executions")
    suspend fun clearAll()
}

@Dao
interface FileChangeDao {
    @Query("SELECT * FROM file_changes WHERE projectId = :projectId ORDER BY createdAt DESC")
    fun observeForProject(projectId: String): Flow<List<FileChangeEntity>>

    @Query("SELECT * FROM file_changes WHERE sessionId = :sessionId ORDER BY createdAt DESC")
    fun observeForSession(sessionId: String): Flow<List<FileChangeEntity>>

    @Query("SELECT * FROM file_changes WHERE taskId = :taskId AND isUndone = 0 ORDER BY createdAt DESC")
    suspend fun getActiveForTask(taskId: String): List<FileChangeEntity>

    @Query("SELECT * FROM file_changes WHERE sessionId = :sessionId AND isUndone = 0 ORDER BY createdAt DESC LIMIT 1")
    suspend fun getLatestActiveForSession(sessionId: String): FileChangeEntity?

    @Query("SELECT * FROM file_changes WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): FileChangeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(change: FileChangeEntity)

    @Query("UPDATE file_changes SET isUndone = :undone WHERE id = :id")
    suspend fun setUndone(id: String, undone: Boolean = true)

    @Query("DELETE FROM file_changes WHERE sessionId = :sessionId AND createdAt > :afterTimestamp")
    suspend fun deleteAfterTimestamp(sessionId: String, afterTimestamp: Long)

    @Query("DELETE FROM file_changes WHERE sessionId = :sessionId")
    suspend fun deleteForSession(sessionId: String)

    @Query("DELETE FROM file_changes")
    suspend fun clearAll()
}

@Dao
interface PermissionRuleDao {
    @Query("SELECT * FROM permission_rules ORDER BY updatedAt ASC, scope ASC, category ASC")
    fun observeAll(): Flow<List<PermissionRuleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: PermissionRuleEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(rules: List<PermissionRuleEntity>)

    @Query("DELETE FROM permission_rules WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface McpServerDao {
    @Query("SELECT * FROM mcp_servers ORDER BY name ASC")
    fun observeAll(): Flow<List<McpServerEntity>>

    @Query("SELECT * FROM mcp_servers ORDER BY name ASC")
    suspend fun getAll(): List<McpServerEntity>

    @Query("SELECT * FROM mcp_servers WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): McpServerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(server: McpServerEntity)

    @Query("DELETE FROM mcp_servers WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface CustomCommandDao {
    @Query("SELECT * FROM custom_commands ORDER BY name ASC")
    fun observeAll(): Flow<List<CustomCommandEntity>>

    @Query("SELECT * FROM custom_commands ORDER BY name ASC")
    suspend fun getAll(): List<CustomCommandEntity>

    @Query("SELECT * FROM custom_commands WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CustomCommandEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(command: CustomCommandEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(commands: List<CustomCommandEntity>)

    @Query("DELETE FROM custom_commands WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface SkillDao {
    @Query("SELECT * FROM skills ORDER BY priority DESC, name ASC")
    fun observeAll(): Flow<List<SkillEntity>>

    @Query("SELECT * FROM skills ORDER BY priority DESC, name ASC")
    suspend fun getAll(): List<SkillEntity>

    @Query("SELECT * FROM skills WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SkillEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(skill: SkillEntity)

    @Query("DELETE FROM skills WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface BackgroundTaskDao {
    @Query("SELECT * FROM background_tasks ORDER BY createdAt DESC LIMIT 50")
    fun observeAll(): Flow<List<BackgroundTaskEntity>>

    @Query("SELECT * FROM background_tasks WHERE status IN ('QUEUED', 'RUNNING') ORDER BY createdAt DESC")
    fun observeActive(): Flow<List<BackgroundTaskEntity>>

    @Query("SELECT * FROM background_tasks WHERE status IN ('QUEUED', 'RUNNING') ORDER BY createdAt DESC")
    suspend fun getActive(): List<BackgroundTaskEntity>

    @Query("SELECT * FROM background_tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): BackgroundTaskEntity?

    @Query("SELECT * FROM background_tasks WHERE taskId = :taskId LIMIT 1")
    suspend fun getByTaskId(taskId: String): BackgroundTaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: BackgroundTaskEntity)

    @Query("DELETE FROM background_tasks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM background_tasks WHERE status NOT IN ('QUEUED', 'RUNNING')")
    suspend fun clearCompleted()
}

@Dao
interface TerminalHistoryDao {
    @Query("SELECT * FROM terminal_history ORDER BY startedAt DESC LIMIT 200")
    fun observeAll(): Flow<List<TerminalHistoryEntity>>

    @Query("SELECT * FROM terminal_history WHERE terminalSessionId = :terminalSessionId ORDER BY startedAt DESC LIMIT 100")
    fun observeForSession(terminalSessionId: String): Flow<List<TerminalHistoryEntity>>

    @Query("SELECT * FROM terminal_history ORDER BY startedAt DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 100): List<TerminalHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: TerminalHistoryEntity)

    @Query("DELETE FROM terminal_history WHERE terminalSessionId = :terminalSessionId")
    suspend fun deleteForSession(terminalSessionId: String)

    @Query("DELETE FROM terminal_history")
    suspend fun clearAll()
}

@Dao
interface GitHubAccountDao {
    @Query("SELECT * FROM github_accounts ORDER BY lastVerifiedAt DESC")
    fun observeAll(): Flow<List<GitHubAccountEntity>>

    @Query("SELECT * FROM github_accounts ORDER BY lastVerifiedAt DESC")
    suspend fun getAll(): List<GitHubAccountEntity>

    @Query("SELECT * FROM github_accounts WHERE isConnected = 1 ORDER BY lastVerifiedAt DESC LIMIT 1")
    fun observeActive(): Flow<GitHubAccountEntity?>

    @Query("SELECT * FROM github_accounts WHERE isConnected = 1 ORDER BY lastVerifiedAt DESC LIMIT 1")
    suspend fun getActive(): GitHubAccountEntity?

    @Query("SELECT * FROM github_accounts WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): GitHubAccountEntity?

    @Query("SELECT * FROM github_accounts WHERE login = :login LIMIT 1")
    suspend fun getByLogin(login: String): GitHubAccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(account: GitHubAccountEntity)

    @Query("UPDATE github_accounts SET isConnected = 0 WHERE id != :activeId")
    suspend fun deactivateOthers(activeId: String)

    @Query("UPDATE github_accounts SET isConnected = 1, lastVerifiedAt = :verifiedAt WHERE id = :id")
    suspend fun activateAccount(id: String, verifiedAt: Long)

    @Query("DELETE FROM github_accounts WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM github_accounts")
    suspend fun clearAll()
}

@Dao
interface GitHubRepositoryDao {
    @Query("SELECT * FROM github_repositories ORDER BY syncedAt DESC, fullName ASC")
    fun observeAll(): Flow<List<GitHubRepositoryEntity>>

    @Query("SELECT * FROM github_repositories ORDER BY syncedAt DESC, fullName ASC")
    suspend fun getAll(): List<GitHubRepositoryEntity>

    @Query("SELECT * FROM github_repositories WHERE fullName = :fullName LIMIT 1")
    suspend fun getByFullName(fullName: String): GitHubRepositoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(repo: GitHubRepositoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(repos: List<GitHubRepositoryEntity>)

    @Query("DELETE FROM github_repositories WHERE fullName = :fullName")
    suspend fun deleteByFullName(fullName: String)

    @Query("DELETE FROM github_repositories")
    suspend fun clearAll()
}

@Dao
interface GitHubBranchDao {
    @Query("SELECT * FROM github_branches WHERE repoFullName = :repoFullName ORDER BY isDefault DESC, name ASC")
    fun observeForRepo(repoFullName: String): Flow<List<GitHubBranchEntity>>

    @Query("SELECT * FROM github_branches WHERE repoFullName = :repoFullName ORDER BY isDefault DESC, name ASC")
    suspend fun getForRepo(repoFullName: String): List<GitHubBranchEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(branches: List<GitHubBranchEntity>)

    @Query("DELETE FROM github_branches WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM github_branches WHERE repoFullName = :repoFullName")
    suspend fun deleteForRepo(repoFullName: String)
}

@Dao
interface GitHubOperationHistoryDao {
    @Query("SELECT * FROM github_operation_history ORDER BY createdAt DESC LIMIT 200")
    fun observeAll(): Flow<List<GitHubOperationHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: GitHubOperationHistoryEntity)

    @Query("DELETE FROM github_operation_history")
    suspend fun clearAll()
}

@Dao
interface GitHubPermissionDao {
    @Query("SELECT * FROM github_permissions ORDER BY scope ASC, category ASC")
    fun observeAll(): Flow<List<GitHubPermissionEntity>>

    @Query("SELECT * FROM github_permissions ORDER BY scope ASC, category ASC")
    suspend fun getAll(): List<GitHubPermissionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: GitHubPermissionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(rules: List<GitHubPermissionEntity>)

    @Query("DELETE FROM github_permissions WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM github_permissions")
    suspend fun clearAll()
}
