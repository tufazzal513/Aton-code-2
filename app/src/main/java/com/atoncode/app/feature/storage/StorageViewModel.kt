package com.atoncode.app.feature.storage

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.data.repository.AtonRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class StorageUiState(
    val defaultWorkspacePath: String = "",
    val customSafWorkspaceUri: String = "",
    val customSafDisplayPath: String = "",
    val projects: List<ProjectEntity> = emptyList(),
    val statusMessage: String? = null
)

class StorageViewModel(
    private val repository: AtonRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val fileManager: ProjectFileManager
) : ViewModel() {

    private val statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<StorageUiState> = combine(
        preferencesRepository.preferencesFlow,
        repository.projects,
        statusMessage
    ) { prefs, projects, message ->
        val rawUri = prefs.customSafWorkspaceUri.trim()
        val displayUri = if (rawUri.isNotBlank()) {
            runCatching { fileManager.formatDisplayPath(Uri.parse(rawUri)) }.getOrDefault(rawUri)
        } else {
            ""
        }
        StorageUiState(
            defaultWorkspacePath = fileManager.defaultWorkspacesRoot().absolutePath,
            customSafWorkspaceUri = rawUri,
            customSafDisplayPath = displayUri,
            projects = projects,
            statusMessage = message
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StorageUiState(
            defaultWorkspacePath = fileManager.defaultWorkspacesRoot().absolutePath
        )
    )

    fun setCustomSafFolder(uri: Uri) {
        viewModelScope.launch {
            fileManager.takePersistablePermission(uri)
            preferencesRepository.setCustomSafWorkspaceUri(uri.toString())
            statusMessage.value = "Saved optional SAF folder: ${fileManager.formatDisplayPath(uri)}"
        }
    }

    fun clearCustomSafFolder() {
        viewModelScope.launch {
            preferencesRepository.setCustomSafWorkspaceUri("")
            statusMessage.value = "Cleared custom SAF folder"
        }
    }

    fun removeProject(project: ProjectEntity, deleteLocalFiles: Boolean) {
        viewModelScope.launch {
            repository.deleteProject(project.id, deleteLocalFiles = deleteLocalFiles)
            statusMessage.value = if (deleteLocalFiles) {
                "Deleted '${project.name}' and its workspace files"
            } else {
                "Removed '${project.name}' from ATON CODE"
            }
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    class Factory(
        private val repository: AtonRepository,
        private val preferencesRepository: UserPreferencesRepository,
        private val fileManager: ProjectFileManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return StorageViewModel(repository, preferencesRepository, fileManager) as T
        }
    }
}
