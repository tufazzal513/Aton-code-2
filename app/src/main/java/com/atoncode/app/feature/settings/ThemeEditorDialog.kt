package com.atoncode.app.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.ui.theme.AtonThemeSeed

/**
 * Edits the 14 seed colours that drive a theme. Kept deliberately small: a name
 * field, a dark/light switch and one hex field per seed colour, with a live
 * swatch so the user sees what they are picking.
 *
 * The seed is stored (and re-derived) as plain hex strings, so a malformed
 * value cannot crash the app — [AtonThemeSeed.parse] falls back to black.
 */
@Composable
fun ThemeEditorDialog(
    initial: AtonThemeSeed,
    isNew: Boolean,
    onSave: (AtonThemeSeed) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var name by remember { mutableStateOf(initial.name) }
    var isDark by remember { mutableStateOf(initial.isDark) }

    var background by remember { mutableStateOf(initial.background) }
    var surface by remember { mutableStateOf(initial.surface) }
    var card by remember { mutableStateOf(initial.card) }
    var surfaceVariant by remember { mutableStateOf(initial.surfaceVariant) }
    var text by remember { mutableStateOf(initial.text) }
    var textSecondary by remember { mutableStateOf(initial.textSecondary) }
    var primary by remember { mutableStateOf(initial.primary) }
    var secondary by remember { mutableStateOf(initial.secondary) }
    var tertiary by remember { mutableStateOf(initial.tertiary) }
    var success by remember { mutableStateOf(initial.success) }
    var warning by remember { mutableStateOf(initial.warning) }
    var danger by remember { mutableStateOf(initial.danger) }
    var info by remember { mutableStateOf(initial.info) }
    var codeBackground by remember { mutableStateOf(initial.codeBackground) }

    fun build(): AtonThemeSeed = AtonThemeSeed(
        name = name.trim().ifBlank { "Custom theme" },
        isDark = isDark,
        background = background,
        surface = surface,
        card = card,
        surfaceVariant = surfaceVariant,
        text = text,
        textSecondary = textSecondary,
        primary = primary,
        secondary = secondary,
        tertiary = tertiary,
        success = success,
        warning = warning,
        danger = danger,
        info = info,
        codeBackground = codeBackground
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier.testTag("theme_editor_dialog"),
        title = { Text(if (isNew) "New theme" else "Edit theme") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("theme_editor_name")
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Dark base", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isDark, onCheckedChange = { isDark = it })
                }

                HexField("Background", background) { background = it }
                HexField("Surface", surface) { surface = it }
                HexField("Card", card) { card = it }
                HexField("Surface variant", surfaceVariant) { surfaceVariant = it }
                HexField("Text", text) { text = it }
                HexField("Text secondary", textSecondary) { textSecondary = it }
                HexField("Primary", primary) { primary = it }
                HexField("Secondary", secondary) { secondary = it }
                HexField("Tertiary", tertiary) { tertiary = it }
                HexField("Success", success) { success = it }
                HexField("Warning", warning) { warning = it }
                HexField("Danger", danger) { danger = it }
                HexField("Info", info) { info = it }
                HexField("Code background", codeBackground) { codeBackground = it }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(build()) },
                modifier = Modifier.testTag("theme_editor_save")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun HexField(label: String, value: String, onValueChange: (String) -> Unit) {
    val swatch = remember(value) { AtonThemeSeed.parse(value) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(swatch)
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
    }
}
