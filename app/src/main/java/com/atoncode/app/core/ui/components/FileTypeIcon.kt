package com.atoncode.app.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atoncode.app.core.ui.theme.IdeColors
import com.atoncode.app.core.ui.theme.JetBrainsMonoFontFamily
import com.atoncode.app.domain.model.FileNode

private data class FileBadgeSpec(
    val label: String,
    val bgColor: Color,
    val textColor: Color = Color.White,
    val fontSizeSp: Float = 8.5f
)

@Composable
fun FileTypeIcon(
    fileNode: FileNode,
    isExpanded: Boolean = false,
    isIgnored: Boolean = false,
    size: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    FileTypeIcon(
        name = fileNode.name,
        extension = fileNode.extension,
        isDirectory = fileNode.isDirectory,
        isExpanded = isExpanded,
        isIgnored = isIgnored,
        size = size,
        modifier = modifier
    )
}

@Composable
fun FileTypeIcon(
    name: String,
    extension: String = name.substringAfterLast('.', ""),
    isDirectory: Boolean = false,
    isExpanded: Boolean = false,
    isIgnored: Boolean = false,
    size: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    if (isDirectory) {
        Icon(
            imageVector = if (isExpanded) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
            contentDescription = null,
            tint = if (isIgnored) ide.ignored else ide.folderIcon,
            modifier = modifier.size(size)
        )
        return
    }

    val ext = extension.trim().lowercase().removePrefix(".").ifEmpty {
        name.substringAfterLast('.', "").lowercase()
    }
    val spec = when (ext) {
        "html", "htm" -> FileBadgeSpec("5", Color(0xFFE34F26), Color.White, 9.5f)
        "css", "scss", "sass", "less" -> FileBadgeSpec("#", Color(0xFF264DE4), Color.White, 9.5f)
        "js", "mjs", "cjs", "jsx" -> FileBadgeSpec("JS", Color(0xFFF0DB4F), Color(0xFF1E1F22), 8f)
        "ts", "tsx" -> FileBadgeSpec("TS", Color(0xFF3178C6), Color.White, 8f)
        "json", "jsonc" -> FileBadgeSpec("{}", Color(0xFF5A5D64), Color(0xFFE5E7EB), 8f)
        "md", "markdown", "mdx" -> FileBadgeSpec("M↓", Color(0xFF525866), Color.White, 7.5f)
        "kt", "kts" -> FileBadgeSpec("K", Color(0xFF7F52FF), Color.White, 9.5f)
        "java" -> FileBadgeSpec("J", Color(0xFFEA580C), Color.White, 9.5f)
        "py", "pyw" -> FileBadgeSpec("Py", Color(0xFF3572A5), Color.White, 8f)
        "svg" -> FileBadgeSpec("S", Color(0xFFD97706), Color.White, 9.5f)
        "xml", "gradle" -> FileBadgeSpec("<>", Color(0xFFC2410C), Color.White, 7.5f)
        "yaml", "yml", "toml", "properties" -> FileBadgeSpec("Y", Color(0xFF0D9488), Color.White, 9f)
        "sh", "bash", "zsh" -> FileBadgeSpec("\$_", Color(0xFF16A34A), Color.White, 7.5f)
        "png", "jpg", "jpeg", "webp", "gif", "ico" -> FileBadgeSpec("IM", Color(0xFFDB2777), Color.White, 7.5f)
        "txt", "log", "env", "gitignore" -> FileBadgeSpec("T", Color(0xFF64748B), Color.White, 9f)
        else -> FileBadgeSpec(
            label = ext.take(2).uppercase().ifEmpty { "T" },
            bgColor = Color(0xFF5A5E66),
            textColor = Color.White,
            fontSizeSp = if (ext.length >= 2) 7.5f else 9f
        )
    }

    val effectiveBg = if (isIgnored) ide.ignored.copy(alpha = 0.35f) else spec.bgColor
    val effectiveFg = if (isIgnored) ide.ignored else spec.textColor

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(4.dp))
            .background(effectiveBg)
    ) {
        Text(
            text = spec.label,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = spec.fontSizeSp.sp,
            lineHeight = (spec.fontSizeSp + 1f).sp,
            color = effectiveFg,
            maxLines = 1,
            softWrap = false
        )
    }
}
