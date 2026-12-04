package com.atoncode.app.feature.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atoncode.app.core.files.GitFileStatus
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.IdeColors
import com.atoncode.app.core.ui.theme.IdeDimensions
import com.atoncode.app.core.ui.theme.IdePalette
import com.atoncode.app.core.ui.theme.IdeTypography
import com.atoncode.app.core.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.abs

@Composable
fun IdeEditorGutter(
    lineStarts: List<Int>,
    textLength: Int,
    activeLogicalLine: Int,
    wordWrap: Boolean,
    textLayoutResult: TextLayoutResult?,
    offsetMapping: OffsetMapping,
    foldRegionsByStartLine: Map<Int, FoldRegion>,
    collapsedStartLines: Set<Int>,
    hiddenLines: Set<Int>,
    lineChangeMarkers: Map<Int, GitFileStatus>,
    diagnosticsByLine: Map<Int, DiagnosticSeverity>,
    codeFontSize: TextUnit,
    codeLineHeight: TextUnit,
    showFoldArrows: Boolean = true,
    onToggleFold: (Int) -> Unit,
    onGutterLineClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    val lineNumWidth = if (lineStarts.size >= 10_000) {
        IdeDimensions.GutterLineNumbersWidth + 10.dp
    } else {
        IdeDimensions.GutterLineNumbersWidth
    }
    val foldMap = remember(foldRegionsByStartLine) { foldRegionsByStartLine }

    Column(
        modifier = modifier
            .width(lineNumWidth + IdeDimensions.GutterFoldColumnWidth + IdeDimensions.GutterGitBarWidth)
            .drawBehind {
                val sepX = size.width - IdeDimensions.GutterGitBarWidth.toPx()
                drawLine(
                    color = ide.border.copy(alpha = 0.55f),
                    start = Offset(sepX, 0f),
                    end = Offset(sepX, size.height),
                    strokeWidth = 1f
                )
            }
            .testTag("editor_gutter")
    ) {
        val layout = textLayoutResult
        val transformedLen = layout?.layoutInput?.text?.length ?: textLength
        lineStarts.indices.forEach { idx ->
            if (idx in hiddenLines) return@forEach

            val foldRegion = foldMap[idx]
            val isCollapsed = foldRegion != null && idx in collapsedStartLines

            val effectiveEndLineIdx = if (isCollapsed && foldRegion != null) {
                foldRegion.endLine.coerceIn(idx, lineStarts.lastIndex)
            } else {
                idx
            }
            val startOffset = lineStarts[idx].coerceIn(0, textLength)
            val endOffset = if (effectiveEndLineIdx < lineStarts.lastIndex) {
                (lineStarts[effectiveEndLineIdx + 1] - 1).coerceIn(startOffset, textLength)
            } else {
                textLength
            }

            val visualRows = if (wordWrap && layout != null && transformedLen > 0) {
                val transStart = offsetMapping.originalToTransformed(startOffset).coerceIn(0, transformedLen)
                val transEnd = offsetMapping.originalToTransformed(endOffset).coerceIn(transStart, transformedLen)
                val firstVis = layout.getLineForOffset(transStart)
                val lastVis = layout.getLineForOffset(transEnd)
                (lastVis - firstVis + 1).coerceAtLeast(1)
            } else {
                1
            }

            val lineNumber = idx + 1
            val label = if (visualRows <= 1) "$lineNumber" else "$lineNumber" + "\n".repeat(visualRows - 1)
            val isActiveLine = idx == activeLogicalLine
            val marker = lineChangeMarkers[idx]
            val diagSeverity = diagnosticsByLine[lineNumber]

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (isActiveLine) ide.currentLine else Color.Transparent)
                    .clickable {
                        if (showFoldArrows && foldRegion != null) {
                            onToggleFold(idx)
                        } else {
                            onGutterLineClick(lineNumber)
                        }
                    },
                verticalAlignment = Alignment.Top
            ) {
                // 34dp line numbers
                Text(
                    text = label,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = (codeFontSize.value - 1f).coerceAtLeast(9.5f).sp,
                    lineHeight = codeLineHeight,
                    fontWeight = if (isActiveLine) FontWeight.SemiBold else FontWeight.Normal,
                    color = when {
                        diagSeverity == DiagnosticSeverity.ERROR -> ide.error
                        isActiveLine -> ide.text
                        else -> ide.muted
                    },
                    textAlign = TextAlign.End,
                    maxLines = visualRows,
                    modifier = Modifier
                        .width(lineNumWidth)
                        .padding(end = 3.dp)
                )

                // 15dp fold / diagnostic column
                Box(
                    modifier = Modifier
                        .width(IdeDimensions.GutterFoldColumnWidth)
                        .height(codeLineHeight.value.dp)
                        .then(
                            if (showFoldArrows && foldRegion != null) Modifier.testTag("editor_fold_toggle_$lineNumber")
                            else Modifier
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        showFoldArrows && foldRegion != null -> {
                            Icon(
                                imageVector = if (isCollapsed) Icons.Rounded.KeyboardArrowRight else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = if (isCollapsed) "Unfold block" else "Fold block",
                                tint = if (isCollapsed) ide.accentTextLight else ide.muted,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        diagSeverity == DiagnosticSeverity.ERROR || diagSeverity == DiagnosticSeverity.WARNING -> {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(if (diagSeverity == DiagnosticSeverity.ERROR) ide.error else ide.warning)
                            )
                        }
                    }
                }

                // 3dp git bar
                Box(
                    modifier = Modifier
                        .width(IdeDimensions.GutterGitBarWidth)
                        .height((codeLineHeight.value * visualRows).dp)
                        .padding(vertical = 1.dp)
                        .background(
                            when (marker) {
                                GitFileStatus.NEW -> ide.gitAdded
                                GitFileStatus.MODIFIED -> ide.gitModified
                                null -> Color.Transparent
                            }
                        )
                )
            }
        }
    }
}

