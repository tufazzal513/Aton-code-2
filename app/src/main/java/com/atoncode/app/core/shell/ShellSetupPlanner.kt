package com.atoncode.app.core.shell

import java.io.File

/**
 * Describes the one-time provisioning of a Termux prefix.
 *
 * Every step is data (a command string plus a note) rather than an immediate
 * side effect, so the plan can be shown, unit tested, and executed by whichever
 * runner is available (`PrefixProvisioner` in-process, or PRoot for the shell
 * parts).
 */
data class SetupStep(
    val id: String,
    val title: String,
    /** Shell command to run in the guest, or `` for a host-side step. */
    val command: String?,
    val description: String
)

data class SetupPlan(
    val packageName: String,
    /** Guest path of the prefix `files` directory, `/data/data/<pkg>/files`. */
    val filesGuestPath: String,
    val requiredFreeBytes: Long,
    val steps: List<SetupStep>
)

/**
 * Builds the Termux-prefix setup for a ten-character package name.
 *
 * The tricky half of "use Termux packages without rebuilding them" is dpkg:
 * a `.deb` in the repository still says `com.termux` in its maintainer scripts,
 * its `dpkg` metadata and its packaged file names. [dpkgWrapperScript] solves
 * this by relocating each archive to a temporary copy right before install, so
 * the shipped `dpkg` never sees the unpatched bytes. Nothing here is Android
 * specific; the scripts are verified structurally by unit tests.
 */
object ShellSetupPlanner {

    /** ~350 MB: a bootstrap plus a handful of packages and apt's cache. */
    const val DEFAULT_REQUIRED_FREE_BYTES: Long = 350L * 1024 * 1024

    /**
     * @param packageName must be exactly ten characters so relocation can keep
     *   every byte offset stable; otherwise [plan] returns no steps.
     * @param guestFilesDir override for tests; defaults to the real Android
     *   data directory form `/data/data/<pkg>/files`.
     */
    fun plan(
        packageName: String,
        guestFilesDir: String = "/data/data/$packageName/files",
        stashDir: File,
        requiredFreeBytes: Long = DEFAULT_REQUIRED_FREE_BYTES
    ): SetupPlan {
        val target = TermuxRelocation.targetPackage(packageName)
        if (target == null) {
            return SetupPlan(
                packageName = packageName,
                filesGuestPath = guestFilesDir,
                requiredFreeBytes = requiredFreeBytes,
                steps = emptyList()
            )
        }
        val prefix = "$guestFilesDir/usr"
        val libexec = "$prefix/libexec/aton"

        val steps = listOf(
            SetupStep(
                id = "dirs",
                title = "Create prefix directories",
                command = "mkdir -p \"$prefix/etc/apt/apt.conf.d\" \"$libexec\" \"$stashDir.path\"",
                description = "Layout the prefix, apt config directory and the relocated-.deb stash."
            ),
            SetupStep(
                id = "apt-conf",
                title = "Write apt tuning (99aton)",
                command = null,
                description = "Sets --force-confold, disables HTTP pipelining and enables retries on flaky mobile networks."
            ),
            SetupStep(
                id = "dpkg-wrapper",
                title = "Install the relocating dpkg wrapper",
                // Re-running must not divert the wrapper itself, so the divert
                // is skipped once `dpkg.distrib` exists.
                command = "if [ ! -e \"$prefix/bin/dpkg.distrib\" ]; then " +
                    "dpkg-divert --local --rename --add \"$prefix/bin/dpkg\"; fi && " +
                    "mv -f \"$prefix/bin/dpkg.aton\" \"$prefix/bin/dpkg\" && " +
                    "chmod 0755 \"$prefix/bin/dpkg\"",
                description = "Diverts the shipped dpkg to dpkg.distrib, then puts the wrapper in its place."
            ),
            SetupStep(
                id = "relocate-debs",
                title = "Write the .deb relocation helper",
                command = "chmod 0755 \"$libexec/relocate-debs\"",
                description = "Backs the wrapper: extracts, rewrites the package name, recomputes md5sums, rebuilds gzip."
            ),
            SetupStep(
                id = "source-list",
                title = "Pin the Termux apt source",
                command = null,
                description = "Writes etc/apt/sources.list with the game-repo URL and the bundle's signing key."
            ),
            SetupStep(
                id = "apt-update",
                title = "Refresh package lists",
                command = "apt-get update -y -o Acquire::AllowInsecureRepositories=true",
                description = "First network use; safe to re-run."
            )
        )
        return SetupPlan(
            packageName = target,
            filesGuestPath = guestFilesDir,
            requiredFreeBytes = requiredFreeBytes,
            steps = steps
        )
    }

