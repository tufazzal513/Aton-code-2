package com.atoncode.app.core.shell

import android.content.Context
import android.os.Build
import android.os.StatFs
import java.io.File

/**
 * Installs and inspects the native Termux prefix inside the app's data directory.
 *
 * The prefix is deliberately the same shape Termux uses:
 *
 * ```
 * /data/data/aton.codes/files/usr/bin/bash
 * /data/data/aton.codes/files/usr/etc/apt/apt.conf.d/99aton
 * ```
 *
 * Because `aton.codes` and `com.termux` are both ten characters, the extracted
 * files are byte-for-byte rewritable (see [TermuxRelocation]) and the prefix
 * needs no rebuild of Termux's own artifacts.
 *
 * Nothing here needs a running shell: extraction and relocation are done
 * in-process, so a half-installed prefix can simply be re-run. Only the last
 * steps (`apt-get update`, `dpkg-divert`) need a shell, and they are described
 * by [ShellSetupPlanner] rather than executed here.
 */
class PrefixManager(private val context: Context) {

    val packageName: String get() = context.packageName

    val layout: PrefixLayout
        get() = PrefixLayout(filesDir = context.filesDir, packageName = context.packageName)

    /** True when `bin/bash` and `etc/apt` are both present. */
    fun isInstalled(): Boolean = layout.isUsable()

    /** True when no `com.termux` remains in the entry-point binaries. */
    fun isRelocated(): Boolean = layout.isRelocated()

    /**
     * Bytes free on the app's data volume.
     *
     * `filesDir` is used rather than external storage: adoptable SD cards are
     * an order of magnitude slower, and dpkg's many small writes make that
     * difference painful on a low-end phone.
     */
    fun availableBytes(): Long = runCatching {
        val stat = StatFs(context.filesDir.absolutePath)
        stat.availableBlocksLong * stat.blockSizeLong
    }.getOrDefault(0L)

    data class InstallResult(
        val success: Boolean,
        val message: String,
        val provision: PrefixProvisioner.Result? = null,
        val setup: SetupPlan? = null
    )

    /**
     * Extracts [archive] (a `bootstrap-<arch>.zip`) and writes every config file
     * the setup needs. Safe to call again: existing content that already matches
     * is left untouched, and relocation is idempotent.
     */
    fun install(
        archive: File,
        requiredFreeBytes: Long = ShellSetupPlanner.DEFAULT_REQUIRED_FREE_BYTES
    ): InstallResult {
        val free = availableBytes()
        if (free in 1 until requiredFreeBytes) {
            return InstallResult(
                success = false,
                message = "Not enough free space: ${free / (1024 * 1024)} MB available, " +
                    "${requiredFreeBytes / (1024 * 1024)} MB required."
            )
        }

        val provision = PrefixProvisioner.extractBootstrap(
            archive = archive,
            layout = layout,
            relocate = true
        )
        if (!provision.isSuccess) {
            return InstallResult(
                success = false,
                message = provision.error ?: "Prefix extraction failed.",
                provision = provision
            )
        }

        writeConfigs()
        return InstallResult(
            success = layout.isUsable(),
            message = if (layout.isUsable()) {
                "Prefix installed at ${layout.prefixDir.absolutePath}"
            } else {
                "Prefix extracted but incomplete: missing ${layout.missingComponents().joinToString(", ")}"
            },
            provision = provision,
            setup = ShellSetupPlanner.plan(
                packageName = packageName,
                guestFilesDir = guestFilesDir,
                stashDir = File(layout.tmpDir, "deb-stash"),
                requiredFreeBytes = requiredFreeBytes
            )
        )
    }

    /**
     * Writes apt tuning, the package source, the relocating `dpkg` wrapper and
     * the Android API bridge. Each write is skipped when the content already
     * matches, so an upgrade does not churn the prefix.
     */
    fun writeConfigs() {
        val aptConfDir = File(layout.etcDir, "apt/apt.conf.d").apply { mkdirs() }
        TermuxRelocation.writeIfChanged(File(aptConfDir, "99aton"), ShellSetupPlanner.aptConf())
        TermuxRelocation.writeIfChanged(layout.sourcesList, ShellSetupPlanner.sourcesList())

        val libexec = File(layout.prefixDir, "libexec/aton").apply { mkdirs() }
        val helper = File(libexec, "relocate-debs")
        TermuxRelocation.writeIfChanged(helper, ShellSetupPlanner.relocateDebsScript(
            guestFilesDir = guestFilesDir,
            stashGuestPath = "$guestFilesDir/usr/tmp/deb-stash"
        ))
        runCatching { helper.setExecutable(true, false) }

        // The wrapper must end up *as* `bin/dpkg` (after diverting the original
        // to `dpkg.distrib`), which is what the setup step's `mv` expects.
        val wrapper = File(layout.binDir, "dpkg.aton").apply { parentFile?.mkdirs() }
        TermuxRelocation.writeIfChanged(wrapper, ShellSetupPlanner.dpkgWrapperScript(guestFilesDir))
        runCatching { wrapper.setExecutable(true, false) }

        AtonApiBridge.installInto(layout.binDir)

        // $HOME must exist before bash starts, or the first prompt fails.
        layout.homeDir.mkdirs()
        layout.tmpDir.mkdirs()
    }

    /**
     * Guest-visible path of `filesDir`. Android's `/data/user/0/<pkg>` and
     * `/data/data/<pkg>` are the same directory; scripts and apt metadata
     * expect the `/data/data` spelling, which is what the relocated Termux
     * binaries contain.
     */
    val guestFilesDir: String get() = "/data/data/$packageName/files"

    /** Diagnostics for the settings screen. */
    fun statusLines(): List<String> = buildList {
        add("Prefix: ${layout.prefixDir.absolutePath}")
        add("Relocated to: $packageName")
        add("bash: ${if (layout.bash.isFile) "present" else "missing"}")
        add("apt-get: ${if (layout.aptGet.isFile) "present" else "missing"}")
        add("Missing: ${layout.missingComponents().ifEmpty { listOf("nothing") }.joinToString(", ")}")
        add("Free space: ${availableBytes() / (1024 * 1024)} MB")
        add("Architecture: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
    }
}
