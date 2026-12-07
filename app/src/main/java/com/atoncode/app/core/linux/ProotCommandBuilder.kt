package com.atoncode.app.core.linux

import java.io.File

/**
 * Where the Linux environment lives on disk, plus every path PRoot needs.
 *
 * Everything under [baseDir] is app-private storage. Nothing here is
 * executable by the kernel directly — PRoot's loader maps guest binaries out
 * of these files instead, which is what keeps the design working at
 * `targetSdk 36`.
 */
data class LinuxPaths(
    val baseDir: File,
    val rootfsDir: File,
    val tmpDir: File,
    val homeDir: File,
    val nativeLibDir: File
) {
    val prootBinary: File get() = File(nativeLibDir, "libproot.so")
    val prootLoader: File get() = File(nativeLibDir, "libproot-loader.so")
    val prootLoader32: File get() = File(nativeLibDir, "libproot-loader32.so")
    val tallocLib: File get() = File(nativeLibDir, "libtalloc.so")
    val shmemLib: File get() = File(nativeLibDir, "libandroid-shmem.so")
    val guestRoot: File get() = File(rootfsDir, "root")
    val guestTmp: File get() = File(rootfsDir, "tmp")

    fun guestPath(hostFile: File): String {
        val root = rootfsDir.absolutePath.trimEnd('/')
        val path = hostFile.absolutePath
        return if (path.startsWith("$root/")) "/" + path.removePrefix("$root/") else path
    }

    companion object {
        fun resolve(appFilesDir: File, nativeLibDir: File): LinuxPaths {
            val base = File(appFilesDir, "linux")
            return LinuxPaths(
                baseDir = base,
                rootfsDir = File(base, "rootfs"),
                tmpDir = File(base, "tmp"),
                homeDir = File(base, "home"),
                nativeLibDir = nativeLibDir
            )
        }
    }
}

/**
 * A bind mount handed to PRoot: a host directory made visible inside the guest.
 */
data class BindMount(val hostPath: String, val guestPath: String, val readOnly: Boolean = false)

/**
 * One fully-formed PRoot invocation.
 */
data class ProotInvocation(
    val argv: List<String>,
    val environment: Map<String, String>,
    val workingDir: File,
    val guestShell: String = "/bin/bash"
)

/**
 * Builds PRoot command lines.
 *
 * Design notes, each of which is load-bearing:
 *
 *  - `PROOT_LOADER` must point at the stub in `nativeLibraryDir`. PRoot maps
 *    guest binaries through that stub instead of calling `execve()`, which is
 *    the only reason this works on `targetSdk >= 29`.
 *  - `PROOT_TMP_DIR` must be writable or forked children die with
 *    "can't fork"; it defaults to `$TMPDIR`, which is not writable here.
 *  - `PROOT_NO_SECCOMP` must never be set — PRoot only tests for its presence,
 *    so even `"0"` disables the mode that rewrites Android-blocked
 *    `rename(2)` into `renameat` and `apt` breaks.
 *  - `--link2symlink` fakes `link(2)`, which Android refuses with `EPERM`
 *    inside app data; without it `dpkg` cannot create its backup files.
 *  - `--sysvipc` is required by apt's lockless download method.
 *  - `--kill-on-exit` stops an interrupted command leaving orphans on the phone.
 */
object ProotCommandBuilder {

    /** Guest PATH; Debian's default order, with /usr/local first for local installs. */
    private const val GUEST_PATH =
        "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"

    /**
     * Default interactive shell inside the guest. Debian slim ships bash, so
     * `-lc` gives login-shell PATH handling for `apt`/`pip` wrapper scripts.
     */
    const val DEFAULT_GUEST_SHELL = "/bin/bash"

    /**
     * Builds an invocation that runs [command] non-interactively.
     *
     * @param extraBinds project folders, the CA bundle, etc.
     * @param env guest environment overrides (already sanitised by the caller)
     */
    fun build(
        paths: LinuxPaths,
        command: String,
        binds: List<BindMount> = emptyList(),
        env: Map<String, String> = emptyMap(),
        guestWorkingDir: String = "/root",
        guestShell: String = DEFAULT_GUEST_SHELL
    ): ProotInvocation {
        val argv = mutableListOf<String>()

        argv += paths.prootBinary.absolutePath
        argv += "--rootfs=${paths.rootfsDir.absolutePath}"
        argv += "--link2symlink"
        argv += "--sysvipc"
        argv += "--kill-on-exit"
        // Fake uid/gid 0 inside the guest. This is what makes apt and dpkg
        // possible without root; it is an emulation, not a privilege escalation.
        argv += "-0"
        argv += "-w"
        argv += guestWorkingDir

        // Android's own /dev, /proc and /sys are exposed read-only-ish; guest
        // binaries genuinely need them (pts, random, self/*, cpuinfo).
        argv += "-b"
        argv += "/dev:/dev"
        argv += "-b"
        argv += "/proc:/proc"
        argv += "-b"
        argv += "/sys:/sys"

        // apt needs a writable /dev/shm; Android's is not shared with the guest.
        paths.guestTmp.mkdirs()
        File(paths.guestTmp, "shm").mkdirs()
        argv += "-b"
        argv += "${File(paths.guestTmp, "shm").absolutePath}:/dev/shm"

        binds.forEach { bind ->
            argv += "-b"
            argv += buildString {
                append(bind.hostPath)
                append(':')
                append(bind.guestPath)
                if (bind.readOnly) append("!")
            }
        }

        // `env -i` scrubs anything inherited from the app process (API keys,
        // tokens) and gives the guest a deterministic environment.
        argv += "/usr/bin/env"
        argv += "-i"
        val guestEnv = linkedMapOf(
            "HOME" to "/root",
            "PATH" to GUEST_PATH,
            "SHELL" to guestShell,
            "TERM" to "xterm-256color",
            "LANG" to "C.UTF-8",
            "LC_ALL" to "C.UTF-8",
            "PWD" to guestWorkingDir
        )
        guestEnv.putAll(env)
        guestEnv.forEach { (k, v) -> argv += "$k=$v" }

        argv += guestShell
        argv += "-lc"
        argv += command

        return ProotInvocation(
            argv = argv,
            environment = processEnvironment(paths),
            workingDir = paths.baseDir,
            guestShell = guestShell
        )
    }

