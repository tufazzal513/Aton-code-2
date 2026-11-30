package com.atoncode.app.core.files

import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileReadResult
import com.atoncode.app.domain.model.FileSortOrder
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Abstraction over project-scoped file operations so SAF storage and local JVM temp-dir tests
 * share identical path confinement, symlink rejection, binary detection, and sorting semantics.
 */
interface ProjectStorageOperations {
    suspend fun listFiles(relativePath: String = "", sortBy: FileSortOrder = FileSortOrder.NAME_ASC): Result<List<FileNode>>
    suspend fun readFile(relativePath: String, maxBytes: Int = DEFAULT_MAX_PREVIEW_BYTES): Result<FileReadResult>
    suspend fun writeFile(relativePath: String, content: String): Result<Unit>
    suspend fun createFile(relativePath: String, initialContent: String = ""): Result<FileNode>
    suspend fun createDirectory(relativePath: String): Result<FileNode>
    suspend fun deleteFile(relativePath: String): Result<Unit>
    suspend fun renameFile(relativePath: String, newName: String): Result<FileNode>
    suspend fun searchFiles(query: String, maxResults: Int = 100): Result<List<FileNode>>
    suspend fun getFileInfo(relativePath: String): Result<FileNode>
    suspend fun getFileSize(relativePath: String): Result<Long>

