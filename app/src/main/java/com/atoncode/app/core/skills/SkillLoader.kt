package com.atoncode.app.core.skills

import com.atoncode.app.core.database.SkillEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Converts between Room [SkillEntity] and validated [ParsedSkill] objects, including Markdown imports.
 */
object SkillLoader {

    private val json = Json { ignoreUnknownKeys = true }

    fun fromEntity(entity: SkillEntity): ParsedSkill {
        val triggers = parseTriggersJson(entity.triggersJson)
        val format = runCatching { SkillSourceFormat.valueOf(entity.sourceFormat) }
            .getOrDefault(SkillSourceFormat.PLAIN)
        return ParsedSkill(
            id = entity.id,
            name = entity.name,
            description = entity.description,
            instructions = entity.instructions,
            sourceFormat = format,
            rawMarkdown = entity.rawMarkdown,
            priority = entity.priority.coerceIn(0, 100),
            triggers = triggers,
            tokenBudgetChars = entity.tokenBudgetChars.coerceIn(
                SkillValidator.MIN_BUDGET_CHARS,
                SkillValidator.MAX_BUDGET_CHARS
            )
        )
    }

    fun toEntity(
        parsed: ParsedSkill,
        isEnabled: Boolean = true,
        existingId: String? = null
    ): SkillEntity {
        val validation = SkillValidator.validate(parsed)
        val cleanTriggers = parsed.triggers.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        return SkillEntity(
            id = existingId?.takeIf { it.isNotBlank() }
                ?: parsed.id.takeIf { it.isNotBlank() }
                ?: "skill_${UUID.randomUUID().toString().take(8)}",
            name = parsed.name.trim(),
            description = parsed.description.trim(),
            instructions = parsed.instructions.trim(),
            isEnabled = isEnabled,
            sourceFormat = parsed.sourceFormat.name,
            rawMarkdown = parsed.rawMarkdown.trim(),
            priority = validation.normalizedPriority,
            triggersJson = json.encodeToString(cleanTriggers),
            tokenBudgetChars = validation.normalizedBudgetChars,
            isValid = validation.isValid,
            validationError = validation.errorSummary,
            updatedAt = System.currentTimeMillis()
        )
    }

    fun importMarkdown(rawMarkdown: String, fallbackName: String = "", existingId: String? = null): SkillEntity {
        val parsed = SkillParser.parseMarkdown(rawMarkdown, fallbackName = fallbackName, id = existingId.orEmpty())
        return toEntity(parsed, isEnabled = true, existingId = existingId)
    }

    fun parseTriggersJson(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }
            .getOrElse {
                raw.split(",").map { it.trim() }.filter { it.isNotBlank() }
            }
    }
}
