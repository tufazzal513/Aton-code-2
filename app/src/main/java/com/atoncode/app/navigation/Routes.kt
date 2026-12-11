package com.atoncode.app.navigation

import kotlinx.serialization.Serializable

@Serializable
data object SessionsRoute

@Serializable
data object ProjectsRoute

@Serializable
data object SettingsRoute

@Serializable
data class SessionDetailRoute(val sessionId: String)

@Serializable
data class ProjectBrowserRoute(
    val projectId: String,
    val initialFilePath: String? = null,
    val initialLine: Int? = null,
    val initialTerminalDir: String? = null
)

@Serializable
data object ImportProjectRoute

@Serializable
data class ProjectInfoRoute(val projectId: String)

@Serializable
data object ProvidersRoute

@Serializable
data class ProviderDetailRoute(val providerId: String)

@Serializable
data class AddProviderRoute(val presetId: String? = null)

@Serializable
data class ModelsRoute(val providerId: String? = null)

@Serializable
data class GitHubRoute(
    val initialSection: String? = null
)

@Serializable
data object StorageRoute

/** S2-10 step 2: the terminal group has its own page instead of three cards
 *  buried in the settings home scroll. */
@Serializable
data object SettingsTerminalRoute

/** S2-10 step 3: same split for the workspace group (storage, editor, GitHub,
 *  connection). */
@Serializable
data object SettingsWorkspaceRoute

/** S2-10 step 4: appearance + about. */
@Serializable
data object SettingsAppRoute

/** Theme gallery, opened from Settings → App → Appearance. */
@Serializable
data object ThemeGalleryRoute

/** S3: the shell drawer's Chat tab. Renders the most recent chat inline
 *  (AntiGem-style chat-centric home) and falls back to a "new chat" empty state.
 *  The session list itself stays on [SessionsRoute], reachable from the drawer. */
@Serializable
data object ChatHomeRoute

/** S3: standalone terminal page. `feature/terminal/TerminalScreen.kt` already
 *  existed but was never routed; this wires it into the shell drawer. */
@Serializable
data object TerminalRoute

/** S3 (functional-lite): in-app browser / HTML preview page. `url` carries an
 *  optional initial target (http(s):// or a local file path). */
@Serializable
data class BrowserRoute(val url: String? = null)

/** S3 (functional-lite): run page. Deep work lands in Step 7. */
@Serializable
data object RunRoute

