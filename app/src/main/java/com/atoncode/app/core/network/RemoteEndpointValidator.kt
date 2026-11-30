package com.atoncode.app.core.network

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI

data class RemoteEndpointValidation(
    val isValid: Boolean,
    val normalizedUrl: String = "",
    val host: String = "",
    val isLocalOrPrivate: Boolean = false,
    val warning: String? = null,
    val errorMessage: String? = null
)

/**
 * Validates outbound HTTP(S) URLs for Web Search and remote MCP transports against SSRF,
 * unsafe URL schemes, embedded credentials, cloud metadata services, and unintended LAN targets.
 */
object RemoteEndpointValidator {

    private val BLOCKED_METADATA_HOSTS = setOf(
        "169.254.169.254",
        "metadata.google.internal",
        "metadata",
        "100.100.100.200"
    )

    fun validateHttpEndpoint(
        rawUrl: String,
        allowLocalNetwork: Boolean = false,
        requireHttpsForPublic: Boolean = true,
        resolveDns: Boolean = false
    ): RemoteEndpointValidation {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) {
            return RemoteEndpointValidation(false, errorMessage = "Endpoint URL cannot be blank.")
        }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return RemoteEndpointValidation(false, errorMessage = "Malformed URL syntax.")

        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme !in setOf("http", "https")) {
            return RemoteEndpointValidation(
                false,
                errorMessage = "Only http:// and https:// endpoints are allowed."
            )
        }
        if (!uri.rawUserInfo.isNullOrBlank()) {
            return RemoteEndpointValidation(
                false,
                errorMessage = "Embedded credentials (user:pass@) in URLs are not permitted."
            )
        }

        val host = uri.host?.lowercase()?.removePrefix("[")?.removeSuffix("]").orEmpty()
        if (host.isBlank()) {
            return RemoteEndpointValidation(false, errorMessage = "Endpoint URL must contain a valid hostname.")
        }

        if (host in BLOCKED_METADATA_HOSTS || host.startsWith("169.254.")) {
            return RemoteEndpointValidation(
                false,
                host = host,
                errorMessage = "Cloud metadata and link-local hosts are blocked for security."
            )
        }

        val literalPrivate = isPrivateOrLoopbackHostLiteral(host)
        val dnsPrivate = if (resolveDns && !literalPrivate) {
            runCatching {
                InetAddress.getAllByName(host).any { isPrivateOrLinkLocalAddress(it) }
            }.getOrDefault(false)
        } else {
            false
        }

        val isPrivate = literalPrivate || dnsPrivate
        if (isPrivate && !allowLocalNetwork) {
            return RemoteEndpointValidation(
                isValid = false,
                host = host,
                isLocalOrPrivate = true,
                errorMessage = "Loopback/private network hosts ('$host') are blocked unless Local Network access is explicitly enabled."
            )
        }

        if (scheme == "http") {
            if (!isPrivate && requireHttpsForPublic) {
                return RemoteEndpointValidation(
                    isValid = false,
                    host = host,
                    isLocalOrPrivate = false,
                    errorMessage = "HTTPS is required for public internet endpoints."
                )
            }
            return RemoteEndpointValidation(
                isValid = true,
                normalizedUrl = trimmed,
                host = host,
                isLocalOrPrivate = isPrivate,
                warning = "Unencrypted HTTP is active for local/LAN host '$host'. Only use on trusted networks."
            )
        }

        return RemoteEndpointValidation(
            isValid = true,
            normalizedUrl = trimmed,
            host = host,
            isLocalOrPrivate = isPrivate
        )
    }

    fun isPrivateOrLoopbackHostLiteral(rawHost: String): Boolean {
        val h = rawHost.trim().lowercase().removePrefix("[").removeSuffix("]")
        if (h.isEmpty()) return true
        if (h == "localhost" || h == "127.0.0.1" || h == "::1" || h == "0.0.0.0" || h == "10.0.2.2") {
            return true
        }
        if (h.endsWith(".local") || h.endsWith(".internal")) return true
        if (h.startsWith("127.") || h.startsWith("10.") || h.startsWith("192.168.") || h.startsWith("169.254.")) {
            return true
        }
        if (h.startsWith("172.")) {
            val second = h.removePrefix("172.").substringBefore('.').toIntOrNull()
            if (second != null && second in 16..31) return true
        }
        if (h.startsWith("fc") || h.startsWith("fd") || h.startsWith("fe80")) return true
        return false
    }

    fun isPrivateOrLinkLocalAddress(addr: InetAddress): Boolean {
        if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress || addr.isMulticastAddress) {
            return true
        }
        if (addr is Inet4Address) {
            val b = addr.address
            val first = b[0].toInt() and 0xFF
            val second = b[1].toInt() and 0xFF
            if (first == 100 && second in 64..127) return true // CGNAT
            if (first == 169 && second == 254) return true
        }
        if (addr is Inet6Address) {
            val b0 = addr.address[0].toInt() and 0xFF
            if ((b0 and 0xFE) == 0xFC) return true // ULA fc00::/7
        }
        return false
    }
}