@Composable
fun IdeErrorStripe(
    totalLines: Int,
    activeLine: Int,
    diagnostics: List<CodeDiagnostic>,
    lineChangeMarkers: Map<Int, GitFileStatus>,
    searchMatchLines: List<Int>,
    onJumpToLine: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    val safeTotal = totalLines.coerceAtLeast(1)

    Canvas(
        modifier = modifier
            .width(IdeDimensions.ErrorStripeWidth)
            .fillMaxHeight()
            .background(ide.panelBg.copy(alpha = 0.5f))
            .pointerInput(safeTotal, diagnostics) {
                detectTapGestures { offset ->
                    val fraction = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val tappedLine = (fraction * (safeTotal - 1)).toInt() + 1
                    val nearbyDiag = diagnostics.minByOrNull { abs(it.lineNumber - tappedLine) }
                        ?.takeIf { abs(it.lineNumber - tappedLine) <= maxOf(2, safeTotal / 30) }
                    onJumpToLine(nearbyDiag?.lineNumber ?: tappedLine)
                }
            }
            .testTag("editor_error_stripe")
    ) {
        drawLine(
            color = ide.border.copy(alpha = 0.55f),
            start = Offset(0f, 0f),
            end = Offset(0f, size.height),
            strokeWidth = 1f
        )

        val tickH = 2.5.dp.toPx().coerceAtLeast(2f)
        fun yForLine(line1Based: Int): Float {
            if (safeTotal <= 1) return size.height * 0.1f
            val ratio = ((line1Based - 1).toFloat() / (safeTotal - 1).toFloat()).coerceIn(0f, 1f)
            return (ratio * (size.height - tickH)).coerceIn(0f, (size.height - tickH).coerceAtLeast(0f))
        }

        // Git change markers on left half of stripe
        lineChangeMarkers.forEach { (line0Based, status) ->
            val y = yForLine(line0Based + 1)
            val color = when (status) {
                GitFileStatus.NEW -> ide.gitAdded
                GitFileStatus.MODIFIED -> ide.gitModified
            }
            drawRect(
                color = color,
                topLeft = Offset(1f, y),
                size = Size(size.width * 0.4f, tickH)
            )
        }

        // Search match ticks
        searchMatchLines.forEach { ln ->
            drawRect(
                color = ide.warning.copy(alpha = 0.65f),
                topLeft = Offset(size.width * 0.25f, yForLine(ln)),
                size = Size(size.width * 0.5f, tickH)
            )
        }

        // Info -> Warning -> Error so errors remain visually prominent
        diagnostics.filter { it.severity == DiagnosticSeverity.INFO }.forEach { d ->
            drawRect(
                color = ide.accentTextLight,
                topLeft = Offset(1.dp.toPx(), yForLine(d.lineNumber)),
                size = Size((size.width - 2.dp.toPx()).coerceAtLeast(2f), tickH)
            )
        }
        diagnostics.filter { it.severity == DiagnosticSeverity.WARNING }.forEach { d ->
            drawRect(
                color = ide.warning,
                topLeft = Offset(1.dp.toPx(), yForLine(d.lineNumber)),
                size = Size((size.width - 2.dp.toPx()).coerceAtLeast(2f), tickH)
            )
        }
        diagnostics.filter { it.severity == DiagnosticSeverity.ERROR }.forEach { d ->
            drawRect(
                color = ide.error,
                topLeft = Offset(1.dp.toPx(), yForLine(d.lineNumber)),
                size = Size((size.width - 2.dp.toPx()).coerceAtLeast(2f), tickH)
            )
        }

        // Active cursor marker
        val cursorY = yForLine(activeLine)
        drawRect(
            color = ide.text.copy(alpha = 0.7f),
            topLeft = Offset(0f, cursorY),
            size = Size(size.width, 1.5.dp.toPx())
        )
    }
}

