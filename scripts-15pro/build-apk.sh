#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Builds the 15 Pro APK without a Mac.
#
# Upstream's scripts/build-apk.sh needs Xcode (the guest's daemons and the speaker's
# driver run inside iOS) and Go (the firmware's preparation, tools/fwprep). Here:
#
#   built here           the kernel (kernel/), the app's Java code (app/src/), the app's
#                        native pieces (app/jni/display.c, tools/display-relay.c) and,
#                        when Go is around, the firmware's preparation (tools/fwprep)
#   taken from upstream  the GPU path (libgpuhost.so, libreims_vgpu.so,
#                        libreims_vgpu_compile.so, assets/gpu/reims-graphics.bundle), the
#                        speaker's driver, the guest's daemons (the IPA installer's and
#                        the DNS bridge) and, when Go is missing, the firmware's
#                        preparation
#
# The upstream package is the release v0.8, the one this tree is based on: the GPU
# path, the speakers' drivers (iOS's and macOS's), the guest's daemons (the IPA
# installer's, the DNS bridge and the camera provider), the share extension's app,
# the Vulkan driver with its hooks and, when Go is missing, the firmware's
# preparation all come from it. Taking v0.8's (not v0.6's) is what brings that
# release's macOS desktop, its share extension, its Wi-Fi work and its GPU fixes
# into the package.
set -e
cd "$(dirname "$0")/.."
WS="$(pwd)"

SDK="${ANDROID_HOME:-$HOME/dev/env/android-sdk}"
[ -d "$SDK" ] || { echo "build-apk.sh: no Android SDK at $SDK"; exit 1; }
BT="$SDK/build-tools/$(ls "$SDK/build-tools" | sort -V | tail -1)"
JAR="$SDK/platforms/android-36/android.jar"
# the newest NDK that is there
NDK="${ANDROID_NDK:-$(ls -d "$SDK"/ndk/* 2>/dev/null | sort -V | tail -1)}"
export ANDROID_HOME="$SDK" ANDROID_SDK_ROOT="$SDK" ANDROID_NDK="$NDK"
O="build/apk"
UPSTREAM_APK="${UPSTREAM_APK:-$WS/upstream/iDroid-v0.8.apk}"
UPSTREAM_DIR="$WS/upstream"

[ -f "$JAR" ] || { echo "build-apk.sh: no android.jar at $JAR"; exit 1; }
[ -d "$NDK" ] || { echo "build-apk.sh: no NDK at $NDK"; exit 1; }
[ -f "$UPSTREAM_APK" ] || {
  echo "build-apk.sh: no upstream APK at $UPSTREAM_APK"
  echo "  Get it:  sh scripts-15pro/fetch-upstream.sh"
  echo "  (the release v0.8's package, checked against its SHA-256)"
  exit 1
}

# git bash has no zip; this does the same.
ZIP="python $WS/scripts-15pro/zip.py"

# ---- the sources ----------------------------------------------------------------------
# One package: the official app's own name, dev.idroid.panel. This build has its own
# signature, so it replaces the official app instead of sitting beside it, and the
# panel's port stays the one the kernel listens on by default.
SRC="app/src"
RES="app/res"
MANIFEST="app/AndroidManifest.xml"

# ---- the version ---------------------------------------------------------------------
# From git, like upstream's build-apk.sh: the last tag's name with what came after it.
if [ -z "$VERSION_NAME" ]; then
  VERSION_NAME="$(git describe --tags --match 'v[0-9]*' --dirty 2>/dev/null | sed 's/^v//')"
  [ -n "$VERSION_NAME" ] || { VERSION_NAME=0.0-unknown; echo "build-apk.sh: no git tag: version $VERSION_NAME"; }
fi
if [ -z "$VERSION_CODE" ]; then
  VERSION_CODE="$(git rev-list --count HEAD 2>/dev/null)"
  [ -n "$VERSION_CODE" ] || VERSION_CODE=1
fi

