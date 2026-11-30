package com.atoncode.app.core.commands

import com.atoncode.app.core.database.CustomCommandDao
import com.atoncode.app.core.database.CustomCommandEntity
import kotlinx.coroutines.flow.Flow

sealed interface CustomCommandDispatch {
    data class ExecuteCommand(val context: ResolvedCommandContext) : CustomCommandDispatch
    data class ExecutePlainPrompt(val promptText: String, val infoNotice: String? = null) : CustomCommandDispatch
    data class RejectedDisabled(val message: String) : CustomCommandDispatch
}

/**
 * Resolves, previews, and prepares custom slash commands for agent execution.
 */
class CustomCommandExecutor(
    private val commandDao: CustomCommandDao,
    private val resolver: CustomCommandResolver = CustomCommandResolver()
) {
    val commands: Flow<List<CustomCommandEntity>> = commandDao.observeAll()

    suspend fun prepareDispatch(
        rawInput: String,
        projectName: String? = null,
        agentModeLabel: String? = null
    ): CustomCommandDispatch {
        val allCommands = commandDao.getAll()
        return prepareDispatchFromList(
            rawInput = rawInput,
            commands = allCommands,
            projectName = projectName,
            agentModeLabel = agentModeLabel
        )
    }

    fun prepareDispatchFromList(
        rawInput: String,
        commands: List<CustomCommandEntity>,
        projectName: String? = null,
        agentModeLabel: String? = null
    ): CustomCommandDispatch {
        return when (val resolved = resolver.resolve(rawInput, commands, projectName, agentModeLabel)) {
            is CommandResolutionResult.Matched -> {
                CustomCommandDispatch.ExecuteCommand(CommandContextBuilder.build(resolved, rawInput))
            }
            is CommandResolutionResult.Disabled -> {
                CustomCommandDispatch.RejectedDisabled(
                    "Slash command '${resolved.command.name}' is disabled. Enable it in Settings → Slash Commands."
                )
            }
            is CommandResolutionResult.UnknownSlashCommand -> {
                CustomCommandDispatch.ExecutePlainPrompt(
                    promptText = resolved.rawInput,
                    infoNotice = "No saved command '${resolved.commandToken}'; sent as normal chat message."
                )
            }
            is CommandResolutionResult.NormalPrompt -> {
                CustomCommandDispatch.ExecutePlainPrompt(promptText = resolved.rawInput)
            }
        }
    }

    fun previewExpansion(
        command: CustomCommandEntity,
        sampleInput: String,
        projectName: String? = null,
        agentModeLabel: String? = null
    ): String = CommandTemplateParser.expand(
        template = command.promptInstructions,
        rawArgs = sampleInput,
        projectName = projectName,
        agentModeLabel = agentModeLabel
    )
}
