package com.atoncode.app.domain.model

import kotlinx.serialization.Serializable

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class AgentMode(val label: String, val description: String) {
    BUILD("BUILD", "AI can make approved changes to project files."),
    PLAN("PLAN", "AI analyzes the project and creates a plan without modifying files.")
}

enum class ReasoningEffort(val label: String) {
    AUTO("Auto"),
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High")
}

enum class ContextStrategy(val label: String, val description: String) {
    SLIDING_WINDOW("Sliding Window", "Keep the most recent conversation messages up to your turn limit."),
    TOKEN_AWARE("Token-Aware Budget", "Fit recent messages within the model's known context window when available.")
}

enum class ToolCallingMode(val label: String, val description: String) {
    AUTO("Auto", "Try native tool calling; fall back to text tool blocks if the endpoint rejects tools."),
    NATIVE("Native", "Send provider tool definitions via native function calling."),
    TEXT("Text", "Prompt the model to emit fenced tool blocks without native API tool schemas."),
    OFF("Off", "Disable all tool calling for this model.")
}

enum class ApiProtocol(val label: String) {
    OPENAI_CHAT_COMPLETIONS("OpenAI Chat Completions"),
    OPENAI_RESPONSES("OpenAI Responses API"),
    ANTHROPIC_MESSAGES("Anthropic Messages API"),
    GOOGLE_GEMINI("Google Gemini API"),
    OLLAMA_LOCAL("Ollama API")
}

enum class ConnectionStatus(val label: String) {
    UNCONFIGURED("Not Configured"),
    CONFIGURED("Configured"),
    CONNECTING("Connecting"),
    CONNECTED("Connected"),
    INVALID_API_KEY("Invalid API Key"),
    MODEL_UNAVAILABLE("Model Unavailable"),
    RATE_LIMITED("Rate Limited"),
    QUOTA_EXCEEDED("Quota Exceeded"),
    NETWORK_ERROR("Network Error"),
    ENDPOINT_ERROR("Endpoint Error"),
    UNSUPPORTED_PROTOCOL("Unsupported Protocol"),
    ERROR("Connection Error")
}

