# Netcat NG — Product Specification & Technical Architecture

## 1. Product Vision & Scope

**Netcat NG: TCP & ELF Stream** is a modern, open-source (Apache-2.0), serverless Android Netcat utility built in 100% pure Kotlin and Jetpack Compose Material 3 Expressive (`1.5.0+`). It addresses the core pain points of legacy Android Netcat/Socket apps (outdated CLI wrappers, abandoned apps, ad-heavy IoT testers, lack of binary file streaming, Doze disconnects, and 5G/Wi-Fi LAN routing failures).

### 1.1 Feature Scope & Triage

#### Included in v1.0
| Domain | Feature | Details |
| :--- | :--- | :--- |
| **Workspace Governance** | **Onboarding Modular Presets** | First-launch module selector lets users toggle optional workspaces (`Binary Stream & Flows` [core], `LAN Listener (nc -l)`, `Socket Terminal`). Can be changed anytime in Settings. |
| **Workspace Governance** | **JSON Preset Packs (`.ncng.json`)** | Import/export/QR-share reusable sets of Endpoints, Remote Source entries, Chained Flows, and Terminal Macros. |
| **Binary Streaming (`nc < file`)** | **Unified Binary Source Library** | Supports local SAF files (persistent URI permissions via `takePersistableUriPermission`, zero `MANAGE_EXTERNAL_STORAGE`), user-added GitHub Releases (`owner/repo`), and direct HTTPS URLs. |
| **Binary Streaming (`nc < file`)** | **Precision Raw TCP Streamer** | Buffered 64–256 KiB streaming, `socket.shutdownOutput()` TCP half-close on EOF, optional peer reply capture (UTF-8/HEX), live `MB/s`, ETA, and live **SHA-256** verification. |
| **Binary Streaming (`nc < file`)** | **Wait-for-Port Auto-Send** | Polls target `Host:Port` at configurable intervals (e.g., 1s up to 30s/60s) until the listening socket opens, then automatically starts streaming. |
| **Binary Streaming (`nc < file`)** | **Chained Loadout Flows** | Multi-step pipelines combining `Wait for Port` → `Send File (Raw TCP)` → `Delay` → `Send Packet (TCP/UDP)`, executed in one tap with live step timeline and instant cancel. |
| **Binary Streaming (`nc < file`)** | **System Share Sheet (`ACTION_SEND`)** | Share any `.bin`/`.elf`/file from Chrome or Files directly into a lightweight Bottom Sheet to stream immediately or save to the Binary Source Library. |
| **LAN Listener (`nc -l`)** | **Receive File Mode (`nc -l -p port > file`)** | Writes raw incoming TCP stream directly to a user-chosen SAF destination (`ACTION_CREATE_DOCUMENT`), validates non-privileged ports (`1024..65535`), displays LAN IP, QR code, and copyable `nc` CLI command. |
| **LAN Listener (`nc -l`)** | **Ephemeral TCP/UDP Server Mode** | Captures live UTF-8/HEX incoming traffic with optional static auto-reply and optional mDNS broadcast (`_netcat-ng._tcp`). |
| **Socket Terminal** | **Interactive TCP Client & UDP Console** | IPv4/IPv6 support, `UTF-8` / `HEX` / `Dual` views, bounded ring buffer (5,000 lines max for smooth 120fps scrolling), pinned one-tap **Macro Chips**, line-ending selector (`LF`/`CRLF`/`CR`/`NONE`), and `.txt`/`.json` log export. |
| **LAN Plumbing & Discovery** | **Android 17 Local Network + Wi-Fi Binding** | Explicit `ACCESS_LOCAL_NETWORK` permission flow, forced Wi-Fi/Ethernet `Network.socketFactory` binding for RFC1918 private IPs (prevents cellular hijacking on offline LAN routers), and `FOREGROUND_SERVICE_DATA_SYNC` Doze protection. |
| **LAN Plumbing & Discovery** | **Compliant LAN Discovery (Zero Location Permission)** | Dual discovery: (1) Android `NsdManager` mDNS/DNS-SD; (2) Scoped private RFC1918 `/24` single-port discovery using `ConnectivityManager.getLinkProperties()` (32–48 coroutines, ~2s sweep) + single-endpoint TCP Ping RTT. |

