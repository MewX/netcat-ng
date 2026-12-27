# Netcat NG — Material Design 3 Expressive UI & Color System

This document defines the user experience, navigation hierarchy, component mapping, and WCAG-verified color system for **Netcat NG: TCP & ELF Stream**, targeting **Jetpack Compose Material 3 `1.5.0+`** (Compose BOM `2026.11.00+`).

---

## 1. Design Principles

1. **Zero-Friction Primary Workflow**: Cold-launching the app lands directly on **`Stream`**, where the active target endpoint, chained **Flows**, and saved **Binary Sources** are immediately accessible — **0 tab switches, 1 tap to stream**.
2. **Modular Entry Governance**: First-launch Onboarding Presets dynamically trim the navigation bar so minimalist users aren't cluttered by unused tools, while power users get the full 4-tab suite.
3. **Signature Cobalt Blue & Midnight Black Identity**: Strictly anchored to authentic Cobalt Blue (`#003791` / `#00439C` / `#0070D1`) and Midnight Black (`#090A0F` / Pure OLED `#000000`), avoiding Material 3's default `TonalSpot` chroma wash-out while hitting **WCAG 2.1 AA/AAA** across every surface tier.
4. **Tactile MD3 Expressive Physics**: Spring-based `MotionScheme.expressive()`, morphing `ButtonGroup` & `SplitButtonLayout`, `HorizontalFloatingToolbar`, and `LinearWavyProgressIndicator` that visibly animates during active byte flow and flattens cleanly when paused or finished.

---

## 2. Color System — Cobalt Blue & Midnight Black (WCAG 2.1 Verified)

### 2.1 Why Hand-Tuned Anchors (Default Dynamic Color = OFF)
Material 3's default `TonalSpot` seed algorithm desaturates deep cobalt blue into muted slate. To preserve crisp, authentic cobalt-and-black hardware elegance:
- System wallpaper **Dynamic Color** is **OFF by default** (available as an optional toggle in Settings).
- **Theme naming in UI** remains clean and neutral (no third-party brand marks or trademarked button icons): **`Cobalt Light`**, **`Midnight Black`** (default dark), **`Pure OLED`**, and **`Deep Cobalt`**.

### 2.2 Brand & UI Anchor Colors
| Visual Anchor | Hex | Role in Netcat NG |
| :--- | :---: | :--- |
| **Deep Cobalt Blue** | `#003791` | Light `primary` (**10.74:1 AAA** on white); Dark `primaryContainer` (**10.74:1 AAA** with white text) — keeps filled Expressive hero buttons, floating toolbars, and active chips authentically `#003791` even in Dark Mode |
| **Accent Cobalt Blue** | `#00439C` | Dark `tertiaryContainer` (**7.99:1 AAA**) and `Deep Cobalt` dark theme `primaryContainer` (**9.20:1 AAA**) |
| **Vibrant Interactive Blue** | `#0070D1` | Light `tertiary` (**4.95:1 AA** on white) for active stream indicators, links, and interactive accents |
| **Luminous Glow Blue** | `#6BB3FF` / `#3EA3FF` | Dark `primary` (**8.96:1 AAA** on `#090A0F` Midnight Black, **7.97:1 AAA** on cards) — solves dark-blue legibility on black backgrounds for text links, switches, icons, and active wavy progress trails |
| **Midnight Black** | `#090A0F` / `#000000` | Default dark canvas (`#090A0F` avoids OLED fast-scroll black smearing); optional **Pure OLED** mode sets base background & `surfaceContainerLowest` to `#000000` |
| **Ceramic Cool White** | `#F7F9FD` / `#FFFFFF` | Light mode cool ceramic canvas and tonal surface ladder |

### 2.3 Complete M3 Expressive Token Matrix (WCAG 2.1 Verified)

