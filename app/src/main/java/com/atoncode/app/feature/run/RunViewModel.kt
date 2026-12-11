package com.atoncode.app.feature.run

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.files.ProjectPathResolver
import com.atoncode.app.core.terminal.TerminalApprovalDecision
import com.atoncode.app.core.terminal.TerminalEvent
import com.atoncode.app.data.repository.AtonRepository
import com.atoncode.app.core.files.IdeRunLogLine
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class RunUiState(
    val projects: List<ProjectEntity> = emptyList(),
    val activeProjectId: String? = null,
    val configs: List<RunConfiguration> = emptyList(),
    val selectedConfigId: String? = null,
    val isLoadingConfigs: Boolean = false,
    val isRunning: Boolean = false,
    val exitCode: Int? = null,
    val durationMs: Long? = null,
    val logLines: List<IdeRunLogLine> = emptyList(),
    val statusMessage: String? = null
) {
    val activeProject: ProjectEntity?
        get() = projects.firstOrNull { it.id == activeProjectId }

    val selectedConfig: RunConfiguration?
        get() = configs.firstOrNull { it.id == selectedConfigId } ?: configs.firstOrNull()
}

/**
 * Step 3 functional-lite Run screen. This is a thin, self-contained wrapper over
 * the same [com.atoncode.app.core.terminal.TerminalEngine] the IDE editor uses,
 * but it owns its **own** terminal session so it never disturbs the IDE's active
 * session (see DECISIONS.md, Step 3: TerminalRoute isolation).
 *
 * Deeper work — per-config editing, breakpoints, HTML preview embedding — stays
 * in Step 7.
 */
