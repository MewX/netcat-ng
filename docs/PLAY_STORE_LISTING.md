# Google Play Store Listing & Submission Kit — Netcat NG

Copy-paste-ready metadata, localized descriptions across all **9 supported locales** (`en-US`, `zh-CN`, `zh-TW`, `ja-JP`, `de-DE`, `es-ES`, `fr-FR`, `pt-BR`, `ru-RU`), App Review Notes, Data Safety declarations, and store graphic paths for **Netcat NG: TCP & ELF Stream** (`org.mewx.nc`, `play` flavor).

> [!IMPORTANT]
> Every localized string and image in this kit is **100% Google Play neutral** — zero console/jailbreak trademarks, zero exploits/cheats references, and zero prohibited permissions. All lengths are verified within Google Play Console hard limits (Title ≤ 30, Short Description ≤ 80, Full Description ≤ 4,000).

---

## 1. Store Listing Copy (All 9 Locales)

### 1.1 English (`en-US` — Default)

- **App Name (27 / 30):**
  `Netcat NG: TCP & ELF Stream`
- **Short Description (79 / 80):**
  `Modern open-source Netcat: raw TCP/UDP & BIN/ELF streaming, nc -l, HEX console.`
- **Full Description:**

```text
Netcat NG brings the classic Unix Netcat (nc / ncat) workflow to modern Android — built from scratch in pure Kotlin and Material Design 3 Expressive, with zero backend servers, zero ads, and zero telemetry.

Whether you need a fast raw TCP/UDP binary & ELF file streamer for embedded boards, Linux servers, and homelabs, or a full-featured interactive socket console on Wi-Fi LAN, Netcat NG switches cleanly between a simple 2-tab sender and a full Pro toolkit.

RAW TCP/UDP & BIN/ELF STREAMING
• Stream local files (via Android Storage Access Framework), version-pinned public GitHub/Forgejo Release assets, or HTTPS URLs directly over raw TCP or UDP sockets
• Proper TCP half-close (shutdownOutput / -N), peer reply capture (UTF-8 & HEX), live throughput, wavy progress, and end-to-end SHA-256 verification
• Download-first version pinning with GitHub API SHA-256 digest checks, Content-Length truncation protection, non-intrusive update notices, and 1-tap offline rollback
• Downloaded files are handled strictly as opaque outgoing byte streams and are never executed, dynamically loaded, or installed on Android

OPENBSD nc & ncat COMPATIBILITY
• Supports standard nc / netcat / ncat flags: TCP & UDP (-u), IPv4/IPv6 (-4 / -6), pure-JDK TLS (-c / --ssl & SHA-256 cert pinning -H), SOCKS4/5 & HTTP CONNECT proxies (-X / -x), persistent listen (-l -k), half-close (-N / -q), timeouts (-w), delays (-i), source bind (-s / -p), and single-port probe (-z)
• Paste standard nc commands to auto-fill UI options, or copy live CLI mirror commands
• Remote command/shell execution flags (-e, --exec, --sh-exec) and multi-port range scanners are intentionally blocked for safety

QUICK FLOWS & LAN LISTENER (nc -l)
• Chain multi-step pipelines: Wait for Port → Send File → Delay → Send Packet
• Receive raw TCP streams straight into any local SAF file, or run an ephemeral TCP/UDP log listener with QR sharing and mDNS (_netcat-ng._tcp)
• Interactive socket console with UTF-8, HEX, and combined UTF-8 + HEX views, custom line endings (LF/CRLF/None), Macro Chips, and session log export

BUILT FOR REAL ANDROID NETWORKS
• Forced Wi-Fi / Ethernet LAN routing so cellular data never hijacks private LAN targets
• Android 17 local-network diagnostics, foreground transfer service, and zero-location-permission LAN discovery
• Portable plain-text .ncng.json Preset Manager: import via Clipboard, HTTPS URL (with 1-tap refresh), or File with selective cherry-pick

100% OPEN SOURCE & PRIVATE
• Apache-2.0 licensed: https://github.com/MewX/netcat-ng
• Zero accounts, zero analytics, zero cloud sync — everything stays on your device
• Intended strictly for networks and devices you own or have explicit authorization to access
```

---

### 1.2 简体中文 (`zh-CN`)

- **应用名称（27 / 30）：**
  `Netcat NG: TCP & ELF Stream`
- **简短说明（63 / 80）：**
  `开源现代 Android Netcat：原始 TCP/UDP 与 BIN/ELF 传输、nc -l 监听及文本/HEX 终端。`
- **完整说明：**

