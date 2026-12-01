package com.atoncode.app.core.skills

import com.atoncode.app.core.database.SkillDao
import com.atoncode.app.core.database.SkillEntity
import kotlinx.coroutines.flow.Flow

/**
 * Persists, validates, imports, and resolves active AI skills for agent prompt construction.
 */
class SkillRepository(
    private val skillDao: SkillDao,
    private val activationManager: SkillActivationManager = SkillActivationManager()
) {
    val skills: Flow<List<SkillEntity>> = skillDao.observeAll()

    suspend fun getAll(): List<SkillEntity> = skillDao.getAll()

    suspend fun saveSkill(
        id: String?,
        name: String,
        description: String,
        instructions: String,
        isEnabled: Boolean = true,
        priority: Int = 50,
        triggers: List<String> = emptyList(),
        tokenBudgetChars: Int = 2400,
        rawMarkdown: String = "",
        sourceFormat: SkillSourceFormat = SkillSourceFormat.PLAIN
    ): SkillEntity {
        val parsed = ParsedSkill(
            id = id.orEmpty(),
            name = name.trim(),
            description = description.trim(),
            instructions = instructions.trim(),
            sourceFormat = sourceFormat,
            rawMarkdown = rawMarkdown.trim(),
            priority = priority.coerceIn(0, 100),
            triggers = triggers,
            tokenBudgetChars = tokenBudgetChars.coerceIn(
                SkillValidator.MIN_BUDGET_CHARS,
                SkillValidator.MAX_BUDGET_CHARS
            )
        )
        val entity = SkillLoader.toEntity(parsed, isEnabled = isEnabled, existingId = id)
        skillDao.upsert(entity)
        return entity
    }

    suspend fun importMarkdownSkill(
        rawMarkdown: String,
        fallbackName: String = "",
        existingId: String? = null
    ): Result<SkillEntity> = runCatching {
        val entity = SkillLoader.importMarkdown(rawMarkdown, fallbackName = fallbackName, existingId = existingId)
        require(entity.isValid) { entity.validationError ?: "Invalid skill markdown." }
        skillDao.upsert(entity)
        entity
    }

    suspend fun deleteSkill(id: String) = skillDao.deleteById(id)

    suspend fun resolveActiveSkills(
        context: SkillExecutionContext,
        extraSkills: List<SkillEntity> = emptyList()
    ): SkillActivationPlan {
        val dbSkills = skillDao.getAll()
        val combined = (dbSkills + extraSkills).distinctBy { it.name.trim().lowercase() }
        return activationManager.selectActiveFromEntities(combined, context)
    }
}
