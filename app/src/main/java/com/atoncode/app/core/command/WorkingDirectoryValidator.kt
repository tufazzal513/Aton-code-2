package com.atoncode.app.core.command

import java.io.File
import java.nio.file.Files

/**
 * Confines shell working directories and command arguments to the project or
 * workspace roots, refusing system paths, other apps' data and symlink escapes.
 */
object WorkingDirectoryValidator {
    private val alwaysBlockedSystemPrefixes = listOf(
        "/system", "/vendor", "/product", "/apex", "/proc", "/sys", "/dev",
        "/etc", "/root", "/sbin", "/mnt/runtime",
        "/data/app", "/data/misc", "/data/system", "/data/local"
    )

    private val appDataContainerPrefixes = listOf(
        "/data/data", "/data/user", "/data/user_de"
    )

    private val blockedAppPrivateSegments = setOf(
        "shared_prefs", "databases", "no_backup", "code_cache", "lib", "oat"
    )

    fun isProtectedPathString(rawPath: String): Boolean {
        val norm = rawPath.trim().replace('\\', '/')
        if (norm.isEmpty()) return false
        if (norm == "/" || norm == "~" || norm.startsWith("~/")) return norm == "/"
        val lower = norm.lowercase()
        if (alwaysBlockedSystemPrefixes.any { prefix -> lower == prefix || lower.startsWith("$prefix/") }) {
            return true
        }
        if (appDataContainerPrefixes.any { prefix -> lower == prefix || lower.startsWith("$prefix/") }) {
            return true
        }
        val segs = lower.split('/').filter { it.isNotEmpty() }
        if (segs.any { it in blockedAppPrivateSegments }) return true
        return false
    }

    private fun isAlwaysBlockedSystemPath(rawPath: String): Boolean {
        val norm = rawPath.trim().replace('\\', '/')
        if (norm.isEmpty()) return false
        if (norm == "/") return true
        val lower = norm.lowercase()
        if (alwaysBlockedSystemPrefixes.any { prefix -> lower == prefix || lower.startsWith("$prefix/") }) {
            return true
        }
        val segs = lower.split('/').filter { it.isNotEmpty() }
        return segs.any { it in blockedAppPrivateSegments }
    }

    private fun isValidAllowedRoot(canonicalRoot: File): Boolean {
        val norm = canonicalRoot.path.replace('\\', '/').lowercase()
        if (isAlwaysBlockedSystemPath(norm)) return false
        // Never treat broad /data/user or /data/data containers themselves as allowed roots
        if (appDataContainerPrefixes.any { prefix -> norm == prefix }) return false
        val segs = norm.split('/').filter { it.isNotEmpty() }
        if (norm.startsWith("/data/data/") && segs.size < 4) return false
        if ((norm.startsWith("/data/user/") || norm.startsWith("/data/user_de/")) && segs.size < 5) return false
        return true
    }

    private fun isInsideValidAllowedRoots(canonicalFile: File, canonicalRoots: List<File>): Boolean {
        val filePath = canonicalFile.toPath().normalize()
        return canonicalRoots.any { root ->
            isValidAllowedRoot(root) && filePath.startsWith(root.toPath().normalize())
        }
    }

