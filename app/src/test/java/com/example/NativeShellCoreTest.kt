package com.example

import com.atoncode.app.core.shell.BootstrapAssetVerifier
import com.atoncode.app.core.shell.BootstrapResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Covers the Android-free half of the native-prefix spike: which bootstrap a
 * device picks, and whether what was downloaded is a real bootstrap before ~30
 * MB is unpacked into app storage.
 *
 * Nothing here needs a running pty, so these run on the JVM. That is deliberate:
 * a failing pty on the device must not be hidden behind a green unit test.
 */
class NativeShellCoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // ---- BootstrapResolver: ABI -> Termux arch -----------------------------

    @Test
    fun termuxArch_mapsAndroidAbiSpellings() {
        assertEquals("arm", BootstrapResolver.termuxArch("armeabi-v7a"))
        assertEquals("arm", BootstrapResolver.termuxArch("armeabi"))
        assertEquals("aarch64", BootstrapResolver.termuxArch("arm64-v8a"))
        assertEquals("x86_64", BootstrapResolver.termuxArch("x86_64"))
        assertEquals("i686", BootstrapResolver.termuxArch("x86"))
        assertNull("mips has no Termux bootstrap", BootstrapResolver.termuxArch("mips"))
    }

    @Test
    fun candidateAbis_keepsPreferenceOrderAndDropsUnsupported() {
        val abis = BootstrapResolver.candidateAbis(arrayOf("arm64-v8a", "armeabi-v7a", "mips"))
        assertEquals(listOf("arm64-v8a", "armeabi-v7a"), abis)
    }

    @Test
    fun candidateAbis_isDistinct() {
        val abis = BootstrapResolver.candidateAbis(arrayOf("armeabi-v7a", "armeabi-v7a"))
        assertEquals(listOf("armeabi-v7a"), abis)
    }

    @Test
    fun assetName_usesTheStagedBinSpelling() {
        // AGP decompresses assets ending in `.zip`; the CI script stages
        // `.zip.bin` so the extractor is handed bytes, not a directory.
        assertEquals(
            "termux/bootstrap-armeabi-v7a.zip.bin",
            BootstrapResolver.assetName("armeabi-v7a")
        )
    }

    @Test
    fun stageAsset_copiesTheStreamAndReusesTheFile() {
        val dir = tempFolder.newFolder("stage")
        val payload = ByteArray(2_000_000) { (it % 251).toByte() }

        val staged = BootstrapResolver.stageAsset("armeabi-v7a", dir) {
            ByteArrayInputStream(payload)
        }
        assertTrue(staged!!.isFile)
        assertEquals("bootstrap-armeabi-v7a.zip", staged.name)

        // A second call must find the staged file rather than re-copying.
        val reused = BootstrapResolver.stagedArchive("armeabi-v7a", dir)
        assertEquals(staged.absolutePath, reused?.absolutePath)
    }

    @Test
    fun stageAsset_returnsNullWhenTheAssetIsAbsent() {
        val dir = tempFolder.newFolder("stage2")
        assertNull(BootstrapResolver.stageAsset("arm64-v8a", dir) { null })
    }

    @Test
    fun stageAsset_rejectsATruncatedCopy() {
        val dir = tempFolder.newFolder("stage3")
        // Fewer bytes than a real bootstrap: the copy must be discarded so a
        // half-downloaded asset does not look usable.
        val staged = BootstrapResolver.stageAsset("arm64-v8a", dir) {
            ByteArrayInputStream(ByteArray(1024))
        }
        assertNull(staged)
    }

    // ---- BootstrapAssetVerifier --------------------------------------------

    @Test
    fun verify_acceptsARealShapedBootstrapAndItsArch() {
        val zip = tempFolder.newFile("bootstrap-arm.zip")
        writeBootstrap(zip, machine = 0x28) // EM_ARM

        val report = BootstrapAssetVerifier.verify(zip, expectArch = "arm")

        assertTrue(report.error ?: "no error", report.isUsable)
        assertTrue(report.hasBashEntry)
        assertTrue(report.hasSymlinksFile)
        assertEquals(3, report.fileCount)
    }

    @Test
    fun verify_rejectsAnArchiveBuiltForAnotherCpu() {
        val zip = tempFolder.newFile("bootstrap-arm-wrongabi.zip")
        writeBootstrap(zip, machine = 0x28) // ARM

        val report = BootstrapAssetVerifier.verify(zip, expectArch = "aarch64")

        assertFalse("a 32-bit device must not extract the 64-bit archive", report.isUsable)
        val error = report.error.orEmpty()
        assertTrue(error.contains("arm"))
        assertTrue(error.contains("aarch64"))
    }

    @Test
    fun verify_rejectsAnHtmlErrorPage() {
        val notAZip = tempFolder.newFile("bootstrap-broken.zip.bin")
        notAZip.writeText("<html><body>404 Not Found</body></html>")

        val report = BootstrapAssetVerifier.verify(notAZip)

        assertFalse(report.isUsable)
        assertTrue(report.error!!.contains("bytes"))
    }

    @Test
    fun verify_rejectsAZipWithoutBash() {
        val zip = tempFolder.newFile("bootstrap-nobash.zip")
        writeZip(
            zip,
            linkedMapOf(
                "bin/sh" to randomBytes(2_000_000),
                "SYMLINKS.txt" to "bash\u2190./bin/sh\n".toByteArray()
            )
        )

        val report = BootstrapAssetVerifier.verify(zip)

        assertFalse(report.isUsable)
        assertTrue(report.error!!.contains("bin/bash"))
    }

    @Test
    fun verify_rejectsAZipWithoutSymlinksFile() {
        val zip = tempFolder.newFile("bootstrap-nosymlinks.zip")
        writeZip(
            zip,
            linkedMapOf(
                "bin/bash" to (elfHeader(0x28) + randomBytes(2_000_000))
            )
        )

        val report = BootstrapAssetVerifier.verify(zip)

        assertFalse(report.isUsable)
        assertTrue(report.error!!.contains("SYMLINKS.txt"))
    }

    @Test
    fun archOf_fallsBackToTheAbiName() {
        assertEquals("arm", BootstrapAssetVerifier.archOf("armeabi-v7a"))
        assertEquals("weird-abi", BootstrapAssetVerifier.archOf("weird-abi"))
    }

    // ---- NativePtyProbe environment ---------------------------------------

    @Test
    fun prefixEnvironment_setsPrefixAndOmitsLdLibraryPath() {
        val env = com.atoncode.app.core.shell.NativePtyProbe.prefixEnvironment(
            prefixPath = "/data/data/aton.codes/files/usr",
            homePath = "/data/data/aton.codes/files/home"
        ).associate { entry ->
            val idx = entry.indexOf('=')
            entry.substring(0, idx) to entry.substring(idx + 1)
        }

        assertEquals("/data/data/aton.codes/files/usr", env["PREFIX"])
        assertEquals("/data/data/aton.codes/files/home", env["HOME"])
        assertEquals("/data/data/aton.codes/files/usr/tmp", env["TMPDIR"])
        assertTrue(env["PATH"].orEmpty().startsWith("/data/data/aton.codes/files/usr/bin:"))
        assertFalse("LD_LIBRARY_PATH must stay unset so /system/bin tools work", env.containsKey("LD_LIBRARY_PATH"))
    }

    // ---- fixtures ----------------------------------------------------------

    /**
     * Builds a zip with the three entries a bootstrap always has: `bin/bash`
     * (as an ELF for [machine]), `SYMLINKS.txt`, and a large incompressible
     * member so the archive itself clears the minimum-size check.
     */
    private fun writeBootstrap(file: File, machine: Int) {
        writeZip(
            file,
            linkedMapOf(
                "bin/bash" to (elfHeader(machine) + randomBytes(2_000_000)),
                "SYMLINKS.txt" to "bash\u2190./bin/sh\n".toByteArray(),
                "lib/libbig.so" to randomBytes(1_200_000)
            )
        )
    }

    /**
     * Incompressible bytes: the archive has to clear the minimum-size check on
     * its *compressed* size, and a repeating pattern would squash to a few KB
     * and trip the "download failed" branch instead of the branch under test.
     */
    private fun randomBytes(count: Int): ByteArray =
        ByteArray(count).also { java.util.Random(42).nextBytes(it) }

    private fun writeZip(file: File, entries: Map<String, ByteArray>) {
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    /** Twenty bytes of ELF header with `e_machine` = [machine] (little-endian). */
    private fun elfHeader(machine: Int): ByteArray = ByteArray(20).also { h ->
        h[0] = 0x7F
        h[1] = 'E'.code.toByte()
        h[2] = 'L'.code.toByte()
        h[3] = 'F'.code.toByte()
        h[4] = 1 // 32-bit
        h[5] = 1 // little-endian
        h[6] = 1 // version
        h[18] = (machine and 0xFF).toByte()
        h[19] = ((machine shr 8) and 0xFF).toByte()
    }
}
