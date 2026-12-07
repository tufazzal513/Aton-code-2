#!/usr/bin/env bash
# ---------------------------------------------------------------------------
# Fetches the PRoot runtime binaries and a Debian rootfs for the in-app Linux
# environment, then places them where Gradle will package them.
#
# Runs on the GitHub Actions runner (Ubuntu) — nothing has to be done on a PC
# or on the phone. Invoked by .github/workflows/android-debug-build.yml.
#
# Why these binaries and not plain executables:
#   Android 10+ forbids execve() of files in app-writable storage. The only
#   location an app may execute from is nativeLibraryDir, which the platform
#   populates from jniLibs/ and *only* for files named lib*.so. So every
#   executable is staged as a fake shared library.
#
# Usage:  fetch-linux-runtime.sh <repo-root>
# ---------------------------------------------------------------------------
set -euo pipefail

REPO_ROOT="${1:-.}"
ABIS="${ABIS:-arm64-v8a armeabi-v7a x86_64}"
DISTRO_IMAGE="${DISTRO_IMAGE:-debian:trixie-slim}"

log() { printf '\n=== %s\n' "$*"; }
die() { printf '\n!!! ERROR: %s\n' "$*" >&2; exit 1; }

NATIVE_DIR="$REPO_ROOT/app/src/main/jniLibs"
ASSET_DIR="$REPO_ROOT/app/src/main/assets/linux"
mkdir -p "$ASSET_DIR"

# ---------------------------------------------------------------------------
# 1. Make sure the tools we need are present
# ---------------------------------------------------------------------------
log "Installing build helpers"
if ! command -v patchelf >/dev/null 2>&1 || ! command -v ar >/dev/null 2>&1; then
  sudo apt-get update -qq
  sudo apt-get install -y -qq patchelf binutils xz-utils zstd >/dev/null
fi
command -v patchelf >/dev/null || die "patchelf missing"
command -v ar       >/dev/null || die "binutils (ar) missing"

# ---------------------------------------------------------------------------
# 2. Helper: pull one .deb for a package name out of the Termux apt repo
# ---------------------------------------------------------------------------
TERMUX_BASE="${TERMUX_BASE:-https://packages-cf.termux.dev/apt/termux-main}"

# termux/Android arch name -> apt repo architecture
repo_arch_for_abi() {
  case "$1" in
    arm64-v8a)   echo "aarch64" ;;
    armeabi-v7a) echo "arm" ;;
    x86_64)      echo "x86_64" ;;
    x86)         echo "i686" ;;
    *) die "unknown ABI $1" ;;
  esac
}

# Prints ONLY the path of the downloaded .deb on stdout, because callers do
# `deb="$(fetch_deb ...)"`. Every human-readable message therefore goes to
# stderr — mixing them in silently corrupts the captured path.
fetch_deb() {  # <repo-arch> <package-name> <out-dir>
  local arch="$1" pkg="$2" out="$3"
  local index="$out/Packages.$arch"

  if [ ! -s "$index" ]; then
    local url ok=0
    for ext in xz gz ""; do
      local suffix=""; [ -n "$ext" ] && suffix=".$ext"
      url="$TERMUX_BASE/dists/stable/main/binary-$arch/Packages$suffix"
      if curl -fsSL --retry 3 --max-time 120 "$url" -o "$index.compressed" 2>/dev/null; then
        case "$ext" in
          xz) xz -dc "$index.compressed" > "$index" ;;
          gz) gzip -dc "$index.compressed" > "$index" ;;
          "") mv "$index.compressed" "$index" ;;
        esac
        rm -f "$index.compressed"
        ok=1
        break
      fi
    done
    [ "$ok" = 1 ] || die "could not download the $arch package index"
  fi

  # Each stanza starts with "Package: <name>"; grab that stanza's Filename:.
  local filename
  filename="$(awk -v want="$pkg" '
      /^Package: / { hit = ($2 == want) }
      hit && /^Filename: / { print $2; exit }
  ' "$index")"

  if [ -z "$filename" ]; then
    printf '  - %s: not present in repo (%s)\n' "$pkg" "$arch" >&2
    return 1
  fi

  local deb="$out/${pkg}_${arch}.deb"
  curl -fsSL --retry 3 --max-time 300 "$TERMUX_BASE/$filename" -o "$deb" \
    || die "failed downloading $pkg"
  printf '  - %s: %s\n' "$pkg" "$(basename "$filename")" >&2
  printf '%s\n' "$deb"
}