    fun validateDirectory(targetDir: File, allowedRoots: List<File>): Result<File> = runCatching {
        require(allowedRoots.isNotEmpty()) { "No allowed working directory roots configured." }
        val pathStr = targetDir.path
        require(!pathStr.contains('\u0000')) { "Invalid path characters." }
        if (isAlwaysBlockedSystemPath(pathStr)) {
            throw SecurityException("Access to protected system or private app directory is blocked: $pathStr")
        }

        val canonicalTarget = targetDir.canonicalFile
        if (isAlwaysBlockedSystemPath(canonicalTarget.path)) {
            throw SecurityException("Resolved directory points to a protected path: ${canonicalTarget.path}")
        }

        val canonicalRoots = allowedRoots.map { it.canonicalFile }.filter { isValidAllowedRoot(it) }
        val matchingRoot = canonicalRoots.firstOrNull { root ->
            canonicalTarget.toPath().normalize().startsWith(root.toPath().normalize())
        } ?: throw SecurityException("Working directory '${targetDir.path}' is outside allowed project/workspace roots.")

        require(targetDir.exists() && targetDir.isDirectory) { "Directory does not exist: $pathStr" }

        // Walk segments from matching root to target checking for symlinks
        val rel = matchingRoot.toPath().normalize().relativize(canonicalTarget.toPath().normalize())
        var cursor = matchingRoot
        if (Files.isSymbolicLink(cursor.toPath())) {
            throw SecurityException("Symbolic link working directory root is not allowed.")
        }
        for (part in rel) {
            val seg = part.toString()
            if (seg.isEmpty() || seg == ".") continue
            cursor = File(cursor, seg)
            if (Files.isSymbolicLink(cursor.toPath())) {
                throw SecurityException("Symbolic links are not permitted in working directory path: ${cursor.path}")
            }
            if (seg.lowercase() in blockedAppPrivateSegments) {
                throw SecurityException("Access to protected app directory '$seg' is blocked.")
            }
        }
        canonicalTarget
    }

    /**
     * Checks command arguments and redirection targets to ensure none reference protected system paths,
     * app private directories, or escape allowedRoots via .. traversal or symlinks.
     */
    fun findPathViolationInArguments(
        tokens: List<String>,
        workingDir: File,
        allowedRoots: List<File>
    ): String? {
        val canonicalRoots = allowedRoots.map { it.canonicalFile }.filter { isValidAllowedRoot(it) }
        val canonicalWorkDir = workingDir.canonicalFile

        for (rawTok in tokens) {
            val candidates = extractPathCandidates(rawTok)
            for (candidate in candidates) {
                if (candidate.isEmpty()) continue
                if (candidate.contains('\u0000')) return "Null byte detected in path argument."
                if (candidate == "~" || candidate.startsWith("~/")) {
                    return "Home directory shortcut '$candidate' outside allowed workspace is blocked."
                }
                if (isAlwaysBlockedSystemPath(candidate)) {
                    return "Blocked access to protected path: $candidate"
                }

                // Resolve absolute or relative path candidates containing slashes or traversal markers
                if (candidate.startsWith("/") || candidate.contains("..")) {
                    val resolved = if (candidate.startsWith("/")) {
                        File(candidate)
                    } else {
                        File(canonicalWorkDir, candidate)
                    }
                    val canonical = runCatching { resolved.canonicalFile }.getOrNull()
                        ?: return "Unable to resolve path safely: $candidate"
                    if (isAlwaysBlockedSystemPath(canonical.path)) {
                        return "Resolved path targets protected directory: ${canonical.path}"
                    }
                    if (!isInsideValidAllowedRoots(canonical, canonicalRoots)) {
                        return "Path '$candidate' escapes allowed workspace/project boundaries."
                    }
                    if (Files.isSymbolicLink(resolved.toPath())) {
                        return "Symbolic link target is blocked: $candidate"
                    }
                } else {
                    if (isProtectedPathString(candidate)) {
                        return "Blocked access to protected path: $candidate"
                    }
                    // Check even single-segment symlink inside workingDir (e.g. `cat secret_link`)
                    val localFile = File(canonicalWorkDir, candidate)
                    if (Files.isSymbolicLink(localFile.toPath())) {
                        val targetCanon = runCatching { localFile.canonicalFile }.getOrNull()
                        val inside = targetCanon != null && isInsideValidAllowedRoots(targetCanon, canonicalRoots)
                        if (!inside) {
                            return "Symbolic link '$candidate' points outside allowed roots."
                        }
                    }
                }
            }
        }
        return null
    }

    private fun extractPathCandidates(token: String): List<String> {
        if (token.isEmpty()) return emptyList()
        if (token == "-" || token == "--") return emptyList()
        if (token.startsWith("-") && token.contains('=')) {
            return listOf(token.substringAfter('='))
        }
        if (token.startsWith("-")) {
            // Flag like -rf or -la (except if it has / like -I/system/...)
            val slashIdx = token.indexOf('/')
            return if (slashIdx >= 0) listOf(token.substring(slashIdx)) else emptyList()
        }
        return listOf(token)
    }
}
