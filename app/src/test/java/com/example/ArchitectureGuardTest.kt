package com.example

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase B safety net: guards the package boundaries agreed in the Phase A
 * blueprint (single `:app` module + package boundaries).
 *
 * The dependency direction is:
 *
 *   navigation -> feature -> data -> core -> domain
 *
 * `core` is the shared infrastructure layer, so it must never depend on a
 * feature, on `data`, or on `navigation`. `data` must never depend on a
 * feature or on `navigation`. `domain` stays pure Kotlin (no Android imports,
 * no app layers). A feature must never depend on another feature or on
 * `navigation`; cross-feature wiring belongs in the navigation layer.
 *
 * Like `ThemeGuardTest`, this re-runs static greps on every
 * `testDebugUnitTest` so a new boundary break fails the build instead of
 * slipping in unnoticed. The allow-lists below are the Phase A baseline:
 * they may only shrink. Removing a violation without shrinking its allow-list
 * entry fails the "stale entries" assertion, so every fix shrinks the list in
 * the same commit.
 */
class ArchitectureGuardTest {

    /** `core -> feature`: baseline violation fixed in Wave 1 part 2. */
    private val coreToFeatureAllowed = mapOf(
        "core/ui/components/AtonChatComponents.kt" to
            "baseline: shared chat tool-grouping helpers still live in feature/chat"
    )

    /** `core -> data`: 11 imports across 7 files, fixed later behind interfaces. */
    private val coreToDataAllowed = mapOf(
        "core/agent/AgentExecutionRepository.kt" to "baseline: UserPreferencesRepository + ChatStore/RoomChatStore",
        "core/agent/AgentLoopController.kt" to "baseline: AiResponseLanguage + FallbackModelTarget enums",
        "core/agent/AgentModels.kt" to "baseline: AiResponseLanguage enum",
        "core/agent/AgentPromptBuilder.kt" to "baseline: AiResponseLanguage enum",
        "core/agent/AgentRunManager.kt" to "baseline: AiResponseLanguage enum",
        "core/search/WebSearchRepository.kt" to "baseline: UserPreferences + UserPreferencesRepository",
        "core/github/GitHubRepository.kt" to "baseline: UserPreferencesRepository"
    )

    /** `feature.<x> -> feature.<y>` (x != y): 12 files. */
    private val featureToFeatureAllowed = mapOf(
        "feature/chat/CodeBlockRenderer.kt" to "baseline: editor syntax highlighter",
        "feature/editor/CodeDiffDialog.kt" to "baseline: chat UnifiedDiffBox",
        "feature/editor/CodeEditorView.kt" to "baseline: projects editor bars",
        "feature/projects/IdeBottomPanels.kt" to "baseline: editor diagnostics",
        "feature/projects/IdeProjectDiagnostics.kt" to "baseline: editor diagnostics + language",
        "feature/projects/IdeWorkspaceBars.kt" to "baseline: editor diagnostics + tab state",
        "feature/projects/IdeWorkspaceScreen.kt" to "baseline: editor screens + helpers",
        "feature/projects/ProjectEditorChrome.kt" to "baseline: chat MarkdownRenderer + editor tab state",
        "feature/projects/ProjectIdeDialogs.kt" to "baseline: editor dialogs + snapshots",
        "feature/projects/ProjectsViewModel.kt" to "baseline: editor managers",
        "feature/settings/SettingsExtrasComponents.kt" to "baseline: sessions permission helper",
        "feature/settings/SettingsScreen.kt" to "baseline: providers dialogs/bottom sheets"
    )

    private val featureRef = Regex("com\\.atoncode\\.app\\.feature\\.([A-Za-z0-9_]+)\\.")

    @Test
    fun `core does not reference feature packages outside the allow-list`() {
        val sources = requireMainSources()
        val actual = tokenViolations(sources, "core/", "com.atoncode.app.feature.")
        assertMatchesAllowList("core -> feature", coreToFeatureAllowed, actual)
    }

    @Test
    fun `core does not reference data packages outside the allow-list`() {
        val sources = requireMainSources()
        val actual = tokenViolations(sources, "core/", "com.atoncode.app.data.")
        assertMatchesAllowList("core -> data", coreToDataAllowed, actual)
    }

    @Test
    fun `core does not reference navigation packages`() {
        val sources = requireMainSources()
        val actual = tokenViolations(sources, "core/", "com.atoncode.app.navigation.")
        assertTrue(
            "core must not depend on navigation: $actual",
            actual.isEmpty()
        )
    }

    @Test
    fun `data does not reference feature or navigation packages`() {
        val sources = requireMainSources()
        val toFeature = tokenViolations(sources, "data/", "com.atoncode.app.feature.")
        val toNavigation = tokenViolations(sources, "data/", "com.atoncode.app.navigation.")
        assertTrue("data must not depend on feature: $toFeature", toFeature.isEmpty())
        assertTrue("data must not depend on navigation: $toNavigation", toNavigation.isEmpty())
    }

