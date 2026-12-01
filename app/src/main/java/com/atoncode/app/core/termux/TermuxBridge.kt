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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    private val json = Json { ignoreUnknownKeys = true }

    fun isInstalled(): Boolean = getTermuxPackageInfo() != null

    fun hasRunCommandPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, TermuxCommandSpec.PERMISSION_RUN_COMMAND) ==
            PackageManager.PERMISSION_GRANTED

    fun hasAllFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            true
        }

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
        val pkgInfo = getTermuxPackageInfo()
        val allFiles = hasAllFilesAccess()
        if (pkgInfo == null) {
            return@withContext TermuxEnvironmentStatus(
                status = TermuxStatus.NOT_INSTALLED,
                diagnosisStep = TermuxDiagnosisStep.INSTALL_TERMUX,
                detailMessage = "Termux is not installed. Install it from F-Droid or GitHub Releases (never Google Play Store).",
                hasAllFilesAccess = allFiles,
                checkedWorkDir = workDir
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
            return@withContext TermuxEnvironmentStatus(
                status = TermuxStatus.INSTALLED_NO_PERMISSION,
                diagnosisStep = TermuxDiagnosisStep.GRANT_PERMISSION,
                versionName = versionName,
                versionCode = versionCode,
                installerPackage = installer,
                installSource = source,
                playStoreWarning = playStoreWarn,
                sourceNote = sourceNote,
                detailMessage = "Grant Termux RUN_COMMAND permission to run commands.",
                hasAllFilesAccess = allFiles,
                checkedWorkDir = workDir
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
                detailMessage = if (cachedReady) "Termux ready" else "Tap Re-check to test Termux connection.",
                hasAllFilesAccess = allFiles,
                checkedWorkDir = workDir
            )
        }

        val probeOutcome = executeRawCommand(
            command = TermuxCommandSpec.TEST_PROBE_CMD,
            workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
            background = true,
            timeoutSec = 7
        )

        if (probeOutcome.isFailure) {
            val err = probeOutcome.exceptionOrNull()
            val kind = (err as? TermuxException)?.kind
            val step = when (kind) {
                TermuxException.Kind.PERMISSION_MISSING -> TermuxDiagnosisStep.GRANT_PERMISSION
                TermuxException.Kind.NEVER_OPENED, TermuxException.Kind.TIMEOUT, TermuxException.Kind.TERMUX_CRASHED ->
                    TermuxDiagnosisStep.OPEN_TERMUX_ONCE
                else -> TermuxDiagnosisStep.ALLOW_EXTERNAL_APPS
            }
            val mappedStatus = if (kind == TermuxException.Kind.PERMISSION_MISSING) {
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
                detailMessage = err?.message ?: "Termux setup incomplete.",
                hasAllFilesAccess = allFiles,
                checkedWorkDir = workDir
            )
        }

        val probeRes = probeOutcome.getOrThrow()
        if (probeRes.internalErr != 0) {
            val failKind = TermuxOutputProcessor.classifyCommandFailure(
                internalErr = probeRes.internalErr,
                errmsg = probeRes.errorMessage,
                timedOut = false
            )
            val step = when (failKind) {
                TermuxException.Kind.NEVER_OPENED -> TermuxDiagnosisStep.OPEN_TERMUX_ONCE
                TermuxException.Kind.PERMISSION_MISSING -> TermuxDiagnosisStep.GRANT_PERMISSION
                else -> TermuxDiagnosisStep.ALLOW_EXTERNAL_APPS
            }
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
                detailMessage = probeRes.errorMessage ?: "Termux external apps access is disabled.",
                hasAllFilesAccess = allFiles,
                checkedWorkDir = workDir
            )
        }

        lastReadyTimestampMs.set(System.currentTimeMillis())

        val lines = probeRes.stdout.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val pythonLine = lines.firstOrNull { it.startsWith("Python ", ignoreCase = true) }
        val pythonAvailable = pythonLine != null

        var storageNeedsSetup = false
        val normalizedWorkDir = workDir?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("content://") }
        if (normalizedWorkDir != null && normalizedWorkDir.startsWith("/storage/emulated/0")) {
            val dirCheck = executeRawCommand(
                command = "cd ${TermuxCommandDetector.shellSingleQuote(normalizedWorkDir)} && pwd",
                workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
                background = true,
                timeoutSec = 5
            ).getOrNull()
            if (dirCheck == null || dirCheck.exitCode != 0 || dirCheck.internalErr != 0) {
                storageNeedsSetup = true
            }
        } else if (!allFiles) {
            // If no active project yet, check if Termux can list /storage/emulated/0
            val storageProbe = executeRawCommand(
                command = "ls /storage/emulated/0 >/dev/null 2>&1 && echo STORAGE_OK || echo STORAGE_DENIED",
                workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
                background = true,
                timeoutSec = 5
            ).getOrNull()
            if (storageProbe == null || "STORAGE_DENIED" in storageProbe.stdout) {
                storageNeedsSetup = true
            }
        }

        val finalStep = when {
            storageNeedsSetup || !allFiles -> TermuxDiagnosisStep.ALLOW_STORAGE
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
                "Termux is ready, but shared storage permission is needed for /storage/emulated/0."
            } else if (!pythonAvailable) {
                "Termux is connected. Python is not installed yet."
            } else {
                "Termux connected (${pythonLine ?: "shell ready"})."
            },
            hasAllFilesAccess = allFiles,
            storageNeedsSetup = storageNeedsSetup,
            checkedWorkDir = workDir,
            pythonAvailable = pythonAvailable,
            pythonVersion = pythonLine
        )
    }

    suspend fun run(
        command: String,
        workDir: String? = null,
        background: Boolean = true,
        timeoutSec: Int = 120
    ): TermuxRunResult = withContext(Dispatchers.IO) {
        if (!isInstalled()) {
            throw TermuxException(
                TermuxException.Kind.NOT_INSTALLED,
                "Termux is not installed. Install Termux from F-Droid or GitHub Releases."
            )
        }
        if (!hasRunCommandPermission()) {
            throw TermuxException(
                TermuxException.Kind.PERMISSION_MISSING,
                "Missing com.termux.permission.RUN_COMMAND permission. Connect Termux to grant it."
            )
        }

        val effectiveWorkDir = resolveUsableWorkDir(workDir)
        val now = System.currentTimeMillis()
        val staleMs = 10 * 60 * 1000L
        if (lastReadyTimestampMs.get() == 0L || (now - lastReadyTimestampMs.get()) > staleMs) {
            // Silently wake/ping Termux once before executing the command
            executeRawCommand(
                command = "echo ok",
                workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
                background = true,
                timeoutSec = 6
            ).onSuccess { res ->
                if (res.internalErr == 0 && res.exitCode == 0) {
                    lastReadyTimestampMs.set(System.currentTimeMillis())
                }
            }
        }

        var attemptResult = executeRawCommand(
            command = command,
            workDir = effectiveWorkDir,
            background = background,
            timeoutSec = timeoutSec
        )

        if (shouldRetryAfterAutoWake(attemptResult)) {
            delay(400L)
            executeRawCommand(
                command = "echo ok",
                workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
                background = true,
                timeoutSec = 6
            )
            delay(300L)
            attemptResult = executeRawCommand(
                command = command,
                workDir = effectiveWorkDir,
                background = background,
                timeoutSec = timeoutSec
            )
        }

        val result = attemptResult.getOrElse { err ->
            throw (err as? TermuxException ?: TermuxException(
                TermuxException.Kind.EXECUTION_FAILED,
                err.message ?: "Failed to communicate with Termux.",
                err
            ))
        }

        if (result.internalErr != 0) {
            val kind = TermuxOutputProcessor.classifyCommandFailure(
                internalErr = result.internalErr,
                errmsg = result.errorMessage,
                timedOut = false
            )
            val clearMsg = when (kind) {
                TermuxException.Kind.EXTERNAL_APPS_OFF ->
                    "Termux 'allow-external-apps=true' is disabled. Add it to ~/.termux/termux.properties and run termux-reload-settings."
                TermuxException.Kind.NEVER_OPENED ->
                    "Termux has not finished initializing yet. Open Termux once until the prompt (~$) appears."
                TermuxException.Kind.WORKDIR_NOT_ACCESSIBLE ->
                    "Termux cannot access working directory '${effectiveWorkDir ?: workDir}'. Run termux-setup-storage and enable All files access."
                TermuxException.Kind.PERMISSION_MISSING ->
                    "Termux RUN_COMMAND permission is missing."
                else -> result.errorMessage ?: "Termux returned error code ${result.internalErr}."
            }
            throw TermuxException(kind, clearMsg)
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
        if (res.internalErr != 0) {
            val kind = TermuxOutputProcessor.classifyCommandFailure(res.internalErr, res.errorMessage, timedOut = false)
            return kind == TermuxException.Kind.EXECUTION_FAILED || kind == TermuxException.Kind.TERMUX_CRASHED
        }
        return false
    }

    private fun resolveUsableWorkDir(requestedWorkDir: String?): String? {
        val raw = requestedWorkDir?.trim().orEmpty()
        if (raw.isBlank()) return TermuxCommandSpec.TERMUX_HOME_PATH
        if (raw.startsWith("content://")) {
            throw TermuxException(
                TermuxException.Kind.WORKDIR_NOT_ACCESSIBLE,
                "Active project uses a SAF content:// URI ($raw) which Termux bash cannot cd into directly. Use a workspace path under /storage/emulated/0/AtonCode or app files."
            )
        }
        val dirFile = File(raw)
        if (!dirFile.exists()) {
            // Allow Termux home paths even if ATON's sandbox cannot stat /data/data/com.termux
            if (raw.startsWith("/data/data/com.termux")) return raw
            throw TermuxException(
                TermuxException.Kind.WORKDIR_NOT_ACCESSIBLE,
                "Working directory does not exist: $raw"
            )
        }
        return raw
    }

    private suspend fun executeRawCommand(
        command: String,
        workDir: String?,
        background: Boolean,
        timeoutSec: Int
    ): Result<TermuxRunResult> {
        val spec = TermuxCommandSpec.forShellCommand(
            command = command,
            workDir = workDir,
            background = background
        )
        val executionId = UUID.randomUUID().toString()
        val deferred = TermuxResultReceiver.registerPending(executionId)

        return try {
            val receiverIntent = Intent(context, TermuxResultReceiver::class.java).apply {
                action = "com.atoncode.app.termux.ACTION_RESULT_$executionId"
                putExtra(TermuxResultReceiver.EXTRA_EXECUTION_ID, executionId)
            }
            val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                requestCodeCounter.incrementAndGet(),
                receiverIntent,
                piFlags
            )

            val serviceIntent = Intent(spec.action).apply {
                component = ComponentName(spec.packageName, spec.serviceClassName)
                putExtra(TermuxCommandSpec.EXTRA_COMMAND_PATH, spec.executablePath)
                putExtra(TermuxCommandSpec.EXTRA_ARGUMENTS, spec.arguments.toTypedArray())
                spec.workDir?.let { putExtra(TermuxCommandSpec.EXTRA_WORKDIR, it) }
                putExtra(TermuxCommandSpec.EXTRA_BACKGROUND, spec.background)
                spec.sessionAction?.let { putExtra(TermuxCommandSpec.EXTRA_SESSION_ACTION, it) }
                putExtra(TermuxCommandSpec.EXTRA_PENDING_INTENT, pendingIntent)
            }

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
            } catch (sec: SecurityException) {
                return Result.failure(
                    TermuxException(
                        TermuxException.Kind.PERMISSION_MISSING,
                        "Termux refused RunCommandService start (missing RUN_COMMAND permission): ${sec.message}",
                        sec
                    )
                )
            } catch (t: Throwable) {
                return Result.failure(
                    TermuxException(
                        TermuxException.Kind.TERMUX_CRASHED,
                        "Could not start Termux service: ${t.message}",
                        t
                    )
                )
            }

            val result = withTimeoutOrNull(timeoutSec.coerceIn(3, 600) * 1000L) {
                deferred.await()
            } ?: return Result.failure(
                TermuxException(
                    TermuxException.Kind.TIMEOUT,
                    "Termux command timed out after ${timeoutSec}s. If Termux was never opened, open it once until ~$ appears."
                )
            )
            Result.success(result)
        } finally {
            TermuxResultReceiver.removePending(executionId)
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
        val effectiveDir = workDir?.takeIf { it.isNotBlank() && !it.startsWith("content://") }
        val spec = TermuxCommandSpec.forShellCommand(
            command = cleanCmd,
            workDir = effectiveDir,
            background = false
        )
        val serviceIntent = Intent(spec.action).apply {
            component = ComponentName(spec.packageName, spec.serviceClassName)
            putExtra(TermuxCommandSpec.EXTRA_COMMAND_PATH, spec.executablePath)
            putExtra(TermuxCommandSpec.EXTRA_ARGUMENTS, spec.arguments.toTypedArray())
            spec.workDir?.let { putExtra(TermuxCommandSpec.EXTRA_WORKDIR, it) }
            putExtra(TermuxCommandSpec.EXTRA_BACKGROUND, false)
            putExtra(TermuxCommandSpec.EXTRA_SESSION_ACTION, "0")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent)
        } else {
            context.startService(serviceIntent)
        }
        // Also bring Termux to foreground if launcher intent is available
        context.packageManager.getLaunchIntentForPackage(TermuxCommandSpec.TERMUX_PACKAGE_NAME)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?.let { runCatching { context.startActivity(it) } }
        Unit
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
