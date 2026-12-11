package com.atoncode.app.feature.terminal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.atoncode.app.core.database.TerminalHistoryEntity
import com.atoncode.app.core.terminal.TerminalApprovalDecision
import com.atoncode.app.core.terminal.TerminalApprovalRequest
import com.atoncode.app.core.terminal.TerminalEngine
import com.atoncode.app.core.terminal.TerminalEnvironmentInfo
import com.atoncode.app.core.terminal.TerminalOutputLine
import com.atoncode.app.core.terminal.TerminalSessionManager
import com.atoncode.app.core.terminal.TerminalSessionSnapshot
import com.atoncode.app.data.preferences.UserPreferences
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.data.repository.AtonRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TerminalUiState(
    val sessions: List<TerminalSessionSnapshot> = emptyList(),
    val activeSession: TerminalSessionSnapshot? = null,
    val outputLines: List<TerminalOutputLine> = emptyList(),
    val environmentInfo: TerminalEnvironmentInfo? = null,
    val historyEntries: List<TerminalHistoryEntity> = emptyList(),
    val preferences: UserPreferences = UserPreferences(),
    val commandInput: String = "",
    val stdinInput: String = "",
    val pendingApproval: TerminalApprovalRequest? = null,
    val showHistorySheet: Boolean = false,
    val showEnvironmentDialog: Boolean = false,
    val snackbarMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class TerminalViewModel(
    private val initialProjectId: String?,
    private val initialSessionId: String?,
    private val initialWorkingDirectory: String?,
    private val repository: AtonRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val initialCommand: String? = null,
    private val standalone: Boolean = false
) : ViewModel() {

    private val engine: TerminalEngine = repository.terminalEngine

    /** E5b: the standalone tab binds to its own session, never the global active one. */
    private val standaloneSessionId: String = TerminalSessionManager.STANDALONE_SESSION_ID

    /** Canonical session id this view-model reads/writes (global, unless standalone). */
    private fun targetActiveId(): String? =
        if (standalone) standaloneSessionId else engine.activeSessionId.value

    private data class UiLocalState(
        val commandInput: String = "",
        val stdinInput: String = "",
        val pendingApproval: TerminalApprovalRequest? = null,
        val showHistorySheet: Boolean = false,
        val showEnvironmentDialog: Boolean = false,
        val snackbarMessage: String? = null,
        val historyCursor: Int = -1
    )

    private val localState = MutableStateFlow(UiLocalState())
    private var pendingApprovalDeferred: CompletableDeferred<TerminalApprovalDecision>? = null

    private val activeSessionFlow = engine.sessions.mapNotNull { sessions ->
        val targetId = if (standalone) standaloneSessionId else engine.activeSessionId.value
        sessions.firstOrNull { it.id == targetId }
    }

    val uiState: StateFlow<TerminalUiState> = combine(
        combine(engine.sessions, activeSessionFlow) { sessions, active ->
            sessions to active
        },
        combine(
            repository.terminalHistory,
            preferencesRepository.preferencesFlow,
            localState
        ) { history, prefs, local ->
            Triple(history, prefs, local)
        }
    ) { (sessions, active), (history, prefs, local) ->
        TerminalUiState(
            sessions = sessions,
            activeSession = active,
            outputLines = active?.outputLines.orEmpty(),
            environmentInfo = active?.environmentInfo,
            historyEntries = history,
            preferences = prefs,
            commandInput = local.commandInput,
            stdinInput = local.stdinInput,
            pendingApproval = local.pendingApproval,
            showHistorySheet = local.showHistorySheet,
            showEnvironmentDialog = local.showEnvironmentDialog,
            snackbarMessage = local.snackbarMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = TerminalUiState()
    )

    private var initialCommandConsumed = false

    init {
        viewModelScope.launch {
            initializeSession()
            val pendingCmd = initialCommand?.trim().orEmpty()
            if (pendingCmd.isNotEmpty() && !initialCommandConsumed) {
                initialCommandConsumed = true
                runCommand(pendingCmd)
            }
        }
    }

    private suspend fun initializeSession() {
        if (standalone) {
            // E5b: a single, stable standalone shell — never the global active session.
            engine.getOrCreateStandaloneSession()
            return
        }
        if (!initialSessionId.isNullOrBlank()) {
            val selected = engine.selectSession(initialSessionId)
            if (selected != null) {
                if (selected.getEnvironmentInfo() == null) {
                    engine.detectEnvironment(selected.id)
                }
                return
            }
        }

        if (!initialWorkingDirectory.isNullOrBlank() || !initialProjectId.isNullOrBlank()) {
            val snapshots = engine.sessionManager.listSessionSnapshots()
            val existingMatching = snapshots.firstOrNull { snap ->
                val matchesProject = initialProjectId == null || snap.projectId == initialProjectId
                val matchesDir = initialWorkingDirectory == null ||
                    snap.currentWorkingDirectory == initialWorkingDirectory
                matchesProject && matchesDir
            }
            if (existingMatching != null) {
                engine.selectSession(existingMatching.id)
                if (existingMatching.environmentInfo == null) {
                    engine.detectEnvironment(existingMatching.id)
                }
                return
            }
            if (snapshots.isNotEmpty()) {
                engine.createNewSession(
                    projectId = initialProjectId,
                    requestedWorkingDir = initialWorkingDirectory
                )
                return
            }
        }

        val session = engine.getOrCreateDefaultSession(initialProjectId)
        if (!initialWorkingDirectory.isNullOrBlank()) {
            val res = engine.resolveWorkingDirectory(
                projectId = initialProjectId,
                requestedPath = initialWorkingDirectory
            )
            res.resolvedDir?.let { dir -> session.updateWorkingDirectory(dir) }
        }
    }

    fun updateCommandInput(text: String) {
        localState.update { it.copy(commandInput = text, historyCursor = -1) }
    }

    fun updateStdinInput(text: String) {
        localState.update { it.copy(stdinInput = text) }
    }

    fun runCommand(overrideCommand: String? = null) {
        val raw = (overrideCommand ?: localState.value.commandInput).trim()
        if (raw.isEmpty()) return

        if (raw == "clear") {
            clearActiveOutput()
            localState.update { it.copy(commandInput = "", historyCursor = -1) }
            return
        }

        val activeId = targetActiveId()
        val activeProj = activeId?.let { engine.sessionManager.getSession(it)?.projectId } ?: initialProjectId

        if (overrideCommand == null) {
            localState.update { it.copy(commandInput = "", historyCursor = -1) }
        }

        viewModelScope.launch {
            engine.executeCommand(
                rawCommand = raw,
                terminalSessionId = activeId,
                projectId = activeProj,
                initiatedByAgent = false,
                approvalRequester = { req ->
                    val deferred = CompletableDeferred<TerminalApprovalDecision>()
                    pendingApprovalDeferred = deferred
                    localState.update { it.copy(pendingApproval = req) }
                    try {
                        deferred.await()
                    } finally {
                        pendingApprovalDeferred = null
                        localState.update { it.copy(pendingApproval = null) }
                    }
                }
            )
        }
    }

    fun resolveApproval(decision: TerminalApprovalDecision) {
        pendingApprovalDeferred?.complete(decision)
        pendingApprovalDeferred = null
        localState.update { it.copy(pendingApproval = null) }
    }

    fun sendStdin() {
        val activeId = targetActiveId() ?: return
        val text = localState.value.stdinInput
        if (text.isEmpty()) return
        val sent = engine.sendInput(activeId, text)
        if (sent) {
            localState.update { it.copy(stdinInput = "") }
        } else {
            localState.update { it.copy(snackbarMessage = "Process stdin stream is unavailable or closed.") }
        }
    }

    fun stopActiveCommand() {
        val activeId = targetActiveId() ?: return
        val stopped = engine.stopProcess(activeId)
        if (!stopped) {
            localState.update { it.copy(snackbarMessage = "No running command to stop.") }
        }
    }

    fun createNewSession() {
        viewModelScope.launch {
            val activeProj = targetActiveId()
                ?.let { engine.sessionManager.getSession(it)?.projectId }
                ?: initialProjectId
            engine.createNewSession(
                projectId = activeProj,
                makeActive = !standalone
            )
        }
    }

    fun selectSession(sessionId: String) {
        val session = engine.selectSession(sessionId) ?: return
        if (session.getEnvironmentInfo() == null) {
            viewModelScope.launch { engine.detectEnvironment(session.id) }
        }
    }

    fun renameSession(sessionId: String, newTitle: String) {
        if (!engine.renameSession(sessionId, newTitle)) {
            localState.update { it.copy(snackbarMessage = "Enter a valid session name.") }
        }
    }

    fun sendControlKey(keyChar: Char) {
        val activeId = targetActiveId() ?: return
        val session = engine.sessionManager.getSession(activeId) ?: return
        when (keyChar.uppercaseChar()) {
            'C' -> {
                if (engine.processManager.isRunning(activeId)) {
                    session.appendLine(com.atoncode.app.core.terminal.TerminalOutputType.SYSTEM, "^C")
                    engine.stopProcess(activeId)
                } else {
                    if (localState.value.commandInput.isNotEmpty()) {
                        session.appendLine(
                            com.atoncode.app.core.terminal.TerminalOutputType.COMMAND_INPUT,
                            "${localState.value.commandInput}^C"
                        )
                        localState.update { it.copy(commandInput = "", historyCursor = -1) }
                    }
                }
            }
            'D' -> {
                if (engine.processManager.isRunning(activeId)) {
                    session.appendLine(com.atoncode.app.core.terminal.TerminalOutputType.SYSTEM, "^D (EOF)")
                    engine.sendInput(activeId, "\u0004")
                } else if (localState.value.commandInput.isEmpty() && engine.sessionManager.listSessionSnapshots().size > 1) {
                    closeSession(activeId)
                }
            }
            'L' -> clearActiveOutput()
        }
    }

    fun closeSession(sessionId: String) {
        engine.closeSession(sessionId)
        if (engine.sessionManager.listSessionSnapshots().isEmpty()) {
            viewModelScope.launch {
                if (standalone) engine.getOrCreateStandaloneSession()
                else engine.getOrCreateDefaultSession(initialProjectId)
            }
        }
    }

    fun clearActiveOutput() {
        val activeId = targetActiveId() ?: return
        engine.sessionManager.getSession(activeId)?.clearOutput()
    }

    fun navigateHistoryUp() {
        val activeId = targetActiveId() ?: return
        val session = engine.sessionManager.getSession(activeId) ?: return
        val history = session.snapshot.value.commandHistory
        if (history.isEmpty()) return

        val currentCursor = localState.value.historyCursor
        val nextCursor = when {
            currentCursor < 0 -> history.lastIndex
            currentCursor > 0 -> currentCursor - 1
            else -> 0
        }
        localState.update {
            it.copy(commandInput = history[nextCursor], historyCursor = nextCursor)
        }
    }

    fun navigateHistoryDown() {
        val activeId = targetActiveId() ?: return
        val session = engine.sessionManager.getSession(activeId) ?: return
        val history = session.snapshot.value.commandHistory
        if (history.isEmpty()) return

        val currentCursor = localState.value.historyCursor
        if (currentCursor < 0) return

        val nextCursor = currentCursor + 1
        if (nextCursor >= history.size) {
            localState.update { it.copy(commandInput = "", historyCursor = -1) }
        } else {
            localState.update {
                it.copy(commandInput = history[nextCursor], historyCursor = nextCursor)
            }
        }
    }

    fun setHistorySheetVisible(visible: Boolean) {
        localState.update { it.copy(showHistorySheet = visible) }
    }

    fun setEnvironmentDialogVisible(visible: Boolean) {
        localState.update { it.copy(showEnvironmentDialog = visible) }
        if (visible) {
            refreshEnvironment()
        }
    }

    fun refreshEnvironment() {
        viewModelScope.launch {
            engine.detectEnvironment(targetActiveId())
        }
    }

    fun clearPersistedHistory() {
        viewModelScope.launch {
            repository.clearTerminalHistory()
            localState.update { it.copy(snackbarMessage = "Terminal command history cleared.") }
        }
    }

    fun showMessage(message: String) {
        localState.update { it.copy(snackbarMessage = message) }
    }

    fun consumeSnackbar() {
        localState.update { it.copy(snackbarMessage = null) }
    }

    class Factory(
        private val initialProjectId: String?,
        private val initialSessionId: String?,
        private val initialWorkingDirectory: String?,
        private val repository: AtonRepository,
        private val preferencesRepository: UserPreferencesRepository,
        private val initialCommand: String? = null,
        private val standalone: Boolean = false
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TerminalViewModel(
                initialProjectId = initialProjectId,
                initialSessionId = initialSessionId,
                initialWorkingDirectory = initialWorkingDirectory,
                repository = repository,
                preferencesRepository = preferencesRepository,
                initialCommand = initialCommand,
                standalone = standalone
            ) as T
        }
    }
}
