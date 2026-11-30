package com.atoncode.app.core.skills

import kotlinx.serialization.Serializable

enum class SkillSourceFormat {
    PLAIN,
    MARKDOWN_FRONTMATTER
}

@Serializable
data class ParsedSkill(
    val id: String = "",
    val name: String,
    val description: String = "",
    val instructions: String,
    val sourceFormat: SkillSourceFormat = SkillSourceFormat.PLAIN,
    val rawMarkdown: String = "",
    val priority: Int = 50,
    val triggers: List<String> = emptyList(),
    val tokenBudgetChars: Int = 2400
)

data class SkillValidationResult(
    val isValid: Boolean,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val normalizedPriority: Int = 50,
    val normalizedBudgetChars: Int = 2400
) {
    val errorSummary: String? get() = errors.joinToString("; ").takeIf { it.isNotBlank() }
}

data class ActivatedSkillPrompt(
    val skillId: String,
    val skillName: String,
    val priority: Int,
    val matchReason: String,
    val instructions: String,
    val charCount: Int,
    val wasTruncated: Boolean = false
)

data class SkillExecutionContext(
    val userPrompt: String,
    val projectName: String? = null,
    val projectDescription: String? = null,
    val projectFileHints: List<String> = emptyList(),
    val maxTotalChars: Int = 4800
)

data class SkillActivationPlan(
    val activeSkills: List<ActivatedSkillPrompt>,
    val skippedSkills: List<Pair<String, String>>,
    val totalCharsUsed: Int,
    val maxTotalChars: Int
)
