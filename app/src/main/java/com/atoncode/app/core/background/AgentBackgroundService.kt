package com.atoncode.app.core.background

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.atoncode.app.AtonCodeApplication

/**
 * Play-compliant Foreground Service (`dataSync`) keeping active user-initiated agent network loops
 * alive while showing a persistent status notification with a Stop control.
 */
class AgentBackgroundService : Service() {

    companion object {
        const val ACTION_START_OR_UPDATE = "com.atoncode.agent.action.START_OR_UPDATE_AGENT_FGS"
        const val ACTION_STOP_TASK = "com.atoncode.agent.action.STOP_AGENT_FGS"
        const val ACTION_STOP_SERVICE = "com.atoncode.agent.action.STOP_SERVICE"

        const val EXTRA_BG_TASK_ID = "extra_bg_task_id"
        const val EXTRA_SESSION_ID = "extra_session_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_STATUS_TEXT = "extra_status_text"
        const val EXTRA_ITERATION = "extra_iteration"
        const val EXTRA_MAX_ITERATIONS = "extra_max_iterations"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_OR_UPDATE
        when (action) {
            ACTION_STOP_TASK -> {
                val sessionId = intent?.getStringExtra(EXTRA_SESSION_ID).orEmpty()
                val bgTaskId = intent?.getStringExtra(EXTRA_BG_TASK_ID).orEmpty()
                val app = application as? AtonCodeApplication
                if (sessionId.isNotBlank()) {
                    app?.container?.repository?.agentRunManager?.stopAgent(sessionId)
                }
                if (bgTaskId.isNotBlank()) {
                    app?.container?.backgroundExecutionCoordinator?.requestCancel(bgTaskId)
                }
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_SERVICE -> {
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val sessionId = intent?.getStringExtra(EXTRA_SESSION_ID).orEmpty()
                val bgTaskId = intent?.getStringExtra(EXTRA_BG_TASK_ID).orEmpty()
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "ATON CODE Agent Running"
                val statusText = intent?.getStringExtra(EXTRA_STATUS_TEXT) ?: "Executing coding task…"
                val iteration = intent?.getIntExtra(EXTRA_ITERATION, 0) ?: 0
                val maxIterations = intent?.getIntExtra(EXTRA_MAX_ITERATIONS, 0) ?: 0

                val notification = AgentBackgroundNotificationHelper.buildOngoingNotification(
                    context = this,
                    title = title,
                    statusText = statusText,
                    sessionId = sessionId,
                    backgroundTaskId = bgTaskId,
                    iteration = iteration,
                    maxIterations = maxIterations
                )

                val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                } else {
                    0
                }
                runCatching {
                    ServiceCompat.startForeground(
                        this,
                        AgentBackgroundNotificationHelper.FOREGROUND_NOTIFICATION_ID,
                        notification,
                        fgType
                    )
                }.onFailure {
                    stopSelf()
                }
                return START_NOT_STICKY
            }
        }
    }

    private fun stopForegroundCompat() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }
}
