package com.atoncode.app.core.terminal

import com.atoncode.app.core.command.TerminalSecretRedactor
import com.atoncode.app.core.database.AtonDatabase
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.database.TerminalHistoryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

interface TerminalHistoryStore {
    fun observeHistory(): Flow<List<TerminalHistoryEntity>>
    fun observeHistoryForSession(terminalSessionId: String): Flow<List<TerminalHistoryEntity>>
    suspend fun getRecentHistory(limit: Int = 100): List<TerminalHistoryEntity>
    suspend fun upsertHistory(entry: TerminalHistoryEntity)
    suspend fun deleteHistoryForSession(terminalSessionId: String)
    suspend fun clearHistory()
    suspend fun getPermissionRules(): List<PermissionRuleEntity>
    suspend fun upsertPermissionRule(rule: PermissionRuleEntity)
    suspend fun getProject(projectId: String): ProjectEntity?
}

class RoomTerminalHistoryStore(private val db: AtonDatabase) : TerminalHistoryStore {
    override fun observeHistory(): Flow<List<TerminalHistoryEntity>> =
        db.terminalHistoryDao().observeAll()

    override fun observeHistoryForSession(terminalSessionId: String): Flow<List<TerminalHistoryEntity>> =
        db.terminalHistoryDao().observeForSession(terminalSessionId)

    override suspend fun getRecentHistory(limit: Int): List<TerminalHistoryEntity> =
        db.terminalHistoryDao().getRecent(limit)

    override suspend fun upsertHistory(entry: TerminalHistoryEntity) =
        db.terminalHistoryDao().upsert(entry)

    override suspend fun deleteHistoryForSession(terminalSessionId: String) =
        db.terminalHistoryDao().deleteForSession(terminalSessionId)

    override suspend fun clearHistory() =
        db.terminalHistoryDao().clearAll()

    override suspend fun getPermissionRules(): List<PermissionRuleEntity> =
        db.permissionRuleDao().observeAll().first()

    override suspend fun upsertPermissionRule(rule: PermissionRuleEntity) =
        db.permissionRuleDao().upsert(rule)

    override suspend fun getProject(projectId: String): ProjectEntity? =
        db.projectDao().getById(projectId)
}

class InMemoryTerminalHistoryStore : TerminalHistoryStore {
    private val entries = linkedMapOf<String, TerminalHistoryEntity>()
    private val rules = linkedMapOf<String, PermissionRuleEntity>()
    val projects = linkedMapOf<String, ProjectEntity>()

    override fun observeHistory(): Flow<List<TerminalHistoryEntity>> =
        flowOf(entries.values.sortedByDescending { it.startedAt })

    override fun observeHistoryForSession(terminalSessionId: String): Flow<List<TerminalHistoryEntity>> =
        flowOf(entries.values.filter { it.terminalSessionId == terminalSessionId }.sortedByDescending { it.startedAt })

    override suspend fun getRecentHistory(limit: Int): List<TerminalHistoryEntity> =
        entries.values.sortedByDescending { it.startedAt }.take(limit)

    override suspend fun upsertHistory(entry: TerminalHistoryEntity) {
        entries[entry.id] = entry
    }

    override suspend fun deleteHistoryForSession(terminalSessionId: String) {
        entries.entries.removeIf { it.value.terminalSessionId == terminalSessionId }
    }

    override suspend fun clearHistory() {
        entries.clear()
    }

    override suspend fun getPermissionRules(): List<PermissionRuleEntity> = rules.values.toList()

    override suspend fun upsertPermissionRule(rule: PermissionRuleEntity) {
        rules[rule.id] = rule
    }

    override suspend fun getProject(projectId: String): ProjectEntity? = projects[projectId]
}

/**
 * Persists bounded, secret-redacted terminal command history records when history persistence is enabled.
 */
class TerminalHistoryRepository(
    private val store: TerminalHistoryStore
) {
    val history: Flow<List<TerminalHistoryEntity>> = store.observeHistory()

    fun observeForSession(terminalSessionId: String): Flow<List<TerminalHistoryEntity>> =
        store.observeHistoryForSession(terminalSessionId)

    suspend fun getRecent(limit: Int = 100): List<TerminalHistoryEntity> =
        store.getRecentHistory(limit)

    suspend fun recordStart(
        command: TerminalCommand,
        evaluation: TerminalPermissionEvaluation,
        approvalRequired: Boolean,
        historyEnabled: Boolean
    ) {
        if (!historyEnabled) return
        store.upsertHistory(
            TerminalHistoryEntity(
                id = command.id,
                terminalSessionId = command.terminalSessionId,
                projectId = command.projectId,
                commandText = TerminalSecretRedactor.redact(command.rawCommand).take(500),
                workingDirectory = command.workingDirectory,
                startedAt = System.currentTimeMillis(),
                riskLevel = evaluation.riskLevel.name,
                commandCategory = evaluation.category.name,
                approvalRequired = approvalRequired
            )
        )
    }

    suspend fun recordCompletion(
        command: TerminalCommand,
        result: TerminalResult,
        evaluation: TerminalPermissionEvaluation,
        approvalRequired: Boolean,
        approvalDecision: String?,
        historyEnabled: Boolean
    ) {
        if (!historyEnabled) return
        val summary = TerminalSecretRedactor.redact(
            result.errorMessage?.takeIf { it.isNotBlank() }
                ?: result.combinedOutput.ifBlank { result.stdout.ifBlank { result.stderr } }
        ).take(1200)

        store.upsertHistory(
            TerminalHistoryEntity(
                id = command.id,
                terminalSessionId = command.terminalSessionId,
                projectId = command.projectId,
                commandText = TerminalSecretRedactor.redact(command.rawCommand).take(500),
                workingDirectory = result.workingDirectory,
                startedAt = System.currentTimeMillis() - result.durationMs.coerceAtLeast(0L),
                completedAt = System.currentTimeMillis(),
                exitCode = result.exitCode,
                status = result.status,
                riskLevel = evaluation.riskLevel.name,
                commandCategory = evaluation.category.name,
                approvalRequired = approvalRequired,
                approvalDecision = approvalDecision,
                outputSummary = summary
            )
        )
    }

    suspend fun deleteForSession(terminalSessionId: String) =
        store.deleteHistoryForSession(terminalSessionId)

    suspend fun clearAll() = store.clearHistory()
}
