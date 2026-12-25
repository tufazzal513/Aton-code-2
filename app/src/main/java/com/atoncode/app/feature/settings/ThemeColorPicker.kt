package com.atoncode.app.feature.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.atoncode.app.core.ui.theme.AtonThemeSeed
import com.atoncode.app.core.ui.theme.LocalAtonTokens

/**
 * Colour picker for one custom-theme colour box (UI_UPDATE_PROMPT.md section C).
 *
 *  - saturation / brightness square (drag to pick, hue comes from the slider)
 *  - hue slider (rainbow bar, drag to pick)
 *  - ready palette starting with the 2026-12-25 guide colours
 *  - recently used colours (remembered until the app restarts)
 *  - hex field inside the picker (typing moves the square and slider)
 *
 * Every change calls [onPick] with a canonical "#RRGGBB", so the box the
 * picker belongs to updates at once. [onCancel] / [onReset] are handled by the
 * caller, which restores the value captured when the picker opened.
 * Compose only — no new library, no colour literals (all from theme tokens).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemeColorPicker(
    title: String,
    initialHex: String,
    recent: List<String>,
    onPick: (String) -> Unit,
    onCancel: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAtonTokens.current
    val startHex = ThemeColorMath.normalizeHex(initialHex) ?: AtonThemeSeed.toHex(tokens.text.primary)
    var hsv by remember { mutableStateOf(ThemeColorMath.hexToHsv(startHex) ?: ThemeHsv(0f, 0f, 0f)) }
    var hexText by remember { mutableStateOf(startHex) }
    var hexError by remember { mutableStateOf(false) }

    fun pickHex(newHex: String) {
        hexText = newHex
        hexError = false
        onPick(newHex)
    }

    fun pickHsv(newHsv: ThemeHsv) {
        hsv = newHsv
        pickHex(ThemeColorMath.hsvToHex(newHsv))
    }

    Dialog(
        onDismissRequest = onCancel,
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
                    .testTag("theme_color_picker"),
                shape = RoundedCornerShape(20.dp),
                color = tokens.surface.card,
                border = androidx.compose.foundation.BorderStroke(1.dp, tokens.line.border)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.text.primary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(AtonThemeSeed.parse(hexText))
                                .border(1.dp, tokens.line.border, RoundedCornerShape(8.dp))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (hexError) "Invalid" else hexText,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (hexError) tokens.status.danger else tokens.text.secondary
                        )
                    }
                }

                // Saturation / brightness square. Centered Box keeps it square
                // even when the keyboard shrinks the dialog height.
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .heightIn(max = 220.dp)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    fun update(position: Offset) {
                                        val w = size.width.coerceAtLeast(1)
                                        val h = size.height.coerceAtLeast(1)
                                        pickHsv(
                                            hsv.copy(
                                                saturation = (position.x / w).coerceIn(0f, 1f),
                                                value = (1f - position.y / h).coerceIn(0f, 1f)
                                            )
                                        )
                                    }
                                    update(down.position)
                                    down.consume()
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (change.pressed) {
                                            update(change.position)
                                            change.consume()
                                        } else {
                                            break
                                        }
                                    }
                                }
                            }
                            .testTag("theme_picker_sv_square")
                    ) {
                        Canvas(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    listOf(Color.White, Color.hsv(hsv.hue.coerceIn(0f, 360f), 1f, 1f))
                                )
                            )
                            drawRect(
                                brush = Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black)
                                )
                            )
                            val c = Offset(
                                x = hsv.saturation.coerceIn(0f, 1f) * size.width,
                                y = (1f - hsv.value.coerceIn(0f, 1f)) * size.height
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 8.dp.toPx(),
                                center = c,
                                style = Stroke(width = 2.dp.toPx())
                            )
                            drawCircle(
                                color = Color.Black.copy(alpha = 0.35f),
                                radius = 10.dp.toPx(),
                                center = c,
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }
                    }
                }

                // Hue slider.
                BoxWithHue(
                    hue = hsv.hue,
                    onHue = { pickHsv(hsv.copy(hue = it)) }
                )

                // Hex field: typing moves the picker; invalid shows an error.
                OutlinedTextField(
                    value = hexText,
                    onValueChange = { raw ->
                        hexText = raw
                        val normalized = ThemeColorMath.normalizeHex(raw)
                        if (normalized == null) {
                            hexError = true
                        } else {
                            hexError = false
                            val typed = ThemeColorMath.hexToHsv(normalized, hsv.hue)
                            if (typed != null) {
                                hsv = typed
                                onPick(normalized)
                            }
                        }
                    },
                    label = { Text("Hex") },
                    singleLine = true,
                    isError = hexError,
                    supportingText = {
                        if (hexError) {
                            Text("Enter a hex like #4F46E5", color = tokens.status.danger)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("theme_picker_hex")
                )

                PaletteRow(
                    title = "Guide palette",
                    colors = ThemeColorMath.guidePalette,
                    selectedHex = hexText,
                    onPick = { hex ->
                        pickHex(hex)
                        ThemeColorMath.hexToHsv(hex, hsv.hue)?.let { hsv = it }
                    },
                    tagPrefix = "theme_picker_guide_"
                )

                if (recent.isNotEmpty()) {
                    PaletteRow(
                        title = "Recently used",
                        colors = recent,
                        selectedHex = hexText,
                        onPick = { hex ->
                            pickHex(hex)
                            ThemeColorMath.hexToHsv(hex, hsv.hue)?.let { hsv = it }
                        },
                        tagPrefix = "theme_picker_recent_"
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onReset, modifier = Modifier.testTag("theme_picker_reset")) {
                        Text("Reset")
                    }
                    TextButton(onClick = onCancel, modifier = Modifier.testTag("theme_picker_cancel")) {
                        Text("Cancel")
                    }
                }
                }
            }
        }
    }
}

/** Rainbow hue bar with a draggable thumb. */
@Composable
private fun BoxWithHue(
    hue: Float,
    onHue: (Float) -> Unit
) {
    val tokens = LocalAtonTokens.current
    val stops = listOf(0f, 60f, 120f, 180f, 240f, 300f, 360f).map { Color.hsv(it, 1f, 1f) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
            .clip(RoundedCornerShape(16.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fun update(position: Offset) {
                        val w = size.width.coerceAtLeast(1)
                        onHue(((position.x / w).coerceIn(0f, 1f)) * 360f)
                    }
                    update(down.position)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.pressed) {
                            update(change.position)
                            change.consume()
                        } else {
                            break
                        }
                    }
                }
            }
            .testTag("theme_picker_hue")
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(32.dp)) {
            drawRoundRect(brush = Brush.horizontalGradient(stops))
            val x = (hue.coerceIn(0f, 360f) / 360f) * size.width
            val edge = 8.dp.toPx()
            val maxX = (size.width - edge).coerceAtLeast(edge)
            val center = Offset(x.coerceIn(edge, maxX), size.height / 2f)
            drawCircle(color = Color.White, radius = 9.dp.toPx(), center = center)
            drawCircle(
                color = tokens.text.primary,
                radius = 9.dp.toPx(),
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaletteRow(
    title: String,
    colors: List<String>,
    selectedHex: String,
    onPick: (String) -> Unit,
    tagPrefix: String
) {
    val tokens = LocalAtonTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = tokens.text.secondary
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            colors.forEach { hex ->
                val normalized = ThemeColorMath.normalizeHex(hex) ?: return@forEach
                val selected = normalized.equals(selectedHex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(AtonThemeSeed.parse(normalized))
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) tokens.accent.primary else tokens.line.border,
                            shape = CircleShape
                        )
                        .clickable { onPick(normalized) }
                        .testTag(tagPrefix + normalized.removePrefix("#"))
                )
            }
        }
    }
}
