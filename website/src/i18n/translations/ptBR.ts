import type { TranslationDict } from './en';

export const ptBR: TranslationDict = {
  'brand.subtitle': 'Stream TCP e ELF',
  'nav.home': 'Início',
  'nav.features': 'Recursos',
  'nav.screenshots': 'Capturas',
  'nav.presets': 'Presets',
  'nav.privacy': 'Privacidade',
  'nav.github': 'GitHub',
  'nav.themeToggle': 'Alternar tema claro / escuro',
  'nav.language': 'Idioma',

  'hero.eyebrow': 'Código Aberto · Apache-2.0 · Sem Servidores',
  'hero.title.line1': 'Netcat Moderno e',
  'hero.title.accent': 'Streaming TCP / ELF',
  'hero.title.line2': 'para Android.',
  'hero.desc':
    'Envie arquivos BIN/ELF para placas embarcadas, homelabs ou consoles homebrew (PS5 / PS4), execute fluxos TCP/UDP encadeados, escute com nc -l e inspecione sockets UTF-8 e HEX via Wi-Fi LAN — em Kotlin puro e Material Design 3 Expressive.',
  'hero.cta.github': 'Baixar no GitHub',
  'hero.cta.play': 'Baixar no Google Play',
  'hero.cta.presets': 'Guia de Presets',
  'hero.trust.local': '100% Local',
  'hero.trust.noTelemetry': 'Zero Telemetria e Anúncios',
  'hero.trust.sha': 'SHA-256 em Tempo Real',
  'hero.trust.android': 'Android 7.0 – 17',

  'features.eyebrow': 'Feito para Engenheiros e Desenvolvedores',
  'features.title': 'Tudo o que você ama no Unix nc, reinventado para fluxos LAN móveis.',
  'features.subtitle':
    'Comece com um modo rápido de 2 abas ou desbloqueie o kit Netcat completo (Pro) de 4 abas nas Configurações.',

  'feat.stream.title': 'Streaming Raw TCP e BIN/ELF',
  'feat.stream.body':
    'Envio em buffer de 128 KiB a partir de arquivos SAF, releases fixadas do GitHub/Forgejo ou URLs HTTPS com shutdownOutput(), captura de resposta, MB/s ao vivo e verificação SHA-256.',
  'feat.flows.title': 'Fluxos Rápidos Encadeados',
  'feat.flows.body':
    'Automatize pipelines — Aguardar Porta → Enviar Arquivo → Atraso → Enviar Pacote — com progresso ao vivo, bytes acumulados e cancelamento instantâneo.',
  'feat.listen.title': 'Receptor LAN (nc -l)',
  'feat.listen.body':
    'Receba streams TCP direto em qualquer arquivo SAF ou rode um servidor TCP/UDP único/persistente (-k) com comandos nc copiáveis, QR Code e mDNS.',
  'feat.terminal.title': 'Terminal Interativo UTF-8 e HEX',
  'feat.terminal.body':
    'Console bidirecional TCP/UDP e TLS JDK puro (-c) sobre IPv4/IPv6 ou proxies SOCKS4/5 e HTTP (-X/-x), modos UTF-8/HEX/Dual, parser CLI nc e macros.',
  'feat.lan.title': 'Roteamento Wi-Fi LAN Forçado',
  'feat.lan.body':
    'Vincula tráfego privado RFC1918 diretamente ao Wi-Fi ou Ethernet para que os dados móveis não desviem sua rede local. Inclui diagnóstico Android 17 ACCESS_LOCAL_NETWORK e varredura LAN sem localização.',
  'feat.presets.title': 'Pacotes Portáteis .ncng.json',
  'feat.presets.body':
    'Importe e exporte arquivos JSON em texto simples com hosts, fontes GitHub/HTTPS, fluxos e macros — com fixação de versão, rollback e validação rigorosa.',

  'feat.cliStrip.label': 'Compatível com OpenBSD nc / ncat:',
  'feat.cliStrip.safe': 'Bloqueia -e / --exec',

  'gallery.eyebrow': 'Prévias em Dispositivo Real',
  'gallery.title': 'Material Design 3 Expressive em Cobalt Light e Deep Cobalt Night.',
  'gallery.subtitle':
    'Capturadas em um Google Pixel 8 via Wi-Fi LAN. Clique em qualquer prévia para ver em alta resolução.',
  'shot.stream.title': 'Stream · ELF e Fluxos ao Vivo',
  'shot.stream.sub': 'Progresso ondulado M3E, Quick Flows e ELFs fixados (kstuff-ng, ShadowMount+)',
  'shot.dual.title': 'Terminal Socket · Dual HEX',
  'shot.dual.sub': 'Dump UTF-8 + hexadecimal e contadores TX/RX ao vivo',
  'shot.listen.title': 'Receptor LAN (nc -l · IPv6)',
  'shot.listen.sub': 'Recepção dual IPv4/IPv6 com comando $ nc, QR e mDNS',
  'shot.presets.title': 'Gerenciador de Presets (.ncng.json)',
  'shot.presets.sub': 'Importe por área de transferência, URL HTTPS ou arquivo com seleção',
  'shot.hosts.title': 'Hosts LAN e Scanner',
  'shot.hosts.sub': 'Badge de latência RTT ao vivo e busca sem localização',
  'shot.settings.title': 'Preferências Modulares',
  'shot.settings.sub': 'Modo Simple/Pro, tema Deep Cobalt e vínculo Wi-Fi',
  'gallery.close': 'Fechar',

  'editions.eyebrow': 'Distribuição Open-Source Transparente',
  'editions.title': 'Sem servidores por design. Duas edições limpas de um único código Kotlin.',
  'editions.subtitle':
    'Arquivos baixados são tratados apenas como fluxos de bytes opacos para sockets TCP de saída e nunca são executados ou instalados no Android.',

  'editions.play.badge': 'Edição Google Play',
  'editions.play.title': 'Utilitário Neutro e Limpo',
  'editions.play.desc':
    'Kit neutro de streaming TCP/UDP e binários feito estritamente em conformidade com o Google Play (< 6 MiB R8 AAB).',
  'editions.play.b1': 'Use seus próprios arquivos SAF locais, URLs públicas GitHub/Forgejo ou pacotes .ncng.json',
  'editions.play.b2': 'Zero binários embutidos, zero permissão de localização e zero acesso total ao armazenamento',
  'editions.play.b3': 'Auditoria automatizada de permissões e isolamento no CI',

  'editions.foss.badge': 'GitHub Releases (FOSS)',
  'editions.foss.title': 'Edição Comunitária Open-Source',
  'editions.foss.desc':
    'Mesmo motor e ID de pacote (org.mewx.nc), publicado no GitHub Releases com checksums SHA-256 verificáveis.',
  'editions.foss.b1': 'Inclui tudo da edição Google Play com suporte completo aos 9 idiomas',
  'editions.foss.b2': 'Pacotes opcionais de PS5 / PS4 e comunidade ELF (kstuff-ng, ShadowMount+, ftpsrv etc.) via Pick Repos… ou Load All',
  'editions.foss.b3':
    'Código-fonte Apache-2.0 100% auditável com mais de 75% de cobertura de testes',

  'editions.foss.latest': 'Última',
  'editions.foss.downloadApk': 'Baixar APK',
  'editions.foss.allReleases': 'Notas da versão',

  'presets.eyebrow': 'Esquema v1 · Configuração Portátil',
  'presets.title': 'Guia e Construtor de Presets (.ncng.json)',
  'presets.subtitle':
    'Crie, valide e exporte pacotes JSON portáteis para o Netcat NG direto no navegador — sem servidores e sem binários.',
  'presets.notice':
    'Zero binários incluídos: arquivos .ncng.json contêm apenas metadados em texto e links HTTPS/repositórios. Inspecione cada linha antes de importar.',
  'presets.howto.title': 'Como Importar e Exportar no Netcat NG',
  'presets.howto.s1': 'Boas-vindas: toque em "Importar pacote de presets (.ncng.json)".',
  'presets.howto.s2': 'Tela Stream: toque em "+ Adicionar" → "Importar pacote de presets (.ncng.json)".',
  'presets.howto.s3': 'Hosts → Presets: toque em "Importar" ou "Exportar" para compartilhar sua configuração.',
  'presets.downloadDemo': 'Baixar Demo Neutro (.ncng.json)',

  'presets.catalog.title': 'Catálogo de Presets prontos para importar',
  'presets.catalog.subtitle': 'Copie uma URL HTTPS atualizável, copie o JSON, baixe .ncng.json ou carregue qualquer pacote no construtor para escolher repositórios — funciona igual na edição Google Play e GitHub FOSS.',
  'presets.catalog.importHint': 'Dica: toque em "Copiar URL" (habilita atualização em 1 toque) ou "Copiar JSON" → abra o Netcat NG → Hosts → Presets → Importar e cole em URL HTTPS ou Colar JSON. Você pode selecionar apenas os repos que deseja.',
  'presets.catalog.copyUrl': 'Copiar URL',
  'presets.catalog.urlCopied': 'URL copiada!',
  'presets.catalog.copyJson': 'Copiar JSON',
  'presets.catalog.download': 'Baixar',
  'presets.catalog.customize': 'Personalizar no construtor',
  'presets.catalog.loaded': 'Carregado!',
  'presets.catalog.badgePs5': 'PS5 · Catálogo comunitário',
  'presets.catalog.badgePs4': 'PS4 · Catálogo comunitário',
  'presets.catalog.badgeEmbedded': 'Embarcado · Demo neutro',
  'builder.flows': 'Fluxos rápidos',

  'builder.title': 'Construtor Interativo e Validador em Tempo Real',
  'builder.subtitle':
    'Monte um pacote pelo formulário ou cole qualquer .ncng.json no editor ao lado para validar contra o Esquema v1.',
  'builder.packName': 'Nome do Pacote',
  'builder.packDesc': 'Descrição',
  'builder.endpoints': 'Destinos (Endpoints)',
  'builder.addEndpoint': '+ Adicionar Destino',
  'builder.epName': 'Nome',
  'builder.epHost': 'Host / IP',
  'builder.epPort': 'Porta',
  'builder.sources': 'Fontes Binárias Remotas',
  'builder.addSource': '+ Adicionar Fonte',
  'builder.srcName': 'Rótulo',
  'builder.srcKind': 'Tipo',
  'builder.srcRepoOrUrl': 'Repo GitHub (owner/repo) ou URL HTTPS',
  'builder.srcPattern': 'Padrão do Arquivo (ex. *.elf)',
  'builder.macros': 'Macros do Terminal',
  'builder.addMacro': '+ Adicionar Macro',
  'builder.macroLabel': 'Nome do Chip',
  'builder.macroPayload': 'Conteúdo',
  'builder.jsonTitle': 'Prévia e Validador .ncng.json',
  'builder.loadDemo': 'Carregar Demo Lab',
  'builder.format': 'Formatar JSON',
  'builder.copy': 'Copiar JSON',
  'builder.copied': 'Copiado!',
  'builder.download': 'Baixar .ncng.json',
  'builder.remove': 'Remover',
  'builder.validOk': 'Pacote Netcat NG válido (schemaVersion: 1)',
  'builder.validErr': 'Erros de validação encontrados:',

  'schema.title': 'Referência do Esquema v1',
  'schema.th.field': 'Campo',
  'schema.th.type': 'Tipo',
  'schema.th.notes': 'Restrições e Comportamento',
  'schema.f.version': 'Deve ser o inteiro 1.',
  'schema.f.packName': 'Nome de exibição obrigatório e não vazio.',
  'schema.f.enableModules': 'Módulos opcionais: "stream", "listen", "terminal".',
  'schema.f.endpoints': 'Lista de destinos LAN (host, port 1..65535, bindToWifiLan, halfCloseOnEof, readReplyTimeoutMs, waitForPortTimeoutSec).',
  'schema.f.remoteSources': 'Lista de fontes GITHUB_RELEASE ou HTTPS_URL com assetPattern e pinnedTag opcionais. Rejeita http:// e file://.',
  'schema.f.flows': 'Lista de fluxos com etapas WAIT_FOR_PORT, SEND_SOURCE, DELAY_MS e SEND_PACKET (TCP/UDP).',
  'schema.f.macros': 'Lista de comandos rápidos com format (UTF8 | HEX) e lineEnding (NONE | LF | CRLF).',

  'privacy.eyebrow': 'Vigência: Dezembro 2026 · Apache-2.0',
  'privacy.title': 'Política de Privacidade',
  'privacy.subtitle':
    'O Netcat NG é 100% sem servidores e local-first. Não operamos servidores backend, não coletamos dados pessoais e não incorporamos SDKs de análise.',
  'privacy.summary.title': 'Resumo de Segurança de Dados (Google Play)',
  'privacy.summary.noCollect': 'Nenhum dado de usuário é coletado.',
  'privacy.summary.noShare': 'Nenhum dado é compartilhado com terceiros.',
  'privacy.summary.noTrack': 'Sem SDKs de anúncios, sem telemetria de falhas, sem contas.',
  'privacy.summary.openSource': 'Código aberto Apache-2.0 100% auditável no GitHub.',

  'privacy.s1.title': '1. Zero Coleta de Dados e Zero Servidores',
  'privacy.s1.body':
    'O Netcat NG é executado inteiramente no seu dispositivo Android. O desenvolvedor (MewX) não mantém servidores remotos, telemetria ou sincronização na nuvem. Seus IPs, arquivos, histórico, logs e preferências nunca saem do aparelho sem sua ação explícita.',

  'privacy.s2.title': '2. Conexões de Rede Iniciadas pelo Usuário',
  'privacy.s2.body':
    'O aplicativo abre conexões apenas quando você solicita: (a) sockets TCP/UDP locais para os endereços que você inserir, e (b) requisições HTTPS diretas para APIs públicas do GitHub/Forgejo ou URLs HTTPS adicionadas por você.',

  'privacy.s3.title': '3. Armazenamento Local Não Executável e Exclusão',
  'privacy.s3.body':
    'Destinos, histórico, macros e caches locais ficam no armazenamento privado do app (Room SQLite e DataStore). Binários remotos são tratados apenas como fluxos de bytes TCP e nunca são executados ou instalados no Android. Apague tudo a qualquer momento em Configurações do Android → Apps → Netcat NG → Limpar armazenamento.',

  'privacy.s4.title': '4. Permissões do Android Explicadas',
  'privacy.s4.intro':
    'O Netcat NG solicita apenas as permissões mínimas de rede e transferência em primeiro plano, sem Localização, Acesso Total a Arquivos ou Instalação de Pacotes:',
  'privacy.perm.th.name': 'Permissão',
  'privacy.perm.th.purpose': 'Finalidade',
  'privacy.perm.internet': 'Abrir sockets TCP/UDP iniciados pelo usuário e downloads HTTPS/GitHub opcionais.',
  'privacy.perm.netState': 'Detectar interfaces Wi-Fi / Ethernet ativas e vincular tráfego RFC1918.',
  'privacy.perm.multicast': 'Descobrir e anunciar dispositivos _netcat-ng._tcp na LAN via mDNS sem localização.',
  'privacy.perm.localNet': 'Autorização de rede local no Android 17+ para dispositivos na LAN privada.',
  'privacy.perm.fgService': 'Manter transferências TCP longas e receptores ativos com a tela desligada.',
  'privacy.perm.notif': 'Exibir progresso em tempo real e botão de cancelamento durante transferências.',

  'privacy.s5.title': '5. Uso Autorizado e Contato',
  'privacy.s5.body':
    'O Netcat NG é um utilitário de rede de uso geral destinado exclusivamente a redes e dispositivos de sua propriedade ou com autorização explícita. Dúvidas de privacidade ou segurança podem ser enviadas via GitHub Issues em github.com/MewX/netcat-ng.',

  'footer.tagline': 'Netcat moderno open-source e streaming TCP/ELF para Android (org.mewx.nc).',
  'footer.license': 'Licenciado sob Apache License 2.0 · Hospedado no Cloudflare Pages · Marcas de terceiros (ex.: PS4/PS5) pertencem a seus respectivos titulares.',
};