    /**
     * Environment for the PRoot *process* (host side), not the guest.
     */
    fun processEnvironment(paths: LinuxPaths): Map<String, String> {
        paths.tmpDir.mkdirs()
        return buildMap {
            put("PROOT_LOADER", paths.prootLoader.absolutePath)
            if (paths.prootLoader32.exists()) {
                put("PROOT_LOADER_32", paths.prootLoader32.absolutePath)
            }
            put("PROOT_TMP_DIR", paths.tmpDir.absolutePath)
            // proot is dynamically linked against the libs staged in jniLibs.
            put("LD_LIBRARY_PATH", paths.nativeLibDir.absolutePath)
            put("HOME", paths.baseDir.absolutePath)
            put("TMPDIR", paths.tmpDir.absolutePath)
            // Deliberately NOT setting PROOT_NO_SECCOMP — see the class docs.
        }
    }

    /**
     * Checks that every binary PRoot needs actually made it into the APK.
     * Returns a human-readable reason when something is missing, so the UI can
     * say "PRoot engine missing" instead of failing with a bare EACCES.
     */
    fun missingRuntimeComponents(paths: LinuxPaths): List<String> = buildList {
        if (!paths.prootBinary.exists()) add("proot binary (libproot.so)")
        if (!paths.prootLoader.exists()) add("proot loader stub (libproot-loader.so)")
    }

    /**
     * A one-block explanation of what the runtime check actually looked at.
     *
     * The build log proves the libraries are staged and merged, so when the app
     * reports them missing the useful question is no longer "did the build
     * include them" but "where is the app looking, and what is there". Without
     * that, the only available report is a false-looking "rebuild the APK".
     */
    fun runtimeDiagnostics(paths: LinuxPaths): String = buildString {
        appendLine("nativeLibraryDir = ${paths.nativeLibDir.absolutePath}")
        appendLine("nativeLibraryDir exists = ${paths.nativeLibDir.isDirectory}")
        val listing = runCatching {
            paths.nativeLibDir.list()?.sorted().orEmpty()
        }.getOrDefault(emptyList())
        appendLine("entries = ${listing.size}")
        if (listing.isEmpty()) {
            appendLine("  (empty or unreadable)")
        } else {
            listing.take(40).forEach { name ->
                val f = File(paths.nativeLibDir, name)
                val size = runCatching { f.length() }.getOrDefault(-1L)
                appendLine("  $name  ${size}B  exec=${f.canExecute()}")
            }
            if (listing.size > 40) appendLine("  … ${listing.size - 40} more")
        }
        appendLine(
            "prootBinary  exists=${paths.prootBinary.exists()} " +
                "path=${paths.prootBinary.absolutePath}"
        )
        appendLine(
            "prootLoader  exists=${paths.prootLoader.exists()} " +
                "path=${paths.prootLoader.absolutePath}"
        )
        appendLine("hostAbis = ${android.os.Build.SUPPORTED_ABIS.joinToString()}")
        val rootfs = paths.rootfsDir
        appendLine("rootfs exists=${rootfs.isDirectory} path=${rootfs.absolutePath}")
        appendLine(
            "rootfs probes: bin=${File(rootfs, "bin").exists()} " +
                "lib=${File(rootfs, "lib").exists()} " +
                "bash=${File(rootfs, "bin/bash").exists()} " +
                "env=${File(rootfs, "usr/bin/env").exists()}"
        )
    }

    fun runtimeIsUsable(paths: LinuxPaths): Boolean = missingRuntimeComponents(paths).isEmpty()

    /**
     * Diagnostic command used by the setup screen: proves execution works
     * before a 30 MB rootfs is unpacked.
     */
    fun diagnosticCommand(paths: LinuxPaths): ProotInvocation =
        build(paths, "echo ATON_LINUX_OK && uname -a", guestWorkingDir = "/")
}
