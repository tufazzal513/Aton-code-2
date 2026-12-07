package com.example

import com.atoncode.app.core.agent.AgentExecutionContext
import com.atoncode.app.core.agent.AgentToolRegistry
import com.atoncode.app.core.files.ProjectPathResolver
import com.atoncode.app.core.files.WorkingDirResolution
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionMode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProjectPathResolverTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun pathResolver_neverEmitsTilde_expandsLegacyPaths_andPreservesSpaces() {
        val fromDocId = ProjectPathResolver.formatDocumentIdDisplayPath(
            docId = "primary:AtonCode/test project"
        )
        assertEquals("/storage/emulated/0/AtonCode/test project", fromDocId)
        assertFalse(fromDocId.contains("~"))

        assertEquals(
            "/storage/emulated/0/AtonCode/test project",
            ProjectPathResolver.resolveAbsolutePath("~/AtonCode/test project")
        )
        assertEquals(
            "/storage/emulated/0/AtonCode/test project",
            ProjectPathResolver.resolveAbsolutePath("/~/AtonCode/test project")
        )
        assertEquals(
            "/storage/emulated/0/AtonCode/test project",
            ProjectPathResolver.resolveAbsolutePath("~/AtonCode/../AtonCode/test project/")
        )
        assertEquals(
            "/storage/emulated/0/AtonCode/test project",
            ProjectPathResolver.resolveAbsolutePath(
                "content://com.android.externalstorage.documents/tree/primary%3AAtonCode%2Ftest%20project"
            )
        )
        assertNull(
            ProjectPathResolver.resolveAbsolutePath("content://com.android.providers.downloads.documents/document/42")
        )
    }

    @Test
    fun pathResolver_localWorkingDir_createsMissingDirUnderWritableRoot_andReportsExactNormalizedError() {
        val fakeExternalRoot = tempFolder.newFolder("ext_root")
        val missingProjectPath = "~/AtonCode/test project"

        val resolved = ProjectPathResolver.resolveLocalWorkingDirectory(
            projectDisplayPath = missingProjectPath,
            requestedSubdir = null,
            createProjectRootIfMissing = true,
            externalStorageRoot = fakeExternalRoot.absolutePath
        )
        assertTrue(resolved is WorkingDirResolution.Ready)
        val ready = resolved as WorkingDirResolution.Ready
        assertTrue(ready.createdMissingProjectRoot)
        assertTrue(ready.directory.exists())
        assertTrue(ready.directory.isDirectory)
        assertEquals(
            File(fakeExternalRoot, "AtonCode/test project").canonicalPath,
            ready.directory.canonicalPath
        )

        val outside = ProjectPathResolver.resolveLocalWorkingDirectory(
            projectDisplayPath = missingProjectPath,
            requestedSubdir = "../other",
            createProjectRootIfMissing = true,
            externalStorageRoot = fakeExternalRoot.absolutePath
        )
        assertTrue(outside is WorkingDirResolution.Failure)

        val blockedCreate = ProjectPathResolver.resolveLocalWorkingDirectory(
            projectDisplayPath = "~/AtonCode/does_not_exist",
            requestedSubdir = null,
            createProjectRootIfMissing = false,
            externalStorageRoot = fakeExternalRoot.absolutePath
        )
        assertTrue(blockedCreate is WorkingDirResolution.Failure)
        val errMsg = (blockedCreate as WorkingDirResolution.Failure).errorMessage
        assertFalse(errMsg.contains("/~/"))
        assertTrue(errMsg.contains(File(fakeExternalRoot, "AtonCode/does_not_exist").canonicalPath))
    }

    @Test
    fun runCommandTool_executesInsideFolderWithSpaces_whenUsingResolvedLocalPath() = runTest {
        val workspaceDir = File(tempFolder.root, "AtonCode/test project").apply { mkdirs() }
        val registry = AgentToolRegistry(includeWorkspaceShellTools = true)
        val runCommandTool = registry.getTool("run_command")!!

        val ctx = AgentExecutionContext(
            sessionId = "s-1",
            taskId = "t-1",
            projectId = "p-1",
            projectName = "test project",
            projectDescription = "Test",
            projectDisplayPath = workspaceDir.absolutePath,
            storage = null,
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS
        )

        val result = runCommandTool.execute(
            buildJsonObject { put("command", "pwd") },
            ctx
        )
        assertTrue("Expected run_command success, got error: ${result.errorMessage}", result.isSuccess)
        assertTrue(result.outputText.contains(workspaceDir.canonicalPath))
    }
}
