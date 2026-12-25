package com.atoncode.app.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.atoncode.app.core.ui.theme.AtonThemeSeed
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.app.core.ui.theme.ThemeDerive

/**
 * Edits the colours that drive a custom theme (UI_UPDATE_PROMPT.md section C).
 *
 * Every colour box has a swatch; tapping it opens [ThemeColorPicker] (saturation/
 * brightness square, hue slider, guide palette, recently used). Picking writes
 * the hex into its box at once, typing a valid hex moves the picker, an invalid
 * hex shows an error and is not saved. The live preview above the fields is
 * drawn from the theme the current hex values derive, so the screen updates as
 * colours change. Reset (per box, from the picker) and Cancel restore the old
 * value. The four optional guide fields added on 2026-12-25 are exposed too;
 * leaving one empty keeps its derived default.
 */
@Composable
fun ThemeEditorDialog(
    initial: AtonThemeSeed,
    isNew: Boolean,
    onSave: (AtonThemeSeed) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAtonTokens.current
    val fields = remember { ThemeColorMath.colorFields() }
    var name by remember { mutableStateOf(initial.name) }
    var isDark by remember { mutableStateOf(initial.isDark) }
    var seed by remember { mutableStateOf(initial) }
    // Shared across every editor dialog for the life of the app process.
    val recentlyUsed = sessionRecentColors
    // Which colour box the picker is open for ( = closed) and the value
    // to restore on Reset/Cancel.
    var pickerField by remember { mutableStateOf<ThemeColorField?>(null) }
    var pickerOriginalText by remember { mutableStateOf("") }
    var pickerOriginalValue by remember { mutableStateOf("") }

    // Text per box (also keeps "typing in progress" text such as "#4F4").
    val texts = remember {
        mutableStateListOf<String>().apply {
            fields.forEach { field -> add(field.read(initial)) }
        }
    }
    val errors = remember {
        mutableStateListOf<Boolean>().apply { fields.forEach { add(false) } }
    }

    fun displayHex(field: ThemeColorField): String {
        val raw = field.read(seed)
        if (raw.isNotBlank()) return raw
        return ThemeColorMath.optionalFallback(field.key, isDark)
    }

    fun commitField(index: Int, value: String) {
        seed = fields[index].write(seed, value)
    }

    fun rememberRecent(hex: String) {
        val normalized = ThemeColorMath.normalizeHex(hex) ?: return
        recentlyUsed.remove(normalized)
        recentlyUsed.add(0, normalized)
        while (recentlyUsed.size > 12) recentlyUsed.removeAt(recentlyUsed.lastIndex)
    }

    val previewTokens = remember(seed) { ThemeDerive.tokens(seed, id = "theme_editor_preview") }
    val warnings = remember(seed) { ThemeColorMath.contrastWarnings(seed) }
    val hasErrors = errors.any { it }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("theme_editor_dialog"),
                shape = RoundedCornerShape(20.dp),
                color = tokens.surface.card,
                border = BorderStroke(1.dp, tokens.line.border)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (isNew) "New theme" else "Edit theme",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.text.primary
                    )

                    // Live preview: header, card, two bubbles and a button.
                    ThemeEditorPreview(
                        background = previewTokens.surface.background,
                        card = previewTokens.surface.card,
                        border = previewTokens.line.border,
                        text = previewTokens.text.primary,
                        muted = previewTokens.text.secondary,
                        accent = previewTokens.fill.primary,
                        onAccent = previewTokens.fill.onPrimary,
                        userBubble = previewTokens.chat.userBubble,
                        onUserBubble = previewTokens.chat.onUserBubble
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Name") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("theme_editor_name")
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Dark base",
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.text.primary
                            )
                            Switch(checked = isDark, onCheckedChange = { isDark = it })
                        }

                        fields.forEachIndexed { index, field ->
                            HexField(
                                field = field,
                                value = texts[index],
                                error = errors[index],
                                display = displayHex(field),
                                optional = field.key in OPTIONAL_KEYS,
                                onValueChange = { raw ->
                                    texts[index] = raw
                                    val optional = field.key in OPTIONAL_KEYS
                                    val normalized = ThemeColorMath.normalizeHex(raw)
                                    when {
                                        optional && raw.isBlank() -> {
                                            // Empty optional box = derived default.
                                            errors[index] = false
                                            commitField(index, "")
                                        }
                                        normalized == null -> errors[index] = true
                                        else -> {
                                            errors[index] = false
                                            commitField(index, normalized)
                                            rememberRecent(normalized)
                                        }
                                    }
                                },
                                onOpenPicker = {
                                    pickerField = field
                                    pickerOriginalText = texts[index]
                                    pickerOriginalValue = field.read(seed)
                                }
                            )
                        }
                    }

                    if (warnings.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(tokens.status.warningContainer)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Low contrast warning",
                                style = MaterialTheme.typography.labelLarge,
                                color = tokens.status.onWarningContainer
                            )
                            warnings.take(3).forEach { line ->
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.status.onWarningContainer
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("theme_editor_cancel")
                        ) {
                            Text("Cancel")
                        }
                        TextButton(
                            onClick = {
                                val nextName = name.trim().ifBlank { "Custom theme" }
                                var next = seed.copy(name = nextName, isDark = isDark)
                                // An empty optional box means "keep derived
                                // default", so make sure the override is cleared.
                                fields.forEachIndexed { idx, field ->
                                    if (field.key in OPTIONAL_KEYS && texts[idx].isBlank()) {
                                        next = field.write(next, "")
                                    }
                                }
                                onSave(next)
                            },
                            enabled = !hasErrors,
                            modifier = Modifier.testTag("theme_editor_save")
                        ) {
                            Text("Save")
                        }
                    }
                }
            }
        }
    }

    pickerField?.let { field ->
        fun restoreOld() {
            val index = fields.indexOfFirst { it.key == field.key }
            if (index >= 0) {
                texts[index] = pickerOriginalText
                errors[index] = false
                commitField(index, pickerOriginalValue)
            }
            pickerField = null
        }
        ThemeColorPicker(
            title = field.label,
            initialHex = displayHex(field),
            recent = recentlyUsed.toList(),
            onPick = { hex ->
                val index = fields.indexOfFirst { it.key == field.key }
                if (index >= 0) {
                    texts[index] = hex
                    errors[index] = false
                    commitField(index, hex)
                    rememberRecent(hex)
                }
            },
            onCancel = { restoreOld() },
            onReset = { restoreOld() }
        )
    }
}

