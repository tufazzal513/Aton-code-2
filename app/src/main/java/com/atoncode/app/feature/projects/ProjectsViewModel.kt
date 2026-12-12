package com.atoncode.app.feature.projects

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.atoncode.app.core.agent.DiffEngine
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.files.ConflictResolution
import com.atoncode.app.core.files.EntryPropertiesSummary
import com.atoncode.app.core.files.FileOpProgress
import com.atoncode.app.core.files.GitFileStatus
import com.atoncode.app.core.files.GitLightInspector
import com.atoncode.app.core.files.IdeRunConfig
import com.atoncode.app.core.files.IdeRunConfigManager
import com.atoncode.app.core.files.IdeRunLogLine
import com.atoncode.app.core.files.IdeRunTargetType
import com.atoncode.app.core.files.NewFileTemplate
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.files.ProjectFileOpsEngine
import com.atoncode.app.core.files.ProjectSearchEngine
import com.atoncode.app.core.files.ProjectSearchFileResult
import com.atoncode.app.core.files.ProjectStorageOperations
import com.atoncode.app.core.files.ProjectTreeEngine
import com.atoncode.app.core.files.ShellQuoting
import com.atoncode.app.core.files.TreeNodeRow
import com.atoncode.app.core.files.UndoableFileAction
import com.atoncode.app.core.github.GitHubWorkspaceSyncStatus
import com.atoncode.app.core.terminal.TerminalApprovalDecision
import com.atoncode.app.core.terminal.TerminalApprovalRequest
import com.atoncode.app.core.terminal.TerminalEvent
import com.atoncode.app.core.terminal.TerminalSessionSnapshot
import com.atoncode.app.data.preferences.PersistedEditorTab
import com.atoncode.app.data.preferences.PersistedProjectTabsState
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.data.repository.AtonRepository
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.EditorAutosaveMode
import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileReadResult
import com.atoncode.app.domain.model.FileSizeMode
import com.atoncode.app.domain.model.FileSortOrder
import com.atoncode.app.domain.model.FolderInspectionSummary
import com.atoncode.app.domain.model.LineEnding
import com.atoncode.app.domain.model.ProjectTreeViewMode
import com.atoncode.app.feature.editor.CodeOutlineParser
import com.atoncode.app.feature.editor.EditorHistoryManager
import com.atoncode.app.feature.editor.EditorRecoveryStore
import com.atoncode.app.feature.editor.EditorTabManager
import com.atoncode.app.feature.editor.EditorTabState
import com.atoncode.app.feature.editor.LocalHistoryManager
import com.atoncode.app.feature.editor.LocalHistorySnapshot
import com.atoncode.app.feature.editor.OutlineSymbol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val gitStatuses: Map<String, GitFileStatus> = emptyMap(),
    val hasMoreFiles: Boolean = false,
    val indexLimit: Int = com.atoncode.app.core.files.ProjectWorkspaceManager.DEFAULT_INDEX_LIMIT,
    val selectedTab: Int = 0,
    // Stage 1: Project tool window (tree view)
    val treeRows: List<TreeNodeRow> = emptyList(),
    val allProjectFiles: List<FileNode> = emptyList(),
    val folderChildCounts: Map<String, Int> = emptyMap(),
    val expandedFolders: Set<String> = emptySet(),
    val loadingFolders: Set<String> = emptySet(),
    val treeViewMode: ProjectTreeViewMode = ProjectTreeViewMode.PROJECT,
    val showHiddenFiles: Boolean = false,
    val showTreeDetails: Boolean = true,
    val isRefreshingTree: Boolean = false,
    val recentFiles: List<FileNode> = emptyList(),
    val changedFiles: List<FileNode> = emptyList(),
    val scrollToTreeTarget: Pair<String, Int>? = null,
    val treePaneWidthDp: Float = 280f,
    val isTreeRootExpanded: Boolean = true,
    // Stage 2: File operations, clipboard, multi-select, batch progress, undo
    val clipboardPaths: List<String> = emptyList(),
    val clipboardIsCut: Boolean = false,
    val selectedPaths: Set<String> = emptySet(),
    val isMultiSelectMode: Boolean = false,
    val pendingConflictDestName: String? = null,
    val batchProgressTitle: String? = null,
    val batchProgress: FileOpProgress? = null,
    val pendingUndoAction: UndoableFileAction? = null,
    val availableMoveFolders: List<String> = emptyList(),
    val propertiesSummary: EntryPropertiesSummary? = null,
    val folderItemCountsForDelete: Map<String, Pair<Int, Int>> = emptyMap(),
    // Stage 3: Editor tabs, preferences, external conflict & diff
    val openTabs: List<EditorTabState> = emptyList(),
    val activeTabPath: String? = null,
    val pendingCloseTabPaths: List<String> = emptyList(),
    val diffDialogData: Triple<String, String?, String?>? = null,
    val editorFontSizeSp: Int = 13,
    val editorTabSize: Int = 4,
    val editorInsertSpaces: Boolean = true,
    val editorWordWrap: Boolean = false,
    val editorShowLineNumbers: Boolean = true,
    val editorAutosaveMode: EditorAutosaveMode = EditorAutosaveMode.OFF,
    val editorAutoCloseBrackets: Boolean = true,
    val editorShowWhitespace: Boolean = false,
    val editorFoldArrows: Boolean = true,
    val editorColorScheme: com.atoncode.app.domain.model.EditorColorScheme = com.atoncode.app.domain.model.EditorColorScheme.AUTO,
    val ideBottomPanelTab: String = "",
    val ideBottomPanelHeightDp: Float = 260f,
    // Stage 4: Toolbox, Search Everywhere, Find/Replace in files, Outline, Local History
    val requestedLineJump: Pair<Int, Int>? = null,
    val searchEverywhereQuery: String = "",
    val searchEverywhereResults: List<FileNode> = emptyList(),
    val searchEverywhereTextResults: List<ProjectSearchFileResult> = emptyList(),
    val searchEverywhereSearchingText: Boolean = false,
    val searchEverywhereIncludeIgnored: Boolean = false,
    val findInFilesQuery: String = "",
    val findInFilesReplaceText: String = "",
    val findInFilesFilter: String = "",
    val findInFilesScope: FindInFilesScope = FindInFilesScope.PROJECT,
    val findInFilesDirectory: String = "",
    val findInFilesMatchCase: Boolean = false,
    val findInFilesWholeWord: Boolean = false,
    val findInFilesRegex: Boolean = false,
    val findInFilesScanning: Boolean = false,
    val findInFilesScannedCount: Int = 0,
    val findInFilesResults: List<ProjectSearchFileResult> = emptyList(),
    val findInFilesSkippedIgnoredCount: Int = 0,
    val findInFilesError: String? = null,
    val localHistorySnapshots: List<LocalHistorySnapshot> = emptyList(),
    // Phase 4: Run configs, embedded Terminal, Project-wide Problems, Interactive Git
    val runConfigs: List<IdeRunConfig> = emptyList(),
    val selectedRunConfigId: String? = null,
    val runOutputLines: List<IdeRunLogLine> = emptyList(),
    val isRunActive: Boolean = false,
    val runStartedAtMs: Long? = null,
    val runExitCode: Int? = null,
    val runDurationMs: Long? = null,
    val ideTerminalSessionId: String? = null,
    val ideTerminalSnapshot: TerminalSessionSnapshot? = null,
    val ideTerminalCommandInput: String = "",
    val ideTerminalStdinInput: String = "",
    val pendingTerminalApproval: TerminalApprovalRequest? = null,
    val projectDiagnostics: List<ProjectDiagnosticItem> = emptyList(),
    val projectDiagnosticsScannedFiles: Int = 0,
    val projectDiagnosticsScanning: Boolean = false,
    val isGitRepo: Boolean = false,
    val hasPosixGitBinary: Boolean = false,
    val gitHubSyncStatus: GitHubWorkspaceSyncStatus? = null,
    val isGitActionBusy: Boolean = false,
    val gitCommitMessageDraft: String = ""
) {
    val activeTab: EditorTabState?
        get() = openTabs.firstOrNull { it.relativePath == activeTabPath } ?: openTabs.lastOrNull()

    val selectedRunConfig: IdeRunConfig?
        get() = runConfigs.firstOrNull { it.id == selectedRunConfigId } ?: runConfigs.firstOrNull()
}

