# Netcat NG Official Website (`https://nc.mewx.org`)

Static **Astro 5** marketing, preset documentation, interactive `.ncng.json` builder/validator, and Google Play Privacy Policy site for **Netcat NG: TCP & ELF Stream** (`org.mewx.nc`).

## Features

- **Material Design 3 Expressive + Cobalt/Midnight Palette**: Synced with the Android app's Cobalt Light & Deep Cobalt Night (`#050D21` + `#003791` / `#1240BF` + `#00E8BA`) design tokens.
- **9-Locale i18n (Default: English)**: Matches all 9 locales shipped in the Android app (`en`, `ja`, `zh-CN`, `zh-TW`, `es`, `pt-BR`, `ru`, `de`, `fr`), switchable live via the header dropdown or `?lang=<code>` query parameter.
- **Routes**:
  - `/` — Landing page (Hero pairing light-theme Stream & ELF payload list with dark-theme Dual UTF-8/HEX Socket Terminal, live Google Play + FOSS APK download CTAs backed by `public/latest-release.json`), bento features, 6-shot real Pixel 8 preview gallery with lightbox, and `play` / `foss` dual-flavor overview.
  - `/latest-release.json` — Verified latest GitHub Release metadata (tag, version, APK URL, size, SHA-256), automatically synced via PR by [`.github/workflows/sync-website-release-pr.yml`](../.github/workflows/sync-website-release-pr.yml) whenever a GitHub Release is published.
  - `/presets` — Ready-to-Import Preset Catalog (4 packs synced via `scripts/sync_preset_packs.py`: `ps5-core`, `ps5-extended`, `ps4-community`, `embedded-elf-demo` with **Copy URL**, **Copy JSON**, **Customize in Builder**, and **Download**), `.ncng.json` Schema v1 reference, and interactive client-side builder + live validator.
  - `/privacy` — Zero-server / zero-collection Privacy Policy and Android permissions transparency table for Google Play Data Safety.

## Local Development

```bash
cd website
npm install
npm run dev       # http://localhost:4321
npm run build     # Static output -> website/dist/
npm run preview   # Preview production dist/
```

## Cloudflare Pages Deployment Configuration

In **Cloudflare Dashboard → Workers & Pages → Create → Pages → Connect to Git (`MewX/netcat-ng`)**:

| Setting | Value |
| :--- | :--- |
| **Production branch** | `main` |
| **Framework preset** | `Astro` |
| **Root directory (Build → Path)** | `website` |
| **Build command** | `npm run build` |
| **Build output directory** | `dist` |
| **Environment variable (recommended)** | `NODE_VERSION` = `22` |

### Custom Domain & Redirects

1. Attach custom domain **`nc.mewx.org`** under **Pages → Custom domains**.
2. In your Cloudflare DNS zone (`mewx.org`), create **Rules → Redirect Rules** (301 Permanent Redirect, preserving path & query string):
   - Match: Hostname in `{"netcat.mewx.org", "netcat-ng.mewx.org", "netcatng.mewx.org"}`
   - Dynamic Target URL: `concat("https://nc.mewx.org", http.request.uri.path)`
   - Status code: `301` · Preserve query string: **Enabled**
