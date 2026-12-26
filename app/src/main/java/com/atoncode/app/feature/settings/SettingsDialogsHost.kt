package com.atoncode.app.feature.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens

/**
 * Dialogs that used to be written inline inside `SettingsScreen`'s 1700-line
 * body (Step 4, part E3).
 *
 * Only the blocks that need nothing but their own callbacks were moved, so the
 * bodies are byte-for-byte the old ones: same texts, same shapes, same colours,
 * same test tags. The blocks that close over the screen's 16 `remember` flags
 * stay in `SettingsScreen` for now, because moving them would mean redesigning
 * that state rather than moving code.
 */

/** Confirms wiping every session. Destructive, so the action uses the error colour. */
@Composable
internal fun ClearHistoryConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = themeTokens.surface.surfaceHigh,
        title = { Text("Clear session history?", style = MaterialTheme.typography.titleLarge) },
        text = { Text("Deletes all AI coding sessions and chat messages. Your API keys, providers, and project folders remain intact.") },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeTokens.fill.destructive,
                    contentColor = themeTokens.fill.onDestructive
                )
            ) { Text("Clear all") }
        }
    )
}

/** Explains where keys live and where prompts go. */
@Composable
internal fun PrivacyDialog(onDismiss: () -> Unit) {
    val themeTokens = LocalAtonTokens.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = themeTokens.surface.surfaceHigh,
        title = { Text("Privacy & security", style = MaterialTheme.typography.titleLarge) },
        text = {
            Text("ATON CODE requires no account and routes zero traffic through an application-owned AI proxy. API keys are encrypted locally using Android Keystore AES-256-GCM. When you send a prompt, your device communicates directly with your selected AI provider, which receives the prompt and any project context or files you approve.")
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeTokens.fill.primary,
                    contentColor = themeTokens.fill.onPrimary
                ),
            ) { Text("Close") }
        }
    )
}

/** Third-party library credits. */
@Composable
internal fun LicensesDialog(onDismiss: () -> Unit) {
    val themeTokens = LocalAtonTokens.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = themeTokens.surface.surfaceHigh,
        title = { Text("Open-source licenses", style = MaterialTheme.typography.titleLarge) },
        text = {
            Text(
                "Built with Kotlin, Jetpack Compose, Material Design 3, AndroidX Room, " +
                    "DataStore, Navigation Compose, OkHttp, and Kotlinx Serialization under Apache 2.0.\n\n" +
                    "Typefaces: Inter and JetBrains Mono, both under the SIL Open Font License 1.1. " +
                    "The binary files bundled in this app are unmodified copies of those fonts; " +
                    "the full licence text is available at scripts.sil.org/OFL.\n\n" +
                    "Code editor: sora-editor (https://github.com/Rosemoe/sora-editor), " +
                    "Copyright (C) 2020-2026 Rosemoe, licensed under the GNU Lesser General " +
                    "Public License 2.1 (LGPL-2.1). The library is used unmodified as a normal " +
                    "Gradle dependency (io.github.rosemoe:editor); the licence text is available " +
                    "at gnu.org/licenses/old-licenses/lgpl-2.1.txt."
            )
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeTokens.fill.primary,
                    contentColor = themeTokens.fill.onPrimary
                ),
            ) { Text("Close") }
        }
    )
}

/** Confirms removing a provider together with its saved keys. */
@Composable
internal fun DeleteProviderConfirmDialog(
    providerName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = themeTokens.surface.surfaceHigh,
        title = { Text("Remove $providerName?", style = MaterialTheme.typography.titleLarge) },
        text = {
            Text("Removes its saved API keys and disconnects this provider from your active list.")
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeTokens.fill.destructive,
                    contentColor = themeTokens.fill.onDestructive
                )
            ) {
                Text("Remove")
            }
        }
    )
}

/** Warns that a backup will contain plain-text keys before the picker opens. */
@Composable
internal fun ExportWithKeysConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = themeTokens.surface.surfaceHigh,
        title = { Text("Export with keys?", style = MaterialTheme.typography.titleLarge) },
        text = {
            Text("This file will contain your API keys in plain text. Keep it private.")
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeTokens.fill.destructive,
                    contentColor = themeTokens.fill.onDestructive
                ),
                modifier = Modifier.testTag("export_with_keys_confirm_btn")
            ) {
                Text("Export")
            }
        }
    )
}

/**
 * Paste-a-backup dialog. It owns its own text field state, which is why it can
 * leave `SettingsScreen` while the flag that shows it stays there.
 */
@Composable
internal fun PasteBackupJsonDialog(
    onImport: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    var pastedJson by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = themeTokens.surface.surfaceHigh,
        title = { Text("Paste providers JSON", style = MaterialTheme.typography.titleLarge) },
        text = {
            OutlinedTextField(
                value = pastedJson,
                onValueChange = { pastedJson = it },
                label = { Text("Backup JSON") },
                placeholder = { Text("{\"format\":\"clozed-providers\", ...}") },
                minLines = 5,
                maxLines = 10,
                shape = RoundedCornerShape(12.dp),
                textStyle = AtonMonoTypography.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_paste_json_input")
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = { onImport(pastedJson.trim()) },
                enabled = pastedJson.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("settings_paste_json_confirm_btn"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeTokens.fill.primary,
                    contentColor = themeTokens.fill.onPrimary
                ),
            ) {
                Text("Import")
            }
        }
    )
}
