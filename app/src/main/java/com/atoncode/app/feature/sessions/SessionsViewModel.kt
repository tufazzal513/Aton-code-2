package com.atoncode.app.feature.sessions

import android.net.Uri
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.atoncode.app.core.agent.AgentState
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.BackgroundTaskEntity
import com.atoncode.app.core.database.BackgroundTaskStatus
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SessionEntity
import com.atoncode.app.core.termux.TermuxAccessLevel
import com.atoncode.app.core.termux.TermuxBridge
import com.atoncode.app.core.termux.TermuxEnvironmentStatus
import com.atoncode.app.data.preferences.UserPreferences
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.data.repository.AtonRepository
import com.atoncode.app.domain.model.AgentMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SessionsUiState(
    val sessions: List<SessionEntity> = emptyList(),
    val projects: List<ProjectEntity> = emptyList(),
    val providers: List<ProviderEntity> = emptyList(),
    val apiKeys: List<ApiKeyMetadataEntity> = emptyList(),
    val models: List<ModelEntity> = emptyList(),
    val preferences: UserPreferences = UserPreferences(),
    val prefsLoaded: Boolean = false,
    val runningSessionIds: Set<String> = emptySet(),
    val deviceLabel: String = resolveDeviceLabel(),
    val isRefreshing: Boolean = false,
    val searchQuery: String = ""
) {
    val hasAnyProviderKey: Boolean
        get() = apiKeys.any { it.isEnabled }
}

private fun resolveDeviceLabel(): String {
    val model = runCatching { Build.MODEL }.getOrNull().orEmpty().trim()
    return if (model.isBlank() || model.startsWith("sdk_", ignoreCase = true) || model.contains("emulator", ignoreCase = true)) {
        "on-device"
    } else {
        model
    }
}

