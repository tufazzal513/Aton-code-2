package com.atoncode.app.core.agent

import com.atoncode.app.core.files.PathSanitizer
import com.atoncode.app.core.files.ProjectPathResolver
import com.atoncode.app.core.files.ProjectStorageOperations
import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileSortOrder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

internal fun schemaObject(
    required: List<String> = emptyList(),
    propertiesBlock: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit
): JsonObject = buildJsonObject {
    put("type", "object")
    put("properties", buildJsonObject(propertiesBlock))
    if (required.isNotEmpty()) {
        put("required", buildJsonArray { required.forEach { add(JsonPrimitive(it)) } })
    }
}

internal fun propString(description: String): JsonObject = buildJsonObject {
    put("type", "string")
    put("description", description)
}

internal fun propInt(description: String): JsonObject = buildJsonObject {
    put("type", "integer")
    put("description", description)
}

internal fun propBoolean(description: String): JsonObject = buildJsonObject {
    put("type", "boolean")
    put("description", description)
}

internal fun propStringArray(description: String): JsonObject = buildJsonObject {
    put("type", "array")
    put("description", description)
    put("items", buildJsonObject { put("type", "string") })
}

internal fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull

internal fun JsonObject.reqStr(key: String): Result<String> {
    val value = str(key)
    return if (value.isNullOrBlank()) {
        Result.failure(IllegalArgumentException("Missing or blank required string parameter '$key'."))
    } else {
        Result.success(value.trim())
    }
}

internal fun JsonObject.reqRawStr(key: String): Result<String> {
    val prim = this[key] as? JsonPrimitive
    val value = if (prim?.isString == true) prim.contentOrNull else null
    return if (value == null) {
        Result.failure(IllegalArgumentException("Missing required string parameter '$key'."))
    } else {
        Result.success(value)
    }
}

internal fun JsonObject.optInt(key: String, default: Int, min: Int = 1, max: Int = 500): Int {
    val raw = (this[key] as? JsonPrimitive)?.intOrNull ?: default
    return raw.coerceIn(min, max)
}

internal fun JsonObject.optBool(key: String, default: Boolean = false): Boolean =
    (this[key] as? JsonPrimitive)?.booleanOrNull ?: default

internal fun JsonObject.reqStringList(key: String, maxItems: Int = 12): Result<List<String>> {
    val arr = this[key] as? JsonArray
        ?: return Result.failure(IllegalArgumentException("Missing array parameter '$key'."))
    if (arr.isEmpty()) {
        return Result.failure(IllegalArgumentException("Parameter '$key' must contain at least one item."))
    }
    if (arr.size > maxItems) {
        return Result.failure(IllegalArgumentException("Parameter '$key' exceeds maximum of $maxItems items."))
    }
    val out = arr.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }.filter { it.isNotEmpty() }
    if (out.size != arr.size) {
        return Result.failure(IllegalArgumentException("All items in '$key' must be non-blank strings."))
    }
    return Result.success(out)
}

internal fun validateSafePath(rawPath: String, allowEmptyRoot: Boolean = false): Result<String> {
    val segments = PathSanitizer.sanitizeRelativePath(rawPath)
        ?: return Result.failure(
            SecurityException(
                "Blocked path '$rawPath': outside active project sandbox. Use import_project to copy it into the workspace."
            )
        )
    if (!allowEmptyRoot && segments.isEmpty()) {
        return Result.failure(IllegalArgumentException("Path cannot be empty; specify a relative file or directory path."))
    }
    return Result.success(segments.joinToString("/"))
}

internal fun validateSafePathForContext(
    rawPath: String,
    projectDisplayPath: String?,
    allowEmptyRoot: Boolean = false
): Result<String> {
    val segments = PathSanitizer.sanitizeRelativePath(rawPath)
        ?: run {
            val attempted = ProjectPathResolver.resolveAttemptedAbsolutePath(projectDisplayPath, rawPath)
            val sandboxHint = projectDisplayPath?.takeIf { it.isNotBlank() }?.let { " ('$it')" }.orEmpty()
            return Result.failure(
                SecurityException(
                    "Blocked path '$attempted': outside active project sandbox$sandboxHint. Use import_project to copy it into the workspace."
                )
            )
        }
    if (!allowEmptyRoot && segments.isEmpty()) {
        val attempted = projectDisplayPath?.takeIf { it.isNotBlank() } ?: rawPath
        return Result.failure(
            IllegalArgumentException("Invalid path '$attempted': path cannot be empty; specify a relative file or directory path.")
        )
    }
    return Result.success(segments.joinToString("/"))
}

internal fun formatStorageToolError(
    projectDisplayPath: String?,
    path: String,
    error: Throwable
): String {
    val attempted = ProjectPathResolver.resolveAttemptedAbsolutePath(projectDisplayPath, path)
    val rawMsg = error.message?.trim().takeUnless { it.isNullOrBlank() || it.equals("null", ignoreCase = true) }
    val normalizedReason = when {
        error is SecurityException && rawMsg != null -> rawMsg
        rawMsg == null -> "not found or inaccessible"
        else -> rawMsg
    }
    return if (attempted.isNotBlank() && normalizedReason.contains(attempted)) {
        normalizedReason
    } else {
        "Cannot access '$attempted': $normalizedReason"
    }
}

internal suspend fun collectProjectEntries(
    storage: ProjectStorageOperations,
    startPath: String = "",
    maxEntries: Int = 300,
    maxDepth: Int = 8,
    includeHidden: Boolean = false
): List<FileNode> {
    val collected = mutableListOf<FileNode>()
    suspend fun walk(dirRel: String, depth: Int) {
        if (depth > maxDepth || collected.size >= maxEntries) return
        val children = storage.listFiles(dirRel, FileSortOrder.NAME_ASC).getOrNull() ?: return
        for (node in children) {
            if (collected.size >= maxEntries) break
            if (!includeHidden && node.name.startsWith(".")) continue
            if (node.name in setOf(".git", "build", ".gradle", "node_modules")) continue
            collected.add(node)
            if (node.isDirectory) {
                walk(node.relativePath, depth + 1)
            }
        }
    }
    walk(startPath, 0)
    return collected
}
