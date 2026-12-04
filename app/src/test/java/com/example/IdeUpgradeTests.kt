package com.example

import com.atoncode.app.core.agent.DiffEngine
import com.atoncode.app.core.files.ConflictResolution
import com.atoncode.app.core.files.GitFileStatus
import com.atoncode.app.core.files.GitLightInspector
import com.atoncode.app.core.files.IdeRunConfig
import com.atoncode.app.core.files.IdeRunConfigManager
import com.atoncode.app.core.files.IdeRunTargetType
import com.atoncode.app.core.files.LocalDirectoryFileStore
import com.atoncode.app.core.files.NewFileTemplate
import com.atoncode.app.core.files.PathSanitizer
import com.atoncode.app.core.files.ProjectFileOpsEngine
import com.atoncode.app.core.files.ProjectSearchEngine
import com.atoncode.app.core.files.ProjectStorageOperations
import com.atoncode.app.core.files.ProjectTreeEngine
import com.atoncode.app.core.ui.components.extractDiffPreviewLines
import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileReadResult
import com.atoncode.app.domain.model.FileSizeMode
import com.atoncode.app.domain.model.FileSortOrder
import com.atoncode.app.domain.model.LineEnding
import com.atoncode.app.feature.editor.CaseTransformMode
import com.atoncode.app.feature.editor.CodeCompletionEngine
import com.atoncode.app.feature.editor.CodeDiagnosticsAnalyzer
import com.atoncode.app.feature.editor.CodeFoldingEngine
import com.atoncode.app.feature.editor.CodeLanguage
import com.atoncode.app.feature.editor.CodeOutlineParser
import com.atoncode.app.feature.editor.DiagnosticSeverity
import com.atoncode.app.feature.editor.EditorInputProcessor
import com.atoncode.app.feature.editor.EditorRecoveryStore
import com.atoncode.app.feature.editor.EditorTabManager
import com.atoncode.app.feature.editor.EditorTabState
import com.atoncode.app.feature.editor.EditorTextTransforms
import com.atoncode.app.feature.editor.FoldOffsetMapping
import com.atoncode.app.feature.editor.LocalHistoryManager
import com.atoncode.app.feature.projects.EditorChatBridge
import com.atoncode.app.feature.projects.ProjectProblemsScanner
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.DeflaterOutputStream
import kotlin.system.measureTimeMillis

class IdeUpgradeTests {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fakeNode(
        relPath: String,
        isDir: Boolean = false,
        size: Long = 128L,
        modified: Long = 1000L
    ): FileNode {
        val name = relPath.substringAfterLast('/')
        val ext = if (isDir) "" else name.substringAfterLast('.', "")
        return FileNode(
            name = name,
            relativePath = relPath,
            uriString = "file:///tmp/$relPath",
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else size,
            extension = ext,
            lastModified = modified
        )
    }

    // -------------------------------------------------------------------------
    // STAGE 1: Project tree flattening, lazy expansion, ignore rules, 5k cap
    // -------------------------------------------------------------------------

    @Test
    fun `tree engine flattens lazily ignores build and dotfiles and enforces 5000 cap`() {
        val rootChildren = listOf(
            fakeNode("src", isDir = true),
            fakeNode(".git", isDir = true),
            fakeNode("build", isDir = true),
            fakeNode("node_modules", isDir = true),
            fakeNode(".gradle", isDir = true),
            fakeNode(".env"),
            fakeNode("README.md")
        )
        val srcChildren = listOf(
            fakeNode("src/Main.kt"),
            fakeNode("src/Util.kt")
        )
        val cache = mapOf(
            "" to rootChildren,
            "src" to srcChildren
        )

        // Collapsed by default: only visible non-ignored root entries, folders first
        val collapsed = ProjectTreeEngine.flattenTree(
            childrenCache = cache,
            expandedPaths = emptySet(),
            showHidden = false
        )
        assertEquals(listOf("src", "README.md"), collapsed.mapNotNull { it.node?.relativePath })

        // Expanded src shows nested children at depth 1
        val expanded = ProjectTreeEngine.flattenTree(
            childrenCache = cache,
            expandedPaths = setOf("src"),
            showHidden = false
        )
        assertEquals(
            listOf("src", "src/Main.kt", "src/Util.kt", "README.md"),
            expanded.mapNotNull { it.node?.relativePath }
        )
        assertEquals(listOf(0, 1, 1, 0), expanded.map { it.depth })

        // Show hidden exposes .git / build / node_modules / .gradle / .env
        val withHidden = ProjectTreeEngine.flattenTree(
            childrenCache = cache,
            expandedPaths = emptySet(),
            showHidden = true
        )
        assertEquals(7, withHidden.size)

        // 5,000-entry cap + "Show more" placeholder + performance check
        val fiveThousandPlus = (1..5200).map { idx ->
            fakeNode("File_${idx.toString().padStart(4, '0')}.kt", size = idx.toLong())
        }
        val bigCache = mapOf("" to fiveThousandPlus)
        var flattenedCount = 0
        var lastPlaceholderRemaining = 0
        val elapsedMs = measureTimeMillis {
            val capped = ProjectTreeEngine.flattenTree(
                childrenCache = bigCache,
                expandedPaths = emptySet(),
                sortOrder = FileSortOrder.NAME_ASC
            )
            flattenedCount = capped.size
            lastPlaceholderRemaining = capped.last().remainingCount
            assertTrue(capped.last().isMorePlaceholder)
        }
        assertEquals(ProjectTreeEngine.DEFAULT_FOLDER_CAP + 1, flattenedCount)
        assertEquals(200, lastPlaceholderRemaining)
        assertTrue("Flattening 5,200 entries took ${elapsedMs}ms", elapsedMs < 1500L)

        // Increasing cap reveals the remaining 200 items without placeholder
        val uncapped = ProjectTreeEngine.flattenTree(
            childrenCache = bigCache,
            expandedPaths = emptySet(),
            folderCaps = mapOf("" to 10_000)
        )
        assertEquals(5200, uncapped.size)
        assertFalse(uncapped.last().isMorePlaceholder)
    }