| M3 ColorScheme Token | Light: `Cobalt Light` | Dark (Default): `Midnight Black` | Dark (Optional): `Pure OLED` | Dark (Optional): `Deep Cobalt` |
| :--- | :---: | :---: | :---: | :---: |
| `primary` | **`#003791`** *(AAA 10.74:1)* | **`#6BB3FF`** *(AAA 8.96:1)* | **`#6BB3FF`** | **`#78BCFF`** *(AAA 9.61:1)* |
| `onPrimary` | `#FFFFFF` | `#001B44` *(AAA 7.67:1)* | `#001B44` | `#001A40` |
| `primaryContainer` | `#D9E5FF` | **`#003791`** *(AAA 10.74:1)* | **`#003791`** | **`#00439C`** *(AAA 9.20:1)* |
| `onPrimaryContainer` | `#001947` *(AAA 13.5:1)* | `#FFFFFF` | `#FFFFFF` | `#FFFFFF` |
| `secondary` | `#4A5A75` | `#9FB1CC` | `#9FB1CC` | `#A5BEE8` |
| `onSecondary` | `#FFFFFF` | `#0F1A2B` | `#0F1A2B` | `#0B1A36` |
| `secondaryContainer` | `#DCE5F5` | `#1E293B` | `#1A2233` | `#162C59` |
| `onSecondaryContainer` | `#121E33` | `#DCE5F5` | `#DCE5F5` | `#DCE8FF` |
| `tertiary` | **`#0070D1`** *(AA 4.95:1)* | **`#3EA3FF`** *(AA 6.42:1)* | **`#3EA3FF`** | **`#4DB5FF`** |
| `onTertiary` | `#FFFFFF` | `#001C3B` | `#001C3B` | `#001B38` |
| `tertiaryContainer` | `#D1E9FF` | **`#00439C`** *(AAA 7.99:1)* | **`#00439C`** | `#003791` |
| `onTertiaryContainer` | `#001D38` | `#E5F0FF` | `#E5F0FF` | `#E5F0FF` |
| `background` / `surface` | `#F7F9FD` | **`#090A0F`** | **`#000000`** | **`#050D21`** |
| `onBackground` / `onSurface` | `#0D1321` *(AAA 17.6:1)* | `#F2F5FA` *(AAA 18.1:1)* | `#F2F5FA` | `#EEF4FF` |
| `onSurfaceVariant` | `#434B5E` *(AAA 8.28:1)* | `#A7B1C4` *(AAA 8.15:1)* | `#A7B1C4` | `#AFC2E3` *(AAA 9.42:1)* |
| `surfaceContainerLowest` | `#FFFFFF` | `#06070B` | **`#000000`** | `#030918` |
| `surfaceContainerLow` | `#EFF3FA` | `#0F1118` | `#080A10` | `#08132B` |
| `surfaceContainer` *(Cards)* | `#E8EEF7` | `#151922` | `#10131C` | `#0D1B3B` |
| `surfaceContainerHigh` *(Inputs/Sheets)* | `#E0E7F3` | `#1D222E` | `#181C28` | `#14254D` |
| `surfaceContainerHighest` *(Floating Bars)* | `#D7E0EE` | `#262C3B` | `#212636` | `#1C3161` |
| `outline` | `#727B8E` | `#7A869C` | `#7A869C` | `#7D93BA` |
| `outlineVariant` | `#C7D0E0` | `#283042` | `#232A3A` | `#243A6B` |
| `error` / `onError` | `#BA1A1A` / `#FFFFFF` | `#FF6B81` / `#4A0010` | `#FF6B81` / `#4A0010` | `#FF6B81` / `#4A0010` |

#### Extended Semantic Tokens (`LocalNetcatExtendedColors`)
- **Online / Verified / RX Success**: Light `#00897B` | Dark `#38D9B5` *(9.85:1 on `#151922` card)*
- **Warning / Delay / Half-Close**: Light `#B26A00` | Dark `#FFB74D`
- **TX Accent (Terminal Outgoing)**: `primaryContainer` tint with crisp border

### 2.4 Compose Theme Implementation Blueprint (`ui/theme/NetcatTheme.kt`)
```kotlin
enum class AppThemeStyle {
    MIDNIGHT_BLACK, // Default: Light = Cobalt Light, Dark = Midnight Black (#090A0F + #003791)
    PURE_OLED,      // Dark = Pure OLED Black (#000000 + #003791)
    DEEP_COBALT,    // Dark = Deep Cobalt (#050D21 + #00439C)
    DYNAMIC_SYSTEM  // Optional Android 12+ Material You wallpaper colors
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NetcatNgTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeStyle: AppThemeStyle = AppThemeStyle.MIDNIGHT_BLACK,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        themeStyle == AppThemeStyle.DYNAMIC_SYSTEM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val ctx = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        !darkTheme -> CobaltLightColorScheme
        themeStyle == AppThemeStyle.PURE_OLED -> PureOledMidnightColorScheme
        themeStyle == AppThemeStyle.DEEP_COBALT -> DeepCobaltDarkColorScheme
        else -> MidnightBlackColorScheme
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = NetcatExpressiveTypography,
        content = content
    )
}
```

---

## 3. Typography & MD3 Expressive Component Mapping

### Typography Rules
- **Display & App Bar Titles**: Expressive variable sans-serif inside **`MediumFlexibleTopAppBar`** (smoothly collapses on scroll).
- **Technical Telemetry**: Every IP address, port, byte count, `MB/s` speed, RTT ms, SHA-256 hash, and HEX payload uses **Monospace (`JetBrains Mono` / `FontFamily.Monospace`)** with **`fontFeatureSettings = "tnum"`** (tabular numerals) so live counters never jitter horizontally.

