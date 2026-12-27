<p align="center">
  <img src="branding/netcat-ng-logo.svg" alt="Netcat NG Logo" width="112" height="112" />
</p>

<h1 align="center">Netcat NG</h1>

<p align="center">
  <a href="https://github.com/MewX/netcat-ng/actions/workflows/ci.yml"><img src="https://github.com/MewX/netcat-ng/actions/workflows/ci.yml/badge.svg" alt="Android CI" /></a>
  <a href="https://coveralls.io/github/MewX/netcat-ng?branch=main"><img src="https://coveralls.io/repos/github/MewX/netcat-ng/badge.svg?branch=main" alt="Coverage Status" /></a>
</p>

**Netcat NG: TCP & ELF Stream** (`org.mewx.nc`) is a free, open-source (Apache-2.0), serverless modern Netcat client for Android built with **100% pure Kotlin**, **Jetpack Compose**, and **Material Design 3 Expressive**.

> Website (Cloudflare Pages): [nc.mewx.org](https://nc.mewx.org)

## Highlights

- **Raw TCP & BIN/ELF Binary Streaming (`nc host port < file`)**: Stream local SAF files, user-added GitHub Release assets, or HTTPS streams over raw TCP with proper `shutdownOutput()` half-close, peer reply capture, live `MB/s` throughput, and **SHA-256** verification.
- **Wait-for-Port & Chained Flows**: Queue multi-step pipelines (`Wait for Port` → `Send File` → `Delay` → `Send Packet`) for 1-tap execution on IoT boards, embedded Linux/RTOS targets, homelabs, and local consoles.
- **LAN Listener (`nc -l`)**: Receive raw TCP streams directly into a user-chosen SAF file (`nc -l -p port > out.bin`), or spin up an ephemeral TCP/UDP log server with copyable CLI commands, QR code, and mDNS discovery.
- **Interactive TCP/UDP Terminal**: Real-time `UTF-8` / `HEX` / `Dual` console with pinned quick-send Macro Chips, customizable line endings, and log export.
- **Built for Real-World Android Networks**: Forced Wi-Fi/Ethernet LAN routing (`Network.socketFactory`) so cellular data never hijacks offline routers, Android 17 `ACCESS_LOCAL_NETWORK` support, foreground service Doze protection, and zero-location-permission LAN discovery (mDNS + scoped private `/24` single-port sweep).
- **Material Design 3 Expressive**: Modular onboarding presets (dynamic navigation trimming), wavy transfer indicators, spring motion physics, and a WCAG-verified **Cobalt Blue & Midnight Black** (plus Pure OLED) theme system.
- **Zero Bloat, Zero Server, Dual Flavors**:
  - **`play` flavor** (Google Play): Blank, neutral out-of-the-box utility — bring your own local files, public GitHub URLs, or `.ncng.json` preset packs.
  - **`foss` flavor** (GitHub Releases): Source-isolated community edition with optional built-in open-source ELF repository presets.

## Documentation

- [docs/README.md](docs/README.md) — Documentation overview
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — Product scope, pure Kotlin 4-module architecture, `.ncng.json` schema, and verification plan
- [docs/UI_AND_DESIGN_SYSTEM.md](docs/UI_AND_DESIGN_SYSTEM.md) — Material Design 3 Expressive IA, screen wireframes, and Cobalt Blue / Midnight Black color tokens
- [docs/RELEASE_CHECKLIST.md](docs/RELEASE_CHECKLIST.md) — Pre-release compliance, permission gates, and store submission checklist

## Inspiration & Acknowledgements

- Inspired by the classic Unix **[Netcat (`nc`)](https://en.wikipedia.org/wiki/Netcat)** philosophy of clean, composable raw TCP/UDP tooling.
- Inspired by **[ps5upload](https://github.com/phantomptr/ps5upload)** for demonstrating how fast, ergonomic, mobile-friendly LAN binary transfer workflows can feel. *(Netcat NG is an independent, clean-room Apache-2.0 general-purpose Netcat client with no shared GPL code and no bundled third-party binaries.)*

## License

Licensed under the [Apache License, Version 2.0](LICENSE).
