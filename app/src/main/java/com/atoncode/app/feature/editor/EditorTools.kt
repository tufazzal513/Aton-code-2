package com.atoncode.app.feature.editor

import androidx.compose.ui.text.TextRange
import com.atoncode.app.core.agent.DiffEngine
import com.atoncode.app.core.files.PathSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class CaseTransformMode(val label: String) {
    UPPER("UPPERCASE"),
    LOWER("lowercase"),
    TITLE("Title Case")
}

object EditorTextTransforms {

    private fun commentPrefixFor(extension: String): Pair<String, String?> {
        val ext = extension.trim().lowercase().removePrefix(".")
        return when (ext) {
            "py", "yml", "yaml", "sh", "bash", "toml", "properties", "gitignore", "env", "conf", "ini" -> "#" to null
            "sql" -> "--" to null
            "html", "htm", "xml", "svg" -> "<!--" to "-->"
            else -> "//" to null
        }
    }

    private fun selectedLineSpan(text: String, selStart: Int, selEnd: Int): Pair<Int, Int> {
        val min = minOf(selStart, selEnd).coerceIn(0, text.length)
        val max = maxOf(selStart, selEnd).coerceIn(min, text.length)
        val spanStart = (text.lastIndexOf('\n', (min - 1).coerceAtLeast(0)).let { if (min == 0 || it < 0) 0 else it + 1 })
        val adjustedMax = if (max > min && max > 0 && text[max - 1] == '\n') max - 1 else max
        val nl = text.indexOf('\n', adjustedMax)
        val spanEnd = if (nl >= 0) nl else text.length
        return spanStart to spanEnd
    }

    fun toggleLineComment(text: String, selStart: Int, selEnd: Int, extension: String): Pair<String, TextRange> {
        val (prefix, suffix) = commentPrefixFor(extension)
        val (spanStart, spanEnd) = selectedLineSpan(text, selStart, selEnd)
        val block = text.substring(spanStart, spanEnd)
        val lines = block.split('\n')

        val nonEmpty = lines.filter { it.isNotBlank() }
        val allCommented = nonEmpty.isNotEmpty() && nonEmpty.all { line ->
            val trimmed = line.trimStart()
            trimmed.startsWith(prefix) && (suffix == null || line.trimEnd().endsWith(suffix))
        }

        val transformed = if (allCommented) {
            lines.joinToString("\n") { line ->
                if (line.isBlank()) line else {
                    val indent = line.takeWhile { it == ' ' || it == '\t' }
                    var rest = line.substring(indent.length).removePrefix(prefix)
                    if (rest.startsWith(" ")) rest = rest.drop(1)
                    if (suffix != null) {
                        val rTrim = rest.trimEnd()
                        if (rTrim.endsWith(suffix)) {
                            rest = rTrim.removeSuffix(suffix).trimEnd()
                        }
                    }
                    indent + rest
                }
            }
        } else {
            lines.joinToString("\n") { line ->
                if (line.isBlank()) line else {
                    val indent = line.takeWhile { it == ' ' || it == '\t' }
                    val rest = line.substring(indent.length)
                    if (suffix != null) {
                        "$indent$prefix $rest $suffix"
                    } else {
                        "$indent$prefix $rest"
                    }
                }
            }
        }
        val updated = text.substring(0, spanStart) + transformed + text.substring(spanEnd)
        return updated to TextRange(spanStart, spanStart + transformed.length)
    }

    fun duplicateLine(text: String, selStart: Int, selEnd: Int): Pair<String, TextRange> {
        val (spanStart, spanEnd) = selectedLineSpan(text, selStart, selEnd)
        val block = text.substring(spanStart, spanEnd)
        val inserted = "\n$block"
        val updated = text.substring(0, spanEnd) + inserted + text.substring(spanEnd)
        val newStart = spanEnd + 1
        return updated to TextRange(newStart, newStart + block.length)
    }

    fun deleteLine(text: String, selStart: Int, selEnd: Int): Pair<String, TextRange> {
        if (text.isEmpty()) return "" to TextRange.Zero
        val (spanStart, spanEnd) = selectedLineSpan(text, selStart, selEnd)
        val updated = when {
            spanEnd < text.length -> text.removeRange(spanStart, spanEnd + 1)
            spanStart > 0 -> text.removeRange(spanStart - 1, spanEnd)
            else -> ""
        }
        val nextCursor = spanStart.coerceIn(0, updated.length)
        return updated to TextRange(nextCursor)
    }