```text
Netcat NG 把经典的 Unix Netcat（nc / ncat）工作流带到现代 Android —— 采用纯 Kotlin 与 Material Design 3 Expressive 从零打造，完全本地运行，无后端服务器、无广告、无任何统计埋点。

无论是给嵌入式开发板、Linux 服务器和家庭实验室发送原始 TCP/UDP 二进制与 ELF 文件，还是在局域网中排查 Socket 通信，Netcat NG 都能在清爽的「极简发送」模式与完整的「Pro 工具箱」之间自由切换。

原始 TCP/UDP 与 BIN/ELF 流传输
• 支持本地文件（Android SAF）、固定版本的公开 GitHub / Forgejo Release 资源及 HTTPS 直链，直接通过原始 TCP / UDP Socket 高速发送
• 完整实现 TCP 半关闭（shutdownOutput / -N）、对端回显捕获（UTF-8 与十六进制）、实时传输速率、波浪进度条及端到端 SHA-256 校验
• 先下载后发送并支持版本固定：首次下载、升级与切换版本均强制校验 GitHub API 的 SHA-256 摘要，并结合 Content-Length 防断流截断，支持无打扰更新提示与一键离线回滚
• 所有下载文件仅作为外发网络字节流保存，绝不在 Android 本机执行、动态加载或安装

OpenBSD nc / ncat 安全兼容
• 兼容常用 nc / netcat / ncat 参数：TCP 与 UDP（-u）、IPv4/IPv6 双栈（-4 / -6）、纯 JDK TLS（-c / --ssl 与 SHA-256 证书指纹固定 -H）、SOCKS4/5 与 HTTP CONNECT 代理（-X / -x）、持久监听（-l -k）、半关闭（-N / -q）、超时（-w）、间隔延时（-i）、源地址绑定（-s / -p）及单端口探测（-z）
• 支持粘贴标准 nc 命令自动解析填入表单，也可一键复制当前配置对应的命令行
• 出于安全与合规考量，主动拦截 -e、--exec、--sh-exec 等远程命令执行参数及多端口范围扫描

快捷流程与局域网监听（nc -l）
• 自由串联多步任务：等待端口就绪 → 发送文件 → 延时 → 发送数据包
• 支持将收到的原始 TCP 数据流直接写入本地 SAF 文件，或启动临时 TCP/UDP 监听服务，内置二维码分享与 mDNS（_netcat-ng._tcp）发现
• 交互式 Socket 终端：支持 UTF-8 文本、十六进制（HEX）以及文本与十六进制同步对照视图，提供 LF / CRLF / 无换行符切换、常用宏按钮与会话日志导出

专为 Android 真机局域网优化
• 强制绑定 Wi-Fi / 以太网路由，避免蜂窝数据劫持局域网私网地址
• 适配 Android 17 本地网络权限诊断、前台服务保活与免定位权限的局域网设备扫描
• 便携纯文本 .ncng.json 预设管理：支持通过剪贴板粘贴、HTTPS 链接（可一键拉取更新）或本地文件导入，并在导入前按需勾选所需条目

100% 开源与隐私保护
• Apache-2.0 开源协议：https://github.com/MewX/netcat-ng
• 无需注册登录、无云端同步、零数据收集，所有记录仅保存在本机私有存储中
• 仅限用于您本人拥有或已获得明确授权的网络与设备
```

---

### 1.3 繁體中文 (`zh-TW`)

- **應用程式名稱（27 / 30）：**
  `Netcat NG: TCP & ELF Stream`
- **簡短說明（64 / 80）：**
  `開源現代 Android Netcat：原始 TCP/UDP 與 BIN/ELF 傳輸、nc -l 監聽及文字/HEX 終端機。`
- **完整說明：**

```text
Netcat NG 將經典的 Unix Netcat（nc / ncat）工作流程帶到現代 Android —— 以純 Kotlin 與 Material Design 3 Expressive 從零打造，完全在本機運作，無後端伺服器、無廣告、零遙測追蹤。

無論是向嵌入式開發板、Linux 伺服器或家庭實驗室傳送原始 TCP/UDP 二進位與 ELF 檔案，或在區網中進行雙向 Socket 除錯，Netcat NG 皆可在俐落的「精簡傳送」與完整的「Pro 工具箱」之間彈性切換。

原始 TCP/UDP 與 BIN/ELF 串流傳輸
• 支援本機檔案（Android SAF）、固定版本的公開 GitHub / Forgejo Release 資源與 HTTPS 連結，透過原始 TCP / UDP Socket 高速傳送
• 完整支援 TCP 半關閉（shutdownOutput / -N）、對端回應擷取（UTF-8 與十六進位）、即時速率、波浪進度條與端對端 SHA-256 驗證
• 採用先下載再傳送與版本鎖定機制：首次下載、升級與切換版本皆驗證 GitHub API 的 SHA-256 雜湊，並搭配 Content-Length 防止截斷；提供不中斷的更新提示與一鍵離線回滾
• 所有下載檔案僅視為外送網路位元組串流，絕不會在 Android 裝置上執行、動態載入或安裝

OpenBSD nc / ncat 安全相容
• 支援標準 nc / netcat / ncat 參數：TCP 與 UDP（-u）、IPv4/IPv6 雙堆疊（-4 / -6）、純 JDK TLS（-c / --ssl 與 SHA-256 憑證釘選 -H）、SOCKS4/5 與 HTTP CONNECT 代理（-X / -x）、持續監聽（-l -k）、半關閉（-N / -q）、逾時（-w）、延遲（-i）、來源位址繫結（-s / -p）及單埠探測（-z）
• 支援貼上標準 nc 指令自動填入設定，亦可一鍵複製對應的命令列指令
• 基於安全考量，主動封鎖 -e、--exec、--sh-exec 等遠端命令執行參數與多埠範圍掃描

快速流程與區網監聽（nc -l）
• 自由串接多步驟任務：等待連接埠開啟 → 傳送檔案 → 延遲 → 傳送封包
• 可將接收到的原始 TCP 串流直接寫入本機 SAF 檔案，或開啟臨時 TCP/UDP 監聽服務，內建 QR 碼分享與 mDNS（_netcat-ng._tcp）探索
• 互動式 Socket 終端機：提供 UTF-8 文字、十六進位（HEX）以及文字與十六進位同步對照檢視，支援自訂換行字元（LF / CRLF / 無）、常用巨集按鈕與工作階段日誌匯出

專為 Android 實機區網打造
• 強制繫結 Wi-Fi / 乙太網路路由，防止行動網路干擾區網私有 IP 連線
• 支援 Android 17 本機網路權限診斷、前景服務防休眠與免定位權限區網掃描
• 可攜式純文字 .ncng.json 預設管理：支援從剪貼簿貼上、HTTPS 網址（可一鍵重新整理）或本機檔案匯入，並於匯入前自由勾選項目

100% 開源且重視隱私
• Apache-2.0 開源授權：https://github.com/MewX/netcat-ng
• 免帳號、無雲端同步、零資料收集，所有設定與紀錄均僅保留於裝置本機
• 僅限用於您本人擁有或已取得明確授權的網路與裝置
```

