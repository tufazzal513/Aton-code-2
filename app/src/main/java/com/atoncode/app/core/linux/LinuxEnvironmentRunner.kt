package com.atoncode.app.core.linux

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

data class LinuxExecResult(
    val exitCode: Int?,
    val stdout: String,
    val stderr: String,
    val durationMs: Long,
    val timedOut: Boolean = false
) {
    val isSuccess: Boolean get() = exitCode == 0 && !timedOut
    fun firstLine(): String = stdout.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
}

/**
 * Runs things inside the guest.
 *
 * This is deliberately a thin, low-level layer: [ProotTerminalBackend] wraps it
 * in the app's `TerminalBackend` contract for the terminal UI and the agent,
 * while setup/verification uses it directly.
 */
class LinuxEnvironmentRunner(private val paths: LinuxPaths) {

    /**
     * Runs [command] in the guest and collects its output.
     * Used for short, non-interactive commands (setup, probes, diagnostics).
     */
    suspend fun run(
        command: String,
        binds: List<BindMount> = emptyList(),
        env: Map<String, String> = emptyMap(),
        guestWorkingDir: String = "/root",
        timeoutMs: Long = 60_000L
    ): LinuxExecResult = withContext(Dispatchers.IO) {
        val invocation = ProotCommandBuilder.build(
            paths = paths,
            command = command,
            binds = binds,
            env = env,
            guestWorkingDir = guestWorkingDir
        )
        runInvocation(invocation, timeoutMs)
    }

    suspend fun runInvocation(invocation: ProotInvocation, timeoutMs: Long): LinuxExecResult =
        withContext(Dispatchers.IO) {
            val startedAt = System.currentTimeMillis()
            val process = try {
                ProcessBuilder(invocation.argv)
                    .directory(invocation.workingDir)
                    .redirectErrorStream(false)
                    .apply {
                        environment().clear()
                        environment().putAll(invocation.environment)
                    }
                    .start()
            } catch (t: Throwable) {
                return@withContext LinuxExecResult(
                    exitCode = null,
                    stdout = "",
                    stderr = "Failed to launch PRoot: ${t.message ?: t::class.java.simpleName}",
                    durationMs = System.currentTimeMillis() - startedAt
                )
            }

            val stdoutText = StringBuilder()
            val stderrText = StringBuilder()
            try {
                coroutineScope {
                    val outJob = async(Dispatchers.IO) {
                        process.inputStream.bufferedReader().useLines { lines ->
                            lines.forEach {
                                if (stdoutText.length < MAX_CAPTURE_CHARS) stdoutText.appendLine(it)
                            }
                        }
                    }
                    val errJob = async(Dispatchers.IO) {
                        process.errorStream.bufferedReader().useLines { lines ->
                            lines.forEach {
                                if (stderrText.length < MAX_CAPTURE_CHARS) stderrText.appendLine(it)
                            }
                        }
                    }

                    val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
                    if (!finished) {
                        process.destroy()
                        process.waitFor(500, TimeUnit.MILLISECONDS)
                        if (process.isAlive) process.destroyForcibly()
                    }
                    runCatching { outJob.await() }
                    runCatching { errJob.await() }

                    LinuxExecResult(
                        exitCode = if (finished) process.exitValue() else null,
                        stdout = stdoutText.toString(),
                        stderr = stderrText.toString(),
                        durationMs = System.currentTimeMillis() - startedAt,
                        timedOut = !finished
                    )
                }
            } catch (t: Throwable) {
                runCatching { process.destroyForcibly() }
                LinuxExecResult(
                    exitCode = null,
                    stdout = stdoutText.toString(),
                    stderr = t.message ?: "unexpected failure",
                    durationMs = System.currentTimeMillis() - startedAt
                )
            }
        }

    /** True when PRoot is present and the guest can actually run a binary. */
    suspend fun verifyRuntime(): LinuxExecResult =
        run("echo ATON_LINUX_OK", guestWorkingDir = "/", timeoutMs = 30_000L)

    private companion object {
        const val MAX_CAPTURE_CHARS = 160 * 1024
    }
}

/**
 * One-time guest configuration that a bare Debian image does not ship.
 *
 * Each item here exists because something breaks without it:
 *  - no CA bundle      -> `apt` fails with "Certificate verification failed"
 *  - no `/etc/resolv.conf` (or IPv6 resolvers first) -> "Temporary failure
 *    resolving" for every network operation
 *  - missing supplementary groups -> uid/gid lookups misbehave under `-0`
 */
object LinuxBootstrap {

    /**
     * Writes the guest's network and trust configuration.
     * Idempotent: safe to call on every launch.
     */
    fun prepareGuest(paths: LinuxPaths, caBundleText: String?) {
        writeResolvConf(paths)
        writeGroupEntries(paths)
        writeCaBundle(paths, caBundleText)
        prepareDirectories(paths)
    }

