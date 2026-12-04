package com.atoncode.app.feature.editor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

@Serializable
data class EditorRecoveryDraft(
    val projectId: String,
    val relativePath: String,
    val content: String,
    val cursorIndex: Int = 0,
    val savedAtMs: Long = System.currentTimeMillis()
)

/**
 * Persists unsaved editor tab text under app cache using atomic temp-file + rename
 * so process death does not lose in-progress edits.
 */
class EditorRecoveryStore(private val recoveryRootDir: File) {

    private val json = Json { ignoreUnknownKeys = true }

    private fun draftFileFor(projectId: String, relativePath: String): File {
        val projectKey = sha256Short(projectId.ifBlank { "default" })
        val fileKey = sha256Short(relativePath.trim('/'))
        val projectDir = File(recoveryRootDir, projectKey)
        return File(projectDir, "$fileKey.json")
    }

    suspend fun saveDraft(
        projectId: String,
        relativePath: String,
        content: String,
        cursorIndex: Int = 0
    ) = withContext(Dispatchers.IO) {
        if (projectId.isBlank() || relativePath.isBlank()) return@withContext
        val target = draftFileFor(projectId, relativePath)
        val parent = target.parentFile ?: return@withContext
        if (!parent.exists()) parent.mkdirs()

        val payload = json.encodeToString(
            EditorRecoveryDraft(
                projectId = projectId,
                relativePath = relativePath.trim('/'),
                content = content,
                cursorIndex = cursorIndex,
                savedAtMs = System.currentTimeMillis()
            )
        )
        val tmp = File.createTempFile(".rec_tmp_", ".tmp", parent)
        try {
            FileOutputStream(tmp).use { out ->
                out.write(payload.toByteArray(StandardCharsets.UTF_8))
                out.fd.sync()
            }
            try {
                Files.move(
                    tmp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: Exception) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    suspend fun loadDraft(projectId: String, relativePath: String): EditorRecoveryDraft? =
        withContext(Dispatchers.IO) {
            if (projectId.isBlank() || relativePath.isBlank()) return@withContext null
            val target = draftFileFor(projectId, relativePath)
            if (!target.exists() || !target.isFile) return@withContext null
            runCatching {
                val raw = target.readText(StandardCharsets.UTF_8)
                val decoded = json.decodeFromString<EditorRecoveryDraft>(raw)
                decoded.takeIf { it.relativePath == relativePath.trim('/') }
            }.getOrNull()
        }

    suspend fun clearDraft(projectId: String, relativePath: String) = withContext(Dispatchers.IO) {
        if (projectId.isBlank() || relativePath.isBlank()) return@withContext
        val target = draftFileFor(projectId, relativePath)
        if (target.exists()) {
            target.delete()
        }
    }

    suspend fun clearProjectDrafts(projectId: String) = withContext(Dispatchers.IO) {
        if (projectId.isBlank()) return@withContext
        val projectDir = File(recoveryRootDir, sha256Short(projectId))
        if (projectDir.exists()) {
            projectDir.deleteRecursively()
        }
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.take(16).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }
}
