# DroidExit

<p align="center">
  <strong>把闲置或海外 5G Android 手机的 Wi-Fi / 4G / 5G 网络一键变成高可用代理出口节点（Exit Node）</strong><br/>
  <em>Turn any Android phone's Wi-Fi or 5G Cellular connection into a persistent VLESS / SOCKS5 / HTTP exit node — with built-in Cloudflare DDNS (5G IPv6 direct), split Wi-Fi + Cellular routing, zero-VPS Cloudflare Tunnel (<code>cloudflared</code>), built-in <code>frpc</code>, and seamless EasyTier / Tailscale support.</em>
</p>

<p align="center">
  <a href="https://github.com/t0saki/DroidExit/actions/workflows/build.yml"><img src="https://github.com/t0saki/DroidExit/actions/workflows/build.yml/badge.svg" alt="Android CI"></a>
  <a href="https://github.com/t0saki/DroidExit/actions/workflows/release.yml"><img src="https://github.com/t0saki/DroidExit/actions/workflows/release.yml/badge.svg" alt="Release APK"></a>
  <a href="https://github.com/t0saki/DroidExit/releases"><img src="https://img.shields.io/github/v/release/t0saki/DroidExit?include_prereleases&label=Release" alt="Latest Release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-10b981.svg" alt="License: MIT"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(arm64%20·%20armv7%20·%20x86__64)-3DDC84?logo=android&logoColor=white" alt="Android 8.0+ Multi-Arch">
</p>

<p align="center">
  <a href="#-安装包架构选型--apk-downloads">下载选型 / Downloads</a> •
  <a href="#-简体中文说明">简体中文</a> •
  <a href="#-english-documentation">English</a> •
  <a href="https://github.com/t0saki/DroidExit/releases">GitHub Releases</a>
</p>

---

## 📦 安装包架构选型 / APK Downloads

