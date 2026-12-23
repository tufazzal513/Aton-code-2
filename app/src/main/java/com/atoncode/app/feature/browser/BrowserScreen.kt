package com.atoncode.app.feature.browser

import android.annotation.SuppressLint
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.ui.components.EmptyState
import com.atoncode.app.core.ui.theme.LocalAtonTokens

/**
 * Step 3 functional-lite browser: a single WebView with an address bar,
 * back/forward/reload, a Phone/Fit viewport toggle and a console strip.
 *
 * Deep work (file:// project preview, DevTools, request interception) belongs to
 * Step 5; this screen only gives the shell a working in-app browser so the Run
 * tab can point at a localhost dev server.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    viewModel: BrowserViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var webViewRef by remember { mutableStateOf(null as WebView?) }
    // Keeps the newest ViewModel reachable from the WebViewClient lambdas
    // without rebuilding the WebView (which would reload the page).
    val latestViewModel by rememberUpdatedState(viewModel)

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { webView ->
                webView.stopLoading()
                webView.loadUrl("about:blank")
                webView.clearHistory()
                webView.removeAllViews()
                webView.destroy()
            }
            webViewRef = null
        }
    }

    Scaffold(
        modifier = modifier.testTag("browser_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("browser_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    },
                    title = {
                        Text(
                            text = uiState.pageTitle.ifBlank { "Browser" },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = { viewModel.toggleConsole() },
                            modifier = Modifier.testTag("browser_console_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = "Console",
                                tint = if (uiState.consoleVisible) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                )
                BrowserAddressBar(
                    addressText = uiState.addressText,
                    canGoBack = uiState.canGoBack,
                    canGoForward = uiState.canGoForward,
                    onAddressChange = viewModel::updateAddressText,
                    onSubmit = {
                        viewModel.submitAddress()?.let { url -> loadInWebView(webViewRef, url) }
                    },
                    onReload = { webViewRef?.reload() },
                    onBack = { webViewRef?.goBack() },
                    onForward = { webViewRef?.goForward() }
                )
                BrowserDeviceToggle(
                    selected = uiState.deviceSize,
                    onSelect = viewModel::setDeviceSize
                )
                if (uiState.isLoading) {
                    LinearProgressIndicator(
                        progress = { uiState.progress.coerceIn(0, 100) / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("browser_progress")
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            uiState.errorText?.let { message ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("browser_error_banner")
                ) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter
            ) {
                BrowserWebView(
                    currentUrl = uiState.currentUrl,
                    deviceSize = uiState.deviceSize,
                    viewModel = latestViewModel,
                    onCreated = { webViewRef = it }
                )
            }
            if (uiState.consoleVisible) {
                BrowserConsoleStrip(
                    entries = uiState.consoleEntries,
                    onClear = viewModel::clearConsole,
                    onClose = { viewModel.setConsoleVisible(false) }
                )
            }
        }
    }
}

/** Resolves and loads a URL inside the live WebView, if there is one. */
private fun loadInWebView(webView: WebView?, url: String) {
    val decision = BrowserUrlPolicy.decide(url)
    if (decision is BrowserUrlDecision.Allowed) {
        webView?.loadUrl(decision.url)
    }
}

@Composable
private fun BrowserAddressBar(
    addressText: String,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onAddressChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onReload: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            enabled = canGoBack,
            modifier = Modifier.testTag("browser_nav_back")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Previous page"
            )
        }
        IconButton(
            onClick = onForward,
            enabled = canGoForward,
            modifier = Modifier.testTag("browser_nav_forward")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = "Next page"
            )
        }
        IconButton(
            onClick = onReload,
            modifier = Modifier.testTag("browser_nav_reload")
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = "Reload"
            )
        }
        OutlinedTextField(
            value = addressText,
            onValueChange = onAddressChange,
            singleLine = true,
            modifier = Modifier
                .weight(1f)
                .testTag("browser_address_bar"),
            placeholder = { Text("https:// or localhost:8000") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { onSubmit() }),
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Web,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        )
    }
}

