import type { TranslationDict } from './en';

export const es: TranslationDict = {
  'brand.subtitle': 'Flujo TCP y ELF',
  'nav.home': 'Inicio',
  'nav.features': 'Funciones',
  'nav.screenshots': 'Capturas',
  'nav.presets': 'Presets',
  'nav.privacy': 'Privacidad',
  'nav.github': 'GitHub',
  'nav.themeToggle': 'Cambiar tema claro / oscuro',
  'nav.language': 'Idioma',

  'hero.eyebrow': 'Código Abierto · Apache-2.0 · Sin Servidores',
  'hero.title.line1': 'Netcat Moderno y',
  'hero.title.accent': 'Streaming TCP / ELF',
  'hero.title.line2': 'para Android.',
  'hero.desc':
    'Envía archivos BIN/ELF a placas embebidas, homelabs o consolas homebrew (PS5 / PS4), ejecuta flujos TCP/UDP encadenados, escucha con nc -l e inspecciona sockets UTF-8 y HEX por Wi-Fi LAN — en Kotlin puro y Material Design 3 Expressive.',
  'hero.cta.github': 'Descargar en GitHub',
  'hero.cta.play': 'Disponible en Google Play',
  'hero.cta.presets': 'Guía de Presets',
  'hero.trust.local': '100% Local',
  'hero.trust.noTelemetry': 'Sin Telemetría ni Anuncios',
  'hero.trust.sha': 'Verificación SHA-256 en Vivo',
  'hero.trust.android': 'Android 7.0 – 17',

  'features.eyebrow': 'Diseñado para Ingenieros y Desarrolladores',
  'features.title': 'Todo lo que amas de Unix nc, reinventado para redes LAN móviles.',
  'features.subtitle':
    'Empieza con un modo rápido de 2 pestañas o desbloquea el kit Netcat completo (Pro) de 4 pestañas desde Ajustes.',

  'feat.stream.title': 'Streaming Raw TCP y BIN/ELF',
  'feat.stream.body':
    'Transmisión con búfer de 128 KiB desde archivos SAF, lanzamientos de GitHub/Forgejo fijados o URLs HTTPS con cierre medio shutdownOutput(), captura de respuesta, MB/s en vivo y SHA-256.',
  'feat.flows.title': 'Flujos Rápidos Encadenados',
  'feat.flows.body':
    'Automatiza secuencias — Esperar Puerto → Enviar Archivo → Pausa → Enviar Paquete — con progreso paso a paso, bytes acumulados y cancelación instantánea.',
  'feat.listen.title': 'Receptor LAN (nc -l)',
  'feat.listen.body':
    'Recibe flujos TCP en cualquier archivo SAF o ejecuta un servidor TCP/UDP único o persistente (-k) con comandos nc copiables, QR y mDNS.',
  'feat.terminal.title': 'Terminal Interactivo UTF-8 y HEX',
  'feat.terminal.body':
    'Consola bidireccional TCP/UDP y TLS JDK puro (-c) sobre IPv4/IPv6 o proxies SOCKS4/5 y HTTP (-X/-x), con vistas UTF-8/HEX/Dual, analizador nc y macros.',
  'feat.lan.title': 'Enrutamiento Wi-Fi LAN Forzado',
  'feat.lan.body':
    'Vincula tráfico privado RFC1918 a Wi-Fi o Ethernet para que los datos móviles no intercepten tu red local. Incluye diagnóstico Android 17 ACCESS_LOCAL_NETWORK y escaneo LAN sin permiso de ubicación.',
  'feat.presets.title': 'Paquetes Portátiles .ncng.json',
  'feat.presets.body':
    'Importa y exporta paquetes JSON en texto plano con destinos, fuentes GitHub/HTTPS, flujos y macros — con fijación de versión, reversión y validación estricta.',

  'feat.cliStrip.label': 'Compatible con OpenBSD nc / ncat:',
  'feat.cliStrip.safe': 'Bloquea -e / --exec',

  'gallery.eyebrow': 'Vistas Reales en Dispositivo',
  'gallery.title': 'Material Design 3 Expressive en Cobalt Light y Deep Cobalt Night.',
  'gallery.subtitle':
    'Capturas reales en un Google Pixel 8 por Wi-Fi LAN. Haz clic en cualquier imagen para verla en resolución completa.',
  'shot.stream.title': 'Stream · ELF y Flujos en Vivo',
  'shot.stream.sub': 'Progreso ondulado M3E, Quick Flows y ELFs fijados (kstuff-ng, ShadowMount+)',
  'shot.dual.title': 'Terminal Socket · Dual HEX',
  'shot.dual.sub': 'Volcado UTF-8 + hexadecimal y contadores TX/RX en vivo',
  'shot.listen.title': 'Receptor LAN (nc -l · IPv6)',
  'shot.listen.sub': 'Recepción dual IPv4/IPv6 con comando $ nc, QR y mDNS',
  'shot.presets.title': 'Gestor de Presets (.ncng.json)',
  'shot.presets.sub': 'Importa desde portapapeles, URL HTTPS o archivo con selección',
  'shot.hosts.title': 'Hosts LAN y Escáner',
  'shot.hosts.sub': 'Estado RTT en vivo y escaneo LAN sin ubicación',
  'shot.settings.title': 'Ajustes Modulares',
  'shot.settings.sub': 'Modo Simple/Pro, tema Deep Cobalt y enlace Wi-Fi',
  'gallery.close': 'Cerrar',

  'editions.eyebrow': 'Distribución Open-Source Transparente',
  'editions.title': 'Sin servidores por diseño. Dos variantes limpias desde un único código Kotlin.',
  'editions.subtitle':
    'Los archivos descargados se tratan estrictamente como flujos de bytes opacos para sockets TCP salientes y nunca se ejecutan ni instalan en Android.',

  'editions.play.badge': 'Edición Google Play',
  'editions.play.title': 'Utilidad Neutral y Limpia',
  'editions.play.desc':
    'Herramienta neutral de streaming TCP/UDP y binarios creada estrictamente para cumplir Google Play (< 6 MiB R8 AAB).',
  'editions.play.b1': 'Usa tus propios archivos SAF locales, URLs públicas de GitHub/Forgejo o paquetes .ncng.json',
  'editions.play.b2': 'Cero binarios integrados, cero permiso de ubicación y cero acceso total a archivos',
  'editions.play.b3': 'Puerta CI automatizada que audita permisos y aislamiento de variantes',

  'editions.foss.badge': 'GitHub Releases (FOSS)',
  'editions.foss.title': 'Edición Comunitaria Open-Source',
  'editions.foss.desc':
    'Mismo motor e ID de paquete (org.mewx.nc), publicado en GitHub Releases con sumas SHA-256 verificables.',
  'editions.foss.b1': 'Incluye todo lo de la edición Google Play con los 9 idiomas completos',
  'editions.foss.b2': 'Paquetes opcionales de PS5 / PS4 y comunidad ELF (kstuff-ng, ShadowMount+, ftpsrv, etc.) vía Pick Repos… o Load All',
  'editions.foss.b3':
    'Código fuente Apache-2.0 100 % auditable con más del 75 % de cobertura de pruebas',

  'editions.foss.latest': 'Última',
  'editions.foss.downloadApk': 'Descargar APK',
  'editions.foss.allReleases': 'Notas de versión',

  'presets.eyebrow': 'Esquema v1 · Configuración Portátil',
  'presets.title': 'Guía y Constructor de Presets (.ncng.json)',
  'presets.subtitle':
    'Crea, valida y exporta paquetes JSON portátiles para Netcat NG directamente en tu navegador — sin servidores ni binarios.',
  'presets.notice':
    'Cero binarios incluidos: los archivos .ncng.json solo contienen metadatos de texto y enlaces HTTPS/repositorio. Revisa cada línea antes de importar.',
  'presets.howto.title': 'Cómo Importar y Exportar en Netcat NG',
  'presets.howto.s1': 'Bienvenida: toca "Importar paquete de presets (.ncng.json)".',
  'presets.howto.s2': 'Pantalla Stream: toca "+ Añadir" → "Importar paquete de presets (.ncng.json)".',
  'presets.howto.s3': 'Hosts → Presets: toca "Importar" o "Exportar" para compartir tu configuración.',
  'presets.downloadDemo': 'Descargar Demo Neutral (.ncng.json)',

  'presets.catalog.title': 'Catálogo de Presets listos para importar',
  'presets.catalog.subtitle': 'Copia una URL HTTPS actualizable, copia el JSON, descarga .ncng.json o carga cualquier paquete en el constructor para elegir repositorios — funciona igual en Google Play y GitHub FOSS.',
  'presets.catalog.importHint': 'Consejo: Pulsa «Copiar URL» (permite actualizar con 1 toque) o «Copiar JSON» → abre Netcat NG → Hosts → Presets → Importar y pégalo en URL HTTPS o Pegar JSON. Puedes elegir solo los repos que necesites.',
  'presets.catalog.copyUrl': 'Copiar URL',
  'presets.catalog.urlCopied': '¡URL copiada!',
  'presets.catalog.copyJson': 'Copiar JSON',
  'presets.catalog.download': 'Descargar',
  'presets.catalog.customize': 'Personalizar en el constructor',
  'presets.catalog.loaded': '¡Cargado!',
  'presets.catalog.badgePs5': 'PS5 · Catálogo comunitario',
  'presets.catalog.badgePs4': 'PS4 · Catálogo comunitario',
  'presets.catalog.badgeEmbedded': 'Embebido · Demo neutral',
  'builder.flows': 'Flujos rápidos',

  'builder.title': 'Constructor Interactivo y Validador en Vivo',
  'builder.subtitle':
    'Usa el formulario para crear un paquete o pega cualquier .ncng.json en el editor de la derecha para validar contra el Esquema v1.',
  'builder.packName': 'Nombre del Paquete',
  'builder.packDesc': 'Descripción',
  'builder.endpoints': 'Destinos (Endpoints)',
  'builder.addEndpoint': '+ Añadir Destino',
  'builder.epName': 'Nombre',
  'builder.epHost': 'Host / IP',
  'builder.epPort': 'Puerto',
  'builder.sources': 'Fuentes Binarias Remotas',
  'builder.addSource': '+ Añadir Fuente',
  'builder.srcName': 'Etiqueta',
  'builder.srcKind': 'Tipo',
  'builder.srcRepoOrUrl': 'Repo GitHub (owner/repo) o URL HTTPS',
  'builder.srcPattern': 'Patrón de Archivo (ej. *.elf)',
  'builder.macros': 'Macros de Terminal',
  'builder.addMacro': '+ Añadir Macro',
  'builder.macroLabel': 'Etiqueta',
  'builder.macroPayload': 'Contenido',
  'builder.jsonTitle': 'Vista Previa y Validador .ncng.json',
  'builder.loadDemo': 'Cargar Demo de Lab',
  'builder.format': 'Formatear JSON',
  'builder.copy': 'Copiar JSON',
  'builder.copied': '¡Copiado!',
  'builder.download': 'Descargar .ncng.json',
  'builder.remove': 'Quitar',
  'builder.validOk': 'Paquete Netcat NG válido (schemaVersion: 1)',
  'builder.validErr': 'Errores de validación encontrados:',

  'schema.title': 'Referencia del Esquema v1',
  'schema.th.field': 'Campo',
  'schema.th.type': 'Tipo',
  'schema.th.notes': 'Restricciones y Comportamiento',
  'schema.f.version': 'Debe ser el entero 1.',
  'schema.f.packName': 'Nombre visible obligatorio y no vacío.',
  'schema.f.enableModules': 'Módulos opcionales: "stream", "listen", "terminal".',
  'schema.f.endpoints': 'Lista de destinos LAN (host, port 1..65535, bindToWifiLan, halfCloseOnEof, readReplyTimeoutMs, waitForPortTimeoutSec).',
  'schema.f.remoteSources': 'Lista de fuentes GITHUB_RELEASE o HTTPS_URL con assetPattern y pinnedTag opcionales. Rechaza http:// y file://.',
  'schema.f.flows': 'Lista de flujos con pasos WAIT_FOR_PORT, SEND_SOURCE, DELAY_MS y SEND_PACKET (TCP/UDP).',
  'schema.f.macros': 'Lista de comandos rápidos para Terminal con format (UTF8 | HEX) y lineEnding (NONE | LF | CRLF).',

  'privacy.eyebrow': 'Vigente desde Diciembre 2026 · Apache-2.0',
  'privacy.title': 'Política de Privacidad',
  'privacy.subtitle':
    'Netcat NG es 100% sin servidores y local-first. No operamos servidores backend, no recopilamos datos personales ni integramos SDKs de analítica.',
  'privacy.summary.title': 'Resumen de Seguridad de Datos (Google Play)',
  'privacy.summary.noCollect': 'No se recopila ningún dato del usuario.',
  'privacy.summary.noShare': 'No se comparten datos con terceros.',
  'privacy.summary.noTrack': 'Sin SDKs de anuncios, sin telemetría de fallos, sin cuentas.',
  'privacy.summary.openSource': 'Código abierto Apache-2.0 100% auditable en GitHub.',

  'privacy.s1.title': '1. Cero Recopilación de Datos y Cero Servidores',
  'privacy.s1.body':
    'Netcat NG se ejecuta completamente en tu dispositivo Android. El desarrollador (MewX) no opera servidores remotos, telemetría ni sincronización en la nube. Tus direcciones IP, archivos, historial, registros y preferencias nunca salen de tu dispositivo salvo cuando tú inicias explícitamente una transferencia o exportación.',

  'privacy.s2.title': '2. Conexiones de Red Iniciadas por el Usuario',
  'privacy.s2.body':
    'La aplicación solo abre conexiones en respuesta directa a tus acciones: (a) sockets TCP/UDP locales hacia las IPs o hosts que introduzcas, y (b) solicitudes HTTPS directas a APIs públicas de GitHub/Forgejo o URLs HTTPS que añadas manualmente.',

  'privacy.s3.title': '3. Almacenamiento Local No Ejecutable y Borrado',
  'privacy.s3.body':
    'Los destinos, historial, macros y cachés locales residen en el almacenamiento privado de la app (Room SQLite y DataStore). Los binarios remotos se tratan solo como flujos de bytes para sockets TCP y nunca se ejecutan ni instalan en Android. Puedes borrar todo en cualquier momento desde Ajustes de Android → Aplicaciones → Netcat NG → Borrar almacenamiento.',

  'privacy.s4.title': '4. Permisos de Android Explicados',
  'privacy.s4.intro':
    'Netcat NG solicita únicamente los permisos mínimos de red y transferencia en primer plano, omitiendo Ubicación, Acceso Total a Archivos e Instalación de Paquetes:',
  'privacy.perm.th.name': 'Permiso',
  'privacy.perm.th.purpose': 'Propósito',
  'privacy.perm.internet': 'Abrir sockets TCP/UDP iniciados por el usuario y descargas HTTPS/GitHub opcionales.',
  'privacy.perm.netState': 'Detectar interfaces Wi-Fi / Ethernet activas y vincular tráfico RFC1918.',
  'privacy.perm.multicast': 'Descubrir y anunciar dispositivos _netcat-ng._tcp en LAN mediante mDNS sin permiso de ubicación.',
  'privacy.perm.localNet': 'Consentimiento de red local en Android 17+ para comunicarse con dispositivos LAN.',
  'privacy.perm.fgService': 'Mantener activas transferencias TCP largas y receptores con la pantalla apagada.',
  'privacy.perm.notif': 'Mostrar progreso en vivo y botón de cancelación durante transferencias activas.',

  'privacy.s5.title': '5. Uso Autorizado y Contacto',
  'privacy.s5.body':
    'Netcat NG es una herramienta de red de propósito general destinada únicamente a redes y dispositivos propios o con autorización explícita. Para consultas de privacidad o seguridad, abre un Issue en github.com/MewX/netcat-ng.',

  'footer.tagline': 'Netcat moderno open-source y streaming TCP/ELF para Android (org.mewx.nc).',
  'footer.license': 'Licencia Apache 2.0 · Alojado en Cloudflare Pages · Las marcas de terceros (p. ej., PS4/PS5) pertenecen a sus respectivos propietarios.',
};
