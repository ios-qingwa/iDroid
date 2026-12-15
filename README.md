# iDroid for Xiaomi 15 Pro

在 Android 手机上跑真 iOS 的 [iDroid](https://github.com/tiann/iDroid) 专用分支，针对**小米 15 Pro**（Snapdragon 8 Elite / Adreno 830）。

| 问题 | 状态 | 根因 / 现在的状态 |
|---|---|---|
| **无法联网** | ✅ 上游已修，本 fork 补齐 | 上游已把 guest 的 socket 桥到 Android 的（`kernel/bsd_net.cpp`）；但配套的 DNS 守护进程要 iOS SDK 才能编，**不用 Mac 的构建里 DNS 靠本 fork 的 `kernel/resolv.cpp`** |
| **底部小白条无法回 iOS 桌面** | ✅ 本 fork 修复 | Android 手势导航抢走底边上滑，系统手势优先于 App |
| **没有声音** | ✅ 上游 v0.5 已修，v0.8 保留 | 压缩声音（AAC 等）在另一个进程里解码，iOS 连不上它（#491）；上游用 Mach 的 eventlink 与任务身份令牌解决，本 fork 自编内核即得 |
| **iOS 不跟着手机转屏** | ✅ 上游 v0.5 已修，v0.8 保留 | 加速度／陀螺仪／磁力仪与设备运动来自安卓的传感器（#205），要官方 v0.5 的 fwprep 在设备树里建出 HID 服务 |
| **非常卡** | ⚠️ 待实测 | 取决于 GPU 硬渲染是否启动（CPU 软渲染必然卡） |

上游项目：<https://github.com/tiann/iDroid> ｜ 官网：<https://idroid.run>
上游的 README 见 [README.upstream.md](README.upstream.md)。
本仓库遵循上游的 GPL-3.0 许可。

**本仓库是上游的 fork**：上游的完整 git 历史都在，基线是上游的 **v0.8**
（`5513f0f`，2026-12-14 发布；v0.6 之后 201 个提交）。本 fork 在它之上加了自己的内容：
无线（2g-7）与小米 15 Pro 的适配（2h-4）。

---

## 快速开始
iDroid runs an unmodified iOS system on Android — up to the Home Screen and apps — natively
on your phone's arm64 CPU, inside an ordinary app, without root or flashing. There is no CPU
emulation and no hypervisor: a small program, `ikernel`, stands in for Apple's XNU kernel.

> **Work in progress.** Expect rough edges and missing features. iDroid contains no Apple
> software: the app downloads the firmware directly from Apple's servers onto your device.

## Demo

<p align="center">
  <a href="https://youtube.com/shorts/Af5EwiU-crM">
    <img src="https://img.youtube.com/vi/Af5EwiU-crM/maxresdefault.jpg" alt="iOS 27.2 running on Android in an ordinary app" width="600">
  </a>
</p>

<p align="center">
  <a href="https://youtube.com/shorts/Af5EwiU-crM">Watch on YouTube Shorts: iOS 27.2 running on Android in an ordinary app</a>
  · Interactive preview at <a href="https://idroid.run/">idroid.run</a>
</p>

## What it can do

- **Ordinary app, no flashing or root.** Your Android system and data stay untouched.
  Switching away keeps iOS running in the background; force-stopping or uninstalling the app
  shuts it down cleanly.
- **Native speed.** iOS code runs directly on your phone's CPU with no instruction
  translation. After initial setup, iOS boots to the Home Screen in under a minute.
- **Hardware-accelerated graphics (up to 120 FPS).** On supported GPUs, Metal runs on your
  phone's GPU via Vulkan at up to your screen's refresh rate; otherwise iOS falls back to
  CPU rendering.
- **Full-screen touch, gestures, keys, and sound.** Displays edge-to-edge around camera
  cutouts, supports iOS edge swipes (Home, Control Center) and Android volume keys, and
  plays iOS audio through your speaker.
- **Internet access.** iOS apps share your Android device's outbound network connection,
  while internal listening services stay confined to loopback.
- **Install `.ipa` apps.** Share an `.ipa` file to iDroid or open it with *"Install in
  iOS"* to install unencrypted builds onto the Home Screen. (App Store downloads are
  encrypted and will not run.) The same installer accepts IPA-format `.tipa` files.
  For downloads inside iOS, install **iDroid Assistant** in Android settings
  within iDroid, then share a file from Files to iDroid and confirm in iOS.
  This does not provide TrollStore privileges.

## How it works

Android phones and iPhones share the arm64 architecture, so iDroid replaces only the kernel:

- **`ikernel` plays XNU.** Every system call iOS makes is intercepted via `seccomp` and
  answered by `ikernel` (BSD calls, Mach IPC, IOKit, and more).
- **Real processes.** Each iOS process runs as a Linux process inside the app's sandbox,
  sharing kernel state through shared memory.
