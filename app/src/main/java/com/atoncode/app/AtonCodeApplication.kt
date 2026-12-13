package com.atoncode.app

import android.app.Application
import com.atoncode.app.core.ai.ApiKeySelectionManager
import com.atoncode.app.core.ai.ProviderAdapterRegistry
import com.atoncode.app.core.ai.StreamingHttpClient
import com.atoncode.app.core.background.AndroidBackgroundPlatformBridge
import com.atoncode.app.core.background.BackgroundExecutionCoordinator
import com.atoncode.app.core.database.AtonDatabase
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.security.SecureKeyStore
import com.atoncode.app.core.terminal.TerminalEngineConfig
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.data.repository.AtonRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val database: AtonDatabase = AtonDatabase.getInstance(application)
    val secureKeyStore: SecureKeyStore = SecureKeyStore(application)
    val projectFileManager: ProjectFileManager = ProjectFileManager(application)
    private val voiceCompletionFlag = java.util.concurrent.atomic.AtomicBoolean(false)
    val preferencesRepository: UserPreferencesRepository = UserPreferencesRepository(application)
    private val containerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        containerScope.launch {
            preferencesRepository.preferencesFlow.collect { prefs ->
                voiceCompletionFlag.set(prefs.voiceCompletionEnabled)
            }
        }
    }

    val streamingHttpClient: StreamingHttpClient = StreamingHttpClient()
    val providerAdapterRegistry: ProviderAdapterRegistry = ProviderAdapterRegistry(streamingHttpClient)
    val apiKeySelectionManager: ApiKeySelectionManager = ApiKeySelectionManager()
    val backgroundPlatformBridge: AndroidBackgroundPlatformBridge = AndroidBackgroundPlatformBridge(
        context = application,
        shouldSpeakCompletion = { voiceCompletionFlag.get() }
    )

    /**
     * The terminal engine always runs on [com.atoncode.app.core.terminal.AndroidShellBackend]
     * (the platform `/system/bin/sh`), so no backend has to be chosen here: the
     * PRoot/rootfs and Termux-prefix backends were retired with the pivot.
     */
    val repository: AtonRepository = AtonRepository(
        db = database,
        keyStore = secureKeyStore,
        fileManager = projectFileManager,
        adapterRegistry = providerAdapterRegistry,
        keySelectionManager = apiKeySelectionManager,
        appFilesDir = application.filesDir,
        appCacheDir = application.cacheDir,
        terminalConfigProvider = {
            val prefs = preferencesRepository.preferencesFlow.first()
            TerminalEngineConfig(
                defaultWorkingDir = prefs.terminalDefaultWorkingDir,
                timeoutSeconds = prefs.terminalTimeoutSeconds,
                outputLineLimit = prefs.terminalOutputLineLimit,
                historyEnabled = prefs.terminalHistoryEnabled,
                approvalMode = prefs.terminalApprovalMode
            )
        },
        preferencesRepository = preferencesRepository,
        backgroundPlatformBridge = backgroundPlatformBridge
    )
    val backgroundExecutionCoordinator: BackgroundExecutionCoordinator?
        get() = repository.backgroundCoordinator
}

class AtonCodeApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Seed defaults and reconcile any background runs interrupted by OS process termination
        appScope.launch {
            AtonDatabase.seedDefaults(container.database)
            container.repository.refreshWorkspaceStorageStatus()
            container.backgroundExecutionCoordinator?.reconcileInterruptedOnStartup()
            container.repository.mcpServerManager.refreshToolIndex()
        }
    }
}
