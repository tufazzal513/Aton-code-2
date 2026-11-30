package com.example

import com.atoncode.app.core.database.*
import com.atoncode.app.core.github.InMemoryGitHubTokenStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.util.concurrent.ConcurrentHashMap

class FakeGitHubAccountDao : GitHubAccountDao {
    val map = ConcurrentHashMap<String, GitHubAccountEntity>()
    private val flow = MutableStateFlow<List<GitHubAccountEntity>>(emptyList())

    private fun updateFlow() {
        flow.value = map.values.sortedByDescending { it.lastVerifiedAt }
    }

    override fun observeAll(): Flow<List<GitHubAccountEntity>> = flow

    override suspend fun getAll(): List<GitHubAccountEntity> =
        map.values.sortedByDescending { it.lastVerifiedAt }

    override fun observeActive(): Flow<GitHubAccountEntity?> =
        flow.map { list -> list.firstOrNull { it.isConnected } }

    override suspend fun getActive(): GitHubAccountEntity? =
        map.values.firstOrNull { it.isConnected }

    override suspend fun getById(id: String): GitHubAccountEntity? = map[id]

    override suspend fun getByLogin(login: String): GitHubAccountEntity? =
        map.values.firstOrNull { it.login.equals(login, ignoreCase = true) }

    override suspend fun upsert(account: GitHubAccountEntity) {
        map[account.id] = account
        updateFlow()
    }

    override suspend fun deactivateOthers(activeId: String) {
        for ((k, v) in map) {
            if (k != activeId && v.isConnected) {
                map[k] = v.copy(isConnected = false)
            }
        }
        updateFlow()
    }

    override suspend fun activateAccount(id: String, verifiedAt: Long) {
        map[id]?.let {
            map[id] = it.copy(isConnected = true, lastVerifiedAt = verifiedAt)
        }
        updateFlow()
    }

    override suspend fun deleteById(id: String) {
        map.remove(id)
        updateFlow()
    }

    override suspend fun clearAll() {
        map.clear()
        updateFlow()
    }
}

class FakeGitHubRepositoryDao : GitHubRepositoryDao {
    val map = ConcurrentHashMap<String, GitHubRepositoryEntity>()
    private val flow = MutableStateFlow<List<GitHubRepositoryEntity>>(emptyList())

    private fun updateFlow() {
        flow.value = map.values.sortedWith(compareByDescending<GitHubRepositoryEntity> { it.syncedAt }.thenBy { it.fullName })
    }

    override fun observeAll(): Flow<List<GitHubRepositoryEntity>> = flow

    override suspend fun getAll(): List<GitHubRepositoryEntity> =
        map.values.sortedWith(compareByDescending<GitHubRepositoryEntity> { it.syncedAt }.thenBy { it.fullName })

    override suspend fun getByFullName(fullName: String): GitHubRepositoryEntity? = map[fullName]

    override suspend fun upsert(repo: GitHubRepositoryEntity) {
        map[repo.fullName] = repo
        updateFlow()
    }

    override suspend fun upsertAll(repos: List<GitHubRepositoryEntity>) {
        repos.forEach { map[it.fullName] = it }
        updateFlow()
    }

    override suspend fun deleteByFullName(fullName: String) {
        map.remove(fullName)
        updateFlow()
    }

    override suspend fun clearAll() {
        map.clear()
        updateFlow()
    }
}

class FakeGitHubBranchDao : GitHubBranchDao {
    val map = ConcurrentHashMap<String, GitHubBranchEntity>()
    private val flowMap = ConcurrentHashMap<String, MutableStateFlow<List<GitHubBranchEntity>>>()

    private fun updateFlow(repoFullName: String) {
        val list = map.values.filter { it.repoFullName == repoFullName }
            .sortedWith(compareByDescending<GitHubBranchEntity> { it.isDefault }.thenBy { it.name })
        flowMap.getOrPut(repoFullName) { MutableStateFlow(emptyList()) }.value = list
    }

    override fun observeForRepo(repoFullName: String): Flow<List<GitHubBranchEntity>> {
        return flowMap.getOrPut(repoFullName) {
            MutableStateFlow(map.values.filter { it.repoFullName == repoFullName })
        }
    }

    override suspend fun getForRepo(repoFullName: String): List<GitHubBranchEntity> =
        map.values.filter { it.repoFullName == repoFullName }

    override suspend fun upsertAll(branches: List<GitHubBranchEntity>) {
        branches.forEach {
            map[it.id] = it
            updateFlow(it.repoFullName)
        }
    }

    override suspend fun deleteById(id: String) {
        val removed = map.remove(id)
        if (removed != null) updateFlow(removed.repoFullName)
    }

    override suspend fun deleteForRepo(repoFullName: String) {
        map.entries.removeIf { it.value.repoFullName == repoFullName }
        updateFlow(repoFullName)
    }
}

class FakeGitHubOperationHistoryDao : GitHubOperationHistoryDao {
    val list = mutableListOf<GitHubOperationHistoryEntity>()
    private val flow = MutableStateFlow<List<GitHubOperationHistoryEntity>>(emptyList())

    override fun observeAll(): Flow<List<GitHubOperationHistoryEntity>> = flow

    override suspend fun upsert(entry: GitHubOperationHistoryEntity) {
        list.add(0, entry)
        flow.value = list.toList()
    }

    override suspend fun clearAll() {
        list.clear()
        flow.value = emptyList()
    }
}

class FakeGitHubPermissionDao : GitHubPermissionDao {
    val map = ConcurrentHashMap<String, GitHubPermissionEntity>()
    private val flow = MutableStateFlow<List<GitHubPermissionEntity>>(emptyList())

    private fun updateFlow() {
        flow.value = map.values.sortedWith(compareBy<GitHubPermissionEntity> { it.scope }.thenBy { it.category })
    }

    override fun observeAll(): Flow<List<GitHubPermissionEntity>> = flow

    override suspend fun getAll(): List<GitHubPermissionEntity> =
        map.values.sortedWith(compareBy<GitHubPermissionEntity> { it.scope }.thenBy { it.category })

    override suspend fun upsert(rule: GitHubPermissionEntity) {
        map[rule.id] = rule
        updateFlow()
    }

    override suspend fun insertAllIgnore(rules: List<GitHubPermissionEntity>) {
        rules.forEach { map.putIfAbsent(it.id, it) }
        updateFlow()
    }

    override suspend fun deleteById(id: String) {
        map.remove(id)
        updateFlow()
    }

    override suspend fun clearAll() {
        map.clear()
        updateFlow()
    }
}
