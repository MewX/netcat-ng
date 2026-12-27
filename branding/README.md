# Netcat NG — Branding & App Icon Assets

Canonical brand artwork for **Netcat NG: TCP & ELF Stream** (`org.mewx.nc`).

## Source & Store Assets

| File | Format / Dimensions | Purpose |
| :--- | :--- | :--- |
| [netcat-ng-logo.svg](netcat-ng-logo.svg) | Vector SVG (`512×512`, `rx="116"`) | Master brand logo (README, docs, website, social previews) |
| [netcat-ng-logo-fullbleed.svg](netcat-ng-logo-fullbleed.svg) | Vector SVG (`512×512`, square full-bleed) | Unrounded source for Google Play & adaptive icon generation |
| [play-store-icon-512.png](play-store-icon-512.png) | 32-bit RGBA PNG (`512×512`, opaque full-bleed) | Ready-to-upload Google Play Console high-res app icon (Play applies its own mask & shadow) |
| [play-store-feature-1024x500.png](play-store-feature-1024x500.png) | 32-bit RGBA PNG (`1024×500`, Play-neutral) | Ready-to-upload Google Play Console Feature Graphic (regenerated via `scripts/generate_play_feature_graphic.py`) |
| [screenshots/play-store/](screenshots/README.md#framed-google-play-store-screenshots-play-store) | 8 framed 32-bit RGBA PNGs (`1080×1920`, 9:16, 100% Play-Safe) | Ready-to-upload Google Play Console phone screenshots with Cobalt/Midnight bezel frames & headlines (regenerated via `scripts/generate_play_store_screenshots.py`) |
| [screenshots/pixel8-play/](screenshots/README.md#play-safe-raw-captures-pixel8-play) | 6 raw Pixel 8 `playDebug` PNG captures (`1080×2400`) | 100% Play-neutral live captures using `Embedded Lab ELF Showcase` (`raspberrypi/debugprobe`, `blackmagic-debug/blackmagic`, `pico-bootrom`) |
| [screenshots/pixel8-live/](screenshots/README.md#shot-catalog-pixel8-live) | 14 raw Pixel 8 PNG captures (`1080×2400`) + thumbnails | Live Light/Dark & Simple/Pro gallery (explicitly tagged Play-Safe vs FOSS/GitHub Only) |

## Generated Android Launcher Resources

All Android icons are generated directly from `branding/netcat-ng-logo.svg` via [scripts/generate_launcher_icons.py](../scripts/generate_launcher_icons.py):

- `android/app/src/main/res/drawable/ic_brand_logo.xml` — `36dp × 36dp` (`viewportWidth="512"`) full-bleed vector brand logo for in-app UI (clipped cleanly in Compose for the Stream home top bar).
- `android/app/src/main/res/drawable/ic_launcher_background.xml` — `108dp × 108dp` full-bleed Cobalt Blue (`#1240BF`).
- `android/app/src/main/res/drawable/ic_launcher_foreground.xml` — `108dp × 108dp` (`viewportWidth="768"`, `+128,+128` offset maps `512×512` 1:1 into Android's `72dp` visible viewport, fitting comfortably inside the `66dp` circular safe zone). Uses exact analytic Bezier intersection for the `#4378FF` data wave (zero `<clip-path>` aliasing across API 24–37).
- `android/app/src/main/res/drawable/ic_launcher_monochrome.xml` — Android 13+ Material You themed icon with `>_` crisply knocked out of the cat silhouette via `android:fillType="evenOdd"`.
- `android/app/src/main/res/mipmap-anydpi-v26/ic_launcher*.xml` — Android 8.0+ `<adaptive-icon>` combining background, foreground, and monochrome layers.
- `android/app/src/main/res/mipmap-anydpi-v24/ic_launcher*.xml` — Android 7.0–7.1 crisp vector fallbacks (rounded square & circle).

## Regenerating

```bash
python scripts/generate_launcher_icons.py
```
