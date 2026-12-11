package com.atoncode.app.core.ui.theme

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Owns the list of available themes and which one is active.
 *
 * Storage lives in the same DataStore as the rest of the preferences so the
 * active theme is available before the first frame (see `MainActivity`).
 *
 * Three keys:
 *  - `active_theme_id`   – id of a built-in or custom theme
 *  - `custom_themes_json`– JSON array of [AtonThemeSeed]
 *  - `theme_mode`        – legacy DARK/LIGHT/SYSTEM, migrated on read
 */
class ThemeManager(private val dataStore: DataStore<Preferences>) {

    data class State(
        val themes: List<AtonThemeSeed>,
        val activeId: String
    ) {
        val active: AtonThemeSeed
            get() = themes.firstOrNull { seedId(it) == activeId } ?: BuiltInThemes.default
    }

    fun stateFlow(): Flow<State> = combine(
        dataStore.data.map { it[Keys.CUSTOM] },
        dataStore.data.map { it[Keys.ACTIVE] },
        dataStore.data.map { it[Keys.LEGACY_MODE] }
    ) { customJson, activeId, legacyMode ->
        val custom = decodeCustom(customJson)
        val themes = BuiltInThemes.all + custom
        val resolved = when {
            !activeId.isNullOrBlank() && themes.any { seedId(it) == activeId } -> activeId
            else -> legacyToId(legacyMode)
        }
        State(themes = themes, activeId = resolved)
    }.distinctUntilChanged()

    /**
     * The tokens for the active theme. Re-emitting a new instance only when the
     * derived tree actually changes keeps recomposition down.
     */
    fun tokensFlow(): Flow<AtonTokens> = stateFlow()
        .map { state -> ThemeDerive.tokens(state.active, state.activeId) }
        .distinctUntilChanged()

    suspend fun setActiveTheme(id: String) {
        dataStore.edit { prefs ->
            prefs[Keys.ACTIVE] = id
            // Keep the legacy enum in sync so older code paths and downgrades
            // still land on a sensible dark/light split.
            val seed = (BuiltInThemes.all + decodeCustom(prefs[Keys.CUSTOM]))
                .firstOrNull { seedId(it) == id }
            if (seed != null) {
                prefs[Keys.LEGACY_MODE] = if (seed.isDark) "DARK" else "LIGHT"
            }
        }
    }

    suspend fun upsertCustomTheme(seed: AtonThemeSeed): String {
        val id = seedId(seed)
        dataStore.edit { prefs ->
            val current = decodeCustom(prefs[Keys.CUSTOM])
            val next = current.filterNot { seedId(it) == id } + seed
            prefs[Keys.CUSTOM] = json.encodeToString(next)
        }
        return id
    }

    suspend fun deleteCustomTheme(id: String) {
        dataStore.edit { prefs ->
            val current = decodeCustom(prefs[Keys.CUSTOM])
            prefs[Keys.CUSTOM] = json.encodeToString(current.filterNot { seedId(it) == id })
            if (prefs[Keys.ACTIVE] == id) prefs[Keys.ACTIVE] = BuiltInThemes.ATON_DARK_ID
        }
    }

    /** Duplicates [source] under a new name so the user can start editing it. */
    suspend fun duplicate(source: AtonThemeSeed, newName: String): String =
        upsertCustomTheme(source.copy(name = newName.ifBlank { "${source.name} copy" }))

    private fun decodeCustom(raw: String?): List<AtonThemeSeed> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<AtonThemeSeed>>(raw) }
            .getOrDefault(emptyList())
            .filter { it.name.isNotBlank() }
    }

    private fun legacyToId(mode: String?): String = when (mode?.uppercase()) {
        "LIGHT" -> BuiltInThemes.ATON_LIGHT_ID
        "DARK" -> BuiltInThemes.ATON_DARK_ID
        // SYSTEM is resolved by the caller (AtonCodeTheme) against the platform;
        // the stored id stays DARK as the safe fallback.
        else -> BuiltInThemes.ATON_DARK_ID
    }

    companion object {
        private object Keys {
            val ACTIVE = stringPreferencesKey("active_theme_id")
            val CUSTOM = stringPreferencesKey("custom_themes_json")
            val LEGACY_MODE = stringPreferencesKey("theme_mode")
        }

        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        fun seedId(seed: AtonThemeSeed): String {
            val builtIn = BuiltInThemes.all.firstOrNull { it.name == seed.name }
            return if (builtIn != null) BuiltInThemes.idOf(builtIn) else slug(seed.name)
        }

        private fun slug(name: String): String =
            "custom_" + name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')

        /**
         * Resolves the SYSTEM legacy mode against the platform setting without a
         * Compose dependency, so the Application class can use it too.
         */
        fun systemDefaultId(isSystemDark: Boolean): String =
            if (isSystemDark) BuiltInThemes.ATON_DARK_ID else BuiltInThemes.ATON_LIGHT_ID
    }
}