@Composable
fun IdeInspectionBadge(
    diagnostics: List<CodeDiagnostic>,
    hasFoldRegions: Boolean,
    hasCollapsedFolds: Boolean,
    onJumpToLine: (Int) -> Unit,
    onFoldAll: () -> Unit,
    onUnfoldAll: () -> Unit,
    onOpenProblems: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    val errorCount = remember(diagnostics) { diagnostics.count { it.severity == DiagnosticSeverity.ERROR } }
    val warningCount = remember(diagnostics) { diagnostics.count { it.severity == DiagnosticSeverity.WARNING } }
    val infoCount = remember(diagnostics) { diagnostics.count { it.severity == DiagnosticSeverity.INFO } }
    var menuOpen by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = ide.panelBg.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, ide.border),
            shadowElevation = 2.dp,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { menuOpen = true }
                .testTag("editor_inspection_badge")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when {
                    errorCount == 0 && warningCount == 0 -> {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "No syntax problems",
                            tint = ide.ok,
                            modifier = Modifier.size(13.dp)
                        )
                        if (infoCount > 0) {
                            Text(
                                text = "$infoCount TODO",
                                style = IdeTypography.statusBar,
                                color = ide.accentTextLight
                            )
                        }
                    }
                    else -> {
                        if (errorCount > 0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(ide.error)
                                )
                                Text(
                                    text = errorCount.toString(),
                                    style = IdeTypography.statusBar.copy(fontWeight = FontWeight.Bold),
                                    color = ide.error
                                )
                            }
                        }
                        if (warningCount > 0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "▲",
                                    fontSize = 9.sp,
                                    color = ide.warning
                                )
                                Text(
                                    text = warningCount.toString(),
                                    style = IdeTypography.statusBar.copy(fontWeight = FontWeight.Bold),
                                    color = ide.warning
                                )
                            }
                        }
                    }
                }
            }
        }

        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
            containerColor = ide.popupBg
        ) {
            if (diagnostics.isEmpty()) {
                DropdownMenuItem(
                    text = { Text("No problems detected in this file", color = ide.ok, style = IdeTypography.tabs) },
                    leadingIcon = { Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = ide.ok, modifier = Modifier.size(16.dp)) },
                    onClick = { menuOpen = false }
                )
            } else {
                diagnostics.take(12).forEach { diag ->
                    val tint = when (diag.severity) {
                        DiagnosticSeverity.ERROR -> ide.error
                        DiagnosticSeverity.WARNING -> ide.warning
                        DiagnosticSeverity.INFO -> ide.accentTextLight
                    }
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "L${diag.lineNumber}",
                                    style = AtonMonoTypography.small.copy(fontWeight = FontWeight.SemiBold),
                                    color = tint
                                )
                                Text(
                                    text = diag.message,
                                    style = IdeTypography.tabs.copy(fontSize = 12.sp),
                                    color = ide.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(tint)
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onJumpToLine(diag.lineNumber)
                        }
                    )
                }
            }
            if (hasFoldRegions) {
                HorizontalDivider(color = ide.border)
                DropdownMenuItem(
                    text = {
                        Text(
                            text = if (hasCollapsedFolds) "Expand all folds" else "Collapse all folds",
                            color = ide.text
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (hasCollapsedFolds) Icons.Rounded.UnfoldMore else Icons.Rounded.UnfoldLess,
                            contentDescription = null,
                            tint = ide.muted
                        )
                    },
                    onClick = {
                        menuOpen = false
                        if (hasCollapsedFolds) onUnfoldAll() else onFoldAll()
                    }
                )
            }
            if (onOpenProblems != null) {
                HorizontalDivider(color = ide.border)
                DropdownMenuItem(
                    text = { Text("Open Problems tool window", color = ide.accentTextLight) },
                    onClick = {
                        menuOpen = false
                        onOpenProblems()
                    }
                )
            }
        }
    }
}

