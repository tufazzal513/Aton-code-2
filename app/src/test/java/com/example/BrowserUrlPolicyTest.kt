package com.example

import com.atoncode.app.feature.browser.BrowserUrlDecision
import com.atoncode.app.feature.browser.BrowserUrlPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the Phase B WebView hardening policy:
 *
 *  - only http(s) pages and `about:blank` may reach `WebView.loadUrl`;
 *  - `file://`, `content://`, `javascript:`, `data:`, `blob:`, `intent:`,
 *    `view-source:` and local absolute paths are refused with a user message;
 *  - bare hosts default to https;
 *  - blank input is refused.
 */
class BrowserUrlPolicyTest {

    private fun allowed(url: String?): String {
        val decision = BrowserUrlPolicy.decide(url)
        assertTrue("Expected Allowed for " + url + " but got " + decision, decision is BrowserUrlDecision.Allowed)
        return (decision as BrowserUrlDecision.Allowed).url
    }

    private fun blocked(url: String?) {
        val decision = BrowserUrlPolicy.decide(url)
        assertTrue("Expected Blocked for " + url + " but got " + decision, decision is BrowserUrlDecision.Blocked)
    }

    @Test
    fun `https and http pages are allowed unchanged`() {
        assertEquals("https://example.com/a?b=1", allowed("https://example.com/a?b=1"))
        assertEquals("http://127.0.0.1:8000/", allowed("http://127.0.0.1:8000/"))
        assertEquals("http://localhost:5173", allowed("  http://localhost:5173  "))
    }

    @Test
    fun `bare host defaults to https`() {
        assertEquals("https://example.com", allowed("example.com"))
        assertEquals("https://localhost:3000", allowed("localhost:3000"))
    }

    @Test
    fun `about blank is the only allowed about page`() {
        assertEquals(BrowserUrlPolicy.ABOUT_BLANK, allowed("about:blank"))
        blocked("about:config")
        blocked("about:version")
    }

    @Test
    fun `file content and script schemes are blocked`() {
        blocked("file:///sdcard/secret.txt")
        blocked("file:///data/data/com.atoncode.app/shared_prefs/aton_secure_key_vault.xml")
        blocked("file:///data/data/com.atoncode.agent/shared_prefs/aton_secure_key_vault.xml")
        blocked("content://com.android.providers.media.documents/document/1")
        blocked("javascript:alert(1)")
        blocked("data:text/html,<script>alert(1)</script>")
        blocked("blob:https://example.com/123")
        blocked("intent://scan/#Intent;scheme=zxing;end")
        blocked("view-source:https://example.com")
    }

    @Test
    fun `local absolute paths are normalized to file and blocked`() {
        assertEquals("file:///sdcard/index.html", BrowserUrlPolicy.normalizeUrl("/sdcard/index.html"))
        blocked("/sdcard/index.html")
        blocked("/etc/hosts")
    }

    @Test
    fun `blank input is blocked with its own message`() {
        val decision = BrowserUrlPolicy.decide("   ")
        assertTrue(decision is BrowserUrlDecision.Blocked)
        assertEquals(BrowserUrlPolicy.EMPTY_MESSAGE, (decision as BrowserUrlDecision.Blocked).reason)
        assertEquals("", BrowserUrlPolicy.normalizeUrl(null))
    }

    @Test
    fun `unknown scheme is blocked not passed through`() {
        blocked("ftp://example.com/file")
        blocked("ws://localhost:9000")
        blocked("custom://open")
    }
}
