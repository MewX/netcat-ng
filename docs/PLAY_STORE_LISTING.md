# Google Play Store Listing & Submission Kit — Netcat NG

Copy-paste-ready metadata, localized descriptions, App Review Notes, Data Safety declarations, and asset paths for **Netcat NG: TCP & ELF Stream** (`org.mewx.nc`, `play` flavor).

> [!IMPORTANT]
> Every string and image in this kit is **100% Google Play neutral** — zero console/jailbreak trademarks, zero exploits/cheats references, and zero prohibited permissions.

---

## 1. Store Listing Copy

### English (`en-US` — Default)

- **App Name (27 / 30 chars):**
  `Netcat NG: TCP & ELF Stream`
- **Short Description (79 / 80 chars):**
  `Your all-in-one modern Netcat: stream BIN/ELF over TCP, nc -l & socket console.`
- **Full Description (1,968 / 4,000 chars):**

```text
Netcat NG brings the classic Unix Netcat (nc / ncat) workflow to modern Android — built from scratch in pure Kotlin and Material Design 3 Expressive, with zero backend servers, zero ads, and zero telemetry.

Whether you need a fast raw TCP/UDP binary & ELF file streamer for embedded hardware, Linux servers, and homelabs, or a full-featured interactive socket console on Wi-Fi LAN, Netcat NG adapts to your workflow.

RAW TCP/UDP & BIN/ELF STREAMING
• Stream local files (via Android Storage Access Framework), pinned public GitHub/Forgejo Release assets, or HTTPS URLs directly over raw TCP or UDP sockets
• Proper TCP half-close (shutdownOutput / -N), peer reply capture (UTF-8 & HEX), live MB/s throughput, wavy progress, and end-to-end SHA-256 verification
• Download-first version pinning with GitHub API SHA-256 digest verification, Content-Length truncation protection, non-destructive update notices, and 1-tap offline rollback
• Downloaded binaries are treated strictly as opaque data streams for outgoing network sockets and are never executed, loaded, or installed on Android

OPENBSD nc & ncat COMPATIBILITY
• Supports standard nc / netcat / ncat flags: TCP & UDP (-u), IPv4/IPv6 (-4 / -6), pure-JDK TLS (-c / --ssl & SHA-256 cert pinning -H), SOCKS4/5 & HTTP CONNECT proxies (-X / -x), persistent listen (-l -k), half-close (-N / -q), timeouts (-w), delays (-i), source bind (-s / -p), and single-port probe (-z)
• Paste standard nc commands to auto-configure UI fields, or copy accurate CLI mirror commands
• Remote command/shell execution flags (-e, --exec, --sh-exec) and multi-port scanners are intentionally blocked for safety

CHAINED QUICK FLOWS & LAN LISTENER (nc -l)
• Chain multi-step pipelines: Wait for Port → Send File → Delay → Send Packet
• Receive raw TCP file transfers directly into any local SAF file, or host an ephemeral TCP/UDP log server with QR sharing and mDNS (_netcat-ng._tcp)
• Interactive UTF-8, HEX, and Dual (UTF-8 + hex dump) socket terminal with custom line endings (LF/CRLF/None), Macro Chips, and log export

BUILT FOR REAL ANDROID NETWORKS
• Forced Wi-Fi / Ethernet LAN routing so cellular data never hijacks private RFC1918 addresses
• Android 17 local-network diagnostics, foreground transfer service, and zero-location-permission LAN discovery
• Portable plain-text .ncng.json Preset Manager: import via Clipboard, HTTPS URL (with 1-tap refresh), or File with selective cherry-pick

100% OPEN SOURCE & PRIVATE
• Apache-2.0 licensed: https://github.com/MewX/netcat-ng
• Zero accounts, zero analytics, zero cloud sync — everything stays on your device
• Intended strictly for networks and devices you own or have explicit authorization to access
```

---

### 简体中文 (`zh-CN`)

- **应用名称（27 / 30 字符）：**
  `Netcat NG: TCP & ELF Stream`
- **简短说明（54 / 80 字符）：**
  `现代开源 Android Netcat：原始 TCP/UDP 与 BIN/ELF 流传输、nc -l 监听与双栏终端。`
- **完整说明：**

