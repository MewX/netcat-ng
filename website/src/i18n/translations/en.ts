export const en = {
  // Navigation & Global
  'brand.subtitle': 'TCP & ELF Stream',
  'nav.home': 'Home',
  'nav.features': 'Features',
  'nav.screenshots': 'Screenshots',
  'nav.presets': 'Presets',
  'nav.privacy': 'Privacy',
  'nav.github': 'GitHub',
  'nav.themeToggle': 'Toggle light / dark theme',
  'nav.language': 'Language',

  // Hero (Home)
  'hero.eyebrow': 'Open Source · Apache-2.0 · Zero Servers',
  'hero.title.line1': 'Modern Netcat &',
  'hero.title.accent': 'Raw TCP / ELF Streaming',
  'hero.title.line2': 'for Android.',
  'hero.desc':
    'Stream local BIN/ELF files to embedded boards, homelabs, or homebrew consoles (PS5 / PS4), run multi-step TCP/UDP flows, listen with nc -l, and inspect live UTF-8 & HEX sockets over Wi-Fi LAN — crafted in pure Kotlin & Material Design 3 Expressive.',
  'hero.cta.github': 'Download on GitHub',
  'hero.cta.play': 'Get it on Google Play',
  'hero.cta.presets': 'Preset Pack Guide',
  'hero.trust.local': '100% On-Device',
  'hero.trust.noTelemetry': 'Zero Telemetry & Ads',
  'hero.trust.sha': 'Live SHA-256 Verified',
  'hero.trust.android': 'Android 7.0 – 17 Ready',

  // Features (Home)
  'features.eyebrow': 'Built for Engineers & Tinkerers',
  'features.title': 'Everything you love about Unix nc, reimagined for mobile LAN workflows.',
  'features.subtitle':
    'Start with a clean 2-tab Quick Sender or unlock the full 4-tab Netcat Toolkit (Pro) anytime in Settings.',

  'feat.stream.title': 'Raw TCP & BIN/ELF Streaming',
  'feat.stream.body':
    'Buffered 128 KiB streaming from Android SAF files, pinned GitHub/Forgejo releases, or HTTPS URLs with proper shutdownOutput() half-close, peer reply capture, live MB/s, and SHA-256 verification.',
  'feat.flows.title': 'Chained Quick Flows',
  'feat.flows.body':
    'Automate sequential pipelines — Wait for Port → Send File → Delay → Send Packet — with live step progress, cumulative byte tracking, and instant cancellation.',
  'feat.listen.title': 'LAN Listener (nc -l)',
  'feat.listen.body':
    'Receive incoming TCP streams into any SAF file, or host a single/multi-client (-k) TCP/UDP server with copyable nc CLI commands, QR sharing, and mDNS.',
  'feat.terminal.title': 'Interactive UTF-8 & HEX Terminal',
  'feat.terminal.body':
    'Bidirectional TCP/UDP & pure-JDK TLS (-c) console over IPv4/IPv6 or SOCKS4/5 & HTTP proxies (-X/-x), with UTF-8/HEX/Dual views, nc CLI paste parser, and Macro Chips.',
  'feat.lan.title': 'Forced Wi-Fi LAN Routing',
  'feat.lan.body':
    'Binds private RFC1918 traffic directly to your Wi-Fi or Ethernet interface so cellular data never hijacks offline routers. Includes Android 17 ACCESS_LOCAL_NETWORK diagnostics and zero-location LAN discovery.',
  'feat.presets.title': 'Portable .ncng.json Presets',
  'feat.presets.body':
    'Import and export plain-text JSON packs containing endpoints, GitHub/HTTPS sources, flows, and macros — with version pinning, rollback, and strict URL & schema validation.',

  'feat.cliStrip.label': 'OpenBSD nc / ncat Wire-Compatible:',
  'feat.cliStrip.safe': 'Blocks -e / --exec',

  // Screenshots Gallery (Home)
  'gallery.eyebrow': 'Real Device Previews',
  'gallery.title': 'Material Design 3 Expressive in Cobalt Light & Deep Cobalt Night.',
  'gallery.subtitle':
    'Captured live on a Google Pixel 8 over Wi-Fi LAN. Click any preview to inspect full resolution.',
  'shot.stream.title': 'Stream · Live ELF & Flow',
  'shot.stream.sub': 'M3E wavy progress, Quick Flows & pinned GitHub ELFs (kstuff-ng, ShadowMount+)',
  'shot.dual.title': 'Socket Terminal · Dual HEX',
  'shot.dual.sub': 'Live UTF-8 + hex byte dump & TX/RX counters',
  'shot.listen.title': 'LAN Listener (nc -l · IPv6)',
  'shot.listen.sub': 'Dual-stack IPv4/IPv6 receive with $ nc command, QR & mDNS',
  'shot.presets.title': 'Preset Manager (.ncng.json)',
  'shot.presets.sub': 'Import via Clipboard, HTTPS URL or file with cherry-pick & refresh',
  'shot.hosts.title': 'LAN Endpoints & Scanner',
  'shot.hosts.sub': 'Live RTT reachability badge & zero-location LAN scan',
  'shot.settings.title': 'Modular Preferences',
  'shot.settings.sub': 'Simple/Pro mode, Deep Cobalt theme & Wi-Fi binding',
  'gallery.close': 'Close',

  // Editions & Architecture (Home)
  'editions.eyebrow': 'Transparent Open-Source Distribution',
  'editions.title': 'Serverless by design. Two clean build flavors, one pure-Kotlin codebase.',
  'editions.subtitle':
    'Downloaded files are treated strictly as opaque byte streams for outgoing TCP sockets and are never executed or installed on Android.',

  'editions.play.badge': 'Google Play Edition',
  'editions.play.title': 'Clean Neutral Utility',
  'editions.play.desc':
    'Blank out-of-the-box raw TCP/UDP & binary streaming toolkit built strictly for Google Play compliance (< 6 MiB R8 AAB).',
  'editions.play.b1': 'Bring your own local SAF files, public GitHub/Forgejo URLs, or .ncng.json packs',
  'editions.play.b2': 'Zero bundled binaries, zero location permission, zero storage-all-files permission',
  'editions.play.b3': 'Automated CI compliance gate auditing permissions & build isolation',

  'editions.foss.badge': 'GitHub Releases (FOSS)',
  'editions.foss.title': 'Community Open-Source Edition',
  'editions.foss.desc':
    'Identical core engine and package ID (org.mewx.nc), published with reproducible SHA-256 checksums on GitHub Releases.',
  'editions.foss.b1': 'Includes everything in the Google Play edition with full 9-locale support',
  'editions.foss.b2': 'Optional PS5 / PS4 & community ELF preset packs (kstuff-ng, ShadowMount+, ftpsrv, etc.) via Pick Repos… or Load All',
  'editions.foss.b3':
    '100% auditable Apache-2.0 source code with 75%+ automated test coverage',

  // Presets Page
  'editions.foss.latest': 'Latest',
  'editions.foss.downloadApk': 'Download APK',
  'editions.foss.allReleases': 'Release Notes',

  'presets.eyebrow': 'Schema v1 · Portable Configuration',
  'presets.title': 'Preset Packs (.ncng.json) Guide & Builder',
  'presets.subtitle':
    'Create, validate, and export portable plain-text JSON packs for Netcat NG directly in your browser — zero servers, zero binaries inside.',
  'presets.notice':
    'Zero binaries inside: .ncng.json files contain only plain-text metadata and HTTPS/repository links. Inspect every line before importing into Netcat NG.',
  'presets.howto.title': 'How to Import & Export in Netcat NG',
  'presets.howto.s1': 'Onboarding: tap "Import Preset Pack (.ncng.json)" on the welcome screen.',
  'presets.howto.s2': 'Stream screen: tap "+ Add" → "Import Preset Pack (.ncng.json)".',
  'presets.howto.s3': 'Hosts → Presets: tap "Import" to load a pack, or "Export" to share your current setup.',
  'presets.downloadDemo': 'Download Neutral Demo (.ncng.json)',

  'presets.catalog.title': 'Ready-to-Import Preset Catalog',
  'presets.catalog.subtitle': 'Copy a subscribable HTTPS URL, copy raw JSON, download .ncng.json, or load any pack into the Builder below to cherry-pick repositories — works identically on both Google Play and GitHub FOSS editions.',
  'presets.catalog.importHint': 'Quick tip: Tap "Copy URL" (enables 1-tap Refresh) or "Copy JSON" → open Netcat NG → Hosts → Presets → Import, then paste into HTTPS URL or Paste JSON. You can cherry-pick individual repos before importing.',
  'presets.catalog.copyUrl': 'Copy URL',
  'presets.catalog.urlCopied': 'URL Copied!',
  'presets.catalog.copyJson': 'Copy JSON',
  'presets.catalog.download': 'Download',
  'presets.catalog.customize': 'Customize in Builder',
  'presets.catalog.loaded': 'Loaded!',
  'presets.catalog.badgePs5': 'PS5 · Community Catalog',
  'presets.catalog.badgePs4': 'PS4 · Community Catalog',
  'presets.catalog.badgeEmbedded': 'Embedded · Neutral Showcase',
  'builder.flows': 'Quick Flows',

  'builder.title': 'Interactive Builder & Live Schema Validator',
  'builder.subtitle':
    'Use the form to compose a pack or paste any .ncng.json into the JSON editor on the right to validate it against Netcat NG Schema v1.',
  'builder.packName': 'Pack Name',
  'builder.packDesc': 'Description',
  'builder.endpoints': 'Endpoints',
  'builder.addEndpoint': '+ Add Endpoint',
  'builder.epName': 'Name',
  'builder.epHost': 'Host / IP',
  'builder.epPort': 'Port',
  'builder.sources': 'Remote Binary Sources',
  'builder.addSource': '+ Add Source',
  'builder.srcName': 'Label',
  'builder.srcKind': 'Source Type',
  'builder.srcRepoOrUrl': 'GitHub Repo (owner/repo) or HTTPS URL',
  'builder.srcPattern': 'Asset Pattern (e.g. *.elf)',
  'builder.macros': 'Terminal Macros',
  'builder.addMacro': '+ Add Macro',
  'builder.macroLabel': 'Chip Label',
  'builder.macroPayload': 'Payload',
  'builder.jsonTitle': 'Live .ncng.json Preview & Validator',
  'builder.loadDemo': 'Load Lab Demo',
  'builder.format': 'Format JSON',
  'builder.copy': 'Copy JSON',
  'builder.copied': 'Copied!',
  'builder.download': 'Download .ncng.json',
  'builder.remove': 'Remove',
  'builder.validOk': 'Valid Netcat NG Preset Pack (schemaVersion: 1)',
  'builder.validErr': 'Schema validation errors found:',

  'schema.title': 'Schema v1 Reference',
  'schema.th.field': 'Field',
  'schema.th.type': 'Type',
  'schema.th.notes': 'Constraints & Behavior',
  'schema.f.version': 'Must be integer 1.',
  'schema.f.packName': 'Required non-blank display name for the pack.',
  'schema.f.enableModules': 'Optional module hints: "stream", "listen", "terminal".',
  'schema.f.endpoints': 'Array of LAN targets (host, port 1..65535, bindToWifiLan, halfCloseOnEof, readReplyTimeoutMs, waitForPortTimeoutSec).',
  'schema.f.remoteSources': 'Array of GITHUB_RELEASE (owner/repo or Forgejo HTTPS) or HTTPS_URL sources with optional assetPattern & pinnedTag. Plain http:// and file:// are rejected.',
  'schema.f.flows': 'Array of multi-step pipelines supporting WAIT_FOR_PORT, SEND_SOURCE, DELAY_MS, and SEND_PACKET (TCP/UDP).',
  'schema.f.macros': 'Array of Terminal quick-send chips with format (UTF8 | HEX) and lineEnding (NONE | LF | CRLF).',

  // Privacy Page
  'privacy.eyebrow': 'Effective December 2026 · Apache-2.0',
  'privacy.title': 'Privacy Policy',
  'privacy.subtitle':
    'Netcat NG is engineered to be 100% serverless and local-first. We do not operate backend servers, collect personal data, or embed analytics SDKs.',
  'privacy.summary.title': 'Google Play Data Safety Summary',
  'privacy.summary.noCollect': 'No user data collected.',
  'privacy.summary.noShare': 'No user data shared with third parties.',
  'privacy.summary.noTrack': 'No advertising SDKs, no crash analytics, no user accounts.',
  'privacy.summary.openSource': '100% open-source Apache-2.0 codebase verifiable on GitHub.',

  'privacy.s1.title': '1. Zero Data Collection & Zero Backend Servers',
  'privacy.s1.body':
    'Netcat NG runs entirely on your Android device. The developer (MewX) does not operate any remote servers, telemetry endpoints, cloud sync services, or tracking databases for this application. Your saved IP addresses, files, transfer history, terminal logs, and preferences never leave your device unless you explicitly initiate a network transfer or manually export a file.',

  'privacy.s2.title': '2. User-Initiated Network Connections',
  'privacy.s2.body':
    'Netcat NG only opens network connections in direct response to actions you configure and trigger: (a) local TCP/UDP sockets to IP addresses or hostnames you enter (for streaming files, running flows, LAN discovery, or interactive terminal sessions), and (b) direct HTTPS requests to public GitHub/Forgejo Release APIs or HTTPS URLs you explicitly add. When contacting third-party hosts such as GitHub, your device communicates directly with those hosts under their respective privacy policies.',

  'privacy.s3.title': '3. Non-Executable Local Storage & Erasure',
  'privacy.s3.body':
    'Saved endpoints, transfer history, macros, and optional pinned remote blobs are stored locally inside your app-private Android storage (Room SQLite & DataStore). Remote binary files are treated strictly as opaque data streams for outgoing TCP sockets and are never executed, loaded, or installed on Android. You can delete individual records inside the app or remove all data at any time via Android Settings → Apps → Netcat NG → Clear Storage.',

  'privacy.s4.title': '4. Android Permissions Explained',
  'privacy.s4.intro':
    'Netcat NG requests only the minimal network & foreground-transfer permissions required for a LAN Netcat client — and deliberately omits Location, All-Files Storage, and Package Install permissions:',
  'privacy.perm.th.name': 'Permission',
  'privacy.perm.th.purpose': 'Why It Is Needed',
  'privacy.perm.internet': 'Open user-initiated TCP/UDP sockets and optional HTTPS/GitHub release downloads.',
  'privacy.perm.netState': 'Detect active Wi-Fi / Ethernet LAN interfaces and bind RFC1918 traffic cleanly.',
  'privacy.perm.multicast': 'Discover and advertise _netcat-ng._tcp devices on the local LAN via mDNS without needing Location permission.',
  'privacy.perm.localNet': 'Android 17+ local LAN socket access consent for communicating with private LAN devices.',
  'privacy.perm.fgService': 'Keep long-running TCP file streams and listeners alive reliably while the screen is off.',
  'privacy.perm.notif': 'Display live transfer progress and a one-tap Cancel button during foreground transfers.',

  'privacy.s5.title': '5. Authorized Use & Contact',
  'privacy.s5.body':
    'Netcat NG is a general-purpose networking utility intended strictly for networks and devices you own or have explicit authorization to access. For privacy questions, security disclosures, or open-source inquiries, please open an issue on GitHub at github.com/MewX/netcat-ng.',

  // Footer
  'footer.tagline': 'Open-source modern Netcat & raw TCP/ELF streaming for Android (org.mewx.nc).',
  'footer.license': 'Licensed under Apache License 2.0 · Hosted on Cloudflare Pages · Third-party trademarks (e.g., PS4/PS5) belong to their respective owners.',
} as const;

export type TranslationKey = keyof typeof en;
export type TranslationDict = Record<TranslationKey, string>;