---

### 1.4 日本語 (`ja-JP`)

- **アプリ名（27 / 30）：**
  `Netcat NG: TCP & ELF Stream`
- **簡単な説明（63 / 80）：**
  `オープンソースの最新 Netcat：RAW TCP/UDP・BIN/ELF 送信、nc -l 待機、UTF-8/HEX 端末。`
- **詳しい説明：**

```text
Netcat NG は、定番の Unix Netcat（nc / ncat）の使い勝手を現代の Android 向けに再設計したネットワークユーティリティです。純粋な Kotlin と Material Design 3 Expressive でゼロから開発され、サーバーレス・広告なし・テレメトリ完全ゼロで動作します。

組み込みボード・Linux サーバー・ホームラボへの RAW TCP/UDP バイナリ／ELF 送信から、Wi-Fi LAN 上での双方向ソケット検証まで、シンプルな 2 タブ送信モードとフル機能の Pro ツールキットを自在に切り替えられます。

RAW TCP/UDP・BIN/ELF ストリーミング
• Android SAF のローカルファイル、バージョン固定済みの公開 GitHub / Forgejo リリース、HTTPS URL を RAW TCP / UDP ソケットで直接高速送信
• TCP ハーフクローズ（shutdownOutput / -N）、応答データの取得（UTF-8 / 16 進数）、リアルタイム転送速度、波形プログレスバー、エンドツーエンド SHA-256 検証に対応
• 事前ダウンロード＋バージョン固定方式：初回取得・更新・バージョン切替時に GitHub API の SHA-256 ダイジェストと Content-Length を検証し、破損や途中切断を防止。更新通知やワンタップでのオフラインロールバックも利用可能
• ダウンロードしたファイルは送信用の純粋なバイト列としてのみ扱い、Android 端末上で実行・動的読み込み・インストールされることはありません

OpenBSD nc / ncat 互換（安全設計）
• TCP / UDP（-u）、IPv4 / IPv6（-4 / -6）、純 JDK TLS（-c / --ssl および SHA-256 証明書ピニング -H）、SOCKS4/5・HTTP CONNECT プロキシ（-X / -x）、継続待受（-l -k）、ハーフクローズ（-N / -q）、タイムアウト（-w）、送信間隔（-i）、送信元指定（-s / -p）、単一ポート確認（-z）に対応
• 標準の nc コマンドを貼り付けて各項目を自動入力できるほか、設定に応じた CLI コマンドをワンタップでコピー可能
• 安全のため、-e / --exec / --sh-exec などのリモートシェル実行オプションや複数ポート範囲スキャンは明示的にブロックしています

クイックフロー＆LAN リスナー（nc -l）
• 「ポート待機 → ファイル送信 → 待機 → パケット送信」を連続実行するフローを自由に作成可能
• 受信した RAW TCP ストリームをそのままローカル SAF ファイルへ保存できるほか、一時的な TCP/UDP ログ待受サーバーとして稼働（QR コード共有・mDNS _netcat-ng._tcp 対応）
• 対話型ソケット端末：UTF-8 テキスト、HEX（16 進数）、UTF-8＋HEX 同時表示の 3 モードに加え、改行コード選択（LF / CRLF / なし）、マクロチップ、ログ出力を搭載

Android のローカルネットワークに最適化
• Wi-Fi / イーサネット優先ルーティングにより、モバイル回線がプライベート LAN 宛先を奪う問題を防止
• Android 17 ローカルネットワーク権限診断、フォアグラウンド転送サービス、位置情報権限不要の LAN 探索に対応
• プレーンテキストの .ncng.json プリセット管理：クリップボード貼付・HTTPS URL（ワンタップ更新対応）・ファイルから取り込み、必要な項目だけ選択してインポート可能

100% オープンソース＆プライバシー重視
• Apache-2.0 ライセンス：https://github.com/MewX/netcat-ng
• アカウント不要・分析なし・クラウド同期なし。すべてのデータは端末内にのみ保存されます
• ご自身が所有または明示的な許可を得たネットワークおよび機器でのみご使用ください
```

