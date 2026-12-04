package com.atoncode.app.core.files

import com.atoncode.app.domain.model.FileNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

enum class GitFileStatus {
    MODIFIED,
    NEW
}

data class GitRepoSnapshot(
    val branch: String? = null,
    val fileStatuses: Map<String, GitFileStatus> = emptyMap(),
    val isGitRepo: Boolean = false
)

/**
 * Pure-Kotlin, read-only light Git inspector.
 * Reads `.git/HEAD` and `.git/index` (v2/v3) on local storage without spawning subprocesses.
 * Returns empty statuses gracefully if `.git` is absent or unreadable.
 */
object GitLightInspector {

    private const val MAX_INDEX_BYTES = 10 * 1024 * 1024
    private const val MAX_HASH_CHECK_BYTES = 2 * 1024 * 1024L

    private data class IndexEntry(
        val mtimeSeconds: Long,
        val fileSize: Long,
        val sha1Hex: String
    )

    suspend fun inspectLocalRepo(
        projectRoot: File?,
        knownFiles: List<FileNode>
    ): GitRepoSnapshot = withContext(Dispatchers.IO) {
        if (projectRoot == null || !projectRoot.exists() || !projectRoot.isDirectory) {
            return@withContext GitRepoSnapshot()
        }
        val gitDir = File(projectRoot, ".git")
        if (!gitDir.exists() || !gitDir.isDirectory) {
            return@withContext GitRepoSnapshot()
        }

        val branch = readHeadBranch(gitDir)
        val indexFile = File(gitDir, "index")
        if (!indexFile.exists() || !indexFile.isFile || indexFile.length() > MAX_INDEX_BYTES) {
            return@withContext GitRepoSnapshot(branch = branch, isGitRepo = true)
        }

        val indexEntries = runCatching { parseGitIndex(indexFile) }.getOrNull()
            ?: return@withContext GitRepoSnapshot(branch = branch, isGitRepo = true)

        val ignoreRules = readGitIgnoreMatchers(File(projectRoot, ".gitignore"))
        val statuses = HashMap<String, GitFileStatus>()

        val distinctFiles = knownFiles.asSequence()
            .filter { !it.isDirectory }
            .distinctBy { it.relativePath }
            .take(5000)

        for (node in distinctFiles) {
            val rel = node.relativePath.trim('/')
            if (rel.isEmpty() || rel.startsWith(".git/") || rel == ".git") continue
            if (ProjectTreeEngine.isHiddenOrIgnoredPath(rel) && rel !in indexEntries) continue

            val entry = indexEntries[rel]
            if (entry == null) {
                if (!isIgnoredByGitIgnore(rel, ignoreRules)) {
                    statuses[rel] = GitFileStatus.NEW
                }
            } else {
                val localFile = File(projectRoot, rel)
                if (!localFile.exists() || !localFile.isFile) continue
                val diskLen = localFile.length()
                if (diskLen != entry.fileSize) {
                    statuses[rel] = GitFileStatus.MODIFIED
                } else {
                    val mtimeSec = localFile.lastModified() / 1000L
                    if (mtimeSec != entry.mtimeSeconds && diskLen <= MAX_HASH_CHECK_BYTES) {
                        val blobSha1 = runCatching { computeGitBlobSha1Hex(localFile) }.getOrNull()
                        if (blobSha1 != null && !blobSha1.equals(entry.sha1Hex, ignoreCase = true)) {
                            statuses[rel] = GitFileStatus.MODIFIED
                        }
                    }
                }
            }
        }

        GitRepoSnapshot(
            branch = branch,
            fileStatuses = statuses,
            isGitRepo = true
        )
    }

