package com.atoncode.app.core.background

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.atoncode.app.MainActivity
import com.atoncode.app.R

/**
 * Manages notification channels, permission checks, foreground execution progress notifications,
 * and completion/failure alerts for background agent runs.
 */
object AgentBackgroundNotificationHelper {

    const val CHANNEL_EXECUTION = "aton_agent_execution"
    const val CHANNEL_ALERTS = "aton_agent_alerts"
    const val FOREGROUND_NOTIFICATION_ID = 7101

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val execChannel = NotificationChannel(
            CHANNEL_EXECUTION,
            "Active Agent Tasks",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Ongoing progress and Stop action for active AI coding runs"
            setShowBadge(false)
        }

        val alertsChannel = NotificationChannel(
            CHANNEL_ALERTS,
            "Agent Task Completion Alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Completion, cancellation, and failure notifications for background tasks"
        }

        nm.createNotificationChannel(execChannel)
        nm.createNotificationChannel(alertsChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        val osEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (!osEnabled) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun buildOngoingNotification(
        context: Context,
        title: String,
        statusText: String,
        sessionId: String,
        backgroundTaskId: String,
        iteration: Int,
        maxIterations: Int
    ): Notification {
        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, AgentBackgroundService::class.java).apply {
            action = AgentBackgroundService.ACTION_STOP_TASK
            putExtra(AgentBackgroundService.EXTRA_SESSION_ID, sessionId)
            putExtra(AgentBackgroundService.EXTRA_BG_TASK_ID, backgroundTaskId)
        }
        val stopPending = PendingIntent.getService(
            context,
            backgroundTaskId.hashCode(),
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_EXECUTION)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title.ifBlank { "ATON CODE Agent Running" })
            .setContentText(statusText.ifBlank { "Executing agent steps…" })
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(0, "Stop", stopPending)

        if (maxIterations > 0 && iteration > 0) {
            builder.setProgress(maxIterations, iteration.coerceAtMost(maxIterations), false)
        } else {
            builder.setProgress(0, 0, true)
        }

        return builder.build()
    }

    fun postTerminalNotification(
        context: Context,
        notificationsEnabled: Boolean,
        taskId: String,
        title: String,
        body: String
    ) {
        if (!notificationsEnabled || !hasNotificationPermission(context)) return
        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            taskId.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(
                (taskId.hashCode() and 0x0FFF) + 8000,
                notification
            )
        }
    }
}
