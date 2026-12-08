package com.atoncode.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.ui.components.AtonTileTint
import com.atoncode.app.core.ui.components.TintedIconTile
import com.atoncode.app.core.ui.theme.LocalAtonColors

/**
 * "Native shell" settings card.
 *
 * This is the PRoot-free path: Termux's `libtermux.so` gives the app a real
 * pseudo-terminal, and the bundled bootstrap provides the userland, relocated
 * in place from `com.termux` to `aton.codes` (both ten characters, so nothing
 * has to be recompiled). What PRoot did with `ptrace` interception, the prefix
 * does with the app's own data directory.
 *
 * The two buttons are diagnostic first: [onProbe] answers "does this phone
 * allow the pty" before anything is downloaded, and [onInstall] extracts the
 * bootstrap and then runs `bash` on the pty to prove the whole chain.
 */
@Composable
fun NativePrefixSectionCard(
    ptyAvailable: Boolean,
    diagnostics: String?,
    onProbe: () -> Unit,
    onInstall: () -> Unit,
    onClear: () -> Unit
) {
    val atonColors = LocalAtonColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_native_prefix_card"),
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
                TintedIconTile(icon = Icons.Rounded.Terminal, tint = AtonTileTint.GREEN)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Native shell (no PRoot)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = "A real terminal through Termux's PTY library. Faster and " +
                            "lighter than the Debian+PRoot path, and it works with the " +
                            "bundled Termux userland.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

            // A missing libtermux.so is a build problem: the JitPack artifact
            // did not ship the armeabi-v7a slice for this device.
            if (!ptyAvailable) {
                Text(
                    text = "This build has no libtermux.so for your CPU. The self-check " +
                        "below will confirm which ABIs the APK contains.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onProbe,
                    modifier = Modifier.testTag("settings_native_pty_probe_button")
                ) {
                    Icon(Icons.Rounded.BugReport, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Test native PTY")
                }
                OutlinedButton(
                    onClick = onInstall,
                    modifier = Modifier.testTag("settings_native_prefix_install_button")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Install prefix")
                }
            }

            diagnostics?.let { report ->
                HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Self-check output",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = onClear) { Text("Clear") }
                }
                SelectionContainer {
                    Text(
                        text = report,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_native_pty_diagnostics")
                    )
                }
            }
        }
    }
}
