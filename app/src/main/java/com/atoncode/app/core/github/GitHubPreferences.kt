package com.atoncode.app.core.github

/**
 * Snapshot of the GitHub preference fields `core/github` needs.
 *
 * Persistence (DataStore) lives in `data.preferences`; this pure Kotlin
 * snapshot lets [GitHubRepository] stay independent of that layer.
 */
data class GitHubPreferences(
    val permissionMode: String = "ASK_EVERY_TIME",
    val selectedOwner: String = "",
    val selectedRepo: String = ""
)

/**
 * Narrow contract for reading and writing GitHub preferences from
 * `core/github`. Implemented by `data.preferences.UserPreferencesRepository`.
 */
interface GitHubPreferencesSource {
    suspend fun readGitHubPreferences(): GitHubPreferences

    suspend fun setGitHubPermissionMode(modeName: String)

    suspend fun setGitHubSelection(
        accountId: String? = null,
        owner: String,
        repo: String,
        branch: String = ""
    )

    suspend fun clearGitHubSelection()
}