class RunViewModel(
    private val repository: AtonRepository,
    initialProjectId: String?
) : ViewModel() {

    private val _uiState = MutableStateFlow(RunUiState(activeProjectId = initialProjectId))
    val uiState: StateFlow<RunUiState> = _uiState.asStateFlow()

    private var runJob: Job? = null

    /** Session created by this screen; never shared with the IDE. */
    private var runSessionId: String? = null

    init {
        viewModelScope.launch {
            repository.projects.collect { projects ->
                val current = _uiState.value.activeProjectId
                val effective = current?.takeIf { id -> projects.any { it.id == id } }
                    ?: projects.firstOrNull()?.id
                _uiState.update { it.copy(projects = projects, activeProjectId = effective) }
                if (effective != null && effective != current) {
                    loadConfigs(effective)
                }
            }
        }
    }

    fun selectProject(projectId: String) {
        if (projectId == _uiState.value.activeProjectId) return
        stopRun()
        _uiState.update { it.copy(activeProjectId = projectId, configs = emptyList(), selectedConfigId = null) }
        loadConfigs(projectId)
    }

    private fun loadConfigs(projectId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingConfigs = true) }
            val storage = repository.resolveProjectStorage(projectId)
            val known = RunConfigStore.knownFiles(storage)
            val configs = RunConfigStore.load(storage, known)
            _uiState.update {
                it.copy(
                    configs = configs,
                    selectedConfigId = it.selectedConfigId?.takeIf { id -> configs.any { c -> c.id == id } }
                        ?: configs.firstOrNull()?.id,
                    isLoadingConfigs = false
                )
            }
        }
    }

    fun selectConfig(configId: String) {
        _uiState.update { it.copy(selectedConfigId = configId) }
    }

    fun runSelected() {
        val config = _uiState.value.selectedConfig ?: return
        val project = _uiState.value.activeProject
        if (_uiState.value.isRunning) {
            _uiState.update { it.copy(statusMessage = "A run is already active. Stop it first.") }
            return
        }

        if (config.isHtmlPreview) {
            _uiState.update {
                it.copy(
                    logLines = (it.logLines + IdeRunLogLine(
                        id = UUID.randomUUID().toString(),
                        text = "HTML preview for '${config.command}' opens from the IDE editor in Step 7.",
                        isSystem = true
                    )).takeLast(MAX_LOG_LINES)
                )
            }
            return
        }

        val command = RunConfigStore.effectiveCommand(config)
        runJob?.cancel()
        runJob = viewModelScope.launch {
            val engine = repository.terminalEngine
            val session = engine.createNewSession(
                title = "Run · ${project?.name ?: "Project"}",
                projectId = project?.id
            ).also { runSessionId = it.id }

            val workDirOverride = resolvePosixWorkingDir(project, config.workingDirRelPath)
            appendLog("▶ [${config.name}] $ $command", isSystem = true)
            _uiState.update {
                it.copy(isRunning = true, exitCode = null, durationMs = null, statusMessage = null)
            }

            val result = engine.executeCommand(
                rawCommand = command,
                terminalSessionId = session.id,
                workingDirectoryOverride = workDirOverride,
                projectId = project?.id,
                timeoutSecondsOverride = 120,
                initiatedByAgent = false,
                onEvent = { event ->
                    when (event) {
                        is TerminalEvent.StdoutChunk ->
                            event.text.lines().forEach { appendLog(it, isStderr = false) }
                        is TerminalEvent.StderrChunk ->
                            event.text.lines().forEach { appendLog(it, isStderr = true) }
                        is TerminalEvent.TimedOut ->
                            appendLog("Process timed out after ${event.timeoutMs / 1000}s.", isStderr = true, isSystem = true)
                        is TerminalEvent.Cancelled ->
                            appendLog("Process cancelled.", isSystem = true)
                        is TerminalEvent.ProcessFailed ->
                            appendLog(event.errorMessage, isStderr = true)
                        else -> Unit
                    }
                },
                approvalRequester = { TerminalApprovalDecision.ALLOW_ONCE }
            )

            if (!result.errorMessage.isNullOrBlank()) {
                appendLog(result.errorMessage, isStderr = true)
            }
            appendLog(
                "■ Process finished (${result.status}${
                    result.exitCode?.let { ", exit code $it" } ?: ""
                }, ${result.durationMs}ms)",
                isSystem = true
            )
            _uiState.update {
                it.copy(isRunning = false, exitCode = result.exitCode, durationMs = result.durationMs)
            }
            releaseRunSession()
        }
    }

    fun stopRun() {
        runJob?.cancel()
        runJob = null
        runSessionId?.let { repository.terminalEngine.stopProcess(it) }
        runSessionId?.let { repository.terminalEngine.closeSession(it) }
        runSessionId = null
        if (_uiState.value.isRunning) {
            appendLog("■ Stop requested.", isSystem = true)
        }
        _uiState.update { it.copy(isRunning = false) }
    }

    fun clearLog() {
        _uiState.update { it.copy(logLines = emptyList(), exitCode = null, durationMs = null) }
    }

    fun consumeStatus() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun releaseRunSession() {
        runSessionId?.let { repository.terminalEngine.closeSession(it) }
        runSessionId = null
    }

    private fun appendLog(text: String, isStderr: Boolean = false, isSystem: Boolean = false) {
        if (text.isBlank()) return
        _uiState.update {
            it.copy(
                logLines = (it.logLines + IdeRunLogLine(
                    id = UUID.randomUUID().toString(),
                    text = text,
                    isStderr = isStderr,
                    isSystem = isSystem
                )).takeLast(MAX_LOG_LINES)
            )
        }
    }

    /**
     * A POSIX working directory only exists for projects imported from a real
     * path; SAF (content://) projects run in ATON's sandbox working directory.
     */
    private fun resolvePosixWorkingDir(project: ProjectEntity?, relSubdir: String): String? {
        if (project == null || project.treeUri.isNotBlank() || project.displayPath.isBlank()) return null
        val root = ProjectPathResolver.resolveAbsolutePath(project.displayPath) ?: return null
        val cleanSub = relSubdir.trim().trim('/')
        return if (cleanSub.isEmpty()) root else java.io.File(root, cleanSub).absolutePath
    }

    override fun onCleared() {
        runJob?.cancel()
        releaseRunSession()
        super.onCleared()
    }

    companion object {
        const val MAX_LOG_LINES = 600
    }

    class Factory(
        private val repository: AtonRepository,
        private val initialProjectId: String?
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return RunViewModel(repository, initialProjectId) as T
        }
    }
}
