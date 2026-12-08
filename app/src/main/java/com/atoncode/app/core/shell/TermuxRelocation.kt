package com.atoncode.app.core.shell

import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths

/**
 * Rewrites the Termux package name inside an already extracted Termux prefix.
 *
 * Termux's bootstrap and its `.deb` payloads hard-code `com.termux` in shell
 * scripts, wrapper executables, `*.pc` files, apt lists and embedded configs.
 * Rebuilding all of that from source is not an option on a phone, so the
 * prefix is used as shipped and only the package name is patched in place.
 *
 * The trick that makes this safe: `com.termux` and our `aton.codes` are both
 * exactly ten characters. Every replacement is byte-for-byte equal in length,
 * so no file grows, no offset shifts, and checksums baked into compiled
 * metadata stay where they were. Nothing here needs a decompiler.
 *
 * This is deliberately plain `java.io`: it must run in a JVM unit test with no
 * Android framework, so it takes the package name as a `String` instead of a
 * `Context`.
 */
object TermuxRelocation {

    /** The package name Termux bakes into its artifacts. */
    const val TERMUX_PACKAGE: String = "com.termux"

    /**
     * Files whose *name* ends with one of these belong to a Termux companion
     * app (`termux-am`, `termux-x11`). Their internal component names must keep
     * pointing at the real companion package, so they are left untouched.
     */
    val KEPT_SUFFIXES: List<String> = listOf(".termuxam", ".x11.")

    /**
     * Archives and bytecode that carry their own checksums or offsets cannot be
     * patched this way; rewriting them corrupts the container instead of
     * relocating it. They are skipped and must be handled separately.
     */
    val SKIPPED_EXTENSIONS: Set<String> = setOf(
        "apk", "jar", "zip", "aar", "whl", "dex", "jmod", "gz", "xz", "bz2", "deb"
    )

    /** Reading window for the in-place scan; large enough to amortise seeks. */
    private const val CHUNK_BYTES: Int = 256 * 1024

    data class Report(
        val filesScanned: Int = 0,
        val filesRewritten: Int = 0,
        val filesSkipped: Int = 0,
        val symlinksRetargeted: Int = 0,
        val bytesRewritten: Long = 0L,
        val failures: List<String> = emptyList()
    ) {
        val isClean: Boolean get() = failures.isEmpty()
    }

    /**
     * Returns [packageName] when it can replace [TERMUX_PACKAGE] byte-for-byte,
     * or `null` when relocation is impossible for this build.
     *
     * The single condition is length. Ten characters means every occurrence can
     * be swapped without moving a single byte of the surrounding file.
     */
    fun targetPackage(packageName: String): String? =
        packageName.takeIf { it != TERMUX_PACKAGE && it.length == TERMUX_PACKAGE.length }

    /**
     * Relocates [root] (an extracted prefix) to [packageName].
     *
     * Symbolic links are retargeted rather than rewritten: a link is a path, not
     * a byte range, so re-creating it keeps `bin/sh -> bash` style chains intact.
     */
    fun relocateTree(root: File, packageName: String): Report {
        val target = targetPackage(packageName)
            ?: return Report(
                failures = listOf(
                    "Package name '${packageName}' is ${packageName.length} characters; " +
                        "relocation needs exactly ${TERMUX_PACKAGE.length} to keep every byte offset stable."
                )
            )
        if (!root.isDirectory) {
            return Report(failures = listOf("Prefix directory does not exist: ${root.absolutePath}"))
        }

        val needle = TERMUX_PACKAGE.toByteArray(StandardCharsets.UTF_8)
        val replacement = target.toByteArray(StandardCharsets.UTF_8)

        var scanned = 0
        var rewritten = 0
        var skipped = 0
        var links = 0
        var bytes = 0L
        val failures = mutableListOf<String>()

        val pending = ArrayDeque<File>()
        val visited = mutableSetOf<String>()
        pending.addLast(root)
        while (pending.isNotEmpty()) {
            val dir = pending.removeFirst()
            // A prefix is full of symlinks back into itself; following them
            // would loop forever, so each canonical directory is entered once.
            val canonical = runCatching { dir.canonicalPath }.getOrNull() ?: continue
            if (!visited.add(canonical)) continue
            val children = dir.listFiles() ?: continue

            for (child in children) {
                if (isSymbolicLink(child)) {
                    scanned++
                    if (retarget(child, TERMUX_PACKAGE, target)) links++
                    continue
                }
                if (child.isDirectory) {
                    pending.addLast(child)
                    continue
                }
                if (!child.isFile) continue
                scanned++
                if (isSkipped(child.name)) {
                    skipped++
                    continue
                }
                val outcome = runCatching { rewriteFile(child, needle, replacement) }
                outcome.fold(
                    onSuccess = { count ->
                        if (count > 0) {
                            rewritten++
                            bytes += count
                        }
                    },
                    onFailure = { failures += "${child.absolutePath}: ${it.message ?: it::class.java.simpleName}" }
                )
            }
        }

        return Report(
            filesScanned = scanned,
            filesRewritten = rewritten,
            filesSkipped = skipped,
            symlinksRetargeted = links,
            bytesRewritten = bytes,
            failures = failures
        )
    }