    fun moveLineUp(text: String, selStart: Int, selEnd: Int): Pair<String, TextRange> {
        val (spanStart, spanEnd) = selectedLineSpan(text, selStart, selEnd)
        if (spanStart == 0) return text to TextRange(selStart, selEnd)
        val prevLineStart = text.lastIndexOf('\n', (spanStart - 2).coerceAtLeast(0)).let {
            if (spanStart <= 1 || it < 0) 0 else it + 1
        }
        val prevLine = text.substring(prevLineStart, spanStart - 1)
        val curBlock = text.substring(spanStart, spanEnd)
        val swapped = "$curBlock\n$prevLine"
        val updated = text.substring(0, prevLineStart) + swapped + text.substring(spanEnd)
        val shift = prevLine.length + 1
        return updated to TextRange(
            (selStart - shift).coerceIn(0, updated.length),
            (selEnd - shift).coerceIn(0, updated.length)
        )
    }

    fun moveLineDown(text: String, selStart: Int, selEnd: Int): Pair<String, TextRange> {
        val (spanStart, spanEnd) = selectedLineSpan(text, selStart, selEnd)
        if (spanEnd >= text.length) return text to TextRange(selStart, selEnd)
        val nextNl = text.indexOf('\n', spanEnd + 1)
        val nextLineEnd = if (nextNl >= 0) nextNl else text.length
        val nextLine = text.substring(spanEnd + 1, nextLineEnd)
        val curBlock = text.substring(spanStart, spanEnd)
        val swapped = "$nextLine\n$curBlock"
        val updated = text.substring(0, spanStart) + swapped + text.substring(nextLineEnd)
        val shift = nextLine.length + 1
        return updated to TextRange(
            (selStart + shift).coerceIn(0, updated.length),
            (selEnd + shift).coerceIn(0, updated.length)
        )
    }

    fun joinLines(text: String, selStart: Int, selEnd: Int): Pair<String, TextRange> {
        val (spanStart, spanEnd) = selectedLineSpan(text, selStart, selEnd)
        val block = text.substring(spanStart, spanEnd)
        val joined = if (block.contains('\n')) {
            block.split('\n').joinToString(" ") { it.trim() }
        } else {
            if (spanEnd >= text.length) return text to TextRange(selStart, selEnd)
            val nextNl = text.indexOf('\n', spanEnd + 1)
            val nextEnd = if (nextNl >= 0) nextNl else text.length
            val nextPart = text.substring(spanEnd + 1, nextEnd).trimStart()
            val merged = if (nextPart.isEmpty()) block else "$block $nextPart"
            val updated = text.substring(0, spanStart) + merged + text.substring(nextEnd)
            return updated to TextRange(spanStart + merged.length)
        }
        val updated = text.substring(0, spanStart) + joined + text.substring(spanEnd)
        return updated to TextRange(spanStart + joined.length)
    }

    fun indentLines(
        text: String,
        selStart: Int,
        selEnd: Int,
        tabSize: Int,
        insertSpaces: Boolean
    ): Pair<String, TextRange> {
        val indent = if (insertSpaces) " ".repeat(tabSize.coerceIn(1, 8)) else "\t"
        val (spanStart, spanEnd) = selectedLineSpan(text, selStart, selEnd)
        val block = text.substring(spanStart, spanEnd)
        val transformed = block.split('\n').joinToString("\n") { indent + it }
        val updated = text.substring(0, spanStart) + transformed + text.substring(spanEnd)
        return updated to TextRange(spanStart, spanStart + transformed.length)
    }

    fun unindentLines(text: String, selStart: Int, selEnd: Int, tabSize: Int): Pair<String, TextRange> {
        val (spanStart, spanEnd) = selectedLineSpan(text, selStart, selEnd)
        val block = text.substring(spanStart, spanEnd)
        val spaces = tabSize.coerceIn(1, 8)
        val transformed = block.split('\n').joinToString("\n") { line ->
            when {
                line.startsWith("\t") -> line.drop(1)
                else -> {
                    var count = 0
                    while (count < spaces && count < line.length && line[count] == ' ') count++
                    line.drop(count)
                }
            }
        }
        val updated = text.substring(0, spanStart) + transformed + text.substring(spanEnd)
        return updated to TextRange(spanStart, spanStart + transformed.length)
    }

