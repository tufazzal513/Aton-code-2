package com.atoncode.app.core.command

/**
 * One segment of a parsed command line: the executable, its arguments, and any
 * redirection targets attached to it.
 */
data class ParsedShellSegment(
    val tokens: List<String>,
    val executable: String,
    val arguments: List<String>,
    val hasRedirection: Boolean = false,
    val redirectionTargets: List<String> = emptyList()
)

/**
 * Result of [ShellCommandParser.parse]: the segments plus the flags the risk
 * classifier needs (command substitution, chaining, newlines, parse errors).
 */
data class ParsedShellCommand(
    val rawCommand: String,
    val segments: List<ParsedShellSegment>,
    val hasCommandSubstitution: Boolean = false,
    val hasChainingOrPipe: Boolean = false,
    val hasRedirection: Boolean = false,
    val hasNewlines: Boolean = false,
    val hasMetachar: Boolean = false,
    val hasBareDollar: Boolean = false,
    val hasParens: Boolean = false,
    val parseError: String? = null
)