    // -------------------------------------------------------------------------
    // STAGE 2: File operations, templates, validation, conflict resolution, trash undo, sandbox
    // -------------------------------------------------------------------------

    @Test
    fun `file ops validation conflict naming templates and self-descendant guard work`() {
        assertNotNull(ProjectFileOpsEngine.validateEntryName(""))
        assertNotNull(ProjectFileOpsEngine.validateEntryName(".."))
        assertNotNull(ProjectFileOpsEngine.validateEntryName("bad/name.kt"))
        assertNotNull(ProjectFileOpsEngine.validateEntryName("Main.kt", setOf("Main.kt")))
        assertNull(ProjectFileOpsEngine.validateEntryName("Main.kt", setOf("Main.kt"), currentName = "Main.kt"))
        assertNull(ProjectFileOpsEngine.validateEntryName("Helper.kt", setOf("Main.kt")))

        val copy1 = ProjectFileOpsEngine.resolveCopyConflictName("App.kt", setOf("App.kt"))
        assertEquals("App-copy.kt", copy1)
        val copy2 = ProjectFileOpsEngine.resolveCopyConflictName("App.kt", setOf("App.kt", "App-copy.kt"))
        assertEquals("App-copy-2.kt", copy2)

        assertTrue(ProjectFileOpsEngine.isSelfOrDescendant("src", "src"))
        assertTrue(ProjectFileOpsEngine.isSelfOrDescendant("src", "src/nested"))
        assertFalse(ProjectFileOpsEngine.isSelfOrDescendant("src", "src2/nested"))

        val ktTemplate = NewFileTemplate.KOTLIN_CLASS.renderContent("UserService.kt")
        assertTrue(ktTemplate.contains("class UserService"))
        assertTrue(NewFileTemplate.HTML.renderContent("index.html").contains("<!DOCTYPE html>"))
        assertTrue(NewFileTemplate.GITIGNORE.renderContent(".gitignore").contains(".gradle/"))
    }

    @Test
    fun `copy move duplicate zip delete-trash and undo restore stay sandboxed`() = runTest {
        val store = LocalDirectoryFileStore(tempFolder.root)
        val trashDir = tempFolder.newFolder(".trash_cache")
        store.createDirectory("src").getOrThrow()
        store.createDirectory("dest").getOrThrow()
        store.createFile("src/Hello.kt", "fun hello() = 42\n").getOrThrow()

        // Duplicate appends -copy
        val dup = ProjectFileOpsEngine.duplicateEntry(store, "src/Hello.kt").getOrThrow()
        assertEquals("src/Hello-copy.kt", dup.relativePath)

        // Copy into dest with KEEP_BOTH conflict resolution
        store.createFile("dest/Hello.kt", "existing\n").getOrThrow()
        val copyResult = ProjectFileOpsEngine.copyOrMoveEntries(
            storage = store,
            sourcePaths = listOf("src/Hello.kt"),
            destDirRelPath = "dest",
            isMove = false,
            conflictResolver = { _, _ -> ConflictResolution.KEEP_BOTH }
        )
        assertEquals(listOf("dest/Hello-copy.kt"), copyResult.succeededPaths)
        assertEquals("fun hello() = 42\n", store.readFile("dest/Hello-copy.kt").getOrThrow().content)

        // Move replaces conflict when REPLACE is chosen and removes source
        val moveResult = ProjectFileOpsEngine.copyOrMoveEntries(
            storage = store,
            sourcePaths = listOf("src/Hello.kt"),
            destDirRelPath = "dest",
            isMove = true,
            conflictResolver = { _, _ -> ConflictResolution.REPLACE }
        )
        assertEquals(listOf("dest/Hello.kt"), moveResult.succeededPaths)
        assertEquals("fun hello() = 42\n", store.readFile("dest/Hello.kt").getOrThrow().content)
        assertTrue(store.getFileInfo("src/Hello.kt").isFailure)

        // ZIP export of folder
        val zipOut = ByteArrayOutputStream()
        val zipCount = ProjectFileOpsEngine.exportEntriesAsZip(store, listOf("dest"), zipOut).getOrThrow()
        assertEquals(2, zipCount)
        assertTrue(zipOut.size() > 0)

        // Delete with trash backup & undo restore
        val (delResult, trashMeta) = ProjectFileOpsEngine.deleteWithTrashBackup(
            storage = store,
            relativePaths = listOf("dest/Hello.kt"),
            trashRootDir = trashDir
        )
        assertEquals(listOf("dest/Hello.kt"), delResult.succeededPaths)
        assertNotNull(trashMeta)
        assertTrue(store.getFileInfo("dest/Hello.kt").isFailure)

        val restoredCount = ProjectFileOpsEngine.restoreFromTrash(store, trashMeta!!).getOrThrow()
        assertEquals(1, restoredCount)
        assertEquals("fun hello() = 42\n", store.readFile("dest/Hello.kt").getOrThrow().content)

        // Sandbox enforcement rejects traversal
        assertTrue(store.writeFile("../escape.txt", "nope").isFailure)
        assertNull(PathSanitizer.sanitizeRelativePath("../escape.txt"))
    }

