package com.atoncode.app.core.commands

import com.atoncode.app.core.database.CustomCommandEntity

sealed interface CommandResolutionResult {
    data class Matched(
        val command: CustomCommandEntity,
        val rawArguments: String,
        val expandedInstructions: String
    ) : CommandResolutionResult

    data class Disabled(
        val command: CustomCommandEntity,
        val rawArguments: String
    ) : CommandResolutionResult

    data class UnknownSlashCommand(
        val commandToken: String,
        val rawInput: String
    ) : CommandResolutionResult

    data class NormalPrompt(
        val rawInput: String
    ) : CommandResolutionResult
}

/**
 * Resolves user chat input against registered Room [CustomCommandEntity] entries.
 */
class CustomCommandResolver {

    fun resolve(
        rawInput: String,
        commands: List<CustomCommandEntity>,
        projectName: String? = null,
        agentModeLabel: String? = null
    ): CommandResolutionResult {
        val trimmed = rawInput.trim()
        if (!trimmed.startsWith("/")) {
            return CommandResolutionResult.NormalPrompt(trimmed)
        }

        val firstSpace = trimmed.indexOfFirst { it.isWhitespace() }
        val commandToken = if (firstSpace < 0) trimmed else trimmed.substring(0, firstSpace)
        val args = if (firstSpace < 0) "" else trimmed.substring(firstSpace + 1).trim()

        val matched = commands.firstOrNull { it.name.equals(commandToken, ignoreCase = true) }
            ?: return CommandResolutionResult.UnknownSlashCommand(commandToken, trimmed)

        if (!matched.isEnabled) {
            return CommandResolutionResult.Disabled(matched, args)
        }

        val expanded = CommandTemplateParser.expand(
            template = matched.promptInstructions,
            rawArgs = args,
            projectName = projectName,
            agentModeLabel = agentModeLabel
        )
        return CommandResolutionResult.Matched(
            command = matched,
            rawArguments = args,
            expandedInstructions = expanded
        )
    }
}
