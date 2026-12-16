package com.atoncode.app.core.files

import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileSortOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

enum class NewFileTemplate(
    val label: String,
    val suggestedName: String
) {
    EMPTY("Empty file", "untitled.txt"),
    HTML("HTML5 page", "index.html"),
    CSS("Stylesheet", "style.css"),
    JAVASCRIPT("JavaScript", "app.js"),
    KOTLIN_CLASS("Kotlin class", "NewClass.kt"),
    PYTHON_SCRIPT("Python script", "main.py"),
    MARKDOWN("Markdown", "README.md"),
    JSON("JSON", "config.json"),
    GITIGNORE(".gitignore", ".gitignore");

    fun renderContent(fileName: String): String {
        val stem = fileName.substringBeforeLast('.').ifBlank { "NewClass" }
        val cleanClass = stem.replace(Regex("[^A-Za-z0-9_]"), "").let {
            if (it.isEmpty() || it.first().isDigit()) "Class$it" else it
        }
        return when (this) {
            EMPTY -> ""
            HTML -> """
                |<!DOCTYPE html>
                |<html lang="en">
                |<head>
                |  <meta charset="UTF-8" />
                |  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                |  <title>$stem</title>
                |</head>
                |<body>
                |  <h1>$stem</h1>
                |</body>
                |</html>
                |""".trimMargin()
            CSS -> """
                |:root {
                |  --bg: #0f1419;
                |  --fg: #e6edf3;
                |}
                |
                |body {
                |  margin: 0;
                |  font-family: system-ui, -apple-system, sans-serif;
                |  background: var(--bg);
                |  color: var(--fg);
                |}
                |""".trimMargin()
            JAVASCRIPT -> """
                |'use strict';
                |
                |function main() {
                |  console.log('Running $fileName');
                |}
                |
                |main();
                |""".trimMargin()
            KOTLIN_CLASS -> """
                |class $cleanClass {
                |    fun run() {
                |        println("$cleanClass")
                |    }
                |}
                |""".trimMargin()
            PYTHON_SCRIPT -> """
                |#!/usr/bin/env python3
                |
                |
                |def main() -> None:
                |    print("Hello from $fileName")
                |
                |
                |if __name__ == "__main__":
                |    main()
                |""".trimMargin()
            MARKDOWN -> """
                |# $stem
                |
                |Notes and documentation for this module.
                |""".trimMargin()
            JSON -> """
                |{
                |  "name": "$stem",
                |  "version": "1.0.0"
                |}
                |""".trimMargin()
            GITIGNORE -> """
                |.gradle/
                |build/
                |.idea/
                |node_modules/
                |__pycache__/
                |*.log
                |.env
                |.DS_Store
                |""".trimMargin()
        }
    }
}

enum class ConflictResolution {
    REPLACE,
    KEEP_BOTH,
    SKIP
}

data class FileOpProgress(
    val processed: Int,
    val total: Int,
    val currentItem: String
)

data class FileOpBatchResult(
    val succeededPaths: List<String> = emptyList(),
    val movedMappings: List<Pair<String, String>> = emptyList(),
    val skippedPaths: List<String> = emptyList(),
    val failedItems: List<Pair<String, String>> = emptyList(),
    val wasCancelled: Boolean = false
) {
    val summaryMessage: String
        get() = buildString {
            if (wasCancelled) append("Cancelled · ")
            append("${succeededPaths.size} succeeded")
            if (skippedPaths.isNotEmpty()) append(", ${skippedPaths.size} skipped")
            if (failedItems.isNotEmpty()) append(", ${failedItems.size} failed")
        }
}

data class EntryPropertiesSummary(
    val node: FileNode,
    val absolutePath: String,
    val totalSizeBytes: Long,
    val fileCount: Int,
    val folderCount: Int
)

data class TrashEntryMetadata(
    val trashId: String,
    val trashDir: File,
    val originalRelativePaths: List<String>,
    val createdAtMs: Long = System.currentTimeMillis()
)

sealed interface UndoableFileAction {
    val label: String

    data class DeleteTrash(
        override val label: String,
        val metadata: TrashEntryMetadata
    ) : UndoableFileAction

    data class RenameEntry(
        override val label: String,
        val currentRelativePath: String,
        val originalName: String
    ) : UndoableFileAction

