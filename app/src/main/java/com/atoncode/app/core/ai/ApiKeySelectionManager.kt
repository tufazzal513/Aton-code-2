package com.atoncode.app.core.ai

import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.domain.model.ConnectionStatus
import java.time.Instant
import java.time.ZoneId

data class KeySelectionOutcome(
    val selectedKey: ApiKeyMetadataEntity?,
    val fallbackNotice: String? = null,
    val blockedReason: String? = null
)

/**
 * Pure-Kotlin API key selection and automatic fallback manager.
 *
 * Rules:
 * - Respects manual/preferred key selection when healthy.
 * - Flags rate-limited / quota-exhausted keys until the next local day.
 * - Never falls back on invalid/expired credentials (401/400 failures).
 * - Prevents infinite retries via attemptedKeyIds.
 */
class ApiKeySelectionManager(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val zoneId: () -> ZoneId = { ZoneId.systemDefault() }
) {
    fun nextLocalMidnightMs(fromMs: Long = clockMs()): Long {
        val zone = zoneId()
        return Instant.ofEpochMilli(fromMs)
            .atZone(zone)
            .toLocalDate()
            .plusDays(1)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()
    }

    fun formatShortKeyMask(failedKey: ApiKeyMetadataEntity?, rawKey: String? = null): String {
        val secret = rawKey?.trim().orEmpty()
        if (secret.length > 7) {
            return "${secret.take(3)}...${secret.takeLast(4)}"
        }
        if (secret.isNotEmpty()) return "***"
        val preview = failedKey?.maskedPreview?.trim().orEmpty()
        if (preview.isEmpty()) return "no-key"
        return preview.replace("••••", "...")
    }

    fun formatSwitchNotice(
        providerName: String,
        failedKey: ApiKeyMetadataEntity?,
        rawFailedKey: String? = null
    ): String {
        val mask = formatShortKeyMask(failedKey, rawFailedKey)
        return "$providerName ($mask) reached its limit - switched to the next key"
    }

    fun selectInitialKey(
        keys: List<ApiKeyMetadataEntity>,
        preferredKeyId: String? = null,
        attemptedKeyIds: Set<String> = emptySet()
    ): KeySelectionOutcome {
        val now = clockMs()
        val enabled = keys.filter { it.isEnabled && it.id !in attemptedKeyIds }
        if (enabled.isEmpty()) {
            return KeySelectionOutcome(null, blockedReason = "No enabled API keys available.")
        }

        val healthy = enabled.filter { it.cooldownUntilMs <= now }
        if (healthy.isEmpty()) {
            val earliest = enabled.minByOrNull { it.cooldownUntilMs }
            val waitSec = earliest?.let { ((it.cooldownUntilMs - now) / 1000L).coerceAtLeast(1L) } ?: 30L
            return KeySelectionOutcome(
                selectedKey = null,
                blockedReason = "All enabled keys are temporarily rate-limited. Try again in ${waitSec}s."
            )
        }

        if (!preferredKeyId.isNullOrBlank()) {
            healthy.firstOrNull { it.id == preferredKeyId }?.let {
                return KeySelectionOutcome(it)
            }
        }

        val selected = healthy.firstOrNull { it.isDefault } ?: healthy.first()
        return KeySelectionOutcome(selected)
    }

    fun selectNextFallbackKey(
        keys: List<ApiKeyMetadataEntity>,
        failedKey: ApiKeyMetadataEntity,
        error: ProviderError,
        autoFallbackEnabled: Boolean,
        attemptedKeyIds: Set<String>,
        providerName: String? = null,
        rawFailedKey: String? = null
    ): KeySelectionOutcome {
        if (!autoFallbackEnabled) {
            return KeySelectionOutcome(
                selectedKey = null,
                blockedReason = "Automatic key fallback is disabled (${error.message})."
            )
        }
        if (!error.isLimitOrQuotaError()) {
            return KeySelectionOutcome(
                selectedKey = null,
                blockedReason = "Fallback skipped for non-retryable error (${error.type.userTitle}): ${error.message}"
            )
        }

        val updatedAttempted = attemptedKeyIds + failedKey.id
        val next = selectInitialKey(
            keys = keys.filter { it.providerId == failedKey.providerId },
            preferredKeyId = null,
            attemptedKeyIds = updatedAttempted
        )
        if (next.selectedKey == null) {
            return KeySelectionOutcome(
                selectedKey = null,
                blockedReason = next.blockedReason ?: "No alternate healthy API keys remaining for fallback."
            )
        }

        val notice = if (!providerName.isNullOrBlank()) {
            formatSwitchNotice(providerName, failedKey, rawFailedKey)
        } else {
            "${failedKey.label} (${failedKey.maskedPreview}) reached its limit - switched to ${next.selectedKey.label} (${next.selectedKey.maskedPreview})"
        }

        return KeySelectionOutcome(
            selectedKey = next.selectedKey,
            fallbackNotice = notice
        )
    }

    fun applyFailureMetadata(
        key: ApiKeyMetadataEntity,
        error: ProviderError
    ): ApiKeyMetadataEntity {
        val now = clockMs()
        val newFailures = key.failureCount + 1
        val isLimitError = error.isLimitOrQuotaError()
        val cooldownUntil = if (isLimitError) nextLocalMidnightMs(now) else 0L
        return key.copy(
            connectionStatus = error.type.connectionStatus.name,
            lastError = error.message,
            lastErrorType = error.type.name,
            failureCount = newFailures,
            cooldownUntilMs = cooldownUntil
        )
    }

    fun applySuccessMetadata(key: ApiKeyMetadataEntity): ApiKeyMetadataEntity {
        return key.copy(
            connectionStatus = ConnectionStatus.CONNECTED.name,
            lastError = null,
            lastErrorType = null,
            failureCount = 0,
            cooldownUntilMs = 0L,
            lastUsedAt = clockMs()
        )
    }
}
