package com.atoncode.app.core.files

import java.io.File

/**
 * Where a STEP 5c file-tool argument points: inside the active project, or on the
 * device outside it. Pure JVM so it can be unit tested without Android APIs.
 */
sealed interface TransferLocation {
    data class ProjectRelative(val relativePath: String) : TransferLocation
    data class DevicePath(val absolutePath: String) : TransferLocation
}

/**
 * Path classification shared by move_file, copy_file and file_stat.
 *
 * A leading slash (or a `primary:` storage path) means an absolute device path. Anything else
 * is validated as a project-relative path with PathSanitizer, so parent traversal is rejected here.
 * content:// URIs are rejected because device-level transfer uses java.io.File.
 */
object ProjectFileTransfer {

    fun classify(rawPath: String?): Result<TransferLocation> {
        val trimmed = rawPath?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Path cannot be empty."))
        }
        if (trimmed.contains('\u0000')) {
            return Result.failure(SecurityException("Blocked path: contains a null byte."))
        }
        if (ProjectPathResolver.isContentUri(trimmed)) {
            return Result.failure(
                IllegalArgumentException(
                    "content:// URI is not supported here. Use a project-relative path or an absolute device path such as /storage/emulated/0/Download/file.txt."
                )
            )
        }
        if (trimmed.startsWith("/") || trimmed.startsWith("primary:", ignoreCase = true)) {
            val normalized = ProjectPathResolver.resolveAbsolutePath(trimmed)
                ?: return Result.failure(IllegalArgumentException("Invalid device path '$trimmed'."))
            return Result.success(TransferLocation.DevicePath(normalized))
        }
        val segments = PathSanitizer.sanitizeRelativePath(trimmed)
            ?: return Result.failure(
                SecurityException(
                    "Blocked path '$trimmed': '..' traversal outside the active project sandbox is not allowed."
                )
            )
        if (segments.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("Path cannot be the project root; specify a file or folder.")
            )
        }
        return Result.success(TransferLocation.ProjectRelative(segments.joinToString("/")))
    }

    /** Returns the local project root folder when the active project is a real directory, else null. */
    fun localProjectRoot(projectDisplayPath: String?): File? {
        val raw = projectDisplayPath?.trim().orEmpty()
        if (raw.isEmpty() || ProjectPathResolver.isContentUri(raw)) return null
        val resolved = ProjectPathResolver.resolveAbsolutePath(raw) ?: return null
        return File(resolved)
    }

    /** Converts a classified location into a concrete java.io.File for device operations. */
    fun toFile(location: TransferLocation, projectDisplayPath: String?): Result<File> = when (location) {
        is TransferLocation.DevicePath -> Result.success(File(location.absolutePath))
        is TransferLocation.ProjectRelative -> {
            val root = localProjectRoot(projectDisplayPath)
                ?: return Result.failure(
                    IllegalStateException(
                        "The active project is not a local folder (SAF or missing workspace path). Open a local project folder to move or copy files between the project and device storage."
                    )
                )
            Result.success(File(root, location.relativePath))
        }
    }

    /**
     * Re-checks a classified device path against the active local project root.
     * An absolute path that actually lies inside the local project is normalized back to
     * ProjectRelative so project tools and permissions treat it as an internal path.
     * Paths outside the project (or SAF projects) stay DevicePath.
     */
    fun resolveForProject(location: TransferLocation, projectDisplayPath: String?): Result<TransferLocation> {
        if (location !is TransferLocation.DevicePath) return Result.success(location)
        val root = localProjectRoot(projectDisplayPath) ?: return Result.success(location)
        val rootPath = runCatching { root.canonicalFile }.getOrElse { root }.absolutePath.trimEnd('/')
        val candidatePath = runCatching { File(location.absolutePath).canonicalFile }
            .getOrNull()?.absolutePath?.trimEnd('/') ?: return Result.success(location)
        if (candidatePath == rootPath) {
            return Result.failure(
                IllegalArgumentException(
                    "Path refers to the active project root; specify a file or folder inside the project."
                )
            )
        }
        if (candidatePath.startsWith("$rootPath/")) {
            val relative = candidatePath.removePrefix("$rootPath/")
            if (PathSanitizer.sanitizeRelativePath(relative)?.isNotEmpty() == true) {
                return Result.success(TransferLocation.ProjectRelative(relative))
            }
        }
        return Result.success(location)
    }
}
