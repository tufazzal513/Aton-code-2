package com.atoncode.app.core.files

import android.content.Context
import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileSortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class ProjectTemplate(val label: String, val summary: String) {
    EMPTY("Empty", "Clean directory with optional README"),
    ANDROID_COMPOSE("Android / Kotlin", "Kotlin Compose starter with Gradle files"),
    PYTHON("Python", "main.py, requirements.txt & .gitignore"),
    NODEJS("Node.js", "package.json, index.js & .gitignore"),
    STATIC_WEB("Static Web", "index.html, style.css & app.js")
}

data class IndexedProjectSummary(
    val previewFiles: List<FileNode>,
    val totalIndexedCount: Int,
    val totalSizeBytes: Long,
    val hasMore: Boolean,
    val gitBranch: String? = null
)

data class ZipImportSummary(
    val filesExtracted: Int,
    val totalBytes: Long
)

data class CopyProjectProgress(
    val filesProcessed: Int,
    val totalFilesEstimate: Int,
    val currentFile: String = ""
)

data class ImportLocalProjectResult(
    val destinationDir: File,
    val projectName: String,
    val filesCopied: Int,
    val totalBytes: Long,
    val alreadyInWorkspace: Boolean = false
)

data class ExternalDirEntry(
    val name: String,
    val absolutePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long
)

data class MigratedLegacyProject(
    val oldPath: String,
    val destinationDir: File,
    val projectName: String,
    val filesCopied: Int
)

data class LegacyMigrationResult(
    val migrated: List<MigratedLegacyProject>,
    val errors: List<String>,
    val originalsDeleted: Boolean = false
)

data class WorkspaceDiskStats(
    val totalBytes: Long,
    val subfolderCount: Int
)

object ProjectWorkspaceManager {

    const val DEFAULT_INDEX_LIMIT = 5000
    val IGNORED_INDEX_DIRS = setOf(".git", "build", "node_modules", ".gradle", ".idea", "__pycache__", ".aton-backup")
    val IMPORT_SKIP_DIRS = setOf("build", "node_modules", ".gradle")
    private val INVALID_NAME_REGEX = Regex("[/\\\\:*?\"<>|\\u0000]")

    fun resolveWorkspacesRoot(
        context: Context? = null,
        appFilesDir: File? = null,
        appExternalFilesDir: File? = null,
        hasAllFilesAccess: Boolean = false
    ): File {
        val fallbackBase = appExternalFilesDir?.let { File(it, "projects") }
            ?: context?.getExternalFilesDir("projects")
            ?: appFilesDir?.let { File(it, "projects") }
            ?: context?.filesDir?.let { File(it, "projects") }
        val resolved = ProjectPathResolver.resolveWorkspaceRoot(
            hasAllFilesAccess = hasAllFilesAccess,
            fallbackProjectsDir = fallbackBase
        )
        ProjectPathResolver.ensureWorkspaceRootDirectory(resolved)
        return resolved
    }

    fun validateProjectName(
        rawName: String,
        existingNames: Collection<String> = emptyList()
    ): String? {
        val trimmed = rawName.trim()
        if (trimmed.isBlank()) return "Project name is required."
        if (trimmed == "." || trimmed == "..") return "Project name cannot be '.' or '..'."
        if (INVALID_NAME_REGEX.containsMatchIn(trimmed)) {
            return "Project name contains invalid characters (/ \\ : * ? \" < > |)."
        }
        if (trimmed.length > 80) return "Project name must be 80 characters or fewer."
        if (existingNames.any { it.equals(trimmed, ignoreCase = true) }) {
            return "A project named '$trimmed' already exists."
        }
        return null
    }

    fun sanitizeUniqueDirectoryName(rawName: String, parentDir: File): String {
        val cleaned = rawName.trim()
            .replace(INVALID_NAME_REGEX, "-")
            .trim('.', ' ', '-')
            .ifBlank { "workspace" }
        var candidate = cleaned
        var suffix = 2
        while (File(parentDir, candidate).exists()) {
            candidate = "$cleaned-$suffix"
            suffix++
        }
        return candidate
    }

