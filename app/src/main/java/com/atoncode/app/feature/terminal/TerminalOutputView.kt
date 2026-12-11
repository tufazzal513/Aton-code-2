package com.atoncode.app.feature.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atoncode.app.core.terminal.TerminalOutputLine
import com.atoncode.app.core.terminal.TerminalOutputType
import com.atoncode.app.core.ui.theme.JetBrainsMonoFontFamily
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.core.ui.theme.LocalAtonTokens

private val StarterCommands = listOf("pwd", "ls -la", "id", "uname -a")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TerminalOutputView(
    lines: List<TerminalOutputLine>,
    fontSizeSp: Int,
    autoScroll: Boolean,
    isTruncated: Boolean,
    truncationNotice: String?,
    onQuickCommand: (String) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState()
) {
    val atonColors = LocalAtonColors.current
    val terminalColors = LocalAtonTokens.current.terminal

    LaunchedEffect(lines.size, autoScroll) {
        if (autoScroll && lines.isNotEmpty()) {
            listState.scrollToItem(lines.lastIndex)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(atonColors.codeSurface)
            .testTag("terminal_output_surface")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (isTruncated && !truncationNotice.isNullOrBlank()) {
                Surface(
                    color = atonColors.warningContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = atonColors.warning,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = truncationNotice,
                            style = MaterialTheme.typography.labelSmall,
                            color = atonColors.warning
                        )
                    }
                }
            }

            if (lines.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(56.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Welcome to ATON Terminal",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Interactive POSIX workspace backed by the embedded Debian environment. Use the Terminal panel to run git, python and apt.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StarterCommands.forEach { cmd ->
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.medium)
                                    .clickable { onQuickCommand(cmd) }
                                    .testTag("terminal_starter_${cmd.replace(" ", "_")}")
                            ) {
                                Text(
                                    text = "$ $cmd",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                var currentFontSize by remember(fontSizeSp) {
                    mutableFloatStateOf(fontSizeSp.toFloat())
                }

                SelectionContainer(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, _, zoom, _ ->
                                if (zoom != 1f) {
                                    currentFontSize = (currentFontSize * zoom).coerceIn(8f, 28f)
                                }
                            }
                        }
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(lines, key = { it.id }) { line ->
                            val textColor = when (line.type) {
                                TerminalOutputType.COMMAND_INPUT -> MaterialTheme.colorScheme.primary
                                TerminalOutputType.STDERR -> MaterialTheme.colorScheme.error
                                TerminalOutputType.SYSTEM -> atonColors.warning
                                TerminalOutputType.STATUS -> MaterialTheme.colorScheme.secondary
                                TerminalOutputType.STDOUT -> MaterialTheme.colorScheme.onSurface
                            }
                            val annotated = androidx.compose.runtime.remember(line.text, textColor, terminalColors) {
                                com.atoncode.app.core.terminal.TerminalAnsiParser.parse(
                                    line.text,
                                    textColor,
                                    terminalColors
                                )
                            }
                            Text(
                                text = annotated,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = currentFontSize.sp,
                                lineHeight = (currentFontSize + 5f).sp,
                                fontWeight = if (line.type == TerminalOutputType.COMMAND_INPUT) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}
