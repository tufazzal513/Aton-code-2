package com.atoncode.app.feature.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.atoncode.app.AppContainer
import com.atoncode.app.core.database.SessionEntity
import com.atoncode.app.core.ui.components.AtonLogoImage
import com.atoncode.app.core.ui.components.PrimaryButton
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * S3 Chat tab — the app's chat-centric home (AntiGem-style start destination).
 *
 * The screen always renders the **most recently updated** session
 * ([SessionEntity.updatedAt]) inline, reusing the existing [SessionDetailScreen];
 * if the user has no sessions yet it shows an empty state whose "New chat"
 * button creates one immediately. Session history itself lives in the shell
 * drawer / [com.atoncode.app.feature.sessions.SessionsScreen].
 *
 * The back arrow in the inline chat opens the drawer, so the drawer stays
 * reachable without a separate re-usable top bar.
 */
@Composable
fun ChatHomeScreen(
    container: AppContainer,
    onOpenDrawer: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenModels: (String) -> Unit,
    onOpenProjectFiles: (String) -> Unit,
    onOpenProjectFileInEditor: (projectId: String, relativePath: String, lineNumber: Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val sessions by container.repository.sessions.collectAsStateWithLifecycle(
        initialValue = emptyList()
    )
    // `sessions` already arrives ordered by updatedAt DESC, but pick the max
    // explicitly so the rule survives any future reordering of the DAO.
    val latest = sessions.maxByOrNull { it.updatedAt }

    if (latest != null) {
        val latestId = latest.id
        val vm: SessionDetailViewModel = viewModel(
            key = "chat_home_$latestId",
            factory = SessionDetailViewModel.Factory(
                sessionId = latestId,
                repository = container.repository,
                preferencesRepository = container.preferencesRepository
            )
        )
        SessionDetailScreen(
            viewModel = vm,
            onBack = onOpenDrawer,
            onOpenProviders = onOpenSettings,
            onOpenModels = onOpenModels,
            onOpenSettings = onOpenSettings,
            onOpenProjectFiles = onOpenProjectFiles,
            onOpenProjectFileInEditor = onOpenProjectFileInEditor,
            backOpensDrawer = true,
            modifier = modifier
        )
    } else {
        ChatHomeEmptyState(
            container = container,
            onOpenDrawer = onOpenDrawer,
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatHomeEmptyState(
    container: AppContainer,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val themeTokens = LocalAtonTokens.current
    val scope = rememberCoroutineScope()
    var creating by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("chat_home_screen"),
        containerColor = themeTokens.surface.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = themeTokens.surface.background
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onOpenDrawer,
                        modifier = Modifier.testTag("chat_home_drawer_button")
                    ) {
                        Icon(Icons.Rounded.Menu, contentDescription = "Open navigation drawer")
                    }
                },
                title = {
                    // Design pack (screens_3 "New chat empty"): title + subtitle.
                    Column {
                        Text(
                            text = "New chat",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Choose a project",
                            style = MaterialTheme.typography.bodySmall,
                            color = themeTokens.text.secondary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        // Design pack (screens_3 "New chat empty"): centred logo + heading.
        // The primary action creates the session; its own empty screen then
        // shows the live suggestion pills for that new chat.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp)
                .testTag("chat_home_empty_state"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            AtonLogoImage(size = 72.dp)
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "What shall we build?",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = themeTokens.text.primary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Ask about your code, or open the drawer to browse chats " +
                    "and projects.",
                style = MaterialTheme.typography.bodyMedium,
                color = themeTokens.text.secondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(18.dp))
            PrimaryButton(
                text = if (creating) "Creating…" else "New chat",
                onClick = {
                    if (creating) return@PrimaryButton
                    creating = true
                    scope.launch {
                        // A brand-new session is created and it immediately becomes
                        // the latest session, so ChatHome renders it inline on the
                        // next recomposition; no explicit navigation is required.
                        createDefaultSession(container)
                        creating = false
                    }
                },
                testTag = "chat_home_empty_state_action",
                modifier = Modifier.widthIn(max = 280.dp).fillMaxWidth()
            )
        }
    }
}

/**
 * Mirrors [com.atoncode.app.feature.sessions.SessionsViewModel.startQuickSession]
 * for the "no project, just chat" case: resolve the default provider/model from
 * preferences, fall back to the first enabled provider, then persist the session.
 *
 * Returns the new session id so callers (e.g. the drawer's "New chat") can
 * navigate straight to it.
 */
internal suspend fun createDefaultSession(container: AppContainer): String {
    val prefs = container.preferencesRepository.preferencesFlow.first()
    val providers = container.repository.providers.first()
    val providerId = prefs.defaultProviderId.ifBlank {
        providers.firstOrNull { it.isEnabled }?.id ?: "anthropic"
    }
    val provider = providers.firstOrNull { it.id == providerId }
    val modelId = prefs.defaultModelId.ifBlank {
        provider?.customModelId?.ifBlank { provider.defaultModelId }.orEmpty()
    }
    val session = container.repository.createSession(
        title = "",
        project = null,
        providerId = providerId,
        modelId = modelId,
        agentMode = prefs.defaultAgentMode,
        preferredApiKeyId = null
    )
    return session.id
}