- **Metal on your GPU.** On supported GPUs, Metal is translated to Vulkan through
  [reims-vgpu](https://github.com/steelbrain/reims-vgpu) and `metal2vulkan`, with CPU
  rendering as fallback.
- **Hardware described, not emulated.** The display, touch, volume keys, speaker, and motion
  sensors (accelerometer, gyroscope, magnetometer, with device motion and which way up the
  phone is held, so the screen turns with it) are exposed directly to iOS as its own devices.

For technical details, see [docs/architecture.md](docs/architecture.md) and
[gpu/README.md](gpu/README.md).

## Requirements

The in-app setup guide checks your device automatically. See
[KNOWN-ISSUES.md](KNOWN-ISSUES.md) for current device and GPU compatibility.

| Requirement | Details |
| --- | --- |
| **Processor** | arm64 with LSE atomics |
| **Kernel** | Linux 4.19+ without pointer authentication. With it, Linux 5.13+ or a kernel with PAC key control backported (e.g. Android 5.10 GKI). |
| **Memory** | 6 GB RAM for iOS, 8 GB recommended. Support for 4 GB is experimental. Enable memory expansion if available. |
| **Free storage** | 50 GB free (less when using a local IPSW file) |
| **GPU** | Optional. Vulkan hardware rendering needs Android 11 or later and a supported GPU. Otherwise iOS draws on the CPU. |
| **Firmware** | iOS 27.2.1 for iPhone 14, downloaded from Apple's servers during setup (Apple's software, under Apple's license; complying with that license is up to you) |

## Getting started

1. Download the latest `iDroid-*.apk` from
   [Releases](https://github.com/tiann/iDroid/releases/latest), install it, and open it.
   Untested builds of the latest code, made at every change, are the
   [beta](https://github.com/tiann/iDroid/releases/tag/beta) pre-release; turn on
   **Settings → Beta builds** to be offered them in the app.
2. Follow the first-run setup guide:
   - **Check device:** checks processor, kernel, memory, storage, and GPU.
   - **Allow processes:** lifts Android's child-process ("phantom process") limit
     (Developer options on Android 13+, ADB on Android 12) and allows background running.
   - **Get firmware:** downloads the required firmware (~11 GB, resumable) from Apple's
     servers, or lets you pick a local IPSW file already on your phone.
   - **Prepare:** unpacks and prepares the firmware on the phone (about two minutes).
3. **Boot iOS.** The first boot takes a few minutes at the Apple logo, like setting up a
   newly restored iPhone. Later boots take under a minute and go straight to the Home Screen
   (there is no lock screen, and the side button does not lock).

### Running in Docker

You can also run iDroid on an `arm64` Linux host (Linux 5.13+) or an Apple Silicon Mac
(via OrbStack, Docker Desktop, or Colima) with at least 8 GB of RAM available to Docker
(on macOS, allocate at least 8 GB to the Docker VM) and ~40 GB free disk:

```sh
git clone <this repo>
cd idroid-15pro

# 1. 上游 v0.8 的官方 APK（提供 GPU 硬渲染组件、扬声器驱动（iOS 与 macOS 各一份）、
#    iOS 与 macOS 侧的守护进程、相机 provider、分享扩展的 App、Vulkan 驱动和固件准备工具）
sh scripts-15pro/fetch-upstream.sh

# 2. 构建（不需要 Mac）
sh scripts-15pro/build-apk.sh

# 3. 装到手机上（USB 已连、已开 USB 调试）
sh scripts-15pro/install.sh

# 4. 看诊断
sh scripts-15pro/diagnose.sh
```

`fetch-upstream.sh` 从上游的 release 下载 **v0.8** 的包并核对它的 SHA-256。GitHub 直连
不通时给它一个镜像：

```sh
GITHUB_MIRROR=https://gh-proxy.com/ sh scripts-15pro/fetch-upstream.sh
```

---

## 换掉官方版，保住它下好的 iOS 文件

本 fork 的包名就是官方版的 `dev.idroid.panel`，但**签名不同**（仓库里那把固定的调试
密钥，见下文「签名」）。Android 不允许签名不同的包互相覆盖，所以装这个包之前，官方版
必须先卸载——而卸载会把它数据目录里的东西一起删掉：

```
/data/data/dev.idroid.panel/files/root        准备好的 iOS 系统（约 20 GB）
/data/data/dev.idroid.panel/files/firmware    下载的固件（约 11 GB）
```

**有 root 的话，这两样可以先挪到安全的地方，装完新包再放回去**，不用重下 11 GB、也不用
重做 20 GB：

```sh
sh scripts-15pro/install.sh          # 里面会自动做这两步
```

`install.sh` 会这么走：

1. 官方版还在、而且它的 iOS 文件都在 → `share-root.sh save`：把 `files/root` 和
   `files/firmware` **改名**挪到 `/data/local/tmp/idroid-ios/`（不在 App 的数据目录里，
   所以卸载不会碰到它）
2. 卸载官方版
3. 装上这个补丁版
4. `share-root.sh restore`：把文件挪回 `/data/data/dev.idroid.panel/files/`，然后
   `chown` + `chcon` 交给新包的用户和 SELinux 标签

也可以自己一步步来：

```sh
sh scripts-15pro/share-root.sh save      # 挪到安全的地方
sh scripts-15pro/share-root.sh status    # 看现在在哪
sh scripts-15pro/share-root.sh restore   # 装好之后挪回来
```

要点：

- **需要 root**（Magisk / KernelSU 的 `su`）。第一次会弹窗授权「Shell」，要同意。
  没有 root 的话官方版的 iOS 文件会被删掉，新包从零开始下载。
- 移动是**改名**（同一个 `/data` 文件系统），不复制 20 GB；剩下的 `chown` + `chcon`
  要走一遍整棵树（20 GB 大概一两分钟）。
- 放回来之后**直接启动现成的 iOS 系统**：App 只看 `files/root/sbin/launchd` 在不在；
  就算要重装固件，下载那一步也会跳过已经存在的成员
  （`FirmwareDownload` 里 `if (file.exists()) continue`）。
- **官方版的包名和这个一样**，所以两个不能同时装；iOS 系统也只能有一个。这是 Android
  每个包一个用户的规矩，不是这个 fork 的限制。

---

## 三个问题的详情

### 1. 联网：上游的网络栈（v0.3 起不用 Mac 也能全用）

上游 `kernel/bsd_net.cpp` 把 guest 的 socket 调用桥到宿主 Android 的 socket：
`socket` / `connect` / `connectx` / `bind` / `listen` / `accept` / `sendto` /
`recvfrom` / `sendmsg` / `recvmsg` / `getsockopt` / `setsockopt` / `shutdown`，
外加 NECP 的桩。宿主的 Wi-Fi、路由因此自然可用。

DNS 上游的做法是给 guest 一个系统调用 `net.idroid.resolve4`，**iOS 里的
`idroid-dns` 守护进程**用它去问 Android 的解析器（`/dev/socket/dnsproxyd`，所以
手机的 Private DNS 也算数）。那个守护进程是 iOS 目标的可执行文件
（`scripts/build-dns.sh` 用 `xcrun -sdk iphoneos clang`），**没有 Mac 编不出来**。

**但官方 v0.3 的包里已经带了这个守护进程**（`assets/daemons/idroid-dns`）——上游是在
Mac 上打的包。所以本 fork 直接取官方包里的那一份，不用 Mac 也拿到了上游的完整 DNS 路径。

另外这个 fork 还留着一条退路：**把手机自己的 DNS 服务器写进 guest 的
`/etc/resolv.conf`**（`kernel/resolv.cpp`）。guest 自己的解析器（mDNSResponder，
经典路径）就有了服务器可问，而那些查询走的是上游桥接过去的 socket。

- 服务器从 `getprop net.dns1..4` 取；没有就读宿主自己的 `/etc/resolv.conf`
  （跳过 `127.0.0.1` 的 stub 解析器——guest 到不了宿主的 loopback）。
- 写在 `/private/etc/resolv.conf`：固件里 `/etc` 是它的软链。
- 固件自己那份 resolv.conf 在就不动它。

两条路都在：守护进程答 Network.framework 的查询，`resolv.conf` 兜住经典路径。
守护进程万一起不来，解析器还有服务器可问。

### 1b. iOS 的「设置」打开后划不动：configd 在等一个 300 秒的超时

iOS 的「设置」App 打开时会调 `SCNetworkInterfaceCopyAll`，它等 configd 的
`State:/Plugin/InterfaceNamer` 这个键变成 `*QUIET*`/`*COMPLETE*`/`*TIMEOUT*`。
configd 的 InterfaceNamer 开机一秒后就写下 `*QUIET*`，然后因为**注册表里没有
`IONetworkStack`** 而卡住：它要一直等到自己的栈超时（`WaitStackTimeout`，默认
**300 秒**）才发布那个键。

于是「设置」的主线程停在 `SCDynamicStoreNotifyWait` 里（线程转储见上游 issue
#123），SpringBoard 和 backboardd 也被同一个 RPC 拖住，**触摸不再派发**：画面还
在，列表却划不动，点哪一行都没反应——上游 issue #145 描述的就是这个。

**修复**：内核开机时像 XNU 那样发布 `IONetworkStack`（挂在 `IOResources` 下，用户
客户端 `IONetworkStackUserClient`）。有它、又没有 `IONetworkInterface` 要命名，
InterfaceNamer 立刻发布那个键。这是上游的 `af44377`（PR #131），**v0.3 里没有**
（本 fork 停在 `bbae61e`），这里 cherry-pick 了过来。效果：设置开机后约 15 秒就能
打开，不用等 5 分钟。

改动只有 `kernel/iokit.cpp` 的 36 行，内核是用 NDK 编的，所以本 fork 自己就带上了。

### 2. 底部小白条：接管 home 手势

Android 的手势导航把「从底边上滑」判给自己的 Home，系统手势优先，App 收不到这个触摸，所以 iOS 的 Home（iOS 里同样是底边上滑）永远触发不了。上游 `MainActivity.java` 只注册了 **back** 手势（把左边缘右滑转成 iOS 的导航栈返回），没有处理 home。

**本 fork 的修复**：

- `MainActivity.excludeBottom()` —— 用 `setSystemGestureExclusionRects` 把屏幕底部一条带子从系统手势中排除，让 App 先收到触摸。带子高度按**系统自己的手势区**来（`WindowInsets.Type.systemGestures()`，取不到就用 24dp，上限 72dp），并且在真正接收触摸的那个 View（`PanelView`）上也设一次
- `PanelView.watchHome()` —— 识别底边上滑（起始在底部 24dp 内、上滑超过 60dp、横向偏移不超过 24dp），合成 iOS 的边缘手势交给 iOS：手指从底边进入再向上移动，这正是 iOS 区分「Home 上滑」和其它触摸的方式

**这一版改掉的一个真 bug**：合成手势以前把**面板的 0..1 比例**当成了**屏幕像素**传下去（`send()` 要的是像素），所以那个「从底边上滑」到了 iOS 那里变成**屏幕顶部的一次点按**（y≈0.0003）。现在归一化和像素分开了（`sendAt()`）。

另外两处：

- 底部的触摸**不再被吞掉**：以前起点落在底部带子里的触摸，DOWN 被面板吃掉、后面又不送给 iOS，iOS 那边等于什么都没发生。现在它照常送给 iOS，只有确认是上滑手势时才先把它取消（免得变成滚动）再交合成手势
- **系统抢走手势时也有兜底**：Android 把手势判给自己的 Home 时，触摸会以 CANCEL 收尾；这时 iOS 同样会收到 Home 手势

**如果仍然不行**：Android 的手势排除有系统上限（底部区域不可完全排除）。改用三键导航（开发者选项 → 导航模式），底部没有手势条，iOS 就能收到完整的上滑。

### 2b. 画面填满屏幕

iOS 画在自己屏幕的形状上（1170×2532，iPhone 14 的面板），手机的屏不是这个形状，于是画面比屏小，上下各留一条黑边（1440×3200 的屏上是上 43px、下 42px），画面再放大 1.23 倍——看起来发软。

内核里那个写死的面板尺寸（`kernel/iokit.cpp` 的 `kPanelWidth/kPanelHeight/kPanelPpi`）不能改：iOS 的缩放倍数由它决定（3 倍），改成别的尺寸 iOS 的整套 UI 比例就变了。

所以改在 App 这一侧（`PanelView.layoutScreen()`）：画面按设置铺满整屏，三种方式：

| 设置 | 做法 | 结果 |
| --- | --- | --- |
| **拉伸铺满**（默认） | 画面拉到整屏大小 | 无黑边；横向被拉宽 2.7% |
| 填满屏幕（裁掉边缘） | 等比放大到盖住整屏 | 无黑边、无变形；左右各裁掉约 19px |
| 居中适应（留黑边） | 原来的做法 | 上下黑边 |

触摸坐标用的是同一个矩形，所以手指落在哪、iOS 看到的就是哪，三种方式都对。

### 2c. 设置页在哪

上游把设置放在**长按桌面图标**的菜单里（`res/xml/shortcuts.xml`），很容易找不到。本 fork 加了一个**桌面上的「设置」图标**（`AndroidManifest.xml` 里的 `activity-alias`），一点就开。

设置里现在有：

- **画面填充方式** —— 上面那三种
- **安装 IPA 文件** —— 选一个 `.ipa` 装进 iOS（上游只支持从文件管理器分享过来）
- **安装应用** —— 选一个文件夹，里面所有 `.ipa` 都列出来，点一下就装（下面 2d 节说的「一键安装」）
- **SwiftUI 用 GPU 绘制** —— 实验开关，默认关（见下面第 3 节）
- **重启 iOS** —— 结束当前系统；回到面板时按现在的设置重新启动（改了上面这些都要重启才生效）

### 2d. 装 IPA 要什么样的包

iOS 27 的 LaunchServices 只给 `installd` 注册 App，而 `installd` 会检查签名。上游在 iOS 里放了一个安装守护进程（`guest/installer/idroid-installd.m`）绕过它：把 App 放进 containermanagerd 的容器，给它数据容器，再让 LaunchServices 重建数据库（它会报告自己容器里的包，于是那个 App 就注册成用户 App 了）。

所以能被装进去的包要满足两条：

| 要求 | 不满足会怎样 |
| --- | --- |
| **没被 App Store 加密**（FairPlay） | 装不进去：这个 iOS 里没有解密的东西 |
| **arm64** | 装不进去：这个 iOS 只跑 arm64 |

**签名不需要**。这不是猜的：guest 的内核对**每一个**可执行文件都报「已验证的平台二进制」
（`kernel/codesign.cpp` 的 `csops`，CS_VALID / CS_PLATFORM_BINARY / CS_SIGNED 全开），
dyld 因此跳过它自己的签名校验；上游那个安装守护进程也只看架构和 FairPlay，不看签名。
（早先本 fork 的预检把「没签名」也当成拦路虎，那是多余的，已经去掉。）

本 fork 在**安卓这一侧**就查那两条（`MachO.java`：读 Mach-O 头和 load commands），装之前先说清楚是哪种问题；装完把 iOS 那边的原因也从日志里读出来提示（`Installer.watchGuest`）。不用等 iOS 弹一个「无法安装」。

**关于「一键安装巨魔」（TrollStore）**：

- **巨魔真正替你做的事，iDroid 里已经有了**：把 App 永久装进去、绕过 `installd`、注册进
  LaunchServices —— 这就是上游那个安装守护进程（`guest/installer/idroid-installd.m`）在做的事。
- **巨魔靠的那个漏洞在用户态**：CoreTrust.framework 的签名校验 bug（CVE-2022-26766），
  只存在于 iOS 15.0–16.6.1 和 17.0。iDroid 跑的**正是官方的 iOS 27.2.1 用户态**
  （CoreTrust、dyld 都是真的，只把内核换成了我们的），那个 bug 在 27.2.1 里已经补掉了。
  所以这里**没有**巨魔可用 —— 但也**不需要**它，因为 iDroid 本来就不查签名。
- **剩下的唯一拦路虎是 FairPlay**：App Store 的包，代码页是用 SEP（安全隔区）里的密钥
  加密的，iDroid 没有 SEP，解不开。这和签名是两回事：**巨魔也不解密**，它只管签名。

能装的是**未加密的 IPA**：Xcode 里 Build 时把 Signing 选成 "Sign to Run Locally" 自己构建的，
从越狱机器上导出的脱壳包，或者第三方站点的未加密版。

**为什么不能在 iDroid 里加一个「自动砸壳」**（这是常见的问题，答案不在实现难度上）：

- FairPlay 的密钥在 **SEP（安全隔区）**里，那是一块独立的硬件。App Store 下载的 IPA 里
  放的是**用下载那台设备的密钥加密过的 app key**（`sinf` 原子）。
- iDroid 的这个 iOS **没有 SEP**：上游自己的内核注释就写着 "there is no SEP here"
  （`kernel/iokit.cpp` 里 `AppleSEPManager` 只是个空壳）。
- 所以就算把 SEP 模拟出来（那本身就是一个大工程），手里也只有「某台越狱 iPhone 的设备密钥」
  才能解开对应的 IPA —— 密钥是**跟设备绑定的**，不是跟账号绑定的。

**已核实的事实**：`ipatool`（`majd/ipatool`，有 Windows 版）从 App Store 下载的包
**仍然是加密的**。它的 `pkg/appstore/appstore_replicate_sinf.go` 做的是**复制 `sinf`
密钥块**（为了让下载的包能在买过这个应用的那台设备上装上），不是解密。所以
「用 ipatool 下载」不等于「脱壳」。

本 fork 在 App 里能做的已经做了：**装之前先读 Mach-O 头**，看得出这个包是加密了还是
没有、是 arm64 还是别的架构，并且**报出包里的哪个可执行文件被加密**
（`Payload/xxx.app/xxx`），省得反复试。真正的脱壳只能在外面做。

**本 fork 给的替代**：设置里新增「**安装应用**」页——选一个文件夹（比如「下载」），里面所有 `.ipa` 会列出来，**点一下就装进 iOS**，不用每次都走文件选择器。同一页把巨魔为什么不行、什么样的包能装写在明面上。


### 2e. 全屏时不要调出安卓的系统栏

App 自己会把状态栏和导航栏藏起来（`MainActivity.onWindowFocusChanged` 里的
`WindowInsetsController.hide`），但**从屏幕顶端或底端往里滑，系统还是会把它们带回来**——
那个手势归系统管，App 拦不住。

**上游在 2026-12-11 也修了这一条**（`b70ce2a`，issue #164「harden API-aware fullscreen
immersive mode」），本 fork 已经带过来：系统栏被滑出来之后**很快（0.25 秒）自动重新隐藏**
（`MainActivity` 的 `installBarsInsetsListener` + `hideSystemBars`），而不是像
以前那样一直留着；显示区域也改成 API 30 以上的 `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS`，
让 iOS 的状态栏顶到刘海里。

同一个提交还改了**两侧的系统手势**：iOS 显示着的时候，屏幕左右边中间各 200dp
（Android 每条边的上限）从系统的返回手势里排除掉，iOS 没起来的时候取消排除，
这样安卓的返回手势仍然能退出任务。这个排除列表和本 fork 底部那条带
（底部上滑是 iOS 的 Home）**合成了一个列表**：两边各自设置会互相顶掉，只有最后一次算数。

**这一条到此为止**：让系统的边缘手势**完全不叫出系统栏**，只有系统自己那个隐藏开关
（`policy_control` 的 `immersive.full`）做得到，而**各家 ROM 自己决定认不认**——
小米／HyperOS 这类常常只认一半甚至不认（本机实测：策略确实写进去了，栏照样被滑出来）。
App 没有别的办法，所以**不再提供这个开关**：设置里没有这一项，不给一个在这台手机上
不起作用的东西留入口。

装上之后要确认三件事：iOS 显示着的时候从顶部或底端往里滑，系统栏还会不会被带出来
（带出来的话很快会自己回去）；左右边中间那两条返回手势是不是还给安卓（iOS 没起来时）；
iOS 的画面是不是顶到了刘海里（`LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS`）。

### 2f. iOS 里的电量读不出来：根因与修法

**根因不在内核，在那份复用的固件准备程序里。**

iOS 的状态栏里的电量，是从 IOKit 注册表里的 `AppleSmartBattery` 这个服务读的
（越狱工具改电量的做法就是改它的 `CurrentCapacity` / `MaxCapacity`）。那个节点
**是上游在 v0.3 之后才加的**（提交 `bbae61e`，issue #107），写在
`tools/fwprep/registry.go` 的 `batteryService()` 里，由 `fwprep`（Go）写进 root 的
`registry.bin`。

这个 fork 复用官方 v0.3 的 `libfwprep.so`（本机没有 Go，重编不了），而 **v0.3 的
那个 `libfwprep.so` 里没有电池节点** —— 于是 root 的 `registry.bin` 里没有
`AppleSmartBattery`，内核里 `g_battery` 一直是 -1，`read_battery()` 从来没被调用过，
guest 也就永远读不到电量。**内核侧的电池链（`kernel/battery.cpp`、
`kernel/hostlink.cpp` 的电池 socket、`app/.../BatteryLink.java`）本来就是齐的**，
缺的就是注册表里那个节点。

**修法**：像 `add_network_stack()` 那样，**在内核里补出这个节点**——根的注册表里没有
就自己建一个（`kernel/iokit.cpp` 的 `add_battery_service()`），挂在平台专家节点下面，
名字、类、类链（`AppleSmartBattery` → `IOPMPowerSource` → …）和
`tools/fwprep/registry.go` 里的 `batteryService()` 一模一样。这样**用旧 fwprep 准备好的
root 也能用**，不用重做 root、不用重编 Go。

顺带加固的：

- **首发读数**：内核等第一份读数的窗口从 2 秒放宽到 5 秒（App 的 `BatteryLink` 在
  自己的进程里读手机的电池，要等它连上来），App 侧重连的间隔从 1 秒缩到 200 毫秒。
- **`AppleSmartBatteryManagerUserClient`**：powerd 会先打开电池的 user client，
  现在内核认它了（`accepting()`），不再回 `kIOReturnUnsupported`。
- **留证**：内核会打 `ikernel: battery: 87%, on battery, ...` 和
  `ikernel: IOKit registry: the battery service is added (the root's own has none)`，
  装完把日志（设置 → 分享日志）发回来就能确认这条链通没通。

**实测（2026-12-11，小米 15 Pro，装 0.3-26 / 0.3-32）**：这条链是真的通了。

```
ikernel: battery: 100%, on battery, status 3, 4208 mV, -1531 mA, 5677 mAh, 5 cycles
ikernel: the battery's properties are read (AppleSmartBattery (AppleSmartBattery))
ikernel: IOKit interest: IOGeneralInterest on AppleSmartBattery (AppleSmartBattery)
```

**iOS 的状态栏右上角已经显示绿色的电池图标和百分比**（截图确认：0.3-32 上是「97%」，
和当时手机自己的电量对得上）。也就是说 `AppleSmartBattery` 这个节点在 guest 里是活的：
powerd 注册了对它的兴趣通知，属性被读到，状态栏照着画。

### 2g. 本机的 WiFi / 蓝牙 / 亮度 / 运营商信号：链路通了，guest 里有没有读者是实测出来的

guest 里的 iOS 要能读本机的状态，靠的是两段：

1. **安卓这一侧读到状态** —— App 已经把本机的 WiFi（开关、信号 dBm、格数、名字）、
   蓝牙（开关）、亮度（百分比）、运营商（名字；普通 App 读不到就用 root 的
   `getprop gsm.operator.alpha`）读出来，**跟着电池那份记录一起发给内核**
   （`app/.../BatteryLink.java`，记录从 40 字节变成 128 字节，见 `kernel/hostlink.h`）。
2. **内核把它交给 guest** —— 内核存着，并打进日志：

   ```
   ikernel: phone state: wifi 1 (-46 dBm, 4 of 4, ""), bluetooth 2, brightness 7%, signal -1 of 4, carrier "中国移动"
   ```

**第 2 段缺的是 guest 用什么名字去读这些值。这个不能猜**——iOS 的框架各读各的，
名字是 Apple 私有的。所以内核把 guest 询问过、但注册表里没有的**属性名**逐个写进
`ikernel.log`（`kernel/iokit.cpp` 的 `note_wanted()`，每个名字每个节点只写一次），
然后拿真机日志数了一遍（小米 15 Pro，0.3-32）：

- guest 一共问了 **132 个**注册表里没有的名字；
- **其中没有任何一个**和 WiFi / AirPort / SSID / 蓝牙 / 蜂窝 / 信号有关；
- 与显示有关的消费者是有的：`disp0`（`IOMobileFramebufferShim`）被问了 **70 个**属性
  （`DisplayAttributes`、`ColorElements`、`IOMFB*` 一大堆，还有 `Brightness_Scale`）；
  `core-brightness` 被问了 `use-multi-curves`、`grimaldi-sampling-strategy`、
  `hid-service-matching-mask`；`als`（环境光）被问了 `als-colorCfg`、`noMultiColorSupport`。

**结论**：**guest 里没有 WiFi / 蓝牙 / 信号的读者**。不是键名猜错了，是那几套守护进程
根本没起来——`tools/fwprep/registry.go` 故意删掉了设备树里的 `wlan` 和 `baseband` 节点，
`launchd.go` 也把 `wifid`／`bluetoothd`／`CommCenter` 关掉了，因为没有硬件它们会一直
重试、拖慢开机。所以「状态栏右上角那个 WiFi 图标亮起来」和「设置里列出周围的 WiFi」
是两回事：前者要框架读得到状态（得先有那套服务），后者要真的模拟出 WiFi 硬件
（`wifid` 要有真正的 802.11 传输层，量级大得多）。**这是模拟硬件的活，不是补一个键名的活。**

**亮度是唯一有读者的**（guest 真的在问 `disp0` 和 `core-brightness`），所以这一条还在
往下做，做法还是「先量再改」。这一版内核加了三样测量：

- **开机时把设备树自己对这几个节点说的话原样写进日志**：`ikernel: DT disp0
  (IOMobileFramebufferShim, plane 2): N properties`，然后每个属性一行
  （`ikernel: DT core-brightness: use-multi-curves = ...`）；
- **guest 打开过 user client 的服务列出来**（每个服务一行）：
  `ikernel: IOKit user client: <名字> (<类>) type <类型>`；
- **guest 在这些节点上的调用连同实参写下来**：`ikernel: IOKit call: IOMobileFramebufferShim
  (disp0) selector 27 scalars[ 1 ] in 0 bytes ... out 3084/0`。同一个调用最多写 64 次，
  免得每帧都调的调用把日志撑爆。

### 2g-2. 亮度的根因：guest 里没有 `AppleARMBacklight` 这个服务

**iOS 的亮度是怎么调的（公开逆向结论，K90 项目的调研，2026-11-02）**：

> 控制中心和「设置」把 **0~1 的浮点数**交给 `BKSDisplayBrightnessSet`，发到
> `com.apple.backboard.hid.services`，在 backboardd 里由 **CoreBrightness 的 `BLControl`**
> 处理。`-[BLControl findBacklight]` 按 `{IOPropertyMatch:{backlight-control:true}}`
> 匹配服务，匹配到的服务若 `IOObjectConformsTo(…, "AppleARMBacklight")` 就当成内置显示。
> **iOS 26 的每一条调亮度路径最后都落到三个键之一**：`AppleARMBacklight` 服务上的
> `brightness` 与 `brightness-nits`，以及 `IOMobileFramebuffer` 上的
> `IOMFBBrightnessLevel`（单位是**尼特 × 65536**，值变化时才写）。

对照我们的注册表，**三样都不在**：

- **没有 `AppleARMBacklight` 这个服务**（只有设备树里的 `core-brightness`、`backlight`
  这两个 DT 节点，类只是 `IOService`，`IOObjectConformsTo` 不通过）；
- 内核的 `set_properties`（MIG 2828 / 2821）**原来是直接丢掉的**（`out.u32(0)`），
  guest 写的值一个都没接住；
- `disp0` 上没有 `Brightness_Scale`（guest 读它，读不到）。

**所以滑块一动 nothing：guest 连写给谁都不确定，写了也没人接。** 修法：

1. **内核补出 `AppleARMBacklight` 服务**（和电池节点一个路子，在内核里建，所以旧 root
   直接能用）：类链 `AppleARMBacklight` → `IOService` → …，属性 `backlight-control` =
   true、`brightness`、`brightness-nits`。
2. **接住 guest 写的属性**：`set_properties` / `connect_set_properties` 的字典被读出来，
   里面的 `brightness` / `brightness-nits` / `IOMFBBrightnessLevel` / `Brightness_Scale`
   被记下（**写回它写的那服务**，guest 再读时读到的就是自己写的），同时
   **换算成手机屏幕的千分比**告诉宿主。
3. **宿主照做**：面板链路上多一条 `IDBR` 记录（千分比），App 收到后设窗口的
   `screenBrightness` —— 手机这块屏是这里唯一的光，**iOS 的滑块说了算**。

**单位是量出来的，不是猜的**：每个值都按它来的键名换算（`brightness` 是 0~1 的 float，
`brightness-nits` 是尼特，`IOMFBBrightnessLevel` / `Brightness_Scale` 是 65536 分之一尼特），
换算规则和值本身都写进日志（`ikernel: the brightness is 62% (IOMFBBrightnessLevel)`），
对不上时看日志就能改，不用再猜。

顺带把 `Reader` 的读加了边界检查：字典不是按预期的样子来时，不能读过头。

**这一版（`708afbe` 起）把上面第 1~3 步整个退回去了，屏幕回到官方的样子。**

用户实测：**每次打开 iDroid，屏幕都是暗的**。这条链就是原因：guest 写的亮度被换算成
千分比，宿主把它设成**窗口级**的 `screenBrightness`
（`WindowManager.LayoutParams.screenBrightness`），而 guest 刚起来时说的那个亮度
并不是手机自己的亮度——于是每次打开都暗。

退掉的东西：

| 退掉 | 在哪 |
| --- | --- |
| `AppleARMBacklight` 服务（连 `IODisplayParameters`、面板自己的数、标定表） | `kernel/iokit.cpp` 的 `add_backlight_service()` |
| 读 guest 写的亮度（`brightness` / `backlight-level` / `brightness-nits` / `IOMFBBrightnessLevel`）和它的换算 | 同文件的 `brightness_of()`、`take_properties()`、`panel_max_nits()` |
| 面板链路上的 `IDBR` 记录（千分比） | `kernel/hostlink.cpp`（`kBrightnessMagic`）、`kernel/hostlink.h` |
| App 把窗口亮度设成 iOS 说的那个值 | `app/.../PanelLink.java`（`onBrightness`）、`app/.../PanelView.java`（`screenBrightness`） |

`set_properties` 也回到官方的样子：只回一个 0，不读 guest 写了什么。

**现在的行为和官方 v0.4 一样**：屏幕的光是 Android 的亮度，iOS 的亮度滑块**不再动**这块屏
（要让滑块动，先得把「guest 说的亮度」和「手机的亮度」分清楚，那是另一件事）。
量它的尺子没丢：设备树的 `backlight` / `core-brightness` 节点还在注册表里，
`note_wanted()` 还在记 guest 问过而没有的属性名，将来要重做这件事时读的是同一份日志。

### 2g-3. 0.3-37 把 iOS 弄崩了：根因和修法

**现象**（用户 2026-12-11 09:39 的日志，0.3-37）：iOS 起不来。`ikernel.log` 里
**backboardd 连续三次 SIGSEGV**（pid 35/75/82，同一个 pc `0x25a65f318`，`x0 = 0`），
随后 SpringBoard abort：

```
*** Terminating app due to uncaught exception 'NSInternalInconsistencyException',
reason: 'failed to decode return value for statesForPredicate:descriptor:error:'
```

**根因是 0.3-37 自己加的那个背光服务**。三次崩溃的**前一行**都是同一句：

```
ikernel: IOKit wants: IODisplayParameters of AppleARMBacklight (AppleARMBacklight)
```

也就是说：guest 找到了我们新建的 `AppleARMBacklight`（靠 `backlight-control` 匹配上的），
来问它 `IODisplayParameters`，**我们没有这个属性**，CoreBrightness 拿到 NULL，
backboardd 在 NULL 上踩了空。对照 0.3-32 的日志（937 行）**一条 fault 都没有**。

**这个服务该长什么样，不是猜的**，是照着公开逆向结论和参考实现改的：

- `backlight-control` = true（guest 靠它匹配，参考实现也是这么写的）；
- **`IODisplayParameters` = `{ "brightness": { "min": 0, "max": 65536, "value": 32768 } }`**
  （数值是 32 位的；参考实现 `MiniAppleARMBacklight.cpp` 就是这么发布的）——
  **这一条是 0.3-37 缺的，也是崩溃的直接原因**；
- **设备树里本来就有面板自己的那套数**：`backlight` 节点 57 个属性
  （`backlight-marketing-table`、`user-accessible-max-nits`（850 尼特）、`LmaxProduct`
  （1200 尼特）、`LmidProduct`、`LminProduct`、`max-nit-value`、`DBVMax`/`DBVMin`…）。
  这些数**整个搬进服务里**，guest 问服务还是问设备树，答的都是同一份；
- **`backlight-calibration-parameters`**：新背光架构要的九个数（每个是值 × 65536），
  用面板自己的数填（参考实现里少一个数，backboardd 就会读到一个 NULL）；
- **user client 一律不开**：参考实现的 `newUserClient` 返回 `kIOReturnUnsupported`，
  我们这里也把它从「接受的 client」里去掉；
- **不再改 `disp0` 的 `Brightness_Scale`**：设备树里本来就有（15000.0），
  0.3-37 把它改成了自己的值，那是不该动的。

**顺带查清了一件一直卡着的事：guest 写的亮度值以前根本没送到我们手上。**

XNU 的 IOKit 定义（`osfmk/device/device.defs`，iokit 子系统基址 2800）写着：

```
type io_buf_ptr_t = ^array[] of MACH_MSG_TYPE_INTEGER_8;
routine io_registry_entry_set_properties(
    registry_entry : io_object_t;
    in  properties : io_buf_ptr_t, physicalcopy;
    out result : kern_return_t);
```

`physicalcopy` 的数组**放不进消息里**，它跟着消息走，在**一个描述符**里说清
「在哪个地址、多长」。而我们的消息解析器**把描述符直接跳过了**——所以字典一直在
那儿，我们从来没看见过（0.3-37 的日志里只有一句
`set_properties: 4 bytes that are not a dictionary`）。

现在描述符里的**地址和长度被留下来**（`kernel/mig.h` 的 `ool_addr`/`ool_size`），
字节从发出方自己的内存里读出来，再按 Apple 的 XML 格式（`OSUnserializeXML` 认的那一种：
`<?xml?>` 包装、`<plist>` 包装、`<integer size="32">`）解析。读不出来时，
**来的字节原样写进日志**（十六进制 + 文本），下一次就能照着改。

**换算的单位也改了**：`backlight-level` 和 `brightness` 是滑块自己的刻度
（0~65536，`0x8000` 是一半）；`brightness-nits` / `IOMFBBrightnessLevel` 是尼特
（新架构给的是 16.16）；`DisplayBrightness` 是滑块的位置、不是亮度，**不拿来调屏**；
`Brightness_Scale` 是刻度、不是亮度，也不拿来调屏。

### 2g-4. 装不上 App：把「为什么」从 toast 变成对话框

App Store 加密（FairPlay）的包在这台机器上**解不开**（没有 SEP，密钥在硬件里），
这条早就写在 README 里，但它是**一条 toast**：那么长一段字，还没读完就没了，
于是用户看到的就是「装不上」。现在它是一个**对话框**（带标题、可以选中复制），
把三条可行的路子（Xcode 自己构建／越狱机脱壳导出／现成的已脱壳包）摆在那里。

### 2g-5. WiFi：把「本机正在用的这个网络」显示出来（这一版做了什么）

**先说这一版不做的是什么。** 它**不做**「设置里列出周围的 WiFi」「能连能断」——
那要真的模拟一块无线芯片（`wifid` 要有真正的 802.11 传输层，`airportd` 要能扫描），
上游是**故意**不做的：`tools/fwprep/registry.go` 删掉设备树里的 `wlan` 节点，
`launchd.go` 把 `wifid` 关掉——没有芯片时那些服务只会一直重试、拖慢开机。

它做的是更基本、也更贴近「状态栏右上角那个图标」的那件事：
**让 iOS 知道本机正连着一个 WiFi 网络，并且知道那是哪个网络。**
网络本来就通（走手机的协议栈，DNS 由本 fork 的 resolver 转发），
缺的是 **guest 侧那一层「这是一个 WiFi 接口」**。

**根因有三个，都能核实：**

1. **guest 的注册表里根本没有网络接口节点。**
   `kernel/iokit.cpp` 的 `add_network_stack()` 里自己写着：
   *"With the service and no IONetworkInterface to name, the key comes at once"*。
   iOS 的 `SCNetworkInterfaceCopyAll`（设置里的 WiFi 页、状态栏的图标）枚举的是
   **符合 `IONetworkInterface` 的服务**，而这里一个都没有——接口只是内核 NECP 里的
   一个虚构（`kernel/bsd_net.cpp`），没有自己的注册表条目。
2. **NECP 的接口列表里，类型和标志都填反了。**
   上游给 `en0` 填的类型是 **3**、标志是 **0x1400**；给 `lo0` 填的类型是 **1**。
   类型用的是 Apple 自己的 `nw_interface_type_t`
   （`Network.framework/Headers/interface.h`：other 0、**WiFi 1**、cellular 2、**wired 3**、
   loopback 4），于是上游等于在说「**本机的网络是一根网线，回环才是 WiFi**」——
   两个正好是对方的。标志用的是内核的 `IFF_*`（`usr/include/net/if.h`：`IFF_UP` 0x1、
   `IFF_RUNNING` 0x40、`IFF_BROADCAST` 0x2、`IFF_MULTICAST` 0x8000、`IFF_LINK0` 0x1000），
   而 0x1400 里**既没有 `IFF_UP` 也没有 `IFF_RUNNING`**——接口是「断的」。
3. **手机的 WiFi 名字从来没到过 guest。**
   安卓侧一直在读（`BatteryLink.java`），但 Android 对没有定位权限的 App 隐藏 SSID，
   `getSSID()` 返回 `<unknown ssid>`（上一份真机日志里那一行确实是 `wifi 1 (-46 dBm,
   4 of 4, "")`，名字是空的）；内核那边 `battery.cpp` 只把它打进日志，
   `iokit.cpp` 的 `read_battery()` 只把电池的键盖到 `AppleSmartBattery` 上。

**这一版改了什么：**

| 改哪 | 改什么 |
| --- | --- |
| `kernel/iokit.cpp`（`add_network_interface()`，新） | 在 `IOResources` 下补一个 `IO80211Interface` 节点（类链 `IO80211Interface` → `IONetworkInterface` → `IOInterface` → `IOService` → `IORegistryEntry` → `OSObject`），属性有 `IOClass`／`IOMatchCategory`／`BSD Name`=en0／`IOInterfaceNamePrefix`=en／`IOPrimaryInterface`=true，外加 `SSID_STR`／`SSID`／`RSSI` |
| `kernel/iokit.cpp`（`read_wifi()`，新） | 读属性时把这三个键按手机当前的状态盖上去：`SSID_STR` 是 guest 的 CurrentNetworkInfo 用的那个名字，`SSID` 是同样的字节，`RSSI` 是 dBm（32 位，保留负号） |
| `kernel/bsd_net.cpp` | NECP 的接口列表：`en0` 的类型从 3（wired）改成 **1（WiFi）**，标志从 0x1400 改成 **0x9043**（UP｜RUNNING｜BROADCAST｜MULTICAST｜LINK0）；`lo0` 的类型从 1 改成 **4（loopback）** |
| `kernel/netif.h`（新） | 这两个数的来龙去脉，以及还能从设备上改的办法 |
| `kernel/main.cpp` | 新增 `--wifi-if-type N`／`--wifi-if-flags M`：类型到底用 framework 的编号（1）还是注册表的编号（71）没法在这里核实，做成参数，猜错了在设备上改就行，不用重编 |
| `app/.../BatteryLink.java` | 名字改用 root 读（`iw dev wlan0 link` → `cmd wifi status` → `dumpsys wifi`），在单独的线程上问，不占 App 自己的 |

**装上以后要看什么（这一版还没在真机上跑过）：**

- `ikernel.log` 里找 `ikernel: IOKit registry: the network interface is added (en0, a
  Wi-Fi one)`——节点建起来了；
- 找 `ikernel: the network interface's properties are read (...)`——guest 真的在读它；
- 找 `ikernel: IOKit wants: <名字> of en0 (IO80211Interface)`——**guest 问过、注册表里
  没有的名字**，那才是下一步该补什么键的依据（`note_wanted()` 每个名字每个节点只写一次）；
- 找 `ikernel: phone state: wifi 1 (-46 dBm, 4 of 4, "你的WiFi名字")`——安卓侧的名字读到了。

**状态栏那个图标能不能亮，现在还不能保证**：接口节点和类型/标志是能做的部分，
剩下的要看 guest 实际读什么。上面的 `IOKit wants` 那几行就是量它的尺子。

**蓝牙这一版只写文档，不做。** 根因和 WiFi 同源：
`tools/fwprep/registry.go` 删掉 `wlan` 节点，`launchd.go` 把 `wifid`、`bluetoothd`、
`WirelessRadioManager` 归在「会在 `bootstrap_look_up` 上死循环」那一类
（`launchdCoreKeepLabels`，`tools/fwprep/launchd.go:292-333`）；
设备树里 `bluetooth`（`compatible = "bluetooth,n8"`）、`mapper-apcie2-bt`、`btm`、
`bluetooth-pcie` 这些节点**在**，但**没有驱动**：没有 HCI 传输层，iOS 的蓝牙栈绑不上。
上一份真机日志里 1075 条 `IOKit wants` 中，关于 wlan/bt 节点的只有一条
`aud-early-boot-critical`（通用音频属性）——**guest 里没有任何人在读蓝牙的状态**。
蓝牙要的是「模拟一个蓝牙控制器」（HCI 传输 + iOS 蓝牙栈能绑上去），
比 WiFi 的「显示这一层」大得多，所以留到以后。

**运营商信号上游也是故意不做的**（`registry.go:437-440` 删掉 `baseband` 节点）：
没有基带时 telephony 栈会按「只有 WiFi 的设备」回答，多填反而让 guest 以为有蜂窝网。

### 2g-6. iOS 里的 Wi-Fi／蓝牙开关：根因，和这一版做的（0.4-4）

**要的是「设置里的 Wi-Fi 和蓝牙开关真的能打开」。这一版把根因查实了，也把能做的
部分做掉了；「Apple 的无线栈真的起来」这最后一步要一份设备上的日志。下面是事实。**

**根因（一句话）：guest 里的 iOS 没有 Apple 的无线驱动，所以它的无线栈根本没起来，
设置里的开关也就没有东西可谈。** 三条实测：

1. **这个 guest 不装载任何 kext。** 本项目放进 guest 的东西全是用户态的：
   `idroid-dns`（守护进程）、`guest/audio`（CoreAudio 的插件）、
   `guest/camera`（MediaCapture 的 provider）、`guest/installer`（安装器）。
   而 Apple 的 WLAN／蓝牙驱动（`AppleBCMWLAN.kext` 之类）是 **kext**，
   `kernel/` 里也没有装 kext 的地方（`kext_request` 只出现在 MIG 的名字表里）。
   ⇒ **驱动不存在，栈就绑不上。**
2. **fwprep 是故意这样的**（`tools/fwprep/registry.go:494-501`）：删掉设备树的 `wlan`
   节点，好让「查找 wifid 的服务」**立刻失败**，而不是让客户端永远等一个不来的芯片；
   `launchd.go:321-323` 又把 `wifid`／`bluetoothd`／`WirelessRadioManager` 留在
   `launchdCoreKeepLabels`（照旧启动），它们因此一直在等一个控制器。
3. **guest 真的什么都没在读**（上一份真机日志 `logs-0938/ikernel.log`）：
   - 119 个不同的「问过、但注册表里没有」的属性名里，**没有一个和无线有关**；
   - guest 打开过的服务一共 15 个（APFS、KeyStore、SMC、显示、GPU、HID、网络栈、
     电池……），**没有一个是无线控制器**；
   - 设备树里的 `bluetooth`（`compatible = "bluetooth,n8"`）**在**，
     可 guest 对它只问过一个通用音频属性 `aud-early-boot-critical`。

**这一版做了什么：**

| 改哪 | 改什么 |
| --- | --- |
| `kernel/iokit.cpp`（`note_match()`，新） | **「guest 匹配了什么」这行日志变成常开的**（原来只有 `--log missing` 才有）：`ikernel: IOKit match: {…} -> N`。这是量无线那条路的尺子 |
| `kernel/iokit.cpp`（`add_wireless()`，新） | 补出**无线控制器**。类名不是猜的：**App 从 guest 自己的框架里读出来**（`Apple80211`、`CoreWLAN`、`WirelessRadioManager`、`IOBluetooth` 这些框架的字符串），写进 `files/wireless.txt`，内核照着发布；再把设备树里被 fwprep 删掉的 `wlan` 节点放回去。**只有在真的找到控制器时才放回去**——只有节点没有控制器的话，wifid 只会空等（上游删它的理由） |
| `kernel/iokit.cpp`（`read_wireless()`，新） | 控制器上的属性按手机现在的状态给：`PowerState`（无线开关）、`SSID_STR`／`SSID`／`RSSI` |
| `kernel/main.cpp` | 新增 `--no-wireless`：不发布这些东西，guest 回到原来的样子（开关死掉，但不挂） |
| `app/.../Wireless.java`（新） | 扫 guest 的框架找控制器的类名并写给内核（**固件装好时扫一次就缓存下来**，不是每次开机都扫）；**真的开关手机自己的无线**（`svc wifi enable/disable`、`cmd bluetooth_manager enable/disable`，root）；把框架的字符串和 guest 的 kext 清单交给日志 |
| `app/.../SettingsActivity.java` | 设置页多两行：**Wi-Fi** 和 **蓝牙**。点一下就开关手机自己的无线，行里显示现在的状态 |
| `app/.../LogShare.java` | 分享的日志里多三样：guest 无线框架的**字符串**（类名和选择子都在里面）、guest 的 **kext 清单**、guest 自己的日志 |

**在真机上要看什么（这一版还没在真机上跑过）：**

- `ikernel: IOKit registry: the wifi controller is added (<类名>)` —— 控制器建起来了，
  **类名是 guest 自己的框架里的那个**（蓝牙的那行是 `the bluetooth controller is added`）；
- `ikernel: IOKit registry: no radio controller was found for the guest` —— **guest 的框架里
  没有可以当控制器的类名**。这时设备树的 `wlan` 节点**不放回去**（只有节点没有控制器的话，
  wifid 只会空等，那正是上游删掉它的理由）。扫到了什么，看分享的日志里的 `guest-wireless.txt`；
- `ikernel: IOKit registry: the device tree's wlan node is added` —— 节点放回去了，
  guest 的 `wifid` 该起来了；
- `ikernel: IOKit user client: <名字> (<类名>) type N` —— **guest 真的打开了那个控制器**。
  这一行是关键：guest 肯打开它，说明它找对了；
- `ikernel: IOKit call: <类名> selector N …` —— guest 对它说了什么
  （Apple 私有的选择子就在这里，照着能实现；带名字的那行是
  `ikernel: IOKit call: <类名> (<名字>) selector N scalars[…] …`）；
- `ikernel: IOKit wants: <名字> of <控制器> (<类名>)` —— 它要哪些属性、而我们没有；
- 分享的日志里 `guest-wireless.txt`：所有候选的类名（**这一份不用等设备回传**，
  下一版就能把发布的名字收窄成一个）；`guest-extensions.txt`：guest 里到底有没有
  Apple 的无线 kext。

**还差一步**：Apple 的无线栈起来之后，它对控制器说的是 Apple **私有**的选择子
（4 字节的 IOCTL）。内核现在把它们**记下来**（上面 `IOKit call:` 那几行），
照着实现，开关就真的动。这一步要设备上的日志，所以这一版先把它量出来。

### 2g-7. iOS 里的 Wi-Fi／蓝牙开关（0.4-5）：guest 是按**名字**找控制器的

**0.4-4 的方向错了，这一版改过来。** 0.4-4 那份真机日志（`logs-1905`）把话说清楚了：

- guest 的框架是**按名字**在注册表里找无线控制器的，不是按类名：
  `IONameMatch: wlan`（18 次）、`IONameMatch: centauri`（18 次）、
  `IONameMatch: bluetooth`（24 次，它找到了设备树里那个 `bluetooth` 节点）、
  `IONameMatch: marconi-bt`（24 次）。
  ⇒ **0.4-4 按类名发布控制器，guest 一次也没找到过**——这就是「打开开关没有列表、
  退出再进去又变成关闭」的原因：它连控制器都没找到，页面能翻开关，但背后没有东西。
- App 那边的扫描其实**什么都没读到**：路径被拼了两遍
  （`.../files/root/data/user/0/.../files/root/System/...`），读的是不存在的地方。
  ⇒ 内核记的是 `no radio controller was found for the guest`。

这一版做的：

| 改哪 | 改什么 |
| --- | --- |
| `kernel/iokit.cpp`（`add_wireless()`，重写） | **按 guest 用的名字发布两个无线控制器**：Wi-Fi 叫 `wlan`（别名 `centauri`），蓝牙叫 `bluetooth`（别名 `marconi-bt`，就是设备树里那个节点，现在它是个控制器了）。类名还是从 guest 自己的框架里读，读不到就用默认值 |
| `kernel/iokit.cpp`（`name_matches()`） | 别名也算名字：guest 用 `centauri`／`marconi-bt` 找，也能找到同一个控制器 |
| `kernel/iokit.cpp`（`wireless_method()`，新） | **实现 guest 的 Apple 私有请求**：请求号是 Apple SDK 里那套（`POWER=19`、`SCAN_REQ=10`、`SCAN_RESULT=11`、`STATE=13`、`RSSI=16`、`CARD_CAPABILITIES=12`…，itlwm 那份 `apple80211_ioctl.h` 里就是这些数与结构）。答的是手机的实情：开关、状态、信号、噪声、网卡能做什么，以及**手机附近的网络**（`SCAN_RESULT`，按 Apple 自己的结构填） |
| `kernel/iokit.cpp`（`read_wireless()`） | 开关的状态**记住 guest 设的那个**（原来只报手机的状态，所以 guest 每次进页面又变回关） |
| `app/.../Wireless.java` | 修掉路径拼两遍的 bug；框架的二进制改成找「没有扩展名」的那个（Mach-O 本身）；**用 root 扫手机附近的网络**（`iw dev wlan0 scan`），每分钟写一次 `networks.txt`，内核读它当 Wi-Fi 列表 |
| `app/.../Kernel.java` | 启动内核时开这个扫描线程 |

**这一版还没在真机上跑过**（上一版跑过，用的是它的日志）。

在真机上要看什么：

- `ikernel: IOKit registry: the wifi radio is added (<类名>)` —— 控制器建起来了；
- `ikernel: IOKit radio: the wifi radio is asked POWER (19) in the request's type, the
  selector …, in N bytes …` —— **guest 开始跟控制器说话了**，这一行最要紧：它说明
  guest 找到了控制器。后面几行是它问了什么（请求号、选择子、字节），
  照着就能把剩下的请求一个个实现；
- `ikernel: IOKit radio: the network 0 of 7 is given` —— 手机的附近网络给出去了（Wi-Fi 列表）；
- `ikernel: IOKit user client: wlan (…) type N` —— guest 打开了控制器。

### 2h. 与官方 v0.4 的对齐（0.4-3）

上游 `tiann/iDroid` 的 **v0.4** 是 `b3ab055`（`v0.3` 之后的 38 个提交）。**本 fork 现在的树
= 官方 v0.4 的整棵树 + 本 fork 自己新增的内容**，其余一律跟官方一致。

**这一版做的是真正的合并**，不是 cherry-pick 的堆积：合并的基点取本 fork 真正的分叉点
（上游的第一个提交 `4c69392`；本 fork 在 `19f78a8` 那里合并了上游的 `bbae61e`）。

> 之前的两版对齐有两个坑，都在这一版里修掉了：
> 1. 基点用错了（用的是上游更晚的 `6a5c6c1`）。上游 v0.4 的改动在这个基点看来「本来就有」，
>    于是整片被丢掉，`git diff` 上却看不出来。
> 2. `git archive` 在这台机器上把 blob 转成了 CRLF（系统的 `core.autocrlf=true`，而上游的树
>    里没有 `.gitattributes`），于是每一行都成了「改动」，上百处假冲突。

**之前漏掉、这一版带齐了的 10 个上游 v0.4 提交：**

| 上游提交 | 带来什么 | 本 fork 的处理 |
| --- | --- | --- |
| `32bd119` (#32) | fwprep 的 LZVN 分段 | 直接带过来（`tools/fwprep/aea/decrypt.go`） |
| `fb8b888` (#143) | fwprep 取 fcs-key 失败时回退 IPv4 并重试 | 直接带过来（`tools/fwprep/aea/aea.go`） |
| `46b578e` (#142) | 空间检查扣掉已下载的固件 | 直接带过来（`Setup.java` 的 `storageNeeded` 一套，正好覆盖本 fork 的本地 IPSW 空间算法） |
| `a5770db` (#228) | fwprep 把小组件和壁纸带回来 | 直接带过来（`tools/fwprep/launchd.go`、`launchd_test.go`） |
| `d56e3d1` (#125) | Adreno 740 走 Mesa 的 Turnip | 直接带过来（`Gpu.java` 的 `TURNIP` 与 `--driver`、`gpu/host/gpu-host.cpp` 的 `use_driver`、`docs/gpu/adreno-740-turnip.md`） |
| `905be2f` (#163) | Mali-G715／Mali-G2 Ultra NX 的硬渲染 | 直接带过来（`gpu/README.md`、`gpu/patches/*`、`gpu/host/gpu-host.cpp`） |
| `6aa60bc` (#291) | 手机音量跟着 iOS 走 | 直接带过来（App 的 `VolumeLink.java`、内核的 `kVolumeDevice`、guest 音频驱动的头文件） |
| `73a2caa` (#250) | watchOS：在 App 里当第二个设备启动 Apple Watch 的固件 | 直接带过来（`Device.java`、`WatchCase.java`、`kernel/identity.*`、`kernel/loader.*`、fwprep 的 identity 与设备表） |
| `9861659` (#321) | guest 音频驱动加上音量设置要用的头文件 | 直接带过来（`guest/audio/idroid_audio.c`） |
| `bf5d205` | 站点的设备要求、`llms.txt`、`robots.txt`、`sitemap.xml` | 直接带过来 |

**上游 v0.4 之后**的那 5 个提交里，本 fork 之前自己带来的三个**保留**：`35aa1b3`（EL0 计数器，
拿它给帧打时间的游戏用）、`fb53969`（启动结束说清楚为什么）、`55c51e9`（Info.plist 的两种格式）。
`57ef88b` 是 CI，`7e59fc3`（传感器与屏幕旋转）**不带**：它是 v0.4 之后的提交，官方 v0.4 里没有，
按「与 0.4 官方保持一致」不纳入。

第一批（更早带过来的）：

| 上游提交 | 带来什么 | 本 fork 的处理 |
| --- | --- | --- |
| `b70ce2a` (#164) | 全屏加固：系统栏滑出来后自动重新隐藏（上游是 2 秒，本 fork 改成 0.25 秒）；两侧的系统返回手势排除 | 直接带过来；和本 fork 的**底部手势排除**合并成一份列表（两边各自设置会互相顶掉）。后来这个「沉浸式模式」开关整个删掉了，见 2e |
| `14f511a` (#204) | 内核补出 `AppleSMC` 的 keys 端点 | 直接带过来。**这修的正是上面记的「PerfPowerServices 一直占满一核」**：那个守护进程按索引一个个问 SMC 的键，没有这个服务它就永远问下去 |
| `77df9aa` (#202) | 用 CPU 渲染时给 guest 加上 `CA_DISABLE_ASYNCHRONOUS=1` | 直接带过来。**这修的是 CPU 渲染下从 App 回桌面会让 backboardd abort**（本 fork 默认就关着 SwiftUI 的 GPU，CPU 渲染是常态） |
| `2b1d2ed` (#237) | 探测 `PR_PAC_SET_ENABLED_KEYS`，不再要求 Linux 5.13 | 直接带过来（本机是 Android 17，内核比 5.13 新） |

第二批（`b70ce2a` 之后的 20 个）：

| 上游提交 | 带来什么 | 本 fork 的处理 |
| --- | --- | --- |
| `4842dcc` (#155) | iosurface 拒绝**所有** Apple lossless 格式（原来只拒绝 WebKit 要的两种） | 直接带过来 |
| `d3cdbfc` (#220) | `pwritev`：带偏移的向量写 | 直接带过来 |
| `21965d8` (#110) | GPU host 拆开 `Host::changed_` 的条件变量，去掉惊群 | 直接带过来（只是源码：GPU 二进制仍取官方 v0.3 的，见下面的说明） |
| `4dd9653` (#149) | GPU 等显示面板把在飞的画面放掉 | 同上 |
| `7f3a2b1` (#85) | subpass 路径上的圆角毛刺 | 同上；`gpu/patches/metal2vulkan.patch` 里只并入上游新增的两个 hunk，本 fork 自己删掉的三个（calibrated_timestamps 相关的）保持删除 |
| `6a92751` (#154) | BGR10_XR 在一次多附件 pass 里不带 dual-source 的混合 | 直接带过来 |
| `6cbc991` (#101) | 没有 Xcode 的 Metal 工具链时，从仓库里提交的 metallibs 构建 | 直接带过来 |
| `dfff333` (#262) | ABI 测试（同一套程序在 XNU 和 ikernel 下各跑一遍）+ 一批向 XNU 对齐的内核修复（mincore／portsets／deadname／semaphore／volattr／getattrlist） | 直接带过来。ABI 的「期望值」是上游在 Mac 上录的，本机重录不了，只跑得了 guest 那一半 |
| `905be2f` (#163) | Mali-G715／Mali-G2 Ultra NX 的硬渲染 | 直接带过来（0.4-3 起整块取官方 v0.4 的 `gpu/patches/*`） |
| `45c3eed` (#271) | 「反馈问题」打开 GitHub 的 issue 选择器（问题报告／提问／建议），不再用带正文的 `issues/new` | 直接带过来。上游顺手删掉了 `Uri` 的 import，本 fork 的 IPA 选择器还在用它，补了回来 |
| `dc8dda9` (#273) | KNOWN-ISSUES：v0.3 已知的问题里哪些 main 已经修好了 | 直接带过来 |
| `b931d3a` (#278) | CI 少跑一些 | 直接带过来（我们不用上游的 CI） |
| `530e5e5` (#224) | 面板扫描输出接受 RGBA16F 的 IOSurface | 直接带过来 |
| `0a2e117` (#223) | 有向条件信号：等待者挂起之前先把信号保住 | 直接带过来 |
| `48adb0b` (#288) | 从上下边缘 5 mm 内落下的手指，按边缘落点处理（iOS 的 Home 滑动才认） | 直接带过来 |
| `12e1b91` (#287) | iOS 的时区跟着 Android 的（`/var/db/timezone/localtime` 指向系统的时区） | 直接带过来 |
| `43c0b38` (#147) | `setattrlist`／`fsetattrlist`／`setattrlistat` | 直接带过来 |
| `6a5c6c1` (#303) | CI 的 PR 评审提示词 | 直接带过来（我们不用上游的 CI） |

第三批（官方 **v0.4**：上游 `6a5c6c1` 之后的 **12 个提交**）带过来 **8 个**，没带 4 个：

| 上游提交 | 带来什么 | 本 fork 的处理 |
| --- | --- | --- |
| `c49ed00` (#301) | Darwin 27 的 `pipe2`(148) 和 `dup3`(149) 两个系统调用 | 直接带过来 |
| `96f106b` (#313) | 内置显示屏认作主显示屏（`IOMobileFramebufferIsMainDisplay`） | 直接带过来 |
| `77408da` (#229) | 被拒绝的 IOSurface 和 GPU 管线不用 `--log` 也要记下来 | 直接带过来（0.4-2 起包里的 `libgpuhost.so` 是官方 v0.4 的，GPU host 那半也生效了） |
| `9861659` (#321) | guest 音频驱动加上音量设置要用的头文件 | 直接带过来（`guest/audio/idroid_audio.c`） |
| `57ef88b` (#329) | CI：包里留着的 GPU 库保持新鲜，main 的运行留缓存 | 直接带过来 |
| `b3ab055` (#146) | 半透明圆角卡片的取帧测试 | 直接带过来（测试要 Mac 才跑得了） |
| `35aa1b3` (#332) | 在 EL0 上模拟计数器读（拿它给帧打时间的游戏用） | 直接带过来 |
| `fb53969` (#325) | 一次启动结束的时候**说清楚为什么**：从 `ikernel.log` 的末尾拿原因（guest 进程和它的信号、launchd 的退出状态），显示在屏幕上 | 带过来（watch 那半现在也带上了：`73a2caa` 已经在树里） |
| `55c51e9` (#336) | 安装器：Info.plist 的两种格式都认，说得出为什么读不了 | 带过来；0.4-2 起包里的 `idroid-installd` 是官方 v0.4 的，这条**生效了** |
| `7e59fc3` (#205) | 传感器：加速度、陀螺仪、磁力仪，设备运动与**屏幕旋转**来自 Android 的传感器 | **没带**：它是 v0.4 **之后**的提交，官方 v0.4 里没有。按「与 0.4 官方保持一致」不纳入 |
| `6aa60bc` (#291) | 手机音量跟着 iOS 走 | 直接带过来（App 的 `VolumeLink.java`、内核的 `kVolumeDevice`） |
| `73a2caa` (#250) | watchOS：在 App 里当第二个设备启动 Apple Watch 的固件（实验） | 直接带过来（`Device.java`、`WatchCase.java`、`kernel/identity.*`） |

**官方 v0.4 现在是这个分支的父提交**（真的合并：树是合并出来的，父提交是官方 v0.4）。

**0.4-2 把「取自上游包」的那几层换成了官方 v0.4 的包；0.4-3 把整棵树都对齐了。**
0.4-1 与官方 v0.4 之间最大的差距是「源码带了、跑着的包里没有」；0.4-2 补上了包里那几层；
0.4-3 连源码也对齐了——**上游 v0.4 的 38 个提交，现在树里一个不缺**。

| 取自上游包的层 | 0.4-1 取自 | 0.4-2 与 0.4-3 取自 |
|---|---|---|
| GPU（Rust）：`libgpuhost.so`、`libreims_vgpu*.so`、`reims-graphics.bundle` | 官方 **v0.3** | 官方 **v0.4** |
| 固件准备（Go）：`libfwprep.so` | 官方 v0.3 | 官方 **v0.4** |
| guest（iOS SDK）：扬声器驱动、installer/dns 守护进程、**相机 provider** | 官方 v0.3 | 官方 **v0.4** |
| Vulkan 驱动与它的 hook：`libvulkan_freedreno.so`、`libidroid_vulkan.so` 等 6 个 | 无 | 官方 **v0.4** |

于是上游 v0.4 的这些东西**在包里**了：相机的整条链（见 2i）、GPU 的惊群（`21965d8`）、
等面板释放在飞画面（`4dd9653`）、圆角毛刺（`7f3a2b1`）、BGR10_XR 的混合（`6a92751`）、
Mali-G715 的硬渲染（`905be2f`）、小组件和壁纸（`a5770db`，要 v0.4 的 fwprep）、
fwprep 的 LZVN 分段（`32bd119`）。

GPU 与内核之间的协议（`kernel/gpu_link.h`）在 v0.3 和 v0.4 之间**没有变**，所以 v0.4 的
GPU host 和本 fork 的内核（= 上游 v0.4 的内核 + 本 fork 自己的 WiFi 那点活）对得上。

**仍然没有的只有一条**：`7e59fc3`（传感器与屏幕旋转）——它是 v0.4 **之后**的提交，官方 v0.4 里
没有；按「与 0.4 官方保持一致」不纳入。要带它得重编 fwprep（注册表里要有那些 HID 传感器服务，
还要重新启用 `locationd`），而本机没有 Go。

**GPU 那几个提交带来的东西，现在在包里了。** 它们改的是 GPU 的 Rust 源码和补丁文件；
本 fork 只编 `kernel/`，包里那三个 `libgpuhost.so`／`libreims_vgpu*.so` 现在是官方
**v0.4** 的。带上源码是为了让源码跟上上游。

`d56e3d1`（Adreno 740 走 Mesa Turnip）这一版**源码和二进制都齐了**：`gpu/host/gpu-host.cpp`
里的 `--driver` 和 `use_driver` 回来了，`Gpu.java` 也有了 `TURNIP` 与那套「先试 Turnip、
不行再试手机自己的驱动」的逻辑，包里还带着 `libvulkan_freedreno.so` 和它的 shim。
这台机器的 Adreno 830 用手机自己的驱动就够，App 会先试手机自己的。

### 2h-2. 与官方 v0.5 的对齐（0.5-1）

上游在 2026-12-11 22:28 发布了 **v0.5**（`45d4d35`，v0.4 之后 58 个提交）。**本 fork 现在的树
= 官方 v0.5 的整棵树 + 本 fork 自己新增的内容**，其余一律跟官方一致——基线从 v0.4 换到了 v0.5。

**为什么换**：v0.5 里有几样东西对本 fork 很有用，而它们要么就在官方包里（我们本来就在用），
要么我们自己就能编：

| v0.5 的新东西 | 在哪一半 | 本 fork 拿到没有 |
| --- | --- | --- |
| **音乐／视频／铃声有声音了**（#491：AAC 等压缩声音在另一个进程里解码，iOS 连不上它） | 内核（`kernel/bsd.cpp`、`ipc.cpp`、`mig.cpp` 的 Mach eventlink 与任务身份令牌） | ✅ 自编内核就有 |
| **运动传感器与屏幕旋转**（#205） | 内核 + App + **fwprep 的设备树**（加速度／陀螺仪／磁力仪的 HID 服务） | ✅ 换成官方 v0.5 的 fwprep 就有 |
| **触感反馈**（#448、#497，含 RichTap 与 OPPO 线性马达） | 内核 + App + **guest 的音频驱动** | ✅ 换成官方 v0.5 的 guest 就有 |
| **响铃／静音开关跟随手机**（#492） | 内核 + App + **fwprep** | ✅ |
| **辅助触控的 Home**（#104、#158） | 内核 | ✅ 自编内核就有 |
| **Safari 黑屏／白屏、图标与 SVG 描边画错、Adreno 740 冻结**（#113、#294、#238、#367） | **GPU 二进制**（`gpu/patches/` 重写成 series） | ✅ 换成官方 v0.5 的 GPU 库就有 |
| 磁盘大小＝手机存储（#384）、IOKit 浮点数按值读（#341）、AF_UNIX 本地套接字（#357）、刷新率（#71）、DNS 的 0.0.0.0（#485） | 内核 | ✅ 自编内核就有 |

**取件源换了**：`scripts-15pro/build-apk.sh` 现在从**官方 v0.5 的包**里取那些不用 Mac、不用 Go
就编不出来的东西（GPU 三件套、`libfwprep.so`、guest 的音频驱动与守护进程、Vulkan 驱动）。
那个包的 SHA-256 是 `6e5079828526072a94c3fdef3dc7671f366d9bcd2f9b557ef8b2d9fefd0860c8`。

**这一版与官方 v0.5 的差别，就是本 fork 自己的那些内容；其余一律与官方 v0.5 逐字一致**
（`git diff v0.5` 里剩下的每一处，都是下面这些）：

1. **本 fork 的无线**（2g-7）：按名字发布 `wlan`／`bluetooth` 两个控制器并回应 Apple 的私有请求
   ——**上游至今没有这一层**（它的 `kernel/` 与 `app/` 里搜 `wlan|wireless|80211|bluetooth`
   零命中，`KNOWN-ISSUES.md` 仍把「iOS shows Wi-Fi off」列为未解决）；
2. **本 fork 的 15 Pro 适配**：面板的三种适配方式（`PanelFit` 的 FIT／STRETCH／FILL）、
   底部上滑回 iOS 桌面（底边排除带）、解析器（`kernel/resolv.cpp`）、电池记录（128 字节那一套）、
   IPA 安装的那些提示与对话框、SwiftUI 走 GPU 的开关、亮度回到上游的做法；
3. **本 fork 的构建**：`scripts-15pro/`（不用 Mac 的构建、诊断、分享 root）与 `patches/`
   里那两个补丁。

**一处是上游自己改的，不是本 fork 改的**：v0.5 把右边缘的返回手势给了安卓（回 iOS 桌面，
#281），所以右边缘不再从系统手势里排除——官方 v0.5 就是这样，本 fork 跟着它，
只多留了底部那条自己的带子。代价是 Safari 从右边缘「前进」的手势到不了 iOS，上游自己
也是这么取舍的。

合并上游 v0.5 一共 13 处冲突，落在 7 个文件里（`README.md`、`Kernel.java`、`MainActivity.java`、
`PanelView.java`、`kernel/bsd_net.cpp`、`kernel/hostlink.cpp`、`kernel/iokit.cpp`），全是
「两边都要」的小块；`kernel/iokit.cpp` 3604 行里只有 1 处，正好围着本 fork 的 `add_wireless()`。

### 2h-3. 与官方 v0.6 的对齐（0.6-1）

上游在 2026-12-12 发布了 **v0.6**（`bb5e85d`，v0.5 之后 81 个提交）。
**本 fork 现在的树 = 官方 v0.6 的整棵树 + 本 fork 自己新增的内容**，其余一律跟官方一致——
基线从 v0.5 换到了 v0.6。

**为什么换**：v0.6 把 guest 从「一台 iPhone」扩到「一台设备」，并把几样一直在半路的东西
补完了；其中有几样直接影响本 fork 的主线：

| v0.6 的新东西 | 在哪一半 | 本 fork 拿到没有 |
| --- | --- | --- |
| **iPad 作为第三种设备**（iPad mini 6 / iPadOS 27.2.1，#404） | 内核 + App + fwprep | ✅ 自编内核与 App 就有 |
| **macOS 27.2.1 开机到 Aqua 桌面**（实验，#431） | 内核 + App + **fwprep 的 macOS 支持**（`tools/fwprep/macos.go`） | ✅ 换成官方 v0.6 的 fwprep 就有 |
| **剪贴板**：iOS 与安卓之间复制粘贴（#536） | App + **guest 的 Clip.app** | ✅ 官方 v0.6 包里的 `assets/clip/` 取来就有 |
| **相机闪光灯当手电筒**（#167，TorchLevel → CameraManager LED） | 内核（`kernel/torch.cpp`）+ App（`TorchLink.java`） | ✅ 自编内核与 App 就有 |
| **路由与网络接口**（PF_ROUTE、NET_RT_IFLIST/DUMP、接口 ioctl、IOKit en0，#458） | 内核（`kernel/bsd_if.cpp`） | ✅ 自编内核就有 |
| **guest 的 DNS 走 mDNSResponder**（#210、#701） | guest 的守护进程 | ✅ 官方 v0.6 包里的 `idroid-dns` 取来就有 |
| **内存压力下淘汰 guest 进程**（jetsam，#508） | 内核 | ✅ 自编内核就有 |
| **安装失败回滚、IPA 进度与历史、宿主快捷操作**（#759、#761、#558、#496） | App | ✅ 自编 App 就有 |
| **Turnip GPU 模式、亮度跟随系统、画中画、渲染的节拍**（#832、#532、#631、#352） | App + 内核 | ✅ |

**取件源换了**：`scripts-15pro/build-apk.sh` 现在从**官方 v0.6 的包**里取那些不用 Mac、不用 Go
就编不出来的东西（GPU 三件套、`libfwprep.so`、guest 的音频驱动与守护进程、Vulkan 驱动与它的
hook、**剪贴板的 Clip.app**、**macOS 的 Metal bundle**）。那个包的 SHA-256 是
`a4b7cf4301c6d88008ebff44141356c4bcd71308b04e8a9189c143a6d7a6f31c`。

**这一版与官方 v0.6 的差别，就是本 fork 自己的那些内容；其余一律与官方 v0.6 逐字一致**
（`git diff v0.6` 里剩下的 45 个文件，每一个都是下面这些）：

1. **本 fork 的无线**（2g-7）：按名字发布 `wlan`／`bluetooth` 两个控制器并回应 Apple 的私有请求
   ——**上游至今没有这一层**（v0.6 的 `kernel/` 与 `app/` 里搜 `wlan|wireless|80211|bluetooth`
   依然零命中，`KNOWN-ISSUES.md` 仍把「iOS shows Wi-Fi off」列为未解决）；
2. **本 fork 的 15 Pro 适配**：面板的三种适配方式（`PanelFit` 的 FIT／STRETCH／FILL）、
   底部上滑回 iOS 桌面（底边排除带）、解析器（`kernel/resolv.cpp`）、电池记录（128 字节那一套）、
   IPA 安装的那些提示与对话框、SwiftUI 走 GPU 的开关；
3. **本 fork 的构建**：`scripts-15pro/`（不用 Mac 的构建、诊断、分享 root）与 `patches/`
   里那两个补丁。

**合并官方 v0.6 时官方把 App 那半整个重写了**（设置页、引导页、面板都换成新的设计系统，
安装流程换成带队列与历史的新的一套）。所以这一版的做法是：**以官方 v0.6 的文件为底，
把本 fork 自己的功能移植回去**，而不是在旧代码上打补丁——这样除本 fork 自有的功能外，官方 v0.6
的形状一点没动。冲突 26 处，落在 10 个文件里；App 侧那 5 个文件（`MainActivity.java`、
`SettingsActivity.java`、`Installer.java`、`LogShare.java`、`Gpu.java`）是重写后移植的，
内核侧那 5 个是逐块合并的。

**与 0.5-1 相比，本 fork 自有的东西没变**：无线那一层、面板适配、底边排除带、解析器、
电池记录、IPA 提示、SwiftUI 开关都还在；变的只有官方自己的部分（App 重写、GPU patch
系列从 0022 扩到 0037、新增 `kernel/bsd_if.cpp`／`kernel/torch.cpp` 等）。

### 2h-4. 与官方 v0.8 的对齐（0.8-1）

上游在 2026-12-14 发布了 **v0.8**（`5513f0f`，v0.6 之后 201 个提交，338 个文件）。
**本 fork 现在的树 = 官方 v0.8 的整棵树 + 本 fork 自己新增的内容**，其余一律跟官方一致——
基线从 v0.6 换到了 v0.8。

**为什么换**：v0.8 有几样直接关系到本 fork 主线的东西：

| v0.8 的新东西 | 在哪一半 | 本 fork 拿到没有 |
| --- | --- | --- |
| **上游自己的 Wi-Fi 实现**（Apple80211 的 ioctl、PF_SYSTEM 的 kevent、共享内存快照，#96） | 内核（`kernel/wifi.cpp`、`kernel/wifi.h`）+ App（`WifiLink.java`） | ✅ 自编内核与 App 就有。**与本 fork 的那一层并存**：上游走 ioctl + kevent，本 fork 按名字发布控制器并回应 Apple 的私有请求，两条路不冲突。上游 v0.8 的 `KNOWN-ISSUES.md` 里「iOS shows Wi-Fi off」仍列为未解决 |
| **macOS 桌面**：Aqua 桌面、窗口、按键映射、外接显示器 | 内核 + App（`MacDesktop.java` 等）+ **macOS 侧的音频驱动与 DNS 守护进程** | ✅ 自编内核与 App 就有；macOS 那两样二进制取自官方 v0.8 包的 `assets/audio-mac/` 与 `assets/daemons-mac/` |
| **分享扩展**：把 IPA 从别的 App 分享进 iDroid | App + guest 的扩展（`guest/share/`） | ✅ 官方 v0.8 包里的 `assets/share/` 取来就有 |
| **guest 的 aio、fileport、pidfd、进程名单** | 内核 | ✅ 自编内核就有 |
| **App 的崩溃报告、后台服务、自己的安装空间（`IpaSpace`）与网络体检** | App | ✅ 自编 App 就有 |
| **日语**（`values-ja/`） | App 的资源 | ✅ 官方 v0.8 的资源树就有 |
| **fwprep 的注册表迁移与本地化**（`tools/fwprep/registry_migrate.go`） | Go | ✅ 官方 v0.8 包里的 `libfwprep.so` 取来就有（**要下次启动才生效**） |

**取件源换了**：`scripts-15pro/build-apk.sh` 现在从**官方 v0.8 的包**里取那些不用 Mac、不用 Go
就编不出来的东西（GPU 三件套、`libfwprep.so`、guest 的音频驱动（iOS 与 macOS 各一份）与守护进程、
分享扩展的 App、Vulkan 驱动与它的 hook、**macOS 的 Metal bundle**）。那个包的 SHA-256 是
`f4846666616cb02c66ad9726ec48fa128c6869a0c5bf2a6d42f516f5e121ad13`。

**v0.8 的包和 v0.6 的不一样**：v0.6 里剪贴板的 guest 程序（`assets/clip/` 里的 Clip.app）
在 v0.8 里没有了，换成了分享扩展的 `assets/share/`；macOS 的音频驱动与 DNS 守护进程是新增的
两样。`build-apk.sh` 跟着官方改了。

**这一版与官方 v0.8 的差别，就是本 fork 自己的那些内容；其余一律与官方 v0.8 逐字一致**
（`git diff v0.8` 里剩下的 45 个文件，每一个都是下面这些）：

1. **本 fork 的无线**（2g-7）：按名字发布 `wlan`／`bluetooth` 两个控制器并回应 Apple 的私有请求
   ——**上游至今没有这一层**：上游 v0.8 走的是它自己的 ioctl + kevent 那条路，本 fork 这一层
   （按名字发布控制器、回应 Apple 的私有请求）不在上游的树里；
2. **本 fork 的 15 Pro 适配**：面板的三种适配方式（`PanelFit` 的 FIT／STRETCH／FILL）、
   底部上滑回 iOS 桌面（底边排除带）、解析器（`kernel/resolv.cpp`）、电池记录（128 字节那一套）、
   IPA 安装的那些提示与对话框、SwiftUI 走 GPU 的开关；
3. **本 fork 的构建**：`scripts-15pro/`（不用 Mac 的构建、诊断、分享 root）与 `patches/`
   里那两个补丁。

**官方 v0.8 又是把 App 那半重写了一遍**（设置页、引导页、面板都是新的设计），所以做法还是
**以官方 v0.8 的文件为底，把本 fork 自己的功能移植回去**，而不是在旧代码上打补丁。
冲突 9 个文件 17 处：`README.md`、`Gpu.java`、`Installer.java`、`Kernel.java`、
`PanelView.java`、`SettingsActivity.java`、`kernel/bsd_net.cpp`、`kernel/iokit.cpp`、
`kernel/main.cpp`。App 侧 5 个文件是重写后移植的，内核侧 3 个是逐块合并的——官方 v0.8 的
`kernel/iokit.cpp` 自己也发布无线控制器，还加了 `g_loaded` 的锁，两边并存。

**与 0.6-1 相比，本 fork 自有的东西没变**：无线那一层、面板适配、底边排除带、解析器、
电池记录、IPA 提示、SwiftUI 开关都还在；变的只有官方自己的部分。

**⚠️ 这一版没有在真机上验证过**（和 0.6-1、0.5-1 一样）：基线换得很大、官方二进制全部换新，
回归风险只能靠实机日志确认（重点看 `ikernel.log` 里的 `IOKit radio:` 与
`the wifi radio is added` 那几行）。

### 2i. 相机：官方 v0.4 有，本 fork 的 0.4-1 没有，0.4-2 起有了

官方 v0.4 的相机（`08f453e`，#231）是一整条链，四段：

1. **guest 的 provider**（`guest/camera/provider.m`，iOS SDK 编，要 Mac）：在 root 里
   注册相机服务，把 Camera2 的帧转成 iOS 的相机；
2. **固件准备**（`tools/fwprep/camera.go`，Go）：把 provider、capture profile 和注册表
   里的相机服务装进 root；
3. **App**（`app/src/.../CameraLink.java`）：前台 Android 侧的 Camera2 桥，绑一个
   `camera.sock`，把镜头清单写成 `camera-capabilities.json`，再调 `fwprep camera`；
4. **内核**（`kernel/bsd.cpp` 的 `open_camera`）：guest 打开 `/dev/idroid-camera-stream`
   时，内核连上 App 那个 socket（`camera.sock` 就在 root 的旁边，正是 App 绑的地方）。

**0.4-1 里这条链是断的**：App 与内核那半没带，guest 的 provider 和 v0.4 的 fwprep 也没
取（那两层取的是官方 v0.3 的包）。所以官方说相机能用，我们的包不行。

**0.4-2 把四段都接上了**：App 与内核那半是上游的提交（冲突按本 fork 解决：`Gpu.java`
保留本 fork 的部分、接上相机那半——guest 的 `cameracaptured` 只有在没有 provider 时
才不给 GPU；`MainActivity` 两边都要：本 fork 的启动失败监视 + 相机的接线），
provider 和 v0.4 的 fwprep 从官方 v0.4 的包取（`assets/camera/ISP.mediacapture`）。
**0.4-3** 里这四段都还在，而且源码层也与官方 v0.4 一致（`Gpu.java`、`MainActivity.java`、
`kernel/bsd.cpp` 都是「官方 + 本 fork」的样子）。

第一次用会弹系统的相机权限框（manifest 里加了 `android.permission.CAMERA`）。

### 3. 卡顿：先确认 GPU 渲染有没有启动

iDroid 的 GPU 路径把 iOS 的 Metal 转成 Vulkan（`reims-vgpu` + `metal2vulkan`），帧直接进手机的 GPU，不拷贝。作者在 **Adreno 840** 上验证过（120 FPS 是 840 + 120Hz 屏的数字）。

如果 `gpu-host` 起不来，就会**静默降级到 CPU 软件渲染** —— Core Animation 用 CPU 画每一帧，必然非常卡。

```sh
sh scripts-15pro/diagnose.sh
```

看 `gpu-host.log` 里有没有 `listening on`：

- 有 → 硬件渲染生效，卡顿另有原因
- 没有 → CPU 渲染，这就是卡的原因

**如果确认是 CPU 渲染**，两条路：

1. **用上游修好的 GPU 组件**——v0.3 已经带上了：上游为 Adreno 修了几处（`51a400f`：
   Safari 的 WebKit 在 Adreno 上的 XR10 管线、IOSurface 对齐、MACH_PORT_DEAD；`f0847dc`：
   原地读 framebuffer 时数据被弄坏）。这个 fork 用的就是官方 v0.3 包里的
   `libreims_vgpu.so` / `libreims_vgpu_compile.so` / `libgpuhost.so`，所以这些修复
   **已经在里面了**。要再往前，就得自己在 Mac 上重建（`scripts/gpu-sources.sh` 会拉
   源码并打上 `gpu/patches/` 里的补丁；**需要 Rust nightly 和 iOS SDK**）。
2. **临时缓解**：在 App 数据目录放一个 `no-gpu` 文件（强制 CPU 渲染），并用 `files/ikernel.args` 里的 `--refresh 30` 降低刷新压力。

**在这台小米 15 Pro 上实测到的（2026-12-10）**：

- GPU 路径**是通的**：`gpu-host.log` 里 `backboardd` 一直在提交 render pass，一秒 90 帧上下、每帧 80 多次 draw，还有 compute dispatch；画面直接进手机的 GPU，不拷贝。
- 「感觉没调用显卡驱动」多半是两件事造成的：画面是从 1170×2532 放大到 1440×3200 的（1.23 倍，看着发软），以及 **SwiftUI 的 RenderBox 默认被上游关在 CPU 上**（`RB_DISABLE_GPU=1`）。
- 把 `RB_DISABLE_GPU=1` 去掉试过一次：SwiftUI 真的上了 GPU（多了一个 `WidgetRenderer_` 客户端），但 **iOS 自己的「设置」App 打开就卡住、划不动**。所以默认还是按上游关着，设置里留了一个实验开关（要重启 iOS 才生效）。
- iOS 里的「设置」划不动，多半不止一个原因：上游用户也报告过 iOS 里的滑动手势不灵（[HN 上的转述](https://thesunreport.com/article/open-source-idroid-project-boots-ios-27-2-1-on-android-564534)）；另外这台手机当时内存很紧（11GB 里只剩 175MB 可用、swap 用了 5GB），iOS 分页内存不够时 App 就会卡住。**先把其它 App 关掉释放内存**再试。
- guest 里有个 `PerfPowerServices` 守护进程一直占满一核（上游的 shim 没有它要的服务，它就空转），这是上游的问题，本 fork 没动它。

---

## 目录结构

```
kernel/            内核（XNU 的替身）。resolv.cpp 是本 fork 的解析器
app/src/           App 的 Java 代码。PanelView.java / MainActivity.java 有手势修复
device/15pro.env   小米 15 Pro 的设备档案：硬件事实、已知问题、诊断提示
scripts-15pro/     构建、安装、诊断脚本（不依赖 Mac），以及保住 iOS 系统文件的脚本
patches/           相对上游的补丁导出
upstream/          官方 v0.8 APK 放这里（构建时取它的 GPU 组件、扬声器驱动、guest 的守护进程、
                   分享扩展的 App、macOS 的那几样）。不在版本控制里，由 scripts-15pro/fetch-upstream.sh 下载
```

### 与上游的关系

代码主体是上游 **v0.8** 的整棵树（本仓库的 fork 点，上游历史完整保留），本 fork 只改动这些文件：

```
kernel/resolv.cpp                      新增：把手机的 DNS 服务器写进 guest 的 resolv.conf
kernel/resolv.h                        新增：接口声明
kernel/main.cpp                        启动时写 resolv.conf；WiFi 接口的类型和标志（--wifi-if-type/--wifi-if-flags）；
                                       不发布无线控制器（--no-wireless）
kernel/iokit.cpp                       内核补出 AppleSmartBattery 节点；补出 IO80211Interface（WiFi 接口节点，
                                       带 SSID_STR / SSID / RSSI）；把 guest 写来的属性按
                                       Apple 的 plist XML 解析；记下 guest 问过而没有的属性名；
                                       记下 guest 匹配了什么（常开）；补出无线控制器与设备树的 wlan 节点
kernel/iokit.h                         接口声明：无线控制器的开关，和它们名字的文件
kernel/netif.h                         新增：WiFi 接口的类型和标志（类型是 Apple 的 nw_interface_type_t）
kernel/bsd_net.cpp                     NECP 的接口列表：en0 的类型（WiFi）和标志（up、running）
kernel/mig.cpp, kernel/mig.h           MIG 消息里的 OOL 描述符（官方那边直接跳过，我们记下它指向哪里）
kernel/battery.h, kernel/battery.cpp   电池链：首发读数的窗口、手机的其它状态
kernel/hostlink.h, kernel/hostlink.cpp 电池链的记录格式（40 → 128 字节）
kernel/bsd.cpp                       上游的相机：guest 打开 /dev/idroid-camera-stream 时，
                                       内核连上 App 的 camera.sock（上游提交 08f453e）
CMakeLists.txt                         加入 resolv.cpp
app/src/.../MainActivity.java          excludeBottom() 手势排除区（按 dp）；自己把系统栏藏起来并守住；
                                       相机的接线与权限回调（上游提交 08f453e）
app/src/.../PanelView.java             把 Home 滑动转交 iOS；画面按设置铺满屏幕
app/src/.../PanelFit.java              新增：画面填充方式（拉伸/裁切/适应）
app/src/.../CameraLink.java            上游的相机桥：前台 Android 的 Camera2 → guest 的相机
app/src/.../GuestFiles.java            上游的相机：把 provider 装进 root，枚举镜头，跑 fwprep camera
app/src/.../Gpu.java                   SwiftUI 用不用 GPU 的开关（默认关，同上游）；没有相机
                                       provider 时，guest 的 cameracaptured 不给 GPU（上游提交）
app/src/.../BatteryLink.java           把手机的电量、WiFi、蓝牙、亮度、运营商一起发给内核；
                                       WiFi 的名字用 root 读（Android 对没定位权限的 App 隐藏它）
app/src/.../Wireless.java              新增：从 guest 自己的框架里读出无线控制器的类名（写给内核）；
                                       真的开关手机自己的无线；把框架的字符串与 kext 清单交给日志
app/src/.../SettingsActivity.java      设置页：填充方式、装 IPA、SwiftUI GPU 开关、Wi-Fi 与蓝牙的开关、
                                       重启 iOS
app/src/.../Installer.java             安装单个 IPA 的入口；加密的包用对话框说清楚
app/src/.../MachO.java                 新增：读 Mach-O 的加密标志（哪个可执行文件被加密）
app/AndroidManifest.xml                桌面上多一个「设置」图标（activity-alias）；读本机状态的权限；
                                       相机权限（上游提交 08f453e）
app/res/values/strings.xml             新文案
app/res/values-zh/strings.xml          新文案（中文）
guest/camera/                          上游的相机 provider（Objective-C，要 Mac 编；包里取官方
                                       v0.4 的二进制 assets/camera/ISP.mediacapture）
tools/fwprep/camera.go                 上游的相机的固件准备（Go；包里取官方 v0.4 的 libfwprep.so）
gpu/host/gpu-host.cpp, gpu/README.md   0.4-3 起整块取官方 v0.4（Mesa Turnip 那条路回来了）
gpu/patches/metal2vulkan.patch         0.4-3 起整块取官方 v0.4（重基到更新的 metal2vulkan 提交）
device/15pro.env                       这台小米 15 Pro 的档案
scripts-15pro/                         不依赖 Mac 的构建、安装、诊断脚本
patches/                               相对上游的补丁导出
README.md, README.upstream.md          本 fork 的说明；上游的说明放在旁边
```

App 的 Java 代码只改上面这些，包名、端口、socket 名都是上游原样。

**0.4-3 起，树的底子是官方 v0.4 整棵**（`v0.4` = `b3ab055`），本 fork 改动的是上面这张表里的
文件；其余一律与官方一致（见 2h）。

---

## 构建说明

`scripts-15pro/build-apk.sh` 是本 fork 相对上游最大的实用改进：**不需要 Mac**。

上游 `scripts/build-apk.sh` 需要 Xcode（iOS 侧程序：扬声器驱动、IPA 安装守护进程、
DNS 守护进程）和 Go（固件准备 `tools/fwprep`）。本脚本改为：

| 组件 | 哪来的 |
|---|---|
| `libikernel.so`（内核） | 本仓库源码，NDK 编译 |
| `classes.dex`（App 的 Java） | 本仓库源码，JDK 编译 |
| `libidroidpanel.so` / `libidroidrelay.so` | 本仓库源码，NDK 编译 |
| `libfwprep.so`（固件准备） | **有 Go 就本机交叉编译**（含 cgo 的 LZFSE），没有就取官方包里的 |
| `libgpuhost.so` / `libreims_vgpu*.so` | 官方 v0.3 包（GPU 硬渲染，重建需要 Rust + iOS SDK） |
| `assets/gpu/reims-graphics.bundle/` | 官方 v0.3 包（Metal bundle，重建需要 iOS SDK） |
| `assets/audio/iDroidAudio.driver/` | 官方 v0.3 包（扬声器驱动，需要 Xcode） |
| `assets/daemons/idroid-installd` | 官方 v0.3 包（IPA 安装器，需要 Xcode） |
| `assets/daemons/idroid-dns` | 官方 v0.3 包（DNS 桥，需要 Xcode） |
| `assets/NOTICES.txt` | 官方 v0.3 包（`libfwprep.so` 的依赖许可） |

官方 v0.3 的包正是在 Mac 上打的，所以 iOS 侧那些程序（扬声器驱动、两个守护进程）都在里面
——不用 Mac 的构建直接取用，和官方版一样。

**GPU 那部分要说明白**：v0.3 改了 `libreims_vgpu.so`、`libreims_vgpu_compile.so` 和
`libgpuhost.so`（都是 Rust 那一侧），Metal bundle 本身没变。也就是说 **v0.3 的 GPU 组件
带上了上游的 Adreno 修复**（`51a400f`：Safari 的 WebKit 在 Adreno 上的 XR10 管线、
IOSurface 对齐、MACH_PORT_DEAD；以及 `f0847dc` 的原地读修复），这正是小米 15 Pro 的
Adreno 830 需要的。之前这个 fork 用的是 v0.2 的包，拿不到这些修复。

需要的环境：

| 工具 | 版本 |
|---|---|
| Android SDK | platform android-36 + build-tools 36 |
| Android NDK | 28 或 29 |
| JDK | 17 |
| CMake | ≥ 3.22 |
| Ninja | 任意 |
| Python | 3（`scripts-15pro/zip.py` 替代 git bash 缺失的 zip） |
| Go | 可选，1.26（`tools/fwprep/go.mod` 指定），只用于编译 `libfwprep.so` |

### 构建选项

| 变量 | 默认 | 作用 |
|---|---|---|
| `APK_NAME` | `idroid-15pro-<版本>.apk` | 输出的 APK 文件名（默认带版本号） |
| `VERSION_NAME` / `VERSION_CODE` | 从 git 来 | 版本名与版本号 |
| `KEYSTORE_FILE` | `scripts-15pro/debug.keystore` | 用哪个密钥签名 |

包名、面板端口、GPU 的 socket 名都是上游原样的（`dev.idroid.panel` / `27042` /
`@dev.idroid.panel.gpu`），构建脚本不再改写它们。

**输出的文件名带版本号**：版本名取 `git describe --tags --match 'v[0-9]*'`（工作区不干净时
会带 `-dirty`），版本号是 `git rev-list --count HEAD`。上游自己的包长这样
`idroid-15pro-0.3-12-gfa76a67.apk`——上游的版本、之后跟了
多少个 commit、以及是哪个 commit 编的。这样几个包可以摆在一起而认得出哪个是哪个；
`install.sh` 默认装 `build/apk/` 里最新的那一个。

**本 fork 的发行版用的是自己的标签**：`v0.4-1` 是**第一个基于官方 v0.4 的**发行版，
往后 `v0.4-2`、`v0.4-3`……；标签一打，`git describe` 给的就是那个标签，包名也就是它
（`idroid-15pro-0.4-1.apk`）。标签里那个数字是**发行序号**，不是提交数。

### 签名

包里带一把**固定的调试密钥**（`scripts-15pro/debug.keystore`，口令 `android`）。上游也是
一把钥匙管所有构建（CI 里是仓库的 secret），这里把它放进仓库，原因一样：**新构建的包要
能覆盖装上前一个**。

Android 不允许签名不同的包互相覆盖。要是每台机器自己生成密钥，那么在电脑上编出来的包
和手机上编出来的包签名不同，装不上——而卸载重装会把准备好的 20GB iOS 系统一起丢掉，
正是这个 fork 要避免的事。

这把密钥是公开的调试密钥，不是发布密钥：谁都能用同一个身份签一个包。对这种自己侧载的
个人构建来说没有实际风险；真要换成自己的，把 `scripts-15pro/debug.keystore` 换成自己的
即可（换完之后所有构建都得用新的那把）。

---

## 验证状态

在 Windows 11 + Android SDK（build-tools 36.0.0 / platform 36 / NDK 28.2.13676358）
+ JDK 17 + CMake 4.5.1 + Ninja 1.13.2 + Python 3.12 上验证过：

- ✅ 内核编译通过（arm64 静态可执行文件，11.9 MB），含上游 v0.6 的网络栈
  （`kernel/bsd_net.cpp`、`kernel/bsd_if.cpp`）、上游新加的手电筒（`kernel/torch.cpp`）与电池支持
  （`kernel/battery.cpp`）和本 fork 的解析器（`kernel/resolv.cpp`）
- ✅ App 的 Java 编译通过，APK 构建成功（`0.6-1` 的那个：23,392,508 字节，
  versionName `0.6-1`；SHA-256 在包旁边的 `.sha256` 文件里——**不写在这里**，
  因为写下它的那次提交会改掉包的 versionCode，包的哈希也就跟着变了）
- ✅ APK 签名验证通过（v2 + v3，`CN=iDroid 15 Pro debug`，证书 SHA-256
  `cd616f21352b84671897881f9f14b06cf88737c77e717ea5d54576747aab3acc`，能覆盖安装上一版）
- ✅ APK 内容核对：GPU 三件套、`libfwprep.so`、guest 的音频驱动与守护进程、Vulkan 驱动
与它的 hook、**剪贴板的 Clip.app**、**macOS 的 Metal bundle** 与**官方 v0.6** 包 **逐字节一致**
（19 个文件全中；`assets/LICENSE` 是本 fork 自己的，本就这样）；
`classes.dex`、`AndroidManifest.xml` 和三个本机构建的 `.so` 确实不同；
**包里的文件清单与官方 v0.6 一一对应**
- ✅ 内核二进制里**没有**亮度那套（`AppleARMBacklight`、`IODisplayParameters`、
`backlight-level` 等字样全无）；**有**本 fork 的无线那一套（`the wifi radio is added`、
`the bluetooth radio is added`、`IONameAliases`、`IOKit radio: the %s radio is asked`、
`CARD_CAPABILITIES`、`SCAN_RESULT`、`centauri`、`marconi-bt`），**没有**旧的
「没找到无线控制器」那句；也**有**上游 v0.6 的新东西（手电筒的 `IDTS`、
内存淘汰的 `jetsam`、DNS 的 `mDNSResponder`、触感的 `AHSFirmwareReadyNotifier`、
磁盘大小的 `statfs`＋`private/var`、声音链路的 `eventlink`＋`task_identity`、
传感器的 `IOHIDEventService`＋`FastPath`）
- ✅ 内核二进制里确实带着本 fork 的解析器（`net.dns1`…`net.dns4`、`resolv.conf`
  字符串在内；官方 v0.3 的内核里没有）和上游的电池支持（`battery-socket`）
- ✅ 包名、端口、socket 名与上游一致（`dev.idroid.panel` / 面板 27042 / 音频 27043 /
  `@dev.idroid.panel.gpu`），构建脚本不再改写源码
- ✅ 从全新的 clone 构建通过：`git clone` → `fetch-upstream.sh` → `build-apk.sh`
  （`fetch-upstream.sh` 走镜像实测约 165 KB/s，SHA-256 校验通过）
- ✅ `patches/` 里两个补丁在纯上游基线上 `git apply --check` 干净通过
- ⏳ **未在真机验证**：三个修复的实际效果待小米 15 Pro 实测；`share-root.sh` 的
  挪文件 + `chown`/`chcon` 走 20 GB 的实际耗时、移交后 SELinux 标签够不够 App
  读写，也要实测

### 真机实测记录（小米 15 Pro / Android 17 / 1440×3200）

- ✅ **iOS 起来了，画面正常**，GPU 硬渲染路径是通的（`gpu-host.log` 里 backboardd
  一秒 90 帧上下）
- ✅ **电量链通了**（2026-12-11，0.3-26 / 0.3-32）：`ikernel: battery: 100%, on battery,
  status 3, 4208 mV, -1531 mA, 5677 mAh, 5 cycles`；powerd 注册了对 `AppleSmartBattery`
  的兴趣通知；**iOS 状态栏右上角显示绿色电池图标和「97%」**（截图确认）
- ✅ **宿主状态链通了**：`ikernel: phone state: wifi 1 (-46 dBm, 4 of 4, ""),
  bluetooth 2, brightness 7%, signal -1 of 4, carrier "中国移动"`
- ⏳ **系统栏**：App 自己藏着（滑出来 0.25 秒后自己回去），但**从边缘滑一下被系统叫出来
  拦不住**——那是系统的手势，`policy_control` 那条隐藏开关这台手机不认，所以这条到此为止
- ↩️ **亮度已回退到官方**：0.3-38 那套 `AppleARMBacklight` 服务把 guest 的亮度设成窗口级的
  `screenBrightness`，屏幕每次打开都是暗的。这一版把那套整个退掉了（见 2g-2），
  屏幕的光现在是 Android 的亮度，iOS 的滑块不再动它
- ⏳ **WiFi：这一版补上了接口本身**（`IO80211Interface` 节点 + NECP 里 WiFi 的类型和
  「up」的标志 + 手机真实的名字），见 2g-5。**状态栏的图标能不能亮还要看日志**
- 🔍 **iOS 里的 Wi-Fi／蓝牙开关：根因查实了，方向也改过来了**（0.4-5，见 2g-6、2g-7）——
  **这个 guest 不装载 kext，Apple 的无线驱动不存在**；0.4-4 的真机日志又查实了
  **guest 是按名字找控制器的**（`wlan`／`centauri`／`bluetooth`／`marconi-bt`），
  按类名发布它一次也找不到，所以那版的开关翻得动、背后却没有东西；0.4-5 按名字发布，
  并实现了 guest 的 Apple 私有请求（开关、状态、信号、网卡的能力、手机附近的网络当列表）。
  **这一版还没在真机上跑过**，装上去回一份日志，就知道 guest 接下来问什么了
- ⏳ **蓝牙 / 运营商信号：guest 里没有读者**（实测 119 个缺失属性名里一个都没有），
  要显示它们得模拟无线硬件，不是补键名的事；运营商信号是上游故意不做的

**当前这一版：0.4-5**（SHA-256
`d07eb25ec90ba3e12c5a8a1db2fa2c3e5cbfd6dd45ceca184f597f94a16e05e6`，21,072,943 字节，
versionName `0.4-5`、versionCode 257；这个包对应仓库里的标签 `v0.4-5`）。它是
**官方 v0.4 的整棵树 + 本 fork 自己的改动**合在一起的一个包（见 2h、2g-2、2g-5、2g-6、2g-7 和 2i）。
**和 0.4-4 的差别**：0.4-5 把无线**做对了方向**（见 2g-7）——0.4-4 的真机日志查实了
**guest 是按名字找控制器的**（`wlan`／`centauri`／`bluetooth`／`marconi-bt`），
而 0.4-4 按类名发布，guest 一次也没找到过；这一版按名字发布，并且**实现了 guest 的
Apple 私有请求**（开关、状态、信号、噪声、网卡的能力，还有手机附近的网络当 Wi-Fi 列表）。
同时修掉了 App 扫 guest 框架时路径拼两遍的 bug（所以 0.4-4 那个扫描其实什么都没读到）。
**这一版还没在真机上跑过**：它是照着 0.4-4 的日志改的，装上去跑一次，
就知道 guest 接下来问的是什么（内核把每一个请求连字节一起记在日志里）。
**和 0.4-2 的差别**：0.4-2 只是把「取自上游包」的那几层换成官方 v0.4 的包，**源码**里还差着
上游 v0.4 的 10 个提交（watchOS、手机音量、相机那半之外的 fwprep 小组件与壁纸、
fwprep 的 LZVN 与 IPv4 回退、Adreno 740 的 Turnip、Mali 的硬渲染、#142 的空间检查、
站点的 llms.txt 等）；0.4-3 把**树本身**也对齐了——上游 v0.4 的 38 个提交，现在一个不缺。
**版本号怎么来的**：本 fork 给自己的发行版打标签（`v0.4-1` 是**第一个基于官方 v0.4 的**，
往后 `v0.4-2`、`v0.4-3`……），包名就是那个标签
（`iDroid-15pro-0.4-3.apk`）；版本里的那个数字是**本 fork 的发行序号**，不是提交数。
上游的 v0.4 现在是**这个分支的父提交**（真的合并，树是合并出来的）。
**还没有在真机上跑过**——这台机器的 USB 掉线了，`adb` 连不上，装不了也测不了。
装上以后要看三样东西：

- iOS 能不能起来（0.3-37 那种 backboardd 连崩三次的情况不能再有）；
- **屏幕亮不亮**：这一版把亮度退回了官方，屏幕的光是 Android 的亮度，**不再被 iOS 的
  亮度压暗**（见 2g-2）；
- **相机能不能开**：iOS 的相机程序打开后，App 的相机桥要连上（`files/camera.sock`），
  第一次会弹系统的相机权限框；App 的日志里会有 `iDroidCamera` 那几行，
  固件准备的结果在 `files/fwprep-camera.log`（见 2i）；
- WiFi 的接口建起来没有：`ikernel: IOKit registry: the network interface is added (en0,
  a Wi-Fi one)`，以及 guest 有没有在读它：`the network interface's properties are read`；
  guest 新问了哪些名字：`ikernel: IOKit wants: <名字> of en0 (IO80211Interface)`——
  **那一行决定下一步补什么键**（2g-5 里说了怎么读）；
- **无线这一版的四行**（2g-6）：
  `the wifi controller is added (<类名>)`、`the device tree's wlan node is added`、
  `IOKit user client: <名字> (<类名>) type N`（**guest 真的打开了控制器**）、
  `IOKit call: <类名> (<名字>) selector N`（Apple 私有的选择子，下一版照着实现）；
  分享的日志里的 `guest-wireless.txt` 是所有候选的类名，不需要等设备回传就能看；
- 启动失败时屏幕上有没有说原因：官方 v0.4 新带的（`fb53969`），原因取自
  `files/ikernel.log` 的末尾。

---

## 上游链接

- 源码：<https://github.com/tiann/iDroid>
- 本 fork：<https://github.com/ios-qingwa/iDroid>
- 官网：<https://idroid.run>
- 作者：weishu（tiann），Magisk / KernelSU 的作者
- 姊妹项目：[Twoyi](https://twoyi.app)（在 iPhone 上跑 Android）、
  [silike](https://silike.app)（在浏览器里跑 iOS 应用）

本仓库不是官方项目，与 Apple、Google 无关。iDroid 不含任何 Apple 软件，
固件由 App 在首次运行时从 Apple 的服务器下载，遵守其许可协议是使用者自己的责任。
