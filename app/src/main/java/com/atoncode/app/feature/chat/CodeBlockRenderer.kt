package com.atoncode.app.feature.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.WrapText
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.app.feature.editor.CodeLanguage
import com.atoncode.app.feature.editor.SyntaxHighlighter
import com.atoncode.app.feature.editor.SyntaxThemePalette
import kotlinx.coroutines.delay

@Composable
fun CodeBlockRenderer(
    code: String,
    language: String,
    isClosed: Boolean = true,
    onCopied: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val themeTokens = LocalAtonTokens.current
    var copied by remember { mutableStateOf(false) }
    var wrapLines by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    val resolvedLanguage = remember(language) { resolveCodeLanguage(language) }
    // L3 chat: syntax colours come from the active guide tokens (keyword #F43F5E,
    // function #38BDF8, string #34D399, number/type #F59E0B, annotation #F472B6).
    val palette = remember(themeTokens) { SyntaxThemePalette.fromTokens(themeTokens.syntax) }
    val highlighted = remember(code, resolvedLanguage, palette) {
        SyntaxHighlighter.highlight(
            code = code,
            language = resolvedLanguage,
            palette = palette
        )
    }

    val headerLabel = language.trim().ifBlank { resolvedLanguage.label }.lowercase()

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("markdown_code_block"),
        shape = RoundedCornerShape(12.dp),
        color = themeTokens.code.background,
        border = BorderStroke(1.dp, themeTokens.line.border)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(themeTokens.code.inlineBackground)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Code,
                        contentDescription = null,
                        tint = themeTokens.syntax.function,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = headerLabel,
                        style = com.atoncode.app.core.ui.theme.AtonMonoTypography.small,
                        color = themeTokens.syntax.comment
                    )
                    if (!isClosed) {
                        Text(
                            text = "· streaming",
                            style = MaterialTheme.typography.labelSmall,
                            color = themeTokens.syntax.function
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { wrapLines = !wrapLines },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WrapText,
                            contentDescription = if (wrapLines) "Disable line wrap" else "Wrap long lines",
                            tint = if (wrapLines) themeTokens.syntax.function else themeTokens.syntax.comment,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(2.dp))
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(code))
                            copied = true
                            onCopied?.invoke("Code block copied to clipboard")
                        },
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("copy_code_block_button")
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = "Copy code",
                            tint = if (copied) themeTokens.status.success else themeTokens.syntax.comment,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            val textModifier = if (wrapLines) {
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            } else {
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            }

            SelectionContainer {
                Text(
                    text = highlighted,
                    style = com.atoncode.app.core.ui.theme.AtonMonoTypography.medium,
                    color = themeTokens.code.onBackground,
                    softWrap = wrapLines,
                    modifier = textModifier
                )
            }
        }
    }
}

fun resolveCodeLanguage(fenceLabel: String): CodeLanguage {
    val clean = fenceLabel.trim().lowercase().substringBefore(" ")
    return when (clean) {
        "kotlin", "kt", "kts" -> CodeLanguage.KOTLIN
        "java" -> CodeLanguage.JAVA
        "python", "py" -> CodeLanguage.PYTHON
        "javascript", "js", "jsx", "mjs" -> CodeLanguage.JAVASCRIPT
        "typescript", "ts", "tsx" -> CodeLanguage.TYPESCRIPT
        "html", "htm" -> CodeLanguage.HTML
        "css", "scss" -> CodeLanguage.CSS
        "json", "jsonc" -> CodeLanguage.JSON
        "xml", "svg" -> CodeLanguage.XML
        "php" -> CodeLanguage.PHP
        "go", "golang" -> CodeLanguage.GO
        "rust", "rs" -> CodeLanguage.RUST
        "c" -> CodeLanguage.C
        "cpp", "c++", "cc", "cxx" -> CodeLanguage.CPP
        "sql" -> CodeLanguage.SQL
        "yaml", "yml" -> CodeLanguage.YAML
        "md", "markdown" -> CodeLanguage.MARKDOWN
        else -> CodeLanguage.fromExtension(clean)
    }
}
