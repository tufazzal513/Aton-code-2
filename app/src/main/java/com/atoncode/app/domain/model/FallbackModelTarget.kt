package com.atoncode.app.domain.model

import kotlinx.serialization.Serializable

/**
 * One entry in the user's fallback model order (persisted as JSON in preferences).
 * Pure Kotlin type shared by `core`, `data` and `feature`.
 */
@Serializable
data class FallbackModelTarget(
    val providerId: String,
    val providerName: String,
    val modelId: String
)
