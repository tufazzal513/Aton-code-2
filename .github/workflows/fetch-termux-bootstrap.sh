#!/usr/bin/env bash
# ---------------------------------------------------------------------------
# Downloads the official Termux bootstrap (the native prefix) and stages it as
# an APK asset, so the app can provision a real Termux prefix with no download
# at first run.
#
# Why the *official* bootstrap and no rebuild:
#   The archive's binaries contain the literal string `com.termux` (10 bytes).
#   ATON CODE's applicationId `aton.codes` is also 10 bytes, so the app rewrites
#   every occurrence in place — offsets never move and no ELF is recompiled.
#   See core/shell/TermuxRelocation.kt.
#
# Runs on the GitHub Actions runner. Nothing runs on the phone.
# Usage:  fetch-termux-bootstrap.sh <repo-root>
# ---------------------------------------------------------------------------
set -euo pipefail

REPO_ROOT="${1:-.}"
ASSET_DIR="$REPO_ROOT/app/src/main/assets/termux"
mkdir -p "$ASSET_DIR"

log() { printf '\n=== %s\n' "$*"; }
die() { printf '\n!!! ERROR: %s\n' "$*" >&2; exit 1; }

# Termux publishes bootstraps on GitHub Releases. Their asset names use the
# architecture spelled `arm` / `aarch64` (NOT the Android ABI names), and the
# release tag is a rolling timestamped one, so `latest/download` is the only
# stable URL. The ABI list below is what the app actually ships.
BOOTSTRAP_BASE="${BOOTSTRAP_BASE:-https://github.com/termux/termux-packages/releases/latest/download}"
# ABI name -> Termux asset architecture name
ABI_ARCHES="${ABI_ARCHES:-armeabi-v7a:arm arm64-v8a:aarch64}"

for pair in $ABI_ARCHES; do
  abi="${pair%%:*}"
  arch="${pair##*:}"

  # Stored as `.zip.bin` on purpose: AGP auto-decompresses assets ending in
  # `.zip`, which would hand the extractor a directory instead of the file.
  out="$ASSET_DIR/bootstrap-$abi.zip.bin"
  if [ -s "$out" ]; then
    printf '  - %s already present (%s), skipping\n' "$(basename "$out")" "$(du -h "$out" | cut -f1)"
    continue
  fi

  url="$BOOTSTRAP_BASE/bootstrap-$arch.zip"
  log "Downloading $url ($abi)"
  curl -fSL --retry 3 --retry-delay 2 --max-time 300 "$url" -o "$out.part" \
    || die "could not download the $arch bootstrap from $url"
  mv "$out.part" "$out"

  # Sanity checks. A 25 MB HTML error page is the classic way this fails, and it
  # fails on the phone rather than here — so verify the magic bytes and the
  # entry points now.
  size="$(wc -c < "$out")"
  [ "$size" -gt 1000000 ] || die "$out is only $size bytes — not a bootstrap"

  magic="$(head -c 2 "$out" | od -An -tx1 | tr -d ' \n')"
  [ "$magic" = "504b" ] || die "$out does not start with the zip magic 'PK' (got $magic)"

  # The archive holds the *contents* of $PREFIX, so bash is at `bin/bash`, and
  # symlinks are listed out-of-band in `SYMLINKS.txt` (see PrefixProvisioner).
  #
  # The bare entry list is written to a file first: `grep -q` on a live pipe
  # closes its input as soon as it matches, the writer then dies with SIGPIPE,
  # and under `pipefail` the whole pipeline reports failure — a false "missing"
  # even when the entry is present.
  listing_file="$(mktemp)"
  unzip -Z1 "$out" > "$listing_file"

  if ! grep -qx 'bin/bash' "$listing_file"; then
    printf '  ! first 25 entries:\n' >&2
    head -n 25 "$listing_file" | sed 's/^/    /' >&2 || true
    rm -f "$listing_file"
    die "no bin/bash entry in $out"
  fi
  grep -qx 'SYMLINKS.txt' "$listing_file" \
    || printf '  ! warning: %s has no SYMLINKS.txt (symlinks may be stored as zip entries)\n' "$(basename "$out")" >&2

  entries="$(wc -l < "$listing_file")"
  rm -f "$listing_file"

  printf '  - %s: %s, %s entries\n' "$(basename "$out")" \
    "$(du -h "$out" | cut -f1)" "$entries"
done

log "Staged Termux bootstrap"
ls -lh "$ASSET_DIR"