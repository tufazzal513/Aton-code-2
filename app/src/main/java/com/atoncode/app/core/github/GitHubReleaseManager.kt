package com.atoncode.app.core.github

import com.atoncode.app.core.files.ProjectStorageOperations
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.nio.charset.StandardCharsets

/**
 * Manages GitHub Releases, release assets (upload/download), and Git Tags (list/inspect/create/delete).
 */
class GitHubReleaseManager(
    private val apiClient: GitHubApiClient,
    private val authManager: GitHubAuthManager
) {
    suspend fun listReleases(owner: String, repo: String, page: Int = 1): Result<GitHubPage<GitHubRelease>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/releases?per_page=25&page=$page",
            token,
            currentPage = page
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val (el, resp) = res.getOrThrow()
        GitHubPage(el.jsonArray.map { parseRelease(it.jsonObject) }, resp.pagination, resp.rateLimit)
    }

    suspend fun getRelease(owner: String, repo: String, releaseId: Long): Result<GitHubRelease> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/releases/$releaseId",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parseRelease(res.getOrThrow().first.jsonObject)
    }

    suspend fun createRelease(
        owner: String,
        repo: String,
        tagName: String,
        name: String,
        body: String = "",
        targetCommitish: String = "",
        draft: Boolean = false,
        prerelease: Boolean = false
    ): Result<GitHubRelease> = runCatching {
        require(tagName.isNotBlank()) { "Release tag name is required." }
        val (_, token) = authManager.requireActiveCredentials()
        val map = mutableMapOf<String, kotlinx.serialization.json.JsonElement>(
            "tag_name" to JsonPrimitive(tagName.trim()),
            "name" to JsonPrimitive(name.trim().ifBlank { tagName.trim() }),
            "body" to JsonPrimitive(body),
            "draft" to JsonPrimitive(draft),
            "prerelease" to JsonPrimitive(prerelease)
        )
        if (targetCommitish.isNotBlank()) {
            map["target_commitish"] = JsonPrimitive(targetCommitish.trim())
        }
        val res = apiClient.postJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/releases",
            token,
            JsonObject(map)
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parseRelease(res.getOrThrow().first.jsonObject)
    }

    suspend fun updateRelease(
        owner: String,
        repo: String,
        releaseId: Long,
        name: String? = null,
        body: String? = null,
        draft: Boolean? = null,
        prerelease: Boolean? = null
    ): Result<GitHubRelease> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val map = mutableMapOf<String, kotlinx.serialization.json.JsonElement>()
        if (name != null) map["name"] = JsonPrimitive(name)
        if (body != null) map["body"] = JsonPrimitive(body)
        if (draft != null) map["draft"] = JsonPrimitive(draft)
        if (prerelease != null) map["prerelease"] = JsonPrimitive(prerelease)
        require(map.isNotEmpty()) { "Specify at least one release field to update." }
        val res = apiClient.patchJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/releases/$releaseId",
            token,
            JsonObject(map)
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parseRelease(res.getOrThrow().first.jsonObject)
    }

    suspend fun deleteRelease(owner: String, repo: String, releaseId: Long): Result<Unit> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.deleteJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/releases/$releaseId",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow()
    }

    suspend fun uploadReleaseAsset(
        uploadUrlTemplate: String,
        assetName: String,
        contentType: String,
        bytes: ByteArray
    ): Result<GitHubReleaseAsset> = runCatching {
        val cleanName = assetName.trim()
        require(cleanName.isNotEmpty() && !cleanName.contains('/')) { "Invalid asset filename." }
        val (_, token) = authManager.requireActiveCredentials()
        val baseUpload = uploadUrlTemplate.substringBefore('{')
        val fullUrl = "$baseUpload?name=${GitHubApiClient.urlEncode(cleanName)}"
        val res = apiClient.uploadBinary(fullUrl, token, contentType, bytes)
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        parseAsset(res.getOrThrow().first.jsonObject)
    }

    suspend fun downloadReleaseAssetBytes(assetUrl: String): Result<ByteArray> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.downloadBytes(assetUrl, token)
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow().bytes
    }

    suspend fun downloadTextAssetToWorkspace(
        assetUrl: String,
        storage: ProjectStorageOperations,
        targetPath: String
    ): Result<String> = runCatching {
        val bytes = downloadReleaseAssetBytes(assetUrl).getOrThrow()
        val cleanPath = GitHubFileManager.sanitizeRemotePath(targetPath)
        require(!ProjectStorageOperations.isLikelyBinary(cleanPath.substringAfterLast('.', ""), bytes, bytes.size)) {
            "Release asset is binary; use binary export instead."
        }
        storage.writeFile(cleanPath, String(bytes, StandardCharsets.UTF_8)).getOrThrow()
        cleanPath
    }

    suspend fun listTags(owner: String, repo: String, page: Int = 1): Result<GitHubPage<GitHubTag>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/tags?per_page=30&page=$page",
            token,
            currentPage = page
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val (el, resp) = res.getOrThrow()
        val tags = el.jsonArray.map { t ->
            val obj = t.jsonObject
            GitHubTag(
                name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                commitSha = obj["commit"]?.jsonObject?.get("sha")?.jsonPrimitive?.contentOrNull.orEmpty()
            )
        }
        GitHubPage(tags, resp.pagination, resp.rateLimit)
    }

    suspend fun createTag(owner: String, repo: String, tagName: String, targetSha: String): Result<GitHubTag> = runCatching {
        val cleanTag = tagName.trim()
        require(cleanTag.isNotEmpty() && targetSha.isNotBlank()) { "Tag name and target SHA are required." }
        val (_, token) = authManager.requireActiveCredentials()
        val body = JsonObject(
            mapOf(
                "ref" to JsonPrimitive("refs/tags/$cleanTag"),
                "sha" to JsonPrimitive(targetSha.trim())
            )
        )
        val res = apiClient.postJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/git/refs",
            token,
            body
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        GitHubTag(cleanTag, targetSha.trim())
    }

    suspend fun deleteTag(owner: String, repo: String, tagName: String): Result<Unit> = runCatching {
        val cleanTag = tagName.trim()
        require(cleanTag.isNotEmpty()) { "Tag name cannot be blank." }
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.deleteJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/git/refs/tags/${GitHubApiClient.urlEncode(cleanTag)}",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow()
    }

    private fun parseRelease(obj: JsonObject): GitHubRelease {
        val assets = obj["assets"]?.jsonArray?.map { parseAsset(it.jsonObject) }.orEmpty()
        return GitHubRelease(
            id = obj["id"]?.jsonPrimitive?.longOrNull ?: 0L,
            tagName = obj["tag_name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            body = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            targetCommitish = obj["target_commitish"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            isDraft = obj["draft"]?.jsonPrimitive?.booleanOrNull == true,
            isPrerelease = obj["prerelease"]?.jsonPrimitive?.booleanOrNull == true,
            htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            uploadUrl = obj["upload_url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            publishedAtIso = obj["published_at"]?.jsonPrimitive?.contentOrNull
                ?: obj["created_at"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            assets = assets
        )
    }

    private fun parseAsset(obj: JsonObject): GitHubReleaseAsset = GitHubReleaseAsset(
        id = obj["id"]?.jsonPrimitive?.longOrNull ?: 0L,
        name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        contentType = obj["content_type"]?.jsonPrimitive?.contentOrNull ?: "application/octet-stream",
        sizeBytes = obj["size"]?.jsonPrimitive?.longOrNull ?: 0L,
        downloadCount = obj["download_count"]?.jsonPrimitive?.intOrNull ?: 0,
        browserDownloadUrl = obj["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
    )
}
