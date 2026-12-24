package com.atoncode.app.feature.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.agent.DiffEngine
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.IdeColors
import com.atoncode.app.core.ui.theme.IdeDimensions
import com.atoncode.app.core.ui.theme.IdeTypography
import com.atoncode.app.core.ui.components.UnifiedDiffBox

@Composable
fun CodeDiffDialog(
    title: String,
    filePath: String,
    beforeContent: String?,
    afterContent: String?,
    onDismiss: () -> Unit
) {
    val ide = IdeColors.current()
    val diff = remember(filePath, beforeContent, afterContent) {
        DiffEngine.generateDiff(
            filePath = filePath,
            beforeContent = beforeContent,
            afterContent = afterContent,
            operationType = when {
                beforeContent == null -> "CREATE"
                afterContent == null -> "DELETE"
                else -> "EDIT"
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(IdeDimensions.SheetCorner),
        containerColor = ide.popupBg,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = IdeTypography.toolbarTitle,
                    color = ide.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = filePath,
                    style = AtonMonoTypography.small,
                    color = ide.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                UnifiedDiffBox(diff = diff)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = ide.accentTextLight)
            }
        }
    )
}
