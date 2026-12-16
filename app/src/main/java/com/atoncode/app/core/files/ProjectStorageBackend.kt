package com.atoncode.app.core.files

import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileReadResult
import com.atoncode.app.domain.model.FileSortOrder
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files

/**
 * Abstraction over project-scoped file operations so SAF storage and local JVM temp-dir tests
 * share identical path confinement, symlink rejection, binary detection, and sorting semantics.
 */
interface ProjectStorageOperations {
    suspend fun listFiles(relativePath: String = "", sortBy: FileSortOrder = FileSortOrder.NAME_ASC): Result<List<FileNode>>
    suspend fun readFile(relativePath: String, maxBytes: Int = DEFAULT_MAX_PREVIEW_BYTES): Result<FileReadResult>
    suspend fun writeFile(
        relativePath: String,
        content: String,
        expectedLastModifiedMs: Long? = null
    ): Result<Unit>
    suspend fun createFile(relativePath: String, initialContent: String = ""): Result<FileNode>
    suspend fun createDirectory(relativePath: String): Result<FileNode>
    suspend fun deleteFile(relativePath: String): Result<Unit>
    suspend fun renameFile(relativePath: String, newName: String): Result<FileNode>
    suspend fun searchFiles(query: String, maxResults: Int = 100): Result<List<FileNode>>
    suspend fun getFileInfo(relativePath: String): Result<FileNode>
    suspend fun getFileSize(relativePath: String): Result<Long>
    suspend fun readFileChunk(
        relativePath: String,
        startLine: Int = 1,
        maxLines: Int = 500,
        maxChunkBytes: Int = DEFAULT_MAX_CHUNK_BYTES
    ): Result<FileReadResult> = readFile(relativePath, maxChunkBytes)

    companion object {
        const val DEFAULT_MAX_PREVIEW_BYTES = 512 * 1024
        const val DEFAULT_MAX_EDITOR_BYTES = 1024 * 1024 // 1 MB editable cap
        const val DEFAULT_MAX_CHUNK_BYTES = 10 * 1024 * 1024 // 10 MB chunked read-only cap

        fun classifyFileSizeMode(sizeBytes: Long): com.atoncode.app.domain.model.FileSizeMode = when {
            sizeBytes <= DEFAULT_MAX_EDITOR_BYTES -> com.atoncode.app.domain.model.FileSizeMode.EDITABLE
            sizeBytes <= DEFAULT_MAX_CHUNK_BYTES -> com.atoncode.app.domain.model.FileSizeMode.READ_ONLY_CHUNKED
            else -> com.atoncode.app.domain.model.FileSizeMode.TOO_LARGE_READ_ONLY
        }

        val BINARY_EXTENSIONS = setOf(
            "png", "jpg", "jpeg", "gif", "webp", "bmp", "ico",
            "pdf", "zip", "tar", "gz", "7z", "rar",
            "apk", "aab", "dex", "jar", "so", "dll", "exe", "bin",
            "mp3", "wav", "ogg", "mp4", "mkv", "mov",
            "ttf", "otf", "woff", "woff2", "class", "o"
        )

        val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp")

        fun isLikelyBinary(extension: String, sampleBytes: ByteArray, length: Int): Boolean {
            if (extension.lowercase() in BINARY_EXTENSIONS) return true
            val inspectLen = minOf(length, 4096)
            var controlCount = 0
            for (i in 0 until inspectLen) {
                val b = sampleBytes[i].toInt() and 0xFF
                if (b == 0) return true
                if (b < 0x09 || (b in 0x0E..0x1F)) controlCount++
            }
            return inspectLen > 0 && (controlCount.toFloat() / inspectLen.toFloat()) > 0.15f
        }

        fun sortNodes(nodes: List<FileNode>, sortBy: FileSortOrder): List<FileNode> {
            return when (sortBy) {
                FileSortOrder.NAME_ASC -> nodes.sortedWith(
                    compareBy<FileNode> { !it.isDirectory }.thenBy { it.name.lowercase() }
                )
                FileSortOrder.TYPE_ASC -> nodes.sortedWith(
                    compareBy<FileNode> { !it.isDirectory }
                        .thenBy { if (it.isDirectory) "" else it.extension.lowercase() }
                        .thenBy { it.name.lowercase() }
                )
                FileSortOrder.DATE_DESC -> nodes.sortedWith(
                    compareBy<FileNode> { !it.isDirectory }.thenByDescending { it.lastModified }
                        .thenBy { it.name.lowercase() }
                )
                FileSortOrder.SIZE_DESC -> nodes.sortedWith(
                    compareBy<FileNode> { !it.isDirectory }.thenByDescending { it.sizeBytes }
                        .thenBy { it.name.lowercase() }
                )
            }
        }
    }
}