class ProjectBrowserViewModel(
    initialProjectId: String,
    private val repository: AtonRepository,
    private val fileManager: ProjectFileManager,
    private val preferencesRepository: UserPreferencesRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProjectBrowserUiState(activeProjectId = initialProjectId))
    val uiState: StateFlow<ProjectBrowserUiState> = _uiState.asStateFlow()

    val historyManager = EditorHistoryManager("")
    private val tabHistoryManagers = mutableMapOf<String, EditorHistoryManager>()

    private val treeChildrenCache = mutableMapOf<String, List<FileNode>>()
    private val folderCaps = mutableMapOf<String, Int>()
    private val indexedFilesCache = mutableListOf<FileNode>()
    private val recentlyOpenedPaths = ArrayDeque<String>()
    private var lastObservedRootModifiedMs: Long = 0L
    private var scrollNonce: Int = 0
    private var lineJumpNonce: Int = 0
    private var activeBatchJob: Job? = null
    private var undoExpiryJob: Job? = null
    private var autosaveJob: Job? = null
    private var tabPersistJob: Job? = null
    private var recoverySaveJob: Job? = null
    private var findInFilesJob: Job? = null
    private var searchEverywhereTextJob: Job? = null
    private var terminalSnapshotJob: Job? = null
    private var runExecutionJob: Job? = null
    private var projectProblemsJob: Job? = null
    private var terminalHistoryCursor: Int = -1
    private var runTerminalSessionId: String? = null
    private var pendingTerminalApprovalDeferred: CompletableDeferred<TerminalApprovalDecision>? = null
    private var pendingConflictDeferred: CompletableDeferred<Pair<ConflictResolution, Boolean>>? = null
    private var pendingNavigationOpenTarget: Pair<String, Int?>? = null

    private val localHistoryManager: LocalHistoryManager by lazy {
        LocalHistoryManager(java.io.File(fileManager.getAppCacheDir(), "local_history"))
    }

    private val recoveryStore: EditorRecoveryStore by lazy {
        EditorRecoveryStore(java.io.File(fileManager.getAppCacheDir(), "editor_recovery"))
    }

    fun historyManagerFor(relativePath: String?): EditorHistoryManager {
        if (relativePath == null) return historyManager
        return tabHistoryManagers.getOrPut(relativePath) {
            val tabContent = _uiState.value.openTabs.firstOrNull { it.relativePath == relativePath }?.content.orEmpty()
            EditorHistoryManager(tabContent)
        }
    }

    private fun trashRootDir(): java.io.File =
        java.io.File(fileManager.getAppCacheDir(), ".aton_trash").apply { mkdirs() }

    init {
        viewModelScope.launch {
            repository.projects.collect { list ->
                _uiState.update { it.copy(allProjects = list) }
            }
        }
        viewModelScope.launch {
            preferencesRepository?.preferencesFlow?.collect { prefs ->
                _uiState.update {
                    it.copy(
                        editorFontSizeSp = prefs.editorFontSizeSp,
                        editorTabSize = prefs.editorTabSize,
                        editorInsertSpaces = prefs.editorInsertSpaces,
                        editorWordWrap = prefs.editorWordWrap,
                        editorShowLineNumbers = prefs.editorShowLineNumbers,
                        editorAutosaveMode = prefs.editorAutosaveMode,
                        editorAutoCloseBrackets = prefs.editorAutoCloseBrackets,
                        editorShowWhitespace = prefs.editorShowWhitespace,
                        editorFoldArrows = prefs.editorFoldArrows,
                        editorColorScheme = prefs.editorColorScheme,
                        treePaneWidthDp = prefs.projectTreePaneWidthDp
                    )
                }
            }
        }
        viewModelScope.launch {
            val prefs = preferencesRepository?.preferencesFlow?.first()
            if (prefs != null) {
                val savedExpanded = prefs.projectTreeExpandedByProject[initialProjectId].orEmpty().toSet()
                _uiState.update {
                    it.copy(
                        showHiddenFiles = prefs.projectTreeShowHidden,
                        showTreeDetails = prefs.projectTreeShowDetails,
                        treePaneWidthDp = prefs.projectTreePaneWidthDp,
                        expandedFolders = savedExpanded,
                        ideBottomPanelTab = prefs.ideBottomPanelTab,
                        ideBottomPanelHeightDp = prefs.ideBottomPanelHeightDp
                    )
                }
            }
            loadProjectAndTree(initialProjectId)
            restoreSavedTabs(initialProjectId, prefs?.projectEditorTabsByProject?.get(initialProjectId))
            pendingNavigationOpenTarget?.let { (relPath, lineNumber) ->
                pendingNavigationOpenTarget = null
                openFileAtLine(relPath, lineNumber ?: 1)
            }
        }
        viewModelScope.launch {
            repository.agentRunManager.workspaceMutationEvents.collect { evt ->
                val curId = _uiState.value.activeProjectId
                if (evt.projectId == null || evt.projectId == curId) {
                    refreshTreeOnly(showSpinner = false)
                    checkOpenTabsForExternalChanges(triggeredByAtonTool = evt.toolName)
                }
            }
        }
        observeSessions(initialProjectId)
        indexProject(initialProjectId)
        initializeIdeTerminalSession(initialProjectId)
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
        autosaveJob?.cancel()
        tabPersistJob?.cancel()
        recoverySaveJob?.cancel()
        terminalSnapshotJob?.cancel()
        runExecutionJob?.cancel()
        projectProblemsJob?.cancel()
        runTerminalSessionId?.let { repository.terminalEngine.stopProcess(it) }
        runTerminalSessionId = null
        terminalHistoryCursor = -1
        treeChildrenCache.clear()
        folderCaps.clear()
        indexedFilesCache.clear()
        recentlyOpenedPaths.clear()
        tabHistoryManagers.clear()
        lastObservedRootModifiedMs = 0L
        viewModelScope.launch {
            val prefs = preferencesRepository?.preferencesFlow?.first()
            val savedExpanded = prefs?.projectTreeExpandedByProject?.get(newProjectId).orEmpty().toSet()
            _uiState.update {
                it.copy(
                    activeProjectId = newProjectId,
                    openFileReadResult = null,
                    openTabs = emptyList(),
                    activeTabPath = null,
                    isEditMode = false,
                    editorContent = "",
                    isEditingModified = false,
                    searchQuery = "",
                    isSearchMode = false,
                    selectedTab = 0,
                    expandedFolders = savedExpanded,
                    treeRows = emptyList(),
                    runConfigs = emptyList(),
                    selectedRunConfigId = null,
                    runOutputLines = emptyList(),
                    isRunActive = false,
                    runExitCode = null,
                    runDurationMs = null,
                    projectDiagnostics = emptyList(),
                    projectDiagnosticsScannedFiles = 0,
                    gitStatuses = emptyMap(),
                    changedFiles = emptyList(),
                    isGitRepo = false,
                    gitHubSyncStatus = null,
                    gitCommitMessageDraft = ""
                )
            }
            observeSessions(newProjectId)
            loadProjectAndTree(newProjectId)
            restoreSavedTabs(newProjectId, prefs?.projectEditorTabsByProject?.get(newProjectId))
            indexProject(newProjectId)
            initializeIdeTerminalSession(newProjectId)
        }
    }

    private fun indexProject(
        projectId: String,
        limit: Int = _uiState.value.indexLimit
    ) {
        viewModelScope.launch {
            val summary = repository.indexProjectStats(projectId, limit = limit)
            if (summary != null) {
                indexedFilesCache.clear()
                indexedFilesCache.addAll(summary.previewFiles)
                val knownFiles = (indexedFilesCache + treeChildrenCache.values.flatten()).distinctBy { it.relativePath }
                val localRoot = resolveLocalProjectRootDir(_uiState.value.project ?: repository.getProject(projectId))
                val gitSnapshot = GitLightInspector.inspectLocalRepo(
                    projectRoot = localRoot,
                    knownFiles = knownFiles
                )
                val storage = repository.resolveProjectStorage(projectId)
                val loadedRunConfigs = IdeRunConfigManager.loadProjectRunConfigs(
                    storage = storage,
                    knownFiles = knownFiles,
                    activeFilePath = _uiState.value.activeTabPath
                )
                val syncStatus = if (storage != null) {
                    repository.gitHubRepository.commitManager.inspectWorkspaceSyncStatus(storage).getOrNull()
                        ?.takeIf { it.isSynced }
                } else null
                _uiState.update {
                    val statuses = gitSnapshot.fileStatuses
                    val nextSelectedRunId = if (loadedRunConfigs.any { cfg -> cfg.id == it.selectedRunConfigId }) {
                        it.selectedRunConfigId
                    } else {
                        loadedRunConfigs.firstOrNull()?.id
                    }
                    it.copy(
                        totalIndexedCount = summary.totalIndexedCount,
                        totalSizeBytes = summary.totalSizeBytes,
                        gitBranch = gitSnapshot.branch ?: summary.gitBranch,
                        gitStatuses = statuses,
                        isGitRepo = gitSnapshot.isGitRepo,
                        gitHubSyncStatus = syncStatus,
                        hasMoreFiles = summary.hasMore,
                        indexLimit = limit,
                        allProjectFiles = buildFlatFilesList(it.showHiddenFiles, it.sortOrder),
                        folderChildCounts = buildFolderChildCounts(it.showHiddenFiles),
                        recentFiles = buildRecentFiles(it.showHiddenFiles),
                        changedFiles = buildChangedFiles(statuses),
                        runConfigs = loadedRunConfigs,
                        selectedRunConfigId = nextSelectedRunId
                    )
                }
                scanProjectProblems()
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
            loadProjectAndTree(projectId)
            indexProject(projectId)
        }
    }

    private suspend fun loadProjectAndTree(projectId: String) {
        _uiState.update { it.copy(isLoading = true, errorMessage = null, isPermissionRevoked = false) }
        val project = repository.getProject(projectId)
        if (project == null) {
            _uiState.update { it.copy(isLoading = false, errorMessage = "Project not found.") }
            return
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
            return
        }
        repository.touchProject(project.id)
        lastObservedRootModifiedMs = readLocalRootModified(project)

        val currentState = _uiState.value
        val sort = currentState.sortOrder
        val rootResult = withContext(Dispatchers.IO) { storage.listFiles("", sort) }
        rootResult.fold(
            onSuccess = { rootNodes ->
                treeChildrenCache[""] = rootNodes
                // Hydrate any persisted expanded folders
                val expanded = currentState.expandedFolders.toMutableSet()
                val validExpanded = mutableSetOf<String>()
                for (folder in expanded.sortedBy { it.count { c -> c == '/' } }) {
                    val res = withContext(Dispatchers.IO) { storage.listFiles(folder, sort) }
                    if (res.isSuccess) {
                        treeChildrenCache[folder] = res.getOrDefault(emptyList())
                        validExpanded.add(folder)
                    }
                }
                val rows = rebuildTreeRows(
                    expandedFolders = validExpanded,
                    loadingFolders = emptySet(),
                    sortOrder = sort,
                    showHidden = currentState.showHiddenFiles
                )
                _uiState.update {
                    it.copy(
                        project = project,
                        currentPath = currentState.currentPath,
                        entries = treeChildrenCache[currentState.currentPath].orEmpty(),
                        expandedFolders = validExpanded,
                        treeRows = rows,
                        allProjectFiles = buildFlatFilesList(currentState.showHiddenFiles, sort),
                        folderChildCounts = buildFolderChildCounts(currentState.showHiddenFiles),
                        recentFiles = buildRecentFiles(currentState.showHiddenFiles),
                        isLoading = false,
                        isRefreshingTree = false,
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
                        isRefreshingTree = false,
                        errorMessage = err.message ?: "Unable to read directory"
                    )
                }
            }
        )
    }

    private fun resolveLocalProjectRootDir(project: ProjectEntity?): java.io.File? {
        if (project == null || project.treeUri.isNotBlank() || project.displayPath.isBlank()) return null
        val resolved = com.atoncode.app.core.files.ProjectPathResolver.resolveAbsolutePath(project.displayPath) ?: return null
        return java.io.File(resolved).takeIf { it.exists() && it.isDirectory }
    }

    private fun readLocalRootModified(project: ProjectEntity): Long {
        val rootDir = resolveLocalProjectRootDir(project) ?: return 0L
        var latest = runCatching { rootDir.lastModified() }.getOrDefault(0L)
        for (folder in _uiState.value.expandedFolders) {
            val child = java.io.File(rootDir, folder)
            val m = runCatching { child.lastModified() }.getOrDefault(0L)
            if (m > latest) latest = m
        }
        return latest
    }

    fun onLifecycleResume() {
        val project = _uiState.value.project ?: return
        viewModelScope.launch {
            if (project.treeUri.isBlank() && project.displayPath.isNotBlank()) {
                val mod = withContext(Dispatchers.IO) { readLocalRootModified(project) }
                if (mod != lastObservedRootModifiedMs || treeChildrenCache.isEmpty()) {
                    lastObservedRootModifiedMs = mod
                    refreshTreeOnly(showSpinner = false)
                } else {
                    refreshGitStatusesOnly()
                }
            } else {
                refreshTreeOnly(showSpinner = false)
            }
            checkOpenTabsForExternalChanges(triggeredByAtonTool = null)
        }
    }

    fun onLifecyclePause() {
        val projectId = _uiState.value.activeProjectId
        val dirtyTabs = _uiState.value.openTabs.filter { it.isModified && !it.isReadOnlyLocked }
        if (projectId.isNotBlank()) {
            viewModelScope.launch {
                persistTabsNow(projectId)
                dirtyTabs.forEach { tab ->
                    recoveryStore.saveDraft(projectId, tab.relativePath, tab.content, tab.cursorIndex)
                }
            }
        }
        if (_uiState.value.editorAutosaveMode == EditorAutosaveMode.ON_PAUSE) {
            saveAllDirtyTabsSilently()
        }
    }

    private suspend fun refreshGitStatusesOnly() {
        val localRoot = resolveLocalProjectRootDir(_uiState.value.project) ?: return
        val known = (indexedFilesCache + treeChildrenCache.values.flatten()).distinctBy { it.relativePath }
        val snap = GitLightInspector.inspectLocalRepo(localRoot, known)
        _uiState.update {
            it.copy(
                gitBranch = snap.branch ?: it.gitBranch,
                gitStatuses = snap.fileStatuses,
                changedFiles = buildChangedFiles(snap.fileStatuses)
            )
        }
    }

    private fun refreshTreeOnly(showSpinner: Boolean) {
        val projectId = _uiState.value.activeProjectId
        viewModelScope.launch {
            if (showSpinner) _uiState.update { it.copy(isRefreshingTree = true) }
            val storage = repository.resolveProjectStorage(projectId) ?: run {
                _uiState.update { it.copy(isRefreshingTree = false) }
                return@launch
            }
            val state = _uiState.value
            val dirsToReload = (listOf("") + state.expandedFolders.toList() + listOf(state.currentPath))
                .distinct()
            withContext(Dispatchers.IO) {
                for (dir in dirsToReload) {
                    storage.listFiles(dir, state.sortOrder).onSuccess { nodes ->
                        treeChildrenCache[dir] = nodes
                    }
                }
            }
            val latest = _uiState.value
            val rows = rebuildTreeRows(
                expandedFolders = latest.expandedFolders,
                loadingFolders = latest.loadingFolders,
                sortOrder = latest.sortOrder,
                showHidden = latest.showHiddenFiles
            )
            val knownFiles = (indexedFilesCache + treeChildrenCache.values.flatten()).distinctBy { it.relativePath }
            val localRoot = resolveLocalProjectRootDir(latest.project)
            val gitSnapshot = GitLightInspector.inspectLocalRepo(
                projectRoot = localRoot,
                knownFiles = knownFiles
            )
            val loadedRunConfigs = IdeRunConfigManager.loadProjectRunConfigs(
                storage = storage,
                knownFiles = knownFiles,
                activeFilePath = latest.activeTabPath
            )
            _uiState.update {
                val nextSelectedRunId = if (loadedRunConfigs.any { cfg -> cfg.id == it.selectedRunConfigId }) {
                    it.selectedRunConfigId
                } else {
                    loadedRunConfigs.firstOrNull()?.id
                }
                it.copy(
                    treeRows = rows,
                    allProjectFiles = buildFlatFilesList(latest.showHiddenFiles, latest.sortOrder),
                    folderChildCounts = buildFolderChildCounts(latest.showHiddenFiles),
                    entries = treeChildrenCache[latest.currentPath].orEmpty(),
                    recentFiles = buildRecentFiles(latest.showHiddenFiles),
                    changedFiles = buildChangedFiles(gitSnapshot.fileStatuses),
                    gitBranch = gitSnapshot.branch ?: it.gitBranch,
                    gitStatuses = gitSnapshot.fileStatuses,
                    isGitRepo = gitSnapshot.isGitRepo,
                    runConfigs = loadedRunConfigs,
                    selectedRunConfigId = nextSelectedRunId,
                    isRefreshingTree = false
                )
            }
        }
    }

    private fun rebuildTreeRows(
        expandedFolders: Set<String> = _uiState.value.expandedFolders,
        loadingFolders: Set<String> = _uiState.value.loadingFolders,
        sortOrder: FileSortOrder = _uiState.value.sortOrder,
        showHidden: Boolean = _uiState.value.showHiddenFiles
    ): List<TreeNodeRow> {
        return ProjectTreeEngine.flattenTree(
            childrenCache = treeChildrenCache,
            expandedPaths = expandedFolders,
            loadingPaths = loadingFolders,
            sortOrder = sortOrder,
            showHidden = showHidden,
            folderCaps = folderCaps
        )
    }

    private fun buildFlatFilesList(showHidden: Boolean, sortOrder: FileSortOrder): List<FileNode> {
        val byPath = LinkedHashMap<String, FileNode>()
        treeChildrenCache.values.flatten().forEach { node ->
            if (!node.isDirectory) byPath[node.relativePath] = node
        }
        indexedFilesCache.forEach { node ->
            if (!node.isDirectory) byPath.putIfAbsent(node.relativePath, node)
        }
        val filtered = byPath.values.filter { node ->
            showHidden || !ProjectTreeEngine.isHiddenOrIgnoredPath(node.relativePath)
        }
        return com.atoncode.app.core.files.ProjectStorageOperations.sortNodes(filtered, sortOrder)
    }

    private fun buildFolderChildCounts(showHidden: Boolean): Map<String, Int> {
        val counts = HashMap<String, Int>()
        val indexedByParent = HashMap<String, MutableSet<String>>()
        (indexedFilesCache + treeChildrenCache.values.flatten()).forEach { node ->
            val rel = node.relativePath.trim('/')
            if (rel.isEmpty()) return@forEach
            if (!showHidden && (ProjectTreeEngine.isHiddenOrIgnored(node) || ProjectTreeEngine.isHiddenOrIgnoredPath(rel))) {
                return@forEach
            }
            val parent = rel.substringBeforeLast('/', "")
            if (parent.isNotEmpty()) {
                indexedByParent.getOrPut(parent) { HashSet() }.add(rel)
            }
        }
        indexedByParent.forEach { (parent, set) -> counts[parent] = set.size }
        treeChildrenCache.forEach { (dirPath, children) ->
            if (dirPath.isNotEmpty()) {
                val visible = if (showHidden) children else children.filterNot(ProjectTreeEngine::isHiddenOrIgnored)
                counts[dirPath] = visible.size
            }
        }
        return counts
    }

    private fun buildRecentFiles(showHidden: Boolean): List<FileNode> =
        ProjectTreeEngine.collectRecentFiles(
            childrenCache = treeChildrenCache,
            indexedFiles = indexedFilesCache,
            recentlyOpenedPaths = recentlyOpenedPaths.toList(),
            showHidden = showHidden
        )

    private fun buildChangedFiles(gitStatuses: Map<String, GitFileStatus>): List<FileNode> {
        if (gitStatuses.isEmpty()) return emptyList()
        val byPath = LinkedHashMap<String, FileNode>()
        treeChildrenCache.values.flatten().forEach { if (!it.isDirectory) byPath[it.relativePath] = it }
        indexedFilesCache.forEach { if (!it.isDirectory) byPath.putIfAbsent(it.relativePath, it) }
        return gitStatuses.keys.sortedBy { it.lowercase() }.map { relPath ->
            byPath[relPath] ?: run {
                val name = relPath.substringAfterLast('/')
                FileNode(
                    name = name,
                    relativePath = relPath,
                    uriString = "",
                    isDirectory = false,
                    sizeBytes = 0L,
                    extension = name.substringAfterLast('.', ""),
                    lastModified = 0L
                )
            }
        }
    }

    private fun persistExpandedFolders(projectId: String, expanded: Set<String>) {
        viewModelScope.launch {
            preferencesRepository?.setExpandedFoldersForProject(projectId, expanded.toList())
        }
    }

    fun toggleFolderExpanded(node: FileNode) {
        if (!node.isDirectory) return
        val path = node.relativePath
        val currentExpanded = _uiState.value.expandedFolders
        val projectId = _uiState.value.activeProjectId
        if (path in currentExpanded) {
            val nextExpanded = currentExpanded - path
            val rows = rebuildTreeRows(expandedFolders = nextExpanded)
            _uiState.update { it.copy(expandedFolders = nextExpanded, treeRows = rows, currentPath = path.substringBeforeLast('/', "")) }
            persistExpandedFolders(projectId, nextExpanded)
            return
        }

        val nextExpanded = currentExpanded + path
        if (treeChildrenCache.containsKey(path)) {
            val rows = rebuildTreeRows(expandedFolders = nextExpanded)
            _uiState.update { it.copy(expandedFolders = nextExpanded, treeRows = rows, currentPath = path) }
            persistExpandedFolders(projectId, nextExpanded)
        } else {
            val nextLoading = _uiState.value.loadingFolders + path
            val rowsWithSpinner = rebuildTreeRows(expandedFolders = nextExpanded, loadingFolders = nextLoading)
            _uiState.update { it.copy(expandedFolders = nextExpanded, loadingFolders = nextLoading, treeRows = rowsWithSpinner, currentPath = path) }
            persistExpandedFolders(projectId, nextExpanded)

            viewModelScope.launch {
                val storage = repository.resolveProjectStorage(projectId)
                val loaded = if (storage != null) {
                    withContext(Dispatchers.IO) { storage.listFiles(path, _uiState.value.sortOrder).getOrNull() }
                } else null
                if (loaded != null) {
                    treeChildrenCache[path] = loaded
                }
                val latest = _uiState.value
                val finalLoading = latest.loadingFolders - path
                val finalRows = rebuildTreeRows(
                    expandedFolders = latest.expandedFolders,
                    loadingFolders = finalLoading,
                    sortOrder = latest.sortOrder,
                    showHidden = latest.showHiddenFiles
                )
                _uiState.update {
                    it.copy(
                        loadingFolders = finalLoading,
                        treeRows = finalRows,
                        allProjectFiles = buildFlatFilesList(latest.showHiddenFiles, latest.sortOrder),
                        folderChildCounts = buildFolderChildCounts(latest.showHiddenFiles),
                        recentFiles = buildRecentFiles(latest.showHiddenFiles)
                    )
                }
            }
        }
    }

    fun expandAllLoadedFolders() {
        val projectId = _uiState.value.activeProjectId
        val loadedDirPaths = treeChildrenCache.values.flatten()
            .filter { it.isDirectory && (_uiState.value.showHiddenFiles || !ProjectTreeEngine.isHiddenOrIgnored(it)) }
            .map { it.relativePath }
            .toSet()
        val uncached = loadedDirPaths.filterNot { treeChildrenCache.containsKey(it) }.take(60)
        val nextExpanded = _uiState.value.expandedFolders + loadedDirPaths
        val rows = rebuildTreeRows(expandedFolders = nextExpanded)
        _uiState.update { it.copy(expandedFolders = nextExpanded, treeRows = rows) }
        persistExpandedFolders(projectId, nextExpanded)

        if (uncached.isNotEmpty()) {
            viewModelScope.launch {
                val storage = repository.resolveProjectStorage(projectId) ?: return@launch
                val sort = _uiState.value.sortOrder
                withContext(Dispatchers.IO) {
                    for (dir in uncached) {
                        storage.listFiles(dir, sort).onSuccess { nodes ->
                            treeChildrenCache[dir] = nodes
                        }
                    }
                }
                val latest = _uiState.value
                _uiState.update {
                    it.copy(
                        treeRows = rebuildTreeRows(
                            expandedFolders = latest.expandedFolders,
                            loadingFolders = latest.loadingFolders,
                            sortOrder = latest.sortOrder,
                            showHidden = latest.showHiddenFiles
                        )
                    )
                }
            }
        }
    }

    fun collapseAllFolders() {
        val projectId = _uiState.value.activeProjectId
        val rows = rebuildTreeRows(expandedFolders = emptySet())
        _uiState.update { it.copy(expandedFolders = emptySet(), treeRows = rows, currentPath = "") }
        persistExpandedFolders(projectId, emptySet())
    }

    fun revealPathInTree(relativePath: String) {
        val clean = relativePath.trim('/')
        val projectId = _uiState.value.activeProjectId
        val ancestors = ProjectTreeEngine.ancestorPaths(clean)
        val isDirNode = treeChildrenCache.values.flatten().firstOrNull { it.relativePath == clean }?.isDirectory == true
        val foldersToExpand = if (isDirNode || clean.isEmpty()) {
            ancestors + clean.takeIf { it.isNotEmpty() }.let(::listOfNotNull)
        } else {
            ancestors
        }
        val nextExpanded = _uiState.value.expandedFolders + foldersToExpand
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(projectId)
            if (storage != null) {
                val sort = _uiState.value.sortOrder
                withContext(Dispatchers.IO) {
                    if (!treeChildrenCache.containsKey("")) {
                        storage.listFiles("", sort).onSuccess { treeChildrenCache[""] = it }
                    }
                    for (dir in foldersToExpand.sortedBy { it.count { c -> c == '/' } }) {
                        if (!treeChildrenCache.containsKey(dir)) {
                            storage.listFiles(dir, sort).onSuccess { treeChildrenCache[dir] = it }
                        }
                    }
                }
            }
            val showHiddenNeeded = if (clean.isNotEmpty() && ProjectTreeEngine.isHiddenOrIgnoredPath(clean)) {
                true
            } else {
                _uiState.value.showHiddenFiles
            }
            val rows = rebuildTreeRows(
                expandedFolders = nextExpanded,
                showHidden = showHiddenNeeded
            )
            scrollNonce++
            _uiState.update {
                it.copy(
                    treeViewMode = ProjectTreeViewMode.PROJECT,
                    expandedFolders = nextExpanded,
                    showHiddenFiles = showHiddenNeeded,
                    treeRows = rows,
                    scrollToTreeTarget = if (clean.isNotEmpty()) clean to scrollNonce else null
                )
            }
            persistExpandedFolders(projectId, nextExpanded)
        }
    }

    fun locateOpenedFile() {
        val activePath = _uiState.value.openFileReadResult?.node?.relativePath ?: return
        revealPathInTree(activePath)
    }

    fun clearScrollToTreeTarget() {
        _uiState.update { it.copy(scrollToTreeTarget = null) }
    }

    fun showMoreInFolder(folderPath: String) {
        val nextCap = (folderCaps[folderPath] ?: ProjectTreeEngine.DEFAULT_FOLDER_CAP) + ProjectTreeEngine.DEFAULT_FOLDER_CAP
        folderCaps[folderPath] = nextCap
        _uiState.update { it.copy(treeRows = rebuildTreeRows()) }
    }

    fun changeTreeViewMode(mode: ProjectTreeViewMode) {
        _uiState.update {
            it.copy(
                treeViewMode = mode,
                allProjectFiles = buildFlatFilesList(it.showHiddenFiles, it.sortOrder),
                recentFiles = buildRecentFiles(it.showHiddenFiles),
                changedFiles = buildChangedFiles(it.gitStatuses)
            )
        }
    }

    fun toggleShowHiddenFiles() {
        val next = !_uiState.value.showHiddenFiles
        val rows = rebuildTreeRows(showHidden = next)
        _uiState.update {
            it.copy(
                showHiddenFiles = next,
                treeRows = rows,
                allProjectFiles = buildFlatFilesList(next, it.sortOrder),
                folderChildCounts = buildFolderChildCounts(next),
                recentFiles = buildRecentFiles(next)
            )
        }
        viewModelScope.launch {
            preferencesRepository?.setProjectTreeShowHidden(next)
        }
    }

    fun toggleShowTreeDetails() {
        val next = !_uiState.value.showTreeDetails
        _uiState.update { it.copy(showTreeDetails = next) }
        viewModelScope.launch {
            preferencesRepository?.setProjectTreeShowDetails(next)
        }
    }

    fun toggleTreeRootExpanded() {
        _uiState.update { it.copy(isTreeRootExpanded = !it.isTreeRootExpanded) }
    }

    fun setTreePaneWidthDp(widthDp: Float) {
        val clamped = widthDp.coerceIn(200f, 520f)
        _uiState.update { it.copy(treePaneWidthDp = clamped) }
        viewModelScope.launch {
            preferencesRepository?.setProjectTreePaneWidthDp(clamped)
        }
    }

    fun refresh() {
        refreshTreeOnly(showSpinner = true)
        indexProject(_uiState.value.activeProjectId)
    }

    fun changeSortOrder(sortOrder: FileSortOrder) {
        _uiState.update {
            it.copy(
                sortOrder = sortOrder,
                treeRows = rebuildTreeRows(sortOrder = sortOrder),
                allProjectFiles = buildFlatFilesList(it.showHiddenFiles, sortOrder)
            )
        }
    }

    fun navigateToDirectory(relativePath: String) {
        _uiState.update { it.copy(isSearchMode = false, searchQuery = "", currentPath = relativePath) }
        if (relativePath.isNotEmpty()) {
            revealPathInTree(relativePath)
        }
    }

    fun navigateUp(): Boolean {
        val cur = _uiState.value.currentPath
        if (cur.isEmpty()) return false
        val parent = cur.substringBeforeLast('/', "")
        _uiState.update { it.copy(currentPath = parent) }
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

    private fun syncLegacyFieldsWithTabs(
        state: ProjectBrowserUiState,
        tabs: List<EditorTabState>,
        activePath: String?
    ): ProjectBrowserUiState {
        val resolvedActivePath = activePath?.takeIf { p -> tabs.any { it.relativePath == p } }
            ?: tabs.lastOrNull()?.relativePath
        val active = tabs.firstOrNull { it.relativePath == resolvedActivePath }
        return state.copy(
            openTabs = tabs,
            activeTabPath = resolvedActivePath,
            openFileReadResult = active?.readResult,
            isEditMode = active != null &&
                !active.readResult.isBinary &&
                !active.readResult.isTooLarge &&
                !active.isAwaitingLargeChunkDecision,
            editorContent = active?.content.orEmpty(),
            isEditingModified = tabs.any { it.isModified }
        )
    }

    private fun schedulePersistTabs() {
        val projectId = _uiState.value.activeProjectId
        tabPersistJob?.cancel()
        tabPersistJob = viewModelScope.launch {
            delay(350L)
            persistTabsNow(projectId)
        }
    }

    private suspend fun persistTabsNow(projectId: String) {
        val state = _uiState.value
        if (projectId != state.activeProjectId || projectId.isBlank()) return
        val persisted = PersistedProjectTabsState(
            tabs = state.openTabs.map { tab ->
                PersistedEditorTab(
                    relativePath = tab.relativePath,
                    isPreview = tab.isPreview,
                    cursorIndex = tab.cursorIndex,
                    scrollOffset = tab.scrollOffset
                )
            },
            activeRelativePath = state.activeTabPath
        )
        preferencesRepository?.setEditorTabsForProject(projectId, persisted)
    }

    private suspend fun restoreSavedTabs(projectId: String, saved: PersistedProjectTabsState?) {
        if (saved == null || saved.tabs.isEmpty()) return
        val storage = repository.resolveProjectStorage(projectId) ?: return
        val restored = mutableListOf<EditorTabState>()
        for (item in saved.tabs.take(12)) {
            val info = withContext(Dispatchers.IO) { storage.getFileInfo(item.relativePath).getOrNull() } ?: continue
            if (info.isDirectory) continue
            val baseTab = buildTabStateFromNode(storage, info, isPreview = item.isPreview, initialCursor = item.cursorIndex, initialScroll = item.scrollOffset)
            if (baseTab != null) {
                val draft = recoveryStore.loadDraft(projectId, info.relativePath)
                val tab = if (draft != null && !baseTab.isReadOnlyLocked && draft.content != baseTab.content) {
                    val hist = EditorHistoryManager(baseTab.content)
                    hist.recordEdit(draft.content, androidx.compose.ui.text.TextRange(draft.cursorIndex.coerceIn(0, draft.content.length)))
                    tabHistoryManagers[baseTab.relativePath] = hist
                    baseTab.copy(
                        content = draft.content,
                        isModified = true,
                        isPreview = false,
                        cursorIndex = draft.cursorIndex.coerceIn(0, draft.content.length)
                    )
                } else {
                    tabHistoryManagers[baseTab.relativePath] = EditorHistoryManager(baseTab.content)
                    baseTab
                }
                restored.add(tab)
            }
        }
        if (restored.isEmpty() || _uiState.value.activeProjectId != projectId) return
        val activePath = saved.activeRelativePath?.takeIf { p -> restored.any { it.relativePath == p } }
            ?: restored.last().relativePath
        _uiState.update { syncLegacyFieldsWithTabs(it, restored, activePath) }
    }

    private suspend fun buildTabStateFromNode(
        storage: ProjectStorageOperations,
        node: FileNode,
        isPreview: Boolean,
        initialCursor: Int = 0,
        initialScroll: Int = 0
    ): EditorTabState? {
        val ext = node.extension.lowercase()
        val sizeMode = ProjectStorageOperations.classifyFileSizeMode(node.sizeBytes)
        if (ext in ProjectStorageOperations.BINARY_EXTENSIONS) {
            return EditorTabState(
                relativePath = node.relativePath,
                fileNode = node,
                isPreview = isPreview,
                readResult = FileReadResult(node = node, isBinary = true),
                content = "",
                originalContent = "",
                isReadOnlyLocked = true,
                fileSizeMode = sizeMode,
                cursorIndex = initialCursor,
                scrollOffset = initialScroll
            )
        }
        if (sizeMode != FileSizeMode.EDITABLE) {
            return EditorTabState(
                relativePath = node.relativePath,
                fileNode = node,
                isPreview = isPreview,
                readResult = FileReadResult(node = node, isTooLarge = true),
                content = "",
                originalContent = "",
                isReadOnlyLocked = true,
                fileSizeMode = sizeMode,
                isAwaitingLargeChunkDecision = true
            )
        }
        val read = withContext(Dispatchers.IO) {
            storage.readFile(node.relativePath, ProjectStorageOperations.DEFAULT_MAX_EDITOR_BYTES)
        }.getOrNull() ?: return null
        val sha = if (read.isBinary || read.isTooLarge) "" else DiffEngine.sha256Hex(read.content)
        val localRoot = resolveLocalProjectRootDir(_uiState.value.project)
        val gitBase = if (localRoot != null && !read.isBinary && !read.isTooLarge) {
            GitLightInspector.readIndexBaseContent(localRoot, node.relativePath)
        } else null
        return EditorTabState(
            relativePath = node.relativePath,
            fileNode = read.node,
            isPreview = isPreview,
            readResult = read,
            content = read.content,
            originalContent = read.content,
            isModified = false,
            isReadOnlyLocked = !read.node.canWrite || read.isBinary || read.isTooLarge,
            lineEnding = if (read.usesCrLf) LineEnding.CRLF else LineEnding.LF,
            hasBom = read.hasBom,
            fileSizeMode = sizeMode,
            cursorIndex = initialCursor.coerceIn(0, read.content.length),
            scrollOffset = initialScroll,
            diskLastModifiedMs = read.node.lastModified,
            diskContentSha256 = sha,
            gitBaseContent = gitBase
        )
    }

    fun openFile(node: FileNode, asPreview: Boolean = true) {
        if (node.isDirectory) return
        viewModelScope.launch {
            val existing = _uiState.value.openTabs.firstOrNull { it.relativePath == node.relativePath }
            if (existing != null) {
                val updatedTabs = if (!asPreview && existing.isPreview) {
                    EditorTabManager.pinTab(_uiState.value.openTabs, existing.relativePath)
                } else {
                    _uiState.value.openTabs
                }
                _uiState.update { syncLegacyFieldsWithTabs(it, updatedTabs, existing.relativePath) }
                schedulePersistTabs()
                return@launch
            }

            _uiState.update { it.copy(isLoading = true, statusMessage = null) }
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId)
            if (storage == null) {
                _uiState.update { it.copy(isLoading = false, statusMessage = "Storage unavailable") }
                return@launch
            }
            val newTab = buildTabStateFromNode(storage, node, isPreview = asPreview)
            if (newTab == null) {
                _uiState.update { it.copy(isLoading = false, statusMessage = "Unable to read ${node.name}") }
                return@launch
            }
            recentlyOpenedPaths.remove(node.relativePath)
            recentlyOpenedPaths.addFirst(node.relativePath)
            while (recentlyOpenedPaths.size > 50) recentlyOpenedPaths.removeLast()
            tabHistoryManagers[newTab.relativePath] = EditorHistoryManager(newTab.content)
            historyManager.reset(newTab.content)
            _uiState.update { state ->
                val (nextTabs, nextActive) = EditorTabManager.openOrFocusTab(state.openTabs, newTab, asPreview = asPreview)
                syncLegacyFieldsWithTabs(
                    state.copy(isLoading = false, recentFiles = buildRecentFiles(state.showHiddenFiles)),
                    nextTabs,
                    nextActive
                )
            }
            schedulePersistTabs()
        }
    }

    fun loadLargeFileChunk(relativePath: String, startLine: Int = 1, allowOver10Mb: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId)
            if (storage == null) {
                _uiState.update { it.copy(isLoading = false, statusMessage = "Storage unavailable") }
                return@launch
            }
            val maxBytes = if (allowOver10Mb) Int.MAX_VALUE else ProjectStorageOperations.DEFAULT_MAX_CHUNK_BYTES
            storage.readFileChunk(relativePath, startLine = startLine, maxLines = 500, maxChunkBytes = maxBytes).fold(
                onSuccess = { chunk ->
                    _uiState.update { state ->
                        val nextTabs = state.openTabs.map { t ->
                            if (t.relativePath == relativePath) {
                                t.copy(
                                    fileNode = chunk.node,
                                    readResult = chunk,
                                    content = chunk.content,
                                    originalContent = chunk.content,
                                    isModified = false,
                                    isReadOnlyLocked = true,
                                    isAwaitingLargeChunkDecision = false,
                                    lineEnding = if (chunk.usesCrLf) LineEnding.CRLF else LineEnding.LF,
                                    hasBom = chunk.hasBom
                                )
                            } else t
                        }
                        syncLegacyFieldsWithTabs(state.copy(isLoading = false), nextTabs, state.activeTabPath)
                    }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(isLoading = false, statusMessage = err.message ?: "Failed to load chunk") }
                }
            )
        }
    }

    fun selectEditorTab(relativePath: String) {
        _uiState.update { state ->
            if (state.openTabs.none { it.relativePath == relativePath }) state
            else syncLegacyFieldsWithTabs(state, state.openTabs, relativePath)
        }
        schedulePersistTabs()
    }

    fun pinEditorTab(relativePath: String) {
        _uiState.update { state ->
            val nextTabs = EditorTabManager.pinTab(state.openTabs, relativePath)
            syncLegacyFieldsWithTabs(state, nextTabs, state.activeTabPath)
        }
        schedulePersistTabs()
    }

    fun requestCloseTab(relativePath: String) {
        val target = _uiState.value.openTabs.firstOrNull { it.relativePath == relativePath } ?: return
        if (target.isModified) {
            _uiState.update { it.copy(pendingCloseTabPaths = listOf(relativePath)) }
        } else {
            forceCloseTabs(listOf(relativePath))
        }
    }

    fun requestCloseOtherTabs(keepPath: String) {
        val toClose = _uiState.value.openTabs.filter { it.relativePath != keepPath }
        val dirty = toClose.filter { it.isModified }.map { it.relativePath }
        if (dirty.isNotEmpty()) {
            _uiState.update { it.copy(pendingCloseTabPaths = toClose.map { t -> t.relativePath }) }
        } else {
            forceCloseTabs(toClose.map { it.relativePath })
        }
    }

    fun requestCloseAllTabs() {
        val toClose = _uiState.value.openTabs
        if (toClose.any { it.isModified }) {
            _uiState.update { it.copy(pendingCloseTabPaths = toClose.map { it.relativePath }) }
        } else {
            forceCloseTabs(toClose.map { it.relativePath })
        }
    }

    fun confirmClosePendingTabs(saveBeforeClosing: Boolean) {
        val pending = _uiState.value.pendingCloseTabPaths
        _uiState.update { it.copy(pendingCloseTabPaths = emptyList()) }
        if (pending.isEmpty()) return
        if (!saveBeforeClosing) {
            forceCloseTabs(pending)
            return
        }
        viewModelScope.launch {
            for (path in pending) {
                val tab = _uiState.value.openTabs.firstOrNull { it.relativePath == path }
                if (tab != null && tab.isModified) {
                    saveTabInternal(tab, silent = true)
                }
            }
            forceCloseTabs(pending)
        }
    }

    fun dismissClosePendingTabs() {
        _uiState.update { it.copy(pendingCloseTabPaths = emptyList()) }
    }

    private fun forceCloseTabs(pathsToRemove: List<String>) {
        val removeSet = pathsToRemove.toSet()
        val projectId = _uiState.value.activeProjectId
        pathsToRemove.forEach { tabHistoryManagers.remove(it) }
        viewModelScope.launch {
            pathsToRemove.forEach { recoveryStore.clearDraft(projectId, it) }
        }
        _uiState.update { state ->
            var nextTabs = state.openTabs
            var nextActive = state.activeTabPath
            for (p in removeSet) {
                val res = EditorTabManager.closeTab(nextTabs, nextActive, p)
                nextTabs = res.first
                nextActive = res.second
            }
            syncLegacyFieldsWithTabs(state, nextTabs, nextActive)
        }
        schedulePersistTabs()
    }

    fun enterEditMode() {
        val current = _uiState.value.activeTab ?: return
        if (current.readResult.isBinary || current.readResult.isTooLarge || current.isAwaitingLargeChunkDecision) return
        historyManagerFor(current.relativePath).reset(current.content)
        _uiState.update { it.copy(isEditMode = true) }
    }

    fun updateEditorContent(newText: String) {
        val active = _uiState.value.activeTab ?: return
        if (active.isReadOnlyLocked) return
        val projectId = _uiState.value.activeProjectId
        val modified = newText != active.originalContent
        _uiState.update { state ->
            val nextTabs = state.openTabs.map { t ->
                if (t.relativePath == active.relativePath) {
                    t.copy(
                        content = newText,
                        isModified = modified,
                        isPreview = if (modified) false else t.isPreview
                    )
                } else t
            }
            syncLegacyFieldsWithTabs(state, nextTabs, active.relativePath)
        }
        scheduleRecoveryWrite(projectId, active.relativePath, newText, active.cursorIndex, isModified = modified)
        if (_uiState.value.editorAutosaveMode == EditorAutosaveMode.AFTER_2S) {
            scheduleDebouncedAutosave(active.relativePath)
        }
    }

    private fun scheduleRecoveryWrite(
        projectId: String,
        relativePath: String,
        content: String,
        cursorIndex: Int,
        isModified: Boolean
    ) {
        recoverySaveJob?.cancel()
        recoverySaveJob = viewModelScope.launch {
            delay(400L)
            if (isModified) {
                recoveryStore.saveDraft(projectId, relativePath, content, cursorIndex)
            } else {
                recoveryStore.clearDraft(projectId, relativePath)
            }
        }
    }

    private fun scheduleDebouncedAutosave(relativePath: String) {
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(2000L)
            val tab = _uiState.value.openTabs.firstOrNull { it.relativePath == relativePath } ?: return@launch
            if (tab.isModified && !tab.isReadOnlyLocked) {
                saveTabInternal(tab, silent = true)
            }
        }
    }

    private fun saveAllDirtyTabsSilently() {
        val dirty = _uiState.value.openTabs.filter { it.isModified && !it.isReadOnlyLocked }
        if (dirty.isEmpty()) return
        viewModelScope.launch {
            dirty.forEach { tab -> saveTabInternal(tab, silent = true) }
        }
    }

    fun updateActiveTabCursorAndScroll(cursorIndex: Int, scrollOffset: Int) {
        val activePath = _uiState.value.activeTabPath ?: return
        val existing = _uiState.value.openTabs.firstOrNull { it.relativePath == activePath } ?: return
        if (existing.cursorIndex == cursorIndex && existing.scrollOffset == scrollOffset) return
        _uiState.update { state ->
            val nextTabs = state.openTabs.map { t ->
                if (t.relativePath == activePath) t.copy(cursorIndex = cursorIndex, scrollOffset = scrollOffset) else t
            }
            state.copy(openTabs = nextTabs)
        }
        schedulePersistTabs()
    }

    fun saveOpenFile(closeAfterSave: Boolean = false) {
        val active = _uiState.value.activeTab ?: return
        if (active.isReadOnlyLocked) return
        viewModelScope.launch {
            val saved = saveTabInternal(active, silent = false)
            if (saved && closeAfterSave) {
                forceCloseTabs(listOf(active.relativePath))
            }
        }
    }

    private suspend fun saveTabInternal(tab: EditorTabState, silent: Boolean): Boolean {
        val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId)
        if (storage == null) {
            if (!silent) _uiState.update { it.copy(statusMessage = "Storage unavailable") }
            return false
        }
        val payload = EditorTabManager.prepareContentForWrite(tab.content, tab.lineEnding, tab.hasBom)
        val projectId = _uiState.value.activeProjectId
        // Capture previous disk state in Local History before overwriting
        val prevDiskText = withContext(Dispatchers.IO) {
            storage.readFile(tab.relativePath, ProjectStorageOperations.DEFAULT_MAX_EDITOR_BYTES).getOrNull()?.content
        }
        if (prevDiskText != null && prevDiskText != tab.content) {
            localHistoryManager.saveSnapshotBeforeWrite(projectId, tab.relativePath, prevDiskText)
        }
        val writeRes = withContext(Dispatchers.IO) { storage.writeFile(tab.relativePath, payload) }
        return writeRes.fold(
            onSuccess = {
                recoveryStore.clearDraft(projectId, tab.relativePath)
                val refreshedInfo = withContext(Dispatchers.IO) { storage.getFileInfo(tab.relativePath).getOrNull() } ?: tab.fileNode
                val sha = DiffEngine.sha256Hex(tab.content)
                _uiState.update { state ->
                    val nextTabs = state.openTabs.map { t ->
                        if (t.relativePath == tab.relativePath) {
                            t.copy(
                                fileNode = refreshedInfo,
                                readResult = t.readResult.copy(
                                    node = refreshedInfo,
                                    content = tab.content,
                                    usesCrLf = tab.lineEnding == LineEnding.CRLF,
                                    hasBom = tab.hasBom,
                                    encodingName = if (tab.hasBom) "UTF-8 BOM" else "UTF-8"
                                ),
                                originalContent = tab.content,
                                isModified = false,
                                diskLastModifiedMs = refreshedInfo.lastModified,
                                diskContentSha256 = sha,
                                hasExternalConflict = false,
                                externalDiskContent = null,
                                updatedByAtonToolName = null
                            )
                        } else t
                    }
                    syncLegacyFieldsWithTabs(
                        if (silent) state else state.copy(statusMessage = "Saved ${tab.fileNode.name}"),
                        nextTabs,
                        state.activeTabPath
                    )
                }
                refreshTreeOnly(showSpinner = false)
                schedulePersistTabs()
                scanProjectProblems()
                true
            },
            onFailure = { err ->
                if (!silent) {
                    _uiState.update { it.copy(statusMessage = err.message ?: "Failed to save file") }
                }
                false
            }
        )
    }

    fun closeOpenFile() {
        val activePath = _uiState.value.activeTabPath ?: return
        forceCloseTabs(listOf(activePath))
    }

    private suspend fun checkOpenTabsForExternalChanges(triggeredByAtonTool: String?) {
        val tabs = _uiState.value.openTabs
        if (tabs.isEmpty()) return
        val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId) ?: return
        var reloadedName: String? = null
        val updatedTabs = tabs.map { tab ->
            if (tab.readResult.isBinary || tab.fileSizeMode != FileSizeMode.EDITABLE) {
                tab
            } else {
                val diskRead = withContext(Dispatchers.IO) {
                    storage.readFile(tab.relativePath, ProjectStorageOperations.DEFAULT_MAX_EDITOR_BYTES).getOrNull()
                }
                if (diskRead == null || diskRead.isBinary || diskRead.isTooLarge) {
                    tab
                } else {
                    val diskSha = DiffEngine.sha256Hex(diskRead.content)
                    if (tab.diskContentSha256.isNotEmpty() && diskSha != tab.diskContentSha256) {
                        if (!tab.isModified) {
                            tabHistoryManagers[tab.relativePath]?.reset(diskRead.content)
                            reloadedName = tab.fileNode.name
                            tab.copy(
                                fileNode = diskRead.node,
                                readResult = diskRead,
                                content = diskRead.content,
                                originalContent = diskRead.content,
                                diskLastModifiedMs = diskRead.node.lastModified,
                                diskContentSha256 = diskSha,
                                hasExternalConflict = false,
                                externalDiskContent = tab.originalContent,
                                updatedByAtonToolName = triggeredByAtonTool
                            )
                        } else {
                            tab.copy(
                                hasExternalConflict = true,
                                externalDiskContent = diskRead.content,
                                updatedByAtonToolName = triggeredByAtonTool
                            )
                        }
                    } else {
                        tab
                    }
                }
            }
        }
        if (updatedTabs != tabs) {
            _uiState.update { state ->
                val msg = if (triggeredByAtonTool == null && reloadedName != null) {
                    "Reloaded $reloadedName from disk"
                } else state.statusMessage
                syncLegacyFieldsWithTabs(state.copy(statusMessage = msg), updatedTabs, state.activeTabPath)
            }
        }
    }

    fun reloadTabFromDisk(relativePath: String) {
        viewModelScope.launch {
            val projectId = _uiState.value.activeProjectId
            val storage = repository.resolveProjectStorage(projectId) ?: return@launch
            val diskRead = withContext(Dispatchers.IO) {
                storage.readFile(relativePath, ProjectStorageOperations.DEFAULT_MAX_EDITOR_BYTES)
            }.getOrNull() ?: return@launch
            recoveryStore.clearDraft(projectId, relativePath)
            val sha = DiffEngine.sha256Hex(diskRead.content)
            val localRoot = resolveLocalProjectRootDir(_uiState.value.project)
            val gitBase = if (localRoot != null && !diskRead.isBinary && !diskRead.isTooLarge) {
                GitLightInspector.readIndexBaseContent(localRoot, relativePath)
            } else null
            tabHistoryManagers[relativePath]?.reset(diskRead.content)
            _uiState.update { state ->
                val nextTabs = state.openTabs.map { t ->
                    if (t.relativePath == relativePath) {
                        t.copy(
                            fileNode = diskRead.node,
                            readResult = diskRead,
                            content = diskRead.content,
                            originalContent = diskRead.content,
                            isModified = false,
                            diskLastModifiedMs = diskRead.node.lastModified,
                            diskContentSha256 = sha,
                            hasExternalConflict = false,
                            externalDiskContent = null,
                            updatedByAtonToolName = null,
                            gitBaseContent = gitBase ?: t.gitBaseContent
                        )
                    } else t
                }
                syncLegacyFieldsWithTabs(
                    state.copy(statusMessage = "Reloaded ${diskRead.node.name} from disk"),
                    nextTabs,
                    state.activeTabPath
                )
            }
        }
    }

    fun keepMineExternalConflict(relativePath: String) {
        _uiState.update { state ->
            val nextTabs = state.openTabs.map { t ->
                if (t.relativePath == relativePath) {
                    t.copy(
                        hasExternalConflict = false,
                        externalDiskContent = null,
                        updatedByAtonToolName = null,
                        diskContentSha256 = ""
                    )
                } else t
            }
            state.copy(openTabs = nextTabs)
        }
    }

    fun dismissAtonBanner(relativePath: String) {
        _uiState.update { state ->
            val nextTabs = state.openTabs.map { t ->
                if (t.relativePath == relativePath) {
                    t.copy(updatedByAtonToolName = null, externalDiskContent = null)
                } else t
            }
            state.copy(openTabs = nextTabs)
        }
    }

    fun showDiffForTab(relativePath: String) {
        val tab = _uiState.value.openTabs.firstOrNull { it.relativePath == relativePath } ?: return
        val before = if (tab.hasExternalConflict) tab.content else (tab.externalDiskContent ?: tab.originalContent)
        val after = if (tab.hasExternalConflict) (tab.externalDiskContent ?: tab.content) else tab.content
        _uiState.update { it.copy(diffDialogData = Triple(tab.relativePath, before, after)) }
    }

    fun dismissDiffDialog() {
        _uiState.update { it.copy(diffDialogData = null) }
    }

    fun toggleWordWrap() {
        val next = !_uiState.value.editorWordWrap
        _uiState.update { it.copy(editorWordWrap = next) }
        viewModelScope.launch { preferencesRepository?.setEditorWordWrap(next) }
    }

    fun toggleShowLineNumbers() {
        val next = !_uiState.value.editorShowLineNumbers
        _uiState.update { it.copy(editorShowLineNumbers = next) }
        viewModelScope.launch { preferencesRepository?.setEditorShowLineNumbers(next) }
    }

    fun toggleShowWhitespace() {
        val next = !_uiState.value.editorShowWhitespace
        _uiState.update { it.copy(editorShowWhitespace = next) }
        viewModelScope.launch { preferencesRepository?.setEditorShowWhitespace(next) }
    }

    fun setEditorFontSizeSp(sizeSp: Int) {
        val clamped = sizeSp.coerceIn(10, 24)
        if (clamped == _uiState.value.editorFontSizeSp) return
        _uiState.update { it.copy(editorFontSizeSp = clamped) }
        viewModelScope.launch { preferencesRepository?.setEditorFontSizeSp(clamped) }
    }

    fun toggleTabReadOnly(relativePath: String) {
        _uiState.update { state ->
            val nextTabs = state.openTabs.map { t ->
                if (t.relativePath == relativePath) {
                    val forceLock = !t.fileNode.canWrite || t.fileSizeMode != FileSizeMode.EDITABLE
                    t.copy(isReadOnlyLocked = if (forceLock) true else !t.isReadOnlyLocked)
                } else t
            }
            state.copy(openTabs = nextTabs)
        }
    }

    fun toggleMarkdownPreview(relativePath: String) {
        _uiState.update { state ->
            val nextTabs = state.openTabs.map { t ->
                if (t.relativePath == relativePath) t.copy(isMarkdownPreview = !t.isMarkdownPreview) else t
            }
            state.copy(openTabs = nextTabs)
        }
    }

    fun formatActiveJson(pretty: Boolean) = reformatActiveCode(pretty = pretty)

    fun reformatActiveCode(pretty: Boolean = true) {
        val active = _uiState.value.activeTab ?: return
        if (active.isReadOnlyLocked) return
        val indentSize = _uiState.value.editorTabSize.coerceIn(2, 8)
        com.atoncode.app.feature.editor.CodeFormatter.format(
            content = active.content,
            extension = active.fileNode.extension,
            indentSize = indentSize,
            pretty = pretty
        ).fold(
            onSuccess = { formatted ->
                historyManagerFor(active.relativePath).recordEdit(formatted, androidx.compose.ui.text.TextRange.Zero)
                updateEditorContent(formatted)
                val msg = if (!pretty && active.fileNode.extension.equals("json", ignoreCase = true)) {
                    "Compacted JSON"
                } else {
                    "Formatted ${active.fileNode.name}"
                }
                _uiState.update { it.copy(statusMessage = msg) }
            },
            onFailure = { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: "Unable to format file") }
            }
        )
    }

    fun jumpActiveEditorToLine(lineNumber: Int) {
        lineJumpNonce++
        _uiState.update { it.copy(requestedLineJump = lineNumber.coerceAtLeast(1) to lineJumpNonce) }
    }

    fun consumeRequestedLineJump() {
        _uiState.update { it.copy(requestedLineJump = null) }
    }

    fun requestOpenFromNavigation(relativePath: String, lineNumber: Int? = null) {
        val clean = relativePath.trim().trimStart('/')
        if (clean.isEmpty()) return
        val state = _uiState.value
        if (state.project != null && !state.isLoading) {
            openFileAtLine(clean, lineNumber ?: 1)
        } else {
            pendingNavigationOpenTarget = clean to lineNumber
        }
    }

    fun openFileAtLine(relativePath: String, lineNumber: Int) {
        viewModelScope.launch {
            val existing = _uiState.value.openTabs.firstOrNull { it.relativePath == relativePath }
            if (existing != null) {
                selectEditorTab(relativePath)
                jumpActiveEditorToLine(lineNumber)
                return@launch
            }
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId) ?: return@launch
            val info = withContext(Dispatchers.IO) { storage.getFileInfo(relativePath).getOrNull() } ?: return@launch
            if (info.isDirectory) return@launch
            val newTab = buildTabStateFromNode(storage, info, isPreview = false) ?: return@launch
            recentlyOpenedPaths.remove(info.relativePath)
            recentlyOpenedPaths.addFirst(info.relativePath)
            while (recentlyOpenedPaths.size > 50) recentlyOpenedPaths.removeLast()
            tabHistoryManagers[newTab.relativePath] = EditorHistoryManager(newTab.content)
            historyManager.reset(newTab.content)
            lineJumpNonce++
            val jumpTarget = lineNumber.coerceAtLeast(1) to lineJumpNonce
            _uiState.update { state ->
                val (nextTabs, nextActive) = EditorTabManager.openOrFocusTab(state.openTabs, newTab, asPreview = false)
                syncLegacyFieldsWithTabs(
                    state.copy(
                        isLoading = false,
                        recentFiles = buildRecentFiles(state.showHiddenFiles),
                        requestedLineJump = jumpTarget
                    ),
                    nextTabs,
                    nextActive
                )
            }
            schedulePersistTabs()
        }
    }

    fun parseActiveTabOutline(): List<OutlineSymbol> {
        val active = _uiState.value.activeTab ?: return emptyList()
        return CodeOutlineParser.parse(active.content, active.fileNode.extension)
    }

    fun openTabsOutlineSymbols(): List<Pair<String, OutlineSymbol>> {
        val tabs = _uiState.value.openTabs
        if (tabs.isEmpty()) return emptyList()
        val out = ArrayList<Pair<String, OutlineSymbol>>()
        for (tab in tabs) {
            val symbols = CodeOutlineParser.parse(tab.content, tab.fileNode.extension)
            for (sym in symbols) {
                out.add(tab.relativePath to sym)
            }
        }
        return out
    }

    fun loadLocalHistoryForActiveTab() {
        val active = _uiState.value.activeTab ?: return
        loadLocalHistoryForPath(active.relativePath)
    }

    fun loadLocalHistoryForPath(relativePath: String) {
        val projectId = _uiState.value.activeProjectId
        viewModelScope.launch {
            val list = localHistoryManager.listSnapshots(projectId, relativePath)
            _uiState.update { it.copy(localHistorySnapshots = list) }
        }
    }

    suspend fun loadLocalHistorySnapshotContent(snapshot: LocalHistorySnapshot): String? =
        localHistoryManager.loadSnapshotContent(snapshot)

    fun restoreLocalHistoryContent(restoredText: String) {
        val active = _uiState.value.activeTab ?: return
        if (active.isReadOnlyLocked) return
        historyManagerFor(active.relativePath).recordEdit(restoredText, androidx.compose.ui.text.TextRange.Zero)
        updateEditorContent(restoredText)
        _uiState.update { it.copy(statusMessage = "Restored revision into editor") }
    }

    fun toggleActiveTabBom() {
        val active = _uiState.value.activeTab ?: return
        setActiveTabBom(!active.hasBom)
    }

    fun setActiveTabBom(hasBom: Boolean) {
        val active = _uiState.value.activeTab ?: return
        if (active.isReadOnlyLocked || active.hasBom == hasBom) return
        _uiState.update { state ->
            val nextTabs = state.openTabs.map { t ->
                if (t.relativePath == active.relativePath) {
                    t.copy(
                        hasBom = hasBom,
                        isModified = true,
                        isPreview = false,
                        readResult = t.readResult.copy(
                            hasBom = hasBom,
                            encodingName = if (hasBom) "UTF-8 BOM" else "UTF-8"
                        )
                    )
                } else t
            }
            syncLegacyFieldsWithTabs(state, nextTabs, state.activeTabPath)
        }
    }

    fun toggleActiveTabLineEnding() {
        val active = _uiState.value.activeTab ?: return
        val nextEnding = if (active.lineEnding == LineEnding.LF) LineEnding.CRLF else LineEnding.LF
        setActiveTabLineEnding(nextEnding)
    }

    fun setActiveTabLineEnding(lineEnding: LineEnding) {
        val active = _uiState.value.activeTab ?: return
        if (active.isReadOnlyLocked || active.lineEnding == lineEnding) return
        _uiState.update { state ->
            val nextTabs = state.openTabs.map { t ->
                if (t.relativePath == active.relativePath) {
                    t.copy(
                        lineEnding = lineEnding,
                        isModified = true,
                        isPreview = false,
                        readResult = t.readResult.copy(usesCrLf = lineEnding == LineEnding.CRLF)
                    )
                } else t
            }
            syncLegacyFieldsWithTabs(state, nextTabs, state.activeTabPath)
        }
    }

    fun toggleIndentStyle() {
        val nextSpaces = !_uiState.value.editorInsertSpaces
        setEditorIndent(insertSpaces = nextSpaces, tabSize = _uiState.value.editorTabSize)
    }

    fun setEditorIndent(insertSpaces: Boolean, tabSize: Int) {
        val clampedTabSize = tabSize.coerceIn(2, 8)
        _uiState.update {
            it.copy(
                editorInsertSpaces = insertSpaces,
                editorTabSize = clampedTabSize
            )
        }
        viewModelScope.launch {
            preferencesRepository?.setEditorInsertSpaces(insertSpaces)
            preferencesRepository?.setEditorTabSize(clampedTabSize)
        }
    }

    fun toggleSearchEverywhereIncludeIgnored() {
        val next = !_uiState.value.searchEverywhereIncludeIgnored
        _uiState.update { it.copy(searchEverywhereIncludeIgnored = next) }
        refreshSearchEverywhere(_uiState.value.searchEverywhereQuery)
        if (_uiState.value.searchEverywhereQuery.trim().length >= 2) {
            runSearchEverywhereText(_uiState.value.searchEverywhereQuery)
        }
    }

    fun refreshSearchEverywhere(query: String = _uiState.value.searchEverywhereQuery) {
        val includeIgnored = _uiState.value.searchEverywhereIncludeIgnored
        val rawNodes = indexedFilesCache + treeChildrenCache.values.flatten() + _uiState.value.allProjectFiles
        val allKnown = rawNodes
            .asSequence()
            .filter { !it.isDirectory }
            .filter { node ->
                includeIgnored || (!ProjectTreeEngine.isHiddenOrIgnored(node) && !ProjectTreeEngine.isHiddenOrIgnoredPath(node.relativePath))
            }
            .distinctBy { it.relativePath }
            .toList()
        val ranked = ProjectSearchEngine.rankFilesForSearchEverywhere(
            allNodes = allKnown,
            recentPaths = recentlyOpenedPaths.toList(),
            query = query,
            limit = 60
        )
        _uiState.update { it.copy(searchEverywhereQuery = query, searchEverywhereResults = ranked) }
    }

    fun runSearchEverywhereText(query: String) {
        val trimmed = query.trim()
        searchEverywhereTextJob?.cancel()
        if (trimmed.length < 2) {
            _uiState.update {
                it.copy(searchEverywhereTextResults = emptyList(), searchEverywhereSearchingText = false)
            }
            return
        }
        val state = _uiState.value
        searchEverywhereTextJob = viewModelScope.launch {
            val storage = repository.resolveProjectStorage(state.activeProjectId) ?: return@launch
            _uiState.update { it.copy(searchEverywhereSearchingText = true) }
            ProjectSearchEngine.searchInProjectFiles(
                storage = storage,
                query = trimmed,
                matchCase = false,
                wholeWord = false,
                isRegex = false,
                includeIgnored = state.searchEverywhereIncludeIgnored || state.showHiddenFiles,
                maxFileResults = 25
            ).fold(
                onSuccess = { list ->
                    _uiState.update {
                        it.copy(searchEverywhereSearchingText = false, searchEverywhereTextResults = list)
                    }
                },
                onFailure = {
                    _uiState.update {
                        it.copy(searchEverywhereSearchingText = false, searchEverywhereTextResults = emptyList())
                    }
                }
            )
        }
    }

    fun updateFindInFilesQuery(query: String) {
        _uiState.update { it.copy(findInFilesQuery = query, findInFilesError = null) }
    }

    fun updateFindInFilesReplaceText(text: String) {
        _uiState.update { it.copy(findInFilesReplaceText = text) }
    }

    fun updateFindInFilesFilter(filter: String) {
        _uiState.update { it.copy(findInFilesFilter = filter) }
    }

    fun updateFindInFilesScope(scope: FindInFilesScope) {
        _uiState.update { it.copy(findInFilesScope = scope, findInFilesError = null) }
    }

    fun updateFindInFilesDirectory(directory: String) {
        _uiState.update { it.copy(findInFilesDirectory = directory, findInFilesError = null) }
    }

    fun toggleFindInFilesMatchCase() {
        _uiState.update { it.copy(findInFilesMatchCase = !it.findInFilesMatchCase) }
    }

    fun toggleFindInFilesWholeWord() {
        _uiState.update { it.copy(findInFilesWholeWord = !it.findInFilesWholeWord) }
    }

    fun toggleFindInFilesRegex() {
        _uiState.update { it.copy(findInFilesRegex = !it.findInFilesRegex) }
    }

    suspend fun loadFileContextPreview(
        relativePath: String,
        centerLine: Int,
        radius: Int = 2
    ): List<Pair<Int, String>> {
        val openContent = _uiState.value.openTabs.firstOrNull { it.relativePath == relativePath }?.content
        val rawContent = if (openContent != null) {
            openContent
        } else {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId) ?: return emptyList()
            withContext(Dispatchers.IO) {
                storage.readFile(relativePath, ProjectStorageOperations.DEFAULT_MAX_EDITOR_BYTES)
                    .getOrNull()
                    ?.takeIf { !it.isBinary && !it.isTooLarge }
                    ?.content
            } ?: return emptyList()
        }
        val lines = rawContent.split('\n')
        if (lines.isEmpty()) return emptyList()
        val startLine = (centerLine - radius).coerceAtLeast(1)
        val endLine = (centerLine + radius).coerceAtMost(lines.size)
        return (startLine..endLine).map { ln ->
            ln to lines[ln - 1].trimEnd('\r')
        }
    }

    fun runFindInFiles() {
        val state = _uiState.value
        if (state.findInFilesQuery.isEmpty()) return
        findInFilesJob?.cancel()
        findInFilesJob = viewModelScope.launch {
            if (state.findInFilesScope == FindInFilesScope.OPEN_FILES) {
                val tabs = state.openTabs.filter { !it.readResult.isBinary }
                val globRegexes = ProjectSearchEngine.parseGlobFilters(state.findInFilesFilter)
                _uiState.update {
                    it.copy(
                        findInFilesScanning = true,
                        findInFilesScannedCount = tabs.size,
                        findInFilesError = null,
                        findInFilesResults = emptyList(),
                        findInFilesSkippedIgnoredCount = 0
                    )
                }
                val results = mutableListOf<ProjectSearchFileResult>()
                var errMsg: String? = null
                withContext(Dispatchers.Default) {
                    for (tab in tabs) {
                        if (!ProjectSearchEngine.matchesFileFilter(tab.fileNode, globRegexes)) continue
                        val res = ProjectSearchEngine.findMatchesInContent(
                            content = tab.content,
                            query = state.findInFilesQuery,
                            matchCase = state.findInFilesMatchCase,
                            wholeWord = state.findInFilesWholeWord,
                            isRegex = state.findInFilesRegex
                        )
                        if (res.isFailure) {
                            errMsg = res.exceptionOrNull()?.message ?: "Search failed"
                            break
                        }
                        val matches = res.getOrNull().orEmpty()
                        if (matches.isNotEmpty()) {
                            results.add(
                                ProjectSearchFileResult(
                                    relativePath = tab.relativePath,
                                    fileName = tab.fileNode.name,
                                    matches = matches
                                )
                            )
                        }
                    }
                }
                _uiState.update {
                    it.copy(
                        findInFilesScanning = false,
                        findInFilesResults = if (errMsg == null) results else emptyList(),
                        findInFilesError = errMsg
                    )
                }
                return@launch
            }

            val storage = repository.resolveProjectStorage(state.activeProjectId) ?: return@launch
            _uiState.update {
                it.copy(
                    findInFilesScanning = true,
                    findInFilesScannedCount = 0,
                    findInFilesError = null,
                    findInFilesResults = emptyList(),
                    findInFilesSkippedIgnoredCount = 0
                )
            }
            val startDir = if (state.findInFilesScope == FindInFilesScope.DIRECTORY) {
                state.findInFilesDirectory.trim().trim('/')
            } else {
                ""
            }
            ProjectSearchEngine.searchInProjectFilesWithStats(
                storage = storage,
                query = state.findInFilesQuery,
                matchCase = state.findInFilesMatchCase,
                wholeWord = state.findInFilesWholeWord,
                isRegex = state.findInFilesRegex,
                fileFilterGlobs = state.findInFilesFilter,
                includeIgnored = state.showHiddenFiles,
                targetDirectory = startDir,
                onProgress = { scanned ->
                    _uiState.update { it.copy(findInFilesScannedCount = scanned) }
                }
            ).fold(
                onSuccess = { outcome ->
                    _uiState.update {
                        it.copy(
                            findInFilesScanning = false,
                            findInFilesResults = outcome.files,
                            findInFilesSkippedIgnoredCount = outcome.skippedIgnoredFolders
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            findInFilesScanning = false,
                            findInFilesError = err.message ?: "Search failed"
                        )
                    }
                }
            )
        }
    }

    fun replaceAllInFoundFiles(targetPaths: List<String>) {
        if (targetPaths.isEmpty()) return
        val state = _uiState.value
        val projectId = state.activeProjectId
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(projectId) ?: return@launch
            _uiState.update { it.copy(findInFilesScanning = true) }
            // Save local history snapshots before bulk replace
            withContext(Dispatchers.IO) {
                for (path in targetPaths.distinct()) {
                    val existing = storage.readFile(path, ProjectStorageOperations.DEFAULT_MAX_EDITOR_BYTES).getOrNull()
                    if (existing != null && !existing.isBinary && !existing.isTooLarge) {
                        localHistoryManager.saveSnapshotBeforeWrite(projectId, path, existing.content)
                    }
                }
            }
            ProjectSearchEngine.replaceInProjectFiles(
                storage = storage,
                targetRelativePaths = targetPaths,
                query = state.findInFilesQuery,
                replacement = state.findInFilesReplaceText,
                matchCase = state.findInFilesMatchCase,
                wholeWord = state.findInFilesWholeWord,
                isRegex = state.findInFilesRegex
            ).fold(
                onSuccess = { summary ->
                    val errNote = if (summary.errors.isNotEmpty()) " (${summary.errors.size} error(s))" else ""
                    _uiState.update {
                        it.copy(
                            findInFilesScanning = false,
                            statusMessage = "Replaced ${summary.replacementsMade} match(es) in ${summary.filesModified} file(s)$errNote"
                        )
                    }
                    checkOpenTabsForExternalChanges(triggeredByAtonTool = null)
                    runFindInFiles()
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            findInFilesScanning = false,
                            findInFilesError = err.message ?: "Replace failed"
                        )
                    }
                }
            )
        }
    }

    fun getViewableUri(node: FileNode): Uri? {
        val proj = _uiState.value.project ?: return null
        return runCatching {
            fileManager.getViewableUriForNode(proj.displayPath, proj.treeUri, node)
        }.getOrNull()
    }

    fun createFile(name: String) = createFileInDir(_uiState.value.currentPath, name, NewFileTemplate.EMPTY)

    fun createFileInDir(parentDirRel: String, name: String, template: NewFileTemplate) {
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId)
            if (storage == null) {
                _uiState.update { it.copy(statusMessage = "Storage unavailable") }
                return@launch
            }
            val cleanDir = parentDirRel.trim('/')
            val path = if (cleanDir.isEmpty()) name else "$cleanDir/$name"
            val initialContent = template.renderContent(name)
            storage.createFile(path, initialContent).fold(
                onSuccess = { created ->
                    _uiState.update { it.copy(statusMessage = "Created ${created.name}") }
                    refreshTreeOnly(showSpinner = false)
                    revealPathInTree(created.relativePath)
                    openFile(created)
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusMessage = err.message ?: "Failed to create file") }
                }
            )
        }
    }

    fun createFolder(name: String) = createFolderInDir(_uiState.value.currentPath, name)

    fun createFolderInDir(parentDirRel: String, name: String) {
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId)
            if (storage == null) {
                _uiState.update { it.copy(statusMessage = "Storage unavailable") }
                return@launch
            }
            val cleanDir = parentDirRel.trim('/')
            val path = if (cleanDir.isEmpty()) name else "$cleanDir/$name"
            storage.createDirectory(path).fold(
                onSuccess = { created ->
                    _uiState.update { it.copy(statusMessage = "Created folder ${created.name}") }
                    refreshTreeOnly(showSpinner = false)
                    revealPathInTree(created.relativePath)
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusMessage = err.message ?: "Failed to create folder") }
                }
            )
        }
    }

    fun getSiblingNames(parentDirRel: String): Set<String> =
        treeChildrenCache[parentDirRel.trim('/')].orEmpty().mapTo(mutableSetOf()) { it.name }

    fun preloadSiblingNames(parentDirRel: String) {
        val clean = parentDirRel.trim('/')
        if (treeChildrenCache.containsKey(clean)) return
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId) ?: return@launch
            withContext(Dispatchers.IO) {
                storage.listFiles(clean, _uiState.value.sortOrder).onSuccess {
                    treeChildrenCache[clean] = it
                }
            }
        }
    }

    fun setClipboard(paths: List<String>, isCut: Boolean) {
        val clean = paths.map { it.trim('/') }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) return
        _uiState.update {
            it.copy(
                clipboardPaths = clean,
                clipboardIsCut = isCut,
                isMultiSelectMode = false,
                selectedPaths = emptySet(),
                statusMessage = if (isCut) "Ready to move ${clean.size} item(s)" else "Copied ${clean.size} item(s)"
            )
        }
    }

    fun pasteClipboardInto(destDirRel: String) {
        val state = _uiState.value
        val sources = state.clipboardPaths
        if (sources.isEmpty()) return
        val isCut = state.clipboardIsCut
        runCopyOrMoveBatch(
            title = if (isCut) "Moving items…" else "Copying items…",
            sources = sources,
            destDirRel = destDirRel,
            isMove = isCut,
            clearClipboardOnSuccess = isCut
        )
    }

    fun loadFoldersForMove() {
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId) ?: return@launch
            val folders = ProjectFileOpsEngine.listAllFoldersInProject(storage)
            _uiState.update { it.copy(availableMoveFolders = folders) }
        }
    }

    fun moveEntriesTo(sourcePaths: List<String>, destDirRel: String) {
        runCopyOrMoveBatch(
            title = "Moving items…",
            sources = sourcePaths,
            destDirRel = destDirRel,
            isMove = true,
            clearClipboardOnSuccess = false
        )
    }

    private fun runCopyOrMoveBatch(
        title: String,
        sources: List<String>,
        destDirRel: String,
        isMove: Boolean,
        clearClipboardOnSuccess: Boolean
    ) {
        activeBatchJob?.cancel()
        activeBatchJob = viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId)
            if (storage == null) {
                _uiState.update { it.copy(statusMessage = "Storage unavailable") }
                return@launch
            }
            val showProgress = sources.size > 1 || sources.any { path ->
                treeChildrenCache.values.flatten().firstOrNull { it.relativePath == path }?.isDirectory == true
            }
            if (showProgress) {
                _uiState.update {
                    it.copy(
                        batchProgressTitle = title,
                        batchProgress = FileOpProgress(0, sources.size, "")
                    )
                }
            }
            var applyToAllResolution: ConflictResolution? = null
            val result = ProjectFileOpsEngine.copyOrMoveEntries(
                storage = storage,
                sourcePaths = sources,
                destDirRelPath = destDirRel,
                isMove = isMove,
                conflictResolver = { _, destName ->
                    applyToAllResolution?.let { return@copyOrMoveEntries it }
                    val deferred = CompletableDeferred<Pair<ConflictResolution, Boolean>>()
                    pendingConflictDeferred = deferred
                    _uiState.update { it.copy(pendingConflictDestName = destName) }
                    val (resolution, applyToAll) = try {
                        deferred.await()
                    } finally {
                        pendingConflictDeferred = null
                        _uiState.update { it.copy(pendingConflictDestName = null) }
                    }
                    if (applyToAll) {
                        applyToAllResolution = resolution
                    }
                    resolution
                },
                onProgress = { progress ->
                    if (showProgress) {
                        _uiState.update { it.copy(batchProgress = progress) }
                    }
                }
            )
            _uiState.update {
                it.copy(
                    batchProgressTitle = null,
                    batchProgress = null,
                    isMultiSelectMode = false,
                    selectedPaths = emptySet(),
                    clipboardPaths = if (clearClipboardOnSuccess && result.succeededPaths.isNotEmpty()) emptyList() else it.clipboardPaths,
                    clipboardIsCut = if (clearClipboardOnSuccess && result.succeededPaths.isNotEmpty()) false else it.clipboardIsCut,
                    statusMessage = result.summaryMessage
                )
            }
            if (isMove && result.movedMappings.isNotEmpty()) {
                scheduleUndoAction(
                    UndoableFileAction.MoveEntries(
                        label = "Moved ${result.movedMappings.size} item(s)",
                        movedPairs = result.movedMappings
                    )
                )
            }
            refreshTreeOnly(showSpinner = false)
            indexProject(_uiState.value.activeProjectId)
        }
    }

    fun resolvePasteConflict(resolution: ConflictResolution, applyToAll: Boolean = false) {
        pendingConflictDeferred?.complete(resolution to applyToAll)
    }

    fun cancelBatchOperation() {
        activeBatchJob?.cancel()
        pendingConflictDeferred?.complete(ConflictResolution.SKIP to false)
        _uiState.update {
            it.copy(
                batchProgressTitle = null,
                batchProgress = null,
                pendingConflictDestName = null,
                statusMessage = "Operation cancelled"
            )
        }
    }

    fun duplicateNode(node: FileNode) {
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId) ?: return@launch
            ProjectFileOpsEngine.duplicateEntry(storage, node.relativePath).fold(
                onSuccess = { copyNode ->
                    _uiState.update { it.copy(statusMessage = "Duplicated as ${copyNode.name}") }
                    refreshTreeOnly(showSpinner = false)
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusMessage = err.message ?: "Duplicate failed") }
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
                onSuccess = { renamed ->
                    _uiState.update { it.copy(statusMessage = "Renamed to $newName") }
                    scheduleUndoAction(
                        UndoableFileAction.RenameEntry(
                            label = "Renamed '${node.name}' to '$newName'",
                            currentRelativePath = renamed.relativePath,
                            originalName = node.name
                        )
                    )
                    refreshTreeOnly(showSpinner = false)
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusMessage = err.message ?: "Rename failed") }
                }
            )
        }
    }

    fun prepareDeleteCounts(targets: List<FileNode>) {
        val dirs = targets.filter { it.isDirectory }
        if (dirs.isEmpty()) {
            _uiState.update { it.copy(folderItemCountsForDelete = emptyMap()) }
            return
        }
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId) ?: return@launch
            val counts = mutableMapOf<String, Pair<Int, Int>>()
            for (dir in dirs) {
                val props = ProjectFileOpsEngine.collectEntryProperties(storage, dir, _uiState.value.project?.displayPath)
                counts[dir.relativePath] = props.fileCount to props.folderCount
            }
            _uiState.update { it.copy(folderItemCountsForDelete = counts) }
        }
    }

    fun deleteNode(node: FileNode) = deleteEntriesWithUndo(listOf(node))

    fun deleteEntriesWithUndo(targets: List<FileNode>) {
        if (targets.isEmpty()) return
        activeBatchJob?.cancel()
        activeBatchJob = viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId)
            if (storage == null) {
                _uiState.update { it.copy(statusMessage = "Storage unavailable") }
                return@launch
            }
            val showProgress = targets.size > 1 || targets.any { it.isDirectory }
            if (showProgress) {
                _uiState.update {
                    it.copy(
                        batchProgressTitle = "Deleting items…",
                        batchProgress = FileOpProgress(0, targets.size, targets.first().name)
                    )
                }
            }
            val (result, trashMeta) = ProjectFileOpsEngine.deleteWithTrashBackup(
                storage = storage,
                relativePaths = targets.map { it.relativePath },
                trashRootDir = trashRootDir(),
                onProgress = { p ->
                    if (showProgress) _uiState.update { it.copy(batchProgress = p) }
                }
            )
            _uiState.update {
                it.copy(
                    batchProgressTitle = null,
                    batchProgress = null,
                    isMultiSelectMode = false,
                    selectedPaths = emptySet(),
                    folderItemCountsForDelete = emptyMap()
                )
            }
            if (trashMeta != null && result.succeededPaths.isNotEmpty()) {
                val label = if (targets.size == 1) "Deleted ${targets.first().name}" else "Deleted ${result.succeededPaths.size} items"
                scheduleUndoAction(UndoableFileAction.DeleteTrash(label, trashMeta))
            } else {
                _uiState.update { it.copy(statusMessage = result.summaryMessage) }
            }
            refreshTreeOnly(showSpinner = false)
            indexProject(_uiState.value.activeProjectId)
        }
    }

    private fun scheduleUndoAction(action: UndoableFileAction) {
        undoExpiryJob?.cancel()
        _uiState.update { it.copy(pendingUndoAction = action) }
        undoExpiryJob = viewModelScope.launch {
            delay(30_000L)
            if (action is UndoableFileAction.DeleteTrash) {
                withContext(Dispatchers.IO) { action.metadata.trashDir.deleteRecursively() }
            }
            _uiState.update { state ->
                if (state.pendingUndoAction == action) state.copy(pendingUndoAction = null) else state
            }
        }
    }

    fun dismissUndoAction() {
        val cur = _uiState.value.pendingUndoAction
        undoExpiryJob?.cancel()
        if (cur is UndoableFileAction.DeleteTrash) {
            viewModelScope.launch(Dispatchers.IO) { cur.metadata.trashDir.deleteRecursively() }
        }
        _uiState.update { it.copy(pendingUndoAction = null) }
    }

    fun undoLastFileAction() {
        val action = _uiState.value.pendingUndoAction ?: return
        undoExpiryJob?.cancel()
        _uiState.update { it.copy(pendingUndoAction = null) }
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId)
            if (storage == null) {
                _uiState.update { it.copy(statusMessage = "Storage unavailable for undo") }
                return@launch
            }
            when (action) {
                is UndoableFileAction.DeleteTrash -> {
                    ProjectFileOpsEngine.restoreFromTrash(storage, action.metadata).fold(
                        onSuccess = { count ->
                            _uiState.update { it.copy(statusMessage = "Restored $count item(s)") }
                        },
                        onFailure = { err ->
                            _uiState.update { it.copy(statusMessage = err.message ?: "Restore failed") }
                        }
                    )
                }
                is UndoableFileAction.RenameEntry -> {
                    storage.renameFile(action.currentRelativePath, action.originalName).fold(
                        onSuccess = {
                            _uiState.update { it.copy(statusMessage = "Restored name '${action.originalName}'") }
                        },
                        onFailure = { err ->
                            _uiState.update { it.copy(statusMessage = err.message ?: "Undo rename failed") }
                        }
                    )
                }
                is UndoableFileAction.MoveEntries -> {
                    val byOrigParent = action.movedPairs.groupBy({ it.second }, { it.first })
                    var restored = 0
                    for ((origParent, newPaths) in byOrigParent) {
                        val res = ProjectFileOpsEngine.copyOrMoveEntries(
                            storage = storage,
                            sourcePaths = newPaths,
                            destDirRelPath = origParent,
                            isMove = true,
                            conflictResolver = { _, _ -> ConflictResolution.KEEP_BOTH }
                        )
                        restored += res.succeededPaths.size
                    }
                    _uiState.update { it.copy(statusMessage = "Moved back $restored item(s)") }
                }
            }
            refreshTreeOnly(showSpinner = false)
            indexProject(_uiState.value.activeProjectId)
        }
    }

    fun inspectNodeProperties(node: FileNode) {
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId) ?: return@launch
            val summary = ProjectFileOpsEngine.collectEntryProperties(
                storage = storage,
                node = node,
                projectRootPath = _uiState.value.project?.displayPath
            )
            _uiState.update { it.copy(propertiesSummary = summary) }
        }
    }

    fun dismissProperties() {
        _uiState.update { it.copy(propertiesSummary = null) }
    }

    fun resolveAbsolutePath(relativePath: String): String {
        val root = _uiState.value.project?.displayPath
        return ProjectFileOpsEngine.resolveAbsolutePath(root, relativePath)
    }

    fun enterMultiSelect(initialNode: FileNode) {
        _uiState.update {
            it.copy(
                isMultiSelectMode = true,
                selectedPaths = setOf(initialNode.relativePath)
            )
        }
    }

    fun toggleSelectNode(node: FileNode) {
        _uiState.update { state ->
            val next = if (node.relativePath in state.selectedPaths) {
                state.selectedPaths - node.relativePath
            } else {
                state.selectedPaths + node.relativePath
            }
            state.copy(selectedPaths = next)
        }
    }

    fun selectAllVisibleNodes() {
        val state = _uiState.value
        val visiblePaths = when (state.treeViewMode) {
            ProjectTreeViewMode.PROJECT -> state.treeRows.mapNotNull { it.node?.relativePath }.toSet()
            ProjectTreeViewMode.FILES -> state.allProjectFiles.map { it.relativePath }.toSet()
            ProjectTreeViewMode.RECENT_FILES -> state.recentFiles.map { it.relativePath }.toSet()
            ProjectTreeViewMode.CHANGES -> state.changedFiles.map { it.relativePath }.toSet()
        }
        _uiState.update { it.copy(selectedPaths = visiblePaths) }
    }

    fun exitMultiSelect() {
        _uiState.update { it.copy(isMultiSelectMode = false, selectedPaths = emptySet()) }
    }

    fun selectedFileNodes(): List<FileNode> {
        val state = _uiState.value
        val selected = state.selectedPaths
        if (selected.isEmpty()) return emptyList()
        val byPath = LinkedHashMap<String, FileNode>()
        treeChildrenCache.values.flatten().forEach { byPath[it.relativePath] = it }
        indexedFilesCache.forEach { byPath.putIfAbsent(it.relativePath, it) }
        state.recentFiles.forEach { byPath.putIfAbsent(it.relativePath, it) }
        state.changedFiles.forEach { byPath.putIfAbsent(it.relativePath, it) }
        return selected.mapNotNull { byPath[it] }
    }

    /**
     * Opens the embedded IDE terminal and changes its working directory to the
     * folder represented by [node] (the project root when null). The UI is
     * responsible for selecting the Terminal bottom tab before calling this.
     */
    fun openDirectoryInTerminal(node: FileNode?) {
        val proj = _uiState.value.project
        val workDir = if (node == null || proj == null || proj.treeUri.isNotBlank()) {
            proj?.displayPath
        } else {
            val targetRel = if (node.isDirectory) node.relativePath else node.relativePath.substringBeforeLast('/', "")
            ProjectFileOpsEngine.resolveAbsolutePath(proj.displayPath, targetRel)
        }
        openTerminalInDirectory(workDir)
    }

    /** Points the embedded IDE terminal at [dir] and changes into it. */
    fun openTerminalInDirectory(dir: String?) {
        if (dir.isNullOrBlank()) return
        runIdeTerminalCommand("cd ${IdeRunConfigManager.shellQuoteArg(dir)}")
    }

    fun revealInSystemFiles(node: FileNode?) {
        val proj = _uiState.value.project ?: return
        val targetRel = when {
            node == null -> ""
            node.isDirectory -> node.relativePath
            else -> node.relativePath.substringBeforeLast('/', "")
        }
        val abs = ProjectFileOpsEngine.resolveAbsolutePath(proj.displayPath, targetRel)
        fileManager.openFolderInSystemFiles(abs).onFailure { err ->
            _uiState.update { it.copy(statusMessage = err.message ?: "Unable to open in Files app") }
        }
    }

    fun askAtonAboutPaths(relativePaths: List<String>, snippet: String? = null, onOpenSession: (String) -> Unit) {
        val proj = _uiState.value.project ?: return
        val draft = buildString {
            relativePaths.forEach { rel ->
                append("@").append(rel).append(' ')
            }
            if (!snippet.isNullOrBlank()) {
                append("\n```\n").append(snippet.trim()).append("\n```")
            }
        }.trim()
        viewModelScope.launch {
            val existingSession = _uiState.value.projectSessions.firstOrNull()
            val sessionId = if (existingSession != null) {
                existingSession.id
            } else {
                repository.touchProject(proj.id)
                val prefs = preferencesRepository?.preferencesFlow?.first()
                val providerId = prefs?.defaultProviderId?.ifBlank { "anthropic" } ?: "anthropic"
                val modelId = prefs?.defaultModelId.orEmpty()
                repository.createSession(
                    title = proj.name,
                    project = proj,
                    providerId = providerId,
                    modelId = modelId,
                    agentMode = AgentMode.BUILD
                ).id
            }
            repository.queueComposerDraft(sessionId, draft)
            onOpenSession(sessionId)
        }
    }

    fun askAtonWithEditorAction(
        actionLabel: String?,
        relativePath: String,
        selectedCode: String,
        startLine: Int,
        endLine: Int,
        onOpenSession: (String) -> Unit
    ) {
        val proj = _uiState.value.project ?: return
        val draft = EditorChatBridge.formatAskAtonDraft(
            actionLabel = actionLabel,
            relativePath = relativePath,
            selectedCode = selectedCode,
            startLine = startLine,
            endLine = endLine
        )
        viewModelScope.launch {
            val existingSession = _uiState.value.projectSessions.firstOrNull()
            val sessionId = if (existingSession != null) {
                existingSession.id
            } else {
                repository.touchProject(proj.id)
                val prefs = preferencesRepository?.preferencesFlow?.first()
                val providerId = prefs?.defaultProviderId?.ifBlank { "anthropic" } ?: "anthropic"
                val modelId = prefs?.defaultModelId.orEmpty()
                repository.createSession(
                    title = proj.name,
                    project = proj,
                    providerId = providerId,
                    modelId = modelId,
                    agentMode = AgentMode.BUILD
                ).id
            }
            repository.queueComposerDraft(sessionId, draft)
            onOpenSession(sessionId)
        }
    }

    fun exportEntriesZip(
        relativePaths: List<String>,
        outputStream: java.io.OutputStream,
        onFinished: (Result<Int>) -> Unit
    ) {
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId)
            if (storage == null) {
                onFinished(Result.failure(IllegalStateException("Storage unavailable")))
                return@launch
            }
            val res = ProjectFileOpsEngine.exportEntriesAsZip(storage, relativePaths, outputStream)
            onFinished(res)
        }
    }

    fun prepareShareNodes(nodes: List<FileNode>, onReady: (android.content.Intent) -> Unit) {
        if (nodes.isEmpty()) return
        if (nodes.size == 1 && !nodes.first().isDirectory) {
            prepareShareFile(nodes.first(), onReady)
            return
        }
        viewModelScope.launch {
            runCatching {
                val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId)
                    ?: error("Storage unavailable")
                val cacheDir = java.io.File(fileManager.getAppCacheDir(), "shared_files").apply { mkdirs() }
                val archiveName = if (nodes.size == 1) "${nodes.first().name}.zip" else "${_uiState.value.project?.name ?: "files"}-selection.zip"
                val zipFile = java.io.File(cacheDir, archiveName)
                zipFile.outputStream().use { out ->
                    ProjectFileOpsEngine.exportEntriesAsZip(
                        storage = storage,
                        relativePaths = nodes.map { it.relativePath },
                        outputStream = out
                    ).getOrThrow()
                }
                val shareUri = fileManager.getShareableUriForLocalFile(zipFile)
                android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "application/zip"
                    putExtra(android.content.Intent.EXTRA_STREAM, shareUri)
                    putExtra(android.content.Intent.EXTRA_SUBJECT, archiveName)
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }.onSuccess { intent ->
                onReady(intent)
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: "Unable to share archive") }
            }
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

    // =========================================================================
    // PHASE 4: Run Configurations, Embedded Terminal, Problems Scan & Git Panel
    // =========================================================================

    fun selectRunConfig(configId: String) {
        _uiState.update { it.copy(selectedRunConfigId = configId) }
    }

    fun addCustomRunConfig(
        name: String,
        command: String,
        workingDirRelPath: String = "",
        targetType: IdeRunTargetType = IdeRunTargetType.SHELL_COMMAND
    ) {
        val cleanName = name.trim()
        val cleanCmd = command.trim()
        if (cleanName.isEmpty() || (cleanCmd.isEmpty() && targetType != IdeRunTargetType.HTML_PREVIEW)) {
            reportStatus("Provide a name and command for the run configuration")
            return
        }
        val newCfg = IdeRunConfig(
            id = "custom_${java.util.UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            command = cleanCmd,
            workingDirRelPath = workingDirRelPath.trim().trim('/'),
            targetType = targetType,
            isCustom = true
        )
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId) ?: return@launch
            val customUpdated = _uiState.value.runConfigs.filter { it.isCustom } + newCfg
            IdeRunConfigManager.saveCustomRunConfigs(storage, customUpdated).onFailure { err ->
                reportStatus(err.message ?: "Failed to save .aton/run.json")
            }
            val knownFiles = (indexedFilesCache + treeChildrenCache.values.flatten()).distinctBy { it.relativePath }
            val reloaded = IdeRunConfigManager.loadProjectRunConfigs(
                storage = storage,
                knownFiles = knownFiles,
                activeFilePath = _uiState.value.activeTabPath
            )
            _uiState.update {
                it.copy(
                    runConfigs = reloaded,
                    selectedRunConfigId = newCfg.id,
                    statusMessage = "Saved run configuration '${newCfg.name}'"
                )
            }
            refreshTreeOnly(showSpinner = false)
        }
    }

    fun deleteCustomRunConfig(configId: String) {
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(_uiState.value.activeProjectId) ?: return@launch
            val remainingCustom = _uiState.value.runConfigs.filter { it.isCustom && it.id != configId }
            IdeRunConfigManager.saveCustomRunConfigs(storage, remainingCustom)
            val knownFiles = (indexedFilesCache + treeChildrenCache.values.flatten()).distinctBy { it.relativePath }
            val reloaded = IdeRunConfigManager.loadProjectRunConfigs(
                storage = storage,
                knownFiles = knownFiles,
                activeFilePath = _uiState.value.activeTabPath
            )
            _uiState.update {
                it.copy(
                    runConfigs = reloaded,
                    selectedRunConfigId = reloaded.firstOrNull()?.id
                )
            }
        }
    }

    fun runSelectedConfiguration(
        onOpenHtmlPreview: (FileNode) -> Unit = {}
    ) {
        val config = _uiState.value.selectedRunConfig ?: IdeRunConfig(
            id = "auto_ls",
            name = "Inspect files",
            command = "ls -la",
            targetType = IdeRunTargetType.SHELL_COMMAND
        )
        val project = _uiState.value.project
        if (config.targetType == IdeRunTargetType.HTML_PREVIEW) {
            val targetPath = config.command.trim().trim('/')
            val known = (indexedFilesCache + treeChildrenCache.values.flatten())
            val node = known.firstOrNull { it.relativePath.equals(targetPath, ignoreCase = true) }
                ?: FileNode(
                    name = targetPath.substringAfterLast('/'),
                    relativePath = targetPath,
                    uriString = "",
                    isDirectory = false,
                    sizeBytes = 0L,
                    extension = targetPath.substringAfterLast('.', "html"),
                    lastModified = 0L
                )
            appendRunLogLine("Opening ${node.relativePath} in external browser preview…", isSystem = true)
            onOpenHtmlPreview(node)
            return
        }

        val effectiveCommand = IdeRunConfigManager.buildCommandWithEnv(config.command, config.env)

        if (_uiState.value.isRunActive) {
            reportStatus("A Run process is already active. Stop it first.")
            return
        }

        runExecutionJob?.cancel()
        runExecutionJob = viewModelScope.launch {
            val engine = repository.terminalEngine
            val projectId = _uiState.value.activeProjectId
            val runSession = runTerminalSessionId?.let { engine.sessionManager.getSession(it) }
                ?: engine.createNewSession(title = "Run · ${project?.name ?: "Project"}", projectId = projectId)
                    .also { runTerminalSessionId = it.id }

            val workDirOverride = resolvePosixRunWorkingDir(project, config.workingDirRelPath)
            val startLogs = listOf(
                IdeRunLogLine(
                    id = java.util.UUID.randomUUID().toString(),
                    text = "▶ [${config.name}] $ $effectiveCommand",
                    isSystem = true
                )
            )
            val safNote = if (project != null && project.treeUri.isNotBlank()) {
                listOf(
                    IdeRunLogLine(
                        id = java.util.UUID.randomUUID().toString(),
                        text = "SAF folder uses content:// URIs; POSIX commands run inside ATON's sandbox.",
                        isSystem = true
                    )
                )
            } else emptyList()

            _uiState.update {
                it.copy(
                    runOutputLines = (it.runOutputLines + startLogs + safNote).takeLast(600),
                    isRunActive = true,
                    runStartedAtMs = System.currentTimeMillis(),
                    runExitCode = null,
                    runDurationMs = null
                )
            }

            val result = engine.executeCommand(
                rawCommand = effectiveCommand,
                terminalSessionId = runSession.id,
                workingDirectoryOverride = workDirOverride,
                projectId = projectId,
                timeoutSecondsOverride = 120,
                initiatedByAgent = false,
                onEvent = { ev ->
                    when (ev) {
                        is TerminalEvent.StdoutChunk -> {
                            ev.text.lines().forEach { line ->
                                appendRunLogLine(line, isStderr = false)
                            }
                        }
                        is TerminalEvent.StderrChunk -> {
                            ev.text.lines().forEach { line ->
                                appendRunLogLine(line, isStderr = true)
                            }
                        }
                        is TerminalEvent.TimedOut -> {
                            appendRunLogLine("Process timed out after ${ev.timeoutMs / 1000}s.", isStderr = true, isSystem = true)
                        }
                        is TerminalEvent.Cancelled -> {
                            appendRunLogLine("Process cancelled.", isSystem = true)
                        }
                        is TerminalEvent.ProcessFailed -> {
                            appendRunLogLine(ev.errorMessage, isStderr = true)
                        }
                        else -> Unit
                    }
                },
                approvalRequester = { req -> requestTerminalApprovalFromUser(req) }
            )

            val summaryLine = buildString {
                append("■ Process finished (")
                append(result.status)
                result.exitCode?.let { append(", exit code $it") }
                append(", ${result.durationMs}ms)")
            }
            if (!result.errorMessage.isNullOrBlank() &&
                _uiState.value.runOutputLines.lastOrNull()?.text != result.errorMessage
            ) {
                appendRunLogLine(result.errorMessage, isStderr = true)
            }
            appendRunLogLine(summaryLine, isSystem = true)
            _uiState.update {
                it.copy(
                    isRunActive = false,
                    runStartedAtMs = null,
                    runExitCode = result.exitCode,
                    runDurationMs = result.durationMs
                )
            }
            refreshTreeOnly(showSpinner = false)
        }
    }

    private fun resolvePosixRunWorkingDir(project: ProjectEntity?, relSubdir: String): String? {
        if (project == null || project.treeUri.isNotBlank() || project.displayPath.isBlank()) return null
        val root = com.atoncode.app.core.files.ProjectPathResolver.resolveAbsolutePath(project.displayPath) ?: return null
        val cleanSub = relSubdir.trim().trim('/')
        return if (cleanSub.isEmpty()) root else java.io.File(root, cleanSub).absolutePath
    }

    private fun appendRunLogLine(text: String, isStderr: Boolean = false, isSystem: Boolean = false) {
        val line = IdeRunLogLine(
            id = java.util.UUID.randomUUID().toString(),
            text = text,
            isStderr = isStderr,
            isSystem = isSystem
        )
        _uiState.update {
            it.copy(runOutputLines = (it.runOutputLines + line).takeLast(600))
        }
    }

    fun stopActiveRun() {
        val sid = runTerminalSessionId ?: return
        repository.terminalEngine.stopProcess(sid)
    }

    fun clearRunOutput() {
        _uiState.update { it.copy(runOutputLines = emptyList(), runStartedAtMs = null, runExitCode = null, runDurationMs = null) }
    }

    // Embedded Terminal Engine Integration

    private fun initializeIdeTerminalSession(projectId: String) {
        terminalSnapshotJob?.cancel()
        terminalSnapshotJob = viewModelScope.launch {
            val engine = repository.terminalEngine
            val existing = engine.sessionManager.listSessionSnapshots()
                .firstOrNull { it.projectId == projectId && it.id != runTerminalSessionId }
            val session = existing?.let { engine.sessionManager.getSession(it.id) }
                ?: engine.getOrCreateDefaultSession(projectId)
            val env = engine.detectEnvironment(session.id)
            val hasGit = env.devTools.any { it.name == "git" && it.isAvailable }
            _uiState.update {
                it.copy(
                    ideTerminalSessionId = session.id,
                    ideTerminalSnapshot = session.snapshot.value,
                    hasPosixGitBinary = hasGit
                )
            }
            session.snapshot.collect { snap ->
                _uiState.update { it.copy(ideTerminalSnapshot = snap) }
            }
        }
    }

    fun updateIdeTerminalCommandInput(text: String) {
        terminalHistoryCursor = -1
        _uiState.update { it.copy(ideTerminalCommandInput = text) }
    }

    fun updateIdeTerminalStdinInput(text: String) {
        _uiState.update { it.copy(ideTerminalStdinInput = text) }
    }

    fun runIdeTerminalCommand(overrideCommand: String? = null) {
        val raw = (overrideCommand ?: _uiState.value.ideTerminalCommandInput).trim()
        if (raw.isEmpty()) return
        val sessionId = _uiState.value.ideTerminalSessionId
        val engine = repository.terminalEngine

        if (raw == "clear") {
            sessionId?.let { engine.sessionManager.getSession(it)?.clearOutput() }
            terminalHistoryCursor = -1
            if (overrideCommand == null) {
                _uiState.update { it.copy(ideTerminalCommandInput = "") }
            }
            return
        }

        if (overrideCommand == null) {
            terminalHistoryCursor = -1
            _uiState.update { it.copy(ideTerminalCommandInput = "") }
        }

        val projectId = _uiState.value.activeProjectId
        viewModelScope.launch {
            engine.executeCommand(
                rawCommand = raw,
                terminalSessionId = sessionId,
                projectId = projectId,
                initiatedByAgent = false,
                approvalRequester = { req -> requestTerminalApprovalFromUser(req) }
            )
            refreshTreeOnly(showSpinner = false)
            refreshGitAndSyncStatus()
        }
    }

    fun sendIdeTerminalStdin() {
        val sessionId = _uiState.value.ideTerminalSessionId ?: return
        val text = _uiState.value.ideTerminalStdinInput
        if (text.isEmpty()) return
        if (repository.terminalEngine.sendInput(sessionId, text)) {
            _uiState.update { it.copy(ideTerminalStdinInput = "") }
        } else {
            reportStatus("Process stdin stream is closed or unavailable")
        }
    }

    fun stopIdeTerminalCommand() {
        val sessionId = _uiState.value.ideTerminalSessionId ?: return
        if (!repository.terminalEngine.stopProcess(sessionId)) {
            reportStatus("No running terminal command to stop")
        }
    }

    fun sendIdeTerminalCtrlC() {
        val sessionId = _uiState.value.ideTerminalSessionId ?: return
        val engine = repository.terminalEngine
        val session = engine.sessionManager.getSession(sessionId) ?: return
        if (engine.processManager.isRunning(sessionId)) {
            session.appendLine(com.atoncode.app.core.terminal.TerminalOutputType.SYSTEM, "^C")
            engine.stopProcess(sessionId)
        } else {
            _uiState.update { it.copy(ideTerminalCommandInput = "") }
        }
    }

    /**
     * Sends one byte sequence from the terminal extra-keys bar (Ctrl/Alt/arrows/
     * Tab/Esc) to the running process. When no process is running it appends to
     * the command draft instead, so "Ctrl+U" style edits still feel useful.
     */
    fun sendIdeTerminalSpecialKeys(data: String) {
        if (data.isEmpty()) return
        val sessionId = _uiState.value.ideTerminalSessionId ?: return
        val engine = repository.terminalEngine
        if (engine.processManager.isRunning(sessionId)) {
            engine.sendRawInput(sessionId, data)
            return
        }
        // No process: treat the bytes as ordinary text editing of the draft.
        when (data) {
            "\t" -> _uiState.update { it.copy(ideTerminalCommandInput = it.ideTerminalCommandInput + "  ") }
            "\u0015" -> _uiState.update { it.copy(ideTerminalCommandInput = "") } // Ctrl-U
            "\u007F", "\b" -> _uiState.update {
                it.copy(ideTerminalCommandInput = it.ideTerminalCommandInput.dropLast(1))
            }
            else -> {
                if (data[0] in ' '..'~') {
                    _uiState.update { it.copy(ideTerminalCommandInput = it.ideTerminalCommandInput + data) }
                }
            }
        }
    }

    fun navigateIdeTerminalHistory(up: Boolean) {
        val history = _uiState.value.ideTerminalSnapshot?.commandHistory.orEmpty()
        if (history.isEmpty()) return
        if (up) {
            val next = when {
                terminalHistoryCursor < 0 -> history.lastIndex
                terminalHistoryCursor > 0 -> terminalHistoryCursor - 1
                else -> 0
            }
            terminalHistoryCursor = next
            _uiState.update { it.copy(ideTerminalCommandInput = history[next]) }
        } else {
            if (terminalHistoryCursor < 0) return
            val next = terminalHistoryCursor + 1
            if (next >= history.size) {
                terminalHistoryCursor = -1
                _uiState.update { it.copy(ideTerminalCommandInput = "") }
            } else {
                terminalHistoryCursor = next
                _uiState.update { it.copy(ideTerminalCommandInput = history[next]) }
            }
        }
    }

    fun clearIdeTerminalOutput() {
        val sessionId = _uiState.value.ideTerminalSessionId ?: return
        repository.terminalEngine.sessionManager.getSession(sessionId)?.clearOutput()
    }

    private suspend fun requestTerminalApprovalFromUser(request: TerminalApprovalRequest): TerminalApprovalDecision {
        val deferred = CompletableDeferred<TerminalApprovalDecision>()
        pendingTerminalApprovalDeferred = deferred
        _uiState.update { it.copy(pendingTerminalApproval = request) }
        return try {
            deferred.await()
        } finally {
            pendingTerminalApprovalDeferred = null
            _uiState.update { it.copy(pendingTerminalApproval = null) }
        }
    }

    fun resolveTerminalApproval(decision: TerminalApprovalDecision) {
        pendingTerminalApprovalDeferred?.complete(decision)
        pendingTerminalApprovalDeferred = null
        _uiState.update { it.copy(pendingTerminalApproval = null) }
    }

    // Project-Wide Problems Analyzer

    fun scanProjectProblems() {
        val state = _uiState.value
        val projectId = state.activeProjectId
        projectProblemsJob?.cancel()
        projectProblemsJob = viewModelScope.launch {
            val storage = repository.resolveProjectStorage(projectId) ?: return@launch
            _uiState.update { it.copy(projectDiagnosticsScanning = true) }
            val knownFiles = (indexedFilesCache + treeChildrenCache.values.flatten()).distinctBy { it.relativePath }
            val openOverrides = _uiState.value.openTabs
                .filter { !it.readResult.isBinary && it.fileSizeMode == FileSizeMode.EDITABLE }
                .associate { it.relativePath to it.content }
            val scanResult = ProjectProblemsScanner.scanProject(
                storage = storage,
                knownFiles = knownFiles,
                openTabOverrides = openOverrides,
                includeIgnored = _uiState.value.showHiddenFiles
            )
            _uiState.update {
                it.copy(
                    projectDiagnostics = scanResult.items,
                    projectDiagnosticsScannedFiles = scanResult.scannedFileCount,
                    projectDiagnosticsScanning = false
                )
            }
        }
    }

    // Interactive Git Diff / Status / Commit Panel

    fun updateGitCommitMessageDraft(message: String) {
        _uiState.update { it.copy(gitCommitMessageDraft = message) }
    }

    fun refreshGitAndSyncStatus() {
        val projectId = _uiState.value.activeProjectId
        viewModelScope.launch {
            refreshGitStatusesOnly()
            val storage = repository.resolveProjectStorage(projectId)
            val syncStatus = if (storage != null) {
                repository.gitHubRepository.commitManager.inspectWorkspaceSyncStatus(storage).getOrNull()
                    ?.takeIf { it.isSynced }
            } else null
            _uiState.update { it.copy(gitHubSyncStatus = syncStatus) }
        }
    }

    fun openGitDiff(relativePath: String) {
        val state = _uiState.value
        val projectId = state.activeProjectId
        viewModelScope.launch {
            val openTab = state.openTabs.firstOrNull { it.relativePath == relativePath }
            val storage = repository.resolveProjectStorage(projectId)
            val workingContent = openTab?.content ?: run {
                if (storage == null) return@launch
                val read = withContext(Dispatchers.IO) {
                    storage.readFile(relativePath, ProjectStorageOperations.DEFAULT_MAX_EDITOR_BYTES).getOrNull()
                }
                if (read == null || read.isBinary || read.isTooLarge) {
                    reportStatus("Cannot diff binary or oversized file '$relativePath'")
                    return@launch
                }
                read.content
            }
            val localRoot = resolveLocalProjectRootDir(state.project)
            val baseContent = if (openTab?.gitBaseContent != null) {
                openTab.gitBaseContent
            } else {
                GitLightInspector.readIndexBaseContent(localRoot, relativePath)
            }
            _uiState.update {
                it.copy(diffDialogData = Triple(relativePath, baseContent, workingContent))
            }
        }
    }

    suspend fun loadGitUnifiedDiff(relativePath: String): String {
        val state = _uiState.value
        val openTab = state.openTabs.firstOrNull { it.relativePath == relativePath }
        val storage = repository.resolveProjectStorage(state.activeProjectId)
        val workingContent = openTab?.content ?: run {
            if (storage == null) return ""
            val read = withContext(Dispatchers.IO) {
                storage.readFile(relativePath, ProjectStorageOperations.DEFAULT_MAX_EDITOR_BYTES).getOrNull()
            }
            if (read == null || read.isBinary || read.isTooLarge) {
                return "Binary or oversized file ($relativePath)"
            }
            read.content
        }
        val localRoot = resolveLocalProjectRootDir(state.project)
        val baseContent = if (openTab?.gitBaseContent != null) {
            openTab.gitBaseContent
        } else {
            GitLightInspector.readIndexBaseContent(localRoot, relativePath)
        }
        val opType = if (baseContent == null) "CREATE" else "EDIT"
        return withContext(Dispatchers.Default) {
            DiffEngine.generateDiff(
                filePath = relativePath,
                beforeContent = baseContent,
                afterContent = workingContent,
                operationType = opType,
                contextLines = 2
            ).unifiedDiff
        }
    }

    fun stageAndCommitLocalGit(commitMessage: String) {
        stageAndCommitSelectedGit(commitMessage, emptySet())
    }

    fun stageAndCommitSelectedGit(commitMessage: String, selectedPaths: Set<String>) {
        val msg = commitMessage.trim()
        if (msg.isEmpty()) {
            reportStatus("Enter a commit message")
            return
        }
        val state = _uiState.value
        if (!state.isGitRepo || state.project?.treeUri?.isNotBlank() == true) {
            reportStatus("Local git CLI commit requires a POSIX workspace with .git")
            return
        }
        if (!state.hasPosixGitBinary) {
            reportStatus("Install git in the built-in Debian shell (or use GitHub Sync)")
            return
        }
        val targets = selectedPaths.filter { it in state.gitStatuses.keys }
        val stagePart = if (targets.isEmpty() || targets.size == state.gitStatuses.size) {
            "git add -A"
        } else {
            "git add -- ${targets.joinToString(" ") { ShellQuoting.shellQuoteArg(it) }}"
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isGitActionBusy = true) }
            val cmd = "$stagePart && git commit -m ${ShellQuoting.shellQuoteArg(msg)}"
            val res = repository.terminalEngine.executeCommand(
                rawCommand = cmd,
                terminalSessionId = state.ideTerminalSessionId,
                projectId = state.activeProjectId,
                initiatedByAgent = false,
                approvalRequester = { req -> requestTerminalApprovalFromUser(req) }
            )
            refreshGitStatusesOnly()
            _uiState.update {
                it.copy(
                    isGitActionBusy = false,
                    gitCommitMessageDraft = if (res.exitCode == 0) "" else it.gitCommitMessageDraft,
                    statusMessage = if (res.exitCode == 0) {
                        "Committed changes on ${it.gitBranch ?: "repo"}"
                    } else {
                        res.errorMessage ?: res.stderr.lines().firstOrNull() ?: "git commit failed"
                    }
                )
            }
        }
    }

    fun commitAndPushGit(commitMessage: String, selectedPaths: Set<String>) {
        val msg = commitMessage.trim()
        if (msg.isEmpty()) {
            reportStatus("Enter a commit message")
            return
        }
        val state = _uiState.value
        val canLocalCommit = state.isGitRepo && state.project?.treeUri?.isNullOrBlank() != false && state.hasPosixGitBinary
        val canGitHubPush = state.gitHubSyncStatus?.isSynced == true
        if (!canLocalCommit && !canGitHubPush) {
            reportStatus("Install git in the built-in Debian shell or link GitHub Sync")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isGitActionBusy = true) }
            if (canLocalCommit && state.gitStatuses.isNotEmpty()) {
                val targets = selectedPaths.filter { it in state.gitStatuses.keys }
                val stagePart = if (targets.isEmpty() || targets.size == state.gitStatuses.size) {
                    "git add -A"
                } else {
                    "git add -- ${targets.joinToString(" ") { ShellQuoting.shellQuoteArg(it) }}"
                }
                val cmd = if (canGitHubPush) {
                    "$stagePart && git commit -m ${ShellQuoting.shellQuoteArg(msg)}"
                } else {
                    "$stagePart && git commit -m ${ShellQuoting.shellQuoteArg(msg)} && git push"
                }
                val localRes = repository.terminalEngine.executeCommand(
                    rawCommand = cmd,
                    terminalSessionId = state.ideTerminalSessionId,
                    projectId = state.activeProjectId,
                    initiatedByAgent = false,
                    approvalRequester = { req -> requestTerminalApprovalFromUser(req) }
                )
                refreshGitStatusesOnly()
                if (!canGitHubPush) {
                    _uiState.update {
                        it.copy(
                            isGitActionBusy = false,
                            gitCommitMessageDraft = if (localRes.exitCode == 0) "" else it.gitCommitMessageDraft,
                            statusMessage = if (localRes.exitCode == 0) {
                                "Committed and pushed on ${it.gitBranch ?: "repo"}"
                            } else {
                                localRes.errorMessage ?: localRes.stderr.lines().firstOrNull() ?: "git commit/push failed"
                            }
                        )
                    }
                    return@launch
                }
            }

            if (canGitHubPush) {
                val storage = repository.resolveProjectStorage(state.activeProjectId)
                if (storage == null) {
                    _uiState.update { it.copy(isGitActionBusy = false, statusMessage = "Storage unavailable") }
                    return@launch
                }
                val res = withContext(Dispatchers.IO) {
                    repository.gitHubRepository.commitManager.pushWorkspaceChangesToGitHub(storage, msg)
                }
                val nextSync = repository.gitHubRepository.commitManager.inspectWorkspaceSyncStatus(storage).getOrNull()
                    ?.takeIf { it.isSynced }
                _uiState.update { st ->
                    res.fold(
                        onSuccess = { summary ->
                            st.copy(
                                isGitActionBusy = false,
                                gitCommitMessageDraft = "",
                                gitHubSyncStatus = nextSync,
                                statusMessage = "Committed & pushed ${summary.shortSha} to GitHub"
                            )
                        },
                        onFailure = { err ->
                            st.copy(
                                isGitActionBusy = false,
                                gitHubSyncStatus = nextSync,
                                statusMessage = err.message ?: "GitHub push failed"
                            )
                        }
                    )
                }
            }
        }
    }

    fun pushGitHubSyncChanges(commitMessage: String) {
        val msg = commitMessage.trim()
        if (msg.isEmpty()) {
            reportStatus("Enter a commit message")
            return
        }
        val projectId = _uiState.value.activeProjectId
        viewModelScope.launch {
            val storage = repository.resolveProjectStorage(projectId) ?: return@launch
            _uiState.update { it.copy(isGitActionBusy = true) }
            val res = withContext(Dispatchers.IO) {
                repository.gitHubRepository.commitManager.pushWorkspaceChangesToGitHub(storage, msg)
            }
            val nextSync = repository.gitHubRepository.commitManager.inspectWorkspaceSyncStatus(storage).getOrNull()
                ?.takeIf { it.isSynced }
            _uiState.update { state ->
                res.fold(
                    onSuccess = { summary ->
                        state.copy(
                            isGitActionBusy = false,
                            gitCommitMessageDraft = "",
                            gitHubSyncStatus = nextSync,
                            statusMessage = "Pushed ${summary.shortSha} to GitHub"
                        )
                    },
                    onFailure = { err ->
                        state.copy(
                            isGitActionBusy = false,
                            gitHubSyncStatus = nextSync,
                            statusMessage = err.message ?: "GitHub push failed"
                        )
                    }
                )
            }
        }
    }

    fun setIdeBottomPanelState(tabName: String, heightDp: Float) {
        _uiState.update {
            it.copy(
                ideBottomPanelTab = tabName,
                ideBottomPanelHeightDp = heightDp.coerceIn(120f, 900f)
            )
        }
        viewModelScope.launch {
            preferencesRepository?.setIdeBottomPanelState(tabName, heightDp)
        }
    }

    override fun onCleared() {
        super.onCleared()
        activeBatchJob?.cancel()
        undoExpiryJob?.cancel()
        autosaveJob?.cancel()
        tabPersistJob?.cancel()
        findInFilesJob?.cancel()
        searchEverywhereTextJob?.cancel()
        terminalSnapshotJob?.cancel()
        runExecutionJob?.cancel()
        projectProblemsJob?.cancel()
        runTerminalSessionId?.let { repository.terminalEngine.stopProcess(it) }
        runCatching { trashRootDir().deleteRecursively() }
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

object EditorChatBridge {
    fun formatAskAtonDraft(
        actionLabel: String?,
        relativePath: String,
        selectedCode: String,
        startLine: Int,
        endLine: Int
    ): String = buildString {
        actionLabel?.takeIf { it.isNotBlank() }?.let {
            append(it.trim()).append(": ")
        }
        append("@").append(relativePath.trim().trimStart('/'))
        if (startLine > 0) {
            val safeEnd = endLine.coerceAtLeast(startLine)
            append(" L").append(startLine).append("-").append(safeEnd)
        }
        val snippet = selectedCode.trim()
        if (snippet.isNotEmpty()) {
            append("\n```\n").append(snippet).append("\n```")
        }
    }.trim()
}
