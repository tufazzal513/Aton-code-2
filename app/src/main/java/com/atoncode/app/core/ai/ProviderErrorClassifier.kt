package com.atoncode.app.core.ai

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

object ProviderErrorClassifier {

    private val json = Json { ignoreUnknownKeys = true }

    fun classifyHttpError(
        httpCode: Int,
        bodyText: String?,
        retryAfterHeader: String? = null,
        isModelDiscoveryRequest: Boolean = false
    ): ProviderError {
        val parsedMsg = extractProviderErrorMessage(bodyText)
            ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            .orEmpty()
        val lower = parsedMsg.lowercase()
        val retryAfter = parseRetryAfterSeconds(retryAfterHeader)

        val type = when (httpCode) {
            400, 422 -> when {
                lower.contains("model") && (lower.contains("not found") || lower.contains("does not exist") || lower.contains("unsupported")) ->
                    ProviderErrorType.MODEL_UNAVAILABLE
                isToolUnsupportedPhrase(lower) ->
                    ProviderErrorType.UNSUPPORTED_TOOL_CALLING
                lower.contains("stream") && lower.contains("not supported") ->
                    ProviderErrorType.UNSUPPORTED_STREAMING
                else -> ProviderErrorType.BAD_REQUEST
            }
            401 -> when {
                lower.contains("expired") -> ProviderErrorType.EXPIRED_API_KEY
                else -> ProviderErrorType.INVALID_API_KEY
            }
            402 -> ProviderErrorType.QUOTA_EXCEEDED
            403 -> when {
                lower.contains("quota") || lower.contains("billing") || lower.contains("insufficient") ->
                    ProviderErrorType.QUOTA_EXCEEDED
                lower.contains("region") || lower.contains("rate") ->
                    ProviderErrorType.TEMPORARY_RESTRICTION
                else -> ProviderErrorType.FORBIDDEN
            }
            404 -> when {
                lower.contains("quota") || lower.contains("insufficient") -> ProviderErrorType.QUOTA_EXCEEDED
                lower.contains("rate limit") || lower.contains("rate_limit") -> ProviderErrorType.RATE_LIMITED
                isModelDiscoveryRequest -> ProviderErrorType.ENDPOINT_ERROR
                lower.contains("model") -> ProviderErrorType.MODEL_UNAVAILABLE
                else -> ProviderErrorType.ENDPOINT_ERROR
            }
            408 -> ProviderErrorType.TIMEOUT
            413 -> ProviderErrorType.PAYLOAD_TOO_LARGE
            429 -> when {
                lower.contains("insufficient") ||
                    lower.contains("quota") ||
                    lower.contains("credit") ||
                    lower.contains("billing") -> ProviderErrorType.QUOTA_EXCEEDED
                else -> ProviderErrorType.RATE_LIMITED
            }
            500, 502, 503, 504 -> when {
                lower.contains("quota") || lower.contains("insufficient") -> ProviderErrorType.QUOTA_EXCEEDED
                lower.contains("rate limit") || lower.contains("rate_limit") -> ProviderErrorType.RATE_LIMITED
                else -> ProviderErrorType.SERVER_ERROR
            }
            else -> when {
                lower.contains("quota") || lower.contains("insufficient") -> ProviderErrorType.QUOTA_EXCEEDED
                lower.contains("rate limit") || lower.contains("rate_limit") -> ProviderErrorType.RATE_LIMITED
                else -> ProviderErrorType.UNKNOWN
            }
        }

        val detail = if (parsedMsg.isNotBlank()) " $parsedMsg" else ""
        val friendly = when (type) {
            ProviderErrorType.INVALID_API_KEY -> "Invalid API key (HTTP $httpCode). Check your credentials in API Keys.$detail"
            ProviderErrorType.EXPIRED_API_KEY -> "API key has expired (HTTP $httpCode). Rotate or update your key.$detail"
            ProviderErrorType.FORBIDDEN -> "Access forbidden (HTTP 403). Verify key permissions or organization access.$detail"
            ProviderErrorType.BAD_REQUEST -> "Bad request (HTTP $httpCode).$detail"
            ProviderErrorType.MODEL_UNAVAILABLE -> "Selected model is unavailable or unsupported (HTTP $httpCode).$detail"
            ProviderErrorType.ENDPOINT_ERROR -> "Endpoint returned HTTP $httpCode. Verify Base URL and API protocol.$detail"
            ProviderErrorType.TIMEOUT -> "Provider request timed out (HTTP 408).$detail"
            ProviderErrorType.PAYLOAD_TOO_LARGE -> "Prompt or context exceeded provider payload limit (HTTP 413).$detail"
            ProviderErrorType.RATE_LIMITED -> {
                val waitHint = retryAfter?.let { " Retry after ${it}s." } ?: ""
                "Rate limit reached (HTTP $httpCode).$waitHint$detail"
            }
            ProviderErrorType.QUOTA_EXCEEDED -> "Provider quota or billing limit exceeded (HTTP $httpCode).$detail"
            ProviderErrorType.TEMPORARY_RESTRICTION -> "Temporary provider restriction on this key (HTTP $httpCode).$detail"
            ProviderErrorType.SERVER_ERROR -> "Provider server error (HTTP $httpCode). Try again shortly.$detail"
            ProviderErrorType.UNSUPPORTED_STREAMING -> "Endpoint does not support streaming responses.$detail"
            ProviderErrorType.UNSUPPORTED_TOOL_CALLING -> "Endpoint or model does not support native tool calling (HTTP $httpCode).$detail"
            else -> "Provider returned HTTP $httpCode.$detail"
        }.trim()

        return ProviderError(
            type = type,
            message = friendly,
            httpCode = httpCode,
            retryAfterSeconds = retryAfter
        )
    }

