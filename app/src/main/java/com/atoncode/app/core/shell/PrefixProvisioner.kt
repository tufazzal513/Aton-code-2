package com.atoncode.app.core.shell

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.File

/**
 * Knows where an extracted Termux prefix lives and when it is usable.
 *
 * A Termux prefix is the `files/usr` tree taken out of `bootstrap-<arch>.zip`:
 * `bin/bash`, `bin/apt`, `etc/apt/sources.list`, `lib/…`. Once relocated (see
 * [TermuxRelocation]) it is the same layout Termux itself ships, which is what
 * lets unmodified `.deb` packages install into it.
 *
 * Note the deliberate absence of any Android type here: the whole provisioning
 * path is exercised by JVM unit tests.
 */
data class PrefixLayout(
    /** Where the prefix will be extracted, e.g. `<filesDir>/<pkg>/files`. */
    val filesDir: File,
    /** Package name whose data directory the prefix emulates. */
    val packageName: String
) {
    /** The `usr` root: `…/com.termux/files/usr` inside a real Termux install. */
    val prefixDir: File get() = File(filesDir, "usr")

    val binDir: File get() = File(prefixDir, "bin")
    val etcDir: File get() = File(prefixDir, "etc")
    val libDir: File get() = File(prefixDir, "lib")
    val homeDir: File get() = File(filesDir, "home")
    val tmpDir: File get() = File(prefixDir, "tmp")

    val bash: File get() = File(binDir, "bash")
    val aptGet: File get() = File(binDir, "apt-get")
    val sourcesList: File get() = File(etcDir, "apt/sources.list")

    /** Paths that must exist before apt can do anything useful. */
    fun missingComponents(): List<String> = buildList {
        if (!bash.isFile) add("bin/bash")
        if (!aptGet.isFile) add("bin/apt-get")
        if (!File(etcDir, "apt").isDirectory) add("etc/apt")
    }

    fun isUsable(): Boolean = missingComponents().isEmpty()

    /** True when this prefix is already relocated to [packageName]. */
    fun isRelocated(): Boolean {
        val needle = TermuxRelocation.TERMUX_PACKAGE
        if (!prefixDir.isDirectory) return false
        return TermuxRelocation.countOccurrences(bash, needle) == 0L &&
            TermuxRelocation.countOccurrences(File(binDir, "apt"), needle) == 0L
    }
}

/**
 * Turns a downloaded `bootstrap-<arch>.zip` into a usable prefix.
 *
 * Termux's bootstrap archive is a zip of the `$PREFIX` tree. The Unix mode of
 * each entry (which is how a symlink is recognised) is not exposed by
 * `java.util.zip`, so `commons-compress` is used to read it, and Termux's
 * out-of-band `SYMLINKS.txt` (see [applySymlinks]) is replayed. Without both,
 * `bin/sh` exists as a broken regular file and the prefix is useless.
 */
object PrefixProvisioner {

    data class Result(
        val extractedFiles: Int = 0,
        val symlinks: Int = 0,
        val directories: Int = 0,
        val skipped: Int = 0,
        val relocation: TermuxRelocation.Report? = null,
        val error: String? = null
    ) {
        val isSuccess: Boolean get() = error == null
    }

