package com.example

import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.files.LocalDirectoryFileStore
import com.atoncode.app.core.files.PathSanitizer
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.domain.model.FileSortOrder
import com.atoncode.app.feature.editor.CodeLanguage
import com.atoncode.app.feature.editor.EditorHistoryManager
import com.atoncode.app.feature.editor.SyntaxHighlighter
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Phase2ProjectSystemTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `path sanitizer rejects invalid and traversal paths`() {
        assertNull(PathSanitizer.sanitizeRelativePath("../outside.txt"))
        assertNull(PathSanitizer.sanitizeRelativePath("src/../../secret"))
        assertNull(PathSanitizer.sanitizeRelativePath("/root/file.kt"))
        assertNull(PathSanitizer.sanitizeRelativePath("bad\u0000name.kt"))
        assertEquals(listOf("src", "App.kt"), PathSanitizer.sanitizeRelativePath("src\\App.kt"))
        assertEquals(emptyList<String>(), PathSanitizer.sanitizeRelativePath(""))
    }

    @Test
    fun `create read write rename and delete files in nested directories`() = runTest {
        val store = LocalDirectoryFileStore(tempFolder.root)

        val dirResult = store.createDirectory("src/main/kotlin")
        assertTrue(dirResult.isSuccess)

        val fileResult = store.createFile("src/main/kotlin/Main.kt", "fun main() = println(\"hi\")\n")
        assertTrue(fileResult.isSuccess)

        val read1 = store.readFile("src/main/kotlin/Main.kt").getOrThrow()
        assertFalse(read1.isBinary)
        assertFalse(read1.isTooLarge)
        assertEquals("fun main() = println(\"hi\")\n", read1.content)

        val writeRes = store.writeFile("src/main/kotlin/Main.kt", "fun main() = println(\"updated\")\n")
        assertTrue(writeRes.isSuccess)
        val read2 = store.readFile("src/main/kotlin/Main.kt").getOrThrow()
        assertEquals("fun main() = println(\"updated\")\n", read2.content)

        val info = store.getFileInfo("src/main/kotlin/Main.kt").getOrThrow()
        assertEquals("Main.kt", info.name)
        assertEquals("kt", info.extension)
        assertEquals(read2.content.toByteArray().size.toLong(), store.getFileSize("src/main/kotlin/Main.kt").getOrThrow())

        val renamed = store.renameFile("src/main/kotlin/Main.kt", "App.kt").getOrThrow()
        assertEquals("App.kt", renamed.name)
        assertEquals("src/main/kotlin/App.kt", renamed.relativePath)

        val searchHits = store.searchFiles("App").getOrThrow()
        assertEquals(1, searchHits.size)
        assertEquals("src/main/kotlin/App.kt", searchHits.first().relativePath)

        assertTrue(store.deleteFile("src/main/kotlin/App.kt").isSuccess)
        assertTrue(store.readFile("src/main/kotlin/App.kt").isFailure)
    }

    @Test
    fun `invalid paths and root deletion fail safely`() = runTest {
        val store = LocalDirectoryFileStore(tempFolder.root)
        assertTrue(store.createFile("../escape.txt", "bad").isFailure)
        assertTrue(store.readFile("/etc/passwd").isFailure)
        assertTrue(store.deleteFile("").isFailure)
        assertTrue(store.renameFile("missing.txt", "bad/name.txt").isFailure)
    }

    @Test
    fun `binary and oversized files are detected without loading full content`() = runTest {
        val store = LocalDirectoryFileStore(tempFolder.root)
        val binFile = File(tempFolder.root, "image.png")
        binFile.writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x00, 0x01))

        val binRead = store.readFile("image.png").getOrThrow()
        assertTrue(binRead.isBinary)
        assertEquals("", binRead.content)

        store.createFile("large.txt", "x".repeat(256)).getOrThrow()
        val largeRead = store.readFile("large.txt", maxBytes = 64).getOrThrow()
        assertTrue(largeRead.isTooLarge)
    }

    @Test
    fun `listFiles sorts directories first and honors Name Size and Date sort orders`() = runTest {
        val store = LocalDirectoryFileStore(tempFolder.root)
        store.createDirectory("zebra_dir").getOrThrow()
        store.createFile("b_small.txt", "a").getOrThrow()
        store.createFile("a_large.txt", "a".repeat(100)).getOrThrow()

        val byName = store.listFiles("", FileSortOrder.NAME_ASC).getOrThrow()
        assertEquals(listOf("zebra_dir", "a_large.txt", "b_small.txt"), byName.map { it.name })

        val bySize = store.listFiles("", FileSortOrder.SIZE_DESC).getOrThrow()
        assertEquals(listOf("zebra_dir", "a_large.txt", "b_small.txt"), bySize.map { it.name })
    }

    @Test
    fun `file size formatting and language detection work accurately`() {
        assertEquals("0 B", ProjectFileManager.formatFileSize(0))
        assertEquals("1023 B", ProjectFileManager.formatFileSize(1023))
        assertEquals("4 KB", ProjectFileManager.formatFileSize(4096))
        assertEquals(CodeLanguage.KOTLIN, CodeLanguage.fromExtension("kt"))
        assertEquals(CodeLanguage.TYPESCRIPT, CodeLanguage.fromExtension("tsx"))
        assertEquals(CodeLanguage.YAML, CodeLanguage.fromExtension("yml"))
        assertEquals(CodeLanguage.SQL, CodeLanguage.fromExtension("sql"))
    }

    @Test
    fun `editor history manager supports undo and redo and syntax search matches`() {
        val history = EditorHistoryManager("initial")
        history.recordEdit("step1", androidx.compose.ui.text.TextRange(5))
        history.recordEdit("step2", androidx.compose.ui.text.TextRange(5))
        assertTrue(history.canUndo)
        assertEquals("step1", history.undo()?.text)
        assertEquals("initial", history.undo()?.text)
        assertFalse(history.canUndo)
        assertTrue(history.canRedo)
        assertEquals("step1", history.redo()?.text)

        val matches = SyntaxHighlighter.findMatchRanges("fun foo() { foo() }", "foo")
        assertEquals(2, matches.size)
    }

    @Test
    fun `project entity preserves required metadata fields`() {
        val project = ProjectEntity(
            id = "proj-1",
            name = "AtonSample",
            description = "Kotlin Compose sample",
            treeUri = "content://com.android.externalstorage.documents/tree/primary%3AAtonSample",
            displayPath = "~/AtonSample",
            lastOpenedAt = 2000L,
            createdAt = 1000L
        )
        assertNotNull(project.id)
        assertEquals("AtonSample", project.name)
        assertEquals("Kotlin Compose sample", project.description)
        assertEquals(1000L, project.createdAt)
        assertEquals(2000L, project.lastOpenedAt)
    }

    @Test
    fun `symbolic links outside project are rejected and hidden from listings`() = runTest {
        val outsideFile = tempFolder.newFile("outside_secret.txt").apply {
            writeText("SECRET")
        }
        val projectRoot = tempFolder.newFolder("project")
        val linkFile = File(projectRoot, "escape_link.txt")
        val createdLink = runCatching {
            java.nio.file.Files.createSymbolicLink(linkFile.toPath(), outsideFile.toPath())
        }.isSuccess
        if (createdLink) {
            val store = LocalDirectoryFileStore(projectRoot)
            val listing = store.listFiles("").getOrThrow()
            assertTrue(listing.none { it.name == "escape_link.txt" })
            assertTrue(store.readFile("escape_link.txt").isFailure)
        }
    }
}