    fun isToolUnsupportedPhrase(lowerMsg: String): Boolean {
        if (lowerMsg.isBlank()) return false
        val hasToolTerm = lowerMsg.contains("tool_use") ||
            lowerMsg.contains("tool calling") ||
            lowerMsg.contains("tool-calling") ||
            lowerMsg.contains("function calling") ||
            lowerMsg.contains("function_call") ||
            lowerMsg.contains("tool_choice") ||
            lowerMsg.contains("tool choice") ||
            lowerMsg.contains("tools") ||
            lowerMsg.contains("tool")
        if (!hasToolTerm) return false
        return lowerMsg.contains("not support") ||
            lowerMsg.contains("unsupported") ||
            lowerMsg.contains("does not support") ||
            lowerMsg.contains("doesn't support") ||
            lowerMsg.contains("not enabled") ||
            lowerMsg.contains("not allowed") ||
            lowerMsg.contains("unknown field") ||
            lowerMsg.contains("unrecognized field") ||
            lowerMsg.contains("extra inputs are not permitted") ||
            lowerMsg.contains("invalid parameter")
    }

    fun sanitizeThrowableMessage(t: Throwable, fallback: String): String {
        val raw = t.message?.trim()
        val causeMsg = t.cause?.message?.trim()
        val cleanRaw = raw?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        val cleanCause = causeMsg?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        val chosen = cleanRaw ?: cleanCause
        if (chosen != null) return chosen
        val exName = t::class.java.simpleName.takeIf { it.isNotBlank() } ?: "Error"
        return "$fallback ($exName)"
    }

    fun sanitizeErrorString(raw: String?, fallback: String): String {
        val trimmed = raw?.trim()
        return trimmed?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) } ?: fallback
    }

    fun classifyThrowable(t: Throwable): ProviderError {
        val rawLower = t.message.orEmpty().lowercase()
        val type = when (t) {
            is SocketTimeoutException, is InterruptedIOException -> ProviderErrorType.TIMEOUT
            is UnknownHostException -> ProviderErrorType.DNS_ERROR
            is SSLException -> ProviderErrorType.SSL_ERROR
            is SerializationException -> ProviderErrorType.MALFORMED_JSON
            is IllegalArgumentException -> ProviderErrorType.ENDPOINT_ERROR
            else -> when {
                rawLower.contains("quota") || rawLower.contains("insufficient") -> ProviderErrorType.QUOTA_EXCEEDED
                rawLower.contains("rate limit") || rawLower.contains("rate_limit") -> ProviderErrorType.RATE_LIMITED
                else -> ProviderErrorType.NETWORK_ERROR
            }
        }
        val msg = when (type) {
            ProviderErrorType.TIMEOUT -> "Connection timed out while waiting for the provider (no data received in time). Slow or self-hosted servers may need a smaller prompt."
            ProviderErrorType.DNS_ERROR -> "Could not resolve provider hostname. Check internet connectivity and Base URL."
            ProviderErrorType.SSL_ERROR -> "TLS/SSL certificate validation failed. Ensure a valid HTTPS endpoint."
            ProviderErrorType.MALFORMED_JSON -> "Provider returned malformed JSON that could not be parsed."
            ProviderErrorType.ENDPOINT_ERROR -> sanitizeThrowableMessage(t, "Invalid provider endpoint configuration.")
            else -> sanitizeThrowableMessage(t, "Network communication failure.")
        }
        return ProviderError(type = type, message = msg)
    }

    fun parseRetryAfterSeconds(headerValue: String?): Long? {
        val raw = headerValue?.trim() ?: return null
        if (raw.isEmpty()) return null
        return raw.toLongOrNull()?.coerceIn(1L, 3600L)
    }

    fun extractProviderErrorMessage(bodyText: String?): String? {
        if (bodyText.isNullOrBlank()) return null
        val trimmed = bodyText.trim()
        if (!trimmed.startsWith("{")) return trimmed.take(240)
        return runCatching {
            val root = json.decodeFromString(JsonObject.serializer(), trimmed)
            val errObj = root["error"]?.jsonObject
            val msg = errObj?.get("message")?.jsonPrimitive?.contentOrNull
                ?: root["message"]?.jsonPrimitive?.contentOrNull
                ?: root["detail"]?.jsonPrimitive?.contentOrNull
            val code = errObj?.get("code")?.jsonPrimitive?.contentOrNull
                ?: errObj?.get("type")?.jsonPrimitive?.contentOrNull
            listOfNotNull(code, msg).joinToString(": ").ifBlank { null }?.take(280)
        }.getOrNull() ?: trimmed.take(200)
    }
}
