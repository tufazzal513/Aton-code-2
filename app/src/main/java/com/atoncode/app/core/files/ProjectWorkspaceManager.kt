package com.atoncode.app.core.files

import android.content.Context
import android.os.Build
import android.os.Environment
import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileSortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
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

object ProjectWorkspaceManager {

    const val DEFAULT_INDEX_LIMIT = 5000
    val IGNORED_INDEX_DIRS = setOf(".git", "build", "node_modules", ".gradle", ".idea", "__pycache__", ".aton-backup")
    private val INVALID_NAME_REGEX = Regex("[/\\\\:*?\"<>|\\u0000]")

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            true
        }
    }

    fun resolveWorkspacesRoot(
        context: Context? = null,
        appFilesDir: File? = null,
        appExternalFilesDir: File? = null
    ): File {
        if (hasAllFilesAccess()) {
            val sharedRoot = File("/storage/emulated/0/AtonCode")
            if (sharedRoot.exists() && sharedRoot.isDirectory && sharedRoot.canWrite()) {
                return sharedRoot
            }
            if (!sharedRoot.exists()) {
                val created = runCatching { sharedRoot.mkdirs() }.getOrDefault(false)
                if (created && sharedRoot.canWrite()) return sharedRoot
            }
        }
        val ext = appExternalFilesDir ?: context?.getExternalFilesDir(null)
        val base = ext ?: appFilesDir ?: context?.filesDir ?: File(System.getProperty("java.io.tmpdir"), "aton_projects")
        return File(base, "projects").apply { mkdirs() }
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
            if (!rootParentDir.exists()) {
                require(rootParentDir.mkdirs()) { "Cannot create workspaces directory: ${rootParentDir.absolutePath}" }
            }
            val projectDir = File(rootParentDir, name.trim())
            require(!projectDir.exists()) { "Folder '${projectDir.name}' already exists at ${rootParentDir.absolutePath}." }
            require(projectDir.mkdirs()) { "Unable to create directory: ${projectDir.absolutePath}" }

            val store = LocalDirectoryFileStore(projectDir)
            scaffoldTemplate(store, name.trim(), description.trim(), template, createReadme)
            ensureAtonMetadataStructure(store, name.trim(), template)
            projectDir
        }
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