    suspend fun createLocalWorkspace(
        rootParentDir: File,
        name: String,
        description: String = "",
        template: ProjectTemplate = ProjectTemplate.EMPTY,
        createReadme: Boolean = true
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val nameError = validateProjectName(name)
            require(nameError == null) { nameError ?: "Invalid project name" }
            val ensuredRoot = ProjectPathResolver.ensureWorkspaceRootDirectory(rootParentDir)
            require(ensuredRoot.isReady) {
                ensuredRoot.errorMessage ?: "Cannot create workspace directory: ${rootParentDir.absolutePath}"
            }
            val projectDir = File(rootParentDir, name.trim())
            require(!projectDir.exists()) { "Folder '${projectDir.name}' already exists at ${rootParentDir.absolutePath}." }
            require(projectDir.mkdirs()) {
                "Unable to create directory '${projectDir.absolutePath}': mkdirs() failed."
            }

            val store = LocalDirectoryFileStore(projectDir)
            scaffoldTemplate(store, name.trim(), description.trim(), template, createReadme)
            ensureAtonMetadataStructure(store, name.trim(), template)
            projectDir
        }
    }

    /**
     * Copies a local project directory OR `.zip` archive from ANY readable device path into
     * `[workspaceRoot]/<uniqueName>`, skipping `build/`, `node_modules/`, `.gradle/` (and `.git/objects/`
     * only if [skipGitObjects] is true). Never overwrites existing folders.
     *
     * If [sourceFile] is already inside [workspaceRoot], returns success immediately with
     * `alreadyInWorkspace = true` and does not duplicate or prompt the user.
     */
    suspend fun copyProjectIntoWorkspace(
        sourceFile: File,
        workspaceRoot: File,
        requestedName: String? = null,
        skipGitObjects: Boolean = false,
        onProgress: (CopyProjectProgress) -> Unit = {}
    ): Result<ImportLocalProjectResult> = withContext(Dispatchers.IO) {
        runCatching {
            val sourcePath = sourceFile.absolutePath
            if (!sourceFile.exists()) {
                throw IllegalStateException("Cannot access '$sourcePath': not found.")
            }
            if (!sourceFile.canRead()) {
                throw SecurityException("Cannot access '$sourcePath': permission denied.")
            }

            val ensuredRoot = ProjectPathResolver.ensureWorkspaceRootDirectory(workspaceRoot)
            if (!ensuredRoot.isReady) {
                throw IllegalStateException(
                    ensuredRoot.errorMessage ?: "Cannot create workspace folder '${workspaceRoot.absolutePath}'."
                )
            }

            if (sourceFile.isDirectory &&
                ProjectPathResolver.isInsideWorkspace(sourceFile.canonicalPath, workspaceRoot.canonicalPath)
            ) {
                return@runCatching ImportLocalProjectResult(
                    destinationDir = sourceFile.canonicalFile,
                    projectName = sourceFile.name.ifBlank { "Project" },
                    filesCopied = 0,
                    totalBytes = 0L,
                    alreadyInWorkspace = true
                )
            }

            val baseNameRaw = requestedName?.trim()?.takeIf { it.isNotEmpty() }
                ?: if (sourceFile.isFile && sourceFile.name.endsWith(".zip", ignoreCase = true)) {
                    sourceFile.name.dropLast(4)
                } else {
                    sourceFile.name
                }
            val uniqueDirName = sanitizeUniqueDirectoryName(baseNameRaw, workspaceRoot)
            val destDir = File(workspaceRoot, uniqueDirName)

            if (sourceFile.isFile) {
                require(sourceFile.name.endsWith(".zip", ignoreCase = true)) {
                    "Source file '$sourcePath' is not a directory or .zip archive."
                }
                val zipSummary = FileInputStream(sourceFile).use { fis ->
                    extractZipSafe(
                        zipInputStream = fis,
                        destDir = destDir,
                        skipDirs = IMPORT_SKIP_DIRS,
                        skipGitObjects = skipGitObjects,
                        onProgress = { extracted ->
                            onProgress(CopyProjectProgress(extracted, extracted, sourceFile.name))
                        }
                    ).getOrThrow()
                }
                return@runCatching ImportLocalProjectResult(
                    destinationDir = destDir,
                    projectName = uniqueDirName,
                    filesCopied = zipSummary.filesExtracted,
                    totalBytes = zipSummary.totalBytes,
                    alreadyInWorkspace = false
                )
            }

            require(destDir.mkdirs() || destDir.isDirectory) {
                "Unable to create destination project folder '${destDir.absolutePath}': permission denied."
            }

            val filesToCopy = mutableListOf<Pair<File, String>>()
            fun collect(dir: File, relPrefix: String, insideGitDir: Boolean) {
                val children = dir.listFiles().orEmpty()
                for (child in children) {
                    if (Files.isSymbolicLink(child.toPath())) continue
                    val name = child.name
                    val rel = if (relPrefix.isEmpty()) name else "$relPrefix/$name"
                    if (child.isDirectory) {
                        if (name in IMPORT_SKIP_DIRS) continue
                        if (skipGitObjects && insideGitDir && name == "objects") continue
                        collect(child, rel, insideGitDir || name == ".git")
                    } else {
                        filesToCopy.add(child to rel)
                    }
                }
            }
            collect(sourceFile, "", sourceFile.name == ".git")

            val total = filesToCopy.size.coerceAtLeast(1)
            var copiedCount = 0
            var totalBytes = 0L
            val buf = ByteArray(16 * 1024)

            for ((src, rel) in filesToCopy) {
                val dst = File(destDir, rel)
                dst.parentFile?.mkdirs()
                FileInputStream(src).use { input ->
                    FileOutputStream(dst).use { output ->
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            output.write(buf, 0, r)
                            totalBytes += r
                        }
                    }
                }
                copiedCount++
                if (copiedCount == 1 || copiedCount == filesToCopy.size || copiedCount % 20 == 0) {
                    onProgress(CopyProjectProgress(copiedCount, total, rel))
                }
            }

            ImportLocalProjectResult(
                destinationDir = destDir,
                projectName = uniqueDirName,
                filesCopied = copiedCount,
                totalBytes = totalBytes,
                alreadyInWorkspace = false
            )
        }
    }

    suspend fun listExternalDirectory(
        dirPath: String,
        maxEntries: Int = 200
    ): Result<List<ExternalDirEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val resolved = ProjectPathResolver.resolveAbsolutePath(dirPath)
                ?: throw IllegalArgumentException("Invalid directory path: '$dirPath'")
            val dir = File(resolved)
            if (!dir.exists()) {
                throw IllegalStateException("Cannot access '$resolved': not found.")
            }
            if (!dir.isDirectory) {
                throw IllegalStateException("Cannot list '$resolved': not a directory.")
            }
            if (!dir.canRead()) {
                throw SecurityException("Cannot list '$resolved': permission denied.")
            }
            val rawChildren = dir.listFiles()
                ?: throw SecurityException("Cannot list '$resolved': permission denied.")
            rawChildren
                .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
                .take(maxEntries)
                .map { f ->
                    ExternalDirEntry(
                        name = f.name,
                        absolutePath = f.absolutePath,
                        isDirectory = f.isDirectory,
                        sizeBytes = if (f.isDirectory) 0L else f.length()
                    )
                }
        }
    }

    suspend fun listLegacyProjects(legacyRoot: File): List<File> = withContext(Dispatchers.IO) {
        if (!legacyRoot.exists() || !legacyRoot.isDirectory || !legacyRoot.canRead()) {
            return@withContext emptyList()
        }
        legacyRoot.listFiles().orEmpty()
            .filter { it.isDirectory && !it.name.startsWith(".") }
            .sortedBy { it.name.lowercase() }
    }

    suspend fun migrateLegacyProjects(
        legacyRoot: File,
        targetRoot: File,
        deleteOriginals: Boolean = false
    ): Result<LegacyMigrationResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (!legacyRoot.exists() || !legacyRoot.isDirectory) {
                return@runCatching LegacyMigrationResult(emptyList(), listOf("Legacy folder '${legacyRoot.absolutePath}': not found."))
            }
            if (!legacyRoot.canRead()) {
                return@runCatching LegacyMigrationResult(emptyList(), listOf("Legacy folder '${legacyRoot.absolutePath}': permission denied."))
            }
            val ensured = ProjectPathResolver.ensureWorkspaceRootDirectory(targetRoot)
            require(ensured.isReady) {
                ensured.errorMessage ?: "Cannot create target workspace '${targetRoot.absolutePath}'."
            }

            val dirs = listLegacyProjects(legacyRoot)
            val migrated = mutableListOf<MigratedLegacyProject>()
            val errors = mutableListOf<String>()

            if (dirs.isEmpty()) {
                val hasLooseFiles = legacyRoot.listFiles().orEmpty().any { !it.name.startsWith(".") }
                if (hasLooseFiles) {
                    copyProjectIntoWorkspace(
                        sourceFile = legacyRoot,
                        workspaceRoot = targetRoot,
                        requestedName = "AtonCode-migrated"
                    ).fold(
                        onSuccess = { res ->
                            migrated += MigratedLegacyProject(
                                oldPath = legacyRoot.absolutePath,
                                destinationDir = res.destinationDir,
                                projectName = res.projectName,
                                filesCopied = res.filesCopied
                            )
                            if (deleteOriginals) {
                                runCatching { legacyRoot.deleteRecursively() }
                            }
                        },
                        onFailure = { err ->
                            errors += err.message ?: "Failed migrating '${legacyRoot.absolutePath}'."
                        }
                    )
                }
            } else {
                for (src in dirs) {
                    copyProjectIntoWorkspace(
                        sourceFile = src,
                        workspaceRoot = targetRoot,
                        requestedName = src.name
                    ).fold(
                        onSuccess = { res ->
                            migrated += MigratedLegacyProject(
                                oldPath = src.absolutePath,
                                destinationDir = res.destinationDir,
                                projectName = res.projectName,
                                filesCopied = res.filesCopied
                            )
                            if (deleteOriginals) {
                                runCatching { src.deleteRecursively() }
                            }
                        },
                        onFailure = { err ->
                            errors += "${src.absolutePath}: ${err.message ?: "migration failed"}"
                        }
                    )
                }
                if (deleteOriginals && errors.isEmpty()) {
                    val remaining = legacyRoot.listFiles().orEmpty()
                    if (remaining.isEmpty()) {
                        runCatching { legacyRoot.delete() }
                    }
                }
            }

            LegacyMigrationResult(
                migrated = migrated,
                errors = errors,
                originalsDeleted = deleteOriginals && errors.isEmpty()
            )
        }
    }

    suspend fun computeDirectoryStats(root: File): WorkspaceDiskStats = withContext(Dispatchers.IO) {
        if (!root.exists() || !root.isDirectory) return@withContext WorkspaceDiskStats(0L, 0)
        var bytes = 0L
        var subfolders = 0
        val children = root.listFiles().orEmpty()
        children.forEach { child ->
            if (child.isDirectory && !child.name.startsWith(".")) subfolders++
        }
        val stack = ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val cur = stack.removeFirst()
            cur.listFiles().orEmpty().forEach { f ->
                if (!Files.isSymbolicLink(f.toPath())) {
                    if (f.isDirectory) stack.add(f)
                    else bytes += f.length()
                }
            }
        }
        WorkspaceDiskStats(totalBytes = bytes, subfolderCount = subfolders)
    }

    suspend fun ensureAtonMetadataStructure(
        storage: ProjectStorageOperations,
        projectName: String,
        template: ProjectTemplate = ProjectTemplate.EMPTY
    ) {
        runCatching {
            storage.createDirectory(".aton/commands")
            storage.createDirectory(".aton/skills")
            val escapedName = projectName.replace("\"", "\\\"")
            val atonJson = """
                {
                  "project": "$escapedName",
                  "template": "${template.name}",
                  "permission": {}
                }
            """.trimIndent() + "\n"
            storage.createFile(".aton/aton.json", atonJson)
        }
    }

    suspend fun scaffoldTemplate(
        storage: ProjectStorageOperations,
        projectName: String,
        description: String,
        template: ProjectTemplate,
        createReadme: Boolean
    ) {
        if (createReadme || template != ProjectTemplate.EMPTY) {
            val readmeText = buildString {
                appendLine("# $projectName")
                if (description.isNotBlank()) {
                    appendLine()
                    appendLine(description)
                }
                appendLine()
                appendLine("Template: ${template.label}")
            }
            storage.createFile("README.md", readmeText)
        }
        when (template) {
            ProjectTemplate.EMPTY -> Unit
            ProjectTemplate.ANDROID_COMPOSE -> {
                storage.createFile(".gitignore", ".gradle/\nbuild/\nlocal.properties\n*.iml\n.idea/\n")
                storage.createFile(
                    "settings.gradle.kts",
                    "rootProject.name = \"$projectName\"\ninclude(\":app\")\n"
                )
                storage.createFile(
                    "app/build.gradle.kts",
                    """
                    plugins {
                        id("com.android.application")
                        id("org.jetbrains.kotlin.android")
                    }

                    android {
                        namespace = "com.example.app"
                        compileSdk = 35
                        defaultConfig {
                            applicationId = "com.example.app"
                            minSdk = 26
                            targetSdk = 35
                            versionCode = 1
                            versionName = "1.0"
                        }
                        buildFeatures { compose = true }
                    }
                    """.trimIndent() + "\n"
                )
                storage.createFile(
                    "app/src/main/kotlin/MainActivity.kt",
                    """
                    package com.example.app

                    import androidx.compose.material3.Text
                    import androidx.compose.runtime.Composable

                    @Composable
                    fun Greeting(name: String) {
                        Text(text = "Hello ${'$'}name!")
                    }
                    """.trimIndent() + "\n"
                )
            }
            ProjectTemplate.PYTHON -> {
                storage.createFile(".gitignore", "__pycache__/\n*.py[cod]\n.venv/\ndist/\n")
                storage.createFile("requirements.txt", "# Add dependencies here\n")
                storage.createFile(
                    "main.py",
                    """
                    def main() -> None:
                        print("Hello from $projectName!")


                    if __name__ == "__main__":
                        main()
                    """.trimIndent() + "\n"
                )
            }
            ProjectTemplate.NODEJS -> {
                storage.createFile(".gitignore", "node_modules/\ndist/\n.env\n")
                storage.createFile(
                    "package.json",
                    """
                    {
                      "name": "${projectName.lowercase().replace(" ", "-")}",
                      "version": "1.0.0",
                      "type": "module",
                      "main": "index.js",
                      "scripts": {
                        "start": "node index.js"
                      }
                    }
                    """.trimIndent() + "\n"
                )
                storage.createFile(
                    "index.js",
                    "console.log(\"Hello from $projectName!\");\n"
                )
            }
            ProjectTemplate.STATIC_WEB -> {
                storage.createFile(
                    "index.html",
                    """
                    <!DOCTYPE html>
                    <html lang="en">
                    <head>
                      <meta charset="UTF-8" />
                      <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                      <title>$projectName</title>
                      <link rel="stylesheet" href="style.css" />
                    </head>
                    <body>
                      <main>
                        <h1>$projectName</h1>
                        <p id="status">Ready</p>
                      </main>
                      <script src="app.js"></script>
                    </body>
                    </html>
                    """.trimIndent() + "\n"
                )
                storage.createFile(
                    "style.css",
                    "body { font-family: system-ui, sans-serif; margin: 2rem; background: #101418; color: #e6edf3; }\n"
                )
                storage.createFile(
                    "app.js",
                    "document.getElementById('status').textContent = 'Running cleanly.';\n"
                )
            }
        }
    }

    suspend fun indexProject(
        storage: ProjectStorageOperations,
        limit: Int = DEFAULT_INDEX_LIMIT,
        maxDepth: Int = 12
    ): IndexedProjectSummary = withContext(Dispatchers.IO) {
        val collected = ArrayList<FileNode>(minOf(limit, 512))
        var totalFiles = 0
        var totalBytes = 0L
        var hasMore = false

        val queue = ArrayDeque<Pair<String, Int>>()
        queue.add("" to 0)
        while (queue.isNotEmpty()) {
            val (dirPath, depth) = queue.removeFirst()
            if (depth > maxDepth) continue
            val children = storage.listFiles(dirPath, FileSortOrder.NAME_ASC).getOrNull().orEmpty()
            for (node in children) {
                if (node.isDirectory) {
                    if (node.name !in IGNORED_INDEX_DIRS && !node.name.startsWith(".aton")) {
                        queue.add(node.relativePath to (depth + 1))
                    }
                } else {
                    totalFiles++
                    totalBytes += node.sizeBytes
                    if (collected.size < limit) {
                        collected.add(node)
                    } else {
                        hasMore = true
                    }
                }
            }
        }

        val branch = readGitBranch(storage)
        IndexedProjectSummary(
            previewFiles = collected,
            totalIndexedCount = totalFiles,
            totalSizeBytes = totalBytes,
            hasMore = hasMore,
            gitBranch = branch
        )
    }

    suspend fun readGitBranch(storage: ProjectStorageOperations): String? = withContext(Dispatchers.IO) {
        val headText = storage.readFile(".git/HEAD", maxBytes = 4096).getOrNull()?.content?.trim()
            ?: return@withContext null
        when {
            headText.startsWith("ref:", ignoreCase = true) -> {
                headText.substringAfter(':').trim()
                    .removePrefix("refs/heads/")
                    .takeIf { it.isNotBlank() }
            }
            headText.length >= 7 -> "detached@${headText.take(7)}"
            else -> null
        }
    }

    /**
     * Extracts a ZIP archive into [destDir] with strict Zip-Slip canonical path validation.
     */
    suspend fun extractZipSafe(
        zipInputStream: InputStream,
        destDir: File,
        maxEntries: Int = 20_000,
        maxTotalBytes: Long = 512L * 1024L * 1024L,
        skipDirs: Set<String> = emptySet(),
        skipGitObjects: Boolean = false,
        onProgress: (filesExtracted: Int) -> Unit = {}
    ): Result<ZipImportSummary> = withContext(Dispatchers.IO) {
        runCatching {
            if (!destDir.exists()) {
                require(destDir.mkdirs()) { "Unable to create destination directory ${destDir.absolutePath}" }
            }
            val canonicalDest = destDir.canonicalFile
            val canonicalPrefix = canonicalDest.path + File.separator
            var entriesCount = 0
            var filesExtracted = 0
            var totalBytes = 0L
            val buffer = ByteArray(16 * 1024)

            ZipInputStream(BufferedInputStream(zipInputStream)).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    entriesCount++
                    require(entriesCount <= maxEntries) { "ZIP archive exceeds maximum $maxEntries entries." }
                    val rawEntryName = entry.name.replace('\\', '/')
                    if (rawEntryName.isNotBlank() && !rawEntryName.startsWith("__MACOSX/")) {
                        val outFile = File(canonicalDest, rawEntryName).canonicalFile
                        if (outFile.path != canonicalDest.path && !outFile.path.startsWith(canonicalPrefix)) {
                            throw SecurityException("Blocked unsafe ZIP path traversal entry: ${entry.name}")
                        }
                        val segments = rawEntryName.trim('/').split('/').filter { it.isNotEmpty() }
                        val shouldSkip = segments.any { it in skipDirs } ||
                            (skipGitObjects && segments.windowed(2).any { it[0] == ".git" && it[1] == "objects" })
                        if (!shouldSkip) {
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    while (true) {
                                        val read = zis.read(buffer)
                                        if (read <= 0) break
                                        totalBytes += read
                                        require(totalBytes <= maxTotalBytes) { "ZIP uncompressed payload exceeds size limit." }
                                        fos.write(buffer, 0, read)
                                    }
                                }
                                filesExtracted++
                                if (filesExtracted == 1 || filesExtracted % 25 == 0) {
                                    onProgress(filesExtracted)
                                }
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            // If archive wrapped everything inside a single subdirectory, flatten one level cleanly
            val topChildren = canonicalDest.listFiles().orEmpty()
            if (topChildren.size == 1 && topChildren[0].isDirectory) {
                val innerRoot = topChildren[0]
                val innerItems = innerRoot.listFiles().orEmpty()
                if (innerItems.isNotEmpty()) {
                    val tempHolder = File(canonicalDest.parentFile, ".aton_flatten_${System.nanoTime()}")
                    if (innerRoot.renameTo(tempHolder)) {
                        tempHolder.listFiles().orEmpty().forEach { child ->
                            child.renameTo(File(canonicalDest, child.name))
                        }
                        tempHolder.deleteRecursively()
                    }
                }
            }

            onProgress(filesExtracted)
            ZipImportSummary(filesExtracted = filesExtracted, totalBytes = totalBytes)
        }
    }

    /**
     * Writes the project workspace to [outputStream] as a ZIP archive, excluding transient build caches.
     */
    suspend fun exportWorkspaceToZip(
        storage: ProjectStorageOperations,
        outputStream: OutputStream
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val summary = indexProject(storage, limit = 25_000, maxDepth = 16)
            var count = 0
            ZipOutputStream(BufferedOutputStream(outputStream)).use { zos ->
                for (node in summary.previewFiles) {
                    if (node.isDirectory) continue
                    val read = storage.readFile(node.relativePath, maxBytes = 8 * 1024 * 1024).getOrNull()
                    if (read != null && !read.isTooLarge && !read.isBinary) {
                        val zipEntry = ZipEntry(node.relativePath)
                        zos.putNextEntry(zipEntry)
                        zos.write(read.content.toByteArray(StandardCharsets.UTF_8))
                        zos.closeEntry()
                        count++
                    }
                }
            }
            count
        }
    }
}
