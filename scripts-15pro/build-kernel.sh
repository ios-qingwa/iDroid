#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Builds the kernel for Android arm64 into build/android (upstream's scripts/build.sh, with
# the NDK taken from the environment or the newest one that is installed).
set -e
cd "$(dirname "$0")/.."
SDK="${ANDROID_HOME:-$HOME/dev/env/android-sdk}"
NDK="${ANDROID_NDK:-$(ls -d "$SDK"/ndk/* 2>/dev/null | sort -V | tail -1)}"
[ -d "$NDK" ] || { echo "build-kernel.sh: no NDK at $NDK"; exit 1; }
cmake -S . -B build/android -G Ninja -DCMAKE_BUILD_TYPE=RelWithDebInfo \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-33
cmake --build build/android
ls -l build/android/ikernel
