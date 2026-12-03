package com.atoncode.app.core.agent

import com.atoncode.app.core.files.ProjectStorageOperations
import com.atoncode.app.domain.model.FileSortOrder
import kotlinx.serialization.json.JsonObject

internal fun createInspectionReadAndAnalysisTools(): List<AgentTool> = listOf(
    ListProjectFilesTool(),
    ListDirectoryTool(),
    GetProjectStructureTool(),
    GetProjectInfoTool(),
    SearchProjectFilesTool(),
    FindTextInFilesTool(),
    GetFileMetadataTool(),
    ReadFileTool(),
    ReadFileRangeTool(),
    ReadMultipleFilesTool(),
    AnalyzeFileTool(),
    InspectImportsTool(),
    FindReferencesTool(),
    DetectPossibleErrorsTool(),
    QuestionTool()
)

private fun requireStorage(context: AgentExecutionContext): Result<ProjectStorageOperations> =
    context.storage?.let { Result.success(it) }
        ?: Result.failure(
            IllegalStateException(
                buildString {
                    append("No active project folder is attached or folder permission was revoked")
                    context.projectDisplayPath?.takeIf { it.isNotBlank() }?.let { append(" (path: '$it')") }
                    append(".")
                }
            )
        )

private class ListProjectFilesTool : AgentTool {
    override val name = "list_project_files"
    override val description = "Recursively list files and folders in the active project (excluding build/.gradle/.git/node_modules by default)."
    override val operationKind = ToolOperationKind.SEARCH
    override val parametersSchema = schemaObject {
        put("subdirectory", propString("Optional relative subdirectory to list from (defaults to root)."))
        put("max_results", propInt("Maximum entries to return (1..500, default 200)."))
        put("include_hidden", propBoolean("Include dotfiles/hidden folders (default false)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> =
        args.str("subdirectory")?.takeIf { it.isNotBlank() }?.let { validateSafePath(it, allowEmptyRoot = true).map {} }
            ?: Result.success(Unit)

    override fun extractTargetPaths(args: JsonObject): List<String> =
        listOfNotNull(args.str("subdirectory")?.trim()?.takeIf { it.isNotEmpty() })

    override fun summarizeCall(args: JsonObject): String =
        "List project files${args.str("subdirectory")?.takeIf { it.isNotBlank() }?.let { " under $it" }.orEmpty()}"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val sub = args.str("subdirectory")?.trim()?.let {
            validateSafePathForContext(it, context.projectDisplayPath, allowEmptyRoot = true).getOrElse { e ->
                return AgentToolResult(name, false, "Invalid subdirectory", "", errorMessage = e.message)
            }
        }.orEmpty()
        val maxResults = args.optInt("max_results", 200, 1, 500)
        val includeHidden = args.optBool("include_hidden", false)

        val entries = collectProjectEntries(storage, startPath = sub, maxEntries = maxResults, includeHidden = includeHidden)
        val text = if (entries.isEmpty()) {
            "No files found${if (sub.isNotBlank()) " in '$sub'" else " in project"}."
        } else {
            entries.joinToString("\n") { node ->
                if (node.isDirectory) "[DIR]  ${node.relativePath}/"
                else "[FILE] ${node.relativePath} (${node.sizeBytes} bytes)"
            }
        }
        return AgentToolResult(name, true, "Listed ${entries.size} project entries", text, targetPath = sub.ifBlank { null })
    }
}

private class ListDirectoryTool : AgentTool {
    override val name = "list_directory"
    override val description = "List immediate files and subdirectories inside a project directory."
    override val operationKind = ToolOperationKind.SEARCH
    override val parametersSchema = schemaObject {
        put("path", propString("Relative directory path inside project (empty or '.' for project root)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> {
        val raw = args.str("path")?.trim().orEmpty()
        if (raw.isEmpty() || raw == ".") return Result.success(Unit)
        return validateSafePath(raw, allowEmptyRoot = true).map {}
    }

    override fun extractTargetPaths(args: JsonObject): List<String> =
        listOfNotNull(args.str("path")?.trim()?.takeIf { it.isNotEmpty() && it != "." })

    override fun summarizeCall(args: JsonObject): String {
        val p = args.str("path")?.trim().takeUnless { it.isNullOrBlank() || it == "." } ?: "project root"
        return "List directory $p"
    }

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val raw = args.str("path")?.trim().orEmpty().let { if (it == ".") "" else it }
        val clean = validateSafePathForContext(raw, context.projectDisplayPath, allowEmptyRoot = true).getOrElse {
            return AgentToolResult(name, false, "Invalid directory path", "", errorMessage = it.message)
        }
        val nodes = storage.listFiles(clean, FileSortOrder.NAME_ASC).getOrElse {
            return AgentToolResult(
                name, false, "Failed listing '$clean'", "",
                targetPath = clean,
                errorMessage = formatStorageToolError(context.projectDisplayPath, clean, it)
            )
        }
        val text = if (nodes.isEmpty()) {
            "Directory '${clean.ifBlank { "/" }}' is empty."
        } else {
            nodes.joinToString("\n") { n ->
                if (n.isDirectory) "dir   ${n.name}/"
                else "file  ${n.name} (${n.sizeBytes} B)"
            }
        }
        return AgentToolResult(name, true, "Found ${nodes.size} items in ${clean.ifBlank { "root" }}", text, targetPath = clean.ifBlank { null })
    }
}

private class GetProjectStructureTool : AgentTool {
    override val name = "get_project_structure"
    override val description = "Return a hierarchical tree view of the project directories and files."
    override val operationKind = ToolOperationKind.SEARCH
    override val parametersSchema = schemaObject {
        put("max_depth", propInt("Maximum folder depth (1..6, default 3)."))
        put("max_entries", propInt("Maximum entries to display (1..300, default 150)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = Result.success(Unit)
    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()
    override fun summarizeCall(args: JsonObject): String = "Inspect project directory tree"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val maxDepth = args.optInt("max_depth", 3, 1, 6)
        val maxEntries = args.optInt("max_entries", 150, 1, 300)
        val entries = collectProjectEntries(storage, maxEntries = maxEntries, maxDepth = maxDepth, includeHidden = false)
        val sb = StringBuilder()
        sb.appendLine("${context.projectName ?: "project"}/")
        entries.forEach { node ->
            val depth = node.relativePath.count { it == '/' }
            val indent = "  ".repeat(depth + 1)
            val suffix = if (node.isDirectory) "/" else " (${node.sizeBytes} B)"
            sb.appendLine("$indent${node.name}$suffix")
        }
        return AgentToolResult(name, true, "Mapped ${entries.size} entries (depth <= $maxDepth)", sb.toString().trimEnd())
    }
}

private class GetProjectInfoTool : AgentTool {
    override val name = "get_project_info"
    override val description = "Return active project name, description, workspace path, detected framework markers, and top-level files."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema = schemaObject {}

    override fun validateArguments(args: JsonObject): Result<Unit> = Result.success(Unit)
    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()
    override fun summarizeCall(args: JsonObject): String = "Inspect project metadata"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val topLevel = storage.listFiles("", FileSortOrder.NAME_ASC).getOrElse {
            return AgentToolResult(
                name, false, "Failed reading project root", "",
                errorMessage = formatStorageToolError(context.projectDisplayPath, "", it)
            )
        }
        val markerNames = setOf(
            "build.gradle", "build.gradle.kts", "settings.gradle.kts", "package.json",
            "Cargo.toml", "pyproject.toml", "requirements.txt", "pom.xml", "pubspec.yaml", "README.md"
        )
        val markers = topLevel.filter { it.name in markerNames }.map { it.name }
        val text = buildString {
            appendLine("Project Name: ${context.projectName ?: "Unknown"}")
            if (!context.projectDescription.isNullOrBlank()) {
                appendLine("Description: ${context.projectDescription}")
            }
            context.projectDisplayPath?.let { appendLine("Location: $it") }
            appendLine("Top-level Entries: ${topLevel.size}")
            if (markers.isNotEmpty()) {
                appendLine("Detected Markers: ${markers.joinToString(", ")}")
            }
            topLevel.take(40).forEach {
                appendLine("  - ${if (it.isDirectory) "${it.name}/" else it.name}")
            }
        }.trimEnd()
        return AgentToolResult(name, true, "Inspected project '${context.projectName ?: "workspace"}'", text)
    }
}

private class SearchProjectFilesTool : AgentTool {
    override val name = "search_project_files"
    override val description = "Search project file and directory names matching a query substring."
    override val operationKind = ToolOperationKind.SEARCH
    override val parametersSchema = schemaObject(required = listOf("query")) {
        put("query", propString("Case-insensitive filename or path substring to match."))
        put("max_results", propInt("Maximum matches to return (1..200, default 60)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = args.reqStr("query").map {}
    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()
    override fun summarizeCall(args: JsonObject): String = "Search filenames for '${args.str("query").orEmpty()}'"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val query = args.reqStr("query").getOrElse {
            return AgentToolResult(name, false, "Invalid query", "", errorMessage = it.message)
        }
        val maxResults = args.optInt("max_results", 60, 1, 200)
        val matches = storage.searchFiles(query, maxResults).getOrElse {
            return AgentToolResult(
                name, false, "Search failed", "",
                errorMessage = formatStorageToolError(context.projectDisplayPath, "", it)
            )
        }
        val text = if (matches.isEmpty()) {
            "No files or directories matched '$query'."
        } else {
            matches.joinToString("\n") { m ->
                if (m.isDirectory) "[DIR]  ${m.relativePath}/"
                else "[FILE] ${m.relativePath} (${m.sizeBytes} B)"
            }
        }
        return AgentToolResult(name, true, "Matched ${matches.size} files for '$query'", text)
    }
}

private class FindTextInFilesTool : AgentTool {
    override val name = "find_text_in_files"
    override val description = "Search inside text project files for a text pattern and return matching lines with line numbers."
    override val operationKind = ToolOperationKind.SEARCH
    override val parametersSchema = schemaObject(required = listOf("query")) {
        put("query", propString("Text substring to search for inside files."))
        put("case_sensitive", propBoolean("Whether search is case-sensitive (default false)."))
        put("subdirectory", propString("Optional subdirectory to restrict search."))
        put("max_results", propInt("Maximum matching lines to return (1..200, default 80)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> {
        args.reqStr("query").onFailure { return Result.failure(it) }
        args.str("subdirectory")?.takeIf { it.isNotBlank() }?.let {
            validateSafePath(it, allowEmptyRoot = true).onFailure { err -> return Result.failure(err) }
        }
        return Result.success(Unit)
    }

    override fun extractTargetPaths(args: JsonObject): List<String> =
        listOfNotNull(args.str("subdirectory")?.trim()?.takeIf { it.isNotEmpty() })

    override fun summarizeCall(args: JsonObject): String =
        "Find text '${args.str("query").orEmpty()}' in project"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val query = args.reqStr("query").getOrElse {
            return AgentToolResult(name, false, "Invalid query", "", errorMessage = it.message)
        }
        val caseSensitive = args.optBool("case_sensitive", false)
        val maxResults = args.optInt("max_results", 80, 1, 200)
        val sub = args.str("subdirectory")?.trim()?.let {
            if (it.isBlank()) "" else validateSafePathForContext(it, context.projectDisplayPath, allowEmptyRoot = true).getOrElse { e ->
                return AgentToolResult(name, false, "Invalid subdirectory", "", errorMessage = e.message)
            }
        }.orEmpty()

        val files = collectProjectEntries(storage, startPath = sub, maxEntries = 350).filter { !it.isDirectory }
        val hits = mutableListOf<String>()
        for (file in files) {
            if (hits.size >= maxResults) break
            if (AgentPermissionManager.isSensitiveProjectPath(file.relativePath)) continue
            val read = storage.readFile(file.relativePath, maxBytes = 256 * 1024).getOrNull() ?: continue
            if (read.isBinary || read.isTooLarge) continue
            val lines = read.content.split("\n")
            lines.forEachIndexed { idx, line ->
                if (hits.size < maxResults && line.contains(query, ignoreCase = !caseSensitive)) {
                    hits.add("${file.relativePath}:${idx + 1}: ${line.trim().take(160)}")
                }
            }
        }
        val text = if (hits.isEmpty()) "No matches found for '$query'." else hits.joinToString("\n")
        return AgentToolResult(name, true, "Found ${hits.size} matching lines for '$query'", text)
    }
}

private class GetFileMetadataTool : AgentTool {
    override val name = "get_file_metadata"
    override val description = "Get metadata for a project file or directory (size, extension, modified timestamp, permissions, line count)."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema = schemaObject(required = listOf("path")) {
        put("path", propString("Relative file or directory path inside project."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> =
        args.reqStr("path").flatMapPath().map {}

    override fun extractTargetPaths(args: JsonObject): List<String> =
        listOfNotNull(args.str("path")?.trim())

    override fun summarizeCall(args: JsonObject): String = "Inspect metadata for ${args.str("path").orEmpty()}"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val path = args.reqStr("path").flatMapPathForContext(context).getOrElse {
            return AgentToolResult(name, false, "Invalid path", "", errorMessage = it.message)
        }
        val info = storage.getFileInfo(path).getOrElse {
            return AgentToolResult(
                name, false, "Entry not found: $path", "",
                targetPath = path,
                errorMessage = formatStorageToolError(context.projectDisplayPath, path, it)
            )
        }
        val lineCount = if (!info.isDirectory && info.sizeBytes <= 256 * 1024) {
            storage.readFile(path, maxBytes = 256 * 1024).getOrNull()?.takeIf { !it.isBinary && !it.isTooLarge }
                ?.content?.split("\n")?.size
        } else null

        val text = buildString {
            appendLine("Path: ${info.relativePath}")
            appendLine("Type: ${if (info.isDirectory) "Directory" else "File"}")
            if (!info.isDirectory) {
                appendLine("Size: ${info.sizeBytes} bytes")
                appendLine("Extension: ${info.extension.ifBlank { "(none)" }}")
            }
            lineCount?.let { appendLine("Lines: $it") }
            appendLine("Readable: ${info.canRead} | Writable: ${info.canWrite}")
            appendLine("Last Modified (epoch ms): ${info.lastModified}")
        }.trimEnd()
        return AgentToolResult(name, true, "Read metadata for $path", text, targetPath = path)
    }
}

private class ReadFileTool : AgentTool {
    override val name = "read_file"
    override val description = "Read the UTF-8 text contents of a project file (numbered by lines, safely bounded)."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema = schemaObject(required = listOf("path")) {
        put("path", propString("Relative path of the file inside the project."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = args.reqStr("path").flatMapPath().map {}
    override fun extractTargetPaths(args: JsonObject): List<String> = listOfNotNull(args.str("path")?.trim())
    override fun summarizeCall(args: JsonObject): String = "Read ${args.str("path").orEmpty()}"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val path = args.reqStr("path").flatMapPathForContext(context).getOrElse {
            return AgentToolResult(name, false, "Invalid path", "", errorMessage = it.message)
        }
        val attemptedAbs = com.atoncode.app.core.files.ProjectPathResolver.resolveAttemptedAbsolutePath(context.projectDisplayPath, path)
        val read = storage.readFile(path).getOrElse {
            return AgentToolResult(
                name, false, "Cannot read '$path'", "",
                targetPath = path,
                errorMessage = formatStorageToolError(context.projectDisplayPath, path, it)
            )
        }
        if (read.isBinary) {
            return AgentToolResult(name, false, "Binary file skipped: $path", "", targetPath = path, errorMessage = "'$attemptedAbs' appears to be a binary file (${read.node.extension}).")
        }
        if (read.isTooLarge) {
            return AgentToolResult(name, false, "File too large: $path", "", targetPath = path, errorMessage = "'$attemptedAbs' exceeds max preview size (${read.node.sizeBytes} bytes). Use read_file_range if applicable.")
        }
        val lines = read.content.split("\n")
        val maxOutputLines = 600
        val shown = lines.take(maxOutputLines).mapIndexed { idx, l -> "L${idx + 1}: $l" }.joinToString("\n")
        val note = if (lines.size > maxOutputLines) "\n... (truncated at $maxOutputLines of ${lines.size} lines; use read_file_range for remaining lines)" else ""
        return AgentToolResult(name, true, "Read $path (${lines.size} lines)", "$shown$note", targetPath = path)
    }
}

private class ReadFileRangeTool : AgentTool {
    override val name = "read_file_range"
    override val description = "Read a specific 1-indexed inclusive line range from a project file."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema = schemaObject(required = listOf("path", "start_line", "end_line")) {
        put("path", propString("Relative path of the file inside the project."))
        put("start_line", propInt("1-indexed start line number."))
        put("end_line", propInt("1-indexed inclusive end line number."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> {
        args.reqStr("path").flatMapPath().onFailure { return Result.failure(it) }
        val start = args.optInt("start_line", -1, -1, Int.MAX_VALUE)
        val end = args.optInt("end_line", -1, -1, Int.MAX_VALUE)
        if (start < 1 || end < start) {
            return Result.failure(IllegalArgumentException("Require 1 <= start_line <= end_line (got $start..$end)."))
        }
        return Result.success(Unit)
    }

    override fun extractTargetPaths(args: JsonObject): List<String> = listOfNotNull(args.str("path")?.trim())
    override fun summarizeCall(args: JsonObject): String =
        "Read ${args.str("path").orEmpty()} (L${args.optInt("start_line", 1)}-${args.optInt("end_line", 1)})"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val path = args.reqStr("path").flatMapPathForContext(context).getOrElse {
            return AgentToolResult(name, false, "Invalid path", "", errorMessage = it.message)
        }
        val start = args.optInt("start_line", 1, 1, 1_000_000)
        val end = args.optInt("end_line", start, 1, 1_000_000)
        if (end < start) {
            return AgentToolResult(name, false, "Invalid line range", "", targetPath = path, errorMessage = "end_line ($end) must be >= start_line ($start).")
        }
        val attemptedAbs = com.atoncode.app.core.files.ProjectPathResolver.resolveAttemptedAbsolutePath(context.projectDisplayPath, path)
        val read = storage.readFile(path).getOrElse {
            return AgentToolResult(
                name, false, "Cannot read '$path'", "",
                targetPath = path,
                errorMessage = formatStorageToolError(context.projectDisplayPath, path, it)
            )
        }
        if (read.isBinary || read.isTooLarge) {
            return AgentToolResult(name, false, "Cannot read '$path'", "", targetPath = path, errorMessage = if (read.isBinary) "Binary file: '$attemptedAbs'." else "File exceeds preview byte limit: '$attemptedAbs'.")
        }
        val lines = read.content.split("\n")
        if (start > lines.size) {
            return AgentToolResult(name, false, "Line range out of bounds", "", targetPath = path, errorMessage = "start_line ($start) exceeds file length (${lines.size} lines) for '$attemptedAbs'.")
        }
        val clampedEnd = end.coerceAtMost(lines.size).coerceAtMost(start + 399)
        val slice = (start..clampedEnd).joinToString("\n") { ln -> "L$ln: ${lines[ln - 1]}" }
        return AgentToolResult(name, true, "Read $path lines $start..$clampedEnd of ${lines.size}", slice, targetPath = path)
    }
}

private class ReadMultipleFilesTool : AgentTool {
    override val name = "read_multiple_files"
    override val description = "Read multiple small project text files in a single call (up to 8 files)."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema = schemaObject(required = listOf("paths")) {
        put("paths", propStringArray("Array of project-relative file paths (max 8)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> {
        val list = args.reqStringList("paths", maxItems = 8).getOrElse { return Result.failure(it) }
        list.forEach { p -> validateSafePath(p).onFailure { return Result.failure(it) } }
        return Result.success(Unit)
    }

    override fun extractTargetPaths(args: JsonObject): List<String> =
        args.reqStringList("paths", maxItems = 8).getOrDefault(emptyList())

    override fun summarizeCall(args: JsonObject): String {
        val paths = extractTargetPaths(args)
        return "Read ${paths.size} files"
    }

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val paths = args.reqStringList("paths", maxItems = 8).getOrElse {
            return AgentToolResult(name, false, "Invalid paths", "", errorMessage = it.message)
        }
        val sections = mutableListOf<String>()
        var okCount = 0
        for (raw in paths) {
            val clean = validateSafePathForContext(raw, context.projectDisplayPath).getOrElse {
                sections.add("=== $raw ===\nERROR: ${it.message}")
                continue
            }
            val read = storage.readFile(clean, maxBytes = 256 * 1024).getOrElse {
                sections.add("=== $clean ===\nERROR: ${formatStorageToolError(context.projectDisplayPath, clean, it)}")
                continue
            }
            when {
                read.isBinary -> sections.add("=== $clean ===\nSKIPPED: Binary file")
                read.isTooLarge -> sections.add("=== $clean ===\nSKIPPED: Exceeds 256KB batch preview limit")
                else -> {
                    okCount++
                    val numbered = read.content.split("\n").take(250).mapIndexed { i, l -> "L${i + 1}: $l" }.joinToString("\n")
                    sections.add("=== $clean ===\n$numbered")
                }
            }
        }
        return AgentToolResult(
            toolName = name,
            isSuccess = okCount > 0,
            summary = "Read $okCount/${paths.size} files",
            outputText = sections.joinToString("\n\n"),
            targetPath = paths.firstOrNull(),
            errorMessage = if (okCount == 0) "Failed reading all requested files." else null
        )
    }
}

private class AnalyzeFileTool : AgentTool {
    override val name = "analyze_file"
    override val description = "Inspect package, imports, declared classes/functions, line count, and TODO/FIXME markers in a file."
    override val operationKind = ToolOperationKind.ANALYZE
    override val parametersSchema = schemaObject(required = listOf("path")) {
        put("path", propString("Relative path of the file to analyze."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = args.reqStr("path").flatMapPath().map {}
    override fun extractTargetPaths(args: JsonObject): List<String> = listOfNotNull(args.str("path")?.trim())
    override fun summarizeCall(args: JsonObject): String = "Analyze ${args.str("path").orEmpty()}"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val path = args.reqStr("path").flatMapPathForContext(context).getOrElse {
            return AgentToolResult(name, false, "Invalid path", "", errorMessage = it.message)
        }
        val read = storage.readFile(path).getOrElse {
            return AgentToolResult(
                name, false, "Cannot read '$path'", "",
                targetPath = path,
                errorMessage = formatStorageToolError(context.projectDisplayPath, path, it)
            )
        }
        if (read.isBinary || read.isTooLarge) {
            val attemptedAbs = com.atoncode.app.core.files.ProjectPathResolver.resolveAttemptedAbsolutePath(context.projectDisplayPath, path)
            return AgentToolResult(name, false, "Cannot analyze '$path'", "", targetPath = path, errorMessage = "Binary or oversized file: '$attemptedAbs'.")
        }
        return AgentToolResult(name, true, "Analyzed $path", CodeAnalysisHelper.analyzeFile(path, read.content), targetPath = path)
    }
}

private class InspectImportsTool : AgentTool {
    override val name = "inspect_imports"
    override val description = "Extract import/include statements with line numbers from a source file."
    override val operationKind = ToolOperationKind.ANALYZE
    override val parametersSchema = schemaObject(required = listOf("path")) {
        put("path", propString("Relative path of the file to inspect."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = args.reqStr("path").flatMapPath().map {}
    override fun extractTargetPaths(args: JsonObject): List<String> = listOfNotNull(args.str("path")?.trim())
    override fun summarizeCall(args: JsonObject): String = "Inspect imports in ${args.str("path").orEmpty()}"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val path = args.reqStr("path").flatMapPathForContext(context).getOrElse {
            return AgentToolResult(name, false, "Invalid path", "", errorMessage = it.message)
        }
        val read = storage.readFile(path).getOrElse {
            return AgentToolResult(
                name, false, "Cannot read '$path'", "",
                targetPath = path,
                errorMessage = formatStorageToolError(context.projectDisplayPath, path, it)
            )
        }
        if (read.isBinary || read.isTooLarge) {
            val attemptedAbs = com.atoncode.app.core.files.ProjectPathResolver.resolveAttemptedAbsolutePath(context.projectDisplayPath, path)
            return AgentToolResult(name, false, "Cannot inspect '$path'", "", targetPath = path, errorMessage = "Binary or oversized file: '$attemptedAbs'.")
        }
        val imports = CodeAnalysisHelper.extractImports(read.content)
        val text = if (imports.isEmpty()) "No import statements detected in $path." else imports.joinToString("\n")
        return AgentToolResult(name, true, "Found ${imports.size} imports in $path", text, targetPath = path)
    }
}

private class FindReferencesTool : AgentTool {
    override val name = "find_references"
    override val description = "Find identifier/symbol references across project source files."
    override val operationKind = ToolOperationKind.ANALYZE
    override val parametersSchema = schemaObject(required = listOf("symbol")) {
        put("symbol", propString("Symbol, class, method, or identifier name to locate."))
        put("max_results", propInt("Maximum matching references (1..200, default 80)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = args.reqStr("symbol").map {}
    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()
    override fun summarizeCall(args: JsonObject): String = "Find references to '${args.str("symbol").orEmpty()}'"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val symbol = args.reqStr("symbol").getOrElse {
            return AgentToolResult(name, false, "Invalid symbol", "", errorMessage = it.message)
        }
        val maxResults = args.optInt("max_results", 80, 1, 200)
        val isIdent = Regex("^[A-Za-z_][A-Za-z0-9_]*$").matches(symbol)
        val pattern = if (isIdent) Regex("\\b${Regex.escape(symbol)}\\b") else null

        val files = collectProjectEntries(storage, maxEntries = 350).filter { !it.isDirectory }
        val refs = mutableListOf<String>()
        for (file in files) {
            if (refs.size >= maxResults) break
            if (AgentPermissionManager.isSensitiveProjectPath(file.relativePath)) continue
            val read = storage.readFile(file.relativePath, maxBytes = 256 * 1024).getOrNull() ?: continue
            if (read.isBinary || read.isTooLarge) continue
            read.content.split("\n").forEachIndexed { idx, line ->
                if (refs.size < maxResults) {
                    val matched = pattern?.containsMatchIn(line) ?: line.contains(symbol)
                    if (matched) {
                        refs.add("${file.relativePath}:${idx + 1}: ${line.trim().take(160)}")
                    }
                }
            }
        }
        val text = if (refs.isEmpty()) "No references found for '$symbol'." else refs.joinToString("\n")
        return AgentToolResult(name, true, "Found ${refs.size} references to '$symbol'", text)
    }
}

private class DetectPossibleErrorsTool : AgentTool {
    override val name = "detect_possible_errors"
    override val description = "Run static heuristic checks on a file (delimiter balance, unclosed quotes/comments, JSON syntax). Not a full compiler."
    override val operationKind = ToolOperationKind.ANALYZE
    override val parametersSchema = schemaObject(required = listOf("path")) {
        put("path", propString("Relative path of the file to check."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> = args.reqStr("path").flatMapPath().map {}
    override fun extractTargetPaths(args: JsonObject): List<String> = listOfNotNull(args.str("path")?.trim())
    override fun summarizeCall(args: JsonObject): String = "Static check on ${args.str("path").orEmpty()}"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val path = args.reqStr("path").flatMapPathForContext(context).getOrElse {
            return AgentToolResult(name, false, "Invalid path", "", errorMessage = it.message)
        }
        val read = storage.readFile(path).getOrElse {
            return AgentToolResult(
                name, false, "Cannot read '$path'", "",
                targetPath = path,
                errorMessage = formatStorageToolError(context.projectDisplayPath, path, it)
            )
        }
        if (read.isBinary || read.isTooLarge) {
            val attemptedAbs = com.atoncode.app.core.files.ProjectPathResolver.resolveAttemptedAbsolutePath(context.projectDisplayPath, path)
            return AgentToolResult(name, false, "Cannot check '$path'", "", targetPath = path, errorMessage = "Binary or oversized file: '$attemptedAbs'.")
        }
        return AgentToolResult(name, true, "Checked $path", CodeAnalysisHelper.detectPossibleErrors(path, read.content), targetPath = path)
    }
}

private fun Result<String>.flatMapPath(): Result<String> = fold(
    onSuccess = { validateSafePath(it, allowEmptyRoot = false) },
    onFailure = { Result.failure(it) }
)

private fun Result<String>.flatMapPathForContext(context: AgentExecutionContext): Result<String> = fold(
    onSuccess = { validateSafePathForContext(it, context.projectDisplayPath, allowEmptyRoot = false) },
    onFailure = { Result.failure(it) }
)

internal class QuestionTool : AgentTool {
    override val name = "question"
    override val description = "Ask the user one or more clarifying or choice-based questions. Suspends the agent loop until the user answers or skips."
    override val operationKind = ToolOperationKind.ANALYZE
    override val parametersSchema: JsonObject = kotlinx.serialization.json.buildJsonObject {
        put("type", kotlinx.serialization.json.JsonPrimitive("object"))
        put("properties", kotlinx.serialization.json.buildJsonObject {
            put("questions", kotlinx.serialization.json.buildJsonObject {
                put("type", kotlinx.serialization.json.JsonPrimitive("array"))
                put("description", kotlinx.serialization.json.JsonPrimitive("List of questions to ask"))
                put("items", kotlinx.serialization.json.buildJsonObject {
                    put("type", kotlinx.serialization.json.JsonPrimitive("object"))
                    put("properties", kotlinx.serialization.json.buildJsonObject {
                        put("header", kotlinx.serialization.json.buildJsonObject {
                            put("type", kotlinx.serialization.json.JsonPrimitive("string"))
                            put("description", kotlinx.serialization.json.JsonPrimitive("Short topic or section header"))
                        })
                        put("question", kotlinx.serialization.json.buildJsonObject {
                            put("type", kotlinx.serialization.json.JsonPrimitive("string"))
                            put("description", kotlinx.serialization.json.JsonPrimitive("The question prompt text"))
                        })
                        put("options", kotlinx.serialization.json.buildJsonObject {
                            put("type", kotlinx.serialization.json.JsonPrimitive("array"))
                            put("description", kotlinx.serialization.json.JsonPrimitive("Available choices"))
                            put("items", kotlinx.serialization.json.buildJsonObject {
                                put("type", kotlinx.serialization.json.JsonPrimitive("object"))
                                put("properties", kotlinx.serialization.json.buildJsonObject {
                                    put("label", kotlinx.serialization.json.buildJsonObject {
                                        put("type", kotlinx.serialization.json.JsonPrimitive("string"))
                                        put("description", kotlinx.serialization.json.JsonPrimitive("Choice text"))
                                    })
                                    put("description", kotlinx.serialization.json.buildJsonObject {
                                        put("type", kotlinx.serialization.json.JsonPrimitive("string"))
                                        put("description", kotlinx.serialization.json.JsonPrimitive("Explanation"))
                                    })
                                })
                                put("required", kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("label")) })
                            })
                        })
                    })
                    put("required", kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("question")) })
                })
            })
        })
        put("required", kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("questions")) })
    }

    override fun validateArguments(args: JsonObject): Result<Unit> {
        val qArray = args["questions"] as? kotlinx.serialization.json.JsonArray
        if (qArray.isNullOrEmpty() && args["question"] == null && args["prompt"] == null) {
            return Result.failure(IllegalArgumentException("Tool 'question' requires a non-empty 'questions' array."))
        }
        return Result.success(Unit)
    }

    override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()

    override fun summarizeCall(args: JsonObject): String {
        val qArray = args["questions"] as? kotlinx.serialization.json.JsonArray
        val firstQ = qArray?.firstOrNull() as? JsonObject
        val qText = (firstQ?.get("question") as? kotlinx.serialization.json.JsonPrimitive)?.content
            ?: (args["question"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            ?: "User question"
        return "Question: $qText"
    }

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val qId = context.currentExecutionId ?: java.util.UUID.randomUUID().toString()
        val answer = context.questionAnswerer?.invoke(qId, args) ?: "The user dismissed the question."
        return AgentToolResult(
            toolName = name,
            isSuccess = true,
            summary = summarizeCall(args),
            outputText = answer
        )
    }
}

