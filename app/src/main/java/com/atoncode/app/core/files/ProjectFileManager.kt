package com.atoncode.app.core.files

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileReadResult
import com.atoncode.app.domain.model.FileSortOrder
import com.atoncode.app.domain.model.FolderInspectionSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * Safe Storage Access Framework (SAF) & local workspace file manager.
 * Enforces project-relative path confinement via PathSanitizer and provides MANAGE_EXTERNAL_STORAGE /
 * default `/storage/emulated/0/AtonCodeProjects` lifecycle helpers with fallback to `getExternalFilesDir("projects")`.
 */
class ProjectFileManager(private val context: Context) {

    fun hasAllFilesAccess(): Boolean {
        val sdkInt = Build.VERSION.SDK_INT
        val isManager = if (sdkInt >= Build.VERSION_CODES.R) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            true
        }
        val legacyWrite = if (sdkInt < Build.VERSION_CODES.R) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return ProjectPathResolver.hasAllFilesAccessForSdk(
            sdkInt = sdkInt,
            isExternalStorageManager = isManager,
            hasLegacyWriteStorage = legacyWrite
        )
    }

    fun fallbackProjectsRoot(): File =
        context.getExternalFilesDir("projects") ?: File(context.filesDir, "projects")

    fun defaultWorkspacesRoot(): File =
        ProjectWorkspaceManager.resolveWorkspacesRoot(
            context = context,
            appFilesDir = context.filesDir,
            appExternalFilesDir = context.getExternalFilesDir(null),
            hasAllFilesAccess = hasAllFilesAccess()
        )

    fun ensureDefaultWorkspacesRoot(): WorkspaceRootEnsureResult {
        val target = ProjectPathResolver.resolveWorkspaceRoot(
            hasAllFilesAccess = hasAllFilesAccess(),
            fallbackProjectsDir = fallbackProjectsRoot()
        )
        return ProjectPathResolver.ensureWorkspaceRootDirectory(target)
    }

    fun legacyWorkspaceDirectory(): File =
        File(ProjectPathResolver.LEGACY_WORKSPACE_ROOT_PATH)

    fun getAvailableSpaceBytes(directory: File): Long = runCatching {
        val probe = when {
            directory.exists() -> directory
            directory.parentFile?.exists() == true -> directory.parentFile!!
            else -> context.filesDir
        }
        StatFs(probe.absolutePath).availableBytes
    }.getOrDefault(0L)

    fun buildAllFilesAccessIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildAllFilesAccessFallbackIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun openFolderInSystemFiles(folderPath: String): Result<Unit> = runCatching {
        val cleanPath = ProjectPathResolver.resolveAbsolutePath(folderPath) ?: folderPath
        val primaryRoot = ProjectPathResolver.DEFAULT_EXTERNAL_STORAGE_ROOT.trimEnd('/')
        val relSubpath = if (cleanPath.startsWith("$primaryRoot/")) {
            cleanPath.removePrefix("$primaryRoot/")
        } else {
            null
        }
        val launched = if (relSubpath != null) {
            val docId = "primary:$relSubpath"
            val docUri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", docId)
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(viewIntent); true }.getOrDefault(false)
        } else false

        if (!launched) {
            val browseIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(
                    DocumentsContract.buildRootUri("com.android.externalstorage.documents", "primary"),
                    DocumentsContract.Document.MIME_TYPE_DIR
                )
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(browseIntent)
        }
    }

    fun openInputStream(uri: Uri): InputStream? =
        runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()

    fun openOutputStream(uri: Uri): OutputStream? =
        runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()

    fun resolveDocumentFileName(uri: Uri): String? {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx)
                }
            }
        }
        return DocumentFile.fromSingleUri(context, uri)?.name
            ?: uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')
    }

    fun getShareableUriForLocalFile(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun getViewableUriForNode(displayPath: String, treeUri: String, node: FileNode): Uri? {
        if (treeUri.isNotBlank()) {
            val parsed = runCatching { Uri.parse(node.uriString) }.getOrNull()
            if (parsed != null && parsed.scheme == "content") return parsed
        }
        val safeSegments = sanitizeRelativePath(node.relativePath) ?: return null
        val localRoot = displayPath
            .takeIf { it.isNotBlank() }
            ?.let { ProjectPathResolver.resolveAbsolutePath(it) ?: it }
        if (localRoot != null) {
            val file = File(localRoot, safeSegments.joinToString("/"))
            if (file.exists() && file.isFile) {
                return getShareableUriForLocalFile(file)
            }
        }
        return runCatching { Uri.parse(node.uriString) }.getOrNull()?.takeIf { it.scheme == "content" }
    }

    fun getAppCacheDir(): File = context.cacheDir

    /**
     * STEP 5a — builds the shared [ProtectedPaths] guard from this app's real private dirs so the
     * agent file tools and `run_command` can never touch AtonCode's own data, database, key vault
     * or trash. Trash lives under `cacheDir/.aton_trash` (see ProjectsViewModel.trashRootDir()).
     */
    fun protectedPaths(): ProtectedPaths {
        val dataDir = runCatching { context.applicationInfo.dataDir }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
            ?: context.filesDir.parentFile
            ?: context.filesDir
        return ProtectedPaths(
            appDataDir = dataDir,
            appFilesDir = context.filesDir,
            appCacheDir = context.cacheDir,
            appExternalFilesDir = runCatching { context.getExternalFilesDir(null) }.getOrNull(),
            appExternalCacheDir = runCatching { context.externalCacheDir }.getOrNull(),
            databasesDir = File(dataDir, "databases"),
            sharedPrefsDir = File(dataDir, "shared_prefs"),
            trashDir = File(context.cacheDir, ".aton_trash")
        )
    }

    fun takePersistablePermission(treeUri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
    }

    fun hasPersistedPermission(treeUri: Uri): Boolean {
        val persisted = context.contentResolver.persistedUriPermissions.any {
            it.uri == treeUri && it.isReadPermission
        }
        val doc = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
        return persisted && doc != null && doc.exists() && doc.canRead()
    }

    fun getDisplayName(treeUri: Uri): String {
        val doc = DocumentFile.fromTreeUri(context, treeUri)
        return doc?.name?.takeIf { it.isNotBlank() }
            ?: treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "Project Folder"
    }

    fun formatDisplayPath(treeUri: Uri): String =
        ProjectPathResolver.formatTreeUriDisplayPath(treeUri)

    /**
     * Validates a project-relative path and rejects traversal attempts (.., leading /, null bytes).
     */
    fun sanitizeRelativePath(relativePath: String): List<String>? =
        PathSanitizer.sanitizeRelativePath(relativePath)

    suspend fun inspectFolder(treeUri: Uri): Result<FolderInspectionSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val root = DocumentFile.fromTreeUri(context, treeUri)
                ?: error("Folder access unavailable. Grant access via Android folder picker.")
            val children = root.listFiles()
            val names = children.mapNotNull { it.name }.toSet()
            val markerCandidates = listOf(
                "build.gradle.kts", "build.gradle", "settings.gradle.kts",
                "package.json", "tsconfig.json", "pyproject.toml", "requirements.txt",
                "Cargo.toml", "go.mod", "composer.json", "CMakeLists.txt", ".git"
            )
            FolderInspectionSummary(
                folderName = getDisplayName(treeUri),
                displayPath = formatDisplayPath(treeUri),
                topLevelCount = children.size,
                detectedMarkers = markerCandidates.filter { it in names }
            )
        }
    }

    suspend fun listFiles(
        treeUri: Uri,
        relativePath: String = "",
        sortBy: FileSortOrder = FileSortOrder.NAME_ASC
    ): Result<List<FileNode>> = withContext(Dispatchers.IO) {
        runCatching {
            val root = DocumentFile.fromTreeUri(context, treeUri)
                ?: error("Unable to access project folder. Permission may have been revoked.")
            if (!root.canRead()) {
                error("Read permission revoked for this folder. Tap Re-grant Access.")
            }
            val targetDir = resolveDirectory(root, relativePath)
                ?: error("Directory not found: $relativePath")

            val prefix = relativePath.trim('/').let { if (it.isEmpty()) "" else "$it/" }
            val nodes = targetDir.listFiles().mapNotNull { doc ->
                val name = doc.name ?: return@mapNotNull null
                val ext = if (doc.isDirectory) "" else name.substringAfterLast('.', "")
                FileNode(
                    name = name,
                    relativePath = "$prefix$name",
                    uriString = doc.uri.toString(),
                    isDirectory = doc.isDirectory,
                    sizeBytes = if (doc.isDirectory) 0L else doc.length(),
                    extension = ext,
                    lastModified = doc.lastModified(),
                    canRead = doc.canRead(),
                    canWrite = doc.canWrite()
                )
            }
            ProjectStorageOperations.sortNodes(nodes, sortBy)
        }
    }

    suspend fun listDirectory(treeUri: Uri, relativePath: String = ""): Result<List<FileNode>> =
        listFiles(treeUri, relativePath, FileSortOrder.NAME_ASC)

    suspend fun getFileInfo(treeUri: Uri, relativePath: String): Result<FileNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val root = DocumentFile.fromTreeUri(context, treeUri)
                    ?: error("Cannot access project root.")
                val doc = resolveEntry(root, relativePath)
                    ?: error("Entry not found: $relativePath")
                val name = doc.name ?: relativePath.substringAfterLast('/')
                FileNode(
                    name = name,
                    relativePath = relativePath.trim('/'),
                    uriString = doc.uri.toString(),
                    isDirectory = doc.isDirectory,
                    sizeBytes = if (doc.isDirectory) 0L else doc.length(),
                    extension = if (doc.isDirectory) "" else name.substringAfterLast('.', ""),
                    lastModified = doc.lastModified(),
                    canRead = doc.canRead(),
                    canWrite = doc.canWrite()
                )
            }
        }

    suspend fun getFileSize(treeUri: Uri, relativePath: String): Result<Long> =
        getFileInfo(treeUri, relativePath).map { it.sizeBytes }

    suspend fun readFile(
        treeUri: Uri,
        relativePath: String,
        maxBytes: Int = ProjectStorageOperations.DEFAULT_MAX_PREVIEW_BYTES
    ): Result<FileReadResult> = withContext(Dispatchers.IO) {
        runCatching {
            val node = getFileInfo(treeUri, relativePath).getOrThrow()
            require(!node.isDirectory) { "Cannot read a directory as a file." }
            readFileByNode(node, maxBytes).getOrThrow()
        }
    }

    suspend fun readFileByNode(
        node: FileNode,
        maxBytes: Int = ProjectStorageOperations.DEFAULT_MAX_PREVIEW_BYTES
    ): Result<FileReadResult> = withContext(Dispatchers.IO) {
        runCatching {
            val fileUri = Uri.parse(node.uriString)
            val doc = DocumentFile.fromSingleUri(context, fileUri)
            if (doc != null && doc.length() > maxBytes) {
                return@runCatching FileReadResult(node = node, isTooLarge = true)
            }
            if (node.extension.lowercase() in ProjectStorageOperations.BINARY_EXTENSIONS) {
                return@runCatching FileReadResult(node = node, isBinary = true)
            }
            val buffer = ByteArray(8192)
            val collected = ByteArrayOutputStream()
            context.contentResolver.openInputStream(fileUri)?.use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    if (collected.size() + read > maxBytes) {
                        return@runCatching FileReadResult(node = node, isTooLarge = true)
                    }
                    collected.write(buffer, 0, read)
                }
            } ?: error("Unable to open file stream. Access may have been revoked.")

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
    }

    suspend fun readFileChunk(
        treeUri: Uri,
        relativePath: String,
        startLine: Int = 1,
        maxLines: Int = 500,
        maxChunkBytes: Int = ProjectStorageOperations.DEFAULT_MAX_CHUNK_BYTES
    ): Result<FileReadResult> = withContext(Dispatchers.IO) {
        runCatching {
            val node = getFileInfo(treeUri, relativePath).getOrThrow()
            require(!node.isDirectory) { "Cannot read a directory as a file." }
            if (node.sizeBytes > maxChunkBytes) {
                return@runCatching FileReadResult(node = node, isTooLarge = true)
            }
            if (node.extension.lowercase() in ProjectStorageOperations.BINARY_EXTENSIONS) {
                return@runCatching FileReadResult(node = node, isBinary = true)
            }
            val fileUri = Uri.parse(node.uriString)
            val linesCollected = mutableListOf<String>()
            var totalLines = 0
            var usesCrLf = false
            var hasBom = false
            val safeStart = startLine.coerceAtLeast(1)
            val safeMaxLines = maxLines.coerceIn(50, 2000)

            context.contentResolver.openInputStream(fileUri)?.use { input ->
                val buffered = input.buffered()
                buffered.mark(4)
                val probe = ByteArray(4096)
                val probeRead = buffered.read(probe)
                if (probeRead > 0 && ProjectStorageOperations.isLikelyBinary(node.extension, probe, probeRead)) {
                    return@runCatching FileReadResult(node = node, isBinary = true)
                }
                hasBom = probeRead >= 3 &&
                    probe[0] == 0xEF.toByte() &&
                    probe[1] == 0xBB.toByte() &&
                    probe[2] == 0xBF.toByte()
                for (i in 0 until maxOf(0, probeRead - 1)) {
                    if (probe[i] == '\r'.code.toByte() && probe[i + 1] == '\n'.code.toByte()) {
                        usesCrLf = true
                        break
                    }
                }
            } ?: error("Unable to open file stream. Access may have been revoked.")

            context.contentResolver.openInputStream(fileUri)?.use { input ->
                val reader = input.bufferedReader(StandardCharsets.UTF_8)
                var lineIdx = 0
                var firstLine = true
                while (true) {
                    val line = reader.readLine() ?: break
                    lineIdx++
                    val cleanLine = if (firstLine && hasBom && line.startsWith("\uFEFF")) {
                        line.removePrefix("\uFEFF")
                    } else {
                        line
                    }
                    firstLine = false
                    if (lineIdx >= safeStart && linesCollected.size < safeMaxLines) {
                        linesCollected.add(cleanLine)
                    }
                }
                totalLines = lineIdx
            } ?: error("Unable to open file stream. Access may have been revoked.")

            val chunkEnd = if (linesCollected.isEmpty()) safeStart - 1 else safeStart + linesCollected.size - 1
            FileReadResult(
                node = node,
                content = linesCollected.joinToString("\n"),
                encodingName = if (hasBom) "UTF-8 BOM" else "UTF-8",
                usesCrLf = usesCrLf,
                hasBom = hasBom,
                isChunked = true,
                totalLineCount = totalLines,
                chunkStartLine = safeStart,
                chunkEndLine = chunkEnd
            )
        }
    }

    suspend fun readFileText(fileUri: Uri, maxBytes: Int = ProjectStorageOperations.DEFAULT_MAX_PREVIEW_BYTES): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val doc = DocumentFile.fromSingleUri(context, fileUri)
                val name = doc?.name ?: "file"
                val node = FileNode(
                    name = name,
                    relativePath = name,
                    uriString = fileUri.toString(),
                    isDirectory = false,
                    sizeBytes = doc?.length() ?: 0L,
                    extension = name.substringAfterLast('.', ""),
                    lastModified = doc?.lastModified() ?: 0L
                )
                val res = readFileByNode(node, maxBytes).getOrThrow()
                if (res.isTooLarge) error("File exceeds ${formatFileSize(maxBytes.toLong())} preview limit.")
                if (res.isBinary) error("Binary file cannot be displayed as UTF-8 text.")
                res.content
            }
        }

    suspend fun writeFile(treeUri: Uri, relativePath: String, content: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val root = DocumentFile.fromTreeUri(context, treeUri)
                    ?: error("Cannot access project root.")
                val doc = resolveEntry(root, relativePath)
                    ?: error("File not found: $relativePath")
                require(!doc.isDirectory) { "Target is a directory." }
                writeFileText(doc.uri, content).getOrThrow()
            }
        }

    suspend fun writeFileText(fileUri: Uri, content: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(fileUri, "wt")?.use { output ->
                    output.write(content.toByteArray(StandardCharsets.UTF_8))
                    output.flush()
                } ?: error("Unable to write to file. Check write permission.")
            }
        }

    suspend fun createFile(treeUri: Uri, relativeDir: String, fileName: String): Result<FileNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(fileName.isNotBlank() && !fileName.contains('/') && !fileName.contains('\\') && fileName != "..") {
                    "Invalid file name"
                }
                val root = DocumentFile.fromTreeUri(context, treeUri)
                    ?: error("Cannot access project root")
                val dir = ensureDirectoryPath(root, relativeDir)
                    ?: error("Target directory could not be resolved or created: $relativeDir")
                if (dir.findFile(fileName) != null) {
                    error("A file named '$fileName' already exists.")
                }
                val created = dir.createFile("application/octet-stream", fileName)
                    ?: error("Failed to create file '$fileName'")
                val prefix = relativeDir.trim('/').let { if (it.isEmpty()) "" else "$it/" }
                FileNode(
                    name = created.name ?: fileName,
                    relativePath = "$prefix$fileName",
                    uriString = created.uri.toString(),
                    isDirectory = false,
                    sizeBytes = 0L,
                    extension = fileName.substringAfterLast('.', ""),
                    lastModified = created.lastModified(),
                    canRead = created.canRead(),
                    canWrite = created.canWrite()
                )
            }
        }

    suspend fun createDirectory(treeUri: Uri, relativeDir: String, folderName: String): Result<FileNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(folderName.isNotBlank() && !folderName.contains('/') && !folderName.contains('\\') && folderName != "..") {
                    "Invalid folder name"
                }
                val root = DocumentFile.fromTreeUri(context, treeUri)
                    ?: error("Cannot access project root")
                val dir = ensureDirectoryPath(root, relativeDir)
                    ?: error("Target directory could not be resolved or created: $relativeDir")
                if (dir.findFile(folderName) != null) {
                    error("A folder named '$folderName' already exists.")
                }
                val created = dir.createDirectory(folderName)
                    ?: error("Failed to create folder '$folderName'")
                val prefix = relativeDir.trim('/').let { if (it.isEmpty()) "" else "$it/" }
                FileNode(
                    name = created.name ?: folderName,
                    relativePath = "$prefix$folderName",
                    uriString = created.uri.toString(),
                    isDirectory = true,
                    sizeBytes = 0L,
                    extension = "",
                    lastModified = created.lastModified(),
                    canRead = created.canRead(),
                    canWrite = created.canWrite()
                )
            }
        }

    suspend fun renameFile(treeUri: Uri, relativePath: String, newName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val root = DocumentFile.fromTreeUri(context, treeUri)
                    ?: error("Cannot access project root")
                val doc = resolveEntry(root, relativePath)
                    ?: error("Entry not found: $relativePath")
                renameEntry(doc.uri, newName).getOrThrow()
            }
        }

    suspend fun renameEntry(entryUri: Uri, newName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(newName.isNotBlank() && !newName.contains('/') && !newName.contains('\\') && newName != "..") {
                    "Invalid name"
                }
                val doc = DocumentFile.fromSingleUri(context, entryUri)
                    ?: error("Entry not found")
                if (!doc.renameTo(newName)) {
                    error("Rename failed on this storage provider.")
                }
            }
        }

    suspend fun deleteFile(treeUri: Uri, relativePath: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val segments = sanitizeRelativePath(relativePath)
                    ?: throw SecurityException("Invalid path: $relativePath")
                require(segments.isNotEmpty()) { "Cannot delete project root folder." }
                val root = DocumentFile.fromTreeUri(context, treeUri)
                    ?: error("Cannot access project root")
                val doc = resolveEntry(root, relativePath)
                    ?: error("Entry not found: $relativePath")
                deleteEntry(doc.uri).getOrThrow()
            }
        }

    suspend fun deleteEntry(entryUri: Uri): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val doc = DocumentFile.fromSingleUri(context, entryUri)
                    ?: error("Entry not found")
                if (!doc.delete()) {
                    error("Failed to delete entry.")
                }
            }
        }

    suspend fun searchFiles(
        treeUri: Uri,
        query: String,
        maxResults: Int = 80
    ): Result<List<FileNode>> = withContext(Dispatchers.IO) {
        runCatching {
            val q = query.trim().lowercase()
            if (q.isEmpty()) return@runCatching emptyList()
            val root = DocumentFile.fromTreeUri(context, treeUri)
                ?: error("Cannot access project root")
            val matches = mutableListOf<FileNode>()
            val ignoredDirs = setOf(".git", "node_modules", "build", ".gradle", "__pycache__", ".idea")

            fun walk(dir: DocumentFile, prefix: String, depth: Int) {
                if (matches.size >= maxResults || depth > 8) return
                for (doc in dir.listFiles()) {
                    if (matches.size >= maxResults) break
                    val name = doc.name ?: continue
                    val rel = if (prefix.isEmpty()) name else "$prefix/$name"
                    val isDir = doc.isDirectory
                    if (name.lowercase().contains(q)) {
                        matches.add(
                            FileNode(
                                name = name,
                                relativePath = rel,
                                uriString = doc.uri.toString(),
                                isDirectory = isDir,
                                sizeBytes = if (isDir) 0L else doc.length(),
                                extension = if (isDir) "" else name.substringAfterLast('.', ""),
                                lastModified = doc.lastModified(),
                                canRead = doc.canRead(),
                                canWrite = doc.canWrite()
                            )
                        )
                    }
                    if (isDir && name !in ignoredDirs) {
                        walk(doc, rel, depth + 1)
                    }
                }
            }
            walk(root, "", 0)
            matches
        }
    }

    private fun resolveDirectory(root: DocumentFile, relativePath: String): DocumentFile? {
        val segments = sanitizeRelativePath(relativePath) ?: return null
        var current: DocumentFile? = root
        for (segment in segments) {
            current = current?.findFile(segment)?.takeIf { it.isDirectory }
            if (current == null) return null
        }
        return current
    }

    private fun ensureDirectoryPath(root: DocumentFile, relativePath: String): DocumentFile? {
        val segments = sanitizeRelativePath(relativePath) ?: return null
        var current: DocumentFile? = root
        for (segment in segments) {
            val existing = current?.findFile(segment)
            current = when {
                existing == null -> current?.createDirectory(segment)
                existing.isDirectory -> existing
                else -> return null
            }
            if (current == null) return null
        }
        return current
    }

    private fun resolveEntry(root: DocumentFile, relativePath: String): DocumentFile? {
        val segments = sanitizeRelativePath(relativePath) ?: return null
        if (segments.isEmpty()) return root
        var current: DocumentFile? = root
        for (segment in segments) {
            current = current?.findFile(segment) ?: return null
        }
        return current
    }

    companion object {
        fun formatFileSize(bytes: Long): String {
            return when {
                bytes < 1024 -> "$bytes B"
                bytes < 1024 * 1024 -> "${bytes / 1024} KB"
                else -> String.format("%.1f MB", bytes / (1024f * 1024f))
            }
        }
    }
}
