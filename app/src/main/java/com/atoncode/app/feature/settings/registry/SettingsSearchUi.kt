package com.atoncode.app.feature.settings.registry

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.ui.components.AtonTileTint
import com.atoncode.app.core.ui.components.TintedIconTile
import com.atoncode.app.core.ui.theme.AtonDimens
import com.atoncode.app.core.ui.theme.LocalAtonTokens

/**
 * Building blocks for the Step 4 settings home.
 *
 * Deliberately dumb: they render what the registry gives them and report taps
 * upwards. No ViewModel, no navigation, no preference writes — so E2 can land
 * without touching any existing screen.
 */

/** Section accent colour, one per area, so cards are distinguishable at a glance. */
fun SettingsSection.tileTint(): AtonTileTint = when (this) {
    SettingsSection.GENERAL -> AtonTileTint.BLUE
    SettingsSection.AI -> AtonTileTint.PURPLE
    SettingsSection.DEVELOP -> AtonTileTint.GREEN
    SettingsSection.DATA -> AtonTileTint.AMBER
    SettingsSection.SYSTEM -> AtonTileTint.NEUTRAL
}

/**
 * Search box. Same test tags as before Step 4 (`settings_search_input`,
 * `settings_search_clear`) so existing manual tests keep working.
 */
@Composable
fun SettingsSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search settings"
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = LocalAtonTokens.current.text.secondary
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.testTag("settings_search_clear")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search"
                    )
                }
            }
        },
        singleLine = true,
        // Design pack: search is a full pill on card fill.
        shape = RoundedCornerShape(AtonDimens.radiusPill),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = LocalAtonTokens.current.surface.card,
            unfocusedContainerColor = LocalAtonTokens.current.surface.card,
            focusedBorderColor = LocalAtonTokens.current.accent.accentText,
            unfocusedBorderColor = LocalAtonTokens.current.line.border
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_search_input")
    )
}

/**
 * One of the five section cards on the home screen.
 *
 * Shows the section icon, title, how many settings it holds and the summary.
 * The status strip reuses this component so its taps still land somewhere.
 */
@Composable
fun SettingsSectionCard(
    section: SettingsSection,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitleOverride: String? = null
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = LocalAtonTokens.current.surface.surface,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TintedIconTile(
                icon = SettingsEntryIcons.icon(section.iconKey),
                tint = section.tileTint(),
                size = 40.dp,
                iconSize = 21.dp
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = section.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = LocalAtonTokens.current.text.primary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitleOverride ?: section.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalAtonTokens.current.text.secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (count == 1) "1 setting" else "$count settings",
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalAtonTokens.current.accent.accentText
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = LocalAtonTokens.current.text.secondary
            )
        }
    }
}

/**
 * One search hit: setting icon, title, summary and the owning section name as a
 * hint of where the user is about to land.
 */
@Composable
fun SettingsResultRow(
    entry: SettingEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showSectionChip: Boolean = true
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = LocalAtonTokens.current.surface.surface,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("settings_result_${entry.id}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TintedIconTile(
                icon = SettingsEntryIcons.icon(entry.iconKey),
                tint = entry.section.tileTint(),
                size = 32.dp,
                iconSize = 17.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = LocalAtonTokens.current.text.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = entry.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalAtonTokens.current.text.secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (showSectionChip) {
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .background(
                            color = LocalAtonTokens.current.surface.surfaceHigh,
                            shape = RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = entry.section.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalAtonTokens.current.text.secondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** Plain group heading used above a run of search results. */
@Composable
fun SettingsResultsHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = LocalAtonTokens.current.text.secondary,
        modifier = modifier.padding(start = 4.dp, top = 4.dp, bottom = 2.dp)
    )
}

/** Empty state for a query that matches nothing. Keeps the old test tag. */
@Composable
fun SettingsNoResults(query: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp)
            .testTag("settings_search_empty"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = LocalAtonTokens.current.text.secondary
        )
        Text(
            text = "No setting matches \u201C$query\u201D",
            style = MaterialTheme.typography.bodyMedium,
            color = LocalAtonTokens.current.text.secondary
        )
    }
}
