<p align="center">
  <img src="branding/netcat-ng-logo.svg" alt="Netcat NG Logo" width="112" height="112" />
</p>

<h1 align="center">Netcat NG: TCP &amp; ELF Stream</h1>

<p align="center">
  <strong>A modern, serverless, open-source Netcat &amp; raw TCP/UDP BIN/ELF streaming client for Android.</strong>
</p>

<p align="center">
  <a href="https://play.google.com/store/apps/details?id=org.mewx.nc"><img src="https://img.shields.io/badge/Google_Play-Netcat_NG-01875F.svg?logo=googleplay&logoColor=white" alt="Get it on Google Play" /></a>
  <a href="https://github.com/MewX/netcat-ng/releases/latest"><img src="https://img.shields.io/github/v/release/MewX/netcat-ng?color=1240BF&label=Release" alt="Latest GitHub Release" /></a>
  <a href="https://github.com/MewX/netcat-ng/actions/workflows/ci.yml"><img src="https://github.com/MewX/netcat-ng/actions/workflows/ci.yml/badge.svg" alt="Android CI" /></a>
  <a href="https://coveralls.io/github/MewX/netcat-ng?branch=main"><img src="https://img.shields.io/coverallsCoverage/github/MewX/netcat-ng?branch=main&color=brightgreen&logo=Coveralls&logoColor=white" alt="Coverage Status" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache--2.0-1240BF.svg" alt="License: Apache-2.0" /></a>
  <img src="https://img.shields.io/badge/Kotlin-2.4.21-7F52FF.svg?logo=kotlin&logoColor=white" alt="Kotlin 2.4.21" />
  <img src="https://img.shields.io/badge/Material%203-Expressive-00E8BA.svg" alt="Material 3 Expressive" />
  <img src="https://img.shields.io/badge/Android-7.0%2B%20(API%2024--37)-3DDC84.svg?logo=android&logoColor=white" alt="Android 7.0+" />
</p>

<p align="center">
  <a href="https://play.google.com/store/apps/details?id=org.mewx.nc"><strong>Google Play</strong></a> ·
  <a href="https://github.com/MewX/netcat-ng/releases/latest"><strong>GitHub Releases (FOSS APK)</strong></a> ·
  <a href="https://nc.mewx.org"><strong>nc.mewx.org</strong></a> ·
  Package ID: <code>org.mewx.nc</code> · Zero Servers · Zero Telemetry
</p>

---

## <a id="toc"></a>Table of Contents

