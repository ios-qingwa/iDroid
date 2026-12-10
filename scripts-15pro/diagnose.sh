#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Says what the three problems on a Xiaomi 15 Pro are:
#   1. the network: what the guest's stack asked for and what the kernel answered
#   2. the speed: whether the GPU's host started (or iOS is drawing on the CPU)
#   3. the Home swipe: what the navigation mode is, and whether the app took the bottom
set -e
cd "$(dirname "$0")/.."
WS="$(pwd)"
SDK="${ANDROID_HOME:-$HOME/dev/env/android-sdk}"
ADB="$SDK/platform-tools/adb"
PKG=dev.idroid.panel
PROFILE="$WS/device/15pro.env"

[ -x "$ADB" ] || { echo "diagnose.sh: no adb at $ADB"; exit 1; }
DEV="$("$ADB" devices 2>/dev/null | awk 'NR>1 && $2=="device" {print $1; exit}')"
if [ -z "$DEV" ]; then
  echo "diagnose.sh: no device. Connect it and turn on USB debugging."
  exit 1
fi
A() { "$ADB" -s "$DEV" shell "run-as $PKG $*" 2>/dev/null; }

echo "=============================================================="
echo " iDroid 15 Pro 诊断"
echo "=============================================================="
if [ -f "$PROFILE" ]; then
  echo " 设备档案:"
  grep -E '^DEVICE_' "$PROFILE" | sed 's/^/   /'
fi
echo ""

# ---- the version ------------------------------------------------------------------
echo "--- 版本 ---"
"$ADB" -s "$DEV" shell dumpsys package $PKG 2>/dev/null | grep -E "versionName|versionCode" | head -3 | sed 's/^/  /'
echo ""

# ---- the GPU ----------------------------------------------------------------------
echo "--- GPU 渲染状态（卡顿的主因）---"
GPULOG=$(A "cat files/gpu-host.log" 2>/dev/null || true)
if [ -z "$GPULOG" ]; then
  echo "  [!] 没有 gpu-host.log —— GPU host 没有启动，iOS 在用 CPU 软件渲染"
  echo "      CPU 渲染在 120Hz 屏上必然很卡，这是「非常卡」最可能的原因。"
  echo "      官方 APK 自带的 GPU 组件若在你的驱动上起不来，需要给 metal2vulkan"
  echo "      打补丁（见 gpu/patches/），那一步需要 Rust nightly + iOS SDK。"
else
  echo "$GPULOG" | grep -iE "vulkan device|listening on|floor|refus|not support|error" | head -12 | sed 's/^/  /'
  if echo "$GPULOG" | grep -qi "listening on"; then
    echo "  ==> GPU host 已启动：硬件渲染生效。卡顿另有原因（看下面的 CPU 占用）。"
  else
    echo "  ==> GPU host 未就绪：iOS 在用 CPU 软件渲染，这就是卡的原因。"
  fi
fi
echo ""

# ---- the network -------------------------------------------------------------------
echo "--- 网络 ---"
LOG=$(A "cat files/ikernel.log" 2>/dev/null || true)
if [ -z "$LOG" ]; then
  echo "  [!] 没有 ikernel.log —— iOS 还没启动过？打开一次 iDroid 再跑本脚本"
else
  echo "  resolv.conf（注入的 DNS）:"
  A "cat private/etc/resolv.conf" 2>/dev/null | head -5 | sed 's/^/    /'
  A "cat etc/resolv.conf" 2>/dev/null | head -5 | sed 's/^/    /'
  echo ""
  echo "  socket 创建记录（最近 12 条）:"
  echo "$LOG" | grep -E "socket domain|connect family|connectx" | tail -12 | sed 's/^/    /'
  echo ""
  ERR=$(echo "$LOG" | grep -iE "EAFNOSUPPORT|ENOSYS|connectx: errno|socket domain" | tail -8)
  if [ -z "$ERR" ]; then
    echo "  socket 层没有报错"
  else
    echo "  网络相关记录:"
    echo "$ERR" | sed 's/^/    /'
  fi
fi
echo ""

# ---- the processes ------------------------------------------------------------------
echo "--- 进程数限制 ---"
LIM=$("$ADB" -s "$DEV" shell device_config get activity_manager max_phantom_processes 2>/dev/null | tr -d '\r')
echo "  max_phantom_processes = ${LIM:-未知}"
echo ""

# ---- the navigation ------------------------------------------------------------------
echo "--- 手势与导航模式 ---"
"$ADB" -s "$DEV" shell cmd overlay list 2>/dev/null | grep -iE "navbar|gestural" | sed 's/^/  /'
echo "  小白条：底边上滑被系统手势抢走时，iOS 的 Home 上滑就收不到触摸。"
echo "  本 fork 已排除底部手势区并自行识别上滑；若仍无效，"
echo "  开发者选项 → 导航模式改为「三键导航」，底部无手势条即可。"
echo ""

# ---- the CPU --------------------------------------------------------------------------
echo "--- CPU 占用（判断卡顿是否来自 CPU 渲染）---"
"$ADB" -s "$DEV" shell top -n 1 -o PID,CPU,ARGS 2>/dev/null | grep -iE "idroid|SpringBoard|backboardd" | head -8 | sed 's/^/  /'
echo ""

echo "=============================================================="
echo " 诊断完成"
echo "=============================================================="
