package com.example

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the GitHub sign-in screen against offering a flow that cannot return.
 *
 * The app declares no verified HTTPS App Link callback, so a "Browser OAuth"
 * tab would send the user to a browser page that can never come back into the
 * app. The screen therefore only offers Device Flow and a Personal Access
 * Token; the core auth manager keeps its PKCE code (covered by
 * Phase8GitHubAuthTest), only the UI entry point is gone.
 */
class GitHubOAuthUiTest {

    private val uiFile = "java/com/atoncode/app/feature/github/GitHubHomeAndAuthScreens.kt"

    private fun uiSource(): String {
        val candidates = listOf("src/main/", "app/src/main/")
            .map { File(it, uiFile) }
        val file = candidates.firstOrNull { it.isFile }
            ?: error(
                "Cannot locate GitHubHomeAndAuthScreens.kt from " + File(".").absolutePath +
                    "; the OAuth UI guard would silently pass, so this is a failure."
            )
        return file.readText()
    }

    @Test
    fun `login chips only offer Device Flow and PAT`() {
        val source = uiSource()
        assertTrue(
            "The login screen must build its chips from offeredMethods",
            source.contains("val offeredMethods = GitHubAuthMethod.entries.filterNot { it == GitHubAuthMethod.BROWSER_OAUTH }")
        )
        assertTrue(
            "The chip row must iterate offeredMethods, not every GitHubAuthMethod",
            source.contains("offeredMethods.forEach { method ->")
        )
        assertFalse(
            "GitHubAuthMethod.entries.forEach would show the Browser OAuth chip again",
            source.contains("GitHubAuthMethod.entries.forEach")
        )
    }

    @Test
    fun `browser oauth inputs and launch button are gone`() {
        val source = uiSource()
        val removed = listOf(
            "github_oauth_client_id_input",
            "github_oauth_redirect_input",
            "github_oauth_assetlinks_checkbox",
            "github_oauth_launch_btn",
            "viewModel.startBrowserOAuth(",
            "Authorize via verified App Link"
        )
        removed.forEach { needle ->
            assertFalse(
                "Browser OAuth UI piece is still present: " + needle,
                source.contains(needle)
            )
        }
    }

    @Test
    fun `device flow and PAT stay, with an honest note`() {
        val source = uiSource()
        val kept = listOf(
            "github_pat_input",
            "github_pat_connect_btn",
            "github_device_client_id_input",
            "github_device_request_btn",
            "github_device_complete_btn",
            "github_oauth_disabled_note",
            "Browser OAuth is disabled"
        )
        kept.forEach { needle ->
            assertTrue(
                "Expected the login screen to keep: " + needle,
                source.contains(needle)
            )
        }
        assertFalse(
            "The home subtitle must not advertise App Links OAuth any more",
            source.contains("verified App Links OAuth")
        )
    }
}