private val OPTIONAL_KEYS = setOf("elevated", "userBubble", "fillPrimary", "accentText")

/** Colours picked recently, shared by every editor dialog until the app restarts. */
private val sessionRecentColors = mutableStateListOf<String>()

@Composable
private fun ThemeEditorPreview(
    background: Color,
    card: Color,
    border: Color,
    text: Color,
    muted: Color,
    accent: Color,
    onAccent: Color,
    userBubble: Color,
    onUserBubble: Color
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(text = "Preview", style = MaterialTheme.typography.titleSmall, color = text)
                Text(text = "Secondary text", style = MaterialTheme.typography.bodySmall, color = muted)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(text = "Button", style = MaterialTheme.typography.labelLarge, color = onAccent)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(card)
                .border(1.dp, border, RoundedCornerShape(12.dp))
                .padding(10.dp)
        ) {
            Text(text = "Card surface", style = MaterialTheme.typography.bodyMedium, color = text)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(userBubble)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(text = "Your message", style = MaterialTheme.typography.bodySmall, color = onUserBubble)
            }
        }
    }
}

@Composable
private fun HexField(
    field: ThemeColorField,
    value: String,
    error: Boolean,
    display: String,
    optional: Boolean,
    onValueChange: (String) -> Unit,
    onOpenPicker: () -> Unit
) {
    val tokens = LocalAtonTokens.current
    val swatch = AtonThemeSeed.parse(display)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Swatch: tapping it opens the colour picker for this box.
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(swatch)
                .border(1.dp, tokens.line.border, CircleShape)
                .clickable(onClick = onOpenPicker)
                .testTag("theme_color_swatch_${field.key}"),
            contentAlignment = Alignment.Center
        ) {}
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(if (optional) "${field.label} (optional)" else field.label) },
            placeholder = {
                if (optional) {
                    Text(display, modifier = Modifier.alpha(0.6f))
                }
            },
            singleLine = true,
            isError = error,
            supportingText = {
                when {
                    error -> Text("Enter a hex like #4F46E5", color = tokens.status.danger)
                    optional -> Text(field.hint, color = tokens.text.muted)
                    else -> Unit
                }
            },
            modifier = Modifier
                .weight(1f)
                .testTag("theme_color_field_${field.key}")
        )
    }
}
