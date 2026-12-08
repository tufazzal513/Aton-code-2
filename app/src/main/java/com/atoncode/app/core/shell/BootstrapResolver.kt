package com.atoncode.app.core.shell

import android.os.Build
import java.io.File

/**
 * Finds the bootstrap archive that matches the device's ABI.
 *
 * The archive is staged into `assets/termux/` at build time by
 * `.github/workflows/fetch-termux-bootstrap.sh`, one file per ABI, and named
 * with Android's ABI spelling (`bootstrap-armeabi-v7a.zip.bin`) rather than
 * Termux's release spelling (`bootstrap-arm.zip`).
 *
 * Two things make this more than a lookup:
 *
 *  * assets are named `.zip.bin`, because AGP decompresses assets ending in
 *    `.zip` and would otherwise hand the extractor a directory;
 *  * the caller may also hand over a plain `.zip` (a downloaded bootstrap, or
 *    a test fixture), so the suffix is not assumed.
 *
 * Android 10+ refuses `execve()` on files inside the app's data directory, so
 * an asset stream is copied to `cacheDir` first and executed from there only
 * as far as reading it: the extraction itself is in-process (see
 * [PrefixProvisioner]), and nothing but `bash` is ever executed, from the
 * prefix, which is why the archive has to be staged as a real file.
 */
object BootstrapResolver {

    /** Termux's release spelling for an Android ABI name. */
    fun termuxArch(abi: String): String? = when {
        abi.startsWith("arm64") -> "aarch64"
        abi.startsWith("armeabi") -> "arm"
        abi == "x86_64" -> "x86_64"
        abi == "x86" -> "i686"
        else -> null
    }

    /** Asset file name for [abi], as staged by the CI script. */
    fun assetName(abi: String): String = "termux/bootstrap-$abi.zip.bin"

    /**
     * ABIs to try, best first.
     *
     * `SUPPORTED_ABIS` is ordered by preference, so a 64-bit device that also
     * runs 32-bit code picks its native ABI. The fallbacks matter on devices
     * whose primary ABI has no staged archive (for example a build that only
     * shipped `arm`), and the duplicate-free order keeps the choice stable.
     */
    fun candidateAbis(abis: Array<String> = Build.SUPPORTED_ABIS): List<String> =
        abis.mapNotNull { abi -> if (termuxArch(abi) != null) abi else null }.distinct()

    /**
     * Copies the staged asset for [abi] into [targetDir] and returns the file.
     *
     * Returns null when the asset is absent, so a build without the bootstrap
     * degrades to "no native prefix" instead of crashing.
     */
    fun stageAsset(
        abi: String,
        targetDir: File,
        assetOpener: (String) -> java.io.InputStream?
    ): File? {
        val stream = assetOpener(assetName(abi)) ?: return null
        targetDir.mkdirs()
        val target = File(targetDir, "bootstrap-$abi.zip")
        return runCatching {
            stream.use { input ->
                target.outputStream().buffered(BUFFER_SIZE).use { out ->
                    input.copyTo(out, BUFFER_SIZE)
                }
            }
            // A truncated copy would fail extraction with a confusing zip
            // error much later; the size check keeps the failure local.
            if (target.length() < MIN_BOOTSTRAP_BYTES) return null
            target
        }.getOrNull()
    }

    /**
     * Staged archive already on disk for [abi], if a previous run left one.
     * Avoids re-copying ~30 MB out of the APK on every launch.
     */
    fun stagedArchive(abi: String, targetDir: File): File? =
        File(targetDir, "bootstrap-$abi.zip").takeIf { it.isFile && it.length() >= MIN_BOOTSTRAP_BYTES }

    /** A real bootstrap is ~25-35 MB; anything smaller is an error page. */
    const val MIN_BOOTSTRAP_BYTES = 1_000_000L

    private const val BUFFER_SIZE = 64 * 1024
}
