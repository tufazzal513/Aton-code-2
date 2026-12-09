package com.atoncode.app.core.shell

import com.atoncode.app.core.terminal.TerminalBackend
import com.atoncode.app.core.terminal.TerminalBackendOutcome
import com.atoncode.app.core.terminal.TerminalCommand
import com.atoncode.app.core.terminal.TerminalEnvironmentInfo
import com.atoncode.app.core.terminal.TerminalEvent
import com.atoncode.app.core.terminal.TerminalProcessHandle
import java.io.File

/**
 * A [TerminalBackend] that chooses its real backend on every call.
 *
 * `AtonRepository` builds `TerminalEngine` once, eagerly, but the right backend
 * is not known then: the native Termux prefix may not have been installed yet
 * (it is extracted from Settings, on demand). PRoot is always available as a
 * fallback, so the terminal has to be able to switch from PRoot to the native
 * pty the moment the prefix appears — without rebuilding the engine.
 *
 * [provider] is consulted per call, not captured, so installing the prefix is
 * enough to make the next command run natively.
 */
class SelectingTerminalBackend(
    private val provider: () -> TerminalBackend
) : TerminalBackend {

    override val backendName: String get() = "selecting → ${provider().backendName}"

    override val supportsPersistentShellState: Boolean
        get() = provider().supportsPersistentShellState

    override suspend fun detectEnvironment(
        workingDir: File,
        appFilesDir: File,
        appCacheDir: File
    ): TerminalEnvironmentInfo =
        provider().detectEnvironment(workingDir, appFilesDir, appCacheDir)

    override suspend fun execute(
        command: TerminalCommand,
        validatedWorkingDir: File,
        onHandleCreated: (TerminalProcessHandle) -> Unit,
        onEvent: suspend (TerminalEvent) -> Unit
    ): TerminalBackendOutcome =
        provider().execute(command, validatedWorkingDir, onHandleCreated, onEvent)
}
