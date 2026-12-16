package com.atoncode.app.core.agent

import com.atoncode.app.core.files.PathSanitizer
import com.atoncode.app.core.files.ProjectStorageOperations
import kotlinx.serialization.json.JsonObject

internal fun createMutationTools(): List<AgentTool> = listOf(
    CreateFileTool(),
    CreateDirectoryTool(),
    WriteFileTool(),
    ReplaceTextTool(),
    InsertTextTool(),
    DeleteFileTool(),
    RenameFileTool()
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

private class CreateFileTool : AgentTool {
    override val name = "create_file"
    override val description = "Create a new file inside the active project. Fails if the file already exists."
    override val operationKind = ToolOperationKind.CREATE
    override val parametersSchema = schemaObject(required = listOf("path")) {
        put("path", propString("Relative path of the new file to create."))
        put("content", propString("Initial UTF-8 text content for the file (optional)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> =
        args.reqStr("path").fold(onSuccess = { validateSafePath(it).map {} }, onFailure = { Result.failure(it) })

    override fun extractTargetPaths(args: JsonObject): List<String> = listOfNotNull(args.str("path")?.trim())
    override fun summarizeCall(args: JsonObject): String = "Create file ${args.str("path").orEmpty()}"

    override suspend fun previewDiff(args: JsonObject, context: AgentExecutionContext): FileDiffSummary? {
        val path = args.str("path")?.let { validateSafePath(it).getOrNull() } ?: return null
        val content = args.str("content").orEmpty()
        return DiffEngine.generateDiff(path, null, content, "CREATE")
    }

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val path = args.reqStr("path").fold(
            onSuccess = { validateSafePathForContext(it, context.projectDisplayPath) },
            onFailure = { Result.failure(it) }
        ).getOrElse { return AgentToolResult(name, false, "Invalid path", "", errorMessage = it.message) }
        val attemptedAbs = com.atoncode.app.core.files.ProjectPathResolver.resolveAttemptedAbsolutePath(context.projectDisplayPath, path)
        val content = args.str("content").orEmpty()

        if (storage.getFileInfo(path).isSuccess) {
            return AgentToolResult(
                name, false, "File already exists: $path", "",
                targetPath = path,
                errorMessage = "File '$attemptedAbs' already exists. Use write_file or replace_text to modify it."
            )
        }

        storage.createFile(path, content).getOrElse {
            return AgentToolResult(
                name, false, "Create failed: $path", "",
                targetPath = path,
                errorMessage = formatStorageToolError(context.projectDisplayPath, path, it)
            )
        }

        val verified = storage.readFile(path).getOrNull()
        val expectedHash = DiffEngine.sha256Hex(content)
        val actualHash = verified?.content?.let(DiffEngine::sha256Hex)
        if (actualHash != expectedHash) {
            return AgentToolResult(
                name, false, "Post-create verification failed", "",
                targetPath = path,
                errorMessage = "Created file content could not be verified for '$attemptedAbs'."
            )
        }

        val diff = DiffEngine.generateDiff(path, null, content, "CREATE")
        return AgentToolResult(
            toolName = name,
            isSuccess = true,
            summary = "Created $path (+${diff.addedLines} lines)",
            outputText = "Created '$path' (${content.length} chars, +${diff.addedLines} lines).",
            targetPath = path
        )
    }
}

private class CreateDirectoryTool : AgentTool {
    override val name = "create_directory"
    override val description = "Create a new directory (and missing parent directories) inside the active project."
    override val operationKind = ToolOperationKind.CREATE
    override val parametersSchema = schemaObject(required = listOf("path")) {
        put("path", propString("Relative directory path to create."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> =
        args.reqStr("path").fold(onSuccess = { validateSafePath(it).map {} }, onFailure = { Result.failure(it) })

    override fun extractTargetPaths(args: JsonObject): List<String> = listOfNotNull(args.str("path")?.trim())
    override fun summarizeCall(args: JsonObject): String = "Create directory ${args.str("path").orEmpty()}"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val path = args.reqStr("path").fold(
            onSuccess = { validateSafePathForContext(it, context.projectDisplayPath) },
            onFailure = { Result.failure(it) }
        ).getOrElse { return AgentToolResult(name, false, "Invalid path", "", errorMessage = it.message) }
        val node = storage.createDirectory(path).getOrElse {
            return AgentToolResult(
                name, false, "Create directory failed", "",
                targetPath = path,
                errorMessage = formatStorageToolError(context.projectDisplayPath, path, it)
            )
        }
        return AgentToolResult(
            toolName = name,
            isSuccess = true,
            summary = "Created directory ${node.relativePath}/",
            outputText = "Created directory '${node.relativePath}/'.",
            targetPath = path
        )
    }
}

private class WriteFileTool : AgentTool {
    override val name = "write_file"
    override val description = "Write full UTF-8 content to a file inside the project (creates if missing or overwrites existing text file)."
    override val operationKind = ToolOperationKind.EDIT
    override val parametersSchema = schemaObject(required = listOf("path", "content")) {
        put("path", propString("Relative path of the file inside the project."))
        put("content", propString("Complete new UTF-8 file contents."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> {
        args.reqStr("path").fold(onSuccess = { validateSafePath(it) }, onFailure = { Result.failure(it) })
            .onFailure { return Result.failure(it) }
        return args.reqRawStr("content").map {}
    }

    override fun extractTargetPaths(args: JsonObject): List<String> = listOfNotNull(args.str("path")?.trim())
    override fun summarizeCall(args: JsonObject): String = "Write file ${args.str("path").orEmpty()}"

    override suspend fun previewDiff(args: JsonObject, context: AgentExecutionContext): FileDiffSummary? {
        val storage = context.storage ?: return null
        val path = args.str("path")?.let { validateSafePath(it).getOrNull() } ?: return null
        val newContent = args.str("content") ?: return null
        val existingInfo = storage.getFileInfo(path).getOrNull()
        val before = if (existingInfo != null && !existingInfo.isDirectory) {
            storage.readFile(path).getOrNull()?.takeIf { !it.isBinary && !it.isTooLarge }?.content
        } else null
        val op = if (existingInfo == null) "CREATE" else "EDIT"
        return DiffEngine.generateDiff(path, before, newContent, op)
    }

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val path = args.reqStr("path").fold(
            onSuccess = { validateSafePathForContext(it, context.projectDisplayPath) },
            onFailure = { Result.failure(it) }
        ).getOrElse { return AgentToolResult(name, false, "Invalid path", "", errorMessage = it.message) }
        val attemptedAbs = com.atoncode.app.core.files.ProjectPathResolver.resolveAttemptedAbsolutePath(context.projectDisplayPath, path)
        val newContent = args.reqRawStr("content").getOrElse {
            return AgentToolResult(name, false, "Missing content", "", targetPath = path, errorMessage = it.message)
        }

        val existingInfo = storage.getFileInfo(path).getOrNull()
        if (existingInfo?.isDirectory == true) {
            return AgentToolResult(name, false, "Path is a directory", "", targetPath = path, errorMessage = "'$attemptedAbs' is a directory.")
        }
        val beforeContent = if (existingInfo != null) {
            val read = storage.readFile(path).getOrElse {
                return AgentToolResult(
                    name, false, "Cannot read existing file", "",
                    targetPath = path,
                    errorMessage = formatStorageToolError(context.projectDisplayPath, path, it)
                )
            }
            if (read.isBinary) {
                return AgentToolResult(name, false, "Cannot overwrite binary file", "", targetPath = path, errorMessage = "'$attemptedAbs' is binary and cannot be written as UTF-8 text.")
            }
            read.content
        } else null

        val op = if (existingInfo == null) "CREATE" else "EDIT"
        // STEP 5e: pass the version we read so a concurrent edit on disk is never overwritten silently.
        val writeRes = if (existingInfo == null) {
            storage.createFile(path, newContent).map {}
        } else {
            storage.writeFile(path, newContent, expectedLastModifiedMs = existingInfo.lastModified)
        }
        writeRes.getOrElse {
            return AgentToolResult(
                name, false, "Write failed: $path", "",
                targetPath = path,
                errorMessage = formatStorageToolError(context.projectDisplayPath, path, it)
            )
        }

        val verified = storage.readFile(path).getOrNull()
        if (verified?.content?.let(DiffEngine::sha256Hex) != DiffEngine.sha256Hex(newContent)) {
            return AgentToolResult(name, false, "Post-write verification failed", "", targetPath = path, errorMessage = "Written content could not be verified for '$attemptedAbs'.")
        }

        val diff = DiffEngine.generateDiff(path, beforeContent, newContent, op)
        return AgentToolResult(
            toolName = name,
            isSuccess = true,
            summary = "${if (op == "CREATE") "Created" else "Updated"} $path (+${diff.addedLines}/-${diff.removedLines}/~${diff.modifiedLines})",
            outputText = "Wrote '$path' (+${diff.addedLines}, -${diff.removedLines}, ~${diff.modifiedLines}).\n${diff.unifiedDiff.take(1500)}",
            targetPath = path
        )
    }
}

private class ReplaceTextTool : AgentTool {
    override val name = "replace_text"
    override val description = "Replace exact text inside an existing project file. Fails if old_text is missing or ambiguous (unless replace_all=true)."
    override val operationKind = ToolOperationKind.EDIT
    override val parametersSchema = schemaObject(required = listOf("path", "old_text", "new_text")) {
        put("path", propString("Relative path of the file to edit."))
        put("old_text", propString("Exact existing text snippet to replace."))
        put("new_text", propString("Replacement text."))
        put("replace_all", propBoolean("Replace every occurrence if multiple exist (default false)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> {
        args.reqStr("path").fold(onSuccess = { validateSafePath(it) }, onFailure = { Result.failure(it) })
            .onFailure { return Result.failure(it) }
        val oldText = args.reqRawStr("old_text").getOrElse { return Result.failure(it) }
        if (oldText.isEmpty()) return Result.failure(IllegalArgumentException("'old_text' cannot be empty."))
        return args.reqRawStr("new_text").map {}
    }

    override fun extractTargetPaths(args: JsonObject): List<String> = listOfNotNull(args.str("path")?.trim())
    override fun summarizeCall(args: JsonObject): String = "Replace text in ${args.str("path").orEmpty()}"

    override suspend fun previewDiff(args: JsonObject, context: AgentExecutionContext): FileDiffSummary? {
        val storage = context.storage ?: return null
        val path = args.str("path")?.let { validateSafePath(it).getOrNull() } ?: return null
        val oldText = args.str("old_text")?.takeIf { it.isNotEmpty() } ?: return null
        val newText = args.str("new_text") ?: return null
        val replaceAll = args.optBool("replace_all", false)
        val before = storage.readFile(path).getOrNull()?.takeIf { !it.isBinary && !it.isTooLarge }?.content ?: return null
        val after = applyReplacement(before, oldText, newText, replaceAll).getOrNull() ?: return null
        return DiffEngine.generateDiff(path, before, after, "EDIT")
    }

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val path = args.reqStr("path").fold(
            onSuccess = { validateSafePathForContext(it, context.projectDisplayPath) },
            onFailure = { Result.failure(it) }
        ).getOrElse { return AgentToolResult(name, false, "Invalid path", "", errorMessage = it.message) }
        val attemptedAbs = com.atoncode.app.core.files.ProjectPathResolver.resolveAttemptedAbsolutePath(context.projectDisplayPath, path)
        val oldText = args.reqRawStr("old_text").getOrElse {
            return AgentToolResult(name, false, "Missing old_text", "", targetPath = path, errorMessage = it.message)
        }
        val newText = args.reqRawStr("new_text").getOrElse {
            return AgentToolResult(name, false, "Missing new_text", "", targetPath = path, errorMessage = it.message)
        }
        val replaceAll = args.optBool("replace_all", false)

        val read = storage.readFile(path).getOrElse {
            return AgentToolResult(
                name, false, "Cannot read '$path'", "",
                targetPath = path,
                errorMessage = formatStorageToolError(context.projectDisplayPath, path, it)
            )
        }
        if (read.isBinary || read.isTooLarge) {
            return AgentToolResult(name, false, "Cannot edit '$path'", "", targetPath = path, errorMessage = "Binary or oversized file: '$attemptedAbs'.")
        }

        val after = applyReplacement(read.content, oldText, newText, replaceAll).getOrElse {
            return AgentToolResult(name, false, "Text match failed in $path", "", targetPath = path, errorMessage = "${it.message} (file: '$attemptedAbs')")
        }

        // STEP 5e: pass the version we read so a concurrent edit on disk is never overwritten silently.
        storage.writeFile(path, after, expectedLastModifiedMs = read.node.lastModified).getOrElse {
            return AgentToolResult(
                name, false, "Write failed: $path", "",
                targetPath = path,
                errorMessage = formatStorageToolError(context.projectDisplayPath, path, it)
            )
        }

        val verified = storage.readFile(path).getOrNull()
        if (verified?.content?.let(DiffEngine::sha256Hex) != DiffEngine.sha256Hex(after)) {
            return AgentToolResult(name, false, "Post-edit verification failed", "", targetPath = path, errorMessage = "Edited content could not be verified for '$attemptedAbs'.")
        }

        val diff = DiffEngine.generateDiff(path, read.content, after, "EDIT")
        return AgentToolResult(
            toolName = name,
            isSuccess = true,
            summary = "Edited $path (+${diff.addedLines}/-${diff.removedLines}/~${diff.modifiedLines})",
            outputText = "Updated '$path' (+${diff.addedLines}, -${diff.removedLines}, ~${diff.modifiedLines}).\n${diff.unifiedDiff.take(1500)}",
            targetPath = path
        )
    }

    private fun applyReplacement(content: String, oldText: String, newText: String, replaceAll: Boolean): Result<String> {
        val normOld = oldText.replace("\r\n", "\n")
        val firstIdx = content.indexOf(normOld)
        if (firstIdx < 0) {
            return Result.failure(IllegalArgumentException("Target 'old_text' was not found in file. Read the file first to verify exact contents."))
        }
        if (!replaceAll) {
            val secondIdx = content.indexOf(normOld, firstIdx + normOld.length)
            if (secondIdx >= 0) {
                return Result.failure(IllegalArgumentException("Multiple occurrences of 'old_text' found. Provide more surrounding context or set replace_all=true."))
            }
            return Result.success(
                content.substring(0, firstIdx) + newText.replace("\r\n", "\n") + content.substring(firstIdx + normOld.length)
            )
        }
        return Result.success(content.replace(normOld, newText.replace("\r\n", "\n")))
    }
}

private class InsertTextTool : AgentTool {
    override val name = "insert_text"
    override val description = "Insert text at a specific 1-indexed line number in a project file."
    override val operationKind = ToolOperationKind.EDIT
    override val parametersSchema = schemaObject(required = listOf("path", "line_number", "text")) {
        put("path", propString("Relative path of the file to edit."))
        put("line_number", propInt("1-indexed line number where text will be inserted (use total_lines + 1 to append at end)."))
        put("text", propString("Text to insert."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> {
        args.reqStr("path").fold(onSuccess = { validateSafePath(it) }, onFailure = { Result.failure(it) })
            .onFailure { return Result.failure(it) }
        val line = args.optInt("line_number", -1, -1, Int.MAX_VALUE)
        if (line < 1) return Result.failure(IllegalArgumentException("'line_number' must be >= 1."))
        return args.reqRawStr("text").map {}
    }

    override fun extractTargetPaths(args: JsonObject): List<String> = listOfNotNull(args.str("path")?.trim())
    override fun summarizeCall(args: JsonObject): String =
        "Insert text into ${args.str("path").orEmpty()} at L${args.optInt("line_number", 1)}"

    override suspend fun previewDiff(args: JsonObject, context: AgentExecutionContext): FileDiffSummary? {
        val storage = context.storage ?: return null
        val path = args.str("path")?.let { validateSafePath(it).getOrNull() } ?: return null
        val line = args.optInt("line_number", 1, 1, 1_000_000)
        val text = args.str("text") ?: return null
        val before = storage.readFile(path).getOrNull()?.takeIf { !it.isBinary && !it.isTooLarge }?.content ?: return null
        val after = applyInsert(before, line, text).getOrNull() ?: return null
        return DiffEngine.generateDiff(path, before, after, "EDIT")
    }

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val path = args.reqStr("path").fold(
            onSuccess = { validateSafePathForContext(it, context.projectDisplayPath) },
            onFailure = { Result.failure(it) }
        ).getOrElse { return AgentToolResult(name, false, "Invalid path", "", errorMessage = it.message) }
        val attemptedAbs = com.atoncode.app.core.files.ProjectPathResolver.resolveAttemptedAbsolutePath(context.projectDisplayPath, path)
        val lineNumber = args.optInt("line_number", 1, 1, 1_000_000)
        val insertBody = args.reqRawStr("text").getOrElse {
            return AgentToolResult(name, false, "Missing text", "", targetPath = path, errorMessage = it.message)
        }

        val read = storage.readFile(path).getOrElse {
            return AgentToolResult(
                name, false, "Cannot read '$path'", "",
                targetPath = path,
                errorMessage = formatStorageToolError(context.projectDisplayPath, path, it)
            )
        }
        if (read.isBinary || read.isTooLarge) {
            return AgentToolResult(name, false, "Cannot edit '$path'", "", targetPath = path, errorMessage = "Binary or oversized file: '$attemptedAbs'.")
        }

        val after = applyInsert(read.content, lineNumber, insertBody).getOrElse {
            return AgentToolResult(name, false, "Invalid line number", "", targetPath = path, errorMessage = "${it.message} (file: '$attemptedAbs')")
        }

        // STEP 5e: pass the version we read so a concurrent edit on disk is never overwritten silently.
        storage.writeFile(path, after, expectedLastModifiedMs = read.node.lastModified).getOrElse {
            return AgentToolResult(
                name, false, "Write failed: $path", "",
                targetPath = path,
                errorMessage = formatStorageToolError(context.projectDisplayPath, path, it)
            )
        }

        val verified = storage.readFile(path).getOrNull()
        if (verified?.content?.let(DiffEngine::sha256Hex) != DiffEngine.sha256Hex(after)) {
            return AgentToolResult(name, false, "Post-insert verification failed", "", targetPath = path, errorMessage = "Updated content could not be verified for '$attemptedAbs'.")
        }

        val diff = DiffEngine.generateDiff(path, read.content, after, "EDIT")
        return AgentToolResult(
            toolName = name,
            isSuccess = true,
            summary = "Inserted at L$lineNumber in $path (+${diff.addedLines} lines)",
            outputText = "Inserted text into '$path' at line $lineNumber.\n${diff.unifiedDiff.take(1500)}",
            targetPath = path
        )
    }

    private fun applyInsert(content: String, lineNumber: Int, insertText: String): Result<String> {
        val lines = if (content.isEmpty()) mutableListOf() else content.split("\n").toMutableList()
        if (lineNumber > lines.size + 1) {
            return Result.failure(IllegalArgumentException("line_number ($lineNumber) exceeds max insertion position (${lines.size + 1})."))
        }
        val insertedLines = insertText.replace("\r\n", "\n").split("\n")
        lines.addAll(lineNumber - 1, insertedLines)
        return Result.success(lines.joinToString("\n"))
    }
}

private class DeleteFileTool : AgentTool {
    override val name = "delete_file"
    override val description = "Delete a file or directory inside the active project (always requires explicit user approval)."
    override val operationKind = ToolOperationKind.DELETE
    override val parametersSchema = schemaObject(required = listOf("path")) {
        put("path", propString("Relative path of the file or directory to delete."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> =
        args.reqStr("path").fold(onSuccess = { validateSafePath(it).map {} }, onFailure = { Result.failure(it) })

    override fun extractTargetPaths(args: JsonObject): List<String> = listOfNotNull(args.str("path")?.trim())
    override fun summarizeCall(args: JsonObject): String = "Delete ${args.str("path").orEmpty()}"

    override suspend fun previewDiff(args: JsonObject, context: AgentExecutionContext): FileDiffSummary? {
        val storage = context.storage ?: return null
        val path = args.str("path")?.let { validateSafePath(it).getOrNull() } ?: return null
        val info = storage.getFileInfo(path).getOrNull() ?: return null
        val before = if (!info.isDirectory) {
            storage.readFile(path).getOrNull()?.takeIf { !it.isBinary && !it.isTooLarge }?.content
        } else "[directory: $path]"
        return DiffEngine.generateDiff(path, before, null, "DELETE")
    }

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val path = args.reqStr("path").fold(
            onSuccess = { validateSafePathForContext(it, context.projectDisplayPath) },
            onFailure = { Result.failure(it) }
        ).getOrElse { return AgentToolResult(name, false, "Invalid path", "", errorMessage = it.message) }
        val attemptedAbs = com.atoncode.app.core.files.ProjectPathResolver.resolveAttemptedAbsolutePath(context.projectDisplayPath, path)
        storage.getFileInfo(path).getOrElse {
            return AgentToolResult(
                name, false, "Entry not found: $path", "",
                targetPath = path,
                errorMessage = formatStorageToolError(context.projectDisplayPath, path, it)
            )
        }

        storage.deleteFile(path).getOrElse {
            return AgentToolResult(
                name, false, "Delete failed: $path", "",
                targetPath = path,
                errorMessage = formatStorageToolError(context.projectDisplayPath, path, it)
            )
        }

        if (storage.getFileInfo(path).isSuccess) {
            return AgentToolResult(name, false, "Post-delete verification failed", "", targetPath = path, errorMessage = "'$attemptedAbs' still exists after delete.")
        }

        return AgentToolResult(
            toolName = name,
            isSuccess = true,
            summary = "Deleted $path",
            outputText = "Deleted '$path'.",
            targetPath = path
        )
    }
}

private class RenameFileTool : AgentTool {
    override val name = "rename_file"
    override val description = "Rename a file or directory within its current parent folder inside the project."
    override val operationKind = ToolOperationKind.RENAME
    override val parametersSchema = schemaObject(required = listOf("path", "new_name")) {
        put("path", propString("Relative path of the existing file or directory."))
        put("new_name", propString("New file or directory name (single segment, no path separators)."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> {
        args.reqStr("path").fold(onSuccess = { validateSafePath(it) }, onFailure = { Result.failure(it) })
            .onFailure { return Result.failure(it) }
        val newName = args.reqStr("new_name").getOrElse { return Result.failure(it) }
        if (newName.contains('/') || newName.contains('\\') || newName == "." || newName == ".." || newName.contains('\u0000')) {
            return Result.failure(IllegalArgumentException("Invalid target filename '$newName'."))
        }
        return Result.success(Unit)
    }

    override fun extractTargetPaths(args: JsonObject): List<String> = listOfNotNull(args.str("path")?.trim())
    override fun summarizeCall(args: JsonObject): String =
        "Rename ${args.str("path").orEmpty()} -> ${args.str("new_name").orEmpty()}"

    override suspend fun previewDiff(args: JsonObject, context: AgentExecutionContext): FileDiffSummary? {
        val path = args.str("path")?.let { validateSafePath(it).getOrNull() } ?: return null
        val newName = args.str("new_name")?.trim() ?: return null
        val parent = path.substringBeforeLast('/', "")
        val destRel = if (parent.isEmpty()) newName else "$parent/$newName"
        return DiffEngine.generateDiff(path, null, null, "RENAME", newFilePath = destRel)
    }

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val storage = requireStorage(context).getOrElse {
            return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
        }
        val path = args.reqStr("path").fold(
            onSuccess = { validateSafePathForContext(it, context.projectDisplayPath) },
            onFailure = { Result.failure(it) }
        ).getOrElse { return AgentToolResult(name, false, "Invalid path", "", errorMessage = it.message) }
        val newName = args.reqStr("new_name").getOrElse {
            return AgentToolResult(name, false, "Invalid new_name", "", targetPath = path, errorMessage = it.message)
        }
        val renamed = storage.renameFile(path, newName).getOrElse {
            return AgentToolResult(
                name, false, "Rename failed: $path", "",
                targetPath = path,
                errorMessage = formatStorageToolError(context.projectDisplayPath, path, it)
            )
        }
        return AgentToolResult(
            toolName = name,
            isSuccess = true,
            summary = "Renamed $path -> ${renamed.relativePath}",
            outputText = "Renamed '$path' to '${renamed.relativePath}'.",
            targetPath = renamed.relativePath
        )
    }
}
