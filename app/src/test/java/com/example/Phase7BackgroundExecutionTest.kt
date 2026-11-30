package com.example

import com.atoncode.app.core.background.BackgroundExecutionCoordinator
import com.atoncode.app.core.background.BackgroundPlatformBridge
import com.atoncode.app.core.database.BackgroundTaskDao
import com.atoncode.app.core.database.BackgroundTaskEntity
import com.atoncode.app.core.database.BackgroundTaskStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase7BackgroundExecutionTest {

    private class InMemoryBackgroundTaskDao : BackgroundTaskDao {
        private val state = MutableStateFlow<List<BackgroundTaskEntity>>(emptyList())

        override fun observeAll(): Flow<List<BackgroundTaskEntity>> = state
        override fun observeActive(): Flow<List<BackgroundTaskEntity>> =
            state.map { list -> list.filter { it.status == BackgroundTaskStatus.QUEUED || it.status == BackgroundTaskStatus.RUNNING } }

        override suspend fun getActive(): List<BackgroundTaskEntity> =
            state.value.filter { it.status == BackgroundTaskStatus.QUEUED || it.status == BackgroundTaskStatus.RUNNING }

        override suspend fun getById(id: String): BackgroundTaskEntity? = state.value.firstOrNull { it.id == id }
        override suspend fun getByTaskId(taskId: String): BackgroundTaskEntity? = state.value.firstOrNull { it.taskId == taskId }
        override suspend fun upsert(task: BackgroundTaskEntity) {
            state.value = state.value.filterNot { it.id == task.id } + task
        }
        override suspend fun deleteById(id: String) {
            state.value = state.value.filterNot { it.id == id }
        }
        override suspend fun clearCompleted() {
            state.value = state.value.filter { it.status == BackgroundTaskStatus.QUEUED || it.status == BackgroundTaskStatus.RUNNING }
        }
    }

    private class FakeBackgroundBridge : BackgroundPlatformBridge {
        var notificationsPermitted = true
        val foregroundUpdates = mutableListOf<BackgroundTaskEntity>()
        var stopServiceCount = 0
        val enqueuedWorkIds = mutableListOf<String>()
        val cancelledTasks = mutableListOf<String>()
        val completionNotifications = mutableListOf<Pair<BackgroundTaskEntity, Boolean>>()

        override fun canPostNotifications(): Boolean = notificationsPermitted
        override fun startOrUpdateForegroundTask(task: BackgroundTaskEntity) {
            foregroundUpdates.add(task)
        }
        override fun stopForegroundService() {
            stopServiceCount++
        }
        override fun enqueueWorkManagerWatch(task: BackgroundTaskEntity): String {
            val id = "wm_${task.id}"
            enqueuedWorkIds.add(id)
            return id
        }
        override fun cancelWorkManagerWatch(workRequestId: String?, taskId: String) {
            cancelledTasks.add(taskId)
        }
        override fun notifyCompletion(task: BackgroundTaskEntity, notificationsEnabled: Boolean) {
            completionNotifications.add(task to notificationsEnabled)
        }
    }

    @Test
    fun `coordinator manages foreground service workmanager lifecycle and completion notifications`() = runBlocking {
        val dao = InMemoryBackgroundTaskDao()
        val bridge = FakeBackgroundBridge()
        val cancelledSessions = mutableListOf<String>()
        val coordinator = BackgroundExecutionCoordinator(
            dao = dao,
            platformBridge = bridge,
            onCancelSessionRequested = { cancelledSessions.add(it) }
        )

        val started = coordinator.beginTask(
            sessionId = "sess_bg",
            projectId = "proj_1",
            agentTaskId = "task_1",
            title = "Refactor repository layer",
            maxIterations = 12,
            backgroundWorkEnabled = true
        )
        assertEquals(BackgroundTaskStatus.RUNNING, started.status)
        assertEquals("wm_${started.id}", started.workRequestId)
        assertEquals(1, bridge.foregroundUpdates.size)
        assertEquals(1, bridge.enqueuedWorkIds.size)

        coordinator.updateProgress(started.id, "Editing AtonRepository.kt", iteration = 3, backgroundWorkEnabled = true)
        assertEquals(2, bridge.foregroundUpdates.size)
        assertEquals(3, dao.getById(started.id)?.iteration)

        coordinator.finishTask(
            bgTaskId = started.id,
            status = BackgroundTaskStatus.COMPLETED,
            summaryText = "Completed cleanly",
            notificationsEnabled = true
        )
        val finished = dao.getById(started.id)!!
        assertEquals(BackgroundTaskStatus.COMPLETED, finished.status)
        assertEquals(1, bridge.stopServiceCount)
        assertTrue(bridge.cancelledTasks.contains(started.id))
        assertEquals(1, bridge.completionNotifications.size)
        assertTrue(bridge.completionNotifications.first().second)

        coordinator.clearCompleted()
        assertNull(dao.getById(started.id))
    }

    @Test
    fun `disabled background mode skips foreground service and requestCancel stops active session`() = runBlocking {
        val dao = InMemoryBackgroundTaskDao()
        val bridge = FakeBackgroundBridge()
        val cancelledSessions = mutableListOf<String>()
        val coordinator = BackgroundExecutionCoordinator(
            dao = dao,
            platformBridge = bridge,
            onCancelSessionRequested = { cancelledSessions.add(it) }
        )

        val inAppOnly = coordinator.beginTask(
            sessionId = "sess_fg",
            projectId = null,
            agentTaskId = "task_fg",
            title = "Analyze schema",
            maxIterations = 8,
            backgroundWorkEnabled = false
        )
        assertEquals("IN_APP_FOREGROUND_ONLY", inAppOnly.executionKind)
        assertNull(inAppOnly.workRequestId)
        assertTrue(bridge.foregroundUpdates.isEmpty())
        assertTrue(bridge.enqueuedWorkIds.isEmpty())

        coordinator.requestCancel(inAppOnly.id)
        delay(100L)
        assertTrue(cancelledSessions.contains("sess_fg"))
        assertEquals(BackgroundTaskStatus.CANCELLED, dao.getById(inAppOnly.id)?.status)
    }

    @Test
    fun `startup reconciliation marks interrupted active tasks honestly instead of leaving stale running state`() = runBlocking {
        val dao = InMemoryBackgroundTaskDao()
        val bridge = FakeBackgroundBridge()
        dao.upsert(
            BackgroundTaskEntity(
                id = "bg_stale",
                sessionId = "sess_killed",
                title = "Interrupted Build",
                status = BackgroundTaskStatus.RUNNING,
                workRequestId = "wm_stale"
            )
        )
        val coordinator = BackgroundExecutionCoordinator(dao, bridge)
        coordinator.reconcileInterruptedOnStartup()

        val updated = dao.getById("bg_stale")!!
        assertEquals(BackgroundTaskStatus.INTERRUPTED, updated.status)
        assertTrue(updated.errorMessage.orEmpty().contains("Android terminated the process"))
        assertEquals(1, bridge.stopServiceCount)
        assertFalse(dao.getActive().any())
    }
}
