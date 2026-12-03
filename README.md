# DroidExit

<p align="center">
  <strong>把闲置或海外随身 Android 手机的 Wi-Fi / 4G / 5G 网络一键变成高可用代理出口节点（Exit Node）</strong><br/>
  <em>Turn any Android phone's Wi-Fi or Cellular connection into a persistent VLESS / SOCKS5 / HTTP exit node — with split Wi-Fi + Cellular routing, zero-VPS Cloudflare Tunnel (<code>cloudflared</code>), built-in <code>frpc</code>, and seamless EasyTier / Tailscale support.</em>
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

**DroidExit** 是一款无需 Root 的开源 Android 代理出口节点应用（Kotlin 2.0 + Jetpack Compose Material 3，支持 Android 8.0 ~ Android 15）。它内置原生 Android Bionic 编译的 **`sing-box`**、**`cloudflared`** 与 **`frpc`** 三大核心，默认针对**海外 / 新加坡 (SG) 等国际运营商网络环境**调优（默认 `1.1.1.1` / `8.8.8.8` Anycast DNS、`cloudflared` 默认 `auto` QUIC 低延迟传输），可将手机当前网络（或**连着 Wi-Fi 的同时强制走 4G/5G 蜂窝移动数据**）一键发布为 **VLESS（TCP / WebSocket / Reality / Cloudflare TLS）**、**SOCKS5（含 UDP Associate）** 与 **HTTP** 代理出口。

### ✨ 核心特性

- **多协议高性能代理入站（基于 `sing-box` `v1.11.4`）**
  - **VLESS 入站**：支持纯 TCP、WebSocket (`ws`) 以及 **VLESS + Reality**（内置一键调用核心生成 X25519 公私钥对与随机 UUID）。
  - **SOCKS5 入站**：支持完整 TCP 与 `UDP ASSOCIATE` 转发，支持可选账号密码认证。
  - **HTTP 代理入站**：开箱即用的标准 HTTP/HTTPS 代理，支持可选账号密码认证。
- **Wi-Fi 与蜂窝数据分流出口（强制走流量 / 强制走 Wi-Fi）**
  - 利用 Android `ConnectivityManager.requestNetwork` 同时激活并保持目标物理网卡连接，配合应用内高速本地网卡绑定桥（`NetworkBoundSocksBridge` + `Network.bindSocket`）：
  - **典型场景**：部署在新加坡/海外的手机连着室内 Wi-Fi（保持局域网控制、低延迟连接 Cloudflare SG 边缘或 `frps` / `EasyTier`），同时让所有代理出口请求**强制走手机 4G/5G SIM 卡蜂窝流量**（获得纯净原生移动运营商住宅/蜂窝 IP）！
- **三模灵活打通：内置 `cloudflared`（免 VPS）+ 内置 `frpc` + 外置 `EasyTier` / `Tailscale`**
  - **内置 Cloudflare Tunnel (`libcloudflared.so` `2025.2.0`) — 无需自备公网 VPS**：
    - 启用后自动挂载独立本地回环 `VLESS + WebSocket` 入站（`127.0.0.1:18443`），与主 VLESS 入站（如 TCP/Reality）互不干扰。
    - **免账号临时域名模式 (`TryCloudflare`)**：零配置一键生成 `https://*.trycloudflare.com` 公网 443 TLS `VLESS+WS+TLS` 分享链接与二维码。
    - **Zero Trust 固定域名 Token 模式**：填入 Cloudflare Zero Trust 后台签发的 Tunnel Token 与绑定的自定义域名（后台 Public Hostname Service URL 填写 `http://127.0.0.1:18443`），持久稳定。
    - 默认采用 **`auto`（QUIC 优先，海外/SG 连接 Cloudflare 边缘延迟最低，自动回退）**，同时提供可选 `quic` 或 `http2`（供 UDP 受限网络选配）。
  - **内置 `frpc` (`libfrpc.so` `v0.61.1`)**：填写自建公网 `frps` 地址与 Token 即可把任意 TCP 协议（VLESS Reality / SOCKS5 / HTTP）映射至公网端口，支持 TLS 与**完全自定义 `frpc.toml`** 高级模式（默认 DNS `1.1.1.1`）。
  - **外置组网零冲突直连**：DroidExit **不占用系统 `VpnService`**，可与手机上的 **EasyTier、Tailscale、ZeroTier、WireGuard** 同时运行，直接通过虚拟网卡 IP 低延迟直连。