每个 [GitHub Release](https://github.com/t0saki/DroidExit/releases) 均提供 **按 CPU 架构拆分的精简签名包（Split APKs）** 与 **全架构通用包（Universal APK）**，并附带 `SHA256SUMS.txt` 校验值。支持从 `universal` 无缝覆盖升级到对应架构的精简包：

| 安装包文件名 / Asset Name | 适用设备 / Target Devices | 推荐度 / Notes |
| :--- | :--- | :--- |
| **`DroidExit-v*-arm64-v8a.apk`** | 几乎所有主流 64 位 4G/5G Android 手机与平板（如 Samsung Galaxy S20 / 骁龙 / 天玑 / Tensor / Exynos）<br/>*99% of modern 64-bit ARM Android phones & tablets* | ⭐ **首选推荐 (Recommended)** — 体积最小、运行效率最高 |
| **`DroidExit-v*-armeabi-v7a.apk`** | 老旧 32 位 ARM 安卓备用机、随身 Wi-Fi 棒、32 位电视盒子 / 嵌入式开发板<br/>*Legacy 32-bit ARMv7 phones, portable LTE sticks, TV boxes* | 按需选用（32 位设备专用） |
| **`DroidExit-v*-x86_64.apk`** | Android Studio 模拟器、Waydroid、蓝叠/MuMu 等 x86_64 模拟器、x86 软路由/云手机/虚拟机<br/>*x86_64 Android emulators, Waydroid, x86 VMs & mini-PCs* | 模拟器 / x86 环境专用 |
| **`DroidExit-v*-universal.apk`** | 同时内置 `arm64-v8a` + `armeabi-v7a` + `x86_64` 全部三套原生核心<br/>*All-in-one APK bundling all 3 ABIs* | 不确定设备架构时兜底使用（体积较大） |

> 💡 **Obtainium 自动追更过滤正则（Asset Filter Regex）**：
> 在 [Obtainium](https://github.com/ImranR98/Obtainium) 中添加仓库 `https://github.com/t0saki/DroidExit` 时，可在 **「仅限匹配正则表达式的 APK (APK Filter RegEx)」** 中填入对应架构正则以精确匹配安装包：
> - 64 位主力/备用手机（推荐）：`DroidExit-v.*-arm64-v8a\.apk$`
> - 32 位老旧设备：`DroidExit-v.*-armeabi-v7a\.apk$`
> - x86_64 模拟器/虚拟机：`DroidExit-v.*-x86_64\.apk$`
> - 全架构通用包：`DroidExit-v.*-universal\.apk$`

---

## 🇨🇳 简体中文说明

**DroidExit** 是一款无需 Root 的开源 Android 代理出口节点应用（Kotlin 2.0 + Jetpack Compose Material 3，支持 Android 8.0 ~ Android 15，原生支持 `arm64-v8a` / `armeabi-v7a` / `x86_64` 全架构）。它内置原生 Android Bionic 编译的 **`sing-box`**、**`cloudflared`**、**`frpc`** 三大核心以及 **纯原生 Cloudflare DDNS 动态域名引擎**，默认开启 **`::` IPv6/IPv4 双栈监听** 并针对**海外 / 新加坡 (SG) 5G 运营商网络环境**调优（默认 `1.1.1.1` / `8.8.8.8` Anycast DNS、`cloudflared` 默认 `auto` QUIC 低延迟传输），可将手机当前网络（或**连着 Wi-Fi 的同时强制走 4G/5G 蜂窝移动数据**）一键发布为 **VLESS（TCP / WebSocket / Reality / Cloudflare TLS）**、**SOCKS5（含 UDP Associate）** 与 **HTTP** 代理出口。

### ✨ 核心特性

- **双栈高性能多协议入站（基于 `sing-box` `v1.11.4`）**
  - 默认绑定 `::`（同时监听公网/内网 IPv6 `[::]:port` 与 IPv4 `0.0.0.0:port`）。
  - **VLESS 入站**：支持纯 TCP、WebSocket (`ws`) 以及 **VLESS + Reality**（内置一键调用核心生成 X25519 公私钥对与随机 UUID）。
  - **SOCKS5 入站**：支持完整 TCP 与 `UDP ASSOCIATE` 转发，支持可选账号密码认证。
  - **HTTP 代理入站**：开箱即用的标准 HTTP/HTTPS 代理，支持可选账号密码认证。
- **内置 DDNS 动态域名公网直连（专为 5G 公网 IPv6 / 公网 IPv4 打造）**
  - **Cloudflare DNS API v4 原生集成**：仅需填入具备 `Zone:DNS:Edit` 权限的 API Token 与域名（**Zone ID 支持留空自动识别**），即可自动创建或增量更新 DNS 记录。
  - **默认 `IPV6_AAAA` 模式（规避 5G CGNAT 内网 IPv4 污染）**：自动扫描所选出口网卡上的全球单播（Global Unicast）IPv6 地址（自动剔除 `fe80::` 链路本地、`fc00::/7` ULA 与 `100.64.0.0/10` CGNAT），并支持基于绑定网卡的 `1.1.1.1` / `[2606:4700:4700::1111]` `/cdn-cgi/trace` 公网探测兜底；同时可选 `IPV4_A` 或 `DUAL_STACK (A + AAAA)`。
  - **多服务商与毫秒级重绑响应**：除 Cloudflare DNS 外，同时内置 **DuckDNS** 与 **自定义 Webhook URL**（支持 `{domain}`、`{ip}`、`{ipv4}`、`{ipv6}`、`{token}` 占位符）；在服务启动、**5G 基站切换/前缀轮换（2 秒防抖即时触发）**、手动点击「立即同步」及定时周期时自动同步！
  - *(注：5G IPv6 公网直连具有零中转、满速低延迟优势，要求移动运营商未在基站侧封锁入站连接；若运营商开启入站防火墙，可无缝切换至下方的内置 Cloudflare Tunnel 或 `frpc`。)*
- **Wi-Fi 与蜂窝数据分流出口（强制走流量 / 强制走 Wi-Fi）**
  - 利用 Android `ConnectivityManager.requestNetwork` 同时激活并保持目标物理网卡连接，配合应用内高速本地网卡绑定桥（`NetworkBoundSocksBridge` + `Network.bindSocket`）：
  - **典型场景**：部署在新加坡/海外的 5G 手机连着室内 Wi-Fi（保持局域网控制或稳定隧道），同时让所有代理出口流量与 DDNS 网卡探测**强制绑定走 5G SIM 卡蜂窝移动网络**！
- **四维全场景打通：DDNS 公网直连 + 内置 `cloudflared`（免 VPS）+ 内置 `frpc` + 外置 `EasyTier` / `Tailscale`**
  - **内置 Cloudflare Tunnel (`libcloudflared.so` `2025.2.0`) — 无视运营商入站防火墙 & 免 VPS**：
    - 启用后自动挂载独立本地回环 `VLESS + WebSocket` 入站（`127.0.0.1:18443`），支持 **免账号临时域名 (`TryCloudflare`)** 与 **Zero Trust 固定域名 Token 模式**（默认 `auto` QUIC 优先，可选 `quic` / `http2`）。
  - **内置 `frpc` (`libfrpc.so` `v0.61.1`)**：将任意 TCP 协议（VLESS Reality / SOCKS5 / HTTP）映射至自有公网 `frps` 服务器端口，支持自定义 `frpc.toml`（默认 DNS `1.1.1.1`）。
  - **外置组网零冲突直连**：DroidExit **不占用系统 `VpnService`**，可与 **EasyTier、Tailscale、ZeroTier、WireGuard** 完美共存。
- **一键分享链接与二维码（完整兼容 IPv6 `[addr]:port` 与 DDNS 域名）**
  - 自动汇总 **DDNS 域名直连节点**、**Cloudflare Tunnel `443` TLS 节点**、`frps` 公网节点以及本机 IPv4/IPv6 局域网与组网节点，一键复制 `vless://` / `socks://` / HTTP 代理串或生成二维码扫码导入。
- **持久后台保活（Samsung OneUI / 原生 Android / 国产 ROM 全适配）**
  - 标准 Android 14/15 `specialUse` 常驻前台服务通知（实时展示运行状态、出口网络、DDNS/FRP/Cloudflare 状态，支持通知栏快捷重启/停止）。
  - `PARTIAL_WAKE_LOCK` + 高性能 `WifiLock` + **15 分钟 `WorkManager` 巡检自愈** + **开机自启** + 可选零振幅静音 `AudioTrack` 保活 + 折叠式可选系统省电白名单向导（含三星 OneUI 等设置指引）。

### 🏗️ 工作架构

```mermaid
flowchart LR
    subgraph Clients["远端 / 异地客户端"]
        C1["代理客户端<br/>(sing-box / v2rayNG / Shadowrocket / Mihomo)"]
    end

    subgraph Access["公网 / 组网接入层（四选一或组合开启）"]
        AD["5G 公网 IPv6 / IPv4 直连<br/>内置 DDNS (Cloudflare API v4 / DuckDNS / Webhook)<br/>DNS-Only 零中转满速直达 [::]:port"]
        A0["Cloudflare 全球边缘 (443 TLS)<br/>⇄ 内置 cloudflared (TryCloudflare / Token)<br/>(穿透运营商入站防火墙, 无需 VPS)"]
        A1["公网 frps 服务端<br/>⇄ 内置 frpc 反向隧道"]
        A2["外置 EasyTier / Tailscale / 局域网<br/>虚拟网卡或 LAN IPv4/IPv6 直连"]
    end

    subgraph Phone["Android 5G 手机 (DroidExit, 无须 Root)"]
        CFIN["回环 VLESS+WS 入站<br/>127.0.0.1:18443"]
        SB["sing-box 双栈主入站 ([::]:port)<br/>VLESS (TCP/WS/Reality) · SOCKS5 · HTTP"]
        M1["跟随系统默认网络<br/>Direct Outbound + 1.1.1.1 / 系统 DNS"]
        M2["NetworkBoundSocksBridge<br/>(127.0.0.1 TCP + UDP Associate)<br/>Network.bindSocket(...)"]
    end

    subgraph Uplink["目标出口物理网络 (如新加坡 SG 5G 运营商)"]
        U1(("4G / 5G 蜂窝流量<br/>TRANSPORT_CELLULAR"))
        U2(("Wi-Fi 宽带出口<br/>TRANSPORT_WIFI"))
    end

    C1 --> AD & A0 & A1 & A2
    A0 --> CFIN --> M1 & M2
    AD & A1 & A2 --> SB
    SB -- "FOLLOW_SYSTEM" --> M1 --> U1 & U2
    SB -- "FORCE_CELLULAR / FORCE_WIFI" --> M2
    M2 -- "强制绑定蜂窝网卡" --> U1
    M2 -- "强制绑定 Wi-Fi 网卡" --> U2
```

### 🚀 快速上手

1. **下载安装**：前往 [Releases](https://github.com/t0saki/DroidExit/releases) 按设备架构下载对应 APK（如 Samsung Galaxy S20 等主流手机选择 `DroidExit-v*-arm64-v8a.apk`）并安装。
2. **配置入站协议（「入站」页）**：
   - 默认监听地址为 `::`（IPv6 + IPv4 双栈），按需开启 **VLESS + Reality**（点击「使用核心生成密钥对」一键生成 X25519 密钥对）或带强密码认证的 SOCKS5 / HTTP 入站。
3. **选择公网发布或组网方式（「穿透」页）**：
   - **方式 A — 5G 公网 IPv6 + Cloudflare DDNS 直连（零中转满速）**：开启 **DDNS 动态域名公网直连**，选择 `Cloudflare`，填入域名（如 `s20-exit.example.com`）与 Cloudflare `API Token`（Zone ID 可留空自动识别），记录模式保持默认 **`仅 IPv6 AAAA (推荐·5G 蜂窝)`**，关闭小黄云代理（`DNS Only`），保存即可实时同步手机公网 IPv6！
   - **方式 B — 免 VPS 穿透入站防火墙（内置 `Cloudflare Tunnel`）**：若移动运营商阻断了 5G 入站端口，开启 **Cloudflare Tunnel**（`TryCloudflare` 临时域名或 `Zero Trust Token` 固定域名，默认 `AUTO` QUIC 优先）。
   - **方式 C — 自有 VPS 端口映射（内置 `frpc`）** 或 **方式 D — 外置 `EasyTier` / `Tailscale` 组网直连**。
4. **启动与扫码分享（「概览」页）**：
   - 选择 **跟随系统默认** 或 **强制走蜂窝数据 (Wi-Fi 共存)**，点击 **启动服务**，即可在下方「一键分享节点 / 二维码」直接复制 DDNS 域名 / IPv6 / Cloudflare 节点链接或扫码导入！

---

## 🌍 English Documentation

**DroidExit** is a rootless, open-source Android application (`minSdk = 26`, `targetSdk = 35`, Kotlin 2.0 + Jetpack Compose Material 3) that turns an Android phone's Wi-Fi or 5G Cellular connection into a persistent proxy exit node. Tuned out of the box for **international / Singapore (SG) 5G ISP deployments** (`::` dual-stack IPv6+IPv4 listen, `1.1.1.1` / `8.8.8.8` Anycast DNS defaults, and QUIC-first `auto` Cloudflare edge transport), it ships multi-architecture Android Bionic builds (`arm64-v8a`, `armeabi-v7a`, `x86_64`, plus `universal`) of **`sing-box`**, **`cloudflared`**, and **`frpc`** alongside a native **Cloudflare DDNS** engine.

### Key Highlights

1. **Built-in DDNS + Dual-Stack 5G Public IPv6 Direct Connect (`[::]:port`)**:
   - Native **Cloudflare DNS API v4** updater (`Zone:DNS:Edit` Bearer Token with automatic Zone ID discovery), plus **DuckDNS** and **Custom Webhook URL** support.
   - Defaults to `IPV6_AAAA` (`DNS Only`) to publish global unicast 5G IPv6 addresses without CGNAT IPv4 pollution (`IPV4_A` and `DUAL_STACK` also selectable).
   - Network-bound IP detection (`INTERFACE_FIRST` global unicast scanner + `1.1.1.1` / `[2606:4700:4700::1111]` `/cdn-cgi/trace` fallback via `Network.openConnection`), syncing automatically on startup, 5G prefix rotation (2s debounce), manual trigger, and periodic intervals.
2. **Split Wi-Fi + Forced Cellular Routing (`FORCE_CELLULAR`)**:
   Keep the phone connected to Wi-Fi while binding 100% of outbound proxy TCP & UDP sockets (and DDNS IP checks) directly to **4G/5G Cellular data** via `ConnectivityManager.requestNetwork` + `NetworkBoundSocksBridge` (`Network.bindSocket`).
3. **Zero-VPS Cloudflare Tunnel + `frpc` + Overlay Mesh Coexistence**:
   - **Built-in `cloudflared` (`2025.2.0`)**: Traverses strict carrier inbound firewalls without a VPS via **TryCloudflare** or **Zero Trust Named Tunnel Token** (`auto` QUIC-first default).
   - **Built-in `frpc` (`v0.61.1`)**: Exposes TCP ports through your own `frps` server (`1.1.1.1` default DNS).
   - **External `EasyTier` / `Tailscale` / `WireGuard`**: Runs side-by-side without `VpnService` conflicts.
4. **Multi-Architecture Split APKs & Android 14/15 16KB Page Alignment**:
   Ships slim per-ABI APKs (`arm64-v8a`, `armeabi-v7a`, `x86_64`) and a `universal` APK with monotonic `versionCode`s and true Android Bionic PIE native executables.

---

## 🛠️ 构建指南 / Building from Source

### 环境要求 / Prerequisites
- **JDK 17** (Temurin recommended)
- **Android SDK** (`platforms;android-35`, `build-tools;35.0.0`) & **Android NDK** (`r26+` / `r27+`, exported as `ANDROID_NDK_LATEST_HOME` or `ANDROID_NDK_HOME`)
- **Go 1.24+** (used by `scripts/fetch_or_build_binaries.sh` to cross-compile `sing-box`, `frpc`, and `cloudflared` across `arm64-v8a`, `armeabi-v7a`, and `x86_64`)

### 本地编译步骤 / Local Build

```bash
# 1. 克隆仓库 / Clone repository
git clone https://github.com/t0saki/DroidExit.git
cd DroidExit

# 2. 交叉编译全部三套架构原生核心 (默认: arm64-v8a armeabi-v7a x86_64)
#    也可指定单一架构快速构建: TARGET_ABIS="arm64-v8a" ./scripts/fetch_or_build_binaries.sh
./scripts/fetch_or_build_binaries.sh

# 3. 运行单元测试、Lint 检查并构建多架构 Debug APK
./gradlew testDebugUnitTest lintDebug assembleDebug

# 生成产物路径 / Output APKs:
# app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
# app/build/outputs/apk/debug/app-armeabi-v7a-debug.apk
# app/build/outputs/apk/debug/app-x86_64-debug.apk
# app/build/outputs/apk/debug/app-universal-debug.apk
```

### GitHub Actions 自动构建与发布 / CI & Release Workflows

- **`.github/workflows/build.yml` (`Android CI`)**：每次推送到 `main` 或发起 PR 时自动编译并缓存全部三架构 `jniLibs`，执行单元测试、`lintDebug` 与 `assembleDebug`，并上传多架构 Debug APK 产物。
- **`.github/workflows/release.yml` (`Release APK`)**：推送 `v*` 标签（如 `git tag v0.1.1 && git push origin v0.1.1`）或手动触发 `workflow_dispatch` 时，复用 `jniLibs` 缓存，构建 4 个签名版 Release APK（`arm64-v8a`、`armeabi-v7a`、`x86_64`、`universal`），逐包校验原生 `.so` 与 APK v2 签名，生成 `.sha256` 与 `SHA256SUMS.txt` 并发布至 GitHub Releases。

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
