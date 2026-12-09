package com.example

import com.atoncode.app.core.shell.AtonApiBridge
import com.atoncode.app.core.shell.KeyModifier
import com.atoncode.app.core.shell.SentinelMarker
import com.atoncode.app.core.shell.ShellSessionCommands
import com.atoncode.app.core.shell.ShellSetupPlanner
import com.atoncode.app.core.shell.TerminalExtraKeys
import com.atoncode.app.core.shell.TerminalKey
import com.atoncode.app.core.shell.PrefixProvisioner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry

/** Covers the Android-free half of the native-shell work. */
class ShellCoreTest {

    // ---- ShellSetupPlanner ----

    @Test
    fun setupPlan_requiresTenCharacterPackage() {
        val good = ShellSetupPlanner.plan("aton.codes", stashDir = java.io.File("/tmp/x"))
        assertTrue(good.steps.isNotEmpty())
        assertEquals("aton.codes", good.packageName)

        val bad = ShellSetupPlanner.plan("com.atoncode.app", stashDir = java.io.File("/tmp/x"))
        assertTrue("a longer package name cannot relocate in place", bad.steps.isEmpty())
    }

    @Test
    fun dpkgWrapperScript_routesThroughDivertedBinaryAndHelper() {
        val script = ShellSetupPlanner.dpkgWrapperScript("/data/data/aton.codes/files")
        assertTrue(script.contains("/data/data/aton.codes/files/usr/bin/dpkg.distrib"))
        assertTrue(script.contains(ShellSetupPlanner.relocateHelperGuestPath("/data/data/aton.codes/files")))
        assertTrue(script.contains("*.deb"))
        // The wrapper must hand off to the real dpkg, never itself.
        assertTrue(script.contains("exec \"\$REAL\" \"\$@\""))
        assertFalse("no com.termux may remain", script.contains("com.termux"))
    }

    @Test
    fun relocateDebsScript_rebuildsPackageWithFreshChecksums() {
        val script = ShellSetupPlanner.relocateDebsScript("/data/data/aton.codes/files", "/data/data/aton.codes/files/usr/tmp/stash")
        assertTrue(script.contains("dpkg-deb -R"))
        assertTrue("md5sums must be regenerated", script.contains("DEBIAN/md5sums"))
        assertTrue("gzip keeps low-end CPU cost down", script.contains("-Zgzip -z1 -b"))
        assertTrue(script.contains("s/\$OLD/\$NEW/g"))
        assertTrue(script.contains("OLD=\"com.termux\""))
        assertTrue(script.contains("NEW=\"aton.codes\""))
    }

    @Test
    fun aptConf_isNonInteractiveAndRetries() {
        val conf = ShellSetupPlanner.aptConf()
        assertTrue(conf.contains("--force-confold"))
        assertTrue(conf.contains("Acquire::Retries"))
        assertTrue(conf.contains("Pipeline-Depth \"0\""))
    }

    @Test
    fun sourcesList_pointsAtGivenRepo() {
        assertEquals("deb https://example.test/termux stable main\n", ShellSetupPlanner.sourcesList("https://example.test/termux"))
    }

    // ---- AtonApiBridge ----

    @Test
    fun broadcastArgs_modelTheAmContract() {
        val args = AtonApiBridge.broadcastArgs(
            packageName = "aton.codes",
            method = "Toast",
            extras = mapOf("text" to "hi"),
            outPath = "/tmp/o"
        )
        assertEquals("broadcast", args[0])
        assertEquals(listOf("-a", "aton.codes.api"), args.subList(1, 3))
        assertEquals(listOf("-n", "aton.codes/com.atoncode.app.core.shell.AtonApiReceiver"), args.subList(3, 5))
        assertTrue(args.contains("--es"))
        assertTrue(args.contains("method"))
        assertTrue(args.contains("Toast"))
        assertTrue(args.contains("text"))
        assertTrue(args.contains("hi"))
        assertTrue(args.contains("/tmp/o"))
    }

    @Test
    fun bridgeScript_callsAmWithoutExec() {
        val script = AtonApiBridge.bridgeScript("aton.codes")
        assertTrue(script.contains("/system/bin/am"))
        assertTrue(script.contains("broadcast"))
        // The action is built at runtime from the package variable.
        assertTrue(script.contains("ACTION=\"\$PKG.api\""))
        assertTrue(script.contains("aton.codes"))
        // `exec` would skip the wait loop that collects the answer.
        assertFalse(script.contains("exec \"\$AM\""))
        assertTrue(script.contains("no response"))
    }

    @Test
    fun cliWrappers_coverAndAliasTheBuiltInMethods() {
        val wrappers = AtonApiBridge.cliWrappers()
        for (name in listOf("aton-toast", "aton-vibrate", "aton-clipboard-get", "aton-clipboard-set", "aton-battery-status")) {
            assertTrue("missing wrapper $name", wrappers.containsKey(name))
        }
        assertTrue(wrappers.getValue("aton-toast").contains("Toast"))
    }