#### Explicitly Out of Scope (v1.0)
- **No third-party/proprietary binary bundling**: Zero `.elf`/`.bin` payloads embedded in APK/AAB.
- **No self-hosted backend server**: Zero cloud infrastructure, zero accounts, zero telemetry.
- **No `nc -e` remote shell execution on Android**: Avoids backdoor/malicious-behavior risks.
- **No multi-port / public-IP port scanner**: Discovery is strictly restricted to the device's active RFC1918 private `/24` subnet for a single user-selected port.
- **No `MANAGE_EXTERNAL_STORAGE` or `ACCESS_FINE_LOCATION`**: Pure SAF + `LinkProperties` + `CHANGE_WIFI_MULTICAST_STATE`.
- **No Rust / NDK / `ava1` dependency**: Keeps build times fast and release AAB/APK within `~4–6 MB`.

#### Deferred Roadmap (v1.2+)
- WebSocket (`ws://` / `wss://`) and TLS/SSL raw sockets.
- Home Screen Widgets and Quick Settings Tiles for 1-tap Flow execution.
- Tablet / Foldable dual-pane Master-Detail layouts beyond standard `NavigationRail`.

---

## 2. System & Module Architecture

Pure Kotlin multi-module Gradle project (`c:\codes\netcat-ng`) with strict separation between UI, network engines, persistence, and build flavors:

```mermaid
flowchart TD
    UI["app (Jetpack Compose + MD3 Expressive 1.5+)\nStream · Listen · Terminal · Hosts · Onboarding"]
    Flavor["FlavorPresetCatalog\nsrc/play (empty/neutral)\nsrc/foss (community ELF presets)"]
    Share["IncomingShareSheet\n(ACTION_SEND)"]
    Svc["TransferForegroundService\n(FOREGROUND_SERVICE_DATA_SYNC)"]
    Net["core-network\nAndroid 17 ACCESS_LOCAL_NETWORK Guard\nLocalNetworkBinder (Wi-Fi socketFactory)\nLanDiscoveryEngine (mDNS + RFC1918 /24)"]
    Core["core-netcat\nRawTcpFileSender (shutdownOutput + WaitForPort)\nRemoteSourceFetcher (GitHub Releases / HTTPS)\nFlowRunner · TcpFileReceiver · SocketSession"]
    Data["core-data\nRoom DB · DataStore · PresetPackCodec (.ncng.json)"]

    UI --> Flavor
    Share --> UI
    UI --> Data
    UI --> Svc
    Svc --> Core
    Core --> Net
    UI --> Net
```

### 2.1 Repository & Directory Blueprint

All Android/Gradle project files live inside `android/` to keep the repository root clean for documentation, CI scripts, and reserved future assets (`presets/`, `branding/`, `website/`). Modules follow the `:core:<name>` convention with `:core:netcat` deliberately kept as a **pure Kotlin/JVM library** (zero Android SDK dependency) for sub-second loopback testing and potential future CLI/desktop reuse.

