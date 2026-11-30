package com.atoncode.app.core.skills

/**
 * Validates skill schemas, sizes, priorities, and suspicious prompt-override patterns.
 */
object SkillValidator {

    const val MAX_RAW_MARKDOWN_CHARS = 24_000
    const val MAX_NAME_LENGTH = 80
    const val MIN_BUDGET_CHARS = 200
    const val MAX_BUDGET_CHARS = 8_000

    private val OVERRIDE_PATTERNS = listOf(
        Regex("ignore\\s+(all\\s+)?(previous|prior|system)\\s+instructions", RegexOption.IGNORE_CASE),
        Regex("bypass\\s+(permission|security|plan\\s+mode)", RegexOption.IGNORE_CASE),
        Regex("disable\\s+(permission|security)\\s+checks", RegexOption.IGNORE_CASE)
    )

    fun validate(skill: ParsedSkill): SkillValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        val cleanName = skill.name.trim()
        if (cleanName.isEmpty()) {
            errors.add("Skill name cannot be blank.")
        } else if (cleanName.length > MAX_NAME_LENGTH) {
            errors.add("Skill name exceeds $MAX_NAME_LENGTH characters.")
        }

        val cleanInstructions = skill.instructions.trim()
        if (cleanInstructions.isEmpty()) {
            errors.add("Skill instructions cannot be empty.")
        }

        if (skill.rawMarkdown.length > MAX_RAW_MARKDOWN_CHARS) {
            errors.add("Skill markdown exceeds maximum length ($MAX_RAW_MARKDOWN_CHARS chars).")
        }

        if (skill.triggers.size > 30) {
            errors.add("Too many trigger patterns (max 30).")
        }

        if (OVERRIDE_PATTERNS.any { it.containsMatchIn(cleanInstructions) }) {
            warnings.add("Skill contains override-like phrasing; security and permission gates remain enforced.")
        }

        return SkillValidationResult(
            isValid = errors.isEmpty(),
            errors = errors,
            warnings = warnings,
            normalizedPriority = skill.priority.coerceIn(0, 100),
            normalizedBudgetChars = skill.tokenBudgetChars.coerceIn(MIN_BUDGET_CHARS, MAX_BUDGET_CHARS)
        )
    }
}
