package com.atoncode.app.feature.projects

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.data.repository.AtonRepository
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileReadResult
import com.atoncode.app.domain.model.FileSortOrder
import com.atoncode.app.domain.model.FolderInspectionSummary
import com.atoncode.app.feature.editor.EditorHistoryManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProjectsUiState(
    val allProjects: List<ProjectEntity> = emptyList(),
    val recentProjects: List<ProjectEntity> = emptyList(),
    val filteredProjects: List<ProjectEntity> = emptyList(),
    val sessionCountsByProjectId: Map<String, Int> = emptyMap(),
    val searchQuery: String = "",
    val workspaceRootPath: String = com.atoncode.app.core.files.ProjectPathResolver.DEFAULT_WORKSPACE_ROOT_PATH,
    val isLimitedStorageMode: Boolean = false
)

class ProjectsViewModel(
    private val repository: AtonRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val fileManager: ProjectFileManager
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")

    val uiState: StateFlow<ProjectsUiState> = combine(
        repository.projects,
        repository.sessions,
        searchQuery,
        repository.workspaceStorageStatus
    ) { projects, sessions, query, storageStatus ->
        val sessionCounts = sessions
            .mapNotNull { it.projectId }
            .groupingBy { it }
            .eachCount()
        val filtered = if (query.isBlank()) projects else {
            val q = query.trim().lowercase()
            projects.filter {
                it.name.lowercase().contains(q) ||
                    it.displayPath.lowercase().contains(q) ||
                    it.description.lowercase().contains(q) ||
                    it.templateType.lowercase().contains(q)
            }
        }
        ProjectsUiState(
            allProjects = projects,
            recentProjects = projects.take(5),
            filteredProjects = filtered,
            sessionCountsByProjectId = sessionCounts,
            searchQuery = query,
            workspaceRootPath = storageStatus.workspaceRootPath,
            isLimitedStorageMode = storageStatus.isLimitedStorageMode
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ProjectsUiState(
            workspaceRootPath = repository.workspaceStorageStatus.value.workspaceRootPath,
            isLimitedStorageMode = repository.workspaceStorageStatus.value.isLimitedStorageMode
        )
    )

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun getDefaultWorkspacePath(projectName: String): String {
        val root = repository.workspaceStorageStatus.value.workspaceRootPath.ifBlank {
            fileManager.defaultWorkspacesRoot().absolutePath
        }
        val clean = projectName.trim().ifBlank { "project-name" }
        return com.atoncode.app.core.files.ProjectPathResolver.projectDirForName(clean, root)
    }

    fun validateProjectName(name: String): String? {
        val existing = uiState.value.allProjects.map { it.name }
        return com.atoncode.app.core.files.ProjectWorkspaceManager.validateProjectName(name, existing)
    }

    fun createProject(
        name: String,
        description: String,
        template: com.atoncode.app.core.files.ProjectTemplate = com.atoncode.app.core.files.ProjectTemplate.EMPTY,
        createReadme: Boolean = true,
        customSafUri: Uri? = null,
        onCreated: (ProjectEntity) -> Unit
    ) {
        viewModelScope.launch {
            val project = if (customSafUri != null) {
                val proj = repository.registerSafProject(customSafUri, name, description)
                if (createReadme || template != com.atoncode.app.core.files.ProjectTemplate.EMPTY) {
                    val storage = repository.resolveProjectStorage(proj.id)
                    if (storage != null) {
                        com.atoncode.app.core.files.ProjectWorkspaceManager.scaffoldTemplate(
                            storage = storage,
                            projectName = proj.name,
                            description = description,
                            template = template,
                            createReadme = createReadme
                        )
                        com.atoncode.app.core.files.ProjectWorkspaceManager.ensureAtonMetadataStructure(
                            storage = storage,
                            projectName = proj.name,
                            template = template
                        )
                    }
                }
                proj
            } else {
                repository.createLocalWorkspaceProject(
                    name = name,
                    description = description,
                    template = template,
                    createReadme = createReadme
                )
            }
            onCreated(project)
        }
    }

    fun importProjectFromPath(
        sourcePath: String,
        newName: String?,
        skipGitObjects: Boolean,
        onProgress: (com.atoncode.app.core.files.CopyProjectProgress) -> Unit,
        onImported: (ProjectEntity, Boolean) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            repository.importProjectFromPath(
                sourcePath = sourcePath,
                newName = newName,
                skipGitObjects = skipGitObjects,
                onProgress = onProgress
            ).fold(
                onSuccess = { outcome -> onImported(outcome.project, outcome.alreadyInWorkspace) },
                onFailure = { err -> onError(err.message ?: "Failed to import project from '$sourcePath'.") }
            )
        }
    }

    fun importZipArchive(
        zipUri: Uri,
        customName: String,
        onProgress: (Int) -> Unit,
        onImported: (ProjectEntity) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            val inputStream = fileManager.openInputStream(zipUri)
            if (inputStream == null) {
                onError("Unable to open ZIP file stream.")
                return@launch
            }
            val resolvedName = customName.trim().ifBlank {
                fileManager.resolveDocumentFileName(zipUri)?.removeSuffix(".zip") ?: "ImportedProject"
            }
            runCatching {
                repository.importZipArchiveProject(
                    zipInputStream = inputStream,
                    customName = resolvedName,
                    onProgress = onProgress
                )
            }.fold(
                onSuccess = { onImported(it) },
                onFailure = { onError(it.message ?: "Failed to import ZIP archive.") }
            )
        }
    }

    fun renameProject(projectId: String, name: String, description: String) {
        viewModelScope.launch {
            repository.updateProjectMetadata(projectId, name, description)
        }
    }

    fun removeProject(projectId: String, deleteFiles: Boolean = false) {
        viewModelScope.launch {
            repository.deleteProject(projectId, deleteFiles)
        }
    }

    fun startSessionForProject(project: ProjectEntity, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            repository.touchProject(project.id)
            val prefs = preferencesRepository.preferencesFlow.first()
            val session = repository.createSession(
                title = project.name,
                project = project,
                providerId = prefs.defaultProviderId,
                modelId = prefs.defaultModelId,
                agentMode = AgentMode.BUILD
            )
            onCreated(session.id)
        }
    }

    class Factory(
        private val repository: AtonRepository,
        private val preferencesRepository: UserPreferencesRepository,
        private val fileManager: ProjectFileManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ProjectsViewModel(repository, preferencesRepository, fileManager) as T
        }
    }
}