# ---- the kernel ----------------------------------------------------------------------
echo "build-apk.sh: the kernel"
sh "$WS/scripts-15pro/build-kernel.sh"

# ---- the app's Java code -------------------------------------------------------------
echo "build-apk.sh: the app"
rm -rf "$O/classes" "$O/dex" "$O/gen"
mkdir -p "$O/classes" "$O/dex" "$O/gen"
"$BT/aapt2" compile --dir "$RES" -o "$O/res.zip"
"$BT/aapt2" link --debug-mode -o "$O/base.apk" -I "$JAR" \
  --manifest "$MANIFEST" --java "$O/gen" \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" "$O/res.zip"
# The lists go through a file: a long checkout path would make the command line longer
# than Windows allows (cmd.exe stops at 8191 characters).
find "$SRC" "$O/gen" -name '*.java' > "$O/sources.txt"
javac --release 8 -encoding UTF-8 -Xlint:-options -cp "$JAR" -d "$O/classes" "@$O/sources.txt"
find "$O/classes" -name '*.class' > "$O/classes.txt"
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --lib "$JAR" --min-api 26 \
  --output "$O/dex" "@$O/classes.txt"
(cd "$O/dex" && $ZIP "../base.apk" classes.dex)

# ---- the native libraries ------------------------------------------------------------
echo "build-apk.sh: the native libraries"
mkdir -p "$O/lib/arm64-v8a"
cp build/android/ikernel "$O/lib/arm64-v8a/libikernel.so"
NDB="$NDK/toolchains/llvm/prebuilt/$(ls "$NDK/toolchains/llvm/prebuilt" | head -1)/bin"
CC="$NDB/aarch64-linux-android29-clang"
"$CC" -O2 -Wall -Wextra -shared -fPIC -o "$O/lib/arm64-v8a/libidroidpanel.so" app/jni/display.c \
  -landroid -lnativewindow -llog -ldl
"$CC" -O2 -Wall -Wextra -fPIE -pie -o "$O/lib/arm64-v8a/libidroidrelay.so" tools/display-relay.c
(cd "$O" && $ZIP "base.apk" lib/arm64-v8a/libikernel.so lib/arm64-v8a/libidroidpanel.so \
  lib/arm64-v8a/libidroidrelay.so)

# ---- the firmware's preparation -------------------------------------------------------
# Go with cgo for LZFSE, cross-compiled for Android. Without Go the upstream package's
# one is taken, which prepares a downloaded firmware just as well; what it cannot do is
# install from a local IPSW file (the -local-ipsw flag is newer than v0.2).
echo "build-apk.sh: the firmware's preparation"
FWPREP=upstream
if command -v go >/dev/null 2>&1; then
  if sh "$WS/scripts/build-fwprep.sh" android; then
    cp build/android/fwprep "$O/lib/arm64-v8a/libfwprep.so"
    FWPREP=built
    # the licenses of what it links, for the settings' license page (SettingsActivity)
    MODS="$(go env GOMODCACHE)"
    mkdir -p "$O/assets"
    {
      echo "== Go $(go env GOVERSION)"; cat "$(go env GOROOT)/LICENSE"; echo
      go version -m build/android/fwprep | awk '$1 == "dep" { print $2, $3 }' | while read -r mod ver; do
        dir="$MODS/$(echo "$mod" | sed 's/[A-Z]/!&/g' | tr 'A-Z' 'a-z')@$ver"
        lic="$(ls "$dir"/LICENSE* "$dir"/LICENCE* "$dir"/COPYING* "$dir"/UNLICENSE* 2>/dev/null | head -1)"
        echo "== $mod $ver"
        if [ -n "$lic" ]; then cat "$lic"; else echo "(no license file: https://pkg.go.dev/$mod@$ver)"; fi
        echo
      done
    } > "$O/assets/NOTICES.txt"
  else
    echo "build-apk.sh: the firmware's preparation did not build; taking the upstream one"
  fi