```text
netcat-ng/
├── .github/
│   └── workflows/
│       ├── ci.yml                              # JVM + Android unit tests, play/foss builds, compliance gates
│       └── release.yml                         # Tagged GitHub Releases build (foss APK + play audit)
├── docs/
│   ├── README.md
│   ├── ARCHITECTURE.md
│   ├── UI_AND_DESIGN_SYSTEM.md
│   ├── MILESTONES.md
│   └── RELEASE_CHECKLIST.md
├── scripts/
│   ├── generate_launcher_icons.py              # Generates Android adaptive/monochrome/legacy vectors & Play 512px PNG
│   ├── verify_i18n.py                          # Enforces <= 10 locales and 100% key/placeholder parity
│   └── verify_play_compliance.py               # Automated Manifest permission & play flavor zero-leakage gate
├── presets/                                    # .ncng.json schema & neutral example preset packs
├── branding/                                   # Source logo SVG, full-bleed SVG, and 512x512 Play Store PNG
├── website/                                    # Astro 5 static site for https://nc.mewx.org (/, /presets, /privacy, 9 locales) on Cloudflare Pages
└── android/                                    # Android Studio root (settings.gradle.kts)
    ├── gradle/
    │   └── libs.versions.toml                  # Kotlin 2.4+, AGP 9.5+, Compose BOM 2026.12.00 (M3E 1.5.0+), Room, DataStore
    ├── settings.gradle.kts                     # Registers :app, :core:netcat, :core:network, :core:data
    ├── build.gradle.kts
    ├── core/
    │   ├── netcat/                             # [:core:netcat] Pure Kotlin/JVM library (no Android SDK!)
    │   │   └── src/main/kotlin/org/mewx/nc/engine/
    │   │       ├── RawTcpFileSender.kt         # Buffered stream, shutdownOutput half-close, reply capture, SHA-256, WaitForPort
    │   │       ├── RemoteSourceFetcher.kt      # Direct GitHub Releases Public API / HTTPS streaming or non-exec cache
    │   │       ├── FlowRunner.kt               # Sequential Flow execution (WaitForPort / SendSource / Delay / SendPacket)
    │   │       ├── TcpFileReceiver.kt          # nc -l -p <port> > OutputStream
    │   │       └── InteractiveSocketSession.kt # TCP Client / UDP Client / TCP-UDP Listener with bounded ring buffer
    │   ├── network/                            # [:core:network] Android Library
    │   │   └── src/main/kotlin/org/mewx/nc/network/
    │   │       ├── LocalNetworkBinder.kt       # RFC1918 check + Wi-Fi/Ethernet Network.socketFactory binding
    │   │       ├── LocalNetworkPermissionGuard.kt # Android 17 (API 37+) ACCESS_LOCAL_NETWORK state & diagnostics
    │   │       └── LanDiscoveryEngine.kt       # NsdManager mDNS + LinkProperties /24 single-port probe + RTT ping
    │   └── data/                               # [:core:data] Android Library
    │       └── src/main/kotlin/org/mewx/nc/data/
    │           ├── db/                         # Room entities & DAOs (Endpoints, BinarySources, Flows, Macros, History)
    │           ├── prefs/                      # DataStore (EnabledModules, ThemeStyle, DefaultSendConfig, Onboarding)
    │           └── preset/                     # PresetPackCodec (.ncng.json import/export + validation)
    └── app/                                    # [:app] Android Application (applicationId = "org.mewx.nc")
        ├── build.gradle.kts                    # productFlavors: play / foss
        ├── src/play/kotlin/org/mewx/nc/flavor/
        │   └── FlavorPresetCatalog.kt          # Strictly empty/neutral catalog (zero third-party console strings/links)
        ├── src/foss/kotlin/org/mewx/nc/flavor/
        │   └── FlavorPresetCatalog.kt          # GitHub Releases edition: built-in community PS4/PS5 open-source ELF presets
        └── src/main/
            ├── AndroidManifest.xml             # Minimal permissions only
            └── kotlin/org/mewx/nc/
                ├── ui/theme/                   # Cobalt Blue & Midnight Black MD3 Expressive Theme
                ├── ui/onboarding/              # 3-step modular Preset onboarding
                ├── ui/stream/                  # Default Home: Active Target + Quick Flows + Binary Sources + Progress
                ├── ui/listen/                  # nc -l File Receiver & TCP/UDP Listener
                ├── ui/terminal/                # Interactive Socket Terminal + Macro Chips
                ├── ui/hosts/                   # Endpoints + LAN Discovery Sheet + History + Preset Packs
                ├── ui/share/                   # IncomingShareSheet (ACTION_SEND)
                └── service/                    # TransferForegroundService
```

#### Module Dependency Graph (Acyclic)
```text
:app ──▶ :core:data    ──▶ :core:netcat (Pure JVM)
  │  ──▶ :core:network ──▶ :core:netcat (Pure JVM)
  └────▶ :core:netcat
```

---

## 3. Core Engineering Specifications

### 3.1 `play` vs `foss` Flavor Source Isolation
To satisfy Google Play compliance while serving power users cleanly on GitHub Releases:
- Both flavors share the exact same core engines, including **`RemoteSourceFetcher`** (direct client-to-GitHub/HTTPS fetching with zero intermediary server).
- **`src/play/` (`play` flavor)**:
  - `FlavorPresetCatalog.defaultPacks()` returns `emptyList()`.
  - Ships 100% neutral and blank; users manually add local SAF files, public GitHub repositories (`owner/repo`), HTTPS links, or `.ncng.json` files.
  - All fetched remote bytes are treated strictly as opaque non-executable data blobs (`application/octet-stream`) destined exclusively for remote LAN devices — **never** assigned execute bits and **never** executed on Android.
  - `RemoteSourceFetcher` sits behind a clean interface so Play-store policy fallback (e.g., opening external browser) is a single-line toggle if ever required.