- **一键分享链接与二维码**
  - 自动汇总局域网 IP、EasyTier/Tailscale 虚拟网卡 IP、`frps` 公网地址以及 **Cloudflare Tunnel `443` TLS 域名**，一键复制 `vless://` / `socks://` / HTTP 代理串或生成二维码扫码导入。
- **持久后台保活与可选 ROM 调优**
  - 标准 Android 14/15 `specialUse` 常驻前台服务通知（实时展示运行状态、出口网络、`frpc` 与 `Cloudflare` 隧道域名，支持通知栏重启/停止）。
  - `PARTIAL_WAKE_LOCK` + 高性能 `WifiLock` + **15 分钟 `WorkManager` 巡检自愈** + **开机自启** + 可选零振幅静音 `AudioTrack` 保活（不抢占音频焦点）。
  - 附带折叠式可选系统省电白名单向导（原生 Android AOSP / Samsung OneUI，以及可选的小米/华为/OPPO/vivo 后台设置提示）。
- **Android 14 / 15 原生兼容（16KB Page Size Ready）**
  - `libsingbox.so`、`libfrpc.so`、`libcloudflared.so` 全部基于 Android NDK `CGO_ENABLED=1 GOOS=android GOARCH=arm64` 编译为原生 **Android Bionic PIE 可执行文件**并开启 `-Wl,-z,max-page-size=16384` 对齐，完美兼容 Android 10~15 SELinux、Bionic DNS 与 seccomp 沙箱。

### 🏗️ 工作架构

```mermaid
flowchart LR
    subgraph Clients["远端 / 异地客户端"]
        C1["代理客户端<br/>(sing-box / v2rayNG / Shadowrocket / Mihomo)"]
    end

    subgraph Access["公网 / 组网接入层（可单选或组合开启）"]
        A0["Cloudflare 全球边缘 (443 TLS)<br/>⇄ 内置 cloudflared (TryCloudflare / Token)<br/>(无需公网 VPS, 默认 auto QUIC)"]
        A1["公网 frps 服务端<br/>⇄ 内置 frpc 反向隧道"]
        A2["外置 EasyTier / Tailscale / 局域网<br/>虚拟网卡或 LAN IP 直连 (无 VpnService 冲突)"]
    end

    subgraph Phone["Android 手机 (DroidExit, 无须 Root)"]
        CFIN["回环 VLESS+WS 入站<br/>127.0.0.1:18443"]
        SB["sing-box 主入站<br/>VLESS (TCP/WS/Reality) · SOCKS5 · HTTP"]
        M1["跟随系统默认网络<br/>Direct Outbound + 1.1.1.1 / 系统 DNS"]
        M2["NetworkBoundSocksBridge<br/>(127.0.0.1 TCP + UDP Associate)<br/>Network.bindSocket(...)"]
    end

    subgraph Uplink["目标出口物理网络 (如新加坡 SG 运营商)"]
        U1(("4G / 5G 蜂窝流量<br/>TRANSPORT_CELLULAR"))
        U2(("Wi-Fi 宽带出口<br/>TRANSPORT_WIFI"))
    end

    C1 --> A0 & A1 & A2
    A0 --> CFIN --> M1 & M2
    A1 & A2 --> SB
    SB -- "FOLLOW_SYSTEM" --> M1 --> U1 & U2
    SB -- "FORCE_CELLULAR / FORCE_WIFI" --> M2
    M2 -- "强制绑定蜂窝网卡" --> U1
    M2 -- "强制绑定 Wi-Fi 网卡" --> U2
```

### 🚀 快速上手

