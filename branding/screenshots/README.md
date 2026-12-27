# Netcat NG — Pixel 8 Live Screenshots

Real-device screenshots captured on a **Google Pixel 8** (`1080×2400`) connected over Wi-Fi LAN to a live TCP receiver on port `9021`. Every full-resolution `.png` has a paired `210×467` JPEG thumbnail (`*.thumb.jpg`, ~12–25 KiB) used by the root [README.md](../../README.md) gallery.

> [!WARNING]
> **Google Play Compliance Separation**:
> - Screenshots marked **Play-Safe ✅** contain zero console/jailbreak tokens and may be used directly for Google Play Store listings.
> - Screenshots marked **FOSS / GitHub Only ⚠️** were captured on the `foss` edition with community presets (`kstuff-ng`, `ShadowMount+`, `PS5`) — use these for GitHub README / Releases only. Before uploading Stream / Flow screenshots to Google Play Console, capture a neutral `play` flavor set (e.g., `raspberrypi/debugprobe` + `firmware.elf`).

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
