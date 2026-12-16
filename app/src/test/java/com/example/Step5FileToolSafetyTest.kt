package com.example

import com.atoncode.app.core.agent.AgentPermissionManager
import com.atoncode.app.core.agent.AgentToolRegistry
import com.atoncode.app.core.agent.PermissionCheckOutcome
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.files.FileSystemProvider
import com.atoncode.app.core.files.LocalDirectoryFileStore
import com.atoncode.app.core.files.ProtectedPaths
import com.atoncode.app.core.files.TrashPolicy
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

/**
 * STEP 5a + 5b — protected-path guard, FileSystemProvider alias and trash retention policy.
 * Pure-JVM tests (no Android APIs) runnable under `:app:testDebugUnitTest`.
 */
class Step5FileToolSafetyTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private class Fixture(val root: File) {
        val files = File(root, "files").apply { mkdirs() }
        val cache = File(root, "cache").apply { mkdirs() }
        val databases = File(root, "databases").apply { mkdirs() }
        val sharedPrefs = File(root, "shared_prefs").apply { mkdirs() }
        val trash = File(cache, ".aton_trash").apply { mkdirs() }
        val project: File = File(root.parentFile, "workspace_project").apply { mkdirs() }

        val guard = ProtectedPaths(
            appDataDir = root,
            appFilesDir = files,
            appCacheDir = cache,
            databasesDir = databases,
            sharedPrefsDir = sharedPrefs,
            trashDir = trash
        )
    }

    private fun fixture(): Fixture {
        val appData = tempFolder.newFolder("appdata")
        return Fixture(appData)
    }

    // ---------------------------------------------------------------- 5a: alias

    @Test
    fun fileSystemProvider_aliasResolvesToProjectStorageOperations() {
        val dir = tempFolder.newFolder("aliasproj")
        val provider: FileSystemProvider = LocalDirectoryFileStore(dir)
        assertNotNull(provider)
        assertTrue(provider is LocalDirectoryFileStore)
    }

    // ------------------------------------------------------- 5a: relative paths

    @Test
    fun relativePath_isNotTreatedAsAbsolute_andIsAllowed() {
        val f = fixture()
        assertNull(f.guard.check("src/main/Main.kt", f.project.absolutePath))
        assertNull(f.guard.check("", f.project.absolutePath))
        assertNull(f.guard.check(null, f.project.absolutePath))
    }

    @Test
    fun absolutePathInsideActiveProject_isAllowed() {
        val f = fixture()
        val inside = File(f.project, "app/build.gradle.kts")
        assertNull(f.guard.check(inside.absolutePath, f.project.absolutePath))
    }

    // -------------------------------------------------- 5a: protected areas

    @Test
    fun appPrivateDataDir_isBlocked() {
        val f = fixture()
        val hit = f.guard.check(File(f.files, "some_internal.txt").absolutePath, f.project.absolutePath)
        assertNotNull(hit)
        assertEquals(ProtectedPaths.ProtectedReason.APP_PRIVATE_DATA, hit!!.reason)
    }

    @Test
    fun appDatabase_isBlocked() {
        val f = fixture()
        val hit = f.guard.check(File(f.databases, "aton_code.db").absolutePath, f.project.absolutePath)
        assertNotNull(hit)
        assertEquals(ProtectedPaths.ProtectedReason.APP_DATABASE, hit!!.reason)
    }

    @Test
    fun keyVaultSharedPrefs_isBlocked() {
        val f = fixture()
        val vault = File(f.sharedPrefs, "${ProtectedPaths.KEY_VAULT_PREFS_NAME}.xml")
        val hit = f.guard.check(vault.absolutePath, f.project.absolutePath)
        assertNotNull(hit)
        assertEquals(ProtectedPaths.ProtectedReason.KEY_STORAGE, hit!!.reason)
    }

    @Test
    fun trashArea_isBlocked() {
        val f = fixture()
        val hit = f.guard.check(File(f.trash, "entry-1/deleted.txt").absolutePath, f.project.absolutePath)
        assertNotNull(hit)
        assertEquals(ProtectedPaths.ProtectedReason.TRASH, hit!!.reason)
    }

    // -------------------------------------------------- 5a: traversal & tricks

    @Test
    fun dotDotTraversal_landingInProtectedDir_isBlocked() {
        val f = fixture()
        // files/../databases/aton_code.db canonicalises into the protected databases dir.
        val sneaky = File(f.files, "../databases/aton_code.db").absolutePath
        val hit = f.guard.check(sneaky, f.project.absolutePath)
        assertNotNull(hit)
        assertEquals(ProtectedPaths.ProtectedReason.APP_DATABASE, hit!!.reason)
    }

    @Test
    fun symlinkIntoTrespass_appData_isBlocked() {
        val f = fixture()
        val link = File(f.project, "escape_link")
        val created = runCatching {
            Files.createSymbolicLink(link.toPath(), f.files.toPath())
            true
        }.getOrDefault(false)
        if (!created) return // filesystem without symlink support — skip

        val hit = f.guard.check(File(link, "inside.txt").absolutePath, f.project.absolutePath)
        assertNotNull(hit)
        assertEquals(ProtectedPaths.ProtectedReason.APP_PRIVATE_DATA, hit!!.reason)
    }

    @Test
    fun androidDataAndObb_areBlocked_withHonestMessage() {
        val f = fixture()
        val dataHit = f.guard.check("/storage/emulated/0/Android/data/com.example/files", f.project.absolutePath)
        assertNotNull(dataHit)
        assertEquals(ProtectedPaths.ProtectedReason.ANDROID_PRIVATE_STORAGE, dataHit!!.reason)
        assertTrue(dataHit.message.contains("Android/data"))

        val obbHit = f.guard.check("/storage/emulated/0/Android/obb/com.example", f.project.absolutePath)
        assertNotNull(obbHit)
        assertEquals(ProtectedPaths.ProtectedReason.ANDROID_PRIVATE_STORAGE, obbHit!!.reason)
    }

    @Test
    fun androidDatabase_notPrivate_isAllowed() {
        val f = fixture()
        // "Android/database" is NOT the scoped-storage data/obb area and must not be blocked.
        assertNull(f.guard.check("/storage/emulated/0/Android/database/notes.txt", f.project.absolutePath))
    }

    @Test
    fun safContentUri_isRejectedAsInvalidUri() {
        val f = fixture()
        val hit = f.guard.check(
            "content://com.android.externalstorage.documents/tree/primary%3AProject",
            f.project.absolutePath
        )
        assertNotNull(hit)
        assertEquals(ProtectedPaths.ProtectedReason.INVALID_URI, hit!!.reason)
    }

    @Test
    fun projectInsideProtectedRoot_stillWins() {
        val f = fixture()
        // A project explicitly attached under the app's external files dir must remain reachable.
        val project = File(f.files, "projects/demo").apply { mkdirs() }
        val candidate = File(project, "README.md").absolutePath
        assertNull(f.guard.check(candidate, project.absolutePath))
    }

    // ------------------------------------------------------------ 5b: trash TTL

    @Test
    fun trashPolicy_expiresEntriesOlderThanTtl() {
        val root = tempFolder.newFolder("trash_age")
        val now = System.currentTimeMillis()
        val old = File(root, "old").apply { mkdirs() }
        File(old, "a.txt").writeText("old")
        old.setLastModified(now - (8L * 24 * 60 * 60 * 1000))

        val fresh = File(root, "fresh").apply { mkdirs() }
        File(fresh, "b.txt").writeText("fresh")
        fresh.setLastModified(now)

        val plan = TrashPolicy.planSweep(
            entries = listOf(old, fresh),
            nowMs = now,
            maxAgeMs = TrashPolicy.DEFAULT_MAX_AGE_MS,
            maxTotalBytes = TrashPolicy.DEFAULT_MAX_TOTAL_BYTES
        )
        assertEquals(listOf(old.absolutePath), plan.deletable.map { it.absolutePath })
        assertTrue(plan.overSizeCapNeedingConfirmation.isEmpty())
    }

    @Test
    fun trashPolicy_overCap_deletesOldestFirst() {
        val root = tempFolder.newFolder("trash_cap")
        val now = System.currentTimeMillis()
        fun entry(name: String, bytes: Int, ageMs: Long): File {
            val dir = File(root, name).apply { mkdirs() }
            File(dir, "payload.bin").writeBytes(ByteArray(bytes))
            dir.setLastModified(now - ageMs)
            return dir
        }
        // 4 x 20 MB = 80 MB > 50 MB cap; the two oldest must go first.
        val oldest = entry("e1", 20 * 1024 * 1024, 4000L)
        val older = entry("e2", 20 * 1024 * 1024, 3000L)
        val newer = entry("e3", 20 * 1024 * 1024, 2000L)
        val newest = entry("e4", 20 * 1024 * 1024, 1000L)

        val plan = TrashPolicy.planSweep(
            entries = listOf(oldest, older, newer, newest),
            nowMs = now,
            maxAgeMs = TrashPolicy.DEFAULT_MAX_AGE_MS,
            maxTotalBytes = TrashPolicy.DEFAULT_MAX_TOTAL_BYTES
        )
        val deletableNames = plan.deletable.map { it.name }
        assertTrue("oldest must be swept first: $deletableNames", deletableNames.contains("e1"))
        assertTrue(deletableNames.contains("e2"))
        assertTrue(!deletableNames.contains("e4"))
        assertTrue(plan.keptBytes <= TrashPolicy.DEFAULT_MAX_TOTAL_BYTES)
    }

    @Test
    fun trashPolicy_entryLargerThanCap_neverDeletedSilently() {
        val root = tempFolder.newFolder("trash_big")
        val now = System.currentTimeMillis()
        val huge = File(root, "huge").apply { mkdirs() }
        File(huge, "payload.bin").writeBytes(ByteArray(60 * 1024 * 1024)) // 60 MB > 50 MB cap
        huge.setLastModified(now)

        val plan = TrashPolicy.planSweep(
            entries = listOf(huge),
            nowMs = now,
            maxAgeMs = TrashPolicy.DEFAULT_MAX_AGE_MS,
            maxTotalBytes = TrashPolicy.DEFAULT_MAX_TOTAL_BYTES
        )
        assertTrue("oversized entry must not be in deletable", plan.deletable.isEmpty())
        assertEquals(listOf(huge.absolutePath), plan.overSizeCapNeedingConfirmation.map { it.absolutePath })
    }

    @Test
    fun trashPolicy_unknownTimestamp_isNotExpired() {
        val root = tempFolder.newFolder("trash_unknown")
        val entry = File(root, "notimestamp").apply { mkdirs() }
        File(entry, "a.txt").writeText("x")
        entry.setLastModified(0L)
        val plan = TrashPolicy.planSweep(
            entries = listOf(entry),
            nowMs = System.currentTimeMillis(),
            maxAgeMs = TrashPolicy.DEFAULT_MAX_AGE_MS,
            maxTotalBytes = TrashPolicy.DEFAULT_MAX_TOTAL_BYTES
        )
        assertTrue(plan.deletable.isEmpty())
    }

    // ------------------------------------------------ 5d: honest Android storage limits

    @Test
    fun androidPrivateStorage_messageSaysWhatIsBlockedWhyNoRetryAndSuggestsSaf() {
        val f = fixture()
        val hit = f.guard.check("/storage/emulated/0/Android/data/com.other.app/files/a.txt", f.project.absolutePath)
        assertNotNull(hit)
        val msg = hit!!.message
        assertTrue(msg.contains("Android/data"))
        assertTrue(msg.contains("Android/obb"))
        assertTrue(msg.contains("Android 11"))
        assertTrue(msg.contains("All-files"))
        assertTrue(msg.contains("Do not retry with another path"))
        assertTrue(msg.contains("folder picker"))
        assertTrue(msg.contains("SAF"))

        // Case variation is still recognized as Android private storage.
        val mixedCase = f.guard.check("/storage/emulated/0/android/DATA/com.other.app/files/a.txt", f.project.absolutePath)
        assertNotNull(mixedCase)
        assertEquals(ProtectedPaths.ProtectedReason.ANDROID_PRIVATE_STORAGE, mixedCase!!.reason)
        assertTrue(mixedCase.message.contains("Do not retry with another path"))
    }

    @Test
    fun androidPrivateStorage_permissionManagerDeniesFileToolsEvenWithAllowRule() = runTest {
        val registry = AgentToolRegistry(includeWorkspaceShellTools = true)
        val allowRule = PermissionRuleEntity(
            id = "allow_android_data",
            category = "EXTERNAL_FILES",
            scope = "external_directory:/storage/emulated/0/Android/data/**",
            decision = PermissionDecision.ALWAYS_ALLOW.name
        )
        val manager = AgentPermissionManager(
            rulesProvider = { listOf(allowRule) },
            ruleSaver = {}
        )
        val checks = listOf(
            "copy_file" to listOf("local.txt", "/storage/emulated/0/Android/data/com.other.app/files/a.txt"),
            "move_file" to listOf("/storage/emulated/0/Android/obb/com.game/main.obb", "local.obb"),
            "file_stat" to listOf("/storage/emulated/0/Android/data/com.other.app/files/a.txt"),
            "read_file" to listOf("/storage/emulated/0/Android/data/com.other.app/files/a.txt"),
            "list_dir_external" to listOf("/storage/emulated/0/Android/data"),
            "import_project" to listOf("/storage/emulated/0/Android/obb/com.game")
        )
        checks.forEach { (toolName, targets) ->
            val tool = registry.getTool(toolName)
            assertNotNull("missing tool $toolName", tool)
            val eval = manager.evaluate(
                tool = tool!!,
                targetPaths = targets,
                agentMode = AgentMode.BUILD,
                permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
                projectId = "p_5d",
                projectDisplayPath = "/storage/emulated/0/AtonCodeProjects/demo"
            )
            assertEquals("$toolName must be denied", PermissionCheckOutcome.DENY, eval.outcome)
            assertEquals(PermissionCategory.EXTERNAL_FILES, eval.category)
            assertTrue(
                "$toolName message must name Android/data or Android/obb: ${eval.reason}",
                eval.reason.contains("Android/data") || eval.reason.contains("Android/obb")
            )
            assertTrue(
                "$toolName message must tell the AI not to retry another path: ${eval.reason}",
                eval.reason.contains("Do not retry with another path")
            )
            assertTrue(
                "$toolName message must suggest the SAF folder picker: ${eval.reason}",
                eval.reason.contains("SAF")
            )
            assertFalse(
                "$toolName must not suggest import_project for Android private storage",
                eval.reason.contains("import_project")
            )
        }
    }

    @Test
    fun androidPrivateStorage_caseTrickAndPrimaryPrefix_areHonestlyDenied() = runTest {
        val registry = AgentToolRegistry()
        val manager = AgentPermissionManager(rulesProvider = { emptyList() }, ruleSaver = {})
        val statTool = registry.getTool("file_stat")!!
        val caseEval = manager.evaluate(
            tool = statTool,
            targetPaths = listOf("/storage/emulated/0/android/DATA/com.other.app/files/a.txt"),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = "p_5d",
            projectDisplayPath = "/storage/emulated/0/AtonCodeProjects/demo"
        )
        assertEquals(PermissionCheckOutcome.DENY, caseEval.outcome)
        assertTrue(caseEval.reason.contains("Do not retry with another path"))
        assertTrue(caseEval.reason.contains("SAF"))

        val primaryEval = manager.evaluate(
            tool = statTool,
            targetPaths = listOf("primary:Android/obb/com.game/main.obb"),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = "p_5d",
            projectDisplayPath = "/storage/emulated/0/AtonCodeProjects/demo"
        )
        assertEquals(PermissionCheckOutcome.DENY, primaryEval.outcome)
        assertTrue(primaryEval.reason.contains("Android/obb"))
        assertTrue(primaryEval.reason.contains("Do not retry with another path"))
    }
}
