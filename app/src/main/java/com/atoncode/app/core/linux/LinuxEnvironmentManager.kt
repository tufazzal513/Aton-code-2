package com.atoncode.app.core.linux

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

enum class LinuxInstallStage {
    NOT_INSTALLED,
    CHECKING,
    EXTRACTING,
    CONFIGURING,
    VERIFYING,
    READY,
    FAILED
}

data class LinuxEnvironmentState(
    val stage: LinuxInstallStage = LinuxInstallStage.NOT_INSTALLED,
    val progress: RootfsProgress = RootfsProgress(),
    val message: String = "",
    val error: String? = null,
    val distroLabel: String = "Debian",
    val isRuntimeAvailable: Boolean = false,
    val missingComponents: List<String> = emptyList(),
    val installedSizeBytes: Long = 0L,
    val lastVerifiedAt: Long? = null
) {
    val isReady: Boolean get() = stage == LinuxInstallStage.READY
    val isBusy: Boolean
        get() = stage == LinuxInstallStage.CHECKING ||
            stage == LinuxInstallStage.EXTRACTING ||
            stage == LinuxInstallStage.CONFIGURING ||
            stage == LinuxInstallStage.VERIFYING
}

/**
 * Owns the bundled Linux environment: whether PRoot is usable, whether the
 * rootfs is unpacked, and the install/reset lifecycle.
 *
 * The rootfs comes from `assets/linux/debian-rootfs.tar.gz.bin`, staged at
 * build time by `.github/workflows/fetch-linux-runtime.sh`. Nothing is
 * downloaded at runtime, so a friend can install the APK and have a working
 * terminal with no network and no second app.
 */
