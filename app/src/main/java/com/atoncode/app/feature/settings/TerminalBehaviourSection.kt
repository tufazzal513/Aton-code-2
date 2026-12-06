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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.ui.components.AtonTileTint
import com.atoncode.app.core.ui.components.TintedIconTile
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.TerminalApprovalMode

/**
 * Terminal behaviour settings.
 *
 * Every value here was already being read — `TerminalEngineConfig` consumes
 * timeout, line limit, history and approval mode, and the terminal screen reads
 * auto-scroll and font size — but there was no way to change any of them from
 * the UI, so the defaults were effectively permanent.
 */
@Composable
fun TerminalBehaviourSectionCard(
    approvalMode: TerminalApprovalMode,
    timeoutSeconds: Int,
    outputLineLimit: Int,
    historyEnabled: Boolean,
    autoScroll: Boolean,
    fontSizeSp: Int,
    onApprovalModeChange: (TerminalApprovalMode) -> Unit,
    onTimeoutChange: (Int) -> Unit,
    onLineLimitChange: (Int) -> Unit,
    onHistoryEnabledChange: (Boolean) -> Unit,
    onAutoScrollChange: (Boolean) -> Unit,
    onFontSizeChange: (Int) -> Unit
) {
    val atonColors = LocalAtonColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_terminal_card"),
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
                TintedIconTile(icon = Icons.Rounded.Terminal, tint = AtonTileTint.PURPLE)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Terminal behaviour",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Approval rules, output limits and how the terminal looks.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

            // --- Approval mode ------------------------------------------------
            Text(
                text = "Approval mode",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = approvalMode.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TerminalApprovalMode.entries.forEach { mode ->
                    val selected = approvalMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = { onApprovalModeChange(mode) },
                        label = { Text(mode.label) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_terminal_approval_${mode.name}")
                    )
                }
            }

            HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

            // --- Command timeout ---------------------------------------------
            Text(
                text = "Command timeout — ${timeoutSeconds}s",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(15, 30, 60, 120, 300).forEach { seconds ->
                    FilterChip(
                        selected = timeoutSeconds == seconds,
                        onClick = { onTimeoutChange(seconds) },
                        label = { Text("${seconds}s") },
                        modifier = Modifier.testTag("settings_terminal_timeout_$seconds")
                    )
                }
            }

            HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

            // --- Output line limit --------------------------------------------
            Text(
                text = "Output lines kept — $outputLineLimit",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Older output is dropped once this limit is reached. " +
                    "Raise it if long build logs are getting cut off.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Slider(
                value = outputLineLimit.toFloat(),
                onValueChange = { onLineLimitChange(it.toInt()) },
                valueRange = 100f..5000f,
                steps = 48,
                modifier = Modifier.testTag("settings_terminal_line_limit")
            )

            HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

            // --- Font size ----------------------------------------------------
            Text(
                text = "Font size — ${fontSizeSp}sp",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Slider(
                value = fontSizeSp.toFloat(),
                onValueChange = { onFontSizeChange(it.toInt()) },
                valueRange = 10f..22f,
                steps = 11,
                modifier = Modifier.testTag("settings_terminal_font_size")
            )

            HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

            SwitchRow(
                title = "Auto-scroll to output",
                subtitle = "Follow new output as commands run. Turn off to keep your place while reading.",
                checked = autoScroll,
                onCheckedChange = onAutoScrollChange,
                testTag = "settings_terminal_autoscroll_switch"
            )

            SwitchRow(
                title = "Save command history",
                subtitle = "Keep executed commands for arrow-key recall and the history panel.",
                checked = historyEnabled,
                onCheckedChange = onHistoryEnabledChange,
                testTag = "settings_terminal_history_switch"
            )
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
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
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
