package com.example

import com.atoncode.app.core.github.*
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress

class Phase8GitHubAuthTest {

    private var activeServer: HttpServer? = null

    @After
    fun tearDown() {
        activeServer?.stop(0)
        activeServer = null
    }

    @Test
    fun `browser oauth rejects custom uri schemes and unverified asset links`() {
        val client = GitHubApiClient()
        val accountDao = FakeGitHubAccountDao()
        val tokenStore = InMemoryGitHubTokenStore()
        val authManager = GitHubAuthManager(client, accountDao, tokenStore)

        // Custom scheme atoncode:// must be rejected
        try {
            authManager.startBrowserOAuthPkce(
                clientId = "aton-test-client-id",
                redirectUri = "atoncode://github/oauth/callback",
                digitalAssetLinksVerified = true
            )
            fail("Expected custom scheme redirectUri to be rejected")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message?.contains("custom URI schemes are disabled") == true)
        }

        // Valid HTTPS App Link without Digital Asset Links verification must also be rejected
        try {
            authManager.startBrowserOAuthPkce(
                clientId = "aton-test-client-id",
                redirectUri = "https://auth.atoncode.test/github/oauth/callback",
                digitalAssetLinksVerified = false
            )
            fail("Expected unverified App Link domain to be rejected")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message?.contains("Digital Asset Links") == true)
        }
    }

    @Test
    fun `pkce generation produces high entropy s256 challenge state and authorize url`() {
        val client = GitHubApiClient()
        val accountDao = FakeGitHubAccountDao()
        val tokenStore = InMemoryGitHubTokenStore()
        val authManager = GitHubAuthManager(client, accountDao, tokenStore)

        val session = authManager.startBrowserOAuthPkce(
            clientId = "aton-test-client-id",
            redirectUri = "https://auth.atoncode.test/github/oauth/callback",
            digitalAssetLinksVerified = true
        )
        assertEquals("aton-test-client-id", session.clientId)
        assertEquals("https://auth.atoncode.test/github/oauth/callback", session.redirectUri)
        assertTrue(session.codeVerifier.length >= 43)
        assertTrue(session.codeChallenge.isNotEmpty())
        assertTrue(session.state.length >= 32)
        assertTrue(session.authorizeUrl.contains("client_id=aton-test-client-id"))
        assertTrue(session.authorizeUrl.contains("code_challenge_method=S256"))
        assertTrue(session.authorizeUrl.contains("code_challenge="))
        assertTrue(session.authorizeUrl.contains("state=${session.state}"))
    }

    @Test
    fun `oauth callback rejects csrf state mismatch and exchanges valid verified app link code`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/login/oauth/access_token") { exchange ->
            val reqText = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
            assertTrue(reqText.contains("auth_code_123"))
            assertTrue(reqText.contains("aton-client-id"))
            val res = """
                {
                  "access_token": "ghu_accessToken123456789",
                  "token_type": "bearer",
                  "scope": "repo,read:user",
                  "refresh_token": "ghr_refreshToken123456789",
                  "expires_in": 28800
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/user") { exchange ->
            assertEquals("Bearer ghu_accessToken123456789", exchange.requestHeaders.getFirst("Authorization"))
            val res = """
                {
                  "id": 1234567,
                  "login": "octocat_developer",
                  "name": "Monalisa Octocat",
                  "email": "octocat@github.test",
                  "avatar_url": "https://avatars.githubusercontent.com/u/1234567",
                  "html_url": "https://github.com/octocat_developer"
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.responseHeaders.add("X-OAuth-Scopes", "repo, read:user")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }
        server.start()

        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val apiClient = GitHubApiClient(apiBaseUrl = baseUrl, oauthBaseUrl = baseUrl)
        val accountDao = FakeGitHubAccountDao()
        val tokenStore = InMemoryGitHubTokenStore()
        val authManager = GitHubAuthManager(apiClient, accountDao, tokenStore)

        val session = authManager.startBrowserOAuthPkce(
            clientId = "aton-client-id",
            redirectUri = "https://auth.atoncode.test/github/oauth/callback",
            digitalAssetLinksVerified = true
        )

        // 1. Mismatched host/scheme callback must fail
        val evilSchemeCallback = "atoncode://github/oauth/callback?code=auth_code_123&state=${session.state}"
        val evilResult = authManager.handleOAuthCallback(evilSchemeCallback)
        assertTrue(evilResult.isFailure)

        // 2. Invalid CSRF state must fail
        val badCallback = "https://auth.atoncode.test/github/oauth/callback?code=auth_code_123&state=tampered_state"
        val failedResult = authManager.handleOAuthCallback(badCallback)
        assertTrue(failedResult.isFailure)
        assertTrue(failedResult.exceptionOrNull()?.message?.contains("CSRF") == true)

        // 3. Valid CSRF state on verified App Link URI succeeds
        val validCallback = "https://auth.atoncode.test/github/oauth/callback?code=auth_code_123&state=${session.state}"
        val successResult = authManager.handleOAuthCallback(validCallback)
        assertTrue(successResult.isSuccess)
        val auth = successResult.getOrThrow()
        assertEquals("octocat_developer", auth.profile.login)
        assertEquals(GitHubAuthMethod.BROWSER_OAUTH, auth.authMethod)

        // Keystore token verification & scoped access
        val active = authManager.getActiveAccount()
        assertNotNull(active)
        assertEquals("octocat_developer", active!!.login)
        assertEquals("ghu_accessToken123456789", authManager.getActiveToken())
        val scopedLogin = authManager.withActiveToken { acct, tok ->
            assertEquals("ghu_accessToken123456789", tok)
            acct.login
        }
        assertEquals("octocat_developer", scopedLogin)

        // Logout all erases tokens and account records
        authManager.logoutAllAccounts()
        assertNull(authManager.getActiveAccount())
        assertNull(authManager.getActiveToken())
    }

    @Test
    fun `device flow polls with pending slow_down and success intervals`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        var pollCount = 0

        server.createContext("/login/device/code") { exchange ->
            val res = """
                {
                  "device_code": "dc_abc123456",
                  "user_code": "WDJB-MJHT",
                  "verification_uri": "https://github.com/login/device",
                  "expires_in": 900,
                  "interval": 1
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/login/oauth/access_token") { exchange ->
            pollCount++
            val res = when (pollCount) {
                1 -> """{"error":"authorization_pending"}"""
                2 -> """{"error":"slow_down","interval":2}"""
                else -> """
                    {
                      "access_token": "gho_deviceToken123456",
                      "token_type": "bearer",
                      "scope": "repo,workflow"
                    }
                """.trimIndent()
            }.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/user") { exchange ->
            val res = """
                {
                  "id": 999123,
                  "login": "device_user",
                  "name": "Device User",
                  "email": "device@test.com",
                  "avatar_url": "https://avatars.test/u/999123",
                  "html_url": "https://github.com/device_user"
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }
        server.start()

        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val apiClient = GitHubApiClient(apiBaseUrl = baseUrl, oauthBaseUrl = baseUrl)
        val authManager = GitHubAuthManager(apiClient, FakeGitHubAccountDao(), InMemoryGitHubTokenStore())

        val devCode = authManager.requestDeviceCode("device-client-id").getOrThrow()
        assertEquals("WDJB-MJHT", devCode.userCode)
        assertEquals("dc_abc123456", devCode.deviceCode)

        val pollResult = authManager.pollDeviceAccessToken(
            clientId = "device-client-id",
            deviceCode = devCode.deviceCode,
            initialIntervalSeconds = 1,
            delayProvider = { /* skip real delay in test */ }
        )
        assertTrue(pollResult.isSuccess)
        val auth = pollResult.getOrThrow()
        assertEquals("device_user", auth.profile.login)
        assertEquals(GitHubAuthMethod.DEVICE_FLOW, auth.authMethod)
        assertEquals(3, pollCount)
    }

    @Test
    fun `device flow handles expiration via server expired_token and local expiresIn timeout`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        var mode = "pending"
        server.createContext("/login/oauth/access_token") { exchange ->
            val res = when (mode) {
                "expired" -> """{"error":"expired_token"}"""
                else -> """{"error":"authorization_pending"}"""
            }.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }
        server.start()

        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val apiClient = GitHubApiClient(apiBaseUrl = baseUrl, oauthBaseUrl = baseUrl)
        val authManager = GitHubAuthManager(apiClient, FakeGitHubAccountDao(), InMemoryGitHubTokenStore())

        // Case 1: Server returns expired_token
        mode = "expired"
        val serverExpired = authManager.pollDeviceAccessToken(
            clientId = "device-client-id",
            deviceCode = "dc_expired",
            initialIntervalSeconds = 1,
            expiresInSeconds = 60,
            delayProvider = {}
        )
        assertTrue(serverExpired.isFailure)
        assertTrue(serverExpired.exceptionOrNull()?.message?.contains("expired") == true)

        // Case 2: Local simulated elapsed duration exceeds expiresInSeconds
        mode = "pending"
        val timedOut = authManager.pollDeviceAccessToken(
            clientId = "device-client-id",
            deviceCode = "dc_pending_timeout",
            initialIntervalSeconds = 5,
            expiresInSeconds = 10,
            maxAttempts = 10,
            delayProvider = {}
        )
        assertTrue(timedOut.isFailure)
        assertTrue(timedOut.exceptionOrNull()?.message?.contains("expired") == true)
    }

    @Test
    fun `pat connection verifies token with get user and disconnect erases token`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/user") { exchange ->
            val auth = exchange.requestHeaders.getFirst("Authorization")
            if (auth == "Bearer github_pat_valid1234567890abcdef") {
                val res = """
                    {
                      "id": 444555,
                      "login": "pat_developer",
                      "name": "PAT Dev",
                      "email": "pat@test.com",
                      "avatar_url": "https://avatars.test/u/444555",
                      "html_url": "https://github.com/pat_developer"
                    }
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            } else {
                exchange.sendResponseHeaders(401, -1)
            }
        }
        server.start()

        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val apiClient = GitHubApiClient(apiBaseUrl = baseUrl, oauthBaseUrl = baseUrl)
        val accountDao = FakeGitHubAccountDao()
        val tokenStore = InMemoryGitHubTokenStore()
        val authManager = GitHubAuthManager(apiClient, accountDao, tokenStore)

        // 1. Connect fine-grained PAT
        val authResult = authManager.connectWithPat("github_pat_valid1234567890abcdef").getOrThrow()
        assertEquals("pat_developer", authResult.profile.login)
        assertEquals(GitHubAuthMethod.PAT, authResult.authMethod)

        // Active account & token
        val active = authManager.getActiveAccount()
        assertNotNull(active)
        assertEquals("pat_developer", active!!.login)
        assertEquals("github_pat_valid1234567890abcdef", authManager.getActiveToken())

        // 2. Disconnect erases Keystore token and unlinks account
        authManager.disconnectAccount(active.id)
        assertNull(authManager.getActiveAccount())
        assertNull(authManager.getActiveToken())
    }

    @Test
    fun `unauthorized 401 response marks account as revoked without infinite loop`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/user") { exchange ->
            exchange.sendResponseHeaders(401, -1)
        }
        server.start()

        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val apiClient = GitHubApiClient(apiBaseUrl = baseUrl, oauthBaseUrl = baseUrl)
        val accountDao = FakeGitHubAccountDao()
        val tokenStore = InMemoryGitHubTokenStore()
        val authManager = GitHubAuthManager(apiClient, accountDao, tokenStore)

        // Seed an account
        val acct = com.atoncode.app.core.database.GitHubAccountEntity(
            id = "acc_revoked_test",
            login = "revoked_user",
            isConnected = true,
            statusMessage = "Connected"
        )
        accountDao.upsert(acct)
        tokenStore.storeToken("github_token_acc_revoked_test", "ghp_revokedToken123456")

        val verifyRes = authManager.verifyActiveAccount()
        assertTrue(verifyRes.isFailure)
        val updated = accountDao.getById("acc_revoked_test")
        assertNotNull(updated)
        assertFalse(updated!!.isConnected)
        assertEquals("Revoked", updated.statusMessage)
    }

    @Test
    fun `secret redactor masks tokens bearer headers user codes and device codes`() {
        val sample1 = "Error pushing branch with token ghp_1234567890abcdef1234567890 to origin"
        val sample2 = "Cloned using github_pat_11AAAAAA_BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB"
        val sample3 = "Request headers: Authorization: Bearer gho_secretSessionTokenValue123"
        val sample4 = "Device auth WDJB-MJHT failed with device_code=dc_1234567890abcdefghij and ghd_secretDeviceCode12345"

        val redacted1 = GitHubSecretRedactor.redact(sample1)
        val redacted2 = GitHubSecretRedactor.redact(sample2)
        val redacted3 = GitHubSecretRedactor.redact(sample3)
        val redacted4 = GitHubSecretRedactor.redact(sample4)

        assertFalse(redacted1.contains("ghp_1234567890abcdef1234567890"))
        assertTrue(redacted1.contains("[REDACTED_GITHUB_TOKEN]"))

        assertFalse(redacted2.contains("github_pat_11AAAAAA"))
        assertTrue(redacted2.contains("[REDACTED_GITHUB_TOKEN]"))

        assertFalse(redacted3.contains("gho_secretSessionTokenValue123"))
        assertTrue(redacted3.contains("[REDACTED_AUTH]"))

        assertFalse(redacted4.contains("WDJB-MJHT"))
        assertFalse(redacted4.contains("dc_1234567890abcdefghij"))
        assertFalse(redacted4.contains("ghd_secretDeviceCode12345"))
        assertTrue(redacted4.contains("[REDACTED_USER_CODE]"))
        assertTrue(redacted4.contains("[REDACTED_DEVICE_CODE]"))
    }
}
