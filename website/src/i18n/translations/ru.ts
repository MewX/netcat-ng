import type { TranslationDict } from './en';

export const ru: TranslationDict = {
  'brand.subtitle': 'Поток TCP и ELF',
  'nav.home': 'Главная',
  'nav.features': 'Возможности',
  'nav.screenshots': 'Скриншоты',
  'nav.presets': 'Пресеты',
  'nav.privacy': 'Конфиденциальность',
  'nav.github': 'GitHub',
  'nav.themeToggle': 'Переключить светлую / тёмную тему',
  'nav.language': 'Язык',

  'hero.eyebrow': 'Открытый код · Apache-2.0 · Без серверов',
  'hero.title.line1': 'Современный Netcat и',
  'hero.title.accent': 'Raw TCP / ELF стриминг',
  'hero.title.line2': 'для Android.',
  'hero.desc':
    'Передавайте BIN/ELF файлы на встроенные платы, домашние серверы или homebrew-консоли (PS5 / PS4), запускайте цепочки TCP/UDP, принимайте через nc -l и работайте в живом UTF-8 и HEX терминале — на чистом Kotlin и Material Design 3 Expressive.',
  'hero.cta.github': 'Скачать на GitHub',
  'hero.cta.play': 'Скачать в Google Play',
  'hero.cta.presets': 'Гид по пресетам',
  'hero.trust.local': '100% на устройстве',
  'hero.trust.noTelemetry': 'Без телеметрии и рекламы',
  'hero.trust.sha': 'Проверка SHA-256',
  'hero.trust.android': 'Android 7.0 – 17',

  'features.eyebrow': 'Создано для инженеров и разработчиков',
  'features.title': 'Всё лучшее от Unix nc, переосмысленное для мобильных LAN-задач.',
  'features.subtitle':
    'Начните с простого 2-вкладочного режима отправки или откройте полный 4-вкладочный Netcat Pro в Настройках.',

  'feat.stream.title': 'Raw TCP и BIN/ELF стриминг',
  'feat.stream.body':
    'Буферизированная передача по 128 КиБ из локальных SAF-файлов, закреплённых релизов GitHub/Forgejo или HTTPS URL с корректным shutdownOutput(), захватом ответа, МБ/с и проверкой SHA-256.',
  'feat.flows.title': 'Цепочки Quick Flows',
  'feat.flows.body':
    'Автоматизируйте сценарии — Ожидание порта → Отправка файла → Пауза → Пакет — с отображением шагов, суммарных байт и мгновенной отменой.',
  'feat.listen.title': 'LAN-приёмник (nc -l)',
  'feat.listen.body':
    'Приём TCP-потоков напрямую в SAF-файл или TCP/UDP-сервер с режимом -k, копируемыми командами nc, QR-кодом и mDNS.',
  'feat.terminal.title': 'Интерактивный UTF-8 и HEX терминал',
  'feat.terminal.body':
    'Двусторонний TCP/UDP и чистый JDK TLS (-c) терминал по IPv4/IPv6 или через SOCKS4/5 и HTTP-прокси (-X/-x), режимы UTF-8/HEX/Dual, парсер nc и макросы.',
  'feat.lan.title': 'Принудительная маршрутизация Wi-Fi LAN',
  'feat.lan.body':
    'Привязывает приватный трафик RFC1918 к Wi-Fi/Ethernet, чтобы мобильная сеть не перехватывала локальные хосты. Поддерживает Android 17 ACCESS_LOCAL_NETWORK и LAN-сканирование без геолокации.',
  'feat.presets.title': 'Переносимые пресеты .ncng.json',
  'feat.presets.body':
    'Импорт и экспорт текстовых JSON-пакетов с хостами, GitHub/HTTPS источниками, потоками и макросами — с фиксацией версий, откатом и строгой валидацией схемы.',

  'feat.cliStrip.label': 'Совместимость с OpenBSD nc / ncat:',
  'feat.cliStrip.safe': 'Блокирует -e / --exec',

  'gallery.eyebrow': 'Скриншоты с реального устройства',
  'gallery.title': 'Material Design 3 Expressive в Cobalt Light и Deep Cobalt Night.',
  'gallery.subtitle':
    'Снято вживую на Google Pixel 8 по Wi-Fi LAN. Нажмите на превью, чтобы открыть оригинал.',
  'shot.stream.title': 'Stream · ELF и Quick Flow',
  'shot.stream.sub': 'Волновой прогресс M3E, Quick Flows и закреплённые ELF (kstuff-ng, ShadowMount+)',
  'shot.dual.title': 'Сокет-терминал · Dual HEX',
  'shot.dual.sub': 'UTF-8 + HEX-дамп и счётчики TX/RX в реальном времени',
  'shot.listen.title': 'LAN-приёмник (nc -l · IPv6)',
  'shot.listen.sub': 'Приём по IPv4/IPv6 с командой $ nc, QR-кодом и mDNS',
  'shot.presets.title': 'Менеджер пресетов (.ncng.json)',
  'shot.presets.sub': 'Импорт из буфера, HTTPS URL или файла с выборочным добавлением',
  'shot.hosts.title': 'LAN-хосты и сканер',
  'shot.hosts.sub': 'Статус RTT и поиск устройств без геолокации',
  'shot.settings.title': 'Модульные настройки',
  'shot.settings.sub': 'Режим Simple/Pro, тема Deep Cobalt и привязка Wi-Fi',
  'gallery.close': 'Закрыть',

  'editions.eyebrow': 'Прозрачное Open-Source распространение',
  'editions.title': 'Архитектура без серверов. Две чистые сборки из одной кодовой базы Kotlin.',
  'editions.subtitle':
    'Загруженные файлы обрабатываются строго как поток байтов для исходящих TCP-сокетов и никогда не запускаются и не устанавливаются на Android.',

  'editions.play.badge': 'Версия Google Play',
  'editions.play.title': 'Нейтральная чистая утилита',
  'editions.play.desc':
    'Нейтральный инструмент потоковой передачи TCP/UDP и бинарников в строгом соответствии с Google Play (< 6 MiB R8 AAB).',
  'editions.play.b1': 'Используйте локальные SAF-файлы, публичные ссылки GitHub/Forgejo или пакеты .ncng.json',
  'editions.play.b2': 'Ноль встроенных бинарников, без геолокации и без полного доступа ко всем файлам',
  'editions.play.b3': 'Автоматическая CI-проверка разрешений и изоляции сборок',

  'editions.foss.badge': 'GitHub Releases (FOSS)',
  'editions.foss.title': 'Открытая редакция сообщества',
  'editions.foss.desc':
    'Идентичный движок и ID пакета (org.mewx.nc), публикуемый на GitHub Releases с контрольными суммами SHA-256.',
  'editions.foss.b1': 'Содержит все возможности Google Play версии и поддержку 9 языков',
  'editions.foss.b2': 'Опциональные пресеты PS5 / PS4 и сообщества ELF (kstuff-ng, ShadowMount+, ftpsrv и др.) через Pick Repos… или Load All',
  'editions.foss.b3':
    '100% открытый исходный код Apache-2.0 с покрытием автотестами более 75%',

  'editions.foss.latest': 'Последняя',
  'editions.foss.downloadApk': 'Скачать APK',
  'editions.foss.allReleases': 'Список изменений',

  'presets.eyebrow': 'Схема v1 · Переносимая конфигурация',
  'presets.title': 'Руководство и конструктор пресетов (.ncng.json)',
  'presets.subtitle':
    'Создавайте, проверяйте и скачивайте текстовые JSON-пресеты для Netcat NG прямо в браузере — без серверов и бинарников.',
  'presets.notice':
    'Без бинарных файлов: .ncng.json содержит только текстовые метаданные и HTTPS/репозиторий-ссылки. Проверьте файл перед импортом.',
  'presets.howto.title': 'Как импортировать и экспортировать в Netcat NG',
  'presets.howto.s1': 'При первом запуске: нажмите «Импортировать пакет пресетов (.ncng.json)».',
  'presets.howto.s2': 'Экран Stream: нажмите «+ Добавить» → «Импортировать пакет пресетов (.ncng.json)».',
  'presets.howto.s3': 'Hosts → Presets: «Импорт» для загрузки или «Экспорт» для сохранения вашей конфигурации.',
  'presets.downloadDemo': 'Скачать нейтральное демо (.ncng.json)',

  'presets.catalog.title': 'Готовый каталог пресетов',
  'presets.catalog.subtitle': 'Скопируйте обновляемый HTTPS URL, скопируйте JSON, скачайте .ncng.json или загрузите пакет в конструктор для выборочного импорта — работает одинаково в версиях Google Play и GitHub FOSS.',
  'presets.catalog.importHint': 'Совет: нажмите «Копировать URL» (поддерживает обновление в 1 касание) или «Копировать JSON» → Netcat NG → Узлы → Пресеты → Импорт и вставьте во вкладку HTTPS URL или Вставить JSON. Перед импортом можно выбрать нужные репозитории.',
  'presets.catalog.copyUrl': 'Копировать URL',
  'presets.catalog.urlCopied': 'URL скопирован!',
  'presets.catalog.copyJson': 'Копировать JSON',
  'presets.catalog.download': 'Скачать',
  'presets.catalog.customize': 'Открыть в конструкторе',
  'presets.catalog.loaded': 'Загружено!',
  'presets.catalog.badgePs5': 'PS5 · Каталог сообщества',
  'presets.catalog.badgePs4': 'PS4 · Каталог сообщества',
  'presets.catalog.badgeEmbedded': 'Embedded · Нейтральное демо',
  'builder.flows': 'Быстрые потоки',

  'builder.title': 'Интерактивный конструктор и валидатор схемы',
  'builder.subtitle':
    'Соберите пакет через форму или вставьте любой .ncng.json в редактор справа для мгновенной проверки по Schema v1.',
  'builder.packName': 'Название пакета',
  'builder.packDesc': 'Описание',
  'builder.endpoints': 'Конечные точки (Endpoints)',
  'builder.addEndpoint': '+ Добавить хост',
  'builder.epName': 'Имя',
  'builder.epHost': 'Хост / IP',
  'builder.epPort': 'Порт',
  'builder.sources': 'Удалённые источники файлов',
  'builder.addSource': '+ Добавить источник',
  'builder.srcName': 'Название',
  'builder.srcKind': 'Тип',
  'builder.srcRepoOrUrl': 'GitHub репозиторий (owner/repo) или HTTPS URL',
  'builder.srcPattern': 'Шаблон файла (напр. *.elf)',
  'builder.macros': 'Макросы терминала',
  'builder.addMacro': '+ Добавить макрос',
  'builder.macroLabel': 'Подпись',
  'builder.macroPayload': 'Данные',
  'builder.jsonTitle': 'Предпросмотр и валидация .ncng.json',
  'builder.loadDemo': 'Загрузить лаб-демо',
  'builder.format': 'Форматировать',
  'builder.copy': 'Копировать JSON',
  'builder.copied': 'Скопировано!',
  'builder.download': 'Скачать .ncng.json',
  'builder.remove': 'Удалить',
  'builder.validOk': 'Корректный пакет Netcat NG (schemaVersion: 1)',
  'builder.validErr': 'Обнаружены ошибки схемы:',

  'schema.title': 'Справочник Schema v1',
  'schema.th.field': 'Поле',
  'schema.th.type': 'Тип',
  'schema.th.notes': 'Ограничения и поведение',
  'schema.f.version': 'Должно быть целое число 1.',
  'schema.f.packName': 'Обязательное непустое имя пакета.',
  'schema.f.enableModules': 'Опциональные модули: "stream", "listen", "terminal".',
  'schema.f.endpoints': 'Массив LAN-целей (host, port 1..65535, bindToWifiLan, halfCloseOnEof, readReplyTimeoutMs, waitForPortTimeoutSec).',
  'schema.f.remoteSources': 'Массив источников GITHUB_RELEASE или HTTPS_URL с assetPattern и pinnedTag. Обычный http:// и file:// отклоняются.',
  'schema.f.flows': 'Массив цепочек с шагами WAIT_FOR_PORT, SEND_SOURCE, DELAY_MS и SEND_PACKET (TCP/UDP).',
  'schema.f.macros': 'Массив быстрых команд терминала с format (UTF8 | HEX) и lineEnding (NONE | LF | CRLF).',

  'privacy.eyebrow': 'Действует с декабря 2026 · Apache-2.0',
  'privacy.title': 'Политика конфиденциальности',
  'privacy.subtitle':
    'Netcat NG работает 100% локально и без серверов. Мы не используем бэкенд-серверы, не собираем персональные данные и не встраиваем SDK аналитики.',
  'privacy.summary.title': 'Сводка Google Play Data Safety',
  'privacy.summary.noCollect': 'Пользовательские данные не собираются.',
  'privacy.summary.noShare': 'Данные не передаются третьим лицам.',
  'privacy.summary.noTrack': 'Без рекламы, без телеметрии сбоев, без аккаунтов.',
  'privacy.summary.openSource': '100% открытый исходный код Apache-2.0 на GitHub.',

  'privacy.s1.title': '1. Нулевой сбор данных и отсутствие серверов',
  'privacy.s1.body':
    'Netcat NG выполняется полностью на вашем Android-устройстве. Разработчик (MewX) не управляет удалёнными серверами, телеметрией или облачной синхронизацией. Ваши IP-адреса, файлы, история, журналы и настройки никогда не покидают устройство без вашего явного действия.',

  'privacy.s2.title': '2. Сетевые соединения только по запросу пользователя',
  'privacy.s2.body':
    'Приложение открывает соединения только в ответ на ваши действия: (a) локальные TCP/UDP сокеты к указанным вами IP/хостам и (b) прямые HTTPS-запросы к публичным API GitHub/Forgejo или добавленным вами HTTPS URL.',

  'privacy.s3.title': '3. Неисполняемое локальное хранилище и удаление',
  'privacy.s3.body':
    'Хосты, история, макросы и кэш хранятся в приватной памяти приложения (Room SQLite и DataStore). Удалённые файлы передаются исключительно как поток байтов и никогда не исполняются на Android. Данные можно удалить в приложении или через Настройки Android → Приложения → Netcat NG → Очистить хранилище.',

  'privacy.s4.title': '4. Объяснение разрешений Android',
  'privacy.s4.intro':
    'Netcat NG запрашивает только минимальные сетевые и фоновые разрешения, не запрашивая геолокацию, доступ ко всем файлам или установку пакетов:',
  'privacy.perm.th.name': 'Разрешение',
  'privacy.perm.th.purpose': 'Назначение',
  'privacy.perm.internet': 'Открытие пользовательских TCP/UDP сокетов и опциональная загрузка HTTPS/GitHub.',
  'privacy.perm.netState': 'Определение активного Wi-Fi / Ethernet интерфейса для трафика RFC1918.',
  'privacy.perm.multicast': 'Поиск и анонс устройств _netcat-ng._tcp по mDNS без разрешения на геолокацию.',
  'privacy.perm.localNet': 'Разрешение локальной сети в Android 17+ для связи с устройствами в LAN.',
  'privacy.perm.fgService': 'Стабильная работа длительных TCP-передач и приёмника при выключенном экране.',
  'privacy.perm.notif': 'Отображение прогресса передачи и кнопки отмены в уведомлении.',

  'privacy.s5.title': '5. Законное использование и контакты',
  'privacy.s5.body':
    'Netcat NG — универсальная сетевая утилита, предназначенная исключительно для сетей и устройств, принадлежащих вам или с явным разрешением владельца. По вопросам конфиденциальности и безопасности создайте Issue на github.com/MewX/netcat-ng.',

  'footer.tagline': 'Открытый современный Netcat и TCP/ELF стриминг для Android (org.mewx.nc).',
  'footer.license': 'Лицензия Apache 2.0 · Хостинг Cloudflare Pages · Товарные знаки третьих лиц (напр., PS4/PS5) принадлежат их владельцам.',
};