    /**
     * Extracts [archive] into `layout.filesDir` and relocates it.
     *
     * [relocate] is optional so an already-relocated prefix (or a prefix
     * belonging to a 10-character build) can be refreshed without rewriting.
     */
    fun extractBootstrap(
        archive: File,
        layout: PrefixLayout,
        relocate: Boolean = true
    ): Result {
        if (!archive.isFile) return Result(error = "Bootstrap archive not found: ${archive.absolutePath}")
        if (!layout.filesDir.exists() && !layout.filesDir.mkdirs()) {
            return Result(error = "Cannot create prefix directory: ${layout.filesDir.absolutePath}")
        }
        // Termux zips the *contents* of `$PREFIX`, so `bin/bash` in the archive
        // belongs at `filesDir/usr/bin/bash`. Resolving against `prefixDir`
        // lands it there without a second move.
        val targetRoot = layout.prefixDir
        targetRoot.mkdirs()

        var files = 0
        var links = 0
        var dirs = 0
        var skipped = 0
        try {
            ZipFile.builder().setFile(archive).get().use { zip ->
                val entries = zip.entries
                while (entries.hasMoreElements()) {
                    val entry: ZipArchiveEntry = entries.nextElement()
                    val name = entry.name.replace('\\', '/').removePrefix("./")
                    if (name.isBlank() || name.endsWith("/")) {
                        if (name.isNotBlank()) {
                            val dir = resolveSafely(targetRoot, name)
                            if (dir != null) {
                                dir.mkdirs()
                                dirs++
                            } else {
                                skipped++
                            }
                        }
                        continue
                    }
                    val target = resolveSafely(targetRoot, name)
                    if (target == null) {
                        skipped++
                        continue
                    }
                    target.parentFile?.mkdirs()
                    val mode = unixMode(entry)
                    val isLink = (mode and MODE_TYPE_MASK) == MODE_SYMLINK
                    zip.getInputStream(entry).use { input ->
                        if (isLink) {
                            val linkTarget = runCatching {
                                input.readBytes().toString(Charsets.UTF_8).trim()
                            }.getOrDefault("")
                            if (linkTarget.isNotEmpty()) {
                                runCatching { target.delete() }
                                val created = runCatching {
                                    java.nio.file.Files.createSymbolicLink(
                                        target.toPath(),
                                        File(linkTarget).toPath()
                                    )
                                    true
                                }.getOrDefault(false)
                                if (created) links++ else skipped++
                            } else {
                                skipped++
                            }
                        } else {
                            target.outputStream().buffered(BUFFER_SIZE).use { out ->
                                input.copyTo(out, BUFFER_SIZE)
                            }
                            applyMode(target, mode)
                            files++
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            return Result(
                extractedFiles = files,
                symlinks = links,
                directories = dirs,
                skipped = skipped,
                error = "Bootstrap extraction failed: ${t.message ?: t::class.java.simpleName}"
            )
        }

        // Termux stores symlinks out-of-band; replay them before relocating so
        // the links themselves are checked for a stale package name too.
        val symlinksFile = File(targetRoot, SYMLINKS_TXT)
        if (symlinksFile.isFile) {
            links += applySymlinks(targetRoot, symlinksFile.readText())
            runCatching { symlinksFile.delete() }
        }

        // Scope relocation to the prefix itself. `filesDir` also holds the
        // app's own data (databases, caches), and a blanket rewrite of every
        // `com.termux` occurrence there would be both wrong and destructive.
        val report = if (relocate) TermuxRelocation.relocateTree(layout.prefixDir, layout.packageName) else null
        return Result(
            extractedFiles = files,
            symlinks = links,
            directories = dirs,
            skipped = skipped,
            relocation = report,
            error = report?.let { r -> if (r.isClean) null else r.failures.firstOrNull() }
        )
    }

    /**
     * One entry from Termux's per-bootstrap `SYMLINKS.txt`.
     *
     * The file is the archive's only record of symlinks: it is written during
     * `create_bootstrap_archive` as `readlink "$link"` joined to `$link` by a
     * `←`, after the links themselves are removed from the tree. Without
     * replaying it, `bin/sh`, `bin/cc` and friends simply do not exist.
     */
    data class SymlinkEntry(val linkPath: String, val target: String)

    /** Reads `SYMLINKS.txt`: one `target←link` pair per line. */
    fun parseSymlinks(content: String): List<SymlinkEntry> = content.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .mapNotNull { line ->
            val arrow = line.indexOf(SYMLINK_ARROW)
            if (arrow <= 0) return@mapNotNull null
            val target = line.substring(0, arrow).trim()
            val link = line.substring(arrow + SYMLINK_ARROW.length).trim()
                .removePrefix("./")
                .removePrefix("/")
            if (target.isEmpty() || link.isEmpty()) null else SymlinkEntry(link, target)
        }
        .toList()

    /**
     * Recreates the symlinks recorded in [content] under [root] and returns how
     * many were made.
     *
     * The stored target is used verbatim: a link stored as `bash` is relative to
     * the link's own directory and must stay that way, or `bin/sh` would resolve
     * against the prefix root instead of `bin/`.
     */
    fun applySymlinks(root: File, content: String): Int {
        var made = 0
        for (entry in parseSymlinks(content)) {
            val link = resolveSafely(root, entry.linkPath) ?: continue
            link.parentFile?.mkdirs()
            runCatching { java.nio.file.Files.deleteIfExists(link.toPath()) }
            val ok = runCatching {
                java.nio.file.Files.createSymbolicLink(link.toPath(), File(entry.target).toPath())
                true
            }.getOrDefault(false)
            if (ok) made++
        }
        return made
    }

    /**
     * Reads the Unix mode from the zip's external attributes.
     *
     * The high 16 bits hold the POSIX mode created by `Info-ZIP`/`zip -y`; on a
     * zip written without Unix attributes this is 0, in which case the entry is
     * treated as a regular file with default permissions.
     */
    fun unixMode(entry: ZipArchiveEntry): Int = entry.unixMode

    /** True when the zip entry is a symbolic link per its mode bits. */
    fun isSymlinkEntry(entry: ZipArchiveEntry): Boolean =
        (unixMode(entry) and MODE_TYPE_MASK) == MODE_SYMLINK

    private const val MODE_TYPE_MASK = 0xF000

    /** Separator Termux uses in `SYMLINKS.txt` (U+2190). */
    private const val SYMLINK_ARROW = "\u2190"

    /** Name of the out-of-band symlink manifest inside a bootstrap archive. */
    private const val SYMLINKS_TXT = "SYMLINKS.txt"

    private fun applyMode(file: File, mode: Int) {
        // Same reasoning as RootfsExtractor: only the executable bit is safe to
        // set on Android, and a directory always needs to stay traversable.
        val executable = (mode and 0b001_001_001) != 0 || mode == 0
        runCatching { file.setExecutable(executable, false) }
    }

    private fun resolveSafely(root: File, entryName: String): File? {
        val cleaned = entryName.removePrefix("/")
        if (cleaned.isBlank()) return null
        val normalized = runCatching {
            File(root, cleaned).toPath().normalize().toString()
        }.getOrNull() ?: return null
        return if (normalized == root.path || normalized.startsWith(root.path + File.separator)) {
            File(normalized)
        } else {
            null
        }
    }

    private const val MODE_SYMLINK = 0xA000
    private const val BUFFER_SIZE = 64 * 1024
}
