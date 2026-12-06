package com.atoncode.app.core.skills

/**
 * Parses Markdown skills with optional YAML-like frontmatter (`--- ... ---`) or plain instruction definitions.
 * Supports frontmatter fields: `name`, `description`, `priority`, `triggers` / `tags`, `budget`.
 */
object SkillParser {

    fun parseMarkdown(rawText: String, fallbackName: String = "", id: String = ""): ParsedSkill {
        val normalized = rawText.replace("\r\n", "\n").trim()
        if (!normalized.startsWith("---\n")) {
            val lines = normalized.lines()
            val heading = lines.firstOrNull { it.trim().startsWith("# ") }
                ?.removePrefix("# ")?.trim()
            val body = if (heading != null && fallbackName.isBlank()) {
                lines.dropWhile { it.trim().isEmpty() || it.trim().startsWith("# ") }.joinToString("\n").trim()
            } else {
                normalized
            }
            return ParsedSkill(
                id = id,
                name = fallbackName.trim().ifBlank { heading.orEmpty().ifBlank { "Imported Skill" } },
                description = "",
                instructions = body.ifBlank { normalized },
                sourceFormat = SkillSourceFormat.PLAIN,
                rawMarkdown = normalized
            )
        }

        val endIdx = normalized.indexOf("\n---", startIndex = 4)
        if (endIdx < 0) {
            return ParsedSkill(
                id = id,
                name = fallbackName.trim().ifBlank { "Imported Skill" },
                description = "",
                instructions = normalized,
                sourceFormat = SkillSourceFormat.PLAIN,
                rawMarkdown = normalized
            )
        }

        val headerBlock = normalized.substring(4, endIdx)
        val body = normalized.substring(endIdx + 4).trim()
        val meta = linkedMapOf<String, String>()
        val listAccumulator = linkedMapOf<String, MutableList<String>>()
        var currentListKey: String? = null

        headerBlock.lines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
            val listKey = currentListKey
            if (trimmed.startsWith("- ") && listKey != null) {
                listAccumulator.getOrPut(listKey) { mutableListOf() }
                    .add(trimmed.removePrefix("- ").trim().trim('"', '\''))
                return@forEach
            }
            val colon = trimmed.indexOf(':')
            if (colon > 0) {
                val key = trimmed.substring(0, colon).trim().lowercase()
                val value = trimmed.substring(colon + 1).trim()
                if (value.isEmpty()) {
                    currentListKey = key
                    listAccumulator.getOrPut(key) { mutableListOf() }
                } else {
                    currentListKey = null
                    meta[key] = value.trim('"', '\'')
                }
            }
        }

        val triggerValues = buildList {
            meta["triggers"]?.let { addAll(parseInlineList(it)) }
            meta["tags"]?.let { addAll(parseInlineList(it)) }
            listAccumulator["triggers"]?.let { addAll(it) }
            listAccumulator["tags"]?.let { addAll(it) }
        }.map { it.trim() }.filter { it.isNotBlank() }.distinct()

        val name = meta["name"]?.takeIf { it.isNotBlank() }
            ?: fallbackName.trim().ifBlank {
                body.lines().firstOrNull { it.trim().startsWith("# ") }?.removePrefix("# ")?.trim() ?: "Imported Skill"
            }
        val description = meta["description"].orEmpty()
        val priority = meta["priority"]?.toIntOrNull()?.coerceIn(0, 100) ?: 50
        val budget = meta["budget"]?.toIntOrNull()?.coerceIn(200, 8000) ?: 2400

        return ParsedSkill(
            id = id,
            name = name,
            description = description,
            instructions = body,
            sourceFormat = SkillSourceFormat.MARKDOWN_FRONTMATTER,
            rawMarkdown = normalized,
            priority = priority,
            triggers = triggerValues,
            tokenBudgetChars = budget
        )
    }

    private fun parseInlineList(raw: String): List<String> {
        val cleaned = raw.trim().removePrefix("[").removeSuffix("]")
        if (cleaned.isBlank()) return emptyList()
        return cleaned.split(",")
            .map { it.trim().trim('"', '\'') }
            .filter { it.isNotBlank() }
    }
}
{­r‡^