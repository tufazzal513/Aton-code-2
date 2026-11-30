package com.atoncode.app.core.agent

import java.security.MessageDigest

data class FileDiffSummary(
    val filePath: String,
    val newFilePath: String? = null,
    val operationType: String, // CREATE, EDIT, DELETE, RENAME
    val addedLines: Int,
    val removedLines: Int,
    val modifiedLines: Int,
    val unifiedDiff: String,
    val beforePreview: String?,
    val afterPreview: String?,
    val beforeHash: String?,
    val afterHash: String?
)

data class MultiFileDiffSummary(
    val files: List<FileDiffSummary>,
    val totalAdded: Int = files.sumOf { it.addedLines },
    val totalRemoved: Int = files.sumOf { it.removedLines },
    val totalModified: Int = files.sumOf { it.modifiedLines }
)

/**
 * Pure-Kotlin line-level diff engine using LCS alignment to generate standard unified diffs,
 * accurate added/removed/modified counts, before/after previews, and SHA-256 integrity hashes.
 */
object DiffEngine {

    private sealed interface EditOp {
        data class Keep(val line: String) : EditOp
        data class Remove(val line: String) : EditOp
        data class Add(val line: String) : EditOp
    }

    fun sha256Hex(content: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(content.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun generateDiff(
        filePath: String,
        beforeContent: String?,
        afterContent: String?,
        operationType: String,
        newFilePath: String? = null,
        contextLines: Int = 3
    ): FileDiffSummary {
        if (operationType == "RENAME" && newFilePath != null) {
            return FileDiffSummary(
                filePath = filePath,
                newFilePath = newFilePath,
                operationType = "RENAME",
                addedLines = 0,
                removedLines = 0,
                modifiedLines = 0,
                unifiedDiff = "rename from $filePath\nrename to $newFilePath",
                beforePreview = beforeContent?.take(800),
                afterPreview = afterContent?.take(800),
                beforeHash = beforeContent?.let { sha256Hex(it) },
                afterHash = afterContent?.let { sha256Hex(it) }
            )
        }

        val oldLines = splitLinesForDiff(beforeContent)
        val newLines = splitLinesForDiff(afterContent)

        val ops = computeLineOps(oldLines, newLines)
        var added = 0
        var removed = 0
        var modified = 0

        // Group adjacent Remove + Add runs to count modified lines vs pure additions/removals accurately
        var idx = 0
        while (idx < ops.size) {
            when (ops[idx]) {
                is EditOp.Keep -> idx++
                is EditOp.Remove, is EditOp.Add -> {
                    var remRun = 0
                    var addRun = 0
                    while (idx < ops.size && ops[idx] !is EditOp.Keep) {
                        if (ops[idx] is EditOp.Remove) remRun++ else addRun++
                        idx++
                    }
                    val paired = minOf(remRun, addRun)
                    modified += paired
                    removed += (remRun - paired)
                    added += (addRun - paired)
                }
            }
        }

        val headerOld = if (beforeContent == null) "/dev/null" else "a/$filePath"
        val headerNew = if (afterContent == null) "/dev/null" else "b/${newFilePath ?: filePath}"
        val unified = buildUnifiedText(headerOld, headerNew, ops, contextLines)

        return FileDiffSummary(
            filePath = filePath,
            newFilePath = newFilePath,
            operationType = operationType,
            addedLines = added,
            removedLines = removed,
            modifiedLines = modified,
            unifiedDiff = unified,
            beforePreview = beforeContent?.take(1200),
            afterPreview = afterContent?.take(1200),
            beforeHash = beforeContent?.let { sha256Hex(it) },
            afterHash = afterContent?.let { sha256Hex(it) }
        )
    }

    private fun splitLinesForDiff(text: String?): List<String> {
        if (text == null) return emptyList()
        if (text.isEmpty()) return emptyList()
        return text.replace("\r\n", "\n").split("\n")
    }

    private fun computeLineOps(oldLines: List<String>, newLines: List<String>): List<EditOp> {
        // Bound full DP matrix size to keep very large diffs fast; fall back cleanly on giant inputs
        val m = oldLines.size
        val n = newLines.size
        if (m.toLong() * n.toLong() > 1_200_000L) {
            val res = mutableListOf<EditOp>()
            var prefix = 0
            while (prefix < m && prefix < n && oldLines[prefix] == newLines[prefix]) {
                res.add(EditOp.Keep(oldLines[prefix]))
                prefix++
            }
            var suffix = 0
            while (m - 1 - suffix >= prefix && n - 1 - suffix >= prefix &&
                oldLines[m - 1 - suffix] == newLines[n - 1 - suffix]
            ) {
                suffix++
            }
            for (i in prefix until (m - suffix)) res.add(EditOp.Remove(oldLines[i]))
            for (j in prefix until (n - suffix)) res.add(EditOp.Add(newLines[j]))
            for (k in (m - suffix) until m) res.add(EditOp.Keep(oldLines[k]))
            return res
        }

        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) {
            for (j in n - 1 downTo 0) {
                dp[i][j] = if (oldLines[i] == newLines[j]) {
                    1 + dp[i + 1][j + 1]
                } else {
                    maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }

        val ops = mutableListOf<EditOp>()
        var i = 0
        var j = 0
        while (i < m && j < n) {
            if (oldLines[i] == newLines[j]) {
                ops.add(EditOp.Keep(oldLines[i]))
                i++
                j++
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                ops.add(EditOp.Remove(oldLines[i]))
                i++
            } else {
                ops.add(EditOp.Add(newLines[j]))
                j++
            }
        }
        while (i < m) ops.add(EditOp.Remove(oldLines[i++]))
        while (j < n) ops.add(EditOp.Add(newLines[j++]))
        return ops
    }

    private fun buildUnifiedText(
        headerOld: String,
        headerNew: String,
        ops: List<EditOp>,
        contextLines: Int
    ): String {
        if (ops.none { it !is EditOp.Keep }) {
            return "--- $headerOld\n+++ $headerNew\n(no line changes)"
        }
        val sb = StringBuilder()
        sb.appendLine("--- $headerOld")
        sb.appendLine("+++ $headerNew")

        // Annotate each op with old/new line numbers
        data class IndexedOp(val op: EditOp, val oldLine: Int, val newLine: Int)
        val indexed = ArrayList<IndexedOp>(ops.size)
        var oldLn = 1
        var newLn = 1
        for (op in ops) {
            indexed.add(IndexedOp(op, oldLn, newLn))
            when (op) {
                is EditOp.Keep -> {
                    oldLn++
                    newLn++
                }
                is EditOp.Remove -> oldLn++
                is EditOp.Add -> newLn++
            }
        }

        val changeIndices = indexed.indices.filter { indexed[it].op !is EditOp.Keep }
        // Merge nearby changes within 2 * contextLines
        val hunks = mutableListOf<IntRange>()
        for (idx in changeIndices) {
            val start = (idx - contextLines).coerceAtLeast(0)
            val end = (idx + contextLines).coerceAtMost(indexed.lastIndex)
            if (hunks.isEmpty()) {
                hunks.add(start..end)
            } else {
                val prev = hunks.last()
                if (start <= prev.last + 1) {
                    hunks[hunks.lastIndex] = prev.first..maxOf(prev.last, end)
                } else {
                    hunks.add(start..end)
                }
            }
        }

        for (hunk in hunks) {
            val slice = indexed.subList(hunk.first, hunk.last + 1)
            val startOld = slice.first().oldLine
            val startNew = slice.first().newLine
            val countOld = slice.count { it.op is EditOp.Keep || it.op is EditOp.Remove }
            val countNew = slice.count { it.op is EditOp.Keep || it.op is EditOp.Add }
            sb.appendLine("@@ -$startOld,$countOld +$startNew,$countNew @@")
            for (item in slice) {
                when (val op = item.op) {
                    is EditOp.Keep -> sb.appendLine(" ${op.line}")
                    is EditOp.Remove -> sb.appendLine("-${op.line}")
                    is EditOp.Add -> sb.appendLine("+${op.line}")
                }
            }
        }
        return sb.toString().trimEnd()
    }
}