    data class MoveEntries(
        override val label: String,
        val movedPairs: List<Pair<String, String>> // newPath -> originalParentDir
    ) : UndoableFileAction
}

object ProjectFileOpsEngine {

    private val INVALID_ENTRY_CHARS = Regex("[/\\\\:*?\"<>|\\u0000]")

    fun validateEntryName(
        rawName: String,
        existingSiblingNames: Set<String> = emptySet(),
        currentName: String? = null
    ): String? {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return "Name cannot be empty."
        if (trimmed == "." || trimmed == "..") return "Name cannot be '.' or '..'."
        if (INVALID_ENTRY_CHARS.containsMatchIn(trimmed)) {
            return "Name cannot contain / \\ : * ? \" < > | characters."
        }
        if (trimmed != currentName && existingSiblingNames.any { it.equals(trimmed, ignoreCase = false) }) {
            return "'$trimmed' already exists in this folder."
        }
        return null
    }

    fun resolveCopyConflictName(originalName: String, existingSiblingNames: Set<String>): String {
        val dotIndex = originalName.lastIndexOf('.')
        val hasExtension = dotIndex > 0 && dotIndex < originalName.lastIndex
        val stem = if (hasExtension) originalName.substring(0, dotIndex) else originalName
        val ext = if (hasExtension) originalName.substring(dotIndex) else ""

        val firstCandidate = "$stem-copy$ext"
        if (firstCandidate !in existingSiblingNames) return firstCandidate
        var counter = 2
        while (counter < 10_000) {
            val next = "$stem-copy-$counter$ext"
            if (next !in existingSiblingNames) return next
            counter++
        }
        return "$stem-${UUID.randomUUID().toString().take(6)}$ext"
    }

    fun isSelfOrDescendant(sourceDirRel: String, targetDirRel: String): Boolean {
        val cleanSrc = sourceDirRel.trim('/')
        val cleanTarget = targetDirRel.trim('/')
        if (cleanSrc.isEmpty()) return true
        return cleanTarget == cleanSrc || cleanTarget.startsWith("$cleanSrc/")
    }

    fun resolveAbsolutePath(projectRootPath: String?, relativePath: String): String {
        val cleanRoot = projectRootPath?.let { ProjectPathResolver.resolveAbsolutePath(it) ?: it }.orEmpty()
        val cleanRel = relativePath.trim('/')
        return when {
            cleanRoot.isBlank() -> cleanRel
            cleanRel.isBlank() -> cleanRoot
            else -> "${cleanRoot.trimEnd('/')}/$cleanRel"
        }
    }

    suspend fun collectEntryProperties(
        storage: ProjectStorageOperations,
        node: FileNode,
        projectRootPath: String?
    ): EntryPropertiesSummary = withContext(Dispatchers.IO) {
        val absPath = resolveAbsolutePath(projectRootPath, node.relativePath)
        if (!node.isDirectory) {
            return@withContext EntryPropertiesSummary(
                node = node,
                absolutePath = absPath,
                totalSizeBytes = node.sizeBytes,
                fileCount = 1,
                folderCount = 0
            )
        }
        var totalSize = 0L
        var files = 0
        var folders = 0
        val queue = ArrayDeque<String>()
        queue.add(node.relativePath)
        while (queue.isNotEmpty()) {
            coroutineContext.ensureActive()
            val dir = queue.removeFirst()
            val children = storage.listFiles(dir, FileSortOrder.NAME_ASC).getOrNull().orEmpty()
            for (child in children) {
                if (child.isDirectory) {
                    folders++
                    if (files + folders < 25_000) {
                        queue.add(child.relativePath)
                    }
                } else {
                    files++
                    totalSize += child.sizeBytes
                }
            }
        }
        EntryPropertiesSummary(
            node = node,
            absolutePath = absPath,
            totalSizeBytes = totalSize,
            fileCount = files,
            folderCount = folders
        )
    }

