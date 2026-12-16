package com.example

import com.atoncode.app.core.agent.AgentExecutionContext
import com.atoncode.app.core.agent.AgentPermissionManager
import com.atoncode.app.core.agent.AgentToolRegistry
import com.atoncode.app.core.agent.PermissionCheckOutcome
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.files.ExternalFileOps
import com.atoncode.app.core.files.LocalDirectoryFileStore
import com.atoncode.app.core.files.ProjectFileTransfer
import com.atoncode.app.core.files.TransferLocation
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.ToolOperationKind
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

// STEP 5c: move_file, copy_file and file_stat, external device operations and permission gates.
class Step5FileTransferToolsTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private fun projectContext(project: File): AgentExecutionContext = AgentExecutionContext(
        sessionId = "sess_5c",
        taskId = "task_5c",
        projectId = "proj_5c",
        projectName = "Demo",
        projectDisplayPath = project.absolutePath,
        storage = LocalDirectoryFileStore(project),
        agentMode = AgentMode.BUILD,
        permissionMode = PermissionMode.FULL_PROJECT_ACCESS
    )

    @Test
    fun classify_separatesProjectRelativeAbsoluteTraversalAndContentUri() {
        val rel = ProjectFileTransfer.classify("src/Main.kt").getOrThrow()
        assertTrue(rel is TransferLocation.ProjectRelative)
        assertEquals("src/Main.kt", (rel as TransferLocation.ProjectRelative).relativePath)

        val abs = ProjectFileTransfer.classify("/storage/emulated/0/Download/a.txt").getOrThrow()
        assertTrue(abs is TransferLocation.DevicePath)
        assertEquals("/storage/emulated/0/Download/a.txt", (abs as TransferLocation.DevicePath).absolutePath)

        assertTrue(ProjectFileTransfer.classify("   ").isFailure)
        assertTrue(ProjectFileTransfer.classify("../secret.txt").isFailure)
        assertTrue(
            "content://com.android.externalstorage.documents/tree/primary%3AProject".let {
                ProjectFileTransfer.classify(it).isFailure
            }
        )
    }

    @Test
    fun resolveForProject_normalizesAbsolutePathInsideProject() {
        val project = tempFolder.newFolder("resolve_proj")
        val insideAbs = File(project, "src/Main.kt").absolutePath
        val classified = ProjectFileTransfer.classify(insideAbs).getOrThrow()
        assertTrue(classified is TransferLocation.DevicePath)
        val resolved = ProjectFileTransfer.resolveForProject(classified, project.absolutePath).getOrThrow()
        assertEquals("src/Main.kt", (resolved as TransferLocation.ProjectRelative).relativePath)

        val outside = tempFolder.newFile("outside-transfer.txt").absolutePath
        val outsideResolved = ProjectFileTransfer.resolveForProject(
            ProjectFileTransfer.classify(outside).getOrThrow(),
            project.absolutePath
        ).getOrThrow()
        assertTrue(outsideResolved is TransferLocation.DevicePath)

        val rootClassified = ProjectFileTransfer.classify(project.absolutePath).getOrThrow()
        assertTrue(ProjectFileTransfer.resolveForProject(rootClassified, project.absolutePath).isFailure)
    }

    @Test
    fun externalCopy_refusesSilentOverwrite_thenOverwritesWhenAsked() {
        val src = tempFolder.newFile("copy_src.txt").apply { writeText("new") }
        val dst = tempFolder.newFile("copy_dst.txt").apply { writeText("old") }

        assertTrue(ExternalFileOps.copy(src, dst, overwrite = false).isFailure)
        assertEquals("old", dst.readText())
        assertEquals("new", src.readText())

        val out = ExternalFileOps.copy(src, dst, overwrite = true).getOrThrow()
        assertEquals("new", dst.readText())
        assertFalse(out.isDirectory)
        assertEquals(1, out.entriesAffected)
        assertTrue(src.exists())
    }

    @Test
    fun externalCopy_folderIntoExistingFolder_keepsItsNameAndRejectsSelf() {
        val srcDir = File(tempFolder.root, "tree-src").apply { mkdirs() }
        File(srcDir, "a.txt").writeText("A")
        File(srcDir, "nested").mkdirs()
        File(srcDir, "nested/b.txt").writeText("B")
        val destDir = File(tempFolder.root, "tree-dest").apply { mkdirs() }

        val out = ExternalFileOps.copy(srcDir, destDir, overwrite = false).getOrThrow()
        assertTrue(out.isDirectory)
        val copied = File(destDir, "tree-src")
        assertEquals(copied.absolutePath, out.destinationAbsolutePath)
        assertEquals("A", File(copied, "a.txt").readText())
        assertEquals("B", File(copied, "nested/b.txt").readText())

        assertTrue(ExternalFileOps.copy(srcDir, File(srcDir, "nested/self"), overwrite = false).isFailure)
    }

    @Test
    fun externalMove_movesFileAndFolder_andDoesNotSilentlyOverwrite() {
        val src = tempFolder.newFile("move_src.txt").apply { writeText("data") }
        val dest = File(tempFolder.root, "move_dest.txt")
        val fileOut = ExternalFileOps.move(src, dest, overwrite = false).getOrThrow()
        assertFalse(fileOut.isDirectory)
        assertFalse(src.exists())
        assertEquals("data", dest.readText())

        val folder = File(tempFolder.root, "move-folder").apply { mkdirs() }
        File(folder, "x.txt").writeText("X")
        val movedFolder = File(tempFolder.root, "moved-folder")
        val dirOut = ExternalFileOps.move(folder, movedFolder, overwrite = false).getOrThrow()
        assertTrue(dirOut.isDirectory)
        assertEquals(1, dirOut.entriesAffected)
        assertEquals("X", File(movedFolder, "x.txt").readText())
        assertFalse(folder.exists())

        val existing = File(tempFolder.root, "existing.txt").apply { writeText("keep") }
        val fresh = File(tempFolder.root, "fresh.txt").apply { writeText("fresh") }
        assertTrue(ExternalFileOps.move(fresh, existing, overwrite = false).isFailure)
        assertEquals("keep", existing.readText())
        assertTrue(fresh.exists())
    }

    @Test
    fun externalStat_reportsFileAndFolderMetadata() {
        val f = tempFolder.newFile("stat-file.bin").apply { writeBytes(ByteArray(7)) }
        val info = ExternalFileOps.stat(f).getOrThrow()
        assertFalse(info.isDirectory)
        assertEquals(7L, info.sizeBytes)
        assertTrue(info.canRead)
        assertTrue(info.lastModified > 0L)

        val folder = File(tempFolder.root, "stat-dir").apply { mkdirs() }
        File(folder, "one.txt").writeText("1")
        File(folder, "two.txt").writeText("2")
        val dirInfo = ExternalFileOps.stat(folder).getOrThrow()
        assertTrue(dirInfo.isDirectory)
        assertEquals(2, dirInfo.childCount)
        assertTrue(ExternalFileOps.stat(File(tempFolder.root, "missing-stat")).isFailure)
    }

    @Test
    fun registry_exposesTransferToolsWithExpectedKindsAndPlanGate() {
        val registry = AgentToolRegistry()
        val move = registry.getTool("move_file")
        val copy = registry.getTool("copy_file")
        val stat = registry.getTool("file_stat")
        assertNotNull(move)
        assertNotNull(copy)
        assertNotNull(stat)
        assertEquals(ToolOperationKind.RENAME, move!!.operationKind)
        assertEquals(ToolOperationKind.CREATE, copy!!.operationKind)
        assertEquals(ToolOperationKind.READ, stat!!.operationKind)
        val planNames = registry.toolsForMode(AgentMode.PLAN).map { it.name }.toSet()
        assertTrue("file_stat" in planNames)
        assertFalse("move_file" in planNames)
        assertFalse("copy_file" in planNames)
    }

    @Test
    fun projectTools_copyAndMoveInsideProject_withoutOverwrite() = runTest {
        val project = tempFolder.newFolder("proj_ops")
        File(project, "src").mkdirs()
        File(project, "src/a.txt").writeText("alpha")
        val ctx = projectContext(project)
        val registry = AgentToolRegistry()

        val copyRes = registry.getTool("copy_file")!!.execute(
            buildJsonObject { put("source", "src/a.txt"); put("destination", "src/b.txt") },
            ctx
        )
        assertTrue(copyRes.errorMessage ?: "", copyRes.isSuccess)
        assertEquals("alpha", File(project, "src/a.txt").readText())
        assertEquals("alpha", File(project, "src/b.txt").readText())
        assertEquals("src/b.txt", copyRes.targetPath)

        val moveRes = registry.getTool("move_file")!!.execute(
            buildJsonObject { put("source", "src/b.txt"); put("destination", "c.txt") },
            ctx
        )
        assertTrue(moveRes.errorMessage ?: "", moveRes.isSuccess)
        assertFalse(File(project, "src/b.txt").exists())
        assertEquals("alpha", File(project, "c.txt").readText())
        assertEquals("c.txt", moveRes.targetPath)
    }

    @Test
    fun projectTools_rejectExistingDestinationOverwriteSelfAndMissingParent() = runTest {
        val project = tempFolder.newFolder("proj_reject")
        File(project, "a.txt").writeText("A")
        File(project, "b.txt").writeText("B")
        File(project, "dir").mkdirs()
        File(project, "dir/x.txt").writeText("X")
        val ctx = projectContext(project)
        val registry = AgentToolRegistry()
        val copyTool = registry.getTool("copy_file")!!
        val moveTool = registry.getTool("move_file")!!

        val clash = copyTool.execute(
            buildJsonObject { put("source", "a.txt"); put("destination", "b.txt") },
            ctx
        )
        assertFalse(clash.isSuccess)
        assertTrue(clash.errorMessage.orEmpty().contains("already exists"))
        assertEquals("B", File(project, "b.txt").readText())

        val overwriteInside = copyTool.execute(
            buildJsonObject { put("source", "a.txt"); put("destination", "c.txt"); put("overwrite", true) },
            ctx
        )
        assertFalse(overwriteInside.isSuccess)
        assertTrue(overwriteInside.errorMessage.orEmpty().contains("overwrite=true"))
        assertFalse(File(project, "c.txt").exists())

        val intoSelf = moveTool.execute(
            buildJsonObject { put("source", "dir"); put("destination", "dir/sub") },
            ctx
        )
        assertFalse(intoSelf.isSuccess)
        assertTrue(intoSelf.errorMessage.orEmpty().contains("into itself"))

        val missingParent = copyTool.execute(
            buildJsonObject { put("source", "a.txt"); put("destination", "missing/c.txt") },
            ctx
        )
        assertFalse(missingParent.isSuccess)
        assertTrue(missingParent.errorMessage.orEmpty().contains("does not exist"))
    }

    @Test
    fun fileStat_reportsProjectAndDeviceMetadata() = runTest {
        val project = tempFolder.newFolder("proj_stat")
        File(project, "hello.txt").writeText("12345")
        val ctx = projectContext(project)
        val statTool = AgentToolRegistry().getTool("file_stat")!!

        val projectRes = statTool.execute(buildJsonObject { put("path", "hello.txt") }, ctx)
        assertTrue(projectRes.errorMessage ?: "", projectRes.isSuccess)
        assertTrue(projectRes.outputText.contains("Location: active project"))
        assertTrue(projectRes.outputText.contains("Size: 5 bytes"))
        assertEquals("hello.txt", projectRes.targetPath)

        val device = tempFolder.newFile("device-stat.bin").apply { writeText("abcd") }
        val deviceRes = statTool.execute(buildJsonObject { put("path", device.absolutePath) }, ctx)
        assertTrue(deviceRes.errorMessage ?: "", deviceRes.isSuccess)
        assertTrue(deviceRes.outputText.contains("Location: device"))
        assertTrue(deviceRes.outputText.contains("Size: 4 bytes"))
        assertEquals(device.absolutePath, deviceRes.targetPath)
    }

    @Test
    fun copyTool_absolutePathInsideProject_isTreatedAsProjectInternal() = runTest {
        val project = tempFolder.newFolder("proj_abs")
        File(project, "a.txt").writeText("A")
        File(project, "sub").mkdirs()
        val ctx = projectContext(project)
        val destAbs = File(project, "sub/b.txt")
        val res = AgentToolRegistry().getTool("copy_file")!!.execute(
            buildJsonObject {
                put("source", File(project, "a.txt").absolutePath)
                put("destination", destAbs.absolutePath)
            },
            ctx
        )
        assertTrue(res.errorMessage ?: "", res.isSuccess)
        assertEquals("A", destAbs.readText())
        assertEquals("sub/b.txt", res.targetPath)
        assertTrue(File(project, "a.txt").exists())
    }

    @Test
    fun transferTools_devicePaths_copyAndMoveOutsideProject() = runTest {
        val project = tempFolder.newFolder("proj_device")
        val ctx = projectContext(project)
        val registry = AgentToolRegistry()
        val src = tempFolder.newFile("device-src.txt").apply { writeText("payload") }
        val copyDest = File(tempFolder.root, "device-copy.txt")

        val copyRes = registry.getTool("copy_file")!!.execute(
            buildJsonObject { put("source", src.absolutePath); put("destination", copyDest.absolutePath) },
            ctx
        )
        assertTrue(copyRes.errorMessage ?: "", copyRes.isSuccess)
        assertEquals("payload", copyDest.readText())
        assertTrue(src.exists())
        assertEquals(copyDest.absolutePath, copyRes.targetPath)

        val moveDest = File(tempFolder.root, "device-moved.txt")
        val moveRes = registry.getTool("move_file")!!.execute(
            buildJsonObject { put("source", src.absolutePath); put("destination", moveDest.absolutePath) },
            ctx
        )
        assertTrue(moveRes.errorMessage ?: "", moveRes.isSuccess)
        assertFalse(src.exists())
        assertEquals("payload", moveDest.readText())
    }

    @Test
    fun permission_externalTransferRequiresApproval_andRulesApply() = runTest {
        val project = tempFolder.newFolder("proj_perm")
        val registry = AgentToolRegistry()
        val move = registry.getTool("move_file")!!
        val copy = registry.getTool("copy_file")!!
        val stat = registry.getTool("file_stat")!!
        val manager = AgentPermissionManager(rulesProvider = { emptyList() }, ruleSaver = {})
        val externalFile = "/storage/emulated/0/Download/out.txt"

        val externalCopy = manager.evaluate(
            tool = copy,
            targetPaths = listOf("a.txt", externalFile),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = "proj_perm",
            projectDisplayPath = project.absolutePath
        )
        assertEquals(PermissionCheckOutcome.REQUIRE_APPROVAL, externalCopy.outcome)
        assertEquals(PermissionCategory.EXTERNAL_FILES, externalCopy.category)

        val externalStat = manager.evaluate(
            tool = stat,
            targetPaths = listOf(externalFile),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = "proj_perm",
            projectDisplayPath = project.absolutePath
        )
        assertEquals(PermissionCheckOutcome.REQUIRE_APPROVAL, externalStat.outcome)

        val traversal = manager.evaluate(
            tool = move,
            targetPaths = listOf("../escape.txt", externalFile),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = "proj_perm",
            projectDisplayPath = project.absolutePath
        )
        assertEquals(PermissionCheckOutcome.DENY, traversal.outcome)

        val readOnly = manager.evaluate(
            tool = copy,
            targetPaths = listOf("a.txt", externalFile),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.ALLOW_READ_ONLY,
            projectId = "proj_perm",
            projectDisplayPath = project.absolutePath
        )
        assertEquals(PermissionCheckOutcome.DENY, readOnly.outcome)

        val internalEval = manager.evaluate(
            tool = copy,
            targetPaths = listOf(
                File(project, "a.txt").absolutePath,
                File(project, "inside.txt").absolutePath
            ),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = "proj_perm",
            projectDisplayPath = project.absolutePath
        )
        assertEquals(PermissionCheckOutcome.ALLOW, internalEval.outcome)

        val denyMgr = AgentPermissionManager(
            rulesProvider = {
                listOf(
                    PermissionRuleEntity(
                        id = "deny_ext",
                        category = "EXTERNAL_FILES",
                        scope = "external_directory:/storage/emulated/0/Download/**",
                        decision = PermissionDecision.DENY.name
                    )
                )
            },
            ruleSaver = {}
        )
        val denied = denyMgr.evaluate(
            tool = copy,
            targetPaths = listOf("a.txt", externalFile),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = "proj_perm",
            projectDisplayPath = project.absolutePath
        )
        assertEquals(PermissionCheckOutcome.DENY, denied.outcome)

        val allowMgr = AgentPermissionManager(
            rulesProvider = {
                listOf(
                    PermissionRuleEntity(
                        id = "allow_ext",
                        category = "EXTERNAL_FILES",
                        scope = "external_directory:/storage/emulated/0/Download/**",
                        decision = PermissionDecision.ALWAYS_ALLOW.name
                    )
                )
            },
            ruleSaver = {}
        )
        val allowed = allowMgr.evaluate(
            tool = copy,
            targetPaths = listOf("a.txt", externalFile),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = "proj_perm",
            projectDisplayPath = project.absolutePath
        )
        assertEquals(PermissionCheckOutcome.ALLOW, allowed.outcome)
    }
}
