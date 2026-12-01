package com.atoncode.app.feature.sessions

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.atoncode.app.core.background.AgentBackgroundNotificationHelper
import com.atoncode.app.core.termux.TermuxAccessLevel
import com.atoncode.app.core.termux.TermuxBridge
import com.atoncode.app.core.termux.TermuxCommandSpec
import com.atoncode.app.core.termux.TermuxEnvironmentStatus
import com.atoncode.app.core.termux.TermuxStatus
import com.atoncode.app.core.ui.components.TermuxSetupModalDialog
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.example.R
import kotlinx.coroutines.launch

data class BackgroundPermissionStatus(
    val notificationsGranted: Boolean,
    val batteryUnrestricted: Boolean,
    val allFilesAccessGranted: Boolean
) {
    val allDetectableGranted: Boolean
        get() = notificationsGranted && batteryUnrestricted && allFilesAccessGranted
}

fun readBackgroundPermissionStatus(context: Context): BackgroundPermissionStatus {
    val notifications = AgentBackgroundNotificationHelper.hasNotificationPermission(context)
    val battery = runCatching {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
    }.getOrDefault(true)
    val allFiles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
    } else {
        true
    }
    return BackgroundPermissionStatus(
        notificationsGranted = notifications,
        batteryUnrestricted = battery,
        allFilesAccessGranted = allFiles
    )
}

