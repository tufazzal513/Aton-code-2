package com.example

import com.atoncode.app.core.command.KeyModifier
import com.atoncode.app.core.command.TerminalExtraKeys
import com.atoncode.app.core.command.TerminalKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers the extra-keys bar layout logic.
 *
 * Moved out of `ShellCoreTest` in S2-E6d: that file covered the Termux/PTY
 * bootstrap work, which the PIVOT removed, but `TerminalExtraKeys` survives
 * (it drives the IDE terminal tab's Ctrl/Alt row) so its three tests moved here.
 */
class TerminalExtraKeysTest {

    @Test
    fun controlKey_sendsTheAsciiControlCode() {
        val c = TerminalKey("C", "c")
        assertEquals("\u0003", c.resolve(ctrlArmed = true, altArmed = false))
        assertEquals("\u001Bc", c.resolve(ctrlArmed = false, altArmed = true))
        assertEquals("c", c.resolve(ctrlArmed = false, altArmed = false))
    }

    @Test
    fun modifierIsOneShot() {
        val state = TerminalExtraKeys.State()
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
}
