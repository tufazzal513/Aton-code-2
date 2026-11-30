package com.atoncode.app.core.ai

import com.atoncode.app.domain.model.ApiProtocol
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI

data class EndpointValidationResult(
    val isValid: Boolean,
    val normalizedUrl: String = "",
    val errorMessage: String? = null,
    val securityWarning: String? = null,
    val isLocalHost: Boolean = false
)

data class ProviderConfigValidationResult(
    val isValid: Boolean,
    val errors: List<String> = emptyList(),
    val endpointValidation: EndpointValidationResult
)

object ProviderValidator {

    private val json = Json { ignoreUnknownKeys = true }

    fun validateEndpoint(
        rawUrl: String,
        allowInsecureHttpForRemote: Boolean = false
    ): EndpointValidationResult {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) {
            return EndpointValidationResult(false, errorMessage = "Endpoint URL is required.")
        }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return EndpointValidationResult(false, errorMessage = "Malformed URL syntax.")

        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()

        if (scheme !in setOf("http", "https")) {
            return EndpointValidationResult(false, errorMessage = "URL must start with https:// or http://.")
        }
        if (host.isBlank()) {
            return EndpointValidationResult(false, errorMessage = "Endpoint URL must contain a valid hostname.")
        }

        val local = isTrustedLocalHost(host)
        if (scheme == "http") {
            if (local) {
                return EndpointValidationResult(
                    isValid = true,
                    normalizedUrl = trimmed,
                    isLocalHost = true,
                    securityWarning = "Unencrypted HTTP is active for local network host '$host'. Only use on trusted devices/LAN."
                )
            }
            if (!allowInsecureHttpForRemote) {
                return EndpointValidationResult(
                    isValid = false,
                    normalizedUrl = trimmed,
                    isLocalHost = false,
                    errorMessage = "HTTPS is required for non-local endpoints. Enable 'Allow insecure HTTP' only for trusted dev servers."
                )
            }
            return EndpointValidationResult(
                isValid = true,
                normalizedUrl = trimmed,
                isLocalHost = false,
                securityWarning = "Warning: HTTP sends API keys and prompts without TLS encryption."
            )
        }

        return EndpointValidationResult(
            isValid = true,
            normalizedUrl = trimmed,
            isLocalHost = local
        )
    }

    fun isTrustedLocalHost(host: String): Boolean {
        val h = host.trim().lowercase().removePrefix("[").removeSuffix("]")
        if (h == "localhost" || h == "127.0.0.1" || h == "::1" || h == "10.0.2.2") return true
        if (h.endsWith(".local")) return true
        if (h.startsWith("10.") || h.startsWith("192.168.")) return true
        if (h.startsWith("172.")) {
            val second = h.removePrefix("172.").substringBefore('.').toIntOrNull()
            if (second != null && second in 16..31) return true
        }
        return false
    }

    fun validateProviderConfig(
        name: String,
        baseUrl: String,
        protocol: ApiProtocol,
        defaultModelId: String,
        customModelId: String,
        supportsModelDiscovery: Boolean,
        allowInsecureHttp: Boolean,
        customHeadersInput: String
    ): ProviderConfigValidationResult {
        val errors = mutableListOf<String>()
        if (name.trim().isEmpty()) {
            errors.add("Provider name cannot be blank.")
        }
        val endpointResult = validateEndpoint(baseUrl, allowInsecureHttpForRemote = allowInsecureHttp)
        if (!endpointResult.isValid) {
            errors.add(endpointResult.errorMessage ?: "Invalid endpoint URL.")
        }
        if (parseCustomHeaders(customHeadersInput).isFailure) {
            errors.add("Custom headers must be valid JSON object or 'Key: Value' lines without control characters.")
        }
        if (!supportsModelDiscovery && defaultModelId.isBlank() && customModelId.isBlank()) {
            errors.add("Enter a model ID because ${protocol.label} or this provider requires manual model entry.")
        }
        return ProviderConfigValidationResult(
            isValid = errors.isEmpty(),
            errors = errors,
            endpointValidation = endpointResult
        )
    }

    fun parseCustomHeaders(raw: String): Result<Map<String, String>> = runCatching {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return@runCatching emptyMap()

        val map = linkedMapOf<String, String>()
        if (trimmed.startsWith("{")) {
            val obj = json.decodeFromString(JsonObject.serializer(), trimmed)
            obj.forEach { (k, v) ->
                val key = k.trim()
                val value = v.jsonPrimitive.content.trim()
                validateHeaderPair(key, value)
                map[key] = value
            }
        } else {
            trimmed.lines().filter { it.isNotBlank() }.forEach { line ->
                val idx = line.indexOf(':')
                require(idx > 0) { "Header line missing ':' separator" }
                val key = line.substring(0, idx).trim()
                val value = line.substring(idx + 1).trim()
                validateHeaderPair(key, value)
                map[key] = value
            }
        }
        map
    }

    fun formatHeadersForStorage(raw: String): String {
        val parsed = parseCustomHeaders(raw).getOrNull() ?: return ""
        if (parsed.isEmpty()) return ""
        val entries = parsed.entries.joinToString(",") { (k, v) ->
            "\"${escapeJson(k)}\":\"${escapeJson(v)}\""
        }
        return "{$entries}"
    }

    private fun validateHeaderPair(key: String, value: String) {
        require(key.isNotBlank()) { "Header name cannot be blank" }
        require(!key.contains(':') && key.none { it.code < 0x20 || it.code == 0x7F }) { "Invalid header name" }
        require(value.none { it.code < 0x20 || it.code == 0x7F }) { "Invalid header value" }
    }

    private fun escapeJson(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"")

    fun maskApiKey(rawKey: String): String {
        val trimmed = rawKey.trim()
        if (trimmed.length <= 8) return "••••••••"
        val prefix = trimmed.take(4)
        val suffix = trimmed.takeLast(4)
        return "$prefix••••$suffix"
    }
}
