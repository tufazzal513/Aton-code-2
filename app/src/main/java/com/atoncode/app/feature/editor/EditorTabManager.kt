package com.atoncode.app.feature.editor

import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileReadResult
import com.atoncode.app.domain.model.FileSizeMode
import com.atoncode.app.domain.model.LineEnding
import kotlinx.serialization.json.Json

data class EditorTabState(
    val relativePath: String,
    val fileNode: FileNode,
    val isPreview: Boolean = true,
    val readResult: FileReadResult,
    val content: String = "",
    val originalContent: String = "",
    val isModified: Boolean = false,
    val isReadOnlyLocked: Boolean = false,
    val isAwaitingLargeChunkDecision: Boolean = false,
    val lineEnding: LineEnding = LineEnding.LF,
    val hasBom: Boolean = false,
    val fileSizeMode: FileSizeMode = FileSizeMode.EDITABLE,
    val cursorIndex: Int = 0,
    val scrollOffset: Int = 0,
    val diskLastModifiedMs: Long = 0L,
    val diskContentSha256: String = "",
    val hasExternalConflict: Boolean = false,
    val externalDiskContent: String? = null,
    val updatedByAtonToolName: String? = null,
    val isMarkdownPreview: Boolean = false,
    val gitBaseContent: String? = null
)

object EditorTabManager {

    private val prettyJson = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    private val compactJson = Json {
        prettyPrint = false
    }

    fun openOrFocusTab(
        tabs: List<EditorTabState>,
        newTab: EditorTabState,
        asPreview: Boolean
    ): Pair<List<EditorTabState>, String> {
        val existingIdx = tabs.indexOfFirst { it.relativePath == newTab.relativePath }
        if (existingIdx >= 0) {
            val updated = tabs.mapIndexed { idx, tab ->
                if (idx == existingIdx && !asPreview && tab.isPreview) {
                    tab.copy(isPreview = false)
                } else {
                    tab
                }
            }
            return updated to newTab.relativePath
        }

        if (asPreview) {
            val previewIdx = tabs.indexOfFirst { it.isPreview && !it.isModified }
            if (previewIdx >= 0) {
                val updated = tabs.toMutableList()
                updated[previewIdx] = newTab.copy(isPreview = true)
                return updated to newTab.relativePath
            }
        }

        val added = newTab.copy(isPreview = asPreview)
        return (tabs + added) to added.relativePath
    }

    fun pinTab(tabs: List<EditorTabState>, relativePath: String): List<EditorTabState> {
        return tabs.map { tab ->
            if (tab.relativePath == relativePath && tab.isPreview) {
                tab.copy(isPreview = false)
            } else {
                tab
            }
        }
    }

    fun closeTab(
        tabs: List<EditorTabState>,
        activePath: String?,
        pathToClose: String
    ): Pair<List<EditorTabState>, String?> {
        val idx = tabs.indexOfFirst { it.relativePath == pathToClose }
        if (idx < 0) return tabs to activePath
        val nextTabs = tabs.filterNot { it.relativePath == pathToClose }
        val nextActive = when {
            nextTabs.isEmpty() -> null
            activePath == pathToClose -> nextTabs[idx.coerceAtMost(nextTabs.lastIndex)].relativePath
            else -> activePath
        }
        return nextTabs to nextActive
    }

    fun prepareContentForWrite(
        content: String,
        lineEnding: LineEnding,
        hasBom: Boolean
    ): String {
        val normalized = content.replace("\r\n", "\n")
        val withLineEnding = if (lineEnding == LineEnding.CRLF) {
            normalized.replace("\n", "\r\n")
        } else {
            normalized
        }
        return if (hasBom && !withLineEnding.startsWith("\uFEFF")) {
            "\uFEFF$withLineEnding"
        } else {
            withLineEnding
        }
    }

    fun formatJsonContent(content: String, pretty: Boolean): Result<String> = runCatching {
        val element = Json.parseToJsonElement(content)
        if (pretty) {
            prettyJson.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), element)
        } else {
            compactJson.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), element)
        }
    }
}
