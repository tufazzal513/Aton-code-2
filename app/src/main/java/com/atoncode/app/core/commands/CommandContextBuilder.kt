package com.atoncode.app.core.commands

data class ResolvedCommandContext(
    val commandId: String,
    val commandName: String,
    val commandDescription: String,
    val rawUserMessage: String,
    val rawArguments: String,
    val expandedPrompt: String
)

/**
 * Builds structured prompt & UI-display representations for resolved custom commands
 * without bypassing agent tool permissions or auto-executing shell commands.
 */
object CommandContextBuilder {

    fun build(matched: CommandResolutionResult.Matched, originalInput: String): ResolvedCommandContext {
        val effectivePrompt = buildString {
            appendLine("[Custom Slash Command: ${matched.command.name}]")
            if (matched.command.description.isNotBlank()) {
                appendLine("Intent: ${matched.command.description}")
            }
            appendLine()
            appendLine(matched.expandedInstructions)
            if (matched.rawArguments.isBlank()) {
                appendLine()
                append("Analyze the current session/project context according to the command instructions above. Do not bypass any approval gates.")
            }
        }.trim()

        return ResolvedCommandContext(
            commandId = matched.command.id,
            commandName = matched.command.name,
            commandDescription = matched.command.description,
            rawUserMessage = originalInput.trim(),
            rawArguments = matched.rawArguments,
            expandedPrompt = effectivePrompt
        )
    }
}
