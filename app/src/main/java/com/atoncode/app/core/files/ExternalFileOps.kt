package com.atoncode.app.core.files

import java.io.File
import java.nio.file.Files

/**
 * Direct device file operations for paths that live outside the active project folder.
 *
 * These helpers deliberately bypass [ProjectStorageOperations] because a project storage backend
 * is confined to its own root (a local project directory or a SAF tree). They are only reachable
 * after the agent permission layer has explicitly approved an external file operation, and they
 * never overwrite an existing entry unless the caller asks for it.
 *
 * Pure JVM code (no Android APIs) so it can be unit tested with `:app:testDebugUnitTest`.
 */
object ExternalFileOps {

    const val MAX_ENTRIES = 50_000

    data class Outcome(
        val sourceAbsolutePath: String,
        val destinationAbsolutePath: String,
        val isDirectory: Boolean,
        val entriesAffected: Int
    )

    data class StatInfo(
        val absolutePath: String,
        val isDirectory: Boolean,
        val sizeBytes: Long,
        val lastModified: Long,
        val canRead: Boolean,
        val canWrite: Boolean,
        val childCount: Int
    )

    /** Returns a usable [File] for an absolute device path, or null for blank / content:// input. */
    fun toDeviceFile(rawPath: String?): File? {
        val trimmed = rawPath?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        if (ProjectPathResolver.isContentUri(trimmed)) return null
        return runCatching { File(trimmed) }.getOrNull()
    }

    /** Reports metadata for a device path without modifying anything. */
    fun stat(file: File): Result<StatInfo> = runCatching {
        require(file.exists()) { "Cannot stat '${file.absolutePath}': not found." }
        val isDir = file.isDirectory
        val children = if (isDir) file.listFiles()?.size ?: 0 else 0
        StatInfo(
            absolutePath = file.absolutePath,
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else file.length(),
            lastModified = file.lastModified(),
            canRead = file.canRead(),
            canWrite = file.canWrite(),
            childCount = children
        )
    }

    fun copy(source: File, destination: File, overwrite: Boolean): Result<Outcome> = runCatching {
        require(source.exists()) { "Cannot copy '${source.absolutePath}': not found." }
        val target = resolveDestination(source, destination)
        if (target.absolutePath == source.absolutePath) {
            return@runCatching Outcome(source.absolutePath, target.absolutePath, source.isDirectory, 0)
        }
        require(!(source.isDirectory && isSelfOrDescendant(source, target))) {
            "Cannot copy a folder into itself ('${source.absolutePath}' -> '${target.absolutePath}')."
        }
        if (target.exists() && !overwrite) throw IllegalStateException(duplicateMessage(target))
        val affected = replaceWithBackup(target) { copyRecursive(source, target) }
        Outcome(source.absolutePath, target.absolutePath, source.isDirectory, affected)
    }

    fun move(source: File, destination: File, overwrite: Boolean): Result<Outcome> = runCatching {
        require(source.exists()) { "Cannot move '${source.absolutePath}': not found." }
        val sourceWasDirectory = source.isDirectory
        val target = resolveDestination(source, destination)
        if (target.absolutePath == source.absolutePath) {
            return@runCatching Outcome(source.absolutePath, target.absolutePath, sourceWasDirectory, 0)
        }
        require(!(sourceWasDirectory && isSelfOrDescendant(source, target))) {
            "Cannot move a folder into itself ('${source.absolutePath}' -> '${target.absolutePath}')."
        }
        if (target.exists() && !overwrite) throw IllegalStateException(duplicateMessage(target))
        target.parentFile?.mkdirs()
        val affected = replaceWithBackup(target) {
            val moved = source.renameTo(target)
            if (moved) {
                if (sourceWasDirectory) countEntries(target) else 1
            } else {
                val copied = copyRecursive(source, target)
                if (!source.deleteRecursively()) {
                    runCatching { target.deleteRecursively() }
                    throw IllegalStateException(
                        "Copied '${source.absolutePath}' to '${target.absolutePath}' but could not remove the original."
                    )
                }
                copied
            }
        }
        Outcome(source.absolutePath, target.absolutePath, sourceWasDirectory, affected)
    }

    private inline fun replaceWithBackup(target: File, action: () -> Int): Int {
        val backup = if (target.exists()) moveToBackup(target) else null
        return try {
            val result = action()
            backup?.deleteRecursively()
            result
        } catch (err: Throwable) {
            if (target.exists()) runCatching { target.deleteRecursively() }
            if (backup != null && backup.exists() && !target.exists()) {
                runCatching { backup.renameTo(target) }
            }
            throw err
        }
    }

    private fun moveToBackup(target: File): File? {
        val parent = target.parentFile ?: return null
        val backup = File(parent, ".${target.name}.aton_backup_${System.nanoTime()}")
        if (target.renameTo(backup)) return backup
        require(target.deleteRecursively()) {
            "Cannot replace '${target.absolutePath}': permission denied."
        }
        return null
    }

    private fun duplicateMessage(target: File): String =
        "'${target.absolutePath}' already exists. Nothing was overwritten; pass overwrite=true to replace it or choose another destination name."

    private fun resolveDestination(source: File, destination: File): File {
        val intoExistingFolder = destination.exists() &&
            destination.isDirectory &&
            destination.absolutePath != source.absolutePath
        return if (intoExistingFolder) File(destination, source.name) else destination
    }

    private fun isSelfOrDescendant(source: File, destination: File): Boolean {
        val src = source.absolutePath.trimEnd('/')
        val dst = destination.absolutePath.trimEnd('/')
        return dst == src || dst.startsWith("$src/")
    }

    private fun copyRecursive(source: File, target: File): Int {
        if (!source.isDirectory) {
            target.parentFile?.mkdirs()
            source.inputStream().use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            return 1
        }
        if (!target.exists() && !target.mkdirs()) {
            throw SecurityException("Cannot create folder '${target.absolutePath}': permission denied.")
        }
        var count = 0
        val queue = ArrayDeque<Pair<File, File>>()
        queue.add(source to target)
        while (queue.isNotEmpty()) {
            if (count > MAX_ENTRIES) throw IllegalStateException("Copy exceeded $MAX_ENTRIES entries; aborting.")
            val (srcDir, dstDir) = queue.removeFirst()
            dstDir.mkdirs()
            for (child in srcDir.listFiles().orEmpty()) {
                if (Files.isSymbolicLink(child.toPath())) continue
                val childTarget = File(dstDir, child.name)
                if (child.isDirectory) {
                    queue.add(child to childTarget)
                } else {
                    childTarget.parentFile?.mkdirs()
                    child.inputStream().use { input ->
                        childTarget.outputStream().use { output -> input.copyTo(output) }
                    }
                }
                count++
            }
        }
        return count
    }

    private fun countEntries(dir: File): Int {
        var count = 0
        val queue = ArrayDeque<File>()
        queue.add(dir)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            for (child in current.listFiles().orEmpty()) {
                count++
                if (child.isDirectory) queue.add(child)
            }
        }
        return count
    }
}