    suspend fun readIndexBaseContent(
        projectRoot: File?,
        relativePath: String,
        maxBytes: Int = 512 * 1024
    ): String? = withContext(Dispatchers.IO) {
        if (projectRoot == null || !projectRoot.exists() || !projectRoot.isDirectory) return@withContext null
        val gitDir = File(projectRoot, ".git")
        val indexFile = File(gitDir, "index")
        if (!indexFile.exists() || !indexFile.isFile || indexFile.length() > MAX_INDEX_BYTES) return@withContext null
        val rel = relativePath.trim('/')
        if (rel.isEmpty()) return@withContext null
        val entries = runCatching { parseGitIndex(indexFile) }.getOrNull() ?: return@withContext null
        val entry = entries[rel] ?: return@withContext null
        if (entry.sha1Hex.length != 40 || entry.fileSize > maxBytes) return@withContext null
        val objFile = File(gitDir, "objects/${entry.sha1Hex.substring(0, 2)}/${entry.sha1Hex.substring(2)}")
        if (!objFile.exists() || !objFile.isFile || objFile.length() > maxBytes) return@withContext null
        runCatching {
            java.util.zip.InflaterInputStream(FileInputStream(objFile)).use { inflater ->
                val raw = inflater.readBytes()
                val nulIdx = raw.indexOf(0.toByte())
                if (nulIdx < 0) return@runCatching null
                val body = raw.copyOfRange(nulIdx + 1, raw.size)
                if (body.size > maxBytes) return@runCatching null
                val text = String(body, Charsets.UTF_8)
                if (text.contains("\r\n")) text.replace("\r\n", "\n") else text
            }
        }.getOrNull()
    }

    private fun readHeadBranch(gitDir: File): String? {
        val headFile = File(gitDir, "HEAD")
        if (!headFile.exists() || !headFile.isFile) return null
        val raw = runCatching { headFile.readText(Charsets.UTF_8).trim() }.getOrNull().orEmpty()
        if (raw.isEmpty()) return null
        return if (raw.startsWith("ref:", ignoreCase = true)) {
            val refPath = raw.removePrefix("ref:").trim()
            when {
                refPath.startsWith("refs/heads/") -> refPath.removePrefix("refs/heads/")
                refPath.startsWith("refs/tags/") -> refPath.removePrefix("refs/tags/")
                else -> refPath.substringAfterLast('/')
            }.ifBlank { null }
        } else {
            raw.take(7).ifBlank { null }
        }
    }

    private fun parseGitIndex(indexFile: File): Map<String, IndexEntry>? {
        val bytes = indexFile.readBytes()
        if (bytes.size < 12) return null
        if (bytes[0] != 'D'.code.toByte() ||
            bytes[1] != 'I'.code.toByte() ||
            bytes[2] != 'R'.code.toByte() ||
            bytes[3] != 'C'.code.toByte()
        ) {
            return null
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        buf.position(4)
        val version = buf.int
        if (version != 2 && version != 3) return null
        val numEntries = buf.int
        if (numEntries < 0 || numEntries > 50_000) return null

        val result = HashMap<String, IndexEntry>(numEntries.coerceAtMost(4096))
        var offset = 12
        for (i in 0 until numEntries) {
            if (offset + 62 > bytes.size) break
            val entryStart = offset
            // ctime (8B), mtime sec (4B) + mtime nsec (4B)
            val mtimeSec = buf.getInt(entryStart + 8).toLong() and 0xFFFFFFFFL
            val fileSize = buf.getInt(entryStart + 36).toLong() and 0xFFFFFFFFL

            val shaHex = buildString(40) {
                for (bIdx in 0 until 20) {
                    val v = bytes[entryStart + 40 + bIdx].toInt() and 0xFF
                    if (v < 16) append('0')
                    append(v.toString(16))
                }
            }

            val flags = buf.getShort(entryStart + 60).toInt() and 0xFFFF
            var nameStart = entryStart + 62
            if (version >= 3 && (flags and 0x4000) != 0) {
                nameStart += 2
            }
            if (nameStart >= bytes.size) break

            var nameEnd = nameStart
            while (nameEnd < bytes.size && bytes[nameEnd] != 0.toByte()) {
                nameEnd++
            }
            if (nameEnd >= bytes.size) break
            val path = String(bytes, nameStart, nameEnd - nameStart, Charsets.UTF_8)
            result[path] = IndexEntry(
                mtimeSeconds = mtimeSec,
                fileSize = fileSize,
                sha1Hex = shaHex
            )

            // Padded with NUL bytes to multiple of 8 bytes from entryStart
            val rawLen = (nameEnd - entryStart) + 1
            val paddedLen = (rawLen + 7) and 7.inv()
            offset = entryStart + maxOf(paddedLen, 64)
        }
        return result
    }

    private fun computeGitBlobSha1Hex(file: File): String {
        val len = file.length()
        val digest = MessageDigest.getInstance("SHA-1")
        val header = "blob $len\u0000".toByteArray(Charsets.UTF_8)
        digest.update(header)
        val buffer = ByteArray(8192)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { b -> "%02x".format(b.toInt() and 0xFF) }
    }

    private fun readGitIgnoreMatchers(gitignoreFile: File): List<String> {
        if (!gitignoreFile.exists() || !gitignoreFile.isFile || gitignoreFile.length() > 256 * 1024) {
            return emptyList()
        }
        return runCatching {
            gitignoreFile.readLines(Charsets.UTF_8)
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("!") }
        }.getOrDefault(emptyList())
    }

