package com.example

import com.atoncode.app.core.files.ShellQuoting
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * POSIX quoting used by the git-commit command builders. Kept independent of
 * the removed in-app Run system (PIVOT v2, S2-E3a).
 */
class ShellQuotingTest {

    @Test
    fun `plain and spaced arguments are single quoted`() {
        assertEquals("'server.js'", ShellQuoting.shellQuoteArg("server.js"))
        assertEquals("'dir with space'", ShellQuoting.shellQuoteArg("dir with space"))
        assertEquals("'src/my file.kt'", ShellQuoting.shellQuoteArg("src/my file.kt"))
    }

    @Test
    fun `embedded single quotes use the posix escape sequence`() {
        assertEquals(
            "'dir with/quote'\"'\"'s.py'",
            ShellQuoting.shellQuoteArg("dir with/quote's.py")
        )
        assertEquals(
            "''\"'\"''\"'\"''\"'\"''",
            ShellQuoting.shellQuoteArg("'''")
        )
    }

    @Test
    fun `empty string becomes an empty quoted argument`() {
        assertEquals("''", ShellQuoting.shellQuoteArg(""))
    }

    @Test
    fun `unicode and shell metacharacters are preserved literally`() {
        assertEquals("'নমস্কার.txt'", ShellQuoting.shellQuoteArg("নমস্কার.txt"))
        assertEquals("'\$HOME \$(rm -rf /) *;|&'", ShellQuoting.shellQuoteArg("\$HOME \$(rm -rf /) *;|&"))
    }
}
