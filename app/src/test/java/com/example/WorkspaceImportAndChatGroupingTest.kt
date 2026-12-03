package com.example

import com.atoncode.app.core.agent.AgentExecutionContext
import com.atoncode.app.core.agent.AgentPermissionManager
import com.atoncode.app.core.agent.AgentToolRegistry
import com.atoncode.app.core.agent.ImportedProjectWorkspaceInfo
import com.atoncode.app.core.agent.PermissionCheckOutcome
import com.atoncode.app.core.agent.createWorkspaceAndShellTools
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.core.files.ProjectPathResolver
import com.atoncode.app.core.files.ProjectWorkspaceManager
import com.atoncode.app.core.files.WorkingDirResolution
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.feature.chat.TurnToolSegment
import com.atoncode.app.feature.chat.deduplicateTermuxStatus
import com.atoncode.app.feature.chat.formatMergedToolTarget
import com.atoncode.app.feature.chat.mergeRepeatedReads
import com.atoncode.app.feature.chat.partitionTurnToolSegments
import com.atoncode.app.feature.chat.truncateOutputForDisplay
import com.atoncode.app.feature.chat.visibleRecentRows
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class WorkspaceImportAndChatGroupingTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun pathResolver_defaultWorkspaceRoot_fallback_andSandboxErrorIncludeExactPath() {
        assertEquals(
            "/storage/emulated/0/AtonCodeProjects",
            ProjectPathResolver.DEFAULT_WORKSPACE_ROOT_PATH
        )
        assertEquals(
            "/storage/emulated/0/AtonCodeProjects/demo-app",
            ProjectPathResolver.projectDirForName("demo-app")
        )

        // All-files permission gating across SDK levels
        assertTrue(ProjectPathResolver.hasAllFilesAccessForSdk(sdkInt = 33, isExternalStorageManager = true))
        assertFalse(ProjectPathResolver.hasAllFilesAccessForSdk(sdkInt = 33, isExternalStorageManager = false))
        assertTrue(ProjectPathResolver.hasAllFilesAccessForSdk(sdkInt = 29, isExternalStorageManager = false, hasLegacyWriteStorage = true))
        assertFalse(ProjectPathResolver.hasAllFilesAccessForSdk(sdkInt = 29, isExternalStorageManager = false, hasLegacyWriteStorage = false))

        // Limited storage fallback vs full workspace root
        val fallbackDir = File(tempFolder.root, "app_external/projects")
        assertEquals(
            "/storage/emulated/0/AtonCodeProjects",
            ProjectPathResolver.resolveWorkspaceRoot(hasAllFilesAccess = true, fallbackProjectsDir = fallbackDir).path
        )
        assertEquals(
            fallbackDir.path,
            ProjectPathResolver.resolveWorkspaceRoot(hasAllFilesAccess = false, fallbackProjectsDir = fallbackDir).path
        )

        // Ensure directory fails with exact path if file collision exists
        val blockerFile = tempFolder.newFile("blocked_root")
        val ensureBlocked = ProjectPathResolver.ensureWorkspaceRootDirectory(blockerFile)
        assertFalse(ensureBlocked.isReady)
        assertTrue(ensureBlocked.errorMessage.orEmpty().contains(blockerFile.absolutePath))

        // Workspace containment & attempted absolute path
        assertTrue(
            ProjectPathResolver.isInsideWorkspace(
                "/storage/emulated/0/AtonCodeProjects/my-site",
                "/storage/emulated/0/AtonCodeProjects"
            )
        )
        assertFalse(
            ProjectPathResolver.isInsideWorkspace(
                "/storage/emulated/0/Download/my-site",
                "/storage/emulated/0/AtonCodeProjects"
            )
        )
        assertEquals(
            "/storage/emulated/0/AtonCodeProjects/my-site/src/App.kt",
            ProjectPathResolver.resolveAttemptedAbsolutePath(
                projectDisplayPath = "/storage/emulated/0/AtonCodeProjects/my-site",
                rawOrRelativePath = "src/App.kt"
            )
        )

        // Sandbox violation in run_command includes attempted path and import_project guidance
        val fakeExt = tempFolder.newFolder("ext")
        val res = ProjectPathResolver.resolveLocalWorkingDirectory(
            projectDisplayPath = "${fakeExt.absolutePath}/AtonCodeProjects/my-site",
            requestedSubdir = "/etc",
            externalStorageRoot = fakeExt.absolutePath
        )
        assertTrue(res is WorkingDirResolution.Failure)
        val msg = (res as WorkingDirResolution.Failure).errorMessage
        assertTrue(msg.contains("/etc"))
        assertTrue(msg.contains("import_project"))
    }

    @Test
    fun copyProjectIntoWorkspace_skipsBuildCaches_preservesGitObjectsByDefault_andResolvesConflicts() = runTest {
        val workspaceRoot = tempFolder.newFolder("AtonCodeProjects")
        val externalSrc = tempFolder.newFolder("Download", "sample-app")

        File(externalSrc, "src/Main.kt").apply { parentFile?.mkdirs(); writeText("fun main() {}") }
        File(externalSrc, "build/output.apk").apply { parentFile?.mkdirs(); writeText("ignored") }
        File(externalSrc, "node_modules/pkg/index.js").apply { parentFile?.mkdirs(); writeText("ignored") }
        File(externalSrc, ".gradle/cache.bin").apply { parentFile?.mkdirs(); writeText("ignored") }
        File(externalSrc, ".git/HEAD").apply { parentFile?.mkdirs(); writeText("ref: refs/heads/main\n") }
        File(externalSrc, ".git/objects/ab/1234").apply { parentFile?.mkdirs(); writeText("git-obj") }

        val firstCopy = ProjectWorkspaceManager.copyProjectIntoWorkspace(
            sourceFile = externalSrc,
            workspaceRoot = workspaceRoot
        ).getOrThrow()

        assertFalse(firstCopy.alreadyInWorkspace)
        assertEquals("sample-app", firstCopy.projectName)
        assertTrue(File(firstCopy.destinationDir, "src/Main.kt").exists())
        assertTrue(File(firstCopy.destinationDir, ".git/HEAD").exists())
        assertTrue("Git objects should be kept by default", File(firstCopy.destinationDir, ".git/objects/ab/1234").exists())
        assertFalse(File(firstCopy.destinationDir, "build").exists())
        assertFalse(File(firstCopy.destinationDir, "node_modules").exists())
        assertFalse(File(firstCopy.destinationDir, ".gradle").exists())

        // Second copy with same name creates -2 without overwriting
        val conflictCopy = ProjectWorkspaceManager.copyProjectIntoWorkspace(
            sourceFile = externalSrc,
            workspaceRoot = workspaceRoot,
            skipGitObjects = true
        ).getOrThrow()
        assertEquals("sample-app-2", conflictCopy.projectName)
        assertTrue(File(conflictCopy.destinationDir, "src/Main.kt").exists())
        assertTrue(File(conflictCopy.destinationDir, ".git/HEAD").exists())
        assertFalse("Git objects skipped only when skipGitObjects=true", File(conflictCopy.destinationDir, ".git/objects/ab/1234").exists())

        // Copying a project already inside workspace returns alreadyInWorkspace = true without duplicating
        val inPlace = ProjectWorkspaceManager.copyProjectIntoWorkspace(
            sourceFile = firstCopy.destinationDir,
            workspaceRoot = workspaceRoot
        ).getOrThrow()
        assertTrue(inPlace.alreadyInWorkspace)
        assertEquals(0, inPlace.filesCopied)
        assertEquals(firstCopy.destinationDir.canonicalPath, inPlace.destinationDir.canonicalPath)
    }

    @Test
    fun copyProjectIntoWorkspace_zipImportAndZipSlipProtection() = runTest {
        val workspaceRoot = tempFolder.newFolder("ws_zip")
        val cleanZip = tempFolder.newFile("portfolio.zip")
        ZipOutputStream(FileOutputStream(cleanZip)).use { zos ->
            zos.putNextEntry(ZipEntry("portfolio/index.html"))
            zos.write("<h1>Hi</h1>".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("portfolio/node_modules/x.js"))
            zos.write("skip".toByteArray())
            zos.closeEntry()
        }

        val zipResult = ProjectWorkspaceManager.copyProjectIntoWorkspace(
            sourceFile = cleanZip,
            workspaceRoot = workspaceRoot
        ).getOrThrow()
        assertEquals("portfolio", zipResult.projectName)
        assertTrue(File(zipResult.destinationDir, "index.html").exists())
        assertFalse(File(zipResult.destinationDir, "node_modules/x.js").exists())

        val evilZip = tempFolder.newFile("evil.zip")
        ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../../outside.txt"))
            zos.write("pwn".toByteArray())
            zos.closeEntry()
        }
        val evilResult = ProjectWorkspaceManager.copyProjectIntoWorkspace(
            sourceFile = evilZip,
            workspaceRoot = workspaceRoot
        )
        assertTrue(evilResult.isFailure)
        assertTrue(evilResult.exceptionOrNull()?.message.orEmpty().contains("traversal", ignoreCase = true))
    }

    @Test
    fun migrateLegacyProjects_copiesIntoNewRootWithoutDeletingOriginals() = runTest {
        val legacyRoot = tempFolder.newFolder("AtonCode")
        val targetRoot = tempFolder.newFolder("AtonCodeProjects")

        val oldProj = File(legacyRoot, "alpha").apply { mkdirs() }
        File(oldProj, "main.py").writeText("print('alpha')")
        // Existing folder conflict in targetRoot
        File(targetRoot, "alpha").mkdirs()

        val result = ProjectWorkspaceManager.migrateLegacyProjects(
            legacyRoot = legacyRoot,
            targetRoot = targetRoot,
            deleteOriginals = false
        ).getOrThrow()

        assertTrue(result.errors.isEmpty())
        assertFalse(result.originalsDeleted)
        assertEquals(1, result.migrated.size)
        assertEquals("alpha-2", result.migrated.first().projectName)
        assertTrue(File(targetRoot, "alpha-2/main.py").exists())
        assertTrue("Originals must remain intact when deleteOriginals=false", File(oldProj, "main.py").exists())
    }

    @Test
    fun permissionManager_andTools_allowExternalReadForImportAndList_butBlockUnsafeReadsAndWrites() = runTest {
        val registry = AgentToolRegistry(includeWorkspaceShellTools = true)
        val workspaceShellTools = createWorkspaceAndShellTools().associateBy { it.name }

        val importTool = workspaceShellTools.getValue("import_project")
        val listExtTool = workspaceShellTools.getValue("list_dir_external")
        val readTool = registry.getTool("read_file")!!
        val writeTool = registry.getTool("write_file")!!

        val allowAllMgr = AgentPermissionManager(rulesProvider = { emptyList() }, ruleSaver = {})

        val importEval = allowAllMgr.evaluate(
            tool = importTool,
            targetPaths = listOf("/storage/emulated/0/Download/my-repo"),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = "p1",
            projectDisplayPath = "/storage/emulated/0/AtonCodeProjects/active"
        )
        assertEquals(PermissionCheckOutcome.ALLOW, importEval.outcome)

        val listExtEval = allowAllMgr.evaluate(
            tool = listExtTool,
            targetPaths = listOf("/storage/emulated/0/Download"),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.ALLOW_READ_ONLY,
            projectId = null,
            projectDisplayPath = null
        )
        assertEquals(PermissionCheckOutcome.ALLOW, listExtEval.outcome)

        // Parent traversal blocked even for external read-only tools
        val traversalListEval = allowAllMgr.evaluate(
            tool = listExtTool,
            targetPaths = listOf("/storage/emulated/0/Download/../secret"),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = null,
            projectDisplayPath = "/storage/emulated/0/AtonCodeProjects/active"
        )
        assertEquals(PermissionCheckOutcome.DENY, traversalListEval.outcome)

        // Explicit external_directory DENY blocks external tools
        val denyExtMgr = AgentPermissionManager(
            rulesProvider = {
                listOf(
                    PermissionRuleEntity(
                        id = "r1",
                        category = "EXTERNAL_FILES",
                        scope = "external_directory:/storage/emulated/0/Download/**",
                        decision = PermissionDecision.DENY.name
                    )
                )
            },
            ruleSaver = {}
        )
        val deniedExt = denyExtMgr.evaluate(
            tool = importTool,
            targetPaths = listOf("/storage/emulated/0/Download/my-repo"),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = "p1",
            projectDisplayPath = "/storage/emulated/0/AtonCodeProjects/active"
        )
        assertEquals(PermissionCheckOutcome.DENY, deniedExt.outcome)

        // Regular read_file / write_file outside project sandbox fail with exact path + import_project hint
        val blockedRead = allowAllMgr.evaluate(
            tool = readTool,
            targetPaths = listOf("/storage/emulated/0/Download/secret.txt"),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = "p1",
            projectDisplayPath = "/storage/emulated/0/AtonCodeProjects/active"
        )
        assertEquals(PermissionCheckOutcome.DENY, blockedRead.outcome)
        assertTrue(blockedRead.reason.contains("/storage/emulated/0/Download/secret.txt"))
        assertTrue(blockedRead.reason.contains("import_project"))

        val blockedWrite = allowAllMgr.evaluate(
            tool = writeTool,
            targetPaths = listOf("/storage/emulated/0/Download/out.txt"),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = "p1",
            projectDisplayPath = "/storage/emulated/0/AtonCodeProjects/active"
        )
        assertEquals(PermissionCheckOutcome.DENY, blockedWrite.outcome)
        assertTrue(blockedWrite.reason.contains("import_project"))

        // Tool execution: import_project when source_path == active project inside workspace succeeds without calling importer
        val wsRoot = tempFolder.newFolder("ws_tool_root")
        val existingProj = File(wsRoot, "demo").apply { mkdirs() }
        var importerCalled = false
        val inPlaceCtx = AgentExecutionContext(
            sessionId = "s1",
            taskId = "t1",
            projectId = "p1",
            projectName = "demo",
            projectDescription = "",
            projectDisplayPath = existingProj.absolutePath,
            storage = null,
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            workspaceRootProvider = { wsRoot.absolutePath },
            projectImporter = { _, _, _ ->
                importerCalled = true
                Result.success(
                    ImportedProjectWorkspaceInfo("p1", "demo", existingProj.absolutePath, 0, true)
                )
            }
        )
        val inPlaceRes = importTool.execute(
            buildJsonObject { put("source_path", existingProj.absolutePath) },
            inPlaceCtx
        )
        assertTrue(inPlaceRes.isSuccess)
        assertFalse(importerCalled)
        assertTrue(inPlaceRes.outputText.contains("already in the workspace", ignoreCase = true))

        // list_dir_external lists external dir and reports exact missing path when not found
        val extDir = tempFolder.newFolder("ext_scan").apply {
            File(this, "app").mkdirs()
            File(this, "archive.zip").writeText("zipdata")
        }
        val listOk = listExtTool.execute(
            buildJsonObject { put("path", extDir.absolutePath) },
            inPlaceCtx
        )
        assertTrue(listOk.isSuccess)
        assertTrue(listOk.outputText.contains("app/"))
        assertTrue(listOk.outputText.contains("archive.zip"))

        val missingPath = File(extDir, "does-not-exist").absolutePath
        val listErr = listExtTool.execute(
            buildJsonObject { put("path", missingPath) },
            inPlaceCtx
        )
        assertFalse(listErr.isSuccess)
        assertTrue(listErr.errorMessage.orEmpty().contains(missingPath))
        assertTrue(listErr.errorMessage.orEmpty().contains("not found", ignoreCase = true))
    }

    @Test
    fun chatToolGrouping_mergesRepeatedReads_deduplicatesTermuxStatus_splitsCommands_andCapsRows() {
        fun exec(
            id: String,
            tool: String,
            path: String? = null,
            args: String = "{}",
            summary: String = ""
        ) = ToolExecutionEntity(
            id = id,
            sessionId = "s1",
            messageId = "m1",
            toolName = tool,
            argumentsJson = args,
            summary = summary,
            targetPath = path,
            status = "COMPLETED",
            createdAt = 100L
        )

        val executions = listOf(
            exec("t1", "termux_status", summary = "Checking Termux"),
            exec("t2", "read_file", path = "src/style.css"),
            exec("t3", "read_file", path = "./src/style.css"),
            exec("t4", "termux_status", summary = "Checked Termux"),
            exec("t5", "read_file", path = "src/style.css"),
            exec("t6", "list_dir", path = "src"),
            exec("c1", "run_command", args = """{"command":"npm test"}"""),
            exec("q1", "question", args = """{"header":"Confirm","question":"Continue?"}"""),
            exec("t7", "write_file", path = "src/app.js")
        )

        // 1. termux_status deduplicated to at most 1 per turn (keeps latest)
        val deduped = deduplicateTermuxStatus(executions)
        assertEquals(1, deduped.count { it.toolName == "termux_status" })
        assertEquals("t4", deduped.first { it.toolName == "termux_status" }.id)

        // 2. Partition separates tool groups from command cards & questions in order
        val segments = partitionTurnToolSegments(executions)
        assertEquals(4, segments.size)
        val group1 = segments[0] as TurnToolSegment.ToolGroupSegment
        assertEquals(5, group1.totalStepCount) // 1 termux_status (deduped) + 3 reads + 1 list_dir
        assertEquals(3, group1.items.size) // merged style.css + termux_status + list_dir
        val mergedStyle = group1.items.first { formatMergedToolTarget(it.primary) == "style.css" }
        assertEquals(3, mergedStyle.repeatCount)
        assertEquals("style.css", formatMergedToolTarget(mergedStyle.primary))

        assertTrue(segments[1] is TurnToolSegment.CommandSegment)
        assertTrue(segments[2] is TurnToolSegment.QuestionSegment)
        assertTrue(segments[3] is TurnToolSegment.ToolGroupSegment)

        // 3. Row capping at 20 with Show all N count
        val many = (1..25).map { idx -> exec("r$idx", "read_file", path = "file_$idx.kt") }
        val mergedMany = mergeRepeatedReads(many)
        val (collapsedRows, totalHiddenSourceCount) = visibleRecentRows(mergedMany, showAll = false)
        assertEquals(20, collapsedRows.size)
        assertEquals(25, totalHiddenSourceCount)
        assertEquals("file_6.kt", collapsedRows.first().primary.targetPath)
        assertEquals("file_25.kt", collapsedRows.last().primary.targetPath)

        val (expandedRows, totalExpanded) = visibleRecentRows(mergedMany, showAll = true)
        assertEquals(25, expandedRows.size)
        assertEquals(0, totalExpanded)

        // 4. Display output truncation > 3000 chars without touching original text
        val rawLong = "x".repeat(3500)
        val (truncated, wasTruncated) = truncateOutputForDisplay(rawLong)
        assertTrue(wasTruncated)
        assertTrue(truncated.length < rawLong.length)
        assertTrue(truncated.contains("3500 chars"))
        assertNotNull(truncated)
    }
}