---

### 1.5 Deutsch (`de-DE`)

- **App-Name (27 / 30):**
  `Netcat NG: TCP & ELF Stream`
- **Kurzbeschreibung (75 / 80):**
  `Modernes Open-Source-Netcat: TCP/UDP & BIN/ELF senden, nc -l & HEX-Konsole.`
- **Vollständige Beschreibung:**

```text
Netcat NG bringt das klassische Unix-Netcat (nc / ncat) in moderner Form auf Android — komplett neu entwickelt in reinem Kotlin und Material Design 3 Expressive, ohne Backend-Server, ohne Werbung und ohne Telemetrie.

Ob schnelles RAW-TCP/UDP-Streaming von BIN/ELF-Dateien für Embedded-Boards, Linux-Server und Homelabs oder interaktive Socket-Diagnose im WLAN: Netcat NG wechselt nahtlos zwischen einem übersichtlichen 2-Tab-Sender und einem vollständigen Pro-Toolkit.

RAW TCP/UDP & BIN/ELF-STREAMING
• Lokale Dateien (über Android Storage Access Framework), versionsfixierte öffentliche GitHub-/Forgejo-Releases oder HTTPS-URLs direkt über RAW-TCP- oder UDP-Sockets senden
• Korrektes TCP-Half-Close (shutdownOutput / -N), Erfassung von Gegenstellen-Antworten (UTF-8 & HEX), Live-Durchsatz, Wellen-Fortschrittsanzeige und durchgehende SHA-256-Prüfung
• Download-first mit Versions-Pinning: Prüft beim erstmaligen Laden, Aktualisieren und Versionswechsel den SHA-256-Digest der GitHub-API sowie Content-Length gegen abgeschnittene Downloads; inklusive unaufdringlicher Update-Hinweise und 1-Tip-Offline-Rollback
• Heruntergeladene Dateien werden strikt als reine Ausgabedaten für Netzwerk-Sockets behandelt und niemals auf Android ausgeführt, dynamisch geladen oder installiert

OPENBSD-nc- & NCAT-KOMPATIBILITÄT
• Unterstützt gängige nc-/netcat-/ncat-Flags: TCP & UDP (-u), IPv4/IPv6 (-4 / -6), reines JDK-TLS (-c / --ssl & SHA-256-Zertifikat-Pinning -H), SOCKS4/5- & HTTP-CONNECT-Proxys (-X / -x), dauerhaftes Lauschen (-l -k), Half-Close (-N / -q), Timeouts (-w), Verzögerungen (-i), Quellbindung (-s / -p) sowie Einzelport-Prüfung (-z)
• Standard-nc-Befehle einfügen, um UI-Felder automatisch auszufüllen, oder passende CLI-Befehle direkt kopieren
• Flags für Remote-Shell-/Befehlsausführung (-e, --exec, --sh-exec) sowie Portbereichs-Scanner sind aus Sicherheitsgründen bewusst gesperrt

QUICK FLOWS & LAN-LISTENER (nc -l)
• Mehrstufige Abläufe verketten: Auf Port warten → Datei senden → Pause → Paket senden
• Eingehende RAW-TCP-Streams direkt in eine lokale SAF-Datei schreiben oder einen temporären TCP/UDP-Log-Server mit QR-Code-Freigabe und mDNS (_netcat-ng._tcp) starten
• Interaktive Socket-Konsole mit UTF-8-, HEX- und kombinierter UTF-8+HEX-Ansicht, wählbaren Zeilenenden (LF/CRLF/Keine), Makro-Chips und Sitzungslog-Export

FÜR ECHTE ANDROID-NETZWERKE ENTWICKELT
• Erzwungenes WLAN-/Ethernet-LAN-Routing, damit Mobilfunk keine privaten LAN-Ziele abfängt
• Lokale Netzwerk-Diagnose für Android 17, Foreground-Service für stabile Übertragungen und LAN-Erkennung komplett ohne Standortberechtigung
• Portabler .ncng.json-Preset-Manager im Klartext: Import per Zwischenablage, HTTPS-URL (mit 1-Tip-Aktualisierung) oder Datei inkl. Einzelauswahl vor dem Import

100 % OPEN SOURCE & PRIVATSPHÄRE
• Apache-2.0-Lizenz: https://github.com/MewX/netcat-ng
• Keine Konten, keine Analyse-SDKs, keine Cloud-Synchronisation — alle Daten bleiben lokal auf Ihrem Gerät
• Ausschließlich für Netzwerke und Geräte bestimmt, die Ihnen gehören oder für die eine ausdrückliche Genehmigung vorliegt
```

