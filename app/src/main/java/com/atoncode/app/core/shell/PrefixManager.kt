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
class PrefixManager(
    private val context: Context,
    private val assetOpener: (String) -> java.io.InputStream? = { name ->
        runCatching { context.assets.open(name) }.getOrNull()
    }
) {

    val packageName: String get() = context.packageName

    val layout: PrefixLayout
        get() = PrefixLayout(filesDir = context.filesDir, packageName = context.packageName)

    /** Where a staged bootstrap archive is copied out of the APK. */
    private val stageDir: File get() = File(context.cacheDir, "bootstrap")

    /** The ABI whose bootstrap is staged for this device, if any. */
    fun selectedAbi(): String? = BootstrapResolver.candidateAbis()
        .firstOrNull { BootstrapResolver.stagedArchive(it, stageDir) != null }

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
     * Extracts the bootstrap for this device and writes every config file the
     * setup needs.
     *
     * The archive comes from `assets/termux/`, copied to the cache first. Safe
     * to call again: existing content that already matches is left untouched,
     * and relocation is idempotent.
     */
    fun install(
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

        val archive = stagedBootstrap()
            ?: return InstallResult(
                success = false,
                message = "No bootstrap archive for ${Build.SUPPORTED_ABIS.joinToString(", ")}. " +
                    "Assets " + BootstrapResolver.candidateAbis()
                        .joinToString(", ") { BootstrapResolver.assetName(it) } + " are missing."
            )

        return install(archive, requiredFreeBytes)
    }

    /** Extracts an explicitly supplied `bootstrap-<arch>.zip`. */
    fun install(
        archive: File,
        requiredFreeBytes: Long = ShellSetupPlanner.DEFAULT_REQUIRED_FREE_BYTES
    ): InstallResult {
        // Refuse a bad archive before writing ~30 MB of gunk into app storage.
        val check = BootstrapAssetVerifier.verify(archive)
        if (!check.isUsable) {
            return InstallResult(
                success = false,
                message = check.error ?: "Bootstrap archive failed verification."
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
     * Returns the bootstrap archive for this device, copying it out of the APK
     * on first use and reusing the copy afterwards (~30 MB per launch is not
     * something a low-end phone should redo).
     */
    fun stagedBootstrap(): File? {
        for (abi in BootstrapResolver.candidateAbis()) {
            BootstrapResolver.stagedArchive(abi, stageDir)?.let { return it }
            BootstrapResolver.stageAsset(abi, stageDir, assetOpener)?.let { return it }
        }
        return null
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

    /** Bootstrap archive name this device would use, for diagnostics. */
    fun expectedBootstrapAsset(): String =
        BootstrapResolver.candidateAbis().joinToString(" | ") { BootstrapResolver.assetName(it) }

    /** Diagnostics for the settings screen. */
    fun statusLines(): List<String> = buildList {
        add("Prefix: ${layout.prefixDir.absolutePath}")
        add("Relocated to: $packageName")
        add("bash: ${if (layout.bash.isFile) "present" else "missing"}")
        add("apt-get: ${if (layout.aptGet.isFile) "present" else "missing"}")
        add("Missing: ${layout.missingComponents().ifEmpty { listOf("nothing") }.joinToString(", ")}")
        add("Bootstrap: ${stagedBootstrap()?.name ?: "not staged (" + expectedBootstrapAsset() + ")"}")
        stagedBootstrap()?.let { archive ->
            val check = BootstrapAssetVerifier.verify(archive)
            add(
                "Bootstrap verified: " + if (check.isUsable) {
                    "yes (${check.fileCount} files, ${check.fileSizeBytes / (1024 * 1024)} MB)"
                } else {
                    "no — ${check.error}"
                }
            )
        }
        add("Free space: ${availableBytes() / (1024 * 1024)} MB")
        add("Architecture: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
    }
}