```text
Netcat NG 将经典的 Unix Netcat (nc / ncat) 体验带到现代 Android —— 100% 纯 Kotlin 与 Material Design 3 Expressive 打造，无后端服务器、无广告、无任何埋点与数据收集。

无论是面向嵌入式开发板、Linux 服务器和家庭实验室的原始 TCP/UDP 二进制与 ELF 文件流传输，还是局域网双向 Socket 调试，Netcat NG 都能在极简发送模式与完整 Pro 工具箱之间自由切换。

核心亮点
• 原始 TCP/UDP 与 BIN/ELF 流传输：支持本地 SAF 文件、固定版本 GitHub/Forgejo Release 资源或 HTTPS 链接，完整支持 TCP 半关闭 (shutdownOutput / -N)、对端回显捕获、实时速率与端到端 SHA-256 校验
• 下载完整性与版本固定：首次下载与升级均强制校验 GitHub API SHA-256 摘要与 Content-Length 防截断，支持非破坏性更新提示与一键离线回滚（所有文件仅作为外发字节流处理，绝不在 Android 上执行或安装）
• OpenBSD nc / ncat 安全兼容：支持 TCP/UDP (-u)、IPv4/IPv6 (-4/-6)、纯 JDK TLS (-c/--ssl 与证书指纹固定 -H)、SOCKS4/5 与 HTTP CONNECT 代理 (-X/-x)、持久监听 (-l -k)、超时 (-w)、延迟 (-i)、源地址绑定 (-s/-p) 及单端口探测 (-z)，并支持粘贴 nc 命令自动解析；出于安全与合规考量，主动拦截 -e/--exec 等远程 Shell 执行参数
• 快捷流程 (Quick Flows) 与局域网监听 (nc -l)：串联「等待端口 → 发送文件 → 延时 → 发包」流水线；支持将收到的 TCP 流直接写入本地文件，并提供二维码与 mDNS 发现
• 交互式终端：支持 UTF-8、HEX 与 Dual（文本+十六进制）三种实时视图、自定义换行符、常用宏按钮与日志导出
• 便携 .ncng.json 预设管理：支持通过剪贴板粘贴、HTTPS 链接（可一键刷新）或文件导入，并在导入前自由勾选子集

开源与隐私
• Apache-2.0 开源协议：https://github.com/MewX/netcat-ng
• 仅限用于您本人拥有或已获明确授权的网络与设备
```

---

### 日本語 (`ja-JP`)

- **アプリ名 (27 / 30 文字):**
  `Netcat NG: TCP & ELF Stream`
- **簡単な説明 (62 / 80 文字):**
  `オープンソースの最新 Netcat：RAW TCP/UDP・BIN/ELF 送信、nc -l 受信、UTF-8/HEX 端末。`
- **詳しい説明:**

```text
Netcat NG は、定番の Unix Netcat (nc / ncat) ワークフローを純粋な Kotlin と Material Design 3 Expressive で刷新した Android 向けネットワークユーティリティです。サーバーレス・広告なし・テレメトリ完全ゼロで動作します。

主な機能
• RAW TCP/UDP・BIN/ELF ストリーミング：Android SAF のローカルファイル、GitHub/Forgejo リリース、HTTPS URL を 128 KiB バッファで高速送信。TCP ハーフクローズ (-N)、応答キャプチャ、リアルタイム速度表示、エンドツーエンド SHA-256 検証に対応（ダウンロードしたファイルは送信データとしてのみ扱い、Android 上で実行・インストールされることはありません）
• OpenBSD nc / ncat 互換：TCP/UDP (-u)、IPv4/IPv6 (-4/-6)、純 JDK TLS (-c/--ssl・SHA-256 ピニング -H)、SOCKS4/5 & HTTP CONNECT プロキシ (-X/-x)、継続待機 (-l -k)、タイムアウト (-w)、送信間隔 (-i)、送信元指定 (-s/-p)、単一ポート確認 (-z) および nc コマンド貼付解析に対応（安全のため -e/--exec 等のリモートシェル実行オプションはブロック）
• クイックフロー & LAN リスナー (nc -l)：ポート待機→ファイル送信→待機→パケット送信を連続実行。受信データの SAF 直接保存、QR コード共有、mDNS 検出に対応
• 対話型ソケット端末：UTF-8 / HEX / Dual 表示、改行コード選択、マクロチップ、ログ出力
• .ncng.json プリセット管理：クリップボード貼付・HTTPS URL（ワンタップ更新対応）・ファイルから選択インポート可能

100% オープンソース (Apache-2.0) · https://github.com/MewX/netcat-ng
ご自身が所有または明示的な許可を得たネットワーク・機器でのみご使用ください。
```