    private fun isIgnoredByGitIgnore(relPath: String, patterns: List<String>): Boolean {
        if (patterns.isEmpty()) return false
        val name = relPath.substringAfterLast('/')
        val segments = relPath.split('/')
        for (raw in patterns) {
            val clean = raw.removePrefix("/").trimEnd('/')
            if (clean.isEmpty()) continue
            if (raw.endsWith("/")) {
                if (segments.dropLast(1).any { it == clean }) return true
            } else if (clean.startsWith("*.")) {
                val suffix = clean.removePrefix("*")
                if (name.endsWith(suffix, ignoreCase = false)) return true
            } else if (!clean.contains('*')) {
                if (relPath == clean || name == clean || relPath.startsWith("$clean/")) return true
            }
        }
        return false
    }

    /**
     * Computes 0-based logical line change markers comparing [baseContent] against [currentContent].
     * Used for the thin gutter git/edit change indicator bar.
     */
    fun computeLineChangeMarkers(baseContent: String, currentContent: String): Map<Int, GitFileStatus> {
        if (baseContent == currentContent || currentContent.isEmpty()) return emptyMap()
        val baseLines = baseContent.split('\n')
        val curLines = currentContent.split('\n')
        if (baseLines.size > 4000 || curLines.size > 4000) return emptyMap()

        val out = HashMap<Int, GitFileStatus>()
        // Fast prefix / suffix trim + Myers-lite LCS window on changed region
        var prefix = 0
        val minLen = minOf(baseLines.size, curLines.size)
        while (prefix < minLen && baseLines[prefix] == curLines[prefix]) {
            prefix++
        }
        var baseEnd = baseLines.lastIndex
        var curEnd = curLines.lastIndex
        while (baseEnd >= prefix && curEnd >= prefix && baseLines[baseEnd] == curLines[curEnd]) {
            baseEnd--
            curEnd--
        }
        if (prefix > curEnd) return emptyMap()

        val baseSub = baseLines.subList(prefix, baseEnd + 1)
        val curSub = curLines.subList(prefix, curEnd + 1)

        if (baseSub.isEmpty()) {
            for (i in prefix..curEnd) out[i] = GitFileStatus.NEW
            return out
        }

        // Bounded DP for changed hunk
        if (baseSub.size * curSub.size <= 160_000) {
            val n = baseSub.size
            val m = curSub.size
            val dp = Array(n + 1) { IntArray(m + 1) }
            for (i in n - 1 downTo 0) {
                for (j in m - 1 downTo 0) {
                    dp[i][j] = if (baseSub[i] == curSub[j]) {
                        dp[i + 1][j + 1] + 1
                    } else {
                        maxOf(dp[i + 1][j], dp[i][j + 1])
                    }
                }
            }
            var i = 0
            var j = 0
            var deletedPending = 0
            while (i < n || j < m) {
                when {
                    i < n && j < m && baseSub[i] == curSub[j] -> {
                        deletedPending = 0
                        i++
                        j++
                    }
                    i < n && (j == m || dp[i + 1][j] >= dp[i][j + 1]) -> {
                        deletedPending++
                        i++
                    }
                    else -> {
                        out[prefix + j] = if (deletedPending > 0) {
                            deletedPending--
                            GitFileStatus.MODIFIED
                        } else {
                            GitFileStatus.NEW
                        }
                        j++
                    }
                }
            }
        } else {
            // Large hunk fallback: mark modified up to baseSub.size, new beyond
            for (j in curSub.indices) {
                out[prefix + j] = if (j < baseSub.size) GitFileStatus.MODIFIED else GitFileStatus.NEW
            }
        }
        return out
    }
}