@Composable
fun IdeAutocompletePopup(
    completionContext: CompletionContext,
    selectedIndex: Int,
    onSelectItem: (CompletionItem) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    val visibleItems = remember(completionContext.items) { completionContext.items.take(5) }
    val typedPrefix = completionContext.prefix
    Surface(
        shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
        color = ide.popupBg,
        border = BorderStroke(1.dp, ide.border),
        shadowElevation = 6.dp,
        modifier = modifier
            .widthIn(min = 232.dp, max = 300.dp)
            .heightIn(max = 186.dp)
            .testTag("editor_autocomplete_popup")
    ) {
        Column {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
            ) {
                itemsIndexed(
                    items = visibleItems,
                    key = { idx, item -> "${idx}_${item.insertText}_${item.kind}" }
                ) { idx, item ->
                    val isSelected = idx == selectedIndex.coerceIn(0, (visibleItems.lastIndex).coerceAtLeast(0))
                    val badgeColor = when (item.kind) {
                        CompletionKind.KEYWORD -> ide.accentTextLight
                        CompletionKind.FUNCTION -> ide.folderIcon
                        CompletionKind.SYMBOL -> Color(0xFFC77DBB)
                        CompletionKind.TAG -> Color(0xFFD5B778)
                        CompletionKind.ATTRIBUTE -> Color(0xFFB3AE60)
                        CompletionKind.SNIPPET -> ide.ok
                    }
                    val highlightedLabel = remember(item.label, typedPrefix, ide.accentTextLight, ide.text) {
                        buildAnnotatedString {
                            if (typedPrefix.isNotEmpty() && item.label.startsWith(typedPrefix, ignoreCase = true)) {
                                val matchLen = typedPrefix.length.coerceAtMost(item.label.length)
                                withStyle(SpanStyle(color = ide.accentTextLight, fontWeight = FontWeight.Bold)) {
                                    append(item.label.substring(0, matchLen))
                                }
                                withStyle(SpanStyle(color = ide.text)) {
                                    append(item.label.substring(matchLen))
                                }
                            } else {
                                withStyle(SpanStyle(color = ide.text)) {
                                    append(item.label)
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(30.dp)
                            .background(if (isSelected) ide.selection else Color.Transparent)
                            .clickable { onSelectItem(item) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(badgeColor.copy(alpha = 0.2f))
                                .border(0.75.dp, badgeColor.copy(alpha = 0.55f), CircleShape)
                        ) {
                            Text(
                                text = item.kind.badge,
                                style = IdeTypography.statusBar.copy(fontWeight = FontWeight.Bold, fontSize = 9.5.sp),
                                color = badgeColor
                            )
                        }
                        Text(
                            text = highlightedLabel,
                            style = AtonMonoTypography.small.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = item.detail,
                            style = IdeTypography.statusBar,
                            color = ide.muted,
                            maxLines = 1
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = ide.border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ide.panelBg)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "↵ Accept  Tab Replace",
                    style = IdeTypography.statusBar,
                    color = ide.muted
                )
                Text(
                    text = "Esc Dismiss",
                    style = IdeTypography.statusBar.copy(fontWeight = FontWeight.Medium),
                    color = ide.muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
fun IdeDiagnosticTooltipBanner(
    diagnostic: CodeDiagnostic,
    onDismiss: () -> Unit,
    onViewInProblems: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    val tint = when (diagnostic.severity) {
        DiagnosticSeverity.ERROR -> ide.error
        DiagnosticSeverity.WARNING -> ide.warning
        DiagnosticSeverity.INFO -> ide.accentTextLight
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = ide.popupBg,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.7f)),
        shadowElevation = 6.dp,
        modifier = modifier
            .widthIn(max = 360.dp)
            .testTag("editor_diagnostic_tooltip")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(tint)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Line ${diagnostic.lineNumber}:${diagnostic.column} · ${diagnostic.code}",
                    style = IdeTypography.statusBar.copy(fontWeight = FontWeight.SemiBold),
                    color = tint
                )
                Text(
                    text = diagnostic.message,
                    style = IdeTypography.tabs.copy(fontSize = 11.5.sp),
                    color = ide.text,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onViewInProblems != null) {
                TextButton(
                    onClick = {
                        onDismiss()
                        onViewInProblems()
                    },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Problems", style = IdeTypography.tabs.copy(fontSize = 11.5.sp), color = ide.accentTextLight)
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Dismiss problem tip", tint = ide.muted, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
fun IdeCodeMenuPopup(
    expanded: Boolean,
    isReadOnly: Boolean,
    hasSelection: Boolean,
    hasAnyFolds: Boolean,
    wordWrap: Boolean,
    supportsReformat: Boolean,
    hasAskAton: Boolean,
    onDismiss: () -> Unit,
    onFind: () -> Unit,
    onReplace: () -> Unit,
    onGoToLine: () -> Unit,
    onReformatCode: () -> Unit,
    onToggleComment: () -> Unit,
    onDuplicateLine: () -> Unit,
    onDeleteLine: () -> Unit,
    onMoveLineUp: () -> Unit,
    onMoveLineDown: () -> Unit,
    onWrapSelection: (String, String) -> Unit,
    onTransformCase: (CaseTransformMode) -> Unit,
    onLineAction: (String) -> Unit,
    onFoldAll: () -> Unit,
    onUnfoldAll: () -> Unit,
    onOpenStructure: () -> Unit,
    onOpenLocalHistory: () -> Unit,
    onToggleWordWrap: () -> Unit,
    onAskAton: (String?) -> Unit
) {
    val ide = IdeColors.current()
    var showSurroundMenu by remember { mutableStateOf(false) }
    var showAskAtonSubmenu by remember { mutableStateOf(false) }

    @Composable
    fun ShortcutMenuItem(
        label: String,
        shortcut: String? = null,
        enabled: Boolean = true,
        trailingCheck: Boolean = false,
        onClick: () -> Unit
    ) {
        DropdownMenuItem(
            enabled = enabled,
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = label,
                        style = IdeTypography.tabs,
                        color = if (enabled) ide.text else ide.muted.copy(alpha = 0.5f)
                    )
                    if (shortcut != null) {
                        Spacer(modifier = Modifier.width(16.dp))
                        Text(
                            text = shortcut,
                            style = IdeTypography.statusBar,
                            color = ide.muted
                        )
                    }
                }
            },
            trailingIcon = if (trailingCheck) {
                { Icon(Icons.Rounded.Check, contentDescription = null, tint = ide.accent, modifier = Modifier.size(16.dp)) }
            } else null,
            onClick = {
                onDismiss()
                onClick()
            }
        )
    }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
        containerColor = ide.popupBg
    ) {
        ShortcutMenuItem("Find", "Ctrl+F", onClick = onFind)
        if (!isReadOnly) {
            ShortcutMenuItem("Replace", "Ctrl+R", onClick = onReplace)
        }
        ShortcutMenuItem("Go to line…", "Ctrl+G", onClick = onGoToLine)
        if (!isReadOnly && supportsReformat) {
            ShortcutMenuItem("Reformat code", "Ctrl+Alt+L", onClick = onReformatCode)
        }
        HorizontalDivider(color = ide.border)
        if (!isReadOnly) {
            ShortcutMenuItem("Comment with line comment", "Ctrl+/", onClick = onToggleComment)
            ShortcutMenuItem("Duplicate line", "Ctrl+D", onClick = onDuplicateLine)
            ShortcutMenuItem("Delete line", "Ctrl+Y", onClick = onDeleteLine)
            ShortcutMenuItem("Move line up", "Alt+↑", onClick = onMoveLineUp)
            ShortcutMenuItem("Move line down", "Alt+↓", onClick = onMoveLineDown)
            DropdownMenuItem(
                text = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Surround with / Transform…", style = IdeTypography.tabs, color = ide.text)
                        Icon(Icons.Rounded.KeyboardArrowRight, contentDescription = null, tint = ide.muted, modifier = Modifier.size(16.dp))
                    }
                },
                onClick = {
                    onDismiss()
                    showSurroundMenu = true
                }
            )
            HorizontalDivider(color = ide.border)
        }
        if (hasAnyFolds) {
            ShortcutMenuItem("Fold all", "Ctrl+Shift+-", onClick = onFoldAll)
            ShortcutMenuItem("Unfold all", "Ctrl+Shift++", onClick = onUnfoldAll)
            HorizontalDivider(color = ide.border)
        }
        ShortcutMenuItem("Structure", "Ctrl+F12", onClick = onOpenStructure)
        ShortcutMenuItem("Local history…", onClick = onOpenLocalHistory)
        ShortcutMenuItem("Word wrap", trailingCheck = wordWrap, onClick = onToggleWordWrap)
        if (hasAskAton) {
            HorizontalDivider(color = ide.border)
            DropdownMenuItem(
                text = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Ask ATON about selection", style = IdeTypography.tabs, color = ide.accentTextLight, fontWeight = FontWeight.Medium)
                        Icon(Icons.Rounded.KeyboardArrowRight, contentDescription = null, tint = ide.accentTextLight, modifier = Modifier.size(16.dp))
                    }
                },
                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = ide.accentTextLight, modifier = Modifier.size(16.dp)) },
                onClick = {
                    onDismiss()
                    showAskAtonSubmenu = true
                }
            )
        }
    }

    DropdownMenu(
        expanded = showSurroundMenu,
        onDismissRequest = { showSurroundMenu = false },
        shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
        containerColor = ide.popupBg
    ) {
        listOf(
            "Surround with ( )" to ("(" to ")"),
            "Surround with { }" to ("{" to "}"),
            "Surround with [ ]" to ("[" to "]"),
            "Surround with \" \"" to ("\"" to "\""),
            "Surround with ' '" to ("'" to "'")
        ).forEach { (label, pair) ->
            DropdownMenuItem(
                text = { Text(label, style = IdeTypography.tabs, color = ide.text) },
                onClick = {
                    showSurroundMenu = false
                    onWrapSelection(pair.first, pair.second)
                }
            )
        }
        HorizontalDivider(color = ide.border)
        listOf("Join lines", "Indent", "Unindent", "Sort lines").forEach { action ->
            DropdownMenuItem(
                text = { Text(action, style = IdeTypography.tabs, color = ide.text) },
                onClick = {
                    showSurroundMenu = false
                    onLineAction(action)
                }
            )
        }
        if (hasSelection) {
            HorizontalDivider(color = ide.border)
            CaseTransformMode.entries.forEach { mode ->
                DropdownMenuItem(
                    text = { Text(mode.label, style = IdeTypography.tabs, color = ide.text) },
                    onClick = {
                        showSurroundMenu = false
                        onTransformCase(mode)
                    }
                )
            }
        }
    }

    DropdownMenu(
        expanded = showAskAtonSubmenu,
        onDismissRequest = { showAskAtonSubmenu = false },
        shape = RoundedCornerShape(IdeDimensions.PopupMenuCorner),
        containerColor = ide.popupBg
    ) {
        listOf(
            null to "Ask ATON in chat",
            "Explain" to "Explain selection",
            "Fix" to "Fix issues",
            "Refactor" to "Refactor selection",
            "Add comments" to "Add comments"
        ).forEach { (action, label) ->
            DropdownMenuItem(
                text = { Text(label, style = IdeTypography.tabs, color = ide.text) },
                onClick = {
                    showAskAtonSubmenu = false
                    onAskAton(action)
                }
            )
        }
    }
}