# Extract a .deb (ar archive holding data.tar.{xz,zst,gz}) into a directory.
extract_deb() {  # <deb> <out-dir>
  local deb="$1" out="$2"
  mkdir -p "$out"
  (
    cd "$out" || return 1
    ar x "$deb"
    # `ls data.tar.*` must not be fatal when it matches nothing: the script
    # runs under `set -e` and a failing command substitution would exit here
    # with a confusing message instead of the real error below.
    local data=""
    for candidate in data.tar.xz data.tar.zst data.tar.gz data.tar; do
      [ -f "$candidate" ] && { data="$candidate"; break; }
    done
    [ -n "$data" ] || die "no data.tar.* inside $deb"
    case "$data" in
      *.xz)  tar -xJf "$data" ;;
      *.gz)  tar -xzf "$data" ;;
      *.zst) unzstd -c "$data" | tar -xf - ;;
      *)     tar -xf "$data" ;;
    esac
    rm -f data.tar.* control.tar.* debian-binary
  )
}

# ---------------------------------------------------------------------------
# 3. Build jniLibs for every ABI
# ---------------------------------------------------------------------------
for abi in $ABIS; do
  arch="$(repo_arch_for_abi "$abi")"
  work="$(mktemp -d)"
  dest="$NATIVE_DIR/$abi"

  log "PRoot runtime for $abi ($arch)"
  mkdir -p "$dest"

  proot_deb="$(fetch_deb "$arch" proot "$work")" || die "proot package missing for $arch"
  extract_deb "$proot_deb" "$work/proot"

  # Termux packages are built with their own prefix baked in, so the payload
  # usually lands under data/data/com.termux/files/usr/... rather than usr/.
  # The layout is not a stable contract, so locate the files instead of
  # assuming any single path.
  find_in() {  # <search-root> <file-name>
    find "$1" -type f -name "$2" 2>/dev/null | head -n 1
  }

  PROOT_BIN="$(find_in "$work/proot" proot)"
  [ -n "$PROOT_BIN" ] || {
    printf '  ! no file named proot in the package; tree:\n' >&2
    find "$work/proot" -maxdepth 6 -type f 2>/dev/null | sed 's/^/    /' >&2 || true
    die "proot binary not found after extracting the .deb"
  }
  printf '  - proot: %s\n' "${PROOT_BIN#$work/}"

  loader="$(find_in "$work/proot" loader)"
  [ -n "$loader" ] || {
    printf '  ! no file named loader in the package; tree:\n' >&2
    find "$work/proot" -maxdepth 6 -type f 2>/dev/null | sed 's/^/    /' >&2 || true
    die "proot loader stub not found (this is required, see PROOT_LOADER)"
  }
  printf '  - loader stub: %s\n' "${loader#$work/}"

  loader32="$(find_in "$work/proot" loader32)"

  # --- stage the executables under the lib*.so names Android will extract ----
  cp -fL "$PROOT_BIN" "$dest/libproot.so"
  cp -fL "$loader"    "$dest/libproot-loader.so"
  [ -n "$loader32" ] && cp -fL "$loader32" "$dest/libproot-loader32.so"
  chmod 0755 "$dest"/libproot*.so

  # --- shared library dependencies -----------------------------------------


  for dep in libtalloc libandroid-shmem; do
    if dep_deb="$(fetch_deb "$arch" "$dep" "$work")"; then
      extract_deb "$dep_deb" "$work/$dep"
      # Termux prefixes the payload with data/data/com.termux/files/usr/lib,
      # so a hard-coded usr/lib copy would silently copy nothing. Stage every
      # lib*.so* the package ships under an Android-safe name (libX.so), since
      # Android only extracts files matching lib*.so.
      for lib in $(find "$work/$dep" -type f -name 'lib*.so*' 2>/dev/null); do
        base="$(basename "$lib")"
        # libtalloc.so.2        -> libtalloc.so
        # libandroid-shmem.so.1 -> libandroid-shmem.so
        safe="$(printf '%s' "$base" | sed -E 's/\.so\..*$/.so/')"
        [ "$safe" = "$base" ] || printf '  - renamed %s -> %s\n' "$base" "$safe"
        cp -fL "$lib" "$dest/$safe"
        chmod 0755 "$dest/$safe"
      done
    fi
  done

  # Rewrite DT_NEEDED so the versioned sonames above resolve. The replacements
  # are shorter than the originals, so no ELF section offset moves.
  for soname in $(patchelf --print-needed "$dest/libproot.so" 2>/dev/null | grep -E '\.so\.[0-9]' || true); do
    safe="$(printf '%s' "$soname" | sed -E 's/\.so\..*$/.so/')"
    [ "$safe" = "$soname" ] && continue
    patchelf --replace-needed "$soname" "$safe" "$dest/libproot.so"
    printf '  - patched DT_NEEDED: %s -> %s\n' "$soname" "$safe"
  done

  log "DT_NEEDED of libproot.so ($abi)"
  patchelf --print-needed "$dest/libproot.so" || true

  rm -rf "$work"
