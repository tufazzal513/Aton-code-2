package com.atoncode.app.feature.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.linux.LinuxEnvironmentState
import com.atoncode.app.core.linux.LinuxInstallStage
import com.atoncode.app.core.ui.components.AtonTileTint
import com.atoncode.app.core.ui.components.TintedIconTile
import com.atoncode.app.core.ui.theme.LocalAtonColors
import java.util.Locale

/**
 * "Linux Environment" settings card: explains what the bundled Debian userland
 * is, and drives install / repair / remove.
 */
@Composable
fun LinuxEnvironmentSectionCard(
    state: LinuxEnvironmentState,
    diagnostics: String?,
    onInstall: () -> Unit,
    onReset: () -> Unit,
    onDiagnose: () -> Unit,
    onClearDiagnostics: () -> Unit
) {
    val atonColors = LocalAtonColors.current
    val clipboard = LocalClipboardManager.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_linux_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TintedIconTile(icon = Icons.Rounded.Memory, tint = AtonTileTint.CYAN)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Linux environment",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "A full ${state.distroLabel} userland bundled inside ATON CODE — " +
                            "apt, git, python, node and gcc with no second app installed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

            StatusRow(state = state)

            // A missing PRoot library is a build problem, not something the
            // user can fix by tapping, so say so plainly.
            if (state.missingComponents.isNotEmpty()) {
                Text(
                    text = "This build is missing the PRoot runtime: " +
                        state.missingComponents.joinToString(", ") +
                        ". Rebuild the APK — the GitHub workflow fetches these files.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (state.isBusy) {
                val indeterminate = state.stage != LinuxInstallStage.EXTRACTING
                if (indeterminate) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(
                        progress = { extractionFraction(state) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (state.message.isNotBlank()) {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                }
            } else if (state.message.isNotBlank() && state.error == null) {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            state.error?.let { error ->
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.stage == LinuxInstallStage.READY) {
                    OutlinedButton(
                        onClick = onDiagnose,
                        enabled = !state.isBusy,
                        modifier = Modifier.testTag("settings_linux_diagnose_button")
                    ) {
                        Icon(Icons.Rounded.BugReport, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Run self-check")
                    }
                    OutlinedButton(
                        onClick = onReset,
                        enabled = !state.isBusy,
                        modifier = Modifier.testTag("settings_linux_reset_button")
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Remove")
                    }
                } else {
                    Button(
                        onClick = onInstall,
                        // Blocked while busy, and blocked outright when the
                        // native runtime is absent: installing a rootfs that
                        // nothing can execute would just waste 400 MB.
                        enabled = !state.isBusy && state.missingComponents.isEmpty(),
                        modifier = Modifier.testTag("settings_linux_install_button")
                    ) {
                        if (state.isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.width(16.dp).height(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        } else {
                            Icon(Icons.Rounded.Download, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            if (state.stage == LinuxInstallStage.FAILED) "Retry setup"
                            else "Install Linux environment"
                        )
                    }
                    // A failed runtime check is precisely when the self-check is
                    // worth running, but it used to be hidden behind READY,
                    // leaving "Retry setup" greyed out and no way to find out
                    // why. Keep it reachable in the failure state too.
                    if (state.stage == LinuxInstallStage.FAILED) {
                        OutlinedButton(
                            onClick = onDiagnose,
                            enabled = !state.isBusy,
                            modifier = Modifier.testTag("settings_linux_diagnose_button")
                        ) {
                            Icon(Icons.Rounded.BugReport, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Run self-check")
                        }
                    }
                }
            }

            diagnostics?.let { report ->
                HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Self-check output",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = { clipboard.setText(AnnotatedString(report)) }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy")
                    }
                    OutlinedButton(onClick = onClearDiagnostics) { Text("Clear") }
                }
                SelectionContainer {
                    Text(
                        text = report,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_linux_diagnostics")
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusRow(state: LinuxEnvironmentState) {
    val (label, tint) = when (state.stage) {
        LinuxInstallStage.READY -> "Ready" to MaterialTheme.colorScheme.primary
        LinuxInstallStage.FAILED -> "Needs attention" to MaterialTheme.colorScheme.error
        LinuxInstallStage.NOT_INSTALLED -> "Not installed" to MaterialTheme.colorScheme.onSurfaceVariant
        else -> "Working…" to MaterialTheme.colorScheme.tertiary
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = tint,
            modifier = Modifier.weight(1f)
        )
        if (state.installedSizeBytes > 0) {
            Text(
                text = formatBytes(state.installedSizeBytes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Extraction progress is reported as a file count plus bytes written. The
 * archive's own entry count is unknown up front (reading it would mean a second
 * full pass), and Debian slim is consistently around 9500 entries, so that is
 * used as the denominator. The bar is therefore approximate, and the byte count
 * is shown alongside so the user has something exact.
 */
private fun extractionFraction(state: LinuxEnvironmentState): Float {
    val done = state.progress.entriesDone
    if (done <= 0) return 0f
    return (done.toFloat() / ESTIMATED_ENTRIES).coerceIn(0f, 0.99f)
}

private const val ESTIMATED_ENTRIES = 9_500f

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.0f MB", bytes / (1024.0 * 1024))
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
