# Netcat NG — Pixel 8 Live Screenshots

Real-device screenshots captured on a **Google Pixel 8** (`1080×2400`) connected over Wi-Fi LAN to a live TCP receiver on port `9021`. Every full-resolution `.png` has a paired `210×467` JPEG thumbnail (`*.thumb.jpg`, ~12–25 KiB) used by the root [README.md](../../README.md) gallery.

> [!WARNING]
> **Google Play Compliance Separation**:
> - Screenshots in **`play-store/`** (framed `1080×1920` store graphics) and **`pixel8-play/`** (raw `play` flavor captures) are **100% Play-Safe ✅** — zero console/jailbreak tokens, ready for Google Play Console upload.
> - Screenshots marked **FOSS / GitHub Only ⚠️** in `pixel8-live/` were captured on the `foss` edition with community presets (`kstuff-ng`, `ShadowMount+`, `PS5`) — use these for GitHub README / Releases only.

## Framed Google Play Store Screenshots (`play-store/`)

8 ready-to-upload `1080×1920` (9:16) 32-bit RGBA PNG phone screenshots with rounded Pixel bezels, Cobalt/Midnight Material 3 Expressive backdrops, and crisp headlines. Regenerate via `python scripts/generate_play_store_screenshots.py`.

| # | File | Headline | Source Capture | Compliance |
| :-: | :--- | :--- | :--- | :--- |
| 01 | [01_play_stream_library.png](play-store/01_play_stream_library.png) | Stream Local Files & GitHub ELFs | `pixel8-play/play_02_stream_connected.png` | **Play-Safe ✅** |
| 02 | [02_play_transfer_wavy.png](play-store/02_play_transfer_wavy.png) | Live Wavy Progress & Throughput | `pixel8-play/play_03_stream_transfer_active.png` | **Play-Safe ✅** |
| 03 | [03_play_transfer_verified.png](play-store/03_play_transfer_verified.png) | End-to-End SHA-256 Verified | `pixel8-play/play_04_stream_transfer_completed.png` | **Play-Safe ✅** |
| 04 | [04_play_terminal_dual.png](play-store/04_play_terminal_dual.png) | Dual UTF-8 & HEX Socket Terminal | `pixel8-live/14_terminal_dual_dark.png` | **Play-Safe ✅** |
| 05 | [05_play_listen_ipv6.png](play-store/05_play_listen_ipv6.png) | Listen (`nc -l / -k`) Over IPv4 & IPv6 | `pixel8-play/play_06_listen_dark.png` | **Play-Safe ✅** |
| 06 | [06_play_presets_manager.png](play-store/06_play_presets_manager.png) | Import, Cherry-Pick & Share Presets | `pixel8-play/play_05_hosts_presets_manager.png` | **Play-Safe ✅** |
| 07 | [07_play_hosts_scanner.png](play-store/07_play_hosts_scanner.png) | Fast LAN Scanner & Live RTT Ping | `pixel8-live/07_hosts_endpoints.png` | **Play-Safe ✅** |
| 08 | [08_play_onboarding_modes.png](play-store/08_play_onboarding_modes.png) | Simple Sender or Pro Netcat Toolkit | `pixel8-play/play_01_onboarding.png` | **Play-Safe ✅** |

## Play-Safe Raw Captures (`pixel8-play/`)

Raw `1080×2400` captures taken on Google Pixel 8 running the `play` edition with the neutral [`embedded-elf-demo.ncng.json`](../../presets/embedded-elf-demo.ncng.json) pack connected to a live TCP `9021` receiver:

