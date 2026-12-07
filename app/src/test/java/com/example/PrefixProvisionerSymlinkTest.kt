package com.example

import com.atoncode.app.core.shell.PrefixProvisioner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

/**
 * The bootstrap zip stores symlinks out-of-band in `SYMLINKS.txt`; if these are
 * not replayed, `bin/sh` never exists and the prefix cannot run anything.
 */
class PrefixProvisionerSymlinkTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parseSymlinks_readsTermuxFormat() {
        // Termux writes `readlink "$link"` + "←" + "$link", one per line, with a
        // leading "./" on the link path.
        val content = buildString {
            appendLine("bash←./bin/sh")
            appendLine("../../../lib/libbz2.so←./bin/bzip2")
            appendLine("")
            appendLine("no-arrow-here")
        }
        val entries = PrefixProvisioner.parseSymlinks(content)
        assertEquals(2, entries.size)
        assertEquals("bin/sh", entries[0].linkPath)
        assertEquals("bash", entries[0].target)
        assertEquals("bin/bzip2", entries[1].linkPath)
        assertEquals("../../../lib/libbz2.so", entries[1].target)
    }

    @Test
    fun parseSymlinks_toleratesAbsoluteAndDotSlashPaths() {
        val entries = PrefixProvisioner.parseSymlinks("/bin/sh←./bin/sh\n")
        assertEquals(1, entries.size)
        assertEquals("bin/sh", entries[0].linkPath)
    }

    @Test
    fun applySymlinks_createsLinksWithRelativeTargets() {
        val root = tempFolder.newFolder("usr")
        File(root, "bin").mkdirs()
        File(root, "bin/bash").writeText("#!/bin/sh\n", Charsets.UTF_8)

        val made = PrefixProvisioner.applySymlinks(root, "bash←./bin/sh\n")

        assertEquals(1, made)
        val link = File(root, "bin/sh")
        assertTrue(Files.isSymbolicLink(link.toPath()))
        // The target stays relative, so it resolves inside bin/ (not the root).
        assertEquals("bash", Files.readSymbolicLink(link.toPath()).toString())
        assertTrue(link.exists())
    }

    @Test
    fun applySymlinks_isIdempotent() {
        val root = tempFolder.newFolder("usr2")
        File(root, "bin").mkdirs()
        File(root, "bin/bash").writeText("x", Charsets.UTF_8)

        assertEquals(1, PrefixProvisioner.applySymlinks(root, "bash←./bin/sh\n"))
        // Running again must replace, not fail on "File exists".
        assertEquals(1, PrefixProvisioner.applySymlinks(root, "bash←./bin/sh\n"))
    }

    @Test
    fun applySymlinks_refusesToEscapeThePrefix() {
        val root = tempFolder.newFolder("usr3")
        val made = PrefixProvisioner.applySymlinks(root, "bash←./../../etc/passwd\n")
        assertEquals("a link outside the prefix must be rejected", 0, made)
        assertFalse(File(root.parentFile, "etc/passwd").exists())
    }
}
