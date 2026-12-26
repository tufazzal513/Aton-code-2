package com.atoncode.app.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.database.SessionEntity
import com.atoncode.app.core.time.RelativeDayBucket
import com.atoncode.app.core.time.RelativeDayBuckets
import com.atoncode.app.core.ui.components.AtonLogoImage
import com.atoncode.app.core.ui.components.PrimaryButton
import com.atoncode.app.core.ui.theme.AtonDimens
import com.atoncode.app.core.ui.theme.LocalAtonTokens

/**
 * S3 shell drawer. AntiGem-style: the primary navigation surface on phones.
 *
 * Layout follows the master-plan B1: New chat (top), an inline-searchable chat
 * history, then quick links (Projects · Browser · Settings). The drawer is
 * intentionally *not* a copy of any AntiGem file — it is a fresh Compose tree
 * built from this project's own tokens and components.
 *
 * v2 STEP 4 part 4: every colour now comes from [LocalAtonTokens] and the chat
 * list is grouped by date (Today · Yesterday · Previous 7 days · Older). The
 * grouping itself lives in the pure, JVM-testable
 * [com.atoncode.app.core.time.RelativeDayBuckets] — never inline in this file.
 */
@Composable
fun AtonAppDrawerContent(
    sessions: List<SessionEntity>,
    currentSessionId: String?,
    onNewChat: () -> Unit,
    onOpenAllChats: () -> Unit,
    onOpenSession: (String) -> Unit,
    onOpenProjects: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(sessions, query) {
        val q = query.trim()
        if (q.isEmpty()) {
            sessions
        } else {
            sessions.filter { s ->
                s.title.contains(q, ignoreCase = true) ||
                    (s.projectName?.contains(q, ignoreCase = true) == true)
            }
        }
    }

    // Buckets are computed once per filtered result — never on every
    // recomposition. `sessions` already arrives ordered by updatedAt DESC from
    // the DAO, so the input order inside each bucket is newest first.
    val groups = remember(filtered) {
        RelativeDayBuckets.group(
            items = filtered,
            now = System.currentTimeMillis(),
            updatedAtOf = { it.updatedAt }
        )
    }

    // Design pack (screens_1 "Side menu"): sheet with a 24 dp end radius,
    // logo + name, pill search, chats grouped by date, current chat marked by
    // an accent bar + bold title, quick links at the bottom.
    ModalDrawerSheet(
        drawerContainerColor = themeTokens.surface.surface,
        drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
        modifier = Modifier
            .width(300.dp)
            .testTag("app_drawer")
    ) {
        Column(modifier = Modifier.fillMaxHeight()) {
            Row(
                modifier = Modifier.padding(horizontal = AtonDimens.lg, vertical = AtonDimens.lg),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AtonLogoImage(size = 36.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "AtonCode",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = themeTokens.text.primary
                    )
                    Text(
                        text = "Code with AI",
                        style = MaterialTheme.typography.labelSmall,
                        color = themeTokens.text.secondary
                    )
                }
            }

            // Guide (UI_UPDATE_PROMPT.md section B): a filled primary button is
            // #4F46E5 with white text in BOTH themes, so the drawer uses the
            // shared PrimaryButton (tokens.fill) instead of a plain Material
            // Button, whose dark-theme container is the light accent tint.
            PrimaryButton(
                text = "New chat",
                onClick = { onNewChat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AtonDimens.lg),
                testTag = "drawer_new_chat",
                leadingIcon = {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            )

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search chats") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = themeTokens.text.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                },
                singleLine = true,
                // Design pack: search is a full pill.
                shape = RoundedCornerShape(AtonDimens.radiusPill),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = themeTokens.text.primary,
                    unfocusedTextColor = themeTokens.text.primary,
                    focusedContainerColor = themeTokens.surface.card,
                    unfocusedContainerColor = themeTokens.surface.card,
                    cursorColor = themeTokens.accent.primary,
                    focusedBorderColor = themeTokens.accent.primary,
                    unfocusedBorderColor = themeTokens.line.border,
                    focusedPlaceholderColor = themeTokens.text.secondary,
                    unfocusedPlaceholderColor = themeTokens.text.secondary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AtonDimens.lg)
                    .testTag("drawer_chat_search")
            )

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                item(key = "drawer_chats_label") {
                    DrawerSectionLabel("Chats")
                }

                if (filtered.isEmpty()) {
                    item(key = "drawer_chats_empty") {
                        Text(
                            text = if (query.isBlank()) "No chats yet" else "No matching chats",
                            style = MaterialTheme.typography.bodySmall,
                            color = themeTokens.text.secondary,
                            modifier = Modifier.padding(
                                horizontal = AtonDimens.md,
                                vertical = AtonDimens.md
                            )
                        )
                    }
                } else {
                    // Empty buckets never emit a header; active search keeps the
                    // exact same grouping, just over the filtered result.
                    groups.forEach { group ->
                        item(key = group.bucket.drawerHeaderKey()) {
                            DrawerSectionLabel(group.bucket.drawerLabel())
                        }
                        items(group.items, key = { it.id }) { session ->
                            // Design pack: chat rows are text-only (title + small
                            // project subtitle); the current chat gets an accent
                            // bar and a bold title.
                            DrawerNavItem(
                                icon = null,
                                label = session.title,
                                subtitle = session.projectName?.takeIf { it.isNotBlank() },
                                selected = session.id == currentSessionId,
                                testTag = "drawer_chat_${session.id}",
                                onClick = {
                                    onOpenSession(session.id)
                                    onClose()
                                }
                            )
                        }
                    }
                }

                item(key = "drawer_all_chats") {
                    DrawerNavItem(
                        icon = Icons.Rounded.History,
                        label = "All chats",
                        selected = false,
                        testTag = "drawer_all_chats",
                        onClick = {
                            onOpenAllChats()
                            onClose()
                        }
                    )
                }
            }

            HorizontalDivider(color = themeTokens.line.border)

            // Design pack: quick links are plain text rows at the bottom.
            Column(modifier = Modifier.padding(vertical = AtonDimens.sm)) {
                DrawerTextLink(
                    label = "Projects",
                    testTag = "drawer_projects",
                    onClick = { onOpenProjects(); onClose() }
                )
                DrawerTextLink(
                    label = "Browser / Preview",
                    testTag = "drawer_browser",
                    onClick = { onOpenBrowser(); onClose() }
                )
                DrawerTextLink(
                    label = "Settings",
                    testTag = "drawer_settings",
                    onClick = { onOpenSettings(); onClose() }
                )
            }
        }
    }
}