/**
 * Pure-Java/Kotlin directory-confined file store using PathSanitizer, symlink rejection,
 * bounded streaming reads, and crash-safe writes ([SafeWriteSupport]: same-folder temp file,
 * atomic rename when supported, one TTL-managed safety backup in [writeBackupRootDir], and an
 * optional concurrent-edit version check via expectedLastModifiedMs).
 * Used for safe local operations and unit testing.
 */
class LocalDirectoryFileStore(
    val rootDir: File,
    val writeBackupRootDir: File? = null
) : ProjectStorageOperations {

    private val canonicalRoot: File = rootDir.canonicalFile

    private fun resolveSafe(relativePath: String): File {
        val attemptedAbs = if (relativePath.trim().isEmpty()) {
            canonicalRoot.absolutePath
        } else {
            ProjectPathResolver.resolveAttemptedAbsolutePath(canonicalRoot.absolutePath, relativePath)
        }
        val segments = PathSanitizer.sanitizeRelativePath(relativePath)
            ?: throw SecurityException(
                "Blocked path '$attemptedAbs': outside active project sandbox ('${canonicalRoot.absolutePath}'). Use import_project to copy it into the workspace."
            )
        var current = canonicalRoot
        for (segment in segments) {
            current = File(current, segment)
            if (Files.isSymbolicLink(current.toPath())) {
                throw SecurityException("Symbolic link blocked at '${current.absolutePath}': outside active project sandbox.")
            }
        }
        val normalizedPath = current.toPath().normalize()
        val rootPath = canonicalRoot.toPath().normalize()
        if (!normalizedPath.startsWith(rootPath)) {
            throw SecurityException(
                "Blocked path '${current.absolutePath}': outside active project sandbox ('${canonicalRoot.absolutePath}'). Use import_project to copy it into the workspace."
            )
        }
        return current
    }

    private fun toNode(file: File, relativePath: String): FileNode {
        val isDir = file.isDirectory
        return FileNode(
            name = file.name,
            relativePath = relativePath,
            uriString = file.toURI().toString(),
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else file.length(),
            extension = if (isDir) "" else file.name.substringAfterLast('.', ""),
            lastModified = file.lastModified(),
            canRead = file.canRead(),
            canWrite = file.canWrite()
        )
    }

    override suspend fun listFiles(relativePath: String, sortBy: FileSortOrder): Result<List<FileNode>> = runCatching {
        val dir = resolveSafe(relativePath)
        if (!dir.exists()) error("Cannot list '${dir.absolutePath}': not found.")
        if (!dir.isDirectory) error("Cannot list '${dir.absolutePath}': not a directory.")
        if (!dir.canRead()) throw SecurityException("Cannot list '${dir.absolutePath}': permission denied.")
        val prefix = relativePath.trim('/').let { if (it.isEmpty()) "" else "$it/" }
        val children = dir.listFiles().orEmpty()
            .filterNot { Files.isSymbolicLink(it.toPath()) }
            .map { child -> toNode(child, "$prefix${child.name}") }
        ProjectStorageOperations.sortNodes(children, sortBy)
    }

    override suspend fun readFile(relativePath: String, maxBytes: Int): Result<FileReadResult> = runCatching {
        val file = resolveSafe(relativePath)
        if (!file.exists()) error("Cannot read '${file.absolutePath}': not found.")
        if (file.isDirectory) error("Cannot read '${file.absolutePath}': is a directory.")
        if (!file.canRead()) throw SecurityException("Cannot read '${file.absolutePath}': permission denied.")
        val node = toNode(file, relativePath.trim('/'))
        if (file.length() > maxBytes) {
            return@runCatching FileReadResult(node = node, isTooLarge = true)
        }
        val buffer = ByteArray(8192)
        val collected = java.io.ByteArrayOutputStream()
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                if (collected.size() + read > maxBytes) {
                    return@runCatching FileReadResult(node = node, isTooLarge = true)
                }
                collected.write(buffer, 0, read)
            }
        }
        val bytes = collected.toByteArray()
        if (ProjectStorageOperations.isLikelyBinary(node.extension, bytes, bytes.size)) {
            return@runCatching FileReadResult(node = node, isBinary = true)
        }
        val hasBom = bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        val rawText = if (hasBom) {
            String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        } else {
            String(bytes, StandardCharsets.UTF_8)
        }
        val usesCrLf = rawText.contains("\r\n")
        FileReadResult(
            node = node,
            content = if (usesCrLf) rawText.replace("\r\n", "\n") else rawText,
            encodingName = if (hasBom) "UTF-8 BOM" else "UTF-8",
            usesCrLf = usesCrLf,
            hasBom = hasBom
        )
    }

    override suspend fun readFileChunk(
        relativePath: String,
        startLine: Int,
        maxLines: Int,
        maxChunkBytes: Int
    ): Result<FileReadResult> = runCatching {
        val file = resolveSafe(relativePath)
        if (!file.exists()) error("Cannot read '${file.absolutePath}': not found.")
        if (file.isDirectory) error("Cannot read '${file.absolutePath}': is a directory.")
        if (!file.canRead()) throw SecurityException("Cannot read '${file.absolutePath}': permission denied.")
        val node = toNode(file, relativePath.trim('/'))
        if (file.length() > maxChunkBytes) {
            return@runCatching FileReadResult(node = node, isTooLarge = true)
        }
        val probe = ByteArray(4096)
        val probeRead = FileInputStream(file).use { it.read(probe) }.coerceAtLeast(0)
        if (ProjectStorageOperations.isLikelyBinary(node.extension, probe, probeRead)) {
            return@runCatching FileReadResult(node = node, isBinary = true)
        }
        val hasBom = probeRead >= 3 &&
            probe[0] == 0xEF.toByte() &&
            probe[1] == 0xBB.toByte() &&
            probe[2] == 0xBF.toByte()
        var usesCrLf = false
        for (i in 0 until maxOf(0, probeRead - 1)) {
            if (probe[i] == '\r'.code.toByte() && probe[i + 1] == '\n'.code.toByte()) {
                usesCrLf = true
                break
            }
        }
        val safeStart = startLine.coerceAtLeast(1)
        val safeMaxLines = maxLines.coerceIn(50, 2000)
        val collected = mutableListOf<String>()
        var totalLines = 0
        file.bufferedReader(StandardCharsets.UTF_8).use { reader ->
            var idx = 0
            var firstLine = true
            while (true) {
                val line = reader.readLine() ?: break
                idx++
                val clean = if (firstLine && hasBom && line.startsWith("\uFEFF")) {
                    line.removePrefix("\uFEFF")
                } else {
                    line
                }
                firstLine = false
                if (idx >= safeStart && collected.size < safeMaxLines) {
                    collected.add(clean)
                }
            }
            totalLines = idx
        }
        val chunkEnd = if (collected.isEmpty()) safeStart - 1 else safeStart + collected.size - 1
        FileReadResult(
            node = node,
            content = collected.joinToString("\n"),
            encodingName = if (hasBom) "UTF-8 BOM" else "UTF-8",
            usesCrLf = usesCrLf,
            hasBom = hasBom,
            isChunked = true,
            totalLineCount = totalLines,
            chunkStartLine = safeStart,
            chunkEndLine = chunkEnd
        )
    }

    override suspend fun writeFile(
        relativePath: String,
        content: String,
        expectedLastModifiedMs: Long?
    ): Result<Unit> = runCatching {
        val target = resolveSafe(relativePath)
        SafeWriteSupport.writeAtomically(
            target = target,
            bytes = content.toByteArray(StandardCharsets.UTF_8),
            trashRootDir = writeBackupRootDir,
            relativePathForBackup = relativePath.trim('/'),
            expectedLastModifiedMs = expectedLastModifiedMs
        ).getOrThrow()
        Unit
    }

    override suspend fun createFile(relativePath: String, initialContent: String): Result<FileNode> = runCatching {
        val target = resolveSafe(relativePath)
        require(!target.exists()) { "Cannot create '${target.absolutePath}': file already exists." }
        target.parentFile?.let { p ->
            if (!p.exists() && !p.mkdirs()) {
                throw SecurityException("Cannot create folder '${p.absolutePath}': permission denied.")
            }
        }
        writeFile(relativePath, initialContent).getOrThrow()
        toNode(target, relativePath.trim('/'))
    }

    override suspend fun createDirectory(relativePath: String): Result<FileNode> = runCatching {
        val target = resolveSafe(relativePath)
        require(!target.exists()) { "Cannot create '${target.absolutePath}': directory already exists." }
        require(target.mkdirs()) { "Cannot create directory '${target.absolutePath}': mkdirs() failed / permission denied." }
        toNode(target, relativePath.trim('/'))
    }

    override suspend fun deleteFile(relativePath: String): Result<Unit> = runCatching {
        val segments = PathSanitizer.sanitizeRelativePath(relativePath)
            ?: throw SecurityException("Blocked path '$relativePath': outside active project sandbox ('${canonicalRoot.absolutePath}').")
        require(segments.isNotEmpty()) { "Cannot delete project root '${canonicalRoot.absolutePath}'." }
        val target = resolveSafe(relativePath)
        if (!target.exists()) error("Cannot delete '${target.absolutePath}': not found.")
        if (target.isDirectory) {
            require(target.deleteRecursively()) { "Failed to delete '${target.absolutePath}': permission denied." }
        } else {
            require(target.delete()) { "Failed to delete '${target.absolutePath}': permission denied." }
        }
    }

    override suspend fun renameFile(relativePath: String, newName: String): Result<FileNode> = runCatching {
        require(newName.isNotBlank() && !newName.contains('/') && !newName.contains('\\') && newName != "..") {
            "Invalid target name: $newName"
        }
        val source = resolveSafe(relativePath)
        if (!source.exists()) error("Cannot rename '${source.absolutePath}': not found.")
        val parentRel = relativePath.trim('/').substringBeforeLast('/', "")
        val destRel = if (parentRel.isEmpty()) newName else "$parentRel/$newName"
        val dest = resolveSafe(destRel)
        require(!dest.exists()) { "Cannot rename to '${dest.absolutePath}': destination already exists." }
        require(source.renameTo(dest)) { "Failed to rename '${source.absolutePath}' to '${dest.absolutePath}': permission denied." }
        toNode(dest, destRel)
    }

    override suspend fun searchFiles(query: String, maxResults: Int): Result<List<FileNode>> = runCatching {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return@runCatching emptyList()
        val results = mutableListOf<FileNode>()
        fun walk(dir: File, prefix: String) {
            if (results.size >= maxResults) return
            val children = dir.listFiles().orEmpty().sortedBy { it.name.lowercase() }
            for (child in children) {
                if (results.size >= maxResults) break
                if (Files.isSymbolicLink(child.toPath())) continue
                val rel = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                if (child.name.lowercase().contains(q)) {
                    results.add(toNode(child, rel))
                }
                if (child.isDirectory) {
                    walk(child, rel)
                }
            }
        }
        walk(canonicalRoot, "")
        results
    }

    override suspend fun getFileInfo(relativePath: String): Result<FileNode> = runCatching {
        val target = resolveSafe(relativePath)
        if (!target.exists()) error("Cannot inspect '${target.absolutePath}': not found.")
        toNode(target, relativePath.trim('/'))
    }

    override suspend fun getFileSize(relativePath: String): Result<Long> = runCatching {
        val target = resolveSafe(relativePath)
        if (!target.exists()) error("Cannot read size of '${target.absolutePath}': not found.")
        if (target.isDirectory) error("Cannot read size of '${target.absolutePath}': is a directory.")
        target.length()
    }
}

