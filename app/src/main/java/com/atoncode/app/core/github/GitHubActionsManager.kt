package com.atoncode.app.core.github

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

/**
 * Handles GitHub Actions workflows, runs, jobs, ZIP log extraction via pure-Java ZipInputStream,
 * workflow_dispatch triggering, cancellation, and rerunning failed jobs.
 */
class GitHubActionsManager(
    private val apiClient: GitHubApiClient,
    private val authManager: GitHubAuthManager
) {
    suspend fun listWorkflows(owner: String, repo: String): Result<List<GitHubWorkflow>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/actions/workflows?per_page=50",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow().first.jsonObject["workflows"]?.jsonArray?.map { el ->
            val obj = el.jsonObject
            GitHubWorkflow(
                id = obj["id"]?.jsonPrimitive?.longOrNull ?: 0L,
                name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                path = obj["path"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                state = obj["state"]?.jsonPrimitive?.contentOrNull ?: "active",
                htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
        }.orEmpty()
    }

    suspend fun listWorkflowRuns(
        owner: String,
        repo: String,
        workflowId: Long? = null,
        page: Int = 1,
        perPage: Int = 20
    ): Result<GitHubPage<GitHubWorkflowRun>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val path = if (workflowId != null) {
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/actions/workflows/$workflowId/runs?per_page=$perPage&page=$page"
        } else {
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/actions/runs?per_page=$perPage&page=$page"
        }
        val res = apiClient.getJson(path, token, currentPage = page)
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val (el, resp) = res.getOrThrow()
        val runs = el.jsonObject["workflow_runs"]?.jsonArray?.map { parseRun(it.jsonObject) }.orEmpty()
        GitHubPage(runs, resp.pagination, resp.rateLimit)
    }

    suspend fun getWorkflowRun(owner: String, repo: String, runId: Long): Result<GitHubWorkflowRun> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/actions/runs/$runId",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parseRun(res.getOrThrow().first.jsonObject)
    }

    suspend fun listRunJobs(owner: String, repo: String, runId: Long): Result<List<GitHubWorkflowJob>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/actions/runs/$runId/jobs?per_page=50",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow().first.jsonObject["jobs"]?.jsonArray?.map { el ->
            val obj = el.jsonObject
            val steps = obj["steps"]?.jsonArray?.map { s ->
                val so = s.jsonObject
                GitHubWorkflowStep(
                    name = so["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    status = so["status"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    conclusion = so["conclusion"]?.jsonPrimitive?.contentOrNull,
                    number = so["number"]?.jsonPrimitive?.intOrNull ?: 0
                )
            }.orEmpty()
            GitHubWorkflowJob(
                id = obj["id"]?.jsonPrimitive?.longOrNull ?: 0L,
                name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                status = obj["status"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                conclusion = obj["conclusion"]?.jsonPrimitive?.contentOrNull,
                steps = steps
            )
        }.orEmpty()
    }

    /**
     * Downloads GitHub Actions workflow run ZIP archive and extracts logs safely.
     * Gracefully handles 404/410 expired or in-progress logs without crashing.
     */
    suspend fun getWorkflowRunLogs(
        owner: String,
        repo: String,
        runId: Long,
        maxEntryChars: Int = 24_000
    ): Result<GitHubWorkflowLogsBundle> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val dl = apiClient.downloadBytes(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/actions/runs/$runId/logs",
            token
        )
        if (dl.isFailure) {
            val ex = dl.exceptionOrNull()
            if (ex is GitHubException && (ex.statusCode == 404 || ex.statusCode == 410)) {
                return@runCatching GitHubWorkflowLogsBundle(
                    runId = runId,
                    entries = emptyList(),
                    expiredOrUnavailableReason = "Workflow logs are unavailable or expired (HTTP ${ex.statusCode})."
                )
            }
            authManager.handlePossibleUnauthorized(ex ?: IllegalStateException())
            throw ex ?: IllegalStateException()
        }

        val zipBytes = dl.getOrThrow().bytes
        val entries = extractLogsFromZip(zipBytes, maxEntryChars)
        GitHubWorkflowLogsBundle(runId = runId, entries = entries)
    }

    suspend fun triggerWorkflowDispatch(
        owner: String,
        repo: String,
        workflowIdOrFile: String,
        ref: String,
        inputs: Map<String, String> = emptyMap()
    ): Result<Unit> = runCatching {
        require(workflowIdOrFile.isNotBlank() && ref.isNotBlank()) { "Workflow ID/filename and branch/tag ref are required." }
        val (_, token) = authManager.requireActiveCredentials()
        val bodyMap = mutableMapOf<String, kotlinx.serialization.json.JsonElement>(
            "ref" to JsonPrimitive(ref.trim())
        )
        if (inputs.isNotEmpty()) {
            bodyMap["inputs"] = JsonObject(inputs.mapValues { JsonPrimitive(it.value) })
        }
        val res = apiClient.postJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/actions/workflows/${GitHubApiClient.urlEncode(workflowIdOrFile)}/dispatches",
            token,
            JsonObject(bodyMap)
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow()
    }

    suspend fun cancelWorkflowRun(owner: String, repo: String, runId: Long): Result<Unit> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.postJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/actions/runs/$runId/cancel",
            token,
            JsonObject(emptyMap())
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow()
    }

    suspend fun rerunFailedJobs(owner: String, repo: String, runId: Long): Result<Unit> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.postJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/actions/runs/$runId/rerun-failed-jobs",
            token,
            JsonObject(emptyMap())
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow()
    }

    private fun extractLogsFromZip(zipBytes: ByteArray, maxEntryChars: Int): List<GitHubWorkflowLogEntry> {
        val entries = mutableListOf<GitHubWorkflowLogEntry>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            var count = 0
            while (entry != null && count < 40) {
                if (!entry.isDirectory && !entry.name.contains("..")) {
                    val raw = zis.readNBytes(MAX_UNCOMPRESSED_LOG_BYTES_PER_ENTRY)
                    val text = GitHubSecretRedactor.redact(String(raw, StandardCharsets.UTF_8))
                    val truncated = text.length > maxEntryChars || raw.size >= MAX_UNCOMPRESSED_LOG_BYTES_PER_ENTRY
                    entries += GitHubWorkflowLogEntry(
                        fileName = entry.name,
                        content = text.take(maxEntryChars),
                        truncated = truncated
                    )
                    count++
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return entries
    }

    private fun parseRun(obj: JsonObject): GitHubWorkflowRun = GitHubWorkflowRun(
        id = obj["id"]?.jsonPrimitive?.longOrNull ?: 0L,
        name = obj["name"]?.jsonPrimitive?.contentOrNull ?: "Workflow Run",
        workflowId = obj["workflow_id"]?.jsonPrimitive?.longOrNull ?: 0L,
        status = obj["status"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        conclusion = obj["conclusion"]?.jsonPrimitive?.contentOrNull,
        headBranch = obj["head_branch"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        headSha = obj["head_sha"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        event = obj["event"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        runNumber = obj["run_number"]?.jsonPrimitive?.intOrNull ?: 0,
        htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        createdAtIso = obj["created_at"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        updatedAtIso = obj["updated_at"]?.jsonPrimitive?.contentOrNull.orEmpty()
    )

    companion object {
        private const val MAX_UNCOMPRESSED_LOG_BYTES_PER_ENTRY = 256 * 1024
    }
}