    // -------------------------------------------------------------------------
    // STAGE 3: Tabs, BOM/CRLF preservation, 1MB/10MB thresholds, SHA-256 sync, Image & 1MB benchmark
    // -------------------------------------------------------------------------

    @Test
    fun `tabs preserve preview replacement close behavior BOM CRLF and large file classification`() = runTest {
        val store = LocalDirectoryFileStore(tempFolder.root)
        val rawCrlfWithBom = "\uFEFFline1\r\nline2\r\n".toByteArray(StandardCharsets.UTF_8)
        File(tempFolder.root, "win.txt").writeBytes(rawCrlfWithBom)

        val read = store.readFile("win.txt").getOrThrow()
        assertTrue(read.hasBom)
        assertTrue(read.usesCrLf)
        assertEquals("UTF-8 BOM", read.encodingName)
        assertEquals("line1\nline2\n", read.content)

        val payload = EditorTabManager.prepareContentForWrite(
            content = "a\nb\n",
            lineEnding = LineEnding.CRLF,
            hasBom = true
        )
        store.writeFile("win.txt", payload).getOrThrow()
        val rewrittenBytes = File(tempFolder.root, "win.txt").readBytes()
        assertEquals(0xEF.toByte(), rewrittenBytes[0])
        assertEquals(0xBB.toByte(), rewrittenBytes[1])
        assertEquals(0xBF.toByte(), rewrittenBytes[2])
        assertTrue(String(rewrittenBytes, 3, rewrittenBytes.size - 3, StandardCharsets.UTF_8).contains("a\r\nb\r\n"))

        // Size threshold classification
        assertEquals(FileSizeMode.EDITABLE, ProjectStorageOperations.classifyFileSizeMode(512_000L))
        assertEquals(FileSizeMode.EDITABLE, ProjectStorageOperations.classifyFileSizeMode(1024 * 1024L))
        assertEquals(FileSizeMode.READ_ONLY_CHUNKED, ProjectStorageOperations.classifyFileSizeMode(2 * 1024 * 1024L))
        assertEquals(FileSizeMode.TOO_LARGE_READ_ONLY, ProjectStorageOperations.classifyFileSizeMode(12 * 1024 * 1024L))

        // Chunked reader handles 1.2 MB text file without loading everything
        val lines1500 = (1..1500).joinToString("\n") { i -> "Line $i: ${"x".repeat(820)}" }
        File(tempFolder.root, "big.log").writeText(lines1500)
        val chunk = store.readFileChunk("big.log", startLine = 501, maxLines = 200).getOrThrow()
        assertTrue(chunk.isChunked)
        assertEquals(1500, chunk.totalLineCount)
        assertEquals(501, chunk.chunkStartLine)
        assertEquals(700, chunk.chunkEndLine)
        assertTrue(chunk.content.startsWith("Line 501:"))

        // Tab preview replacement + close tab
        val t1 = EditorTabState("a.kt", fakeNode("a.kt"), isPreview = true, readResult = FileReadResult(fakeNode("a.kt")))
        val t2 = EditorTabState("b.kt", fakeNode("b.kt"), isPreview = true, readResult = FileReadResult(fakeNode("b.kt")))
        val t3 = EditorTabState("c.kt", fakeNode("c.kt"), isPreview = false, readResult = FileReadResult(fakeNode("c.kt")))

        val (afterPreview, active1) = EditorTabManager.openOrFocusTab(listOf(t1), t2, asPreview = true)
        assertEquals(listOf("b.kt"), afterPreview.map { it.relativePath })
        assertEquals("b.kt", active1)

        val (afterPinned, _) = EditorTabManager.openOrFocusTab(afterPreview, t3, asPreview = false)
        assertEquals(listOf("b.kt", "c.kt"), afterPinned.map { it.relativePath })
        val (afterClose, nextActive) = EditorTabManager.closeTab(afterPinned, "b.kt", "b.kt")
        assertEquals(listOf("c.kt"), afterClose.map { it.relativePath })
        assertEquals("c.kt", nextActive)

        // SHA-256 external modification detection
        assertFalse(DiffEngine.sha256Hex("old") == DiffEngine.sha256Hex("new"))

        // 1 MB file read + search benchmark
        val oneMbText = (1..16_000).joinToString("\n") { i ->
            "val item$i = \"sample_payload_value_${i % 97}\""
        }
        store.createFile("one_mb.kt", oneMbText).getOrThrow()
        val ioAndSearchMs = measureTimeMillis {
            val res = store.readFile("one_mb.kt", ProjectStorageOperations.DEFAULT_MAX_EDITOR_BYTES).getOrThrow()
            val matches = ProjectSearchEngine.findAllInText(res.content, "sample_payload_value_42")
            assertTrue(matches.matches.isNotEmpty())
            val (line, col) = EditorTextTransforms.computeLineAndColumn(res.content, matches.matches.first().first)
            assertTrue(line > 1 && col >= 1)
        }
        assertTrue("1MB read + findAll took ${ioAndSearchMs}ms", ioAndSearchMs < 2000L)
    }

