import type { TranslationDict } from './en';

export const fr: TranslationDict = {
  'brand.subtitle': 'Flux TCP & ELF',
  'nav.home': 'Accueil',
  'nav.features': 'Fonctionnalités',
  'nav.screenshots': 'Aperçus',
  'nav.presets': 'Préréglages',
  'nav.privacy': 'Confidentialité',
  'nav.github': 'GitHub',
  'nav.themeToggle': 'Basculer thème clair / sombre',
  'nav.language': 'Langue',

  'hero.eyebrow': 'Open Source · Apache-2.0 · Sans Serveur',
  'hero.title.line1': 'Netcat Moderne &',
  'hero.title.accent': 'Streaming TCP / ELF',
  'hero.title.line2': 'pour Android.',
  'hero.desc':
    'Transférez vos fichiers BIN/ELF vers cartes embarquées, homelabs ou consoles homebrew (PS5 / PS4), exécutez des flux TCP/UDP, écoutez avec nc -l et inspectez vos sockets UTF-8 & HEX sur Wi-Fi LAN — en pur Kotlin & Material Design 3 Expressive.',
  'hero.cta.github': 'Télécharger sur GitHub',
  'hero.cta.play': 'Disponible sur Google Play',
  'hero.cta.presets': 'Guide des Préréglages',
  'hero.trust.local': '100% Local',
  'hero.trust.noTelemetry': 'Zéro Télémétrie & Pub',
  'hero.trust.sha': 'SHA-256 Vérifié en Direct',
  'hero.trust.android': 'Android 7.0 – 17',

  'features.eyebrow': 'Conçu pour les Ingénieurs et Développeurs',
  'features.title': 'Tout l’esprit d’Unix nc, réinventé pour vos réseaux locaux mobiles.',
  'features.subtitle':
    'Démarrez avec un mode rapide à 2 onglets ou activez la boîte à outils Netcat Pro complète (4 onglets) dans les Paramètres.',

  'feat.stream.title': 'Streaming Brut TCP & BIN/ELF',
  'feat.stream.body':
    'Envoi tamponné par 128 Kio depuis des fichiers SAF, des releases GitHub/Forgejo épinglées ou des URLs HTTPS avec demi-fermeture shutdownOutput(), réponse distante, Mo/s et SHA-256.',
  'feat.flows.title': 'Flux Rapides Enchaînés',
  'feat.flows.body':
    'Automatisez des séquences — Attendre le port → Envoyer fichier → Pause → Envoyer paquet — avec suivi étape par étape, octets cumulés et annulation immédiate.',
  'feat.listen.title': 'Récepteur LAN (nc -l)',
  'feat.listen.body':
    'Recevez des flux TCP dans un fichier SAF ou lancez un serveur TCP/UDP simple ou persistant (-k) avec commandes nc copiables, QR code et mDNS.',
  'feat.terminal.title': 'Terminal Interactif UTF-8 & HEX',
  'feat.terminal.body':
    'Console bidirectionnelle TCP/UDP et TLS JDK pur (-c) sur IPv4/IPv6 ou proxys SOCKS4/5 et HTTP (-X/-x), vues UTF-8/HEX/Dual, parseur CLI nc et macros.',
  'feat.lan.title': 'Routage Wi-Fi LAN Forcé',
  'feat.lan.body':
    'Force le trafic privé RFC1918 sur l’interface Wi-Fi ou Ethernet afin que le réseau mobile n’intercepte pas vos appareils locaux. Diagnostic Android 17 et scan LAN sans localisation.',
  'feat.presets.title': 'Packs Portables .ncng.json',
  'feat.presets.body':
    'Importez et exportez des fichiers JSON en texte clair contenant hôtes, sources GitHub/HTTPS, flux et macros — avec épinglage de version, retour arrière et validation stricte.',

  'feat.cliStrip.label': 'Compatible OpenBSD nc / ncat :',
  'feat.cliStrip.safe': 'Bloque -e / --exec',

  'gallery.eyebrow': 'Aperçus sur Appareil Réel',
  'gallery.title': 'Material Design 3 Expressive en Cobalt Light & Deep Cobalt Night.',
  'gallery.subtitle':
    'Captures réelles sur Google Pixel 8 via Wi-Fi LAN. Cliquez sur un aperçu pour la pleine résolution.',
  'shot.stream.title': 'Stream · ELF & Flux en Direct',
  'shot.stream.sub': 'Progression ondulée M3E, Quick Flows et ELF épinglés (kstuff-ng, ShadowMount+)',
  'shot.dual.title': 'Terminal Socket · Dual HEX',
  'shot.dual.sub': 'Affichage UTF-8 + hexadécimal et compteurs TX/RX en direct',
  'shot.listen.title': 'Récepteur LAN (nc -l · IPv6)',
  'shot.listen.sub': 'Réception double pile IPv4/IPv6 avec commande $ nc, QR & mDNS',
  'shot.presets.title': 'Gestionnaire de Presets (.ncng.json)',
  'shot.presets.sub': 'Import par presse-papiers, URL HTTPS ou fichier avec sélection',
  'shot.hosts.title': 'Hôtes LAN & Scanner',
  'shot.hosts.sub': 'Badge de latence RTT et découverte LAN sans localisation',
  'shot.settings.title': 'Paramètres Modulaires',
  'shot.settings.sub': 'Mode Simple/Pro, thème Deep Cobalt et liaison Wi-Fi',
  'gallery.close': 'Fermer',

  'editions.eyebrow': 'Distribution Open-Source Transparente',
  'editions.title': 'Sans serveur par conception. Deux éditions claires issues du même code Kotlin.',
  'editions.subtitle':
    'Les fichiers récupérés sont traités uniquement comme flux d’octets opaques pour sockets TCP sortants et ne sont jamais exécutés ni installés sur Android.',

  'editions.play.badge': 'Édition Google Play',
  'editions.play.title': 'Utilitaire Neutre et Épuré',
  'editions.play.desc':
    'Outil neutre de transfert TCP/UDP et binaire conçu strictement pour la conformité Google Play (< 6 MiB R8 AAB).',
  'editions.play.b1': 'Utilisez vos fichiers SAF locaux, URLs publiques GitHub/Forgejo ou packs .ncng.json',
  'editions.play.b2': 'Zéro binaire embarqué, aucune permission de localisation ni d’accès complet au stockage',
  'editions.play.b3': 'Audit CI automatisé des permissions et de l’isolation des éditions',

  'editions.foss.badge': 'GitHub Releases (FOSS)',
  'editions.foss.title': 'Édition Communautaire Open-Source',
  'editions.foss.desc':
    'Moteur et identifiant de paquet identiques (org.mewx.nc), publiés sur GitHub Releases avec empreintes SHA-256.',
  'editions.foss.b1': 'Inclut toutes les fonctions Google Play ainsi que les 9 langues complètes',
  'editions.foss.b2': 'Packs optionnels PS5 / PS4 & communauté ELF (kstuff-ng, ShadowMount+, ftpsrv, etc.) via Pick Repos… ou Load All',
  'editions.foss.b3':
    'Code source Apache-2.0 100 % auditable avec plus de 75 % de couverture de tests',

  'editions.foss.latest': 'Dernière',
  'editions.foss.downloadApk': 'Télécharger APK',
  'editions.foss.allReleases': 'Notes de version',

  'presets.eyebrow': 'Schéma v1 · Configuration Portable',
  'presets.title': 'Guide & Générateur de Préréglages (.ncng.json)',
  'presets.subtitle':
    'Créez, validez et téléchargez vos packs JSON portables pour Netcat NG dans votre navigateur — sans serveur et sans binaire.',
  'presets.notice':
    'Zéro binaire inclus : un fichier .ncng.json ne contient que des métadonnées texte et des liens HTTPS/dépôts. Vérifiez chaque ligne avant import.',
  'presets.howto.title': 'Importer et Exporter dans Netcat NG',
  'presets.howto.s1': 'Premier lancement : touchez « Importer un pack (.ncng.json) ».',
  'presets.howto.s2': 'Écran Stream : touchez « + Ajouter » → « Importer un pack (.ncng.json) ».',
  'presets.howto.s3': 'Hosts → Presets : touchez « Importer » ou « Exporter » pour partager votre configuration.',
  'presets.downloadDemo': 'Télécharger la Démo Neutre (.ncng.json)',

  'presets.catalog.title': 'Catalogue de préréglages prêts à importer',
  'presets.catalog.subtitle': 'Copiez une URL HTTPS actualisable, copiez le JSON, téléchargez .ncng.json ou chargez un pack dans l\'éditeur pour sélectionner vos dépôts — identique sur Google Play et GitHub FOSS.',
  'presets.catalog.importHint': 'Astuce : touchez « Copier l\'URL » (permet l\'actualisation en 1 geste) ou « Copier le JSON » → Netcat NG → Hôtes → Préréglages → Importer, puis collez dans URL HTTPS ou Coller JSON. Vous pourrez cocher uniquement les dépôts souhaités.',
  'presets.catalog.copyUrl': 'Copier l\'URL',
  'presets.catalog.urlCopied': 'URL copiée !',
  'presets.catalog.copyJson': 'Copier le JSON',
  'presets.catalog.download': 'Télécharger',
  'presets.catalog.customize': 'Personnaliser',
  'presets.catalog.loaded': 'Chargé !',
  'presets.catalog.badgePs5': 'PS5 · Catalogue communautaire',
  'presets.catalog.badgePs4': 'PS4 · Catalogue communautaire',
  'presets.catalog.badgeEmbedded': 'Embarqué · Démo neutre',
  'builder.flows': 'Flux rapides',

  'builder.title': 'Constructeur Interactif & Validateur en Direct',
  'builder.subtitle':
    'Composez un pack à gauche ou collez n’importe quel .ncng.json dans l’éditeur de droite pour le valider selon le Schéma v1.',
  'builder.packName': 'Nom du Pack',
  'builder.packDesc': 'Description',
  'builder.endpoints': 'Hôtes cibles (Endpoints)',
  'builder.addEndpoint': '+ Ajouter un Hôte',
  'builder.epName': 'Nom',
  'builder.epHost': 'Hôte / IP',
  'builder.epPort': 'Port',
  'builder.sources': 'Sources Binaires Distantes',
  'builder.addSource': '+ Ajouter une Source',
  'builder.srcName': 'Libellé',
  'builder.srcKind': 'Type',
  'builder.srcRepoOrUrl': 'Dépôt GitHub (owner/repo) ou URL HTTPS',
  'builder.srcPattern': 'Motif de fichier (ex. *.elf)',
  'builder.macros': 'Macros du Terminal',
  'builder.addMacro': '+ Ajouter une Macro',
  'builder.macroLabel': 'Nom de la puce',
  'builder.macroPayload': 'Contenu',
  'builder.jsonTitle': 'Aperçu & Validation .ncng.json',
  'builder.loadDemo': 'Charger Démo Lab',
  'builder.format': 'Formater JSON',
  'builder.copy': 'Copier JSON',
  'builder.copied': 'Copié !',
  'builder.download': 'Télécharger .ncng.json',
  'builder.remove': 'Supprimer',
  'builder.validOk': 'Pack Netcat NG valide (schemaVersion: 1)',
  'builder.validErr': 'Erreurs de validation détectées :',

  'schema.title': 'Référence du Schéma v1',
  'schema.th.field': 'Champ',
  'schema.th.type': 'Type',
  'schema.th.notes': 'Contraintes & Comportement',
  'schema.f.version': 'Doit être l’entier 1.',
  'schema.f.packName': 'Nom d’affichage requis et non vide.',
  'schema.f.enableModules': 'Modules optionnels : "stream", "listen", "terminal".',
  'schema.f.endpoints': 'Liste de cibles LAN (host, port 1..65535, bindToWifiLan, halfCloseOnEof, readReplyTimeoutMs, waitForPortTimeoutSec).',
  'schema.f.remoteSources': 'Liste de sources GITHUB_RELEASE ou HTTPS_URL avec assetPattern et pinnedTag optionnels. http:// et file:// sont refusés.',
  'schema.f.flows': 'Liste de flux à étapes WAIT_FOR_PORT, SEND_SOURCE, DELAY_MS et SEND_PACKET (TCP/UDP).',
  'schema.f.macros': 'Liste de commandes rapides Terminal avec format (UTF8 | HEX) et lineEnding (NONE | LF | CRLF).',

  'privacy.eyebrow': 'En vigueur : Décembre 2026 · Apache-2.0',
  'privacy.title': 'Politique de Confidentialité',
  'privacy.subtitle':
    'Netcat NG est conçu à 100% sans serveur et en local. Nous n’exploitons aucun serveur distant, ne collectons aucune donnée personnelle et n’intégrons aucun SDK d’analyse.',
  'privacy.summary.title': 'Résumé Sécurité des Données (Google Play)',
  'privacy.summary.noCollect': 'Aucune donnée utilisateur collectée.',
  'privacy.summary.noShare': 'Aucune donnée partagée avec des tiers.',
  'privacy.summary.noTrack': 'Zéro SDK publicitaire, zéro télémétrie de plantage, zéro compte.',
  'privacy.summary.openSource': 'Code source Apache-2.0 100% vérifiable sur GitHub.',

  'privacy.s1.title': '1. Zéro Collecte de Données & Zéro Serveur',
  'privacy.s1.body':
    'Netcat NG fonctionne entièrement sur votre appareil Android. Le développeur (MewX) n’exploite aucun serveur backend, ni télémétrie ni synchronisation cloud. Vos adresses IP, fichiers, historiques, journaux et préférences ne quittent jamais votre appareil sans votre action explicite.',

  'privacy.s2.title': '2. Connexions Réseau Uniquement à Votre Initiative',
  'privacy.s2.body':
    'L’application n’ouvre de connexions qu’à la suite de vos actions directes : (a) sockets TCP/UDP locaux vers les adresses que vous saisissez, et (b) requêtes HTTPS directes vers les API publiques GitHub/Forgejo ou URLs HTTPS que vous ajoutez.',

  'privacy.s3.title': '3. Stockage Local Non Exécutable & Suppression',
  'privacy.s3.body':
    'Hôtes, historique, macros et caches locaux résident dans le stockage privé de l’application (Room SQLite et DataStore). Les binaires distants ne servent que de flux d’octets TCP sortants et ne sont jamais exécutés ni installés sur Android. Effacez tout à tout moment via Paramètres Android → Applications → Netcat NG → Effacer le stockage.',

  'privacy.s4.title': '4. Explication des Permissions Android',
  'privacy.s4.intro':
    'Netcat NG ne demande que les permissions minimales de réseau et de transfert au premier plan — sans Localisation, sans Accès Complet au Stockage et sans Installation de Paquets :',
  'privacy.perm.th.name': 'Permission',
  'privacy.perm.th.purpose': 'Utilisation',
  'privacy.perm.internet': 'Ouvrir des sockets TCP/UDP lancés par l’utilisateur et des téléchargements HTTPS/GitHub.',
  'privacy.perm.netState': 'Détecter les interfaces Wi-Fi / Ethernet actives pour le routage RFC1918.',
  'privacy.perm.multicast': 'Découvrir et annoncer les appareils _netcat-ng._tcp en LAN via mDNS sans localisation.',
  'privacy.perm.localNet': 'Consentement réseau local Android 17+ pour communiquer avec le LAN privé.',
  'privacy.perm.fgService': 'Maintenir les longs transferts TCP et récepteurs actifs écran éteint.',
  'privacy.perm.notif': 'Afficher la progression en direct et le bouton Annuler pendant un transfert.',

  'privacy.s5.title': '5. Usage Autorisé & Contact',
  'privacy.s5.body':
    'Netcat NG est un utilitaire réseau généraliste destiné uniquement aux réseaux et appareils dont vous êtes propriétaire ou explicitement autorisé. Pour toute question de confidentialité ou de sécurité, ouvrez une Issue sur github.com/MewX/netcat-ng.',

  'footer.tagline': 'Netcat moderne open-source & streaming TCP/ELF pour Android (org.mewx.nc).',
  'footer.license': 'Sous licence Apache 2.0 · Hébergé sur Cloudflare Pages · Les marques tierces (ex. PS4/PS5) appartiennent à leurs propriétaires respectifs.',
};
