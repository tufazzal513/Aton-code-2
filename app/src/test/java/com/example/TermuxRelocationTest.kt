package com.example

import com.atoncode.app.core.shell.TermuxRelocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files

/**
 * Guards the "ten byte gap" invariant: `com.termux` and `aton.codes` are both
 * ten characters, so relocating a prefix rewrites bytes in place and every file
 * keeps its original size.
 */
class TermuxRelocationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun targetPackage_requiresSameLengthAsTermuxPackage() {
        assertEquals(10, TermuxRelocation.TERMUX_PACKAGE.length)
        assertEquals("aton.codes", TermuxRelocation.targetPackage("aton.codes"))
        // Too short, too long, and the identity case are all rejected.
        assertNull(TermuxRelocation.targetPackage("com.atoncode.app"))
        assertNull(TermuxRelocation.targetPackage("aton.code"))
        assertNull(TermuxRelocation.targetPackage(TermuxRelocation.TERMUX_PACKAGE))
    }

    @Test
    fun relocateTree_rewritesContentAndPreservesFileSize() {
        val root = tempFolder.newFolder("prefix")
        val bin = File(root, "bin").apply { mkdirs() }
        val etc = File(root, "etc").apply { mkdirs() }

        val script = File(bin, "termux-open")
        val original = """
            #!/data/data/com.termux/files/usr/bin/bash
            PREFIX=/data/data/com.termux/files/usr
            am start -a com.termux.open
        """.trimIndent()
        script.writeText(original, StandardCharsets.UTF_8)
        val sizeBefore = script.length()

        // A file with three separate occurrences, all of them on one line.
        val config = File(etc, "sources.list")
        config.writeText("deb [signed-by=com.termux.key] https://com.termux/repo stable main", StandardCharsets.UTF_8)
        val configSizeBefore = config.length()

        val report = TermuxRelocation.relocateTree(root, "aton.codes")

        assertTrue("expected no failures, got ${report.failures}", report.isClean)
        assertEquals(2, report.filesRewritten)
        // Three occurrences in the script plus two in the config.
        assertEquals(5L, report.bytesRewritten)

        assertEquals(
            original.replace("com.termux", "aton.codes"),
            script.readText(StandardCharsets.UTF_8)
        )
        assertFalse(script.readText().contains("com.termux"))
        assertEquals("file size must not change", sizeBefore, script.length())
        assertEquals(configSizeBefore, config.length())
        assertEquals(0L, TermuxRelocation.countOccurrences(script, "com.termux"))
        assertEquals(3L, TermuxRelocation.countOccurrences(script, "aton.codes"))
    }

    @Test
    fun relocateTree_patchesMatchesThatStraddleTheReadWindow() {
        val root = tempFolder.newFolder("straddle")
        // The scanner reads 256 KiB at a time; place a match so that it begins
        // just before a window boundary and continues past it.
        val padding = "x".repeat(256 * 1024 - 5)
        val file = File(root, "big.txt")
        file.writeText(padding + "com.termux" + "tail", StandardCharsets.UTF_8)

        val report = TermuxRelocation.relocateTree(root, "aton.codes")

        assertTrue(report.isClean)
        assertEquals(1L, report.bytesRewritten)
        assertEquals(1L, TermuxRelocation.countOccurrences(file, "aton.codes"))
        assertEquals(0L, TermuxRelocation.countOccurrences(file, "com.termux"))
    }

    @Test
    fun relocateTree_skipsArchivesAndKeptCompanionSuffixes() {
        val root = tempFolder.newFolder("skips")
        val apk = File(root, "am.apk").apply { writeBytes("com.termux.am".toByteArray()) }
        val jar = File(root, "lib.jar").apply { writeBytes("com.termux.jar".toByteArray()) }
        val companion = File(root, "helper.termuxam").apply { writeBytes("com.termux.helper".toByteArray()) }
        val plain = File(root, "run.sh").apply { writeText("echo com.termux", StandardCharsets.UTF_8) }

        val report = TermuxRelocation.relocateTree(root, "aton.codes")

        assertTrue(report.isClean)
        assertEquals(3, report.filesSkipped)
        // Skipped files keep their original bytes untouched.
        assertEquals("com.termux.am", apk.readText())
        assertEquals("com.termux.jar", jar.readText())
        assertEquals("com.termux.helper", companion.readText())
        assertEquals("echo aton.codes", plain.readText())
    }

    @Test
    fun relocateTree_retargetsSymlinksAndIgnoresLoops() {
        val root = tempFolder.newFolder("links")
        val usr = File(root, "files/usr").apply { mkdirs() }
        File(usr, "bash").writeText("com.termux", StandardCharsets.UTF_8)

        val link = File(root, "bin_sh")
        val created = runCatching {
            Files.createSymbolicLink(link.toPath(), File("files/usr/com.termux/bash").toPath())
            true
        }.getOrDefault(false)
        if (!created) return  // Filesystem without symlink support; nothing to assert.

        // A self-referential directory must not stall the walk.
        runCatching { Files.createSymbolicLink(File(root, "loop").toPath(), root.toPath()) }

        val report = TermuxRelocation.relocateTree(root, "aton.codes")

        assertTrue(report.isClean)
        assertEquals(1, report.symlinksRetargeted)
        assertEquals("files/usr/aton.codes/bash", Files.readSymbolicLink(link.toPath()).toString())
    }

    @Test
    fun relocateTree_rejectsWrongLengthPackageName() {
        val root = tempFolder.newFolder("bad")
        File(root, "a.sh").writeText("com.termux", StandardCharsets.UTF_8)

        val report = TermuxRelocation.relocateTree(root, "com.atoncode.app")

        assertFalse(report.isClean)
        assertEquals(0, report.filesRewritten)
        // The file must be left exactly as it was.
        assertEquals("com.termux", File(root, "a.sh").readText())
    }

    @Test
    fun writeIfChanged_isIdempotent() {
        val file = File(tempFolder.newFolder("idem"), "nested/config")

        assertTrue(TermuxRelocation.writeIfChanged(file, "one"))
        assertFalse("identical content must not be rewritten", TermuxRelocation.writeIfChanged(file, "one"))
        assertTrue(TermuxRelocation.writeIfChanged(file, "two"))
        assertEquals("two", file.readText())
    }
}
