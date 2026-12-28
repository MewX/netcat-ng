# Netcat NG — Automation & Compliance Scripts

Python 3 utility scripts used locally and in [`.github/workflows/ci.yml`](../.github/workflows/ci.yml) / [`release.yml`](../.github/workflows/release.yml).

## Script Index

| Script | Purpose | Example Command |
| :--- | :--- | :--- |
| [verify_i18n.py](verify_i18n.py) | Enforces the `<= 10` locale cap, 100% key parity, printf placeholder parity, and escaped apostrophes across `android/app/src/main/res/values*/strings.xml`. | `python scripts/verify_i18n.py --res-dir android/app/src/main/res --max-locales 10` |
| [verify_play_compliance.py](verify_play_compliance.py) | Automated Google Play compliance gate: checks merged manifest permissions against the 8-item allowlist, blocks embedded `.elf`/`.bin` assets, scans DEX/resources for leaked `foss`-only tokens, and enforces the `< 6.0 MiB` artifact ceiling. | `python scripts/verify_play_compliance.py --android-dir android --variant playRelease --max-mb 6.0` |
| [sync_preset_packs.py](sync_preset_packs.py) | Extracts the 3 FOSS community packs from `FlavorPresetCatalog.kt`, validates Schema v1, and keeps `presets/*.ncng.json` and `website/public/presets/*.ncng.json` strictly in sync (`--check` fails on drift in CI). | `python scripts/sync_preset_packs.py --check` |
| [sync_website_release.py](sync_website_release.py) | Verifies a published GitHub Release's `netcat-ng-foss-release.v*.*.apk` (public HTTPS download, `apksigner`, `aapt2`, SHA-256, downgrade guard) and updates `website/public/latest-release.json` for `.github/workflows/sync-website-release-pr.yml`. | `python scripts/sync_website_release.py --self-test` |
| [generate_launcher_icons.py](generate_launcher_icons.py) | Generates Android adaptive foreground/background/monochrome (`evenOdd`), legacy API 24–25 vectors, in-app `ic_brand_logo.xml`, and `branding/play-store-icon-512.png` from `branding/netcat-ng-logo.svg`. | `python scripts/generate_launcher_icons.py` |
| [generate_play_feature_graphic.py](generate_play_feature_graphic.py) | Renders the strictly Play-neutral `1024×500` 32-bit RGBA Google Play Feature Graphic (`branding/play-store-feature-1024x500.png`) via headless Chromium/Edge. | `python scripts/generate_play_feature_graphic.py` |
| [generate_play_store_screenshots.py](generate_play_store_screenshots.py) | Renders the 8 framed `1080×1920` (9:16) 32-bit RGBA Google Play phone screenshots (`branding/screenshots/play-store/*.png`) with Cobalt/Midnight gradients, headlines, and rounded Pixel bezels via headless Chromium/Edge. | `python scripts/generate_play_store_screenshots.py` |
