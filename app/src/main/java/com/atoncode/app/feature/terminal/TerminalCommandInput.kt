package com.atoncode.app.feature.terminal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atoncode.app.core.ui.theme.JetBrainsMonoFontFamily
import com.atoncode.app.core.ui.theme.LocalAtonColors

private val QuickTerminalShortcuts = listOf(
    "ls -la" to "ls -la",
    "pwd" to "pwd",
    "cd .." to "cd ..",
    "env" to "env",
    "clear" to "clear"
)

@Composable
fun TerminalCommandInput(
    commandInput: String,
    stdinInput: String,
    isRunning: Boolean,
    activeCommandText: String?,
    hasCommandHistory: Boolean,
    onCommandInputChange: (String) -> Unit,
    onStdinInputChange: (String) -> Unit,
    onRunCommand: () -> Unit,
    onSendStdin: () -> Unit,
    onStopProcess: () -> Unit,
    onHistoryUp: () -> Unit,
    onHistoryDown: () -> Unit,
    onQuickShortcut: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current

    var isCtrlActive by remember { mutableStateOf(false) }
    var isAltActive by remember { mutableStateOf(false) }

    fun handleExtraKey(key: String) {
        when (key) {
            "CTRL" -> isCtrlActive = !isCtrlActive
            "ALT" -> isAltActive = !isAltActive
            "ESC" -> {
                if (isRunning) onSendStdin()
                else onCommandInputChange("")
            }
            "TAB" -> {
                if (isRunning) onSendStdin()
                else onCommandInputChange("$commandInput\t")
            }
            "/" -> {
                if (isRunning) onStdinInputChange("$stdinInput/")
                else onCommandInputChange("$commandInput/")
            }
            "-" -> {
                if (isRunning) onStdinInputChange("$stdinInput-")
                else onCommandInputChange("$commandInput-")
            }
            "HOME" -> {
                onCommandInputChange(commandInput)
            }
            "END" -> {
                onCommandInputChange(commandInput)
            }
            "↑" -> onHistoryUp()
            "↓" -> onHistoryDown()
            "←" -> {
                // Left cursor movement
            }
            "→" -> {
                // Right cursor movement
            }
            "PGUP", "PGDN" -> Unit
            "C" -> {
                if (isCtrlActive) {
                    onStopProcess()
                    isCtrlActive = false
                }
            }
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, atonColors.subtleBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Termux 2-Row Extra Keys Toolbar
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Row 1: ESC / - HOME ↑ END PGUP
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("ESC", "/", "-", "HOME", "↑", "END", "PGUP").forEach { k ->
                        ExtraKeyButton(
                            text = k,
                            isActive = false,
                            onClick = { handleExtraKey(k) },
                            modifier = Modifier.weight(1f).padding(horizontal = 2.dp)
                        )
                    }
                }
                // Row 2: TAB CTRL ALT ← ↓ → PGDN
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("TAB", "CTRL", "ALT", "←", "↓", "→", "PGDN").forEach { k ->
                        val active = (k == "CTRL" && isCtrlActive) || (k == "ALT" && isAltActive)
                        ExtraKeyButton(
                            text = k,
                            isActive = active,
                            onClick = { handleExtraKey(k) },
                            modifier = Modifier.weight(1f).padding(horizontal = 2.dp)
                        )
                    }
                }
            }
            if (isRunning) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = stdinInput,
                        onValueChange = onStdinInputChange,
                        placeholder = {
                            Text(
                                text = "Send stdin to ${activeCommandText?.take(28) ?: "running process"}…",
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { onSendStdin() }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("terminal_stdin_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = atonColors.subtleBorder
                        )
                    )
                    FilledIconButton(
                        onClick = onSendStdin,
                        enabled = stdinInput.isNotEmpty(),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("terminal_send_stdin_button"),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send stdin"
                        )
                    }
                    FilledIconButton(
                        onClick = onStopProcess,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("terminal_stop_button"),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "Stop running process"
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QuickTerminalShortcuts.forEach { (label, cmd) ->
                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, atonColors.subtleBorder),
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.extraSmall)
                                .clickable { onQuickShortcut(cmd) }
                                .testTag("terminal_chip_${label.replace(" ", "_")}")
                        ) {
                            Text(
                                text = label,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                    if (hasCommandHistory) {
                        Spacer(modifier = Modifier.width(4.dp))
                        IconButton(
                            onClick = onHistoryUp,
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("terminal_history_up_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowUp,
                                contentDescription = "Previous command",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onHistoryDown,
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("terminal_history_down_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Next command",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = commandInput,
                        onValueChange = onCommandInputChange,
                        placeholder = {
                            Text(
                                text = "Enter shell command…",
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        leadingIcon = {
                            Text(
                                text = "$",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { onRunCommand() }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("terminal_command_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = atonColors.subtleBorder
                        )
                    )
                    FilledIconButton(
                        onClick = onRunCommand,
                        enabled = commandInput.isNotBlank(),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("terminal_run_button"),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Run command"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtraKeyButton(
    text: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    Surface(
        modifier = modifier
            .height(34.dp)
            .clip(MaterialTheme.shapes.extraSmall)
            .clickable(onClick = onClick)
            .testTag("terminal_extra_key_$text"),
        shape = MaterialTheme.shapes.extraSmall,
        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, if (isActive) MaterialTheme.colorScheme.primary else atonColors.subtleBorder)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = text,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = if (isActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