data class ImportProjectUiState(
    val selectedUri: Uri? = null,
    val inspection: FolderInspectionSummary? = null,
    val name: String = "",
    val description: String = "",
    val isInspecting: Boolean = false,
    val errorMessage: String? = null
)

class ImportProjectViewModel(
    private val repository: AtonRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImportProjectUiState())
    val uiState: StateFlow<ImportProjectUiState> = _uiState.asStateFlow()

    fun onFolderSelected(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(selectedUri = uri, isInspecting = true, errorMessage = null) }
            repository.inspectSafFolder(uri).fold(
                onSuccess = { summary ->
                    _uiState.update {
                        it.copy(
                            inspection = summary,
                            name = summary.folderName,
                            description = if (summary.detectedMarkers.isNotEmpty()) {
                                "Detected: ${summary.detectedMarkers.joinToString(", ")}"
                            } else "",
                            isInspecting = false
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isInspecting = false,
                            errorMessage = err.message ?: "Unable to inspect selected directory"
                        )
                    }
                }
            )
        }
    }

    fun updateName(name: String) = _uiState.update { it.copy(name = name) }
    fun updateDescription(desc: String) = _uiState.update { it.copy(description = desc) }

    fun confirmImport(onImported: (String) -> Unit) {
        val uri = _uiState.value.selectedUri ?: return
        viewModelScope.launch {
            val project = repository.registerSafProject(
                treeUri = uri,
                customName = _uiState.value.name,
                description = _uiState.value.description
            )
            onImported(project.id)
        }
    }

    class Factory(private val repository: AtonRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ImportProjectViewModel(repository) as T
        }
    }
}

