package com.atoncode.app.core.github

import com.atoncode.app.core.database.GitHubAccountDao
import com.atoncode.app.core.database.GitHubAccountEntity
import com.atoncode.app.core.security.SecureKeyStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

interface GitHubTokenStore {
    fun storeToken(keyId: String, rawToken: String): Boolean
    fun retrieveToken(keyId: String): String
    fun deleteToken(keyId: String)
}

class KeystoreGitHubTokenStore(private val keyStore: SecureKeyStore) : GitHubTokenStore {
    override fun storeToken(keyId: String, rawToken: String): Boolean = keyStore.storeSecret(keyId, rawToken)
    override fun retrieveToken(keyId: String): String = keyStore.retrieveSecret(keyId)
    override fun deleteToken(keyId: String) = keyStore.deleteSecret(keyId)
}

class InMemoryGitHubTokenStore : GitHubTokenStore {
    private val map = ConcurrentHashMap<String, String>()
    override fun storeToken(keyId: String, rawToken: String): Boolean {
        map[keyId] = rawToken
        return true
    }

    override fun retrieveToken(keyId: String): String = map[keyId].orEmpty()
    override fun deleteToken(keyId: String) {
        map.remove(keyId)
    }
}

/**
 * Handles real GitHub authentication flows without any hardcoded OAuth client secrets:
 * - Browser OAuth 2.0 + PKCE (S256) + CSRF state + deep-link callback verification
 * - GitHub Device Flow (RFC 8628) for public OAuth/GitHub Apps
 * - Fine-Grained or Classic Personal Access Token (PAT)
 * - Hardware Keystore-only secret storage (raw tokens never enter Room or DataStore)
 * - Profile inspection, expiration / 401 revocation detection, token refresh, and disconnect
 */
