package com.example

import com.atoncode.app.core.agent.AgentExecutionContext
import com.atoncode.app.core.agent.AgentPermissionManager
import com.atoncode.app.core.agent.AgentTool
import com.atoncode.app.core.agent.AgentToolResult
import com.atoncode.app.core.agent.PermissionCheckOutcome
import com.atoncode.app.core.agent.ToolOperationKind
import com.atoncode.app.core.commands.CustomCommandDispatch
import com.atoncode.app.core.commands.CustomCommandExecutor
import com.atoncode.app.core.database.CustomCommandDao
import com.atoncode.app.core.database.CustomCommandEntity
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.SkillDao
import com.atoncode.app.core.database.SkillEntity
import com.atoncode.app.core.files.LocalDirectoryFileStore
import com.atoncode.app.core.files.ProjectConfigLoader
import com.atoncode.app.core.skills.SkillExecutionContext
import com.atoncode.app.core.skills.SkillRepository
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProjectConfigLoadingTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private class InMemoryCustomCommandDao(initial: List<CustomCommandEntity> = emptyList()) : CustomCommandDao {
        private val flow = MutableStateFlow(initial)
        override fun observeAll(): Flow<List<CustomCommandEntity>> = flow
        override suspend fun getAll(): List<CustomCommandEntity> = flow.value
        override suspend fun getById(id: String): CustomCommandEntity? = flow.value.firstOrNull { it.id == id }
        override suspend fun upsert(command: CustomCommandEntity) {
            flow.value = flow.value.filterNot { it.id == command.id } + command
        }
        override suspend fun insertAllIgnore(commands: List<CustomCommandEntity>) {
            val ids = flow.value.map { it.id }.toSet()
            flow.value = flow.value + commands.filter { it.id !in ids }
        }
        override suspend fun deleteById(id: String) {
            flow.value = flow.value.filterNot { it.id == id }
        }
    }

    private class InMemorySkillDao(initial: List<SkillEntity> = emptyList()) : SkillDao {
        private val flow = MutableStateFlow(initial)
        override fun observeAll(): Flow<List<SkillEntity>> = flow
        override suspend fun getAll(): List<SkillEntity> = flow.value
        override suspend fun getById(id: String): SkillEntity? = flow.value.firstOrNull { it.id == id }
        override suspend fun upsert(skill: SkillEntity) {
            flow.value = flow.value.filterNot { it.id == skill.id } + skill
        }
        override suspend fun deleteById(id: String) {
            flow.value = flow.value.filterNot { it.id == id }
        }
    }

    private class FakeTool(
        override val name: String,
        override val operationKind: ToolOperationKind
    ) : AgentTool {
        override val description: String = name
        override val parametersSchema: JsonObject = buildJsonObject {}
        override fun validateArguments(args: JsonObject): Result<Unit> = Result.success(Unit)
        override fun extractTargetPaths(args: JsonObject): List<String> = emptyList()
        override fun summarizeCall(args: JsonObject): String = name
        override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult =
            AgentToolResult(name, true, "ok", "ok")
    }

    @Test
    fun `loads project commands with frontmatter and expands dollar placeholders`() = runBlocking {
        val root = tempFolder.newFolder("project_commands")
        val cmdDir = File(root, ".aton/commands").apply { mkdirs() }
        File(cmdDir, "audit.md").writeText(
            """
            ---
            description: Security audit command
            ---
            Inspect ${'$'}1 for leaks using checklist ${'$'}2 and context: ${'$'}ARGUMENTS
            """.trimIndent()
        )
        File(cmdDir, "ignore.txt").writeText("should not load")

        val store = LocalDirectoryFileStore(root)
        val loaded = ProjectConfigLoader.loadCommands(store)

        assertEquals(1, loaded.size)
        val cmd = loaded.first()
        assertTrue(ProjectConfigLoader.isProjectCommand(cmd))
        assertEquals("/audit", cmd.name)
        assertEquals("Security audit command", cmd.description)

        val executor = CustomCommandExecutor(InMemoryCustomCommandDao())
        val dispatch = executor.prepareDispatchFromList(
            rawInput = "/audit Auth.kt OWASP extra",
            commands = loaded,
            projectName = "Demo",
            agentModeLabel = "Build"
        )
        assertTrue(dispatch is CustomCommandDispatch.ExecuteCommand)
        val ctx = (dispatch as CustomCommandDispatch.ExecuteCommand).context
        assertTrue(ctx.expandedPrompt.contains("Inspect Auth.kt for leaks using checklist OWASP and context: Auth.kt OWASP extra"))
    }

    @Test
    fun `loads skills from both dot aton and dot claude directories and activates them`() = runBlocking {
        val root = tempFolder.newFolder("project_skills")
        File(root, ".aton/skills/compose-ui").mkdirs()
        File(root, ".aton/skills/compose-ui/SKILL.md").writeText(
            """
            ---
            name: compose-ui
            description: Compose UI conventions
            triggers: [compose, screen]
            ---
            Use Material 3 tokens and remember state cleanly.
            """.trimIndent()
        )

        File(root, ".claude/skills/perf-review").mkdirs()
        File(root, ".claude/skills/perf-review/SKILL.md").writeText(
            """
            ---
            name: perf-review
            description: Kotlin performance rules
            triggers: [performance, latency]
            ---
            Avoid blocking the main dispatcher.
            """.trimIndent()
        )

        val store = LocalDirectoryFileStore(root)
        val projectSkills = ProjectConfigLoader.loadSkills(store)
        assertEquals(2, projectSkills.size)
        assertTrue(projectSkills.all { ProjectConfigLoader.isProjectSkill(it) })
        assertEquals(setOf("compose-ui", "perf-review"), projectSkills.map { it.name }.toSet())

        val skillRepo = SkillRepository(InMemorySkillDao())
        val plan = skillRepo.resolveActiveSkills(
            context = SkillExecutionContext(
                userPrompt = "Build a compose screen with low latency",
                projectName = "App"
            ),
            extraSkills = projectSkills
        )
        assertEquals(setOf("compose-ui", "perf-review"), plan.activeSkills.map { it.skillName }.toSet())
    }

    @Test
    fun `loads aton json and opencode json permissions and app rules override project rules`() = runBlocking {
        val rootAton = tempFolder.newFolder("project_aton_json")
        File(rootAton, "aton.json").writeText(
            """
            {
              "permission": {
                "shell": {
                  "rm *": "deny",
                  "git status": "allow"
                },
                "read": {
                  "*.env": "deny"
                }
              }
            }
            """.trimIndent()
        )
        val storeAton = LocalDirectoryFileStore(rootAton)
        val projectRules = ProjectConfigLoader.loadPermissionRules(storeAton)
        assertEquals(3, projectRules.size)
        assertTrue(projectRules.all { ProjectConfigLoader.isProjectRule(it) })

        // App rule intentionally overrides project's `rm *` deny rule because app rules come AFTER project rules (last match wins)
        val appRules = mutableListOf(
            PermissionRuleEntity(
                id = "app_override_rm",
                category = PermissionCategory.EXECUTE_COMMANDS.name,
                scope = "shell:rm *",
                decision = PermissionDecision.ALLOW_ONCE.name
            )
        )
        val permManager = AgentPermissionManager(
            rulesProvider = { appRules },
            ruleSaver = {},
            projectRulesProvider = { projectRules }
        )

        val shellTool = FakeTool("run_terminal_command", ToolOperationKind.COMMAND)
        val readTool = FakeTool("read_file", ToolOperationKind.READ)

        val gitStatusEval = permManager.evaluate(
            tool = shellTool,
            targetPaths = emptyList(),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.ASK_EVERY_TIME,
            projectId = "proj_1",
            commandText = "git status"
        )
        assertEquals(PermissionCheckOutcome.ALLOW, gitStatusEval.outcome)

        val rmEval = permManager.evaluate(
            tool = shellTool,
            targetPaths = emptyList(),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = "proj_1",
            commandText = "rm -rf tmp"
        )
        // App rule is merged AFTER project rule, so app's ALLOW_ONCE overrides project's DENY
        assertEquals(PermissionCheckOutcome.REQUIRE_APPROVAL, rmEval.outcome)

        val envEval = permManager.evaluate(
            tool = readTool,
            targetPaths = listOf("config/.env"),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = "proj_1"
        )
        assertEquals(PermissionCheckOutcome.DENY, envEval.outcome)

        // Verify fallback to opencode.json when aton.json is absent
        val rootOpencode = tempFolder.newFolder("project_opencode_json")
        File(rootOpencode, "opencode.json").writeText(
            """{"permission": {"edit:build.gradle.kts": "deny"}}"""
        )
        val opencodeRules = ProjectConfigLoader.loadPermissionRules(LocalDirectoryFileStore(rootOpencode))
        assertEquals(1, opencodeRules.size)
        assertEquals("edit:build.gradle.kts", opencodeRules.first().scope)
        assertEquals(PermissionDecision.DENY.name, opencodeRules.first().decision)
    }

    @Test
    fun `missing folders and malformed config files fail silently`() = runBlocking {
        val emptyRoot = tempFolder.newFolder("empty_project")
        File(emptyRoot, "aton.json").writeText("{not valid json!!!")
        File(emptyRoot, ".aton/commands").mkdirs()
        File(emptyRoot, ".aton/commands/empty.md").writeText("   ")

        val loaded = ProjectConfigLoader.loadAll(LocalDirectoryFileStore(emptyRoot))
        assertTrue(loaded.commands.isEmpty())
        assertTrue(loaded.skills.isEmpty())
        assertTrue(loaded.permissionRules.isEmpty())
        assertFalse(loaded.commands.any { ProjectConfigLoader.isProjectCommand(it) })
    }
}
