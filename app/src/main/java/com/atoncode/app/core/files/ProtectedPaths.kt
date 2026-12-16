package com.atoncode.app.core.files

import java.io.File

/**
 * STEP 5a — protected-path guard shared by every agent file tool and by `run_command`'s working
 * directory. It is a pure, side-effect-free helper (no Android APIs) so it can be unit-tested
 * on the JVM with [java.io.tmpdir] / TemporaryFolder.
 *
 * Protected areas (never touchable by the AI through tool arguments):
 *  - the app's own private data dir (its databases, shared prefs, files, cache)
 *  - the trash / backup area (`.aton_trash`)
 *  - stored API keys & credentials ([KEY_VAULT_PREFS_NAME], `shared_prefs`)
 *  - Android per-app private storage (`Android/data/...`, `Android/obb/...`)
 *
 * The active project path always wins: a candidate inside the linked project is allowed even if it
 * happens to sit under a protected root, because the user explicitly attached that project.
 */
class ProtectedPaths(
    val appDataDir: File? = null,
    val appFilesDir: File? = null,
    val appCacheDir: File? = null,
    val appExternalFilesDir: File? = null,
    val appExternalCacheDir: File? = null,
    val databasesDir: File? = null,
    val sharedPrefsDir: File? = null,
    val trashDir: File? = null
) {

    /** A blocked path plus the reason and an honest, user/AI-facing explanation. */
    data class Hit(
        val candidatePath: String,
        val canonicalPath: String,
        val reason: ProtectedReason,
        val message: String
    )

    enum class ProtectedReason(val label: String) {
        APP_PRIVATE_DATA("the app's private data directory"),
        APP_DATABASE("AtonCode's database"),
        KEY_STORAGE("AtonCode's stored API keys / credentials"),
        TRASH("the app's trash / undo backup area"),
        ANDROID_PRIVATE_STORAGE("Android's per-app private storage"),
        INVALID_URI("a content:// URI, which is not a filesystem path")
    }

    private val reasonRules: List<Pair<File, ProtectedReason>> = listOfNotNull(
        databasesDir?.let { it to ProtectedReason.APP_DATABASE },
        sharedPrefsDir?.let { it to ProtectedReason.KEY_STORAGE },
        trashDir?.let { it to ProtectedReason.TRASH }
    ).mapNotNull { (dir, reason) -> canonicalOrNull(dir)?.let { it to reason } }

    private val selfRoots: List<File> = listOfNotNull(
        appDataDir, appFilesDir, appCacheDir, appExternalFilesDir, appExternalCacheDir
    ).mapNotNull { canonicalOrNull(it) }

    /**
     * Returns the blocked [Hit] when [candidatePath] must not be touched, or `` when it is
     * acceptable (relative project path, arbitrary external path, or inside [activeProjectPath]).
     */
    fun check(candidatePath: String?, activeProjectPath: String? = null): Hit? {
        val raw = candidatePath?.trim().orEmpty()
        if (raw.isEmpty()) return null

        if (raw.contains("://")) {
            return Hit(
                candidatePath = raw,
                canonicalPath = raw,
                reason = ProtectedReason.INVALID_URI,
                message = buildMessage(raw, ProtectedReason.INVALID_URI)
            )
        }

        val asFile = File(raw)
        if (!asFile.isAbsolute) return null

        val canonical = canonicalOrNull(asFile) ?: return null

        canonicalOrNull(activeProjectPath?.let { File(it) })?.let { project ->
            if (isInsideOrEqual(canonical, project)) return null
        }

        reasonRules.firstOrNull { isInsideOrEqual(canonical, it.first) }?.let { (_, reason) ->
            return Hit(raw, canonical.path, reason, buildMessage(raw, reason))
        }

        if (selfRoots.any { isInsideOrEqual(canonical, it) }) {
            return Hit(raw, canonical.path, ProtectedReason.APP_PRIVATE_DATA, buildMessage(raw, ProtectedReason.APP_PRIVATE_DATA))
        }

        if (ANDROID_PRIVATE_REGEX.containsMatchIn(canonical.path.replace('\\', '/'))) {
            return Hit(
                raw,
                canonical.path,
                ProtectedReason.ANDROID_PRIVATE_STORAGE,
                buildMessage(raw, ProtectedReason.ANDROID_PRIVATE_STORAGE)
            )
        }

        return null
    }

    /** Convenience: the honest message when blocked, else ``. */
    fun denialMessageFor(candidatePath: String?, activeProjectPath: String? = null): String? =
        check(candidatePath, activeProjectPath)?.message

    private fun buildMessage(original: String, reason: ProtectedReason): String = when (reason) {
        ProtectedReason.INVALID_URI ->
            "Blocked '$original': a content:// URI is not a filesystem path. Use project-relative paths inside the active project."
        ProtectedReason.ANDROID_PRIVATE_STORAGE ->
            androidPrivateStorageMessage(original)
        else ->
            "Blocked '$original': this path is inside ${reason.label}, which AtonCode protects and the AI must never read, modify or delete. Do not retry with another path inside this protected area; choose a path inside the active project instead."
    }

    companion object {
        /** Shared-prefs file (minus `.xml`) that stores encrypted API keys / credentials. */
        const val KEY_VAULT_PREFS_NAME = "aton_secure_key_vault"

        private val ANDROID_PRIVATE_REGEX = Regex("(?i)/android/(data|obb)(/|$)")

        /** True when [path] points at Android's restricted per-app storage (Android/data or Android/obb). */
        fun isAndroidPrivateStoragePath(path: String?): Boolean {
            val normalized = path?.trim()?.replace('\\', '/') ?: return false
            if (normalized.isEmpty()) return false
            return ANDROID_PRIVATE_REGEX.containsMatchIn(normalized)
        }

        /**
         * Honest limit message shared by the runtime guard and the permission manager.
         * It states what is blocked, why, that another path will not help, and suggests SAF.
         */
        fun androidPrivateStorageMessage(original: String): String =
            "Blocked '$original': Android's per-app private folders (Android/data and Android/obb) are not accessible with normal file paths, even with All-files access, because Android 11+ blocks them at the OS level. " +
                "Do not retry with another path: the same block applies to every path under Android/data and Android/obb. " +
                "Ask the user to choose the folder with the app's folder picker (Storage Access Framework / SAF), which grants access through Android's permitted mechanism."

        private fun canonicalOrNull(file: File?): File? {
            if (file == null) return null
            return runCatching { file.canonicalFile }.getOrElse { runCatching { file.absoluteFile }.getOrNull() }
        }

        private fun isInsideOrEqual(candidate: File, root: File): Boolean {
            var cur: File? = candidate
            // Walk up parents so a `..`-free string compare is not defeated by name prefixes.
            while (cur != null) {
                if (cur.path == root.path) return true
                cur = cur.parentFile
            }
            return false
        }
    }
}
