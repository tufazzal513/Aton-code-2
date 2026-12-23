package com.atoncode.app.domain.model

/**
 * Language the AI is asked to answer in (chat replies, summaries, agent prompts).
 * Pure Kotlin type shared by `core`, `data` and `feature`; persisted by its [code].
 */
enum class AiResponseLanguage(val code: String, val label: String) {
    AUTO("auto", "Auto"),
    ENGLISH("en", "English"),
    BENGALI("bn", "বাংলা");

    companion object {
        fun fromStored(raw: String?): AiResponseLanguage {
            val clean = raw?.trim()?.lowercase().orEmpty()
            return when (clean) {
                "en", "english" -> ENGLISH
                "bn", "bengali", "bangla", "বাংলা" -> BENGALI
                "auto", "" -> AUTO
                else -> entries.firstOrNull { it.name.equals(clean, ignoreCase = true) } ?: AUTO
            }
        }
    }
}