---

## 2. Play Console Form Answers

- **Category:** Tools (or Developer Tools / Libraries & Demo → **Tools** is standard for Netcat/SSH utilities)
- **Website:** `https://nc.mewx.org`
- **Privacy Policy URL:** `https://nc.mewx.org/privacy`
- **Source / Support URL:** `https://github.com/MewX/netcat-ng/issues`
- **Data Safety Declaration:**
  - Collects or shares any required user data types? **No**
  - All data (saved LAN IPs, transfer history, terminal logs, presets, cached blobs) stays strictly inside app-private Android storage.
- **Permissions Rationale (8 declared, zero sensitive Location / All-Files / Install-Packages permissions):**
  - `INTERNET`, `ACCESS_NETWORK_STATE`, `CHANGE_WIFI_MULTICAST_STATE`, `ACCESS_LOCAL_NETWORK`: User-initiated LAN TCP/UDP/TLS sockets, Wi-Fi LAN binding, and mDNS discovery (`_netcat-ng._tcp`).
  - `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_DATA_SYNC` + `POST_NOTIFICATIONS`: Keeps active TCP/UDP file streams and `nc -l` listeners alive reliably while screen is off with live progress and a Cancel action.
- **App Access / Review Notes (Copy-Paste into Play Console):**

```text
Netcat NG is an open-source (Apache-2.0, https://github.com/MewX/netcat-ng), serverless Android implementation of a modern Netcat (nc / ncat) utility for developers, embedded/IoT engineers, and LAN diagnostics.

Key security & compliance notes for reviewers:
1. No login or account is required; all features work immediately on a local Wi-Fi LAN.
2. Users may select local files via Android Storage Access Framework or enter their own public GitHub/Forgejo/HTTPS URLs (or import plain-text .ncng.json preset packs) to stream raw binary data (such as ARM/RISC-V embedded firmware or ELF/BIN test images) over a local TCP/UDP socket to an external target device.
3. Downloaded files are stored non-executably as opaque data streams and are NEVER executed, dynamically loaded (no DexClassLoader/System.load), or installed on Android.
4. Unsafe remote command execution flags (-e, --exec, --sh-exec, --lua-exec) and multi-port range scanners are explicitly blocked in NetcatCommandParser.
```

---

## 3. Store Graphics & Screenshots Mapping

| Asset | File | Dimensions / Spec |
| :--- | :--- | :--- |
| **App Icon** | `branding/play-store-icon-512.png` | `512 × 512` 32-bit RGBA PNG (full-bleed) |
| **Feature Graphic** | `branding/play-store-feature-1024x500.png` | `1024 × 500` 32-bit RGBA PNG |
| **Phone Screenshot 1 (Stream — Connected ELF Library)** | `branding/screenshots/play-store/01_play_stream_library.png` | `1080 × 1920` framed 9:16 RGBA PNG |
| **Phone Screenshot 2 (Live M3E Wavy Transfer)** | `branding/screenshots/play-store/02_play_transfer_wavy.png` | `1080 × 1920` framed 9:16 RGBA PNG |
| **Phone Screenshot 3 (Verified SHA-256 Completion)** | `branding/screenshots/play-store/03_play_transfer_verified.png` | `1080 × 1920` framed 9:16 RGBA PNG |
| **Phone Screenshot 4 (Dual UTF-8 & HEX Terminal)** | `branding/screenshots/play-store/04_play_terminal_dual.png` | `1080 × 1920` framed 9:16 RGBA PNG |
| **Phone Screenshot 5 (Dual-Stack IPv4/IPv6 Listen `nc -l`)** | `branding/screenshots/play-store/05_play_listen_ipv6.png` | `1080 × 1920` framed 9:16 RGBA PNG |
| **Phone Screenshot 6 (`.ncng.json` Preset Manager)** | `branding/screenshots/play-store/06_play_presets_manager.png` | `1080 × 1920` framed 9:16 RGBA PNG |
| **Phone Screenshot 7 (Zero-Location LAN Scanner & Ping)** | `branding/screenshots/play-store/07_play_hosts_scanner.png` | `1080 × 1920` framed 9:16 RGBA PNG |
| **Phone Screenshot 8 (Simple Sender / Pro Toolkit Onboarding)** | `branding/screenshots/play-store/08_play_onboarding_modes.png` | `1080 × 1920` framed 9:16 RGBA PNG |
