package com.atoncode.app.core.github

import com.atoncode.app.core.database.GitHubBranchDao
import com.atoncode.app.core.database.GitHubBranchEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Manages remote repository branches via GitHub Branches & Git Refs APIs,
 * plus Room branch cache synchronization.
 */
class GitHubBranchManager(
    private val apiClient: GitHubApiClient,
    private val authManager: GitHubAuthManager,
    private val branchDao: GitHubBranchDao
) {
    fun observeCachedBranches(repoFullName: String): Flow<List<GitHubBranchEntity>> =
        branchDao.observeForRepo(repoFullName)

    suspend fun listBranches(
        owner: String,
        repo: String,
        defaultBranch: String? = null,
        page: Int = 1,
        perPage: Int = 50
    ): Result<GitHubPage<GitHubBranch>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/branches?per_page=$perPage&page=$page",
            token,
            currentPage = page
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val (el, resp) = res.getOrThrow()
        val branches = el.jsonArray.map { b ->
            val obj = b.jsonObject
            val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val sha = obj["commit"]?.jsonObject?.get("sha")?.jsonPrimitive?.contentOrNull.orEmpty()
            val isProtected = obj["protected"]?.jsonPrimitive?.booleanOrNull == true
            GitHubBranch(
                name = name,
                commitSha = sha,
                isProtected = isProtected,
                isDefault = defaultBranch != null && name == defaultBranch
            )
        }
        val repoFull = "$owner/$repo"
        val now = System.currentTimeMillis()
        if (page == 1) branchDao.deleteForRepo(repoFull)
        branchDao.upsertAll(
            branches.map { br ->
                GitHubBranchEntity(
                    id = "${repoFull}:${br.name}",
                    repoFullName = repoFull,
                    name = br.name,
                    commitSha = br.commitSha,
                    isProtected = br.isProtected,
                    isDefault = br.isDefault,
                    updatedAt = now
                )
            }
        )
        GitHubPage(branches, resp.pagination, resp.rateLimit)
    }

    suspend fun createBranch(
        owner: String,
        repo: String,
        newBranchName: String,
        fromBranchOrSha: String
    ): Result<GitHubBranch> = runCatching {
        val cleanName = newBranchName.trim()
        require(cleanName.isNotBlank() && !cleanName.contains("..")) { "Invalid branch name: '$newBranchName'" }
        val (_, token) = authManager.requireActiveCredentials()

        val sourceSha = if (SHA_REGEX.matches(fromBranchOrSha.trim())) {
            fromBranchOrSha.trim()
        } else {
            val refRes = apiClient.getJson(
                "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/git/ref/heads/${GitHubApiClient.urlEncode(fromBranchOrSha.trim())}",
                token
            )
            refRes.onFailure { authManager.handlePossibleUnauthorized(it) }
            refRes.getOrThrow().first.jsonObject["object"]?.jsonObject?.get("sha")?.jsonPrimitive?.contentOrNull
                ?: error("Could not resolve commit SHA for branch '$fromBranchOrSha'.")
        }

        val body = JsonObject(
            mapOf(
                "ref" to JsonPrimitive("refs/heads/$cleanName"),
                "sha" to JsonPrimitive(sourceSha)
            )
        )
        val res = apiClient.postJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/git/refs",
            token,
            body
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val created = res.getOrThrow().first.jsonObject
        val sha = created["object"]?.jsonObject?.get("sha")?.jsonPrimitive?.contentOrNull ?: sourceSha
        val branch = GitHubBranch(name = cleanName, commitSha = sha, isProtected = false, isDefault = false)
        branchDao.upsertAll(
            listOf(
                GitHubBranchEntity(
                    id = "$owner/$repo:$cleanName",
                    repoFullName = "$owner/$repo",
                    name = cleanName,
                    commitSha = sha,
                    isProtected = false,
                    isDefault = false,
                    updatedAt = System.currentTimeMillis()
                )
            )
        )
        branch
    }

    suspend fun deleteBranch(owner: String, repo: String, branchName: String): Result<Unit> = runCatching {
        val cleanName = branchName.trim()
        require(cleanName.isNotEmpty()) { "Branch name cannot be blank." }
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.deleteJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/git/refs/heads/${GitHubApiClient.urlEncode(cleanName)}",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow()
        branchDao.deleteById("$owner/$repo:$cleanName")
    }

    suspend fun mergeBranches(
        owner: String,
        repo: String,
        baseBranch: String,
        headBranch: String,
        commitMessage: String? = null
    ): Result<GitHubCommitSummary> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val bodyMap = mutableMapOf(
            "base" to JsonPrimitive(baseBranch.trim()),
            "head" to JsonPrimitive(headBranch.trim())
        )
        if (!commitMessage.isNullOrBlank()) {
            bodyMap["commit_message"] = JsonPrimitive(commitMessage.trim())
        }
        val res = apiClient.postJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/merges",
            token,
            JsonObject(bodyMap)
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val (el, resp) = res.getOrThrow()
        if (resp.statusCode == 204) {
            return@runCatching GitHubCommitSummary(
                sha = "",
                shortSha = "",
                message = "Nothing to merge: $baseBranch already contains $headBranch.",
                authorName = ""
            )
        }
        GitHubCommitManager.parseCommitSummary(el.jsonObject)
    }

    companion object {
        private val SHA_REGEX = Regex("^[0-9a-fA-F]{40}$")
    }
}
