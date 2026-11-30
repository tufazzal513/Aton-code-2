package com.atoncode.app.core.ai

import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.domain.model.ContextStrategy

data class ContextBuildResult(
    val messages: List<ProviderChatMessage>,
    val totalHistoryCount: Int,
    val includedCount: Int,
    val omittedCount: Int,
    val knownContextWindow: Int?,
    val estimatedInputChars: Int,
    val estimatedInputTokens: Int,
    val exceedsKnownLimit: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Pure-Kotlin conversation context builder.
 *
 * Rules:
 * - Never fabricates model context window sizes (leaves knownContextWindow = null when unknown).
 * - Never mutates or deletes persisted Room history.
 * - Preserves chronological order and prioritizes the most recent messages.
 * - Rejects cleanly if the active prompt + system prompt alone exceeds a known context window.
 */
object ChatContextBuilder {

    private const val RESERVED_OUTPUT_TOKENS = 1024
    private const val FALLBACK_MAX_PROMPT_CHARS = 160_000

    fun buildContext(
        allMessages: List<MessageEntity>,
        systemPrompt: String,
        model: ModelEntity?,
        maxHistoryMessages: Int,
        strategy: ContextStrategy,
        latestAttachments: List<ChatImageAttachment> = emptyList()
    ): ContextBuildResult {
        val eligible = allMessages.filter {
            !it.isError &&
                it.status != com.atoncode.app.core.database.MessageStatus.ERROR &&
                (it.role == "user" || it.role == "assistant" || it.role == "system")
        }
        val limit = maxHistoryMessages.coerceIn(1, 100)
        val knownWindow = model?.contextWindow?.takeIf { it > 0 }

        if (eligible.isEmpty()) {
            return ContextBuildResult(
                messages = emptyList(),
                totalHistoryCount = 0,
                includedCount = 0,
                omittedCount = 0,
                knownContextWindow = knownWindow,
                estimatedInputChars = systemPrompt.length,
                estimatedInputTokens = estimateTokens(systemPrompt)
            )
        }

        val lastUserIdx = eligible.indexOfLast { it.role == "user" }
        val convertedAll = eligible.mapIndexed { idx, entity ->
            ProviderChatMessage(
                role = entity.role,
                content = entity.content,
                attachments = if (idx == lastUserIdx) latestAttachments else emptyList()
            )
        }

        // First check if the mandatory latest turn + system prompt alone exceeds a known context limit
        val latestTurn = convertedAll.last()
        val systemTokens = estimateTokens(systemPrompt)
        val latestTurnTokens = estimateTokens(latestTurn.content)
        val latestTurnChars = systemPrompt.length + latestTurn.content.length

        if (knownWindow != null) {
            val usableBudget = (knownWindow - minOf(RESERVED_OUTPUT_TOKENS, knownWindow / 4)).coerceAtLeast(1)
            if (systemTokens + latestTurnTokens > usableBudget) {
                return ContextBuildResult(
                    messages = listOf(latestTurn),
                    totalHistoryCount = convertedAll.size,
                    includedCount = 1,
                    omittedCount = convertedAll.size - 1,
                    knownContextWindow = knownWindow,
                    estimatedInputChars = latestTurnChars,
                    estimatedInputTokens = systemTokens + latestTurnTokens,
                    exceedsKnownLimit = true,
                    errorMessage = "Your current prompt (${systemTokens + latestTurnTokens} est. tokens) exceeds ${model.modelId}'s known context window of $knownWindow tokens."
                )
            }
        } else if (latestTurnChars > FALLBACK_MAX_PROMPT_CHARS) {
            return ContextBuildResult(
                messages = listOf(latestTurn),
                totalHistoryCount = convertedAll.size,
                includedCount = 1,
                omittedCount = convertedAll.size - 1,
                knownContextWindow = null,
                estimatedInputChars = latestTurnChars,
                estimatedInputTokens = systemTokens + latestTurnTokens,
                exceedsKnownLimit = true,
                errorMessage = "Your prompt (${latestTurnChars} chars) exceeds the safety request size limit. Shorten the message before sending."
            )
        }

        // Select recent history up to configured turn limit, then apply token/char budget backwards from newest
        val candidateWindow = convertedAll.takeLast(limit)
        val selectedReversed = mutableListOf<ProviderChatMessage>()
        var runningTokens = systemTokens
        var runningChars = systemPrompt.length

        val tokenBudget = knownWindow?.let { w ->
            (w - minOf(RESERVED_OUTPUT_TOKENS, w / 4)).coerceAtLeast(256)
        }

        for (i in candidateWindow.indices.reversed()) {
            val msg = candidateWindow[i]
            val msgTokens = estimateTokens(msg.content)
            val msgChars = msg.content.length
            val isLatest = (i == candidateWindow.lastIndex)

            if (!isLatest) {
                if (strategy == ContextStrategy.TOKEN_AWARE && tokenBudget != null) {
                    if (runningTokens + msgTokens > tokenBudget) break
                } else if (knownWindow != null && runningTokens + msgTokens > tokenBudget!!) {
                    break
                } else if (runningChars + msgChars > FALLBACK_MAX_PROMPT_CHARS) {
                    break
                }
            }
            selectedReversed.add(msg)
            runningTokens += msgTokens
            runningChars += msgChars
        }

        val selected = selectedReversed.asReversed()
        return ContextBuildResult(
            messages = selected,
            totalHistoryCount = convertedAll.size,
            includedCount = selected.size,
            omittedCount = (convertedAll.size - selected.size).coerceAtLeast(0),
            knownContextWindow = knownWindow,
            estimatedInputChars = runningChars,
            estimatedInputTokens = runningTokens,
            exceedsKnownLimit = false
        )
    }

    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        return ((text.length + 3) / 4).coerceAtLeast(1)
    }
}
