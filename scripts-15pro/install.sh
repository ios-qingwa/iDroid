#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Installs the patched iDroid on the connected Xiaomi 15 Pro and prepares it.
#
# The package is dev.idroid.panel: the official app's own name. This build has
# its own signature, so Android does not let it install over the official one:
# the official one has to be uninstalled first, and uninstalling takes its data
# with it - the prepared iOS system (about 20 GB) and the downloaded firmware
# (about 11 GB).
#
# With root those files are put aside before the uninstall and put back after
# the install, so nothing is downloaded again:
#
#   sh scripts-15pro/share-root.sh save      (done here, when root is there)
#   sh scripts-15pro/share-root.sh restore   (also done here)
#
# Without root they are gone, and the new app downloads the firmware again.
set -e
cd "$(dirname "$0")/.."
WS="$(pwd)"
SDK="${ANDROID_HOME:-$HOME/dev/env/android-sdk}"
export ANDROID_HOME="$SDK"
ADB="$SDK/platform-tools/adb"
PKG=dev.idroid.panel
# The built package carries the version in its name (idroid-15pro-<version>.apk);
# without a name of its own, the newest one is the one to install.
if [ -z "${APK:-}" ]; then
  APK="$(ls -t "$WS"/build/apk/idroid-15pro-*.apk 2>/dev/null | head -1)"
fi
APK="${APK:-}"
SHARE="$WS/scripts-15pro/share-root.sh"

[ -x "$ADB" ] || { echo "install.sh: no adb at $ADB"; exit 1; }
if [ -z "$APK" ] || [ ! -f "$APK" ]; then
  echo "install.sh: no package to install (run scripts-15pro/build-apk.sh first)"
  exit 1
fi
echo "install.sh: the package $(basename "$APK")"

DEV="$("$ADB" devices | awk 'NR>1 && $2=="device" {print $1; exit}')"
[ -n "$DEV" ] || { echo "install.sh: no device. Connect it and turn on USB debugging."; exit 1; }
echo "install.sh: device $DEV"
echo "install.sh: the package $PKG"
echo ""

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

INSTALLED="$("$ADB" -s "$DEV" shell pm list packages "$PKG" 2>/dev/null | tr -d '\r' | grep -c "^package:$PKG$" || true)"
if [ "$INSTALLED" -gt 0 ]; then
  echo "install.sh: the package $PKG is installed; its signature is not this build's,"
  echo "  so it has to be uninstalled first (that takes its data with it)"
  echo ""

  # put the iOS files somewhere the uninstall does not reach, if that is possible
  if sh "$SHARE" save; then
    echo ""
  else
    echo "  without root the prepared iOS system and the downloaded firmware are lost,"
    echo "  and the new app downloads them again (about 11 GB)."
    echo ""
  fi

  "$ADB" -s "$DEV" uninstall "$PKG" 2>&1 | sed 's/^/  /' || true
  echo ""
else
  echo "install.sh: the package $PKG is not installed yet"
  echo ""
fi

echo "install.sh: installing the patched package"
"$ADB" -s "$DEV" install "$APK" 2>&1 | sed 's/^/  /'

# give the iOS system back, if it was put aside
if sh "$SHARE" restore; then
  echo ""
fi

cat <<EOF

install.sh: done.

Next:
  1. Open iDroid on the phone. The first run downloads the firmware (about 11 GB) and
     prepares it (about two minutes). Wait for the iOS Home Screen.
  2. Run scripts-15pro/diagnose.sh: it says whether the GPU's host started (the speed) and what
     the guest's stack asked of the network (the connectivity).
  3. The Home swipe: swipe up from the bottom edge in iOS. If it still leaves to Android,
     switch to three-button navigation (Developer options -> navigation mode).
EOF
