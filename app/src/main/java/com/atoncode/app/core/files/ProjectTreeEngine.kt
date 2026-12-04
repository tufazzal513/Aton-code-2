package com.atoncode.app.core.files

import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileSortOrder

enum class TreeFileCategory {
    FOLDER,
    KOTLIN_JAVA,
    PYTHON,
    WEB,
    SCRIPT,
    CONFIG,
    MARKDOWN,
    IMAGE,
    ARCHIVE,
    TEXT
}

data class TreeNodeRow(
    val key: String,
    val node: FileNode? = null,
    val depth: Int = 0,
    val isExpanded: Boolean = false,
    val isLoadingChildren: Boolean = false,
    val isMorePlaceholder: Boolean = false,
    val parentPath: String = "",
    val remainingCount: Int = 0
)

object ProjectTreeEngine {

    const val DEFAULT_FOLDER_CAP = 5000

    val IGNORED_TREE_DIRS = setOf(
        ".git",
        "build",
        "node_modules",
        ".gradle",
        ".idea",
        "__pycache__",
        ".aton",
        ".aton-backup"
    )

    fun isHiddenOrIgnored(node: FileNode): Boolean {
        val name = node.name
        if (name.startsWith(".")) return true
        return node.isDirectory && name in IGNORED_TREE_DIRS
    }

    fun ancestorPaths(relativePath: String): List<String> {
        val clean = relativePath.trim('/')
        if (clean.isEmpty() || !clean.contains('/')) return emptyList()
        val segments = clean.split('/').filter { it.isNotEmpty() }
        if (segments.size <= 1) return emptyList()
        val result = ArrayList<String>(segments.size - 1)
        val sb = StringBuilder()
        for (i in 0 until segments.lastIndex) {
            if (sb.isNotEmpty()) sb.append('/')
            sb.append(segments[i])
            result.add(sb.toString())
        }
        return result
    }

    fun flattenTree(
        childrenCache: Map<String, List<FileNode>>,
        expandedPaths: Set<String>,
        loadingPaths: Set<String> = emptySet(),
        sortOrder: FileSortOrder = FileSortOrder.NAME_ASC,
        showHidden: Boolean = false,
        folderCaps: Map<String, Int> = emptyMap()
    ): List<TreeNodeRow> {
        val out = ArrayList<TreeNodeRow>(128)
        val visited = HashSet<String>()

        fun appendFolder(dirPath: String, depth: Int) {
            if (!visited.add(dirPath)) return
            val rawChildren = childrenCache[dirPath] ?: return
            val filtered = if (showHidden) {
                rawChildren
            } else {
                rawChildren.filterNot(::isHiddenOrIgnored)
            }
            val sorted = ProjectStorageOperations.sortNodes(filtered, sortOrder)
            val cap = (folderCaps[dirPath] ?: DEFAULT_FOLDER_CAP).coerceAtLeast(1)
            val visible = if (sorted.size > cap) sorted.take(cap) else sorted

            for (child in visible) {
                val expanded = child.isDirectory && child.relativePath in expandedPaths
                val loading = child.isDirectory && child.relativePath in loadingPaths
                out.add(
                    TreeNodeRow(
                        key = "node:${child.relativePath}",
                        node = child,
                        depth = depth,
                        isExpanded = expanded,
                        isLoadingChildren = loading
                    )
                )
                if (expanded) {
                    appendFolder(child.relativePath, depth + 1)
                }
            }

            if (sorted.size > cap) {
                out.add(
                    TreeNodeRow(
                        key = "more:$dirPath",
                        node = null,
                        depth = depth,
                        isMorePlaceholder = true,
                        parentPath = dirPath,
                        remainingCount = sorted.size - cap
                    )
                )
            }
        }

        appendFolder("", 0)
        return out
    }

    fun collectRecentFiles(
        childrenCache: Map<String, List<FileNode>>,
        indexedFiles: List<FileNode>,
        recentlyOpenedPaths: List<String>,
        showHidden: Boolean,
        maxItems: Int = 80
    ): List<FileNode> {
        val byPath = LinkedHashMap<String, FileNode>()
        childrenCache.values.flatten().forEach { node ->
            if (!node.isDirectory) byPath[node.relativePath] = node
        }
        indexedFiles.forEach { node ->
            if (!node.isDirectory) byPath.putIfAbsent(node.relativePath, node)
        }
        val filtered = byPath.values.filter { node ->
            showHidden || !isHiddenOrIgnoredPath(node.relativePath)
        }
        val rankMap = recentlyOpenedPaths.withIndex().associate { it.value to it.index }
        return filtered.sortedWith(
            compareBy<FileNode> { rankMap[it.relativePath] ?: Int.MAX_VALUE }
                .thenByDescending { it.lastModified }
                .thenBy { it.name.lowercase() }
        ).take(maxItems)
    }

    fun isHiddenOrIgnoredPath(relativePath: String): Boolean {
        val segments = relativePath.split('/').filter { it.isNotEmpty() }
        return segments.any { seg -> seg.startsWith(".") || seg in IGNORED_TREE_DIRS }
    }

    fun classifyFile(node: FileNode): TreeFileCategory {
        if (node.isDirectory) return TreeFileCategory.FOLDER
        return classifyExtension(node.extension)
    }

    fun classifyExtension(extension: String): TreeFileCategory {
        return when (extension.lowercase()) {
            "kt", "kts", "java" -> TreeFileCategory.KOTLIN_JAVA
            "py", "pyw" -> TreeFileCategory.PYTHON
            "html", "htm", "css", "scss", "sass", "less", "js", "jsx", "ts", "tsx", "vue", "svelte" -> TreeFileCategory.WEB
            "sh", "bash", "zsh", "bat", "ps1" -> TreeFileCategory.SCRIPT
            "json", "yaml", "yml", "xml", "toml", "properties", "gradle", "env", "ini", "cfg", "sql" -> TreeFileCategory.CONFIG
            "md", "markdown", "mdx" -> TreeFileCategory.MARKDOWN
            "png", "jpg", "jpeg", "webp", "gif", "bmp", "svg", "ico" -> TreeFileCategory.IMAGE
            "zip", "tar", "gz", "7z", "rar", "jar", "apk", "aab" -> TreeFileCategory.ARCHIVE
            else -> TreeFileCategory.TEXT
        }
    }
}