### Core M3 Expressive Component Mapping
| UI Pattern | Compose Material 3 (`1.5.0+`) Component | Visual & Motion Behavior |
| :--- | :--- | :--- |
| Top-Level Navigation | `ShortNavigationBar` (phones) / `NavigationRail` (tablets/landscape) | Compact height, dynamically renders only enabled modules (2–4 tabs) |
| Active File Streaming & Flow Delay | `LinearWavyProgressIndicator` | Flowing wave while bytes move; springs smoothly to a flat bar on pause/complete |
| `nc -l` Idle Listener & LAN Scan | `CircularWavyProgressIndicator` | Organic radial pulse communicating live readiness |
| Mode Switches (`File`/`Log`, `TCP`/`UDP`, `UTF-8`/`HEX`) | `ButtonGroup` + morphing `ToggleButton` | Connected corner-radius morphing with spring physics |
| Primary Stream Action Bar | `HorizontalFloatingToolbar` + `SplitButtonLayout` | Floating cobalt container: `[+ Add Source ▾]` paired with `[Stream Options ▾]` |
| Onboarding & Presets | `HorizontalPager` + selectable expressive cards | Spring-animated card shape shift on selection |

---

## 4. Information Architecture & Dynamic Navigation

```mermaid
flowchart LR
    Preset["Onboarding Workspace Presets"] --> Shell["Adaptive Navigation Shell\nShortNavigationBar / NavigationRail"]
    Shell --> T1["1. Stream (Default Home · Always On)\nTarget Bar · Quick Flows · Binary Sources · Live Progress"]
    Shell --> T2["2. Listen (Optional via Preset)\nnc -l File Receiver · TCP/UDP Log Server"]
    Shell --> T3["3. Terminal (Optional via Preset)\nInteractive TCP/UDP Console · Macro Chips"]
    Shell --> T4["4. Hosts (Always On)\nEndpoints · LAN Discovery · History · Preset Packs"]
```

- **Minimalist Mode** (user disables `Listen` & `Terminal`): Ultra-clean **2-tab (`Stream` + `Hosts`)** workspace.
- **Full Mode** (all presets enabled): Crisp **4-tab (`Stream` · `Listen` · `Terminal` · `Hosts`)** workspace.

---

## 5. Screen-by-Screen Wireframes

### 5.1 First-Run Onboarding (3 Steps)
1. **Choose Your Workspace Modules**: Selectable expressive cards for `Binary Stream & Flows` (core, pre-checked), `LAN Listener (nc -l)`, and `Socket Terminal` — plus an optional **"Import Preset Pack (.ncng.json)"** button.
2. **Local Network & Permissions**: Explains Android 17 `ACCESS_LOCAL_NETWORK` ("Nearby devices") and notification permission for foreground transfer progress, with a clear **100% local · serverless · zero data collection** badge.
3. **Theme Preview**: Quick visual preview toggle between **Cobalt Light** and **Midnight Black** (with Pure OLED toggle).

### 5.2 Screen 1 — `Stream` (Default Landing Home)
```text
┌──────────────────────────────────────────────┐
│ [MediumFlexibleTopAppBar]                    │
│  Netcat NG              [Wi-Fi LAN ✓]  [ ⚙ ] │
├──────────────────────────────────────────────┤
│ Target Endpoint                              │
│ ┌──────────────────────────────────────────┐ │
│ │ ● Lab-Host  192.168.1.50 : 9000   [4 ms] │ │
│ │   [Switch ▾]   [Ping]    [LAN Scan 🔍]   │ │
│ └──────────────────────────────────────────┘ │
│                                              │
│ ⚡ Quick Flows                      [+ New]  │
│ ┌──────────────────────────────────────────┐ │
│ │ ▶ Stage 1 + Stage 2 Sequence             │ │
│ │   ① WaitPort → ② s1.elf → ③ 3s → ④ s2    │ │
│ │   [Running] Step 2/4 · 64.5 MB/s         │ │
│ │   ～～～～～～～～～～～─────────────     │ │ <-- LinearWavyProgressIndicator
│ │                         [ Cancel Flow ]  │ │
│ └──────────────────────────────────────────┘ │
│                                              │
│ 📦 Binary Sources (SAF + GitHub)    [+ Add]  │
│ ┌──────────────────────────────────────────┐ │
│ │ 📄 stage1.elf · Local SAF     2.4 MB     │ │
│ │ SHA-256: 7f2a...91c0           [ Send ▶ ]│ │
│ ├──────────────────────────────────────────┤ │
│ │ 🐙 owner/repo · v1.4.2        850 KB     │ │
│ │ stage2.elf · SHA: 3b8e...4d02  [ Send ▶ ]│ │
│ └──────────────────────────────────────────┘ │
│                                              │
│      ┌────────────────────────────────┐      │
│      │ [+ Source ▾] │ [ Options  │ ▾ ]│      │ <-- HorizontalFloatingToolbar + SplitButtonLayout
│      └────────────────────────────────┘      │     (+ Source: Local SAF / GitHub Repo / HTTPS URL / JSON)
├──────────────────────────────────────────────┤
│ [ShortNavigationBar]                         │
│  [● Stream]  [Listen]  [Terminal]   [Hosts]  │
└──────────────────────────────────────────────┘
```

