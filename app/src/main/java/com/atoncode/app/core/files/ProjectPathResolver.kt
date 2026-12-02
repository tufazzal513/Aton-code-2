package com.atoncode.app.core.files

import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

sealed interface WorkingDirResolution {
    data class Ready(
        val directory: File,
        val normalizedProjectPath: String,
        val createdMissingProjectRoot: Boolean = false
    ) : WorkingDirResolution

    data class Failure(
        val summary: String,
        val errorMessage: String,
        val attemptedPath: String? = null
    ) : WorkingDirResolution
}

data class TermuxWorkDirResolution(
    val resolvedPath: String?,
    val isSharedStoragePath: Boolean = false,
    val isOpaqueContentUri: Boolean = false,
    val note: String? = null
)

/**
 * Single canonical path resolver shared across file tools, run_command, SAF display paths,
 * repository project registration, UI pickers, and Termux working-directory translation.
 *
 * Never emits literal "~/" or "/~/" paths for project or workspace directories.
 */
object ProjectPathResolver {

    const val DEFAULT_EXTERNAL_STORAGE_ROOT = "/storage/emulated/0"

    fun isContentUri(rawPath: String?): Boolean =
        rawPath?.trim()?.startsWith("content://", ignoreCase = true) == true

    fun normalizePosixPath(rawPath: String): String {
        val trimmed = rawPath.trim().replace('\\', '/')
        if (trimmed.isEmpty()) return ""
        val isAbsolute = trimmed.startsWith("/")
        val resolvedSegments = mutableListOf<String>()
        for (segment in trimmed.split('/')) {
            when {
                segment.isEmpty() || segment == "." -> Unit
                segment == ".." -> {
                    if (resolvedSegments.isNotEmpty() && resolvedSegments.last() != "..") {
                        resolvedSegments.removeAt(resolvedSegments.lastIndex)
                    } else if (!isAbsolute) {
                        resolvedSegments.add("..")
                    }
                }
                else -> resolvedSegments.add(segment)
            }
        }
        return if (isAbsolute) {
            if (resolvedSegments.isEmpty()) "/" else "/" + resolvedSegments.joinToString("/")
        } else {
            resolvedSegments.joinToString("/")
        }
    }

    /**
     * Expands legacy "~/", "/~/", "primary:", "content://.../tree/primary%3A..." and normalizes
     * segments into a clean POSIX path while preserving spaces inside folder names.
     * Returns null for blank input or opaque content:// URIs without a primary storage doc id.
     */
    fun resolveAbsolutePath(
        rawPath: String?,
        externalStorageRoot: String = DEFAULT_EXTERNAL_STORAGE_ROOT
    ): String? {
        val trimmed = rawPath?.trim().orEmpty()
        if (trimmed.isEmpty()) return null

        val cleanRoot = normalizePosixPath(externalStorageRoot).ifBlank { DEFAULT_EXTERNAL_STORAGE_ROOT }
            .trimEnd('/')

        if (trimmed.startsWith("content://", ignoreCase = true)) {
            val primaryFromUri = extractPrimarySubpathFromUriString(trimmed)
            return primaryFromUri?.let { sub ->
                if (sub.isEmpty()) cleanRoot else normalizePosixPath("$cleanRoot/$sub")
            }
        }

        val withoutFileScheme = if (trimmed.startsWith("file://", ignoreCase = true)) {
            trimmed.removeRange(0, "file://".length)
        } else {
            trimmed
        }

        val candidate = when {
            withoutFileScheme == "~" || withoutFileScheme == "/~" -> cleanRoot
            withoutFileScheme.startsWith("~/") -> "$cleanRoot/${withoutFileScheme.removePrefix("~/")}"
            withoutFileScheme.startsWith("/~/") -> "$cleanRoot/${withoutFileScheme.removePrefix("/~/")}"
            withoutFileScheme.startsWith("primary:", ignoreCase = true) -> {
                val sub = withoutFileScheme.substringAfter(':').trimStart('/')
                if (sub.isEmpty()) cleanRoot else "$cleanRoot/$sub"
            }
            withoutFileScheme.startsWith("/primary:", ignoreCase = true) -> {
                val sub = withoutFileScheme.substringAfter(':').trimStart('/')
                if (sub.isEmpty()) cleanRoot else "$cleanRoot/$sub"
            }
            withoutFileScheme.startsWith("/sdcard/", ignoreCase = true) -> {
                "$cleanRoot/${withoutFileScheme.substring("/sdcard/".length)}"
            }
            withoutFileScheme.equals("/sdcard", ignoreCase = true) -> cleanRoot
            else -> withoutFileScheme
        }

        return normalizePosixPath(candidate).takeIf { it.isNotEmpty() }
    }

