package com.atoncode.app.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.ui.theme.AtonThemeSeed
import com.atoncode.app.core.ui.theme.BuiltInThemes
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.app.core.ui.theme.ThemeManager

/** What the editor dialog is currently acting on. */
internal data class ThemeEditorTarget(
    val seed: AtonThemeSeed,
    /** true when saving should also make the theme active (new / duplicate). */
    val applyOnSave: Boolean
)

/**
 * Gallery of every theme (built-in + user-created). Tapping a card applies
 * the theme immediately; each card also offers duplicate / edit / delete.
 * Colours follow the 2026-12-25 guide through the token tree (cards on the
 * guide card colour, guide border, indigo accent) — no hard-coded colours.
 *
 * The heavy lifting lives in [ThemeManager]; this screen is a thin view over
 * [SettingsViewModel.themeState].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeGalleryScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val tokens = LocalAtonTokens.current
    val state by viewModel.themeState.collectAsStateWithLifecycle()
    // null when the editor dialog is closed; holds the seed being edited/duplicated otherwise.
    var editorTarget: ThemeEditorTarget? by remember { mutableStateOf(null) }

    val activeSeed = state.active

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = tokens.surface.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Themes",
                        color = tokens.text.primary
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("theme_gallery_back")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = tokens.text.primary
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            editorTarget = ThemeEditorTarget(
                                seed = activeSeed.copy(name = "My theme"),
                                applyOnSave = true
                            )
                        },
                        modifier = Modifier.testTag("theme_gallery_add")
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = "New theme",
                            tint = tokens.accent.accentText
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = tokens.surface.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("theme_gallery_screen"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "theme_gallery_intro") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Pick a theme to see it everywhere at once. Custom themes stay on this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.text.secondary
                    )
                    Text(
                        text = "Active: ${activeSeed.name}",
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.accent.accentText
                    )
                }
            }

            items(state.themes, key = { ThemeManager.seedId(it) }) { seed ->
                val id = ThemeManager.seedId(seed)
                ThemePreviewCard(
                    seed = seed,
                    selected = id == state.activeId,
                    isCustom = BuiltInThemes.byId(id) == null,
                    onClick = { viewModel.selectTheme(id) },
                    onDuplicate = {
                        editorTarget = ThemeEditorTarget(
                            seed = seed.copy(name = "${seed.name} copy"),
                            applyOnSave = true
                        )
                    },
                    onEdit = { editorTarget = ThemeEditorTarget(seed, applyOnSave = false) },
                    onDelete = { viewModel.deleteCustomTheme(id) }
                )
            }
        }
    }

    editorTarget?.let { target ->
        ThemeEditorDialog(
            initial = target.seed,
            isNew = target.applyOnSave,
            onSave = { seed ->
                if (target.applyOnSave) {
                    viewModel.applyCustomTheme(seed)
                } else {
                    viewModel.saveCustomTheme(seed)
                }
                editorTarget = null
            },
            onDismiss = { editorTarget = null }
        )
    }
}

@Composable
private fun ThemePreviewCard(
    seed: AtonThemeSeed,
    selected: Boolean,
    isCustom: Boolean,
    onClick: () -> Unit,
    onDuplicate: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAtonTokens.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("theme_card_${ThemeManager.seedId(seed)}"),
        shape = RoundedCornerShape(16.dp),
        color = tokens.surface.card,
        border = if (selected) {
            BorderStroke(2.dp, tokens.accent.primary)
        } else {
            BorderStroke(1.dp, tokens.line.border)
        }
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ThemeMiniPreview(seed)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = seed.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = tokens.text.primary
                    )
                    Text(
                        text = if (isCustom) "Custom" else "Built-in",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.text.secondary
                    )
                }
                if (selected) {
                    // Active is shown by icon + label, never by colour alone.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Active theme",
                            tint = tokens.accent.accentText,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Active",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.accent.accentText,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }
            }

            ThemeSwatchRow(seed)

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onDuplicate,
                    modifier = Modifier.testTag("theme_duplicate_${ThemeManager.seedId(seed)}")
                ) {
                    Icon(
                        Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = tokens.accent.accentText
                    )
                    Text(
                        "Duplicate",
                        modifier = Modifier.padding(start = 6.dp),
                        color = tokens.accent.accentText
                    )
                }
                if (isCustom) {
                    TextButton(
                        onClick = onEdit,
                        modifier = Modifier.testTag("theme_edit_${ThemeManager.seedId(seed)}")
                    ) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = tokens.accent.accentText
                        )
                        Text(
                            "Edit",
                            modifier = Modifier.padding(start = 6.dp),
                            color = tokens.accent.accentText
                        )
                    }
                    TextButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("theme_delete_${ThemeManager.seedId(seed)}")
                    ) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = "Delete theme",
                            tint = tokens.status.danger,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

/** A tiny mock of the app painted with the seed colours. */
@Composable
private fun ThemeMiniPreview(seed: AtonThemeSeed) {
    val bg = seed.backgroundColor
    val surface = seed.surfaceColor
    val primary = seed.fillPrimaryColor ?: seed.primaryColor
    val text = seed.textColor
    Box(
        modifier = Modifier
            .size(width = 64.dp, height = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(6.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(text)
            )
            Box(
                modifier = Modifier
                    .width(46.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(surface)
            )
            Box(
                modifier = Modifier
                    .width(24.dp)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(primary)
            )
        }
    }
}

@Composable
private fun ThemeSwatchRow(seed: AtonThemeSeed) {
    val swatches = listOf(
        seed.backgroundColor,
        seed.surfaceColor,
        seed.surfaceVariantColor,
        seed.primaryColor,
        seed.secondaryColor,
        seed.tertiaryColor,
        seed.successColor,
        seed.warningColor,
        seed.dangerColor,
        seed.infoColor
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        swatches.forEach { color ->
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}
