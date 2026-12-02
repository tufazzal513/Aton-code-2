package com.atoncode.app.core.background

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.atoncode.app.core.database.BackgroundTaskDao
import com.atoncode.app.core.database.BackgroundTaskEntity
import com.atoncode.app.core.database.BackgroundTaskStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Abstraction for dispatching/stopping OS background services & WorkManager jobs,
 * enabling deterministic unit testing without live Android OS daemons.
 */
interface BackgroundPlatformBridge {
    fun canPostNotifications(): Boolean
    fun startOrUpdateForegroundTask(task: BackgroundTaskEntity)
    fun stopForegroundService()
    fun enqueueWorkManagerWatch(task: BackgroundTaskEntity): String?
    fun cancelWorkManagerWatch(workRequestId: String?, taskId: String)
    fun notifyCompletion(task: BackgroundTaskEntity, notificationsEnabled: Boolean)
}

class AndroidBackgroundPlatformBridge(
    private val context: Context,
    private val shouldSpeakCompletion: () -> Boolean = { false }
) : BackgroundPlatformBridge {

    override fun canPostNotifications(): Boolean =
        AgentBackgroundNotificationHelper.hasNotificationPermission(context)

    override fun startOrUpdateForegroundTask(task: BackgroundTaskEntity) {
        val intent = Intent(context, AgentBackgroundService::class.java).apply {
            action = AgentBackgroundService.ACTION_START_OR_UPDATE
            putExtra(AgentBackgroundService.EXTRA_BG_TASK_ID, task.id)
            putExtra(AgentBackgroundService.EXTRA_SESSION_ID, task.sessionId)
            putExtra(AgentBackgroundService.EXTRA_TITLE, task.title)
            putExtra(AgentBackgroundService.EXTRA_STATUS_TEXT, task.progressText)
            putExtra(AgentBackgroundService.EXTRA_ITERATION, task.iteration)
            putExtra(AgentBackgroundService.EXTRA_MAX_ITERATIONS, task.maxIterations)
        }
        runCatching {
            ContextCompat.startForegroundService(context, intent)
        }
    }

    override fun stopForegroundService() {
        runCatching {
            context.stopService(Intent(context, AgentBackgroundService::class.java))
        }
    }

    override fun enqueueWorkManagerWatch(task: BackgroundTaskEntity): String? {
        return runCatching {
            val req = OneTimeWorkRequestBuilder<AgentWorkManagerWorker>()
                .setInputData(
                    workDataOf(
                        AgentWorkManagerWorker.KEY_BG_TASK_ID to task.id,
                        AgentWorkManagerWorker.KEY_SESSION_ID to task.sessionId
                    )
                )
                .addTag("aton_agent_${task.sessionId}")
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "aton_bg_${task.id}",
                ExistingWorkPolicy.REPLACE,
                req
            )
            req.id.toString()
        }.getOrNull()
    }

    override fun cancelWorkManagerWatch(workRequestId: String?, taskId: String) {
        runCatching {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork("aton_bg_$taskId")
            workRequestId?.let { runCatching { UUID.fromString(it) }.getOrNull()?.let(wm::cancelWorkById) }
        }
    }

    override fun notifyCompletion(task: BackgroundTaskEntity, notificationsEnabled: Boolean) {
        val heading = when (task.status) {
            BackgroundTaskStatus.COMPLETED -> "Agent Task Completed"
            BackgroundTaskStatus.CANCELLED -> "Agent Task Cancelled"
            BackgroundTaskStatus.INTERRUPTED -> "Agent Task Interrupted"
            else -> "Agent Task Finished (${task.status})"
        }
        val body = buildString {
            append(task.title)
            if (task.progressText.isNotBlank()) {
                append(" — ")
                append(task.progressText)
            }
            if (!task.errorMessage.isNullOrBlank()) {
                append(" (")
                append(task.errorMessage)
                append(")")
            }
        }
        AgentBackgroundNotificationHelper.postTerminalNotification(
            context = context,
            notificationsEnabled = notificationsEnabled,
            taskId = task.id,
            title = heading,
            body = body
        )
        if (task.status == BackgroundTaskStatus.COMPLETED && shouldSpeakCompletion()) {
            VoiceCompletionHelper.speakCompletionPhrase(context)
        }
    }
}

/**
 * Persists, tracks, and cancels active background agent executions across Foreground Service + WorkManager.
 * Honestly handles Android Doze/process-kill interruptions without claiming guaranteed uninterrupted uptime.
 */
