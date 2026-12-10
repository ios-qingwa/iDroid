#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Builds the 15 Pro APK without a Mac.
#
# Upstream's scripts/build-apk.sh needs Xcode (the speaker's driver and the IPA installer's
# daemon run inside iOS) and Go (the firmware's preparation, tools/fwprep). Here:
#
#   built here           the kernel (kernel/), the app's Java code (app/src/), the app's
#                        native pieces (app/jni/display.c, tools/display-relay.c) and,
#                        when Go is around, the firmware's preparation (tools/fwprep)
#   taken from upstream  the GPU path (libgpuhost.so, libreims_vgpu.so,
#                        libreims_vgpu_compile.so, assets/gpu/reims-graphics.bundle), the
#                        speaker's driver, the IPA installer's daemon and, when Go is
#                        missing, the firmware's preparation
#
# The upstream package is the release v0.2, whose GPU path is the same as the current
# upstream's (gpu/ did not change after v0.2).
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
UPSTREAM_APK="${UPSTREAM_APK:-$WS/upstream/iDroid-v0.2.apk}"
UPSTREAM_DIR="$WS/upstream"

[ -f "$JAR" ] || { echo "build-apk.sh: no android.jar at $JAR"; exit 1; }
[ -d "$NDK" ] || { echo "build-apk.sh: no NDK at $NDK"; exit 1; }
[ -f "$UPSTREAM_APK" ] || {
  echo "build-apk.sh: no upstream APK at $UPSTREAM_APK"
  echo "  Get it:  sh scripts-15pro/fetch-upstream.sh"
  echo "  (the release v0.2's package, checked against its SHA-256)"
  exit 1
}

# git bash has no zip; this does the same.
ZIP="python $WS/scripts-15pro/zip.py"

# ---- the package and the port ---------------------------------------------------------
# The official app and this one have different signatures, so they cannot be one package
# (Android refuses to install one over the other). For the two to be on the phone at once,
# this build gets its own package name and its own panel port. Upstream's sources stay
# untouched: the copy that is compiled is rewritten.
APP_ID="${APP_ID:-dev.idroid.panel}"
APP_PORT="${APP_PORT:-27042}"
APP_LABEL="${APP_LABEL:-iDroid}"
SRC="app/src"
RES="app/res"
MANIFEST="app/AndroidManifest.xml"
if [ "$APP_ID" != "dev.idroid.panel" ] || [ "$APP_PORT" != 27042 ] || [ "$APP_LABEL" != "iDroid" ]; then
  echo "build-apk.sh: the package $APP_ID, the panel port $APP_PORT"
  rm -rf "$O/src" "$O/res" "$O/AndroidManifest.xml"
  mkdir -p "$O/src" "$O/res"
  cp -R app/src/. "$O/src/"
  cp -R app/res/. "$O/res/"
  cp "$MANIFEST" "$O/AndroidManifest.xml"
  # the package name is in the Java files, the manifest and the resources (the shortcut's
  # target); the port is in PanelLink.java (the audio link is the one after it)
  find "$O/src" "$O/res" -type f \( -name '*.java' -o -name '*.xml' \) -exec \
    sed -i "s/dev\.idroid\.panel/$APP_ID/g; s/27042/$APP_PORT/g" {} +
  sed -i "s/dev\.idroid\.panel/$APP_ID/g; s/27042/$APP_PORT/g; \
          s/android:label=\"iDroid\"/android:label=\"$APP_LABEL\"/" "$O/AndroidManifest.xml"
  SRC="$O/src"
  RES="$O/res"
  MANIFEST="$O/AndroidManifest.xml"
fi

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
  echo "  (installing from a local IPSW file needs the newer one: install Go and build again)"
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
mkdir -p "$O/assets/gpu" "$O/assets/audio" "$O/assets/daemons"
cp -R "$U/assets/gpu/reims-graphics.bundle" "$O/assets/gpu/"
cp -R "$U/assets/audio/iDroidAudio.driver" "$O/assets/audio/"
# The guest's daemons. The app puts what is in assets/daemons into the root's
# /usr/libexec (GuestFiles.java). The installer comes from the upstream package (it has
# not changed since v0.2); the DNS bridge is built with the iOS SDK (scripts/build-dns.sh
# needs a Mac), so it is not here. Without it the guest's own resolver does the name
# lookups, over the servers kernel/resolv.cpp writes into its /etc/resolv.conf.
cp "$U/assets/installer/idroid-installd" "$O/assets/daemons/"
if [ "$FWPREP" = upstream ]; then
  cp "$U/lib/arm64-v8a/libfwprep.so" "$O/lib/arm64-v8a/"
fi
(cd "$O" && $ZIP "base.apk" lib/arm64-v8a/libgpuhost.so lib/arm64-v8a/libreims_vgpu.so \
  lib/arm64-v8a/libreims_vgpu_compile.so assets/gpu assets/audio assets/daemons)
if [ "$FWPREP" = built ]; then
  (cd "$O" && $ZIP "base.apk" lib/arm64-v8a/libfwprep.so assets/NOTICES.txt)
else
  (cd "$O" && $ZIP "base.apk" lib/arm64-v8a/libfwprep.so)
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
OUT="${APK_NAME:-idroid-15pro.apk}"
if [ -z "$APK_NAME" ] && [ "$APP_ID" != "dev.idroid.panel" ]; then
  OUT="idroid-15pro-$(echo "$APP_ID" | sed 's/.*\.//').apk"
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out "$O/$OUT" "$O/aligned.apk" 2>/dev/null \
  || "$BT/apksigner.bat" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out "$O/$OUT" "$O/aligned.apk"
ls -l "$O/$OUT"
(cd "$O" && shasum -a 256 "$OUT" > "$OUT.sha256" 2>/dev/null || true)
echo "build-apk.sh: done -> build/apk/$OUT (version $VERSION_NAME, code $VERSION_CODE)"
