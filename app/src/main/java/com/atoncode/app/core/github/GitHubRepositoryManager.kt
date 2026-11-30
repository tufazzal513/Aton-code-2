package com.atoncode.app.core.github

import com.atoncode.app.core.database.GitHubRepositoryDao
import com.atoncode.app.core.database.GitHubRepositoryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Full repository discovery, caching, metadata updates, visibility & collaborator/webhook/protection inspection.
 */
class GitHubRepositoryManager(
    private val apiClient: GitHubApiClient,
    private val authManager: GitHubAuthManager,
    private val repoDao: GitHubRepositoryDao
) {
    @Suppress("UNUSED_PARAMETER")
    fun observeCachedRepositories(accountId: String = ""): Flow<List<GitHubRepositoryEntity>> =
        repoDao.observeAll()

    @Suppress("UNUSED_PARAMETER")
    fun observeRecentRepositories(accountId: String = ""): Flow<List<GitHubRepositoryEntity>> =
        repoDao.observeAll()

    suspend fun listRepositories(
        filter: GitHubRepoFilter = GitHubRepoFilter.ALL,
        page: Int = 1,
        perPage: Int = 30
    ): Result<GitHubPage<GitHubRepo>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        if (filter == GitHubRepoFilter.RECENT) {
            val cached = repoDao.getAll().map { it.toDomain() }
            return@runCatching GitHubPage(cached, GitHubPagination(currentPage = 1))
        }
        val query = when (filter) {
            GitHubRepoFilter.ALL -> "visibility=all&affiliation=owner,collaborator,organization_member&sort=updated&per_page=$perPage&page=$page"
            GitHubRepoFilter.OWNER -> "type=owner&sort=updated&per_page=$perPage&page=$page"
            GitHubRepoFilter.PRIVATE -> "visibility=private&affiliation=owner,collaborator,organization_member&sort=updated&per_page=$perPage&page=$page"
            GitHubRepoFilter.PUBLIC -> "visibility=public&affiliation=owner,collaborator,organization_member&sort=updated&per_page=$perPage&page=$page"
            GitHubRepoFilter.ORGS -> "affiliation=organization_member&sort=updated&per_page=$perPage&page=$page"
            GitHubRepoFilter.RECENT -> ""
        }
        val res = apiClient.getJson("user/repos?$query", token, currentPage = page)
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val (el, resp) = res.getOrThrow()
        val repos = el.jsonArray.map { parseRepo(it.jsonObject) }
        val now = System.currentTimeMillis()
        val existingByFull = repoDao.getAll().associateBy { it.fullName }
        repoDao.upsertAll(
            repos.map { r ->
                val prev = existingByFull[r.fullName]
                r.toEntity(syncedAt = prev?.syncedAt ?: now)
            }
        )
        GitHubPage(repos, resp.pagination, resp.rateLimit)
    }

    suspend fun searchRepositories(query: String, page: Int = 1, perPage: Int = 25): Result<GitHubPage<GitHubRepo>> = runCatching {
        val clean = query.trim()
        require(clean.isNotEmpty()) { "Search query cannot be empty." }
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson("search/repositories?q=${GitHubApiClient.urlEncode(clean)}&per_page=$perPage&page=$page", token, currentPage = page)
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val (el, resp) = res.getOrThrow()
        val items = el.jsonObject["items"]?.jsonArray?.map { parseRepo(it.jsonObject) }.orEmpty()
        GitHubPage(items, resp.pagination, resp.rateLimit)
    }

    suspend fun getRepositoryDetails(owner: String, repo: String): Result<GitHubRepo> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson("repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}", token)
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val (el, _) = res.getOrThrow()
        val parsed = parseRepo(el.jsonObject)
        repoDao.upsert(parsed.toEntity(syncedAt = System.currentTimeMillis()))
        parsed
    }

    @Suppress("UNUSED_PARAMETER")
    suspend fun markRepositoryAccessed(accountId: String, fullName: String) {
        val existing = repoDao.getByFullName(fullName) ?: return
        repoDao.upsert(existing.copy(syncedAt = System.currentTimeMillis()))
    }

    suspend fun updateRepositoryMetadata(
        owner: String,
        repo: String,
        description: String? = null,
        homepage: String? = null,
        isPrivate: Boolean? = null,
        defaultBranch: String? = null
    ): Result<GitHubRepo> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val fields = mutableMapOf<String, kotlinx.serialization.json.JsonElement>()
        if (description != null) fields["description"] = JsonPrimitive(description)
        if (homepage != null) fields["homepage"] = JsonPrimitive(homepage)
        if (isPrivate != null) fields["private"] = JsonPrimitive(isPrivate)
        if (!defaultBranch.isNullOrBlank()) fields["default_branch"] = JsonPrimitive(defaultBranch)
        require(fields.isNotEmpty()) { "At least one repository setting must be specified." }

        val res = apiClient.patchJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}",
            token,
            JsonObject(fields)
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parseRepo(res.getOrThrow().first.jsonObject)
    }

    suspend fun replaceRepositoryTopics(owner: String, repo: String, topics: List<String>): Result<List<String>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val normalized = topics.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
        val body = JsonObject(mapOf("names" to JsonArray(normalized.map { JsonPrimitive(it) })))
        val res = apiClient.putJson("repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/topics", token, body)
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow().first.jsonObject["names"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
    }

    suspend fun listCollaborators(owner: String, repo: String): Result<List<GitHubCollaborator>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson("repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/collaborators?per_page=50", token)
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow().first.jsonArray.map { el ->
            val obj = el.jsonObject
            GitHubCollaborator(
                login = obj["login"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                roleName = obj["role_name"]?.jsonPrimitive?.contentOrNull ?: "collaborator",
                avatarUrl = obj["avatar_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
        }
    }

    suspend fun listWebhooks(owner: String, repo: String): Result<List<GitHubWebhook>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson("repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/hooks?per_page=30", token)
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow().first.jsonArray.map { parseWebhook(it.jsonObject) }
    }

    suspend fun createWebhook(
        owner: String,
        repo: String,
        payloadUrl: String,
        events: List<String> = listOf("push", "pull_request"),
        active: Boolean = true
    ): Result<GitHubWebhook> = runCatching {
        val cleanUrl = payloadUrl.trim()
        require(cleanUrl.startsWith("https://")) { "Webhook URL must start with https://" }
        val (_, token) = authManager.requireActiveCredentials()
        val body = JsonObject(
            mapOf(
                "name" to JsonPrimitive("web"),
                "active" to JsonPrimitive(active),
                "events" to JsonArray(events.map { JsonPrimitive(it) }),
                "config" to JsonObject(
                    mapOf(
                        "url" to JsonPrimitive(cleanUrl),
                        "content_type" to JsonPrimitive("json")
                    )
                )
            )
        )
        val res = apiClient.postJson("repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/hooks", token, body)
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parseWebhook(res.getOrThrow().first.jsonObject)
    }

    suspend fun deleteWebhook(owner: String, repo: String, hookId: Long): Result<Unit> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.deleteJson("repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/hooks/$hookId", token)
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow()
    }

    suspend fun getBranchProtection(owner: String, repo: String, branch: String): Result<GitHubBranchProtection> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val path = "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/branches/${GitHubApiClient.urlEncode(branch)}/protection"
        val res = apiClient.getJson(path, token)
        if (res.isFailure) {
            val ex = res.exceptionOrNull()
            if (ex is GitHubException && ex.errorType == GitHubHttpErrorType.NOT_FOUND) {
                return@runCatching GitHubBranchProtection(
                    branch = branch,
                    enabled = false,
                    summary = "Branch '$branch' has no protection rule configured (or requires admin permission to view)."
                )
            }
            authManager.handlePossibleUnauthorized(ex ?: IllegalStateException())
            throw ex ?: IllegalStateException()
        }
        val obj = res.getOrThrow().first.jsonObject
        val reviews = obj["required_pull_request_reviews"]?.jsonObject
        val statusChecks = obj["required_status_checks"]?.jsonObject
        val enforceAdmins = obj["enforce_admins"]?.jsonObject?.get("enabled")?.jsonPrimitive?.booleanOrNull == true
        val minApprovals = reviews?.get("required_approving_review_count")?.jsonPrimitive?.intOrNull ?: 0
        GitHubBranchProtection(
            branch = branch,
            enabled = true,
            requirePullRequestReviews = reviews != null,
            requiredApprovingReviewCount = minApprovals,
            requireStatusChecks = statusChecks != null,
            enforceAdmins = enforceAdmins,
            summary = buildString {
                append("Protected")
                if (reviews != null) append(" · PR reviews ($minApprovals)")
                if (statusChecks != null) append(" · Status checks")
                if (enforceAdmins) append(" · Enforce admins")
            }
        )
    }

    private fun parseWebhook(obj: JsonObject): GitHubWebhook {
        val cfg = obj["config"]?.jsonObject
        return GitHubWebhook(
            id = obj["id"]?.jsonPrimitive?.longOrNull ?: 0L,
            name = obj["name"]?.jsonPrimitive?.contentOrNull ?: "web",
            active = obj["active"]?.jsonPrimitive?.booleanOrNull == true,
            events = obj["events"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
            configUrl = cfg?.get("url")?.jsonPrimitive?.contentOrNull.orEmpty()
        )
    }

    companion object {
        fun parseRepo(obj: JsonObject): GitHubRepo {
            val ownerObj = obj["owner"]?.jsonObject
            val ownerLogin = ownerObj?.get("login")?.jsonPrimitive?.contentOrNull
                ?: obj["full_name"]?.jsonPrimitive?.contentOrNull?.substringBefore('/').orEmpty()
            val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val perms = obj["permissions"]?.jsonObject
            return GitHubRepo(
                id = obj["id"]?.jsonPrimitive?.longOrNull ?: 0L,
                owner = ownerLogin,
                name = name,
                fullName = obj["full_name"]?.jsonPrimitive?.contentOrNull ?: "$ownerLogin/$name",
                description = obj["description"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                isPrivate = obj["private"]?.jsonPrimitive?.booleanOrNull == true,
                defaultBranch = obj["default_branch"]?.jsonPrimitive?.contentOrNull ?: "main",
                htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                homepage = obj["homepage"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                language = obj["language"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                topics = obj["topics"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
                stargazersCount = obj["stargazers_count"]?.jsonPrimitive?.intOrNull ?: 0,
                forksCount = obj["forks_count"]?.jsonPrimitive?.intOrNull ?: 0,
                openIssuesCount = obj["open_issues_count"]?.jsonPrimitive?.intOrNull ?: 0,
                canAdmin = perms?.get("admin")?.jsonPrimitive?.booleanOrNull == true,
                canMaintain = perms?.get("maintain")?.jsonPrimitive?.booleanOrNull == true,
                canPush = perms?.get("push")?.jsonPrimitive?.booleanOrNull == true,
                canPull = perms?.get("pull")?.jsonPrimitive?.booleanOrNull != false,
                updatedAtIso = obj["updated_at"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                isArchived = obj["archived"]?.jsonPrimitive?.booleanOrNull == true
            )
        }
    }
}

private fun GitHubRepo.toEntity(syncedAt: Long): GitHubRepositoryEntity = GitHubRepositoryEntity(
    id = fullName,
    numericId = id,
    owner = owner,
    name = name,
    fullName = fullName,
    description = description,
    homepageUrl = homepage,
    defaultBranch = defaultBranch,
    isPrivate = isPrivate,
    isFork = false,
    isArchived = isArchived,
    language = language,
    topicsCsv = topics.joinToString(","),
    stargazersCount = stargazersCount,
    openIssuesCount = openIssuesCount,
    canAdmin = canAdmin,
    canPush = canPush,
    canPull = canPull,
    ownerType = "User",
    htmlUrl = htmlUrl,
    updatedAtIso = updatedAtIso,
    syncedAt = syncedAt
)

private fun GitHubRepositoryEntity.toDomain(): GitHubRepo = GitHubRepo(
    id = numericId,
    owner = owner,
    name = name,
    fullName = fullName,
    description = description,
    isPrivate = isPrivate,
    defaultBranch = defaultBranch,
    htmlUrl = htmlUrl,
    homepage = homepageUrl,
    language = language,
    topics = topicsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() },
    stargazersCount = stargazersCount,
    forksCount = 0,
    openIssuesCount = openIssuesCount,
    canAdmin = canAdmin,
    canPush = canPush,
    canPull = canPull,
    updatedAtIso = updatedAtIso,
    isArchived = isArchived
)
