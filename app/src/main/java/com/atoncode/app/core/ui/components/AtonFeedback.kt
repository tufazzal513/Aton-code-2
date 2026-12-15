package com.atoncode.app.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.ui.theme.AtonDimens
import com.atoncode.app.core.ui.theme.LocalAtonTokens

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    testTag: String = "empty_state"
) {
    val themeTokens = LocalAtonTokens.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(AtonDimens.xl)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = RoundedCornerShape(AtonDimens.radiusLg),
            color = themeTokens.surface.card,
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = themeTokens.accent.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(AtonDimens.lg))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = themeTokens.text.primary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(AtonDimens.sm))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = themeTokens.text.secondary,
            textAlign = TextAlign.Center
        )
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(modifier = Modifier.height(20.dp))
            PrimaryButton(
                text = actionLabel,
                onClick = onAction,
                testTag = "${testTag}_action"
            )
        }
    }
}

@Composable
fun LoadingIndicator(
    label: String = "Loading…",
    modifier: Modifier = Modifier
) {
    val themeTokens = LocalAtonTokens.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(AtonDimens.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(28.dp),
            strokeWidth = 2.5.dp,
            color = themeTokens.accent.primary
        )
        if (label.isNotBlank()) {
            Spacer(modifier = Modifier.height(AtonDimens.md))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = themeTokens.text.secondary
            )
        }
    }
}

@Composable
fun AtonCardSkeleton(
    modifier: Modifier = Modifier,
    lines: Int = 2
) {
    val themeTokens = LocalAtonTokens.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = themeTokens.surface.surface
    ) {
        Column(
            modifier = Modifier.padding(AtonDimens.lg),
            verticalArrangement = Arrangement.spacedBy(AtonDimens.sm)
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = themeTokens.surface.surfaceHigh,
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(16.dp)
            ) {}
            repeat(lines.coerceIn(1, 3)) { idx ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = themeTokens.surface.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth(if (idx == lines - 1) 0.72f else 0.92f)
                        .height(12.dp)
                ) {}
            }
        }
    }
}
