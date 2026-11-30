package com.atoncode.app.core.background

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.atoncode.app.AtonCodeApplication
import com.atoncode.app.core.database.BackgroundTaskStatus

/**
 * WorkManager worker coordinating deferred/resumable background agent work tracking,
 * timeout recovery, and safe cancellation propagation.
 */
class AgentWorkManagerWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_BG_TASK_ID = "bg_task_id"
        const val KEY_SESSION_ID = "session_id"
    }

    override suspend fun doWork(): Result {
        val bgTaskId = inputData.getString(KEY_BG_TASK_ID).orEmpty()
        val sessionId = inputData.getString(KEY_SESSION_ID).orEmpty()
        if (bgTaskId.isBlank()) return Result.failure()

        val app = applicationContext as? AtonCodeApplication ?: return Result.success()
        val coordinator = app.container.backgroundExecutionCoordinator ?: return Result.success()
        val agentRunManager = app.container.repository.agentRunManager

        if (isStopped) {
            if (sessionId.isNotBlank()) agentRunManager.stopAgent(sessionId)
            coordinator.markTaskCancelled(bgTaskId, "Stopped by Android WorkManager")
            return Result.success()
        }

        val task = coordinator.getTask(bgTaskId) ?: return Result.success()
        if (task.status == BackgroundTaskStatus.QUEUED) {
            // Keep persisted WorkManager watch metadata synchronized cleanly
            coordinator.markWorkerAttached(bgTaskId, id.toString())
        }
        return Result.success()
    }
}