class LinuxEnvironmentManager(
    private val appFilesDir: File,
    private val nativeLibDir: File,
    private val assetOpener: (String) -> java.io.InputStream?,
    private val caBundleText: () -> String? = { null },
    private val distroLabel: String = "Debian"
) {
    val paths: LinuxPaths = LinuxPaths.resolve(appFilesDir, nativeLibDir)
    private val runner = LinuxEnvironmentRunner(paths)
    private val installMutex = Mutex()

    private val _state = MutableStateFlow(
        LinuxEnvironmentState(
            // Evaluated eagerly so the settings card shows the truth on first
            // paint instead of claiming "not installed" until a refresh runs.
            stage = when {
                !ProotCommandBuilder.runtimeIsUsable(paths) -> LinuxInstallStage.FAILED
                isInstalled() -> LinuxInstallStage.READY
                else -> LinuxInstallStage.NOT_INSTALLED
            },
            distroLabel = distroLabel,
            isRuntimeAvailable = ProotCommandBuilder.runtimeIsUsable(paths),
            missingComponents = ProotCommandBuilder.missingRuntimeComponents(paths)
        )
    )
    val state: StateFlow<LinuxEnvironmentState> = _state.asStateFlow()

    /** Cheap probe: does a usable guest exist right now? */
    fun isInstalled(): Boolean {
        val shell = File(paths.rootfsDir, "bin/bash")
        return shell.exists() && paths.guestRoot.exists()
    }

    fun runner(): LinuxEnvironmentRunner = runner

    /** Refreshes stage/size without unpacking anything. */
    suspend fun refresh() {
        val runtimeOk = ProotCommandBuilder.runtimeIsUsable(paths)
        val missing = ProotCommandBuilder.missingRuntimeComponents(paths)
        // Walking the rootfs touches tens of thousands of files; doing it on the
        // main thread would stall the first frame and can trip an ANR watchdog.
        val (installed, size) = withContext(Dispatchers.IO) {
            val present = isInstalled()
            // Re-apply network/trust config on every launch: resolv.conf points
            // at a symlink in the image and the CA bundle is rewritten whenever
            // the bundled asset changes, so a ready rootfs is not automatically
            // a correctly configured one.
            if (present) {
                runCatching { LinuxBootstrap.prepareGuest(paths, caBundleText()) }
            }
            present to if (present) directorySize(paths.rootfsDir) else 0L
        }
        _state.value = _state.value.copy(
            stage = when {
                !runtimeOk -> LinuxInstallStage.FAILED
                installed -> LinuxInstallStage.READY
                else -> LinuxInstallStage.NOT_INSTALLED
            },
            isRuntimeAvailable = runtimeOk,
            missingComponents = missing,
            installedSizeBytes = size,
            error = if (!runtimeOk) {
                "PRoot runtime is missing from this build: " + missing.joinToString(", ")
            } else {
                null
            }
        )
    }

    /**
     * Unpacks the bundled rootfs. Safe to call repeatedly; an interrupted run
     * resumes because already-extracted files are skipped.
     */
    suspend fun install(): Result<Unit> = installMutex.withLock {
        if (!ProotCommandBuilder.runtimeIsUsable(paths)) {
            val missing = ProotCommandBuilder.missingRuntimeComponents(paths)
            val msg = "Cannot install: PRoot runtime missing (${missing.joinToString(", ")}). " +
                "The build did not stage the native binaries."
            _state.value = _state.value.copy(stage = LinuxInstallStage.FAILED, error = msg)
            return@withLock Result.failure(IllegalStateException(msg))
        }

        _state.value = _state.value.copy(
            stage = LinuxInstallStage.CHECKING,
            message = "Checking installed files…",
            error = null
        )

        val stream = assetOpener(rootfsAssetName())
        if (stream == null) {
            val msg = "Rootfs archive is missing from the APK assets (${rootfsAssetName()})."
            _state.value = _state.value.copy(stage = LinuxInstallStage.FAILED, error = msg)
            return@withLock Result.failure(IllegalStateException(msg))
        }

        _state.value = _state.value.copy(
            stage = LinuxInstallStage.EXTRACTING,
            message = "Unpacking Linux filesystem…"
        )

        val extractResult = stream.use { input ->
            RootfsExtractor.extract(input, paths.rootfsDir) { progress ->
                _state.value = _state.value.copy(
                    progress = progress,
                    message = if (progress.currentPath.isNotBlank()) {
                        "Unpacking ${progress.currentPath.takeLast(60)}"
                    } else {
                        "Unpacking Linux filesystem…"
                    }
                )
            }
        }

        if (extractResult.isFailure) {
            val msg = extractResult.exceptionOrNull()?.message ?: "Unknown extraction failure"
            _state.value = _state.value.copy(stage = LinuxInstallStage.FAILED, error = msg)
            return@withLock Result.failure(extractResult.exceptionOrNull()!!)
        }

        _state.value = _state.value.copy(
            stage = LinuxInstallStage.CONFIGURING,
            message = "Configuring network and certificates…"
        )
        withContext(Dispatchers.IO) {
            LinuxBootstrap.prepareGuest(paths, caBundleText())
        }

        _state.value = _state.value.copy(
            stage = LinuxInstallStage.VERIFYING,
            message = "Verifying the environment…"
        )
        val verification = runner.verifyRuntime()
        if (!verification.isSuccess) {
            val msg = verification.stderr.ifBlank { verification.stdout }.trim()
                .ifBlank { "Guest did not start (exit ${verification.exitCode})." }
            _state.value = _state.value.copy(
                stage = LinuxInstallStage.FAILED,
                error = msg,
                lastVerifiedAt = System.currentTimeMillis()
            )
            return@withLock Result.failure(IllegalStateException(msg))
        }

        _state.value = _state.value.copy(
            stage = LinuxInstallStage.READY,
            message = "Linux environment ready",
            error = null,
            progress = RootfsProgress(isComplete = true),
            installedSizeBytes = directorySize(paths.rootfsDir),
            lastVerifiedAt = System.currentTimeMillis()
        )
        Result.success(Unit)
    }

    /** Deletes the rootfs. The PRoot binaries stay (they live in the APK). */
    suspend fun reset(): Result<Unit> = installMutex.withLock {
        _state.value = _state.value.copy(
            stage = LinuxInstallStage.CHECKING,
            message = "Removing Linux filesystem…"
        )
        val result = withContext(Dispatchers.IO) {
            runCatching {
                paths.rootfsDir.deleteRecursively()
                paths.tmpDir.deleteRecursively()
            }
        }
        _state.value = _state.value.copy(
            stage = if (result.isSuccess) LinuxInstallStage.NOT_INSTALLED else LinuxInstallStage.FAILED,
            message = if (result.isSuccess) "" else "Failed to remove the Linux filesystem",
            error = result.exceptionOrNull()?.message,
            installedSizeBytes = 0L,
            progress = RootfsProgress()
        )
        // `deleteRecursively()` reports whether anything was removed; the
        // public contract here is only "did it fail", so the Boolean is
        // deliberately dropped.
        result.map { }
    }

    /** Runs a diagnostic and returns the raw text, for the settings screen. */
    suspend fun diagnose(): String {
        // Report the probe even when it fails: "which directory did you look
        // in" is the only way to tell a packaging problem from a path problem.
        val runtimeReport = ProotCommandBuilder.runtimeDiagnostics(paths)
        if (!ProotCommandBuilder.runtimeIsUsable(paths)) {
            return buildString {
                appendLine("PRoot runtime missing: " +
                    ProotCommandBuilder.missingRuntimeComponents(paths).joinToString(", "))
                appendLine()
                appendLine("--- runtime probe ---")
                append(runtimeReport)
            }
        }
        if (!isInstalled()) {
            return buildString {
                appendLine("Linux environment is not installed.")
                appendLine()
                appendLine("--- runtime probe ---")
                append(runtimeReport)
            }
        }
        val result = runner.run(
            command = "uname -a; echo '---'; cat /etc/os-release 2>/dev/null | head -3; echo '---'; command -v apt-get python3 git node 2>/dev/null",
            guestWorkingDir = "/",
            timeoutMs = 30_000L
        )
        return buildString {
            appendLine("exit=${result.exitCode} time=${result.durationMs}ms")
            if (result.stdout.isNotBlank()) appendLine(result.stdout.trim())
            if (result.stderr.isNotBlank()) appendLine("STDERR: ${result.stderr.trim()}")
            appendLine()
            appendLine("--- runtime probe ---")
            append(runtimeReport)
        }.trim()
    }

    private fun directorySize(dir: File): Long = with(dir) {
        if (!exists()) return 0L
        walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    /**
     * Rootfs archives are per-ABI, so a phone gets the arm64 image and an
     * emulator gets the x86_64 one. Whichever matches the device is preferred;
     * `debian-rootfs.tar.gz.bin` is accepted as the generic fallback so a
     * single-architecture build keeps working.
     */
    fun rootfsAssetName(): String {
        val abi = android.os.Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        val arch = when {
            abi.startsWith("arm64") -> "arm64"
            abi.startsWith("armeabi") -> "arm"
            abi.startsWith("x86_64") -> "amd64"
            abi.startsWith("x86") -> "386"
            else -> "arm64"
        }
        val specific = "linux/debian-rootfs-$arch.tar.gz.bin"
        return if (assetExists(specific)) specific else ROOTFS_ASSET
    }

    private fun assetExists(name: String): Boolean =
        runCatching { assetOpener(name)?.use { true } ?: false }.getOrDefault(false)

    companion object {
        /** Generic name; used when the build shipped a single architecture. */
        const val ROOTFS_ASSET = "linux/debian-rootfs.tar.gz.bin"
    }
}
