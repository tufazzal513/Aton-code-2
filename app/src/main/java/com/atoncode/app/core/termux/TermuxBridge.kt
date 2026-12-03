package com.atoncode.app.core.termux

import android.app.DownloadManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.atoncode.app.core.files.ProjectPathResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class TermuxBridge(
    private val context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    private val requestCodeCounter = AtomicInteger(4000)
    private val lastReadyTimestampMs = AtomicLong(0L)
    private val _lastSendDebug = MutableStateFlow(TermuxLastSendDebug())
    val lastSendDebug: StateFlow<TermuxLastSendDebug> = _lastSendDebug.asStateFlow()
    private val _lastDiagnostics = MutableStateFlow<TermuxDiagnostics?>(null)
    val lastDiagnostics: StateFlow<TermuxDiagnostics?> = _lastDiagnostics.asStateFlow()
    private val _diagnosticsHistory = MutableStateFlow<List<TermuxDiagnostics>>(emptyList())
    val diagnosticsHistory: StateFlow<List<TermuxDiagnostics>> = _diagnosticsHistory.asStateFlow()
    private val json = Json { ignoreUnknownKeys = true }

    fun currentLastSendDebug(): TermuxLastSendDebug = _lastSendDebug.value

    fun clearVerifiedCache() {
        lastReadyTimestampMs.set(0L)
    }

    private fun recordDiagnostics(diagnostics: TermuxDiagnostics) {
        _lastDiagnostics.value = diagnostics
        synchronized(_diagnosticsHistory) {
            val updated = (listOf(diagnostics) + _diagnosticsHistory.value)
                .take(TermuxOutputProcessor.MAX_DIAGNOSTIC_HISTORY)
            _diagnosticsHistory.value = updated
        }
    }

    private fun buildDiagnostics(
        requestId: String,
        command: String,
        stage: TermuxCommandStage,
        succeeded: Boolean,
        sent: Boolean,
        callbackReceived: Boolean,
        elapsedMs: Long,
        exitCode: Int? = null,
        err: Int? = null,
        errmsg: String? = null,
        stdoutRaw: String = "",
        stderrRaw: String = "",
        spec: TermuxCommandSpec,
        resolvedWorkDir: String,
        throwable: Throwable? = null,
        termuxVersion: String? = getTermuxPackageInfo()?.versionName,
        permissionGranted: Boolean = hasRunCommandPermission()
    ): TermuxDiagnostics {
        val redactedCmd = TermuxOutputProcessor.redactSecrets(command)
        val redactedArgs = spec.arguments.map { TermuxOutputProcessor.redactSecrets(it) }
        val cleanErrmsg = TermuxOutputProcessor.cleanNullableMessage(errmsg)
        val stdoutPrev = TermuxOutputProcessor.previewForDiagnostics(stdoutRaw)
        val stderrPrev = TermuxOutputProcessor.previewForDiagnostics(stderrRaw)
        val exClass = throwable?.let { it::class.java.simpleName.ifBlank { it::class.java.name } }
        val exMsg = throwable?.message?.let { TermuxOutputProcessor.cleanNullableMessage(it) }
        val stackTop5 = throwable?.stackTrace
            ?.take(5)
            ?.map { TermuxOutputProcessor.redactSecrets(it.toString()) }
            .orEmpty()
        val nowMs = System.currentTimeMillis()
        val timeFmt = runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date(nowMs))
        }.getOrElse { nowMs.toString() }

        val (meaning, fix) = TermuxOutputProcessor.diagnose(
            command = redactedCmd,
            stage = stage,
            sent = sent,
            callbackReceived = callbackReceived,
            elapsedMs = elapsedMs,
            exitCode = exitCode,
            err = err,
            errmsg = cleanErrmsg,
            stdoutPreview = stdoutPrev,
            stderrPreview = stderrPrev,
            executablePath = spec.executablePath,
            workDir = resolvedWorkDir,
            exceptionClass = exClass,
            exceptionMessage = exMsg,
            runCommandPermissionGranted = permissionGranted
        )

        return TermuxDiagnostics(
            timestampMs = nowMs,
            formattedTime = timeFmt,
            requestId = requestId,
            command = redactedCmd,
            stage = stage,
            succeeded = succeeded,
            exceptionClass = exClass,
            exceptionMessage = exMsg,
            stackTraceTop5 = stackTop5,
            sent = sent,
            callbackReceived = callbackReceived,
            elapsedMs = elapsedMs,
            exitCode = exitCode,
            err = err,
            errDescription = TermuxOutputProcessor.describeErrCode(err),
            errmsg = cleanErrmsg,
            stdoutPreview = stdoutPrev,
            stderrPreview = stderrPrev,
            intentComponent = "${spec.packageName}/${spec.serviceClassName}",
            intentAction = spec.action,
            executablePath = spec.executablePath,
            arguments = redactedArgs,
            workDir = resolvedWorkDir,
            background = spec.background,
            termuxVersion = termuxVersion,
            runCommandPermissionGranted = permissionGranted,
            androidApiLevel = Build.VERSION.SDK_INT,
            deviceManufacturer = Build.MANUFACTURER.orEmpty(),
            whatThisMeans = meaning,
            suggestedFix = fix
        )
    }

    private fun formatSafeError(errorCode: Int?, rawMessage: String?, fallback: String): String {
        val cleaned = TermuxOutputProcessor.cleanNullableMessage(rawMessage)
        val hasErrCode = errorCode != null && !TermuxOutputProcessor.isInternalErrOk(errorCode)
        return when {
            hasErrCode && cleaned != null -> {
                if (cleaned.contains("error code", ignoreCase = true)) cleaned
                else "Error code $errorCode (${TermuxOutputProcessor.describeErrCode(errorCode)}): $cleaned"
            }
            hasErrCode -> "Error code $errorCode (${TermuxOutputProcessor.describeErrCode(errorCode)}): $fallback"
            cleaned != null -> cleaned
            else -> fallback
        }
    }

    fun isInstalled(): Boolean = getTermuxPackageInfo() != null

    fun hasRunCommandPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, TermuxCommandSpec.PERMISSION_RUN_COMMAND) ==
            PackageManager.PERMISSION_GRANTED

    fun hasAllFilesAccess(): Boolean = true

    fun canRequestInstallPackages(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }

    @Suppress("DEPRECATION")
    private fun getTermuxPackageInfo(): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    TermuxCommandSpec.TERMUX_PACKAGE_NAME,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                context.packageManager.getPackageInfo(TermuxCommandSpec.TERMUX_PACKAGE_NAME, 0)
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun readInstallerPackage(): String? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.packageManager.getInstallSourceInfo(TermuxCommandSpec.TERMUX_PACKAGE_NAME).installingPackageName
            } else {
                context.packageManager.getInstallerPackageName(TermuxCommandSpec.TERMUX_PACKAGE_NAME)
            }
        }.getOrNull()
    }

    private fun classifyInstallSource(installerPackage: String?): TermuxInstallSource {
        val lower = installerPackage?.lowercase().orEmpty()
        return when {
            lower == "com.android.vending" || "vending" in lower -> TermuxInstallSource.PLAY_STORE
            "fdroid" in lower -> TermuxInstallSource.F_DROID
            lower.isBlank() || "packageinstaller" in lower || "documentsui" in lower ->
                TermuxInstallSource.SIDELOAD_OR_UNKNOWN
            else -> TermuxInstallSource.GITHUB
        }
    }

    @Suppress("DEPRECATION")
    suspend fun status(
        workDir: String? = null,
        probeExternalApps: Boolean = true
    ): TermuxEnvironmentStatus = withContext(Dispatchers.IO) {
        val normalizedCheckedWorkDir = ProjectPathResolver.resolveTermuxWorkDir(workDir, null).resolvedPath ?: workDir
        val pkgInfo = getTermuxPackageInfo()
        val allFiles = hasAllFilesAccess()
        if (pkgInfo == null) {
            lastReadyTimestampMs.set(0L)
            return@withContext TermuxEnvironmentStatus(
                status = TermuxStatus.NOT_INSTALLED,
                diagnosisStep = TermuxDiagnosisStep.INSTALL_TERMUX,
                detailMessage = "Termux is not installed. Install it from F-Droid or GitHub Releases (never Google Play Store).",
                isExternalAppsDisabled = false,
                hasAllFilesAccess = allFiles,
                checkedWorkDir = normalizedCheckedWorkDir,
                lastSendDebug = _lastSendDebug.value,
                lastDiagnostics = _lastDiagnostics.value,
                diagnosticsHistory = _diagnosticsHistory.value
            )
        }

        val versionName = pkgInfo.versionName
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            pkgInfo.versionCode.toLong()
        }
        val installer = readInstallerPackage()
        val source = classifyInstallSource(installer)
        val playStoreWarn = source == TermuxInstallSource.PLAY_STORE
        val sourceNote = when (source) {
            TermuxInstallSource.PLAY_STORE ->
                "Outdated Google Play Store build detected. Uninstall it and install Termux from F-Droid or GitHub Releases."
            TermuxInstallSource.F_DROID ->
                "Installed via F-Droid. Updates from GitHub have a different signing key."
            TermuxInstallSource.GITHUB, TermuxInstallSource.SIDELOAD_OR_UNKNOWN ->
                if (installer != null) "Installer: $installer" else "Direct / sideloaded APK"
        }

        if (!hasRunCommandPermission()) {
            lastReadyTimestampMs.set(0L)
            return@withContext TermuxEnvironmentStatus(
                status = TermuxStatus.INSTALLED_NO_PERMISSION,
                diagnosisStep = TermuxDiagnosisStep.GRANT_PERMISSION,
                versionName = versionName,
                versionCode = versionCode,
                installerPackage = installer,
                installSource = source,
                playStoreWarning = playStoreWarn,
                sourceNote = sourceNote,
                detailMessage = "Permission com.termux.permission.RUN_COMMAND is not granted to ATON CODE.",
                isExternalAppsDisabled = false,
                hasAllFilesAccess = allFiles,
                checkedWorkDir = normalizedCheckedWorkDir,
                lastSendDebug = _lastSendDebug.value,
                lastDiagnostics = _lastDiagnostics.value,
                diagnosticsHistory = _diagnosticsHistory.value
            )
        }

        if (!probeExternalApps) {
            val cachedReady = lastReadyTimestampMs.get() > 0L
            return@withContext TermuxEnvironmentStatus(
                status = if (cachedReady) TermuxStatus.READY else TermuxStatus.INSTALLED_NOT_ALLOWED,
                diagnosisStep = if (cachedReady) TermuxDiagnosisStep.READY else TermuxDiagnosisStep.ALLOW_EXTERNAL_APPS,
                versionName = versionName,
                versionCode = versionCode,
                installerPackage = installer,
                installSource = source,
                playStoreWarning = playStoreWarn,
                sourceNote = sourceNote,
                detailMessage = if (cachedReady) "Connected (verified in this session)." else "Tap Test connection to verify Termux RUN_COMMAND.",
                isExternalAppsDisabled = false,
                hasAllFilesAccess = allFiles,
                checkedWorkDir = normalizedCheckedWorkDir,
                lastSendDebug = _lastSendDebug.value,
                lastDiagnostics = _lastDiagnostics.value,
                diagnosticsHistory = _diagnosticsHistory.value
            )
        }

        val probeOutcome = executeRawCommand(
            command = TermuxCommandSpec.TEST_PROBE_CMD,
            workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
            background = true,
            timeoutSec = TEST_CONNECTION_TIMEOUT_SEC,
            recordDebug = true
        )

        if (probeOutcome.isFailure) {
            lastReadyTimestampMs.set(0L)
            val err = probeOutcome.exceptionOrNull()
            val tex = err as? TermuxException
            val kind = tex?.kind
            val diag = tex?.diagnostics ?: _lastDiagnostics.value
            val msgLower = listOfNotNull(err?.message, diag?.errmsg, diag?.exceptionMessage)
                .joinToString(" ")
                .lowercase()
            val extAppsConfirmed = kind == TermuxException.Kind.EXTERNAL_APPS_OFF ||
                "allow-external-apps" in msgLower ||
                "external app" in msgLower ||
                "termux.properties" in msgLower ||
                (kind == TermuxException.Kind.PERMISSION_MISSING && hasRunCommandPermission())
            val step = when (kind) {
                TermuxException.Kind.PERMISSION_MISSING -> TermuxDiagnosisStep.GRANT_PERMISSION
                TermuxException.Kind.NEVER_OPENED, TermuxException.Kind.TIMEOUT, TermuxException.Kind.TERMUX_CRASHED ->
                    TermuxDiagnosisStep.OPEN_TERMUX_ONCE
                else -> TermuxDiagnosisStep.ALLOW_EXTERNAL_APPS
            }
            val mappedStatus = if (kind == TermuxException.Kind.PERMISSION_MISSING && !hasRunCommandPermission()) {
                TermuxStatus.INSTALLED_NO_PERMISSION
            } else {
                TermuxStatus.INSTALLED_NOT_ALLOWED
            }
            return@withContext TermuxEnvironmentStatus(
                status = mappedStatus,
                diagnosisStep = step,
                versionName = versionName,
                versionCode = versionCode,
                installerPackage = installer,
                installSource = source,
                playStoreWarning = playStoreWarn,
                sourceNote = sourceNote,
                detailMessage = diag?.whatThisMeans
                    ?: formatSafeError(null, err?.message, "Termux test command timed out or failed."),
                isExternalAppsDisabled = extAppsConfirmed,
                hasAllFilesAccess = allFiles,
                checkedWorkDir = normalizedCheckedWorkDir,
                lastSendDebug = _lastSendDebug.value,
                lastDiagnostics = diag,
                diagnosticsHistory = _diagnosticsHistory.value
            )
        }

        val probeRes = probeOutcome.getOrThrow()
        val probeSucceeded = probeRes.isSuccess && probeRes.stdout.contains("aton_ok")
        if (!probeSucceeded) {
            lastReadyTimestampMs.set(0L)
            val errCode = probeRes.internalErr.takeIf { !TermuxOutputProcessor.isInternalErrOk(it) }
                ?: probeRes.exitCode?.takeIf { it != 0 }
            val failKind = TermuxOutputProcessor.classifyCommandFailure(
                internalErr = probeRes.internalErr,
                errmsg = probeRes.errorMessage ?: probeRes.stderr,
                timedOut = false
            )
            val isExtApps = failKind == TermuxException.Kind.EXTERNAL_APPS_OFF
            val step = when (failKind) {
                TermuxException.Kind.NEVER_OPENED -> TermuxDiagnosisStep.OPEN_TERMUX_ONCE
                TermuxException.Kind.PERMISSION_MISSING -> TermuxDiagnosisStep.GRANT_PERMISSION
                else -> TermuxDiagnosisStep.ALLOW_EXTERNAL_APPS
            }
            val diag = probeRes.diagnostics ?: _lastDiagnostics.value
            val rawErr = probeRes.errorMessage
                ?: probeRes.stderr.takeIf { it.isNotBlank() }
                ?: probeRes.stdout.takeIf { it.isNotBlank() }
            return@withContext TermuxEnvironmentStatus(
                status = if (failKind == TermuxException.Kind.PERMISSION_MISSING) {
                    TermuxStatus.INSTALLED_NO_PERMISSION
                } else {
                    TermuxStatus.INSTALLED_NOT_ALLOWED
                },
                diagnosisStep = step,
                versionName = versionName,
                versionCode = versionCode,
                installerPackage = installer,
                installSource = source,
                playStoreWarning = playStoreWarn,
                sourceNote = sourceNote,
                detailMessage = diag?.whatThisMeans ?: formatSafeError(
                    errorCode = errCode,
                    rawMessage = rawErr,
                    fallback = "Termux test probe did not return 'aton_ok'."
                ),
                errorCode = errCode,
                isExternalAppsDisabled = isExtApps,
                hasAllFilesAccess = allFiles,
                checkedWorkDir = normalizedCheckedWorkDir,
                lastSendDebug = _lastSendDebug.value,
                lastDiagnostics = diag,
                diagnosticsHistory = _diagnosticsHistory.value
            )
        }

        lastReadyTimestampMs.set(System.currentTimeMillis())

        val pythonProbe = executeRawCommand(
            command = "python --version 2>&1 | head -1",
            workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
            background = true,
            timeoutSec = 10,
            recordDebug = false
        ).getOrNull()
        val pythonLine = pythonProbe?.stdout
            ?.lines()
            ?.map { it.trim() }
            ?.firstOrNull { it.startsWith("Python ", ignoreCase = true) }
        val pythonAvailable = pythonLine != null

        var storageNeedsSetup = false
        val resolvedDir = ProjectPathResolver.resolveTermuxWorkDir(workDir, null).resolvedPath
        if (resolvedDir != null && (resolvedDir.startsWith("/storage/") || resolvedDir.startsWith("/sdcard"))) {
            val dirCheck = executeRawCommand(
                command = "cd ${TermuxCommandDetector.shellSingleQuote(resolvedDir)} && pwd",
                workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
                background = true,
                timeoutSec = 10,
                recordDebug = false
            ).getOrNull()
            if (dirCheck == null || !dirCheck.isSuccess) {
                storageNeedsSetup = true
            }
        }

        val finalStep = when {
            storageNeedsSetup -> TermuxDiagnosisStep.ALLOW_STORAGE
            !pythonAvailable -> TermuxDiagnosisStep.INSTALL_PACKAGES
            else -> TermuxDiagnosisStep.READY
        }

        TermuxEnvironmentStatus(
            status = TermuxStatus.READY,
            diagnosisStep = finalStep,
            versionName = versionName,
            versionCode = versionCode,
            installerPackage = installer,
            installSource = source,
            playStoreWarning = playStoreWarn,
            sourceNote = sourceNote,
            detailMessage = if (storageNeedsSetup) {
                "Connected (echo aton_ok passed). Run termux-setup-storage in Termux to access shared storage."
            } else if (!pythonAvailable) {
                "Connected (echo aton_ok passed). Python is not installed yet."
            } else {
                "Connected (echo aton_ok passed · ${pythonLine})."
            },
            isExternalAppsDisabled = false,
            hasAllFilesAccess = allFiles,
            storageNeedsSetup = storageNeedsSetup,
            checkedWorkDir = normalizedCheckedWorkDir,
            pythonAvailable = pythonAvailable,
            pythonVersion = pythonLine,
            lastSendDebug = _lastSendDebug.value,
            lastDiagnostics = probeRes.diagnostics ?: _lastDiagnostics.value,
            diagnosticsHistory = _diagnosticsHistory.value
        )
    }

    suspend fun run(
        command: String,
        workDir: String? = null,
        background: Boolean = true,
        timeoutSec: Int = DEFAULT_AGENT_TIMEOUT_SEC
    ): TermuxRunResult = withContext(Dispatchers.IO) {
        val rawSpec = TermuxCommandSpec.forShellCommand(command, workDir, background)
        if (!isInstalled()) {
            val msg = "Termux is not installed. Install Termux from F-Droid or GitHub Releases."
            val ex = TermuxException(TermuxException.Kind.NOT_INSTALLED, msg)
            val diag = buildDiagnostics(
                requestId = UUID.randomUUID().toString(),
                command = command,
                stage = TermuxCommandStage.BUILD_INTENT,
                succeeded = false,
                sent = false,
                callbackReceived = false,
                elapsedMs = 0L,
                spec = rawSpec,
                resolvedWorkDir = workDir.orEmpty(),
                throwable = ex
            )
            recordDiagnostics(diag)
            throw TermuxException(TermuxException.Kind.NOT_INSTALLED, msg, diagnostics = diag)
        }
        if (!hasRunCommandPermission()) {
            val msg = "Missing com.termux.permission.RUN_COMMAND permission. Connect Termux to grant it."
            val ex = TermuxException(TermuxException.Kind.PERMISSION_MISSING, msg)
            val diag = buildDiagnostics(
                requestId = UUID.randomUUID().toString(),
                command = command,
                stage = TermuxCommandStage.SEND,
                succeeded = false,
                sent = false,
                callbackReceived = false,
                elapsedMs = 0L,
                spec = rawSpec,
                resolvedWorkDir = workDir.orEmpty(),
                throwable = ex,
                permissionGranted = false
            )
            recordDiagnostics(diag)
            throw TermuxException(TermuxException.Kind.PERMISSION_MISSING, msg, diagnostics = diag)
        }

        val effectiveWorkDir = try {
            resolveUsableWorkDir(workDir)
        } catch (te: TermuxException) {
            val diag = buildDiagnostics(
                requestId = UUID.randomUUID().toString(),
                command = command,
                stage = TermuxCommandStage.BUILD_INTENT,
                succeeded = false,
                sent = false,
                callbackReceived = false,
                elapsedMs = 0L,
                spec = rawSpec,
                resolvedWorkDir = workDir.orEmpty(),
                throwable = te
            )
            recordDiagnostics(diag)
            throw TermuxException(te.kind, te.message, te, diag)
        }
        val now = System.currentTimeMillis()
        val staleMs = 10 * 60 * 1000L
        if (lastReadyTimestampMs.get() == 0L || (now - lastReadyTimestampMs.get()) > staleMs) {
            // Silently wake/ping Termux once before executing the command
            executeRawCommand(
                command = TermuxCommandSpec.TEST_PROBE_CMD,
                workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
                background = true,
                timeoutSec = TEST_CONNECTION_TIMEOUT_SEC,
                recordDebug = false
            ).onSuccess { res ->
                if (res.isSuccess && res.stdout.contains("aton_ok")) {
                    lastReadyTimestampMs.set(System.currentTimeMillis())
                }
            }
        }

        var attemptResult = executeRawCommand(
            command = command,
            workDir = effectiveWorkDir,
            background = background,
            timeoutSec = timeoutSec,
            recordDebug = true
        )

        if (shouldRetryAfterAutoWake(attemptResult)) {
            delay(400L)
            executeRawCommand(
                command = TermuxCommandSpec.TEST_PROBE_CMD,
                workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
                background = true,
                timeoutSec = TEST_CONNECTION_TIMEOUT_SEC,
                recordDebug = false
            )
            delay(300L)
            attemptResult = executeRawCommand(
                command = command,
                workDir = effectiveWorkDir,
                background = background,
                timeoutSec = timeoutSec,
                recordDebug = true
            )
        }

        val result = attemptResult.getOrElse { err ->
            throw (err as? TermuxException ?: TermuxException(
                TermuxException.Kind.EXECUTION_FAILED,
                formatSafeError(null, err.message, "Failed to communicate with Termux."),
                err,
                diagnostics = _lastDiagnostics.value
            ))
        }

        if (!TermuxOutputProcessor.isInternalErrOk(result.internalErr) || !result.errorMessage.isNullOrBlank()) {
            val kind = TermuxOutputProcessor.classifyCommandFailure(
                internalErr = result.internalErr,
                errmsg = result.errorMessage,
                timedOut = false
            )
            val errPrefix = if (!TermuxOutputProcessor.isInternalErrOk(result.internalErr)) {
                "Error code ${result.internalErr} (${TermuxOutputProcessor.describeErrCode(result.internalErr)}): "
            } else {
                ""
            }
            val clearMsg = when (kind) {
                TermuxException.Kind.EXTERNAL_APPS_OFF ->
                    "${errPrefix}Termux allow-external-apps is disabled. Add 'allow-external-apps = true' to ~/.termux/termux.properties and restart Termux."
                TermuxException.Kind.NEVER_OPENED ->
                    "${errPrefix}Termux executable not found or not initialized yet. Open Termux once until the prompt (~$) appears."
                TermuxException.Kind.WORKDIR_NOT_ACCESSIBLE ->
                    "${errPrefix}Termux cannot access working directory '${effectiveWorkDir ?: workDir}'. Run termux-setup-storage in Termux if the project is in shared storage."
                TermuxException.Kind.PERMISSION_MISSING ->
                    "${errPrefix}Termux RUN_COMMAND permission is missing."
                else -> formatSafeError(result.internalErr, result.errorMessage, "Termux returned an execution error.")
            }
            throw TermuxException(kind, clearMsg, diagnostics = result.diagnostics)
        }

        lastReadyTimestampMs.set(System.currentTimeMillis())
        result
    }

    private fun shouldRetryAfterAutoWake(attempt: Result<TermuxRunResult>): Boolean {
        val ex = attempt.exceptionOrNull() as? TermuxException
        if (ex != null) {
            return ex.kind == TermuxException.Kind.TIMEOUT || ex.kind == TermuxException.Kind.TERMUX_CRASHED
        }
        val res = attempt.getOrNull() ?: return false
        if (!TermuxOutputProcessor.isInternalErrOk(res.internalErr)) {
            val kind = TermuxOutputProcessor.classifyCommandFailure(res.internalErr, res.errorMessage, timedOut = false)
            return kind == TermuxException.Kind.EXECUTION_FAILED || kind == TermuxException.Kind.TERMUX_CRASHED
        }
        return false
    }

    private fun resolveUsableWorkDir(requestedWorkDir: String?): String? {
        val resolution = ProjectPathResolver.resolveTermuxWorkDir(requestedWorkDir, null)
        val raw = resolution.resolvedPath
        if (raw.isNullOrBlank()) {
            if (resolution.isOpaqueContentUri) {
                throw TermuxException(
                    TermuxException.Kind.WORKDIR_NOT_ACCESSIBLE,
                    "Active project uses a SAF content:// URI (${requestedWorkDir?.trim()}) which shell commands cannot cd into directly. Create or open a local workspace project in ATON's app workspace."
                )
            }
            return TermuxCommandSpec.TERMUX_HOME_PATH
        }
        if (raw.startsWith("/data/data/com.termux")) return raw
        val dirFile = File(raw)
        if (!dirFile.exists()) {
            val parentOk = dirFile.parentFile?.let { it.exists() || it.mkdirs() } == true
            val created = if (parentOk) runCatching { dirFile.mkdirs() }.getOrDefault(false) || dirFile.isDirectory else false
            if (!created) {
                throw TermuxException(
                    TermuxException.Kind.WORKDIR_NOT_ACCESSIBLE,
                    "Working directory does not exist: $raw"
                )
            }
        }
        return raw
    }

    private suspend fun executeRawCommand(
        command: String,
        workDir: String?,
        background: Boolean,
        timeoutSec: Int,
        recordDebug: Boolean = true
    ): Result<TermuxRunResult> {
        val startedMs = System.currentTimeMillis()
        val spec = TermuxCommandSpec.forShellCommand(
            command = command,
            workDir = workDir,
            background = background
        )
        val resolvedWorkDir = spec.workDir ?: TermuxCommandSpec.TERMUX_HOME_PATH
        val cmdPreview = TermuxOutputProcessor.redactSecrets(command.trim()).take(60)
        val executionId = UUID.randomUUID().toString()
        val deferred = TermuxResultService.registerPending(executionId)
        var currentStage = TermuxCommandStage.BUILD_INTENT

        return try {
            val serviceIntent = try {
                val resultServiceIntent = Intent(context, TermuxResultService::class.java).apply {
                    component = ComponentName(context, TermuxResultService::class.java)
                    action = "${TermuxResultService.ACTION_RESULT_PREFIX}$executionId"
                    data = Uri.fromParts("aton-termux", executionId, null)
                    putExtra(TermuxResultService.EXTRA_EXECUTION_ID, executionId)
                }
                val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val requestCode = requestCodeCounter.incrementAndGet()
                val pendingIntent = PendingIntent.getService(
                    context,
                    requestCode,
                    resultServiceIntent,
                    piFlags
                )

                Intent(spec.action).apply {
                    component = ComponentName(spec.packageName, spec.serviceClassName)
                    putExtra(TermuxCommandSpec.EXTRA_COMMAND_PATH, spec.executablePath)
                    putExtra(TermuxCommandSpec.EXTRA_ARGUMENTS, spec.arguments.toTypedArray())
                    putExtra(TermuxCommandSpec.EXTRA_WORKDIR, resolvedWorkDir)
                    putExtra(TermuxCommandSpec.EXTRA_BACKGROUND, spec.background)
                    if (!spec.background) {
                        putExtra(TermuxCommandSpec.EXTRA_SESSION_ACTION, spec.sessionAction ?: "0")
                    }
                    putExtra(TermuxCommandSpec.EXTRA_PENDING_INTENT, pendingIntent)
                }
            } catch (t: Throwable) {
                val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(0L)
                val detail = formatExceptionWithClass(t)
                val diag = buildDiagnostics(
                    requestId = executionId,
                    command = command,
                    stage = currentStage,
                    succeeded = false,
                    sent = false,
                    callbackReceived = false,
                    elapsedMs = elapsed,
                    spec = spec,
                    resolvedWorkDir = resolvedWorkDir,
                    throwable = t
                )
                if (recordDebug) {
                    recordDiagnostics(diag)
                    _lastSendDebug.value = TermuxLastSendDebug(
                        commandPreview = cmdPreview,
                        sentAccepted = false,
                        sendError = detail,
                        callbackReceived = false,
                        timestampMs = diag.timestampMs
                    )
                }
                return Result.failure(
                    TermuxException(TermuxException.Kind.EXECUTION_FAILED, detail, t, diag)
                )
            }

            currentStage = TermuxCommandStage.SEND
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
            } catch (sec: SecurityException) {
                val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(0L)
                val detail = formatExceptionWithClass(sec)
                val diag = buildDiagnostics(
                    requestId = executionId,
                    command = command,
                    stage = currentStage,
                    succeeded = false,
                    sent = false,
                    callbackReceived = false,
                    elapsedMs = elapsed,
                    spec = spec,
                    resolvedWorkDir = resolvedWorkDir,
                    throwable = sec
                )
                if (recordDebug) {
                    recordDiagnostics(diag)
                    _lastSendDebug.value = TermuxLastSendDebug(
                        commandPreview = cmdPreview,
                        sentAccepted = false,
                        sendError = detail,
                        callbackReceived = false,
                        timestampMs = diag.timestampMs
                    )
                }
                return Result.failure(
                    TermuxException(TermuxException.Kind.PERMISSION_MISSING, detail, sec, diag)
                )
            } catch (ise: IllegalStateException) {
                val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(0L)
                val detail = formatExceptionWithClass(ise)
                val diag = buildDiagnostics(
                    requestId = executionId,
                    command = command,
                    stage = currentStage,
                    succeeded = false,
                    sent = false,
                    callbackReceived = false,
                    elapsedMs = elapsed,
                    spec = spec,
                    resolvedWorkDir = resolvedWorkDir,
                    throwable = ise
                )
                if (recordDebug) {
                    recordDiagnostics(diag)
                    _lastSendDebug.value = TermuxLastSendDebug(
                        commandPreview = cmdPreview,
                        sentAccepted = false,
                        sendError = detail,
                        callbackReceived = false,
                        timestampMs = diag.timestampMs
                    )
                }
                return Result.failure(
                    TermuxException(TermuxException.Kind.TERMUX_CRASHED, detail, ise, diag)
                )
            } catch (t: Throwable) {
                val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(0L)
                val detail = formatExceptionWithClass(t)
                val diag = buildDiagnostics(
                    requestId = executionId,
                    command = command,
                    stage = currentStage,
                    succeeded = false,
                    sent = false,
                    callbackReceived = false,
                    elapsedMs = elapsed,
                    spec = spec,
                    resolvedWorkDir = resolvedWorkDir,
                    throwable = t
                )
                if (recordDebug) {
                    recordDiagnostics(diag)
                    _lastSendDebug.value = TermuxLastSendDebug(
                        commandPreview = cmdPreview,
                        sentAccepted = false,
                        sendError = detail,
                        callbackReceived = false,
                        timestampMs = diag.timestampMs
                    )
                }
                return Result.failure(
                    TermuxException(TermuxException.Kind.EXECUTION_FAILED, detail, t, diag)
                )
            }

            currentStage = TermuxCommandStage.WAIT_CALLBACK
            if (recordDebug) {
                _lastSendDebug.value = TermuxLastSendDebug(
                    commandPreview = cmdPreview,
                    sentAccepted = true,
                    callbackReceived = false,
                    timestampMs = System.currentTimeMillis()
                )
            }

            val result = withTimeoutOrNull(timeoutSec.coerceIn(3, 600) * 1000L) {
                deferred.await()
            }
            if (result == null) {
                val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(0L)
                val callbackReceived = TermuxResultService.wasCallbackReceived(executionId)
                val timeoutMsg = buildTimeoutDiagnosticsMessage(
                    timeoutSec = timeoutSec,
                    serviceStartAccepted = true,
                    callbackReceived = callbackReceived
                )
                val diag = buildDiagnostics(
                    requestId = executionId,
                    command = command,
                    stage = currentStage,
                    succeeded = false,
                    sent = true,
                    callbackReceived = callbackReceived,
                    elapsedMs = elapsed,
                    errmsg = timeoutMsg,
                    spec = spec,
                    resolvedWorkDir = resolvedWorkDir
                )
                if (recordDebug) {
                    recordDiagnostics(diag)
                    _lastSendDebug.value = TermuxLastSendDebug(
                        commandPreview = cmdPreview,
                        sentAccepted = true,
                        callbackReceived = callbackReceived,
                        errmsg = timeoutMsg,
                        timestampMs = diag.timestampMs
                    )
                }
                return Result.failure(
                    TermuxException(TermuxException.Kind.TIMEOUT, timeoutMsg, diagnostics = diag)
                )
            }

            currentStage = TermuxCommandStage.PARSE_RESULT
            val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(0L)
            val isProbe = command.trim() == TermuxCommandSpec.TEST_PROBE_CMD
            val overallSucceeded = result.isSuccess && (!isProbe || result.stdout.contains("aton_ok"))
            val finalStage = if (overallSucceeded) TermuxCommandStage.SUCCESS else TermuxCommandStage.PARSE_RESULT
            val diag = buildDiagnostics(
                requestId = executionId,
                command = command,
                stage = finalStage,
                succeeded = overallSucceeded,
                sent = true,
                callbackReceived = true,
                elapsedMs = elapsed,
                exitCode = result.exitCode,
                err = result.internalErr,
                errmsg = result.errorMessage,
                stdoutRaw = result.stdout,
                stderrRaw = result.stderr,
                spec = spec,
                resolvedWorkDir = resolvedWorkDir
            )
            if (recordDebug) {
                recordDiagnostics(diag)
                _lastSendDebug.value = TermuxLastSendDebug(
                    commandPreview = cmdPreview,
                    sentAccepted = true,
                    callbackReceived = true,
                    exitCode = result.exitCode,
                    internalErr = result.internalErr,
                    errmsg = result.errorMessage,
                    timestampMs = diag.timestampMs
                )
            }
            Result.success(result.copy(diagnostics = diag))
        } finally {
            TermuxResultService.removePending(executionId)
        }
    }

    fun openTermux(): Result<Unit> = runCatching {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(TermuxCommandSpec.TERMUX_PACKAGE_NAME)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: throw TermuxException(
                TermuxException.Kind.NOT_INSTALLED,
                "Termux app is not installed."
            )
        context.startActivity(launchIntent)
    }

    fun openTermuxWithCommand(command: String, workDir: String? = null): Result<Unit> = runCatching {
        if (!isInstalled()) {
            throw TermuxException(TermuxException.Kind.NOT_INSTALLED, "Termux is not installed.")
        }
        val cleanCmd = command.trim().ifBlank { "exec bash" }
        val effectiveDir = ProjectPathResolver.resolveTermuxWorkDir(workDir, null).resolvedPath
        val spec = TermuxCommandSpec.forShellCommand(
            command = cleanCmd,
            workDir = effectiveDir,
            background = false
        )
        val serviceIntent = Intent(spec.action).apply {
            component = ComponentName(spec.packageName, spec.serviceClassName)
            putExtra(TermuxCommandSpec.EXTRA_COMMAND_PATH, spec.executablePath)
            putExtra(TermuxCommandSpec.EXTRA_ARGUMENTS, spec.arguments.toTypedArray())
            putExtra(TermuxCommandSpec.EXTRA_WORKDIR, spec.workDir ?: TermuxCommandSpec.TERMUX_HOME_PATH)
            putExtra(TermuxCommandSpec.EXTRA_BACKGROUND, false)
            putExtra(TermuxCommandSpec.EXTRA_SESSION_ACTION, "0")
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        } catch (sec: SecurityException) {
            throw TermuxException(TermuxException.Kind.PERMISSION_MISSING, formatExceptionWithClass(sec), sec)
        } catch (ise: IllegalStateException) {
            throw TermuxException(TermuxException.Kind.TERMUX_CRASHED, formatExceptionWithClass(ise), ise)
        }
        // Also bring Termux to foreground if launcher intent is available
        val launchIntent = context.packageManager
            .getLaunchIntentForPackage(TermuxCommandSpec.TERMUX_PACKAGE_NAME)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launchIntent != null) {
            runCatching { context.startActivity(launchIntent) }
        }
    }

    suspend fun checkForTermuxAppUpdate(): TermuxReleaseCheckResult = withContext(Dispatchers.IO) {
        val pkgInfo = getTermuxPackageInfo()
        val installedVer = pkgInfo?.versionName
        val installer = readInstallerPackage()
        val installSource = classifyInstallSource(installer)

        try {
            val request = Request.Builder()
                .url("https://api.github.com/repos/termux/termux-app/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "ATON-CODE-Android")
                .build()
            val bodyStr = httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext TermuxReleaseCheckResult(
                        installedVersion = installedVer,
                        latestVersion = null,
                        updateAvailable = false,
                        installSource = installSource,
                        errorMessage = "GitHub releases check failed (HTTP ${resp.code})."
                    )
                }
                resp.body?.string().orEmpty()
            }

            val root = json.parseToJsonElement(bodyStr) as? JsonObject
                ?: return@withContext TermuxReleaseCheckResult(
                    installedVersion = installedVer,
                    latestVersion = null,
                    updateAvailable = false,
                    installSource = installSource,
                    errorMessage = "Invalid GitHub release payload."
                )

            val tagName = root["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val latestVer = tagName.removePrefix("v")
            val releasePageUrl = root["html_url"]?.jsonPrimitive?.contentOrNull
                ?: "https://github.com/termux/termux-app/releases/latest"

            val assets = (root["assets"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            val apkAsset = pickBestApkAsset(assets)
            val apkUrl = apkAsset?.get("browser_download_url")?.jsonPrimitive?.contentOrNull
            val apkName = apkAsset?.get("name")?.jsonPrimitive?.contentOrNull ?: "termux-$latestVer.apk"

            val updateAvailable = installedVer != null && latestVer.isNotBlank() &&
                compareSemver(latestVer, installedVer.removePrefix("v")) > 0

            val mismatch = installSource == TermuxInstallSource.F_DROID || installSource == TermuxInstallSource.PLAY_STORE
            val mismatchMsg = if (mismatch) {
                "Installed Termux comes from ${installSource.label}, which uses a different signing key than GitHub Releases. Updating from GitHub requires uninstalling Termux first (which deletes all Termux packages & data). Do NOT overwrite automatically — decide manually."
            } else null

            TermuxReleaseCheckResult(
                installedVersion = installedVer,
                latestVersion = latestVer.ifBlank { tagName },
                updateAvailable = updateAvailable,
                apkDownloadUrl = apkUrl,
                apkFileName = apkName,
                releasePageUrl = releasePageUrl,
                installSource = installSource,
                signatureMismatchWarning = mismatch,
                mismatchMessage = mismatchMsg
            )
        } catch (t: Throwable) {
            TermuxReleaseCheckResult(
                installedVersion = installedVer,
                latestVersion = null,
                updateAvailable = false,
                installSource = installSource,
                errorMessage = t.message ?: "Failed to check Termux releases."
            )
        }
    }

    fun downloadTermuxApk(url: String, fileName: String): Result<Long> = runCatching {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val safeName = fileName.replace(Regex("""[^A-Za-z0-9._-]"""), "_").ifBlank { "termux-latest.apk" }
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle("Termux Update ($safeName)")
            .setDescription("Downloading Termux APK from GitHub Releases")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setMimeType("application/vnd.android.package-archive")
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, safeName)
        dm.enqueue(request)
    }

    fun buildInstallDownloadedApkIntent(downloadId: Long): Result<Intent> = runCatching {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val query = DownloadManager.Query().setFilterById(downloadId)
        val cursor = dm.query(query) ?: error("Download not found.")
        cursor.use { c ->
            if (!c.moveToFirst()) error("Download entry missing.")
            val statusIdx = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val statusVal = if (statusIdx >= 0) c.getInt(statusIdx) else -1
            if (statusVal != DownloadManager.STATUS_SUCCESSFUL) {
                error("Download not finished yet (status=$statusVal).")
            }
            val uriIdx = c.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
            val localUriStr = if (uriIdx >= 0) c.getString(uriIdx) else null
            val localFile = localUriStr?.let { Uri.parse(it).path }?.let(::File)
                ?: error("Downloaded APK file path unavailable.")
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                localFile
            )
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    private fun pickBestApkAsset(assets: List<JsonObject>): JsonObject? {
        val apkAssets = assets.filter {
            it["name"]?.jsonPrimitive?.contentOrNull?.endsWith(".apk", ignoreCase = true) == true
        }
        if (apkAssets.isEmpty()) return null
        val abis = Build.SUPPORTED_ABIS.orEmpty().map { it.lowercase() }
        for (abi in abis) {
            val match = apkAssets.firstOrNull { asset ->
                val name = asset["name"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
                abi in name
            }
            if (match != null) return match
        }
        return apkAssets.firstOrNull {
            "universal" in it["name"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
        } ?: apkAssets.first()
    }

    companion object {
        const val TEST_CONNECTION_TIMEOUT_SEC = 30
        const val DEFAULT_AGENT_TIMEOUT_SEC = 120

        fun formatExceptionWithClass(t: Throwable): String {
            val cls = t::class.java.simpleName.ifBlank { t::class.java.name }
            val msg = t.message?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            return if (msg != null) "$cls: $msg" else "$cls (no detail message)"
        }

        fun buildTimeoutDiagnosticsMessage(
            timeoutSec: Int,
            serviceStartAccepted: Boolean,
            callbackReceived: Boolean
        ): String {
            val sentStr = if (serviceStartAccepted) "yes" else "no"
            val cbStr = if (callbackReceived) "yes" else "no"
            return "Command was sent but no result came back after ${timeoutSec}s (startForegroundService accepted: $sentStr, PendingIntent callback received: $cbStr)."
        }

        fun compareSemver(a: String, b: String): Int {
            val partsA = a.split(Regex("""[^0-9]+""")).filter { it.isNotEmpty() }.map { it.toIntOrNull() ?: 0 }
            val partsB = b.split(Regex("""[^0-9]+""")).filter { it.isNotEmpty() }.map { it.toIntOrNull() ?: 0 }
            val maxLen = maxOf(partsA.size, partsB.size)
            for (i in 0 until maxLen) {
                val va = partsA.getOrElse(i) { 0 }
                val vb = partsB.getOrElse(i) { 0 }
                if (va != vb) return va.compareTo(vb)
            }
            return 0
        }
    }
}
