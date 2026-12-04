package com.atoncode.app.feature.projects

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.atoncode.app.core.files.ConflictResolution
import com.atoncode.app.core.files.EntryPropertiesSummary
import com.atoncode.app.core.files.FileOpProgress
import com.atoncode.app.core.files.NewFileTemplate
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.files.ProjectFileOpsEngine
import com.atoncode.app.core.ui.components.TintedIconTile
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.FileNode
import java.util.Date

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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showNewSubmenu by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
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
                TintedIconTile(
                    icon = iconForFileNode(target),
                    tint = tileTintForFileNode(target),
                    size = 38.dp,
                    iconSize = 20.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = target.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = target.relativePath,
                        style = AtonMonoTypography.small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider(color = LocalAtonColors.current.subtleBorder)
            Spacer(modifier = Modifier.height(8.dp))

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
                                label = { Text(tmpl.label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }

            SheetActionRow(
                icon = Icons.Rounded.AutoAwesome,
                label = "Ask ATON about this",
                tint = MaterialTheme.colorScheme.primary,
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
                color = LocalAtonColors.current.subtleBorder.copy(alpha = 0.6f)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SheetCompactButton(
                    icon = Icons.Rounded.ContentCut,
                    label = "Cut",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onDismiss()
                        onCut()
                    }
                )
                SheetCompactButton(
                    icon = Icons.Rounded.ContentCopy,
                    label = "Copy",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onDismiss()
                        onCopy()
                    }
                )
                if (hasClipboard) {
                    SheetCompactButton(
                        icon = Icons.Rounded.ContentPaste,
                        label = if (clipboardIsCut) "Move ($clipboardCount)" else "Paste ($clipboardCount)",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onDismiss()
                            onPasteHere()
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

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
                color = LocalAtonColors.current.subtleBorder.copy(alpha = 0.6f)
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
                color = LocalAtonColors.current.subtleBorder.copy(alpha = 0.6f)
            )

            SheetActionRow(
                icon = Icons.Rounded.Delete,
                label = "Delete",
                tint = MaterialTheme.colorScheme.error,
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
    tint: Color = MaterialTheme.colorScheme.onSurface,
    trailingIcon: ImageVector? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = tint,
            modifier = Modifier.weight(1f)
        )
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SheetCompactButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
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
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("multi_select_toolbar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onExitMultiSelect) {
                    Icon(Icons.Rounded.Close, contentDescription = "Exit multi-select")
                }
                Text(
                    text = "$selectedCount",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onSelectAll) {
                    Icon(Icons.Rounded.SelectAll, contentDescription = "Select all")
                }
                IconButton(onClick = onCut, enabled = selectedCount > 0) {
                    Icon(Icons.Rounded.ContentCut, contentDescription = "Cut selected")
                }
                IconButton(onClick = onCopy, enabled = selectedCount > 0) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy selected")
                }
                if (hasClipboard) {
                    IconButton(onClick = onPaste) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste ($clipboardCount)")
                    }
                }
                IconButton(onClick = onMove, enabled = selectedCount > 0) {
                    Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = "Move selected")
                }
                IconButton(onClick = onShare, enabled = selectedCount > 0) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share selected")
                }
                IconButton(onClick = onExportZip, enabled = selectedCount > 0) {
                    Icon(Icons.Rounded.Archive, contentDescription = "Export selected as ZIP")
                }
                IconButton(onClick = onDelete, enabled = selectedCount > 0) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = "Delete selected",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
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
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    val errorText = remember(value, existingSiblingNames, currentName) {
        if (value.isBlank()) null else ProjectFileOpsEngine.validateEntryName(value, existingSiblingNames, currentName)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (targetDirLabel.isNotBlank()) {
                    Text(
                        text = "In: $targetDirLabel",
                        style = AtonMonoTypography.small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(label) },
                    isError = errorText != null,
                    supportingText = errorText?.let { err -> { Text(err) } },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("validated_name_input")
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            val valid = value.isNotBlank() && ProjectFileOpsEngine.validateEntryName(value, existingSiblingNames, currentName) == null
            Button(
                onClick = { onConfirm(value.trim()) },
                enabled = valid,
                shape = RoundedCornerShape(12.dp),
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
    var selectedTemplate by remember { mutableStateOf(initialTemplate) }
    var fileName by remember { mutableStateOf(initialTemplate.suggestedName) }
    val errorText = remember(fileName, existingSiblingNames) {
        if (fileName.isBlank()) null else ProjectFileOpsEngine.validateEntryName(fileName, existingSiblingNames)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("New File", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (targetDirLabel.isNotBlank()) {
                    Text(
                        text = "In: $targetDirLabel",
                        style = AtonMonoTypography.small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    NewFileTemplate.entries.forEach { template ->
                        FilterChip(
                            selected = selectedTemplate == template,
                            onClick = {
                                val prevSuggested = selectedTemplate.suggestedName
                                selectedTemplate = template
                                if (fileName.isBlank() || fileName == prevSuggested) {
                                    fileName = template.suggestedName
                                }
                            },
                            label = { Text(template.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("File name") },
                    isError = errorText != null,
                    supportingText = errorText?.let { err -> { Text(err) } },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            val valid = fileName.isNotBlank() && ProjectFileOpsEngine.validateEntryName(fileName, existingSiblingNames) == null
            Button(
                onClick = { onCreate(fileName.trim(), selectedTemplate) },
                enabled = valid,
                shape = RoundedCornerShape(12.dp)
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
    var filterQuery by remember { mutableStateOf("") }
    var selectedDest by remember { mutableStateOf("") }
    val filteredFolders = remember(allFolderPaths, filterQuery) {
        if (filterQuery.isBlank()) allFolderPaths
        else allFolderPaths.filter {
            val label = it.ifBlank { projectName }
            label.contains(filterQuery.trim(), ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Move to Folder", style = MaterialTheme.typography.titleLarge) },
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
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(filteredFolders, key = { it.ifEmpty { "__root__" } }) { folderPath ->
                        val isDisabled = disallowedSourcePaths.any { src ->
                            ProjectFileOpsEngine.isSelfOrDescendant(src, folderPath)
                        }
                        val isChosen = selectedDest == folderPath && !isDisabled
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = !isDisabled) { selectedDest = folderPath },
                            color = when {
                                isChosen -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surface
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = if (isDisabled) LocalAtonColors.current.mutedText else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = if (folderPath.isEmpty()) "$projectName (root)" else folderPath,
                                    style = AtonMonoTypography.small,
                                    color = if (isDisabled) LocalAtonColors.current.mutedText else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            val valid = disallowedSourcePaths.none { ProjectFileOpsEngine.isSelfOrDescendant(it, selectedDest) }
            Button(
                onClick = { onSelectDestination(selectedDest) },
                enabled = valid,
                shape = RoundedCornerShape(12.dp)
            ) { Text("Move here") }
        }
    )
}

@Composable
fun ConflictResolutionDialog(
    destName: String,
    onResolve: (ConflictResolution) -> Unit
) {
    AlertDialog(
        onDismissRequest = { onResolve(ConflictResolution.SKIP) },
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Item already exists", style = MaterialTheme.typography.titleLarge) },
        text = {
            Text("'$destName' already exists in the destination folder. Choose how to proceed:")
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { onResolve(ConflictResolution.SKIP) }) { Text("Skip") }
                TextButton(onClick = { onResolve(ConflictResolution.KEEP_BOTH) }) { Text("Keep both") }
                Button(
                    onClick = { onResolve(ConflictResolution.REPLACE) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(12.dp)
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
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(details) },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Delete") }
        }
    )
}

@Composable
fun EntryPropertiesDialog(
    summary: EntryPropertiesSummary,
    onDismiss: () -> Unit
) {
    val node = summary.node
    val modified = remember(node.lastModified) {
        if (node.lastModified <= 0L) "Unknown"
        else DateFormat.format("MMM d, yyyy · HH:mm:ss", Date(node.lastModified)).toString()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Properties", style = MaterialTheme.typography.titleLarge) },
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
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun PropertyLine(label: String, value: String, mono: Boolean = false) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = if (mono) AtonMonoTypography.small else MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun BatchFileOpProgressDialog(
    title: String,
    progress: FileOpProgress,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = {},
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val fraction = if (progress.total > 0) {
                    (progress.processed.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f)
                } else 0f
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "${progress.processed} / ${progress.total} · ${progress.currentItem}",
                    style = AtonMonoTypography.small,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onCancel) {
                Text("Cancel", color = MaterialTheme.colorScheme.error)
            }
        }
    )
}