data class ProjectInfoUiState(
    val project: ProjectEntity? = null,
    val hasPermission: Boolean = false
)

class ProjectInfoViewModel(
    private val projectId: String,
    private val repository: AtonRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    val uiState: StateFlow<ProjectInfoUiState> = repository.observeProject(projectId)
        .combine(MutableStateFlow(0)) { project, _ ->
            ProjectInfoUiState(
                project = project,
                hasPermission = project?.let { repository.hasProjectPermission(it.treeUri) } ?: false
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ProjectInfoUiState()
        )

    fun updateMetadata(name: String, description: String) {
        viewModelScope.launch {
            repository.updateProjectMetadata(projectId, name, description)
        }
    }

    fun regrantAccess(newUri: Uri) {
        viewModelScope.launch {
            repository.regrantProjectUri(projectId, newUri)
        }
    }

    fun deleteProject(onDeleted: () -> Unit) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
            onDeleted()
        }
    }

    fun startSession(onCreated: (String) -> Unit) {
        val project = uiState.value.project ?: return
        viewModelScope.launch {
            repository.touchProject(project.id)
            val prefs = preferencesRepository.preferencesFlow.first()
            val session = repository.createSession(
                title = project.name,
                project = project,
                providerId = prefs.defaultProviderId,
                modelId = prefs.defaultModelId,
                agentMode = AgentMode.BUILD
            )
            onCreated(session.id)
        }
    }

    class Factory(
        private val projectId: String,
        private val repository: AtonRepository,
        private val preferencesRepository: UserPreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ProjectInfoViewModel(projectId, repository, preferencesRepository) as T
        }
    }
}

data class ProjectBrowserUiState(
    val activeProjectId: String = "",
    val project: ProjectEntity? = null,
    val allProjects: List<ProjectEntity> = emptyList(),
    val currentPath: String = "",
    val entries: List<FileNode> = emptyList(),
    val searchResults: List<FileNode> = emptyList(),
    val isSearchMode: Boolean = false,
    val searchQuery: String = "",
    val sortOrder: FileSortOrder = FileSortOrder.NAME_ASC,
    val isLoading: Boolean = true,
    val isPermissionRevoked: Boolean = false,
    val errorMessage: String? = null,
    val openFileReadResult: FileReadResult? = null,
    val isEditMode: Boolean = false,
    val editorContent: String = "",
    val isEditingModified: Boolean = false,
    val statusMessage: String? = null,
    val projectSessions: List<com.atoncode.app.core.database.SessionEntity> = emptyList(),
    val totalIndexedCount: Int = 0,
    val totalSizeBytes: Long = 0L,
    val gitBranch: String? = null,
    val hasMoreFiles: Boolean = false,
    val indexLimit: Int = com.atoncode.app.core.files.ProjectWorkspaceManager.DEFAULT_INDEX_LIMIT,
    val selectedTab: Int = 0
)

