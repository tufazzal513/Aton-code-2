package com.atoncode.app.feature.storage

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.files.CopyProjectProgress
import com.atoncode.app.core.files.LegacyMigrationResult
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.data.repository.AtonRepository
import com.atoncode.app.data.repository.WorkspaceStorageStatus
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
    val storageStatus: WorkspaceStorageStatus = WorkspaceStorageStatus(),
    val isRescanning: Boolean = false,
    val isMigratingLegacy: Boolean = false,
    val importProgress: CopyProjectProgress? = null,
    val lastMigrationResult: LegacyMigrationResult? = null,
    val statusMessage: String? = null
)

class StorageViewModel(
    private val repository: AtonRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val fileManager: ProjectFileManager
) : ViewModel() {

    private val statusMessage = MutableStateFlow<String?>(null)
    private val isRescanning = MutableStateFlow(false)
    private val isMigratingLegacy = MutableStateFlow(false)
    private val importProgress = MutableStateFlow<CopyProjectProgress?>(null)
    private val lastMigrationResult = MutableStateFlow<LegacyMigrationResult?>(null)

    private val opsFlow = combine(
        isRescanning,
        isMigratingLegacy,
        importProgress,
        lastMigrationResult,
        statusMessage
    ) { rescanning, migrating, progress, migRes, msg ->
        StorageOpsBundle(rescanning, migrating, progress, migRes, msg)
    }

    val uiState: StateFlow<StorageUiState> = combine(
        preferencesRepository.preferencesFlow,
        repository.projects,
        repository.workspaceStorageStatus,
        opsFlow
    ) { prefs, projects, storageStatus, ops ->
        val rawUri = prefs.customSafWorkspaceUri.trim()
        val displayUri = if (rawUri.isNotBlank()) {
            runCatching { fileManager.formatDisplayPath(Uri.parse(rawUri)) }.getOrDefault(rawUri)
        } else {
            ""
        }
        StorageUiState(
            defaultWorkspacePath = storageStatus.workspaceRootPath,
            customSafWorkspaceUri = rawUri,
            customSafDisplayPath = displayUri,
            projects = projects,
            storageStatus = storageStatus,
            isRescanning = ops.rescanning,
            isMigratingLegacy = ops.migrating,
            importProgress = ops.importProgress,
            lastMigrationResult = ops.migrationResult,
            statusMessage = ops.message
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StorageUiState(
            defaultWorkspacePath = repository.workspaceStorageStatus.value.workspaceRootPath,
            storageStatus = repository.workspaceStorageStatus.value
        )
    )

    private data class StorageOpsBundle(
        val rescanning: Boolean,
        val migrating: Boolean,
        val importProgress: CopyProjectProgress?,
        val migrationResult: LegacyMigrationResult?,
        val message: String?
    )

    init {
        refreshStorageStatus()
    }

    fun refreshStorageStatus() {
        viewModelScope.launch {
            repository.refreshWorkspaceStorageStatus()
        }
    }

    fun allFilesAccessIntent(): Intent = fileManager.buildAllFilesAccessIntent()

    fun allFilesAccessFallbackIntent(): Intent = fileManager.buildAllFilesAccessFallbackIntent()

    fun openWorkspaceFolder() {
        val target = uiState.value.storageStatus.workspaceRootPath
        fileManager.openFolderInSystemFiles(target).onFailure { err ->
            statusMessage.value = "Unable to open '$target': ${err.message ?: "no file manager available"}"
        }
    }

    fun rescanProjects() {
        if (isRescanning.value) return
        viewModelScope.launch {
            isRescanning.value = true
            repository.rescanWorkspaceProjects().fold(
                onSuccess = { added ->
                    statusMessage.value = if (added > 0) {
                        "Registered $added new project folder(s) from ${uiState.value.storageStatus.workspaceRootPath}."
                    } else {
                        "Scan complete · all project folders in workspace are already tracked."
                    }
                },
                onFailure = { err ->
                    statusMessage.value = err.message ?: "Re-scan failed."
                }
            )
            isRescanning.value = false
        }
    }

    fun importProjectFromPath(
        sourcePath: String,
        newName: String?,
        skipGitObjects: Boolean,
        onImported: (ProjectEntity) -> Unit = {}
    ) {
        viewModelScope.launch {
            importProgress.value = CopyProjectProgress(0, 0, sourcePath)
            repository.importProjectFromPath(
                sourcePath = sourcePath,
                newName = newName,
                skipGitObjects = skipGitObjects,
                onProgress = { prog -> importProgress.value = prog }
            ).fold(
                onSuccess = { outcome ->
                    importProgress.value = null
                    statusMessage.value = if (outcome.alreadyInWorkspace) {
                        "'${outcome.project.name}' is already in the workspace (${outcome.project.displayPath})."
                    } else {
                        "Imported '${outcome.project.name}' (${outcome.filesCopied} file(s)) to ${outcome.project.displayPath}."
                    }
                    onImported(outcome.project)
                },
                onFailure = { err ->
                    importProgress.value = null
                    statusMessage.value = err.message ?: "Import failed for '$sourcePath'."
                }
            )
        }
    }

    fun migrateLegacyProjects(deleteOriginals: Boolean = false) {
        if (isMigratingLegacy.value) return
        viewModelScope.launch {
            isMigratingLegacy.value = true
            repository.migrateLegacyProjects(deleteOriginals = deleteOriginals).fold(
                onSuccess = { res ->
                    if (deleteOriginals) {
                        lastMigrationResult.value = null
                        preferencesRepository.setLegacyMigrationDismissed(true)
                        statusMessage.value = "Moved ${res.migrated.size} project(s) and deleted old folder."
                    } else {
                        lastMigrationResult.value = res
                        statusMessage.value = "Copied ${res.migrated.size} project(s) to ${uiState.value.storageStatus.workspaceRootPath}."
                    }
                },
                onFailure = { err ->
                    statusMessage.value = err.message ?: "Migration failed."
                }
            )
            isMigratingLegacy.value = false
        }
    }

    fun keepLegacyOriginals() {
        lastMigrationResult.value = null
    }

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
            repository.refreshWorkspaceStorageStatus()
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
