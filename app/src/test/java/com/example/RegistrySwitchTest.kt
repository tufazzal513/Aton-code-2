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
        assertNotNull("create_project should exist when shell tool enabled", registry.getTool("create_project"))
        assertNotNull("import_project should exist when shell tool enabled", registry.getTool("import_project"))
        assertNotNull("list_dir_external should exist when shell tool enabled", registry.getTool("list_dir_external"))
    }

    @Test
    fun shellToolEnabled_false_noRunCommand() {
        val registry = AgentToolRegistry(includeWorkspaceShellTools = false)
        assertNull("run_command should NOT exist when shell tool disabled", registry.getTool("run_command"))
        assertNull("create_project should NOT exist when shell tool disabled", registry.getTool("create_project"))
        assertNull("import_project should NOT exist when shell tool disabled", registry.getTool("import_project"))
        assertNull("list_dir_external should NOT exist when shell tool disabled", registry.getTool("list_dir_external"))
    }
}
