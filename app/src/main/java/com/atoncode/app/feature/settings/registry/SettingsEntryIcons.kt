package com.atoncode.app.feature.settings.registry

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Maps the plain `iconKey` strings used by [SettingsRegistry] to Material icons.
 *
 * Kept apart from the registry so the registry stays free of Compose types and
 * can be unit tested on the JVM. Unknown keys fall back to [Icons.Rounded.Settings]
 * rather than throwing — a missing icon must never crash Settings.
 */
object SettingsEntryIcons {

    private val byKey: Map<String, ImageVector> = mapOf(
        "palette" to Icons.Rounded.Palette,
        "language" to Icons.Rounded.Language,
        "auto_awesome" to Icons.Rounded.AutoAwesome,
        "key" to Icons.Rounded.Key,
        "swap" to Icons.Rounded.SwapHoriz,
        "skills" to Icons.Rounded.AutoAwesome,
        "hub" to Icons.Rounded.Hub,
        "search" to Icons.Rounded.Search,
        "shield" to Icons.Rounded.Shield,
        "security" to Icons.Rounded.Security,
        "terminal" to Icons.Rounded.Terminal,
        "code" to Icons.Rounded.Code,
        "folder" to Icons.Rounded.Folder,
        "github" to Icons.Rounded.UploadFile,
        "storage" to Icons.Rounded.Storage,
        "backup" to Icons.Rounded.UploadFile,
        "history" to Icons.Rounded.History,
        "notifications" to Icons.Rounded.Notifications,
        "bug" to Icons.Rounded.BugReport,
        "info" to Icons.Rounded.Info,
        "settings" to Icons.Rounded.Settings
    )

    fun icon(key: String): ImageVector = byKey[key] ?: Icons.Rounded.Settings
}
