package com.atoncode.app.core.github

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Handles repository issues (filtering out PR entries when browsing issues),
 * search, details, comments, labels, assignees, close & reopen.
 */
class GitHubIssuesManager(
    private val apiClient: GitHubApiClient,
    private val authManager: GitHubAuthManager
) {
    suspend fun listIssues(
        owner: String,
        repo: String,
        state: IssueStateFilter = IssueStateFilter.OPEN,
        labels: List<String> = emptyList(),
        assignee: String? = null,
        page: Int = 1,
        perPage: Int = 25
    ): Result<GitHubPage<GitHubIssue>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val labelsParam = labels.filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }
            ?.joinToString(",")?.let { "&labels=${GitHubApiClient.urlEncode(it)}" }.orEmpty()
        val assigneeParam = assignee?.takeIf { it.isNotBlank() }
            ?.let { "&assignee=${GitHubApiClient.urlEncode(it)}" }.orEmpty()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/issues?state=${state.apiValue}&per_page=$perPage&page=$page$labelsParam$assigneeParam",
            token,
            currentPage = page
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val (el, resp) = res.getOrThrow()
        val items = el.jsonArray
            .map { parseIssue(it.jsonObject) }
            .filter { !it.isPullRequest }
        GitHubPage(items, resp.pagination, resp.rateLimit)
    }

    suspend fun searchIssues(
        owner: String,
        repo: String,
        query: String,
        state: IssueStateFilter = IssueStateFilter.ALL,
        page: Int = 1
    ): Result<GitHubPage<GitHubIssue>> = runCatching {
        val clean = query.trim()
        require(clean.isNotEmpty()) { "Issue search query cannot be empty." }
        val (_, token) = authManager.requireActiveCredentials()
        val stateClause = when (state) {
            IssueStateFilter.OPEN -> " is:open"
            IssueStateFilter.CLOSED -> " is:closed"
            IssueStateFilter.ALL -> ""
        }
        val q = "$clean repo:$owner/$repo is:issue$stateClause"
        val res = apiClient.getJson(
            "search/issues?q=${GitHubApiClient.urlEncode(q)}&per_page=25&page=$page",
            token,
            currentPage = page
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val (el, resp) = res.getOrThrow()
        val items = el.jsonObject["items"]?.jsonArray?.map { parseIssue(it.jsonObject) }.orEmpty()
        GitHubPage(items, resp.pagination, resp.rateLimit)
    }

    suspend fun getIssueDetails(owner: String, repo: String, number: Int): Result<GitHubIssue> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/issues/$number",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parseIssue(res.getOrThrow().first.jsonObject)
    }

    suspend fun listIssueComments(owner: String, repo: String, number: Int): Result<List<GitHubIssueComment>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/issues/$number/comments?per_page=100",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow().first.jsonArray.map { parseComment(it.jsonObject) }
    }

    suspend fun createIssue(
        owner: String,
        repo: String,
        title: String,
        body: String = "",
        labels: List<String> = emptyList(),
        assignees: List<String> = emptyList()
    ): Result<GitHubIssue> = runCatching {
        require(title.isNotBlank()) { "Issue title is required." }
        val (_, token) = authManager.requireActiveCredentials()
        val map = mutableMapOf<String, kotlinx.serialization.json.JsonElement>(
            "title" to JsonPrimitive(title.trim()),
            "body" to JsonPrimitive(body)
        )
        val cleanLabels = labels.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanLabels.isNotEmpty()) map["labels"] = JsonArray(cleanLabels.map { JsonPrimitive(it) })
        val cleanAssignees = assignees.map { it.trim().removePrefix("@") }.filter { it.isNotEmpty() }
        if (cleanAssignees.isNotEmpty()) map["assignees"] = JsonArray(cleanAssignees.map { JsonPrimitive(it) })

        val res = apiClient.postJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/issues",
            token,
            JsonObject(map)
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parseIssue(res.getOrThrow().first.jsonObject)
    }

    suspend fun updateIssue(
        owner: String,
        repo: String,
        number: Int,
        title: String? = null,
        body: String? = null,
        state: String? = null,
        labels: List<String>? = null,
        assignees: List<String>? = null
    ): Result<GitHubIssue> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val map = mutableMapOf<String, kotlinx.serialization.json.JsonElement>()
        if (title != null) map["title"] = JsonPrimitive(title.trim())
        if (body != null) map["body"] = JsonPrimitive(body)
        if (state != null) {
            require(state == "open" || state == "closed") { "Issue state must be 'open' or 'closed'." }
            map["state"] = JsonPrimitive(state)
        }
        if (labels != null) map["labels"] = JsonArray(labels.map { JsonPrimitive(it.trim()) })
        if (assignees != null) map["assignees"] = JsonArray(assignees.map { JsonPrimitive(it.trim().removePrefix("@")) })
        require(map.isNotEmpty()) { "No issue fields specified to update." }

        val res = apiClient.patchJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/issues/$number",
            token,
            JsonObject(map)
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parseIssue(res.getOrThrow().first.jsonObject)
    }

    suspend fun addComment(owner: String, repo: String, number: Int, body: String): Result<GitHubIssueComment> = runCatching {
        val clean = body.trim()
        require(clean.isNotEmpty()) { "Comment body cannot be empty." }
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.postJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/issues/$number/comments",
            token,
            JsonObject(mapOf("body" to JsonPrimitive(clean)))
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parseComment(res.getOrThrow().first.jsonObject)
    }

    companion object {
        fun parseIssue(obj: JsonObject): GitHubIssue {
            val labels = obj["labels"]?.jsonArray?.mapNotNull { el ->
                (el as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull
                    ?: (el as? JsonPrimitive)?.contentOrNull
            }.orEmpty()
            val assignees = obj["assignees"]?.jsonArray?.mapNotNull {
                it.jsonObject["login"]?.jsonPrimitive?.contentOrNull
            }.orEmpty()
            return GitHubIssue(
                number = obj["number"]?.jsonPrimitive?.intOrNull ?: 0,
                title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                body = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                state = obj["state"]?.jsonPrimitive?.contentOrNull ?: "open",
                authorLogin = obj["user"]?.jsonObject?.get("login")?.jsonPrimitive?.contentOrNull.orEmpty(),
                labels = labels,
                assignees = assignees,
                commentsCount = obj["comments"]?.jsonPrimitive?.intOrNull ?: 0,
                htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                createdAtIso = obj["created_at"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                updatedAtIso = obj["updated_at"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                isPullRequest = obj.containsKey("pull_request")
            )
        }

        fun parseComment(obj: JsonObject): GitHubIssueComment = GitHubIssueComment(
            id = obj["id"]?.jsonPrimitive?.longOrNull ?: 0L,
            authorLogin = obj["user"]?.jsonObject?.get("login")?.jsonPrimitive?.contentOrNull.orEmpty(),
            body = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            createdAtIso = obj["created_at"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
        )
    }
}
