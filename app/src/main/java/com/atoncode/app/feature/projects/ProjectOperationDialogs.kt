package com.atoncode.app.feature.projects

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atoncode.app.core.files.ConflictResolution
import com.atoncode.app.core.files.EntryPropertiesSummary
import com.atoncode.app.core.files.FileOpProgress
import com.atoncode.app.core.files.NewFileTemplate
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.files.ProjectFileOpsEngine
import com.atoncode.app.core.ui.components.FileTypeIcon
import com.atoncode.app.core.ui.theme.IdeColors
import com.atoncode.app.core.ui.theme.IdeDimensions
import com.atoncode.app.core.ui.theme.IdePalette
import com.atoncode.app.core.ui.theme.IdeTypography
import com.atoncode.app.domain.model.FileNode
import java.util.Date

@Composable
private fun ideTextFieldColors(ide: IdePalette): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = ide.text,
    unfocusedTextColor = ide.text,
    cursorColor = ide.accent,
    focusedBorderColor = ide.accent,
    unfocusedBorderColor = ide.border,
    errorBorderColor = ide.error,
    focusedLabelColor = ide.accentTextLight,
    unfocusedLabelColor = ide.muted,
    errorLabelColor = ide.error,
    focusedPlaceholderColor = ide.muted,
    unfocusedPlaceholderColor = ide.muted
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EntryContextBottomSheet(
    target: FileNode,
    hasClipboard: Boolean,
    clipboardIsCut: Boolean,
    clipboardCount: Int,
    onDismiss: () -> Unit,
    onNewFile: () -> Unit,
    onNewFolder: () -> Unit,
    onNewFromTemplate: (NewFileTemplate) -> Unit,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onPasteHere: () -> Unit,
    onDuplicate: () -> Unit,
    onRename: () -> Unit,
    onMoveTo: () -> Unit,
    onDelete: () -> Unit,
    onCopyAbsolutePath: () -> Unit,
    onCopyRelativePath: () -> Unit,
    onShare: () -> Unit,
    onOpenInTermux: () -> Unit,
    onExportZip: () -> Unit,
    onRevealInFilesApp: () -> Unit,
    onShowProperties: () -> Unit,
    onAskAton: () -> Unit,
    onStartMultiSelect: () -> Unit
) {
    val ide = IdeColors.current()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showNewSubmenu by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(
            topStart = IdeDimensions.SheetCorner,
            topEnd = IdeDimensions.SheetCorner
        ),
        containerColor = ide.popupBg,
        contentColor = ide.text,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(ide.border)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ide.editorBg)
                        .border(1.dp, ide.border, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    FileTypeIcon(
                        fileNode = target,
                        size = 22.dp
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = target.name,
                        style = IdeTypography.toolbarTitle.copy(fontSize = 14.5.sp),
                        color = ide.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaSuffix = if (target.isDirectory) {
                        "Folder"
                    } else {
                        ProjectFileManager.formatFileSize(target.sizeBytes)
                    }
                    Text(
                        text = "${target.relativePath} · $metaSuffix",
                        style = IdeTypography.statusBar.copy(fontSize = 11.sp),
                        color = ide.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Quick-action row: Cut / Copy / Rename / Delete
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SheetQuickActionTile(
                    icon = Icons.Rounded.ContentCut,
                    label = "Cut",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onDismiss()
                        onCut()
                    }
                )
                SheetQuickActionTile(
                    icon = Icons.Rounded.ContentCopy,
                    label = "Copy",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onDismiss()
                        onCopy()
                    }
                )
                SheetQuickActionTile(
                    icon = Icons.Rounded.Edit,
                    label = "Rename",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onDismiss()
                        onRename()
                    }
                )
                SheetQuickActionTile(
                    icon = Icons.Rounded.Delete,
                    label = "Delete",
                    tint = ide.error,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onDismiss()
                        onDelete()
                    }
                )
            }

            if (hasClipboard) {
                SheetActionRow(
                    icon = Icons.Rounded.ContentPaste,
                    label = if (clipboardIsCut) "Move $clipboardCount item(s) here" else "Paste $clipboardCount item(s) here",
                    tint = ide.accentTextLight,
                    onClick = {
                        onDismiss()
                        onPasteHere()
                    }
                )
            }

            HorizontalDivider(color = ide.border)
            Spacer(modifier = Modifier.height(6.dp))

            // New > collapsible group
            SheetActionRow(
                icon = Icons.Rounded.Add,
                label = "New",
                trailingIcon = if (showNewSubmenu) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                onClick = { showNewSubmenu = !showNewSubmenu }
            )
            AnimatedVisibility(visible = showNewSubmenu) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SheetActionRow(
                        icon = Icons.Rounded.NoteAdd,
                        label = "Empty file",
                        onClick = {
                            onDismiss()
                            onNewFile()
                        }
                    )
                    SheetActionRow(
                        icon = Icons.Rounded.CreateNewFolder,
                        label = "Folder",
                        onClick = {
                            onDismiss()
                            onNewFolder()
                        }
                    )
                    FlowRow(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        NewFileTemplate.entries.filter { it != NewFileTemplate.EMPTY }.forEach { tmpl ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    onDismiss()
                                    onNewFromTemplate(tmpl)
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ide.editorBg,
                                    labelColor = ide.text
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = false,
                                    borderColor = ide.border
                                ),
                                shape = RoundedCornerShape(8.dp),
                                label = {
                                    Text(
                                        text = tmpl.label,
                                        style = IdeTypography.statusBar.copy(fontSize = 11.sp)
                                    )
                                }
                            )
                        }
                    }
                }
            }

            SheetActionRow(
                icon = Icons.Rounded.AutoAwesome,
                label = "Ask ATON about this",
                tint = ide.accentTextLight,
                onClick = {
                    onDismiss()
                    onAskAton()
                }
            )

            SheetActionRow(
                icon = Icons.Rounded.CheckBox,
                label = "Select multiple…",
                onClick = {
                    onDismiss()
                    onStartMultiSelect()
                }
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 6.dp),
                color = ide.border
            )

            SheetActionRow(
                icon = Icons.Rounded.FileCopy,
                label = "Duplicate",
                onClick = {
                    onDismiss()
                    onDuplicate()
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.Edit,
                label = "Rename",
                onClick = {
                    onDismiss()
                    onRename()
                }
            )
            SheetActionRow(
                icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                label = "Move to…",
                onClick = {
                    onDismiss()
                    onMoveTo()
                }
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 6.dp),
                color = ide.border
            )

            SheetActionRow(
                icon = Icons.Rounded.Link,
                label = "Copy absolute path",
                onClick = {
                    onDismiss()
                    onCopyAbsolutePath()
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.Link,
                label = "Copy relative path",
                onClick = {
                    onDismiss()
                    onCopyRelativePath()
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.Share,
                label = if (target.isDirectory) "Share folder as ZIP" else "Share file",
                onClick = {
                    onDismiss()
                    onShare()
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.Terminal,
                label = "Open in terminal (Termux)",
                onClick = {
                    onDismiss()
                    onOpenInTermux()
                }
            )
            if (target.isDirectory) {
                SheetActionRow(
                    icon = Icons.Rounded.Archive,
                    label = "Export folder as ZIP",
                    onClick = {
                        onDismiss()
                        onExportZip()
                    }
                )
            }
            SheetActionRow(
                icon = Icons.Rounded.FolderOpen,
                label = "Reveal in system Files app",
                onClick = {
                    onDismiss()
                    onRevealInFilesApp()
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.Info,
                label = "Properties",
                onClick = {
                    onDismiss()
                    onShowProperties()
                }
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 6.dp),
                color = ide.border
            )

            SheetActionRow(
                icon = Icons.Rounded.Delete,
                label = "Delete",
                tint = ide.error,
                onClick = {
                    onDismiss()
                    onDelete()
                }
            )
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    tint: Color = IdeColors.current().text,
    trailingIcon: ImageVector? = null,
    onClick: () -> Unit
) {
    val ide = IdeColors.current()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (tint == ide.text) ide.muted else tint,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = IdeTypography.tree,
            color = tint,
            modifier = Modifier.weight(1f)
        )
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = ide.muted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun SheetQuickActionTile(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = IdeColors.current().text,
    onClick: () -> Unit
) {
    val ide = IdeColors.current()
    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = ide.editorBg,
        border = BorderStroke(1.dp, ide.border)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Text(
                text = label,
                style = IdeTypography.tabs.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun MultiSelectToolbarBar(
    selectedCount: Int,
    hasClipboard: Boolean,
    clipboardCount: Int,
    onSelectAll: () -> Unit,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onMove: () -> Unit,
    onShare: () -> Unit,
    onExportZip: () -> Unit,
    onDelete: () -> Unit,
    onExitMultiSelect: () -> Unit
) {
    val ide = IdeColors.current()
    var showOverflow by remember { mutableStateOf(false) }

    Surface(
        color = ide.selection,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("multi_select_toolbar")
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(onClick = onExitMultiSelect) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Exit multi-select",
                            tint = ide.text,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = "$selectedCount selected",
                        style = IdeTypography.toolbarTitle.copy(fontSize = 13.sp),
                        color = ide.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val iconColor = if (selectedCount > 0) ide.text else ide.muted.copy(alpha = 0.4f)
                    IconButton(onClick = onCut, enabled = selectedCount > 0) {
                        Icon(Icons.Rounded.ContentCut, contentDescription = "Cut selected", tint = iconColor, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onCopy, enabled = selectedCount > 0) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy selected", tint = iconColor, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onMove, enabled = selectedCount > 0) {
                        Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = "Move selected", tint = iconColor, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete, enabled = selectedCount > 0) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = "Delete selected",
                            tint = if (selectedCount > 0) ide.error else ide.muted.copy(alpha = 0.4f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Box {
                        IconButton(onClick = { showOverflow = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "More multi-select actions", tint = ide.text, modifier = Modifier.size(18.dp))
                        }
                        DropdownMenu(
                            expanded = showOverflow,
                            onDismissRequest = { showOverflow = false },
                            shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
                            containerColor = ide.popupBg
                        ) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null, tint = ide.muted) },
                                text = { Text("Select all", color = ide.text) },
                                onClick = {
                                    showOverflow = false
                                    onSelectAll()
                                }
                            )
                            if (hasClipboard) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.ContentPaste, contentDescription = null, tint = ide.accentTextLight) },
                                    text = { Text("Paste here ($clipboardCount)", color = ide.accentTextLight) },
                                    onClick = {
                                        showOverflow = false
                                        onPaste()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null, tint = ide.muted) },
                                text = { Text("Share", color = if (selectedCount > 0) ide.text else ide.muted) },
                                enabled = selectedCount > 0,
                                onClick = {
                                    showOverflow = false
                                    onShare()
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.Archive, contentDescription = null, tint = ide.muted) },
                                text = { Text("Export ZIP", color = if (selectedCount > 0) ide.text else ide.muted) },
                                enabled = selectedCount > 0,
                                onClick = {
                                    showOverflow = false
                                    onExportZip()
                                }
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = ide.border)
        }
    }
}