class SessionsViewModel(
    private val repository: AtonRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val isRefreshing = MutableStateFlow(false)
    private val refreshTick = MutableStateFlow(0L)

    private val coreDataFlow = combine(
        repository.sessions,
        repository.projects,
        repository.providers,
        repository.allApiKeys,
        repository.allModels
    ) { sessions, projects, providers, keys, models ->
        SessionDataBundle(sessions, projects, providers, keys, models)
    }

    private val prefsWithLoadedFlow = preferencesRepository.preferencesFlow
        .map { it to true }

    private val runningIdsFlow = combine(
        repository.agentRunManager.agentStates,
        repository.activeBackgroundTasks
    ) { agentStates: Map<String, AgentState>, bgTasks: List<BackgroundTaskEntity> ->
        val agentRunning = agentStates.filterValues { it.isRunning }.keys
        val bgRunning = bgTasks
            .filter { it.status == BackgroundTaskStatus.RUNNING && it.sessionId.isNotBlank() }
            .map { it.sessionId }
        agentRunning + bgRunning
    }

    val uiState: StateFlow<SessionsUiState> = combine(
        coreDataFlow,
        prefsWithLoadedFlow,
        runningIdsFlow,
        searchQuery,
        combine(isRefreshing, refreshTick) { r, t -> r to t }
    ) { data, (prefs, loaded), runningIds, query, (refreshing, _) ->
        val filtered = if (query.isBlank()) {
            data.sessions
        } else {
            val q = query.trim().lowercase()
            data.sessions.filter {
                it.title.lowercase().contains(q) ||
                    (it.projectName?.lowercase()?.contains(q) == true) ||
                    it.providerId.lowercase().contains(q) ||
                    it.modelId.lowercase().contains(q)
            }
        }
        SessionsUiState(
            sessions = filtered,
            projects = data.projects,
            providers = data.providers,
            apiKeys = data.keys,
            models = data.models,
            preferences = prefs,
            prefsLoaded = loaded,
            runningSessionIds = runningIds,
            isRefreshing = refreshing,
            searchQuery = query
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SessionsUiState()
    )

    private data class SessionDataBundle(
        val sessions: List<SessionEntity>,
        val projects: List<ProjectEntity>,
        val providers: List<ProviderEntity>,
        val keys: List<ApiKeyMetadataEntity>,
        val models: List<ModelEntity>
    )

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun refresh() {
        if (isRefreshing.value) return
        viewModelScope.launch {
            isRefreshing.value = true
            refreshTick.value = System.currentTimeMillis()
            delay(250)
            isRefreshing.value = false
        }
    }

    fun dismissBackgroundOnboarding() {
        viewModelScope.launch {
            preferencesRepository.setBackgroundOnboardingDismissed(true)
        }
    }

    fun startQuickSession(
        projectFolderPath: String,
        projectFolderUri: Uri?,
        projectName: String,
        copySourceFolder: String = "",
        copyWhat: String = "",
        createReadme: Boolean = true,
        onCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            val current = uiState.value
            val prefs = current.preferences
            val providerId = prefs.defaultProviderId.ifBlank {
                current.providers.firstOrNull { it.isEnabled }?.id ?: "anthropic"
            }
            val provider = current.providers.firstOrNull { it.id == providerId }
            val modelId = prefs.defaultModelId.ifBlank {
                provider?.customModelId?.ifBlank { provider.defaultModelId }.orEmpty()
            }

            val resolvedProject = when {
                projectFolderUri != null -> repository.registerSafProject(projectFolderUri, projectName)
                projectFolderPath.isNotBlank() || projectName.isNotBlank() ->
                    repository.registerNamedProject(projectFolderPath, projectName, createReadme)
                else -> null
            }

            val sessionTitle = projectName.trim().ifBlank {
                resolvedProject?.name ?: "New session"
            }
            val session = repository.createSession(
                title = sessionTitle,
                project = resolvedProject,
                providerId = providerId,
                modelId = modelId,
                agentMode = prefs.defaultAgentMode,
                preferredApiKeyId = null
            )
            if (copySourceFolder.isNotBlank()) {
                repository.addSessionCopyContextNote(
                    sessionId = session.id,
                    sourceFolder = copySourceFolder,
                    whatToCopy = copyWhat
                )
            }
            onCreated(session.id)
        }
    }

    fun startNewSession(
        title: String,
        existingProject: ProjectEntity?,
        newFolderUri: Uri?,
        newProjectName: String,
        providerId: String,
        modelId: String,
        preferredApiKeyId: String?,
        agentMode: AgentMode,
        onCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            val resolvedProject = when {
                newFolderUri != null -> repository.registerSafProject(newFolderUri, newProjectName)
                existingProject != null -> {
                    repository.touchProject(existingProject.id)
                    existingProject
                }
                else -> null
            }
            val session = repository.createSession(
                title = title,
                project = resolvedProject,
                providerId = providerId,
                modelId = modelId,
                agentMode = agentMode,
                preferredApiKeyId = preferredApiKeyId
            )
            onCreated(session.id)
        }
    }

    fun renameSession(sessionId: String, newTitle: String) {
        viewModelScope.launch {
            repository.renameSession(sessionId, newTitle)
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            repository.deleteSession(sessionId)
        }
    }

    val termuxBridge: TermuxBridge?
        get() = repository.termuxBridge

    suspend fun refreshTermuxStatus(probe: Boolean = true): TermuxEnvironmentStatus? =
        repository.refreshTermuxStatus(workDir = null, probe = probe)

    fun setTermuxAccessLevel(level: TermuxAccessLevel) {
        viewModelScope.launch {
            preferencesRepository.setTermuxAccessLevel(level)
        }
    }

    fun clearAllSessions() {
        viewModelScope.launch {
            repository.clearAllSessions()
        }
    }

    class Factory(
        private val repository: AtonRepository,
        private val preferencesRepository: UserPreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SessionsViewModel(repository, preferencesRepository) as T
        }
    }
}