    fun formatDocumentIdDisplayPath(
        docId: String?,
        lastPathSegment: String? = null,
        rawUri: String = "",
        externalStorageRoot: String = DEFAULT_EXTERNAL_STORAGE_ROOT
    ): String {
        val cleanRoot = normalizePosixPath(externalStorageRoot).ifBlank { DEFAULT_EXTERNAL_STORAGE_ROOT }
            .trimEnd('/')
        val cleanDocId = docId?.trim().orEmpty()
        if (cleanDocId.isNotEmpty()) {
            return when {
                cleanDocId.startsWith("primary:", ignoreCase = true) -> {
                    val sub = cleanDocId.substringAfter(':').trimStart('/')
                    if (sub.isEmpty()) cleanRoot else normalizePosixPath("$cleanRoot/$sub")
                }
                cleanDocId.matches(Regex("""^[A-Za-z0-9]{4}-[A-Za-z0-9]{4}:.*""")) -> {
                    val vol = cleanDocId.substringBefore(':')
                    val sub = cleanDocId.substringAfter(':').trimStart('/')
                    if (sub.isEmpty()) "/storage/$vol" else normalizePosixPath("/storage/$vol/$sub")
                }
                else -> resolveAbsolutePath(cleanDocId, cleanRoot) ?: cleanDocId
            }
        }
        val fromUri = extractPrimarySubpathFromUriString(rawUri)
        if (fromUri != null) {
            return if (fromUri.isEmpty()) cleanRoot else normalizePosixPath("$cleanRoot/$fromUri")
        }
        val fromSegment = lastPathSegment?.trim().orEmpty()
        if (fromSegment.startsWith("primary:", ignoreCase = true)) {
            val sub = fromSegment.substringAfter(':').trimStart('/')
            return if (sub.isEmpty()) cleanRoot else normalizePosixPath("$cleanRoot/$sub")
        }
        return resolveAbsolutePath(fromSegment, cleanRoot)
            ?: fromSegment.ifBlank { rawUri }
    }

