# Netcat NG — Android Project (`org.mewx.nc`)

4-module pure-Kotlin & Jetpack Compose (**Material Design 3 Expressive 1.5.0**) Android codebase targeting **API 24–37 (Android 7.0–17)**.

## Module Architecture

| Module | Path | Role |
| :--- | :--- | :--- |
| **`:core:netcat`** | `core/netcat/` | Pure JVM Kotlin networking engine (zero Android SDK dependency): raw TCP/UDP binary streaming, `shutdownOutput()` half-close, pure-JDK TLS (`-c`/`--ssl`), SOCKS4/5 & HTTP CONNECT proxy (`-X`/`-x`), dual-stack IPv4/IPv6 (`-4`/`-6`), `FlowRunner`, `TcpFileReceiver` (`nc -l`/`-k`), `InteractiveSocketSession`, safe `nc` CLI parser/formatter, and digest/Content-Length-verified `RemoteSourceFetcher`. |
| **`:core:network`** | `core/network/` | Android Wi-Fi/Ethernet LAN socket binding (`LocalNetworkBinder`), zero-location mDNS + scoped `/24` discovery (`LanDiscoveryEngine`), and Android 17 `ACCESS_LOCAL_NETWORK` diagnostics (`LocalNetworkPermissionGuard`). |
| **`:core:data`** | `core/data/` | Room SQLite v5 (`NetcatDatabase` with migrations `1→5`, including `preset_packs`), DataStore preferences, `RemoteSourceVersionManager` (pinned tags, TOFU hash verification, same-tag mutation & transfer guards, 1-tap rollback), and `.ncng.json` `PresetPackCodec`. |
| **`:app`** | `app/` | Jetpack Compose MD3E UI (`Stream`, `Listen`, `Terminal`, `Hosts & Presets`, `Settings`, `Onboarding`), Preset Manager & Cherry-Pick sheets, `TransferCoordinator`, `TransferForegroundService`, and compile-time flavor isolation (`src/play/` vs `src/foss/`). |

## Dual Flavors (Same `applicationId = "org.mewx.nc"`)

- **`play`**: Neutral Google Play distribution (`src/play/` ships an empty `FlavorPresetCatalog`, verified by `scripts/verify_play_compliance.py`).
- **`foss`**: GitHub Releases distribution (`src/foss/` includes curated PS5/PS4 community ELF link catalogs and appends `-foss` to `versionName`).

## Build & Test Commands

Run from `android/` (keep Debug tests and Release builds in separate Gradle invocations to avoid parallel Room KSP schema export contention):

```bash
# 1. Run JVM + Robolectric tests, JaCoCo reports, and install FOSS debug build (Work Profile User 0 enforced)
./gradlew :core:netcat:jacocoTestReport \
          :core:network:jacocoDebugUnitTestReport \
          :core:data:jacocoDebugUnitTestReport \
          :app:testPlayDebugUnitTest \
          :app:jacocoFossDebugUnitTestReport \
          :app:installFossDebug

# 2. Build R8-minified release AAB & versioned APKs
# Emits: app/build/outputs/apk/<flavor>/release/netcat-ng-<flavor>-release.v<versionName>.<versionCode>.apk
./gradlew :app:bundlePlayRelease :app:assemblePlayRelease :app:assembleFossRelease
```