/**
 * Storage Access Framework implementation of ProjectStorageOperations delegating strictly to
 * ProjectFileManager and PathSanitizer so all AI agent tools share identical SAF security & behavior.
 */
class SafProjectStorageBackend(
    private val fileManager: ProjectFileManager,
    private val treeUri: android.net.Uri,
    private val writeBackupRootDir: File? = null
) : ProjectStorageOperations {

    override suspend fun listFiles(relativePath: String, sortBy: FileSortOrder): Result<List<FileNode>> =
        fileManager.listFiles(treeUri, relativePath, sortBy)

    override suspend fun readFile(relativePath: String, maxBytes: Int): Result<FileReadResult> =
        fileManager.readFile(treeUri, relativePath, maxBytes)

    override suspend fun writeFile(
        relativePath: String,
        content: String,
        expectedLastModifiedMs: Long?
    ): Result<Unit> = runCatching {
        // SAF limitation (STEP 5e): a single document URI has no sibling rename / atomic swap
        // primitive, so this path cannot use the temp-file-then-rename sequence of local files.
        // What we do instead, and state honestly on failure:
        //  1. optional concurrent-edit check via the document's lastModified (when the caller
        //     read the file with an expected version);
        //  2. one safety backup of the previous text (up to the 1 MB editor cap) into the
        //     TTL-managed trash area before the document stream is truncated ("wt");
        //  3. if the write throws mid-stream, restore the backup best-effort and return a clear
        //     message that the file may be partially written.
        val info = fileManager.getFileInfo(treeUri, relativePath).getOrNull()
        if (expectedLastModifiedMs != null &&
            (info == null || info.isDirectory || info.lastModified != expectedLastModifiedMs)
        ) {
            error(
                "File '$relativePath' changed on disk since it was read: nothing was written and the newer content is kept. " +
                    "Re-read the file, then retry the edit."
            )
        }
        val backup: File? = if (info != null && !info.isDirectory && writeBackupRootDir != null) {
            val previous = fileManager.readFile(treeUri, relativePath, ProjectStorageOperations.DEFAULT_MAX_EDITOR_BYTES).getOrNull()
            if (previous != null && !previous.isBinary && !previous.isTooLarge) {
                val previousText = if (previous.usesCrLf) previous.content.replace("\n", "\r\n") else previous.content
                SafeWriteSupport.backupBytes(
                    bytes = previousText.toByteArray(StandardCharsets.UTF_8),
                    trashRootDir = writeBackupRootDir,
                    relativePathForBackup = relativePath
                ).getOrNull()
            } else null
        } else null
        fileManager.writeFile(treeUri, relativePath, content).getOrElse { err ->
            val restored = if (backup != null) {
                val previousText = runCatching { backup.readText(StandardCharsets.UTF_8) }.getOrNull()
                if (previousText != null) {
                    fileManager.writeFile(treeUri, relativePath, previousText).isSuccess
                } else false
            } else false
            val recoveryNote = when {
                restored -> "The previous content was restored from the TTL-managed safety backup."
                backup != null -> "A safety backup exists in the trash area, but restoring it failed."
                else -> "No readable safety backup was available to restore."
            }
            throw IllegalStateException(
                "SAF storage cannot replace a document atomically: the write failed and the file may be partially written. " +
                    "$recoveryNote Reason: ${err.message ?: "unknown"}",
                err
            )
        }
        Unit
    }

    override suspend fun createFile(relativePath: String, initialContent: String): Result<FileNode> = runCatching {
        val segments = PathSanitizer.sanitizeRelativePath(relativePath)
            ?: throw SecurityException("Unsafe or invalid path: $relativePath")
        require(segments.isNotEmpty()) { "File path cannot be empty." }
        val fileName = segments.last()
        val relDir = segments.dropLast(1).joinToString("/")
        val created = fileManager.createFile(treeUri, relDir, fileName).getOrThrow()
        if (initialContent.isNotEmpty()) {
            fileManager.writeFileText(android.net.Uri.parse(created.uriString), initialContent).getOrThrow()
            fileManager.getFileInfo(treeUri, segments.joinToString("/")).getOrElse { created }
        } else {
            created
        }
    }

    override suspend fun createDirectory(relativePath: String): Result<FileNode> = runCatching {
        val segments = PathSanitizer.sanitizeRelativePath(relativePath)
            ?: throw SecurityException("Unsafe or invalid path: $relativePath")
        require(segments.isNotEmpty()) { "Directory path cannot be empty." }
        val folderName = segments.last()
        val relDir = segments.dropLast(1).joinToString("/")
        fileManager.createDirectory(treeUri, relDir, folderName).getOrThrow()
    }

    override suspend fun deleteFile(relativePath: String): Result<Unit> =
        fileManager.deleteFile(treeUri, relativePath)

    override suspend fun renameFile(relativePath: String, newName: String): Result<FileNode> = runCatching {
        val segments = PathSanitizer.sanitizeRelativePath(relativePath)
            ?: throw SecurityException("Unsafe or invalid path: $relativePath")
        require(segments.isNotEmpty()) { "Cannot rename project root." }
        fileManager.renameFile(treeUri, relativePath, newName).getOrThrow()
        val parentRel = segments.dropLast(1).joinToString("/")
        val destRel = if (parentRel.isEmpty()) newName else "$parentRel/$newName"
        fileManager.getFileInfo(treeUri, destRel).getOrThrow()
    }

    override suspend fun searchFiles(query: String, maxResults: Int): Result<List<FileNode>> =
        fileManager.searchFiles(treeUri, query, maxResults)

    override suspend fun getFileInfo(relativePath: String): Result<FileNode> =
        fileManager.getFileInfo(treeUri, relativePath)

    override suspend fun getFileSize(relativePath: String): Result<Long> =
        fileManager.getFileSize(treeUri, relativePath)

    override suspend fun readFileChunk(
        relativePath: String,
        startLine: Int,
        maxLines: Int,
        maxChunkBytes: Int
    ): Result<FileReadResult> =
        fileManager.readFileChunk(treeUri, relativePath, startLine, maxLines, maxChunkBytes)
}
