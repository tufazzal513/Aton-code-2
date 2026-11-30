package com.atoncode.app.core.skills

/**
 * Selects which skills activate for a given prompt and project context while enforcing
 * priority ordering and strict character/token budgets.
 */
class SkillActivationManager(
    private val registry: SkillRegistry = SkillRegistry()
) {
    fun selectActiveSkills(
        allSkills: List<ParsedSkill>,
        context: SkillExecutionContext
    ): SkillActivationPlan {
        val budgetTotal = context.maxTotalChars.coerceAtLeast(400)
        val normalizedPrompt = context.userPrompt.lowercase()
        val normalizedProject = buildString {
            context.projectName?.let { append(it.lowercase()).append(' ') }
            context.projectDescription?.let { append(it.lowercase()).append(' ') }
            context.projectFileHints.forEach { append(it.lowercase()).append(' ') }
        }

        data class Candidate(
            val skill: ParsedSkill,
            val score: Int,
            val reason: String
        )

        val candidates = mutableListOf<Candidate>()
        val skipped = mutableListOf<Pair<String, String>>()

        allSkills
            .filter { SkillValidator.validate(it).isValid }
            .forEach { skill ->
                val triggers = skill.triggers.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
                if (triggers.isEmpty()) {
                    candidates.add(
                        Candidate(
                            skill = skill,
                            score = skill.priority,
                            reason = "Always-active general skill (no trigger filter)"
                        )
                    )
                } else {
                    val promptHits = triggers.filter { normalizedPrompt.contains(it) }
                    val projectHits = triggers.filter { normalizedProject.contains(it) }
                    val nameMentioned = normalizedPrompt.contains(skill.name.lowercase())
                    val allHits = (promptHits + projectHits).distinct()
                    if (allHits.isNotEmpty() || nameMentioned) {
                        val boost = (promptHits.size * 20) + (projectHits.size * 10) + if (nameMentioned) 15 else 0
                        val reason = if (allHits.isNotEmpty()) {
                            "Matched triggers: ${allHits.joinToString(", ")}"
                        } else {
                            "Mentioned skill name '${skill.name}'"
                        }
                        candidates.add(Candidate(skill, skill.priority + boost, reason))
                    } else {
                        skipped.add(skill.name to "No trigger match (${triggers.joinToString(", ")})")
                    }
                }
            }

        val sortedCandidates = candidates.sortedWith(
            compareByDescending<Candidate> { it.score }
                .thenByDescending { it.skill.priority }
                .thenBy { it.skill.name.lowercase() }
        )

        val active = mutableListOf<ActivatedSkillPrompt>()
        var remaining = budgetTotal

        for (candidate in sortedCandidates) {
            if (remaining < 120) {
                skipped.add(candidate.skill.name to "Prompt skill budget exhausted ($budgetTotal chars)")
                continue
            }
            val perSkillCap = minOf(candidate.skill.tokenBudgetChars, remaining)
            val rawInstr = candidate.skill.instructions.trim()
            val truncated = rawInstr.length > perSkillCap
            val effectiveInstr = if (truncated) {
                rawInstr.take((perSkillCap - 24).coerceAtLeast(80)) + "\n...[skill truncated]"
            } else {
                rawInstr
            }
            active.add(
                ActivatedSkillPrompt(
                    skillId = candidate.skill.id,
                    skillName = candidate.skill.name,
                    priority = candidate.skill.priority,
                    matchReason = candidate.reason,
                    instructions = effectiveInstr,
                    charCount = effectiveInstr.length,
                    wasTruncated = truncated
                )
            )
            remaining -= effectiveInstr.length
        }

        return SkillActivationPlan(
            activeSkills = active,
            skippedSkills = skipped,
            totalCharsUsed = budgetTotal - remaining,
            maxTotalChars = budgetTotal
        )
    }

    fun selectActiveFromEntities(
        entities: List<com.atoncode.app.core.database.SkillEntity>,
        context: SkillExecutionContext
    ): SkillActivationPlan {
        val validEnabled = registry.loadValidatedSkills(entities)
        return selectActiveSkills(validEnabled, context)
    }
}
