package com.atoncode.app.core.files

import com.atoncode.app.core.agent.AgentPermissionManager
import com.atoncode.app.core.commands.CommandTemplateParser
import com.atoncode.app.core.database.CustomCommandEntity
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.SkillEntity
import com.atoncode.app.core.skills.SkillLoader
import com.atoncode.app.core.skills.SkillParser
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class ProjectLoadedConfig(
    val commands: List<CustomCommandEntity> = emptyList(),
    val skills: List<SkillEntity> = emptyList(),
    val permissionRules: List<PermissionRuleEntity> = emptyList()
)

/**
 * Loads project-scoped configuration via [ProjectStorageOperations], silently ignoring any
 * missing folders/files, permission errors, or malformed content:
 * - `.aton/commands/\*.md` -> custom slash commands
 * - `.aton/skills/<name>/SKILL.md` and `.claude/skills/<name>/SKILL.md` -> skills
 * - `aton.json` (or `opencode.json`) -> optional `{"permission": {...}}` rules
 */
object ProjectConfigLoader {

    const val PROJECT_COMMAND_ID_PREFIX = "project_cmd_"
    const val PROJECT_SKILL_ID_PREFIX = "project_skill_"
    const val PROJECT_RULE_ID_PREFIX = "project_rule_"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun isProjectCommand(entity: CustomCommandEntity): Boolean =
        entity.id.startsWith(PROJECT_COMMAND_ID_PREFIX)

    fun isProjectSkill(entity: SkillEntity): Boolean =
        entity.id.startsWith(PROJECT_SKILL_ID_PREFIX)

    fun isProjectRule(entity: PermissionRuleEntity): Boolean =
        entity.id.startsWith(PROJECT_RULE_ID_PREFIX)

    suspend fun loadAll(storage: ProjectStorageOperations?): ProjectLoadedConfig {
        if (storage == null) return ProjectLoadedConfig()
        return ProjectLoadedConfig(
            commands = loadCommands(storage),
            skills = loadSkills(storage),
            permissionRules = loadPermissionRules(storage)
        )
    }

    suspend fun loadCommands(storage: ProjectStorageOperations?): List<CustomCommandEntity> {
        if (storage == null) return emptyList()
        return runCatching {
            val entries = storage.listFiles(".aton/commands").getOrNull().orEmpty()
            val results = mutableListOf<CustomCommandEntity>()
            val seenNames = mutableSetOf<String>()

            entries
                .filter { !it.isDirectory && it.name.endsWith(".md", ignoreCase = true) }
                .forEach { fileNode ->
                    runCatching {
                        val readRes = storage.readFile(fileNode.relativePath).getOrNull() ?: return@runCatching
                        if (readRes.isBinary || readRes.isTooLarge) return@runCatching
                        val rawContent = readRes.content.orEmpty()
                        if (rawContent.isBlank()) return@runCatching

                        val baseName = fileNode.name.substring(0, fileNode.name.length - 3)
                        val normalizedName = CommandTemplateParser.normalizeCommandName(baseName)
                        if (normalizedName.isBlank() || !seenNames.add(normalizedName.lowercase())) {
                            return@runCatching
                        }

                        val (description, promptBody) = extractCommandFrontmatter(rawContent)
                        if (promptBody.isBlank()) return@runCatching

                        val placeholders = CommandTemplateParser.extractPlaceholders(promptBody)
                        val hint = if (placeholders.isEmpty()) {
                            "\$ARGUMENTS"
                        } else {
                            placeholders.joinToString(", ") { "$$it" }
                        }

                        results.add(
                            CustomCommandEntity(
                                id = "${PROJECT_COMMAND_ID_PREFIX}${normalizedName.removePrefix("/")}",
                                name = normalizedName,
                                description = description,
                                promptInstructions = promptBody,
                                isEnabled = true,
                                placeholderHint = hint,
                                updatedAt = fileNode.lastModified
                            )
                        )
                    }
                }
            results.sortedBy { it.name.lowercase() }
        }.getOrDefault(emptyList())
    }

    suspend fun loadSkills(storage: ProjectStorageOperations?): List<SkillEntity> {
        if (storage == null) return emptyList()
        return runCatching {
            val loaded = mutableListOf<SkillEntity>()
            val seenNames = mutableSetOf<String>()
            val roots = listOf(".aton/skills" to "aton", ".claude/skills" to "claude")

            for ((baseDir, sourceTag) in roots) {
                val subdirs = runCatching {
                    storage.listFiles(baseDir).getOrNull().orEmpty()
                }.getOrDefault(emptyList()).filter { it.isDirectory }

                for (dir in subdirs) {
                    runCatching {
                        val directPath = "$baseDir/${dir.name}/SKILL.md"
                        val content = storage.readFile(directPath).getOrNull()
                            ?.takeIf { !it.isBinary && !it.isTooLarge }
                            ?.content
                            ?: run {
                                val children = storage.listFiles(dir.relativePath).getOrNull().orEmpty()
                                val skillFile = children.firstOrNull {
                                    !it.isDirectory && it.name.equals("SKILL.md", ignoreCase = true)
                                } ?: return@runCatching
                                storage.readFile(skillFile.relativePath).getOrNull()
                                    ?.takeIf { !it.isBinary && !it.isTooLarge }
                                    ?.content
                            }
                            ?: return@runCatching

                        if (content.isBlank()) return@runCatching
                        val entityId = "${PROJECT_SKILL_ID_PREFIX}${sourceTag}_${dir.name}"
                        val parsed = SkillParser.parseMarkdown(
                            rawText = content,
                            fallbackName = dir.name,
                            id = entityId
                        )
                        val entity = SkillLoader.toEntity(
                            parsed = parsed,
                            isEnabled = true,
                            existingId = entityId
                        )
                        if (entity.isValid && seenNames.add(entity.name.lowercase())) {
                            loaded.add(entity)
                        }
                    }
                }
            }
            loaded
        }.getOrDefault(emptyList())
    }

