package com.example

import com.atoncode.app.core.command.AgentCommandPolicy
import com.atoncode.app.core.command.CommandPolicyDecision
import com.atoncode.app.core.command.CommandPolicyVerdict
import com.atoncode.app.domain.model.TerminalCommandCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * STEP 6a: the single command-policy boundary used by both
 * [com.atoncode.app.core.agent.AgentToolExecutor] and
 * [com.atoncode.app.core.agent.RunCommandTool].
 *
 * These are pure JVM tests: no Android APIs, no real `/system/bin/sh`, and no
 * process is ever started. Every assertion is about the decision, not about
 * running a command.
 */
class AgentCommandPolicyTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private fun projectDir(): File = tempFolder.newFolder().apply {
        File(this, "a.txt").writeText("hello\n")
    }

    private fun evaluate(command: String, root: File = projectDir()): CommandPolicyVerdict =
        AgentCommandPolicy.evaluate(
            rawCommand = command,
            workingDirectory = root,
            allowedRoots = listOf(root)
        )

    // ---------------------------------------------------------------- shell

    @Test
    fun `product shell is the phone shell and the jvm fixture is never chosen on android`() {
        assertEquals("/system/bin/sh", AgentCommandPolicy.PRODUCT_SHELL)
        assertEquals("/bin/sh", AgentCommandPolicy.JVM_FIXTURE_SHELL)
        assertEquals("/system/bin/sh", AgentCommandPolicy.shellBinaryFor(isAndroidRuntime = true))
        assertEquals("/bin/sh", AgentCommandPolicy.shellBinaryFor(isAndroidRuntime = false))

        // The runtime pick must match the actual environment and may never be
        // any third path: Android always gets the product shell.
        val expected = if (AgentCommandPolicy.isAndroidRuntime) {
            AgentCommandPolicy.PRODUCT_SHELL
        } else {
            AgentCommandPolicy.JVM_FIXTURE_SHELL
        }
        assertEquals(expected, AgentCommandPolicy.shellBinary())
        assertTrue(
            AgentCommandPolicy.shellBinary() in
                setOf(AgentCommandPolicy.PRODUCT_SHELL, AgentCommandPolicy.JVM_FIXTURE_SHELL)
        )
    }

    // ----------------------------------------------------------- auto allow

    @Test
    fun `only read-only toolbox commands inside the project auto-run`() {
        val root = projectDir()
        listOf("pwd", "ls -la", "echo hello", "cat a.txt", "grep -n hello a.txt", "find .").forEach { cmd ->
            val verdict = evaluate(cmd, root)
            assertEquals("'$cmd' should be auto-allowed, got ${verdict.decision} (${verdict.reason})",
                CommandPolicyDecision.AUTO_ALLOW, verdict.decision)
            assertEquals(TerminalCommandCategory.READ_ONLY, verdict.category)
        }
    }

    @Test
    fun `the auto-allow list never contains a command that can write or escape`() {
        val allowed = AgentCommandPolicy.autoAllowExecutables
        listOf(
            "sh", "bash", "eval", "exec", "xargs", "env", "su", "sudo", "chmod", "kill",
            "curl", "wget", "ssh", "pip", "apt", "git", "python", "node", "npm", "gradle",
            "rm", "mv", "cp", "tee", "sed", "dd", "mount"
        ).forEach { exe ->
            assertFalse("'$exe' must not be auto-allowed", exe in allowed)
        }
    }

    // ---------------------------------------------------------------- block

    @Test
    fun `shells wrappers and code reinterpreting builtins are hard blocked`() {
        val root = projectDir()
        listOf("sh -c 'echo hi'", "bash", "zsh -c id", "busybox ls", "eval echo hi", "exec ls", "xargs rm").forEach { cmd ->
            assertEquals("'$cmd' must be blocked", CommandPolicyDecision.BLOCK, evaluate(cmd, root).decision)
        }
    }

    @Test
    fun `privilege network package manager and runtime commands are blocked with an honest reason`() {
        val root = projectDir()
        listOf(
            "su -c id",
            "sudo ls",
            "curl https://example.com",
            "wget https://example.com/x.sh",
            "apt-get install curl",
            "pip install requests",
            "python x.py",
            "node index.js",
            "npm test",
            "git status"
        ).forEach { cmd ->
            val verdict = evaluate(cmd, root)
            assertEquals("'$cmd' must be blocked", CommandPolicyDecision.BLOCK, verdict.decision)
            assertTrue("blocked '$cmd' needs a reason", verdict.reason.isNotBlank())
        }
    }

    @Test
    fun `command substitution newlines and dangerous flags are blocked`() {
        val root = projectDir()
        val cases = listOf(
            "echo \$(whoami)",
            "echo `id`",
            "rm -rf /",
            "find . -exec rm {} +",
            "find . -delete",
            "sort -o out.txt a.txt"
        )
        cases.forEach { cmd ->
            assertEquals("'$cmd' must be blocked", CommandPolicyDecision.BLOCK, evaluate(cmd, root).decision)
        }
        // Multi-line scripts are refused as a parse error, not split up.
        assertEquals(CommandPolicyDecision.BLOCK, evaluate("echo a\necho b", root).decision)
    }

    @Test
    fun `paths outside the project and protected system paths are blocked`() {
        val root = projectDir()
        assertEquals(CommandPolicyDecision.BLOCK, evaluate("cat ../outside.txt", root).decision)
        assertEquals(CommandPolicyDecision.BLOCK, evaluate("cat /system/build.prop", root).decision)
        assertEquals(CommandPolicyDecision.BLOCK, evaluate("cat /data/data/com.other.app/files/x", root).decision)
        // PART A (2026-12-25): the new app id is blocked too, and the old one stays blocked.
        val newId = evaluate("cat /data/data/com.atoncode.agent/shared_prefs/x.xml", root)
        assertEquals(CommandPolicyDecision.BLOCK, newId.decision)
        assertTrue(newId.reason.contains("App-private path blocked"))
        assertEquals(CommandPolicyDecision.BLOCK, evaluate("cat /data/data/com.atoncode.app/shared_prefs/x.xml", root).decision)
    }

    @Test
    fun `an unsupported executable is blocked and pointed at the file tools`() {
        val root = projectDir()
        val verdict = evaluate("frobnicate --all", root)
        assertEquals(CommandPolicyDecision.BLOCK, verdict.decision)
        assertTrue(verdict.reason.contains("frobnicate"))
        assertTrue(verdict.reason.contains("file tools"))
    }

    @Test
    fun `an empty command is blocked instead of being run`() {
        val root = projectDir()
        assertEquals(CommandPolicyDecision.BLOCK, evaluate("   ", root).decision)
    }

    // ------------------------------------------------------ require approval

    @Test
    fun `writes deletes pipes and sensitive-file reads always need approval`() {
        val root = projectDir()
        listOf(
            "cp a.txt b.txt",
            "mv a.txt b.txt",
            "mkdir newdir",
            "touch new.txt",
            "rm a.txt",
            "sed -i s/hello/bye/ a.txt",
            "sleep 5",
            "ls | grep a",
            "cat a.txt > out.txt",
            "echo one && echo two"
        ).forEach { cmd ->
            val verdict = evaluate(cmd, root)
            assertEquals("'$cmd' should require approval, got ${verdict.decision} (${verdict.reason})",
                CommandPolicyDecision.REQUIRE_APPROVAL, verdict.decision)
        }
    }

    @Test
    fun `reading a sensitive file needs approval and is flagged for the dialog`() {
        val root = projectDir()
        val verdict = evaluate("cat .env", root)
        assertEquals(CommandPolicyDecision.REQUIRE_APPROVAL, verdict.decision)
        assertTrue("the approval dialog must know the file is sensitive", verdict.involvesSensitiveFile)
    }

    // ------------------------------------------------------------- redaction

    @Test
    fun `secret-looking tokens are redacted in the verdict`() {
        val root = projectDir()
        val verdict = evaluate("echo password=hunter2hunter2", root)
        assertFalse(verdict.redactedCommand.contains("hunter2hunter2"))
        assertTrue(verdict.redactedCommand.contains("password"))
    }
}
