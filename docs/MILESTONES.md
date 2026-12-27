# Netcat NG — Engineering Milestones

This checklist tracks incremental delivery of **Netcat NG: TCP & ELF Stream** (`org.mewx.nc`). Each completed milestone includes automated test coverage, CI verification, and clean incremental git commits.

---

## M0 — Repository Layout, Multi-Module Gradle Skeleton & GitHub Actions CI
- [x] Finalize top-level directory layout (`android/`, `docs/`, `scripts/`, `.github/`; reserved: `presets/`, `branding/`, `website/`)
- [x] Scaffold 4-module Gradle project under `android/`:
  - `:app` (Android Application, `org.mewx.nc`, `play` & `foss` product flavors)
  - `:core:netcat` (Pure Kotlin/JVM library, zero Android SDK dependency)
  - `:core:network` (Android Library)
  - `:core:data` (Android Library)
- [x] Configure `gradle/libs.versions.toml` with Kotlin, Jetpack Compose BOM + Material 3 Expressive (`1.5.0+`), Room, DataStore, Coroutines, Serialization, and test frameworks
- [x] Add automated compliance scripts in `scripts/` (Manifest permission audit + `play` flavor leakage check)
- [x] Configure `.github/workflows/ci.yml` (JVM tests, Android unit tests, `play` & `foss` builds, compliance gates)
- [x] Verify clean local build & CI green baseline

## M1 — Pure JVM Netcat Engine (`:core:netcat`) & Loopback Test Suite
- [x] `RawTcpFileSender`: buffered 128 KiB streaming, `shutdownOutput()` half-close, configurable peer reply capture (UTF-8/HEX), live `MB/s` + live SHA-256, `Wait-for-Port` polling & cancellation
- [x] `RemoteSourceFetcher`: pluggable source interface, direct GitHub Releases Public API parsing, `assetPattern` matching, ETag support, HTTPS stream relay & non-executable blob download + SHA-256
- [x] `FlowRunner`: multi-step sequential flow execution (`WaitForPort`, `SendSource`, `Delay`, `SendPacket`) with live step state & instant cancel
- [x] `TcpFileReceiver`: `nc -l -p <port> > output`, non-privileged port (`>= 1024`) guard, live speed & SHA-256
- [x] `InteractiveSocketSession`: TCP Client, UDP Client/Server, TCP Listener, `UTF-8`/`HEX` framing, bounded ring buffer
- [x] High-coverage JVM unit & real loopback socket integration tests

## M2 — Android Local Network Plumbing & Compliant LAN Discovery (`:core:network`)
- [x] `LocalNetworkBinder`: RFC1918 & IPv6 local-scope detection + forced Wi-Fi/Ethernet `Network.socketFactory` binding
- [x] `LocalNetworkPermissionGuard`: Android 17 (API 37+) `ACCESS_LOCAL_NETWORK` status & silent-timeout guidance
- [x] `LanDiscoveryEngine`: `NsdManager` mDNS discovery & `_netcat-ng._tcp` advertisement, zero-location `LinkProperties` `/24` subnet derivation, RFC1918 hard filter, bounded-concurrency single-port sweep, single-endpoint TCP RTT ping
- [x] Unit tests for RFC1918 filtering, `/24` host enumeration, RTT ping, and permission guard state

## M3 — Persistence, SAF Binary Sources & Preset Pack Codec (`:core:data`)
- [x] Room database (`Endpoints`, `BinarySources`, `Flows` + `FlowSteps`, `TerminalMacros`, `TransferHistory`) with DAOs & Repositories
- [x] DataStore preferences (`EnabledModules`, `AppThemeStyle`, `DefaultSendOptions`, `OnboardingCompleted`)
- [x] `PresetPackCodec`: `.ncng.json` v1 import/export, schema validation, and merge helpers
- [x] Unit tests covering codec round-trips, invalid schema rejection, and repository logic