class BackgroundExecutionCoordinator(
    private val dao: BackgroundTaskDao,
    private val platformBridge: BackgroundPlatformBridge,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val onCancelSessionRequested: (String) -> Unit = {}
) {
    val allTasks: Flow<List<BackgroundTaskEntity>> = dao.observeAll()
    val activeTasks: Flow<List<BackgroundTaskEntity>> = dao.observeActive()

    suspend fun getTask(id: String): BackgroundTaskEntity? = dao.getById(id)

    suspend fun reconcileInterruptedOnStartup() {
        val stale = dao.getActive()
        val now = System.currentTimeMillis()
        stale.forEach { task ->
            dao.upsert(
                task.copy(
                    status = BackgroundTaskStatus.INTERRUPTED,
                    progressText = "Interrupted when app process stopped",
                    errorMessage = "Android terminated the process before completion. Re-run the task in chat if needed.",
                    completedAt = now,
                    updatedAt = now
                )
            )
            platformBridge.cancelWorkManagerWatch(task.workRequestId, task.id)
        }
        if (stale.isNotEmpty()) {
            platformBridge.stopForegroundService()
        }
    }

    suspend fun beginTask(
        sessionId: String,
        projectId: String?,
        agentTaskId: String?,
        title: String,
        maxIterations: Int = 0,
        backgroundWorkEnabled: Boolean
    ): BackgroundTaskEntity {
        val now = System.currentTimeMillis()
        val bgId = "bg_${UUID.randomUUID().toString().take(8)}"
        val initial = BackgroundTaskEntity(
            id = bgId,
            sessionId = sessionId,
            projectId = projectId,
            taskId = agentTaskId,
            title = title.take(120),
            executionKind = if (backgroundWorkEnabled) "FOREGROUND_SERVICE_AND_WORKMANAGER" else "IN_APP_FOREGROUND_ONLY",
            status = BackgroundTaskStatus.RUNNING,
            progressText = "Starting agent run…",
            iteration = 0,
            maxIterations = maxIterations,
            createdAt = now,
            startedAt = now,
            updatedAt = now
        )
        val workId = if (backgroundWorkEnabled) platformBridge.enqueueWorkManagerWatch(initial) else null
        val saved = initial.copy(workRequestId = workId)
        dao.upsert(saved)
        if (backgroundWorkEnabled) {
            platformBridge.startOrUpdateForegroundTask(saved)
        }
        return saved
    }

    suspend fun updateProgress(
        bgTaskId: String,
        progressText: String,
        iteration: Int,
        backgroundWorkEnabled: Boolean
    ) {
        val existing = dao.getById(bgTaskId) ?: return
        if (existing.status != BackgroundTaskStatus.RUNNING) return
        val updated = existing.copy(
            progressText = progressText.take(200),
            iteration = iteration,
            updatedAt = System.currentTimeMillis()
        )
        dao.upsert(updated)
        if (backgroundWorkEnabled) {
            platformBridge.startOrUpdateForegroundTask(updated)
        }
    }

    suspend fun markWorkerAttached(bgTaskId: String, workRequestId: String) {
        val existing = dao.getById(bgTaskId) ?: return
        dao.upsert(existing.copy(workRequestId = workRequestId, updatedAt = System.currentTimeMillis()))
    }

    suspend fun finishTask(
        bgTaskId: String,
        status: String,
        summaryText: String,
        errorMessage: String? = null,
        notificationsEnabled: Boolean = true
    ) {
        val existing = dao.getById(bgTaskId) ?: return
        val now = System.currentTimeMillis()
        val finished = existing.copy(
            status = status,
            progressText = summaryText.take(200),
            errorMessage = errorMessage,
            completedAt = now,
            updatedAt = now
        )
        dao.upsert(finished)
        platformBridge.cancelWorkManagerWatch(finished.workRequestId, finished.id)
        if (dao.getActive().isEmpty()) {
            platformBridge.stopForegroundService()
        }
        platformBridge.notifyCompletion(finished, notificationsEnabled)
    }

    suspend fun markTaskCancelled(bgTaskId: String, reason: String = "Cancelled by user") {
        finishTask(
            bgTaskId = bgTaskId,
            status = BackgroundTaskStatus.CANCELLED,
            summaryText = reason,
            errorMessage = null,
            notificationsEnabled = false
        )
    }

    fun requestCancel(bgTaskId: String) {
        scope.launch {
            val task = dao.getById(bgTaskId) ?: return@launch
            onCancelSessionRequested(task.sessionId)
            markTaskCancelled(bgTaskId, "Cancelled by user")
        }
    }

    suspend fun clearCompleted() {
        dao.clearCompleted()
    }

    fun hasNotificationPermission(): Boolean = platformBridge.canPostNotifications()
}