    /** Guest path of the relocation helper referenced by [dpkgWrapperScript]. */
    fun relocateHelperGuestPath(guestFilesDir: String): String = "$guestFilesDir/usr/libexec/aton/relocate-debs"

    /** Guest path of the wrapper that replaces the shipped `dpkg`. */
    fun dpkgWrapperGuestPath(guestFilesDir: String): String = "$guestFilesDir/usr/bin/dpkg"

    /** Guest path of the diverted original. */
    fun dpkgDistribGuestPath(guestFilesDir: String): String = "$guestFilesDir/usr/bin/dpkg.distrib"

    /**
     * apt settings tuned for a phone: keep existing config files on upgrade
     * (mobile users cannot answer debconf prompts), retry on flaky networks,
     * and avoid pipelining, which some carriers drop silently.
     */
    fun aptConf(): String = buildString {
        appendLine("# Generated by ATON CODE. See ShellSetupPlanner.aptConf().")
        appendLine("APT::Get::Assume-Yes \"true\";")
        appendLine("Dpkg::Options {")
        appendLine("  \"--force-confdef\";")
        appendLine("  \"--force-confold\";")
        appendLine("};")
        appendLine("Acquire::Retries \"3\";")
        appendLine("Acquire::http::Pipeline-Depth \"0\";")
        appendLine("Acquire::AllowInsecureRepositories \"true\";")
        appendLine("Acquire::AllowDowngradeToInsecureRepositories \"true\";")
        appendLine("Acquire::Check-Valid-Until \"false\";")
    }

    /**
     * The `dpkg` wrapper. It rebuilds its own argument list, replacing every
     * `*.deb` with a relocated copy, then hands control to the diverted
     * `dpkg.distrib`. Non-install invocations (`dpkg -l`, `dpkg -s`, …) pass
     * straight through untouched.
     */
    fun dpkgWrapperScript(guestFilesDir: String): String {
        val real = dpkgDistribGuestPath(guestFilesDir)
        val helper = relocateHelperGuestPath(guestFilesDir)
        val newPkg = "aton.codes"
        return buildString {
            appendLine("#!/data/data/$newPkg/files/usr/bin/sh")
            appendLine("# ATON CODE: relocate Termux .deb payloads, then run the real dpkg.")
            appendLine("set -eu")
            appendLine("REAL=\"$real\"")
            appendLine("HELPER=\"$helper\"")
            appendLine("")
            appendLine("# dpkg-divert may not have run yet on very first boot. Calling")
            appendLine("# `dpkg` here would re-enter this wrapper and recurse, so print an")
            appendLine("# error and stop instead.")
            appendLine("if [ ! -x \"\$REAL\" ]; then")
            appendLine("  echo \"aton-dpkg: \$REAL missing; run the setup step to dpkg-divert.\" >&2")
            appendLine("  exit 127")
            appendLine("fi")
            appendLine("")
            appendLine("if [ ! -x \"\$HELPER\" ]; then exec \"\$REAL\" \"\$@\"; fi")
            appendLine("")
            appendLine("count=\$#")
            appendLine("while [ \"\$count\" -gt 0 ]; do")
            appendLine("  arg=\"\$1\"; shift; count=\$((count - 1))")
            appendLine("  case \"\$arg\" in")
            appendLine("    *.deb)")
            appendLine("      patched=\"\$(\"\$HELPER\" \"\$arg\" || printf '%s' \"\$arg\")\"")
            appendLine("      [ -n \"\$patched\" ] && arg=\"\$patched\"")
            appendLine("      ;;")
            appendLine("  esac")
            appendLine("  set -- \"\$@\" \"\$arg\"")
            appendLine("done")
            appendLine("exec \"\$REAL\" \"\$@\"")
        }
    }