- **`src/foss/` (`foss` flavor — GitHub Releases)**:
  - `FlavorPresetCatalog.defaultPacks()` may provide pre-populated open-source community presets (e.g., PS4/PS5 open-source ELF repositories) that users can inspect and fetch in one tap.
  - Gradle never compiles `src/foss/` into `play` artifacts. An automated CI gate scans `playRelease` DEX/resources to verify zero leakage of `src/foss/` strings or URLs.

### 3.2 Raw TCP Streaming & Netcat EOF Semantics (`RawTcpFileSender`)
Many naive Android socket apps fail when streaming binary files to `nc -l` or embedded TCP loaders because they either omit TCP half-close or close immediately before peer acknowledgment. `Netcat NG` implements strict Netcat semantics:
1. **Optional `Wait-for-Port`**: Polls `socket.connect(host, port, probeTimeoutMs)` every `1000 ms` up to user-configured deadline (`0s` disabled / `30s` / `60s`), reporting live elapsed time and cancellable via coroutine cancellation.
2. **Wi-Fi LAN Binding**: For private IPv4/IPv6 targets (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`, `fc00::/7`, `fe80::/10`), `LocalNetworkBinder` resolves an active `TRANSPORT_WIFI` or `TRANSPORT_ETHERNET` `Network` and creates sockets via `network.socketFactory.createSocket()` so cellular data cannot hijack LAN connections on internet-less routers.
3. **Buffered Zero-Temp Streaming + Live SHA-256**: Streams directly from `ContentResolver.openInputStream(uri)` (or HTTPS `InputStream` / non-exec cache stream) in `128 KiB` chunks while incrementally updating `MessageDigest("SHA-256")`, emitting throttled `10 Hz` progress events (`bytesSent`, `totalBytes`, `bytesPerSec`).
4. **TCP Half-Close & Reply Capture**:
   - Flushes `OutputStream` and calls `socket.shutdownOutput()` (sends TCP `FIN`) when `halfCloseOnEof = true`.
   - When `readReplyTimeoutMs > 0`, reads up to `64 KiB` from `InputStream` until peer EOF or timeout and surfaces the preview in UTF-8/HEX.

### 3.3 Remote Source Fetcher (`RemoteSourceFetcher`)
- **Zero Custom Server**: Connects directly to `https://api.github.com/repos/{owner}/{repo}/releases/latest` (or user-provided direct HTTPS URL).
- **Caching & Verification**:
  - Stores ETag / release tag (`vX.Y.Z`) and asset list in Room so repeated checks respect GitHub public rate limits (`If-None-Match` → `304 Not Modified`).
  - Supports two modes per user preference:
    1. **Download to Non-Executable Data Cache & Verify** (`cacheDir/remote_blobs/<sha256>.blob`, permissions `0600`, displays full SHA-256 and byte size before streaming, works offline afterward);
    2. **Direct Stream Relay** (HTTPS → memory buffer + SHA-256 → Raw TCP socket with zero disk persistence).

### 3.4 Compliant LAN Discovery (`LanDiscoveryEngine`)
- **No `ACCESS_FINE_LOCATION` required**:
  - Uses `ConnectivityManager.getLinkProperties(wifiNetwork)` to read local IPv4 address + prefix length (e.g., `192.168.1.24/24`).
  - Hard-rejects any non-RFC1918 / public IP range and clamps scan scope strictly to `/24` (max 254 host addresses).
- **Two Complementary Modes**:
  1. **mDNS / DNS-SD (`NsdManager`)**: Acquires `WifiManager.MulticastLock` only while the Discovery sheet is open; discovers `_netcat-ng._tcp`, `_http._tcp`, `_ssh._tcp`, `_ftp._tcp`.
  2. **Single-Port Scoped Probe**: Probes **one** user-specified port across the local `/24` subnet using a bounded coroutine semaphore (`40` concurrent connections, `400 ms` connect timeout → completes in `~2–2.5s`), returning reachable hosts with RTT latency.

### 3.5 Manifest Permissions (Strict Minimal Set)
```xml
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
<uses-permission android:name="android.permission.CHANGE_WIFI_MULTICAST_STATE" />
<uses-permission android:name="android.permission.ACCESS_LOCAL_NETWORK" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
```
- **Prohibited**: `MANAGE_EXTERNAL_STORAGE`, `REQUEST_INSTALL_PACKAGES`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`.

---

## 4. Preset Pack Schema (`*.ncng.json`)

Open, human-readable JSON format for sharing/backing up Endpoints, Remote Binary Sources, Multi-Step Flows, and Terminal Macros:

```json
{
  "schemaVersion": 1,
  "packName": "Embedded Lab Streaming Kit",
  "description": "Raw TCP binary delivery with Wait-for-Port and diagnostic terminal macros",
  "enableModules": ["stream", "listen", "terminal"],
  "endpoints": [
    {
      "id": "ep-lab-1",
      "name": "Lab Target",
      "host": "192.168.1.50",
      "port": 9000,
      "bindToWifiLan": true,
      "halfCloseOnEof": true,
      "readReplyTimeoutMs": 1500
    }
  ],
  "remoteSources": [
    {
      "id": "src-fw-1",
      "name": "Stage 1 Binary",
      "kind": "GITHUB_RELEASE",
      "repo": "owner/example-firmware",
      "assetPattern": "*.elf"
    }
  ],
  "flows": [
    {
      "id": "flow-boot-1",
      "name": "Wait + Stream Stage 1",
      "steps": [
        { "type": "WAIT_FOR_PORT", "endpointId": "ep-lab-1", "timeoutSec": 30 },
        { "type": "SEND_SOURCE", "endpointId": "ep-lab-1", "sourceId": "src-fw-1" },
        { "type": "DELAY_MS", "durationMs": 3000 }
      ]
    }
  ],
  "macros": [
    { "label": "PING", "payload": "PING", "format": "UTF8", "lineEnding": "CRLF" },
    { "label": "SYNC_HEX", "payload": "AA 55 01 00", "format": "HEX", "lineEnding": "NONE" }
  ]
}
```

---

## 5. Verification Plan

### 5.1 Automated Tests
1. **JVM Unit & Local Loopback Socket Tests**:
   ```powershell
   .\gradlew.bat testPlayDebugUnitTest testFossDebugUnitTest
   ```
   - `RawTcpFileSender`: multi-MB byte integrity, SHA-256 verification, `shutdownOutput()` EOF signaling, peer reply capture, `Wait-for-Port` retry & cancellation.
   - `RemoteSourceFetcher`: GitHub Releases JSON parsing, `assetPattern` matching, ETag caching, non-executable storage assertions.
   - `FlowRunner`: sequential step execution, delay cancellation, partial failure reporting.
   - `TcpFileReceiver` (`nc -l`): end-to-end loopback receive & non-privileged port (`< 1024`) guard.
   - `LanDiscoveryEngine`: RFC1918 strict filter (rejects public CIDRs), `/24` address generator.
   - `PresetPackCodec`: round-trip JSON encode/decode & malformed input handling.
2. **Release Dual-Flavor Build, Size & Compliance Gate**:
   ```powershell
   .\gradlew.bat assemblePlayRelease bundlePlayRelease assembleFossRelease
   ```
   - Verify `playRelease` AAB size `< 6 MB`.
   - Verify merged manifest contains **zero** prohibited permissions.
   - Verify `playRelease` DEX/resources contain **zero** `src/foss/` catalog strings or URLs.

### 5.2 Manual Device Verification
1. **PC Interoperability (`nc`)**: Stream 100 MB+ binary files bidirectionally against desktop `nc -l` / `nc` and verify identical `sha256sum`.
2. **Chained Flow + `Wait-for-Port`**: Trigger a 2-file Flow while the target listener is closed, start the listener 5 seconds later, and confirm automatic detection, Stage 1 delivery, delay countdown, and Stage 2 delivery.
3. **Offline LAN Wi-Fi + Cellular Coexistence**: Keep 5G mobile data active while connected to an internet-less LAN Wi-Fi router; confirm `LocalNetworkBinder` reaches private IPs instantly and `/24` discovery completes in `< 3s`.
4. **Android 14–17 Runtime Checks**: Verify `ACCESS_LOCAL_NETWORK` deny → rationale → grant flow, Share Sheet (`ACTION_SEND`) quick streaming, and background lock-screen resilience via `TransferForegroundService`.
