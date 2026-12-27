# Netcat NG Documentation

Welcome to the design and engineering documentation for **Netcat NG: TCP & ELF Stream** (`MewX/netcat-ng`), a free, open-source (Apache-2.0), serverless, modern Netcat client for Android built with **100% pure Kotlin**, **Jetpack Compose**, and **Material Design 3 Expressive (`1.5.0+`)**.

## Document Index

| Document | Scope |
| :--- | :--- |
| [ARCHITECTURE.md](ARCHITECTURE.md) | Product scope, feature triage, 4-module pure Kotlin architecture, Raw TCP/ELF streaming engine (`shutdownOutput`, Wait-for-Port, Chained Flows), `nc -l` listener, socket terminal, compliant LAN discovery, `.ncng.json` Preset Pack schema, `play` vs `foss` flavor isolation, and verification plan. |
| [UI_AND_DESIGN_SYSTEM.md](UI_AND_DESIGN_SYSTEM.md) | Material Design 3 Expressive (`1.5.0+`) UX & Information Architecture, modular onboarding presets, dynamic `ShortNavigationBar` / `NavigationRail` adaptation, screen-by-screen wireframes, and the WCAG 2.1 verified **Cobalt Blue (`#003791`) & Midnight Black (`#090A0F` / OLED `#000000`)** color system. |
| [RELEASE_CHECKLIST.md](RELEASE_CHECKLIST.md) | Pre-release blocker checklist (including mandatory rename of temporary `applicationId` `org.mewx.netcat`), Google Play metadata & permission gates, flavor string-leak verification, privacy/serverless declarations, and Play Console App Review Notes template. |

## Core Identity Snapshot

- **Repository**: `MewX/netcat-ng` (`Apache-2.0`)
- **App / Icon Display Name**: `Netcat NG: TCP & ELF Stream` (27 chars; Play Store Title ≤ 30 chars; compact launcher label option: `Netcat NG`)
- **Play Store Short Description (79 chars)**: `Your all-in-one modern Netcat: stream BIN/ELF over TCP, nc -l & socket console.`
- **Development Package ID (Temporary)**: `org.mewx.netcat` *(P0 blocker: finalize permanent `applicationId` before first Play Console upload — see [RELEASE_CHECKLIST.md](RELEASE_CHECKLIST.md))*
- **Target Footprint**: `~4–6 MB` release AAB/APK (zero Rust/NDK overhead, zero embedded binaries, zero ads, zero backend servers, zero telemetry)
