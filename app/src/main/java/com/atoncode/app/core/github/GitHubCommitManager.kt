package com.atoncode.app.core.github

import com.atoncode.app.core.files.ProjectStorageOperations
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64

/**
 * Honest Android-native Git Operations Engine backed by the GitHub Git Data API & Contents API,
 * plus local project snapshot sync (.aton-github-sync.json) via ProjectStorageOperations.
 * Never claims desktop git CLI binaries exist unless installed separately.
 */
class GitHubCommitManager(
    private val apiClient: GitHubApiClient,
    private val authManager: GitHubAuthManager,
    private val fileManager: GitHubFileManager
) {
    suspend fun listCommits(
        owner: String,
        repo: String,
        branch: String? = null,
        page: Int = 1,
        perPage: Int = 25
    ): Result<GitHubPage<GitHubCommitSummary>> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val shaParam = branch?.takeIf { it.isNotBlank() }?.let { "&sha=${GitHubApiClient.urlEncode(it)}" }.orEmpty()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/commits?per_page=$perPage&page=$page$shaParam",
            token,
            currentPage = page
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val (el, resp) = res.getOrThrow()
        GitHubPage(el.jsonArray.map { parseCommitSummary(it.jsonObject) }, resp.pagination, resp.rateLimit)
    }

    suspend fun getCommitDetails(owner: String, repo: String, sha: String): Result<GitHubCommitDetail> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/commits/${GitHubApiClient.urlEncode(sha)}",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val obj = res.getOrThrow().first.jsonObject
        val summary = parseCommitSummary(obj)
        val parents = obj["parents"]?.jsonArray?.mapNotNull { it.jsonObject["sha"]?.jsonPrimitive?.contentOrNull }.orEmpty()
        val treeSha = obj["commit"]?.jsonObject?.get("tree")?.jsonObject?.get("sha")?.jsonPrimitive?.contentOrNull.orEmpty()
        val stats = obj["stats"]?.jsonObject
        val files = obj["files"]?.jsonArray?.map { parseFileDiff(it.jsonObject) }.orEmpty()
        GitHubCommitDetail(
            summary = summary,
            parentShas = parents,
            treeSha = treeSha,
            additions = stats?.get("additions")?.jsonPrimitive?.intOrNull ?: 0,
            deletions = stats?.get("deletions")?.jsonPrimitive?.intOrNull ?: 0,
            files = files
        )
    }

    suspend fun compareBranches(
        owner: String,
        repo: String,
        baseBranch: String,
        headBranch: String
    ): Result<GitHubCompareResult> = runCatching {
        val (_, token) = authManager.requireActiveCredentials()
        val res = apiClient.getJson(
            "repos/${GitHubApiClient.urlEncode(owner)}/${GitHubApiClient.urlEncode(repo)}/compare/${GitHubApiClient.urlEncode(baseBranch)}...${GitHubApiClient.urlEncode(headBranch)}",
            token
        )
        res.onFailure { authManager.handlePossibleUnauthorized(it) }
        val obj = res.getOrThrow().first.jsonObject
        GitHubCompareResult(
            baseBranch = baseBranch,
            headBranch = headBranch,
            status = obj["status"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            aheadBy = obj["ahead_by"]?.jsonPrimitive?.intOrNull ?: 0,
            behindBy = obj["behind_by"]?.jsonPrimitive?.intOrNull ?: 0,
            totalCommits = obj["total_commits"]?.jsonPrimitive?.intOrNull ?: 0,
            commits = obj["commits"]?.jsonArray?.map { parseCommitSummary(it.jsonObject) }.orEmpty(),
            files = obj["files"]?.jsonArray?.map { parseFileDiff(it.jsonObject) }.orEmpty()
        )
    }

    /**
     * Multi-file atomic commit & ref push using Git Data API:
     * 1. GET /git/ref/heads/{branch}
     * 2. GET /git/commits/{sha} -> base_tree
     * 3. POST /git/blobs for modified/added files
     * 4. POST /git/trees (base_tree + blob updates + null sha for deletions)
     * 5. POST /git/commits
     * 6. PATCH /git/refs/heads/{branch}
     */
    suspend fun commitAndPushMultiFile(
        owner: String,
        repo: String,
        branch: String,
        commitMessage: String,
        changes: List<GitHubCommitInputFile>
    ): Result<GitHubCommitSummary> = runCatching {
        require(commitMessage.isNotBlank()) { "Commit message is required." }
        require(changes.isNotEmpty()) { "At least one file change is required for commit." }
        val (_, token) = authManager.requireActiveCredentials()

        val encodedOwner = GitHubApiClient.urlEncode(owner)
        val encodedRepo = GitHubApiClient.urlEncode(repo)
        val encodedBranch = GitHubApiClient.urlEncode(branch)

        val refRes = apiClient.getJson("repos/$encodedOwner/$encodedRepo/git/ref/heads/$encodedBranch", token)
        refRes.onFailure { authManager.handlePossibleUnauthorized(it) }
        val headCommitSha = refRes.getOrThrow().first.jsonObject["object"]?.jsonObject?.get("sha")?.jsonPrimitive?.contentOrNull
            ?: error("Could not resolve branch HEAD commit for '$branch'.")

        val baseCommitObj = apiClient.getJson("repos/$encodedOwner/$encodedRepo/git/commits/$headCommitSha", token)
            .getOrThrow().first.jsonObject
        val baseTreeSha = baseCommitObj["tree"]?.jsonObject?.get("sha")?.jsonPrimitive?.contentOrNull
            ?: error("Could not resolve base tree SHA for commit '$headCommitSha'.")

        val treeItems = mutableListOf<JsonObject>()
        for (change in changes) {
            val cleanPath = GitHubFileManager.sanitizeRemotePath(change.path)
            if (change.delete || change.content == null) {
                treeItems += JsonObject(
                    mapOf(
                        "path" to JsonPrimitive(cleanPath),
                        "mode" to JsonPrimitive("100644"),
                        "type" to JsonPrimitive("blob"),
                        "sha" to JsonNull
                    )
                )
            } else {
                val b64 = Base64.getEncoder().encodeToString(change.content.toByteArray(StandardCharsets.UTF_8))
                val blobRes = apiClient.postJson(
                    "repos/$encodedOwner/$encodedRepo/git/blobs",
                    token,
                    JsonObject(
                        mapOf(
                            "content" to JsonPrimitive(b64),
                            "encoding" to JsonPrimitive("base64")
                        )
                    )
                ).getOrThrow().first.jsonObject
                val blobSha = blobRes["sha"]?.jsonPrimitive?.contentOrNull
                    ?: error("GitHub did not return blob SHA for '$cleanPath'.")
                treeItems += JsonObject(
                    mapOf(
                        "path" to JsonPrimitive(cleanPath),
                        "mode" to JsonPrimitive("100644"),
                        "type" to JsonPrimitive("blob"),
                        "sha" to JsonPrimitive(blobSha)
                    )
                )
            }
        }

        val treeRes = apiClient.postJson(
            "repos/$encodedOwner/$encodedRepo/git/trees",
            token,
            JsonObject(
                mapOf(
                    "base_tree" to JsonPrimitive(baseTreeSha),
                    "tree" to JsonArray(treeItems)
                )
            )
        ).getOrThrow().first.jsonObject
        val newTreeSha = treeRes["sha"]?.jsonPrimitive?.contentOrNull
            ?: error("Failed to create Git tree.")

        val commitRes = apiClient.postJson(
            "repos/$encodedOwner/$encodedRepo/git/commits",
            token,
            JsonObject(
                mapOf(
                    "message" to JsonPrimitive(commitMessage.trim()),
                    "tree" to JsonPrimitive(newTreeSha),
                    "parents" to JsonArray(listOf(JsonPrimitive(headCommitSha)))
                )
            )
        ).getOrThrow().first.jsonObject
        val newCommitSha = commitRes["sha"]?.jsonPrimitive?.contentOrNull
            ?: error("Failed to create Git commit.")

        val patchRes = apiClient.patchJson(
            "repos/$encodedOwner/$encodedRepo/git/refs/heads/$encodedBranch",
            token,
            JsonObject(mapOf("sha" to JsonPrimitive(newCommitSha)))
        )
        patchRes.onFailure { authManager.handlePossibleUnauthorized(it) }
        patchRes.getOrThrow()

        GitHubCommitSummary(
            sha = newCommitSha,
            shortSha = newCommitSha.take(7),
            message = commitMessage.trim(),
            authorName = commitRes["author"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty(),
            authoredAtIso = commitRes["author"]?.jsonObject?.get("date")?.jsonPrimitive?.contentOrNull.orEmpty(),
            htmlUrl = commitRes["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
        )
    }

    /**
     * Pulls remote repository text files into an active ATON CODE project workspace via ProjectStorageOperations
     * and records baseline SHA metadata in `.aton-github-sync.json` for local diff detection & push.
     */
    suspend fun pullRepositorySnapshotToWorkspace(
        owner: String,
        repo: String,
        branch: String,
        storage: ProjectStorageOperations,
        maxFiles: Int = 60
    ): Result<GitHubWorkspaceSyncManifest> = runCatching {
        val commits = listCommits(owner, repo, branch, page = 1, perPage = 1).getOrThrow().items
        val headSha = commits.firstOrNull()?.sha.orEmpty()
        val tree = fileManager.getTree(owner, repo, branch, recursive = true).getOrThrow()
            .filter { it.type == "blob" && it.size <= GitHubFileManager.MAX_TEXT_PREVIEW_BYTES }
            .take(maxFiles)

        val synced = mutableListOf<GitHubWorkspaceSyncedFile>()
        for (entry in tree) {
            val read = fileManager.readFile(owner, repo, entry.path, branch).getOrNull() ?: continue
            if (read.isBinary || read.isTooLargeForPreview) continue
            storage.writeFile(entry.path, read.content).getOrThrow()
            synced += GitHubWorkspaceSyncedFile(
                path = entry.path,
                blobSha = sha256Hex(read.content),
                localLength = read.content.length
            )
        }

        val manifest = GitHubWorkspaceSyncManifest(
            owner = owner,
            repo = repo,
            branch = branch,
            commitSha = headSha,
            syncedAtMs = System.currentTimeMillis(),
            files = synced
        )
        storage.writeFile(SYNC_MANIFEST_FILE, apiClient.json.encodeToString(manifest)).getOrThrow()
        manifest
    }

    suspend fun inspectWorkspaceSyncStatus(storage: ProjectStorageOperations): Result<GitHubWorkspaceSyncStatus> = runCatching {
        val manifestResult = storage.readFile(SYNC_MANIFEST_FILE)
        if (manifestResult.isFailure) {
            return@runCatching GitHubWorkspaceSyncStatus(
                isSynced = false,
                summary = "Workspace is not yet synced with a GitHub repository snapshot (.aton-github-sync.json missing)."
            )
        }
        val manifest = apiClient.json.decodeFromString<GitHubWorkspaceSyncManifest>(manifestResult.getOrThrow().content)
        val baselineByPath = manifest.files.associateBy { it.path }
        val localFiles = collectLocalFiles(storage)
            .filterNot { it == SYNC_MANIFEST_FILE }
            .toSet()

        val modified = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        val added = mutableListOf<String>()

        for ((path, base) in baselineByPath) {
            if (path !in localFiles) {
                deleted += path
            } else {
                val read = storage.readFile(path).getOrNull()
                if (read != null && !read.isBinary && sha256Hex(read.content) != base.blobSha) {
                    modified += path
                }
            }
        }
        for (path in localFiles) {
            if (path !in baselineByPath) {
                added += path
            }
        }
        GitHubWorkspaceSyncStatus(
            isSynced = true,
            owner = manifest.owner,
            repo = manifest.repo,
            branch = manifest.branch,
            lastCommitSha = manifest.commitSha,
            modifiedPaths = modified.sorted(),
            addedPaths = added.sorted(),
            deletedPaths = deleted.sorted(),
            summary = "Synced ${manifest.owner}/${manifest.repo}@${manifest.branch}: ${modified.size} modified, ${added.size} added, ${deleted.size} deleted."
        )
    }

    suspend fun pushWorkspaceChangesToGitHub(
        storage: ProjectStorageOperations,
        commitMessage: String
    ): Result<GitHubCommitSummary> = runCatching {
        val manifestText = storage.readFile(SYNC_MANIFEST_FILE).getOrThrow().content
        val manifest = apiClient.json.decodeFromString<GitHubWorkspaceSyncManifest>(manifestText)
        val status = inspectWorkspaceSyncStatus(storage).getOrThrow()
        val inputChanges = mutableListOf<GitHubCommitInputFile>()

        for (path in status.modifiedPaths + status.addedPaths) {
            val fileRes = storage.readFile(path).getOrThrow()
            require(!fileRes.isBinary) { "Binary file push from workspace is not supported via UTF-8 blob mode: $path" }
            inputChanges += GitHubCommitInputFile(path = path, content = fileRes.content, delete = false)
        }
        for (path in status.deletedPaths) {
            inputChanges += GitHubCommitInputFile(path = path, content = null, delete = true)
        }
        require(inputChanges.isNotEmpty()) { "No local workspace changes detected relative to .aton-github-sync.json." }

        val commit = commitAndPushMultiFile(
            owner = manifest.owner,
            repo = manifest.repo,
            branch = manifest.branch,
            commitMessage = commitMessage,
            changes = inputChanges
        ).getOrThrow()

        // Update local sync manifest after successful remote push
        val updatedEntries = mutableMapOf<String, GitHubWorkspaceSyncedFile>()
        manifest.files.filterNot { it.path in status.deletedPaths }.forEach { updatedEntries[it.path] = it }
        inputChanges.filterNot { it.delete }.forEach { change ->
            val content = change.content.orEmpty()
            updatedEntries[change.path] = GitHubWorkspaceSyncedFile(
                path = change.path,
                blobSha = sha256Hex(content),
                localLength = content.length
            )
        }
        val nextManifest = manifest.copy(
            commitSha = commit.sha,
            syncedAtMs = System.currentTimeMillis(),
            files = updatedEntries.values.sortedBy { it.path }
        )
        storage.writeFile(SYNC_MANIFEST_FILE, apiClient.json.encodeToString(nextManifest)).getOrThrow()
        commit
    }

    private suspend fun collectLocalFiles(storage: ProjectStorageOperations, dir: String = ""): List<String> {
        val nodes = storage.listFiles(dir).getOrElse { return emptyList() }
        val results = mutableListOf<String>()
        for (node in nodes) {
            if (node.name == ".git") continue
            if (node.isDirectory) {
                results += collectLocalFiles(storage, node.relativePath)
            } else {
                results += node.relativePath
            }
        }
        return results
    }

    private fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val SYNC_MANIFEST_FILE = ".aton-github-sync.json"

        fun parseCommitSummary(obj: JsonObject): GitHubCommitSummary {
            val sha = obj["sha"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val inner = obj["commit"]?.jsonObject
            val authorInner = inner?.get("author")?.jsonObject
            val authorOuter = obj["author"]?.jsonObject
            return GitHubCommitSummary(
                sha = sha,
                shortSha = sha.take(7),
                message = inner?.get("message")?.jsonPrimitive?.contentOrNull
                    ?: obj["message"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                authorName = authorInner?.get("name")?.jsonPrimitive?.contentOrNull
                    ?: authorOuter?.get("login")?.jsonPrimitive?.contentOrNull.orEmpty(),
                authorLogin = authorOuter?.get("login")?.jsonPrimitive?.contentOrNull.orEmpty(),
                authoredAtIso = authorInner?.get("date")?.jsonPrimitive?.contentOrNull.orEmpty(),
                htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
        }

        fun parseFileDiff(obj: JsonObject): GitHubCommitFileDiff = GitHubCommitFileDiff(
            filename = obj["filename"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            status = obj["status"]?.jsonPrimitive?.contentOrNull ?: "modified",
            additions = obj["additions"]?.jsonPrimitive?.intOrNull ?: 0,
            deletions = obj["deletions"]?.jsonPrimitive?.intOrNull ?: 0,
            changes = obj["changes"]?.jsonPrimitive?.intOrNull ?: 0,
            patch = obj["patch"]?.jsonPrimitive?.contentOrNull.orEmpty()
        )
    }
}
