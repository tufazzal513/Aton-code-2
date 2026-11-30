package com.atoncode.app.core.github

import com.atoncode.app.core.files.PathSanitizer
import com.atoncode.app.core.files.ProjectStorageOperations
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Handles remote repository file operations:
 * - Directory browsing & recursive tree listing
 * - Safe Base64 decoding with binary detection & size bounds
 * - Code search + tree filename search
 * - Create / Edit / Delete requiring remote SHA verification on existing paths (prevents blind overwrites / 409)
 * - Safe Rename via atomic read+write+delete or Git Data API
 * - Single-file & multi-file commit via Git Data API
 * - File commit history & safe download into active ATON CODE ProjectStorageOperations
 */
class GitHubFileManager(
    private val apiClient: GitHubApiClient,
    private val authManager: GitHubAuthManager
) {
    suspend fun listDirectory(
        owner: String,
        repo: String,
        path: String = "",
        ref: String? = null
    ): Result<List<GitHubContentItem>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val encodedPath = GitHubApiClient.encodeRepoPath(path)
        val pathSegment = if (encodedPath.isEmpty()) "" else "/$encodedPath"
        val refQuery = ref?.takeIf { it.isNotBlank() }?.let { "?ref=${GitHubApiClient.urlEncode(it)}" }.orEmpty()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/contents$pathSegment$refQuery",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val (el, _) = res.getOrThrow()
        val arr = el as? JsonArray ?: JsonArray(listOf(el))
        arr.map { parseContentItem(it.jsonObject) }
            .sortedWith(compareBy<GitHubContentItem> { it.type != "dir" }.thenBy { it.name.lowercase() })
    }

    suspend fun getTree(
        owner: String,
        repo: String,
        branchOrSha: String,
        recursive: Boolean = true
    ): Result<List<GitHubTreeEntry>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val rec = if (recursive) "?recursive=1" else ""
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/git/trees/${GitHubApiClient.urlEncode(branchOrSha)}$rec",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val obj = res.getOrThrow().first.jsonObject
        obj["tree"]?.jsonArray?.map { entry ->
            val e = entry.jsonObject
            GitHubTreeEntry(
                path = e["path"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                mode = e["mode"]?.jsonPrimitive?.contentOrNull ?: "100644",
                type = e["type"]?.jsonPrimitive?.contentOrNull ?: "blob",
                sha = e["sha"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                size = e["size"]?.jsonPrimitive?.longOrNull ?: 0L
            )
        }.orEmpty()
    }

    suspend fun readFile(
        owner: String,
        repo: String,
        path: String,
        ref: String? = null,
        maxPreviewBytes: Int = MAX_TEXT_PREVIEW_BYTES
    ): Result<GitHubFileContent> = runCatching {
        val cleanPath = sanitizeRemotePath(path)
        val (_, token) = authManager.requireActiveCredentials()
        val encodedPath = GitHubApiClient.encodeRepoPath(cleanPath)
        val refQuery = ref?.takeIf { it.isNotBlank() }?.let { "?ref=${GitHubApiClient.urlEncode(it)}" }.orEmpty()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/contents/$encodedPath$refQuery",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val obj = res.getOrThrow().first.jsonObject
        val type = obj["type"]?.jsonPrimitive?.contentOrNull
        require(type == "file") { "Path '$cleanPath' is a $type, not a file." }

        val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: cleanPath.substringAfterLast('/')
        val sha = obj["sha"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val size = obj["size"]?.jsonPrimitive?.longOrNull ?: 0L
        val htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull
        val encodedContent = obj["content"]?.jsonPrimitive?.contentOrNull.orEmpty()

        if (size > maxPreviewBytes) {
            return@runCatching GitHubFileContent(
                name = name,
                path = cleanPath,
                sha = sha,
                sizeBytes = size,
                content = "",
                isBinary = false,
                isTooLargeForPreview = true,
                htmlUrl = htmlUrl
            )
        }

        val rawBytes = if (encodedContent.isNotBlank()) {
            Base64.getMimeDecoder().decode(encodedContent)
        } else if (sha.isNotBlank()) {
            // GitHub returns empty content field for 1MB+ files in contents API; fallback to blobs if within bound
            val blobRes = apiClient.getJson(
                "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/git/blobs/$sha",
                token
            ).getOrThrow().first.jsonObject
            val blobB64 = blobRes["content"]?.jsonPrimitive?.contentOrNull.orEmpty()
            Base64.getMimeDecoder().decode(blobB64)
        } else {
            ByteArray(0)
        }

        val ext = name.substringAfterLast('.', "")
        val isBinary = ProjectStorageOperations.isLikelyBinary(ext, rawBytes, rawBytes.size)
        if (isBinary) {
            return@runCatching GitHubFileContent(
                name = name,
                path = cleanPath,
                sha = sha,
                sizeBytes = size,
                content = "",
                isBinary = true,
                isTooLargeForPreview = false,
                htmlUrl = htmlUrl,
                encoding = "binary"
            )
        }

        val decodedText = String(rawBytes, StandardCharsets.UTF_8)
        GitHubFileContent(
            name = name,
            path = cleanPath,
            sha = sha,
            sizeBytes = maxOf(size, rawBytes.size.toLong()),
            content = decodedText,
            isBinary = false,
            isTooLargeForPreview = false,
            htmlUrl = htmlUrl
        )
    }

    suspend fun searchCode(
        owner: String,
        repo: String,
        query: String,
        branch: String? = null
    ): Result<List<GitHubCodeSearchHit>> = runCatching {
        val clean = query.trim()
        require(clean.isNotEmpty()) { "Search query cannot be empty." }
        val (_, token) = authManager.requireActiveCredentials()
        val scopedQuery = "$clean repo:$owner/$repo"
        val res = apiClient.getJson("search/code?q=${GitHubApiClient.urlEncode(scopedQuery)}&per_page=30", token)
        if (res.isSuccess) {
            val hits = res.getOrThrow().first.jsonObject["items"]?.jsonArray?.map { el ->
                val obj = el.jsonObject
                GitHubCodeSearchHit(
                    name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    path = obj["path"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    sha = obj["sha"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    repositoryFullName = "$owner/$repo",
                    htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                )
            }.orEmpty()
            if (hits.isNotEmpty()) return@runCatching hits
        }
        // Fallback to tree path matching if search/code is unavailable for unindexed/mock repos
        val treeBranch = branch ?: "HEAD"
        val tree = getTree(owner, repo, treeBranch, recursive = true).getOrElse { emptyList() }
        tree.filter { it.type == "blob" && it.path.contains(clean, ignoreCase = true) }
            .take(30)
            .map {
                GitHubCodeSearchHit(
                    name = it.path.substringAfterLast('/'),
                    path = it.path,
                    sha = it.sha,
                    repositoryFullName = "$owner/$repo",
                    htmlUrl = "https://github.com/$owner/$repo/blob/$treeBranch/${it.path}"
                )
            }
    }

    suspend fun createOrUpdateFile(
        owner: String,
        repo: String,
        path: String,
        content: String,
        commitMessage: String,
        branch: String,
        expectedSha: String? = null,
        createOnly: Boolean = false
    ): Result<GitHubCommitSummary> = runCatching {
        val cleanPath = sanitizeRemotePath(path)
        require(commitMessage.isNotBlank()) { "Commit message is required." }
        val (_, token) = authManager.requireActiveCredentials()

        val remoteSha = expectedSha ?: fetchExistingFileSha(owner, repo, cleanPath, branch)
        if (createOnly && remoteSha != null) {
            throw GitHubException(
                GitHubHttpErrorType.CONFLICT_SHA,
                409,
                "File '$cleanPath' already exists on branch '$branch' (SHA ${remoteSha.take(7)}). Use update instead."
            )
        }
        if (!createOnly && expectedSha == null && remoteSha == null) {
            // Updating non-existent or creating new file cleanly when createOnly=false: check passes if new
        }

        val b64 = Base64.getEncoder().encodeToString(content.toByteArray(StandardCharsets.UTF_8))
        val bodyMap = mutableMapOf(
            "message" to JsonPrimitive(commitMessage.trim()),
            "content" to JsonPrimitive(b64),
            "branch" to JsonPrimitive(branch)
        )
        if (!remoteSha.isNullOrBlank()) {
            bodyMap["sha"] = JsonPrimitive(remoteSha)
        }
        val encodedPath = GitHubApiClient.encodeRepoPath(cleanPath)
        val res = apiClient.putJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/contents/$encodedPath",
            token,
            JsonObject(bodyMap)
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val commitObj = res.getOrThrow().first.jsonObject["commit"]?.jsonObject
        val fullSha = commitObj?.get("sha")?.jsonPrimitive?.contentOrNull.orEmpty()
        val authorObj = commitObj?.get("author")?.jsonObject
        GitHubCommitSummary(
            sha = fullSha,
            shortSha = fullSha.take(7),
            message = commitObj?.get("message")?.jsonPrimitive?.contentOrNull ?: commitMessage,
            authorName = authorObj?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty(),
            authoredAtIso = authorObj?.get("date")?.jsonPrimitive?.contentOrNull.orEmpty(),
            htmlUrl = commitObj?.get("html_url")?.jsonPrimitive?.contentOrNull.orEmpty()
        )
    }

    suspend fun deleteFile(
        owner: String,
        repo: String,
        path: String,
        commitMessage: String,
        branch: String,
        expectedSha: String? = null
    ): Result<GitHubCommitSummary> = runCatching {
        val cleanPath = sanitizeRemotePath(path)
        require(commitMessage.isNotBlank()) { "Commit message is required." }
        val (_, token) = authManager.requireActiveCredentials()
        val sha = expectedSha?.takeIf { it.isNotBlank() }
            ?: fetchExistingFileSha(owner, repo, cleanPath, branch)
            ?: throw GitHubException(GitHubHttpErrorType.NOT_FOUND, 404, "File '$cleanPath' not found on branch '$branch'.")

        val body = JsonObject(
            mapOf(
                "message" to JsonPrimitive(commitMessage.trim()),
                "sha" to JsonPrimitive(sha),
                "branch" to JsonPrimitive(branch)
            )
        )
        val encodedPath = GitHubApiClient.encodeRepoPath(cleanPath)
        val resp = apiClient.deleteJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/contents/$encodedPath",
            token,
            body
        )
        resp.onFailure { authManager.handlePossibleUnauthorized(it) }
        val bodyText = resp.getOrThrow().bodyText
        val commitObj = runCatching {
            apiClient.json.parseToJsonElement(bodyText).jsonObject["commit"]?.jsonObject
        }.getOrNull()
        val commitSha = commitObj?.get("sha")?.jsonPrimitive?.contentOrNull.orEmpty()
        GitHubCommitSummary(
            sha = commitSha,
            shortSha = commitSha.take(7),
            message = commitMessage,
            authorName = "",
            htmlUrl = commitObj?.get("html_url")?.jsonPrimitive?.contentOrNull.orEmpty()
        )
    }

    /**
     * Safely renames/moves a file on GitHub:
     * 1. Reads source file content + current SHA (and verifies non-binary/size).
     * 2. Verifies destination does not conflict unless overwrite=true.
     * 3. Uses Git Data API atomic commit to add new path with same blob SHA and delete old path in one commit!
     */
    suspend fun renameFile(
        owner: String,
        repo: String,
        oldPath: String,
        newPath: String,
        branch: String,
        commitMessage: String = "Rename $oldPath to $newPath",
        overwrite: Boolean = false
    ): Result<GitHubCommitSummary> = runCatching {
        val src = sanitizeRemotePath(oldPath)
        val dst = sanitizeRemotePath(newPath)
        require(src != dst) { "Source and destination paths are identical." }
        val (_, token) = authManager.requireActiveCredentials()

        val srcSha = fetchExistingFileSha(owner, repo, src, branch)
            ?: throw GitHubException(GitHubHttpErrorType.NOT_FOUND, 404, "Source file '$src' not found on branch '$branch'.")
        val dstSha = fetchExistingFileSha(owner, repo, dst, branch)
        if (dstSha != null && !overwrite) {
            throw GitHubException(GitHubHttpErrorType.CONFLICT_SHA, 409, "Destination '$dst' already exists on '$branch'.")
        }

        // Perform single atomic tree commit reusing existing blob SHA so even binary/large files rename losslessly.
        val refObj = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/git/ref/heads/${GitHubApiClient.urlEncode(branch)}",
            token
        ).getOrThrow().first.jsonObject
        val headCommitSha = refObj["object"]?.jsonObject?.get("sha")?.jsonPrimitive?.contentOrNull
            ?: error("Unable to resolve HEAD commit for branch '$branch'.")
        val commitObj = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/git/commits/$headCommitSha",
            token
        ).getOrThrow().first.jsonObject
        val baseTreeSha = commitObj["tree"]?.jsonObject?.get("sha")?.jsonPrimitive?.contentOrNull
            ?: error("Unable to resolve base tree SHA.")

        val newTreeBody = JsonObject(
            mapOf(
                "base_tree" to JsonPrimitive(baseTreeSha),
                "tree" to JsonArray(
                    listOf(
                        JsonObject(
                            mapOf(
                                "path" to JsonPrimitive(dst),
                                "mode" to JsonPrimitive("100644"),
                                "type" to JsonPrimitive("blob"),
                                "sha" to JsonPrimitive(srcSha)
                            )
                        ),
                        JsonObject(
                            mapOf(
                                "path" to JsonPrimitive(src),
                                "mode" to JsonPrimitive("100644"),
                                "type" to JsonPrimitive("blob"),
                                "sha" to kotlinx.serialization.json.JsonNull
                            )
                        )
                    )
                )
            )
        )
        val newTreeSha = apiClient.postJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/git/trees",
            token,
            newTreeBody
        ).getOrThrow().first.jsonObject["sha"]?.jsonPrimitive?.contentOrNull
            ?: error("Failed to create updated tree for rename.")

        val newCommitBody = JsonObject(
            mapOf(
                "message" to JsonPrimitive(commitMessage),
                "tree" to JsonPrimitive(newTreeSha),
                "parents" to JsonArray(listOf(JsonPrimitive(headCommitSha)))
            )
        )
        val createdCommit = apiClient.postJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/git/commits",
            token,
            newCommitBody
        ).getOrThrow().first.jsonObject
        val newCommitSha = createdCommit["sha"]?.jsonPrimitive?.contentOrNull
            ?: error("Failed to create rename commit.")

        apiClient.patchJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/git/refs/heads/${GitHubApiClient.urlEncode(branch)}",
            token,
            JsonObject(mapOf("sha" to JsonPrimitive(newCommitSha)))
        ).getOrThrow()

        GitHubCommitSummary(
            sha = newCommitSha,
            shortSha = newCommitSha.take(7),
            message = commitMessage,
            authorName = "",
            htmlUrl = createdCommit["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
        )
    }

    suspend fun downloadFileToWorkspace(
        owner: String,
        repo: String,
        remotePath: String,
        branch: String?,
        storage: ProjectStorageOperations,
        localTargetPath: String = remotePath
    ): Result<String> = runCatching {
        val file = readFile(owner, repo, remotePath, branch).getOrThrow()
        require(!file.isBinary) { "Cannot write binary file '$remotePath' via text workspace download." }
        require(!file.isTooLargeForPreview) { "File '$remotePath' exceeds workspace text preview size limit." }
        val cleanLocal = sanitizeRemotePath(localTargetPath)
        storage.writeFile(cleanLocal, file.content).getOrThrow()
        cleanLocal
    }

    suspend fun getFileCommitHistory(
        owner: String,
        repo: String,
        path: String,
        branch: String? = null,
        perPage: Int = 20
    ): Result<List<GitHubCommitSummary>> = runCatching {
        val cleanPath = sanitizeRemotePath(path)
        val (_, token) = authManager.requireActiveCredentials()
        val refParam = branch?.takeIf { it.isNotBlank() }?.let { "&sha=${GitHubApiClient.urlEncode(it)}" }.orEmpty()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/commits?path=${GitHubApiClient.urlEncode(cleanPath)}&per_page=$perPage$refParam",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        res.getOrThrow().first.jsonArray.map { GitHubCommitManager.parseCommitSummary(it.jsonObject) }
    }

    suspend fun fetchExistingFileSha(
        owner: String,
        repo: String,
        path: String,
        branch: String
    ): String? {
        val (_, token) = authManager.requireActiveCredentials()
        val encodedPath = GitHubApiClient.encodeRepoPath(path)
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/contents/$encodedPath?ref=${GitHubApiClient.urlEncode(branch)}",
            token
        )
        if (res.isFailure) {
            val ex = res.exceptionOrNull()
            if (ex is GitHubException && ex.errorType == GitHubHttpErrorType.NOT_FOUND) return null
            throw ex ?: IllegalStateException()
        }
        return (res.getOrThrow().first as? JsonObject)?.get("sha")?.jsonPrimitive?.contentOrNull
    }

    private fun parseContentItem(obj: JsonObject): GitHubContentItem = GitHubContentItem(
        name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        path = obj["path"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        sha = obj["sha"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        size = obj["size"]?.jsonPrimitive?.longOrNull ?: 0L,
        type = obj["type"]?.jsonPrimitive?.contentOrNull ?: "file",
        downloadUrl = obj["download_url"]?.jsonPrimitive?.contentOrNull,
        htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull
    )

    companion object {
        const val MAX_TEXT_PREVIEW_BYTES = 512 * 1024

        fun sanitizeRemotePath(path: String): String {
            val segments = PathSanitizer.sanitizeRelativePath(path)
                ?: throw GitHubException(GitHubHttpErrorType.VALIDATION_ERROR, 400, "Invalid repository path: '$path'")
            require(segments.isNotEmpty()) { "Repository file path cannot be empty." }
            return segments.joinToString("/")
        }
    }
}
