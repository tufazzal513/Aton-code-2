package com.atoncode.app.core.skills

import com.atoncode.app.core.database.SkillEntity

/**
 * Provides validated, deterministic access to active skills ordered by priority and name.
 */
class SkillRegistry {

    fun loadValidatedSkills(entities: List<SkillEntity>): List<ParsedSkill> {
        return entities
            .asSequence()
            .filter { it.isEnabled }
            .map { SkillLoader.fromEntity(it) }
            .filter { SkillValidator.validate(it).isValid }
            .sortedWith(compareByDescending<ParsedSkill> { it.priority }.thenBy { it.name.lowercase() })
            .toList()
    }
}
