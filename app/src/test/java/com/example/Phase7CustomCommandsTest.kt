package com.example

import com.atoncode.app.core.agent.AgentExecutionContext
import com.atoncode.app.core.agent.AgentPromptBuilder
import com.atoncode.app.core.commands.CommandTemplateParser
import com.atoncode.app.core.commands.CustomCommandDispatch
import com.atoncode.app.core.commands.CustomCommandExecutor
import com.atoncode.app.core.database.CustomCommandDao
import com.atoncode.app.core.database.CustomCommandEntity
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase7CustomCommandsTest {

    private class InMemoryCommandDao(initial: List<CustomCommandEntity> = emptyList()) : CustomCommandDao {
        private val state = MutableStateFlow(initial)
        override fun observeAll(): Flow<List<CustomCommandEntity>> = state
        override suspend fun getAll(): List<CustomCommandEntity> = state.value
        override suspend fun getById(id: String): CustomCommandEntity? = state.value.firstOrNull { it.id == id }
        override suspend fun upsert(command: CustomCommandEntity) {
            state.value = state.value.filterNot { it.id == command.id } + command
        }
        override suspend fun insertAllIgnore(commands: List<CustomCommandEntity>) {
            val existing = state.value.map { it.id }.toSet()
            state.value = state.value + commands.filter { it.id !in existing }
        }
        override suspend fun deleteById(id: String) {
            state.value = state.value.filterNot { it.id == id }
        }
    }

    @Test
    fun `template parser expands placeholders in single pass without recursive injection`() {
        val template = "Review {{1}} in project {{project}} ({{mode}}): {{input}}"
        // User input deliberately contains {{project}} to verify single-pass no-recursion!
        val expanded = CommandTemplateParser.expand(
            template = template,
            rawArgs = "Auth.kt verify {{project}}",
            projectName = "AtonApp",
            agentModeLabel = "Plan"
        )

        assertTrue(expanded.startsWith("Review Auth.kt in project AtonApp (Plan):"))
        // The injected {{project}} inside rawArgs must remain literal text, NOT re-expanded
        assertTrue(expanded.endsWith("Auth.kt verify {{project}}"))
    }

    @Test
    fun `template parser appends args when template omits placeholders`() {
        val expanded = CommandTemplateParser.expand(
            template = "Explain architecture clearly.",
            rawArgs = "network layer",
            projectName = "AtonApp",
            agentModeLabel = "Build"
        )
        assertTrue(expanded.contains("Explain architecture clearly."))
        assertTrue(expanded.contains("User target / arguments:\nnetwork layer"))
    }

    @Test
    fun `template parser expands dollar placeholders in single pass without recursive injection`() {
        val template = "Inspect \$1 with \$2 from all: \$ARGUMENTS"
        val placeholders = CommandTemplateParser.extractPlaceholders(template)
        assertEquals(listOf("1", "2", "arguments"), placeholders)

        val expanded = CommandTemplateParser.expand(
            template = template,
            rawArgs = "Main.kt \$ARGUMENTS extra",
            projectName = "AtonApp",
            agentModeLabel = "Build"
        )
        assertEquals("Inspect Main.kt with \$ARGUMENTS from all: Main.kt \$ARGUMENTS extra", expanded)
    }

    @Test
    fun `executor handles enabled match disabled command rejection and unknown slash fallback`() = runBlocking {
        val enabledCmd = CustomCommandEntity(
            id = "cmd_review",
            name = "/review",
            description = "Inspect code changes",
            promptInstructions = "Audit {{args}} for bugs in {{project}}.",
            isEnabled = true
        )
        val disabledCmd = CustomCommandEntity(
            id = "cmd_deploy",
            name = "/deploy",
            description = "Disabled deploy checklist",
            promptInstructions = "Prepare release {{args}}",
            isEnabled = false
        )
        val executor = CustomCommandExecutor(InMemoryCommandDao(listOf(enabledCmd, disabledCmd)))

        val matched = executor.prepareDispatch(
            rawInput = "/review Core.kt",
            projectName = "Aton",
            agentModeLabel = "Build"
        )
        assertTrue(matched is CustomCommandDispatch.ExecuteCommand)
        val ctx = (matched as CustomCommandDispatch.ExecuteCommand).context
        assertEquals("/review", ctx.commandName)
        assertTrue(ctx.expandedPrompt.contains("Audit Core.kt for bugs in Aton."))

        val disabled = executor.prepareDispatch("/deploy prod")
        assertTrue(disabled is CustomCommandDispatch.RejectedDisabled)

        val unknown = executor.prepareDispatch("/unknown foo bar")
        assertTrue(unknown is CustomCommandDispatch.ExecutePlainPrompt)
        val plain = unknown as CustomCommandDispatch.ExecutePlainPrompt
        assertEquals("/unknown foo bar", plain.promptText)
        assertFalse(plain.infoNotice.isNullOrBlank())

        // Verify AgentPromptBuilder states no automatic terminal bypass
        val sysPrompt = AgentPromptBuilder.buildSystemPrompt(
            context = AgentExecutionContext(
                sessionId = "s",
                taskId = "t",
                projectId = null,
                projectName = "Aton",
                projectDescription = null,
                projectDisplayPath = null,
                storage = null,
                agentMode = AgentMode.BUILD,
                permissionMode = PermissionMode.ASK_EVERY_TIME,
                resolvedCommand = ctx
            ),
            tools = emptyList(),
            useStructuredToolFallback = false
        )
        assertTrue(sysPrompt.contains("ACTIVE CUSTOM SLASH COMMAND (/review)"))
        assertTrue(sysPrompt.contains("no automatic terminal bypass"))
    }
}