@Composable
fun ValidatedEntryNameDialog(
    title: String,
    label: String,
    initialValue: String,
    existingSiblingNames: Set<String>,
    currentName: String? = null,
    targetDirLabel: String = "",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val ide = IdeColors.current()
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    val errorText = remember(value, existingSiblingNames, currentName) {
        if (value.isBlank()) null else ProjectFileOpsEngine.validateEntryName(value, existingSiblingNames, currentName)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(IdeDimensions.SheetCorner),
        containerColor = ide.popupBg,
        title = { Text(title, style = IdeTypography.toolbarTitle.copy(fontSize = 15.sp), color = ide.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (targetDirLabel.isNotBlank()) {
                    Text(
                        text = "In: $targetDirLabel",
                        style = IdeTypography.statusBar.copy(fontSize = 11.sp),
                        color = ide.muted
                    )
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(label) },
                    isError = errorText != null,
                    supportingText = errorText?.let { err -> { Text(err, color = ide.error) } },
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp),
                    colors = ideTextFieldColors(ide),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("validated_name_input")
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = ide.muted) } },
        confirmButton = {
            val valid = value.isNotBlank() && ProjectFileOpsEngine.validateEntryName(value, existingSiblingNames, currentName) == null
            Button(
                onClick = { onConfirm(value.trim()) },
                enabled = valid,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ide.accent,
                    contentColor = Color.White,
                    disabledContainerColor = ide.border,
                    disabledContentColor = ide.muted
                ),
                modifier = Modifier.testTag("validated_name_confirm")
            ) { Text("Confirm") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateFileWithTemplateDialog(
    initialTemplate: NewFileTemplate,
    targetDirLabel: String,
    existingSiblingNames: Set<String>,
    onDismiss: () -> Unit,
    onCreate: (fileName: String, template: NewFileTemplate) -> Unit
) {
    val ide = IdeColors.current()
    var selectedTemplate by remember { mutableStateOf(initialTemplate) }
    var fileName by remember { mutableStateOf(initialTemplate.suggestedName) }
    val errorText = remember(fileName, existingSiblingNames) {
        if (fileName.isBlank()) null else ProjectFileOpsEngine.validateEntryName(fileName, existingSiblingNames)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(IdeDimensions.SheetCorner),
        containerColor = ide.popupBg,
        title = { Text("New File", style = IdeTypography.toolbarTitle.copy(fontSize = 15.sp), color = ide.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (targetDirLabel.isNotBlank()) {
                    Text(
                        text = "In: $targetDirLabel",
                        style = IdeTypography.statusBar.copy(fontSize = 11.sp),
                        color = ide.muted
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    NewFileTemplate.entries.forEach { template ->
                        val isChosen = selectedTemplate == template
                        FilterChip(
                            selected = isChosen,
                            onClick = {
                                val prevSuggested = selectedTemplate.suggestedName
                                selectedTemplate = template
                                if (fileName.isBlank() || fileName == prevSuggested) {
                                    fileName = template.suggestedName
                                }
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ide.editorBg,
                                labelColor = ide.muted,
                                selectedContainerColor = ide.selection,
                                selectedLabelColor = ide.text
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isChosen,
                                borderColor = ide.border,
                                selectedBorderColor = ide.accent
                            ),
                            shape = RoundedCornerShape(8.dp),
                            label = {
                                Text(
                                    text = template.label,
                                    style = IdeTypography.statusBar.copy(fontSize = 11.sp)
                                )
                            }
                        )
                    }
                }
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("File name") },
                    isError = errorText != null,
                    supportingText = errorText?.let { err -> { Text(err, color = ide.error) } },
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp),
                    colors = ideTextFieldColors(ide),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = ide.muted) } },
        confirmButton = {
            val valid = fileName.isNotBlank() && ProjectFileOpsEngine.validateEntryName(fileName, existingSiblingNames) == null
            Button(
                onClick = { onCreate(fileName.trim(), selectedTemplate) },
                enabled = valid,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ide.accent,
                    contentColor = Color.White,
                    disabledContainerColor = ide.border,
                    disabledContentColor = ide.muted
                )
            ) { Text("Create") }
        }
    )
}

