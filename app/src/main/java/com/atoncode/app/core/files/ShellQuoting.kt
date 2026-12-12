package com.atoncode.app.core.files

/**
 * POSIX single-quote escaping shared by the IDE (git commit paths) and the
 * terminal layers.
 *
 * Moved out of [IdeRunConfigManager] so that dropping the in-app Run system
 * (PIVOT v2) does not break the git-commit command builders that still need to
 * quote arbitrary file paths and commit messages.
 */
object ShellQuoting {

    /**
     * Wraps [raw] in POSIX single quotes, escaping any embedded single quote as
     * `'\''`. Safe for passing arbitrary text as one shell argument.
     */
    fun shellQuoteArg(raw: String): String {
        val escaped = raw.replace("'", "'\"'\"'")
        return "'$escaped'"
    }
}
