# iDroid for Xiaomi 15 Pro

在 Android 手机上跑真 iOS 的 [iDroid](https://github.com/tiann/iDroid) 专用分支，针对**小米 15 Pro**（Snapdragon 8 Elite / Adreno 830）。

| 问题 | 状态 | 根因 / 现在的状态 |
|---|---|---|
| **无法联网** | ✅ 上游已修，本 fork 补齐 | 上游已把 guest 的 socket 桥到 Android 的（`kernel/bsd_net.cpp`）；但配套的 DNS 守护进程要 iOS SDK 才能编，**不用 Mac 的构建里 DNS 靠本 fork 的 `kernel/resolv.cpp`** |
| **底部小白条无法回 iOS 桌面** | ✅ 本 fork 修复 | Android 手势导航抢走底边上滑，系统手势优先于 App |
| **非常卡** | ⚠️ 待实测 | 取决于 GPU 硬渲染是否启动（CPU 软渲染必然卡） |

上游项目：<https://github.com/tiann/iDroid> ｜ 官网：<https://idroid.run>
上游的 README 见 [README.upstream.md](README.upstream.md)。
本仓库遵循上游的 GPL-3.0 许可。

**本仓库是上游的 fork**：上游的完整 git 历史都在，基线是上游的 `main`
（`79278cf`）。本 fork 在它之上加了七个 commit。

---

## 快速开始

```sh
git clone <this repo>
cd idroid-15pro

# 1. 上游 v0.2 的官方 APK（提供 GPU 硬渲染组件和扬声器驱动）
sh scripts-15pro/fetch-upstream.sh

# 2. 构建（不需要 Mac）
sh scripts-15pro/build-apk.sh

# 3. 装到手机上（USB 已连、已开 USB 调试）
sh scripts-15pro/install.sh

# 4. 看诊断
sh scripts-15pro/diagnose.sh
```

`fetch-upstream.sh` 从上游的 release 下载 v0.2 的包并核对它的 SHA-256。GitHub 直连
不通时给它一个镜像：

```sh
GITHUB_MIRROR=https://gh-proxy.com/ sh scripts-15pro/fetch-upstream.sh
```

---

## 与官方版并存

本 fork 用自己的签名，与官方版不同，Android 不允许直接覆盖安装。要两个同时在手机上，
就给这个 fork 自己的包名和面板端口重新构建一次——**上游的源码不用改**，构建脚本会
把要编译的那份复制出来改写：

```sh
APP_ID=dev.idroid.panel15 APP_PORT=27043 APP_LABEL="iDroid 15 Pro" \
  sh scripts-15pro/build-apk.sh
PKG=dev.idroid.panel15 sh scripts-15pro/install.sh
```

改到的东西（`APP_ID` 里的 `dev.idroid.panel` 全部换成新包名，`APP_PORT` 换掉端口）：

| 地方 | 是什么 | 不改会怎样 |
|---|---|---|
| `package` / `authorities` / `taskAffinity` | 包名、ContentProvider 的 authority | 两个 App 抢同一个 provider，装不上 |
| `res/xml/shortcuts.xml` | 桌面图标的快捷方式指向哪个包 | 跳到另一个 App |
| `Gpu.java` 的 `@dev.idroid.panel.gpu` | GPU host 的**抽象 socket 名**（全局命名空间） | 两个 App 的 GPU host 串台 |
| `PanelLink.java` 的 `27042` | 面板链路和音频链路的 TCP 端口 | 两个 App 抢端口；还会误判「iOS 已在运行」而连到对方的内核 |

端口不用改内核重编：内核本来就有 `--panel-port` 这个运行时选项，App 现在每次启动都
把自己用的端口告诉它（`Kernel.java` 里多了两行，默认值不变）。

### 用官方版下载的 iOS 文件（需要 root）

官方版 App 的数据目录里有：

```
/data/data/dev.idroid.panel/files/root        准备好的 iOS 系统（约 20 GB）
/data/data/dev.idroid.panel/files/firmware    下载的固件（约 11 GB）
```

装共存版时，Android 不会把这些给你——每个包有各自的用户和目录。所以官方版要用
iOS，得先把文件**移交**过去（需要 root）：

```sh
# 1. 官方版已经把固件下好、iOS 系统也做好了之后：
sh scripts-15pro/share-root.sh adopt dev.idroid.panel15

# 2. 看现在在哪
sh scripts-15pro/share-root.sh status

# 3. 想还给官方版的时候
sh scripts-15pro/share-root.sh release dev.idroid.panel15
```

要点：

- **需要 root**（Magisk / KernelSU 的 `su`）。第一次会弹窗授权「Shell」，要同意。
- 移动是**改名**（同一个 `/data` 文件系统），不复制 20 GB；剩下的 `chown` + `chcon`
  要走一遍整棵树（20 GB 大概一两分钟）。不用重下 11 GB，也不用重做 20 GB。
- 移过去之后，共存版**直接启动现成的 iOS 系统**：App 只看 `files/root/sbin/launchd`
  在不在；就算要重装固件，下载那一步也会跳过已经存在的成员
  （`FirmwareDownload` 里 `if (file.exists()) continue`）。
- **iOS 系统同一时刻只能属于一个 App**：Android 每个包一个用户，这是系统的规矩。
  要来回切换就跑 `release` / `adopt`。
- 卸载任一个包都会删掉它自己那份 iOS 系统。移交之后，官方版那边就没有了（再还给
  官方版就是 `release`）。

---

## 三个问题的详情

### 1. 联网：上游的网络栈，和本 fork 补的解析器

上游 `kernel/bsd_net.cpp` 把 guest 的 socket 调用桥到宿主 Android 的 socket：
`socket` / `connect` / `connectx` / `bind` / `listen` / `accept` / `sendto` /
`recvfrom` / `sendmsg` / `recvmsg` / `getsockopt` / `setsockopt` / `shutdown`，
外加 NECP 的桩。宿主的 Wi-Fi、路由因此自然可用。

DNS 上游的做法是给 guest 一个系统调用 `net.idroid.resolve4`，**iOS 里的
`idroid-dns` 守护进程**用它去问 Android 的解析器（`/dev/socket/dnsproxyd`，所以
手机的 Private DNS 也算数）。那个守护进程是 iOS 目标的可执行文件
（`scripts/build-dns.sh` 用 `xcrun -sdk iphoneos clang`），**没有 Mac 编不出来**。

于是这个 fork 补上另一条路：**把手机自己的 DNS 服务器写进 guest 的
`/etc/resolv.conf`**（`kernel/resolv.cpp`）。guest 自己的解析器（mDNSResponder，
经典路径）就有了服务器可问，而那些查询走的是上游桥接过去的 socket。

- 服务器从 `getprop net.dns1..4` 取；没有就读宿主自己的 `/etc/resolv.conf`
  （跳过 `127.0.0.1` 的 stub 解析器——guest 到不了宿主的 loopback）。
- 写在 `/private/etc/resolv.conf`：固件里 `/etc` 是它的软链。
- 固件自己那份 resolv.conf 在就不动它。

这样，不用 Mac 的构建里 **socket 和 DNS 都通**；有 Mac 的话，上游那个守护进程还能
额外覆盖 Network.framework 的查询（IPv4）。

### 2. 底部小白条：接管 home 手势

Android 的手势导航把「从底边上滑」判给自己的 Home，系统手势优先，App 收不到这个触摸，所以 iOS 的 Home（iOS 里同样是底边上滑）永远触发不了。上游 `MainActivity.java` 只注册了 **back** 手势（把左边缘右滑转成 iOS 的导航栈返回），没有处理 home。

**本 fork 的修复**：

- `MainActivity.excludeBottom()` —— 用 `setSystemGestureExclusionRects` 把屏幕底部 72px 从系统手势中排除，让 App 先收到触摸
- `PanelView.homeSwipe()` —— 识别底边上滑（起始在底部 72px 内、上滑超过 220px、横向偏移不超过 80px），合成 iOS 的边缘手势交给 iOS：手指从底边进入再向上移动，这正是 iOS 区分「Home 上滑」和其它触摸的方式

**如果仍然不行**：Android 的手势排除有系统上限（底部区域不可完全排除）。改用三键导航（开发者选项 → 导航模式），底部没有手势条，iOS 就能收到完整的上滑。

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

1. **给 metal2vulkan 打补丁**，让它接受 Adreno 830 的驱动。补丁的位置在 `gpu/patches/`，上游的 `scripts/gpu-sources.sh` 会把上游源码拉下来并打上这些补丁；改完用 `scripts/gpu-sources.sh save` 存回去。**这一步需要 Rust nightly 和 iOS SDK，只能在 Mac 上做**（bundle 要用 iOS SDK 编译）。上游最近给 metal2vulkan 补了一大块 Adreno 的原地读修复（`gpu/patches/metal2vulkan.patch`、`docs/gpu/in-place-attachment-reads.md`），一并打上。
2. **临时缓解**：在 App 数据目录放一个 `no-gpu` 文件（强制 CPU 渲染），并用 `files/ikernel.args` 里的 `--refresh 30` 降低刷新压力。

---

## 目录结构

```
kernel/            内核（XNU 的替身）。resolv.cpp 是本 fork 的解析器
app/src/           App 的 Java 代码。PanelView.java / MainActivity.java 有手势修复
device/15pro.env   小米 15 Pro 的设备档案：硬件事实、已知问题、诊断提示
scripts-15pro/     构建、安装、诊断脚本（不依赖 Mac），以及共用 iOS 系统文件的脚本
patches/           相对上游的补丁导出
upstream/          官方 v0.2 APK 放这里（构建时取它的 GPU 组件）。不在版本控制里，
                   由 scripts-15pro/fetch-upstream.sh 下载
```

### 与上游的关系

代码主体是上游 `main` 的完整副本（本仓库的 fork 点，上游历史完整保留），本 fork 只改动这些文件：

```
kernel/resolv.cpp                      新增：把手机的 DNS 服务器写进 guest 的 resolv.conf
kernel/resolv.h                        新增：接口声明
kernel/main.cpp                        启动时写 resolv.conf
CMakeLists.txt                         加入 resolv.cpp
app/src/.../MainActivity.java          excludeBottom() 手势排除区
app/src/.../PanelView.java             homeSwipe() 识别并转交 iOS
app/src/.../Kernel.java                把面板端口告诉内核（--panel-port）
```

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
| `libgpuhost.so` / `libreims_vgpu*.so` | 官方 v0.2 包（GPU 硬渲染，重建需要 Rust + iOS SDK） |
| `assets/gpu/reims-graphics.bundle/` | 官方 v0.2 包（Metal bundle，重建需要 iOS SDK） |
| `assets/audio/iDroidAudio.driver/` | 官方 v0.2 包（扬声器驱动，需要 Xcode） |
| `assets/daemons/idroid-installd` | 官方 v0.2 包（IPA 安装器，需要 Xcode） |
| `assets/daemons/idroid-dns` | **没有**：要 iOS SDK。DNS 靠 `kernel/resolv.cpp` |

上游 v0.2 之后的 `guest/installer/`、`guest/audio/` 没有改动，所以复用官方包的 IPA
安装器和扬声器驱动是安全的。

**`gpu/` 有一点不同，要说清楚**：v0.2 之后上游只改了两样东西——`gpu/README.md` 和
`gpu/patches/metal2vulkan.patch`（`+467` 行，Adreno 的原地读修复）。也就是说
**不用 Mac 的构建拿到的 metal2vulkan 就是 v0.2 那版，没有这些 Adreno 修复**。对
Adreno 830 来说这是实打实的差别：`f0847dc` 修的正是「原地读 framebuffer 时数据被
弄坏」，那类崩溃在 Adreno 上出现过。想要修复版，只能在 Mac 上重建 bundle（见下文
第 3 节）。

**没有 Go 时的差别**：官方 v0.2 的 `libfwprep.so` 少一个「从本地 IPSW 文件安装」的功能
（`-local-ipsw` 参数是 v0.2 之后才有的）。从网络下载并安装固件的流程不受影响。

**没有 idroid-dns 时的差别**：Network.framework 的地址查询没有专门的守护进程来答，
guest 自己的解析器（经典路径）来答——这正是 `kernel/resolv.cpp` 写 resolv.conf 的原因。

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
| `APP_ID` | `dev.idroid.panel` | 换一个包名，和官方版并排装（见上文） |
| `APP_PORT` | `27042` | 面板链路的端口（音频链路是它 +1） |
| `APP_LABEL` | `iDroid` | 桌面上的名字 |
| `APK_NAME` | 自动 | 输出的 APK 文件名 |
| `VERSION_NAME` / `VERSION_CODE` | 从 git 来 | 版本名与版本号 |
| `KEYSTORE_FILE` | `scripts-15pro/debug.keystore` | 用哪个密钥签名 |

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

- ✅ 内核编译通过（arm64 静态可执行文件，9.4 MB），含上游的网络栈
  （`kernel/bsd_net.cpp`）和本 fork 的解析器（`kernel/resolv.cpp`）
- ✅ App 的 Java 编译通过，APK 构建成功（16,975,851 字节）
- ✅ APK 签名验证通过（v2 + v3，`CN=iDroid 15 Pro debug`）
- ✅ APK 内容核对：GPU 硬渲染组件、扬声器驱动、IPA 安装器、固件准备工具
  共 11 项与官方 v0.2 包**逐字节一致**；`classes.dex`、`resources.arsc`、
  `AndroidManifest.xml` 三个本机构建的部分确实不同
- ✅ 内核二进制里确实带着本 fork 的解析器（`net.dns1`…`net.dns4`、`resolv.conf`
  字符串在内；官方 v0.2 的内核里没有）
- ✅ 两个包名都能构建（`dev.idroid.panel` 与 `dev.idroid.panel15`），逐项核对过
  改写结果：包名、`taskAffinity`、provider 的 `authorities`、面板端口
  （27042 / 27043）、音频端口（+1）、GPU 的抽象 socket 名
  （`@dev.idroid.panel.gpu` / `@dev.idroid.panel15.gpu`）
- ✅ 从全新的 clone 构建通过：`git clone` → `fetch-upstream.sh` → `build-apk.sh`
  （`fetch-upstream.sh` 走镜像约 7.5 MB/s，SHA-256 校验通过）
- ✅ `patches/` 里两个补丁在纯上游基线上 `git apply --check` 干净通过
- ⏳ **未在真机验证**：三个修复的实际效果待小米 15 Pro 实测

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
