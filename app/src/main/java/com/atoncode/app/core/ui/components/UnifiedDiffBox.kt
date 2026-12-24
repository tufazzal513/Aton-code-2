package com.atoncode.app.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.agent.FileDiffSummary
import com.atoncode.app.core.ui.theme.AtonLegibleMonoFontFamily
import com.atoncode.app.core.ui.theme.LocalAtonTokens

/**
 * Shared unified-diff preview box. Lives in `core/ui/components` so both
 * `feature/chat` (tool approval dialog) and `feature/editor` (code diff
 * dialog) can render diffs without importing each other.
 */
@Composable
fun UnifiedDiffBox(
    diff: FileDiffSummary,
    modifier: Modifier = Modifier
) {
    val themeTokens = LocalAtonTokens.current
    val annotated = buildAnnotatedString {
        diff.unifiedDiff.lines().take(120).forEach { line ->
            val color: Color = when {
                line.startsWith("+") && !line.startsWith("+++") -> themeTokens.status.success
                line.startsWith("-") && !line.startsWith("---") -> MaterialTheme.colorScheme.error
                line.startsWith("@@") -> themeTokens.status.plan
                else -> Color.Unspecified
            }
            if (color != Color.Unspecified) {
                withStyle(SpanStyle(color = color)) { append(line) }
            } else {
                append(line)
            }
            append("\n")
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = themeTokens.code.background,
        border = BorderStroke(1.dp, themeTokens.line.border)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = diff.operationType,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "+${diff.addedLines}  -${diff.removedLines}  ~${diff.modifiedLines}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.size(4.dp))
            Text(
                text = annotated,
                fontFamily = AtonLegibleMonoFontFamily,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            )
        }
    }
}