@Composable
fun MoveToFolderDialog(
    projectName: String,
    allFolderPaths: List<String>,
    disallowedSourcePaths: Set<String>,
    onDismiss: () -> Unit,
    onSelectDestination: (String) -> Unit
) {
    val ide = IdeColors.current()
    var filterQuery by remember { mutableStateOf("") }
    var selectedDest by remember { mutableStateOf("") }
    val orderedFolders = remember(allFolderPaths, filterQuery) {
        if (filterQuery.isBlank()) {
            allFolderPaths.sortedWith(compareBy<String> { it.isNotEmpty() }.thenBy { it.lowercase() })
        } else {
            allFolderPaths.filter {
                val label = it.ifBlank { projectName }
                label.contains(filterQuery.trim(), ignoreCase = true)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(IdeDimensions.SheetCorner),
        containerColor = ide.popupBg,
        title = { Text("Move to Folder", style = IdeTypography.toolbarTitle.copy(fontSize = 15.sp), color = ide.text) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    placeholder = { Text("Filter folders…") },
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp),
                    colors = ideTextFieldColors(ide),
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(orderedFolders, key = { it.ifEmpty { "__root__" } }) { folderPath ->
                        val isDisabled = disallowedSourcePaths.any { src ->
                            ProjectFileOpsEngine.isSelfOrDescendant(src, folderPath)
                        }
                        val isChosen = selectedDest == folderPath && !isDisabled
                        val depth = when {
                            filterQuery.isNotBlank() -> 0
                            folderPath.isEmpty() -> 0
                            else -> (folderPath.count { it == '/' } + 1).coerceAtMost(6)
                        }
                        val displayLabel = when {
                            folderPath.isEmpty() -> "$projectName (root)"
                            filterQuery.isNotBlank() -> folderPath
                            else -> folderPath.substringAfterLast('/')
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !isDisabled) { selectedDest = folderPath },
                            shape = RoundedCornerShape(8.dp),
                            color = if (isChosen) ide.selection else ide.editorBg,
                            border = BorderStroke(1.dp, if (isChosen) ide.accent else ide.border)
                        ) {
                            Row(
                                modifier = Modifier.padding(
                                    start = (12 + depth * 14).dp,
                                    end = 12.dp,
                                    top = 10.dp,
                                    bottom = 10.dp
                                ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = if (isDisabled) ide.ignored else ide.folderIcon,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = displayLabel,
                                    style = IdeTypography.tree,
                                    color = if (isDisabled) ide.ignored else ide.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = ide.muted) } },
        confirmButton = {
            val valid = disallowedSourcePaths.none { ProjectFileOpsEngine.isSelfOrDescendant(it, selectedDest) }
            Button(
                onClick = { onSelectDestination(selectedDest) },
                enabled = valid,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ide.accent,
                    contentColor = Color.White,
                    disabledContainerColor = ide.border,
                    disabledContentColor = ide.muted
                )
            ) { Text("Move here") }
        }
    )
}

@Composable
fun ConflictResolutionDialog(
    destName: String,
    onResolve: (resolution: ConflictResolution, applyToAll: Boolean) -> Unit
) {
    val ide = IdeColors.current()
    var applyToAll by remember(destName) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { onResolve(ConflictResolution.SKIP, false) },
        shape = RoundedCornerShape(IdeDimensions.SheetCorner),
        containerColor = ide.popupBg,
        title = { Text("Item already exists", style = IdeTypography.toolbarTitle.copy(fontSize = 15.sp), color = ide.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "'$destName' already exists in the destination folder. Choose how to proceed:",
                    style = IdeTypography.tree,
                    color = ide.text
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { applyToAll = !applyToAll }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = applyToAll,
                        onCheckedChange = { applyToAll = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = ide.accent,
                            uncheckedColor = ide.muted,
                            checkmarkColor = Color.White
                        )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Apply to all conflicts",
                        style = IdeTypography.tree,
                        color = ide.text
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { onResolve(ConflictResolution.SKIP, applyToAll) }) { Text("Skip", color = ide.muted) }
                TextButton(onClick = { onResolve(ConflictResolution.KEEP_BOTH, applyToAll) }) { Text("Keep both", color = ide.accentTextLight) }
                Button(
                    onClick = { onResolve(ConflictResolution.REPLACE, applyToAll) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ide.error,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) { Text("Replace") }
            }
        }
    )
}

