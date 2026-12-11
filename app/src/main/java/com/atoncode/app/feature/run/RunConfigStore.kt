package com.atoncode.app.feature.run

import com.atoncode.app.core.files.IdeRunConfig
import com.atoncode.app.core.files.IdeRunConfigManager
import com.atoncode.app.core.files.IdeRunTargetType
import com.atoncode.app.core.files.ProjectStorageOperations
import com.atoncode.app.domain.model.FileNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A single Run entry shown on the Run screen. This is a flattened, immutable
 * view of [IdeRunConfig] (the model the IDE editor already persists in
 * `.aton/run.json`) so the Step 3 Run screen never has to branch on
 * `isCustom` / `targetType` inline.
 */
data class RunConfiguration(
    val id: String,
    val name: String,
    /** The raw shell command, or the relative HTML path for a preview entry. */
    val command: String,
    val workingDirRelPath: String = "",
    val isHtmlPreview: Boolean = false,
    val env: Map<String, String> = emptyMap()
) {
    companion object {
        fun from(config: IdeRunConfig): RunConfiguration = RunConfiguration(
            id = config.id,
            name = config.name,
            command = config.command,
            workingDirRelPath = config.workingDirRelPath,
            isHtmlPreview = config.targetType == IdeRunTargetType.HTML_PREVIEW,
            env = config.env
        )
    }
}

/**
 * Step 3 Run config source. It deliberately reuses [IdeRunConfigManager] so the
 * shell Run screen and the IDE editor never disagree about a project's run
 * configurations; Step 7 will extend this with edit/persist UI.
 */
object RunConfigStore {

    /**
     * Loads the run configurations for [projectId]. Falls back to the
     * "Inspect files" entry when the project has no runnable scripts, exactly
     * like the IDE dialog does.
     */
    suspend fun load(
        storage: ProjectStorageOperations?,
        knownFiles: List<FileNode>
    ): List<RunConfiguration> = withContext(Dispatchers.IO) {
        IdeRunConfigManager.loadProjectRunConfigs(
            storage = storage,
            knownFiles = knownFiles
        ).map(RunConfiguration::from)
    }

    /**
     * Best-effort flat file listing used for auto-detection (`package.json`,
     * `index.html`, `gradlew`, …). Failure is non-fatal: detection then simply
     * sees an empty project and returns the generic entry.
     */
    suspend fun knownFiles(storage: ProjectStorageOperations?): List<FileNode> =
        withContext(Dispatchers.IO) {
            storage?.listFiles("")?.getOrNull().orEmpty()
        }

    /** Applies the config's `env` map to its command, shell-quoting values. */
    fun effectiveCommand(config: RunConfiguration): String =
        IdeRunConfigManager.buildCommandWithEnv(config.command, config.env)
}