else
  echo "build-apk.sh: no Go: the firmware's preparation is the upstream one"
  echo "  (the upstream v0.8's one installs from a local IPSW file too, and knows the camera)"
fi

# ---- the parts taken from the upstream package ----------------------------------------
echo "build-apk.sh: the parts taken from the upstream package"
rm -rf "$UPSTREAM_DIR/extracted"
mkdir -p "$UPSTREAM_DIR/extracted"
python -m zipfile -e "$UPSTREAM_APK" "$UPSTREAM_DIR/extracted" 2>/dev/null \
  || (cd "$UPSTREAM_DIR/extracted" && unzip -q "$UPSTREAM_APK")
U="$UPSTREAM_DIR/extracted"
cp "$U/lib/arm64-v8a/libgpuhost.so" "$O/lib/arm64-v8a/"
cp "$U/lib/arm64-v8a/libreims_vgpu.so" "$O/lib/arm64-v8a/"
cp "$U/lib/arm64-v8a/libreims_vgpu_compile.so" "$O/lib/arm64-v8a/"
# The Vulkan driver and the hooks that go with it (v0.6's release carries them; the
# host loads them only where it is told to use Turnip, gpu-host's --driver).
for l in libidroid_vulkan.so libvulkan_freedreno.so libfile_redirect_hook.so \
         libgsl_alloc_hook.so libhook_impl.so libmain_hook.so; do
  if [ -f "$U/lib/arm64-v8a/$l" ]; then cp "$U/lib/arm64-v8a/$l" "$O/lib/arm64-v8a/"; fi
done
mkdir -p "$O/assets/gpu" "$O/assets/audio" "$O/assets/daemons" "$O/assets/camera"
cp -R "$U/assets/gpu/reims-graphics.bundle" "$O/assets/gpu/"
# The watch's Metal bundle: the same library marked as watchOS's (the upstream's v0.6
# carries it; Gpu.java installs it when the app is the watch).
if [ -d "$U/assets/gpu-watch/reims-graphics.bundle" ]; then
  mkdir -p "$O/assets/gpu-watch"
  cp -R "$U/assets/gpu-watch/reims-graphics.bundle" "$O/assets/gpu-watch/"
fi
# The Mac's Metal bundle (the upstream's v0.6 carries it; Gpu.java installs it when the
# app is the Mac).
if [ -d "$U/assets/gpu-mac/reims-graphics.bundle" ]; then
  mkdir -p "$O/assets/gpu-mac"
  cp -R "$U/assets/gpu-mac/reims-graphics.bundle" "$O/assets/gpu-mac/"
fi
# The speakers' drivers: the one for iOS and the one for macOS (GuestFiles.java puts
# them into the root as plug-ins). They are built with the iOS SDK, so they come from
# the upstream package.
cp -R "$U/assets/audio/iDroidAudio.driver" "$O/assets/audio/"
if [ -d "$U/assets/audio-mac/iDroidAudio.driver" ]; then
  mkdir -p "$O/assets/audio-mac"
  cp -R "$U/assets/audio-mac/iDroidAudio.driver" "$O/assets/audio-mac/"
fi
# The guest's daemons. The app puts what is in assets/daemons into the root's
# /usr/libexec (GuestFiles.java): the IPA installer's daemon and the DNS bridge.
# Both are built with the iOS SDK (scripts/build-dns.sh and scripts/build-installer.sh
# need a Mac), so they come from the upstream package. The macOS ones are their own
# builds (assets/daemons-mac).
cp "$U/assets/daemons/idroid-installd" "$O/assets/daemons/"
cp "$U/assets/daemons/idroid-dns" "$O/assets/daemons/"
if [ -d "$U/assets/daemons-mac" ]; then
  mkdir -p "$O/assets/daemons-mac"
  cp "$U/assets/daemons-mac/idroid-dns" "$O/assets/daemons-mac/"
fi
# The share extension's app: the app puts it into the guest (Installer, InstallJobs),
# and it is built with the iOS SDK, so it comes from the upstream package.
if [ -d "$U/assets/share" ]; then
  cp -R "$U/assets/share" "$O/assets/"
