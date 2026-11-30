package com.atoncode.app.core.agent

import com.atoncode.app.core.database.FileChangeEntity
import com.atoncode.app.core.files.PathSanitizer
import com.atoncode.app.core.files.ProjectStorageOperations

sealed interface UndoResult {
    data class Success(val changeId: String, val filePath: String, val message: String) : UndoResult
    data class Conflict(val changeId: String, val filePath: String, val reason: String) : UndoResult
    data class Failure(val changeId: String, val filePath: String, val reason: String) : UndoResult
}

data class RollbackReport(
    val taskId: String,
    val totalAttempted: Int,
    val succeededCount: Int,
    val conflictCount: Int,
    val failedCount: Int,
    val results: List<UndoResult>
) {
    val isFullyReverted: Boolean
        get() = totalAttempted > 0 && succeededCount == totalAttempted && conflictCount == 0 && failedCount == 0
}

/**
 * Safe, verified undo and task-level rollback engine backed by persisted FileChangeEntity snapshots
 * and SHA-256 content hashes to avoid overwriting external user edits without conflict detection.
 */
class AgentUndoManager(
    private val store: AgentStore
) {
    suspend fun undoLastForSession(
        sessionId: String,
        storage: ProjectStorageOperations
    ): UndoResult {
        val latest = store.getLatestActiveFileChangeForSession(sessionId)
            ?: return UndoResult.Failure("", "", "No active file changes available to undo in this session.")
        return undoChange(latest.id, storage)
    }

    suspend fun undoChange(
        changeId: String,
        storage: ProjectStorageOperations,
        forceOnConflict: Boolean = false
    ): UndoResult {
        val change = store.getFileChangeById(changeId)
            ?: return UndoResult.Failure(changeId, "", "File change record not found.")
        if (change.isUndone) {
            return UndoResult.Failure(changeId, change.filePath, "This change has already been undone.")
        }

        return when (change.operationType) {
            "CREATE" -> undoCreate(change, storage, forceOnConflict)
            "EDIT" -> undoEdit(change, storage, forceOnConflict)
            "DELETE" -> undoDelete(change, storage, forceOnConflict)
            "RENAME" -> undoRename(change, storage)
            else -> UndoResult.Failure(change.id, change.filePath, "Unsupported change operation: ${change.operationType}")
        }
    }

    suspend fun rollbackTask(
        taskId: String,
        storage: ProjectStorageOperations,
        forceOnConflict: Boolean = false
    ): RollbackReport {
        // Store query returns DESC by createdAt (reverse chronological order)
        val activeChanges = store.getActiveFileChangesForTask(taskId)
        if (activeChanges.isEmpty()) {
            return RollbackReport(
                taskId = taskId,
                totalAttempted = 0,
                succeededCount = 0,
                conflictCount = 0,
                failedCount = 0,
                results = emptyList()
            )
        }

        val results = mutableListOf<UndoResult>()
        var succeeded = 0
        var conflicts = 0
        var failed = 0

        for (change in activeChanges) {
            when (val res = undoChange(change.id, storage, forceOnConflict)) {
                is UndoResult.Success -> {
                    succeeded++
                    results.add(res)
                }
                is UndoResult.Conflict -> {
                    conflicts++
                    results.add(res)
                }
                is UndoResult.Failure -> {
                    failed++
                    results.add(res)
                }
            }
        }

        return RollbackReport(
            taskId = taskId,
            totalAttempted = activeChanges.size,
            succeededCount = succeeded,
            conflictCount = conflicts,
            failedCount = failed,
            results = results
        )
    }

    private suspend fun undoCreate(
        change: FileChangeEntity,
        storage: ProjectStorageOperations,
        forceOnConflict: Boolean
    ): UndoResult {
        val info = storage.getFileInfo(change.filePath).getOrNull()
            ?: run {
                // Already deleted outside agent; verify absent and mark undone cleanly
                store.setFileChangeUndone(change.id, true)
                return UndoResult.Success(change.id, change.filePath, "Created file '${change.filePath}' was already absent; marked undone.")
            }

        if (!info.isDirectory && !forceOnConflict && change.newHash != null) {
            val currentRead = storage.readFile(change.filePath).getOrNull()
            val currentHash = currentRead?.takeIf { !it.isBinary && !it.isTooLarge }?.content?.let(DiffEngine::sha256Hex)
            if (currentHash != null && currentHash != change.newHash) {
                return UndoResult.Conflict(
                    changeId = change.id,
                    filePath = change.filePath,
                    reason = "File '${change.filePath}' was modified externally after agent creation. Undo stopped to avoid discarding external changes."
                )
            }
        }

        storage.deleteFile(change.filePath).getOrElse { err ->
            return UndoResult.Failure(change.id, change.filePath, "Failed to delete '${change.filePath}': ${err.message}")
        }

        // Verify deletion
        if (storage.getFileInfo(change.filePath).isSuccess) {
            return UndoResult.Failure(change.id, change.filePath, "Verification failed: '${change.filePath}' still exists after undo.")
        }

        store.setFileChangeUndone(change.id, true)
        return UndoResult.Success(change.id, change.filePath, "Removed created entry '${change.filePath}'.")
    }

    private suspend fun undoEdit(
        change: FileChangeEntity,
        storage: ProjectStorageOperations,
        forceOnConflict: Boolean
    ): UndoResult {
        val previous = change.previousContent
            ?: return UndoResult.Failure(change.id, change.filePath, "Original snapshot content is missing for '${change.filePath}'.")

        val currentRead = storage.readFile(change.filePath).getOrElse { err ->
            return UndoResult.Failure(change.id, change.filePath, "Cannot read '${change.filePath}' to verify state: ${err.message}")
        }
        if (currentRead.isBinary || currentRead.isTooLarge) {
            return UndoResult.Failure(change.id, change.filePath, "Cannot safely undo binary or oversized file '${change.filePath}'.")
        }

        val currentHash = DiffEngine.sha256Hex(currentRead.content)
        if (!forceOnConflict && change.newHash != null && currentHash != change.newHash) {
            return UndoResult.Conflict(
                changeId = change.id,
                filePath = change.filePath,
                reason = "File '${change.filePath}' was modified externally since this agent edit. Undo aborted to preserve newer changes."
            )
        }

        storage.writeFile(change.filePath, previous).getOrElse { err ->
            return UndoResult.Failure(change.id, change.filePath, "Failed restoring '${change.filePath}': ${err.message}")
        }

        // Verify restored hash
        val verifiedRead = storage.readFile(change.filePath).getOrNull()
        val expectedHash = change.previousHash ?: DiffEngine.sha256Hex(previous)
        val actualHash = verifiedRead?.content?.let(DiffEngine::sha256Hex)
        if (actualHash != expectedHash) {
            return UndoResult.Failure(change.id, change.filePath, "Post-undo verification failed for '${change.filePath}'.")
        }

        store.setFileChangeUndone(change.id, true)
        return UndoResult.Success(change.id, change.filePath, "Restored '${change.filePath}' to previous snapshot.")
    }

    private suspend fun undoDelete(
        change: FileChangeEntity,
        storage: ProjectStorageOperations,
        forceOnConflict: Boolean
    ): UndoResult {
        val previous = change.previousContent
            ?: return UndoResult.Failure(change.id, change.filePath, "Deleted file '${change.filePath}' has no text snapshot to restore.")

        val alreadyExists = storage.getFileInfo(change.filePath).isSuccess
        if (alreadyExists && !forceOnConflict) {
            return UndoResult.Conflict(
                changeId = change.id,
                filePath = change.filePath,
                reason = "A new file already exists at '${change.filePath}'. Restore aborted to prevent overwriting."
            )
        }

        if (alreadyExists) {
            storage.writeFile(change.filePath, previous)
        } else {
            storage.createFile(change.filePath, previous)
        }.getOrElse { err ->
            return UndoResult.Failure(change.id, change.filePath, "Failed restoring '${change.filePath}': ${err.message}")
        }

        val verified = storage.readFile(change.filePath).getOrNull()
        val expectedHash = change.previousHash ?: DiffEngine.sha256Hex(previous)
        if (verified?.content?.let(DiffEngine::sha256Hex) != expectedHash) {
            return UndoResult.Failure(change.id, change.filePath, "Post-restore verification failed for '${change.filePath}'.")
        }

        store.setFileChangeUndone(change.id, true)
        return UndoResult.Success(change.id, change.filePath, "Restored deleted file '${change.filePath}'.")
    }

    private suspend fun undoRename(
        change: FileChangeEntity,
        storage: ProjectStorageOperations
    ): UndoResult {
        val destRel = change.newFilePath
            ?: return UndoResult.Failure(change.id, change.filePath, "Target path missing for rename rollback.")
        val origName = PathSanitizer.sanitizeRelativePath(change.filePath)?.lastOrNull()
            ?: return UndoResult.Failure(change.id, change.filePath, "Invalid original filename for rename rollback.")

        if (storage.getFileInfo(change.filePath).isSuccess) {
            return UndoResult.Conflict(
                changeId = change.id,
                filePath = destRel,
                reason = "Original path '${change.filePath}' is already occupied; cannot reverse rename."
            )
        }
        if (storage.getFileInfo(destRel).isFailure) {
            return UndoResult.Failure(change.id, destRel, "Renamed file '$destRel' no longer exists.")
        }

        storage.renameFile(destRel, origName).getOrElse { err ->
            return UndoResult.Failure(change.id, destRel, "Failed reversing rename: ${err.message}")
        }

        if (storage.getFileInfo(change.filePath).isFailure) {
            return UndoResult.Failure(change.id, change.filePath, "Verification failed: '${change.filePath}' not found after undo.")
        }

        store.setFileChangeUndone(change.id, true)
        return UndoResult.Success(change.id, change.filePath, "Renamed '$destRel' back to '${change.filePath}'.")
    }
}