    @Test
    fun `domain stays pure Kotlin`() {
        val sources = requireMainSources()
        val appTokens = listOf(
            "com.atoncode.app.core.",
            "com.atoncode.app.data.",
            "com.atoncode.app.feature.",
            "com.atoncode.app.navigation."
        )
        val offenders = linkedMapOf<String, String>()
        mainKotlinFiles(sources)
            .filter { appRelative(sources, it).startsWith("domain/") }
            .forEach { file ->
                val text = stripCommentLines(file.readText())
                appTokens.forEach { token ->
                    if (occurrences(text, token) > 0) {
                        offenders[appRelative(sources, file)] = token
                    }
                }
                if (occurrences(text, "import android.") > 0 || occurrences(text, "import androidx.") > 0) {
                    offenders[relativePath(sources, file)] = "android/androidx import"
                }
            }
        assertTrue("domain must stay pure Kotlin (no app layers, no Android imports): $offenders", offenders.isEmpty())
    }

    @Test
    fun `feature packages do not reference other feature packages outside the allow-list`() {
        val sources = requireMainSources()
        val actual = featureToFeatureViolations(sources)
        assertMatchesAllowList("feature -> feature", featureToFeatureAllowed, actual)
    }

    @Test
    fun `features do not reference navigation packages`() {
        val sources = requireMainSources()
        val actual = tokenViolations(sources, "feature/", "com.atoncode.app.navigation.")
        assertTrue(
            "features must not depend on navigation (use callbacks/routes): $actual",
            actual.isEmpty()
        )
    }

    @Test
    fun `retired core terminal package is never reintroduced`() {
        val sources = requireMainSources()
        val tokenOffenders = tokenViolations(sources, "", "com.atoncode.app.core.terminal")
        assertTrue(
            "The removed core/terminal package must never come back: $tokenOffenders",
            tokenOffenders.isEmpty()
        )
        val terminalDir = File(sources, "com/atoncode/app/core/terminal")
        assertTrue(
            "The removed core/terminal directory must never come back: ${terminalDir.path}",
            !terminalDir.exists()
        )
    }

    // ---------------------------------------------------------------- helpers

    private fun assertMatchesAllowList(
        label: String,
        allowed: Map<String, String>,
        actual: Map<String, Int>
    ) {
        val unexpected = actual.keys.filterNot { it in allowed.keys }
        assertTrue(
            "$label: new dependency violation(s) found: $unexpected (actual counts: $actual). " +
                "Move shared code into core/ or domain/ instead of adding a cross-layer dependency.",
            unexpected.isEmpty()
        )
        val stale = allowed.keys.filterNot { it in actual.keys }
        assertTrue(
            "$label: stale allow-list entr(ies) no longer violate the rule: $stale. " +
                "Remove them from ArchitectureGuardTest in the same commit that fixed the violation.",
            stale.isEmpty()
        )
    }

    private fun tokenViolations(sources: File, dirPrefix: String, token: String): Map<String, Int> {
        val out = linkedMapOf<String, Int>()
        mainKotlinFiles(sources).forEach { file ->
            val rel = appRelative(sources, file)
            if (dirPrefix.isNotEmpty() && !rel.startsWith(dirPrefix)) return@forEach
            val count = occurrences(stripCommentLines(file.readText()), token)
            if (count > 0) out[rel] = count
        }
        return out
    }

    private fun featureToFeatureViolations(sources: File): Map<String, Int> {
        val out = linkedMapOf<String, Int>()
        mainKotlinFiles(sources).forEach { file ->
            val rel = appRelative(sources, file)
            val parts = rel.split('/')
            if (parts.size < 3 || parts[0] != "feature") return@forEach
            val owner = parts[1]
            val text = stripCommentLines(file.readText())
            val count = featureRef.findAll(text).count { it.groupValues[1] != owner }
            if (count > 0) out[rel] = count
        }
        return out
    }

    private fun mainKotlinFiles(sources: File): List<File> =
        sources.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    /**
     * Path relative to the app source root, e.g. `core/ui/theme/Theme.kt`
     * (the first three package segments `com/atoncode/app/` are stripped so
     * the allow-list keys stay short and readable).
     */
    private fun appRelative(sources: File, file: File): String =
        relativePath(sources, file).removePrefix(APP_PACKAGE_PREFIX)

    private fun relativePath(sources: File, file: File): String =
        file.relativeTo(sources).path.replace(File.separatorChar, '/')

    private companion object {
        const val APP_PACKAGE_PREFIX = "com/atoncode/app/"
    }

    /**
     * Drops whole-line comments (line comments, block-comment lines, KDoc `*` lines) so a doc
     * reference such as `[com.atoncode.app.feature.sessions.SessionsScreen]`
     * is not mistaken for a compile-time dependency. Import lines and code
     * are never comments, so they are always scanned.
     */
    private fun stripCommentLines(text: String): String =
        text.lineSequence().filterNot { line ->
            val t = line.trimStart()
            t.startsWith("//") || t.startsWith("/*") || t.startsWith("*")
        }.joinToString("\n")

    private fun occurrences(text: String, token: String): Int {
        var count = 0
        var index = text.indexOf(token)
        while (index >= 0) {
            count++
            index = text.indexOf(token, index + token.length)
        }
        return count
    }

    private fun requireMainSources(): File {
        val candidates = listOf(
            File("src/main/java"),
            File("app/src/main/java")
        )
        val found = candidates.firstOrNull { it.isDirectory }
        assertTrue(
            "Cannot locate the main source tree from " + File(".").absolutePath +
                "; the guard would silently pass, so this is a failure.",
            found != null
        )
        return found!!
    }
}