fi
# The camera's provider: the guest's side of the capture (built with the iOS SDK,
# scripts/build-camera.sh, needs a Mac). The app copies it into the root at every
# boot and hands it to fwprep, which puts its services in the registry.
if [ -f "$U/assets/camera/ISP.mediacapture" ]; then
  cp "$U/assets/camera/ISP.mediacapture" "$O/assets/camera/"
fi
if [ "$FWPREP" = upstream ]; then
  cp "$U/lib/arm64-v8a/libfwprep.so" "$O/lib/arm64-v8a/"
  # the licenses of what it links, for the settings' license page (SettingsActivity)
  if [ -f "$U/assets/NOTICES.txt" ]; then
    cp "$U/assets/NOTICES.txt" "$O/assets/"
  fi
fi
(cd "$O" && $ZIP "base.apk" lib/arm64-v8a/libgpuhost.so lib/arm64-v8a/libreims_vgpu.so \
  lib/arm64-v8a/libreims_vgpu_compile.so assets/gpu assets/audio assets/daemons assets/camera assets/share)
if [ -d "$O/assets/audio-mac" ]; then (cd "$O" && $ZIP "base.apk" assets/audio-mac); fi
if [ -d "$O/assets/daemons-mac" ]; then (cd "$O" && $ZIP "base.apk" assets/daemons-mac); fi
if [ -d "$O/assets/gpu-watch" ]; then (cd "$O" && $ZIP "base.apk" assets/gpu-watch); fi
if [ -d "$O/assets/gpu-mac" ]; then (cd "$O" && $ZIP "base.apk" assets/gpu-mac); fi
for l in libidroid_vulkan.so libvulkan_freedreno.so libfile_redirect_hook.so \
         libgsl_alloc_hook.so libhook_impl.so libmain_hook.so; do
  if [ -f "$O/lib/arm64-v8a/$l" ]; then (cd "$O" && $ZIP "base.apk" "lib/arm64-v8a/$l"); fi
done
(cd "$O" && $ZIP "base.apk" lib/arm64-v8a/libfwprep.so)
if [ -f "$O/assets/NOTICES.txt" ]; then
  (cd "$O" && $ZIP "base.apk" assets/NOTICES.txt)
fi

mkdir -p "$O/assets" && cp LICENSE "$O/assets/LICENSE"
(cd "$O" && $ZIP "base.apk" assets/LICENSE)

# ---- sign -----------------------------------------------------------------------------
"$BT/zipalign" -f 4 "$O/base.apk" "$O/aligned.apk" 2>/dev/null \
  || "$BT/zipalign.exe" -f 4 "$O/base.apk" "$O/aligned.apk"
# One signing key for every build, so a new build installs over the last one (the
# same reason upstream has one). This key is in the repository: it is a debug key
# for a personal build, and a build made on another machine has to be able to
# replace the one that is installed. A key made for the run would not: Android
# refuses a package with a different signature, and the user would have to
# uninstall, which throws away the prepared iOS system.
KS="${KEYSTORE_FILE:-$WS/scripts-15pro/debug.keystore}"
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass android -keypass android -alias debug \
  -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=iDroid 15 Pro debug" >/dev/null 2>&1
# The file's name carries the version, so a few of them can sit side by side and tell
# each other apart: idroid-15pro-0.3-12-gfa76a67.apk (the upstream version, what came
# after it, and the commit it was built from).
OUT="${APK_NAME:-idroid-15pro-${VERSION_NAME}.apk}"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out "$O/$OUT" "$O/aligned.apk" 2>/dev/null \
  || "$BT/apksigner.bat" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out "$O/$OUT" "$O/aligned.apk"
ls -l "$O/$OUT"
(cd "$O" && shasum -a 256 "$OUT" > "$OUT.sha256" 2>/dev/null || true)
echo "build-apk.sh: done -> build/apk/$OUT (version $VERSION_NAME, code $VERSION_CODE)"