    suspend fun loadPermissionRules(storage: ProjectStorageOperations?): List<PermissionRuleEntity> {
        if (storage == null) return emptyList()
        return runCatching {
            val atonRules = storage.readFile("aton.json").getOrNull()
                ?.takeIf { !it.isBinary && !it.isTooLarge }
                ?.content
                ?.let { parsePermissionRulesJson(it) }
                .orEmpty()
            if (atonRules.isNotEmpty()) return@runCatching atonRules

            storage.readFile("opencode.json").getOrNull()
                ?.takeIf { !it.isBinary && !it.isTooLarge }
                ?.content
                ?.let { parsePermissionRulesJson(it) }
                .orEmpty()
        }.getOrDefault(emptyList())
    }

    internal fun parsePermissionRulesJson(rawJson: String): List<PermissionRuleEntity> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            val root = json.parseToJsonElement(rawJson) as? JsonObject ?: return@runCatching emptyList()
            val permObj = root["permission"] as? JsonObject ?: return@runCatching emptyList()
            val rules = mutableListOf<PermissionRuleEntity>()

            fun appendRule(toolKey: String, pattern: String, decision: PermissionDecision) {
                val cleanTool = normalizeToolKey(toolKey) ?: return
                val cleanPattern = pattern.trim().ifBlank { "*" }
                val idx = rules.size
                rules.add(
                    PermissionRuleEntity(
                        id = "${PROJECT_RULE_ID_PREFIX}${idx}_${cleanTool}",
                        category = categoryForToolKey(cleanTool).name,
                        scope = "$cleanTool:$cleanPattern",
                        decision = decision.name
                    )
                )
            }

            permObj.entries.forEach { (rawKey, valueElem) ->
                val cleanKey = rawKey.trim()
                if (cleanKey.isEmpty()) return@forEach

                when (valueElem) {
                    is JsonPrimitive -> {
                        val decision = parseDecision(valueElem.contentOrNull) ?: return@forEach
                        if (cleanKey == "*") {
                            listOf("read", "edit", "shell", "webfetch", "websearch", "mcp").forEach { key ->
                                appendRule(key, "*", decision)
                            }
                        } else if (':' in cleanKey) {
                            val toolPart = cleanKey.substringBefore(':')
                            val patternPart = cleanKey.substringAfter(':')
                            appendRule(toolPart, patternPart, decision)
                        } else {
                            appendRule(cleanKey, "*", decision)
                        }
                    }
                    is JsonObject -> {
                        val toolKey = normalizeToolKey(cleanKey) ?: return@forEach
                        valueElem.entries.forEach { (patKey, patDecisionElem) ->
                            val patDecisionStr = (patDecisionElem as? JsonPrimitive)?.contentOrNull
                            val decision = parseDecision(patDecisionStr) ?: return@forEach
                            appendRule(toolKey, patKey, decision)
                        }
                    }
                    else -> Unit
                }
            }
            rules
        }.getOrDefault(emptyList())
    }

    private fun normalizeToolKey(rawKey: String): String? {
        val mapped = when (val lower = rawKey.trim().lowercase()) {
            "bash", "terminal", "command" -> "shell"
            "write" -> "edit"
            "web_fetch" -> "webfetch"
            "web_search" -> "websearch"
            else -> lower
        }
        return mapped.takeIf { it in AgentPermissionManager.SUPPORTED_WILDCARD_KEYS }
    }

    private fun parseDecision(raw: String?): PermissionDecision? {
        return when (raw?.trim()?.lowercase()) {
            "allow", "always_allow", "always allow" -> PermissionDecision.ALWAYS_ALLOW
            "ask", "allow_once", "ask_every_time" -> PermissionDecision.ALLOW_ONCE
            "deny", "block", "forbid" -> PermissionDecision.DENY
            else -> null
        }
    }

    private fun categoryForToolKey(toolKey: String): PermissionCategory {
        return when (toolKey) {
            "shell" -> PermissionCategory.EXECUTE_COMMANDS
            "edit" -> PermissionCategory.EDIT_FILES
            "read" -> PermissionCategory.READ_FILES
            "webfetch", "websearch" -> PermissionCategory.NETWORK_REQUESTS
            "mcp" -> PermissionCategory.MCP_TOOLS
            "external_directory" -> PermissionCategory.EXTERNAL_FILES
            else -> PermissionCategory.EXECUTE_COMMANDS
        }
    }

    private fun extractCommandFrontmatter(rawContent: String): Pair<String, String> {
        val normalized = rawContent.replace("\r\n", "\n")
        val trimmedStart = normalized.trimStart()
        if (!trimmedStart.startsWith("---\n")) {
            return "" to normalized.trim()
        }
        val endIdx = trimmedStart.indexOf("\n---", startIndex = 4)
        if (endIdx < 0) {
            return "" to normalized.trim()
        }
        val header = trimmedStart.substring(4, endIdx)
        val body = trimmedStart.substring(endIdx + 4).trim()
        var description = ""
        header.lines().forEach { line ->
            val trimmed = line.trim()
            val colon = trimmed.indexOf(':')
            if (colon > 0) {
                val key = trimmed.substring(0, colon).trim().lowercase()
                val value = trimmed.substring(colon + 1).trim().trim('"', '\'')
                if (key == "description" && value.isNotBlank()) {
                    description = value
                }
            }
        }
        return description to body.ifBlank { normalized.trim() }
    }
}
