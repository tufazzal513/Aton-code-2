package com.atoncode.app.navigation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.OutlinedTextField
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

/**
 * S3 shell drawer. AntiGem-style: the primary navigation surface on phones.
 *
 * Layout follows the master-plan B1: New chat (top), an inline-searchable chat
 * history, then quick links (Terminal · Browser · Run · Settings). The drawer is
 * intentionally *not* a copy of any AntiGem file — it is a fresh Compose tree
 * built from this project's own tokens and components.
 */
@Composable
fun AtonAppDrawerContent(
    sessions: List<SessionEntity>,
    currentSessionId: String?,
    onNewChat: () -> Unit,
    onOpenAllChats: () -> Unit,
    onOpenSession: (String) -> Unit,
    onOpenProjects: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenRun: () -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit
) {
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

    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .width(300.dp)
            .testTag("app_drawer")
    ) {
        Column(modifier = Modifier.fillMaxHeight()) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                Text(
                    text = "AtonCode",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "mini Android Studio",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Button(
                onClick = { onNewChat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("drawer_new_chat")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("New chat")
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search chats") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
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
                items(filtered, key = { it.id }) { session ->
                    DrawerNavItem(
                        icon = Icons.Rounded.ChatBubble,
                        label = session.projectName?.takeIf { it.isNotBlank() } ?: session.title,
                        subtitle = session.title.takeIf { it.isNotBlank() && it != session.projectName },
                        selected = session.id == currentSessionId,
                        testTag = "drawer_chat_${session.id}",
                        onClick = {
                            onOpenSession(session.id)
                            onClose()
                        }
                    )
                }
                if (filtered.isEmpty()) {
                    item(key = "drawer_chats_empty") {
                        Text(
                            text = if (query.isBlank()) "No chats yet" else "No matching chats",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                        )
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

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                DrawerNavItem(
                    icon = Icons.Rounded.Folder,
                    label = "Projects",
                    testTag = "drawer_projects",
                    onClick = { onOpenProjects(); onClose() }
                )
                DrawerNavItem(
                    icon = Icons.Rounded.Terminal,
                    label = "Terminal",
                    testTag = "drawer_terminal",
                    onClick = { onOpenTerminal(); onClose() }
                )
                DrawerNavItem(
                    icon = Icons.Rounded.Public,
                    label = "Browser / Preview",
                    testTag = "drawer_browser",
                    onClick = { onOpenBrowser(); onClose() }
                )
                DrawerNavItem(
                    icon = Icons.Rounded.PlayArrow,
                    label = "Run",
                    testTag = "drawer_run",
                    onClick = { onOpenRun(); onClose() }
                )
                DrawerNavItem(
                    icon = Icons.Rounded.Settings,
                    label = "Settings",
                    testTag = "drawer_settings",
                    onClick = { onOpenSettings(); onClose() }
                )
            }
        }
    }
}

@Composable
private fun DrawerSectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

@Composable
private fun DrawerNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean = false,
    testTag: String,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