    fun sortLinesAscending(text: String, selStart: Int, selEnd: Int): Pair<String, TextRange> {
        val (spanStart, spanEnd) = selectedLineSpan(text, selStart, selEnd)
        val block = text.substring(spanStart, spanEnd)
        val lines = block.split('\n')
        if (lines.size <= 1) return text to TextRange(selStart, selEnd)
        val sorted = lines.sortedWith(String.CASE_INSENSITIVE_ORDER).joinToString("\n")
        val updated = text.substring(0, spanStart) + sorted + text.substring(spanEnd)
        return updated to TextRange(spanStart, spanStart + sorted.length)
    }

    fun transformCase(text: String, selStart: Int, selEnd: Int, mode: CaseTransformMode): Pair<String, TextRange> {
        val min = minOf(selStart, selEnd).coerceIn(0, text.length)
        val max = maxOf(selStart, selEnd).coerceIn(min, text.length)
        val range = if (min == max) expandToWord(text, min) else TextRange(min, max)
        if (range.collapsed) return text to TextRange(selStart, selEnd)
        val sub = text.substring(range.min, range.max)
        val transformed = when (mode) {
            CaseTransformMode.UPPER -> sub.uppercase()
            CaseTransformMode.LOWER -> sub.lowercase()
            CaseTransformMode.TITLE -> sub.lowercase().split(' ').joinToString(" ") { part ->
                part.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
        }
        val updated = text.substring(0, range.min) + transformed + text.substring(range.max)
        return updated to TextRange(range.min, range.min + transformed.length)
    }

    fun selectWordAt(text: String, offset: Int): TextRange = expandToWord(text, offset)

    fun selectLineAt(text: String, selStart: Int, selEnd: Int): TextRange {
        if (text.isEmpty()) return TextRange.Zero
        val (lineStart, lineEnd) = selectedLineSpan(text, selStart, selEnd)
        return TextRange(lineStart, lineEnd)
    }

    private fun expandToWord(text: String, offset: Int): TextRange {
        if (text.isEmpty()) return TextRange.Zero
        val safe = offset.coerceIn(0, text.length - 1)
        fun isWord(c: Char) = c.isLetterOrDigit() || c == '_'
        if (!isWord(text[safe]) && (safe == 0 || !isWord(text[safe - 1]))) {
            return TextRange(offset, offset)
        }
        var l = if (isWord(text[safe])) safe else safe - 1
        var r = l + 1
        while (l > 0 && isWord(text[l - 1])) l--
        while (r < text.length && isWord(text[r])) r++
        return TextRange(l, r)
    }

    fun expandSelection(text: String, selStart: Int, selEnd: Int): TextRange {
        if (text.isEmpty()) return TextRange.Zero
        val min = minOf(selStart, selEnd).coerceIn(0, text.length)
        val max = maxOf(selStart, selEnd).coerceIn(min, text.length)
        if (min == 0 && max == text.length) return TextRange(0, text.length)

        val wordRange = expandToWord(text, min)
        if (!wordRange.collapsed && (wordRange.min < min || wordRange.max > max)) {
            return wordRange
        }
        val (lineStart, lineEnd) = selectedLineSpan(text, min, max)
        if (lineStart < min || lineEnd > max) {
            return TextRange(lineStart, lineEnd)
        }
        return TextRange(0, text.length)
    }

    fun wrapSelectionWith(
        text: String,
        selStart: Int,
        selEnd: Int,
        open: String,
        close: String = open
    ): Pair<String, TextRange> {
        val min = minOf(selStart, selEnd).coerceIn(0, text.length)
        val max = maxOf(selStart, selEnd).coerceIn(min, text.length)
        val inner = text.substring(min, max)
        val wrapped = open + inner + close
        val updated = text.substring(0, min) + wrapped + text.substring(max)
        return if (min == max) {
            updated to TextRange(min + open.length)
        } else {
            updated to TextRange(min + open.length, min + open.length + inner.length)
        }
    }

    fun findMatchingBracketIndices(text: String, cursorIndex: Int): Pair<Int, Int>? {
        if (text.isEmpty()) return null
        val pairs = mapOf('(' to ')', '[' to ']', '{' to '}', ')' to '(', ']' to '[', '}' to '{')
        val candidatePositions = listOf(cursorIndex, cursorIndex - 1).filter { it in text.indices }
        val anchorIdx = candidatePositions.firstOrNull { text[it] in pairs } ?: return null
        val ch = text[anchorIdx]
        val matchCh = pairs[ch] ?: return null
        val forward = ch == '(' || ch == '[' || ch == '{'
        var depth = 0
        if (forward) {
            var i = anchorIdx
            while (i < text.length) {
                val cur = text[i]
                if (cur == ch) depth++ else if (cur == matchCh) {
                    depth--
                    if (depth == 0) return anchorIdx to i
                }
                i++
            }
        } else {
            var i = anchorIdx
            while (i >= 0) {
                val cur = text[i]
                if (cur == ch) depth++ else if (cur == matchCh) {
                    depth--
                    if (depth == 0) return i to anchorIdx
                }
                i--
            }
        }
        return null
    }

    fun computeLineAndColumn(text: String, cursorIndex: Int): Pair<Int, Int> {
        val safe = cursorIndex.coerceIn(0, text.length)
        var line = 1
        var lastNl = -1
        for (i in 0 until safe) {
            if (text[i] == '\n') {
                line++
                lastNl = i
            }
        }
        val col = safe - lastNl
        return line to col
    }

    fun offsetForLine(text: String, lineNumber: Int): Int {
        if (lineNumber <= 1 || text.isEmpty()) return 0
        var line = 1
        for (i in text.indices) {
            if (text[i] == '\n') {
                line++
                if (line == lineNumber) return i + 1
            }
        }
        return text.length
    }

    fun moveCursorVertically(text: String, cursorIndex: Int, deltaLines: Int): Int {
        if (text.isEmpty()) return 0
        val (curLine, curCol) = computeLineAndColumn(text, cursorIndex)
        val totalLines = text.count { it == '\n' } + 1
        val targetLine = (curLine + deltaLines).coerceIn(1, totalLines)
        if (targetLine == curLine) {
            return if (deltaLines < 0) 0 else text.length
        }
        val lineStart = offsetForLine(text, targetLine)
        val nextNl = text.indexOf('\n', lineStart)
        val lineEnd = if (nextNl >= 0) nextNl else text.length
        return (lineStart + (curCol - 1)).coerceIn(lineStart, lineEnd)
    }
}

data class LocalHistorySnapshot(
    val id: String,
    val relativePath: String,
    val timestampMs: Long,
    val sizeBytes: Long,
    val filePath: String
)

class LocalHistoryManager(
    private val historyBaseDir: File,
    private val maxSnapshotsPerFile: Int = 20
) {
    private fun dirForFile(projectId: String, relativePath: String): File {
        val projectSlug = projectId.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "default" }
        val cleanRel = PathSanitizer.sanitizeRelativePath(relativePath)?.joinToString("/") ?: relativePath.trim('/')
        val hash = DiffEngine.sha256Hex(cleanRel).take(24)
        return File(File(historyBaseDir, projectSlug), hash)
    }

