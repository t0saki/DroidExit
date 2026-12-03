# DroidExit

<p align="center">
  <strong>把闲置或随身 Android 手机的 Wi-Fi / 4G / 5G 网络一键变成高可用代理出口节点（Exit Node）</strong><br/>
  <em>Turn any Android phone's Wi-Fi or Cellular connection into a persistent VLESS / SOCKS5 / HTTP exit node — with split Wi-Fi + Cellular routing, built-in <code>frpc</code>, and seamless EasyTier / Tailscale support.</em>
</p>

<p align="center">
  <a href="https://github.com/t0saki/DroidExit/actions/workflows/build.yml"><img src="https://github.com/t0saki/DroidExit/actions/workflows/build.yml/badge.svg" alt="Android CI"></a>
  <a href="https://github.com/t0saki/DroidExit/actions/workflows/release.yml"><img src="https://github.com/t0saki/DroidExit/actions/workflows/release.yml/badge.svg" alt="Release APK"></a>
  <a href="https://github.com/t0saki/DroidExit/releases"><img src="https://img.shields.io/github/v/release/t0saki/DroidExit?include_prereleases&label=Release" alt="Latest Release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-10b981.svg" alt="License: MIT"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(arm64--v8a)-3DDC84?logo=android&logoColor=white" alt="Android 8.0+ arm64-v8a">
</p>

<p align="center">
  <a href="#-简体中文说明">简体中文</a> •
  <a href="#-english-documentation">English</a> •
  <a href="https://github.com/t0saki/DroidExit/releases">下载 APK / Releases</a>
</p>

---

## 🇨🇳 简体中文说明

**DroidExit** 是一款无需 Root 的开源 Android 代理出口节点应用（Kotlin + Jetpack Compose Material 3，支持 Android 8.0 ~ Android 15）。它内置原生 Android Bionic 编译的 **`sing-box`** 与 **`frpc`** 核心，可将手机当前网络（或**连着 Wi-Fi 的同时强制走 4G/5G 蜂窝数据**）转化为标准 **VLESS（TCP / WebSocket / Reality）**、**SOCKS5（含 UDP Associate）** 与 **HTTP** 代理出口，供异地设备通过公网 `frps` 或 `EasyTier` / `Tailscale` / 局域网直连使用。

### ✨ 核心特性

- **多协议高性能代理入站（基于 `sing-box`）**
  - **VLESS 入站**：支持纯 TCP、WebSocket (`ws`) 以及 **VLESS + Reality**（内置一键调用核心生成 X25519 公私钥对与随机 UUID）。
  - **SOCKS5 入站**：支持完整 TCP 与 `UDP ASSOCIATE` 转发，支持可选账号密码认证。
  - **HTTP 代理入站**：开箱即用的标准 HTTP/HTTPS 代理，支持可选账号密码认证。
- **Wi-Fi 与蜂窝数据分流出口（强制走流量 / 强制走 Wi-Fi）**
  - 利用 Android `ConnectivityManager.requestNetwork` 同时激活并保持目标物理网卡连接，配合应用内高速本地网卡绑定桥（`NetworkBoundSocksBridge` + `Network.bindSocket`）：
  - **典型场景**：手机连着家里/办公室 Wi-Fi（保持局域网低延迟直连、`EasyTier` P2P 直连或稳定的 `frpc` 隧道），但所有代理访问的出口流量**强制走手机 4G/5G 蜂窝移动网络**（获得独立住宅/移动蜂窝 IP）！
- **双模访问：内置 `frpc` 穿透 + 外置 `EasyTier` / `Tailscale` 原生兼容**
  - **内置 `frpc` (`v0.61.1`)**：填写公网 `frps` 地址与 Token 即可一键把 VLESS / SOCKS5 / HTTP 映射至公网端口，支持 TLS 加密与**完全自定义 `frpc.toml`** 高级模式。
  - **外置组网零冲突直连**：由于 DroidExit **不占用系统 `VpnService`**，它可以与手机上运行的 **EasyTier、Tailscale、ZeroTier、WireGuard** 完美共存！无需开启 `frpc`，在「概览」页即可直接看到识别出的虚拟网卡 IP 并一键生成对应分享链接与二维码。
- **一键分享链接与二维码**
  - 自动针对本机局域网 IP、虚拟组网 IP（`tun` / `utun` / `tailscale` / `easytier`）以及 `frps` 公网地址生成标准 `vless://`、`socks://` 链接与 HTTP 代理串，支持一键复制或弹出二维码供客户端扫码导入。
- **针对国产定制 ROM 与 Android 14/15 的多层后台保活**
  - 合规 `specialUse` 常驻前台服务通知（实时展示运行状态、出口网络与端口，支持通知栏快捷重启/停止）。
  - `PARTIAL_WAKE_LOCK`（防息屏 CPU 休眠）+ 高性能 `WifiLock`。
  - 可选**零振幅静音 `AudioTrack` 后台循环**（不抢占其他音乐/视频 App 音频焦点）+ **15 分钟 `WorkManager` 守护巡检自愈** + **开机自启**。
  - 内置小米澎湃 HyperOS/MIUI、华为 HarmonyOS、OPPO ColorOS、vivo OriginOS、三星 OneUI 后台防杀设置向导。
