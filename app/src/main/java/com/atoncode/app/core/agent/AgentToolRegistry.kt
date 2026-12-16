package com.atoncode.app.core.agent

import com.atoncode.app.core.ai.ProviderToolDefinition
import com.atoncode.app.domain.model.AgentMode

/**
 * Central registry exposing the built-in ATON CODE project tools plus the
 * optional workspace/shell tools (`create_project`, `import_project`,
 * `list_dir_external`, `run_command`) when [includeWorkspaceShellTools] is on.
 */
class AgentToolRegistry(
    customTools: List<AgentTool>? = null,
    includeWorkspaceShellTools: Boolean = false
) {
    private val toolsByName: LinkedHashMap<String, AgentTool> = linkedMapOf<String, AgentTool>().apply {
        val resolved = customTools ?: buildList {
            addAll(createInspectionReadAndAnalysisTools())
            addAll(createMutationTools())
            addAll(createTransferFileTools())
            if (includeWorkspaceShellTools) {
                addAll(createWorkspaceAndShellTools())
            }
        }
        resolved.forEach { put(it.name, it) }
    }

    fun allTools(): List<AgentTool> = toolsByName.values.toList()

    fun getTool(name: String): AgentTool? = toolsByName[name]

    fun toolsForMode(mode: AgentMode): List<AgentTool> = when (mode) {
        AgentMode.PLAN -> allTools().filter { !it.operationKind.isMutating }
        AgentMode.BUILD -> allTools()
    }

    fun providerDefinitionsForMode(mode: AgentMode): List<ProviderToolDefinition> =
        toolsForMode(mode).map { it.toProviderDefinition() }

    fun builtInToolNames(): Set<String> = toolsByName.keys.toSet()

    fun withDynamicTools(dynamicTools: List<AgentTool>): AgentToolRegistry {
        if (dynamicTools.isEmpty()) return this
        val combined = LinkedHashMap<String, AgentTool>(toolsByName)
        dynamicTools.forEach { tool ->
            if (!combined.containsKey(tool.name)) {
                combined[tool.name] = tool
            }
        }
        return AgentToolRegistry(customTools = combined.values.toList())
    }
}
