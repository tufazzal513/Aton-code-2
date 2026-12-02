package com.atoncode.app.core.agent

import com.atoncode.app.core.ai.ProviderToolDefinition
import com.atoncode.app.core.terminal.TerminalEngine
import com.atoncode.app.domain.model.AgentMode

/**
 * Central registry exposing the 21 built-in ATON CODE project tools plus optional Phase 6
 * terminal tools when [terminalEngine] is wired.
 */
class AgentToolRegistry(
    customTools: List<AgentTool>? = null,
    terminalEngine: TerminalEngine? = null,
    termuxGateway: TermuxAgentGateway? = null,
    includeWorkspaceShellTools: Boolean = false
) {
    private val toolsByName: LinkedHashMap<String, AgentTool> = linkedMapOf<String, AgentTool>().apply {
        val resolved = customTools ?: buildList {
            addAll(createInspectionReadAndAnalysisTools())
            addAll(createMutationTools())
            if (includeWorkspaceShellTools) {
                addAll(createWorkspaceAndShellTools())
            }
            if (terminalEngine != null) {
                addAll(createTerminalTools(terminalEngine))
            }
            if (termuxGateway != null) {
                addAll(createTermuxTools(termuxGateway))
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