- **Android 14 / 15 原生兼容（16KB Page Size Ready）**
  - `libsingbox.so` 与 `libfrpc.so` 均使用 Android NDK `CGO_ENABLED=1 GOOS=android GOARCH=arm64` 交叉编译为真正的 **Android Bionic PIE 可执行文件**，开启 `-Wl,-z,max-page-size=16384` 对齐：彻底规避静态 Linux 二进制在 Android 14/15 上的 `seccomp` 信号强杀、DNS 解析失效及 SELinux 执行拦截问题。

### 🏗️ 工作架构

```mermaid
flowchart LR
    subgraph Clients["远端 / 局域网客户端"]
        C1["代理客户端<br/>(v2rayNG / Clash / sing-box / 浏览器)"]
    end

    subgraph Access["接入层（任选其一或同时使用）"]
        A1["局域网 Wi-Fi 直连<br/>192.168.x.x"]
        A2["外置 EasyTier / Tailscale<br/>虚拟网卡 IP (无 VpnService 冲突)"]
        A3["公网 frps 服务端<br/>⇄ 内置 frpc 反向隧道"]
    end

    subgraph Phone["Android 手机 (DroidExit, 无须 Root)"]
        SB["内置 sing-box 入站<br/>VLESS (TCP/WS/Reality) · SOCKS5 · HTTP"]
        M1["跟随系统默认网络<br/>Direct Outbound + Android DNS"]
        M2["NetworkBoundSocksBridge<br/>(127.0.0.1 TCP + UDP Associate)<br/>Network.bindSocket(...)"]
    end

    subgraph Uplink["目标出口物理网络"]
        U1(("4G / 5G 蜂窝流量<br/>TRANSPORT_CELLULAR"))
        U2(("Wi-Fi 宽带出口<br/>TRANSPORT_WIFI"))
    end

    C1 --> A1 & A2 & A3
    A1 & A2 & A3 --> SB
    SB -- "FOLLOW_SYSTEM" --> M1 --> U1 & U2
    SB -- "FORCE_CELLULAR / FORCE_WIFI" --> M2
    M2 -- "强制绑定蜂窝网卡" --> U1
    M2 -- "强制绑定 Wi-Fi 网卡" --> U2
```

### 🚀 快速上手

