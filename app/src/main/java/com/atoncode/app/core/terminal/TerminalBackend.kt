package com.atoncode.app.core.terminal

import java.io.File

interface TerminalProcessHandle {
    val handleId: String
    fun isAlive(): Boolean
    fun writeStdin(input: String): Boolean
    fun closeStdin()
    fun terminate(graceMs: Long = 350L)
}

data class TerminalBackendOutcome(
    val exitCode: Int? = null,
    val timedOut: Boolean = false,
    val cancelled: Boolean = false,
    val unavailableExecutable: Boolean = false,
    val errorMessage: String? = null
)

interface TerminalBackend {
    val backendName: String
    val supportsPersistentShellState: Boolean

    suspend fun detectEnvironment(
        workingDir: File,
        appFilesDir: File,
        appCacheDir: File
    ): TerminalEnvironmentInfo

    suspend fun execute(
        command: TerminalCommand,
        validatedWorkingDir: File,
        onHandleCreated: (TerminalProcessHandle) -> Unit,
        onEvent: suspend (TerminalEvent) -> Unit
    ): TerminalBackendOutcome
}