@Composable
fun DeleteItemsConfirmDialog(
    targets: List<FileNode>,
    folderItemCounts: Map<String, Pair<Int, Int>>, // relPath -> (files, folders)
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val ide = IdeColors.current()
    val title = if (targets.size == 1) "Delete '${targets.first().name}'?" else "Delete ${targets.size} items?"
    val details = buildString {
        if (targets.size == 1) {
            val single = targets.first()
            if (single.isDirectory) {
                val counts = folderItemCounts[single.relativePath]
                if (counts != null) {
                    val total = counts.first + counts.second
                    append("Folder '${single.relativePath}' contains $total items (${counts.first} files, ${counts.second} folders).\n\n")
                } else {
                    append("Deletes folder '${single.relativePath}' and all contents inside it.\n\n")
                }
            } else {
                append("Deletes '${single.relativePath}'.\n\n")
            }
        } else {
            val dirCount = targets.count { it.isDirectory }
            val fileCount = targets.size - dirCount
            append("Selected: $fileCount file(s), $dirCount folder(s).\n\n")
        }
        append("You can undo this action for 30 seconds from the snackbar.")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(IdeDimensions.SheetCorner),
        containerColor = ide.popupBg,
        title = { Text(title, style = IdeTypography.toolbarTitle.copy(fontSize = 15.sp), color = ide.text) },
        text = { Text(details, style = IdeTypography.tree, color = ide.text) },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = ide.muted) } },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ide.error,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(8.dp)
            ) { Text("Delete") }
        }
    )
}

