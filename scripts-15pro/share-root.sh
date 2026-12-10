#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Hands the iOS system files from one build of the app to another.
#
# The app keeps everything in its private data directory:
#
#   /data/data/<package>/files/root        the prepared iOS system (~20 GB)
#   /data/data/<package>/files/firmware    the downloaded firmware (~11 GB)
#
# Android gives every package its own user, so the official app (dev.idroid.panel) and
# this fork's build (dev.idroid.panel15) cannot use each other's files. With root they can
# be handed over: the files are moved (a rename, quick) and given to the other package's
# user and label. No copy, no download, no preparing again.
#
#   share-root.sh status              where the iOS files are
#   share-root.sh adopt <package>    the official app's iOS files -> <package>
#   share-root.sh release <package>   <package>'s iOS files -> back to the official app
#
# Needs root (Magisk's su): the first run asks on the phone, allow it.
#
# The iOS system can belong to one app at a time: Android's users are the reason. Handing
# it over takes a chown and a chcon over the whole tree (a minute or two for 20 GB), the
# rest is a rename.
set -e
cd "$(dirname "$0")/.."
WS="$(pwd)"
SDK="${ANDROID_HOME:-$HOME/dev/env/android-sdk}"
ADB="$SDK/platform-tools/adb"
OFFICIAL="dev.idroid.panel"
CMD="${1:-status}"

[ -x "$ADB" ] || { echo "share-root.sh: no adb at $ADB"; exit 1; }
case "$CMD" in
  status|adopt|release) ;;
  *) echo "usage: share-root.sh [status|adopt <package>|release <package>]"; exit 2 ;;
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

# the packages of this app that are on the phone
packages() { R "ls -d /data/data/$OFFICIAL* 2>/dev/null" | tr -d '\r' | grep -v '^$' || true; }
# how much a path takes, in the device's own words
size_of() { R "du -sh $1 2>/dev/null | cut -f1" | tr -d '\r'; }
# is there something at a path (the test's own answer, since it prints nothing)
has() { R "[ -e $1 ]; echo \$?" | tr -d '\r' | grep -qx 0; }
# the package's own user and SELinux label, which the files have to carry
user_of() { R "stat -c %u /data/data/$1" | tr -d '\r'; }
label_of() { R "ls -Zd /data/data/$1" | tr -d '\r' | awk '{print $1}'; }

case "$CMD" in

status)
  echo "share-root.sh: the device $DEV"
  echo ""
  for p in $(packages); do
    p="${p#/data/data/}"
    echo "--- $p ---"
    if has "/data/data/$p/files/root"; then
      echo "  root       $(size_of "/data/data/$p/files/root")   (the prepared iOS system)"
    else
      echo "  root       none"
    fi
    if has "/data/data/$p/files/firmware"; then
      echo "  firmware   $(size_of "/data/data/$p/files/firmware")   (the downloaded firmware)"
    else
      echo "  firmware   none"
    fi
  done
  echo ""
  echo "  the iOS system belongs to one app at a time (Android gives each package its own"
  echo "  user). adopt hands it over, release gives it back."
  ;;

adopt|release)
  need_root
  [ -n "$2" ] || { echo "share-root.sh: $CMD needs a package name"; exit 2; }
  case "$CMD" in
    adopt)   SRC="$OFFICIAL"; DST="$2" ;;
    release) SRC="$2"; DST="$OFFICIAL" ;;
  esac
  [ "$SRC" != "$DST" ] || { echo "share-root.sh: $SRC is already the owner"; exit 1; }
  has "/data/data/$SRC/files/root" \
    || { echo "share-root.sh: $SRC has no prepared iOS system"; exit 1; }
  has "/data/data/$DST" \
    || { echo "share-root.sh: $DST is not installed"; exit 1; }
  if has "/data/data/$DST/files/root"; then
    echo "share-root.sh: $DST already has an iOS system. Move it away first:"
    echo "  adb shell su -c 'mv /data/data/$DST/files/root /data/data/$DST/files/root.old'"
    exit 1
  fi
  UID_="$(user_of "$DST")"
  CTX="$(label_of "$DST")"
  echo "share-root.sh: $SRC -> $DST (the user $UID_, the label $CTX)"
  echo "share-root.sh: moving the files (a rename)"
  R "mkdir -p /data/data/$DST/files"
  R "mv /data/data/$SRC/files/root /data/data/$DST/files/root"
  R "test -d /data/data/$SRC/files/firmware && mv /data/data/$SRC/files/firmware /data/data/$DST/files/firmware || true"
  echo "share-root.sh: giving them to $DST (a chown and a chcon over the whole tree)"
  R "chown -R $UID_:$UID_ /data/data/$DST/files/root"
  R "test -d /data/data/$DST/files/firmware && chown -R $UID_:$UID_ /data/data/$DST/files/firmware || true"
  R "chcon -R $CTX /data/data/$DST/files/root" || true
  R "test -d /data/data/$DST/files/firmware && chcon -R $CTX /data/data/$DST/files/firmware || true"
  echo ""
  echo "share-root.sh: done. $DST has the iOS system now:"
  echo "  root       $(size_of "/data/data/$DST/files/root")"
  echo "  firmware   $(size_of "/data/data/$DST/files/firmware")"
  echo "  it boots it as it is: no download, no preparing again."
  ;;

esac