@Composable
fun IdeEditorSelectionActionBar(
    isReadOnly: Boolean,
    startLine: Int,
    endLine: Int,
    hasAskAton: Boolean,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onToggleComment: () -> Unit,
    onDuplicateLine: () -> Unit,
    onAskAton: (String?) -> Unit,
    onMoreActions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    Surface(
        color = ide.panelBg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, ide.border),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag("editor_selection_action_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (!isReadOnly) {
                IdeActionChip("Cut", icon = Icons.Rounded.ContentCut, ide = ide, onClick = onCut)
            }
            IdeActionChip("Copy", icon = Icons.Rounded.ContentCopy, ide = ide, onClick = onCopy)
            if (!isReadOnly) {
                IdeActionChip("Paste", icon = Icons.Rounded.ContentPaste, ide = ide, onClick = onPaste)
                IdeActionChip("//", ide = ide, onClick = onToggleComment)
                IdeActionChip("Dup", ide = ide, onClick = onDuplicateLine)
            }
            if (hasAskAton) {
                Text(
                    text = "L$startLine–$endLine",
                    style = IdeTypography.statusBar,
                    color = ide.muted,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
                listOf(null to "Ask ATON", "Explain" to "Explain", "Fix" to "Fix", "Refactor" to "Refactor")
                    .forEach { (action, label) ->
                        IdeActionChip(
                            label = label,
                            icon = if (action == null) Icons.Rounded.AutoAwesome else null,
                            accent = action == null,
                            ide = ide,
                            onClick = { onAskAton(action) }
                        )
                    }
            }
            IconButton(
                onClick = onMoreActions,
                modifier = Modifier
                    .size(34.dp)
                    .testTag("selection_more_actions")
            ) {
                Icon(
                    Icons.Rounded.MoreHoriz,
                    contentDescription = "More editor actions",
                    tint = ide.text,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun IdeActionChip(
    label: String,
    ide: IdePalette,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    accent: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (accent) ide.selection else ide.keycapBg,
        border = BorderStroke(1.dp, if (accent) ide.accent.copy(alpha = 0.6f) else ide.border),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (accent) ide.accentTextLight else ide.text,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = label,
                style = IdeTypography.tabs.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                color = if (accent) ide.accentTextLight else ide.text
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdeEditorContextSheet(
    hasSelection: Boolean,
    isReadOnly: Boolean,
    hasFoldAtCursor: Boolean,
    isFoldedAtCursor: Boolean,
    hasAnyFolds: Boolean,
    hasAskAton: Boolean,
    onDismiss: () -> Unit,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onSelectWord: () -> Unit,
    onSelectLine: () -> Unit,
    onExpandSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onLineAction: (String) -> Unit,
    onTransformCase: (CaseTransformMode) -> Unit,
    onWrapSelection: (String, String) -> Unit,
    onToggleFoldAtCursor: () -> Unit,
    onFoldAll: () -> Unit,
    onUnfoldAll: () -> Unit,
    onAskAton: (String?) -> Unit,
    onGoToLine: () -> Unit,
    onOpenOutline: () -> Unit,
    onOpenLocalHistory: () -> Unit
) {
    val ide = IdeColors.current()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = IdeDimensions.SheetCorner, topEnd = IdeDimensions.SheetCorner),
        containerColor = ide.popupBg,
        contentColor = ide.text,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(ide.border)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Code Context Menu",
                style = IdeTypography.toolbarTitle.copy(fontSize = 15.sp),
                color = ide.text
            )

            Text(
                text = "Selection & Clipboard",
                style = IdeTypography.breadcrumb.copy(fontWeight = FontWeight.Medium),
                color = ide.muted
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (hasSelection && !isReadOnly) {
                    IdeActionChip("Cut", icon = Icons.Rounded.ContentCut, ide = ide) {
                        onDismiss()
                        onCut()
                    }
                }
                IdeActionChip("Copy", icon = Icons.Rounded.ContentCopy, ide = ide) {
                    onDismiss()
                    onCopy()
                }
                if (!isReadOnly) {
                    IdeActionChip("Paste", icon = Icons.Rounded.ContentPaste, ide = ide) {
                        onDismiss()
                        onPaste()
                    }
                }
                IdeActionChip("Select word", ide = ide) { onDismiss(); onSelectWord() }
                IdeActionChip("Select line", ide = ide) { onDismiss(); onSelectLine() }
                IdeActionChip("Expand", ide = ide) { onDismiss(); onExpandSelection() }
                IdeActionChip("Select all", ide = ide) { onDismiss(); onSelectAll() }
            }

            if (hasAnyFolds) {
                HorizontalDivider(color = ide.border)
                Text(
                    text = "Code Folding",
                    style = IdeTypography.breadcrumb.copy(fontWeight = FontWeight.Medium),
                    color = ide.muted
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (hasFoldAtCursor) {
                        IdeActionChip(
                            label = if (isFoldedAtCursor) "Unfold block" else "Fold block",
                            ide = ide
                        ) {
                            onDismiss()
                            onToggleFoldAtCursor()
                        }
                    }
                    IdeActionChip("Fold all", ide = ide) { onDismiss(); onFoldAll() }
                    IdeActionChip("Unfold all", ide = ide) { onDismiss(); onUnfoldAll() }
                }
            }

            if (!isReadOnly) {
                HorizontalDivider(color = ide.border)
                Text(
                    text = "Line Actions",
                    style = IdeTypography.breadcrumb.copy(fontWeight = FontWeight.Medium),
                    color = ide.muted
                )
                val lineActionLabels = listOf(
                    "Duplicate line", "Delete line", "Move line up",
                    "Move line down", "Join lines", "Toggle comment",
                    "Indent", "Unindent", "Sort lines"
                )
                lineActionLabels.chunked(3).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { label ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ide.editorBg,
                                border = BorderStroke(1.dp, ide.border),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onDismiss()
                                        onLineAction(label)
                                    }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 11.dp)
                                ) {
                                    Text(
                                        text = label,
                                        style = IdeTypography.tabs.copy(fontSize = 11.5.sp),
                                        color = ide.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                HorizontalDivider(color = ide.border)
                Text(
                    text = "Case & Wrap",
                    style = IdeTypography.breadcrumb.copy(fontWeight = FontWeight.Medium),
                    color = ide.muted
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CaseTransformMode.entries.forEach { mode ->
                        IdeActionChip(mode.label, ide = ide) {
                            onDismiss()
                            onTransformCase(mode)
                        }
                    }
                    listOf(
                        "( )" to ("(" to ")"),
                        "{ }" to ("{" to "}"),
                        "[ ]" to ("[" to "]"),
                        "\" \"" to ("\"" to "\""),
                        "' '" to ("'" to "'")
                    ).forEach { (label, pair) ->
                        IdeActionChip(label, ide = ide) {
                            onDismiss()
                            onWrapSelection(pair.first, pair.second)
                        }
                    }
                }
            }

            if (hasAskAton) {
                HorizontalDivider(color = ide.border)
                Text(
                    text = "Ask ATON",
                    style = IdeTypography.breadcrumb.copy(fontWeight = FontWeight.Medium),
                    color = ide.muted
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        null to "Ask ATON",
                        "Explain" to "Explain",
                        "Fix" to "Fix",
                        "Refactor" to "Refactor",
                        "Add comments" to "Add comments"
                    ).forEach { (action, label) ->
                        IdeActionChip(
                            label = label,
                            icon = if (action == null) Icons.Rounded.AutoAwesome else null,
                            accent = action == null,
                            ide = ide
                        ) {
                            onDismiss()
                            onAskAton(action)
                        }
                    }
                }
            }

            HorizontalDivider(color = ide.border)
            Text(
                text = "Navigate & History",
                style = IdeTypography.breadcrumb.copy(fontWeight = FontWeight.Medium),
                color = ide.muted
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IdeActionChip("Go to line…", icon = Icons.Rounded.FormatListNumbered, ide = ide) {
                    onDismiss()
                    onGoToLine()
                }
                IdeActionChip("Structure", icon = Icons.Rounded.AccountTree, ide = ide) {
                    onDismiss()
                    onOpenOutline()
                }
                IdeActionChip("Local history", icon = Icons.Rounded.History, ide = ide) {
                    onDismiss()
                    onOpenLocalHistory()
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
