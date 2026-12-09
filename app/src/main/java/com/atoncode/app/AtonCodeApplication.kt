package com.atoncode.app

import android.app.Application
import com.atoncode.app.core.ai.ApiKeySelectionManager
import com.atoncode.app.core.ai.ProviderAdapterRegistry
import com.atoncode.app.core.ai.StreamingHttpClient
import com.atoncode.app.core.background.AndroidBackgroundPlatformBridge
import com.atoncode.app.core.background.BackgroundExecutionCoordinator
import com.atoncode.app.core.database.AtonDatabase
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.linux.LinuxEnvironmentManager
import com.atoncode.app.core.security.SecureKeyStore
import com.atoncode.app.core.shell.NativePtyTerminalBackend
import com.atoncode.app.core.shell.PrefixManager
import com.atoncode.app.core.shell.SelectingTerminalBackend
import com.atoncode.app.core.terminal.ProotTerminalBackend
import com.atoncode.app.core.terminal.TerminalBackend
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

    /**
     * The bundled Debian environment. PRoot's binaries live in
     * `nativeLibraryDir` (the only place Android still allows exec from) and
     * the rootfs lives in app-private storage.
     */
    val linuxEnvironment: LinuxEnvironmentManager = LinuxEnvironmentManager(
        appFilesDir = application.filesDir,
        nativeLibDir = resolveNativeLibDir(application),
        assetOpener = { name ->
            runCatching { application.assets.open(name) }.getOrNull()
        },
        caBundleText = {
            runCatching {
                application.assets.open("linux/ca-certificates.crt")
                    .bufferedReader()
                    .use { it.readText() }
            }.getOrNull()
        }
    )

    /**
     * Installs the native Termux prefix (no PRoot). The bootstrap zip is staged
     * from `assets/termux/`, extracted in-process, and rewritten in place from
     * `com.termux` to `aton.codes`; `libtermux.so` then gives it a real pty.
     */
    val prefixManager: PrefixManager = PrefixManager(application)

    /**
     * `applicationInfo.nativeLibraryDir` is documented as nullable and is in
     * fact null under Robolectric, so wrapping it straight in `File(...)` threw
     * a NullPointerException at `File.java:278` from `Application.onCreate`.
     * That crashed the whole application class and failed every Robolectric
     * test with an unrelated-looking error. Fall back to a non-existent
     * directory: `runtimeIsUsable()` then correctly reports the PRoot runtime
     * as missing instead of crashing.
     */
    private fun resolveNativeLibDir(app: Application): java.io.File {
        val declared = runCatching { app.applicationInfo?.nativeLibraryDir }.getOrNull()
        if (!declared.isNullOrBlank()) return java.io.File(declared)
        return java.io.File(app.filesDir, "no-native-libs")
    }

    /**
     * String form of `nativeLibraryDir` for the settings self-check.
     *
     * Eager (`=`, not `get() =`): a property getter is a member function, and
     * the unnamed constructor parameter `application` is only in scope in
     * property initializers and `init` blocks, not in getters.
     */
    val nativeLibDirPath: String = resolveNativeLibDir(application).absolutePath

    /**
     * The native pty backend, kept as a named field so it can be closed on app
     * teardown and inspected by diagnostics. It is the preferred backend: no
     * PRoot, a real Termux `bash`, and persistent shell state.
     */
    private val nativePtyBackend: NativePtyTerminalBackend =
        NativePtyTerminalBackend(prefixManager = prefixManager, nativeLibDirPath = nativeLibDirPath)

    /** The PRoot backend, kept as the fallback when no prefix is installed. */
    private val prootBackend: TerminalBackend = ProotTerminalBackend(environmentManager = linuxEnvironment)

    /**
     * Picks the backend lazily, on the first command, so the choice is made
     * *after* the prefix may have been installed from Settings. The native
     * prefix wins when it is ready; otherwise PRoot still runs, so the terminal
     * is never dead on a device where the prefix has not been extracted yet.
     */
    private val terminalBackend: TerminalBackend
        get() = SelectingTerminalBackend { nativePtyBackend.takeIf { prefixManager.isInstalled() } ?: prootBackend }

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
        backgroundPlatformBridge = backgroundPlatformBridge,
        terminalBackend = terminalBackend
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
            // Recompute the Linux environment's stage and disk usage so the
            // settings card is accurate without the user opening it first.
            container.linuxEnvironment.refresh()
        }
    }
}