- [Overview & Dual-Flavor Editions](#overview)
- [Key Highlights](#highlights)
- [Live Screenshots (Pixel 8)](#screenshots)
  - [Stream, Live Wavy Transfer & Verified SHA-256 (Light)](#shots-stream)
  - [Quick Flows, Batch Manage, Presets & Transfer History](#shots-flows)
  - [Full Netcat Pro Mode & Live Socket Terminal (Deep Cobalt Dark)](#shots-pro-dark)
  - [Google Play Neutral Edition (Embedded Lab Showcase & Onboarding)](#shots-play)
  - [LAN Endpoints & Preferences](#shots-hosts-settings)
- [Architecture & Repository Layout](#architecture)
- [Tech Stack & Dependencies](#tech-stack)
- [Building, Testing & Verification](#build-guide)
- [Localization (i18n)](#i18n)
- [Documentation & Branding](#docs)
- [Inspiration, Credits & License](#credits)

---

## <a id="overview"></a>Overview & Dual-Flavor Editions

**Netcat NG** (`org.mewx.nc`) brings the Unix **[Netcat (`nc`)](https://en.wikipedia.org/wiki/Netcat)** philosophy to modern Android with a clean, tactile **Material Design 3 Expressive** interface. Whether you want a distraction-free 2-tab **Quick File & ELF Sender** (for embedded boards, homelabs, or **PS5 / PS4 homebrew ELF loaders** like `kstuff-ng`, `ShadowMount+`, `ftpsrv`, and `websrv`) or a full 4-tab **Netcat Toolkit (Pro)** (`Stream`, `Listen nc -l`, `Terminal`, `Hosts`), Netcat NG adapts to your workflow while running **100% locally** with zero analytics, zero ads, and zero backend servers.

Both editions share the exact same `applicationId` (`org.mewx.nc`), R8 optimization (`~5.2 MiB` AAB / `~2.1 MiB` APK), and core pure-Kotlin engine, while isolating optional community presets at compile time:

| Edition | Distribution | Out-of-the-Box State | Preset Packs & Remote Sources |
| :--- | :--- | :--- | :--- |
| **`play`** | [Google Play Store](https://play.google.com/store/apps/details?id=org.mewx.nc) | Strictly neutral & blank (`android/app/src/play/`) | Bring your own local SAF files, public GitHub/Forgejo/HTTPS URLs, or import `.ncng.json` packs via Clipboard Paste, HTTPS URL, or File (with Cherry-Pick) |
| **`foss`** | [GitHub Releases](https://github.com/MewX/netcat-ng/releases/latest) (`netcat-ng-foss-release.v*.apk`) | Source-isolated community catalog (`android/app/src/foss/`) | Everything in `play`, plus optional built-in **PS5 / PS4** & community ELF repository presets (`kstuff-ng`, `ShadowMount+`, `ftpsrv`, etc. via `Pick Repos…` / `Load All`) |

---

## <a id="highlights"></a>Key Highlights

- **Raw TCP/UDP & BIN/ELF Binary Streaming (`nc host port < file`)**:
  - Stream local SAF files, pinned GitHub/Forgejo Release assets, or HTTPS URLs with buffered `128 KiB` transfers, proper TCP `shutdownOutput()` half-close (`-N` / `-q`), UDP streaming (`-u`), dual-stack IPv4/IPv6 (`-4`/`-6`), pure-JDK **TLS (`-c`/`--ssl`)**, **SOCKS4/5 & HTTP CONNECT proxy (`-X`/`-x`)**, peer reply capture (`UTF-8` / `HEX`), live `MB/s` throughput, M3E wavy progress, and end-to-end **SHA-256** verification.
  - **Download-First, Digest-Verified & Versioned Releases**: Verifies upstream GitHub API `digest` (SHA-256) and `Content-Length`/`asset.size` truncation guards on initial download, upgrades, and version-picker installs. Pin a specific tag (e.g., `v1.8`), get non-intrusive card-bottom update banners (`Update available → v1.9`) with one-tap upgrade & offline rollback, plus TOFU & disaster resilience for deleted releases, upstream hash drift, DMCA blocks, and repository transfers.
  - **Silent Daily Auto-Update Check**: Optional 24-hour background metadata check when opening the app, plus hot app-scoped `StateFlow` caching and reachability probe caching for **zero-flash** tab switching.
- **Portable Preset Manager (`.ncng.json`)**:
  - Import packs from **Clipboard Paste** (auto-detects raw JSON or `https://` URLs), **HTTPS URL** (with 1-tap refresh for upstream updates), or **local `.ncng.json` files** through a unified **Preview & Cherry-Pick Sheet** (works identically on Play and FOSS editions).
  - Save your current setup as a reusable local preset, re-open any saved pack to cherry-pick additional repos, copy/export JSON, or cleanly delete either the preset record alone or its linked items & cached blobs.
- **Chained Quick Flows & Batch Manage**:
  - Compose multi-step pipelines (`Wait for Port` → `Send File` → `Delay (3s)` → `Send Packet`) executed sequentially with live step progress, cumulative byte tracking, and instant cancellation.
  - Select multiple files in **Manage** mode to **Select All**, **Create Flow**, or **Delete** with automatic referential cleanup of dependent Quick Flows and disk blobs.
- **LAN Listener (`nc -l`) & Pro Netcat CLI Compatibility**:
  - Receive incoming raw TCP binary streams directly into any user-selected SAF file (`nc -l -p 9021 > out.bin`), keep-open multi-connection mode (`-k`), or spin up an ephemeral TCP/UDP log server with copyable CLI commands, QR code sharing, and mDNS (`_netcat-ng._tcp`) broadcast.
  - Safe `nc` / `ncat` command parser & live CLI formatter (strictly rejecting remote shell execution flags like `-e` / `--exec` / `--sh-exec`).
- **Interactive TCP/UDP Socket Terminal**:
  - Real-time bidirectional console with **`UTF-8`**, **`HEX`**, and **`Dual` (UTF-8 + HEX dump)** views, live `TX`/`RX` byte counters, customizable line endings (`LF` / `CRLF` / `None`), connect/idle timeouts (`-w`), source binding (`-s`/`-p`), line delay (`-i`), TLS/proxy options, pinned Macro Chips, session log export, and automatic history summarization on disconnect.
- **Built for Real-World Android Networks**:
  - Forced Wi-Fi / Ethernet LAN routing (`Network.socketFactory`) so mobile cellular data never hijacks private RFC1918 LAN targets, **Android 17 (API 37) `ACCESS_LOCAL_NETWORK`** diagnostics, foreground service (`FOREGROUND_SERVICE_DATA_SYNC`) Doze protection, and zero-location-permission LAN discovery (mDNS + scoped `/24` single-port sweep).
- **Material Design 3 Expressive & Cobalt Blue Palette**:
  - Adaptive navigation (`ShortNavigationBar` on phones / `NavigationRail` on tablets & foldables), **Cobalt Light** & **Deep Cobalt Night** dark theme with optional **System Dynamic Color**, tabular-nums monospace telemetry, and full Android 13+ monochrome themed icon support.

### OpenBSD `nc` / GNU `netcat` / Nmap `ncat` CLI & Wire Compatibility

`:core:netcat` implements a wire-compatible pure-JVM engine (`92.7%` line coverage) backed by [`NetcatInteropCompatibilityTest.kt`](android/core/netcat/src/test/kotlin/org/mewx/nc/engine/NetcatInteropCompatibilityTest.kt) (modeled after OpenBSD `regress/usr.bin/nc` & Nmap `ncat-test.pl`, covering all `0x00..0xFF` byte values, full-duplex traffic, fragmented TCP streams, `-lk` multi-client sessions, banner-then-close servers, SOCKS5 proxy terminals, and IPv6 `-z` probes):

| Category | Supported Flags & Aliases | Notes |
| :--- | :--- | :--- |
| **Transport & IP Family** | `-u` / `--udp`, `-4` / `--ipv4`, `-6` / `--ipv6`, `-s` / `--source`, `-p` / `--source-port`, `-I` / `-O` | Dual-stack TCP/UDP, optional local source bind & socket buffers |
| **Listen & Session Control** | `-l` / `--listen`, `-k` / `--keep-open`, `-z` / `--zero`, `-N` / `--no-shutdown`, `-q`, `-w` / `--wait` / `--idle-timeout`, `-i` / `--delay`, `-W`, `-C` / `--crlf`, `-v`, `-n` | Exact OpenBSD `nc` semantics + live CLI mirror & paste-to-parse (`< file`, `> out`) |
| **TLS & Proxy Tunneling** | `-c` / `--ssl` / `--ssl-verify`, `-T noverify` / `noname`, `-H <sha256>`, `-X` / `--proxy-type` (`4`, `5`, `connect`), `-x` / `--proxy`, `-P` / `--proxy-auth` | Pure-JDK TLS (with SHA-256 cert pinning) + SOCKS4/5 & HTTP CONNECT |
| **Intentionally Blocked** | `-e`, `--exec`, `--sh-exec`, `--lua-exec`, `-c "<shell>"`, `-r`, port ranges (`80-443`), `-U`, `-F` | Blocked by design for security, Android sandbox, and Google Play compliance |

---

## <a id="screenshots"></a>Live Screenshots (Pixel 8)

> Click any thumbnail to view the full `1080 × 2400` real-device capture. Framed `1080 × 1920` Google Play Store marketing screenshots and compliance tags live in [`branding/screenshots/`](branding/screenshots/README.md).

### <a id="shots-stream"></a>Stream, Live Wavy Transfer & Verified SHA-256 (Light)

Target reachability (`Not answering` → `Connected • 37 ms`), active raw TCP streaming with M3E wavy progress (`790.4 KB/s`), and completed transfer card with end-to-end SHA-256 & peer reply verification:

[![01-stream-offline](branding/screenshots/pixel8-live/01_stream_offline.thumb.jpg)](branding/screenshots/pixel8-live/01_stream_offline.png)
[![02-stream-connected](branding/screenshots/pixel8-live/02_stream_connected.thumb.jpg)](branding/screenshots/pixel8-live/02_stream_connected.png)
[![03-stream-transfer-active](branding/screenshots/pixel8-live/03_stream_transfer_active.thumb.jpg)](branding/screenshots/pixel8-live/03_stream_transfer_active.png)
[![04-stream-transfer-completed](branding/screenshots/pixel8-live/04_stream_transfer_completed.thumb.jpg)](branding/screenshots/pixel8-live/04_stream_transfer_completed.png)

### <a id="shots-flows"></a>Quick Flows, Batch Manage, Presets & Transfer History

Multi-step Quick Flow execution (`Step 3/4 • Waiting 1.5s…`), Batch Manage selection (`Create Flow` / `Delete`), `.ncng.json` & Community Preset Packs (`Pick Repos…`), and recorded Transfer History with SHA-256 & 1-tap resend:

[![05-stream-flow-running](branding/screenshots/pixel8-live/05_stream_flow_running.thumb.jpg)](branding/screenshots/pixel8-live/05_stream_flow_running.png)
[![06-stream-batch-manage](branding/screenshots/pixel8-live/06_stream_batch_manage.thumb.jpg)](branding/screenshots/pixel8-live/06_stream_batch_manage.png)
[![08-hosts-presets](branding/screenshots/pixel8-live/08_hosts_presets.thumb.jpg)](branding/screenshots/pixel8-live/08_hosts_presets.png)
[![09-hosts-history](branding/screenshots/pixel8-live/09_hosts_history.thumb.jpg)](branding/screenshots/pixel8-live/09_hosts_history.png)

### <a id="shots-pro-dark"></a>Full Netcat Pro Mode & Live Socket Terminal (Deep Cobalt Dark)

Pro mode with live `$ nc -N` CLI mirror bar, dual-stack IPv4/IPv6 `Listen (nc -l)` receiver (`Auto / -4 / -6`) with copyable CLI & QR/mDNS, and live interactive `Socket Terminal` in **`UTF-8`** and **`Dual` (UTF-8 + HEX dump)** modes:

[![11-stream-pro-dark](branding/screenshots/pixel8-live/11_stream_pro_dark.thumb.jpg)](branding/screenshots/pixel8-live/11_stream_pro_dark.png)
[![play-06-listen-dark](branding/screenshots/pixel8-play/play_06_listen_dark.thumb.jpg)](branding/screenshots/pixel8-play/play_06_listen_dark.png)
[![13-terminal-dark](branding/screenshots/pixel8-live/13_terminal_dark.thumb.jpg)](branding/screenshots/pixel8-live/13_terminal_dark.png)
[![14-terminal-dual-dark](branding/screenshots/pixel8-live/14_terminal_dual_dark.thumb.jpg)](branding/screenshots/pixel8-live/14_terminal_dual_dark.png)

### <a id="shots-play"></a>Google Play Neutral Edition (Embedded Lab Showcase & Onboarding)

100% Play-Safe `play` flavor captures using the neutral [`embedded-elf-demo.ncng.json`](presets/embedded-elf-demo.ncng.json) pack (`raspberrypi/debugprobe`, `blackmagic-debug/blackmagic`, `pico-bootrom`) — also available as 8 framed `1080 × 1920` store graphics in [`branding/screenshots/play-store/`](branding/screenshots/README.md#framed-google-play-store-screenshots-play-store):

[![play-01-onboarding](branding/screenshots/pixel8-play/play_01_onboarding.thumb.jpg)](branding/screenshots/pixel8-play/play_01_onboarding.png)
[![play-02-stream-connected](branding/screenshots/pixel8-play/play_02_stream_connected.thumb.jpg)](branding/screenshots/pixel8-play/play_02_stream_connected.png)
[![play-03-stream-transfer-active](branding/screenshots/pixel8-play/play_03_stream_transfer_active.thumb.jpg)](branding/screenshots/pixel8-play/play_03_stream_transfer_active.png)
[![play-05-hosts-presets-manager](branding/screenshots/pixel8-play/play_05_hosts_presets_manager.thumb.jpg)](branding/screenshots/pixel8-play/play_05_hosts_presets_manager.png)

### <a id="shots-hosts-settings"></a>LAN Endpoints & Preferences

Saved Endpoints with live ping & LAN Scanner, plus modular Experience Mode, Theme, and Wi-Fi LAN Binding preferences:

[![07-hosts-endpoints](branding/screenshots/pixel8-live/07_hosts_endpoints.thumb.jpg)](branding/screenshots/pixel8-live/07_hosts_endpoints.png)
[![10-settings-light](branding/screenshots/pixel8-live/10_settings_light.thumb.jpg)](branding/screenshots/pixel8-live/10_settings_light.png)

---

## <a id="architecture"></a>Architecture & Repository Layout

Netcat NG uses a clean 4-module architecture under `android/` with `:core:netcat` kept strictly **pure Kotlin/JVM** (zero Android SDK dependency) for sub-second loopback socket testing:

```text
netcat-ng/
├── .github/workflows/
│   ├── ci.yml                              # Unit/Robolectric tests, JaCoCo + Coveralls, play/foss R8 builds, preset sync, i18n & Play gates
│   ├── release.yml                         # Tagged release verification (and optional CI-signed build when keystore secrets are configured)
│   └── sync-website-release-pr.yml         # Verifies published GitHub Release APK & opens PR updating website/public/latest-release.json
├── branding/                               # [branding/README.md] Master SVG logos, Play 512px icon, 1024x500 Feature Graphic & Pixel 8 screenshots
├── docs/                                   # [docs/README.md] Architecture, MD3E design system, milestones, preset schema & release checklist
├── presets/                                # [presets/README.md] Synced .ncng.json v1 preset packs (ps5-core, ps5-extended, ps4-community, embedded-elf-demo)
├── scripts/                                # [scripts/README.md] Launcher icon & Feature Graphic generators, preset sync, i18n & Play compliance gates
├── website/                                # [website/README.md] Astro 5 static site for https://nc.mewx.org (/, /presets, /privacy, 9 locales) on Cloudflare Pages
└── android/                                # [android/README.md] 4-module pure-Kotlin & Jetpack Compose Android project
    ├── core/
    │   ├── netcat/                         # [:core:netcat] Pure JVM engine (TCP/UDP streaming, TLS, SOCKS/HTTP proxy, FlowRunner, nc CLI parser/formatter, RemoteSourceFetcher)
    │   ├── network/                        # [:core:network] LocalNetworkBinder (Wi-Fi/Ethernet SocketFactory), LanDiscoveryEngine (mDNS + /24 sweep), LocalNetworkPermissionGuard (API 37+)
    │   └── data/                           # [:core:data] Room SQLite v5 (WAL + SavedPresetPackEntity), DataStore preferences, RemoteSourceVersionManager, PresetPackCodec (.ncng.json)
    └── app/                                # [:app] Jetpack Compose M3E UI, Preset Manager, TransferCoordinator, ForegroundService, play/ vs foss/ flavor catalogs
```

---

## <a id="tech-stack"></a>Tech Stack & Dependencies

| Layer | Technology |
| :--- | :--- |
| **Language & Build** | Kotlin `2.4.21` · Android Gradle Plugin `9.5.3` · KSP `2.3.14` · JDK 21 · R8 minification & resource shrinking |
| **UI & Design** | Jetpack Compose BOM `2026.12.00` · Material 3 Expressive (`1.5.0`) · Adaptive WindowSizeClass · VectorDrawable icons |
| **Concurrency & Networking** | Kotlinx Coroutines `1.11.0` · Raw JVM `java.net.Socket` / `DatagramSocket` · `ConnectivityManager` LAN binding · `NsdManager` mDNS |
| **Persistence & Serialization** | AndroidX Room `2.8.5` · Jetpack DataStore `1.3.0` · Kotlinx Serialization JSON `1.13.0` · ZXing Core `3.6.0` (QR generation) |
| **Testing & Coverage** | JUnit 4 · Real Loopback Socket Integration Tests · Robolectric `4.18.1` + Compose UI Test · JaCoCo `0.8.12` + Coveralls.io |

---

## <a id="build-guide"></a>Building, Testing & Verification

All Gradle commands run from `android/` (JDK 21 + Android SDK required):

```bash
cd android

# 1. Run full unit + Robolectric Compose tests & generate JaCoCo reports across all 4 modules
./gradlew :core:netcat:jacocoTestReport \
          :core:network:jacocoDebugUnitTestReport \
          :core:data:jacocoDebugUnitTestReport \
          :app:testPlayDebugUnitTest \
          :app:jacocoFossDebugUnitTestReport

# 2. Install FOSS debug build to a connected device (Work Profile User 0 enforced automatically)
./gradlew :app:installFossDebug

# 3. Build R8-minified release artifacts (play AAB + versioned play/foss APKs: netcat-ng-<flavor>-release.v<versionName>.<versionCode>.apk)
./gradlew :app:bundlePlayRelease :app:assemblePlayRelease :app:assembleFossRelease
```

Run automated quality, sync & Play compliance gates from the repository root:

```bash
# Verify 100% i18n key & printf placeholder parity (<= 10 locales cap)
python scripts/verify_i18n.py --res-dir android/app/src/main/res --max-locales 10

# Verify Play Store compliance (allowlisted permissions, zero foss leakage, < 6.0 MiB)
python scripts/verify_play_compliance.py --android-dir android --variant playRelease --max-mb 6.0

# Sync & verify .ncng.json packs across FOSS FlavorPresetCatalog.kt, presets/, and website/public/presets/
python scripts/sync_preset_packs.py --check

# Regenerate Android launcher vectors, Play 512px icon, 1024x500 Feature Graphic, and 8 framed Play screenshots
python scripts/generate_launcher_icons.py
python scripts/generate_play_feature_graphic.py
python scripts/generate_play_store_screenshots.py
```

---

## <a id="i18n"></a>Localization (i18n)

Netcat NG ships with **9 complete locales** (403 verified translatable keys, Android 13+ per-app language support via `locales_config.xml`):

`English (en)` · `日本語 (ja)` · `简体中文 (zh-CN)` · `繁體中文 (zh-TW)` · `Español (es)` · `Português do Brasil (pt-BR)` · `Русский (ru)` · `Deutsch (de)` · `Français (fr)`

---

## <a id="docs"></a>Documentation & Branding

- [docs/README.md](docs/README.md) — Documentation overview
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — Product scope, 4-module architecture, `.ncng.json` schema, and verification strategy
- [docs/UI_AND_DESIGN_SYSTEM.md](docs/UI_AND_DESIGN_SYSTEM.md) — Material Design 3 Expressive IA, screen layouts, and Cobalt Blue / Deep Cobalt Night color tokens
- [docs/PRESET_PACKS.md](docs/PRESET_PACKS.md) — Portable `.ncng.json` v1 preset pack specification
- [docs/MILESTONES.md](docs/MILESTONES.md) — Engineering milestones & completion checklist
- [docs/PLAY_STORE_LISTING.md](docs/PLAY_STORE_LISTING.md) — Google Play Console listing copy (all 9 locales), Data Safety, Review Notes & store graphics mapping
- [docs/RELEASE_CHECKLIST.md](docs/RELEASE_CHECKLIST.md) — Pre-release compliance, permission gates, and Play Console checklist
- [branding/README.md](branding/README.md) — Official SVG logo, Play 512×512 PNG, 1024×500 Feature Graphic, 8 framed Play screenshots & live Pixel 8 gallery
- [presets/README.md](presets/README.md) — Synced `.ncng.json` v1 preset pack catalog & import guide
- [scripts/README.md](scripts/README.md) — Build, asset generation, preset sync, i18n, and Play compliance scripts
- [android/README.md](android/README.md) — 4-module Android architecture, flavor isolation, and Gradle build guide
- [website/README.md](website/README.md) — Astro 5 official site (`nc.mewx.org`) & Cloudflare Pages deployment guide

---

## <a id="credits"></a>Inspiration, Credits & License

- Inspired by the classic Unix **[Netcat (`nc`)](https://en.wikipedia.org/wiki/Netcat)** philosophy of clean, composable raw TCP/UDP tooling.
- Inspired by **[ps5upload](https://github.com/phantomptr/ps5upload)** for demonstrating how fast, ergonomic, mobile-friendly LAN binary transfer workflows can feel. *(Netcat NG is an independent, clean-room Apache-2.0 general-purpose Netcat client with no shared GPL code and no bundled third-party binaries.)*

Licensed under the **[Apache License, Version 2.0](LICENSE)**.