---

### 1.6 Español (`es-ES`)

- **Nombre de la aplicación (27 / 30):**
  `Netcat NG: TCP & ELF Stream`
- **Descripción breve (78 / 80):**
  `Netcat moderno y libre: envío TCP/UDP y BIN/ELF, receptor nc -l y consola HEX.`
- **Descripción completa:**

```text
Netcat NG lleva el clásico flujo de trabajo de Unix Netcat (nc / ncat) al Android moderno: creado desde cero en Kotlin puro con Material Design 3 Expressive, sin servidores externos, sin anuncios y sin telemetría.

Tanto si necesitas enviar archivos binarios y ELF por TCP/UDP directo a placas embebidas, servidores Linux o tu laboratorio doméstico, como si buscas una consola interactiva de sockets en red local Wi-Fi, Netcat NG te permite alternar entre un modo simple de 2 pestañas y el conjunto completo Pro.

ENVÍO DIRECTO TCP/UDP Y BIN/ELF
• Transmite archivos locales (mediante Android Storage Access Framework), versiones fijadas de lanzamientos públicos de GitHub/Forgejo o enlaces HTTPS directamente por sockets TCP o UDP
• Medio cierre TCP estándar (shutdownOutput / -N), captura de respuestas del extremo remoto (UTF-8 y HEX), velocidad en vivo, progreso ondulado y verificación SHA-256 de extremo a extremo
• Descarga previa y fijación de versiones: verifica el resumen SHA-256 de la API de GitHub y Content-Length contra descargas incompletas al instalar o actualizar, con avisos discretos y vuelta atrás offline en un toque
• Los archivos descargados se tratan únicamente como flujos de bytes salientes y nunca se ejecutan, cargan dinámicamente ni instalan en Android

COMPATIBILIDAD CON OPENBSD nc Y ncat
• Compatible con opciones estándar de nc / netcat / ncat: TCP y UDP (-u), IPv4/IPv6 (-4 / -6), TLS puro del JDK (-c / --ssl y fijación de certificado SHA-256 -H), proxies SOCKS4/5 y HTTP CONNECT (-X / -x), escucha persistente (-l -k), medio cierre (-N / -q), tiempos de espera (-w), pausas (-i), dirección de origen (-s / -p) y comprobación de puerto único (-z)
• Pega comandos nc para rellenar la interfaz automáticamente o copia el comando CLI equivalente
• Por seguridad, las opciones de ejecución remota (-e, --exec, --sh-exec) y el escaneo de rangos de puertos están bloqueados de forma intencionada

FLUJOS RÁPIDOS Y RECEPTOR LAN (nc -l)
• Encadena tareas en varios pasos: Esperar puerto → Enviar archivo → Pausa → Enviar paquete
• Recibe flujos TCP directamente en cualquier archivo local SAF o levanta un servidor temporal TCP/UDP con código QR y difusión mDNS (_netcat-ng._tcp)
• Consola de sockets interactiva con vista UTF-8, HEX y combinada (UTF-8 + HEX), saltos de línea configurables (LF/CRLF/Ninguno), botones de macro y exportación de registros

DISEÑADO PARA REDES ANDROID REALES
• Enrutamiento forzado por Wi-Fi / Ethernet para que los datos móviles no intercepten direcciones privadas de red local
• Diagnóstico de red local en Android 17, servicio en primer plano para transferencias fiables y detección LAN sin pedir permisos de ubicación
• Gestor portátil de paquetes .ncng.json en texto plano: importa desde el portapapeles, una URL HTTPS (con actualización en un toque) o archivo, eligiendo qué elementos añadir

100 % CÓDIGO ABIERTO Y PRIVADO
• Licencia Apache-2.0: https://github.com/MewX/netcat-ng
• Sin cuentas, sin analíticas y sin sincronización en la nube: todo permanece en tu dispositivo
• Diseñado exclusivamente para redes y dispositivos de tu propiedad o con autorización explícita
```

---

### 1.7 Français (`fr-FR`)

- **Nom de l'application (27 / 30):**
  `Netcat NG: TCP & ELF Stream`
- **Brève description (75 / 80):**
  `Netcat open source : envoi TCP/UDP et BIN/ELF, écoute nc -l et console HEX.`
- **Description complète :**

