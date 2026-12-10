#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Keeps the iOS system when the official app is replaced by this one.
#
# The official app and this build have different signatures, so Android does not
# let one replace the other: the official one has to be uninstalled first, and
# uninstalling takes its data with it - the prepared iOS system (about 20 GB)
# and the downloaded firmware (about 11 GB).
#
# With root the files can be put aside before the uninstall and put back after
# the install. Nothing is copied: they are moved (a rename), so it costs no
# space and takes a moment.
#
#   share-root.sh save      the iOS files -> a place that survives the uninstall
#   share-root.sh restore   them -> the app
#   share-root.sh status    where they are now
#
# install.sh does both by itself when it can (root); these are for doing it by
# hand.
#
# Needs root (Magisk's su): the first run asks on the phone, allow it.
set -e
cd "$(dirname "$0")/.."
SDK="${ANDROID_HOME:-$HOME/dev/env/android-sdk}"
ADB="$SDK/platform-tools/adb"
PKG="dev.idroid.panel"
# a place under /data that is not the app's own and so survives the uninstall
BACKUP="/data/local/tmp/idroid-ios"
CMD="${1:-status}"

[ -x "$ADB" ] || { echo "share-root.sh: no adb at $ADB"; exit 1; }
case "$CMD" in
  status|save|restore) ;;
  *) echo "usage: share-root.sh [status|save|restore]"; exit 2 ;;
esac
DEV="$("$ADB" devices | awk 'NR>1 && $2=="device" {print $1; exit}')"
[ -n "$DEV" ] || { echo "share-root.sh: no device. Connect it and turn on USB debugging."; exit 1; }

A() { "$ADB" -s "$DEV" shell "$@"; }
R() { "$ADB" -s "$DEV" shell "su -c '$1'"; }

need_root() {
  if ! R "id -u" | tr -d '\r' | grep -qx 0; then
    echo "share-root.sh: no root. Grant the shell root in Magisk (or KernelSU) and try again."
    echo "  the first run asks on the phone: allow it."
    exit 1
  fi
}

# is there something at a path (the test's own answer, since it prints nothing)
has() { R "[ -e $1 ]; echo \$?" | tr -d '\r' | grep -qx 0; }
# how much a path takes, in the device's own words
size_of() { R "du -sh $1 2>/dev/null | cut -f1" | tr -d '\r'; }
# the app's own user and SELinux label, which the files have to carry
user_of() { R "stat -c %u /data/data/$PKG" | tr -d '\r'; }
label_of() { R "ls -Zd /data/data/$PKG" | tr -d '\r' | awk '{print $1}'; }

case "$CMD" in

status)
  echo "share-root.sh: the device $DEV"
  echo ""
  echo "--- the app ($PKG) ---"
  if has "/data/data/$PKG"; then
    if has "/data/data/$PKG/files/root"; then
      echo "  root       $(size_of "/data/data/$PKG/files/root")   (the prepared iOS system)"
    else
      echo "  root       none"
    fi
    if has "/data/data/$PKG/files/firmware"; then
      echo "  firmware   $(size_of "/data/data/$PKG/files/firmware")   (the downloaded firmware)"
    else
      echo "  firmware   none"
    fi
  else
    echo "  not installed"
  fi
  echo ""
  echo "--- the place aside ($BACKUP) ---"
  if has "$BACKUP/root"; then
    echo "  root       $(size_of "$BACKUP/root")"
  else
    echo "  root       none"
  fi
  if has "$BACKUP/firmware"; then
    echo "  firmware   $(size_of "$BACKUP/firmware")"
  else
    echo "  firmware   none"
  fi
  ;;

save)
  need_root
  has "/data/data/$PKG/files/root" \
    || { echo "share-root.sh: $PKG has no prepared iOS system; nothing to save"; exit 1; }
  if has "$BACKUP/root"; then
    echo "share-root.sh: there is already something in $BACKUP"
    echo "  move it away first, or restore it into the app"
    exit 1
  fi
  echo "share-root.sh: moving the iOS files to $BACKUP (a rename)"
  R "mkdir -p $BACKUP"
  R "mv /data/data/$PKG/files/root $BACKUP/root"
  R "test -d /data/data/$PKG/files/firmware && mv /data/data/$PKG/files/firmware $BACKUP/firmware || true"
  echo "share-root.sh: done."
  echo "  the official app can now be uninstalled; the files are safe there."
  echo "  root       $(size_of "$BACKUP/root")"
  ;;

restore)
  need_root
  has "/data/data/$PKG" || { echo "share-root.sh: $PKG is not installed"; exit 1; }
  has "$BACKUP/root" || { echo "share-root.sh: nothing in $BACKUP to restore"; exit 1; }
  UID_="$(user_of "$PKG")"
  CTX="$(label_of "$PKG")"
  echo "share-root.sh: moving the iOS files back into $PKG (the user $UID_, the label $CTX)"
  R "mkdir -p /data/data/$PKG/files"
  R "mv $BACKUP/root /data/data/$PKG/files/root"
  R "test -d $BACKUP/firmware && mv $BACKUP/firmware /data/data/$PKG/files/firmware || true"
  echo "share-root.sh: giving them to the app (a chown and a chcon over the whole tree)"
  R "chown -R $UID_:$UID_ /data/data/$PKG/files/root"
  R "test -d /data/data/$PKG/files/firmware && chown -R $UID_:$UID_ /data/data/$PKG/files/firmware || true"
  R "chcon -R $CTX /data/data/$PKG/files/root" || true
  R "test -d /data/data/$PKG/files/firmware && chcon -R $CTX /data/data/$PKG/files/firmware || true"
  echo ""
  echo "share-root.sh: done. The app has the iOS system now:"
  echo "  root       $(size_of "/data/data/$PKG/files/root")"
  echo "  it boots it as it is: no download, no preparing again."
  ;;

esac