1. **安装应用**：前往 [Releases](https://github.com/t0saki/DroidExit/releases) 下载最新 `DroidExit-v*-arm64-v8a.apk` 并安装到 Android 8.0+（`arm64-v8a`）手机。
2. **选择打通方式（「穿透」页 或 外置组网）**：
   - **方式 A — 免 VPS 公网发布（内置 `Cloudflare Tunnel`）**：在「穿透」页开启 **Cloudflare Tunnel**，选择 **免账号临时域名 (TryCloudflare)**（零配置自动生成 `*.trycloudflare.com`）或 **固定域名 Token 模式**（在 Cloudflare Zero Trust 后台将 Public Hostname 指向 `http://127.0.0.1:18443`），传输协议保持默认 **`AUTO`**（海外/SG 自动优先使用低延迟 QUIC；仅当本地网络阻断 UDP 时才需改选 `HTTP2`）。
   - **方式 B — 自有 VPS 端口映射（内置 `frpc`）**：开启 `frpc`，填入 `frps` 地址、端口（`7000`）、Token（默认 DNS `1.1.1.1`）以及需要暴露的远端端口。
   - **方式 C — 外置 `EasyTier` / `Tailscale` / 局域网直连**：保持 `cloudflared` 与 `frpc` 关闭，直接通过「概览」页检测到的局域网或虚拟网卡 IP 访问。
3. **配置入站协议（「入站」页）**：
   - 按需开启或调整 VLESS (`10443`，支持一键生成 Reality X25519 密钥对)、SOCKS5 (`1080`)、HTTP (`8080`) 入站。
4. **选择出口网络并启动（「概览」页）**：
   - 选择 **跟随系统默认**、**强制走蜂窝数据 (Wi-Fi 共存)** 或 **强制走 Wi-Fi**，点击 **启动服务**。
   - 在下方「一键分享节点 / 二维码」卡片直接复制 `vless://`（含 Cloudflare 443 TLS 节点）或扫码导入客户端！

---

## 🌍 English Documentation

**DroidExit** is a rootless, open-source Android application (`minSdk = 26`, `targetSdk = 35`, Kotlin 2.0 + Jetpack Compose Material 3) that turns an Android device's Wi-Fi or 4G/5G Cellular connection into a persistent proxy exit node. Tuned out of the box for **international / Singapore (SG) ISP deployments** (`1.1.1.1` / `8.8.8.8` Anycast DNS defaults and QUIC-first `auto` Cloudflare edge transport), it bundles genuine Android Bionic ARM64 builds of **`sing-box`**, **`cloudflared`**, and **`frpc`**.

### Key Highlights

1. **Split Wi-Fi + Forced Cellular Routing (`FORCE_CELLULAR`)**:
   Keep the phone connected to Wi-Fi (for LAN management, `EasyTier`/`Tailscale` mesh, or stable tunnel uplinks) while binding 100% of outbound proxy TCP & UDP sockets directly to **4G/5G Cellular data** via `ConnectivityManager.requestNetwork` + `NetworkBoundSocksBridge` (`Network.bindSocket`).
2. **Three Flexible Connectivity Modes**:
   - **Built-in Cloudflare Tunnel (`libcloudflared.so` `2025.2.0`) — No VPS Required**: Automatically provisions a dedicated loopback `VLESS + WebSocket` inbound (`127.0.0.1:18443`) and exposes it over Cloudflare's global TLS edge on port `443` via either zero-config **TryCloudflare (`*.trycloudflare.com`)** or a **Zero Trust Named Tunnel Token** (`auto` QUIC-first protocol by default, with `quic` and `http2` selectable).
   - **Built-in `frpc` (`libfrpc.so` `v0.61.1`)**: Publishes VLESS (TCP/Reality/WS), SOCKS5, and HTTP ports through your own `frps` server (`1.1.1.1` default DNS, full custom `frpc.toml` override supported).
   - **External Overlay Mesh (`EasyTier` / `Tailscale` / `WireGuard`)**: DroidExit never claims Android's `VpnService`, so overlay VPN apps run side-by-side without conflict.
3. **1-Tap Share Links & QR Codes**:
   Generates ready-to-import `vless://` (including `vless+ws+tls` for active Cloudflare Tunnels), `socks://`, and HTTP proxy strings + QR codes.
4. **Android 14 / 15 Native Execution & 16KB Page Alignment**:
   `libsingbox.so` (`v1.11.4`), `libfrpc.so` (`v0.61.1`), and `libcloudflared.so` (`2025.2.0`) are cross-compiled with `CGO_ENABLED=1 GOOS=android GOARCH=arm64` and `-Wl,-z,max-page-size=16384`, extracted to `nativeLibraryDir` for full SELinux, Bionic DNS, and seccomp compatibility.

---

## 🛠️ 构建指南 / Building from Source

### 环境要求 / Prerequisites
- **JDK 17** (Temurin recommended)
- **Android SDK** (`platforms;android-35`, `build-tools;35.0.0`) & **Android NDK** (`r26+` / `r27+`, exported as `ANDROID_NDK_LATEST_HOME` or `ANDROID_NDK_HOME`)
- **Go 1.24+** (used by `scripts/fetch_or_build_binaries.sh` to cross-compile `sing-box`, `frpc`, and `cloudflared` for `android/arm64`)

### 本地编译步骤 / Local Build

```bash
# 1. 克隆仓库 / Clone repository
git clone https://github.com/t0saki/DroidExit.git
cd DroidExit

# 2. 交叉编译 Android ARM64 原生核心 (libsingbox.so, libfrpc.so & libcloudflared.so)
#    Cross-compile genuine Android Bionic PIE ARM64 binaries
./scripts/fetch_or_build_binaries.sh

# 3. 运行单元测试、Lint 检查并构建 Debug APK
#    Run unit tests, Android Lint, and assemble Debug APK
./gradlew testDebugUnitTest lintDebug assembleDebug

# 生成产物路径 / Output APK:
# app/build/outputs/apk/debug/app-debug.apk
```

### GitHub Actions 自动构建与发布 / CI & Release Workflows

- **`.github/workflows/build.yml` (`Android CI`)**：每次推送到 `main` 或发起 PR 时自动编译并缓存 `jniLibs`（`libsingbox.so`、`libfrpc.so`、`libcloudflared.so`），执行单元测试、`lintDebug` 与 `assembleDebug`，并上传 `DroidExit-debug-arm64` 构建产物。
- **`.github/workflows/release.yml` (`Release APK`)**：推送 `v*` 标签（如 `git tag v0.1.0 && git push origin v0.1.0`）或手动触发 `workflow_dispatch` 时，自动构建签名版 Release APK、校验三枚原生 `.so` 核心与 APK 签名、生成 `.sha256` 校验文件并发布到 GitHub Releases。

### 🔐 可选：自定义签名证书 Secrets / Optional Custom Release Signing Secrets

默认情况下，即使**未配置任何仓库 Secret**，`release.yml` 也会在构建时通过 `keytool` 自动生成干净的发布签名密钥库并产出可直接安装的签名版 Release APK。

如果你希望仓库在每次版本升级时**保持固定一致的 APK 签名证书（支持直接覆盖安装升级）**，可在 GitHub 仓库的 `Settings -> Secrets and variables -> Actions` 中配置以下可选 Secrets：

| Secret 名称 / Name | 必填 / Required | 说明 / Description |
| :--- | :---: | :--- |
| `SIGNING_KEY_BASE64` | 可选 (Optional) | `.jks` 或 `.p12` 签名证书文件的 Base64 单行字符串（例如：`base64 -w 0 release.p12`） |
| `SIGNING_STORE_PASSWORD` | 当配置上方密钥时必填 | Keystore 密钥库密码 (`storePassword`) |
| `SIGNING_KEY_ALIAS` | 当配置上方密钥时必填 | 签名密钥别名 (`keyAlias`) |
| `SIGNING_KEY_PASSWORD` | 可选 (默认同库密码) | 密钥别名密码 (`keyPassword`) |

---

## 📄 开源许可与致谢 / License & Acknowledgements

- 本项目基于 [MIT License](LICENSE) 开源（Copyright © 2026 tosaki）。
- 核心网络与穿透能力致谢开源社区项目：
  - [SagerNet/sing-box](https://github.com/SagerNet/sing-box) (GPLv3 / Universal Proxy Platform)
  - [cloudflare/cloudflared](https://github.com/cloudflare/cloudflared) (Apache-2.0 / Cloudflare Tunnel Client)
  - [fatedier/frp](https://github.com/fatedier/frp) (Apache-2.0 / Fast Reverse Proxy)
