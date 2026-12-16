package com.atoncode.app.core.agent

import com.atoncode.app.core.files.ExternalFileOps
import com.atoncode.app.core.files.ProjectFileOpsEngine
import com.atoncode.app.core.files.ProjectFileTransfer
import com.atoncode.app.core.files.ProjectStorageOperations
import com.atoncode.app.core.files.TransferLocation
import kotlinx.serialization.json.JsonObject
import java.io.File

internal fun createTransferFileTools(): List<AgentTool> = listOf(
    MoveFileTool(),
    CopyFileTool(),
    FileStatTool()
)

private fun requireTransferStorage(context: AgentExecutionContext): Result<ProjectStorageOperations> =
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

private fun displayLabel(rawPath: String): String =
    rawPath.trim().substringAfterLast('/').ifBlank { rawPath.trim() }

private suspend fun runTransfer(
    toolName: String,
    sourceRaw: String,
    destinationRaw: String,
    overwrite: Boolean,
    isMove: Boolean,
    context: AgentExecutionContext
): AgentToolResult {
    val verbPast = if (isMove) "Moved" else "Copied"
    val srcClassified = ProjectFileTransfer.classify(sourceRaw).getOrElse {
        return AgentToolResult(toolName, false, "$verbPast failed", "", errorMessage = it.message)
    }
    val dstClassified = ProjectFileTransfer.classify(destinationRaw).getOrElse {
        return AgentToolResult(toolName, false, "$verbPast failed", "", errorMessage = it.message)
    }
    val srcLocation = ProjectFileTransfer.resolveForProject(srcClassified, context.projectDisplayPath).getOrElse {
        return AgentToolResult(toolName, false, "$verbPast failed", "", errorMessage = it.message)
    }
    val dstLocation = ProjectFileTransfer.resolveForProject(dstClassified, context.projectDisplayPath).getOrElse {
        return AgentToolResult(toolName, false, "$verbPast failed", "", errorMessage = it.message)
    }
    if (srcLocation is TransferLocation.ProjectRelative && dstLocation is TransferLocation.ProjectRelative) {
        if (overwrite) {
            return AgentToolResult(
                toolName = toolName,
                isSuccess = false,
                summary = "$verbPast failed: destination already exists",
                outputText = "",
                targetPath = dstLocation.relativePath,
                errorMessage = "overwrite=true is not supported inside the project. Nothing was overwritten; delete the destination first or choose another name."
            )
        }
        if (srcLocation.relativePath == dstLocation.relativePath) {
            return AgentToolResult(
                toolName = toolName,
                isSuccess = false,
                summary = "$verbPast failed: same path",
                outputText = "",
                targetPath = srcLocation.relativePath,
                errorMessage = "Source and destination are the same path: '${srcLocation.relativePath}'."
            )
        }
        val storage = requireTransferStorage(context).getOrElse {
            return AgentToolResult(toolName, false, "Project unavailable", "", errorMessage = it.message)
        }
        val result = ProjectFileOpsEngine.transferEntry(
            storage = storage,
            sourceRelPath = srcLocation.relativePath,
            destRelPath = dstLocation.relativePath,
            isMove = isMove
        )
        return result.fold(
            onSuccess = {
                AgentToolResult(
                    toolName = toolName,
                    isSuccess = true,
                    summary = "$verbPast ${srcLocation.relativePath} -> ${it.relativePath}",
                    outputText = "${if (isMove) "Moved" else "Copied"} '${srcLocation.relativePath}' to '${it.relativePath}'.",
                    targetPath = it.relativePath
                )
            },
            onFailure = { err ->
                AgentToolResult(
                    toolName = toolName,
                    isSuccess = false,
                    summary = "$verbPast failed: ${srcLocation.relativePath}",
                    outputText = "",
                    targetPath = srcLocation.relativePath,
                    errorMessage = formatStorageToolError(context.projectDisplayPath, srcLocation.relativePath, err)
                )
            }
        )
    }
    val srcFile = ProjectFileTransfer.toFile(srcLocation, context.projectDisplayPath).getOrElse {
        return AgentToolResult(toolName, false, "$verbPast failed", "", errorMessage = it.message)
    }
    val dstFile = ProjectFileTransfer.toFile(dstLocation, context.projectDisplayPath).getOrElse {
        return AgentToolResult(toolName, false, "$verbPast failed", "", errorMessage = it.message)
    }
    val outcome = if (isMove) {
        ExternalFileOps.move(srcFile, dstFile, overwrite)
    } else {
        ExternalFileOps.copy(srcFile, dstFile, overwrite)
    }
    return outcome.fold(
        onSuccess = { out ->
            val destLabel = File(out.destinationAbsolutePath).absolutePath
            AgentToolResult(
                toolName = toolName,
                isSuccess = true,
                summary = "$verbPast ${displayLabel(sourceRaw)} -> ${displayLabel(destLabel)}",
                outputText = "${if (isMove) "Moved" else "Copied"} '${out.sourceAbsolutePath}' to '$destLabel' (${out.entriesAffected} ${if (out.isDirectory) "entries" else "file"}).",
                targetPath = out.destinationAbsolutePath
            )
        },
        onFailure = { err ->
            AgentToolResult(
                toolName = toolName,
                isSuccess = false,
                summary = "$verbPast failed: ${displayLabel(sourceRaw)}",
                outputText = "",
                errorMessage = err.message ?: "${if (isMove) "Move" else "Copy"} failed."
            )
        }
    )
}

