package com.example

import com.atoncode.app.core.linux.BindMount
import com.atoncode.app.core.linux.LinuxPaths
import com.atoncode.app.core.linux.ProotCommandBuilder
import com.atoncode.app.core.linux.RootfsExtractor
import com.atoncode.app.core.linux.RootfsProgress
import kotlinx.coroutines.runBlocking
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream

/**
 * Covers the parts of the in-app Linux environment that can be exercised
 * without a device: rootfs extraction safety and PRoot argument construction.
 *
 * The extractor tests matter most. They run in CI on every push, so a mistake
 * that would otherwise surface as "apt is broken" 300 MB into a device install
 * gets caught here instead.
 */
class LinuxEnvironmentTests {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // ---------------------------------------------------------------- extractor

    @Test
    fun `extracts regular files and directories`() = runBlocking {
        val target = tempFolder.newFolder("rootfs")
        val archive = gzipTar(
            "bin" to Entry("bin", isDir = true),
            "bin/echo" to Entry("bin/echo", content = "#!/bin/sh\necho hi\n", mode = 0b111_101_101),
            "etc/os-release" to Entry("etc/os-release", content = "NAME=Debian\n")
        )

        val result = RootfsExtractor.extract(archive.inputStream(), target)

        assertTrue("extraction failed: ${result.exceptionOrNull()?.message}", result.isSuccess)
        assertEquals("#!/bin/sh\necho hi\n", File(target, "bin/echo").readText())
        assertEquals("NAME=Debian\n", File(target, "etc/os-release").readText())
    }

    @Test
    fun `marks executable bits and leaves other files non-executable`() = runBlocking {
        val target = tempFolder.newFolder("rootfs-modes")
        gzipTar(
            "bin/tool" to Entry("bin/tool", content = "x", mode = 0b111_101_101),
            "etc/plain" to Entry("etc/plain", content = "y", mode = 0b110_100_100)
        ).inputStream().use { RootfsExtractor.extract(it, target) }

        assertTrue("0755 file should be executable", File(target, "bin/tool").canExecute())
        assertFalse("0644 file should not be executable", File(target, "etc/plain").canExecute())
    }

    @Test
    fun `extracts symlinks including Debian usrmerge links`() = runBlocking {
        // Debian bookworm+/trixie stores real files in usr/bin and usr/lib and
        // makes /bin and /lib symlinks. If symlink creation is skipped,
        // execve("/usr/bin/env") fails with ENOENT because /lib/ld-linux* is
        // missing and isInstalled() sees no /bin/bash.
        val target = tempFolder.newFolder("rootfs-symlinks")
        val archive = gzipTar(
            "bin" to Entry("bin", linkTarget = "usr/bin"),
            "lib" to Entry("lib", linkTarget = "usr/lib"),
            "usr" to Entry("usr", isDir = true),
            "usr/bin" to Entry("usr/bin", isDir = true),
            "usr/lib" to Entry("usr/lib", isDir = true),
            "usr/bin/bash" to Entry("usr/bin/bash", content = "elf-bash", mode = 0b111_101_101),
            "usr/bin/env" to Entry("usr/bin/env", content = "elf-env", mode = 0b111_101_101),
            "usr/bin/sh" to Entry("usr/bin/sh", linkTarget = "bash"),
            "usr/lib/ld-linux-armhf.so.3" to Entry("usr/lib/ld-linux-armhf.so.3", content = "ld")
        )

        val result = RootfsExtractor.extract(archive.inputStream(), target)
        assertTrue("extraction failed: ${result.exceptionOrNull()?.message}", result.isSuccess)
        assertTrue("bin symlink must exist", java.nio.file.Files.isSymbolicLink(File(target, "bin").toPath()))
        assertTrue("lib symlink must exist", java.nio.file.Files.isSymbolicLink(File(target, "lib").toPath()))
        assertTrue("/bin/bash must resolve through /bin -> usr/bin", File(target, "bin/bash").exists())
        assertTrue("/lib/ld-linux-armhf.so.3 must resolve through /lib -> usr/lib", File(target, "lib/ld-linux-armhf.so.3").exists())
        assertEquals("elf-bash", File(target, "usr/bin/sh").readText())

        // Re-extracting over existing symlinks must also succeed cleanly.
        val second = RootfsExtractor.extract(archive.inputStream(), target)
        assertTrue("re-extraction over symlinks failed: ${second.exceptionOrNull()?.message}", second.isSuccess)
    }