```text
Netcat NG transpose l'esprit classique d'Unix Netcat (nc / ncat) sur Android moderne : développé intégralement en Kotlin pur avec Material Design 3 Expressive, sans serveur distant, sans publicité et sans aucune télémétrie.

Que vous souhaitiez envoyer rapidement des fichiers binaires et ELF en TCP/UDP brut vers des cartes embarquées, des serveurs Linux ou votre homelab, ou disposer d'une console socket interactive sur réseau local Wi-Fi, Netcat NG s'adapte grâce au mode simplifié à 2 onglets ou à la boîte à outils Pro complète.

ENVOI BRUT TCP/UDP ET BIN/ELF
• Transmettez des fichiers locaux (via Android Storage Access Framework), des versions épinglées de releases publiques GitHub/Forgejo ou des URL HTTPS directement sur socket TCP ou UDP
• Demi-fermeture TCP conforme (shutdownOutput / -N), capture de la réponse distante (UTF-8 et HEX), débit en direct, progression ondulée et vérification SHA-256 de bout en bout
• Téléchargement préalable et épinglage de version : contrôle du condensat SHA-256 de l'API GitHub et de Content-Length contre les téléchargements tronqués, alertes de mise à jour discrètes et retour arrière hors ligne en un geste
• Les fichiers téléchargés sont traités strictement comme des flux d'octets sortants et ne sont jamais exécutés, chargés dynamiquement ni installés sur Android

COMPATIBILITÉ OPENBSD nc ET ncat
• Prend en charge les options courantes de nc / netcat / ncat : TCP et UDP (-u), IPv4/IPv6 (-4 / -6), TLS natif JDK (-c / --ssl et épinglage de certificat SHA-256 -H), proxys SOCKS4/5 et HTTP CONNECT (-X / -x), écoute persistante (-l -k), demi-fermeture (-N / -q), délais d'expiration (-w), intervalles (-i), liaison source (-s / -p) et sonde de port unique (-z)
• Collez une commande nc standard pour préremplir l'interface ou copiez la commande CLI équivalente en temps réel
• Par mesure de sécurité, les options d'exécution distante (-e, --exec, --sh-exec) et le scan de plages de ports sont volontairement bloqués

FLUX ENCHAÎNÉS ET ÉCOUTE RÉSEAU LOCAL (nc -l)
• Enchaînez plusieurs étapes : Attendre le port → Envoyer un fichier → Pause → Envoyer un paquet
• Recevez des flux TCP bruts directement dans un fichier local SAF ou lancez un serveur TCP/UDP temporaire avec partage par QR code et découverte mDNS (_netcat-ng._tcp)
• Console socket interactive avec modes UTF-8, HEX et vue combinée (UTF-8 + HEX), fins de ligne configurables (LF/CRLF/Aucune), macros rapides et export des journaux

CONÇU POUR LES RÉSEAUX ANDROID RÉELS
• Routage forcé Wi-Fi / Ethernet afin que les données mobiles ne détournent jamais vos adresses locales privées
• Diagnostic réseau local Android 17, service de premier plan pour les transferts longs et découverte LAN sans aucune permission de localisation
• Gestionnaire de presets .ncng.json en texte brut : import par presse-papiers, URL HTTPS (actualisation en un clic) ou fichier, avec sélection libre avant import

100 % OPEN SOURCE ET RESPECTUEUX DE LA VIE PRIVÉE
• Licence Apache-2.0 : https://github.com/MewX/netcat-ng
• Aucun compte, aucune analyse, aucune synchronisation cloud : tout reste sur votre appareil
• Destiné uniquement aux réseaux et équipements que vous possédez ou êtes explicitement autorisé à administrer
```

---

### 1.8 Português do Brasil (`pt-BR`)

- **Nome do app (27 / 30):**
  `Netcat NG: TCP & ELF Stream`
- **Descrição curta (72 / 80):**
  `Netcat open source: envio TCP/UDP e BIN/ELF, escuta nc -l e console HEX.`
- **Descrição completa:**

```text
O Netcat NG traz o fluxo clássico do Unix Netcat (nc / ncat) para o Android moderno — desenvolvido do zero em Kotlin puro com Material Design 3 Expressive, sem servidores externos, sem anúncios e sem telemetria.

Seja para enviar arquivos binários e ELF via TCP/UDP bruto para placas embarcadas, servidores Linux e homelabs, ou para depurar sockets em rede local Wi-Fi, o Netcat NG alterna com facilidade entre um modo enxuto de 2 abas e o kit Pro completo.

TRANSMISSÃO BRUTA TCP/UDP E BIN/ELF
• Envie arquivos locais (via Android Storage Access Framework), versões fixadas de releases públicas do GitHub/Forgejo ou URLs HTTPS diretamente por sockets TCP ou UDP
• Half-close TCP padrão (shutdownOutput / -N), captura da resposta do destino (UTF-8 e HEX), taxa em tempo real, barra de progresso ondulada e verificação SHA-256 de ponta a ponta
• Download prévio com fixação de versão: valida o hash SHA-256 da API do GitHub e o Content-Length contra downloads truncados, com avisos discretos de atualização e retorno offline em um toque
• Arquivos baixados são tratados estritamente como fluxos opacos de bytes para saída em rede e nunca são executados, carregados dinamicamente ou instalados no Android

COMPATIBILIDADE COM OPENBSD nc E ncat
• Suporta flags padrão do nc / netcat / ncat: TCP e UDP (-u), IPv4/IPv6 (-4 / -6), TLS puro do JDK (-c / --ssl e fixação de certificado SHA-256 -H), proxies SOCKS4/5 e HTTP CONNECT (-X / -x), escuta persistente (-l -k), half-close (-N / -q), timeouts (-w), intervalos (-i), endereço de origem (-s / -p) e teste de porta única (-z)
• Cole comandos nc para preencher a interface automaticamente ou copie o comando CLI equivalente
• Por segurança, flags de execução remota (-e, --exec, --sh-exec) e varredores de faixas de portas são bloqueados intencionalmente

FLUXOS RÁPIDOS E ESCUTA LAN (nc -l)
• Encadeie etapas sequenciais: Aguardar porta → Enviar arquivo → Aguardar → Enviar pacote
• Receba fluxos TCP brutos diretamente em qualquer arquivo local SAF ou ative um servidor TCP/UDP temporário com QR Code e descoberta mDNS (_netcat-ng._tcp)
• Console interativo de sockets com modos UTF-8, HEX e visualização combinada (UTF-8 + HEX), quebras de linha configuráveis (LF/CRLF/Nenhuma), botões de macro e exportação de logs

FEITO PARA REDES ANDROID REAIS
• Roteamento forçado via Wi-Fi / Ethernet para que os dados móveis nunca desviem endereços privados da rede local
• Diagnóstico de rede local no Android 17, serviço em primeiro plano para transferências estáveis e descoberta LAN sem permissão de localização
• Gerenciador portátil de pacotes .ncng.json em texto puro: importe pela área de transferência, URL HTTPS (com atualização em um toque) ou arquivo, escolhendo exatamente o que importar

100% OPEN SOURCE E PRIVADO
• Licença Apache-2.0: https://github.com/MewX/netcat-ng
• Sem contas, sem analytics e sem nuvem — tudo permanece exclusivamente no seu dispositivo
• Destinado apenas a redes e dispositivos de sua propriedade ou com autorização explícita de acesso
```