    suspend fun copyOrMoveEntries(
        storage: ProjectStorageOperations,
        sourcePaths: List<String>,
        destDirRelPath: String,
        isMove: Boolean,
        conflictResolver: suspend (sourceNode: FileNode, destName: String) -> ConflictResolution,
        onProgress: (FileOpProgress) -> Unit = {}
    ): FileOpBatchResult = withContext(Dispatchers.IO) {
        val cleanDestDir = destDirRelPath.trim('/')
        val succeeded = mutableListOf<String>()
        val movedMappings = mutableListOf<Pair<String, String>>()
        val skipped = mutableListOf<String>()
        val failed = mutableListOf<Pair<String, String>>()
        val existingInDest = storage.listFiles(cleanDestDir, FileSortOrder.NAME_ASC)
            .getOrDefault(emptyList())
            .mapTo(mutableSetOf()) { it.name }

        val totalTop = sourcePaths.size.coerceAtLeast(1)
        var processed = 0

        try {
            for (rawSource in sourcePaths) {
                coroutineContext.ensureActive()
                val sourceRel = rawSource.trim('/')
                if (sourceRel.isEmpty()) {
                    skipped.add(sourceRel)
                    continue
                }
                val sourceInfo = storage.getFileInfo(sourceRel).getOrElse { err ->
                    failed.add(sourceRel to (err.message ?: "Source not found"))
                    processed++
                    continue
                }
                if (sourceInfo.isDirectory && isSelfOrDescendant(sourceRel, cleanDestDir)) {
                    failed.add(sourceRel to "Cannot ${if (isMove) "move" else "copy"} a folder into itself.")
                    processed++
                    continue
                }

                val currentParent = sourceRel.substringBeforeLast('/', "")
                if (isMove && currentParent == cleanDestDir) {
                    skipped.add(sourceRel)
                    processed++
                    continue
                }

                var targetName = sourceInfo.name
                if (targetName in existingInDest) {
                    when (conflictResolver(sourceInfo, targetName)) {
                        ConflictResolution.SKIP -> {
                            skipped.add(sourceRel)
                            processed++
                            continue
                        }
                        ConflictResolution.KEEP_BOTH -> {
                            targetName = resolveCopyConflictName(targetName, existingInDest)
                        }
                        ConflictResolution.REPLACE -> {
                            val conflictTargetRel = if (cleanDestDir.isEmpty()) targetName else "$cleanDestDir/$targetName"
                            if (conflictTargetRel != sourceRel) {
                                storage.deleteFile(conflictTargetRel).getOrElse { err ->
                                    failed.add(sourceRel to (err.message ?: "Failed to replace existing entry"))
                                    processed++
                                    continue
                                }
                            }
                        }
                    }
                }

                val destRel = if (cleanDestDir.isEmpty()) targetName else "$cleanDestDir/$targetName"
                onProgress(FileOpProgress(processed, totalTop, sourceInfo.name))

                val opResult = copyEntryRecursive(storage, sourceInfo, destRel) { currentName ->
                    onProgress(FileOpProgress(processed, totalTop, currentName))
                }
                opResult.fold(
                    onSuccess = {
                        existingInDest.add(targetName)
                        if (isMove) {
                            storage.deleteFile(sourceRel).fold(
                                onSuccess = {
                                    succeeded.add(destRel)
                                    movedMappings.add(destRel to currentParent)
                                },
                                onFailure = { err ->
                                    failed.add(sourceRel to "Copied to '$destRel', but failed removing original: ${err.message}")
                                }
                            )
                        } else {
                            succeeded.add(destRel)
                        }
                    },
                    onFailure = { err ->
                        failed.add(sourceRel to (err.message ?: "Operation failed"))
                    }
                )
                processed++
                onProgress(FileOpProgress(processed, totalTop, sourceInfo.name))
            }
            FileOpBatchResult(
                succeededPaths = succeeded,
                movedMappings = movedMappings,
                skippedPaths = skipped,
                failedItems = failed,
                wasCancelled = false
            )
        } catch (ce: CancellationException) {
            FileOpBatchResult(
                succeededPaths = succeeded,
                movedMappings = movedMappings,
                skippedPaths = skipped,
                failedItems = failed,
                wasCancelled = true
            )
        }
    }