1. **安装应用**：前往 [Releases](https://github.com/t0saki/DroidExit/releases) 下载最新 `DroidExit-v*-arm64-v8a.apk` 并安装到 Android 8.0+（`arm64-v8a`）手机。
2. **配置入站协议（「入站」页）**：
   - 默认开启 VLESS (`10443`)、SOCKS5 (`1080`)、HTTP (`8080`)。
   - 如需公网暴露，强烈建议开启 **VLESS + Reality**（点击「使用核心生成密钥对」自动生成私钥与公钥）或为 SOCKS5 / HTTP 设置强用户名与密码，然后点击 **保存并应用**。
3. **选择打通方式（「穿透」页 或 外置组网）**：
   - **方式 A（外置 EasyTier / Tailscale / 局域网直连）**：保持「穿透」页 `frpc` 关闭，直接打开手机上的 EasyTier 或 Tailscale 组网软件，回到 DroidExit「概览」页点击刷新本机地址即可看到组网 IP。
   - **方式 B（内置 `frpc` 公网穿透）**：在「穿透」页开启 `frpc`，填入你的 `frps` 服务器地址、端口（如 `7000`）、Token 以及需要映射的远端端口，保存即可。
4. **选择出口网络与启动（「概览」页）**：
   - 选择 **跟随系统默认**、**强制走蜂窝数据 (Wi-Fi 共存)**（需保持移动数据开关开启）或 **强制走 Wi-Fi**。
   - 点击顶部卡片 **启动服务**，随后在下方「一键分享节点 / 二维码」区域复制 `vless://` / `socks://` 链接或直接扫码导入客户端！
5. **开启后台保活（「保活」页）**：
   - 点击「申请忽略电池优化」，并参照页面下方的手机品牌专属防杀指南锁定后台自启动与省电无限制权限。

---

## 🌍 English Documentation

**DroidExit** is a rootless, open-source Android application (`minSdk = 26`, `targetSdk = 35`, Kotlin 2.0 + Jetpack Compose Material 3) that transforms an Android device's Wi-Fi or Cellular connection into a reliable proxy exit node. Powered by genuine Android Bionic builds of **`sing-box`** and **`frpc`**, it exposes **VLESS (TCP / WebSocket / Reality)**, **SOCKS5 (TCP + UDP)**, and **HTTP** proxy inbounds with multi-layer background keep-alive.

### Key Highlights

1. **Split Wi-Fi + Forced Cellular Routing (`FORCE_CELLULAR`)**:
   Keep your Android device on Wi-Fi (for low-latency LAN reachability, P2P `EasyTier` / `Tailscale` mesh, or stable `frpc` control channels) while routing 100% of proxy outbound TCP & UDP traffic over **4G/5G Cellular data** via `ConnectivityManager.requestNetwork` and `NetworkBoundSocksBridge` (`Network.bindSocket`).
2. **Coexists with EasyTier / Tailscale / WireGuard**:
   DroidExit does **not** claim Android's single-slot `VpnService`. You can run external overlay VPN apps alongside DroidExit for direct P2P access, or enable the built-in **`frpc` (`v0.61.1`)** client (with GUI port mapping or raw custom `frpc.toml`) to expose ports through a public `frps` relay.
3. **1-Tap Share Links & QR Codes**:
   Automatically builds `vless://`, `socks://`, and `host:port` share strings and QR codes across all detected LAN, VPN/Overlay, and `frps` endpoints.
4. **Android 14 / 15 Native Execution & 16KB Page Alignment**:
   Native binaries (`libsingbox.so` `v1.11.4` and `libfrpc.so` `v0.61.1`) are cross-compiled with `CGO_ENABLED=1 GOOS=android GOARCH=arm64` against the Android NDK Bionic toolchain with `-Wl,-z,max-page-size=16384`, extracted via `nativeLibraryDir` (`extractNativeLibs="true"` + `useLegacyPackaging = true`) for full SELinux, Bionic DNS, and seccomp compatibility.

---

## 🛠️ 构建指南 / Building from Source

### 环境要求 / Prerequisites
- **JDK 17** (Temurin recommended)
- **Android SDK** (`platforms;android-35`, `build-tools;35.0.0`) & **Android NDK** (`r26+` / `r27+`, exported as `ANDROID_NDK_LATEST_HOME` or `ANDROID_NDK_HOME`)
- **Go 1.23+** (used by `scripts/fetch_or_build_binaries.sh` to cross-compile `sing-box` and `frpc` for `android/arm64`)

### 本地编译步骤 / Local Build

```bash
# 1. 克隆仓库 / Clone repository
git clone https://github.com/t0saki/DroidExit.git
cd DroidExit

# 2. 交叉编译 Android ARM64 原生核心 (libsingbox.so & libfrpc.so)
#    Cross-compile genuine Android Bionic PIE ARM64 binaries
./scripts/fetch_or_build_binaries.sh

# 3. 运行单元测试、Lint 检查并构建 Debug APK
#    Run unit tests, Android Lint, and assemble Debug APK
./gradlew testDebugUnitTest lintDebug assembleDebug

# 生成产物路径 / Output APK:
# app/build/outputs/apk/debug/app-debug.apk
```

### GitHub Actions 自动构建与发布 / CI & Release Workflows

- **`.github/workflows/build.yml` (`Android CI`)**：每次推送到 `main` 或发起 PR 时自动编译并缓存 `jniLibs`，执行单元测试、`lintDebug` 与 `assembleDebug`，并上传 `DroidExit-debug-arm64` 构建产物。
- **`.github/workflows/release.yml` (`Release APK`)**：推送 `v*` 标签（如 `git tag v0.1.0 && git push origin v0.1.0`）或手动触发 `workflow_dispatch` 时，自动构建签名版 Release APK、生成 `.sha256` 校验文件并发布到 GitHub Releases。

### 🔐 可选：自定义签名证书 Secrets / Optional Custom Release Signing Secrets

默认情况下，即使**未配置任何仓库 Secret**，`release.yml` 也会在构建时通过 `keytool` 自动生成干净的发布签名密钥库并产出可直接安装的签名版 Release APK。

如果你希望自己 Fork 后的仓库在每次版本升级时**保持相同的 APK 签名证书（支持覆盖安装升级）**，可在 GitHub 仓库的 `Settings -> Secrets and variables -> Actions` 中配置以下可选 Secrets：

| Secret 名称 / Name | 必填 / Required | 说明 / Description |
| :--- | :---: | :--- |
| `SIGNING_KEY_BASE64` | 可选 (Optional) | `.jks` 或 `.p12` 签名证书文件的 Base64 编码字符串（例如：`base64 -w 0 release.jks`） |
| `SIGNING_STORE_PASSWORD` | 当配置上方密钥时必填 | Keystore 密钥库密码 (`storePassword`) |
| `SIGNING_KEY_ALIAS` | 当配置上方密钥时必填 | 签名密钥别名 (`keyAlias`) |
| `SIGNING_KEY_PASSWORD` | 可选 (默认同库密码) | 密钥别名密码 (`keyPassword`) |

---

## 📄 开源许可与致谢 / License & Acknowledgements

- 本项目基于 [MIT License](LICENSE) 开源（Copyright © 2026 tosaki）。
- 核心网络与穿透能力致谢开源社区项目：
  - [SagerNet/sing-box](https://github.com/SagerNet/sing-box) (GPLv3 / Universal Proxy Platform)
  - [fatedier/frp](https://github.com/fatedier/frp) (Apache-2.0 / Fast Reverse Proxy)