done

# ---------------------------------------------------------------------------
# 4. Debian rootfs, exported from a Docker image
# ---------------------------------------------------------------------------
# Two things matter here and both are easy to get wrong:
#
#  - The rootfs is architecture-specific. `docker pull` on the runner would
#    default to linux/amd64 and produce a filesystem full of x86_64 binaries
#    that cannot run on a phone, so the platform is requested explicitly.
#  - Only the *filesystem* is needed, never execution, so no qemu/binfmt is
#    involved: `docker export` just reads the image layers.
#
# The Mozilla CA bundle is dropped into the image at the standard OpenSSL path
# because `debian:trixie-slim` ships no certificates, and without them the very
# first `apt-get update` fails with "Certificate verification failed" — a dead
# end, since installing `ca-certificates` is what needed TLS in the first place.
log "Debian rootfs from $DISTRO_IMAGE"

CA_URL="${CA_URL:-https://curl.se/ca/cacert.pem}"
mkdir -p "$ASSET_DIR"
if [ -s "$ASSET_DIR/ca-certificates.crt" ]; then
  printf '  - CA bundle already present\n'
else
  curl -fsSL --retry 3 --max-time 120 "$CA_URL" -o "$ASSET_DIR/ca-certificates.crt" \
    || die "could not download the CA bundle"
  printf '  - CA bundle: %s\n' "$(wc -l < "$ASSET_DIR/ca-certificates.crt") lines"
fi

# arch (package format) -> docker platform
docker_platform_for_arch() {
  case "$1" in
    arm64) echo "linux/arm64" ;;
    arm)   echo "linux/arm/v7" ;;
    amd64) echo "linux/amd64" ;;
    386)   echo "linux/386" ;;
    *) die "unknown rootfs arch $1" ;;
  esac
}

# Include both arm64 (64-bit) and arm (32-bit armeabi-v7a) so phones running
# 32-bit Android OS also get a matching Debian userland. Set
# ROOTFS_ARCHES="arm64 arm amd64" to also ship an emulator-compatible one.
ROOTFS_ARCHES="${ROOTFS_ARCHES:-arm64 arm}"

