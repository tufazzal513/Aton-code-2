package com.atoncode.app.core.files

object PathSanitizer {
    /**
     * Validates a project-relative path and rejects traversal attempts (.., leading /, null bytes).
     * Returns normalized path segments, or null if the path is unsafe.
     */
    fun sanitizeRelativePath(relativePath: String): List<String>? {
        if (relativePath.contains('\u0000')) return null
        val trimmed = relativePath.trim().replace('\\', '/')
        if (trimmed.isEmpty() || trimmed == ".") return emptyList()
        if (trimmed.startsWith("/")) return null
        val segments = trimmed.split('/').filter { it.isNotEmpty() && it != "." }
        if (segments.any { it == ".." }) return null
        return segments
    }
}