enum class ToolExecutionStatus(val label: String) {
    THINKING("Thinking"),
    READING_FILE("Reading file"),
    SEARCHING_PROJECT("Searching project"),
    WRITING_FILE("Writing file"),
    EDITING_FILE("Editing file"),
    RUNNING_COMMAND("Running command"),
    WAITING_APPROVAL("Waiting for approval"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    DENIED("Denied"),
    CANCELLED("Cancelled")
}

enum class PermissionMode(val label: String, val description: String) {
    ASK_EVERY_TIME("Ask Every Time", "Prompt before file creation, edits, renames, deletions, or bulk actions."),
    ALLOW_READ_ONLY("Allow Read Only", "Permit reading and searching project files; block all modifications."),
    ALLOW_FILE_EDITING("Allow File Editing", "Allow reading, creating, editing, and renaming inside project; ask before deletes, sensitive paths, or bulk edits."),
    FULL_PROJECT_ACCESS("Full Project Access", "Auto-allow standard project operations; still ask before deletes or sensitive/protected files.")
}

enum class PermissionCategory(val label: String, val description: String) {
    READ_FILES("Read project files", "Allow reading files inside the active project folder"),
    SEARCH_FILES("Search project files", "Allow searching filenames, code references, and project structure"),
    CREATE_FILES("Create project files", "Allow creating new files and directories inside the project"),
    EDIT_FILES("Edit project files", "Allow modifying existing files inside the project"),
    WRITE_FILES("Write project files", "Allow creating or modifying files inside the project"),
    RENAME_FILES("Rename project files", "Allow renaming files or directories inside the project"),
    DELETE_FILES("Delete files", "Allow deleting files or directories inside the project"),
    EXECUTE_COMMANDS("Execute commands", "Allow executing supported shell/runtime commands"),
    EXTERNAL_FILES("Access external files", "Allow accessing files outside the active project folder"),
    NETWORK_REQUESTS("Network requests", "Allow outbound web search or external HTTP requests"),
    MCP_TOOLS("MCP tool execution", "Allow invoking tools exposed by connected MCP servers"),
    GITHUB_READ("GitHub read access", "Allow reading GitHub account, repositories, files, PRs, issues, actions, releases, and gists"),
    GITHUB_WRITE("GitHub write operations", "Allow creating/editing files, branches, commits, PRs, issues, or gists on GitHub"),
    GITHUB_ADMIN("GitHub high-impact & admin actions", "Allow pushing, merging PRs, deleting files/branches/tags, triggering workflows, releases, and repo settings")
}

enum class PermissionDecision(val label: String) {
    ALLOW_ONCE("Allow once"),
    ALWAYS_ALLOW("Always allow"),
    DENY("Deny")
}

enum class CommandRiskLevel(val label: String, val severityOrder: Int) {
    SAFE("Safe", 0),
    LOW_RISK("Low Risk", 1),
    MODERATE_RISK("Moderate Risk", 2),
    HIGH_RISK("High Risk", 3),
    BLOCKED("Blocked", 4)
}

enum class TerminalCommandCategory(val label: String, val description: String) {
    READ_ONLY("Read-only commands", "Inspect directories, files, environment, and search output"),
    FILE_MODIFICATION("File & directory modification", "Create, copy, move, or modify files and folders"),
    PACKAGE_INSTALL("Package installation", "Install or update software packages or dependencies"),
    NETWORK("Network commands", "Perform network transfers, sockets, or remote connections"),
    GIT("Git commands", "Inspect or modify Git repositories"),
    BUILD("Build & runtime tools", "Run build tools, compilers, tests, or script runtimes"),
    SYSTEM_MODIFICATION("System modification", "Modify permissions, processes, or system state"),
    DESTRUCTIVE("Destructive commands", "Delete files/directories or irreversibly alter state")
}

enum class TerminalApprovalMode(val label: String, val description: String) {
    ASK_EVERY_TIME("Ask Every Time", "Prompt before running any terminal command."),
    ALLOW_SAFE_COMMANDS("Allow Safe Commands", "Auto-allow verified read-only Safe/Low-Risk commands; prompt for all others."),
    ALLOW_APPROVED_CATEGORIES("Allow Approved Categories", "Auto-allow categories marked Always Allow; still prompt for High-Risk, Destructive, Network, and Package commands."),
    MANUAL_APPROVAL_ONLY("Manual Approval Only", "Always require manual approval for every command regardless of category rules.")
}

enum class FileSortOrder(val label: String) {
    NAME_ASC("Name (A–Z)"),
    TYPE_ASC("Type (A–Z)"),
    DATE_DESC("Date (Newest)"),
    SIZE_DESC("Size (Largest)")
}

enum class ProjectTreeViewMode(val label: String) {
    PROJECT("Project"),
    FILES("Files"),
    RECENT_FILES("Recent files"),
    CHANGES("Changes")
}

enum class EditorAutosaveMode(val label: String) {
    OFF("Off"),
    ON_PAUSE("On leave / pause"),
    AFTER_2S("After 2s idle")
}

enum class EditorColorScheme(val label: String) {
    AUTO("Auto"),
    ATON_DARK("ATON Dark"),
    DARCULA("Darcula"),
    INTELLI_LIGHT("IntelliJ Light")
}

enum class LineEnding(val label: String, val sequence: String) {
    LF("LF", "\n"),
    CRLF("CRLF", "\r\n")
}

enum class FileSizeMode {
    EDITABLE,
    READ_ONLY_CHUNKED,
    TOO_LARGE_READ_ONLY
}

@Serializable
data class FileNode(
    val name: String,
    val relativePath: String,
    val uriString: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val extension: String,
    val lastModified: Long,
    val canRead: Boolean = true,
    val canWrite: Boolean = true
)

data class FileReadResult(
    val node: FileNode,
    val content: String = "",
    val isBinary: Boolean = false,
    val isTooLarge: Boolean = false,
    val encodingName: String = "UTF-8",
    val usesCrLf: Boolean = false,
    val hasBom: Boolean = false,
    val isChunked: Boolean = false,
    val totalLineCount: Int = 0,
    val chunkStartLine: Int = 1,
    val chunkEndLine: Int = 0
)

data class FolderInspectionSummary(
    val folderName: String,
    val displayPath: String,
    val topLevelCount: Int,
    val detectedMarkers: List<String>
)

data class ProviderPreset(
    val id: String,
    val name: String,
    val category: String,
    val baseUrl: String,
    val protocol: ApiProtocol,
    val supportedProtocols: List<ApiProtocol> = listOf(protocol),
    val supportsModelDiscovery: Boolean,
    val supportsStreaming: Boolean = true,
    val supportsToolCalling: Boolean = true,
    val isLocal: Boolean = false,
    val isCustom: Boolean = false,
    val requiresApiKey: Boolean = !isLocal,
    val capabilitiesNotes: String = ""
)