    // -------------------------------------------------------------------------
    // STAGE 4: Transforms, input processor, search/replace + ReDoS guard, outline, local history
    // -------------------------------------------------------------------------

    @Test
    fun `editor text transforms input processor outline and local history behave accurately`() = runTest {
        // Comment toggling across languages
        val (ktCommented, _) = EditorTextTransforms.toggleLineComment("val x = 1\nval y = 2", 0, 12, "kt")
        assertEquals("// val x = 1\n// val y = 2", ktCommented)
        val (ktUncommented, _) = EditorTextTransforms.toggleLineComment(ktCommented, 0, ktCommented.length, "kt")
        assertEquals("val x = 1\nval y = 2", ktUncommented)

        val (pyCommented, _) = EditorTextTransforms.toggleLineComment("x = 1", 0, 3, "py")
        assertEquals("# x = 1", pyCommented)
        val (htmlCommented, _) = EditorTextTransforms.toggleLineComment("<div>hi</div>", 0, 5, "html")
        assertEquals("<!-- <div>hi</div> -->", htmlCommented)

        // Duplicate, move up/down, join, sort, wrap, word/line selection, vertical cursor move
        val (duped, _) = EditorTextTransforms.duplicateLine("alpha\nbeta", 0, 0)
        assertEquals("alpha\nalpha\nbeta", duped)

        val (movedDown, _) = EditorTextTransforms.moveLineDown("first\nsecond", 1, 1)
        assertEquals("second\nfirst", movedDown)
        val (movedUp, _) = EditorTextTransforms.moveLineUp(movedDown, 7, 7)
        assertEquals("first\nsecond", movedUp)

        val (joined, _) = EditorTextTransforms.joinLines("a\n  b", 0, 5)
        assertEquals("a b", joined)
        val (sorted, _) = EditorTextTransforms.sortLinesAscending("zebra\napple\nMango", 0, 17)
        assertEquals("apple\nMango\nzebra", sorted)

        val (wrapped, wrappedSel) = EditorTextTransforms.wrapSelectionWith("hello world", 6, 11, "\"", "\"")
        assertEquals("hello \"world\"", wrapped)
        assertEquals(7..12, wrappedSel.min..wrappedSel.max)

        val wordRange = EditorTextTransforms.selectWordAt("fun calculateSum(x: Int)", 6)
        assertEquals("calculateSum", "fun calculateSum(x: Int)".substring(wordRange.min, wordRange.max))
        val lineRange = EditorTextTransforms.selectLineAt("one\ntwo two\nthree", 6, 6)
        assertEquals("two two", "one\ntwo two\nthree".substring(lineRange.min, lineRange.max))

        val movedVert = EditorTextTransforms.moveCursorVertically("abcd\nef", 2, deltaLines = 1)
        assertEquals(7, movedVert) // row 2, column 3 -> end of "ef" (offset 7)

        val (uppered, _) = EditorTextTransforms.transformCase("hello", 0, 5, CaseTransformMode.UPPER)
        assertEquals("HELLO", uppered)

        // Matching brackets
        val match = EditorTextTransforms.findMatchingBracketIndices("fn(a, (b))", 2)
        assertEquals(2 to 9, match)

        // Input processor: auto-indent & bracket auto-close & backspace pair deletion
        val (autoIndented, aiCursor) = EditorInputProcessor.processTextEdit(
            prevText = "if (ok) {",
            prevCursor = 9,
            nextText = "if (ok) {\n",
            nextCursor = 10,
            autoCloseBrackets = true,
            tabSize = 4,
            insertSpaces = true
        )
        assertEquals("if (ok) {\n    ", autoIndented)
        assertEquals(14, aiCursor)

        val (closedPair, pairCursor) = EditorInputProcessor.processTextEdit(
            prevText = "fn",
            prevCursor = 2,
            nextText = "fn(",
            nextCursor = 3,
            autoCloseBrackets = true,
            tabSize = 4,
            insertSpaces = true
        )
        assertEquals("fn()", closedPair)
        assertEquals(3, pairCursor)

        val (deletedPair, delCursor) = EditorInputProcessor.processTextEdit(
            prevText = "fn()",
            prevCursor = 3,
            nextText = "fn)",
            nextCursor = 2,
            autoCloseBrackets = true,
            tabSize = 4,
            insertSpaces = true
        )
        assertEquals("fn", deletedPair)
        assertEquals(2, delCursor)

        // JSON pretty/compact formatting
        val pretty = EditorTabManager.formatJsonContent("""{"b":1,"a":2}""", pretty = true).getOrThrow()
        assertTrue(pretty.contains("\n  "))

        // Code outline parser
        val ktOutline = CodeOutlineParser.parse(
            """
            class Repo {
                fun loadData() {}
            }
            """.trimIndent(),
            "kt"
        )
        assertEquals(listOf("Repo", "loadData()"), ktOutline.map { it.name })

        val mdOutline = CodeOutlineParser.parse("# Intro\n```\n# Ignored\n```\n## Usage", "md")
        assertEquals(listOf("Intro", "Usage"), mdOutline.map { it.name })

        // Local history saves and deduplicates identical content
        val historyDir = tempFolder.newFolder(".history")
        val history = LocalHistoryManager(historyDir, maxSnapshotsPerFile = 5)
        history.saveSnapshotBeforeWrite("p1", "src/Main.kt", "v1")
        history.saveSnapshotBeforeWrite("p1", "src/Main.kt", "v1") // deduplicated
        history.saveSnapshotBeforeWrite("p1", "src/Main.kt", "v2")
        val snaps = history.listSnapshots("p1", "src/Main.kt")
        assertEquals(2, snaps.size)
        assertEquals("v2", history.loadSnapshotContent(snaps.first()))
    }

