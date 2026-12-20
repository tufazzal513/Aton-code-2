package com.atoncode.app.core.command

import java.io.File
import java.util.concurrent.TimeUnit

/** Honest outcome of one best-effort process-tree stop. */
data class ProcessStopOutcome(
    /** True when the root process was observed to have exited after the stop request. */
    val stopped: Boolean,
    /** What actually happened, for the result card and the model. */
    val detail: String
)

/**
 * STEP 6b — stops one running command process and its descendants.
 *
 * Order: descendants first (deepest last in `/proc` order reversed), then the
 * root, then `destroyForcibly()` as a backstop, then a bounded wait. Every step
 * is best-effort and never throws; the return value says honestly whether the
 * root process really exited, so a survivor is reported instead of hidden.
 */
fun destroyProcessTree(process: Process): ProcessStopOutcome {
    val rootPid = extractUnixPid(process)
    if (rootPid != null && rootPid > 0) {
        val descendants = collectDescendantPids(rootPid)
        descendants.asReversed().forEach { pid ->
            killPidForce(pid)
        }
        killPidForce(rootPid)
    }
    runCatching { process.destroyForcibly() }
    val exited = runCatching { process.waitFor(250, TimeUnit.MILLISECONDS) }.getOrDefault(false)
    val stillAlive = runCatching { process.isAlive }.getOrDefault(!exited)
    return if (exited && !stillAlive) {
        if (rootPid != null && rootPid > 0) {
            ProcessStopOutcome(true, "Process tree terminated (descendants first, then the root).")
        } else {
            ProcessStopOutcome(true, "Process terminated after termination was requested.")
        }
    } else {
        ProcessStopOutcome(
            false,
            "The process was still running 250 ms after termination was requested; it may still be running."
        )
    }
}

/**
 * Reads the `pid` and `ppid` fields out of one `/proc/<pid>/stat` line.
 * The process name in parentheses may contain spaces or parentheses, so the
 * parser starts after the LAST `)`. Returns null for unreadable/malformed lines.
 */
fun parseProcStatParentPid(statContent: String): Pair<Int, Int>? {
    val closeParen = statContent.lastIndexOf(')')
    if (closeParen <= 0) return null
    val pid = statContent.substringBefore(' ').toIntOrNull() ?: return null
    val afterComm = statContent.substring(closeParen + 1).trim()
    val tokens = afterComm.split(Regex("""\s+"""))
    // tokens[0] = state, tokens[1] = ppid
    val ppid = tokens.getOrNull(1)?.toIntOrNull() ?: return null
    return pid to ppid
}

/**
 * Returns every descendant pid of [rootPid], breadth-first from the root
 * (so reversing the list kills the deepest processes first). Empty when `/proc`
 * is unavailable or unreadable; never throws.
 */
internal fun collectDescendantPids(rootPid: Int): List<Int> {
    val procDir = File("/proc")
    if (!procDir.exists() || !procDir.isDirectory) return emptyList()
    val childrenByParent = HashMap<Int, MutableList<Int>>()
    val entries = procDir.listFiles() ?: return emptyList()
    for (entry in entries) {
        val pid = entry.name.toIntOrNull() ?: continue
        if (!entry.isDirectory) continue
        val statFile = File(entry, "stat")
        val content = runCatching { if (statFile.canRead()) statFile.readText() else null }.getOrNull() ?: continue
        val parsed = parseProcStatParentPid(content) ?: continue
        childrenByParent.getOrPut(parsed.second) { mutableListOf() }.add(parsed.first)
    }
    val ordered = mutableListOf<Int>()
    val visited = hashSetOf(rootPid)
    val queue = ArrayDeque<Int>()
    queue.add(rootPid)
    while (queue.isNotEmpty()) {
        val current = queue.removeFirst()
        val children = childrenByParent[current].orEmpty()
        for (child in children) {
            if (visited.add(child)) {
                ordered.add(child)
                queue.add(child)
            }
        }
    }
    return ordered
}

/**
 * Reads the Unix pid of a [Process]. Prefers the public `pid()` accessor and
 * falls back to the `pid` field used by `java.lang.ProcessImpl`. Returns null
 * when neither is reachable (then only `destroyForcibly()` is used).
 */
private fun extractUnixPid(process: Process): Int? {
    val viaMethod = runCatching {
        val method = process.javaClass.getMethod("pid")
        (method.invoke(process) as? Number)?.toInt()
    }.getOrNull()
    if (viaMethod != null) return viaMethod
    return runCatching {
        var cls: Class<*>? = process.javaClass
        while (cls != null) {
            val field = runCatching { cls.getDeclaredField("pid") }.getOrNull()
            if (field != null) {
                field.isAccessible = true
                val v = field.get(process)
                return@runCatching when (v) {
                    is Number -> v.toInt()
                    else -> null
                }
            }
            cls = cls.superclass
        }
        null
    }.getOrNull()
}

/**
 * Best-effort SIGKILL of one pid. Uses Android's `Process.sendSignal` when
 * available, otherwise `kill -9` (`/system/bin/kill` on Android). Failures are
 * silent here; the parent result reports whether the root process really exited.
 */
private fun killPidForce(pid: Int) {
    val sentViaAndroid = runCatching {
        val processClass = Class.forName("android.os.Process")
        val sendSignal = processClass.getMethod("sendSignal", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        sendSignal.invoke(null, pid, 9)
        true
    }.getOrDefault(false)
    if (!sentViaAndroid) {
        runCatching {
            val killBin = if (File("/system/bin/kill").exists()) "/system/bin/kill" else "kill"
            ProcessBuilder(killBin, "-9", pid.toString()).start().waitFor(200, TimeUnit.MILLISECONDS)
        }
    }
}