    companion object {
        const val DEFAULT_MAX_PREVIEW_BYTES = 512 * 1024

        val BINARY_EXTENSIONS = setOf(
            "png", "jpg", "jpeg", "gif", "webp", "bmp", "ico",
            "pdf", "zip", "tar", "gz", "7z", "rar",
            "apk", "aab", "dex", "jar", "so", "dll", "exe", "bin",
            "mp3", "wav", "ogg", "mp4", "mkv", "mov",
            "ttf", "otf", "woff", "woff2", "class", "o"
        )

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
 * bounded streaming reads, and atomic temp-file writes. Used for safe local operations and unit testing.
 */
class LocalDirectoryFileStore(private val rootDir: File) : ProjectStorageOperations {

    private val canonicalRoot: File = rootDir.canonicalFile

    private fun resolveSafe(relativePath: String): File {
        val segments = PathSanitizer.sanitizeRelativePath(relativePath)
            ?: throw SecurityException("Unsafe or invalid path: $relativePath")
        var current = canonicalRoot
        for (segment in segments) {
            current = File(current, segment)
            if (Files.isSymbolicLink(current.toPath())) {
                throw SecurityException("Symbolic links are not permitted: $relativePath")
            }
        }
        val normalizedPath = current.toPath().normalize()
        val rootPath = canonicalRoot.toPath().normalize()
        if (!normalizedPath.startsWith(rootPath)) {
            throw SecurityException("Path escapes project directory: $relativePath")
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
        require(dir.exists() && dir.isDirectory) { "Directory not found: $relativePath" }
        val prefix = relativePath.trim('/').let { if (it.isEmpty()) "" else "$it/" }
        val children = dir.listFiles().orEmpty()
            .filterNot { Files.isSymbolicLink(it.toPath()) }
            .map { child -> toNode(child, "$prefix${child.name}") }
        ProjectStorageOperations.sortNodes(children, sortBy)
    }

    override suspend fun readFile(relativePath: String, maxBytes: Int): Result<FileReadResult> = runCatching {
        val file = resolveSafe(relativePath)
        require(file.exists() && file.isFile) { "File not found: $relativePath" }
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
        val rawText = String(bytes, StandardCharsets.UTF_8)
        val usesCrLf = rawText.contains("\r\n")
        FileReadResult(
            node = node,
            content = if (usesCrLf) rawText.replace("\r\n", "\n") else rawText,
            usesCrLf = usesCrLf
        )
    }

    override suspend fun writeFile(relativePath: String, content: String): Result<Unit> = runCatching {
        val target = resolveSafe(relativePath)
        val parent = target.parentFile ?: error("Missing parent directory")
        if (!parent.exists()) parent.mkdirs()
        val tempFile = File.createTempFile(".aton_tmp_", ".tmp", parent)
        try {
            FileOutputStream(tempFile).use { out ->
                out.write(content.toByteArray(StandardCharsets.UTF_8))
                out.fd.sync()
            }
            Files.move(
                tempFile.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (e: Exception) {
            // Fallback to non-atomic replace if filesystem doesn't support ATOMIC_MOVE
            if (tempFile.exists()) {
                Files.move(tempFile.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } else {
                throw e
            }
        } finally {
            if (tempFile.exists()) tempFile.delete()
        }
    }

    override suspend fun createFile(relativePath: String, initialContent: String): Result<FileNode> = runCatching {
        val target = resolveSafe(relativePath)
        require(!target.exists()) { "File already exists: $relativePath" }
        target.parentFile?.mkdirs()
        writeFile(relativePath, initialContent).getOrThrow()
        toNode(target, relativePath.trim('/'))
    }

    override suspend fun createDirectory(relativePath: String): Result<FileNode> = runCatching {
        val target = resolveSafe(relativePath)
        require(!target.exists()) { "Directory already exists: $relativePath" }
        require(target.mkdirs()) { "Failed to create directory: $relativePath" }
        toNode(target, relativePath.trim('/'))
    }

    override suspend fun deleteFile(relativePath: String): Result<Unit> = runCatching {
        val segments = PathSanitizer.sanitizeRelativePath(relativePath)
            ?: throw SecurityException("Invalid path: $relativePath")
        require(segments.isNotEmpty()) { "Cannot delete project root" }
        val target = resolveSafe(relativePath)
        require(target.exists()) { "Entry does not exist: $relativePath" }
        if (target.isDirectory) {
            require(target.deleteRecursively()) { "Failed to delete directory: $relativePath" }
        } else {
            require(target.delete()) { "Failed to delete file: $relativePath" }
        }
    }

    override suspend fun renameFile(relativePath: String, newName: String): Result<FileNode> = runCatching {
        require(newName.isNotBlank() && !newName.contains('/') && !newName.contains('\\') && newName != "..") {
            "Invalid target name: $newName"
        }
        val source = resolveSafe(relativePath)
        require(source.exists()) { "Source does not exist: $relativePath" }
        val parentRel = relativePath.trim('/').substringBeforeLast('/', "")
        val destRel = if (parentRel.isEmpty()) newName else "$parentRel/$newName"
        val dest = resolveSafe(destRel)
        require(!dest.exists()) { "Destination already exists: $destRel" }
        require(source.renameTo(dest)) { "Failed to rename $relativePath to $newName" }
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
        require(target.exists()) { "Entry not found: $relativePath" }
        toNode(target, relativePath.trim('/'))
    }

    override suspend fun getFileSize(relativePath: String): Result<Long> = runCatching {
        val target = resolveSafe(relativePath)
        require(target.exists() && target.isFile) { "File not found: $relativePath" }
        target.length()
    }
}

/**
 * Storage Access Framework implementation of ProjectStorageOperations delegating strictly to
 * ProjectFileManager and PathSanitizer so all AI agent tools share identical SAF security & behavior.
 */
class SafProjectStorageBackend(
    private val fileManager: ProjectFileManager,
    private val treeUri: android.net.Uri
) : ProjectStorageOperations {

    override suspend fun listFiles(relativePath: String, sortBy: FileSortOrder): Result<List<FileNode>> =
        fileManager.listFiles(treeUri, relativePath, sortBy)

    override suspend fun readFile(relativePath: String, maxBytes: Int): Result<FileReadResult> =
        fileManager.readFile(treeUri, relativePath, maxBytes)

    override suspend fun writeFile(relativePath: String, content: String): Result<Unit> =
        fileManager.writeFile(treeUri, relativePath, content)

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
}