## M4 — Material Design 3 Expressive Cobalt/Midnight Theme, Flavors & App Shell (`:app`)
- [x] `NetcatNgTheme`: `MaterialExpressiveTheme`, `MotionScheme.expressive()`, WCAG-verified `CobaltLight`, `MidnightBlack` (`#090A0F` + `#003791`), `PureOled` (`#000000`), `DeepCobalt` (`#050D21`), optional Dynamic Color, and tabular-nums monospace typography
- [x] Source-isolated `FlavorPresetCatalog` (`src/play/` blank/neutral vs `src/foss/` open-source community ELF repo presets)
- [x] Adaptive navigation shell (`ShortNavigationBar` / `NavigationRail`) dynamically trimmed by enabled modules
- [x] 3-step Expressive Onboarding (module presets + Android 17 local network guidance + theme preview) & Settings screen (theme switcher, module toggles, open-source licenses, authorized-use disclaimer)

## M5 — Feature Screens, Foreground Service & Share Sheet (`:app`)
- [x] `TransferForegroundService` (`FOREGROUND_SERVICE_DATA_SYNC`) with live progress notification & cancel action
- [x] `StreamScreen` (default landing): active Target Endpoint bar, Quick Flows editor & live wavy runner, unified Binary Sources (SAF / GitHub / HTTPS), `HorizontalFloatingToolbar` + `SplitButtonLayout`
- [x] `ListenScreen`: `nc -l` Receive-to-File & TCP/UDP Log Server, `CircularWavyProgressIndicator`, LAN IP + copyable `nc` command + QR + mDNS toggle
- [x] `TerminalScreen`: TCP/UDP live console (`UTF-8`/`HEX`/`Dual`), Macro Chips editor & quick bar, log export
- [x] `HostsScreen`: Endpoints, `LanDiscoveryBottomSheet`, Transfer History with 1-tap resend, `.ncng.json` Preset Packs import/export
- [x] `IncomingShareSheet` (`ACTION_SEND`) quick stream / save bottom sheet
- [x] ViewModel & state unit tests across features

## M6 — Release Hardening, Adaptive Icon, Dual-Flavor Gates, i18n & Release Workflow
- [x] Original Cobalt Blue (`#1240BF`) Netcat cat + `>_` + broadcast-wave adaptive & Android 13+ monochrome launcher icon (`branding/netcat-ng-logo.svg` + `play-store-icon-512.png`, zero trademark symbols)
- [x] R8 minification & ProGuard rules, verified `playRelease` AAB (`< 6 MB`) & `fossRelease` APK builds
- [x] 9-locale community i18n (`en`, `ja`, `zh-CN`, `zh-TW`, `es`, `pt-BR`, `ru`, `de`, `fr`, capped at `<= 10`) with Android 13+ `locales_config.xml`, `localeFilters`, and automated `scripts/verify_i18n.py` CI parity gate
- [x] Automated CI gate verification: Manifest permission allowlist + zero `src/foss/` string leakage in `playRelease`
- [x] `.github/workflows/release.yml` for tagged GitHub Releases (`foss` APK + `play` compliance verification)

## M7 — Official Website (`https://nc.mewx.org` via Cloudflare Pages) & Play Store Launch
- [x] Modern MD3 Expressive static site in `website/` (Astro 5, 9 locales matching app with English default, Cobalt Light & Deep Cobalt Night) with `/` landing + Pixel 8 preview gallery, `/presets` interactive `.ncng.json` builder & validator, and `/privacy` policy ready for **Cloudflare Pages**
- [ ] Connect `website/` in Cloudflare Pages + configure domain redirects (`netcat.mewx.org`, `netcat-ng.mewx.org`, `netcatng.mewx.org` → `nc.mewx.org`)
- [ ] Complete remaining items in [RELEASE_CHECKLIST.md](RELEASE_CHECKLIST.md) and submit to Google Play Console
