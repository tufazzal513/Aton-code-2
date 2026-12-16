package com.example

import com.atoncode.app.core.files.LocalDirectoryFileStore
import com.atoncode.app.core.files.SafeWriteSupport
import com.atoncode.app.core.files.TrashPolicy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * STEP 5e — crash-safe writes: same-folder temp file, atomic rename with rollback, disk-full and
 * mid-write failure handling, concurrent-edit version check, and the TTL-managed safety backup.
 * Pure-JVM tests (no Android APIs) runnable under `:app:testDebugUnitTest`.
 */
class Step5SafeWriteTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private fun tempFilesIn(dir: File): List<String> =
        dir.walkTopDown().filter { it.isFile && it.name.startsWith(SafeWriteSupport.TEMP_PREFIX) }
            .map { it.name }.toList()

    private fun backupEntries(trashRoot: File): List<File> =
        trashRoot.listFiles().orEmpty().filter { it.name.startsWith(SafeWriteSupport.BACKUP_ENTRY_PREFIX) }

    @Test
    fun atomicWrite_usesTempInSameFolder_replacesContent_andCleansUpTemp() {
        val project = tempFolder.newFolder("atomic_same_folder")
        val nested = File(project, "src/deep").apply { mkdirs() }
        val target = File(nested, "Main.kt").apply { writeText("old") }
        var tempParent: File? = null
        val hooks = SafeWriteSupport.Hooks(writeTemp = { temp, bytes ->
            tempParent = temp.parentFile
            temp.writeBytes(bytes)
        })

        val outcome = SafeWriteSupport.writeAtomically(target, "new".toByteArray(), hooks = hooks).getOrThrow()

        assertNotNull(tempParent)
        assertEquals(nested.canonicalFile, tempParent!!.canonicalFile)
        assertEquals("new", target.readText())
        assertTrue(tempFilesIn(project).isEmpty())
        assertTrue(outcome.backupFile == null)
    }

    @Test
    fun atomicWrite_diskFullMidWrite_leavesOriginalIntactAndRemovesTemp() {
        val project = tempFolder.newFolder("atomic_disk_full")
        val target = File(project, "notes.txt").apply { writeText("original content") }
        val hooks = SafeWriteSupport.Hooks(writeTemp = { temp, _ ->
            FileOutputStream(temp).use { out ->
                out.write("partial write before ENOSPC".toByteArray())
                out.flush()
            }
            throw IOException("write failed: ENOSPC (No space left on device)")
        })

        val res = SafeWriteSupport.writeAtomically(target, "new content".toByteArray(), hooks = hooks)

        assertTrue(res.isFailure)
        val msg = res.exceptionOrNull()!!.message.orEmpty()
        assertTrue(msg, msg.contains("Disk full"))
        assertTrue(msg, msg.contains("original file is untouched"))
        assertEquals("original content", target.readText())
        assertTrue(tempFilesIn(project).isEmpty())
    }

    @Test
    fun atomicWrite_exceptionMidWrite_leavesOriginalIntactAndRemovesTemp() {
        val project = tempFolder.newFolder("atomic_mid_write")
        val target = File(project, "notes.txt").apply { writeText("original content") }
        val hooks = SafeWriteSupport.Hooks(writeTemp = { temp, _ ->
            FileOutputStream(temp).use { out -> out.write("half".toByteArray()) }
            throw RuntimeException("simulated process death during write")
        })

        val res = SafeWriteSupport.writeAtomically(target, "new content".toByteArray(), hooks = hooks)

        assertTrue(res.isFailure)
        assertEquals("original content", target.readText())
        assertTrue(tempFilesIn(project).isEmpty())
    }

    @Test
    fun atomicWrite_exceptionBeforeRename_leavesOriginalIntactAndRemovesTemp() {
        val project = tempFolder.newFolder("atomic_before_rename")
        val target = File(project, "notes.txt").apply { writeText("original content") }
        val hooks = SafeWriteSupport.Hooks(
            writeTemp = { temp, bytes -> temp.writeBytes(bytes) },
            beforeCommit = { _, _ -> throw IOException("rename aborted by the filesystem") }
        )

        val res = SafeWriteSupport.writeAtomically(
            target = target,
            bytes = "new content".toByteArray(),
            hooks = hooks
        )

        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()!!.message.orEmpty().contains("Write failed"))
        assertEquals("original content", target.readText())
        assertTrue(tempFilesIn(project).isEmpty())
    }

    @Test
    fun concurrentEdit_storeRejectsStaleVersion_andKeepsNewerContent() = runTest {
        val project = tempFolder.newFolder("concurrent_store")
        val trash = File(tempFolder.root, "concurrent_trash")
        val store = LocalDirectoryFileStore(project, trash)
        store.writeFile("notes.txt", "v1").getOrThrow()
        val target = File(project, "notes.txt")
        val readInfo = store.getFileInfo("notes.txt").getOrThrow()

        // Someone else edits the file on disk after the AI read it.
        target.writeText("user edit")
        target.setLastModified(readInfo.lastModified + 5_000L)

        val stale = store.writeFile("notes.txt", "ai edit", expectedLastModifiedMs = readInfo.lastModified)
        assertTrue(stale.isFailure)
        assertTrue(stale.exceptionOrNull()!!.message.orEmpty().contains("changed on disk"))
        assertEquals("user edit", target.readText())

        // Re-reading gives the new version, which is accepted.
        val freshInfo = store.getFileInfo("notes.txt").getOrThrow()
        store.writeFile("notes.txt", "ai edit", expectedLastModifiedMs = freshInfo.lastModified).getOrThrow()
        assertEquals("ai edit", target.readText())
    }

    @Test
    fun concurrentEdit_duringWrite_abortsBeforeRename() {
        val project = tempFolder.newFolder("concurrent_race")
        val target = File(project, "race.txt").apply { writeText("v1") }
        val expected = target.lastModified()
        val hooks = SafeWriteSupport.Hooks(
            writeTemp = { temp, bytes -> temp.writeBytes(bytes) },
            beforeCommit = { _, t ->
                t.writeText("concurrent edit")
                t.setLastModified(expected + 2_000L)
            }
        )

        val res = SafeWriteSupport.writeAtomically(
            target = target,
            bytes = "ai edit".toByteArray(),
            expectedLastModifiedMs = expected,
            hooks = hooks
        )

        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()!!.message.orEmpty().contains("changed on disk"))
        assertEquals("concurrent edit", target.readText())
        assertTrue(tempFilesIn(project).isEmpty())
    }

    @Test
    fun writeBackup_oneSafetyBackupBeforeOverwrite_andOldBackupsSweptByTtl() = runTest {
        val project = tempFolder.newFolder("backup_proj")
        val trash = File(tempFolder.root, "backup_trash")
        val store = LocalDirectoryFileStore(project, trash)

        store.writeFile("src/notes.txt", "v1").getOrThrow()
        assertTrue("no backup is needed for a brand new file", backupEntries(trash).isEmpty())

        store.writeFile("src/notes.txt", "v2").getOrThrow()
        val firstEntries = backupEntries(trash)
        assertEquals(1, firstEntries.size)
        val firstBackup = firstEntries.single().walkTopDown().firstOrNull { it.isFile && it.name == "notes.txt" }
        assertNotNull("backup keeps the previous relative path and content", firstBackup)
        assertEquals("v1", firstBackup!!.readText())

        // Age the old backup past the 7 day TTL: the next write sweeps it.
        val expiredAt = System.currentTimeMillis() - TrashPolicy.DEFAULT_MAX_AGE_MS - 24L * 60L * 60L * 1000L
        firstEntries.single().setLastModified(expiredAt)

        store.writeFile("src/notes.txt", "v3").getOrThrow()
        assertFalse("expired backup entry is deleted by the trash TTL", firstEntries.single().exists())
        val secondEntries = backupEntries(trash)
        assertEquals(1, secondEntries.size)
        val secondBackup = secondEntries.single().walkTopDown().firstOrNull { it.isFile && it.name == "notes.txt" }
        assertEquals("v2", secondBackup!!.readText())
        assertEquals("v3", File(project, "src/notes.txt").readText())
    }

    @Test
    fun writeBackup_failureCancelsWrite_andOriginalStaysUntouched() {
        val project = tempFolder.newFolder("backup_failure_proj")
        // A regular file where the backup folder should be makes the backup impossible.
        val blockedTrash = File(tempFolder.root, "blocked_trash").apply { writeText("not a folder") }
        val target = File(project, "notes.txt").apply { writeText("original content") }

        val res = SafeWriteSupport.writeAtomically(
            target = target,
            bytes = "new content".toByteArray(),
            trashRootDir = blockedTrash,
            relativePathForBackup = "notes.txt"
        )

        assertTrue(res.isFailure)
        val msg = res.exceptionOrNull()!!.message.orEmpty()
        assertTrue(msg, msg.contains("safety backup"))
        assertEquals("original content", target.readText())
        assertTrue(tempFilesIn(project).isEmpty())
    }
}