    // ---- TerminalExtraKeys ----

    @Test
    fun controlKey_sendsTheAsciiControlCode() {
        val c = TerminalKey("C", "c")
        assertEquals("\u0003", c.resolve(ctrlArmed = true, altArmed = false))
        assertEquals("\u001Bc", c.resolve(ctrlArmed = false, altArmed = true))
        assertEquals("c", c.resolve(ctrlArmed = false, altArmed = false))
    }

    @Test
    fun modifierIsOneShot() {
        var state = TerminalExtraKeys.State()
        val ctrl = TerminalExtraKeys.CONTROL_KEYS.first { it.modifier == KeyModifier.CTRL }
        val (armed, payload) = TerminalExtraKeys.onKeyTap(ctrl, state)
        assertTrue(armed.ctrlArmed)
        assertEquals("", payload)

        // Letters are shown while armed.
        assertEquals(TerminalExtraKeys.LETTER_KEYS.size, TerminalExtraKeys.visibleKeys(true, false).size)

        val letterC = TerminalExtraKeys.LETTER_KEYS.first { it.label == "C" }
        val (afterKey, bytes) = TerminalExtraKeys.onKeyTap(letterC, armed)
        assertEquals("\u0003", bytes)
        assertFalse("modifier must clear after one key", afterKey.ctrlArmed)
    }

    @Test
    fun altOnNamedKey_prependsEscape() {
        val up = TerminalExtraKeys.CONTROL_KEYS.first { it.label == "UP" }
        assertEquals("\u001B\u001B[A", up.resolve(ctrlArmed = false, altArmed = true))
    }

    // ---- ShellSessionCommands ----

    @Test
    fun sentinel_roundTripsExitCodeAndDirectory() {
        val line = ShellSessionCommands.wrap("echo hi")
        assertTrue(line.contains(ShellSessionCommands.SENTINEL_PREFIX))

        // Simulate the shell's output line.
        val printed = ShellSessionCommands.RECORD_START + ShellSessionCommands.SENTINEL_PREFIX + ":7:/home/user" + ShellSessionCommands.RECORD_END
        val marker = ShellSessionCommands.parseSentinel(printed)
        assertNotNull(marker)
        assertEquals(7, marker!!.exitCode)
        assertEquals("/home/user", marker.workingDirectory)
    }

    @Test
    fun sentinel_ignoresOrdinaryOutput() {
        assertNull(ShellSessionCommands.parseSentinel("just a normal line"))
        assertNull(ShellSessionCommands.parseSentinel(""))
    }

    @Test
    fun tmuxSessionName_isSanitized() {
        assertEquals("aton-abc-123", ShellSessionCommands.tmuxSessionName("abc-123"))
        assertEquals("aton-default", ShellSessionCommands.tmuxSessionName("   "))
        assertFalse(ShellSessionCommands.tmuxSessionName("a b/c").contains(" "))
        assertFalse(ShellSessionCommands.tmuxSessionName("a b/c").contains("/"))
    }

    @Test
    fun tmuxAttachCommand_createsOrAttaches() {
        val cmd = ShellSessionCommands.tmuxAttachCommand("aton-x", "/workspace")
        assertTrue(cmd.contains("tmux new-session -A"))
        assertTrue(cmd.contains("-s 'aton-x'"))
        assertTrue(cmd.contains("/workspace"))
    }

    @Test
    fun envWrap_keepsMarkersOutOfTheCommandText() {
        val wrapped = ShellSessionCommands.envWrap("echo hi")
        // The whole point: the echoed command must not contain the marker, or
        // the pty echo would be mistaken for the real breadcrumb.
        assertFalse(wrapped.contains(ShellSessionCommands.BREADCRUMB_MARK))
        assertFalse(wrapped.contains(ShellSessionCommands.BREADCRUMB_BEGIN))
        assertTrue(wrapped.contains("\$" + ShellSessionCommands.BEGIN_ENV))
        assertTrue(wrapped.contains("\$" + ShellSessionCommands.MARK_ENV))
        assertTrue(wrapped.contains("\$" + ShellSessionCommands.END_ENV))
    }

    @Test
    fun markerEnvironment_carriesAllThreeMarkers() {
        val env = ShellSessionCommands.markerEnvironment()
        assertEquals(ShellSessionCommands.BREADCRUMB_BEGIN, env[ShellSessionCommands.BEGIN_ENV])
        assertEquals(ShellSessionCommands.BREADCRUMB_MARK, env[ShellSessionCommands.MARK_ENV])
        assertEquals(ShellSessionCommands.BREADCRUMB_END, env[ShellSessionCommands.END_ENV])
    }

