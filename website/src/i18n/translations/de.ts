import type { TranslationDict } from './en';

export const de: TranslationDict = {
  'brand.subtitle': 'TCP- & ELF-Stream',
  'nav.home': 'Start',
  'nav.features': 'Funktionen',
  'nav.screenshots': 'Vorschau',
  'nav.presets': 'Presets',
  'nav.privacy': 'Datenschutz',
  'nav.github': 'GitHub',
  'nav.themeToggle': 'Helles / dunkles Design umschalten',
  'nav.language': 'Sprache',

  'hero.eyebrow': 'Open Source · Apache-2.0 · Serverlos',
  'hero.title.line1': 'Modernes Netcat &',
  'hero.title.accent': 'Raw TCP / ELF Streaming',
  'hero.title.line2': 'für Android.',
  'hero.desc':
    'Streame lokale BIN/ELF-Dateien an Embedded-Boards, Homelabs oder Homebrew-Konsolen (PS5 / PS4), führe TCP/UDP-Flows aus, empfange per nc -l und analysiere UTF-8- & HEX-Sockets im WLAN — in reinem Kotlin & Material Design 3 Expressive.',
  'hero.cta.github': 'Auf GitHub laden',
  'hero.cta.play': 'Bei Google Play',
  'hero.cta.presets': 'Preset-Leitfaden',
  'hero.trust.local': '100% Lokal',
  'hero.trust.noTelemetry': 'Keine Telemetrie & Werbung',
  'hero.trust.sha': 'Live SHA-256 geprüft',
  'hero.trust.android': 'Android 7.0 – 17 bereit',

  'features.eyebrow': 'Für Entwickler & Techniker gemacht',
  'features.title': 'Alles, was du an Unix nc liebst — neu gedacht für mobile LAN-Workflows.',
  'features.subtitle':
    'Starte im schlanken 2-Tab-Schnellmodus oder schalte jederzeit das komplette 4-Tab-Netcat-Pro-Toolkit frei.',

  'feat.stream.title': 'Raw TCP & BIN/ELF Streaming',
  'feat.stream.body':
    'Gepufferter 128-KiB-Stream aus SAF-Dateien, angepinnten GitHub/Forgejo-Releases oder HTTPS-URLs mit sauberem shutdownOutput(), Antwort-Capture, Live-MB/s und SHA-256.',
  'feat.flows.title': 'Verkettete Quick Flows',
  'feat.flows.body':
    'Automatisiere Abläufe — Port abwarten → Datei senden → Pause → Paket senden — mit Live-Fortschritt, summierten Bytes und Sofort-Abbruch.',
  'feat.listen.title': 'LAN-Listener (nc -l)',
  'feat.listen.body':
    'Empfange TCP-Streams direkt in eine SAF-Datei oder betreibe einen Einzel-/Mehrfach-Server (-k) für TCP/UDP mit kopierbarem nc-Befehl, QR-Code & mDNS.',
  'feat.terminal.title': 'Interaktives UTF-8 & HEX Terminal',
  'feat.terminal.body':
    'Bidirektionale TCP/UDP- & reine JDK-TLS-Konsole (-c) über IPv4/IPv6 oder SOCKS4/5- & HTTP-Proxys (-X/-x) mit UTF-8/HEX/Dual-Ansicht, nc-CLI-Parser & Makros.',
  'feat.lan.title': 'Erzwungenes WLAN-LAN-Routing',
  'feat.lan.body':
    'Bindet privaten RFC1918-Verkehr direkt an WLAN oder Ethernet, sodass Mobilfunk lokale Router nicht umgeht. Mit Android-17-Diagnose und LAN-Suche ohne Standortberechtigung.',
  'feat.presets.title': 'Portable .ncng.json-Presets',
  'feat.presets.body':
    'Importiere und exportiere Klartext-JSON-Pakete für Ziele, GitHub/HTTPS-Quellen, Flows und Makros — mit Versions-Pinning, Rollback und strikter Schema-Prüfung.',

  'feat.cliStrip.label': 'OpenBSD nc / ncat kompatibel:',
  'feat.cliStrip.safe': 'Blockiert -e / --exec',

  'gallery.eyebrow': 'Echte Gerätevorschau',
  'gallery.title': 'Material Design 3 Expressive in Cobalt Light & Deep Cobalt Night.',
  'gallery.subtitle':
    'Live aufgenommen auf einem Google Pixel 8 im WLAN. Klicke auf ein Bild für die volle Auflösung.',
  'shot.stream.title': 'Stream · Live ELF & Flow',
  'shot.stream.sub': 'M3E-Wellenfortschritt, Quick Flows & angepinnte ELFs (kstuff-ng, ShadowMount+)',
  'shot.dual.title': 'Socket-Terminal · Dual HEX',
  'shot.dual.sub': 'Live UTF-8 + Hex-Dump & TX/RX-Zähler',
  'shot.listen.title': 'LAN-Listener (nc -l · IPv6)',
  'shot.listen.sub': 'Dual-Stack IPv4/IPv6 Empfang mit $ nc-Befehl, QR & mDNS',
  'shot.presets.title': 'Preset-Manager (.ncng.json)',
  'shot.presets.sub': 'Import per Zwischenablage, HTTPS-URL oder Datei mit Auswahl & Refresh',
  'shot.hosts.title': 'LAN-Hosts & Scanner',
  'shot.hosts.sub': 'Live-RTT-Status & LAN-Scan ohne Standortzugriff',
  'shot.settings.title': 'Modulare Einstellungen',
  'shot.settings.sub': 'Simple/Pro-Modus, Deep Cobalt & WLAN-Bindung',
  'gallery.close': 'Schließen',

  'editions.eyebrow': 'Transparente Open-Source-Verteilung',
  'editions.title': 'Serverlos von Grund auf. Zwei klare Editionen aus einer Kotlin-Codebasis.',
  'editions.subtitle':
    'Heruntergeladene Dateien werden ausschließlich als opake Byte-Streams über TCP gesendet und niemals auf Android ausgeführt oder installiert.',

  'editions.play.badge': 'Google Play Edition',
  'editions.play.title': 'Sauberes, neutrales Werkzeug',
  'editions.play.desc':
    'Neutrales TCP/UDP- & Binär-Streaming-Toolkit, strikt konform mit Google-Play-Richtlinien (< 6 MiB R8 AAB).',
  'editions.play.b1': 'Nutze eigene SAF-Dateien, öffentliche GitHub/Forgejo-Links oder .ncng.json-Pakete',
  'editions.play.b2': 'Keine gebündelten Binaries, kein Standortzugriff, kein Vollzugriff auf alle Dateien',
  'editions.play.b3': 'Automatisierte CI-Prüfung für Berechtigungen und Flavor-Trennung',

  'editions.foss.badge': 'GitHub Releases (FOSS)',
  'editions.foss.title': 'Offene Community-Edition',
  'editions.foss.desc':
    'Identische Engine und Paket-ID (org.mewx.nc), veröffentlicht auf GitHub Releases mit SHA-256-Prüfsummen.',
  'editions.foss.b1': 'Enthält alles aus der Google-Play-Edition inkl. aller 9 Sprachen',
  'editions.foss.b2': 'Optionale PS5- / PS4- & Community-ELF-Presets (kstuff-ng, ShadowMount+, ftpsrv usw.) via Pick Repos… oder Load All',
  'editions.foss.b3':
    '100 % prüfbarer Apache-2.0-Quellcode mit über 75 % automatisierter Testabdeckung',

  'editions.foss.latest': 'Aktuell',
  'editions.foss.downloadApk': 'APK herunterladen',
  'editions.foss.allReleases': 'Release-Hinweise',

  'presets.eyebrow': 'Schema v1 · Portable Konfiguration',
  'presets.title': 'Preset-Pakete (.ncng.json) Leitfaden & Generator',
  'presets.subtitle':
    'Erstelle, prüfe und exportiere portable JSON-Pakete für Netcat NG direkt im Browser — serverlos und ohne Binaries.',
  'presets.notice':
    'Keine Binaries enthalten: .ncng.json-Dateien enthalten ausschließlich Klartext-Metadaten und HTTPS/Repo-Links. Jede Zeile ist vor dem Import prüfbar.',
  'presets.howto.title': 'Import & Export in Netcat NG',
  'presets.howto.s1': 'Einrichtung: Tippe auf „Preset-Paket (.ncng.json) importieren“.',
  'presets.howto.s2': 'Stream-Ansicht: Tippe auf „+ Hinzufügen“ → „Preset-Paket (.ncng.json) importieren“.',
  'presets.howto.s3': 'Hosts → Presets: „Importieren“ zum Laden oder „Exportieren“ zum Teilen deiner Konfiguration.',
  'presets.downloadDemo': 'Neutrale Demo laden (.ncng.json)',

  'presets.catalog.title': 'Sofort importierbarer Preset-Katalog',
  'presets.catalog.subtitle': 'Kopiere eine aktualisierbare HTTPS-URL, kopiere das JSON, lade .ncng.json herunter oder öffne ein Paket im Builder zur Einzelauswahl — funktioniert in der Google-Play- und GitHub-FOSS-Edition gleichermaßen.',
  'presets.catalog.importHint': 'Tipp: „URL kopieren“ (ermöglicht 1-Tap-Refresh) oder „JSON kopieren“ → Netcat NG → Hosts → Presets → Importieren und unter HTTPS-URL oder JSON einfügen. Vor dem Import lassen sich einzelne Repos auswählen.',
  'presets.catalog.copyUrl': 'URL kopieren',
  'presets.catalog.urlCopied': 'URL kopiert!',
  'presets.catalog.copyJson': 'JSON kopieren',
  'presets.catalog.download': 'Herunterladen',
  'presets.catalog.customize': 'Im Builder anpassen',
  'presets.catalog.loaded': 'Geladen!',
  'presets.catalog.badgePs5': 'PS5 · Community-Katalog',
  'presets.catalog.badgePs4': 'PS4 · Community-Katalog',
  'presets.catalog.badgeEmbedded': 'Embedded · Neutrales Demo',
  'builder.flows': 'Quick-Flows',

  'builder.title': 'Interaktiver Builder & Live-Validator',
  'builder.subtitle':
    'Stelle links ein Paket zusammen oder füge rechts beliebiges .ncng.json ein, um es live gegen Schema v1 zu prüfen.',
  'builder.packName': 'Paketname',
  'builder.packDesc': 'Beschreibung',
  'builder.endpoints': 'Endpunkte',
  'builder.addEndpoint': '+ Endpunkt hinzufügen',
  'builder.epName': 'Name',
  'builder.epHost': 'Host / IP',
  'builder.epPort': 'Port',
  'builder.sources': 'Remote-Binärquellen',
  'builder.addSource': '+ Quelle hinzufügen',
  'builder.srcName': 'Bezeichnung',
  'builder.srcKind': 'Typ',
  'builder.srcRepoOrUrl': 'GitHub-Repo (owner/repo) oder HTTPS-URL',
  'builder.srcPattern': 'Dateimuster (z. B. *.elf)',
  'builder.macros': 'Terminal-Makros',
  'builder.addMacro': '+ Makro hinzufügen',
  'builder.macroLabel': 'Chip-Name',
  'builder.macroPayload': 'Nutzdaten',
  'builder.jsonTitle': 'Live .ncng.json Vorschau & Prüfung',
  'builder.loadDemo': 'Labor-Demo laden',
  'builder.format': 'Formatieren',
  'builder.copy': 'JSON kopieren',
  'builder.copied': 'Kopiert!',
  'builder.download': '.ncng.json laden',
  'builder.remove': 'Entfernen',
  'builder.validOk': 'Gültiges Netcat NG Preset-Paket (schemaVersion: 1)',
  'builder.validErr': 'Schema-Prüffehler gefunden:',

  'schema.title': 'Schema-v1-Referenz',
  'schema.th.field': 'Feld',
  'schema.th.type': 'Typ',
  'schema.th.notes': 'Regeln & Verhalten',
  'schema.f.version': 'Muss die Ganzzahl 1 sein.',
  'schema.f.packName': 'Erforderlicher, nicht leerer Anzeigename.',
  'schema.f.enableModules': 'Optionale Modul-Hinweise: "stream", "listen", "terminal".',
  'schema.f.endpoints': 'Liste von LAN-Zielen (host, port 1..65535, bindToWifiLan, halfCloseOnEof, readReplyTimeoutMs, waitForPortTimeoutSec).',
  'schema.f.remoteSources': 'Liste aus GITHUB_RELEASE oder HTTPS_URL mit optionalem assetPattern & pinnedTag. Unverschlüsseltes http:// und file:// werden abgelehnt.',
  'schema.f.flows': 'Liste mehrstufiger Abläufe mit WAIT_FOR_PORT, SEND_SOURCE, DELAY_MS und SEND_PACKET (TCP/UDP).',
  'schema.f.macros': 'Liste von Terminal-Schnellbefehlen mit format (UTF8 | HEX) und lineEnding (NONE | LF | CRLF).',

  'privacy.eyebrow': 'Gültig ab Dezember 2026 · Apache-2.0',
  'privacy.title': 'Datenschutzerklärung',
  'privacy.subtitle':
    'Netcat NG ist zu 100% serverlos und lokal konzipiert. Wir betreiben keine Backend-Server, erheben keine personenbezogenen Daten und binden keine Analyse-SDKs ein.',
  'privacy.summary.title': 'Google Play Datensicherheit',
  'privacy.summary.noCollect': 'Es werden keine Nutzerdaten erhoben.',
  'privacy.summary.noShare': 'Es werden keine Daten an Dritte weitergegeben.',
  'privacy.summary.noTrack': 'Keine Werbe-SDKs, keine Absturztelemetrie, keine Konten.',
  'privacy.summary.openSource': '100% quelloffen unter Apache-2.0 auf GitHub prüfbar.',

  'privacy.s1.title': '1. Keine Datenerhebung & Keine Backend-Server',
  'privacy.s1.body':
    'Netcat NG läuft vollständig auf deinem Android-Gerät. Der Entwickler (MewX) betreibt weder Server noch Telemetrie oder Cloud-Synchronisation. Gespeicherte IPs, Dateien, Verlauf, Logs und Einstellungen verlassen dein Gerät niemals ohne deine ausdrückliche Aktion.',

  'privacy.s2.title': '2. Nur vom Nutzer ausgelöste Netzwerkverbindungen',
  'privacy.s2.body':
    'Verbindungen entstehen ausschließlich auf deinen direkten Befehl: (a) lokale TCP/UDP-Sockets zu den von dir eingegebenen Adressen und (b) direkte HTTPS-Abrufe an öffentliche GitHub/Forgejo-APIs oder selbst eingetragene HTTPS-URLs.',

  'privacy.s3.title': '3. Nicht ausführbarer lokaler Speicher & Löschung',
  'privacy.s3.body':
    'Endpunkte, Verlauf, Makros und optionale lokale Caches liegen im privaten App-Speicher (Room SQLite & DataStore). Remote-Binaries werden nur als TCP-Datenstrom versendet und niemals auf Android ausgeführt. Alle Daten lassen sich jederzeit in den Android-App-Einstellungen vollständig löschen.',

  'privacy.s4.title': '4. Erklärte Android-Berechtigungen',
  'privacy.s4.intro':
    'Netcat NG fordert nur minimale Netzwerk- und Vordergrund-Berechtigungen an — bewusst ohne Standort, Vollzugriff auf alle Dateien oder Paketinstallation:',
  'privacy.perm.th.name': 'Berechtigung',
  'privacy.perm.th.purpose': 'Zweck',
  'privacy.perm.internet': 'Vom Nutzer ausgelöste TCP/UDP-Sockets und optionale HTTPS/GitHub-Abrufe.',
  'privacy.perm.netState': 'Erkennung aktiver WLAN-/Ethernet-Schnittstellen für RFC1918-Routing.',
  'privacy.perm.multicast': 'mDNS-Erkennung von _netcat-ng._tcp-Geräten im LAN ohne Standortzugriff.',
  'privacy.perm.localNet': 'Systemfreigabe unter Android 17+ für lokale LAN-Verbindungen.',
  'privacy.perm.fgService': 'Zuverlässiger Weiterlauf langer TCP-Übertragungen bei ausgeschaltetem Display.',
  'privacy.perm.notif': 'Anzeige von Live-Fortschritt und Abbrechen-Button während aktiver Übertragungen.',

  'privacy.s5.title': '5. Autorisierte Nutzung & Kontakt',
  'privacy.s5.body':
    'Netcat NG ist ein allgemeines Netzwerk-Werkzeug ausschließlich für eigene oder ausdrücklich autorisierte Netze und Geräte. Bei Datenschutz- oder Sicherheitsfragen öffne bitte ein Issue auf github.com/MewX/netcat-ng.',

  'footer.tagline': 'Open-Source Netcat & Raw TCP/ELF Streaming für Android (org.mewx.nc).',
  'footer.license': 'Lizenziert unter Apache License 2.0 · Gehostet auf Cloudflare Pages · Marken Dritter (z. B. PS4/PS5) gehören ihren jeweiligen Inhabern.',
};
