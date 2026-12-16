package com.atoncode.app.core.files

import java.io.File

/**
 * STEP 5b — retention policy for the undo/trash area.
 *
 * Rules (user-approved):
 *  - entries older than [DEFAULT_MAX_AGE_MS] (7 days) are expired;
 *  - the trash is additionally capped at [DEFAULT_MAX_TOTAL_BYTES] (50 MB); when the cap is
 *    exceeded the **oldest entries are removed first**;
 *  - an entry larger than the whole cap is **never deleted silently** — it is reported to the
 *    caller so the UI can ask the user for a confirmation before a permanent delete.
 *
 * Pure and side-effect-free: it only classifies [File]s. Actual deletion stays in
 * [ProjectFileOpsEngine]. Unit-tested on the JVM.
 */
object TrashPolicy {

    /** 7 days. */
    const val DEFAULT_MAX_AGE_MS: Long = 7L * 24L * 60L * 60L * 1000L

    /** 50 MB. */
    const val DEFAULT_MAX_TOTAL_BYTES: Long = 50L * 1024L * 1024L

    data class Candidate(
        val entry: File,
        val sizeBytes: Long,
        val lastModifiedMs: Long
    )

    data class SweepPlan(
        /** Entries that are expired / over-cap and can be deleted without asking. */
        val deletable: List<File>,
        /** Entries bigger than the entire cap — a permanent delete needs explicit user confirmation. */
        val overSizeCapNeedingConfirmation: List<File>,
        val deletedBytes: Long,
        val keptBytes: Long
    )

    /**
     * @param entries trash-entry directories (each entry is one undo operation).
     * @param nowMs injectable clock for tests.
     */
    fun planSweep(
        entries: List<File>,
        nowMs: Long = System.currentTimeMillis(),
        maxAgeMs: Long = DEFAULT_MAX_AGE_MS,
        maxTotalBytes: Long = DEFAULT_MAX_TOTAL_BYTES
    ): SweepPlan {
        if (entries.isEmpty()) return SweepPlan(emptyList(), emptyList(), 0L, 0L)

        val candidates = entries.map { entry ->
            Candidate(
                entry = entry,
                sizeBytes = sizeOf(entry),
                lastModifiedMs = runCatching { entry.lastModified() }.getOrDefault(0L)
            )
        }

        val cutoff = nowMs - maxAgeMs
        val deletable = mutableListOf<File>()
        val oversized = mutableListOf<File>()
        var deletedBytes = 0L

        val expiredPaths = candidates
            .filter { it.lastModifiedMs in 1 until cutoff }
            .map { it.entry.absolutePath }
            .toMutableSet()
        candidates.filter { it.entry.absolutePath in expiredPaths }.forEach {
            deletable.add(it.entry)
            deletedBytes += it.sizeBytes
        }

        val survivors = candidates
            .filter { it.entry.absolutePath !in expiredPaths }
            .sortedBy { it.lastModifiedMs } // oldest first

        var keptBytes = survivors.sumOf { it.sizeBytes }
        for (candidate in survivors) {
            if (keptBytes <= maxTotalBytes) break
            if (candidate.sizeBytes > maxTotalBytes) {
                // Never remove an entry that alone exceeds the cap without asking the user.
                oversized.add(candidate.entry)
                continue
            }
            deletable.add(candidate.entry)
            deletedBytes += candidate.sizeBytes
            keptBytes -= candidate.sizeBytes
        }

        return SweepPlan(
            deletable = deletable,
            overSizeCapNeedingConfirmation = oversized,
            deletedBytes = deletedBytes,
            keptBytes = keptBytes
        )
    }

    /** Recursive byte size of a file or directory (0 on any error). */
    fun sizeOf(file: File): Long = runCatching {
        when {
            !file.exists() -> 0L
            file.isFile -> file.length()
            else -> file.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
        }
    }.getOrDefault(0L)
}