    @Test
    fun `search engine handles whole word regex replace error reporting and ReDoS guard`() = runTest {
        val sample = "val foo = 1\nval fooBar = 2\nval FOO = 3"
        val whole = ProjectSearchEngine.findAllInText(
            text = sample,
            query = "foo",
            matchCase = false,
            wholeWord = true,
            isRegex = false
        )
        assertEquals(2, whole.matches.size)

        val (replaced, count) = ProjectSearchEngine.replaceAllInText(
            text = sample,
            query = "foo",
            replacement = "baz",
            matchCase = true,
            wholeWord = true
        ).getOrThrow()
        assertEquals(1, count)
        assertTrue(replaced.contains("val baz = 1"))
        assertTrue(replaced.contains("val fooBar = 2"))

        // Invalid regex returns structured error
        val invalid = ProjectSearchEngine.findAllInText(sample, "(unclosed", isRegex = true)
        assertNotNull(invalid.error)

        // Oversized regex pattern rejected
        val tooLong = ProjectSearchEngine.findAllInText(
            sample,
            "a".repeat(ProjectSearchEngine.MAX_REGEX_PATTERN_LENGTH + 1),
            isRegex = true
        )
        assertNotNull(tooLong.error)

        // Catastrophic backtracking regex times out safely instead of hanging
        val evilInput = "a".repeat(35) + "x"
        val evilResult = ProjectSearchEngine.findAllInText(
            text = evilInput,
            query = "^(?:.*a){10}$",
            isRegex = true,
            timeoutMs = 50L
        )
        assertTrue(evilResult.matches.isEmpty())
        assertNotNull(evilResult.error)
    }

    // -------------------------------------------------------------------------
    // STAGE 5: Editor <-> Chat Bridge & Chat Tool Diff Preview Helpers
    // -------------------------------------------------------------------------

    @Test
    fun `editor chat bridge formats line references and diff preview helper filters hunks`() {
        val explainDraft = EditorChatBridge.formatAskAtonDraft(
            actionLabel = "Explain",
            relativePath = "/src/Main.kt",
            selectedCode = "  fun greet() = println(\"hi\")  ",
            startLine = 12,
            endLine = 14
        )
        assertTrue(explainDraft.startsWith("Explain: @src/Main.kt L12-14"))
        assertTrue(explainDraft.contains("```\nfun greet() = println(\"hi\")\n```"))

        val diffText = """
            Updated src/Main.kt
            --- a/src/Main.kt
            +++ b/src/Main.kt
            @@ -1,2 +1,2 @@
            -val a = 1
            +val a = 2
        """.trimIndent()
        val preview = extractDiffPreviewLines(diffText, maxLines = 10)
        assertEquals(
            listOf("@@ -1,2 +1,2 @@", "-val a = 1", "+val a = 2"),
            preview
        )
    }

    // -------------------------------------------------------------------------
    // PHASE 7: GitLightInspector, EditorRecoveryStore, HTML/Shift+Tab, JSON outline, Search stats
    // -------------------------------------------------------------------------