    fun formatTreeUriDisplayPath(
        treeUri: Uri,
        externalStorageRoot: String = DEFAULT_EXTERNAL_STORAGE_ROOT
    ): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        return formatDocumentIdDisplayPath(
            docId = docId,
            lastPathSegment = treeUri.lastPathSegment,
            rawUri = treeUri.toString(),
            externalStorageRoot = externalStorageRoot
        )
    }

    fun extractFolderName(pathOrUri: String): String {
        val resolved = resolveAbsolutePath(pathOrUri) ?: pathOrUri.trim()
        return resolved.trimEnd('/')
            .substringAfterLast('/')
            .substringAfterLast(':')
            .trim()
    }

    /**
     * Resolves the working directory for local shell execution (`run_command`).
     * Expands legacy "~" or "/~/" paths to absolute storage paths, creates the project folder
     * when missing if [createProjectRootIfMissing] is true and writable, and enforces
     * canonical subdirectory confinement.
     */
    fun resolveLocalWorkingDirectory(
        projectDisplayPath: String?,
        requestedSubdir: String?,
        createProjectRootIfMissing: Boolean = true,
        externalStorageRoot: String = DEFAULT_EXTERNAL_STORAGE_ROOT
    ): WorkingDirResolution {
        val rawProjectPath = projectDisplayPath?.trim().orEmpty()
        if (rawProjectPath.isEmpty()) {
            return WorkingDirResolution.Failure(
                summary = "No project linked",
                errorMessage = "No active project is linked to this chat. Create or attach a project before calling run_command."
            )
        }

        if (isContentUri(rawProjectPath)) {
            return WorkingDirResolution.Failure(
                summary = "SAF folder cannot execute local shell",
                errorMessage = "This project uses a Storage Access Framework (content://) folder and does not expose a direct filesystem path for run_command. Create an app-managed workspace project or use native file tools."
            )
        }

        val resolvedRootPath = resolveAbsolutePath(rawProjectPath, externalStorageRoot)
        if (resolvedRootPath == null) {
            return WorkingDirResolution.Failure(
                summary = "Invalid project path",
                errorMessage = "Unable to resolve project directory: $rawProjectPath",
                attemptedPath = rawProjectPath
            )
        }

        val projectRoot = runCatching { File(resolvedRootPath).canonicalFile }.getOrElse { err ->
            return WorkingDirResolution.Failure(
                summary = "Invalid project path",
                errorMessage = err.message ?: "Unable to resolve project directory: $resolvedRootPath",
                attemptedPath = resolvedRootPath
            )
        }

        var createdMissing = false
        if (!projectRoot.exists()) {
            val parentExistsOrWritable = projectRoot.parentFile?.let { it.exists() || it.mkdirs() } == true
            val created = if (createProjectRootIfMissing && parentExistsOrWritable) {
                runCatching { projectRoot.mkdirs() }.getOrDefault(false) || projectRoot.isDirectory
            } else {
                false
            }
            if (!created && !projectRoot.exists()) {
                return WorkingDirResolution.Failure(
                    summary = "Project folder missing",
                    errorMessage = "Active project folder does not exist: ${projectRoot.absolutePath}",
                    attemptedPath = projectRoot.absolutePath
                )
            }
            createdMissing = true
        }
        if (!projectRoot.isDirectory) {
            return WorkingDirResolution.Failure(
                summary = "Project path is not a directory",
                errorMessage = "Active project path is not a directory: ${projectRoot.absolutePath}",
                attemptedPath = projectRoot.absolutePath
            )
        }

        val cleanSubdir = requestedSubdir?.trim().orEmpty()
        if (cleanSubdir.isEmpty() || cleanSubdir == ".") {
            return WorkingDirResolution.Ready(
                directory = projectRoot,
                normalizedProjectPath = projectRoot.absolutePath,
                createdMissingProjectRoot = createdMissing
            )
        }

        if (cleanSubdir.startsWith("/") || cleanSubdir.startsWith("\\")) {
            return WorkingDirResolution.Failure(
                summary = "Unsafe workingDirectory",
                errorMessage = "workingDirectory must be a relative path inside the active project root.",
                attemptedPath = cleanSubdir
            )
        }

        val candidate = runCatching { File(projectRoot, cleanSubdir).canonicalFile }.getOrNull()
            ?: return WorkingDirResolution.Failure(
                summary = "Invalid workingDirectory",
                errorMessage = "Invalid workingDirectory '$cleanSubdir'.",
                attemptedPath = cleanSubdir
            )

        val insideProject = candidate.path == projectRoot.path ||
            candidate.path.startsWith(projectRoot.path + File.separator)
        if (!insideProject) {
            return WorkingDirResolution.Failure(
                summary = "workingDirectory escaped project root",
                errorMessage = "workingDirectory '$cleanSubdir' resolves outside the active project folder (${projectRoot.absolutePath}).",
                attemptedPath = candidate.absolutePath
            )
        }

        if (!candidate.exists() || !candidate.isDirectory) {
            return WorkingDirResolution.Failure(
                summary = "Subdirectory not found",
                errorMessage = "Subdirectory '$cleanSubdir' does not exist inside '${projectRoot.absolutePath}'.",
                attemptedPath = candidate.absolutePath
            )
        }

        return WorkingDirResolution.Ready(
            directory = candidate,
            normalizedProjectPath = projectRoot.absolutePath,
            createdMissingProjectRoot = createdMissing
        )
    }

    /**
     * Resolves a project or requested path for Termux execution without ever leaving literal "~/"
     * on workspace paths.
     */
    fun resolveTermuxWorkDir(
        projectDisplayPath: String?,
        requestedWorkDir: String? = null,
        externalStorageRoot: String = DEFAULT_EXTERNAL_STORAGE_ROOT
    ): TermuxWorkDirResolution {
        val raw = requestedWorkDir?.trim()?.takeIf { it.isNotEmpty() }
            ?: projectDisplayPath?.trim()?.takeIf { it.isNotEmpty() }
            ?: return TermuxWorkDirResolution(resolvedPath = null)

        val resolved = resolveAbsolutePath(raw, externalStorageRoot)
        if (resolved == null) {
            return TermuxWorkDirResolution(
                resolvedPath = null,
                isOpaqueContentUri = isContentUri(raw),
                note = if (isContentUri(raw)) {
                    "Project uses a SAF content:// folder; defaulting Termux to its home directory."
                } else {
                    null
                }
            )
        }
        val isShared = resolved.startsWith("/storage/", ignoreCase = true) ||
            resolved.startsWith("/sdcard", ignoreCase = true)
        return TermuxWorkDirResolution(
            resolvedPath = resolved,
            isSharedStoragePath = isShared
        )
    }

    private fun extractPrimarySubpathFromUriString(rawUri: String): String? {
        val decoded = runCatching {
            URLDecoder.decode(rawUri, StandardCharsets.UTF_8.name())
        }.getOrDefault(rawUri)
        val markerRegex = Regex("""(?i)(?:^|/)primary:(.*)$""")
        val match = markerRegex.find(decoded)
        if (match != null) {
            return match.groupValues[1].trimStart('/')
        }
        val idx = decoded.indexOf("primary:", ignoreCase = true)
        if (idx >= 0) {
            return decoded.substring(idx + "primary:".length)
                .substringBefore('?')
                .substringBefore('#')
                .trimStart('/')
        }
        return null
    }
}
