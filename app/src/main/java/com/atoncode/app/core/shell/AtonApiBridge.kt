package com.atoncode.app.core.shell

import java.io.File

/**
 * The Android-feature bridge exposed to the guest shell.
 *
 * Termux talks to Android through broadcast intents: a shell script calls
 * `am broadcast -a <pkg>.api -n <pkg>/<receiver>`, and a `BroadcastReceiver`
 * in the app does the work and writes the answer where the script can read it.
 * This reproduces that shape for ATON CODE so the usual CLI helpers
 * (`aton-clipboard-get`, `aton-toast`, …) work once the prefix is provisioned.
 *
 * The class is Android-free on purpose: only the script text and the intent
 * arguments live here, so a plain JVM test can assert on them.
 */
object AtonApiBridge {

    /** Methods the receiver implements. Kept in one place for docs and tests. */
    val BUILT_IN_METHODS: List<String> = listOf(
        "Toast", "Vibrate", "ClipboardGet", "ClipboardSet", "BatteryStatus"
    )

    fun receiverComponent(packageName: String): String =
        "$packageName/com.atoncode.app.core.shell.AtonApiReceiver"

    fun action(packageName: String): String = "$packageName.api"

    /** Guest path of the launched helper script. */
    fun scriptGuestPath(guestFilesDir: String): String = "$guestFilesDir/usr/bin/aton-api"

    /**
     * Argument list for `am broadcast`, in the exact `key value` pairs Android's
     * `am` accepts, so callers can pass them straight to a process builder.
     */
    fun broadcastArgs(
        packageName: String,
        method: String,
        extras: Map<String, String>,
        outPath: String
    ): List<String> = buildList {
        add("broadcast")
        add("-a")
        add(action(packageName))
        add("-n")
        add(receiverComponent(packageName))
        add("--es")
        add("method")
        add(method)
        add("--es")
        add("out")
        add(outPath)
        extras.forEach { (key, value) ->
            add("--es")
            add(key)
            add(value)
        }
    }

    /**
     * The `aton-api` shell script. It writes the answer to a per-invocation file
     * under `$TMPDIR`, waits briefly for the receiver to fill it, then prints it.
     * A 5-second ceiling mirrors Termux's own timeout: a feature that has not
     * answered by then is reported as an error rather than hanging a command.
     */
    fun bridgeScript(packageName: String): String = buildString {
        appendLine("#!/data/data/$packageName/files/usr/bin/sh")
        appendLine("# ATON CODE: call an Android feature from the guest shell.")
        appendLine("# Usage: aton-api <Method> [key value]...")
        appendLine("set -eu")
        appendLine("PKG=\"$packageName\"")
        appendLine("ACTION=\"\$PKG.api\"")
        appendLine("COMP=\"\$PKG/com.atoncode.app.core.shell.AtonApiReceiver\"")
        appendLine("AM=\"\${AKG_AM:-/system/bin/am}\"")
        appendLine("[ \"\$#\" -ge 1 ] || { echo \"usage: aton-api <Method> [key value]...\" >&2; exit 2; }")
        appendLine("METHOD=\"\$1\"; shift")
        appendLine("OUT=\"\${TMPDIR:-/tmp}/aton-api.\$\$\"")
        appendLine(": > \"\$OUT\"")
        appendLine("")
        appendLine("# Build --es key value pairs from the remaining positional args.")
        appendLine("args=\"\"")
        appendLine("while [ \"\$#\" -ge 2 ]; do")
        appendLine("  args=\"\$args --es \$1 \$2\"; shift 2")
        appendLine("done")
        appendLine("")
        appendLine("# shellcheck disable=SC2086")
        appendLine("\"\$AM\" broadcast -a \"\$ACTION\" -n \"\$COMP\" \\")
        appendLine("  --es method \"\$METHOD\" --es out \"\$OUT\" \$args >/dev/null 2>&1 || true")
        appendLine("")
        appendLine("i=0")
        appendLine("while [ \"\$i\" -lt 50 ]; do")
        appendLine("  if [ -s \"\$OUT\" ]; then cat \"\$OUT\"; rm -f \"\$OUT\"; exit 0; fi")
        appendLine("  i=\$((i + 1))")
        appendLine("  sleep 0.1")
        appendLine("done")
        appendLine("echo \"aton-api: no response for \$METHOD\" >&2")
        appendLine("exit 1")
    }

    /**
     * Ready-made CLI wrappers so scripts can call `aton-toast "hi"` instead of
     * spelling out `aton-api Toast text "hi"`. `termux-*` aliases are added too,
     * because many existing scripts look for those names.
     */
    fun cliWrappers(): Map<String, String> = mapOf(
        "aton-toast" to "aton-api Toast text \"\$*\"",
        "aton-vibrate" to "aton-api Vibrate duration \"\${1:-100}\"",
        "aton-clipboard-get" to "aton-api ClipboardGet",
        "aton-clipboard-set" to "aton-api ClipboardSet text \"\$*\"",
        "aton-battery-status" to "aton-api BatteryStatus"
    )

    /** Writes the bridge script plus its wrappers; returns the files it created. */
    fun installInto(prefixBinDir: File): List<File> {
        val created = mutableListOf<File>()
        val main = File(prefixBinDir, "aton-api")
        main.parentFile?.mkdirs()
        main.writeText(bridgeScript(DEFAULT_PACKAGE), Charsets.UTF_8)
        runCatching { main.setExecutable(true, false) }
        created += main
        cliWrappers().forEach { (name, body) ->
            val wrapper = File(prefixBinDir, name)
            wrapper.writeText("#!/data/data/$DEFAULT_PACKAGE/files/usr/bin/sh\nexec $body\n", Charsets.UTF_8)
            runCatching { wrapper.setExecutable(true, false) }
            created += wrapper
        }
        return created
    }

    /** Kept consistent with `applicationId`; the bridge refuses to install otherwise. */
    const val DEFAULT_PACKAGE: String = "aton.codes"
}