    @Test
    fun `git light inspector reads branch index status dots loose object and line change markers`() = runTest {
        val repoRoot = tempFolder.newFolder("git_repo")
        val gitDir = File(repoRoot, ".git").apply { mkdirs() }
        File(gitDir, "HEAD").writeText("ref: refs/heads/feature/ide-polish\n")
        File(repoRoot, ".gitignore").writeText("*.log\n")

        val baseText = "line1\nline2\nline3\n"
        val baseBytes = baseText.toByteArray(StandardCharsets.UTF_8)
        val blobRaw = ("blob ${baseBytes.size}\u0000".toByteArray(StandardCharsets.UTF_8)) + baseBytes
        val sha1Bytes = MessageDigest.getInstance("SHA-1").digest(blobRaw)
        val shaHex = sha1Bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

        val objDir = File(gitDir, "objects/${shaHex.substring(0, 2)}").apply { mkdirs() }
        val objFile = File(objDir, shaHex.substring(2))
        ByteArrayOutputStream().use { compressed ->
            DeflaterOutputStream(compressed).use { it.write(blobRaw) }
            objFile.writeBytes(compressed.toByteArray())
        }

        // Write a minimal v2 git index with 1 entry for tracked.kt
        val pathBytes = "tracked.kt".toByteArray(StandardCharsets.UTF_8)
        val rawEntryLen = 62 + pathBytes.size + 1
        val paddedEntryLen = maxOf((rawEntryLen + 7) and 7.inv(), 64)
        val indexBytes = ByteArray(12 + paddedEntryLen)
        val buf = ByteBuffer.wrap(indexBytes).order(ByteOrder.BIG_ENDIAN)
        buf.put('D'.code.toByte())
        buf.put('I'.code.toByte())
        buf.put('R'.code.toByte())
        buf.put('C'.code.toByte())
        buf.putInt(2) // version 2
        buf.putInt(1) // numEntries
        buf.position(12 + 8)
        buf.putInt(123456) // mtimeSeconds
        buf.position(12 + 36)
        buf.putInt(baseBytes.size) // fileSize
        System.arraycopy(sha1Bytes, 0, indexBytes, 12 + 40, 20)
        buf.putShort(12 + 60, (pathBytes.size and 0xFFF).toShort())
        System.arraycopy(pathBytes, 0, indexBytes, 12 + 62, pathBytes.size)
        File(gitDir, "index").writeBytes(indexBytes)

        // Modified tracked file, untracked new file, and ignored log file on disk
        val modifiedContent = "line1\nline2_changed\nline3\nline4_added\n"
        File(repoRoot, "tracked.kt").writeText(modifiedContent)
        File(repoRoot, "new_file.kt").writeText("fun fresh() = 1\n")
        File(repoRoot, "debug.log").writeText("ignored\n")

        val knownNodes = listOf(
            fakeNode("tracked.kt"),
            fakeNode("new_file.kt"),
            fakeNode("debug.log")
        )
        val snapshot = GitLightInspector.inspectLocalRepo(repoRoot, knownNodes)
        assertTrue(snapshot.isGitRepo)
        assertEquals("feature/ide-polish", snapshot.branch)
        assertEquals(GitFileStatus.MODIFIED, snapshot.fileStatuses["tracked.kt"])
        assertEquals(GitFileStatus.NEW, snapshot.fileStatuses["new_file.kt"])
        assertFalse("debug.log" in snapshot.fileStatuses)

        val recoveredBase = GitLightInspector.readIndexBaseContent(repoRoot, "tracked.kt")
        assertEquals(baseText, recoveredBase)

        val markers = GitLightInspector.computeLineChangeMarkers(baseText, modifiedContent)
        assertEquals(GitFileStatus.MODIFIED, markers[1])
        assertEquals(GitFileStatus.NEW, markers[3])
    }

    @Test
    fun `html enter auto-indent void tag skip and multi-line unindent work accurately`() {
        val (expandedDiv, divCursor) = EditorInputProcessor.processTextEdit(
            prevText = "  <div></div>",
            prevCursor = 7,
            nextText = "  <div>\n</div>",
            nextCursor = 8,
            autoCloseBrackets = true,
            tabSize = 4,
            insertSpaces = true
        )
        assertEquals("  <div>\n      \n  </div>", expandedDiv)
        assertEquals(14, divCursor)

        val (openTagEnter, openCursor) = EditorInputProcessor.processTextEdit(
            prevText = "  <section>",
            prevCursor = 11,
            nextText = "  <section>\n",
            nextCursor = 12,
            autoCloseBrackets = true,
            tabSize = 4,
            insertSpaces = true
        )
        assertEquals("  <section>\n      ", openTagEnter)
        assertEquals(18, openCursor)

        val (voidTagEnter, _) = EditorInputProcessor.processTextEdit(
            prevText = "  <br>",
            prevCursor = 6,
            nextText = "  <br>\n",
            nextCursor = 7,
            autoCloseBrackets = true,
            tabSize = 4,
            insertSpaces = true
        )
        assertEquals("  <br>\n  ", voidTagEnter)

        val (indented, iRange) = EditorTextTransforms.indentLines("alpha\nbeta", 0, 10, tabSize = 4, insertSpaces = true)
        assertEquals("    alpha\n    beta", indented)
        val (unindented, _) = EditorTextTransforms.unindentLines(indented, iRange.start, iRange.end, tabSize = 4)
        assertEquals("alpha\nbeta", unindented)
    }

    @Test
    fun `code outline parser extracts json nested keys and web python symbols linearly`() {
        val jsonOutline = CodeOutlineParser.parse(
            """
            {
              "name": "aton",
              "server": {
                "port": 8080
              }
            }
            """.trimIndent(),
            "json"
        )
        assertEquals(listOf("name", "server", "port"), jsonOutline.map { it.name })
        assertEquals(listOf(0, 0, 1), jsonOutline.map { it.depth })
        assertTrue(jsonOutline.all { it.kind == "key" })

        val htmlOutline = CodeOutlineParser.parse("<section id=\"hero\">\n  <div></div>\n</section>", "html")
        assertEquals(listOf("<section #hero>", "<div>"), htmlOutline.map { it.name })

        val pyOutline = CodeOutlineParser.parse("class Worker:\n    async def run(self):\n        pass", "py")
        assertEquals(listOf("Worker", "run()"), pyOutline.map { it.name })

        val jsOutline = CodeOutlineParser.parse("export const boot = () => {}\nexport function main() {}", "ts")
        assertEquals(listOf("boot()", "main()"), jsOutline.map { it.name })
    }

