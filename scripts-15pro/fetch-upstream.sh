#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Puts the upstream package (the release v0.8) where the build wants it.
#
# The build takes the GPU path, the Vulkan driver with its hooks, the speaker's
# driver, the guest's daemons (the IPA installer's, the DNS bridge and the camera's
# provider) and, without Go, the firmware's preparation from that package: they are
# the parts that need a Mac (Rust, the iOS SDK) or a Go toolchain to build. The
# package is not in this repository; it is downloaded and checked against the
# release's SHA-256.
#
#   sh scripts-15pro/fetch-upstream.sh
#
# GITHUB_MIRROR can point the download at a mirror (a proxy in front of GitHub), for
# where github.com itself is hard to reach:
#
#   GITHUB_MIRROR=https://gh-proxy.com/ sh scripts-15pro/fetch-upstream.sh
set -e
cd "$(dirname "$0")/.."

VERSION="${UPSTREAM_VERSION:-v0.8}"
NAME="iDroid-${VERSION}.apk"
URL="https://github.com/tiann/iDroid/releases/download/${VERSION}/${NAME}"
OUT="upstream/${NAME}"
MIRROR="${GITHUB_MIRROR:-}"

# The hash of each release's package. A version that is not here has to be added
# with the hash from its release page.
case "$VERSION" in
  v0.8) SHA256="f4846666616cb02c66ad9726ec48fa128c6869a0c5bf2a6d42f516f5e121ad13" ;;
  v0.6) SHA256="a4b7cf4301c6d88008ebff44141356c4bcd71308b04e8a9189c143a6d7a6f31c" ;;
  v0.5) SHA256="6e5079828526072a94c3fdef3dc7671f366d9bcd2f9b557ef8b2d9fefd0860c8" ;;
  v0.4) SHA256="97b92b83d5e005abaaf82fc82d21cccb77fa3340f2cdf9d8c10118683c21f679" ;;
  v0.3) SHA256="e8e0abcc40bfe0822dad0cde993fae8ec86a0676eb906d167b61eb92451100e8" ;;
  v0.2) SHA256="87fd164c9dcd04672d8dcc081437bb1da2a4887e4f30f7d627d8a1bcc45de44d" ;;
  *) echo "fetch-upstream.sh: no known SHA-256 for $VERSION; add it to this script"; exit 1 ;;
esac

mkdir -p upstream

if [ -f "$OUT" ]; then
  have="$(sha256sum "$OUT" 2>/dev/null | cut -d' ' -f1 || shasum -a 256 "$OUT" | cut -d' ' -f1)"
  if [ "$have" = "$SHA256" ]; then
    echo "fetch-upstream.sh: $OUT is already there and is the right one"
    exit 0
  fi
  echo "fetch-upstream.sh: $OUT is not the right one; fetching it again"
  rm -f "$OUT"
fi

try() {
  echo "fetch-upstream.sh: fetching $1"
  if command -v curl >/dev/null 2>&1; then
    curl -L --fail --retry 3 -o "$OUT.part" "$1"
  else
    wget -O "$OUT.part" "$1"
  fi
  mv "$OUT.part" "$OUT"
}

if [ -n "$MIRROR" ]; then
  try "${MIRROR%/}/$URL" || try "$URL"
else
  try "$URL" || try "https://gh-proxy.com/$URL"
fi

have="$(sha256sum "$OUT" | cut -d' ' -f1)"
if [ "$have" != "$SHA256" ]; then
  echo "fetch-upstream.sh: $OUT has the hash $have, not $SHA256"
  rm -f "$OUT"
  exit 1
fi
echo "fetch-upstream.sh: ok -> $OUT"
