package com.atoncode.app.core.github

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Full GitHub Gists management: list, read files, create, edit, and delete gists.
 */
class GitHubGistManager(
    private val apiClient: GitHubApiClient,
    private val authManager: GitHubAuthManager
) {
    suspend fun listGists(page: Int = 1): Result<GitHubPage<GitHubGist>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson("gists?per_page=30&page=$page", token, currentPage = page)
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val (el, resp) = res.getOrThrow()
        GitHubPage(el.jsonArray.map { parseGist(it.jsonObject) }, resp.pagination, resp.rateLimit)
    }

    suspend fun getGist(gistId: String): Result<GitHubGist> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson("gists/${GitHubApiClient.urlEncode(gistId)}", token)
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parseGist(res.getOrThrow().first.jsonObject)
    }

    suspend fun createGist(
        description: String,
        isPublic: Boolean,
        files: Map<String, String>
    ): Result<GitHubGist> = runCatching {
        require(files.isNotEmpty()) { "At least one gist file is required." }
        val (_, token) = authManager.requireActiveCredentials()
        val filesObj = JsonObject(
            files.entries.associate { (filename, content) ->
                filename.trim() to JsonObject(mapOf("content" to JsonPrimitive(content)))
            }
        )
        val body = JsonObject(
            mapOf(
                "description" to JsonPrimitive(description),
                "public" to JsonPrimitive(isPublic),
                "files" to filesObj
            )
        )
        val res = apiClient.postJson("gists", token, body)
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parseGist(res.getOrThrow().first.jsonObject)
    }

    suspend fun updateGist(
        gistId: String,
        description: String? = null,
        files: Map<String, String?> = emptyMap()
    ): Result<GitHubGist> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val map = mutableMapOf<String, kotlinx.serialization.json.JsonElement>()
        if (description != null) map["description"] = JsonPrimitive(description)
        if (files.isNotEmpty()) {
            map["files"] = JsonObject(
                files.entries.associate { (filename, content) ->
                    val entry = if (content == null) {
                        kotlinx.serialization.json.JsonNull
                    } else {
                        JsonObject(mapOf("content" to JsonPrimitive(content)))
                    }
                    filename.trim() to entry
                }
            )
        }
        val res = apiClient.patchJson("gists/${GitHubApiClient.urlEncode(gistId)}", token, JsonObject(map))
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parseGist(res.getOrThrow().first.jsonObject)
    }

    suspend fun deleteGist(gistId: String): Result<Unit> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.deleteJson("gists/${GitHubApiClient.urlEncode(gistId)}", token)
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow()
    }

    private fun parseGist(obj: JsonObject): GitHubGist {
        val filesObj = obj["files"]?.jsonObject ?: JsonObject(emptyMap())
        val parsedFiles = filesObj.entries.map { (key, el) ->
            val fo = el.jsonObject
            GitHubGistFile(
                filename = fo["filename"]?.jsonPrimitive?.contentOrNull ?: key,
                language = fo["language"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                sizeBytes = fo["size"]?.jsonPrimitive?.intOrNull ?: 0,
                content = fo["content"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
        }
        return GitHubGist(
            id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            description = obj["description"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            isPublic = obj["public"]?.jsonPrimitive?.booleanOrNull == true,
            htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            ownerLogin = obj["owner"]?.jsonObject?.get("login")?.jsonPrimitive?.contentOrNull.orEmpty(),
            updatedAtIso = obj["updated_at"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            files = parsedFiles
        )
    }
}