    /**
     * Copy or move a single file or folder to an arbitrary project-relative destination path
     * (the destination name may differ from the source name). Never overwrites: an existing
     * destination path fails with a clear message before anything is written.
     */
    suspend fun transferEntry(
        storage: ProjectStorageOperations,
        sourceRelPath: String,
        destRelPath: String,
        isMove: Boolean
    ): Result<FileNode> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanSource = sourceRelPath.trim('/')
            val cleanDest = destRelPath.trim('/')
            require(cleanSource.isNotEmpty()) { "Source path cannot be empty." }
            require(cleanDest.isNotEmpty()) { "Destination path cannot be empty." }
            require(cleanSource != cleanDest) { "Source and destination are the same path: '$cleanSource'." }
            val sourceInfo = storage.getFileInfo(cleanSource).getOrThrow()
            if (sourceInfo.isDirectory && isSelfOrDescendant(cleanSource, cleanDest)) {
                throw IllegalArgumentException(
                    "Cannot ${if (isMove) "move" else "copy"} a folder into itself ('$cleanSource' -> '$cleanDest')."
                )
            }
            if (storage.getFileInfo(cleanDest).isSuccess) {
                throw IllegalStateException(
                    "Destination '$cleanDest' already exists. Nothing was overwritten; choose another destination name."
                )
            }
            val destParent = cleanDest.substringBeforeLast('/', "")
            if (destParent.isNotEmpty() && storage.getFileInfo(destParent).isFailure) {
                throw IllegalArgumentException(
                    "Destination folder '$destParent' does not exist. Create it first with create_directory."
                )
            }
            copyEntryRecursive(storage, sourceInfo, cleanDest).getOrThrow()
            if (isMove) {
                storage.deleteFile(cleanSource).getOrThrow()
            }
            storage.getFileInfo(cleanDest).getOrThrow()
        }
    }

    suspend fun duplicateEntry(
        storage: ProjectStorageOperations,
        sourceRelPath: String
    ): Result<FileNode> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = sourceRelPath.trim('/')
            val info = storage.getFileInfo(clean).getOrThrow()
            val parentRel = clean.substringBeforeLast('/', "")
            val siblings = storage.listFiles(parentRel, FileSortOrder.NAME_ASC)
                .getOrDefault(emptyList())
                .mapTo(mutableSetOf()) { it.name }
            val copyName = resolveCopyConflictName(info.name, siblings)
            val destRel = if (parentRel.isEmpty()) copyName else "$parentRel/$copyName"
            copyEntryRecursive(storage, info, destRel).getOrThrow()
            storage.getFileInfo(destRel).getOrThrow()
        }
    }

    private suspend fun copyEntryRecursive(
        storage: ProjectStorageOperations,
        sourceNode: FileNode,
        destRel: String,
        onItem: (String) -> Unit = {}
    ): Result<Unit> = runCatching {
        coroutineContext.ensureActive()
        onItem(sourceNode.name)
        val localStore = storage as? LocalDirectoryFileStore
        if (localStore != null) {
            val root = localStore.rootDir.canonicalFile
            val srcSegments = PathSanitizer.sanitizeRelativePath(sourceNode.relativePath)
                ?: throw SecurityException("Invalid source path: ${sourceNode.relativePath}")
            val dstSegments = PathSanitizer.sanitizeRelativePath(destRel)
                ?: throw SecurityException("Invalid destination path: $destRel")
            val srcFile = srcSegments.fold(root) { acc, seg -> File(acc, seg) }.canonicalFile
            val dstFile = dstSegments.fold(root) { acc, seg -> File(acc, seg) }
            require(srcFile.toPath().normalize().startsWith(root.toPath().normalize())) {
                "Blocked path outside project sandbox."
            }
            require(dstFile.canonicalFile.toPath().normalize().startsWith(root.toPath().normalize())) {
                "Blocked destination outside project sandbox."
            }
            if (sourceNode.isDirectory) {
                dstFile.mkdirs()
                val queue = ArrayDeque<Pair<File, File>>()
                queue.add(srcFile to dstFile)
                while (queue.isNotEmpty()) {
                    coroutineContext.ensureActive()
                    val (sDir, dDir) = queue.removeFirst()
                    dDir.mkdirs()
                    for (child in sDir.listFiles().orEmpty()) {
                        if (java.nio.file.Files.isSymbolicLink(child.toPath())) continue
                        val targetChild = File(dDir, child.name)
                        onItem(child.name)
                        if (child.isDirectory) {
                            queue.add(child to targetChild)
                        } else {
                            targetChild.parentFile?.mkdirs()
                            child.inputStream().use { input ->
                                targetChild.outputStream().use { output ->
                                    input.copyTo(output)
                                }
                            }
                        }
                    }
                }
            } else {
                dstFile.parentFile?.mkdirs()
                srcFile.inputStream().use { input ->
                    dstFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
            return@runCatching
        }

        // Generic storage (SAF) fallback
        if (sourceNode.isDirectory) {
            storage.createDirectory(destRel).getOrThrow()
            val children = storage.listFiles(sourceNode.relativePath, FileSortOrder.NAME_ASC).getOrThrow()
            for (child in children) {
                coroutineContext.ensureActive()
                val childDest = "$destRel/${child.name}"
                copyEntryRecursive(storage, child, childDest, onItem).getOrThrow()
            }
        } else {
            val read = storage.readFile(sourceNode.relativePath, ProjectStorageOperations.DEFAULT_MAX_CHUNK_BYTES).getOrThrow()
            if (read.isBinary || read.isTooLarge) {
                error("Cannot copy large/binary SAF file '${sourceNode.name}' in generic stream mode.")
            }
            val contentToWrite = if (read.usesCrLf) read.content.replace("\n", "\r\n") else read.content
            storage.createFile(destRel, contentToWrite).getOrThrow()
        }
    }

    suspend fun deleteWithTrashBackup(
        storage: ProjectStorageOperations,
        relativePaths: List<String>,
        trashRootDir: File,
        onProgress: (FileOpProgress) -> Unit = {}
    ): Pair<FileOpBatchResult, TrashEntryMetadata?> = withContext(Dispatchers.IO) {
        purgeExpiredTrash(trashRootDir)
        val trashId = UUID.randomUUID().toString()
        val trashDir = File(trashRootDir, trashId).apply { mkdirs() }
        val succeeded = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        val failed = mutableListOf<Pair<String, String>>()
        val total = relativePaths.size.coerceAtLeast(1)
        var processed = 0

        try {
            for (raw in relativePaths) {
                coroutineContext.ensureActive()
                val rel = raw.trim('/')
                if (rel.isEmpty()) {
                    skipped.add(rel)
                    processed++
                    continue
                }
                onProgress(FileOpProgress(processed, total, rel.substringAfterLast('/')))
                val backedUp = backupEntryToTrash(storage, rel, trashDir)
                storage.deleteFile(rel).fold(
                    onSuccess = {
                        if (backedUp) succeeded.add(rel)
                        else succeeded.add(rel)
                    },
                    onFailure = { err ->
                        failed.add(rel to (err.message ?: "Delete failed"))
                    }
                )
                processed++
                onProgress(FileOpProgress(processed, total, rel.substringAfterLast('/')))
            }
            val meta = if (succeeded.isNotEmpty() && trashDir.listFiles()?.isNotEmpty() == true) {
                TrashEntryMetadata(
                    trashId = trashId,
                    trashDir = trashDir,
                    originalRelativePaths = succeeded.toList()
                )
            } else {
                trashDir.deleteRecursively()
                null
            }
            FileOpBatchResult(
                succeededPaths = succeeded,
                skippedPaths = skipped,
                failedItems = failed,
                wasCancelled = false
            ) to meta
        } catch (ce: CancellationException) {
            val meta = if (succeeded.isNotEmpty() && trashDir.listFiles()?.isNotEmpty() == true) {
                TrashEntryMetadata(trashId, trashDir, succeeded.toList())
            } else {
                trashDir.deleteRecursively()
                null
            }
            FileOpBatchResult(
                succeededPaths = succeeded,
                skippedPaths = skipped,
                failedItems = failed,
                wasCancelled = true
            ) to meta
        }
    }

    private suspend fun backupEntryToTrash(
        storage: ProjectStorageOperations,
        relativePath: String,
        trashDir: File
    ): Boolean = runCatching {
        val segments = PathSanitizer.sanitizeRelativePath(relativePath) ?: return false
        val info = storage.getFileInfo(relativePath).getOrNull() ?: return false
        val destInTrash = segments.fold(trashDir) { acc, seg -> File(acc, seg) }
        val localStore = storage as? LocalDirectoryFileStore
        if (localStore != null) {
            val srcFile = segments.fold(localStore.rootDir.canonicalFile) { acc, seg -> File(acc, seg) }
            if (!srcFile.exists()) return false
            if (srcFile.isDirectory) {
                srcFile.copyRecursively(destInTrash, overwrite = true)
            } else {
                destInTrash.parentFile?.mkdirs()
                srcFile.copyTo(destInTrash, overwrite = true)
            }
            return true
        }
        if (info.isDirectory) {
            destInTrash.mkdirs()
            val children = storage.listFiles(relativePath, FileSortOrder.NAME_ASC).getOrDefault(emptyList())
            for (child in children) {
                backupEntryToTrash(storage, child.relativePath, trashDir)
            }
            true
        } else {
            val read = storage.readFile(relativePath, ProjectStorageOperations.DEFAULT_MAX_EDITOR_BYTES).getOrNull()
                ?: return false
            if (read.isBinary || read.isTooLarge) return false
            destInTrash.parentFile?.mkdirs()
            val bytes = (if (read.usesCrLf) read.content.replace("\n", "\r\n") else read.content)
                .toByteArray(StandardCharsets.UTF_8)
            destInTrash.writeBytes(bytes)
            true
        }
    }.getOrDefault(false)

    suspend fun restoreFromTrash(
        storage: ProjectStorageOperations,
        metadata: TrashEntryMetadata
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (!metadata.trashDir.exists()) error("Undo expired.")
            var restored = 0
            val localStore = storage as? LocalDirectoryFileStore
            if (localStore != null) {
                val root = localStore.rootDir.canonicalFile
                for (rel in metadata.originalRelativePaths) {
                    val segments = PathSanitizer.sanitizeRelativePath(rel) ?: continue
                    val trashFile = segments.fold(metadata.trashDir) { acc, seg -> File(acc, seg) }
                    val targetFile = segments.fold(root) { acc, seg -> File(acc, seg) }
                    if (!trashFile.exists()) continue
                    if (trashFile.isDirectory) {
                        trashFile.copyRecursively(targetFile, overwrite = true)
                    } else {
                        targetFile.parentFile?.mkdirs()
                        trashFile.copyTo(targetFile, overwrite = true)
                    }
                    restored++
                }
            } else {
                val queue = ArrayDeque<Pair<File, String>>()
                queue.add(metadata.trashDir to "")
                while (queue.isNotEmpty()) {
                    val (dir, prefix) = queue.removeFirst()
                    for (child in dir.listFiles().orEmpty()) {
                        val rel = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                        if (child.isDirectory) {
                            storage.createDirectory(rel)
                            queue.add(child to rel)
                        } else {
                            val text = child.readText(StandardCharsets.UTF_8)
                            storage.createFile(rel, text)
                            restored++
                        }
                    }
                }
            }
            metadata.trashDir.deleteRecursively()
            restored
        }
    }

    fun purgeExpiredTrash(
        trashRootDir: File,
        maxAgeMs: Long = TrashPolicy.DEFAULT_MAX_AGE_MS,
        maxTotalBytes: Long = TrashPolicy.DEFAULT_MAX_TOTAL_BYTES
    ): TrashPolicy.SweepPlan {
        if (!trashRootDir.exists()) {
            return TrashPolicy.SweepPlan(emptyList(), emptyList(), 0L, 0L)
        }
        val plan = TrashPolicy.planSweep(
            entries = trashRootDir.listFiles().orEmpty().toList(),
            maxAgeMs = maxAgeMs,
            maxTotalBytes = maxTotalBytes
        )
        plan.deletable.forEach { runCatching { it.deleteRecursively() } }
        return plan
    }

    /** UI helper: what a manual "Clean up trash now" would remove, without deleting anything. */
    fun trashSweepPlan(
        trashRootDir: File,
        maxAgeMs: Long = TrashPolicy.DEFAULT_MAX_AGE_MS,
        maxTotalBytes: Long = TrashPolicy.DEFAULT_MAX_TOTAL_BYTES
    ): TrashPolicy.SweepPlan {
        if (!trashRootDir.exists()) return TrashPolicy.SweepPlan(emptyList(), emptyList(), 0L, 0L)
        return TrashPolicy.planSweep(
            entries = trashRootDir.listFiles().orEmpty().toList(),
            maxAgeMs = maxAgeMs,
            maxTotalBytes = maxTotalBytes
        )
    }

    suspend fun listAllFoldersInProject(
        storage: ProjectStorageOperations,
        maxFolders: Int = 500
    ): List<String> = withContext(Dispatchers.IO) {
        val folders = mutableListOf("")
        val queue = ArrayDeque<String>()
        queue.add("")
        while (queue.isNotEmpty() && folders.size < maxFolders) {
            coroutineContext.ensureActive()
            val dir = queue.removeFirst()
            val children = storage.listFiles(dir, FileSortOrder.NAME_ASC).getOrDefault(emptyList())
            for (child in children) {
                if (child.isDirectory && child.name !in ProjectTreeEngine.IGNORED_TREE_DIRS) {
                    folders.add(child.relativePath)
                    queue.add(child.relativePath)
                    if (folders.size >= maxFolders) break
                }
            }
        }
        folders
    }

    suspend fun exportEntriesAsZip(
        storage: ProjectStorageOperations,
        relativePaths: List<String>,
        outputStream: OutputStream,
        onProgress: (FileOpProgress) -> Unit = {}
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val localStore = storage as? LocalDirectoryFileStore
            var count = 0
            ZipOutputStream(BufferedOutputStream(outputStream)).use { zip ->
                for (rawRel in relativePaths) {
                    coroutineContext.ensureActive()
                    val rel = rawRel.trim('/')
                    if (localStore != null) {
                        val segments = PathSanitizer.sanitizeRelativePath(rel)
                            ?: throw SecurityException("Invalid path: $rel")
                        val entryFile = segments.fold(localStore.rootDir.canonicalFile) { acc, seg -> File(acc, seg) }
                        if (!entryFile.exists()) continue
                        val basePrefix = entryFile.name
                        if (entryFile.isDirectory) {
                            val queue = ArrayDeque<Pair<File, String>>()
                            queue.add(entryFile to basePrefix)
                            while (queue.isNotEmpty()) {
                                val (dir, prefix) = queue.removeFirst()
                                for (child in dir.listFiles().orEmpty()) {
                                    if (java.nio.file.Files.isSymbolicLink(child.toPath())) continue
                                    val entryName = "$prefix/${child.name}"
                                    if (child.isDirectory) {
                                        if (child.name !in ProjectTreeEngine.IGNORED_TREE_DIRS) {
                                            queue.add(child to entryName)
                                        }
                                    } else {
                                        zip.putNextEntry(ZipEntry(entryName))
                                        child.inputStream().use { it.copyTo(zip) }
                                        zip.closeEntry()
                                        count++
                                        onProgress(FileOpProgress(count, count, child.name))
                                    }
                                }
                            }
                        } else {
                            zip.putNextEntry(ZipEntry(entryFile.name))
                            entryFile.inputStream().use { it.copyTo(zip) }
                            zip.closeEntry()
                            count++
                            onProgress(FileOpProgress(count, count, entryFile.name))
                        }
                    } else {
                        val info = storage.getFileInfo(rel).getOrNull() ?: continue
                        if (info.isDirectory) {
                            val queue = ArrayDeque<Pair<String, String>>()
                            queue.add(rel to info.name)
                            while (queue.isNotEmpty()) {
                                val (dir, prefix) = queue.removeFirst()
                                for (child in storage.listFiles(dir, FileSortOrder.NAME_ASC).getOrDefault(emptyList())) {
                                    val entryName = "$prefix/${child.name}"
                                    if (child.isDirectory) {
                                        if (child.name !in ProjectTreeEngine.IGNORED_TREE_DIRS) {
                                            queue.add(child.relativePath to entryName)
                                        }
                                    } else {
                                        val read = storage.readFile(child.relativePath, ProjectStorageOperations.DEFAULT_MAX_CHUNK_BYTES).getOrNull()
                                            ?: continue
                                        if (read.isBinary || read.isTooLarge) continue
                                        zip.putNextEntry(ZipEntry(entryName))
                                        zip.write(read.content.toByteArray(StandardCharsets.UTF_8))
                                        zip.closeEntry()
                                        count++
                                    }
                                }
                            }
                        } else {
                            val read = storage.readFile(rel, ProjectStorageOperations.DEFAULT_MAX_CHUNK_BYTES).getOrNull()
                                ?: continue
                            if (read.isBinary || read.isTooLarge) continue
                            zip.putNextEntry(ZipEntry(info.name))
                            zip.write(read.content.toByteArray(StandardCharsets.UTF_8))
                            zip.closeEntry()
                            count++
                        }
                    }
                }
            }
            count
        }
    }
}