@Composable
private fun BrowserDeviceToggle(
    selected: BrowserDeviceSize,
    onSelect: (BrowserDeviceSize) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.PhoneAndroid,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(8.dp))
        BrowserDeviceSize.values().forEach { size ->
            val isSelected = size == selected
            TextButton(
                onClick = { onSelect(size) },
                modifier = Modifier.testTag("browser_device_${size.name.lowercase()}")
            ) {
                Text(
                    text = size.label,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BrowserWebView(
    currentUrl: String,
    deviceSize: BrowserDeviceSize,
    viewModel: BrowserViewModel,
    onCreated: (WebView) -> Unit
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        if (currentUrl.isBlank()) {
            EmptyState(
                icon = Icons.Rounded.Web,
                title = "No page loaded",
                subtitle = "Type an address above, or run a dev server in the terminal " +
                    "and open http://127.0.0.1:<port>.",
                testTag = "browser_empty_state"
            )
            return@Box
        }

        val webView = remember {
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                // Phase B security hardening: the preview browser only loads
                // http(s) pages, so local file/content access and mixed content
                // stay off, popups cannot open new windows, and Safe Browsing
                // stays enabled where the platform WebView supports it.
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                settings.setSupportMultipleWindows(false)
                settings.safeBrowsingEnabled = true
            }
        }
        // Re-attach the listener objects only when the ViewModel changes.
        DisposableEffect(webView, viewModel) {
            webView.webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                    val level = when (message.messageLevel()) {
                        ConsoleMessage.MessageLevel.ERROR -> ConsoleLevel.ERROR
                        ConsoleMessage.MessageLevel.WARNING -> ConsoleLevel.WARNING
                        ConsoleMessage.MessageLevel.TIP -> ConsoleLevel.INFO
                        else -> ConsoleLevel.LOG
                    }
                    val source = "${message.sourceId().orEmpty()}:${message.lineNumber()}"
                    viewModel.addConsole(level, message.message(), source)
                    return true
                }

                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    viewModel.onProgress(newProgress)
                }
            }
            webView.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val target = request.url?.toString().orEmpty()
                    val decision = BrowserUrlPolicy.decide(target)
                    return when (decision) {
                        is BrowserUrlDecision.Allowed -> false
                        is BrowserUrlDecision.Blocked -> {
                            viewModel.onNavigationBlocked(target)
                            true
                        }
                    }
                }

                override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                    viewModel.onPageStarted(url.orEmpty())
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    viewModel.onPageFinished(url.orEmpty(), view.title)
                    viewModel.onNavigationCapabilitiesChanged(view.canGoBack(), view.canGoForward())
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: WebResourceError
                ) {
                    // Only main-frame failures mean "the page did not load";
                    // sub-resource errors (ads, images) are noise here.
                    if (request.isForMainFrame) {
                        viewModel.onError(error.description?.toString() ?: "Load failed")
                    }
                }
            }
            onCreated(webView)
            onDispose { }
        }

        AndroidView(
            factory = { webView },
            modifier = Modifier
                .then(
                    if (deviceSize.widthDp != null) {
                        Modifier
                            .width(deviceSize.widthDp.dp)
                            .fillMaxHeight()
                    } else {
                        Modifier.fillMaxSize()
                    }
                )
        )

        // Load the initial/current URL once, when the WebView is first created.
        androidx.compose.runtime.LaunchedEffect(webView) {
            val initial = viewModel.uiState.value.currentUrl
            val decision = BrowserUrlPolicy.decide(initial)
            if (decision is BrowserUrlDecision.Allowed) webView.loadUrl(decision.url)
        }
    }
}

@Composable
private fun BrowserConsoleStrip(
    entries: List<BrowserConsoleEntry>,
    onClear: () -> Unit,
    onClose: () -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    Surface(
        color = themeTokens.surface.surfaceVariant,
        tonalElevation = 3.dp,
        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
            .testTag("browser_console_panel")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Console · ${entries.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClear) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Clear console",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close console",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            if (entries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "console.log() output appears here",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 12.dp,
                        vertical = 4.dp
                    )
                ) {
                    items(entries, key = { it.id }) { entry ->
                        val tint = when (entry.level) {
                            ConsoleLevel.ERROR -> MaterialTheme.colorScheme.error
                            ConsoleLevel.WARNING -> themeTokens.status.warning
                            ConsoleLevel.INFO -> MaterialTheme.colorScheme.primary
                            ConsoleLevel.LOG -> MaterialTheme.colorScheme.onSurface
                        }
                        Text(
                            text = entry.message,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace
                            ),
                            color = tint,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}