    @Test
    fun `keeps directories traversable even when the archive says 0644`() = runBlocking {
        // Real tar archives (docker export, dpkg) often carry 0644 on directory
        // entries. Turning the execute bit off on a directory makes it
        // untraversable, so every file written inside it afterwards fails.
        val target = tempFolder.newFolder("rootfs-dir-modes")
        val result = RootfsExtractor.extract(
            gzipTar(
                "var" to Entry("var", isDir = true, mode = 0b110_100_100),
                "var/lib" to Entry("var/lib", isDir = true, mode = 0b110_100_100),
                "var/lib/state" to Entry("var/lib/state", content = "hi\n", mode = 0b110_100_100)
            ).inputStream(),
            target
        )

        assertTrue("extraction failed: ${result.exceptionOrNull()?.message}", result.isSuccess)
        assertTrue("directory with mode 0644 must stay traversable", File(target, "var/lib").canExecute())
        assertEquals("nested file must be written", "hi\n", File(target, "var/lib/state").readText())
    }

    @Test
    fun `refuses entries that escape the target directory`() = runBlocking {
        val root = tempFolder.newFolder("sandbox")
        val target = File(root, "rootfs")
        val escapedFile = File(root, "pwned.txt")

        val result = RootfsExtractor.extract(
            gzipTar("../pwned.txt" to Entry("../pwned.txt", content = "escaped")).inputStream(),
            target
        )

        // The batch succeeds; the hostile entry is skipped rather than fatal.
        assertTrue(result.isSuccess)
        assertFalse("path traversal must not write outside the rootfs", escapedFile.exists())
    }

    @Test
    fun `reports completion exactly once`() = runBlocking {
        val target = tempFolder.newFolder("rootfs-progress")
        val archive = gzipTar(
            *(1..8).map { "f$it" to Entry("f$it", content = "content-$it") }.toTypedArray()
        )

        val snapshots = mutableListOf<RootfsProgress>()
        val result = RootfsExtractor.extract(archive.inputStream(), target) { snapshots += it }

        assertTrue(result.isSuccess)
        assertEquals(
            "completion must be signalled exactly once",
            1,
            snapshots.count { it.isComplete }
        )
        assertEquals("all files written", 8, (1..8).count { File(target, "f$it").exists() })
    }

    @Test
    fun `re-extracting the same archive is idempotent`() = runBlocking {
        val target = tempFolder.newFolder("rootfs-resume")
        val archive = gzipTar(
            "a.txt" to Entry("a.txt", content = "aaa"),
            "b.txt" to Entry("b.txt", content = "bbb")
        )

        archive.inputStream().use { RootfsExtractor.extract(it, target) }
        archive.inputStream().use { RootfsExtractor.extract(it, target) }

        assertEquals("aaa", File(target, "a.txt").readText())
        assertEquals("bbb", File(target, "b.txt").readText())
    }

    // ------------------------------------------------------------ PRoot argv

    @Test
    fun `proot invocation carries every load-bearing flag`() {
        val paths = testPaths()
        val invocation = ProotCommandBuilder.build(paths = paths, command = "echo hi")
        val argv = invocation.argv

        assertTrue("must launch the staged proot binary", argv[0].endsWith("libproot.so"))
        assertTrue("rootfs must be given", argv.any { it.startsWith("--rootfs=") })
        // Android refuses link(2) in app data; dpkg needs the emulation.
        assertTrue("--link2symlink is required for dpkg", "--link2symlink" in argv)
        // apt's download method needs SysV IPC.
        assertTrue("--sysvipc is required for apt", "--sysvipc" in argv)
        assertTrue("--kill-on-exit prevents orphaned processes", "--kill-on-exit" in argv)
        assertTrue("uid 0 must be faked", "-0" in argv)
        assertTrue("/dev must be visible", argv.containsAll(listOf("-b", "/dev:/dev")))
        assertTrue("/proc must be visible", argv.containsAll(listOf("-b", "/proc:/proc")))
        assertTrue("/sys must be visible", argv.containsAll(listOf("-b", "/sys:/sys")))
        assertTrue(
            "a writable /dev/shm is required or apt hangs",
            argv.any { it.endsWith(":/dev/shm") }
        )
        assertTrue("command must run through bash -lc", argv.containsAll(listOf("/bin/bash", "-lc", "echo hi")))
    }

    @Test
    fun `PROOT_NO_SECCOMP is never set`() {
        val paths = testPaths()
        val env = ProotCommandBuilder.processEnvironment(paths)
        // proot only tests for the variable's presence, so even "0" disables the
        // mode that rewrites rename(2) into renameat, and apt breaks.
        assertFalse("PROOT_NO_SECCOMP must be absent", env.containsKey("PROOT_NO_SECCOMP"))

        val invocation = ProotCommandBuilder.build(paths = paths, command = "true")
        assertFalse(invocation.environment.containsKey("PROOT_NO_SECCOMP"))
        assertFalse(
            "it must not be injected into the guest environment either",
            invocation.argv.any { it.startsWith("PROOT_NO_SECCOMP") }
        )
    }

