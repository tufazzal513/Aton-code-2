package com.atoncode.app.feature.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.ui.components.EmptyState
import com.atoncode.app.core.ui.components.PrimaryButton
import com.atoncode.app.core.ui.theme.JetBrainsMonoFontFamily
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.FileReadResult

@Composable
fun FilePreviewPane(
    readResult: FileReadResult,
    onSwitchToEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    val clipboard = LocalClipboardManager.current
    val node = readResult.node
    val language = remember(node.extension) { CodeLanguage.fromExtension(node.extension) }
    val palette = remember(atonColors.isDark) { SyntaxThemePalette.forDarkMode(atonColors.isDark) }

    when {
        readResult.isTooLarge -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Rounded.WarningAmber,
                    title = "File Too Large to Preview",
                    subtitle = "${node.name} (${ProjectFileManager.formatFileSize(node.sizeBytes)}) exceeds the 512 KB safe mobile preview limit.",
                    testTag = "file_too_large_state"
                )
            }
        }
        readResult.isBinary -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Rounded.WarningAmber,
                    title = "Unsupported Binary File",
                    subtitle = "${node.name} (${node.extension.uppercase().ifBlank { "BINARY" }} • ${ProjectFileManager.formatFileSize(node.sizeBytes)}) cannot be displayed in the UTF-8 code preview.",
                    testTag = "binary_file_state"
                )
            }
        }
        else -> {
            val highlighted = remember(readResult.content, language, atonColors.isDark) {
                SyntaxHighlighter.highlight(readResult.content, language, palette)
            }
            val lines = remember(readResult.content) { readResult.content.split('\n') }

            Column(modifier = modifier.fillMaxSize()) {
                // Preview metadata & action bar
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.extraSmall,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = language.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                            Text(
                                text = "${lines.size} lines • ${readResult.encodingName} • ${ProjectFileManager.formatFileSize(node.sizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { clipboard.setText(AnnotatedString(readResult.content)) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy file content",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            if (node.canWrite) {
                                TextButton(
                                    onClick = onSwitchToEdit,
                                    modifier = Modifier.testTag("switch_to_editor_button")
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Edit")
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

                // Read-only syntax highlighted preview with line numbers
                val vScroll = rememberScrollState()
                val hScroll = rememberScrollState()
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(atonColors.codeSurface)
                        .verticalScroll(vScroll)
                        .padding(vertical = 10.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(min = 38.dp)
                            .padding(horizontal = 8.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        lines.indices.forEach { idx ->
                            Text(
                                text = "${idx + 1}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                lineHeight = 19.sp,
                                color = atonColors.mutedText,
                                textAlign = TextAlign.End
                            )
                        }
                    }
                    SelectionContainer(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(hScroll)
                            .padding(end = 16.dp)
                    ) {
                        Text(
                            text = highlighted,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 12.5.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CodeEditorPane(
    fileKey: String,
    fileName: String,
    extension: String,
    content: String,
    isModified: Boolean,
    historyManager: EditorHistoryManager,
    onContentChange: (String) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    val clipboard = LocalClipboardManager.current
    val language = remember(extension) { CodeLanguage.fromExtension(extension) }
    val palette = remember(atonColors.isDark) { SyntaxThemePalette.forDarkMode(atonColors.isDark) }

    var textFieldValue by remember(fileKey) {
        mutableStateOf(TextFieldValue(text = content, selection = TextRange.Zero))
    }
    // Sync external undo/redo/replace updates when content changes externally
    if (textFieldValue.text != content) {
        textFieldValue = textFieldValue.copy(text = content)
    }

    var showFindReplace by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var activeMatchIdx by remember { mutableIntStateOf(0) }

    val matches = remember(textFieldValue.text, searchQuery) {
        SyntaxHighlighter.findMatchRanges(textFieldValue.text, searchQuery)
    }
    val safeMatchIdx = if (matches.isEmpty()) -1 else activeMatchIdx.coerceIn(0, matches.lastIndex)

    val visualTransformation = remember(language, atonColors.isDark, searchQuery, safeMatchIdx) {
        SyntaxVisualTransformation(
            language = language,
            palette = palette,
            searchQuery = searchQuery,
            activeMatchIndex = safeMatchIdx
        )
    }

    val lines = remember(textFieldValue.text) { textFieldValue.text.split('\n') }

    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Editor Toolbar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = {
                        historyManager.undo()?.let { snap ->
                            textFieldValue = TextFieldValue(snap.text, snap.selection)
                            onContentChange(snap.text)
                        }
                    },
                    enabled = historyManager.canUndo,
                    modifier = Modifier.testTag("editor_undo_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                }
                IconButton(
                    onClick = {
                        historyManager.redo()?.let { snap ->
                            textFieldValue = TextFieldValue(snap.text, snap.selection)
                            onContentChange(snap.text)
                        }
                    },
                    enabled = historyManager.canRedo,
                    modifier = Modifier.testTag("editor_redo_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
                }
                IconButton(
                    onClick = { showFindReplace = !showFindReplace },
                    modifier = Modifier.testTag("editor_find_toggle")
                ) {
                    Icon(
                        if (showFindReplace) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = "Find and Replace"
                    )
                }
                IconButton(
                    onClick = {
                        val sel = textFieldValue.selection
                        val toCopy = if (!sel.collapsed) {
                            textFieldValue.text.substring(sel.min, sel.max)
                        } else {
                            textFieldValue.text
                        }
                        clipboard.setText(AnnotatedString(toCopy))
                    },
                    modifier = Modifier.testTag("editor_copy_button")
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy")
                }
                IconButton(
                    onClick = {
                        val pasted = clipboard.getText()?.text ?: return@IconButton
                        val sel = textFieldValue.selection
                        val newText = buildString {
                            append(textFieldValue.text.substring(0, sel.min))
                            append(pasted)
                            append(textFieldValue.text.substring(sel.max))
                        }
                        val newCursor = TextRange(sel.min + pasted.length)
                        historyManager.recordEdit(newText, newCursor)
                        textFieldValue = TextFieldValue(newText, newCursor)
                        onContentChange(newText)
                    },
                    modifier = Modifier.testTag("editor_paste_button")
                ) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste")
                }
                IconButton(
                    onClick = {
                        textFieldValue = textFieldValue.copy(
                            selection = TextRange(0, textFieldValue.text.length)
                        )
                    },
                    modifier = Modifier.testTag("editor_select_all_button")
                ) {
                    Icon(Icons.Rounded.SelectAll, contentDescription = "Select all")
                }
                Spacer(modifier = Modifier.width(8.dp))
                PrimaryButton(
                    text = if (isModified) "Save ●" else "Saved",
                    enabled = isModified,
                    onClick = onSave,
                    testTag = "editor_save_button",
                    leadingIcon = { Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }
        }

        // Find & Replace Panel
        AnimatedVisibility(visible = showFindReplace) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = {
                                searchQuery = it
                                activeMatchIdx = 0
                            },
                            placeholder = { Text("Find…") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("editor_find_input")
                        )
                        Text(
                            text = if (matches.isEmpty()) "0" else "${safeMatchIdx + 1}/${matches.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(
                            onClick = {
                                if (matches.isNotEmpty()) {
                                    activeMatchIdx = (safeMatchIdx - 1 + matches.size) % matches.size
                                }
                            },
                            enabled = matches.isNotEmpty()
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match")
                        }
                        IconButton(
                            onClick = {
                                if (matches.isNotEmpty()) {
                                    activeMatchIdx = (safeMatchIdx + 1) % matches.size
                                }
                            },
                            enabled = matches.isNotEmpty()
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match")
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = replaceQuery,
                            onValueChange = { replaceQuery = it },
                            placeholder = { Text("Replace with…") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("editor_replace_input")
                        )
                        TextButton(
                            enabled = matches.isNotEmpty() && safeMatchIdx >= 0,
                            onClick = {
                                val range = matches[safeMatchIdx]
                                val updated = textFieldValue.text.replaceRange(range, replaceQuery)
                                val cursor = TextRange(range.first + replaceQuery.length)
                                historyManager.recordEdit(updated, cursor)
                                textFieldValue = TextFieldValue(updated, cursor)
                                onContentChange(updated)
                            }
                        ) {
                            Text("Replace")
                        }
                        TextButton(
                            enabled = matches.isNotEmpty() && searchQuery.isNotEmpty(),
                            onClick = {
                                val updated = textFieldValue.text.replace(searchQuery, replaceQuery, ignoreCase = true)
                                val cursor = TextRange.Zero
                                historyManager.recordEdit(updated, cursor)
                                textFieldValue = TextFieldValue(updated, cursor)
                                onContentChange(updated)
                            }
                        ) {
                            Icon(Icons.Rounded.FindReplace, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("All")
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = atonColors.subtleBorder)

        // Editable code surface with line numbers
        val vScroll = rememberScrollState()
        val hScroll = rememberScrollState()
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(atonColors.codeSurface)
                .verticalScroll(vScroll)
                .padding(vertical = 10.dp)
        ) {
            Column(
                modifier = Modifier
                    .widthIn(min = 38.dp)
                    .padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.End
            ) {
                lines.indices.forEach { idx ->
                    Text(
                        text = "${idx + 1}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                        color = atonColors.mutedText,
                        textAlign = TextAlign.End
                    )
                }
            }
            BasicTextField(
                value = textFieldValue,
                onValueChange = { next ->
                    historyManager.recordEdit(next.text, next.selection)
                    textFieldValue = next
                    onContentChange(next.text)
                },
                textStyle = TextStyle(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                visualTransformation = visualTransformation,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(hScroll)
                    .padding(end = 24.dp, bottom = 64.dp)
                    .testTag("code_editor_input")
            )
        }
    }
}