class ProjectBrowserViewModel(
    initialProjectId: String,
    private val repository: AtonRepository,
    private val fileManager: ProjectFileManager,
    private val preferencesRepository: UserPreferencesRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProjectBrowserUiState(activeProjectId = initialProjectId))
    val uiState: StateFlow<ProjectBrowserUiState> = _uiState.asStateFlow()

    val historyManager = EditorHistoryManager("")

    init {
        viewModelScope.launch {
            repository.projects.collect { list ->
                _uiState.update { it.copy(allProjects = list) }
            }
        }
        observeSessions(initialProjectId)
        loadProjectAndDirectory(initialProjectId, "")
        indexProject(initialProjectId)
    }

    private fun observeSessions(projectId: String) {
        viewModelScope.launch {
            repository.observeSessionsForProject(projectId).collect { sessions ->
                _uiState.update { it.copy(projectSessions = sessions) }
            }
        }
    }

    fun selectTab(tab: Int) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun switchProject(newProjectId: String) {
        if (newProjectId == _uiState.value.activeProjectId) return
        _uiState.update {
            it.copy(
                activeProjectId = newProjectId,
                openFileReadResult = null,
                isEditMode = false,
                isEditingModified = false,
                searchQuery = "",
                isSearchMode = false,
                selectedTab = 0
            )
        }
        observeSessions(newProjectId)
        loadProjectAndDirectory(newProjectId, "")
        indexProject(newProjectId)
    }

    private fun indexProject(
        projectId: String,
        limit: Int = _uiState.value.indexLimit
    ) {
        viewModelScope.launch {
            val summary = repository.indexProjectStats(projectId, limit = limit)
            if (summary != null) {
                _uiState.update {
                    it.copy(
                        totalIndexedCount = summary.totalIndexedCount,
                        totalSizeBytes = summary.totalSizeBytes,
                        gitBranch = summary.gitBranch,
                        hasMoreFiles = summary.hasMore,
                        indexLimit = limit
                    )
                }
            }
        }
    }

    fun loadMoreFiles() {
        val nextLimit = _uiState.value.indexLimit + com.atoncode.app.core.files.ProjectWorkspaceManager.DEFAULT_INDEX_LIMIT
        indexProject(_uiState.value.activeProjectId, limit = nextLimit)
    }

    fun regrantPermission(newUri: Uri) {
        val projectId = _uiState.value.activeProjectId
        viewModelScope.launch {
            repository.regrantProjectUri(projectId, newUri)
            val refreshed = repository.getProject(projectId)
            _uiState.update { it.copy(project = refreshed, isPermissionRevoked = false) }
            loadProjectAndDirectory(projectId, _uiState.value.currentPath)
            indexProject(projectId)
        }
    }

    private fun loadProjectAndDirectory(projectId: String, relativePath: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, isPermissionRevoked = false) }
            val project = repository.getProject(projectId)
            if (project == null) {
                _uiState.update { it.copy(isLoading = false, errorMessage = "Project not found.") }
                return@launch
            }
            val storage = repository.resolveProjectStorage(projectId)
            if (storage == null) {
                val isSaf = project.treeUri.isNotBlank()
                _uiState.update {
                    it.copy(
                        project = project,
                        isLoading = false,
                        isPermissionRevoked = isSaf,
                        errorMessage = if (isSaf) {
                            "Storage access for '${project.name}' was revoked or the folder was moved."
                        } else {
                            "Workspace folder '${project.displayPath}' cannot be found or read."
                        }
                    )
                }
                return@launch
            }
            repository.touchProject(project.id)
            storage.listFiles(relativePath, _uiState.value.sortOrder).fold(
                onSuccess = { nodes ->
                    _uiState.update {
                        it.copy(
                            project = project,
                            currentPath = relativePath,
                            entries = nodes,
                            isLoading = false,
                            errorMessage = null,
                            isPermissionRevoked = false
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            project = project,
                            isLoading = false,
                            errorMessage = err.message ?: "Unable to read directory"
                        )
                    }
                }
            )
        }
    }

    fun refresh() {
        loadProjectAndDirectory(_uiState.value.activeProjectId, _uiState.value.currentPath)
        indexProject(_uiState.value.activeProjectId)
    }

    fun changeSortOrder(sortOrder: FileSortOrder) {
        _uiState.update { it.copy(sortOrder = sortOrder) }
        refresh()
    }

    fun navigateToDirectory(relativePath: String) {
        _uiState.update { it.copy(isSearchMode = false, searchQuery = "") }
        loadProjectAndDirectory(_uiState.value.activeProjectId, relativePath)
    }

    fun navigateUp(): Boolean {
        val cur = _uiState.value.currentPath
        if (cur.isEmpty()) return false
        val parent = cur.substringBeforeLast('/', "")
        loadProjectAndDirectory(_uiState.value.activeProjectId, parent)
        return true
    }

    fun setSearchMode(enabled: Boolean) {
        _uiState.update {
            it.copy(
                isSearchMode = enabled,
                searchQuery = if (enabled) it.searchQuery else "",
                searchResults = if (enabled) it.searchResults else emptyList()
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        val projectId = _uiState.value.activeProjectId
        if (query.trim().length < 2) {
            _uiState.update { it.copy(searchResults = emptyList()) }
            return
        }
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(projectId) ?: return@launch
            storage.searchFiles(query).onSuccess { matches ->
                _uiState.update { it.copy(searchResults = matches) }
            }
        }
    }

    fun openFile(node: FileNode) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, statusMessage = null) }
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId)
            if (storage == null) {
                _uiState.update { it.copy(isLoading = false, statusMessage = "Storage unavailable") }
                return@launch
            }
            storage.readFile(node.relativePath).fold(
                onSuccess = { result ->
                    historyManager.reset(result.content)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            openFileReadResult = result,
                            isEditMode = false,
                            editorContent = result.content,
                            isEditingModified = false
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            statusMessage = err.message ?: "Unable to read file"
                        )
                    }
                }
            )
        }
    }

    fun enterEditMode() {
        val current = _uiState.value.openFileReadResult ?: return
        if (current.isBinary || current.isTooLarge) return
        historyManager.reset(_uiState.value.editorContent)
        _uiState.update { it.copy(isEditMode = true) }
    }

    fun updateEditorContent(newText: String) {
        val original = _uiState.value.openFileReadResult?.content.orEmpty()
        _uiState.update {
            it.copy(
                editorContent = newText,
                isEditingModified = newText != original
            )
        }
    }

    fun saveOpenFile(closeAfterSave: Boolean = false) {
        val readResult = _uiState.value.openFileReadResult ?: return
        val file = readResult.node
        val rawContent = _uiState.value.editorContent
        val contentToWrite = if (readResult.usesCrLf) rawContent.replace("\n", "\r\n") else rawContent

        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId)
            if (storage == null) {
                _uiState.update { it.copy(statusMessage = "Storage unavailable") }
                return@launch
            }
            storage.writeFile(file.relativePath, contentToWrite).fold(
                onSuccess = {
                    val updatedResult = readResult.copy(content = rawContent)
                    _uiState.update {
                        it.copy(
                            openFileReadResult = if (closeAfterSave) null else updatedResult,
                            isEditMode = if (closeAfterSave) false else it.isEditMode,
                            editorContent = if (closeAfterSave) "" else it.editorContent,
                            isEditingModified = false,
                            statusMessage = "Saved ${file.name}"
                        )
                    }
                    refresh()
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(statusMessage = err.message ?: "Failed to save file")
                    }
                }
            )
        }
    }

    fun closeOpenFile() {
        _uiState.update {
            it.copy(
                openFileReadResult = null,
                isEditMode = false,
                editorContent = "",
                isEditingModified = false
            )
        }
    }

    fun createFile(name: String) {
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId)
            if (storage == null) {
                _uiState.update { it.copy(statusMessage = "Storage unavailable") }
                return@launch
            }
            val path = if (_uiState.value.currentPath.isEmpty()) name else "${_uiState.value.currentPath}/$name"
            storage.createFile(path, "").fold(
                onSuccess = { created ->
                    _uiState.update { it.copy(statusMessage = "Created ${created.name}") }
                    refresh()
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusMessage = err.message ?: "Failed to create file") }
                }
            )
        }
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId)
            if (storage == null) {
                _uiState.update { it.copy(statusMessage = "Storage unavailable") }
                return@launch
            }
            val path = if (_uiState.value.currentPath.isEmpty()) name else "${_uiState.value.currentPath}/$name"
            storage.createDirectory(path).fold(
                onSuccess = { created ->
                    _uiState.update { it.copy(statusMessage = "Created folder ${created.name}") }
                    refresh()
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusMessage = err.message ?: "Failed to create folder") }
                }
            )
        }
    }

    fun renameNode(node: FileNode, newName: String) {
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId)
            if (storage == null) {
                _uiState.update { it.copy(statusMessage = "Storage unavailable") }
                return@launch
            }
            storage.renameFile(node.relativePath, newName).fold(
                onSuccess = {
                    _uiState.update { it.copy(statusMessage = "Renamed to $newName") }
                    refresh()
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusMessage = err.message ?: "Rename failed") }
                }
            )
        }
    }

    fun deleteNode(node: FileNode) {
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId)
            if (storage == null) {
                _uiState.update { it.copy(statusMessage = "Storage unavailable") }
                return@launch
            }
            storage.deleteFile(node.relativePath).fold(
                onSuccess = {
                    _uiState.update { it.copy(statusMessage = "Deleted ${node.name}") }
                    refresh()
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusMessage = err.message ?: "Delete failed") }
                }
            )
        }
    }

    fun startNewSession(onCreated: (String) -> Unit) {
        val proj = _uiState.value.project ?: return
        viewModelScope.launch {
            repository.touchProject(proj.id)
            val prefs = preferencesRepository?.preferencesFlow?.first()
            val providerId = prefs?.defaultProviderId?.ifBlank { "anthropic" } ?: "anthropic"
            val modelId = prefs?.defaultModelId.orEmpty()
            val session = repository.createSession(
                title = proj.name,
                project = proj,
                providerId = providerId,
                modelId = modelId,
                agentMode = AgentMode.BUILD
            )
            onCreated(session.id)
        }
    }

    fun exportProjectZip(outputStream: java.io.OutputStream, onFinished: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            val res = repository.exportProjectZip(_uiState.value.activeProjectId, outputStream)
            onFinished(res)
        }
    }

    fun deleteProject(deleteFiles: Boolean, onDeleted: () -> Unit) {
        viewModelScope.launch {
            repository.deleteProject(_uiState.value.activeProjectId, deleteFiles)
            onDeleted()
        }
    }

    fun prepareShareFile(node: FileNode, onReady: (android.content.Intent) -> Unit) {
        if (node.isDirectory) return
        val proj = _uiState.value.project ?: return
        viewModelScope.launch {
            runCatching {
                val safeSegments = com.atoncode.app.core.files.PathSanitizer.sanitizeRelativePath(node.relativePath)
                    ?: error("Invalid file path")
                val localRoot = proj.displayPath
                    .takeIf { it.isNotBlank() && proj.treeUri.isBlank() }
                    ?.let { com.atoncode.app.core.files.ProjectPathResolver.resolveAbsolutePath(it) ?: it }
                val shareUri = if (localRoot != null) {
                    val file = java.io.File(localRoot, safeSegments.joinToString("/"))
                    require(file.exists() && file.isFile) { "File not found on disk" }
                    fileManager.getShareableUriForLocalFile(file)
                } else {
                    val uri = runCatching { android.net.Uri.parse(node.uriString) }.getOrNull()
                    if (uri != null && uri.scheme == "content") {
                        uri
                    } else {
                        val storage = repository.resolveProjectStorage(proj.id) ?: error("Storage unavailable")
                        val read = storage.readFile(node.relativePath).getOrThrow()
                        val cacheDir = java.io.File(fileManager.getAppCacheDir(), "shared_files").apply { mkdirs() }
                        val tempFile = java.io.File(cacheDir, node.name.ifBlank { "shared.txt" })
                        tempFile.writeText(read.content)
                        fileManager.getShareableUriForLocalFile(tempFile)
                    }
                }
                val mime = java.net.URLConnection.guessContentTypeFromName(node.name) ?: "text/plain"
                android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(android.content.Intent.EXTRA_STREAM, shareUri)
                    putExtra(android.content.Intent.EXTRA_SUBJECT, node.name)
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }.onSuccess { intent ->
                onReady(intent)
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: "Unable to share file") }
            }
        }
    }

    fun reportStatus(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    class Factory(
        private val projectId: String,
        private val repository: AtonRepository,
        private val fileManager: ProjectFileManager,
        private val preferencesRepository: UserPreferencesRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ProjectBrowserViewModel(projectId, repository, fileManager, preferencesRepository) as T
        }
    }
}