---

### 1.9 Русский (`ru-RU`)

- **Название приложения (27 / 30):**
  `Netcat NG: TCP & ELF Stream`
- **Краткое описание (71 / 80):**
  `Открытый Netcat: передача TCP/UDP и BIN/ELF, режим nc -l и HEX-консоль.`
- **Полное описание:**

```text
Netcat NG переносит классический подход Unix Netcat (nc / ncat) на современный Android — приложение написано с нуля на чистом Kotlin с интерфейсом Material Design 3 Expressive, без внешних серверов, рекламы и телеметрии.

Нужно быстро передать бинарный или ELF-файл по чистому TCP/UDP на встраиваемую плату, Linux-сервер или домашний стенд, либо отладить сокеты в локальной сети Wi-Fi? Netcat NG позволяет свободно переключаться между лаконичным режимом отправки и полным набором инструментов Pro.

ПЕРЕДАЧА ПО TCP/UDP И ПОТОКОВАЯ ОТПРАВКА BIN/ELF
• Отправка локальных файлов (через Android Storage Access Framework), зафиксированных версий из публичных релизов GitHub/Forgejo или по HTTPS-ссылкам напрямую через TCP- и UDP-сокеты
• Корректное полузакрытие TCP (shutdownOutput / -N), приём ответа от удалённой стороны (UTF-8 и HEX), скорость в реальном времени, волновой индикатор прогресса и сквозная проверка SHA-256
• Предварительная загрузка и фиксация версий: сверка SHA-256 из GitHub API и контроль Content-Length от обрыва загрузки, ненавязчивые уведомления об обновлениях и офлайн-откат в одно касание
• Загруженные файлы хранятся и передаются исключительно как неисполняемый поток байтов для исходящих сокетов — они никогда не запускаются, не подгружаются и не устанавливаются на Android

СОВМЕСТИМОСТЬ С OPENBSD nc И ncat
• Поддержка стандартных флагов nc / netcat / ncat: TCP и UDP (-u), IPv4/IPv6 (-4 / -6), чистый JDK TLS (-c / --ssl и пиннинг сертификата по SHA-256 -H), прокси SOCKS4/5 и HTTP CONNECT (-X / -x), постоянное прослушивание (-l -k), полузакрытие (-N / -q), таймауты (-w), паузы (-i), привязка исходного адреса (-s / -p) и проверка одного порта (-z)
• Вставка команд nc для автозаполнения параметров и мгновенное копирование актуальной CLI-команды
• В целях безопасности флаги удалённого выполнения команд (-e, --exec, --sh-exec) и сканеры диапазонов портов намеренно заблокированы

БЫСТРЫЕ СЦЕНАРИИ И ПРОСЛУШИВАНИЕ LAN (nc -l)
• Последовательные цепочки действий: Ожидание порта → Отправка файла → Пауза → Отправка пакета
• Прямой приём входящего TCP-потока в выбранный локальный SAF-файл или временный TCP/UDP-сервер с QR-кодом и mDNS (_netcat-ng._tcp)
• Интерактивная сокет-консоль с режимами UTF-8, HEX и совмещённым отображением (текст + HEX), выбором переноса строк (LF/CRLF/Нет), кнопками макросов и экспортом логов

АДАПТИРОВАНО ДЛЯ РЕАЛЬНЫХ СЕТЕЙ ANDROID
• Принудительная маршрутизация через Wi-Fi / Ethernet, чтобы мобильная сеть не перехватывала локальные адреса
• Диагностика доступа к локальной сети в Android 17, фоновый сервис для надёжной передачи и поиск узлов в LAN без разрешений геолокации
• Переносимые текстовые наборы .ncng.json: импорт из буфера обмена, по HTTPS-ссылке (с обновлением в одно касание) или из файла с выборочным добавлением элементов

100% ОТКРЫТЫЙ КОД И ПРИВАТНОСТЬ
• Лицензия Apache-2.0: https://github.com/MewX/netcat-ng
• Без аккаунтов, аналитики и облачной синхронизации — все данные остаются на вашем устройстве
• Предназначено исключительно для сетей и устройств, которыми вы владеете или на доступ к которым имеете явное разрешение
```

