package com.atoncode.app.feature.browser

/**
 * Pure-Kotlin URL policy for the in-app preview browser (Phase B security
 * hardening).
 *
 * The WebView may load http(s) pages and local dev servers. Everything else is
 * refused before it reaches `WebView.loadUrl` or `shouldOverrideUrlLoading`:
 *  - `file://` and `content://` could expose local app or shared storage files
 *    to page JavaScript;
 *  - `javascript:`, `data:`, `blob:`, `intent:` and `view-source:` are not web
 *    pages and have no business in a preview browser;
 *  - `about:` is limited to the `about:blank` reset used when the screen closes.
 *
 * Kept free of Android imports so the policy is unit-tested on the JVM.
 */
sealed interface BrowserUrlDecision {
    /** Safe to hand to the WebView. [url] is the normalized address. */
    data class Allowed(val url: String) : BrowserUrlDecision

    /** Refused; [reason] is shown to the user. */
    data class Blocked(val reason: String) : BrowserUrlDecision
}

object BrowserUrlPolicy {

    const val ABOUT_BLANK = "about:blank"

    const val BLOCKED_MESSAGE =
        "Blocked address: only http(s) pages and localhost dev servers are allowed in this preview browser."

    const val EMPTY_MESSAGE = "Enter an http(s) address or a localhost dev server."

    /**
     * Accepts a full http(s) URL, a bare host (defaults to https), or
     * `about:blank`. Local paths, `file://`, `content://` and script/data URLs
     * are normalized so [decide] can name them and refuse them.
     */
    fun normalizeUrl(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase()
        return when {
            lower.startsWith("http://") || lower.startsWith("https://") -> trimmed
            lower == ABOUT_BLANK -> ABOUT_BLANK
            lower.startsWith("file://") ||
                lower.startsWith("content://") ||
                lower.startsWith("javascript:") ||
                lower.startsWith("data:") ||
                lower.startsWith("blob:") ||
                lower.startsWith("intent:") ||
                lower.startsWith("about:") ||
                lower.startsWith("view-source:") -> trimmed

            trimmed.startsWith("/") -> "file://$trimmed"
            trimmed.contains("://") -> trimmed
            else -> "https://$trimmed"
        }
    }

    /** Decides whether a raw address or navigation target may load. */
    fun decide(raw: String?): BrowserUrlDecision {
        val url = normalizeUrl(raw)
        if (url.isEmpty()) return BrowserUrlDecision.Blocked(EMPTY_MESSAGE)
        val lower = url.lowercase()
        if (lower == ABOUT_BLANK) return BrowserUrlDecision.Allowed(ABOUT_BLANK)
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return BrowserUrlDecision.Allowed(url)
        }
        return BrowserUrlDecision.Blocked(BLOCKED_MESSAGE)
    }
}