@Composable
fun EntryPropertiesDialog(
    summary: EntryPropertiesSummary,
    onDismiss: () -> Unit
) {
    val ide = IdeColors.current()
    val node = summary.node
    val modified = remember(node.lastModified) {
        if (node.lastModified <= 0L) "Unknown"
        else DateFormat.format("MMM d, yyyy · HH:mm:ss", Date(node.lastModified)).toString()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(IdeDimensions.SheetCorner),
        containerColor = ide.popupBg,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FileTypeIcon(fileNode = node, size = 20.dp)
                Text("Properties", style = IdeTypography.toolbarTitle.copy(fontSize = 15.sp), color = ide.text)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PropertyLine("Name", node.name)
                PropertyLine("Type", if (node.isDirectory) "Directory" else node.extension.uppercase().ifBlank { "File" })
                PropertyLine("Size", ProjectFileManager.formatFileSize(summary.totalSizeBytes))
                if (node.isDirectory) {
                    PropertyLine("Contents", "${summary.fileCount} files, ${summary.folderCount} folders")
                }
                PropertyLine("Modified", modified)
                PropertyLine(
                    "Permissions",
                    buildString {
                        append(if (node.canRead) "Read ✓" else "Read ✗")
                        append(" · ")
                        append(if (node.canWrite) "Write ✓" else "Read-only")
                    }
                )
                PropertyLine("Relative path", node.relativePath, mono = true)
                PropertyLine("Absolute path", summary.absolutePath, mono = true)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = ide.accentTextLight) }
        }
    )
}

