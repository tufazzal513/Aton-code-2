package com.atoncode.app.core.files

import com.atoncode.app.domain.model.FileNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

enum class IdeRunTargetType {
    SHELL_COMMAND,
    TERMUX_COMMAND,
    HTML_PREVIEW
}

@Serializable
data class IdeRunConfig(
    val id: String,
    val name: String,
    val command: String,
    val workingDirRelPath: String = "",
    val targetType: IdeRunTargetType = IdeRunTargetType.SHELL_COMMAND,
    val isCustom: Boolean = false,
    val env: Map<String, String> = emptyMap()
)

data class IdeRunLogLine(
    val id: String,
    val text: String,
    val isStderr: Boolean = false,
    val isSystem: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

@Serializable
private data class SavedRunConfigDto(
    val id: String = "",
    val name: String = "",
    val command: String = "",
    val workingDir: String = "",
    val target: String = "shell",
    val env: Map<String, String> = emptyMap()
)

@Serializable
private data class SavedRunConfigsFileDto(
    val configurations: List<SavedRunConfigDto> = emptyList()
)

/**
 * Loads, saves, and auto-detects IDE Run configurations for a project.
 * Reads `.aton/run.json`, optional `"run"` blocks in `aton.json` / `.aton/aton.json`,
 * and `"scripts"` in `package.json`, while confining writes strictly to `.aton/run.json`.
 */
object IdeRunConfigManager {

    const val RUN_CONFIG_PATH = ".aton/run.json"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = true
    }

    suspend fun loadProjectRunConfigs(
        storage: ProjectStorageOperations?,
        knownFiles: List<FileNode>,
        activeFilePath: String? = null
    ): List<IdeRunConfig> = withContext(Dispatchers.IO) {
        val custom = mutableListOf<IdeRunConfig>()
        var packageJsonText: String? = null

        if (storage != null) {
            storage.readFile(RUN_CONFIG_PATH).getOrNull()
                ?.takeIf { !it.isBinary && !it.isTooLarge }
                ?.content
                ?.let { custom += parseRunConfigsJson(it) }

            for (cfgPath in listOf(".aton/aton.json", "aton.json")) {
                val raw = storage.readFile(cfgPath).getOrNull()
                    ?.takeIf { !it.isBinary && !it.isTooLarge }
                    ?.content
                    ?: continue
                parseRunConfigsJson(raw).forEach { cfg ->
                    if (custom.none { it.id == cfg.id || (it.name == cfg.name && it.command == cfg.command) }) {
                        custom += cfg
                    }
                }
            }

            packageJsonText = storage.readFile("package.json").getOrNull()
                ?.takeIf { !it.isBinary && !it.isTooLarge }
                ?.content
        }

        val detected = detectAutoRunConfigs(
            knownFiles = knownFiles,
            packageJsonContent = packageJsonText,
            activeFilePath = activeFilePath
        )

        val merged = LinkedHashMap<String, IdeRunConfig>()
        custom.forEach { merged[it.id] = it }
        detected.forEach { cfg ->
            if (!merged.containsKey(cfg.id) && merged.values.none { it.name == cfg.name && it.command == cfg.command }) {
                merged[cfg.id] = cfg
            }
        }
        merged.values.toList()
    }

    suspend fun saveCustomRunConfigs(
        storage: ProjectStorageOperations,
        configs: List<IdeRunConfig>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val customOnly = configs.filter { it.isCustom }
            val jsonText = encodeRunConfigsJson(customOnly)
            storage.writeFile(RUN_CONFIG_PATH, jsonText).getOrThrow()
            Unit
        }
    }

    fun parseRunConfigsJson(rawJson: String): List<IdeRunConfig> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            val element = json.parseToJsonElement(rawJson)
            val array: JsonArray? = when (element) {
                is JsonArray -> element
                is JsonObject -> {
                    (element["configurations"] as? JsonArray)
                        ?: (element["run"] as? JsonArray)
                        ?: (element["runs"] as? JsonArray)
                }
                else -> null
            }
            if (array == null) return@runCatching emptyList()
            array.mapIndexedNotNull { idx, item ->
                val obj = item as? JsonObject ?: return@mapIndexedNotNull null
                val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                val cmd = (obj["command"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                val targetRaw = (obj["target"] as? JsonPrimitive)?.contentOrNull
                    ?: (obj["type"] as? JsonPrimitive)?.contentOrNull
                val target = parseTargetType(targetRaw)
                if (name.isEmpty() || (cmd.isEmpty() && target != IdeRunTargetType.HTML_PREVIEW)) {
                    return@mapIndexedNotNull null
                }
                val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    .ifBlank { "custom_${idx}_${name.lowercase().replace(Regex("[^a-z0-9]+"), "_")}" }
                val workDir = (obj["workingDir"] as? JsonPrimitive)?.contentOrNull?.trim()
                    ?: (obj["workingDirRelPath"] as? JsonPrimitive)?.contentOrNull?.trim()
                    ?: ""
                val envMap = (obj["env"] as? JsonObject)?.entries?.mapNotNull { (k, v) ->
                    val key = k.trim()
                    val valStr = (v as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                    if (key.isEmpty()) null else key to valStr
                }?.toMap().orEmpty()
                IdeRunConfig(
                    id = id,
                    name = name,
                    command = cmd,
                    workingDirRelPath = workDir,
                    targetType = target,
                    isCustom = true,
                    env = envMap
                )
            }
        }.getOrDefault(emptyList())
    }

    fun encodeRunConfigsJson(configs: List<IdeRunConfig>): String {
        val dto = SavedRunConfigsFileDto(
            configurations = configs.map { cfg ->
                SavedRunConfigDto(
                    id = cfg.id,
                    name = cfg.name,
                    command = cfg.command,
                    workingDir = cfg.workingDirRelPath,
                    target = when (cfg.targetType) {
                        IdeRunTargetType.SHELL_COMMAND -> "shell"
                        IdeRunTargetType.TERMUX_COMMAND -> "termux"
                        IdeRunTargetType.HTML_PREVIEW -> "html_preview"
                    },
                    env = cfg.env
                )
            }
        )
        return json.encodeToString(dto)
    }

    fun detectAutoRunConfigs(
        knownFiles: List<FileNode>,
        packageJsonContent: String? = null,
        activeFilePath: String? = null
    ): List<IdeRunConfig> {
        val out = mutableListOf<IdeRunConfig>()
        val nonDirFiles = knownFiles.filter { !it.isDirectory }
        val byLowerPath = nonDirFiles.associateBy { it.relativePath.lowercase() }
        val byLowerName = nonDirFiles.groupBy { it.name.lowercase() }

        // 1. HTML preview / HTTP server
        val indexHtml = byLowerPath["index.html"] ?: byLowerName["index.html"]?.firstOrNull()
        if (indexHtml != null) {
            out += IdeRunConfig(
                id = "auto_html_preview",
                name = "Preview ${indexHtml.name}",
                command = indexHtml.relativePath,
                targetType = IdeRunTargetType.HTML_PREVIEW
            )
            out += IdeRunConfig(
                id = "auto_serve_8080",
                name = "Serve :8080",
                command = "python3 -m http.server 8080",
                targetType = IdeRunTargetType.TERMUX_COMMAND
            )
        }

        // 2. package.json scripts
        if (!packageJsonContent.isNullOrBlank()) {
            parsePackageJsonScripts(packageJsonContent).forEach { (scriptName, _) ->
                val cmd = if (scriptName == "start" || scriptName == "test") "npm $scriptName" else "npm run $scriptName"
                out += IdeRunConfig(
                    id = "auto_npm_$scriptName",
                    name = cmd,
                    command = cmd,
                    targetType = IdeRunTargetType.SHELL_COMMAND
                )
            }
        } else if ("package.json" in byLowerPath) {
            out += IdeRunConfig(
                id = "auto_npm_start",
                name = "npm start",
                command = "npm start",
                targetType = IdeRunTargetType.SHELL_COMMAND
            )
        }

        // 3. Python entry points
        val mainPy = byLowerPath["main.py"]
            ?: byLowerPath["app.py"]
            ?: byLowerName["main.py"]?.firstOrNull()
            ?: byLowerName["app.py"]?.firstOrNull()
        if (mainPy != null) {
            out += IdeRunConfig(
                id = "auto_python_${mainPy.name.lowercase()}",
                name = "Python (${mainPy.name})",
                command = "python3 ${shellQuoteArg(mainPy.relativePath)}",
                targetType = IdeRunTargetType.SHELL_COMMAND
            )
        }

        // 4. Gradle project
        if ("gradlew" in byLowerPath || "build.gradle.kts" in byLowerPath || "build.gradle" in byLowerPath) {
            val gradleBin = if ("gradlew" in byLowerPath) "./gradlew" else "gradle"
            out += IdeRunConfig(
                id = "auto_gradle_assemble",
                name = "Gradle assembleDebug",
                command = "$gradleBin assembleDebug",
                targetType = IdeRunTargetType.SHELL_COMMAND
            )
            out += IdeRunConfig(
                id = "auto_gradle_test",
                name = "Gradle test",
                command = "$gradleBin test",
                targetType = IdeRunTargetType.SHELL_COMMAND
            )
        }

        // 5. Shell scripts
        nonDirFiles
            .filter { it.extension.equals("sh", ignoreCase = true) && !it.relativePath.contains('/') }
            .take(3)
            .forEach { shFile ->
                out += IdeRunConfig(
                    id = "auto_sh_${shFile.name.lowercase()}",
                    name = shFile.name,
                    command = "sh ${shellQuoteArg(shFile.relativePath)}",
                    targetType = IdeRunTargetType.SHELL_COMMAND
                )
            }

        // 6. Active file contextual config
        if (!activeFilePath.isNullOrBlank()) {
            val clean = activeFilePath.trim('/')
            val name = clean.substringAfterLast('/')
            val ext = name.substringAfterLast('.', "").lowercase()
            when (ext) {
                "py" -> {
                    val cmd = "python3 ${shellQuoteArg(clean)}"
                    if (out.none { it.command == cmd }) {
                        out += IdeRunConfig(
                            id = "auto_active_py",
                            name = "Run $name",
                            command = cmd,
                            targetType = IdeRunTargetType.SHELL_COMMAND
                        )
                    }
                }
                "js", "mjs" -> {
                    out += IdeRunConfig(
                        id = "auto_active_node",
                        name = "Node $name",
                        command = "node ${shellQuoteArg(clean)}",
                        targetType = IdeRunTargetType.SHELL_COMMAND
                    )
                }
                "sh" -> {
                    val cmd = "sh ${shellQuoteArg(clean)}"
                    if (out.none { it.command == cmd }) {
                        out += IdeRunConfig(
                            id = "auto_active_sh",
                            name = "Run $name",
                            command = cmd,
                            targetType = IdeRunTargetType.SHELL_COMMAND
                        )
                    }
                }
                "html", "htm" -> {
                    if (out.none { it.targetType == IdeRunTargetType.HTML_PREVIEW && it.command == clean }) {
                        out += IdeRunConfig(
                            id = "auto_active_html",
                            name = "Preview $name",
                            command = clean,
                            targetType = IdeRunTargetType.HTML_PREVIEW
                        )
                    }
                }
            }
        }

        if (out.isEmpty()) {
            out += IdeRunConfig(
                id = "auto_workspace_ls",
                name = "Inspect files",
                command = "ls -la",
                targetType = IdeRunTargetType.SHELL_COMMAND
            )
        }
        return out
    }

    private fun parsePackageJsonScripts(rawJson: String): List<Pair<String, String>> {
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val scripts = root["scripts"] as? JsonObject ?: return@runCatching emptyList()
            val priority = listOf("dev", "start", "serve", "build", "test", "lint")
            scripts.entries
                .mapNotNull { (k, v) ->
                    val cmd = (v as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                    k to cmd
                }
                .sortedBy { (k, _) ->
                    val idx = priority.indexOf(k)
                    if (idx >= 0) idx else priority.size
                }
                .take(5)
        }.getOrDefault(emptyList())
    }

    private fun parseTargetType(raw: String?): IdeRunTargetType {
        return when (raw?.trim()?.lowercase()) {
            "termux", "termux_command" -> IdeRunTargetType.TERMUX_COMMAND
            "html", "html_preview", "browser" -> IdeRunTargetType.HTML_PREVIEW
            else -> IdeRunTargetType.SHELL_COMMAND
        }
    }

    private val validEnvKeyRegex = Regex("^[A-Za-z_][A-Za-z0-9_]*$")

    fun buildCommandWithEnv(command: String, env: Map<String, String>): String {
        if (env.isEmpty() || command.isBlank()) return command
        val assignments = env.entries.mapNotNull { (rawKey, rawVal) ->
            val key = rawKey.trim()
            if (!validEnvKeyRegex.matches(key)) null
            else "$key=${shellQuoteArg(rawVal)}"
        }
        return if (assignments.isEmpty()) command else "${assignments.joinToString(" ")} $command"
    }

    fun shellQuoteArg(raw: String): String {
        val escaped = raw.replace("'", "'\"'\"'")
        return "'$escaped'"
    }
}