### 5.3 Screen 2 — `Listen` (`nc -l`)
```text
┌──────────────────────────────────────────────┐
│  Listen (nc -l)                      [ ⚙ ]   │
│ ┌──────────────────────────────────────────┐ │
│ │  [ Receive to File ]  │  [ TCP/UDP Log ] │ │ <-- MD3E ButtonGroup
│ └──────────────────────────────────────────┘ │
├──────────────────────────────────────────────┤
│ ┌──────────────────────────────────────────┐ │
│ │           ╭───────╮                      │ │
│ │          │  ≈≈≈≈≈  │  CircularWavy       │ │
│ │           ╰───────╯   Listening…         │ │
│ │                                          │ │
│ │      192.168.1.24 : 9000   [Copy] [QR]   │ │
│ │  $ nc 192.168.1.24 9000 < input.bin [📋] │ │
│ │                                          │ │
│ │  Save to: received_20261227.bin [Change] │ │
│ │  [✓] Broadcast via mDNS (_netcat-ng._tcp)│ │
│ └──────────────────────────────────────────┘ │
│                                              │
│           [ Stop Listening (:9000) ]         │ <-- Morphing ToggleButton (#003791 Cobalt Container)
├──────────────────────────────────────────────┤
│  [Stream]  [● Listen]  [Terminal]   [Hosts]  │
└──────────────────────────────────────────────┘
```

### 5.4 Screen 3 — `Terminal` (Interactive TCP/UDP Console)
```text
┌──────────────────────────────────────────────┐
│  Terminal      [TCP | UDP]  [UTF-8 | HEX]    │ <-- Compact ButtonGroups
│  ● 192.168.1.50:8080 (Connected) [✕] [Export]│
├──────────────────────────────────────────────┤
│  14:02:11.042  TX (6 B)                      │
│  ┌────────────────────────────────────┐      │
│  │ STATUS\r\n                         │      │
│  └────────────────────────────────────┘      │
│                      14:02:11.058  RX (18 B) │
│              ┌───────────────────────────┐   │
│              │ OK temp=42.1C up=360s\r\n │   │
│              └───────────────────────────┘   │
│                                              │
│  (Pinned Macro Chips)                        │
│  [ PING ] [ STATUS ] [ 0xAA 0x01 ] [ + New ] │
│  ┌──────────────────────────────┬──────┬───┐ │
│  │ Message or HEX (e.g. FF 01)  │ CRLF │ ➤ │ │
│  └──────────────────────────────┴──────┴───┘ │
├──────────────────────────────────────────────┤
│  [Stream]   [Listen]  [● Terminal]  [Hosts]  │
└──────────────────────────────────────────────┘
```

### 5.5 Screen 4 — `Hosts` (Endpoints · LAN Discovery · History · Preset Packs)
- Top 3-segment **`ButtonGroup`**: `[ Endpoints ]` | `[ History ]` | `[ Presets ]`.
- **Endpoints**: Saved `Host:Port` cards with one-tap RTT ping, edit/delete, and a prominent **`[LAN Discovery]`** button opening **`LanDiscoveryBottomSheet`** (shows active private `/24` subnet, mDNS vs Single-Port toggle, `LinearWavyProgressIndicator`, and spring-animated discovered host cards).
- **History**: Reverse-chronological log of every file stream, Flow run, and `nc -l` receive (bytes, duration, speed, full SHA-256, peer reply snippet) with **1-tap Resend**.
- **Presets**: Export/Import `.ncng.json` files or QR codes (and in `foss` flavor only, browse built-in community preset packs).

### 5.6 Overlay — `IncomingShareSheet` (`ACTION_SEND`)
- Lightweight MD3 Expressive `ModalBottomSheet` triggered when another app shares a file to **Netcat NG**: shows filename, size, top 3 saved Endpoint chips, and two primary actions: **`[Stream Now]`** (`#003791` Cobalt container) and **`[Save to Sources]`**.