for rootfs_arch in $ROOTFS_ARCHES; do
  platform="$(docker_platform_for_arch "$rootfs_arch")"
  out="$ASSET_DIR/debian-rootfs-$rootfs_arch.tar.gz.bin"

  if [ -s "$out" ]; then
    printf '  - %s already present (%s), skipping\n' "$(basename "$out")" "$(du -h "$out" | cut -f1)"
    continue
  fi

  printf '  - pulling %s (%s)\n' "$DISTRO_IMAGE" "$platform"
  docker pull --quiet --platform "$platform" "$DISTRO_IMAGE" >/dev/null
  cid="$(docker create --platform "$platform" "$DISTRO_IMAGE")"
  docker export "$cid" -o "$ASSET_DIR/_rootfs-$rootfs_arch.tar"
  docker rm -f "$cid" >/dev/null 2>&1 || true

  # Sanity-check the instruction set before packaging. A wrong-architecture
  # rootfs is not a build error — it builds fine and then fails on the phone
  # with "cannot execute binary file", so this must be fatal here instead.
  # `docker export` writes member names without a leading "./" (e.g. "usr/",
  # not "./usr/"), so a `tar -xf ... ./usr` pattern matches nothing. Extract
  # the whole archive instead — it is a few tens of MB and avoids depending on
  # tar's pattern-matching rules at all.
  sample="$ASSET_DIR/_probe-$$"
  rm -rf "$sample"; mkdir -p "$sample"
  tar -xf "$ASSET_DIR/_rootfs-$rootfs_arch.tar" -C "$sample"
  probe=""
  for candidate in "$sample/usr/bin/dash" "$sample/bin/dash" "$sample/usr/bin/ls" "$sample/bin/ls"; do
    [ -f "$candidate" ] && { probe="$candidate"; break; }
  done
  [ -n "$probe" ] || {
    printf '  ! no dash/ls found; first entries of the rootfs:\n' >&2
    tar -tf "$ASSET_DIR/_rootfs-$rootfs_arch.tar" 2>/dev/null | head -n 30 | sed 's/^/    /' >&2 || true
    die "could not find a binary to verify inside the $rootfs_arch rootfs"
  }
  # ELF e_machine lives at byte offset 18 and is little-endian.
  machine="$(od -An -tx1 -j18 -N2 "$probe" | tr -d ' \n')"
  case "$rootfs_arch:$machine" in
    arm64:b700) ;;                              # EM_AARCH64
    arm:2800)   ;;                              # EM_ARM
    amd64:3e00) ;;                              # EM_X86_64
    386:0300)   ;;                              # EM_386
    *) die "rootfs architecture mismatch: expected $rootfs_arch, got e_machine=$machine" ;;
  esac
  printf '  - verified e_machine=%s (%s)\n' "$machine" "$rootfs_arch"
  rm -rf "$sample"

  # Unpack the WHOLE filesystem, add the CA bundle, and repack. An earlier
  # version extracted only ./etc ./usr ./var and repacked just those, which
  # silently produced a rootfs with no /bin or /lib at all.
  rm -rf "$ASSET_DIR/_ca"
  mkdir -p "$ASSET_DIR/_ca"
  tar -xf "$ASSET_DIR/_rootfs-$rootfs_arch.tar" -C "$ASSET_DIR/_ca"
  mkdir -p "$ASSET_DIR/_ca/etc/ssl/certs"
  cp -f "$ASSET_DIR/ca-certificates.crt" "$ASSET_DIR/_ca/etc/ssl/certs/ca-certificates.crt"
  # Some tools read /etc/ssl/cert.pem instead of the hashed directory.
  ln -sf /etc/ssl/certs/ca-certificates.crt "$ASSET_DIR/_ca/etc/ssl/cert.pem"
  ( cd "$ASSET_DIR/_ca" && tar -cf "$ASSET_DIR/_rootfs-patched.tar" . )
  rm -rf "$ASSET_DIR/_ca"

  # Stored as .bin on purpose: AGP auto-decompresses assets ending in .gz,
  # which would hand the extractor a plain tar and break the contract.
  gzip -9 -c "$ASSET_DIR/_rootfs-patched.tar" > "$out"
  rm -f "$ASSET_DIR/_rootfs-$rootfs_arch.tar" "$ASSET_DIR/_rootfs-patched.tar"
  printf '  - wrote %s (%s)\n' "$(basename "$out")" "$(du -h "$out" | cut -f1)"
done

# ---------------------------------------------------------------------------
# 5. Summary
# ---------------------------------------------------------------------------
log "Staged runtime"
find "$NATIVE_DIR" -type f -name '*.so' -printf '  %p  (%s bytes)\n' 2>/dev/null \
  || ls -lR "$NATIVE_DIR"
ls -lh "$ASSET_DIR"