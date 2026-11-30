package com.atoncode.app.core.github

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
 * Full Pull Request management: listing, details, changed files, commits, comments,
 * reviewer requests, creation, close/reopen, and explicit-approval merges.
 */
class GitHubPullRequestManager(
    private val apiClient: GitHubApiClient,
    private val authManager: GitHubAuthManager
) {
    suspend fun listPullRequests(
        owner: String,
        repo: String,
        state: PullRequestStateFilter = PullRequestStateFilter.OPEN,
        page: Int = 1,
        perPage: Int = 25
    ): Result<GitHubPage<GitHubPullRequest>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/pulls?state=${state.apiValue}&per_page=$perPage&page=$page",
            token,
            currentPage = page
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val (el, resp) = res.getOrThrow()
        GitHubPage(el.jsonArray.map { parsePr(it.jsonObject) }, resp.pagination, resp.rateLimit)
    }

    suspend fun getPullRequestDetails(owner: String, repo: String, number: Int): Result<GitHubPullRequest> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/pulls/$number",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parsePr(res.getOrThrow().first.jsonObject)
    }

    suspend fun listPullRequestFiles(owner: String, repo: String, number: Int): Result<List<GitHubCommitFileDiff>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/pulls/$number/files?per_page=100",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow().first.jsonArray.map { GitHubCommitManager.parseFileDiff(it.jsonObject) }
    }

    suspend fun listPullRequestCommits(owner: String, repo: String, number: Int): Result<List<GitHubCommitSummary>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/pulls/$number/commits?per_page=100",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow().first.jsonArray.map { GitHubCommitManager.parseCommitSummary(it.jsonObject) }
    }

    suspend fun listReviewComments(owner: String, repo: String, number: Int): Result<List<GitHubReviewComment>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/pulls/$number/comments?per_page=100",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow().first.jsonArray.map { el ->
            val obj = el.jsonObject
            GitHubReviewComment(
                id = obj["id"]?.jsonPrimitive?.longOrNull ?: 0L,
                authorLogin = obj["user"]?.jsonObject?.get("login")?.jsonPrimitive?.contentOrNull.orEmpty(),
                body = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                path = obj["path"]?.jsonPrimitive?.contentOrNull,
                line = obj["line"]?.jsonPrimitive?.intOrNull ?: obj["original_line"]?.jsonPrimitive?.intOrNull,
                createdAtIso = obj["created_at"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
        }
    }

    suspend fun listPullRequestComments(owner: String, repo: String, number: Int): Result<List<GitHubIssueComment>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/issues/$number/comments?per_page=100",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow().first.jsonArray.map { GitHubIssuesManager.parseComment(it.jsonObject) }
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
        GitHubIssuesManager.parseComment(res.getOrThrow().first.jsonObject)
    }

    suspend fun createPullRequest(
        owner: String,
        repo: String,
        title: String,
        headBranch: String,
        baseBranch: String,
        body: String = "",
        draft: Boolean = false
    ): Result<GitHubPullRequest> = runCatching {
        require(title.isNotBlank()) { "Pull request title is required." }
        require(headBranch.isNotBlank() && baseBranch.isNotBlank()) { "Both head and base branches are required." }
        val (_, token) = authManager.requireActiveCredentials()
        val payload = JsonObject(
            mapOf(
                "title" to JsonPrimitive(title.trim()),
                "head" to JsonPrimitive(headBranch.trim()),
                "base" to JsonPrimitive(baseBranch.trim()),
                "body" to JsonPrimitive(body),
                "draft" to JsonPrimitive(draft)
            )
        )
        val res = apiClient.postJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/pulls",
            token,
            payload
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parsePr(res.getOrThrow().first.jsonObject)
    }

    suspend fun updatePullRequestState(
        owner: String,
        repo: String,
        number: Int,
        state: String // "open" or "closed"
    ): Result<GitHubPullRequest> = runCatching {
        require(state == "open" || state == "closed") { "State must be 'open' or 'closed'." }
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.patchJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/pulls/$number",
            token,
            JsonObject(mapOf("state" to JsonPrimitive(state)))
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parsePr(res.getOrThrow().first.jsonObject)
    }

    suspend fun requestReviewers(
        owner: String,
        repo: String,
        number: Int,
        reviewers: List<String>
    ): Result<GitHubPullRequest> = runCatching {
        val clean = reviewers.map { it.trim().removePrefix("@") }.filter { it.isNotEmpty() }.distinct()
        require(clean.isNotEmpty()) { "Specify at least one reviewer login." }
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.postJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/pulls/$number/requested_reviewers",
            token,
            JsonObject(mapOf("reviewers" to JsonArray(clean.map { JsonPrimitive(it) })))
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parsePr(res.getOrThrow().first.jsonObject)
    }

    suspend fun mergePullRequest(
        owner: String,
        repo: String,
        number: Int,
        mergeMethod: MergeMethod = MergeMethod.MERGE,
        commitTitle: String? = null,
        commitMessage: String? = null
    ): Result<String> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val map = mutableMapOf<String, kotlinx.serialization.json.JsonElement>(
            "merge_method" to JsonPrimitive(mergeMethod.apiValue)
        )
        if (!commitTitle.isNullOrBlank()) map["commit_title"] = JsonPrimitive(commitTitle.trim())
        if (!commitMessage.isNullOrBlank()) map["commit_message"] = JsonPrimitive(commitMessage.trim())
        val res = apiClient.putJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/pulls/$number/merge",
            token,
            JsonObject(map)
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val obj = res.getOrThrow().first.jsonObject
        val sha = obj["sha"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val msg = obj["message"]?.jsonPrimitive?.contentOrNull ?: "Pull request #$number merged."
        "$msg (${sha.take(7)})"
    }

    private fun parsePr(obj: JsonObject): GitHubPullRequest {
        val head = obj["head"]?.jsonObject
        val base = obj["base"]?.jsonObject
        val reviewers = obj["requested_reviewers"]?.jsonArray
            ?.mapNotNull { it.jsonObject["login"]?.jsonPrimitive?.contentOrNull }
            .orEmpty()
        return GitHubPullRequest(
            number = obj["number"]?.jsonPrimitive?.intOrNull ?: 0,
            title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            body = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            state = obj["state"]?.jsonPrimitive?.contentOrNull ?: "open",
            isDraft = obj["draft"]?.jsonPrimitive?.booleanOrNull == true,
            isMerged = obj["merged"]?.jsonPrimitive?.booleanOrNull == true ||
                obj["merged_at"]?.jsonPrimitive?.contentOrNull != null,
            authorLogin = obj["user"]?.jsonObject?.get("login")?.jsonPrimitive?.contentOrNull.orEmpty(),
            headBranch = head?.get("ref")?.jsonPrimitive?.contentOrNull.orEmpty(),
            headSha = head?.get("sha")?.jsonPrimitive?.contentOrNull.orEmpty(),
            baseBranch = base?.get("ref")?.jsonPrimitive?.contentOrNull.orEmpty(),
            mergeable = obj["mergeable"]?.jsonPrimitive?.booleanOrNull,
            mergeableState = obj["mergeable_state"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            changedFilesCount = obj["changed_files"]?.jsonPrimitive?.intOrNull ?: 0,
            additions = obj["additions"]?.jsonPrimitive?.intOrNull ?: 0,
            deletions = obj["deletions"]?.jsonPrimitive?.intOrNull ?: 0,
            commitsCount = obj["commits"]?.jsonPrimitive?.intOrNull ?: 0,
            htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            createdAtIso = obj["created_at"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            updatedAtIso = obj["updated_at"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            requestedReviewers = reviewers
        )
    }
}
