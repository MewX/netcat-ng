# Netcat NG — Preset Packs (`.ncng.json`)

Portable, plain-text **Schema v1** `.ncng.json` preset packs for **Netcat NG: TCP & ELF Stream** (`org.mewx.nc`). Zero executable binaries are stored inside these files — only repository links, asset wildcard patterns, Quick Flows, and optional Terminal Macros.

> Public packs in this directory intentionally omit hardcoded LAN `endpoints` so importing a pack never pollutes your Hosts list with bogus `192.168.x.x` addresses; Flows automatically target whichever active host you select in Netcat NG.

## Available Packs

| File | Category | Contents | Website URL (`nc.mewx.org`) |
| :--- | :--- | :--- | :--- |
| [embedded-elf-demo.ncng.json](embedded-elf-demo.ncng.json) | Neutral Embedded Showcase | 4 ARM/RISC-V ELF repos (Raspberry Pi Debug Probe, Black Magic Probe, RP2350/RP2040 Bootrom), 1 Flow, 3 Terminal Macros | `https://nc.mewx.org/presets/embedded-elf-demo.ncng.json` |
| [ps5-core.ncng.json](ps5-core.ncng.json) | PS5 Community Catalog | 13 core PS5 ELF repos (`kstuff-ng`, `ShadowMount+`, `elfldr`, `etaHEN`, `ps5drive`, `ftpsrv`, `websrv`, `klogsrv`, `nanoDNS`…) + Quick Flow `Connect → kstuff-ng → ShadowMount+` | `https://nc.mewx.org/presets/ps5-core.ncng.json` |
| [ps5-extended.ncng.json](ps5-extended.ncng.json) | PS5 Extended Utilities | 15 extended PS5 utility ELF repos (GitHub & Forgejo) | `https://nc.mewx.org/presets/ps5-extended.ncng.json` |
| [ps4-community.ncng.json](ps4-community.ncng.json) | PS4 Community Catalog | 9 PS4 ELF & BinLoader repos (`ps4upload`, `ps4drive`, `nexHEN`, `GoldHEN`, `elfldr`, `ftpsrv`, `klogsrv`, `nanoDNS`…) | `https://nc.mewx.org/presets/ps4-community.ncng.json` |

## How to Import (Both Google Play & FOSS Editions)

1. Copy any pack's **HTTPS URL** (supports 1-tap **Refresh** later) or raw **JSON** (also available with an interactive builder at [`https://nc.mewx.org/presets`](https://nc.mewx.org/presets)).
2. Open **Netcat NG → Hosts → Presets → Import**, then paste into **HTTPS URL** or **Paste JSON** (or choose **Pick `.ncng.json` File**).
3. Cherry-pick only the repositories/flows you need in the preview sheet, or tap **Import All**.

## Single-Source-of-Truth Sync

The three community packs (`ps5-core`, `ps5-extended`, `ps4-community`) are automatically extracted and synced from [`FlavorPresetCatalog.kt`](../android/app/src/foss/kotlin/org/mewx/nc/flavor/FlavorPresetCatalog.kt) into both `presets/` and `website/public/presets/`. After editing the catalog or `embedded-elf-demo.ncng.json`, run:

```bash
python scripts/sync_preset_packs.py
python scripts/sync_preset_packs.py --check
```

For full Schema v1 documentation, see [docs/PRESET_PACKS.md](../docs/PRESET_PACKS.md).
