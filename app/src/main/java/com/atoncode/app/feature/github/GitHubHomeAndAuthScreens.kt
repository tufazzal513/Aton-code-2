package com.atoncode.app.feature.github

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.github.*
import com.atoncode.app.core.ui.components.SettingsCard
import com.atoncode.app.core.ui.components.SettingsItemRow
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.PermissionDecision

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GitHubControlCenterScreen(
    viewModel: GitHubViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    BackHandler(enabled = state.currentSection != GitHubSection.HOME) {
        if (!viewModel.navigateBack()) onBack()
    }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBannerMessages()
        }
    }

    state.pendingApproval?.let { req ->
        GitHubApprovalDialog(
            request = req,
            onDecision = { decision -> viewModel.submitApprovalDecision(req.approvalId, decision) }
        )
    }

    val title = when (state.currentSection) {
        GitHubSection.HOME -> "GitHub Control Center"
        GitHubSection.LOGIN -> "Connect GitHub Account"
        GitHubSection.REPOSITORIES -> "GitHub Repositories"
        GitHubSection.REPO_DETAIL -> state.selectedRepo?.fullName ?: "Repository"
        GitHubSection.FILES -> "Files · ${state.selectedBranch}"
        GitHubSection.FILE_VIEWER -> state.viewedFile?.name ?: "File Viewer"
        GitHubSection.BRANCHES -> "Branches"
        GitHubSection.COMMITS -> "Commits & Sync"
        GitHubSection.PULL_REQUESTS -> "Pull Requests"
        GitHubSection.ISSUES -> "Issues"
        GitHubSection.ACTIONS -> "GitHub Actions"
        GitHubSection.RELEASES -> "Releases & Tags"
        GitHubSection.GISTS -> "Gists"
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(
                        onClick = { if (!viewModel.navigateBack()) onBack() },
                        modifier = Modifier.testTag("github_nav_back")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        state.activeAccount?.let { acct ->
                            Text(
                                text = "@${acct.login} · ${acct.statusMessage}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (state.isLoading) {
                        CircularProgressIndicator(modifier = Modifier.padding(end = 14.dp).size(20.dp), strokeWidth = 2.dp)
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when (state.currentSection) {
                GitHubSection.HOME -> GitHubHomeScreen(state = state, viewModel = viewModel)
                GitHubSection.LOGIN -> GitHubLoginScreen(state = state, viewModel = viewModel)
                GitHubSection.REPOSITORIES -> GitHubRepositoriesScreen(state = state, viewModel = viewModel)
                GitHubSection.REPO_DETAIL -> GitHubRepositoryDetailScreen(state = state, viewModel = viewModel)
                GitHubSection.FILES -> GitHubFileBrowserScreen(state = state, viewModel = viewModel)
                GitHubSection.FILE_VIEWER -> GitHubFileViewerScreen(state = state, viewModel = viewModel)
                GitHubSection.BRANCHES -> GitHubBranchesScreen(state = state, viewModel = viewModel)
                GitHubSection.COMMITS -> GitHubCommitsScreen(state = state, viewModel = viewModel)
                GitHubSection.PULL_REQUESTS -> GitHubPullRequestsScreen(state = state, viewModel = viewModel)
                GitHubSection.ISSUES -> GitHubIssuesScreen(state = state, viewModel = viewModel)
                GitHubSection.ACTIONS -> GitHubActionsScreen(state = state, viewModel = viewModel)
                GitHubSection.RELEASES -> GitHubReleasesScreen(state = state, viewModel = viewModel)
                GitHubSection.GISTS -> GitHubGistsScreen(state = state, viewModel = viewModel)
            }
        }
    }
}

@Composable
fun GitHubHomeScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    val active = state.activeAccount
    var showRulesDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            SettingsCard(title = "Connection & Account") {
                if (active != null) {
                    SettingsItemRow(
                        title = "@${active.login} (${active.authMethod})",
                        subtitle = "Status: ${active.statusMessage} · Scopes: ${active.scopesCsv.ifBlank { "fine-grained / default" }}",
                        icon = Icons.Rounded.VerifiedUser,
                        onClick = { viewModel.verifyActiveSession() },
                        testTag = "github_verify_account_row"
                    )
                    SettingsItemRow(
                        title = "Add / Switch Account",
                        subtitle = "${state.accounts.size} GitHub account(s) stored in Android Keystore",
                        icon = Icons.Rounded.SwitchAccount,
                        onClick = { viewModel.navigateTo(GitHubSection.LOGIN) },
                        testTag = "github_manage_accounts_row"
                    )
                    SettingsItemRow(
                        title = "Disconnect @${active.login}",
                        subtitle = "Erase Keystore token and unlink active account",
                        icon = Icons.Rounded.LinkOff,
                        iconTint = MaterialTheme.colorScheme.error,
                        onClick = { viewModel.disconnectAccount(active.id) },
                        testTag = "github_disconnect_row"
                    )
                    SettingsItemRow(
                        title = "Sign Out All Accounts",
                        subtitle = "Revoke all local sessions and wipe Keystore credentials",
                        icon = Icons.Rounded.DeleteForever,
                        iconTint = MaterialTheme.colorScheme.error,
                        showDivider = false,
                        onClick = { viewModel.logoutAllAccounts() },
                        testTag = "github_logout_all_row"
                    )
                } else {
                    SettingsItemRow(
                        title = "Connect GitHub Account",
                        subtitle = "Device Flow (Recommended), Personal Access Token, or verified App Links OAuth",
                        icon = Icons.Rounded.Login,
                        showDivider = false,
                        onClick = { viewModel.navigateTo(GitHubSection.LOGIN) },
                        testTag = "github_connect_account_row"
                    )
                }
            }
        }

        if (active != null) {
            item {
                SettingsCard(title = "Workspace & Control") {
                    SettingsItemRow(
                        title = "Repositories",
                        subtitle = state.selectedRepo?.let { "Selected: ${it.fullName} (${state.selectedBranch})" }
                            ?: "Browse, search, and open owned, private, or org repositories",
                        icon = Icons.Rounded.Source,
                        onClick = {
                            viewModel.navigateTo(GitHubSection.REPOSITORIES)
                            viewModel.loadRepositories()
                        },
                        testTag = "github_repositories_row"
                    )
                    SettingsItemRow(
                        title = "GitHub Gists",
                        subtitle = "Create, inspect, and manage personal snippets & gists",
                        icon = Icons.Rounded.Description,
                        showDivider = false,
                        onClick = { viewModel.loadGistsScreen() },
                        testTag = "github_gists_row"
                    )
                }
            }

            state.selectedRepo?.let { repo ->
                item {
                    SettingsCard(title = "Selected Repo · ${repo.fullName}") {
                        SettingsItemRow(
                            title = "Open Repository Control",
                            subtitle = "${repo.defaultBranch} · push=${repo.canPush} · admin=${repo.canAdmin}",
                            icon = Icons.Rounded.DashboardCustomize,
                            onClick = { viewModel.navigateTo(GitHubSection.REPO_DETAIL) }
                        )
                        SettingsItemRow(
                            title = "Files & Workspace Sync",
                            subtitle = "Browse remote tree or sync snapshot to ATON CODE project",
                            icon = Icons.Rounded.FolderOpen,
                            onClick = { viewModel.openFilesBrowser() }
                        )
                        SettingsItemRow(
                            title = "Pull Requests & Issues",
                            subtitle = "${repo.openIssuesCount} open issues/PRs",
                            icon = Icons.Rounded.MergeType,
                            onClick = { viewModel.loadPullRequestsScreen() }
                        )
                        SettingsItemRow(
                            title = "Actions CI/CD",
                            subtitle = "Workflow runs, ZIP logs, dispatch & cancel",
                            icon = Icons.Rounded.PlayCircle,
                            showDivider = false,
                            onClick = { viewModel.loadActionsScreen() }
                        )
                    }
                }
            }
        }

        item {
            SettingsCard(title = "Safety & Permissions") {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("GitHub Agent Permission Mode", style = MaterialTheme.typography.titleSmall)
                    Text(state.permissionMode.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(GitHubPermissionMode.entries) { mode ->
                            FilterChip(
                                selected = state.permissionMode == mode,
                                onClick = { viewModel.setPermissionMode(mode) },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showRulesDialog = true }) {
                            Text("Category Rules (${state.permissionRules.size})")
                        }
                        if (state.operationHistory.isNotEmpty()) {
                            TextButton(onClick = { viewModel.clearOperationHistory() }) {
                                Text("Clear History (${state.operationHistory.size})")
                            }
                        }
                    }
                }
            }
        }

        if (state.operationHistory.isNotEmpty()) {
            item {
                Text("RECENT GITHUB OPERATIONS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(state.operationHistory.take(15)) { entry ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(entry.operationName, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                            Text(entry.executionStatus, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Text(entry.summary.ifBlank { entry.targetResource }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        entry.errorMessage?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    if (showRulesDialog) {
        AlertDialog(
            onDismissRequest = { showRulesDialog = false },
            title = { Text("GitHub Category Rules") },
            text = {
                LazyColumn(modifier = Modifier.height(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(GitHubOperationCategory.entries) { cat ->
                        val existing = state.permissionRules.firstOrNull { it.scope == "GLOBAL" && it.category == cat.name }
                        val current = runCatching { PermissionDecision.valueOf(existing?.decision ?: PermissionDecision.ALLOW_ONCE.name) }
                            .getOrDefault(PermissionDecision.ALLOW_ONCE)
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("${cat.label} (${cat.riskLevel.label})", style = MaterialTheme.typography.labelLarge)
                                Text(cat.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    PermissionDecision.entries.forEach { d ->
                                        FilterChip(
                                            selected = current == d,
                                            enabled = !(cat.alwaysRequireExplicitApproval && d == PermissionDecision.ALWAYS_ALLOW),
                                            onClick = { viewModel.updatePermissionRule(cat, "GLOBAL", d) },
                                            label = { Text(d.label, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showRulesDialog = false }) { Text("Done") } }
        )
    }
}

@Composable
fun GitHubLoginScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var authTab by remember { mutableStateOf(GitHubAuthMethod.DEVICE_FLOW) }
    var patInput by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }
    var oauthClientId by remember { mutableStateOf("") }
    var appLinkRedirectUri by remember { mutableStateOf("") }
    var digitalAssetLinksVerified by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (state.accounts.isNotEmpty()) {
            item {
                SettingsCard(title = "Saved Accounts") {
                    state.accounts.forEachIndexed { index, acct ->
                        SettingsItemRow(
                            title = "@${acct.login}",
                            subtitle = "${acct.authMethod} · ${acct.statusMessage}${if (acct.isConnected) " · ACTIVE" else ""}",
                            icon = Icons.Rounded.Person,
                            showDivider = index < state.accounts.lastIndex,
                            onClick = { viewModel.switchAccount(acct.id) }
                        )
                    }
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GitHubAuthMethod.entries.forEach { method ->
                    FilterChip(
                        selected = authTab == method,
                        onClick = { authTab = method },
                        label = { Text(method.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        when (authTab) {
            GitHubAuthMethod.PAT -> item {
                SettingsCard(title = "Fine-Grained or Classic PAT") {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Your token is encrypted immediately via Android Keystore (AES-256-GCM) and never stored in plain text.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = patInput,
                            onValueChange = { patInput = it },
                            label = { Text("GitHub Personal Access Token") },
                            placeholder = { Text("github_pat_... or ghp_...") },
                            singleLine = true,
                            visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showToken = !showToken }) {
                                    Icon(if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = "Toggle token visibility")
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("github_pat_input")
                        )
                        Button(
                            onClick = { viewModel.connectWithPat(patInput) },
                            enabled = patInput.isNotBlank() && !state.isLoading,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("github_pat_connect_btn")
                        ) {
                            Text("Verify & Connect")
                        }
                    }
                }
            }

            GitHubAuthMethod.BROWSER_OAUTH -> item {
                SettingsCard(title = "Browser OAuth 2.0 + PKCE (Verified App Links)") {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Insecure custom URI schemes (atoncode://) are disabled to prevent intent hijacking. Configure a verified HTTPS Android App Link callback (e.g. https://auth.yourdomain.com/github/oauth/callback) backed by /.well-known/assetlinks.json. Uses S256 PKCE + CSRF state with no embedded client secret.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = oauthClientId,
                            onValueChange = { oauthClientId = it },
                            label = { Text("GitHub OAuth / App Client ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("github_oauth_client_id_input")
                        )
                        OutlinedTextField(
                            value = appLinkRedirectUri,
                            onValueChange = { appLinkRedirectUri = it },
                            label = { Text("Verified HTTPS App Link Redirect URI") },
                            placeholder = { Text("https://auth.yourdomain.com/github/oauth/callback") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("github_oauth_redirect_input")
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Checkbox(
                                checked = digitalAssetLinksVerified,
                                onCheckedChange = { digitalAssetLinksVerified = it },
                                modifier = Modifier.testTag("github_oauth_assetlinks_checkbox")
                            )
                            Text(
                                "Digital Asset Links (.well-known/assetlinks.json) verified for this domain",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Button(
                            onClick = {
                                val sess = viewModel.startBrowserOAuth(
                                    clientId = oauthClientId,
                                    redirectUri = appLinkRedirectUri,
                                    digitalAssetLinksVerified = digitalAssetLinksVerified
                                )
                                if (sess != null) {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(sess.authorizeUrl)))
                                    }
                                }
                            },
                            enabled = oauthClientId.isNotBlank() && appLinkRedirectUri.isNotBlank() && digitalAssetLinksVerified && !state.isLoading,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("github_oauth_launch_btn")
                        ) {
                            Text("Authorize via Verified App Link")
                        }
                    }
                }
            }

            GitHubAuthMethod.DEVICE_FLOW -> item {
                SettingsCard(title = "GitHub Device Flow (Recommended)") {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Recommended for native Android. Uses RFC 8628 out-of-band approval on github.com/login/device — requires no client secret and eliminates custom URI callback interception risks.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = oauthClientId,
                            onValueChange = { oauthClientId = it },
                            label = { Text("GitHub App / OAuth Client ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("github_device_client_id_input")
                        )
                        Button(
                            onClick = { viewModel.requestDeviceCode(oauthClientId) },
                            enabled = oauthClientId.isNotBlank() && !state.isLoading,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("github_device_request_btn")
                        ) {
                            Text("Request Device Code")
                        }
                        state.deviceCode?.let { dc ->
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Code: ${dc.userCode}", style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
                                    Text("Open ${dc.verificationUri} and enter this code (expires in ${dc.expiresInSeconds / 60}m).", style = MaterialTheme.typography.bodySmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = {
                                            clipboard.setText(AnnotatedString(dc.userCode))
                                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(dc.verificationUri))) }
                                        }) {
                                            Text("Copy & Open GitHub")
                                        }
                                        Button(
                                            onClick = { viewModel.pollDeviceAuthorization(oauthClientId) },
                                            enabled = !state.isPollingDevice,
                                            modifier = Modifier.testTag("github_device_complete_btn")
                                        ) {
                                            Text(if (state.isPollingDevice) "Waiting…" else "Complete Sign-In")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
