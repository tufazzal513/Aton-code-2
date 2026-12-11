package com.atoncode.app.feature.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class BrowserDeviceSize(val label: String, val widthDp: Int?) {
    /** Fill the available width (tablet/desktop-like). */
    FIT("Fit", null),

    /** A phone-shaped viewport inside the available width. */
    PHONE("Phone", 412),

    /** A compact viewport, useful for checking narrow layouts. */
    COMPACT("Compact", 320)
}

data class BrowserUiState(
    val addressText: String = "",
    val currentUrl: String = "",
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val pageTitle: String = "",
    val deviceSize: BrowserDeviceSize = BrowserDeviceSize.FIT,
    val consoleEntries: List<BrowserConsoleEntry> = emptyList(),
    val consoleVisible: Boolean = false,
    val errorText: String? = null
)

/**
 * Step 3 functional-lite browser. Holds the WebView *metadata* only; the
 * WebView instance itself lives in the composable (it is a View and must not be
 * retained across the ViewModel's lifetime — that leaks the Activity context).
 *
 * Known limitation (recorded in VERIFY.md): the address/history survive a
 * configuration change but not process death, and the loaded page is reloaded.
 */
class BrowserViewModel(
    initialUrl: String?
) : ViewModel() {

    private val console = BrowserConsole()
    private val initialResolved = normalizeUrl(initialUrl)

    private val _uiState = MutableStateFlow(
        BrowserUiState(
            addressText = initialResolved,
            currentUrl = initialResolved
        )
    )
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    fun updateAddressText(text: String) {
        _uiState.update { it.copy(addressText = text) }
    }

    /** Resolve the address bar into a page to load; returns the URL or null. */
    fun submitAddress(): String? {
        val resolved = normalizeUrl(_uiState.value.addressText)
        if (resolved.isBlank()) return null
        _uiState.update { it.copy(currentUrl = resolved, addressText = resolved, errorText = null) }
        return resolved
    }

    fun loadUrl(url: String) {
        val resolved = normalizeUrl(url)
        if (resolved.isBlank()) return
        _uiState.update { it.copy(currentUrl = resolved, addressText = resolved, errorText = null) }
    }

    fun onPageStarted(url: String) {
        _uiState.update { it.copy(isLoading = true, progress = 0, errorText = null) }
    }

    fun onProgress(progress: Int) {
        _uiState.update { it.copy(progress = progress.coerceIn(0, 100)) }
    }

    fun onPageFinished(url: String, title: String?) {
        _uiState.update {
            it.copy(
                isLoading = false,
                progress = 100,
                currentUrl = url.ifBlank { it.currentUrl },
                addressText = url.ifBlank { it.addressText },
                pageTitle = title.orEmpty(),
                canGoBack = it.canGoBack,
                canGoForward = it.canGoForward
            )
        }
    }

    fun onNavigationCapabilitiesChanged(canGoBack: Boolean, canGoForward: Boolean) {
        _uiState.update { it.copy(canGoBack = canGoBack, canGoForward = canGoForward) }
    }

    fun onError(message: String) {
        _uiState.update { it.copy(isLoading = false, errorText = message) }
    }

    fun setDeviceSize(size: BrowserDeviceSize) {
        _uiState.update { it.copy(deviceSize = size) }
    }

    fun setConsoleVisible(visible: Boolean) {
        _uiState.update { it.copy(consoleVisible = visible) }
    }

    fun toggleConsole() {
        _uiState.update { it.copy(consoleVisible = !it.consoleVisible) }
    }

    fun addConsole(level: ConsoleLevel, message: String, sourceLine: String?) {
        console.add(level, message, sourceLine)
        _uiState.update { it.copy(consoleEntries = console.snapshot) }
    }

    fun clearConsole() {
        console.clear()
        _uiState.update { it.copy(consoleEntries = console.snapshot) }
    }

    companion object {
        /**
         * Accepts a full URL, a bare host, a local absolute path, or a
         * `content://` / `file://` URI. Bare hosts default to https.
         */
        fun normalizeUrl(raw: String?): String {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return ""
            val lower = trimmed.lowercase()
            return when {
                lower.startsWith("http://") ||
                    lower.startsWith("https://") ||
                    lower.startsWith("file://") ||
                    lower.startsWith("content://") ||
                    lower.startsWith("about:") -> trimmed

                trimmed.startsWith("/") -> "file://$trimmed"
                trimmed.contains("://") -> trimmed
                else -> "https://$trimmed"
            }
        }
    }

    class Factory(private val initialUrl: String?) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BrowserViewModel(initialUrl) as T
        }
    }
}