    /** True when this entry is exempt from rewriting (see [KEPT_SUFFIXES] / [SKIPPED_EXTENSIONS]). */
    fun isSkipped(fileName: String): Boolean {
        val lower = fileName.lowercase()
        if (KEPT_SUFFIXES.any { lower.endsWith(it) }) return true
        val dot = lower.lastIndexOf('.')
        if (dot <= 0) return false
        return lower.substring(dot + 1) in SKIPPED_EXTENSIONS
    }

    /**
     * Replaces every occurrence of [needle] in [file] in place and returns how
     * many were written (`0` when the file is clean).
     *
     * Matches may straddle a window boundary, so each pass re-reads the last
     * `needle.size - 1` bytes of the previous window. The window then advances
     * past those bytes, which means a match starting at the same offset is never
     * counted or written twice.
     */
    fun rewriteFile(file: File, needle: ByteArray, replacement: ByteArray): Long {
        require(needle.isNotEmpty()) { "needle must not be empty" }
        require(needle.size == replacement.size) {
            "replacement must be the same length as the needle to keep offsets stable"
        }
        if (file.length() < needle.size) return 0L

        val advance = CHUNK_BYTES - needle.size + 1
        var found = 0L
        RandomAccessFile(file, "rw").use { raf ->
            val buffer = ByteArray(CHUNK_BYTES)
            var windowStart = 0L
            while (true) {
                val read = readFully(raf, buffer, windowStart)
                if (read < needle.size) break
                var index = 0
                val lastStart = read - needle.size
                while (index <= lastStart) {
                    if (matchesAt(buffer, index, needle)) {
                        raf.seek(windowStart + index)
                        raf.write(replacement)
                        found++
                        index += needle.size
                    } else {
                        index++
                    }
                }
                if (read < CHUNK_BYTES) break
                windowStart += advance
            }
        }
        return found
    }

    /** Counts occurrences without modifying the file; used by diagnostics. */
    fun countOccurrences(file: File, needle: String): Long {
        if (!file.isFile) return 0L
        val pattern = needle.toByteArray(StandardCharsets.UTF_8)
        if (pattern.isEmpty() || file.length() < pattern.size) return 0L
        val advance = CHUNK_BYTES - pattern.size + 1
        var found = 0L
        RandomAccessFile(file, "r").use { raf ->
            val buffer = ByteArray(CHUNK_BYTES)
            var windowStart = 0L
            while (true) {
                val read = readFully(raf, buffer, windowStart)
                if (read < pattern.size) break
                var index = 0
                val lastStart = read - pattern.size
                while (index <= lastStart) {
                    if (matchesAt(buffer, index, pattern)) {
                        found++
                        index += pattern.size
                    } else {
                        index++
                    }
                }
                if (read < CHUNK_BYTES) break
                windowStart += advance
            }
        }
        return found
    }

    private fun readFully(raf: RandomAccessFile, buffer: ByteArray, offset: Long): Int {
        raf.seek(offset)
        var total = 0
        while (total < buffer.size) {
            val read = raf.read(buffer, total, buffer.size - total)
            if (read <= 0) break
            total += read
        }
        return total
    }

    private fun matchesAt(buffer: ByteArray, index: Int, needle: ByteArray): Boolean {
        for (i in needle.indices) {
            if (buffer[index + i] != needle[i]) return false
        }
        return true
    }

    private fun isSymbolicLink(file: File): Boolean = runCatching {
        Files.isSymbolicLink(file.toPath())
    }.getOrDefault(false)

    /**
     * Re-points a symlink whose target embeds the old package name.
     * Returns true when the link was re-created.
     */
    private fun retarget(link: File, from: String, to: String): Boolean {
        val path: Path = link.toPath()
        val current = runCatching { Files.readSymbolicLink(path).toString() }.getOrNull() ?: return false
        if (!current.contains(from)) return false
        val updated = current.replace(from, to)
        return runCatching {
            Files.delete(path)
            Files.createSymbolicLink(path, Paths.get(updated))
            true
        }.getOrDefault(false)
    }

    /** Writes [content] only when it differs, so re-running setup is idempotent. */
    fun writeIfChanged(file: File, content: String): Boolean {
        val bytes = content.toByteArray(StandardCharsets.UTF_8)
        if (file.isFile && file.length() == bytes.size.toLong()) {
            val existing = runCatching { file.readBytes() }.getOrNull()
            if (existing != null && existing.contentEquals(bytes)) return false
        }
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        return true
    }

    /** True when [file] exists and is not a dangling link. */
    fun exists(file: File): Boolean =
        runCatching { Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS) }.getOrDefault(file.exists())
}
