@file:Suppress("DEPRECATION")

package com.atoncode.app.core.ui.components

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.atoncode.app.core.termux.TermuxAccessLevel
import com.atoncode.app.core.termux.TermuxBridge
import com.atoncode.app.core.termux.TermuxCommandSpec
import com.atoncode.app.core.termux.TermuxDiagnosisStep
import com.atoncode.app.core.termux.TermuxEnvironmentStatus
import com.atoncode.app.core.termux.TermuxReleaseCheckResult
import com.atoncode.app.core.termux.TermuxStatus
import com.atoncode.app.core.termux.TermuxStrings
import com.atoncode.app.core.ui.theme.LocalAtonColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TermuxGuidedSetupCard(
    status: TermuxEnvironmentStatus?,
    accessLevel: TermuxAccessLevel,
    appLanguage: String,
    isChecking: Boolean = false,
    isInstallingPackages: Boolean = false,
    packageInstallMessage: String? = null,
    onRecheck: () -> Unit,
    onOpenTermux: () -> Unit,
    onInstallPackages: () -> Unit,
    onSelectAccessLevel: (TermuxAccessLevel) -> Unit,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val atonColors = LocalAtonColors.current
    val copy = remember(appLanguage) { TermuxStrings.copyFor(appLanguage) }
    var copiedBanner by remember { mutableStateOf<String?>(null) }

    val runCommandPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        onRecheck()
    }

    val allFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        onRecheck()
    }

    LaunchedEffect(copiedBanner) {
        if (copiedBanner != null) {
            delay(2500L)
            copiedBanner = null
        }
    }

    val step = status?.diagnosisStep ?: TermuxDiagnosisStep.INSTALL_TERMUX

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("termux_guided_setup_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                status?.playStoreWarning == true -> MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
                step == TermuxDiagnosisStep.READY -> atonColors.success.copy(alpha = 0.45f)
                else -> LocalAtonColors.current.subtleBorder
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (step == TermuxDiagnosisStep.READY) Icons.Rounded.CheckCircle else Icons.Rounded.Terminal,
                    contentDescription = "Termux",
                    tint = if (step == TermuxDiagnosisStep.READY) atonColors.success else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    val heading = when (step) {
                        TermuxDiagnosisStep.NONE, TermuxDiagnosisStep.INSTALL_TERMUX -> copy.missingTitle
                        TermuxDiagnosisStep.OPEN_TERMUX_ONCE -> copy.openOnceTitle
                        TermuxDiagnosisStep.GRANT_PERMISSION -> copy.permTitle
                        TermuxDiagnosisStep.ALLOW_EXTERNAL_APPS -> copy.extAppsTitle
                        TermuxDiagnosisStep.ALLOW_STORAGE -> copy.storageTermuxTitle
                        TermuxDiagnosisStep.INSTALL_PACKAGES -> copy.installPkgsTitle
                        TermuxDiagnosisStep.READY -> copy.connectedTitle
                    }
                    Text(
                        text = heading,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (status?.versionName != null) {
                        Text(
                            text = "Termux ${status.versionName} • ${status.installSource.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (onDismiss != null) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("termux_setup_dismiss_btn")
                    ) {
                        Text("Close")
                    }
                }
            }

            if (status?.playStoreWarning == true) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = copy.playStoreWarning,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            when (step) {
                TermuxDiagnosisStep.NONE, TermuxDiagnosisStep.INSTALL_TERMUX -> {
                    Text(
                        text = copy.missingBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
                    ) {
                        Text(
                            text = copy.playStoreWarning,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                runCatching { uriHandler.openUri("https://f-droid.org/packages/com.termux/") }
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("termux_open_fdroid_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(copy.openFdroid)
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching { uriHandler.openUri("https://github.com/termux/termux-app/releases/latest") }
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("termux_open_github_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(copy.openGithub)
                        }
                        PrimaryButton(
                            text = copy.iInstalledIt,
                            onClick = onRecheck,
                            isLoading = isChecking,
                            testTag = "termux_installed_recheck_btn"
                        )
                    }
                }

                TermuxDiagnosisStep.OPEN_TERMUX_ONCE -> {
                    Text(
                        text = copy.openOnceBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PrimaryButton(
                            text = copy.openTermuxBtn,
                            onClick = onOpenTermux,
                            testTag = "termux_open_once_btn"
                        )
                        SecondaryButton(
                            text = copy.recheckBtn,
                            onClick = onRecheck,
                            enabled = !isChecking,
                            testTag = "termux_recheck_btn"
                        )
                    }
                }

                TermuxDiagnosisStep.GRANT_PERMISSION -> {
                    Text(
                        text = copy.permBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PrimaryButton(
                            text = copy.allowPermBtn,
                            onClick = {
                                runCommandPermLauncher.launch(TermuxCommandSpec.PERMISSION_RUN_COMMAND)
                            },
                            isLoading = isChecking,
                            testTag = "termux_grant_permission_btn"
                        )
                        SecondaryButton(
                            text = copy.recheckBtn,
                            onClick = onRecheck,
                            enabled = !isChecking,
                            testTag = "termux_perm_recheck_btn"
                        )
                    }
                }

                TermuxDiagnosisStep.ALLOW_EXTERNAL_APPS -> {
                    TermuxMonospaceCommandBox(
                        command = TermuxCommandSpec.EXTERNAL_APPS_ENABLE_CMD,
                        copyLabel = copy.copyCmdBtn,
                        onCopy = {
                            clipboard.setText(AnnotatedString(TermuxCommandSpec.EXTERNAL_APPS_ENABLE_CMD))
                            copiedBanner = copy.copiedFeedback
                        }
                    )
                    Text(
                        text = copy.extAppsSteps,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(TermuxCommandSpec.EXTERNAL_APPS_ENABLE_CMD))
                                copiedBanner = copy.copiedFeedback
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("termux_copy_ext_apps_btn")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(copy.copyCmdBtn)
                        }
                        PrimaryButton(
                            text = copy.openTermuxBtn,
                            onClick = onOpenTermux,
                            testTag = "termux_ext_apps_open_btn"
                        )
                        SecondaryButton(
                            text = copy.recheckBtn,
                            onClick = onRecheck,
                            enabled = !isChecking,
                            testTag = "termux_ext_apps_recheck_btn"
                        )
                    }
                }

                TermuxDiagnosisStep.ALLOW_STORAGE -> {
                    if (status?.storageNeedsSetup == true) {
                        Text(
                            text = copy.storageTermuxSteps,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TermuxMonospaceCommandBox(
                            command = TermuxCommandSpec.STORAGE_SETUP_CMD,
                            copyLabel = copy.copyCmdBtn,
                            onCopy = {
                                clipboard.setText(AnnotatedString(TermuxCommandSpec.STORAGE_SETUP_CMD))
                                copiedBanner = copy.copiedFeedback
                            }
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(TermuxCommandSpec.STORAGE_SETUP_CMD))
                                    copiedBanner = copy.copiedFeedback
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("termux_copy_storage_cmd_btn")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(copy.copyCmdBtn)
                            }
                            PrimaryButton(
                                text = copy.openTermuxBtn,
                                onClick = onOpenTermux,
                                testTag = "termux_storage_open_btn"
                            )
                        }
                    }
                    if (status?.hasAllFilesAccess == false && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Text(
                            text = "${copy.allFilesTitle}: ${copy.allFilesBody}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PrimaryButton(
                                text = copy.openSettingsBtn,
                                onClick = {
                                    val primary = Intent(
                                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                    val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                                    runCatching { allFilesLauncher.launch(primary) }
                                        .onFailure { runCatching { allFilesLauncher.launch(fallback) } }
                                },
                                testTag = "termux_all_files_settings_btn"
                            )
                            SecondaryButton(
                                text = copy.recheckBtn,
                                onClick = onRecheck,
                                enabled = !isChecking,
                                testTag = "termux_storage_recheck_btn"
                            )
                        }
                    } else {
                        SecondaryButton(
                            text = copy.recheckBtn,
                            onClick = onRecheck,
                            enabled = !isChecking,
                            testTag = "termux_storage_recheck_btn"
                        )
                    }
                }

                TermuxDiagnosisStep.INSTALL_PACKAGES -> {
                    Text(
                        text = copy.installPkgsBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!packageInstallMessage.isNullOrBlank()) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = atonColors.codeSurface
                        ) {
                            Text(
                                text = packageInstallMessage,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PrimaryButton(
                            text = if (isInstallingPackages) copy.installingPkgsText else copy.installPkgsBtn,
                            onClick = onInstallPackages,
                            isLoading = isInstallingPackages,
                            testTag = "termux_install_packages_btn"
                        )
                        SecondaryButton(
                            text = copy.openTermuxBtn,
                            onClick = onOpenTermux,
                            testTag = "termux_pkgs_open_btn"
                        )
                        SecondaryButton(
                            text = copy.recheckBtn,
                            onClick = onRecheck,
                            enabled = !isChecking && !isInstallingPackages,
                            testTag = "termux_pkgs_recheck_btn"
                        )
                    }
                }

                TermuxDiagnosisStep.READY -> {
                    Text(
                        text = copy.connectedBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    status?.pythonVersion?.takeIf { it.isNotBlank() }?.let { pyVer ->
                        Text(
                            text = "Detected: $pyVer",
                            style = MaterialTheme.typography.labelMedium,
                            color = atonColors.success
                        )
                    }
                    TermuxAccessLevelSelector(
                        selected = accessLevel,
                        note = copy.accessEnforcementNote,
                        onSelect = onSelectAccessLevel
                    )
                }
            }

            if (copiedBanner != null) {
                Text(
                    text = copiedBanner.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = atonColors.success
                )
            }
            if (!status?.detailMessage.isNullOrBlank() && step != TermuxDiagnosisStep.READY) {
                Text(
                    text = status?.detailMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun TermuxAccessLevelSelector(
    selected: TermuxAccessLevel,
    note: String,
    onSelect: (TermuxAccessLevel) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TermuxAccessLevel.entries.forEach { level ->
                val isSelected = selected == level
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) MaterialTheme.colorScheme.primary else LocalAtonColors.current.subtleBorder
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clickable { onSelect(level) }
                        .testTag("termux_access_pill_${level.name.lowercase()}")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = level.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        Text(
            text = "${selected.description} $note",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun TermuxMonospaceCommandBox(
    command: String,
    copyLabel: String,
    onCopy: () -> Unit
) {
    val atonColors = LocalAtonColors.current
    Surface(
        shape = MaterialTheme.shapes.small,
        color = atonColors.codeSurface,
        border = BorderStroke(1.dp, atonColors.subtleBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = command,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
            )
            TextButton(
                onClick = onCopy,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(copyLabel, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
fun TermuxSetupModalDialog(
    status: TermuxEnvironmentStatus?,
    accessLevel: TermuxAccessLevel,
    appLanguage: String,
    isChecking: Boolean,
    isInstallingPackages: Boolean = false,
    packageInstallMessage: String? = null,
    onRecheck: () -> Unit,
    onOpenTermux: () -> Unit,
    onInstallPackages: () -> Unit,
    onSelectAccessLevel: (TermuxAccessLevel) -> Unit,
    onDismiss: () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRecheck()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 24.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TermuxGuidedSetupCard(
                    status = status,
                    accessLevel = accessLevel,
                    appLanguage = appLanguage,
                    isChecking = isChecking,
                    isInstallingPackages = isInstallingPackages,
                    packageInstallMessage = packageInstallMessage,
                    onRecheck = onRecheck,
                    onOpenTermux = onOpenTermux,
                    onInstallPackages = onInstallPackages,
                    onSelectAccessLevel = onSelectAccessLevel,
                    onDismiss = null
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("termux_modal_done_btn")
                    ) {
                        Text(if (status?.status == TermuxStatus.READY) "Done" else "Close")
                    }
                }
            }
        }
    }
}

@Composable
fun TermuxInteractiveCommandCard(
    command: String,
    workDir: String?,
    appLanguage: String,
    onOpenInTermux: (String, String?) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    val copy = remember(appLanguage) { TermuxStrings.copyFor(appLanguage) }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("termux_interactive_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, atonColors.warning.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Terminal, contentDescription = null, tint = atonColors.warning, modifier = Modifier.size(18.dp))
                Text(
                    text = copy.interactiveTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = copy.interactiveBody,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Surface(
                shape = MaterialTheme.shapes.small,
                color = atonColors.codeSurface
            ) {
                Text(
                    text = if (workDir.isNullOrBlank()) "$ $command" else "$workDir $ $command",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Dismiss")
                }
                PrimaryButton(
                    text = "Open in Termux",
                    onClick = { onOpenInTermux(command, workDir) },
                    testTag = "termux_interactive_open_btn"
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TermuxUpdateCard(
    release: TermuxReleaseCheckResult,
    termuxBridge: TermuxBridge?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val atonColors = LocalAtonColors.current
    var downloadId by remember(release.apkDownloadUrl) { mutableStateOf<Long?>(null) }
    var downloadStatusText by remember(release.apkDownloadUrl) { mutableStateOf<String?>(null) }
    var downloadReady by remember(release.apkDownloadUrl) { mutableStateOf(false) }

    LaunchedEffect(downloadId) {
        val id = downloadId ?: return@LaunchedEffect
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return@LaunchedEffect
        while (!downloadReady) {
            val query = DownloadManager.Query().setFilterById(id)
            val statusVal = runCatching {
                dm.query(query)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
                        if (idx >= 0) c.getInt(idx) else -1
                    } else -1
                } ?: -1
            }.getOrDefault(-1)
            when (statusVal) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    downloadReady = true
                    downloadStatusText = "APK downloaded. Tap Install APK to verify and install."
                }
                DownloadManager.STATUS_FAILED -> {
                    downloadStatusText = "APK download failed. Open GitHub Releases manually."
                    break
                }
                DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PENDING -> {
                    downloadStatusText = "Downloading APK…"
                }
            }
            delay(800L)
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("termux_update_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (release.signatureMismatchWarning) MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
            else atonColors.subtleBorder
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Termux App Update Check",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(onClick = onDismiss) {
                    Text("Dismiss")
                }
            }
            Text(
                text = buildString {
                    append("Installed: ${release.installedVersion ?: "Not installed"}")
                    release.latestVersion?.let { append(" • Latest GitHub: $it") }
                    append(" (${release.installSource.label})")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!release.errorMessage.isNullOrBlank()) {
                Text(
                    text = release.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            } else if (!release.updateAvailable && release.latestVersion != null) {
                Text(
                    text = "You are up to date with GitHub Releases.",
                    style = MaterialTheme.typography.bodySmall,
                    color = atonColors.success
                )
            }

            if (release.signatureMismatchWarning && !release.mismatchMessage.isNullOrBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = release.mismatchMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (!downloadStatusText.isNullOrBlank()) {
                Text(
                    text = downloadStatusText.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { runCatching { uriHandler.openUri(release.releasePageUrl) } },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open GitHub Releases")
                }
                val apkUrl = release.apkDownloadUrl
                if (termuxBridge != null && !apkUrl.isNullOrBlank() && !release.signatureMismatchWarning && !downloadReady) {
                    PrimaryButton(
                        text = if (downloadId != null) "Downloading…" else "Download APK",
                        isLoading = downloadId != null && !downloadReady,
                        onClick = {
                            termuxBridge.downloadTermuxApk(apkUrl, release.apkFileName ?: "termux-latest.apk")
                                .onSuccess { id ->
                                    downloadId = id
                                    downloadStatusText = "Started APK download…"
                                }
                                .onFailure { err ->
                                    downloadStatusText = err.message ?: "Download failed."
                                }
                        },
                        leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        testTag = "termux_download_apk_btn"
                    )
                }
                val readyId = downloadId
                if (termuxBridge != null && downloadReady && readyId != null) {
                    PrimaryButton(
                        text = "Install APK",
                        onClick = {
                            if (!termuxBridge.canRequestInstallPackages() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                val unknownIntent = Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                runCatching { context.startActivity(unknownIntent) }
                                downloadStatusText = "Enable 'Allow from this source' then tap Install APK again."
                            } else {
                                termuxBridge.buildInstallDownloadedApkIntent(readyId)
                                    .onSuccess { intent -> context.startActivity(intent) }
                                    .onFailure { err -> downloadStatusText = err.message ?: "Install intent failed." }
                            }
                        },
                        testTag = "termux_install_apk_btn"
                    )
                }
            }
        }
    }
}

@Composable
fun TermuxAccessChangeApprovalCard(
    currentAccess: TermuxAccessLevel,
    targetAccess: TermuxAccessLevel,
    onApprove: () -> Unit,
    onDeny: () -> Unit,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("termux_access_approval_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    text = "Change Termux access to ${targetAccess.label}?",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = "Current: ${currentAccess.label} -> Requested: ${targetAccess.label}. ${targetAccess.description}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                SecondaryButton(
                    text = "Deny",
                    onClick = onDeny,
                    testTag = "termux_access_deny_btn"
                )
                PrimaryButton(
                    text = "Approve",
                    onClick = onApprove,
                    testTag = "termux_access_approve_btn"
                )
            }
        }
    }
}
