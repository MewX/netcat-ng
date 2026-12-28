import type { TranslationDict } from './en';

export const ja: TranslationDict = {
  'brand.subtitle': 'TCP & ELF ストリーム',
  'nav.home': 'ホーム',
  'nav.features': '機能',
  'nav.screenshots': 'スクリーンショット',
  'nav.presets': 'プリセット',
  'nav.privacy': 'プライバシー',
  'nav.github': 'GitHub',
  'nav.themeToggle': 'ライト / ダークテーマ切替',
  'nav.language': '言語',

  'hero.eyebrow': 'オープンソース · Apache-2.0 · サーバーレス',
  'hero.title.line1': 'モダン Netcat &',
  'hero.title.accent': 'Raw TCP / ELF ストリーミング',
  'hero.title.line2': 'Android 向けクライアント。',
  'hero.desc':
    '組み込みボード・ホームラボ・自作ソフト対応コンソール（PS5 / PS4）へ BIN/ELF ファイルを送信。マルチステップ TCP/UDP フロー、nc -l 受信、UTF-8 / HEX ソケット端末を純粋な Kotlin と Material Design 3 Expressive で構築。',
  'hero.cta.github': 'GitHub からダウンロード',
  'hero.cta.play': 'Google Play で入手',
  'hero.cta.presets': 'プリセットガイド',
  'hero.trust.local': '100% ローカル処理',
  'hero.trust.noTelemetry': '解析・広告ゼロ',
  'hero.trust.sha': 'リアルタイム SHA-256 検証',
  'hero.trust.android': 'Android 7.0 – 17 対応',

  'features.eyebrow': 'エンジニア・開発者のために設計',
  'features.title': 'Unix nc のシンプルさを、モバイル LAN ワークフローへ。',
  'features.subtitle':
    'すっきりした 2 タブのクイック送信モードから始め、必要に応じて設定から 4 タブのフル Netcat ツールキット（Pro）へ切り替え可能。',

  'feat.stream.title': 'Raw TCP & BIN/ELF ストリーミング',
  'feat.stream.body':
    'SAF ローカルファイル、バージョン固定した GitHub/Forgejo リリース、HTTPS URL から 128 KiB バッファ送信。shutdownOutput() ハーフクローズ、応答取得、転送速度、SHA-256 検証に対応。',
  'feat.flows.title': '連結クイックフロー',
  'feat.flows.body':
    'ポート待機 → ファイル送信 → 待機 → パケット送信を連続自動化。ステップ進捗・合計バイト数・即時キャンセルに対応。',
  'feat.listen.title': 'LAN リスナー (nc -l)',
  'feat.listen.body':
    '受信 TCP ストリームを SAF ファイルへ直接保存。単発・常駐マルチ接続 (-k) TCP/UDP サーバー、コピー可能な nc コマンド、QR・mDNS 共有に対応。',
  'feat.terminal.title': '対話型 UTF-8 & HEX 端末',
  'feat.terminal.body':
    'IPv4/IPv6・純 JDK TLS (-c)・SOCKS4/5 & HTTP プロキシ (-X/-x) 対応の双方向 TCP/UDP 端末。UTF-8/HEX/デュアル表示、nc コマンド貼付解析、マクロ対応。',
  'feat.lan.title': 'Wi-Fi LAN 強制ルーティング',
  'feat.lan.body':
    'RFC1918 プライベート通信を Wi-Fi / イーサネットへ固定し、モバイル回線による誤ルーティングを防止。Android 17 ACCESS_LOCAL_NETWORK 診断と位置情報不要の LAN 探索に対応。',
  'feat.presets.title': 'ポータブル .ncng.json プリセット',
  'feat.presets.body':
    'エンドポイント、GitHub/HTTPS ソース、フロー、マクロを平文 JSON でインポート・エクスポート。バージョン固定、ロールバック、厳格なスキーマ検証に対応。',

  'feat.cliStrip.label': 'OpenBSD nc / ncat 互換プロトコル：',
  'feat.cliStrip.safe': '-e / --exec を安全ブロック',

  'gallery.eyebrow': '実機プレビュー',
  'gallery.title': 'コバルトライト & ディープコバルトナイトの Material Design 3 Expressive。',
  'gallery.subtitle':
    'Google Pixel 8 の Wi-Fi LAN 実測キャプチャ。画像をクリックすると高解像度で表示します。',
  'shot.stream.title': 'Stream · ライブ ELF 転送',
  'shot.stream.sub': '波型プログレス、Quick Flow、固定 GitHub ELF（kstuff-ng・ShadowMount+）',
  'shot.dual.title': 'ソケット端末 · Dual HEX',
  'shot.dual.sub': 'UTF-8 + HEX ダンプと TX/RX カウンター',
  'shot.listen.title': 'LAN リスナー (nc -l · IPv6)',
  'shot.listen.sub': 'IPv4/IPv6 デュアルスタック受信・$ nc コピー・QR・mDNS 対応',
  'shot.presets.title': 'プリセット管理 (.ncng.json)',
  'shot.presets.sub': 'クリップボード・HTTPS URL・ファイルから選択インポート＆更新',
  'shot.hosts.title': 'LAN ホスト & スキャナー',
  'shot.hosts.sub': 'RTT 到達確認バッジと位置情報不要の LAN スキャン',
  'shot.settings.title': 'モジュラー設定',
  'shot.settings.sub': 'Simple/Pro 切替、ディープコバルトテーマ、Wi-Fi 固定',
  'gallery.close': '閉じる',

  'editions.eyebrow': '透明性の高いオープンソース配布',
  'editions.title': '完全サーバーレス設計。同一コードベースから 2 つのクリーンなビルド。',
  'editions.subtitle':
    '取得したファイルは送信用の不透明なバイト列としてのみ扱われ、Android 端末上で実行・インストールされることは一切ありません。',

  'editions.play.badge': 'Google Play 版',
  'editions.play.title': '中立でクリーンなユーティリティ',
  'editions.play.desc':
    'Google Play ポリシー準拠のクリーンな TCP/UDP・バイナリ転送ツール（< 6 MiB R8 AAB）。',
  'editions.play.b1': '自分のローカル SAF ファイル、公開 GitHub/Forgejo URL、.ncng.json を自由に利用',
  'editions.play.b2': 'バイナリ同梱ゼロ、位置情報権限ゼロ、全ファイルアクセス権限ゼロ',
  'editions.play.b3': 'CI による権限ホワイトリストおよびフレーバー分離の自動検証',

  'editions.foss.badge': 'GitHub Releases (FOSS)',
  'editions.foss.title': 'コミュニティ オープンソース版',
  'editions.foss.desc':
    '同一のコアエンジン・パッケージ ID（org.mewx.nc）で、SHA-256 チェックサム付きで GitHub Releases にて配布。',
  'editions.foss.b1': 'Google Play 版の全機能と 9 言語ローカライズを完全収録',
  'editions.foss.b2': 'PS5 / PS4 やコミュニティ ELF プリセット（kstuff-ng、ShadowMount+、ftpsrv 等）を Pick Repos… / Load All で選択導入',
  'editions.foss.b3':
    '監査可能な Apache-2.0 オープンソース、自動テストカバレッジ 75% 以上',

  'editions.foss.latest': '最新',
  'editions.foss.downloadApk': 'APK をダウンロード',
  'editions.foss.allReleases': 'リリースノート',

  'presets.eyebrow': 'スキーマ v1 · ポータブル設定',
  'presets.title': 'プリセットパック (.ncng.json) ガイド & ビルダー',
  'presets.subtitle':
    'Netcat NG 用の平文 JSON パックをブラウザ上で作成・検証・ダウンロード。サーバー送信ゼロ、バイナリ同梱ゼロ。',
  'presets.notice':
    'バイナリ非同梱：.ncng.json には平文メタデータと HTTPS / リポジトリ URL のみが含まれます。インポート前に内容を自由に確認できます。',
  'presets.howto.title': 'Netcat NG でのインポート / エクスポート手順',
  'presets.howto.s1': '初回オンボーディング画面で「プリセットパック (.ncng.json) をインポート」をタップ。',
  'presets.howto.s2': 'Stream 画面で「+ 追加」→「プリセットパック (.ncng.json) をインポート」をタップ。',
  'presets.howto.s3': 'Hosts → Presets から「インポート」または現在の設定を「エクスポート」。',
  'presets.downloadDemo': '中立デモパックをダウンロード (.ncng.json)',

  'presets.catalog.title': 'すぐ使えるプリセットカタログ',
  'presets.catalog.subtitle': '更新可能な HTTPS URL のコピー、JSON のコピー、.ncng.json のダウンロード、ビルダーでのカスタマイズに対応。Google Play 版・GitHub FOSS 版のどちらでもそのままインポートできます。',
  'presets.catalog.importHint': 'ヒント：「URL をコピー」または「JSON をコピー」→ Netcat NG → ホスト → プリセット → インポートを開き、HTTPS URL または JSON を貼り付けタブに貼り付けます。インポート前に必要なリポジトリだけ選択できます。',
  'presets.catalog.copyUrl': 'URL をコピー',
  'presets.catalog.urlCopied': 'URL をコピー済！',
  'presets.catalog.copyJson': 'JSON をコピー',
  'presets.catalog.download': 'ダウンロード',
  'presets.catalog.customize': 'ビルダーで編集',
  'presets.catalog.loaded': '読み込み完了！',
  'presets.catalog.badgePs5': 'PS5 · コミュニティ',
  'presets.catalog.badgePs4': 'PS4 · コミュニティ',
  'presets.catalog.badgeEmbedded': '組み込み · デモ',
  'builder.flows': 'クイックフロー',

  'builder.title': '対話型ビルダー & スキーマ検証ツール',
  'builder.subtitle':
    'フォームからパックを作成するか、右側の JSON エディタに既存の .ncng.json を貼り付けて Schema v1 をリアルタイム検証できます。',
  'builder.packName': 'パック名',
  'builder.packDesc': '説明',
  'builder.endpoints': 'エンドポイント',
  'builder.addEndpoint': '+ エンドポイント追加',
  'builder.epName': '名前',
  'builder.epHost': 'ホスト / IP',
  'builder.epPort': 'ポート',
  'builder.sources': 'リモートバイナリソース',
  'builder.addSource': '+ ソース追加',
  'builder.srcName': '表示名',
  'builder.srcKind': '種別',
  'builder.srcRepoOrUrl': 'GitHub リポジトリ (owner/repo) または HTTPS URL',
  'builder.srcPattern': 'アセットパターン (例: *.elf)',
  'builder.macros': '端末マクロ',
  'builder.addMacro': '+ マクロ追加',
  'builder.macroLabel': 'チップ名',
  'builder.macroPayload': '送信内容',
  'builder.jsonTitle': 'リアルタイム .ncng.json プレビュー & 検証',
  'builder.loadDemo': 'ラボ用デモを読込',
  'builder.format': 'JSON 整形',
  'builder.copy': 'JSON をコピー',
  'builder.copied': 'コピーしました！',
  'builder.download': '.ncng.json をダウンロード',
  'builder.remove': '削除',
  'builder.validOk': '有効な Netcat NG プリセットパックです (schemaVersion: 1)',
  'builder.validErr': 'スキーマ検証エラーがあります：',

  'schema.title': 'Schema v1 リファレンス',
  'schema.th.field': 'フィールド',
  'schema.th.type': '型',
  'schema.th.notes': '制約と動作',
  'schema.f.version': '整数 1 である必要があります。',
  'schema.f.packName': '必須。空文字不可の表示名。',
  'schema.f.enableModules': '任意のモジュール指定："stream"、"listen"、"terminal"。',
  'schema.f.endpoints': 'LAN ターゲット配列（host、port 1..65535、bindToWifiLan、halfCloseOnEof、readReplyTimeoutMs、waitForPortTimeoutSec）。',
  'schema.f.remoteSources': 'GITHUB_RELEASE または HTTPS_URL ソース配列（任意の assetPattern / pinnedTag）。平文 http:// や file:// は拒否されます。',
  'schema.f.flows': 'WAIT_FOR_PORT・SEND_SOURCE・DELAY_MS・SEND_PACKET (TCP/UDP) を連結する自動化フロー配列。',
  'schema.f.macros': 'format (UTF8 | HEX) と lineEnding (NONE | LF | CRLF) を持つ端末クイック送信マクロ配列。',

  'privacy.eyebrow': '発効日：2026年12月 · Apache-2.0',
  'privacy.title': 'プライバシーポリシー',
  'privacy.subtitle':
    'Netcat NG は 100% サーバーレス・ローカル完結で設計されています。バックエンドサーバー、個人データ収集、解析 SDK は一切使用しません。',
  'privacy.summary.title': 'Google Play データセーフティ概要',
  'privacy.summary.noCollect': 'ユーザーデータは一切収集しません。',
  'privacy.summary.noShare': '第三者へのデータ共有は一切行いません。',
  'privacy.summary.noTrack': '広告 SDK・クラッシュ解析・アカウント登録なし。',
  'privacy.summary.openSource': 'Apache-2.0 準拠の完全オープンソース（GitHub で監査可能）。',

  'privacy.s1.title': '1. データ収集ゼロ & バックエンドサーバーゼロ',
  'privacy.s1.body':
    'Netcat NG はすべて Android 端末内で完結して動作します。開発者（MewX）は本アプリ用のサーバー、テレメトリ、クラウド同期、追跡データベースを一切運用していません。保存した IP、ファイル、履歴、ログ、設定が外部へ送信されることはありません。',

  'privacy.s2.title': '2. ユーザー操作による直接ネットワーク通信',
  'privacy.s2.body':
    '本アプリが通信を行うのは、ユーザーが明示的に設定・実行した場合のみです。(a) ユーザーが入力した LAN アドレスへの TCP/UDP 通信、(b) ユーザーが追加した公開 GitHub/Forgejo API または HTTPS URL への直接通信。外部ホストへの通信は各サービスのプライバシーポリシーに従います。',

  'privacy.s3.title': '3. 非実行ローカル保存とデータ削除',
  'privacy.s3.body':
    'エンドポイント、履歴、マクロ、固定キャッシュファイルはアプリ専用領域（Room SQLite / DataStore）にローカル保存されます。取得ファイルは送信用バイトストリームとしてのみ扱われ、端末上で実行・インストールされません。アプリ内削除または Android 設定の「ストレージを消去」でいつでも完全削除できます。',

  'privacy.s4.title': '4. Android 権限の説明',
  'privacy.s4.intro':
    'Netcat NG は LAN 通信とフォアグラウンド転送に必要な最小限の権限のみを要求し、位置情報・全ファイルアクセス・アプリインストール権限は一切要求しません：',
  'privacy.perm.th.name': '権限',
  'privacy.perm.th.purpose': '利用目的',
  'privacy.perm.internet': 'ユーザー操作による TCP/UDP ソケット通信および任意の HTTPS/GitHub 取得のため。',
  'privacy.perm.netState': '有効な Wi-Fi / イーサネット LAN インターフェースを検出し RFC1918 通信を固定するため。',
  'privacy.perm.multicast': '位置情報権限なしで LAN 上の _netcat-ng._tcp デバイスを mDNS 検出・通知するため。',
  'privacy.perm.localNet': 'Android 17+ でローカル LAN デバイスと通信するためのシステム許可確認のため。',
  'privacy.perm.fgService': '画面消灯中も長時間の TCP 転送や受信リスナーを安定維持するため。',
  'privacy.perm.notif': 'フォアグラウンド転送中の進捗表示とワンタップ中断ボタンを表示するため。',

  'privacy.s5.title': '5. 正当な利用とお問い合わせ',
  'privacy.s5.body':
    'Netcat NG はご自身が所有または明示的な許可を得たネットワーク・機器での利用を目的とした汎用ネットワークツールです。プライバシーやセキュリティに関するお問い合わせは GitHub（github.com/MewX/netcat-ng）の Issue よりご連絡ください。',

  'footer.tagline': 'Android 向けオープンソース モダン Netcat & Raw TCP/ELF ストリーミング（org.mewx.nc）。',
  'footer.license': 'Apache License 2.0 ライセンス · Cloudflare Pages で配信 · 各商標（PS4/PS5 等）はそれぞれの権利者に帰属します。',
};
