package com.atoncode.app.core.files

import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileSortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.regex.PatternSyntaxException
import kotlin.coroutines.coroutineContext

data class FindTextResult(
    val matches: List<IntRange> = emptyList(),
    val error: String? = null
)

data class ProjectLineMatch(
    val lineNumber: Int,
    val lineText: String,
    val matchStartCol: Int,
    val matchEndCol: Int
)

data class ProjectSearchFileResult(
    val relativePath: String,
    val fileName: String,
    val matches: List<ProjectLineMatch>
)

data class ProjectReplaceSummary(
    val filesModified: Int,
    val replacementsMade: Int,
    val errors: List<String> = emptyList()
)

data class ProjectSearchOutcome(
    val files: List<ProjectSearchFileResult> = emptyList(),
    val skippedIgnoredFolders: Int = 0
)

object ProjectSearchEngine {

    const val DEFAULT_MAX_FILE_MATCHES = 2000
    const val DEFAULT_MAX_PROJECT_FILES_SCANNED = 1500
    const val DEFAULT_MAX_PROJECT_RESULTS = 200
    const val MAX_REGEX_PATTERN_LENGTH = 500
    private const val REGEX_SEARCH_DEADLINE_MS = 350L

    private class RegexTimeoutException : RuntimeException("Regex evaluation timed out")

    private class DeadlineCharSequence(
        private val delegate: CharSequence,
        private val deadlineAtMs: Long
    ) : CharSequence {
        private var ticks = 0
        override val length: Int get() = delegate.length
        override fun get(index: Int): Char {
            if ((++ticks and 0xFF) == 0 && System.currentTimeMillis() > deadlineAtMs) {
                throw RegexTimeoutException()
            }
            return delegate[index]
        }
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence =
            DeadlineCharSequence(delegate.subSequence(startIndex, endIndex), deadlineAtMs)
        override fun toString(): String = delegate.toString()
    }