    @Test
    fun `editor recovery store saves loads and clears drafts and search engine counts skipped ignored folders`() = runTest {
        val recoveryDir = tempFolder.newFolder("recovery_store")
        val recovery = EditorRecoveryStore(recoveryDir)
        recovery.saveDraft("proj_1", "src/App.kt", "unsaved buffer", cursorIndex = 7)
        val loaded = recovery.loadDraft("proj_1", "src/App.kt")
        assertNotNull(loaded)
        assertEquals("unsaved buffer", loaded?.content)
        assertEquals(7, loaded?.cursorIndex)
        recovery.clearDraft("proj_1", "src/App.kt")
        assertNull(recovery.loadDraft("proj_1", "src/App.kt"))

        val searchRoot = tempFolder.newFolder("search_proj")
        val store = LocalDirectoryFileStore(searchRoot)
        store.createDirectory("src").getOrThrow()
        store.createDirectory("node_modules/pkg").getOrThrow()
        store.createFile("src/App.kt", "val targetToken = 42\n").getOrThrow()
        store.createFile("node_modules/pkg/index.js", "const targetToken = 99;\n").getOrThrow()

        val outcome = ProjectSearchEngine.searchInProjectFilesWithStats(
            storage = store,
            query = "targetToken",
            includeIgnored = false
        ).getOrThrow()
        assertEquals(listOf("src/App.kt"), outcome.files.map { it.relativePath })
        assertEquals(1, outcome.skippedIgnoredFolders)
    }

    // -------------------------------------------------------------------------
    // PHASE 3: Code folding, FoldOffsetMapping, diagnostics, autocomplete
    // -------------------------------------------------------------------------

    @Test
    fun `code folding detects brace html python blocks and maintains monotonic offset mapping`() {
        val ktSource = """
            fun greet() {
                val a = 1
                val b = 2
                println(a + b)
            }
            fun next() = Unit
        """.trimIndent()

        val regions = CodeFoldingEngine.detectFoldRegions(ktSource, CodeLanguage.KOTLIN)
        assertEquals(1, regions.size)
        assertEquals(0, regions.first().startLine)
        assertEquals(4, regions.first().endLine)

        val spans = CodeFoldingEngine.resolveCollapsedSpans(regions, setOf(0))
        assertEquals(1, spans.size)
        val hidden = CodeFoldingEngine.hiddenLineIndices(spans)
        assertEquals(setOf(1, 2, 3, 4), hidden)

        val span = spans.first()
        val transLen = ktSource.length - (span.endOffset - span.startOffset) + CodeFoldingEngine.FOLD_PLACEHOLDER.length
        val mapping = FoldOffsetMapping(
            rawLength = ktSource.length,
            transLength = transLen,
            spans = spans,
            placeholderLength = CodeFoldingEngine.FOLD_PLACEHOLDER.length
        )
        assertEquals(0, mapping.originalToTransformed(0))
        assertEquals(transLen, mapping.originalToTransformed(ktSource.length))
        assertEquals(0, mapping.transformedToOriginal(0))
        assertEquals(ktSource.length, mapping.transformedToOriginal(transLen))

        var prevTrans = 0
        for (o in 0..ktSource.length) {
            val t = mapping.originalToTransformed(o)
            assertTrue("originalToTransformed must be monotonic at $o", t >= prevTrans)
            prevTrans = t
        }
        var prevOrig = 0
        for (t in 0..transLen) {
            val o = mapping.transformedToOriginal(t)
            assertTrue("transformedToOriginal must be monotonic at $t", o >= prevOrig)
            prevOrig = o
        }

        val pySource = """
            def compute():
                x = 1
                y = 2
                return x + y
        """.trimIndent()
        val pyRegions = CodeFoldingEngine.detectFoldRegions(pySource, CodeLanguage.PYTHON)
        assertEquals(1, pyRegions.size)
    }

    @Test
    fun `diagnostics analyzer detects unclosed brackets strings json trailing commas and todo fixme`() {
        val ktBad = """
            // TODO: clean up
            // FIXME: handle null
            fun test() {
                val s = "unterminated
                println(1)
        """.trimIndent()
        val diags = CodeDiagnosticsAnalyzer.analyze(ktBad, CodeLanguage.KOTLIN)
        assertTrue(diags.any { it.code == "TODO" && it.severity == DiagnosticSeverity.INFO })
        assertTrue(diags.any { it.code == "FIXME" && it.severity == DiagnosticSeverity.WARNING })
        assertTrue(diags.any { it.code == "UNCLOSED_STRING" && it.severity == DiagnosticSeverity.ERROR })
        assertTrue(diags.any { it.code == "UNCLOSED_BRACKET" && it.severity == DiagnosticSeverity.ERROR })

        val jsonBad = """{"a": 1,}"""
        val jsonDiags = CodeDiagnosticsAnalyzer.analyze(jsonBad, CodeLanguage.JSON)
        assertTrue(jsonDiags.any { it.code == "JSON_TRAILING_COMMA" && it.severity == DiagnosticSeverity.ERROR })
    }