    @Test
    fun `loader and temp dir point at real locations`() {
        val paths = testPaths()
        val env = ProotCommandBuilder.processEnvironment(paths)

        assertEquals(
            "PROOT_LOADER must point at the stub in nativeLibraryDir",
            File(paths.nativeLibDir, "libproot-loader.so").absolutePath,
            env["PROOT_LOADER"]
        )
        assertEquals(
            "PROOT_TMP_DIR must be writable or forked children die",
            paths.tmpDir.absolutePath,
            env["PROOT_TMP_DIR"]
        )
        assertEquals(
            "proot is linked against libs in nativeLibraryDir",
            paths.nativeLibDir.absolutePath,
            env["LD_LIBRARY_PATH"]
        )
        // Deliberately not set, for the same reason as PROOT_NO_SECCOMP.
        assertFalse(env.containsKey("LD_PRELOAD"))
    }

    @Test
    fun `bind mounts and read-only flags reach the command line`() {
        val paths = testPaths()
        val invocation = ProotCommandBuilder.build(
            paths = paths,
            command = "ls",
            binds = listOf(
                BindMount("/storage/emulated/0/project", "/workspace"),
                BindMount("/data/certs", "/certs", readOnly = true)
            )
        )
        assertTrue(invocation.argv.contains("/storage/emulated/0/project:/workspace"))
        assertTrue(
            "read-only binds use a trailing bang",
            invocation.argv.contains("/data/certs:/certs!")
        )
    }

    @Test
    fun `guest environment is scrubbed with env -i`() {
        val paths = testPaths()
        val invocation = ProotCommandBuilder.build(paths = paths, command = "env")
        val argv = invocation.argv

        // `env -i` wipes the inherited environment, so no API key can leak in.
        val envIndex = argv.indexOf("/usr/bin/env")
        assertTrue("/usr/bin/env must be used", envIndex >= 0)
        assertEquals("-i", argv[envIndex + 1])
        assertFalse(
            "the host process environment must not be forwarded",
            invocation.environment.keys.any { it.startsWith("OPENAI") || it.startsWith("ANTHROPIC") }
        )
    }

    @Test
    fun `missing runtime components are reported`() {
        val paths = testPaths()
        val missing = ProotCommandBuilder.missingRuntimeComponents(paths)
        assertEquals("nothing staged yet, so both binaries are missing", 2, missing.size)
        assertFalse(ProotCommandBuilder.runtimeIsUsable(paths))
    }

    @Test
    fun `runtime becomes usable once binaries are staged`() {
        val paths = testPaths()
        File(paths.nativeLibDir, "libproot.so").writeText("stub")
        File(paths.nativeLibDir, "libproot-loader.so").writeText("stub")

        assertTrue(ProotCommandBuilder.missingRuntimeComponents(paths).isEmpty())
        assertTrue(ProotCommandBuilder.runtimeIsUsable(paths))
    }

    // ------------------------------------------------------------------ helpers

    private fun testPaths(): LinuxPaths {
        val base = File(tempFolder.root, "appfiles")
        val native = File(tempFolder.root, "libs")
        base.mkdirs()
        native.mkdirs()
        return LinuxPaths.resolve(base, native)
    }

    private data class Entry(
        val name: String,
        val content: String = "",
        val isDir: Boolean = false,
        val mode: Int = 0b110_100_100,
        val linkTarget: String? = null
    )

    private fun gzipTar(vararg entries: Pair<String, Entry>): ByteArray {
        val raw = ByteArrayOutputStream()
        GZIPOutputStream(raw).use { gz ->
            TarArchiveOutputStream(gz).use { tar ->
                tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                entries.forEach { (_, entry) ->
                    val tarEntry = when {
                        entry.linkTarget != null -> {
                            TarArchiveEntry(entry.name, TarArchiveEntry.LF_SYMLINK).apply {
                                linkName = entry.linkTarget
                            }
                        }
                        entry.isDir -> TarArchiveEntry(entry.name + "/")
                        else -> TarArchiveEntry(entry.name).apply {
                            size = entry.content.toByteArray().size.toLong()
                        }
                    }
                    tarEntry.mode = entry.mode
                    tar.putArchiveEntry(tarEntry)
                    if (!entry.isDir && entry.linkTarget == null) tar.write(entry.content.toByteArray())
                    tar.closeArchiveEntry()
                }
            }
        }
        return raw.toByteArray()
    }
}