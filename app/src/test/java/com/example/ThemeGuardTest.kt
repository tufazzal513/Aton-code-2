package com.example

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards Step 2's promise: "no hard-coded colour is left outside the theme
 * files". Rather than trusting a one-off grep, this test re-runs it on every
 * `testDebugUnitTest`, so a new `Color(0x…)` literal in a screen fails the
 * build instead of silently ignoring the active theme.
 *
 * The allow-list is deliberate and small. Anything that needs a new exception
 * should be a brand colour (file-type icons, language tints) that must stay
 * fixed, and its file must be added here with a comment saying why.
 */
class ThemeGuardTest {

    /** Files allowed to contain colour literals, with the reason. */
    private val allowed = mapOf(
        // The palette definitions themselves.
        "core/ui/theme/Color.kt" to "legacy palette constants",
        "core/ui/theme/IdeColors.kt" to "IDE palette presets",
        "core/ui/theme/ThemeSeed.kt" to "hex <-> Color parsing fallbacks",
        "core/ui/theme/ThemeDerive.kt" to "inverse text + ANSI seed values",
        "core/ui/theme/Contrast.kt" to "bestOn() dark candidate",
        // Brand colours: file-type and language identity, intentionally fixed.
        "core/ui/components/FileTypeIcon.kt" to "file-type brand colours",
        "core/ui/components/AtonCards.kt" to "tile tints",
        "feature/projects/ProjectTreeComponents.kt" to "per-language brand tints",
        // Legacy editor palettes kept as explicit overrides (Darcula, IntelliJ).
        "feature/editor/SyntaxHighlighter.kt" to "named editor schemes",
        // ANSI base palette for terminals that predate the token tree.
        "core/terminal/TerminalAnsiParser.kt" to "ANSI fallback table"
    )

    /** `Color(0x…)` / `Color(0xFF…)` literals. */
    private val literal = Regex("""Color\(\s*0x[0-9A-Fa-f]{6,8}""")

    @Test
    fun `no hard-coded colour literals outside the allow-list`() {
        val mainSources = findMainSources()
        assertTrue(
            "Cannot locate the main source tree from " + File(".").absolutePath +
                "; the guard would silently pass, so this is a failure.",
            mainSources != null
        )

        val offenders = mutableListOf<String>()
        mainSources!!
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val relative = file.relativeTo(mainSources).path.replace(File.separatorChar, '/')
                if (allowed.keys.any { relative.endsWith(it) }) return@forEach
                val text = file.readText()
                if (literal.containsMatchIn(text)) {
                    val count = literal.findAll(text).count()
                    offenders += "$relative ($count)"
                }
            }

        assertTrue(
            "Colour literals found outside the theme allow-list. Read colours from " +
                "LocalAtonTokens / MaterialTheme.colorScheme instead, or add the file to " +
                "ThemeGuardTest.allowed with a reason:\n" + offenders.joinToString("\n"),
            offenders.isEmpty()
        )
    }

    /**
     * The unit-test working directory is the module (`app/`) when Gradle runs
     * the task, but can differ inside an IDE, so probe a couple of roots.
     */
    private fun findMainSources(): File? {
        val candidates = listOf(
            File("src/main/java"),
            File("app/src/main/java")
        )
        return candidates.firstOrNull { it.isDirectory }
    }
}
