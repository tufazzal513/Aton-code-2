package com.example

import androidx.compose.ui.graphics.Color
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.atoncode.app.core.agent.DiffEngine
import com.atoncode.app.core.files.IdeRunConfig
import com.atoncode.app.core.files.IdeRunConfigManager
import com.atoncode.app.core.files.IdeRunTargetType
import com.atoncode.app.core.files.LocalDirectoryFileStore
import com.atoncode.app.core.files.ProjectSearchEngine
import com.atoncode.app.core.ui.theme.IdeColors
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.domain.model.EditorColorScheme
import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.feature.editor.CodeCompletionEngine
import com.atoncode.app.feature.editor.CodeDiagnosticsAnalyzer
import com.atoncode.app.feature.editor.CodeFormatter
import com.atoncode.app.feature.editor.CodeLanguage
import com.atoncode.app.feature.editor.CompletionKind
import com.atoncode.app.feature.editor.DiagnosticSeverity
import com.atoncode.app.feature.editor.EditorInputProcessor
import com.atoncode.app.feature.editor.SyntaxThemePalette
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IdePhase6Tests {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fakeNode(relPath: String, isDir: Boolean = false): FileNode {
        val name = relPath.substringAfterLast('/')
        val ext = if (isDir) "" else name.substringAfterLast('.', "")
        return FileNode(
            name = name,
            relativePath = relPath,
            uriString = "file:///tmp/$relPath",
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else 64L,
            extension = ext,
            lastModified = 1000L
        )
    }

    @Test
    fun `ide colors and syntax palettes resolve dark light darcula and auto schemes`() {
        assertEquals(Color(0xFF1E1F22), IdeColors.Dark.editorBg)
        assertEquals(Color(0xFF2B2D30), IdeColors.Dark.panelBg)
        assertEquals(Color(0xFFFFFFFF), IdeColors.Light.editorBg)
        assertEquals(Color(0xFFF7F8FA), IdeColors.Light.panelBg)
        assertEquals(Color(0xFF2B2B2B), IdeColors.Darcula.editorBg)

        assertEquals(IdeColors.Dark, IdeColors.forScheme(EditorColorScheme.AUTO, systemIsDark = true))
        assertEquals(IdeColors.Light, IdeColors.forScheme(EditorColorScheme.AUTO, systemIsDark = false))
        assertEquals(IdeColors.Dark, IdeColors.forScheme(EditorColorScheme.ATON_DARK, systemIsDark = false))
        assertEquals(IdeColors.Darcula, IdeColors.forScheme(EditorColorScheme.DARCULA, systemIsDark = false))
        assertEquals(IdeColors.Light, IdeColors.forScheme(EditorColorScheme.INTELLI_LIGHT, systemIsDark = true))

        val darkSyntax = SyntaxThemePalette.forScheme(EditorColorScheme.ATON_DARK, systemIsDark = false)
        assertEquals(Color(0xFFCF8E6D), darkSyntax.keyword)
        assertEquals(Color(0xFF6AAB73), darkSyntax.string)
        assertEquals(Color(0xFF2AACB8), darkSyntax.number)

        val lightSyntax = SyntaxThemePalette.forScheme(EditorColorScheme.INTELLI_LIGHT, systemIsDark = true)
        assertEquals(Color(0xFF0033B3), lightSyntax.keyword)
        assertEquals(Color(0xFF067D17), lightSyntax.string)

        val darculaSyntax = SyntaxThemePalette.forScheme(EditorColorScheme.DARCULA, systemIsDark = false)
        assertEquals(Color(0xFFCC7832), darculaSyntax.keyword)
    }

    @Test
    fun `code formatter formats json html css kotlin and rejects unsupported extensions`() {
        assertTrue(CodeFormatter.supportsExtension("json"))
        assertTrue(CodeFormatter.supportsExtension("html"))
        assertTrue(CodeFormatter.supportsExtension("css"))
        assertTrue(CodeFormatter.supportsExtension("kt"))
        assertFalse(CodeFormatter.supportsExtension("txt"))

        val prettyJson = CodeFormatter.format("""{"b":2,"a":1}""", "json", pretty = true).getOrThrow()
        assertTrue(prettyJson.contains("\n  \"b\": 2"))

        val compactJson = CodeFormatter.format("{\n  \"a\": 1\n}", "json", pretty = false).getOrThrow()
        assertEquals("""{"a":1}""", compactJson)

        val formattedHtml = CodeFormatter.format("<div><h1>Title</h1><p>Hello</p></div>", "html", indentSize = 2).getOrThrow()
        assertEquals("<div>\n  <h1>Title</h1>\n  <p>Hello</p>\n</div>", formattedHtml)

        val formattedCss = CodeFormatter.format("body{color:red;margin:0;}", "css", indentSize = 2).getOrThrow()
        assertTrue(formattedCss.contains("body {\n  color:red;\n  margin:0;\n}"))

        val formattedKt = CodeFormatter.format("fun test() {\nval x = 1\n}", "kt", indentSize = 4).getOrThrow()
        assertEquals("fun test() {\n    val x = 1\n}", formattedKt)

        assertTrue(CodeFormatter.format("plain", "txt").isFailure)
    }

    @Test
    fun `html closing bracket auto-closes regular tags and skips void self-closing and already-closed tags`() {
        val (closedDiv, divCursor) = EditorInputProcessor.processTextEdit(
            prevText = "<div",
            prevCursor = 4,
            nextText = "<div>",
            nextCursor = 5,
            autoCloseBrackets = true,
            tabSize = 2,
            insertSpaces = true
        )
        assertEquals("<div></div>", closedDiv)
        assertEquals(5, divCursor)

        val (voidBr, _) = EditorInputProcessor.processTextEdit(
            prevText = "<br",
            prevCursor = 3,
            nextText = "<br>",
            nextCursor = 4,
            autoCloseBrackets = true,
            tabSize = 2,
            insertSpaces = true
        )
        assertEquals("<br>", voidBr)

        val (selfClosing, _) = EditorInputProcessor.processTextEdit(
            prevText = "<img src=\"a.png\"/",
            prevCursor = 17,
            nextText = "<img src=\"a.png\"/>",
            nextCursor = 18,
            autoCloseBrackets = true,
            tabSize = 2,
            insertSpaces = true
        )
        assertEquals("<img src=\"a.png\"/>", selfClosing)

        val (alreadyClosed, _) = EditorInputProcessor.processTextEdit(
            prevText = "<p</p>",
            prevCursor = 2,
            nextText = "<p></p>",
            nextCursor = 3,
            autoCloseBrackets = true,
            tabSize = 2,
            insertSpaces = true
        )
        assertEquals("<p></p>", alreadyClosed)
    }

    @Test
    fun `completion engine suggests html attributes merges open tab symbols and respects max items`() {
        val attrCode = "<div cla"
        val attrComp = CodeCompletionEngine.suggest(attrCode, attrCode.length, CodeLanguage.HTML)
        assertNotNull(attrComp)
        assertTrue(attrComp!!.items.any { it.kind == CompletionKind.ATTRIBUTE && it.label == "class" })

        val mainCode = "val valRes = fet"
        val otherTab = "fun fetchUserProfile() = Unit\nfun fetchBilling() = Unit"
        val tabComp = CodeCompletionEngine.suggest(
            text = mainCode,
            cursorIndex = mainCode.length,
            language = CodeLanguage.KOTLIN,
            extraSourceTexts = listOf(otherTab)
        )
        assertNotNull(tabComp)
        assertTrue(tabComp!!.items.any { it.label == "fetchUserProfile" && it.detail == "open tab" })

        val capped = CodeCompletionEngine.suggest(
            text = "fun aaaa1() {}\nfun aaaa2() {}\nfun aaaa3() {}\nfun aaaa4() {}\nfun aaaa5() {}\nfun aaaa6() {}\naa",
            cursorIndex = 92,
            language = CodeLanguage.KOTLIN,
            maxItems = 5
        )
        assertNotNull(capped)
        assertTrue(capped!!.items.size <= 5)
    }

    @Test
    fun `diagnostics analyzer detects json syntax errors html tags and empty css blocks`() {
        val badJson = """{"valid": true, "missingValue": }"""
        val jsonDiags = CodeDiagnosticsAnalyzer.analyze(badJson, CodeLanguage.JSON)
        assertTrue(jsonDiags.any { it.code == "JSON_SYNTAX_ERROR" && it.severity == DiagnosticSeverity.ERROR })

        val badHtml = """
            <!DOCTYPE html>
            <html>
              <head><meta charset="utf-8"></head>
              <body>
                <section>
                  <img src="pic.png">
                  <script>if (a < b && c > d) {}</script>
                </p>
              </body>
            </html>
        """.trimIndent()
        val htmlDiags = CodeDiagnosticsAnalyzer.analyze(badHtml, CodeLanguage.HTML)
        assertTrue(htmlDiags.any { it.code == "HTML_UNMATCHED_CLOSING" && it.message.contains("</p>") })
        assertTrue(htmlDiags.any { it.code == "HTML_UNCLOSED_TAG" && it.message.contains("<section>") })
        assertFalse(htmlDiags.any { it.message.contains("<img>") || it.message.contains("<meta>") })

        val badCss = ".card { }\n.btn { color: #fff; }"
        val cssDiags = CodeDiagnosticsAnalyzer.analyze(badCss, CodeLanguage.CSS)
        assertEquals(1, cssDiags.count { it.code == "CSS_EMPTY_BLOCK" })
        assertEquals(DiagnosticSeverity.WARNING, cssDiags.first { it.code == "CSS_EMPTY_BLOCK" }.severity)
    }

    @Test
    fun `run config manager handles env round trip posix quoting and gradle auto configs`() = runTest {
        val cfg = IdeRunConfig(
            id = "run_srv",
            name = "Serve Dev",
            command = "npm run dev",
            workingDirRelPath = "web",
            targetType = IdeRunTargetType.SHELL_COMMAND,
            isCustom = true,
            env = mapOf("PORT" to "8080", "MSG" to "hello 'world'")
        )
        val encoded = IdeRunConfigManager.encodeRunConfigsJson(listOf(cfg))
        val parsed = IdeRunConfigManager.parseRunConfigsJson(encoded)
        assertEquals(1, parsed.size)
        assertEquals(mapOf("PORT" to "8080", "MSG" to "hello 'world'"), parsed.first().env)

        val prefixed = IdeRunConfigManager.buildCommandWithEnv(
            command = "node server.js",
            env = linkedMapOf(
                "PORT" to "3000",
                "BAD-KEY" to "ignored",
                "GREETING" to "it's ok"
            )
        )
        assertEquals("PORT='3000' GREETING='it'\"'\"'s ok' node server.js", prefixed)

        val gradleConfigs = IdeRunConfigManager.detectAutoRunConfigs(
            knownFiles = listOf(fakeNode("build.gradle.kts"))
        )
        assertTrue(gradleConfigs.any { it.id == "auto_gradle_assemble" && it.command == "gradle assembleDebug" })
        assertTrue(gradleConfigs.any { it.id == "auto_gradle_test" && it.command == "gradle test" })
    }

    @Test
    fun `project search engine scopes to directory searches open content and diff engine generates unified hunks`() = runTest {
        val root = tempFolder.newFolder("scoped_search")
        val store = LocalDirectoryFileStore(root)
        store.createDirectory("src/ui").getOrThrow()
        store.createDirectory("docs").getOrThrow()
        store.createFile("src/ui/Screen.kt", "val findMe = 1\nval other = 2\nval findMeToo = 3").getOrThrow()
        store.createFile("docs/notes.md", "findMe in docs\n").getOrThrow()

        val scoped = ProjectSearchEngine.searchInProjectFilesWithStats(
            storage = store,
            query = "findMe",
            targetDirectory = "src/ui"
        ).getOrThrow()
        assertEquals(listOf("src/ui/Screen.kt"), scoped.files.map { it.relativePath })
        assertEquals(2, scoped.files.first().matches.size)

        val openMatches = ProjectSearchEngine.findMatchesInContent(
            content = "alpha\nbeta findMe\ngamma",
            query = "findMe"
        ).getOrThrow()
        assertEquals(1, openMatches.size)
        assertEquals(2, openMatches.first().lineNumber)

        val diff = DiffEngine.generateDiff(
            filePath = "src/ui/Screen.kt",
            beforeContent = "line1\nline2",
            afterContent = "line1\nline2_edited",
            operationType = "EDIT"
        )
        assertTrue(diff.unifiedDiff.contains("--- a/src/ui/Screen.kt"))
        assertTrue(diff.unifiedDiff.contains("-line2"))
        assertTrue(diff.unifiedDiff.contains("+line2_edited"))
    }

    @Test
    fun `user preferences repository persists phase 3 and 4 ide workspace settings`() = runTest {
        val prefsFile = tempFolder.newFile("ide_prefs_${System.nanoTime()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) { prefsFile }
        val repo = UserPreferencesRepository(dataStore)

        repo.setEditorFoldArrows(false)
        repo.setEditorColorScheme(EditorColorScheme.DARCULA)
        repo.setIdeBottomPanelState("problems", 280f)

        val snapshot = repo.preferencesFlow.first()
        assertFalse(snapshot.editorFoldArrows)
        assertEquals(EditorColorScheme.DARCULA, snapshot.editorColorScheme)
        assertEquals("problems", snapshot.ideBottomPanelTab)
        assertEquals(280f, snapshot.ideBottomPanelHeightDp, 0.01f)
    }
}