    @Test
    fun `code completion suggests keywords file identifiers html tags and dot members`() {
        val ktCode = "fun calculateTotal() = 10\nval result = calc"
        val ktComp = CodeCompletionEngine.suggest(ktCode, ktCode.length, CodeLanguage.KOTLIN)
        assertNotNull(ktComp)
        assertEquals("calc", ktComp!!.prefix)
        assertTrue(ktComp.items.any { it.label == "calculateTotal" })

        val htmlCode = "<se"
        val htmlComp = CodeCompletionEngine.suggest(htmlCode, htmlCode.length, CodeLanguage.HTML)
        assertNotNull(htmlComp)
        assertTrue(htmlComp!!.items.any { it.insertText == "section" })

        val dotCode = "items.forE"
        val dotComp = CodeCompletionEngine.suggest(dotCode, dotCode.length, CodeLanguage.KOTLIN)
        assertNotNull(dotComp)
        assertTrue(dotComp!!.items.any { it.label == "forEach" })
    }

    // -------------------------------------------------------------------------
    // PHASE 4: Run configurations, Project-wide Problems scanner
    // -------------------------------------------------------------------------

    @Test
    fun `run config manager loads saves merges auto-detected targets and quotes paths safely`() = runTest {
        val projDir = tempFolder.newFolder("run_cfg_proj")
        val store = LocalDirectoryFileStore(projDir)
        store.createFile("index.html", "<!DOCTYPE html><h1>Hi</h1>").getOrThrow()
        store.createFile("package.json", """{"name":"demo","scripts":{"dev":"vite","test":"vitest"}}""").getOrThrow()
        store.createFile("main.py", "print('hello')").getOrThrow()
        store.createFile("helper.sh", "echo ok").getOrThrow()
        store.createDirectory(".aton").getOrThrow()

        val customList = listOf(
            IdeRunConfig(
                id = "custom_serve",
                name = "Termux Dev",
                command = "npm run dev",
                workingDirRelPath = "web",
                targetType = IdeRunTargetType.TERMUX_COMMAND,
                isCustom = true
            )
        )
        IdeRunConfigManager.saveCustomRunConfigs(store, customList).getOrThrow()
        val encoded = store.readFile(IdeRunConfigManager.RUN_CONFIG_PATH).getOrThrow().content
        val parsed = IdeRunConfigManager.parseRunConfigsJson(encoded)
        assertEquals(1, parsed.size)
        assertEquals(IdeRunTargetType.TERMUX_COMMAND, parsed.first().targetType)
        assertEquals("web", parsed.first().workingDirRelPath)

        val known = listOf(
            fakeNode("index.html"),
            fakeNode("package.json"),
            fakeNode("main.py"),
            fakeNode("helper.sh")
        )
        val merged = IdeRunConfigManager.loadProjectRunConfigs(
            storage = store,
            knownFiles = known,
            activeFilePath = "src/extra.py"
        )
        assertEquals("custom_serve", merged.first().id)
        assertTrue(merged.any { it.targetType == IdeRunTargetType.HTML_PREVIEW && it.command == "index.html" })
        assertTrue(merged.any { it.command == "npm run dev" })
        assertTrue(merged.any { it.command == "python3 'main.py'" })
        assertTrue(merged.any { it.command == "python3 'src/extra.py'" })
        assertEquals("'dir with/quote'\"'\"'s.py'", IdeRunConfigManager.shellQuoteArg("dir with/quote's.py"))
    }

    @Test
    fun `project problems scanner aggregates diagnostics across project ignores vendor and honors live buffers`() = runTest {
        val projDir = tempFolder.newFolder("problems_proj")
        val store = LocalDirectoryFileStore(projDir)
        store.createDirectory("src").getOrThrow()
        store.createDirectory("node_modules/pkg").getOrThrow()
        store.createFile("src/Broken.kt", "fun broken() {\n    println(1)\n").getOrThrow()
        store.createFile("src/Live.json", """{"ok": true}""").getOrThrow()
        store.createFile("node_modules/pkg/bad.json", """{"bad": 1,}""").getOrThrow()

        val known = listOf(
            fakeNode("src/Broken.kt", size = 32L),
            fakeNode("src/Live.json", size = 12L),
            fakeNode("node_modules/pkg/bad.json", size = 12L)
        )
        val res = ProjectProblemsScanner.scanProject(
            storage = store,
            knownFiles = known,
            openTabOverrides = mapOf("src/Live.json" to """{"live": [1, 2,]}"""),
            includeIgnored = false
        )

        assertEquals(2, res.scannedFileCount)
        assertTrue(res.items.any { it.relativePath == "src/Broken.kt" && it.diagnostic.code == "UNCLOSED_BRACKET" })
        assertTrue(res.items.any { it.relativePath == "src/Live.json" && it.diagnostic.code == "JSON_TRAILING_COMMA" })
        assertFalse(res.items.any { it.relativePath.startsWith("node_modules/") })
    }
}