class GitHubAuthManager(
    private val apiClient: GitHubApiClient,
    private val accountDao: GitHubAccountDao,
    private val tokenStore: GitHubTokenStore
) {
    val accounts: Flow<List<GitHubAccountEntity>> = accountDao.observeAll()
    val activeAccountFlow: Flow<GitHubAccountEntity?> = accountDao.observeActive()

    private val _pendingPkceSession = MutableStateFlow<GitHubPkceSession?>(null)
    val pendingPkceSession: StateFlow<GitHubPkceSession?> = _pendingPkceSession.asStateFlow()

    private val _lastOAuthEventMessage = MutableStateFlow<String?>(null)
    val lastOAuthEventMessage: StateFlow<String?> = _lastOAuthEventMessage.asStateFlow()

    suspend fun getActiveAccount(): GitHubAccountEntity? = accountDao.getActive()

    suspend fun getActiveToken(): String? {
        val active = accountDao.getActive() ?: return null
        if (!active.isConnected || active.statusMessage.equals(GitHubAccountStatus.REVOKED.label, ignoreCase = true)) return null
        val expiresAt = active.tokenExpiresAt
        if (expiresAt != null && expiresAt <= System.currentTimeMillis()) {
            accountDao.upsert(
                active.copy(
                    isConnected = false,
                    statusMessage = GitHubAccountStatus.EXPIRED.label,
                    lastVerifiedAt = System.currentTimeMillis()
                )
            )
            return null
        }
        return tokenStore.retrieveToken(tokenKeyFor(active.id)).takeIf { it.isNotBlank() }
    }

    suspend fun requireActiveCredentials(): Pair<GitHubAccountEntity, String> {
        val active = accountDao.getActive()
            ?: throw GitHubException(GitHubHttpErrorType.UNAUTHORIZED, 401, "No GitHub account connected.")
        if (active.statusMessage.equals(GitHubAccountStatus.REVOKED.label, ignoreCase = true)) {
            throw GitHubException(GitHubHttpErrorType.UNAUTHORIZED, 401, "GitHub session for @${active.login} was revoked. Reconnect required.")
        }
        val expiresAt = active.tokenExpiresAt
        if (expiresAt != null && expiresAt <= System.currentTimeMillis()) {
            accountDao.upsert(
                active.copy(
                    isConnected = false,
                    statusMessage = GitHubAccountStatus.EXPIRED.label,
                    lastVerifiedAt = System.currentTimeMillis()
                )
            )
            throw GitHubException(GitHubHttpErrorType.UNAUTHORIZED, 401, "GitHub token expired for @${active.login}. Refresh or reconnect.")
        }
        val token = tokenStore.retrieveToken(tokenKeyFor(active.id))
        if (token.isBlank()) {
            throw GitHubException(GitHubHttpErrorType.UNAUTHORIZED, 401, "Encrypted GitHub token missing from Android Keystore. Please reconnect.")
        }
        return active to token
    }

    /**
     * Executes an operation with the active token in a scoped block to minimize token lifetime in memory.
     */
    suspend fun <T> withActiveToken(block: suspend (account: GitHubAccountEntity, token: String) -> T): T {
        val (account, token) = requireActiveCredentials()
        return block(account, token)
    }

    /**
     * Builds an OAuth 2.0 Authorization URL using PKCE S256 + high-entropy CSRF state.
     * Enforces verified HTTPS Android App Links redirect URIs (blocks custom schemes like atoncode://
     * to prevent third-party intent interception). GitHub Device Flow is the recommended default.
     */
    fun startBrowserOAuthPkce(
        clientId: String,
        scopes: List<String> = DEFAULT_OAUTH_SCOPES,
        redirectUri: String = DEFAULT_REDIRECT_URI,
        digitalAssetLinksVerified: Boolean = false
    ): GitHubPkceSession {
        val cleanClientId = clientId.trim()
        val cleanRedirect = redirectUri.trim()
        require(cleanClientId.isNotEmpty()) { "OAuth Client ID is required for Browser OAuth." }
        require(isValidAppLinkRedirectUri(cleanRedirect) && digitalAssetLinksVerified) {
            "Insecure custom URI schemes are disabled and Digital Asset Links domain verification is required. Use Device Flow (recommended) or configure a verified HTTPS App Link domain."
        }
        val state = generateRandomUrlSafeString(32)
        val codeVerifier = generateRandomUrlSafeString(64)
        val challenge = sha256Base64Url(codeVerifier)
        val cleanScopes = scopes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val scopeQuery = GitHubApiClient.urlEncode(cleanScopes.joinToString(" "))
        val redirectEncoded = GitHubApiClient.urlEncode(cleanRedirect)
        val authorizeUrl = "${apiClient.oauthBaseUrl.trimEnd('/')}/login/oauth/authorize" +
            "?client_id=${GitHubApiClient.urlEncode(cleanClientId)}" +
            "&redirect_uri=$redirectEncoded" +
            "&scope=$scopeQuery" +
            "&state=${GitHubApiClient.urlEncode(state)}" +
            "&code_challenge=${GitHubApiClient.urlEncode(challenge)}" +
            "&code_challenge_method=S256"

        val session = GitHubPkceSession(
            state = state,
            codeVerifier = codeVerifier,
            codeChallenge = challenge,
            clientId = cleanClientId,
            redirectUri = cleanRedirect,
            scopes = cleanScopes,
            authorizeUrl = authorizeUrl
        )
        _pendingPkceSession.value = session
        return session
    }

    /**
     * Validates an incoming OAuth redirect callback over HTTPS App Links,
     * verifies exact redirect target + CSRF `state`, and exchanges code + PKCE `code_verifier`.
     */
    suspend fun handleOAuthCallback(callbackUri: String): Result<GitHubAuthResult> = runCatching {
        val session = _pendingPkceSession.value
            ?: error("No active Browser OAuth PKCE session waiting for callback.")

        val uri = URI(callbackUri)
        val expectedUri = URI(session.redirectUri)
        require(
            uri.scheme.equals(expectedUri.scheme, ignoreCase = true) &&
                uri.host.equals(expectedUri.host, ignoreCase = true) &&
                (uri.path ?: "") == (expectedUri.path ?: "")
        ) {
            "OAuth callback URI does not match configured redirect URI."
        }

        val params = parseQueryParams(uri.rawQuery.orEmpty())
        val errorCode = params["error"]
        if (!errorCode.isNullOrBlank()) {
            val desc = params["error_description"] ?: errorCode
            _pendingPkceSession.value = null
            _lastOAuthEventMessage.value = "OAuth denied: $desc"
            error("GitHub OAuth failed: $desc")
        }

        val returnedState = params["state"].orEmpty()
        require(returnedState.isNotEmpty() && constantTimeEquals(returnedState, session.state)) {
            "OAuth state mismatch (CSRF check failed)."
        }

        val code = params["code"].orEmpty()
        require(code.isNotEmpty()) { "OAuth callback did not contain an authorization code." }

        val exchangeBody = JsonObject(
            mapOf(
                "client_id" to JsonPrimitive(session.clientId),
                "code" to JsonPrimitive(code),
                "redirect_uri" to JsonPrimitive(session.redirectUri),
                "code_verifier" to JsonPrimitive(session.codeVerifier)
            )
        )
        val (jsonEl, _) = apiClient.postFormOrJsonToOAuth("login/oauth/access_token", exchangeBody).getOrThrow()
        val obj = jsonEl.jsonObject
        obj["error"]?.jsonPrimitive?.contentOrNull?.let { oauthErr ->
            val errDesc = obj["error_description"]?.jsonPrimitive?.contentOrNull ?: oauthErr
            error("OAuth token exchange error: $errDesc")
        }

        val accessToken = obj["access_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
        require(accessToken.isNotBlank()) { "GitHub OAuth response did not include access_token." }
        val refreshToken = obj["refresh_token"]?.jsonPrimitive?.contentOrNull
        val expiresIn = obj["expires_in"]?.jsonPrimitive?.longOrNull
        val returnedScopes = obj["scope"]?.jsonPrimitive?.contentOrNull
            ?.split(',', ' ')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
            .ifEmpty { session.scopes }

        _pendingPkceSession.value = null
        val result = persistValidatedToken(
            rawAccessToken = accessToken,
            rawRefreshToken = refreshToken,
            expiresInSeconds = expiresIn,
            authMethod = GitHubAuthMethod.BROWSER_OAUTH,
            fallbackScopes = returnedScopes,
            oauthClientId = session.clientId
        ).getOrThrow()
        _lastOAuthEventMessage.value = "Connected as @${result.profile.login}"
        result
    }

    fun clearPendingOAuthEventMessage() {
        _lastOAuthEventMessage.value = null
    }

    /**
     * Starts GitHub Device Authorization Flow (no client secret needed).
     */
    suspend fun requestDeviceCode(
        clientId: String,
        scopes: List<String> = DEFAULT_OAUTH_SCOPES
    ): Result<GitHubDeviceCodeResponse> = runCatching {
        val cleanClientId = clientId.trim()
        require(cleanClientId.isNotEmpty()) { "OAuth Client ID is required for GitHub Device Flow." }
        val body = JsonObject(
            mapOf(
                "client_id" to JsonPrimitive(cleanClientId),
                "scope" to JsonPrimitive(scopes.joinToString(" "))
            )
        )
        val (el, _) = apiClient.postFormOrJsonToOAuth("login/device/code", body).getOrThrow()
        val obj = el.jsonObject
        val deviceCode = obj["device_code"]?.jsonPrimitive?.contentOrNull
            ?: error("Missing device_code from GitHub.")
        val userCode = obj["user_code"]?.jsonPrimitive?.contentOrNull
            ?: error("Missing user_code from GitHub.")
        val verificationUri = obj["verification_uri"]?.jsonPrimitive?.contentOrNull
            ?: "https://github.com/login/device"
        val expiresIn = obj["expires_in"]?.jsonPrimitive?.intOrNull ?: 900
        val interval = obj["interval"]?.jsonPrimitive?.intOrNull ?: 5
        GitHubDeviceCodeResponse(
            deviceCode = deviceCode,
            userCode = userCode,
            verificationUri = verificationUri,
            expiresInSeconds = expiresIn,
            intervalSeconds = interval.coerceAtLeast(1)
        )
    }

    /**
     * Polls GitHub Device Flow token endpoint until authorization succeeds, fails, or expires.
     * Complies with RFC 8628 with strict 5-second interval increments on slow_down.
     */
    suspend fun pollDeviceAccessToken(
        clientId: String,
        deviceCode: String,
        initialIntervalSeconds: Int = 5,
        expiresInSeconds: Int = 900,
        maxAttempts: Int = 60,
        delayProvider: suspend (Long) -> Unit = { ms -> delay(ms) }
    ): Result<GitHubAuthResult> = runCatching {
        val cleanClientId = clientId.trim()
        val cleanDeviceCode = deviceCode.trim()
        require(cleanClientId.isNotEmpty() && cleanDeviceCode.isNotEmpty()) { "Client ID and device code are required." }
        var intervalSec = initialIntervalSeconds.coerceAtLeast(1)
        val startTimeMs = System.currentTimeMillis()
        val maxDurationMs = expiresInSeconds.coerceAtLeast(1) * 1000L
        var simulatedElapsedMs = 0L

        repeat(maxAttempts) { attempt ->
            val elapsedMs = maxOf(System.currentTimeMillis() - startTimeMs, simulatedElapsedMs)
            if (elapsedMs >= maxDurationMs) {
                error("Device code expired before authorization completed.")
            }
            if (attempt > 0) {
                val waitMs = intervalSec * 1000L
                delayProvider(waitMs)
                simulatedElapsedMs += waitMs
                val afterWaitElapsed = maxOf(System.currentTimeMillis() - startTimeMs, simulatedElapsedMs)
                if (afterWaitElapsed >= maxDurationMs) {
                    error("Device code expired before authorization completed.")
                }
            }
            val body = JsonObject(
                mapOf(
                    "client_id" to JsonPrimitive(cleanClientId),
                    "device_code" to JsonPrimitive(cleanDeviceCode),
                    "grant_type" to JsonPrimitive("urn:ietf:params:oauth:grant-type:device_code")
                )
            )
            val (el, _) = apiClient.postFormOrJsonToOAuth("login/oauth/access_token", body).getOrThrow()
            val obj = el.jsonObject
            val token = obj["access_token"]?.jsonPrimitive?.contentOrNull
            if (!token.isNullOrBlank()) {
                val refreshToken = obj["refresh_token"]?.jsonPrimitive?.contentOrNull
                val expiresIn = obj["expires_in"]?.jsonPrimitive?.longOrNull
                val scopeList = obj["scope"]?.jsonPrimitive?.contentOrNull
                    ?.split(',', ' ')
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    .orEmpty()
                return@runCatching persistValidatedToken(
                    rawAccessToken = token,
                    rawRefreshToken = refreshToken,
                    expiresInSeconds = expiresIn,
                    authMethod = GitHubAuthMethod.DEVICE_FLOW,
                    fallbackScopes = scopeList,
                    oauthClientId = cleanClientId
                ).getOrThrow()
            }
            val err = obj["error"]?.jsonPrimitive?.contentOrNull.orEmpty()
            when (err) {
                "authorization_pending" -> Unit
                "slow_down" -> {
                    val serverInterval = obj["interval"]?.jsonPrimitive?.intOrNull
                    intervalSec = if (serverInterval != null && serverInterval > intervalSec) {
                        serverInterval
                    } else {
                        intervalSec + 5
                    }
                }
                "expired_token" -> error("Device code expired before authorization completed.")
                "access_denied" -> error("User canceled or denied GitHub device authorization.")
                else -> {
                    val desc = obj["error_description"]?.jsonPrimitive?.contentOrNull ?: "Device flow error: $err"
                    error(GitHubSecretRedactor.redact(desc))
                }
            }
        }
        error("Timed out waiting for GitHub device authorization.")
    }

    /**
     * Connects using a Fine-Grained PAT or Classic PAT by validating directly with GET /user.
     */
    suspend fun connectWithPat(rawToken: String): Result<GitHubAuthResult> = runCatching {
        val trimmed = rawToken.trim()
        require(trimmed.isNotEmpty()) { "GitHub token cannot be empty." }
        persistValidatedToken(
            rawAccessToken = trimmed,
            rawRefreshToken = null,
            expiresInSeconds = null,
            authMethod = GitHubAuthMethod.PAT,
            fallbackScopes = if (trimmed.startsWith("github_pat_")) listOf("fine-grained") else emptyList(),
            oauthClientId = ""
        ).getOrThrow()
    }

    /**
     * Validates the currently active stored token against GET /user.
     * Marks account as REVOKED or EXPIRED cleanly on 401 without looping.
     */
    suspend fun verifyActiveAccount(): Result<GitHubUserProfile> = runCatching {
        val (active, token) = requireActiveCredentials()
        val res = apiClient.getJson("user", token)
        if (res.isFailure) {
            val ex = res.exceptionOrNull()
            if (ex is GitHubException && ex.errorType == GitHubHttpErrorType.UNAUTHORIZED) {
                accountDao.upsert(
                    active.copy(
                        isConnected = false,
                        statusMessage = GitHubAccountStatus.REVOKED.label,
                        lastVerifiedAt = System.currentTimeMillis()
                    )
                )
            }
            throw ex ?: IllegalStateException("GitHub verification failed.")
        }
        val (userJson, httpResp) = res.getOrThrow()
        val profile = parseUserProfile(userJson.jsonObject)
        val scopes = httpResp.oauthScopes.ifEmpty {
            active.scopesCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        }
        accountDao.upsert(
            active.copy(
                login = profile.login,
                displayName = profile.name,
                email = profile.email,
                avatarUrl = profile.avatarUrl,
                profileUrl = profile.htmlUrl,
                scopesCsv = scopes.joinToString(","),
                isConnected = true,
                statusMessage = GitHubAccountStatus.CONNECTED.label,
                lastVerifiedAt = System.currentTimeMillis()
            )
        )
        profile
    }

    /**
     * Refreshes an expiring OAuth/GitHub App user token when a Keystore refresh token & clientId exist.
     */
    suspend fun refreshTokenIfSupported(accountId: String, clientId: String): Result<GitHubAuthResult> = runCatching {
        val account = accountDao.getById(accountId) ?: error("GitHub account not found.")
        val refreshToken = tokenStore.retrieveToken(refreshKeyId(tokenKeyFor(account.id)))
        require(refreshToken.isNotBlank()) { "No refresh token stored for @${account.login}. Re-authenticate to obtain a new token." }
        val cleanClientId = clientId.trim().ifEmpty { account.clientId.trim() }
        require(cleanClientId.isNotEmpty()) { "OAuth Client ID is required to refresh token." }

        val body = JsonObject(
            mapOf(
                "client_id" to JsonPrimitive(cleanClientId),
                "grant_type" to JsonPrimitive("refresh_token"),
                "refresh_token" to JsonPrimitive(refreshToken)
            )
        )
        val (el, _) = apiClient.postFormOrJsonToOAuth("login/oauth/access_token", body).getOrThrow()
        val obj = el.jsonObject
        obj["error"]?.jsonPrimitive?.contentOrNull?.let { err ->
            error(obj["error_description"]?.jsonPrimitive?.contentOrNull ?: err)
        }
        val newAccess = obj["access_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
        require(newAccess.isNotBlank()) { "Refresh response did not contain a new access_token." }
        val newRefresh = obj["refresh_token"]?.jsonPrimitive?.contentOrNull ?: refreshToken
        val expiresIn = obj["expires_in"]?.jsonPrimitive?.longOrNull
        val existingScopes = account.scopesCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        persistValidatedToken(
            rawAccessToken = newAccess,
            rawRefreshToken = newRefresh,
            expiresInSeconds = expiresIn,
            authMethod = runCatching { GitHubAuthMethod.valueOf(account.authMethod) }.getOrDefault(GitHubAuthMethod.BROWSER_OAUTH),
            fallbackScopes = existingScopes,
            oauthClientId = cleanClientId
        ).getOrThrow()
    }

    suspend fun switchActiveAccount(accountId: String): Result<GitHubAccountEntity> = runCatching {
        val target = accountDao.getById(accountId) ?: error("GitHub account not found.")
        val now = System.currentTimeMillis()
        accountDao.deactivateOthers(accountId)
        accountDao.activateAccount(accountId, now)
        target.copy(isConnected = true, statusMessage = GitHubAccountStatus.CONNECTED.label, lastVerifiedAt = now)
    }

    suspend fun disconnectAccount(accountId: String) {
        val keyId = tokenKeyFor(accountId)
        tokenStore.deleteToken(keyId)
        tokenStore.deleteToken(refreshKeyId(keyId))
        accountDao.deleteById(accountId)
        _pendingPkceSession.value = null
        val remaining = accountDao.getAll()
        if (remaining.isNotEmpty() && remaining.none { it.isConnected }) {
            val nextId = remaining.first().id
            accountDao.deactivateOthers(nextId)
            accountDao.activateAccount(nextId, System.currentTimeMillis())
        }
    }

    suspend fun logoutAllAccounts() {
        val allAccounts = accountDao.getAll()
        allAccounts.forEach { acct ->
            val keyId = tokenKeyFor(acct.id)
            tokenStore.deleteToken(keyId)
            tokenStore.deleteToken(refreshKeyId(keyId))
        }
        accountDao.clearAll()
        _pendingPkceSession.value = null
        _lastOAuthEventMessage.value = null
    }

    /**
     * Evaluates 401 responses from any manager call so revoked/expired accounts are flagged accurately.
     */
    suspend fun handlePossibleUnauthorized(error: Throwable) {
        if (error is GitHubException && error.errorType == GitHubHttpErrorType.UNAUTHORIZED) {
            val active = accountDao.getActive() ?: return
            accountDao.upsert(
                active.copy(
                    isConnected = false,
                    statusMessage = GitHubAccountStatus.REVOKED.label,
                    lastVerifiedAt = System.currentTimeMillis()
                )
            )
        }
    }

    private suspend fun persistValidatedToken(
        rawAccessToken: String,
        rawRefreshToken: String?,
        expiresInSeconds: Long?,
        authMethod: GitHubAuthMethod,
        fallbackScopes: List<String>,
        oauthClientId: String
    ): Result<GitHubAuthResult> = runCatching {
        val (userJson, httpResp) = apiClient.getJson("user", rawAccessToken).getOrThrow()
        val profile = parseUserProfile(userJson.jsonObject)
        val grantedScopes = httpResp.oauthScopes.ifEmpty { fallbackScopes }
        val now = System.currentTimeMillis()
        val expiresAtMs = expiresInSeconds?.takeIf { it > 0 }?.let { now + it * 1000L }

        val existing = accountDao.getByLogin(profile.login)
        val accountId = existing?.id ?: UUID.randomUUID().toString()
        val tokenKeyId = tokenKeyFor(accountId)

        val stored = tokenStore.storeToken(tokenKeyId, rawAccessToken)
        check(stored) { "Unable to encrypt GitHub token in Android Keystore." }
        if (!rawRefreshToken.isNullOrBlank()) {
            tokenStore.storeToken(refreshKeyId(tokenKeyId), rawRefreshToken)
        }

        val entity = GitHubAccountEntity(
            id = accountId,
            login = profile.login,
            displayName = profile.name,
            email = profile.email,
            avatarUrl = profile.avatarUrl,
            profileUrl = profile.htmlUrl,
            authMethod = authMethod.name,
            scopesCsv = grantedScopes.joinToString(","),
            clientId = oauthClientId,
            maskedTokenPreview = maskTokenPreview(rawAccessToken),
            tokenExpiresAt = expiresAtMs,
            isConnected = true,
            statusMessage = GitHubAccountStatus.CONNECTED.label,
            lastVerifiedAt = now,
            createdAt = existing?.createdAt ?: now
        )
        accountDao.deactivateOthers(accountId)
        accountDao.upsert(entity)
        GitHubAuthResult(
            accountId = accountId,
            profile = profile,
            authMethod = authMethod,
            scopes = grantedScopes,
            expiresAtMs = expiresAtMs
        )
    }

    private fun parseUserProfile(obj: JsonObject): GitHubUserProfile {
        val login = obj["login"]?.jsonPrimitive?.contentOrNull.orEmpty()
        require(login.isNotBlank()) { "GitHub user profile missing login." }
        return GitHubUserProfile(
            id = obj["id"]?.jsonPrimitive?.longOrNull ?: 0L,
            login = login,
            name = obj["name"]?.jsonPrimitive?.contentOrNull ?: login,
            email = obj["email"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            avatarUrl = obj["avatar_url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull ?: "https://github.com/$login"
        )
    }

    private fun tokenKeyFor(accountId: String): String = "github_token_$accountId"

    private fun refreshKeyId(tokenKeyId: String): String = "${tokenKeyId}_refresh"

    private fun maskTokenPreview(rawToken: String): String {
        val clean = rawToken.trim()
        return if (clean.length <= 8) "****" else "${clean.take(4)}...${clean.takeLast(4)}"
    }

    companion object {
        const val DEFAULT_REDIRECT_URI = ""
        val DEFAULT_OAUTH_SCOPES = listOf("repo", "read:user", "workflow", "gist")

        fun isValidAppLinkRedirectUri(uriString: String): Boolean {
            if (uriString.isBlank()) return false
            val parsed = runCatching { URI(uriString.trim()) }.getOrNull() ?: return false
            val scheme = parsed.scheme.orEmpty().lowercase()
            val host = parsed.host.orEmpty().lowercase()
            val path = parsed.path.orEmpty()
            return scheme == "https" &&
                host.isNotBlank() &&
                host != "localhost" &&
                !host.startsWith("127.") &&
                path.startsWith("/github/oauth/callback")
        }

        fun sha256Base64Url(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(input.toByteArray(StandardCharsets.US_ASCII))
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
        }

        fun generateRandomUrlSafeString(byteCount: Int): String {
            val bytes = ByteArray(byteCount)
            SecureRandom().nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        fun parseQueryParams(rawQuery: String): Map<String, String> {
            if (rawQuery.isBlank()) return emptyMap()
            return rawQuery.split('&').mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) null
                else {
                    val key = java.net.URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8.name())
                    val value = java.net.URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8.name())
                    key to value
                }
            }.toMap()
        }

        private fun constantTimeEquals(a: String, b: String): Boolean {
            if (a.length != b.length) return false
            var diff = 0
            for (i in a.indices) {
                diff = diff or (a[i].code xor b[i].code)
            }
            return diff == 0
        }
    }
}