private class MoveFileTool : AgentTool {
    override val name = "move_file"
    override val description = "Move a file or folder to a new path. Accepts project-relative paths (inside the active project) or absolute device paths (outside the project, which require explicit approval). Never overwrites silently: an existing destination fails unless overwrite=true is passed for a device-path transfer."
    override val operationKind = ToolOperationKind.RENAME
    override val parametersSchema = schemaObject(required = listOf("source", "destination")) {
        put("source", propString("Project-relative path, or absolute device path, of the file or folder to move."))
        put("destination", propString("Project-relative path, or absolute device path, of the new location. If destination is an existing folder the item keeps its name inside it."))
        put("overwrite", propBoolean("Replace an existing destination (default false). Supported only for device-path transfers, never inside the project."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> {
        args.reqStr("source").fold(onSuccess = { ProjectFileTransfer.classify(it) }, onFailure = { Result.failure(it) })
            .onFailure { return Result.failure(it) }
        args.reqStr("destination").fold(onSuccess = { ProjectFileTransfer.classify(it) }, onFailure = { Result.failure(it) })
            .onFailure { return Result.failure(it) }
        return Result.success(Unit)
    }

    override fun extractTargetPaths(args: JsonObject): List<String> = listOfNotNull(
        args.str("source")?.trim()?.takeIf { it.isNotEmpty() },
        args.str("destination")?.trim()?.takeIf { it.isNotEmpty() }
    )

    override fun summarizeCall(args: JsonObject): String =
        "Move ${displayLabel(args.str("source").orEmpty())} -> ${displayLabel(args.str("destination").orEmpty())}"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val source = args.reqStr("source").getOrElse {
            return AgentToolResult(name, false, "Invalid source", "", errorMessage = it.message)
        }
        val destination = args.reqStr("destination").getOrElse {
            return AgentToolResult(name, false, "Invalid destination", "", errorMessage = it.message)
        }
        return runTransfer(
            toolName = name,
            sourceRaw = source,
            destinationRaw = destination,
            overwrite = args.optBool("overwrite", false),
            isMove = true,
            context = context
        )
    }
}

private class CopyFileTool : AgentTool {
    override val name = "copy_file"
    override val description = "Copy a file or folder to a new path. Accepts project-relative paths (inside the active project) or absolute device paths (outside the project, which require explicit approval). Never overwrites silently: an existing destination fails unless overwrite=true is passed for a device-path transfer."
    override val operationKind = ToolOperationKind.CREATE
    override val parametersSchema = schemaObject(required = listOf("source", "destination")) {
        put("source", propString("Project-relative path, or absolute device path, of the file or folder to copy."))
        put("destination", propString("Project-relative path, or absolute device path, of the new copy. If destination is an existing folder the copy keeps its name inside it."))
        put("overwrite", propBoolean("Replace an existing destination (default false). Supported only for device-path transfers, never inside the project."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> {
        args.reqStr("source").fold(onSuccess = { ProjectFileTransfer.classify(it) }, onFailure = { Result.failure(it) })
            .onFailure { return Result.failure(it) }
        args.reqStr("destination").fold(onSuccess = { ProjectFileTransfer.classify(it) }, onFailure = { Result.failure(it) })
            .onFailure { return Result.failure(it) }
        return Result.success(Unit)
    }

    override fun extractTargetPaths(args: JsonObject): List<String> = listOfNotNull(
        args.str("source")?.trim()?.takeIf { it.isNotEmpty() },
        args.str("destination")?.trim()?.takeIf { it.isNotEmpty() }
    )

    override fun summarizeCall(args: JsonObject): String =
        "Copy ${displayLabel(args.str("source").orEmpty())} -> ${displayLabel(args.str("destination").orEmpty())}"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val source = args.reqStr("source").getOrElse {
            return AgentToolResult(name, false, "Invalid source", "", errorMessage = it.message)
        }
        val destination = args.reqStr("destination").getOrElse {
            return AgentToolResult(name, false, "Invalid destination", "", errorMessage = it.message)
        }
        return runTransfer(
            toolName = name,
            sourceRaw = source,
            destinationRaw = destination,
            overwrite = args.optBool("overwrite", false),
            isMove = false,
            context = context
        )
    }
}

private class FileStatTool : AgentTool {
    override val name = "file_stat"
    override val description = "Report metadata (type, size, last modified, readable/writable, child count for folders) for a project-relative path or an absolute device path. Read-only; absolute device paths outside the project require explicit approval."
    override val operationKind = ToolOperationKind.READ
    override val parametersSchema = schemaObject(required = listOf("path")) {
        put("path", propString("Project-relative path, or absolute device path, of the file or folder to inspect."))
    }

    override fun validateArguments(args: JsonObject): Result<Unit> =
        args.reqStr("path").fold(onSuccess = { ProjectFileTransfer.classify(it) }, onFailure = { Result.failure(it) })
            .map {}

    override fun extractTargetPaths(args: JsonObject): List<String> =
        listOfNotNull(args.str("path")?.trim()?.takeIf { it.isNotEmpty() })

    override fun summarizeCall(args: JsonObject): String = "Stat ${displayLabel(args.str("path").orEmpty())}"

    override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult {
        val rawPath = args.reqStr("path").getOrElse {
            return AgentToolResult(name, false, "Invalid path", "", errorMessage = it.message)
        }
        val classified = ProjectFileTransfer.classify(rawPath).getOrElse {
            return AgentToolResult(name, false, "Invalid path", "", errorMessage = it.message)
        }
        val resolvedLocation = ProjectFileTransfer.resolveForProject(classified, context.projectDisplayPath).getOrElse {
            return AgentToolResult(name, false, "Invalid path", "", errorMessage = it.message)
        }
        return when (val location = resolvedLocation) {
            is TransferLocation.ProjectRelative -> {
                val storage = requireTransferStorage(context).getOrElse {
                    return AgentToolResult(name, false, "Project unavailable", "", errorMessage = it.message)
                }
                val info = storage.getFileInfo(location.relativePath).getOrElse {
                    return AgentToolResult(
                        name, false, "Entry not found: ${location.relativePath}", "",
                        targetPath = location.relativePath,
                        errorMessage = formatStorageToolError(context.projectDisplayPath, location.relativePath, it)
                    )
                }
                val childCount = if (info.isDirectory) {
                    storage.listFiles(location.relativePath).getOrNull()?.size
                } else null
                val text = buildString {
                    appendLine("Path: ${info.relativePath}")
                    appendLine("Location: active project")
                    appendLine("Type: ${if (info.isDirectory) "Directory" else "File"}")
                    if (!info.isDirectory) appendLine("Size: ${info.sizeBytes} bytes")
                    childCount?.let { appendLine("Children: $it") }
                    appendLine("Readable: ${info.canRead} | Writable: ${info.canWrite}")
                    appendLine("Last Modified (epoch ms): ${info.lastModified}")
                }.trimEnd()
                AgentToolResult(name, true, "Statted ${info.relativePath}", text, targetPath = info.relativePath)
            }
            is TransferLocation.DevicePath -> {
                val file = File(location.absolutePath)
                val stat = ExternalFileOps.stat(file).getOrElse {
                    return AgentToolResult(
                        name, false, "Entry not found: ${location.absolutePath}", "",
                        targetPath = location.absolutePath,
                        errorMessage = it.message
                    )
                }
                val text = buildString {
                    appendLine("Path: ${stat.absolutePath}")
                    appendLine("Location: device (outside active project)")
                    appendLine("Type: ${if (stat.isDirectory) "Directory" else "File"}")
                    if (!stat.isDirectory) appendLine("Size: ${stat.sizeBytes} bytes")
                    if (stat.isDirectory) appendLine("Children: ${stat.childCount}")
                    appendLine("Readable: ${stat.canRead} | Writable: ${stat.canWrite}")
                    appendLine("Last Modified (epoch ms): ${stat.lastModified}")
                }.trimEnd()
                AgentToolResult(name, true, "Statted ${stat.absolutePath}", text, targetPath = stat.absolutePath)
            }
        }
    }
}
