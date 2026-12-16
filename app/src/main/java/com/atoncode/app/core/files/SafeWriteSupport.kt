package com.atoncode.app.core.files

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * STEP 5e - safe write foundation shared by the local file store and the SAF backend.
 *
 * Local writes are crash-safe: new content goes to a temporary file in the SAME folder, is
 * fsynced, and then replaces the target with an atomic rename when the filesystem supports it.
 * If the disk fills up, the process dies or any step throws, the temporary file is removed and
 * the original file stays intact. Before every overwrite one safety backup of the old content
 * goes into the trash area, where [TrashPolicy] sweeps it by TTL (7 days) and the 50 MB cap.
 *
 * SAF documents cannot be renamed atomically (a document URI has no sibling rename primitive),
 * so [SafProjectStorageBackend] documents and handles that limit separately.
 */
object SafeWriteSupport {

    const val TEMP_PREFIX = ".aton_tmp_"
    const val TEMP_SUFFIX = ".tmp"
    const val BACKUP_ENTRY_PREFIX = "write_backup_"

    /** Snapshot of the on-disk state used for the concurrent-edit check. */
    data class FileVersion(val exists: Boolean, val sizeBytes: Long, val lastModifiedMs: Long)

    /** Injectable hooks so unit tests can simulate disk-full and mid-write failures. */
    class Hooks(
        val writeTemp: (File, ByteArray) -> Unit = { temp, bytes ->
            FileOutputStream(temp).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
        },
        val beforeCommit: (File, File) -> Unit = { _, _ -> }
    )

    data class WriteOutcome(val usedAtomicRename: Boolean, val backupFile: File?)

    fun versionOf(target: File): FileVersion =
        if (target.exists()) FileVersion(true, target.length(), target.lastModified()) else FileVersion(false, 0L, 0L)