| # | File | Screen & State | Theme / Mode | Usage |
| :-: | :--- | :--- | :--- | :--- |
| 01 | [play_01_onboarding.png](pixel8-play/play_01_onboarding.png) | Onboarding — Quick Sender vs Full Pro Toolkit + `.ncng.json` import | Light | **Play-Safe ✅** |
| 02 | [play_02_stream_connected.png](pixel8-play/play_02_stream_connected.png) | Stream — `Connected • 18 ms`, `$ nc -N`, Quick Flow & Embedded Lab ELFs | Light / Pro | **Play-Safe ✅** |
| 03 | [play_03_stream_transfer_active.png](pixel8-play/play_03_stream_transfer_active.png) | Stream — Live M3E wavy progress (`59.6 KB/s`, `384.0 KB / 1.03 MB`) | Light / Pro | **Play-Safe ✅** |
| 04 | [play_04_stream_transfer_completed.png](pixel8-play/play_04_stream_transfer_completed.png) | Stream — Completed `debugprobe-v2.3.1` with verified SHA-256 card | Light / Pro | **Play-Safe ✅** |
| 05 | [play_05_hosts_presets_manager.png](pixel8-play/play_05_hosts_presets_manager.png) | Hosts → Presets — Preset Manager (`Embedded Lab ELF Showcase`, `URL` badge) | Light / Pro | **Play-Safe ✅** |
| 06 | [play_06_listen_dark.png](pixel8-play/play_06_listen_dark.png) | Listen (`nc -l`) — Dual-stack `Auto / IPv4 (-4) / IPv6 (-6)`, QR & mDNS | Dark / Pro | **Play-Safe ✅** |

## Shot Catalog (`pixel8-live/`)

| # | File | Screen & State | Theme / Mode | Usage |
| :-: | :--- | :--- | :--- | :--- |
| 01 | [01_stream_offline.png](pixel8-live/01_stream_offline.png) | Stream — Target `Not answering` (disabled Send, enabled Flow) | Light / Simple | FOSS / GitHub Only ⚠️ |
| 02 | [02_stream_connected.png](pixel8-live/02_stream_connected.png) | Stream — Target `Connected • 37 ms` (ready to send) | Light / Simple | FOSS / GitHub Only ⚠️ |
| 03 | [03_stream_transfer_active.png](pixel8-live/03_stream_transfer_active.png) | Stream — Active raw TCP transfer with M3E wavy progress (`790.4 KB/s`) | Light / Simple | FOSS / GitHub Only ⚠️ |
| 04 | [04_stream_transfer_completed.png](pixel8-live/04_stream_transfer_completed.png) | Stream — Completed transfer card with verified SHA-256 & TCP peer reply | Light / Simple | FOSS / GitHub Only ⚠️ |
| 05 | [05_stream_flow_running.png](pixel8-live/05_stream_flow_running.png) | Stream — Multi-step Quick Flow live progress (`Step 3/4 • Waiting 1.5s...`) | Light / Simple | FOSS / GitHub Only ⚠️ |
| 06 | [06_stream_batch_manage.png](pixel8-live/06_stream_batch_manage.png) | Stream — Batch Manage selection mode (`Create Flow` / `Delete`) | Light / Simple | FOSS / GitHub Only ⚠️ |
| 07 | [07_hosts_endpoints.png](pixel8-live/07_hosts_endpoints.png) | Hosts → Endpoints (`Connected • 37 ms`, `Scan LAN`, `Add Host`) | Light / Simple | **Play-Safe ✅** |
| 08 | [08_hosts_presets.png](pixel8-live/08_hosts_presets.png) | Hosts → Presets (`.ncng.json` Import/Export + Community Packs `Pick Repos…`) | Light / Simple | FOSS / GitHub Only ⚠️ |
| 09 | [09_hosts_history.png](pixel8-live/09_hosts_history.png) | Hosts → History (recorded transfers, SHA-256, peer replies, 1-tap resend) | Light / Simple | FOSS / GitHub Only ⚠️ |
| 10 | [10_settings_light.png](pixel8-live/10_settings_light.png) | Settings — Experience Mode, Modules, Cobalt Theme & LAN Binding | Light / Simple | **Play-Safe ✅** |
| 11 | [11_stream_pro_dark.png](pixel8-live/11_stream_pro_dark.png) | Stream Pro — Deep Cobalt Night + live `$ nc -N` CLI mirror + 4 tabs | Dark / Pro | FOSS / GitHub Only ⚠️ |
| 12 | [12_listen_dark.png](pixel8-live/12_listen_dark.png) | Listen (`nc -l`) — Receive File, copyable `$ nc` CLI, QR & mDNS | Dark / Pro | **Play-Safe ✅** |
| 13 | [13_terminal_dark.png](pixel8-live/13_terminal_dark.png) | Socket Terminal — Live TCP UTF-8 session (`TX 24 B • RX 43 B`) | Dark / Pro | **Play-Safe ✅** |
| 14 | [14_terminal_dual_dark.png](pixel8-live/14_terminal_dual_dark.png) | Socket Terminal — Live TCP Dual (UTF-8 + HEX dump) session | Dark / Pro | **Play-Safe ✅** |
