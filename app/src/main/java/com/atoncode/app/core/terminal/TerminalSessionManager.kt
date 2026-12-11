package com.atoncode.app.core.terminal

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Manages multiple concurrent [TerminalSession] instances across navigation changes
 * and guarantees clean process shutdown when sessions close.
 */
class TerminalSessionManager(
    private val maxSessions: Int = 12
) {
    private val sessionsMap = ConcurrentHashMap<String, TerminalSession>()
    private val orderedIds = Collections.synchronizedList(mutableListOf<String>())
    private val sessionCounter = AtomicInteger(1)

    private val _sessions = MutableStateFlow<List<TerminalSessionSnapshot>>(emptyList())
    val sessions: StateFlow<List<TerminalSessionSnapshot>> = _sessions.asStateFlow()

    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()

    fun getSession(sessionId: String): TerminalSession? = sessionsMap[sessionId]

    fun listSessionSnapshots(): List<TerminalSessionSnapshot> = synchronized(orderedIds) {
        orderedIds.mapNotNull { sessionsMap[it]?.snapshot?.value }
    }

    fun getOrCreateDefaultSession(
        defaultDir: File,
        resolution: WorkingDirectoryResolution? = null,
        projectId: String? = null,
        maxOutputLines: Int = 1000
    ): TerminalSession {
        val currentActive = _activeSessionId.value?.let { sessionsMap[it] }
        if (currentActive != null && (projectId == null || currentActive.projectId == projectId)) {
            return currentActive
        }
        val existing = synchronized(orderedIds) {
            orderedIds.firstNotNullOfOrNull { id ->
                if (id == STANDALONE_SESSION_ID) return@firstNotNullOfOrNull null
                sessionsMap[id]?.takeIf { projectId == null || it.projectId == projectId }
            }
        }
        if (existing != null) {
            _activeSessionId.value = existing.id
            publishSessions()
            return existing
        }
        return createSession(
            title = null,
            projectId = projectId,
            workingDir = defaultDir,
            resolution = resolution,
            maxOutputLines = maxOutputLines
        )
    }

    fun createSession(
        title: String? = null,
        projectId: String? = null,
        workingDir: File,
        resolution: WorkingDirectoryResolution? = null,
        maxOutputLines: Int = 1000,
        processManager: TerminalProcessManager? = null,
        sessionId: String? = null,
        makeActive: Boolean = true
    ): TerminalSession {
        evictOldestIdleIfFull(processManager)
        val num = sessionCounter.getAndIncrement()
        val resolvedTitle = title?.trim()?.takeIf { it.isNotEmpty() } ?: "Terminal $num"
        val id = sessionId?.trim()?.takeIf { it.isNotEmpty() }
            ?: "term_${UUID.randomUUID().toString().take(8)}"
        val session = TerminalSession(
            id = id,
            initialTitle = resolvedTitle,
            projectId = projectId,
            initialWorkingDirectory = workingDir,
            initialResolution = resolution,
            maxOutputLines = maxOutputLines
        )
        sessionsMap[id] = session
        synchronized(orderedIds) {
            orderedIds.add(id)
        }
        // E5b: with makeActive = false the global active session is left untouched,
        // so a standalone terminal can coexist with the IDE terminal.
        if (makeActive) {
            _activeSessionId.value = id
        }
        publishSessions()
        return session
    }

    /**
     * E5b: standalone terminal session, keyed by the stable [STANDALONE_SESSION_ID] so
     * every visit to the Terminal tab reuses the same shell. It never becomes the
     * global active session (the IDE terminal stays untouched).
     */
    fun getOrCreateStandaloneSession(
        defaultDir: File,
        maxOutputLines: Int = 1000,
        processManager: TerminalProcessManager? = null
    ): TerminalSession {
        sessionsMap[STANDALONE_SESSION_ID]?.let { return it }
        evictOldestIdleIfFull(processManager)
        val session = TerminalSession(
            id = STANDALONE_SESSION_ID,
            initialTitle = "Standalone",
            projectId = null,
            initialWorkingDirectory = defaultDir,
            maxOutputLines = maxOutputLines
        )
        sessionsMap[STANDALONE_SESSION_ID] = session
        synchronized(orderedIds) {
            if (!orderedIds.contains(STANDALONE_SESSION_ID)) {
                orderedIds.add(STANDALONE_SESSION_ID)
            }
        }
        publishSessions()
        return session
    }

    fun selectSession(sessionId: String): TerminalSession? {
        val session = sessionsMap[sessionId] ?: return null
        _activeSessionId.value = sessionId
        publishSessions()
        return session
    }

    fun closeSession(sessionId: String, processManager: TerminalProcessManager): Boolean {
        processManager.stopProcess(sessionId)
        val removed = sessionsMap.remove(sessionId) ?: return false
        synchronized(orderedIds) {
            orderedIds.remove(removed.id)
        }
        if (_activeSessionId.value == sessionId) {
            val nextId = synchronized(orderedIds) { orderedIds.lastOrNull() }
            _activeSessionId.value = nextId
        }
        publishSessions()
        return true
    }

    fun clearAll(processManager: TerminalProcessManager) {
        processManager.stopAll()
        sessionsMap.clear()
        synchronized(orderedIds) {
            orderedIds.clear()
        }
        _activeSessionId.value = null
        publishSessions()
    }

    fun publishSessions() {
        _sessions.value = listSessionSnapshots()
    }

    private fun evictOldestIdleIfFull(processManager: TerminalProcessManager?) {
        val currentSize = synchronized(orderedIds) { orderedIds.size }
        if (currentSize < maxSessions) return
        val candidateId = synchronized(orderedIds) {
            orderedIds.firstOrNull { id ->
                val session = sessionsMap[id]
                session != null && !session.snapshot.value.isRunning && id != _activeSessionId.value
            } ?: orderedIds.firstOrNull { it != _activeSessionId.value }
        } ?: return
        processManager?.stopProcess(candidateId)
        sessionsMap.remove(candidateId)
        synchronized(orderedIds) {
            orderedIds.remove(candidateId)
        }
    }

    private object Collections {
        fun <T> synchronizedList(list: MutableList<T>): MutableList<T> =
            java.util.Collections.synchronizedList(list)
    }

    companion object {
        /** E5b: stable id for the standalone Terminal tab's dedicated shell. */
        const val STANDALONE_SESSION_ID = "standalone"
    }
}
