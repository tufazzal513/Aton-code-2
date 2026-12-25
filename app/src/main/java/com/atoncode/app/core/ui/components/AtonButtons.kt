package com.atoncode.app.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.atoncode.agent.R
import com.atoncode.app.core.ui.theme.LocalAtonTokens

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    testTag: String = "primary_button",
    leadingIcon: (@Composable RowScope.() -> Unit)? = null
) {
    // Guide (UI_UPDATE_PROMPT.md section B): a filled primary button is
    // #4F46E5 with white text in BOTH themes. Material `primary` carries the
    // text-safe accent (dark #818CF8), so filled buttons read tokens.fill.
    val fill = LocalAtonTokens.current.fill
    Button(
        onClick = onClick,
        enabled = enabled && !isLoading,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTag),
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(
            containerColor = fill.primary,
            contentColor = fill.onPrimary,
            disabledContainerColor = fill.primary.copy(alpha = 0.35f),
            disabledContentColor = fill.onPrimary.copy(alpha = 0.6f)
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = fill.onPrimary
            )
            Spacer(modifier = Modifier.width(8.dp))
        } else if (leadingIcon != null) {
            leadingIcon()
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    testTag: String = "secondary_button",
    leadingIcon: (@Composable RowScope.() -> Unit)? = null
) {
    val themeTokens = LocalAtonTokens.current
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTag),
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = themeTokens.surface.surfaceHigh,
            contentColor = themeTokens.text.primary,
            disabledContainerColor = themeTokens.surface.surfaceVariant.copy(alpha = 0.5f),
            disabledContentColor = themeTokens.text.secondary.copy(alpha = 0.6f)
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        if (leadingIcon != null) {
            leadingIcon()
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun AtonLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    val themeTokens = LocalAtonTokens.current
    val primary = themeTokens.accent.primary
    val accent = themeTokens.accent.secondary
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeWidth = w * 0.095f
        val gradient = Brush.linearGradient(
            colors = listOf(primary, accent),
            start = Offset(0f, 0f),
            end = Offset(w, h)
        )

        // Left bracket {
        val leftPath = Path().apply {
            moveTo(w * 0.34f, h * 0.16f)
            lineTo(w * 0.20f, h * 0.16f)
            lineTo(w * 0.20f, h * 0.43f)
            lineTo(w * 0.10f, h * 0.50f)
            lineTo(w * 0.20f, h * 0.57f)
            lineTo(w * 0.20f, h * 0.84f)
            lineTo(w * 0.34f, h * 0.84f)
        }
        drawPath(
            path = leftPath,
            brush = gradient,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Right bracket }
        val rightPath = Path().apply {
            moveTo(w * 0.66f, h * 0.16f)
            lineTo(w * 0.80f, h * 0.16f)
            lineTo(w * 0.80f, h * 0.43f)
            lineTo(w * 0.90f, h * 0.50f)
            lineTo(w * 0.80f, h * 0.57f)
            lineTo(w * 0.80f, h * 0.84f)
            lineTo(w * 0.66f, h * 0.84f)
        }
        drawPath(
            path = rightPath,
            brush = gradient,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Center neural bolt
        val boltPath = Path().apply {
            moveTo(w * 0.55f, h * 0.22f)
            lineTo(w * 0.38f, h * 0.53f)
            lineTo(w * 0.52f, h * 0.53f)
            lineTo(w * 0.45f, h * 0.78f)
            lineTo(w * 0.63f, h * 0.47f)
            lineTo(w * 0.49f, h * 0.47f)
            close()
        }
        drawPath(
            path = boltPath,
            color = accent
        )
    }
}

@Composable
fun AtonLogoBadge(
    modifier: Modifier = Modifier,
    size: Dp = 96.dp
) {
    val themeTokens = LocalAtonTokens.current
    val primary = themeTokens.accent.primary
    val accent = themeTokens.accent.secondary
    val bgColor = themeTokens.surface.background
    Box(
        modifier = modifier
            .size(size)
            .background(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.24f),
                        bgColor
                    )
                ),
                shape = CircleShape
            )
            .border(
                border = BorderStroke(2.dp, Brush.linearGradient(listOf(primary, accent))),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        AtonLogoMark(size = size * 0.54f)
    }
}

/**
 * Renders the real AtonCode logo bitmap (STEP 4 · 4-LOGO-b rules).
 *
 *  - Aspect ratio is preserved through [ContentScale.Fit].
 *  - The drawable is **never** tinted or colour-filtered.
 *  - The silver master (`aton_logo_transparent`) only reads on dark surfaces, so
 *    light surfaces switch to the opaque tile variant. Light/dark is read from
 *    [LocalAtonTokens] because these call sites live on plain surfaces, not inside
 *    a Material `Surface` that could expose `contentColor`.
 */
@Composable
fun AtonLogoImage(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp
) {
    val isDark = LocalAtonTokens.current.isDark
    Image(
        painter = painterResource(
            if (isDark) R.drawable.aton_logo_transparent else R.drawable.aton_logo_tile
        ),
        contentDescription = "AtonCode logo",
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size)
    )
}


