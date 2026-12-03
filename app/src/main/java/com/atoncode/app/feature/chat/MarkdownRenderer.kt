package com.atoncode.app.feature.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atoncode.app.core.ui.theme.JetBrainsMonoFontFamily
import com.atoncode.app.core.ui.theme.LocalAtonColors

private const val LINK_TAG = "ATON_SAFE_URL"

@Composable
fun MarkdownRenderer(
    markdown: String,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    onCodeCopied: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val blocks = remember(markdown) {
        runCatching { MarkdownParser.parseBlocks(markdown) }
            .getOrElse { if (markdown.isEmpty()) emptyList() else listOf(MarkdownBlock.Paragraph(markdown)) }
    }
    val atonColors = LocalAtonColors.current
    val uriHandler = LocalUriHandler.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val codeBg = if (atonColors.isDark) Color(0xFF1B2A40) else MaterialTheme.colorScheme.primaryContainer
    val codeColor = if (atonColors.isDark) Color(0xFF64B5F6) else MaterialTheme.colorScheme.onPrimaryContainer

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        2 -> MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        3 -> MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        else -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium)
                    }
                    MarkdownInlineText(
                        text = block.text,
                        style = style.copy(color = textColor),
                        linkColor = primaryColor,
                        inlineCodeBg = codeBg,
                        inlineCodeColor = codeColor,
                        onOpenUrl = { url -> runCatching { uriHandler.openUri(url) } }
                    )
                }

                is MarkdownBlock.Paragraph -> {
                    MarkdownInlineText(
                        text = block.text,
                        style = MaterialTheme.typography.bodyMedium.copy(color = textColor),
                        linkColor = primaryColor,
                        inlineCodeBg = codeBg,
                        inlineCodeColor = codeColor,
                        onOpenUrl = { url -> runCatching { uriHandler.openUri(url) } }
                    )
                }

                is MarkdownBlock.CodeFence -> {
                    CodeBlockRenderer(
                        code = block.code,
                        language = block.language,
                        isClosed = block.isClosed,
                        onCopied = onCodeCopied
                    )
                }

                is MarkdownBlock.Blockquote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), MaterialTheme.shapes.extraSmall)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(primaryColor)
                        )
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            block.lines.forEach { qLine ->
                                MarkdownInlineText(
                                    text = qLine,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontStyle = FontStyle.Italic
                                    ),
                                    linkColor = primaryColor,
                                    inlineCodeBg = codeBg,
                                    inlineCodeColor = codeColor,
                                    onOpenUrl = { url -> runCatching { uriHandler.openUri(url) } }
                                )
                            }
                        }
                    }
                }

                is MarkdownBlock.ListBlock -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        block.items.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = (item.indentLevel * 14).dp)
                            ) {
                                Text(
                                    text = item.marker,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (item.marker == "•") MaterialTheme.colorScheme.onSurfaceVariant else primaryColor
                                    ),
                                    modifier = Modifier.widthIn(min = 18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                MarkdownInlineText(
                                    text = item.text,
                                    style = MaterialTheme.typography.bodyMedium.copy(color = textColor),
                                    linkColor = primaryColor,
                                    inlineCodeBg = codeBg,
                                    inlineCodeColor = codeColor,
                                    onOpenUrl = { url -> runCatching { uriHandler.openUri(url) } },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                is MarkdownBlock.Table -> {
                    MarkdownTable(
                        headers = block.headers,
                        rows = block.rows,
                        textColor = textColor,
                        linkColor = primaryColor,
                        inlineCodeBg = codeBg,
                        inlineCodeColor = codeColor,
                        onOpenUrl = { url -> runCatching { uriHandler.openUri(url) } }
                    )
                }

                MarkdownBlock.Divider -> {
                    HorizontalDivider(color = atonColors.subtleBorder)
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun MarkdownInlineText(
    text: String,
    style: TextStyle,
    linkColor: Color,
    inlineCodeBg: Color,
    inlineCodeColor: Color = Color(0xFF64B5F6),
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val annotated = remember(text, linkColor, inlineCodeBg, inlineCodeColor) {
        buildAnnotatedMarkdownString(text, linkColor, inlineCodeBg, inlineCodeColor)
    }
    val hasLinks = remember(annotated) {
        annotated.getStringAnnotations(tag = LINK_TAG, start = 0, end = annotated.length).isNotEmpty()
    }
    if (hasLinks) {
        ClickableText(
            text = annotated,
            style = style,
            modifier = modifier,
            onClick = { offset ->
                val safeOffset = offset.coerceIn(0, annotated.length)
                annotated.getStringAnnotations(tag = LINK_TAG, start = safeOffset, end = safeOffset)
                    .firstOrNull()
                    ?.let { annotation ->
                        if (MarkdownParser.isSafeHttpUrl(annotation.item)) {
                            onOpenUrl(annotation.item)
                        }
                    }
            }
        )
    } else {
        SelectionContainer {
            Text(
                text = annotated,
                style = style,
                modifier = modifier
            )
        }
    }
}

@Composable
private fun MarkdownTable(
    headers: List<String>,
    rows: List<List<String>>,
    textColor: Color,
    linkColor: Color,
    inlineCodeBg: Color,
    inlineCodeColor: Color,
    onOpenUrl: (String) -> Unit
) {
    val atonColors = LocalAtonColors.current
    val columnCount = maxOf(headers.size, rows.maxOfOrNull { it.size } ?: 0)
    if (columnCount == 0) return

    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, atonColors.subtleBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            // Header row
            Row(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                for (c in 0 until columnCount) {
                    val cellText = headers.getOrNull(c).orEmpty()
                    Text(
                        text = buildAnnotatedMarkdownString(cellText, linkColor, inlineCodeBg, inlineCodeColor),
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = textColor,
                            fontWeight = FontWeight.SemiBold
                        ),
                        modifier = Modifier.widthIn(min = 84.dp, max = 220.dp)
                    )
                }
            }
            HorizontalDivider(color = atonColors.subtleBorder)
            rows.forEachIndexed { rIdx, row ->
                Row(
                    modifier = Modifier
                        .background(
                            if (rIdx % 2 == 1) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
                            else Color.Transparent
                        )
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    for (c in 0 until columnCount) {
                        val cellText = row.getOrNull(c).orEmpty()
                        MarkdownInlineText(
                            text = cellText,
                            style = MaterialTheme.typography.bodySmall.copy(color = textColor),
                            linkColor = linkColor,
                            inlineCodeBg = inlineCodeBg,
                            inlineCodeColor = inlineCodeColor,
                            onOpenUrl = onOpenUrl,
                            modifier = Modifier.widthIn(min = 84.dp, max = 220.dp)
                        )
                    }
                }
                if (rIdx < rows.lastIndex) {
                    HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.5f))
                }
            }
        }
    }
}

private fun buildAnnotatedMarkdownString(
    text: String,
    linkColor: Color,
    inlineCodeBg: Color,
    inlineCodeColor: Color = Color(0xFF64B5F6)
): AnnotatedString = buildAnnotatedString {
    val spans = runCatching { MarkdownParser.parseInline(text) }
        .getOrElse { listOf(InlineSpan.Text(text)) }
    spans.forEach { span ->
        when (span) {
            is InlineSpan.Text -> append(span.text)
            is InlineSpan.Bold -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                append(span.text)
                pop()
            }
            is InlineSpan.Italic -> {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                append(span.text)
                pop()
            }
            is InlineSpan.BoldItalic -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic))
                append(span.text)
                pop()
            }
            is InlineSpan.Strikethrough -> {
                pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                append(span.text)
                pop()
            }
            is InlineSpan.Code -> {
                pushStyle(
                    SpanStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        color = inlineCodeColor,
                        background = inlineCodeBg,
                        fontSize = 12.5.sp
                    )
                )
                append(" ${span.text} ")
                pop()
            }
            is InlineSpan.Link -> {
                pushStringAnnotation(tag = LINK_TAG, annotation = span.url)
                pushStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
                append(span.label)
                pop()
                pop()
            }
        }
    }
}
