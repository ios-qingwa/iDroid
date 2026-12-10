#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Installs the patched iDroid on the connected Xiaomi 15 Pro and prepares it.
#
# The package this script installs is dev.idroid.panel by default: the same name as the
# official app's, and so the official one is uninstalled first (Android refuses to install
# one package over another with a different signature). That takes the iOS system and the
# downloaded firmware with it: the new package downloads the firmware again (about 11 GB)
# and prepares it again (about two minutes). To keep both, build with another package name
# and install that one:
#
#   APP_ID=dev.idroid.panel15 APP_PORT=27043 sh scripts-15pro/build-apk.sh
#   PKG=dev.idroid.panel15 sh scripts-15pro/install.sh
#
# and hand the iOS system over with scripts-15pro/share-root.sh (it needs root).
set -e
cd "$(dirname "$0")/.."
WS="$(pwd)"
SDK="${ANDROID_HOME:-$HOME/dev/env/android-sdk}"
ADB="$SDK/platform-tools/adb"
OFFICIAL=dev.idroid.panel
PKG="${PKG:-$OFFICIAL}"
if [ -n "${APK:-}" ]; then
  :
elif [ "$PKG" != "$OFFICIAL" ]; then
  # the build with another package name writes its own file
  APK="$WS/build/apk/idroid-15pro-$(echo "$PKG" | sed 's/.*\.//').apk"
else
  APK="$WS/build/apk/idroid-15pro.apk"
fi

[ -x "$ADB" ] || { echo "install.sh: no adb at $ADB"; exit 1; }
[ -f "$APK" ] || { echo "install.sh: no APK at $APK (run scripts-15pro/build-apk.sh first)"; exit 1; }

DEV="$("$ADB" devices | awk 'NR>1 && $2=="device" {print $1; exit}')"
[ -n "$DEV" ] || { echo "install.sh: no device. Connect it and turn on USB debugging."; exit 1; }
echo "install.sh: device $DEV"
echo "install.sh: the package $PKG"

echo "install.sh: the device's facts"
"$ADB" -s "$DEV" shell getprop ro.product.model 2>/dev/null | sed 's/^/  model: /'
"$ADB" -s "$DEV" shell getprop ro.board.platform 2>/dev/null | sed 's/^/  soc:   /'
"$ADB" -s "$DEV" shell getprop ro.build.version.release 2>/dev/null | sed 's/^/  android: /'
echo ""

echo "install.sh: lifting the child-process limit (iOS starts hundreds of processes)"
for CMD in "device_config put activity_manager max_phantom_processes 2147483647" \
           "device_config put activity_manager max_cached_processes 2147483647"; do
  "$ADB" -s "$DEV" shell "$CMD" >/dev/null 2>&1 && echo "  ok: $CMD" || echo "  failed: $CMD"
done
echo ""

if [ "$PKG" = "$OFFICIAL" ]; then
  echo "install.sh: uninstalling the official package (its system and firmware go with it)"
  "$ADB" -s "$DEV" uninstall $PKG 2>&1 | sed 's/^/  /' || true
  echo ""
  echo "  (to keep the official one: build with APP_ID=dev.idroid.panel15 and install that)"
  echo ""
else
  echo "install.sh: the official package stays: the two run side by side"
  echo ""
fi

echo "install.sh: installing the patched package"
"$ADB" -s "$DEV" install -r "$APK" 2>&1 | sed 's/^/  /'

cat <<EOF

install.sh: done.

Next:
  1. Open iDroid on the phone. The first run downloads the firmware (about 11 GB) and
     prepares it (about two minutes). Wait for the iOS Home Screen.
EOF
if [ "$PKG" != "$OFFICIAL" ]; then
  cat <<EOF
  2. If the official app has already downloaded the firmware and prepared the iOS system,
     hand them over instead of downloading again (needs root):

       sh scripts-15pro/share-root.sh adopt $PKG

     Do it before opening the app, so it finds the iOS system there and boots it as it is.
EOF
fi
cat <<EOF
  3. Run scripts-15pro/diagnose.sh: it says whether the GPU's host started (the speed) and what
     the guest's stack asked of the network (the connectivity).
  4. The Home swipe: swipe up from the bottom edge in iOS. If it still leaves to Android,
     switch to three-button navigation (Developer options -> navigation mode).
EOF
