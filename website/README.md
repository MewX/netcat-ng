# Netcat NG Official Website (`https://nc.mewx.org`)

Static **Astro 5** marketing, preset documentation, interactive `.ncng.json` builder/validator, and Google Play Privacy Policy site for **Netcat NG: TCP & ELF Stream** (`org.mewx.nc`).

## Features

- **Material Design 3 Expressive + Cobalt/Midnight Palette**: Synced with the Android app's Cobalt Light & Deep Cobalt Night (`#050D21` + `#003791` / `#1240BF` + `#00E8BA`) design tokens.
- **9-Locale i18n (Default: English)**: Matches all 9 locales shipped in the Android app (`en`, `ja`, `zh-CN`, `zh-TW`, `es`, `pt-BR`, `ru`, `de`, `fr`), switchable live via the header dropdown or `?lang=<code>` query parameter.
- **Routes**:
  - `/` — Landing page, bento features, real Pixel 8 Play-Safe preview gallery with lightbox, and dual-flavor overview.
  - `/presets` — `.ncng.json` Schema v1 documentation, downloadable neutral demo (`/presets/embedded-elf-demo.ncng.json`), and interactive client-side builder + live validator.
  - `/privacy` — Zero-server / zero-collection Privacy Policy and Android permissions transparency table for Google Play Data Safety.
- **100% Play-Store Neutral**: Contains zero console/jailbreak tokens and zero external tracking scripts.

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
