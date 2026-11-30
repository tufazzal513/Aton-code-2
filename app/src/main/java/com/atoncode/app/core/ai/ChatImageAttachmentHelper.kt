package com.atoncode.app.core.ai

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.ProviderEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID

data class ImageSupportAssessment(
    val isSupported: Boolean,
    val reason: String
)

object ChatImageAttachmentHelper {

    const val MAX_IMAGE_BYTES = 5 * 1024 * 1024 // 5 MB per image
    const val MAX_IMAGES_PER_MESSAGE = 4

    val SUPPORTED_MIME_TYPES = setOf(
        "image/jpeg",
        "image/jpg",
        "image/png",
        "image/webp",
        "image/gif"
    )

    fun assessImageSupport(
        provider: ProviderEntity?,
        model: ModelEntity?,
        modelId: String,
        adapterCapabilities: ProviderCapabilities?
    ): ImageSupportAssessment {
        if (provider == null) {
            return ImageSupportAssessment(false, "Select an active provider before attaching images.")
        }
        val cleanModel = modelId.trim().lowercase()
        if (cleanModel.isBlank()) {
            return ImageSupportAssessment(false, "Select a model before attaching images.")
        }

        // Explicit model capability takes highest precedence
        if (model?.supportsImageInput == false) {
            return ImageSupportAssessment(false, "Model '${model.modelId}' does not support image input.")
        }
        if (model?.supportsImageInput == true) {
            return ImageSupportAssessment(true, "Model '${model.modelId}' supports image input.")
        }

        // Explicit known text-only models must never pretend to analyze images
        if (isKnownTextOnlyModel(provider.id, cleanModel)) {
            return ImageSupportAssessment(false, "'$modelId' is a text-only model and does not support image input.")
        }

        // Provider-level capability check
        if (adapterCapabilities?.supportsImageInput == true) {
            return ImageSupportAssessment(true, "${provider.name} supports multimodal image input.")
        }

        // Known multimodal OpenAI official models when model list wasn't enriched with modality metadata
        if (provider.id == "openai" && isKnownOpenAiVisionModel(cleanModel)) {
            return ImageSupportAssessment(true, "OpenAI '$modelId' supports vision input.")
        }

        return ImageSupportAssessment(
            false,
            "${provider.name} ($modelId) has not reported image input support. Switch to a vision-capable model (e.g. Gemini, Claude 3+, GPT-4o) or send text only."
        )
    }

    fun validateImageBytes(
        bytes: ByteArray,
        mimeType: String?,
        displayName: String = "image"
    ): Result<String> {
        val normalizedMime = mimeType?.trim()?.lowercase().orEmpty()
        val canonicalMime = if (normalizedMime == "image/jpg") "image/jpeg" else normalizedMime
        if (canonicalMime !in SUPPORTED_MIME_TYPES) {
            return Result.failure(
                IllegalArgumentException(
                    "Unsupported image format '${mimeType ?: "unknown"}' for '$displayName'. Supported formats: JPEG, PNG, WebP, GIF."
                )
            )
        }
        if (bytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("Selected image '$displayName' is empty."))
        }
        if (bytes.size > MAX_IMAGE_BYTES) {
            val mb = String.format("%.1f", bytes.size / (1024f * 1024f))
            return Result.failure(
                IllegalArgumentException(
                    "Image '$displayName' is ${mb} MB, which exceeds the 5.0 MB per-image limit."
                )
            )
        }
        return Result.success(canonicalMime)
    }

    suspend fun loadFromUri(context: Context, uri: Uri): Result<ChatImageAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri)
            val displayName = queryDisplayName(resolver, uri) ?: uri.lastPathSegment ?: "image"

            val bytes = resolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_IMAGE_BYTES + 1024) {
                        throw IllegalArgumentException("Image '$displayName' exceeds the 5.0 MB per-image size limit.")
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            } ?: throw IllegalArgumentException("Unable to read image '$displayName'.")

            val validMime = validateImageBytes(bytes, mimeType, displayName).getOrThrow()
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            ChatImageAttachment(
                id = UUID.randomUUID().toString(),
                displayName = displayName,
                mimeType = validMime,
                base64Data = b64,
                sizeBytes = bytes.size.toLong(),
                localUriString = uri.toString()
            )
        }
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? {
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull()
    }

    private fun isKnownTextOnlyModel(providerId: String, lowerModelId: String): Boolean {
        if (providerId == "perplexity") return true
        if (lowerModelId.startsWith("gpt-3.5")) return true
        if (lowerModelId.startsWith("o1-mini")) return true
        if (lowerModelId.contains("deepseek-chat") || lowerModelId.contains("deepseek-reasoner")) return true
        if (lowerModelId.contains("codestral") || lowerModelId.contains("mistral-small") || lowerModelId.contains("llama-3.1-8b")) return true
        return false
    }

    private fun isKnownOpenAiVisionModel(lowerModelId: String): Boolean {
        return lowerModelId.startsWith("gpt-4o") ||
            lowerModelId.startsWith("gpt-4.1") ||
            lowerModelId.startsWith("gpt-4-turbo") ||
            lowerModelId.startsWith("gpt-5") ||
            lowerModelId.startsWith("o3") ||
            lowerModelId.startsWith("o4")
    }
}