    private fun prepareDirectories(paths: LinuxPaths) {
        listOf(
            paths.guestRoot,
            File(paths.rootfsDir, "root"),
            File(paths.rootfsDir, "tmp"),
            File(paths.rootfsDir, "dev/shm"),
            File(paths.rootfsDir, "var/lib/dpkg/info"),
            File(paths.rootfsDir, "etc"),
            paths.tmpDir,
            paths.homeDir
        ).forEach { runCatching { it.mkdirs() } }
        runCatching { paths.guestTmp.setExecutable(true, false) }
    }

    /**
     * Only IPv4 nameservers are written, with public fallbacks appended.
     * Android reports an IPv6 resolver first on some devices and it is not
     * reachable from the guest, which makes every lookup fail.
     */
    private fun writeResolvConf(paths: LinuxPaths) {
        val servers = mutableListOf<String>()
        runCatching {
            File("/etc/resolv.conf").takeIf { it.isFile }?.readLines()?.forEach { line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("nameserver")) {
                    val address = trimmed.removePrefix("nameserver").trim()
                    // Skip link-local and IPv6 forms; keep dotted IPv4 only.
                    if (address.count { it == '.' } == 3 && ':' !in address) {
                        servers += address
                    }
                }
            }
        }
        servers += listOf("1.1.1.1", "8.8.8.8")
        val content = servers.distinct().joinToString("\n") { "nameserver $it" } + "\n"
        val target = File(paths.rootfsDir, "etc/resolv.conf")
        runCatching {
            target.parentFile?.mkdirs()
            // resolv.conf is often a dangling symlink to /run/... in the image;
            // File.exists() is false for dangling symlinks, so deleteIfExists
            // avoids opening the symlink target on writeText.
            java.nio.file.Files.deleteIfExists(target.toPath())
            target.writeText(content)
        }
    }

    /**
     * Debian's /etc/group must keep `name:password:gid:members`. Omitting the
     * password field shifts the GID into the wrong column and lookups fail.
     */
    private fun writeGroupEntries(paths: LinuxPaths) {
        val hostGroups = runCatching {
            File("/proc/self/status").readLines()
                .firstOrNull { it.startsWith("Groups:") }
                ?.removePrefix("Groups:")
                ?.trim()
                ?.split(' ')
                ?.mapNotNull { it.trim().toIntOrNull(16) }
                .orEmpty()
        }.getOrDefault(emptyList())

        val base = """
            root:x:0:
            daemon:x:1:
            bin:x:2:
            sys:x:3:
            adm:x:4:
            tty:x:5:
            disk:x:6:
            users:x:100:
            nogroup:x:65534:
        """.trimIndent()

        val extra = hostGroups
            .filter { it > 1000 && it < 200000 }
            .distinct()
            .take(8)
            .mapIndexed { index, gid -> "aton_host_$index:x:$gid:" }
            .joinToString("\n")

        val target = File(paths.rootfsDir, "etc/group")
        runCatching { target.parentFile?.mkdirs() }
        if (!target.exists() || target.length() == 0L) {
            runCatching { target.writeText(base + if (extra.isNotBlank()) "\n$extra\n" else "\n") }
        }
    }

    /**
     * A bare Debian image has the archive keyring but no CA bundle, so https
     * fails before `apt` can install `ca-certificates` — which is itself
     * circular because it needs TLS. The bundle is shipped in assets instead.
     */
    private fun writeCaBundle(paths: LinuxPaths, caBundleText: String?) {
        if (caBundleText.isNullOrBlank()) return
        runCatching {
            val dir = File(paths.rootfsDir, "usr/local/share/ca-certificates")
            dir.mkdirs()
            val target = File(dir, "aton-bundle.crt")
            if (!target.exists() || target.length().toInt() != caBundleText.length) {
                target.writeText(caBundleText)
            }
        }
    }

    /** Environment every guest command gets so TLS works for every major tool. */
    fun tlsEnvironment(paths: LinuxPaths): Map<String, String> {
        val bundle = File(paths.rootfsDir, "usr/local/share/ca-certificates/aton-bundle.crt")
        if (!bundle.exists()) return emptyMap()
        val guestPath = "/usr/local/share/ca-certificates/aton-bundle.crt"
        // The tools disagree about which variable to read, so set them all.
        return mapOf(
            "SSL_CERT_FILE" to guestPath,
            "CURL_CA_BUNDLE" to guestPath,
            "REQUESTS_CA_BUNDLE" to guestPath,
            "NODE_EXTRA_CA_CERTS" to guestPath,
            "GIT_SSL_CAINFO" to guestPath
        )
    }
}
