import type { TranslationDict } from './en';

export const zhTW: TranslationDict = {
  'brand.subtitle': 'TCP 與 ELF 串流傳輸',
  'nav.home': '首頁',
  'nav.features': '核心特色',
  'nav.screenshots': '介面預覽',
  'nav.presets': '預設包',
  'nav.privacy': '隱私權政策',
  'nav.github': 'GitHub',
  'nav.themeToggle': '切換淺色 / 深色主題',
  'nav.language': '語言',

  'hero.eyebrow': '開源免費 · Apache-2.0 · 零後端伺服器',
  'hero.title.line1': '現代 Netcat 與',
  'hero.title.accent': 'Raw TCP / ELF 串流傳輸',
  'hero.title.line2': 'Android 客戶端。',
  'hero.desc':
    '專為嵌入式開發板、Linux 實驗室與自製主機（PS5 / PS4）打造的區網 BIN/ELF 串流與 Netcat 客戶端 —— 支援多步驟 TCP/UDP 流程、nc -l 監聽與即時 UTF-8 / HEX 終端機，以純 Kotlin 與 Material Design 3 Expressive 打造。',
  'hero.cta.github': '前往 GitHub 下載',
  'hero.cta.play': 'Google Play 下載',
  'hero.cta.presets': '預設包說明與產生器',
  'hero.trust.local': '100% 本機運作',
  'hero.trust.noTelemetry': '零遙測與廣告',
  'hero.trust.sha': '即時 SHA-256 驗證',
  'hero.trust.android': '支援 Android 7.0 – 17',

  'features.eyebrow': '為工程師與開發者打造',
  'features.title': '將經典 Unix nc 的俐落體驗，帶入行動端區域網路工作流。',
  'features.subtitle':
    '預設提供精簡 2 分頁快速傳送模式，隨時可於設定中解鎖 4 分頁完整 Netcat 專業工具箱。',

  'feat.stream.title': 'Raw TCP 與 BIN/ELF 串流傳送',
  'feat.stream.body':
    '支援本機 SAF 檔案、鎖定版本的 GitHub/Forgejo Release 與 HTTPS 連結，128 KiB 緩衝串流、標準 shutdownOutput() 半關閉、對端回應擷取、即時 MB/s 與 SHA-256 驗證。',
  'feat.flows.title': '串聯式 Quick Flows 流程',
  'feat.flows.body':
    '將「等待連接埠 → 傳送檔案 → 延遲 → 傳送封包」編排成一鍵自動化任務，即時呈現步驟進度、累計位元組並可隨時中斷。',
  'feat.listen.title': '區網監聽器 (nc -l)',
  'feat.listen.body':
    '將區域網路 TCP 檔案串流直接寫入本機檔案，或啟動單次/持續多連線 (-k) TCP/UDP 伺服器，附可複製 nc 指令、QR Code 與 mDNS 廣播。',
  'feat.terminal.title': '即時 UTF-8 與 HEX 終端機',
  'feat.terminal.body':
    '雙向 TCP/UDP 與純 JDK TLS (-c) 終端機，支援 IPv4/IPv6、SOCKS4/5 與 HTTP 代理 (-X/-x)、UTF-8 / HEX 及文字+十六進位對照檢視、nc 指令貼上解析與巨集按鈕。',
  'feat.lan.title': '強制 Wi-Fi 區網路由',
  'feat.lan.body':
    '將私有 RFC1918 流量強制綁定至 Wi-Fi 或乙太網路介面，避免行動網路搶佔離線區網。支援 Android 17 ACCESS_LOCAL_NETWORK 診斷與免定位權限區網探索。',
  'feat.presets.title': '可攜式 .ncng.json 預設包',
  'feat.presets.body':
    '以純文字 JSON 匯入匯出主機端點、GitHub/HTTPS 來源、流程與終端機巨集，支援版本鎖定、離線回滾與嚴格 URL 及 Schema 驗證。',

  'feat.cliStrip.label': '相容 OpenBSD nc / ncat 協定與參數：',
  'feat.cliStrip.safe': '安全攔截 -e / --exec',

  'gallery.eyebrow': '實機介面預覽',
  'gallery.title': '鈷藍淺色與深邃鈷藍夜色的 Material Design 3 Expressive。',
  'gallery.subtitle':
    'Google Pixel 8 區網實機截圖，點擊任一縮圖檢視 1080 × 2400 原始高畫質圖片。',
  'shot.stream.title': 'Stream · 即時 ELF 與流程',
  'shot.stream.sub': 'M3E 波浪進度、Quick Flow 與版本鎖定 ELF（kstuff-ng、ShadowMount+）',
  'shot.dual.title': 'Socket 終端機 · Dual HEX',
  'shot.dual.sub': '即時 UTF-8 + 十六進位檢視與收發位元組統計',
  'shot.listen.title': '區網監聽 (nc -l · IPv6)',
  'shot.listen.sub': 'IPv4/IPv6 雙堆疊接收，支援 $ nc 指令複製、QR 碼與 mDNS',
  'shot.presets.title': '預設管理 (.ncng.json)',
  'shot.presets.sub': '支援剪貼簿、HTTPS 網址或檔案匯入，可勾選並一鍵重新整理',
  'shot.hosts.title': '區網主機與掃描器',
  'shot.hosts.sub': '即時 RTT 連線徽章與免定位權限掃描',
  'shot.settings.title': '模組化偏好設定',
  'shot.settings.sub': '精簡/專業模式切換、深邃鈷藍主題與 Wi-Fi 綁定',
  'gallery.close': '關閉',

  'editions.eyebrow': '透明的雙版本開源發行',
  'editions.title': '原生無伺服器架構，同一套純 Kotlin 程式碼提供兩種清晰版本。',
  'editions.subtitle':
    '所有取得或選取的檔案僅作為外送 TCP 套接字的不透明位元組串流，絕不會在 Android 裝置上執行、載入或安裝。',

  'editions.play.badge': 'Google Play 版',
  'editions.play.title': '純淨中立的網路工具',
  'editions.play.desc':
    '開箱純淨的原始 TCP/UDP 與二進位串流工具，嚴格符合 Google Play 政策與合規門檻（< 6 MiB R8 AAB）。',
  'editions.play.b1': '自由搭配本機 SAF 檔案、公開 GitHub/Forgejo 連結或 .ncng.json 預設包',
  'editions.play.b2': '零內建二進位檔、零定位權限、零所有檔案存取權限',
  'editions.play.b3': '自動化 CI 持續稽核權限白名單與版本隔離',

  'editions.foss.badge': 'GitHub Releases (FOSS)',
  'editions.foss.title': '開源社群完整版',
  'editions.foss.desc':
    '相同核心引擎與套件名稱（org.mewx.nc），於 GitHub Releases 附帶可驗證 SHA-256 雜湊發布。',
  'editions.foss.b1': '完整包含 Google Play 版全部功能與 9 種社群語言',
  'editions.foss.b2': '內建選用 PS5 / PS4 與社群 ELF 預設包（kstuff-ng、ShadowMount+、ftpsrv 等），支援 Pick Repos… 按需勾選或 Load All',
  'editions.foss.b3':
    '100% 可稽核的 Apache-2.0 開源程式碼，自動化測試覆蓋率逾 75%',

  'editions.foss.latest': '最新版本',
  'editions.foss.downloadApk': '下載 APK',
  'editions.foss.allReleases': '發佈說明',

  'presets.eyebrow': 'Schema v1 · 可攜式設定檔',
  'presets.title': '預設包 (.ncng.json) 說明指南與線上產生器',
  'presets.subtitle':
    '直接在瀏覽器本機建立、驗證並匯出 Netcat NG 純文字 JSON 預設包 —— 零伺服器上傳、不含二進位檔。',
  'presets.notice':
    '不含任何二進位檔：.ncng.json 僅包含純文字中繼資料與 HTTPS/儲存庫連結，匯入前可用文字編輯器逐行檢視。',
  'presets.howto.title': '如何在 Netcat NG 中匯入與匯出',
  'presets.howto.s1': '初次引導頁：點擊「匯入預設包 (.ncng.json)」。',
  'presets.howto.s2': 'Stream 畫面：點擊「+ 新增」→「匯入預設包 (.ncng.json)」。',
  'presets.howto.s3': 'Hosts → Presets：點擊「匯入」載入設定，或點擊「匯出」分享目前配置。',
  'presets.downloadDemo': '下載中立範例預設包 (.ncng.json)',

  'presets.catalog.title': '開箱即用預設目錄',
  'presets.catalog.subtitle': '一鍵複製可重新整理的 HTTPS 連結、複製完整 JSON、下載 .ncng.json，或載入下方建構器自行刪減儲存庫 —— Google Play 版與 GitHub FOSS 版皆可直接匯入。',
  'presets.catalog.importHint': '快速提示：點擊「複製連結」（支援後續一鍵更新）或「複製 JSON」→ 開啟 Netcat NG → 主機 → 預設 → 匯入，於「HTTPS 網址」或「貼上 JSON」貼上即可，匯入前可自由勾選個別項目。',
  'presets.catalog.copyUrl': '複製連結',
  'presets.catalog.urlCopied': '連結已複製！',
  'presets.catalog.copyJson': '複製 JSON',
  'presets.catalog.download': '下載',
  'presets.catalog.customize': '載入建構器自訂',
  'presets.catalog.loaded': '已載入！',
  'presets.catalog.badgePs5': 'PS5 · 社群預設目錄',
  'presets.catalog.badgePs4': 'PS4 · 社群預設目錄',
  'presets.catalog.badgeEmbedded': '嵌入式 · 中性範例',
  'builder.flows': '快捷流程 (Flows)',

  'builder.title': '互動式產生器與即時 Schema 驗證器',
  'builder.subtitle':
    '使用左側表單快速建立預設包，或直接將 .ncng.json 貼入右側編輯器即時依據 Schema v1 驗證。',
  'builder.packName': '預設包名稱',
  'builder.packDesc': '描述說明',
  'builder.endpoints': '目標端點 (Endpoints)',
  'builder.addEndpoint': '+ 新增端點',
  'builder.epName': '名稱',
  'builder.epHost': '主機 / IP',
  'builder.epPort': '連接埠',
  'builder.sources': '遠端二進位來源 (Remote Sources)',
  'builder.addSource': '+ 新增來源',
  'builder.srcName': '顯示名稱',
  'builder.srcKind': '類型',
  'builder.srcRepoOrUrl': 'GitHub 儲存庫 (owner/repo) 或 HTTPS 連結',
  'builder.srcPattern': '檔案比對樣式 (例：*.elf)',
  'builder.macros': '終端機巨集 (Macros)',
  'builder.addMacro': '+ 新增巨集',
  'builder.macroLabel': '按鈕名稱',
  'builder.macroPayload': '傳送內容',
  'builder.jsonTitle': '即時 .ncng.json 預覽與驗證',
  'builder.loadDemo': '載入實驗室範例',
  'builder.format': '格式化 JSON',
  'builder.copy': '複製 JSON',
  'builder.copied': '已複製！',
  'builder.download': '下載 .ncng.json',
  'builder.remove': '移除',
  'builder.validOk': '驗證通過：有效的 Netcat NG 預設包 (schemaVersion: 1)',
  'builder.validErr': '發現以下 Schema 驗證錯誤：',

  'schema.title': 'Schema v1 欄位規格',
  'schema.th.field': '欄位',
  'schema.th.type': '型別',
  'schema.th.notes': '限制與行為說明',
  'schema.f.version': '必須為整數 1。',
  'schema.f.packName': '必填，不可為空白的顯示名稱。',
  'schema.f.enableModules': '選用模組提示："stream"、"listen"、"terminal"。',
  'schema.f.endpoints': '區網目標陣列（host、port 1..65535、bindToWifiLan、halfCloseOnEof、readReplyTimeoutMs、waitForPortTimeoutSec）。',
  'schema.f.remoteSources': 'GITHUB_RELEASE 或 HTTPS_URL 來源陣列，支援 assetPattern 與 pinnedTag；拒絕明文 http:// 與 file://。',
  'schema.f.flows': '多步驟自動化流程陣列，支援 WAIT_FOR_PORT、SEND_SOURCE、DELAY_MS 與 SEND_PACKET (TCP/UDP)。',
  'schema.f.macros': '終端機快捷指令陣列，支援 format (UTF8 | HEX) 與 lineEnding (NONE | LF | CRLF)。',

  'privacy.eyebrow': '生效日期：2026年12月 · Apache-2.0',
  'privacy.title': '隱私權政策',
  'privacy.subtitle':
    'Netcat NG 從架構設計起即堅持 100% 無伺服器與本機優先。我們不營運任何後端伺服器、不蒐集個人資料，也不內嵌統計或廣告 SDK。',
  'privacy.summary.title': 'Google Play 資料安全摘要',
  'privacy.summary.noCollect': '不蒐集任何使用者資料。',
  'privacy.summary.noShare': '不與任何第三方分享資料。',
  'privacy.summary.noTrack': '無廣告 SDK、無當機遙測、無需註冊帳號。',
  'privacy.summary.openSource': '100% Apache-2.0 開源程式碼，可於 GitHub 公開稽核。',

  'privacy.s1.title': '1. 零資料蒐集與零後端伺服器',
  'privacy.s1.body':
    'Netcat NG 完全於你的 Android 裝置本機執行。開發者（MewX）未針對本應用程式營運任何遠端伺服器、遙測端點、雲端同步或追蹤資料庫。你儲存的 IP、檔案、紀錄、終端機日誌與設定不會離開裝置，除非你主動發起網路傳輸或手動匯出檔案。',

  'privacy.s2.title': '2. 僅由使用者主動發起的網路連線',
  'privacy.s2.body':
    '本應用程式僅於你明確設定並觸發時建立網路連線：(a) 連線至你輸入之區網 IP/主機名稱的 TCP/UDP 套接字；(b) 向你手動新增之公開 GitHub/Forgejo API 或 HTTPS 連結發起直接請求。連線第三方主機時受其各自隱私權政策規範。',

  'privacy.s3.title': '3. 非執行本機儲存與資料清除',
  'privacy.s3.body':
    '端點、傳輸歷史、巨集與選用的固定快取檔皆儲存於應用程式私有空間（Room SQLite 與 DataStore）。遠端二進位檔案僅作為外送 TCP 串流使用，絕不在 Android 上執行、載入或安裝。隨時可於應用內刪除或透過「Android 設定 → 應用程式 → Netcat NG → 清除儲存空間」徹底移除。',

  'privacy.s4.title': '4. Android 權限說明',
  'privacy.s4.intro':
    'Netcat NG 僅申請區網 Netcat 客戶端所需之最小網路與前景傳輸權限，明確不要求定位、所有檔案存取或套件安裝權限：',
  'privacy.perm.th.name': '權限名稱',
  'privacy.perm.th.purpose': '使用目的',
  'privacy.perm.internet': '建立使用者發起的 TCP/UDP 套接字連線與選用 HTTPS/GitHub 下載。',
  'privacy.perm.netState': '偵測可用的 Wi-Fi / 乙太網路介面並穩定綁定 RFC1918 區網流量。',
  'privacy.perm.multicast': '免定位權限透過 mDNS 探索與廣播區網內的 _netcat-ng._tcp 裝置。',
  'privacy.perm.localNet': 'Android 17+ 存取區域網路私有裝置套接字所需的系統授權。',
  'privacy.perm.fgService': '在螢幕關閉時穩定維持大型 TCP 串流傳輸與監聽服務。',
  'privacy.perm.notif': '於前景傳輸期間顯示即時進度通知與一鍵取消按鈕。',

  'privacy.s5.title': '5. 合法授權使用與聯絡方式',
  'privacy.s5.body':
    'Netcat NG 為通用網路工具，僅供使用於你本人擁有或取得明確授權之網路與裝置。如有隱私、資安或開源相關問題，請至 GitHub（github.com/MewX/netcat-ng）提交 Issue。',

  'footer.tagline': '開源現代 Android Netcat 與 Raw TCP/ELF 串流客戶端（org.mewx.nc）。',
  'footer.license': '依據 Apache License 2.0 授權 · 部署於 Cloudflare Pages · 第三方商標（如 PS4/PS5）歸各自所有者所有。',
};