/** Localised-enough header text for a bucket (English UI; no resource churn). */
private fun RelativeDayBucket.drawerLabel(): String = when (this) {
    RelativeDayBucket.TODAY -> "Today"
    RelativeDayBucket.YESTERDAY -> "Yesterday"
    RelativeDayBucket.PREVIOUS_7_DAYS -> "Previous 7 days"
    RelativeDayBucket.OLDER -> "Older"
}

/** Stable LazyColumn content key per bucket. */
private fun RelativeDayBucket.drawerHeaderKey(): String = when (this) {
    RelativeDayBucket.TODAY -> "header_today"
    RelativeDayBucket.YESTERDAY -> "header_yesterday"
    RelativeDayBucket.PREVIOUS_7_DAYS -> "header_7d"
    RelativeDayBucket.OLDER -> "header_older"
}

@Composable
private fun DrawerSectionLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = LocalAtonTokens.current.text.secondary,
        modifier = modifier.padding(horizontal = AtonDimens.md, vertical = AtonDimens.sm)
    )
}

@Composable
private fun DrawerTextLink(
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = AtonDimens.lg, vertical = AtonDimens.sm)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = themeTokens.text.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DrawerNavItem(
    icon: ImageVector? = null,
    label: String,
    selected: Boolean = false,
    testTag: String,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    val containerColor = if (selected) {
        themeTokens.accent.primaryContainer
    } else {
        themeTokens.surface.surface
    }
    val iconTint = if (selected) themeTokens.accent.primary else themeTokens.text.secondary

    Surface(
        shape = RoundedCornerShape(AtonDimens.radiusMd),
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AtonDimens.radiusMd))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = AtonDimens.md, vertical = AtonDimens.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AtonDimens.md)
        ) {
            // The current chat is marked by a shape (accent bar) *and* a bolder
            // title, so the selected state is never carried by colour alone.
            if (selected) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(AtonDimens.radiusPill))
                        .background(themeTokens.accent.primary)
                )
            }
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = iconTint
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = themeTokens.text.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = themeTokens.text.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