@Composable
private fun PropertyLine(label: String, value: String, mono: Boolean = false) {
    val ide = IdeColors.current()
    Column {
        Text(
            text = label,
            style = IdeTypography.statusBar.copy(fontSize = 10.5.sp),
            color = ide.muted
        )
        Text(
            text = value,
            style = if (mono) IdeTypography.statusBar.copy(fontSize = 11.5.sp) else IdeTypography.tree,
            color = ide.text
        )
    }
}

@Composable
fun BatchFileOpProgressDialog(
    title: String,
    progress: FileOpProgress,
    onCancel: () -> Unit
) {
    val ide = IdeColors.current()
    AlertDialog(
        onDismissRequest = {},
        shape = RoundedCornerShape(IdeDimensions.SheetCorner),
        containerColor = ide.popupBg,
        title = { Text(title, style = IdeTypography.toolbarTitle.copy(fontSize = 15.sp), color = ide.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val fraction = if (progress.total > 0) {
                    (progress.processed.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f)
                } else 0f
                LinearProgressIndicator(
                    progress = { fraction },
                    color = ide.accent,
                    trackColor = ide.border,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "${progress.processed} / ${progress.total} · ${progress.currentItem}",
                    style = IdeTypography.statusBar.copy(fontSize = 11.sp),
                    color = ide.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onCancel) {
                Text("Cancel", color = ide.error)
            }
        }
    )
}