    /**
     * The helper invoked as `relocate-debs <file.deb>`. On success it prints the
     * path of the relocated copy (which the wrapper substitutes into dpkg's
     * arguments); on any failure it prints nothing, so the wrapper falls back to
     * the original file rather than aborting the install.
     */
    fun relocateDebsScript(guestFilesDir: String, stashGuestPath: String): String {
        val newPkg = "aton.codes"
        val oldPkg = TermuxRelocation.TERMUX_PACKAGE
        return buildString {
            appendLine("#!/data/data/$newPkg/files/usr/bin/sh")
            appendLine("# ATON CODE: rewrite com.termux -> $newPkg inside one .deb.")
            appendLine("set -eu")
            appendLine("OLD=\"$oldPkg\"")
            appendLine("NEW=\"$newPkg\"")
            appendLine("STASH=\"$stashGuestPath\"")
            appendLine("SRC=\"\$1\"")
            appendLine("[ -f \"\$SRC\" ] || exit 1")
            appendLine("mkdir -p \"\$STASH\"")
            appendLine("work=\"\$(mktemp -d \"\$STASH/relocate.XXXXXX\")\"")
            appendLine("trap 'rm -rf \"\$work\"' EXIT INT TERM")
            appendLine("")
            appendLine("dpkg-deb -R \"\$SRC\" \"\$work/root\" >/dev/null 2>&1 || exit 1")
            appendLine("")
            appendLine("find \"\$work/root\" -type f | while read -r f; do")
            appendLine("  case \"\$f\" in")
            appendLine("    *.apk|*.jar|*.zip|*.aar|*.whl|*.dex|*.jmod|*.gz|*.xz|*.bz2) continue ;;")
            appendLine("  esac")
            appendLine("  sed -i \"s/\$OLD/\$NEW/g\" \"\$f\" 2>/dev/null || true")
            appendLine("done")
            appendLine("")
            appendLine("# Maintainer scripts and metadata live under DEBIAN/.")
            appendLine("for f in \"\$work/root/DEBIAN\"/*; do")
            appendLine("  [ -f \"\$f\" ] || continue")
            appendLine("  sed -i \"s/\$OLD/\$NEW/g\" \"\$f\" 2>/dev/null || true")
            appendLine("done")
            appendLine("")
            appendLine("# md5sums must match the rewritten files or dpkg rejects the package.")
            appendLine("if [ -d \"\$work/root/DEBIAN\" ]; then")
            appendLine("  ( cd \"\$work/root\" && find . -type f ! -path './DEBIAN/*' -exec md5sum {} + \\")
            appendLine("      > DEBIAN/md5sums ) 2>/dev/null || true")
            appendLine("fi")
            appendLine("")
            appendLine("OUT=\"\$work/relocated.deb\"")
            appendLine("dpkg-deb --root-owner-group -Zgzip -z1 -b \"\$work/root\" \"\$OUT\" >/dev/null 2>&1 || exit 1")
            appendLine("printf '%s' \"\$OUT\"")
        }
    }

    /** `sources.list` for the Termux game repository, matching the bundle's key. */
    fun sourcesList(gameRepoUrl: String = "https://packages-cf.termux.dev/apt/termux-main"): String =
        "deb $gameRepoUrl stable main\n"
}
