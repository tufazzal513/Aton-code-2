package com.atoncode.app.core.background

import android.content.Context
import android.os.PowerManager

/**
 * Snapshot of the OS-level background-work permissions the app needs
 * (post notifications + unrestricted battery). Lives in `core/background`
 * so both `feature/sessions` and `feature/settings` can read it without
 * importing each other.
 */
data class BackgroundPermissionStatus(
    val notificationsGranted: Boolean,
    val batteryUnrestricted: Boolean,
    val allFilesAccessGranted: Boolean = true
) {
    val allDetectableGranted: Boolean
        get() = notificationsGranted && batteryUnrestricted
}

fun readBackgroundPermissionStatus(context: Context): BackgroundPermissionStatus {
    val notifications = AgentBackgroundNotificationHelper.hasNotificationPermission(context)
    val battery = runCatching {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
    }.getOrDefault(true)
    return BackgroundPermissionStatus(
        notificationsGranted = notifications,
        batteryUnrestricted = battery,
        allFilesAccessGranted = true
    )
}
