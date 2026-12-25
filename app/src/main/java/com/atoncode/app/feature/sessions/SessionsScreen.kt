package com.atoncode.app.feature.sessions

import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.background.readBackgroundPermissionStatus
import com.atoncode.app.core.database.SessionEntity
import com.atoncode.app.core.ui.components.EmptyState
import com.atoncode.app.core.ui.components.SectionLabel
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.agent.R

private fun launchStorageSettings(context: Context, primary: Intent, fallback: Intent) {
    runCatching { context.startActivity(primary) }
        .onFailure { runCatching { context.startActivity(fallback) } }
}

private sealed interface SessionFilter {
    data object All : SessionFilter
    data object Running : SessionFilter
    data class Project(val name: String) : SessionFilter
}

@Composable
fun SessionsScreen(
    viewModel: SessionsViewModel,
    onOpenSession: (String) -> Unit,
    onOpenProviders: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDrawer: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val themeTokens = LocalAtonTokens.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showNewSessionDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<SessionEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<SessionEntity?>(null) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var activeFilter by remember { mutableStateOf<SessionFilter>(SessionFilter.All) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshWorkspaceStorageStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.storageStatusMessage) {
        val msg = uiState.storageStatusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStorageStatusMessage()
    }

    LaunchedEffect(uiState.searchQuery) {
        if (uiState.searchQuery.isNotBlank()) {
            showSearchBar = true
        }
    }

    val initialAllPermissionsGranted = remember(uiState.prefsLoaded) {
        if (uiState.prefsLoaded) readBackgroundPermissionStatus(context).allDetectableGranted else false
    }
    val storageStatus = uiState.storageStatus
    val showStorageOnboardingCard =
        uiState.prefsLoaded &&
            storageStatus.isLimitedStorageMode &&
            !uiState.preferences.storageOnboardingDismissed

    val showLegacyMigrationCard =
        uiState.prefsLoaded &&
            storageStatus.hasAllFilesAccess &&
            storageStatus.legacyFolderExists &&
            !uiState.preferences.legacyMigrationDismissed

    val showBackgroundWorkDialog =
        uiState.prefsLoaded &&
            !showStorageOnboardingCard &&
            !uiState.preferences.backgroundOnboardingDismissed &&
            !initialAllPermissionsGranted

    val projectFilterNames = remember(uiState.sessions) {
        uiState.sessions
            .mapNotNull { it.projectName?.trim()?.takeIf { name -> name.isNotBlank() } }
            .distinct()
    }

    val displayedSessions = remember(uiState.sessions, uiState.runningSessionIds, activeFilter) {
        when (val filter = activeFilter) {
            SessionFilter.All -> uiState.sessions
            SessionFilter.Running -> uiState.sessions.filter { it.id in uiState.runningSessionIds }
            is SessionFilter.Project -> uiState.sessions.filter {
                it.projectName?.trim()?.equals(filter.name, ignoreCase = true) == true
            }
        }
    }

    val todaySessions = remember(displayedSessions) {
        displayedSessions.filter { DateUtils.isToday(it.updatedAt) }
    }
    val earlierSessions = remember(displayedSessions) {
        displayedSessions.filterNot { DateUtils.isToday(it.updatedAt) }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = themeTokens.surface.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showNewSessionDialog = true },
                containerColor = themeTokens.accent.primary,
                contentColor = themeTokens.accent.onPrimary,
                shape = RoundedCornerShape(16.dp),
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = 2.dp,
                    pressedElevation = 4.dp
                ),
                modifier = Modifier.testTag("new_session_fab"),
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = {
                    Text(
                        text = stringResource(R.string.sessions_new_fab),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            // Header row: Large 28sp Bold title on left, Search & Overflow on right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (onOpenDrawer != null) {
                            IconButton(
                                onClick = onOpenDrawer,
                                modifier = Modifier
                                    .size(40.dp)
                                    .testTag("sessions_drawer_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Menu,
                                    contentDescription = "Open navigation drawer",
                                    tint = themeTokens.text.primary
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.sessions_title),
                            style = MaterialTheme.typography.headlineLarge,
                            color = themeTokens.text.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .testTag("sessions_live_status_chip")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(themeTokens.status.success)
                        )
                        Text(
                            text = "live · ${uiState.deviceLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = themeTokens.text.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            if (showSearchBar && uiState.searchQuery.isNotBlank()) {
                                viewModel.updateSearchQuery("")
                            }
                            showSearchBar = !showSearchBar
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("sessions_search_toggle_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search sessions",
                            tint = if (showSearchBar) themeTokens.accent.primary else themeTokens.text.secondary
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("sessions_more_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "More options",
                                tint = themeTokens.text.secondary
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Refresh sessions") },
                                leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.refresh()
                                },
                                modifier = Modifier.testTag("sessions_refresh_button")
                            )
                            DropdownMenuItem(
                                text = { Text("Settings") },
                                leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenSettings()
                                },
                                modifier = Modifier.testTag("sessions_settings_button")
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Clear history",
                                        color = themeTokens.status.danger
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = null,
                                        tint = themeTokens.status.danger
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    showClearHistoryDialog = true
                                },
                                modifier = Modifier.testTag("sessions_clear_history_menu_item")
                            )
                        }
                    }
                }
            }

            if (uiState.isRefreshing) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = themeTokens.accent.primary,
                    trackColor = Color.Transparent
                )
            }

            AnimatedVisibility(visible = showSearchBar) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = viewModel::updateSearchQuery,
                    placeholder = {
                        Text(
                            text = "Search sessions, projects, or models…",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = themeTokens.text.secondary
                        )
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                if (uiState.searchQuery.isNotEmpty()) {
                                    viewModel.updateSearchQuery("")
                                } else {
                                    showSearchBar = false
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search"
                            )
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = themeTokens.surface.card,
                        unfocusedContainerColor = themeTokens.surface.card,
                        focusedBorderColor = themeTokens.accent.primary,
                        unfocusedBorderColor = themeTokens.line.outline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 8.dp)
                        .testTag("sessions_search_input")
                )
            }

            // Filter chips row: All, Running · N, <project names>
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "filter_all") {
                    SessionFilterChip(
                        label = "All",
                        selected = activeFilter is SessionFilter.All,
                        onClick = { activeFilter = SessionFilter.All },
                        testTag = "sessions_filter_all"
                    )
                }
                item(key = "filter_running") {
                    val runningCount = uiState.runningSessionIds.size
                    val runningLabel = if (runningCount > 0) "Running · $runningCount" else "Running"
                    SessionFilterChip(
                        label = runningLabel,
                        selected = activeFilter is SessionFilter.Running,
                        showActiveDot = runningCount > 0,
                        onClick = {
                            activeFilter = if (activeFilter is SessionFilter.Running) {
                                SessionFilter.All
                            } else {
                                SessionFilter.Running
                            }
                        },
                        testTag = "sessions_filter_running"
                    )
                }
                items(projectFilterNames, key = { "filter_project_$it" }) { projectName ->
                    val selected = (activeFilter as? SessionFilter.Project)?.name == projectName
                    SessionFilterChip(
                        label = projectName,
                        selected = selected,
                        onClick = {
                            activeFilter = if (selected) SessionFilter.All else SessionFilter.Project(projectName)
                        },
                        testTag = "sessions_filter_project_$projectName"
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (storageStatus.workspaceCreationError != null) {
                    item(key = "workspace_error_banner") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = themeTokens.status.dangerContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sessions_workspace_error_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = themeTokens.status.onDangerContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Workspace folder error",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = themeTokens.status.onDangerContainer
                                    )
                                    Text(
                                        text = storageStatus.workspaceCreationError,
                                        style = AtonMonoTypography.small,
                                        color = themeTokens.status.onDangerContainer
                                    )
                                }
                            }
                        }
                    }
                }

                if (uiState.prefsLoaded && storageStatus.isLimitedStorageMode) {
                    item(key = "storage_mode_banner") {
                        if (showStorageOnboardingCard) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = themeTokens.surface.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("sessions_storage_onboarding_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FolderOpen,
                                            contentDescription = null,
                                            tint = themeTokens.accent.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = "Allow all files access",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = themeTokens.text.primary
                                        )
                                    }
                                    Text(
                                        text = "Store projects directly in /storage/emulated/0/AtonCodeProjects and import any project folder or ZIP on your device. Currently in Limited storage mode.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = themeTokens.text.secondary
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                launchStorageSettings(
                                                    context,
                                                    viewModel.allFilesAccessIntent(),
                                                    viewModel.allFilesAccessFallbackIntent()
                                                )
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = themeTokens.fill.primary,
                                                contentColor = themeTokens.fill.onPrimary
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.testTag("sessions_allow_all_files_btn")
                                        ) {
                                            Text("Allow all files access")
                                        }
                                        FilledTonalButton(
                                            onClick = viewModel::dismissStorageOnboarding,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.testTag("sessions_dismiss_storage_onboarding_btn")
                                        ) {
                                            Text("Later")
                                        }
                                    }
                                }
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = themeTokens.status.warningContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("sessions_limited_storage_banner")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = themeTokens.status.warning,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Limited storage mode",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = themeTokens.text.primary
                                        )
                                        Text(
                                            text = "Using ${storageStatus.workspaceRootPath}. Grant access to read external folders.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = themeTokens.text.secondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            launchStorageSettings(
                                                context,
                                                viewModel.allFilesAccessIntent(),
                                                viewModel.allFilesAccessFallbackIntent()
                                            )
                                        },
                                        modifier = Modifier.testTag("sessions_limited_grant_btn")
                                    ) {
                                        Text("Grant access", color = themeTokens.status.warning)
                                    }
                                }
                            }
                        }
                    }
                }

                if (showLegacyMigrationCard) {
                    item(key = "legacy_migration_banner") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = themeTokens.surface.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sessions_legacy_migration_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DriveFileMove,
                                        contentDescription = null,
                                        tint = themeTokens.accent.primary
                                    )
                                    Text(
                                        text = "Move my existing projects",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                val foundNames = storageStatus.legacyProjectNames.take(3).joinToString(", ")
                                Text(
                                    text = if (foundNames.isNotBlank()) {
                                        "Found existing projects in ${storageStatus.legacyFolderPath} ($foundNames). Copy them safely into AtonCodeProjects?"
                                    } else {
                                        "Found an older ${storageStatus.legacyFolderPath} folder. Copy its contents safely into AtonCodeProjects?"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = themeTokens.text.secondary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        enabled = !uiState.isMigratingLegacy,
                                        onClick = { viewModel.migrateLegacyProjects(deleteOriginals = false) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = themeTokens.fill.primary,
                                            contentColor = themeTokens.fill.onPrimary
                                        ),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.testTag("sessions_move_legacy_btn")
                                    ) {
                                        Text(if (uiState.isMigratingLegacy) "Moving…" else "Move my existing projects")
                                    }
                                    TextButton(
                                        enabled = !uiState.isMigratingLegacy,
                                        onClick = viewModel::dismissLegacyMigration
                                    ) {
                                        Text("Skip")
                                    }
                                }
                            }
                        }
                    }
                }

                if (!uiState.hasAnyProviderKey) {
                    item(key = "add_key_banner") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = themeTokens.status.infoContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(onClick = onOpenProviders)
                                .testTag("sessions_add_key_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = themeTokens.status.onInfoContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.sessions_add_key_banner_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = themeTokens.status.onInfoContainer
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = stringResource(R.string.sessions_add_key_banner_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = themeTokens.status.onInfoContainer.copy(alpha = 0.85f)
                                    )
                                }
                            }
                        }
                    }
                }

                if (displayedSessions.isEmpty()) {
                    item(key = "sessions_empty_state") {
                        val isFiltered = uiState.searchQuery.isNotBlank() || activeFilter !is SessionFilter.All
                        EmptyState(
                            icon = Icons.Rounded.ChatBubbleOutline,
                            title = if (isFiltered) "No matching sessions" else "No coding sessions yet",
                            subtitle = if (isFiltered) {
                                "Try clearing your search or selecting the All filter."
                            } else {
                                "Start a session linked to a project folder to inspect files, run commands, and write code."
                            },
                            actionLabel = if (isFiltered) "Show all sessions" else stringResource(R.string.sessions_new_fab),
                            onAction = {
                                if (isFiltered) {
                                    activeFilter = SessionFilter.All
                                    viewModel.updateSearchQuery("")
                                } else {
                                    showNewSessionDialog = true
                                }
                            },
                            modifier = Modifier.padding(top = 24.dp),
                            testTag = "sessions_empty_state"
                        )
                    }
                } else {
                    if (todaySessions.isNotEmpty()) {
                        item(key = "header_today") {
                            SectionLabel(text = "Today")
                        }
                        items(todaySessions, key = { it.id }) { session ->
                            SessionCard(
                                session = session,
                                isGenerating = session.id in uiState.runningSessionIds,
                                onClick = { onOpenSession(session.id) },
                                onRename = { renameTarget = session },
                                onDelete = { deleteTarget = session }
                            )
                        }
                    }
                    if (earlierSessions.isNotEmpty()) {
                        item(key = "header_earlier") {
                            SectionLabel(
                                text = "Earlier",
                                modifier = Modifier.padding(top = if (todaySessions.isNotEmpty()) 8.dp else 0.dp)
                            )
                        }
                        items(earlierSessions, key = { it.id }) { session ->
                            SessionCard(
                                session = session,
                                isGenerating = session.id in uiState.runningSessionIds,
                                onClick = { onOpenSession(session.id) },
                                onRename = { renameTarget = session },
                                onDelete = { deleteTarget = session }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showBackgroundWorkDialog) {
        BackgroundWorkDialog(
            onLater = viewModel::dismissBackgroundOnboarding,
            onCompleted = viewModel::dismissBackgroundOnboarding
        )
    }

    uiState.lastMigrationResult?.let { migRes ->
        AlertDialog(
            onDismissRequest = { viewModel.clearMigrationPromptAfterKeepOriginals() },
            shape = RoundedCornerShape(28.dp),
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Projects Copied") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Copied ${migRes.migrated.size} project(s) into ${storageStatus.workspaceRootPath}. Originals in ${storageStatus.legacyFolderPath} are still untouched.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (migRes.errors.isNotEmpty()) {
                        Text(
                            text = "Warnings: ${migRes.errors.joinToString("; ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = themeTokens.status.danger
                        )
                    }
                    Text(
                        text = "Would you like to delete the old ${storageStatus.legacyFolderPath} folder now?",
                        style = MaterialTheme.typography.bodySmall,
                        color = themeTokens.text.secondary
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::clearMigrationPromptAfterKeepOriginals) {
                    Text("Keep originals")
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.migrateLegacyProjects(deleteOriginals = true) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.destructive,
                        contentColor = themeTokens.fill.onDestructive
                    )
                ) {
                    Text("Delete old folder")
                }
            }
        )
    }

    if (showNewSessionDialog) {
        NewSessionDialog(
            projects = uiState.projects,
            defaultWorkspaceRootPath = storageStatus.workspaceRootPath,
            onDismiss = { showNewSessionDialog = false },
            onStart = { folderPath, folderUri, projectName, copySourceFolder, copyWhat, createReadme ->
                showNewSessionDialog = false
                viewModel.startQuickSession(
                    projectFolderPath = folderPath,
                    projectFolderUri = folderUri,
                    projectName = projectName,
                    copySourceFolder = copySourceFolder,
                    copyWhat = copyWhat,
                    createReadme = createReadme,
                    onCreated = onOpenSession
                )
            }
        )
    }

    renameTarget?.let { target ->
        var titleInput by remember(target.id) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Rename session") },
            text = {
                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it },
                    label = { Text("Session title") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.renameSession(target.id, titleInput)
                        renameTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.primary,
                        contentColor = themeTokens.fill.onPrimary
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Delete session?") },
            text = { Text("This permanently deletes '${target.title}' and its message history.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteSession(target.id)
                        deleteTarget = null
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.destructive,
                        contentColor = themeTokens.fill.onDestructive
                    )
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Clear session history?") },
            text = { Text("Deletes all AI coding sessions and chat messages. Your API keys, providers, and project folders remain intact.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllSessions()
                        showClearHistoryDialog = false
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.destructive,
                        contentColor = themeTokens.fill.onDestructive
                    ),
                    modifier = Modifier.testTag("sessions_clear_history_confirm_btn")
                ) {
                    Text("Clear All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SessionFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    showActiveDot: Boolean = false,
    testTag: String
) {
    val themeTokens = LocalAtonTokens.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) {
            themeTokens.accent.primaryContainer
        } else {
            themeTokens.surface.card
        },
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (showActiveDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(themeTokens.accent.primary)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) {
                    themeTokens.accent.onPrimaryContainer
                } else {
                    themeTokens.text.secondary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionCard(
    session: SessionEntity,
    isGenerating: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val themeTokens = LocalAtonTokens.current
    val relativeTime = remember(session.updatedAt) {
        DateUtils.getRelativeTimeSpanString(
            session.updatedAt,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS
        ).toString()
    }

    val containerColor = if (isGenerating) {
        themeTokens.accent.primaryContainer.copy(alpha = if (themeTokens.isDark) 0.30f else 0.55f)
    } else {
        themeTokens.surface.surface
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = { menuExpanded = true }
            )
            .testTag("session_card_${session.id}"),
        shape = RoundedCornerShape(16.dp),
        color = containerColor
    ) {
        Box {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = session.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = themeTokens.text.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        if (isGenerating) {
                            WorkingPulseBadge(
                                modifier = Modifier.testTag("session_generating_spinner_${session.id}")
                            )
                        } else {
                            Text(
                                text = relativeTime,
                                style = MaterialTheme.typography.bodySmall,
                                color = themeTokens.text.muted,
                                maxLines = 1
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Session options",
                                    tint = themeTokens.text.muted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_rename)) },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onRename()
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(R.string.action_delete),
                                            color = themeTokens.status.danger
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = null,
                                            tint = themeTokens.status.danger
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onDelete()
                                    }
                                )
                            }
                        }
                    }

                    val summaryText = session.lastActivitySummary.trim().ifBlank {
                        if (session.messageCount == 0) "No messages yet" else "Ready"
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = themeTokens.text.secondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(end = 8.dp)
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!session.projectName.isNullOrBlank()) {
                            StatusChip(
                                text = session.projectName,
                                tone = StatusChipTone.NEUTRAL,
                                leadingIcon = Icons.Rounded.FolderOpen
                            )
                        }
                        val modelLabel = session.modelId.ifBlank { session.providerId }
                        if (modelLabel.isNotBlank()) {
                            Text(
                                text = modelLabel,
                                style = AtonMonoTypography.small,
                                color = themeTokens.text.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                    }
                }

                if (isGenerating) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = themeTokens.accent.primary,
                        trackColor = Color.Transparent
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkingPulseBadge(modifier: Modifier = Modifier) {
    val themeTokens = LocalAtonTokens.current
    val transition = rememberInfiniteTransition(label = "working_pulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse
        ),
        label = "working_dot_alpha"
    )
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .alpha(pulseAlpha)
                .clip(CircleShape)
                .background(themeTokens.accent.primary)
        )
        Text(
            text = "Working",
            style = MaterialTheme.typography.labelMedium,
            color = themeTokens.accent.primary,
            maxLines = 1
        )
    }
}
