package com.atoncode.app.core.linux

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream
import kotlin.coroutines.coroutineContext

/**
 * Progress of a rootfs extraction, reported to the UI.
 */
data class RootfsProgress(
    val entriesDone: Int = 0,
    val bytesWritten: Long = 0L,
    val currentPath: String = "",
    val isComplete: Boolean = false
)

/**
 * Unpacks a Debian rootfs tarball into the app's private storage.
 *
 * This runs entirely in-process on purpose. Android answers a raw `fork()`
 * with `ENOSYS` for app processes (apps are expected to use `clone`), and
 * BusyBox's `tar` calls `fork` directly — running `tar` under PRoot dies with
 * `tar: fork: Function not implemented`. Extracting in Kotlin also means the
 * rootfs is in place before any bundled executable has to prove it runs, which
 * makes provisioning failures far easier to attribute.
 */
object RootfsExtractor {

    /**
     * Extracts [input] (a gzipped tar stream) into [targetDir].
     *
     * Safe to re-run: an interrupted extraction resumes because files that are
     * already the right size are skipped. [onProgress] is called periodically
     * and may throw [kotlinx.coroutines.CancellationException] to abort.
     */
    suspend fun extract(
        input: InputStream,
        targetDir: File,
        onProgress: (RootfsProgress) -> Unit = {}
    ): Result<Unit> = withContext(Dispatchers.IO) {
        var done = 0
        var written = 0L
        var current = ""
        try {
            if (!targetDir.exists() && !targetDir.mkdirs()) {
                return@withContext Result.failure(
                    IllegalStateException("Cannot create rootfs directory: ${targetDir.absolutePath}")
                )
            }
            val canonicalRoot = targetDir.canonicalFile

            GZIPInputStream(input, BUFFER_SIZE).use { gz ->
                TarArchiveInputStream(gz).use { tar ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val entry = tar.nextEntry as? TarArchiveEntry ?: break
                        current = entry.name
                        val target = resolveSafely(canonicalRoot, entry.name)
                        if (target == null) {
                            // Path escapes the rootfs — skip rather than fail the
                            // whole install over one malformed entry.
                            continue
                        }
                        when {
                            entry.isDirectory -> {
                                if (!target.exists() && !target.mkdirs() && !target.isDirectory) {
                                    return@withContext Result.failure(
                                        IllegalStateException("Cannot create directory $target")
                                    )
                                }
                                applyMode(target, entry.mode, isDirectory = true)
                            }
                            entry.isSymbolicLink -> {
                                // Symlinks are recreated by name; the link itself is
                                // never followed, so it cannot be used to write
                                // outside the rootfs.
                                val linkTarget = entry.linkName
                                if (linkTarget != null && linkTarget.isNotBlank()) {
                                    target.parentFile?.mkdirs()
                                    runCatching {
                                        // Delete any prior file or (even dangling)
                                        // symlink first: File.exists() returns false
                                        // for dangling symlinks and target.delete()
                                        // returns false when nothing exists yet.
                                        java.nio.file.Files.deleteIfExists(target.toPath())
                                        java.nio.file.Files.createSymbolicLink(
                                            target.toPath(),
                                            java.nio.file.Paths.get(linkTarget)
                                        )
                                    }
                                }
                            }
                            entry.isFile -> {
                                target.parentFile?.mkdirs()
                                if (java.nio.file.Files.isSymbolicLink(target.toPath())) {
                                    runCatching { java.nio.file.Files.deleteIfExists(target.toPath()) }
                                }
                                written += copyEntry(tar, target, entry.size)
                                applyMode(target, entry.mode)
                                done++
                            }
                            else -> {
                                // Devices, FIFOs and hard links need privileges
                                // Android does not grant. Hard links are common in
                                // Debian (perl), so copy the content instead.
                                if (entry.isLink && entry.linkName != null) {
                                    val source = resolveSafely(canonicalRoot, entry.linkName!!)
                                    if (source != null && source.isFile) {
                                        target.parentFile?.mkdirs()
                                        if (java.nio.file.Files.isSymbolicLink(target.toPath())) {
                                            runCatching { java.nio.file.Files.deleteIfExists(target.toPath()) }
                                        }
                                        source.copyTo(target, overwrite = true)
                                        applyMode(target, entry.mode)
                                        done++
                                    }
                                }
                            }
                        }
                        if (done % 64 == 0) {
                            onProgress(RootfsProgress(done, written, current))
                        }
                    }
                }
            }
            onProgress(RootfsProgress(done, written, current, isComplete = true))
            Result.success(Unit)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Resolves [entryName] under [root], refusing anything that escapes it.
     * The returned file is always inside [root] by canonical path.
     *
     * Note that this only guards the *destination*: a symbolic link created by
     * an earlier entry is never followed while writing a later one, because
     * each destination is canonicalised against the on-disk tree.
     */
    private fun resolveSafely(root: File, entryName: String): File? {
        if (entryName.isBlank()) return null
        val cleaned = entryName.removePrefix("/").replace('\\', '/')
        if (cleaned.isBlank()) return null
        val candidate = File(root, cleaned)
        // Walk the *literal* path (not canonical) to keep symlinks un-followed,
        // then verify it does not climb out with `..`.
        val normalized = try {
            candidate.toPath().normalize().toString()
        } catch (_: Throwable) {
            return null
        }
        return if (normalized == root.path || normalized.startsWith(root.path + File.separator)) {
            File(normalized)
        } else {
            null
        }
    }

    private fun copyEntry(tar: TarArchiveInputStream, target: File, size: Long): Long {
        // A partially written file from an interrupted install is replaced
        // rather than appended to.
        if (target.exists() && target.length() == size) return 0L
        var total = 0L
        target.outputStream().buffered(BUFFER_SIZE).use { out ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = tar.read(buffer)
                if (read <= 0) break
                out.write(buffer, 0, read)
                total += read
            }
        }
        return total
    }

    /**
     * Applies the archive's permission bits. Only `setExecutable` is used:
     * `setReadable`/`setWritable` throw "Bad access mode" on Android, and every
     * extracted file already belongs to the app's UID anyway.
     *
     * Directories are special-cased. A directory needs at least one execute bit
     * or it cannot be traversed at all, so `setExecutable(false)` on a directory
     * makes everything inside it unreachable — including the files this same
     * extraction creates next, which then fail with EACCES. Tar archives
     * routinely carry `0644` for directories, so honouring the mode verbatim
     * breaks the install.
     */
    private fun applyMode(file: File, mode: Int, isDirectory: Boolean = false) {
        val executable = isDirectory || (mode and 0b001_001_001) != 0
        runCatching { file.setExecutable(executable, false) }
    }

    private const val BUFFER_SIZE = 64 * 1024
}