    suspend fun saveSnapshotBeforeWrite(
        projectId: String,
        relativePath: String,
        previousContent: String
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val dir = dirForFile(projectId, relativePath)
            if (!dir.exists()) dir.mkdirs()
            val latest = dir.listFiles().orEmpty()
                .filter { it.isFile && it.name.endsWith(".bak") }
                .maxByOrNull { it.lastModified() }
            if (latest != null && latest.readText() == previousContent) {
                return@runCatching
            }
            val ts = System.currentTimeMillis()
            val snapFile = File(dir, "$ts.bak")
            snapFile.writeText(previousContent, Charsets.UTF_8)

            val all = dir.listFiles().orEmpty()
                .filter { it.isFile && it.name.endsWith(".bak") }
                .sortedByDescending { it.name.removeSuffix(".bak").toLongOrNull() ?: it.lastModified() }
            if (all.size > maxSnapshotsPerFile) {
                all.drop(maxSnapshotsPerFile).forEach { it.delete() }
            }
        }
    }

    suspend fun listSnapshots(projectId: String, relativePath: String): List<LocalHistorySnapshot> =
        withContext(Dispatchers.IO) {
            val dir = dirForFile(projectId, relativePath)
            if (!dir.exists() || !dir.isDirectory) return@withContext emptyList()
            dir.listFiles().orEmpty()
                .filter { it.isFile && it.name.endsWith(".bak") }
                .sortedByDescending { it.name.removeSuffix(".bak").toLongOrNull() ?: it.lastModified() }
                .map { file ->
                    val ts = file.name.removeSuffix(".bak").toLongOrNull() ?: file.lastModified()
                    LocalHistorySnapshot(
                        id = file.name,
                        relativePath = relativePath,
                        timestampMs = ts,
                        sizeBytes = file.length(),
                        filePath = file.absolutePath
                    )
                }
        }

    suspend fun loadSnapshotContent(snapshot: LocalHistorySnapshot): String? = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(snapshot.filePath)
            if (file.exists() && file.isFile) file.readText(Charsets.UTF_8) else null
        }.getOrNull()
    }
}