    private fun compilePattern(
        query: String,
        matchCase: Boolean,
        wholeWord: Boolean,
        isRegex: Boolean
    ): Result<Regex> = runCatching {
        if (isRegex && query.length > MAX_REGEX_PATTERN_LENGTH) {
            throw IllegalArgumentException("Regex pattern too long (max $MAX_REGEX_PATTERN_LENGTH characters)")
        }
        val raw = if (isRegex) query else Regex.escape(query)
        val bounded = if (wholeWord) "\\b(?:$raw)\\b" else raw
        val options = if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)
        Regex(bounded, options)
    }

    fun findAllInText(
        text: String,
        query: String,
        matchCase: Boolean = false,
        wholeWord: Boolean = false,
        isRegex: Boolean = false,
        scopeRange: IntRange? = null,
        maxMatches: Int = DEFAULT_MAX_FILE_MATCHES,
        timeoutMs: Long = REGEX_SEARCH_DEADLINE_MS
    ): FindTextResult {
        if (query.isEmpty() || text.isEmpty()) return FindTextResult()
        val compiled = compilePattern(query, matchCase, wholeWord, isRegex)
        if (compiled.isFailure) {
            val msg = when (val err = compiled.exceptionOrNull()) {
                is PatternSyntaxException -> err.description ?: "Invalid regular expression"
                else -> err?.message ?: "Invalid search pattern"
            }
            return FindTextResult(emptyList(), error = msg)
        }
        val regex = compiled.getOrThrow()
        val startOffset = scopeRange?.first?.coerceIn(0, text.length) ?: 0
        val endExclusive = if (scopeRange != null) (scopeRange.last + 1).coerceIn(startOffset, text.length) else text.length
        if (startOffset >= endExclusive) return FindTextResult()

        val slice = text.substring(startOffset, endExclusive)
        val guardedInput: CharSequence = if (isRegex) {
            DeadlineCharSequence(slice, System.currentTimeMillis() + timeoutMs.coerceAtLeast(1L))
        } else {
            slice
        }
        val out = ArrayList<IntRange>()
        return try {
            for (m in regex.findAll(guardedInput)) {
                if (m.range.isEmpty()) continue
                out.add((startOffset + m.range.first)..(startOffset + m.range.last))
                if (out.size >= maxMatches) break
            }
            FindTextResult(matches = out)
        } catch (_: RegexTimeoutException) {
            FindTextResult(matches = out, error = "Search timed out (pattern too complex)")
        }
    }

    fun replaceRangeInText(
        text: String,
        range: IntRange,
        replacement: String
    ): Pair<String, Int> {
        val safeStart = range.first.coerceIn(0, text.length)
        val safeEndExclusive = (range.last + 1).coerceIn(safeStart, text.length)
        val updated = buildString(text.length + replacement.length) {
            append(text, 0, safeStart)
            append(replacement)
            append(text, safeEndExclusive, text.length)
        }
        return updated to (safeStart + replacement.length)
    }

    fun replaceAllInText(
        text: String,
        query: String,
        replacement: String,
        matchCase: Boolean = false,
        wholeWord: Boolean = false,
        isRegex: Boolean = false,
        scopeRange: IntRange? = null
    ): Result<Pair<String, Int>> {
        if (query.isEmpty()) return Result.success(text to 0)
        val found = findAllInText(text, query, matchCase, wholeWord, isRegex, scopeRange, maxMatches = 20_000)
        if (found.error != null) {
            return Result.failure(IllegalArgumentException(found.error))
        }
        if (found.matches.isEmpty()) return Result.success(text to 0)
        val sb = StringBuilder(text.length)
        var cursor = 0
        for (range in found.matches) {
            if (range.first < cursor) continue
            sb.append(text, cursor, range.first)
            sb.append(replacement)
            cursor = range.last + 1
        }
        sb.append(text, cursor, text.length)
        return Result.success(sb.toString() to found.matches.size)
    }

    fun parseGlobFilters(rawFilter: String): List<Regex> {
        val parts = rawFilter.split(',', ';', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (parts.isEmpty()) return emptyList()
        return parts.mapNotNull { glob ->
            runCatching {
                val regexStr = buildString {
                    append("^")
                    for (ch in glob) {
                        when (ch) {
                            '*' -> append(".*")
                            '?' -> append(".")
                            '.', '(', ')', '[', ']', '{', '}', '+', '^', '$', '|', '\\' -> {
                                append('\\').append(ch)
                            }
                            else -> append(ch)
                        }
                    }
                    append("$")
                }
                Regex(regexStr, RegexOption.IGNORE_CASE)
            }.getOrNull()
        }
    }

    fun matchesFileFilter(node: FileNode, filterRegexes: List<Regex>): Boolean {
        if (filterRegexes.isEmpty()) return true
        return filterRegexes.any { r ->
            r.matches(node.name) || r.matches(node.relativePath)
        }
    }

    suspend fun searchInProjectFiles(
        storage: ProjectStorageOperations,
        query: String,
        matchCase: Boolean = false,
        wholeWord: Boolean = false,
        isRegex: Boolean = false,
        fileFilterGlobs: String = "",
        includeIgnored: Boolean = false,
        targetDirectory: String = "",
        maxFileResults: Int = DEFAULT_MAX_PROJECT_RESULTS,
        onProgress: (scannedFiles: Int) -> Unit = {}
    ): Result<List<ProjectSearchFileResult>> =
        searchInProjectFilesWithStats(
            storage = storage,
            query = query,
            matchCase = matchCase,
            wholeWord = wholeWord,
            isRegex = isRegex,
            fileFilterGlobs = fileFilterGlobs,
            includeIgnored = includeIgnored,
            targetDirectory = targetDirectory,
            maxFileResults = maxFileResults,
            onProgress = onProgress
        ).map { it.files }

    suspend fun searchInProjectFilesWithStats(
        storage: ProjectStorageOperations,
        query: String,
        matchCase: Boolean = false,
        wholeWord: Boolean = false,
        isRegex: Boolean = false,
        fileFilterGlobs: String = "",
        includeIgnored: Boolean = false,
        targetDirectory: String = "",
        maxFileResults: Int = DEFAULT_MAX_PROJECT_RESULTS,
        onProgress: (scannedFiles: Int) -> Unit = {}
    ): Result<ProjectSearchOutcome> = withContext(Dispatchers.IO) {
        if (query.isEmpty()) return@withContext Result.success(ProjectSearchOutcome())
        val compiled = compilePattern(query, matchCase, wholeWord, isRegex)
        if (compiled.isFailure) {
            return@withContext Result.failure(compiled.exceptionOrNull() ?: IllegalArgumentException("Invalid pattern"))
        }
        val regex = compiled.getOrThrow()
        val globRegexes = parseGlobFilters(fileFilterGlobs)
        val results = ArrayList<ProjectSearchFileResult>()
        val stack = ArrayDeque<String>()
        stack.addLast(targetDirectory.trim('/'))
        var scanned = 0
        var skippedIgnoredFolders = 0

        while (stack.isNotEmpty() &&
            results.size < maxFileResults &&
            scanned < DEFAULT_MAX_PROJECT_FILES_SCANNED
        ) {
            coroutineContext.ensureActive()
            val dir = stack.removeFirst()
            val children = storage.listFiles(dir, FileSortOrder.NAME_ASC).getOrNull().orEmpty()
            for (child in children) {
                coroutineContext.ensureActive()
                if (!includeIgnored && ProjectTreeEngine.isHiddenOrIgnored(child)) {
                    if (child.isDirectory) skippedIgnoredFolders++
                    continue
                }
                if (child.isDirectory) {
                    stack.addLast(child.relativePath)
                    continue
                }
                if (child.sizeBytes > ProjectStorageOperations.DEFAULT_MAX_EDITOR_BYTES) continue
                if (child.extension.lowercase() in ProjectStorageOperations.BINARY_EXTENSIONS) continue
                if (!matchesFileFilter(child, globRegexes)) continue

                scanned++
                if (scanned % 20 == 0) onProgress(scanned)

                val read = storage.readFile(child.relativePath, ProjectStorageOperations.DEFAULT_MAX_EDITOR_BYTES)
                    .getOrNull() ?: continue
                if (read.isBinary || read.isTooLarge) continue

                val lineMatches = try {
                    findMatchesByLine(read.content, regex, guardRegex = isRegex)
                } catch (_: RegexTimeoutException) {
                    return@withContext Result.failure(IllegalArgumentException("Search timed out (pattern too complex)"))
                }
                if (lineMatches.isNotEmpty()) {
                    results.add(
                        ProjectSearchFileResult(
                            relativePath = child.relativePath,
                            fileName = child.name,
                            matches = lineMatches
                        )
                    )
                    if (results.size >= maxFileResults) break
                }
                if (scanned >= DEFAULT_MAX_PROJECT_FILES_SCANNED) break
            }
        }
        onProgress(scanned)
        Result.success(ProjectSearchOutcome(files = results, skippedIgnoredFolders = skippedIgnoredFolders))
    }

    suspend fun replaceInProjectFiles(
        storage: ProjectStorageOperations,
        targetRelativePaths: List<String>,
        query: String,
        replacement: String,
        matchCase: Boolean = false,
        wholeWord: Boolean = false,
        isRegex: Boolean = false
    ): Result<ProjectReplaceSummary> = withContext(Dispatchers.IO) {
        if (query.isEmpty()) return@withContext Result.success(ProjectReplaceSummary(0, 0))
        val compiled = compilePattern(query, matchCase, wholeWord, isRegex)
        if (compiled.isFailure) {
            return@withContext Result.failure(compiled.exceptionOrNull() ?: IllegalArgumentException("Invalid pattern"))
        }
        var modifiedCount = 0
        var totalReplacements = 0
        val errors = mutableListOf<String>()

        for (rel in targetRelativePaths.distinct()) {
            coroutineContext.ensureActive()
            val read = storage.readFile(rel, ProjectStorageOperations.DEFAULT_MAX_EDITOR_BYTES).getOrElse { err ->
                errors.add("$rel: ${err.message ?: "Read failed"}")
                continue
            }
            if (read.isBinary || read.isTooLarge) continue
            val replaced = replaceAllInText(
                text = read.content,
                query = query,
                replacement = replacement,
                matchCase = matchCase,
                wholeWord = wholeWord,
                isRegex = isRegex
            ).getOrElse { err ->
                errors.add("$rel: ${err.message ?: "Replace failed"}")
                continue
            }
            val (nextContent, count) = replaced
            if (count > 0) {
                val payload = if (read.usesCrLf) nextContent.replace("\n", "\r\n") else nextContent
                val withBom = if (read.hasBom && !payload.startsWith("\uFEFF")) "\uFEFF$payload" else payload
                storage.writeFile(rel, withBom).fold(
                    onSuccess = {
                        modifiedCount++
                        totalReplacements += count
                    },
                    onFailure = { err ->
                        errors.add("$rel: ${err.message ?: "Write failed"}")
                    }
                )
            }
        }
        Result.success(ProjectReplaceSummary(modifiedCount, totalReplacements, errors))
    }

    fun findMatchesInContent(
        content: String,
        query: String,
        matchCase: Boolean = false,
        wholeWord: Boolean = false,
        isRegex: Boolean = false,
        maxPerFile: Int = 50
    ): Result<List<ProjectLineMatch>> {
        if (query.isEmpty()) return Result.success(emptyList())
        val compiled = compilePattern(query, matchCase, wholeWord, isRegex)
        if (compiled.isFailure) {
            return Result.failure(compiled.exceptionOrNull() ?: IllegalArgumentException("Invalid pattern"))
        }
        val regex = compiled.getOrThrow()
        return try {
            Result.success(findMatchesByLine(content, regex, maxPerFile = maxPerFile, guardRegex = isRegex))
        } catch (_: RegexTimeoutException) {
            Result.failure(IllegalArgumentException("Search timed out (pattern too complex)"))
        }
    }

    private fun findMatchesByLine(
        content: String,
        regex: Regex,
        maxPerFile: Int = 50,
        guardRegex: Boolean = false
    ): List<ProjectLineMatch> {
        val out = ArrayList<ProjectLineMatch>()
        var lineStart = 0
        var lineNumber = 1
        val len = content.length
        while (lineStart <= len && out.size < maxPerFile) {
            val nl = content.indexOf('\n', lineStart)
            val lineEnd = if (nl >= 0) nl else len
            val line = content.substring(lineStart, lineEnd)
            val guarded: CharSequence = if (guardRegex) {
                DeadlineCharSequence(line, System.currentTimeMillis() + REGEX_SEARCH_DEADLINE_MS)
            } else {
                line
            }
            for (m in regex.findAll(guarded)) {
                if (m.range.isEmpty()) continue
                out.add(
                    ProjectLineMatch(
                        lineNumber = lineNumber,
                        lineText = line.trim().take(180),
                        matchStartCol = m.range.first,
                        matchEndCol = m.range.last + 1
                    )
                )
                if (out.size >= maxPerFile) break
            }
            if (nl < 0) break
            lineStart = nl + 1
            lineNumber++
        }
        return out
    }

    fun rankFilesForSearchEverywhere(
        allNodes: List<FileNode>,
        recentPaths: List<String>,
        query: String,
        limit: Int = 50
    ): List<FileNode> {
        val filesOnly = allNodes.filter { !it.isDirectory }.distinctBy { it.relativePath }
        val q = query.trim()
        val recentRank = recentPaths.withIndex().associate { it.value to it.index }
        if (q.isEmpty()) {
            val recentFirst = filesOnly.sortedWith(
                compareBy<FileNode> { recentRank[it.relativePath] ?: Int.MAX_VALUE }
                    .thenBy { it.name.lowercase() }
            )
            return recentFirst.take(limit)
        }
        val qLower = q.lowercase()
        val scored = filesOnly.mapNotNull { node ->
            val score = scoreFileMatch(node, qLower, q, recentRank[node.relativePath])
            if (score <= 0) null else (node to score)
        }
        return scored
            .sortedWith(compareByDescending<Pair<FileNode, Int>> { it.second }.thenBy { it.first.relativePath.length })
            .take(limit)
            .map { it.first }
    }

    private fun scoreFileMatch(node: FileNode, qLower: String, rawQuery: String, recentIdx: Int?): Int {
        val nameLower = node.name.lowercase()
        val pathLower = node.relativePath.lowercase()
        var score = 0
        when {
            nameLower == qLower -> score += 1000
            nameLower.startsWith(qLower) -> score += 750
            nameLower.contains(qLower) -> score += 500
            matchesSubsequence(rawQuery, node.name) -> score += 320
            pathLower.contains(qLower) -> score += 250
            matchesSubsequence(qLower, pathLower) -> score += 120
        }
        if (score <= 0) return 0
        if (recentIdx != null) {
            score += (120 - recentIdx * 4).coerceAtLeast(10)
        }
        return score
    }

    private fun matchesSubsequence(query: String, target: String): Boolean {
        if (query.isEmpty()) return false
        var qi = 0
        var ti = 0
        while (qi < query.length && ti < target.length) {
            if (query[qi].equals(target[ti], ignoreCase = true)) {
                qi++
            }
            ti++
        }
        return qi == query.length
    }
}