    @Test
    fun extractOutput_takesOnlyTheOutputBetweenTheMarkers() {
        // A realistic pty transcript: prompt, the echoed command (which shows
        // the env references, not the markers), then the real output, then the
        // breadcrumb.
        val transcript = buildString {
            append("~ \$ ").append(ShellSessionCommands.envWrap("echo ATON_TEST")).append("\r\n")
            append('\n').append(ShellSessionCommands.BREADCRUMB_BEGIN).append('\n')
            append("ATON_TEST").append('\n')
            append(ShellSessionCommands.BREADCRUMB_MARK).append(":0:/data/data/aton.codes/files/home") 
            append(ShellSessionCommands.BREADCRUMB_END).append('\n')
            append("~ \$ ")
        }
        val parsed = ShellSessionCommands.extractOutput(transcript)
        assertNotNull(parsed)
        assertEquals("ATON_TEST", parsed!!.output)
        assertEquals(0, parsed.exitCode)
        assertEquals("/data/data/aton.codes/files/home", parsed.workingDirectory)
    }

    @Test
    fun extractOutput_waitsUntilTheBreadcrumbIsComplete() {
        val partial = "\n" + ShellSessionCommands.BREADCRUMB_BEGIN + "\nhi\necho"
        assertNull(ShellSessionCommands.extractOutput(partial))
    }

    @Test
    fun extractOutput_usesTheLastBeginMarker() {
        // Two commands in the same transcript: the newest one must win.
        val transcript = buildString {
            append(ShellSessionCommands.BREADCRUMB_BEGIN).append("\nold\n")
            append(ShellSessionCommands.BREADCRUMB_MARK).append(":0:/a").append(ShellSessionCommands.BREADCRUMB_END)
            append("\n").append(ShellSessionCommands.BREADCRUMB_BEGIN).append("\nnew\n")
            append(ShellSessionCommands.BREADCRUMB_MARK).append(":3:/b").append(ShellSessionCommands.BREADCRUMB_END)
        }
        val parsed = ShellSessionCommands.extractOutput(transcript)
        assertNotNull(parsed)
        assertEquals("new", parsed!!.output)
        assertEquals(3, parsed.exitCode)
        assertEquals("/b", parsed.workingDirectory)
    }

    @Test
    fun extractOutput_ignoresBreadcrumbsBeforeTheGivenIndex() {
        // The previous command's breadcrumb is still in the scrollback. Without
        // a baseline the first poll of the *next* command would match it and
        // report the previous exit code.
        val previous = "\n" + ShellSessionCommands.BREADCRUMB_BEGIN + "\nold\n" +
            ShellSessionCommands.BREADCRUMB_MARK + ":0:/old" + ShellSessionCommands.BREADCRUMB_END
        val partialCurrent = "\n" + ShellSessionCommands.BREADCRUMB_BEGIN + "\nnew\n"
        val fullCurrent = partialCurrent + ShellSessionCommands.BREADCRUMB_MARK + ":7:/new" +
            ShellSessionCommands.BREADCRUMB_END

        // Only the previous command has replied: the new one must report nothing.
        assertNull(ShellSessionCommands.extractOutput(previous, previous.length))

        // The new command has started printing but its breadcrumb is incomplete.
        assertNull(ShellSessionCommands.extractOutput(previous + partialCurrent, previous.length))

        // Its breadcrumb has landed: now the new exit code is the one reported.
        val parsed = ShellSessionCommands.extractOutput(previous + fullCurrent, previous.length)
        assertNotNull(parsed)
        assertEquals(7, parsed!!.exitCode)
        assertEquals("/new", parsed.workingDirectory)
        assertEquals("new", parsed.output)
    }

    @Test
    fun parseBreadcrumb_rejectsMalformed() {
        assertNull(ShellSessionCommands.parseBreadcrumb(""))
        assertNull(ShellSessionCommands.parseBreadcrumb("notanumber:/x"))
    }

    // ---- PrefixProvisioner ----

    @Test
    fun unixModeAndSymlinkDetection_readExternalAttributes() {
        val dir = ZipArchiveEntry("usr/bin/")
        dir.unixMode = 0x41ED  // directory, 0755
        assertFalse(PrefixProvisioner.isSymlinkEntry(dir))

        val link = ZipArchiveEntry("usr/bin/sh")
        link.unixMode = 0xA1FF  // symlink, 0777
        assertTrue(PrefixProvisioner.isSymlinkEntry(link))

        val file = ZipArchiveEntry("usr/bin/bash")
        file.unixMode = 0x81ED  // regular file, 0755
        assertFalse(PrefixProvisioner.isSymlinkEntry(file))
    }

    @Test
    fun extractBootstrap_reportsMissingArchive() {
        val result = PrefixProvisioner.extractBootstrap(
            archive = java.io.File("/does/not/exist.zip"),
            layout = com.atoncode.app.core.shell.PrefixLayout(java.io.File("/tmp/prefix"), "aton.codes")
        )
        assertFalse(result.isSuccess)
    }
}
