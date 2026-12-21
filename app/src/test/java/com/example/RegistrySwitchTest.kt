package com.example

import com.atoncode.app.core.agent.AgentToolRegistry
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 2026-12-21 (STEP 6d-1a): registry switch test — proves the Settings switch
 * actually controls tool registration: shell tool ON adds run_command,
 * OFF (default) does not.
 */
class RegistrySwitchTest {

    @Test
    fun shellToolEnabled_true_addsRunCommand() {
        val registry = AgentToolRegistry(includeWorkspaceShellTools = true)
        assertNotNull("run_command should exist when shell tool enabled", registry.getTool("run_command"))
        assertNotNull("workspace_and_shell should exist when shell tool enabled", registry.getTool("workspace_and_shell"))
    }

    @Test
    fun shellToolEnabled_false_noRunCommand() {
        val registry = AgentToolRegistry(includeWorkspaceShellTools = false)
        assertNull("run_command should NOT exist when shell tool disabled", registry.getTool("run_command"))
        assertNull("workspace_and_shell should NOT exist when shell tool disabled", registry.getTool("workspace_and_shell"))
    }
}