---

## 2. Play Console Form Answers

- **Category:** Tools (standard category for Netcat/SSH/network diagnostics utilities)
- **Website:** `https://nc.mewx.org`
- **Privacy Policy URL:** `https://nc.mewx.org/privacy`
- **Source / Support URL:** `https://github.com/MewX/netcat-ng/issues`
- **Data Safety Declaration:**
  - Collects or shares any required user data types? **No**
  - All data (saved LAN IPs, transfer history, terminal logs, presets, cached blobs) stays strictly inside app-private Android storage.
- **Permissions Rationale (7 declared, zero sensitive Location / All-Files / Install-Packages permissions):**
  - `INTERNET`, `ACCESS_NETWORK_STATE`, `CHANGE_WIFI_MULTICAST_STATE`, `ACCESS_LOCAL_NETWORK`: User-initiated LAN TCP/UDP/TLS sockets, Wi-Fi LAN binding, and mDNS discovery (`_netcat-ng._tcp`).
  - `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_DATA_SYNC` + `POST_NOTIFICATIONS`: Keeps active TCP/UDP file streams and `nc -l` listeners alive reliably while screen is off with live progress and a Cancel action.
- **App Access / Review Notes (Copy-Paste into Play Console):**

```text
Netcat NG is an open-source (Apache-2.0, https://github.com/MewX/netcat-ng), serverless Android implementation of a modern Netcat (nc / ncat) utility for developers, embedded/IoT engineers, and LAN diagnostics.

Key security & compliance notes for reviewers:
1. No login or account is required; all features work immediately on a local Wi-Fi LAN.
2. Users may select local files via Android Storage Access Framework or enter their own public GitHub/Forgejo/HTTPS URLs (or import plain-text .ncng.json preset packs) to stream raw binary data (such as ARM/RISC-V embedded firmware or ELF/BIN test images) over a local TCP/UDP socket to an external target device.
3. Downloaded files are stored non-executably as opaque data streams and are NEVER executed, dynamically loaded (no DexClassLoader/System.load), or installed on Android.
4. Unsafe remote command execution flags (-e, --exec, --sh-exec, --lua-exec) and multi-port range scanners are explicitly blocked in NetcatCommandParser.
```

---

## 3. Store Graphics & Screenshots Mapping

| Asset | File | Dimensions / Spec |
| :--- | :--- | :--- |
| **App Icon** | `branding/play-store-icon-512.png` | `512 × 512` 32-bit RGBA PNG (full-bleed) |
| **Feature Graphic** | `branding/play-store-feature-1024x500.png` | `1024 × 500` 32-bit RGBA PNG |
| **Phone Screenshot 1 (Stream — Connected ELF Library)** | `branding/screenshots/play-store/01_play_stream_library.png` | `1080 × 1920` framed 9:16 RGBA PNG |
| **Phone Screenshot 2 (Live M3E Wavy Transfer)** | `branding/screenshots/play-store/02_play_transfer_wavy.png` | `1080 × 1920` framed 9:16 RGBA PNG |
| **Phone Screenshot 3 (Verified SHA-256 Completion)** | `branding/screenshots/play-store/03_play_transfer_verified.png` | `1080 × 1920` framed 9:16 RGBA PNG |
| **Phone Screenshot 4 (Dual UTF-8 & HEX Terminal)** | `branding/screenshots/play-store/04_play_terminal_dual.png` | `1080 × 1920` framed 9:16 RGBA PNG |
| **Phone Screenshot 5 (Dual-Stack IPv4/IPv6 Listen `nc -l`)** | `branding/screenshots/play-store/05_play_listen_ipv6.png` | `1080 × 1920` framed 9:16 RGBA PNG |
| **Phone Screenshot 6 (`.ncng.json` Preset Manager)** | `branding/screenshots/play-store/06_play_presets_manager.png` | `1080 × 1920` framed 9:16 RGBA PNG |
| **Phone Screenshot 7 (Zero-Location LAN Scanner & Ping)** | `branding/screenshots/play-store/07_play_hosts_scanner.png` | `1080 × 1920` framed 9:16 RGBA PNG |
| **Phone Screenshot 8 (Simple Sender / Pro Toolkit Onboarding)** | `branding/screenshots/play-store/08_play_onboarding_modes.png` | `1080 × 1920` framed 9:16 RGBA PNG |
