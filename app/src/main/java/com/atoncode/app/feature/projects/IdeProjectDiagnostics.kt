package com.atoncode.app.feature.projects

import com.atoncode.app.core.files.ProjectStorageOperations
import com.atoncode.app.core.files.ProjectTreeEngine
import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.feature.editor.CodeDiagnostic
import com.atoncode.app.feature.editor.CodeDiagnosticsAnalyzer
import com.atoncode.app.feature.editor.CodeLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ProjectDiagnosticItem(
    val relativePath: String,
    val diagnostic: CodeDiagnostic
)

data class ProjectDiagnosticsScanResult(
    val items: List<ProjectDiagnosticItem>,
    val scannedFileCount: Int,
    val capped: Boolean = false
)

/**
 * Bounded project-wide static diagnostics scanner running on Dispatchers.IO.
 * Uses [CodeDiagnosticsAnalyzer] across project source files and honors open editor buffers.
 */
object ProjectProblemsScanner {

    private const val MAX_FILE_BYTES = 150 * 1024L
    private const val DEFAULT_MAX_FILES = 150
    private const val DEFAULT_MAX_DIAGNOSTICS = 300

    private val analyzableExtensions = setOf(
        "kt", "kts", "java", "py", "js", "jsx", "mjs", "ts", "tsx",
        "json", "html", "htm", "xml", "css", "scss", "yaml", "yml", "sql", "md", "markdown"
    )

    suspend fun scanProject(
        storage: ProjectStorageOperations,
        knownFiles: List<FileNode>,
        openTabOverrides: Map<String, String> = emptyMap(),
        includeIgnored: Boolean = false,
        maxFiles: Int = DEFAULT_MAX_FILES,
        maxDiagnosticsTotal: Int = DEFAULT_MAX_DIAGNOSTICS
    ): ProjectDiagnosticsScanResult = withContext(Dispatchers.IO) {
        val candidates = knownFiles.asSequence()
            .filter { !it.isDirectory }
            .distinctBy { it.relativePath }
            .filter { node ->
                (includeIgnored || !ProjectTreeEngine.isHiddenOrIgnoredPath(node.relativePath)) &&
                    node.extension.lowercase() in analyzableExtensions &&
                    node.sizeBytes <= MAX_FILE_BYTES
            }
            .take(maxFiles)
            .toList()

        val items = ArrayList<ProjectDiagnosticItem>()
        var scannedCount = 0
        var capped = false

        for (node in candidates) {
            if (items.size >= maxDiagnosticsTotal) {
                capped = true
                break
            }
            val lang = CodeLanguage.fromExtension(node.extension)
            val content = openTabOverrides[node.relativePath] ?: run {
                val read = storage.readFile(node.relativePath, MAX_FILE_BYTES.toInt()).getOrNull()
                if (read == null || read.isBinary || read.isTooLarge) null else read.content
            } ?: continue

            scannedCount++
            val fileDiags = CodeDiagnosticsAnalyzer.analyze(content, lang)
            for (diag in fileDiags) {
                if (items.size >= maxDiagnosticsTotal) {
                    capped = true
                    break
                }
                items.add(ProjectDiagnosticItem(relativePath = node.relativePath, diagnostic = diag))
            }
        }

        ProjectDiagnosticsScanResult(
            items = items,
            scannedFileCount = scannedCount,
            capped = capped
        )
    }
}