@SuppressLint("BatteryLife")
@Composable
fun BackgroundWorkDialog(
    termuxBridge: TermuxBridge? = null,
    appLanguage: String = "system",
    termuxAccessLevel: TermuxAccessLevel = TermuxAccessLevel.READ_WRITE,
    onSelectTermuxAccessLevel: (TermuxAccessLevel) -> Unit = {},
    onLater: () -> Unit,
    onCompleted: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val bridge = remember(termuxBridge, context) { termuxBridge ?: TermuxBridge(context.applicationContext) }
    var status by remember { mutableStateOf(readBackgroundPermissionStatus(context)) }
    var termuxStatus by remember { mutableStateOf<TermuxEnvironmentStatus?>(null) }
    var isCheckingTermux by remember { mutableStateOf(false) }
    var isInstallingPkgs by remember { mutableStateOf(false) }
    var pkgInstallOutput by remember { mutableStateOf<String?>(null) }
    var showTermuxWizard by remember { mutableStateOf(false) }

    fun refreshTermux(probe: Boolean) {
        scope.launch {
            isCheckingTermux = true
            termuxStatus = bridge.status(workDir = null, probeExternalApps = probe)
            isCheckingTermux = false
        }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        refreshTermux(probe = false)
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        status = readBackgroundPermissionStatus(context)
    }

    val settingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        status = readBackgroundPermissionStatus(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = readBackgroundPermissionStatus(context)
                refreshTermux(probe = showTermuxWizard)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun launchWithFallback(primary: Intent, fallback: Intent? = null) {
        runCatching {
            settingsLauncher.launch(primary)
        }.onFailure {
            if (fallback != null) {
                runCatching { settingsLauncher.launch(fallback) }
            }
        }
    }

    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            launchWithFallback(
                primary = intent,
                fallback = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                )
            )
        }
    }

    fun requestBatteryOptimization() {
        val primary = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        )
        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        launchWithFallback(primary, fallback)
    }

    fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val primary = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            launchWithFallback(primary, fallback)
        }
    }

    fun openAppSettings() {
        launchWithFallback(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
        )
    }

    Dialog(
        onDismissRequest = onLater,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp)
            ) {
                Text(
                    text = stringResource(R.string.bg_work_dialog_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(12.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = stringResource(R.string.bg_work_dialog_intro),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    BackgroundPermissionRow(
                        title = "Notifications",
                        description = "Shows the \"working\" notification that keeps the agent alive, and tells you when a task is done.",
                        granted = status.notificationsGranted,
                        buttonLabel = "Allow",
                        testTag = "bg_perm_notifications",
                        onAction = ::requestNotifications
                    )

                    BackgroundPermissionRow(
                        title = "Run in background (battery)",
                        description = "Lets the agent keep coding with the screen off or the phone locked. Choose \"Allow\" / \"Unrestricted\".",
                        granted = status.batteryUnrestricted,
                        buttonLabel = "Allow",
                        testTag = "bg_perm_battery",
                        onAction = ::requestBatteryOptimization
                    )

                    BackgroundPermissionRow(
                        title = "All files access",
                        description = "Lets the agent read and write your project folders on internal storage or the SD card.",
                        granted = status.allFilesAccessGranted,
                        buttonLabel = "Allow",
                        testTag = "bg_perm_all_files",
                        onAction = ::requestAllFilesAccess
                    )

                    BackgroundPermissionRow(
                        title = "Auto-start / background activity",
                        description = "On Xiaomi, Oppo, Vivo, Realme, Samsung and similar phones also enable Auto-start, set Battery to \"No restrictions\" and keep the app out of \"sleeping apps\". This cannot be detected, so please check it once.",
                        granted = false,
                        showGrantedTick = false,
                        buttonLabel = "Open app settings",
                        testTag = "bg_perm_app_settings",
                        onAction = ::openAppSettings
                    )

                    val termuxReady = termuxStatus?.status == TermuxStatus.READY
                    BackgroundPermissionRow(
                        title = "Connect Termux (optional)",
                        description = when (termuxStatus?.status) {
                            TermuxStatus.READY -> "Connected (${termuxStatus?.versionName ?: "ready"}). Python, Git & Node commands run inside Termux."
                            TermuxStatus.NOT_INSTALLED -> "Run Python, Git, Node.js & pkg inside the real Termux app. Not installed yet."
                            else -> "Optional: connect the real Termux app so ATON can run Python, Git, Node & pkg commands."
                        },
                        granted = termuxReady,
                        buttonLabel = "Set up",
                        testTag = "bg_perm_connect_termux",
                        onAction = {
                            refreshTermux(probe = true)
                            showTermuxWizard = true
                        }
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onLater,
                        modifier = Modifier.testTag("background_work_later_button")
                    ) {
                        Text("Later", color = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            when {
                                !status.notificationsGranted -> requestNotifications()
                                !status.batteryUnrestricted -> requestBatteryOptimization()
                                !status.allFilesAccessGranted -> requestAllFilesAccess()
                                else -> onCompleted()
                            }
                        },
                        modifier = Modifier.testTag("background_work_allow_next_button")
                    ) {
                        Text(
                            text = if (status.allDetectableGranted) "Done" else "Allow next",
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }

    if (showTermuxWizard) {
        TermuxSetupModalDialog(
            status = termuxStatus,
            accessLevel = termuxAccessLevel,
            appLanguage = appLanguage,
            isChecking = isCheckingTermux,
            isInstallingPackages = isInstallingPkgs,
            packageInstallMessage = pkgInstallOutput,
            onRecheck = { refreshTermux(probe = true) },
            onOpenTermux = { bridge.openTermux() },
            onInstallPackages = {
                scope.launch {
                    isInstallingPkgs = true
                    pkgInstallOutput = "Installing python, git, nodejs in Termux…"
                    val res = bridge.run(
                        command = TermuxCommandSpec.DEFAULT_DEV_PACKAGES_CMD,
                        workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
                        background = true,
                        timeoutSec = 300
                    )
                    pkgInstallOutput = if (res.isSuccess) {
                        "Installed python, git and nodejs."
                    } else {
                        res.errorMessage ?: res.stderr.ifBlank { "Package install failed." }
                    }
                    isInstallingPkgs = false
                    refreshTermux(probe = true)
                }
            },
            onSelectAccessLevel = onSelectTermuxAccessLevel,
            onDismiss = { showTermuxWizard = false }
        )
    }
}

@Composable
private fun BackgroundPermissionRow(
    title: String,
    description: String,
    granted: Boolean,
    buttonLabel: String,
    testTag: String,
    onAction: () -> Unit,
    showGrantedTick: Boolean = true
) {
    val atonColors = LocalAtonColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        if (showGrantedTick && granted) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Allowed",
                    tint = atonColors.success,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Allowed",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = atonColors.success
                )
            }
        } else {
            FilledTonalButton(
                onClick = onAction,
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier.testTag(testTag)
            ) {
                Text(
                    text = buttonLabel,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}
