package com.atoncode.app.core.terminal

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.atoncode.app.AtonCodeApplication
import com.example.MainActivity
import com.example.R

class TerminalForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "aton_terminal_channel"
        const val NOTIFICATION_ID = 1002

        const val ACTION_START_OR_UPDATE = "com.atoncode.app.action.TERMINAL_UPDATE"
        const val ACTION_EXIT = "com.atoncode.app.action.TERMINAL_EXIT"
        const val ACTION_ACQUIRE_WAKELOCK = "com.atoncode.app.action.TERMINAL_ACQUIRE_WAKELOCK"
        const val ACTION_RELEASE_WAKELOCK = "com.atoncode.app.action.TERMINAL_RELEASE_WAKELOCK"

        const val EXTRA_SESSION_COUNT = "extra_session_count"

        @Volatile
        var isWakeLockHeld: Boolean = false
            private set

        private var wakeLock: PowerManager.WakeLock? = null

        fun startOrUpdate(context: Context, sessionCount: Int) {
            val intent = Intent(context, TerminalForegroundService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_SESSION_COUNT, sessionCount)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, TerminalForegroundService::class.java).apply {
                action = ACTION_EXIT
            }
            context.startService(intent)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_OR_UPDATE
        when (action) {
            ACTION_EXIT -> {
                releaseWakeLockInternal()
                val app = application as? AtonCodeApplication
                app?.container?.repository?.terminalEngine?.let { engine ->
                    val snapshots = engine.sessionManager.listSessionSnapshots()
                    snapshots.forEach { engine.closeSession(it.id) }
                }
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_ACQUIRE_WAKELOCK -> {
                acquireWakeLockInternal()
                updateNotification(intent?.getIntExtra(EXTRA_SESSION_COUNT, 1) ?: 1)
                return START_NOT_STICKY
            }
            ACTION_RELEASE_WAKELOCK -> {
                releaseWakeLockInternal()
                updateNotification(intent?.getIntExtra(EXTRA_SESSION_COUNT, 1) ?: 1)
                return START_NOT_STICKY
            }
            else -> {
                val sessionCount = intent?.getIntExtra(EXTRA_SESSION_COUNT, 1) ?: 1
                updateNotification(sessionCount)
                return START_NOT_STICKY
            }
        }
    }

    private fun acquireWakeLockInternal() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "atoncode:terminal")
        }
        wakeLock?.let { wl ->
            if (!wl.isHeld) {
                wl.acquire(60 * 60 * 1000L) // 1 hour max
                isWakeLockHeld = true
            }
        }
    }

    private fun releaseWakeLockInternal() {
        wakeLock?.let { wl ->
            if (wl.isHeld) {
                wl.release()
            }
        }
        isWakeLockHeld = false
    }

    private fun updateNotification(sessionCount: Int) {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val exitIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, TerminalForegroundService::class.java).apply { action = ACTION_EXIT },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val wakeLockIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, TerminalForegroundService::class.java).apply {
                action = if (isWakeLockHeld) ACTION_RELEASE_WAKELOCK else ACTION_ACQUIRE_WAKELOCK
                putExtra(EXTRA_SESSION_COUNT, sessionCount)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusSubText = if (isWakeLockHeld) "WakeLock acquired (CPU kept awake)" else "Running in background"
        val wakeLockActionText = if (isWakeLockHeld) "Release wakelock" else "Acquire wakelock"

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ATON CODE Terminal")
            .setContentText("$sessionCount active session${if (sessionCount == 1) "" else "s"} · $statusSubText")
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Exit", exitIntent)
            .addAction(0, wakeLockActionText, wakeLockIntent)
            .build()

        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }

        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
        }.onFailure {
            stopSelf()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "ATON Terminal Sessions",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows status of background interactive terminal sessions and wakelock"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun stopForegroundCompat() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        releaseWakeLockInternal()
        super.onDestroy()
    }
}