    fun writeAtomically(
        target: File,
        bytes: ByteArray,
        trashRootDir: File? = null,
        relativePathForBackup: String = target.name,
        expectedLastModifiedMs: Long? = null,
        hooks: Hooks = Hooks(),
        nowMs: Long = System.currentTimeMillis()
    ): Result<WriteOutcome> {
        val parent = target.parentFile
            ?: return Result.failure(IOException("Cannot write '${target.absolutePath}': missing parent folder."))
        if (target.exists() && target.isDirectory) {
            return Result.failure(IOException("Cannot write '${target.absolutePath}': is a directory."))
        }
        if (target.exists() && !target.canWrite()) {
            return Result.failure(SecurityException("Cannot write '${target.absolutePath}': permission denied."))
        }
        if (!parent.exists() && !parent.mkdirs() && !parent.exists()) {
            return Result.failure(SecurityException("Cannot create parent folder '${parent.absolutePath}': permission denied."))
        }
        if (expectedLastModifiedMs != null && !stillMatchesExpected(target, expectedLastModifiedMs)) {
            return Result.failure(concurrentEditError(target))
        }

        val backupFile = backupFileContent(target, trashRootDir, relativePathForBackup, nowMs).getOrElse { err ->
            return Result.failure(
                friendlyWriteError(err, target, "Could not create the safety backup, so the write was cancelled")
            )
        }

        val tempFile = try {
            File.createTempFile(TEMP_PREFIX, TEMP_SUFFIX, parent)
        } catch (e: Exception) {
            return Result.failure(
                friendlyWriteError(e, target, "Could not create a temporary file in the same folder, so the write was cancelled")
            )
        }

        try {
            hooks.writeTemp(tempFile, bytes)
            if (expectedLastModifiedMs != null && !stillMatchesExpected(target, expectedLastModifiedMs)) {
                return Result.failure(concurrentEditError(target))
            }
            hooks.beforeCommit(tempFile, target)
            if (expectedLastModifiedMs != null && !stillMatchesExpected(target, expectedLastModifiedMs)) {
                return Result.failure(concurrentEditError(target))
            }
            var usedAtomic = true
            try {
                Files.move(
                    tempFile.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (e: AtomicMoveNotSupportedException) {
                usedAtomic = false
                Files.move(tempFile.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (e: UnsupportedOperationException) {
                usedAtomic = false
                Files.move(tempFile.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            return Result.success(WriteOutcome(usedAtomic, backupFile))
        } catch (e: Exception) {
            return Result.failure(friendlyWriteError(e, target, "Write failed and the temporary file was removed"))
        } finally {
            runCatching { if (tempFile.exists()) tempFile.delete() }
        }
    }

    private fun stillMatchesExpected(target: File, expectedLastModifiedMs: Long): Boolean =
        target.exists() && !target.isDirectory && target.lastModified() == expectedLastModifiedMs

    fun concurrentEditError(target: File): IOException =
        IOException(
            "File '${target.absolutePath}' changed on disk since it was read: nothing was written and the newer content is kept. " +
                "Re-read the file, then retry the edit."
        )

    /** One TTL-managed safety backup of [target]'s current bytes, or null when there is nothing to back up. */
    fun backupFileContent(
        target: File,
        trashRootDir: File?,
        relativePathForBackup: String,
        nowMs: Long = System.currentTimeMillis()
    ): Result<File?> {
        if (trashRootDir == null || !target.exists() || !target.isFile) return Result.success(null)
        return runCatching {
            backupEntry(trashRootDir, relativePathForBackup, nowMs) { dest ->
                target.inputStream().use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
    }

    /** Same backup for callers that already hold the previous bytes (the SAF backend). */
    fun backupBytes(
        bytes: ByteArray,
        trashRootDir: File?,
        relativePathForBackup: String,
        nowMs: Long = System.currentTimeMillis()
    ): Result<File?> {
        if (trashRootDir == null) return Result.success(null)
        return runCatching {
            backupEntry(trashRootDir, relativePathForBackup, nowMs) { dest -> dest.writeBytes(bytes) }
        }
    }

    private fun backupEntry(
        trashRootDir: File,
        relativePathForBackup: String,
        nowMs: Long,
        writeBody: (File) -> Unit
    ): File {
        sweepExpired(trashRootDir, nowMs)
        if (!trashRootDir.exists() && !trashRootDir.mkdirs() && !trashRootDir.exists()) {
            throw IOException("backup folder '${trashRootDir.absolutePath}' could not be created")
        }
        val entryDir = File(trashRootDir, BACKUP_ENTRY_PREFIX + UUID.randomUUID().toString())
        if (!entryDir.mkdirs()) throw IOException("backup folder '${entryDir.absolutePath}' could not be created")
        try {
            val segments = PathSanitizer.sanitizeRelativePath(relativePathForBackup)
                ?.takeIf { it.isNotEmpty() } ?: listOf("file")
            val dest = segments.fold(entryDir) { acc, seg -> File(acc, seg) }
            dest.parentFile?.mkdirs()
            writeBody(dest)
            entryDir.setLastModified(nowMs)
            return dest
        } catch (e: Exception) {
            runCatching { entryDir.deleteRecursively() }
            throw e
        }
    }

    /** Sweeps trash entries with the shared [TrashPolicy] (7 days TTL and 50 MB cap). */
    fun sweepExpired(
        trashRootDir: File,
        nowMs: Long = System.currentTimeMillis(),
        maxAgeMs: Long = TrashPolicy.DEFAULT_MAX_AGE_MS,
        maxTotalBytes: Long = TrashPolicy.DEFAULT_MAX_TOTAL_BYTES
    ): TrashPolicy.SweepPlan {
        if (!trashRootDir.exists()) return TrashPolicy.SweepPlan(emptyList(), emptyList(), 0L, 0L)
        val plan = TrashPolicy.planSweep(
            entries = trashRootDir.listFiles().orEmpty().toList(),
            nowMs = nowMs,
            maxAgeMs = maxAgeMs,
            maxTotalBytes = maxTotalBytes
        )
        plan.deletable.forEach { runCatching { it.deleteRecursively() } }
        return plan
    }

    fun isDiskFull(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 6) {
            val msg = (current.message ?: "").lowercase()
            if (msg.contains("enospc") || msg.contains("no space left") ||
                msg.contains("disk full") || msg.contains("not enough space")
            ) {
                return true
            }
            val next = current.cause
            current = if (next === current) null else next
            depth++
        }
        return false
    }

    /** Turns raw IO failures into honest, actionable messages for the AI and the user. */
    fun friendlyWriteError(error: Throwable, target: File, context: String): Throwable {
        val detail = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
        return when {
            isDiskFull(error) -> IOException(
                "Disk full while writing '${target.absolutePath}': $context. The original file is untouched. " +
                    "Free up space and retry. ($detail)",
                error
            )
            error is SecurityException -> SecurityException("$context for '${target.absolutePath}': $detail")
            else -> IOException("$context for '${target.absolutePath}': $detail", error)
        }
    }
}
