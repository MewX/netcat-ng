# Pre-Release Blocker Checklist — Netcat NG

> **CRITICAL**: Do **NOT** upload any AAB/APK to Google Play Console (not even Internal Testing) until every **P0** item below is verified and checked off.

---

## P0 — Mandatory Blockers (Before First Play Console Upload)

- [ ] **Verify Final `applicationId` (`org.mewx.nc`)**
  - Final production package ID is locked to **`org.mewx.nc`**.
  - Confirm `app/build.gradle.kts`, AndroidManifest references, `FileProvider` authority (`org.mewx.nc.fileprovider`), and Play App Signing configs consistently use `org.mewx.nc`.

- [ ] **Lock Play Store Metadata & Character Limits**
  - **App Title (≤ 30 chars, exact)**: `Netcat NG: TCP & ELF Stream` (27 chars) — verify zero emojis, zero ALL-CAPS spam, zero promotional hype, zero repetitive keywords, zero third-party console trademarks (`PS4`/`PS5`/`PlayStation`/`Switch`), and zero misuse of `"Android"` as a primary brand name.
  - **Short Description (≤ 80 chars, exact)**: `Your all-in-one modern Netcat: stream BIN/ELF over TCP, nc -l & socket console.` (79 chars).
  - **Full Description & Screenshots**: Frame honestly as an open-source, serverless modern Netcat / raw TCP-UDP / BIN-ELF binary streaming & LAN diagnostics tool for developers, embedded engineers, Linux, and homelab users. Verify zero mention of jailbreaking, exploits, cheats, or FPKG.
  - **App Icon & Graphics**: Original Cobalt Blue (`#1240BF`) Netcat cat + `>_` + broadcast-wave artwork (`branding/netcat-ng-logo.svg`, `branding/play-store-icon-512.png`, and `branding/play-store-feature-1024x500.png` 32-bit RGBA PNGs) — verify zero trademarked controller button symbols (`△ ○ × □`) or console silhouettes.

- [ ] **Verify `play` vs `foss` Flavor Isolation (Zero Leakage Gate)**
  - Run `.\gradlew.bat bundlePlayRelease assemblePlayRelease`.
  - Run automated string/resource audit against `playRelease` DEX and `resources.arsc` to confirm **zero** strings, URLs, or preset catalogs from `app/src/foss/` leaked into the `play` build.
  - Confirm **zero** `.elf`/`.bin` binaries are bundled anywhere in `assets/` or `res/raw/`.

- [ ] **Audit Merged `AndroidManifest.xml` Permissions**
  - Confirm `playRelease` merged manifest contains **ONLY**:
    - `android.permission.INTERNET`
    - `android.permission.ACCESS_NETWORK_STATE`
    - `android.permission.CHANGE_WIFI_MULTICAST_STATE`
    - `android.permission.ACCESS_LOCAL_NETWORK`
    - `android.permission.FOREGROUND_SERVICE`
    - `android.permission.FOREGROUND_SERVICE_DATA_SYNC`
    - `android.permission.POST_NOTIFICATIONS`
  - Confirm **ABSENCE** of:
    - `MANAGE_EXTERNAL_STORAGE`
    - `REQUEST_INSTALL_PACKAGES`
    - `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION`

- [ ] **Verify Non-Executable Handling of Remote Sources**
  - Confirm `RemoteSourceFetcher` never invokes `setExecutable(true)`, `chmod`, `Runtime.exec`, `ProcessBuilder`, `DexClassLoader`, or `System.load` on any user-selected or user-fetched file.
  - Confirm every fetched stream shows explicit source URL, filename, byte size, and SHA-256 before user-initiated TCP transmission.

---

## P1 — Play Console Submission & Quality Gates

- [ ] **Official Website (`nc.mewx.org` via Cloudflare Pages), Preset Guide (`/presets`), Privacy Policy (`/privacy`) & Data Safety Form**
  - Deploy `website/` to **`https://nc.mewx.org`** via **Cloudflare Pages** before launch (and configure Cloudflare Redirect Rules from `netcat.mewx.org`, `netcat-ng.mewx.org`, `netcatng.mewx.org` → `https://nc.mewx.org`).
  - Publish the neutral `.ncng.json` Preset Pack guide & generator at **`https://nc.mewx.org/presets`** (linked directly from the in-app `?` Preset Pack Help dialog — must remain 100% neutral and free of console/jailbreak references for Play Store compliance).
  - Publish a clean Privacy Policy at `https://nc.mewx.org/privacy` stating:
    - Netcat NG is open-source (Apache-2.0) and runs **100% locally** on the user's device with **no backend servers**.
    - Zero analytics, zero crash telemetry, zero ads, and zero personal data collection or sharing.
    - Outgoing network traffic connects strictly to user-entered LAN addresses or user-entered public URLs (e.g., GitHub Releases API).
  - Declare **"No data collected / No data shared"** in Play Console Data Safety.
  - Keep Play Store listing text strictly neutral (do not mention or link third-party console jailbreak projects in Play Store listing/screenshots; open-source acknowledgements live in GitHub `README.md`).
  - Include concise in-app authorized-use notice (*"Use only on networks and devices you own or have explicit authorization to access"*).

- [ ] **Play Console App Review Notes (Prevent DCL Automated Misclassification)**
  - Paste a clear, factual note in the Play Console "App Access / Review Notes" section:
    > *Netcat NG is an open-source (Apache-2.0, github.com/MewX/netcat-ng), serverless Android implementation of a modern Netcat (TCP/UDP) utility for developers, embedded/IoT engineers, and LAN diagnostics. Users may select local files via Android Storage Access Framework or enter their own public GitHub/HTTPS URLs to stream raw binary data (such as embedded firmware or Linux/RTOS ELF/BIN images) over a local TCP socket to an external target device. Downloaded files are treated strictly as opaque data streams and are NEVER executed, loaded, or installed on the Android device.*

- [ ] **Release Optimization & Footprint Check**
  - Enable R8 minification (`isMinifyEnabled = true`) and resource shrinking (`isShrinkResources = true`).
  - Confirm `playRelease` AAB size is `< 6 MB`.
  - Verify ProGuard/R8 mapping files are uploaded to Play Console.

- [ ] **Open-Source License Attribution**
  - Verify in-app **Settings → Open Source Licenses** includes Apache-2.0 license text for Netcat NG plus third-party attributions (Jetpack Compose, Kotlin Coroutines, Room, Material Components, JetBrains Mono).

- [ ] **Closed Testing Track (If Personal Account Created After Nov 13, 2023)**
  - Recruit `15+` opted-in testers (buffer above mandatory `12`) on Play Console **Closed Testing** track.
  - Maintain continuous opt-in for `14+` consecutive days, collect feedback, fix any issues, and submit the Production Access questionnaire.
