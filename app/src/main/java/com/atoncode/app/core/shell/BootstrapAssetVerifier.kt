package com.atoncode.app.core.shell

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.File

/**
 * Checks a bootstrap archive *before* ~30 MB is extracted into app storage.
 *
 * Two failure modes have actually been seen in CI and on device:
 *
 *  * the CI download step wrote an HTML error page (GitHub rate limit, 404)
 *    and the `.bin` asset was a few hundred bytes, not a zip;
 *  * a build shipped only one ABI's archive, so the device had a valid zip for
 *    the wrong CPU.
 *
 * Both are cheap to detect by opening the archive's central directory, and both
 * produce confusing errors much later if they are not (the extractor would
 * report a corrupt zip, or `bash` would fail to exec with "format error").
 * This turns them into a one-line explanation.
 */
object BootstrapAssetVerifier {

    data class Report(
        val isUsable: Boolean,
        val fileSizeBytes: Long,
        val fileCount: Int,
        val hasBashEntry: Boolean,
        val hasSymlinksFile: Boolean,
        val error: String? = null
    )

    /** The cpu architecture a valid bootstrap was built for, e.g. `arm`. */
    fun archOf(abi: String): String = BootstrapResolver.termuxArch(abi) ?: abi

    /**
     * Opens [archive] and reports its shape.
     *
     * @param expectArch when non-null, the archive's `bin/bash` must be an ELF
     *   for this Termux arch, so a wrong-ABI bootstrap is rejected.
     */
    fun verify(archive: File, expectArch: String? = null): Report {
        if (!archive.isFile) {
            return Report(false, 0, 0, false, false, "Archive not found: ${archive.absolutePath}")
        }
        val size = archive.length()
        if (size < BootstrapResolver.MIN_BOOTSTRAP_BYTES) {
            return Report(
                isUsable = false,
                fileSizeBytes = size,
                fileCount = 0,
                hasBashEntry = false,
                hasSymlinksFile = false,
                error = "Archive is only $size bytes; the download step probably failed."
            )
        }

        return try {
            ZipFile.builder().setFile(archive).get().use { zip ->
                var count = 0
                var hasBash = false
                var hasSymlinks = false
                var bashArch: String? = null
                val entries = zip.entries
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    count++
                    when (entry.name) {
                        "bin/bash" -> {
                            hasBash = true
                            bashArch = elfMachine(zip, entry)
                        }
                        "SYMLINKS.txt" -> hasSymlinks = true
                    }
                }

                val archMismatch = expectArch != null && bashArch != null && bashArch != expectArch
                val error = when {
                    !hasBash -> "The archive has no bin/bash entry; it is not a Termux bootstrap."
                    !hasSymlinks -> "The archive has no SYMLINKS.txt; symlinks would be lost."
                    archMismatch ->
                        "The archive is built for $bashArch but this device needs $expectArch."
                    else -> null
                }
                Report(
                    isUsable = error == null,
                    fileSizeBytes = size,
                    fileCount = count,
                    hasBashEntry = hasBash,
                    hasSymlinksFile = hasSymlinks,
                    error = error
                )
            }
        } catch (t: Throwable) {
            Report(
                isUsable = false,
                fileSizeBytes = size,
                fileCount = 0,
                hasBashEntry = false,
                hasSymlinksFile = false,
                error = "Not a readable zip: ${t::class.java.simpleName}: ${t.message}"
            )
        }
    }

    /**
     * Reads the ELF `e_machine` of the first bytes of `bin/bash` and maps it to
     * a Termux arch name.
     *
     * The bootstrap's `bin/bash` is a real ELF binary, and its machine field is
     * the honest answer to "which CPU is this for" — there is no manifest in
     * the archive, and the file name is just whatever the download used.
     */
    private fun elfMachine(zip: ZipFile, entry: ZipArchiveEntry): String? = runCatching {
        zip.getInputStream(entry).use { stream ->
            val header = ByteArray(20)
            var read = 0
            while (read < header.size) {
                val n = stream.read(header, read, header.size - read)
                if (n < 0) break
                read += n
            }
            // EI_MAG0..3 must be 0x7F 'E' 'L' 'F'.
            if (read < 20 || header[0] != 0x7F.toByte() ||
                header[1] != 'E'.code.toByte() ||
                header[2] != 'L'.code.toByte() ||
                header[3] != 'F'.code.toByte()
            ) {
                return@runCatching null
            }
            // e_machine is a little-endian uint16 at offset 18 (EI_DATA == 1 is
            // by far the common case, and both Termux arches are LE).
            val machine = (header[18].toInt() and 0xFF) or ((header[19].toInt() and 0xFF) shl 8)
            machineName(machine)
        }
    }.getOrNull()

    private fun machineName(machine: Int): String? = when (machine) {
        0x28 -> "arm"        // EM_ARM
        0xB7 -> "aarch64"    // EM_AARCH64
        0x03 -> "i686"       // EM_386
        0x3E -> "x86_64"     // EM_X86_64
        else -> null
    }
}
