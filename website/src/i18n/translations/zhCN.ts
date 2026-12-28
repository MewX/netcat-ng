import type { TranslationDict } from './en';

export const zhCN: TranslationDict = {
  'brand.subtitle': 'TCP 与 ELF 流式传输',
  'nav.home': '首页',
  'nav.features': '核心特性',
  'nav.screenshots': '界面预览',
  'nav.presets': '预设包',
  'nav.privacy': '隐私政策',
  'nav.github': 'GitHub',
  'nav.themeToggle': '切换浅色 / 深色主题',
  'nav.language': '语言',

  'hero.eyebrow': '开源免费 · Apache-2.0 · 零后端服务器',
  'hero.title.line1': '现代 Netcat 与',
  'hero.title.accent': 'Raw TCP / ELF 流式传输',
  'hero.title.line2': 'Android 客户端。',
  'hero.desc':
    '面向嵌入式开发板、Linux 家庭实验室与自制主机（PS5 / PS4）的局域网 BIN/ELF 传输与 Netcat 客户端 —— 支持多步 TCP/UDP 流水线、nc -l 监听与实时 UTF-8 / HEX 终端，采用纯 Kotlin 与 Material Design 3 Expressive 打造。',
  'hero.cta.github': '前往 GitHub 下载',
  'hero.cta.play': 'Google Play 下载',
  'hero.cta.presets': '预设包文档与生成器',
  'hero.trust.local': '100% 本地运行',
  'hero.trust.noTelemetry': '零遥测与广告',
  'hero.trust.sha': '实时 SHA-256 校验',
  'hero.trust.android': '支持 Android 7.0 – 17',

  'features.eyebrow': '为工程师与极客打造',
  'features.title': '把经典 Unix nc 的优雅体验，带到移动端局域网工作流。',
  'features.subtitle':
    '默认提供极简 2 标签快速发送模式，随时可在设置中一键解锁 4 标签完整 Netcat 专业工具箱。',

  'feat.stream.title': 'Raw TCP 与 BIN/ELF 流式发送',
  'feat.stream.body':
    '支持本地 SAF 文件、版本锁定的 GitHub/Forgejo Release 与 HTTPS 链接，128 KiB 缓冲发送、标准 shutdownOutput() 半关闭、对端回包捕获、实时 MB/s 速率与 SHA-256 校验。',
  'feat.flows.title': '串联式 Quick Flows 流水线',
  'feat.flows.body':
    '将“等待端口 → 发送文件 → 延时 → 发送数据包”编排为一键任务，实时显示步骤进度、累计字节并支持随时中断。',
  'feat.listen.title': '局域网监听器 (nc -l)',
  'feat.listen.body':
    '将局域网 TCP 文件流直接写入任意本地文件，或开启单次/持久多连接 (-k) TCP/UDP 服务，支持一键复制 nc 命令、二维码与 mDNS 广播。',
  'feat.terminal.title': '实时 UTF-8 与 HEX 终端',
  'feat.terminal.body':
    '双向 TCP/UDP 与纯 JDK TLS (-c) 终端，支持 IPv4/IPv6、SOCKS4/5 与 HTTP 代理 (-X/-x)、UTF-8 / HEX 及文本+十六进制对照视图、nc 命令粘贴解析与宏按钮。',
  'feat.lan.title': '强制 Wi-Fi 局域网路由',
  'feat.lan.body':
    '将私有 RFC1918 流量强制绑定到 Wi-Fi 或以太网接口，避免移动数据劫持离线局域网设备。内置 Android 17 ACCESS_LOCAL_NETWORK 诊断与零定位权限局域网扫描。',
  'feat.presets.title': '便携 .ncng.json 预设包',
  'feat.presets.body':
    '用纯文本 JSON 导入导出主机端点、GitHub/HTTPS 源、流水线与终端宏，支持版本锁定、离线回滚以及严格的 URL 与 Schema 校验。',

  'feat.cliStrip.label': '兼容 OpenBSD nc / ncat 协议与参数：',
  'feat.cliStrip.safe': '安全拦截 -e / --exec',

  'gallery.eyebrow': '真机界面预览',
  'gallery.title': '钴蓝浅色与深邃钴蓝夜色下的 Material Design 3 Expressive。',
  'gallery.subtitle':
    'Google Pixel 8 局域网实机截屏，点击任意预览图查看 1080 × 2400 高清原图。',
  'shot.stream.title': 'Stream · 实时 ELF 与流水线',
  'shot.stream.sub': 'M3E 波浪进度、Quick Flow 与版本锁定 ELF（kstuff-ng、ShadowMount+）',
  'shot.dual.title': 'Socket 终端 · Dual HEX',
  'shot.dual.sub': '实时 UTF-8 + 十六进制转储与收发字节统计',
  'shot.listen.title': '局域网监听 (nc -l · IPv6)',
  'shot.listen.sub': 'IPv4/IPv6 双栈接收，$ nc 命令复制、二维码与 mDNS 广播',
  'shot.presets.title': '预设管理 (.ncng.json)',
  'shot.presets.sub': '支持剪贴板、HTTPS 链接或文件导入，可勾选与一键刷新',
  'shot.hosts.title': '局域网主机与扫描器',
  'shot.hosts.sub': '实时 RTT 连通状态与免定位权限扫描',
  'shot.settings.title': '模块化偏好设置',
  'shot.settings.sub': '极简/专业模式切换、深邃钴蓝主题与 Wi-Fi 绑定',
  'gallery.close': '关闭',

  'editions.eyebrow': '透明的双渠道开源发行',
  'editions.title': '原生无服务器架构，同一套纯 Kotlin 代码提供两个清晰渠道。',
  'editions.subtitle':
    '所有下载或选择的文件仅作为外发 TCP 套接字的不透明字节流处理，绝不会在 Android 设备上执行、加载或安装。',

  'editions.play.badge': 'Google Play 版',
  'editions.play.title': '纯净中立的网络工具',
  'editions.play.desc':
    '开箱纯净的原始 TCP/UDP 与二进制流工具，严格遵守 Google Play 政策与合规门禁（< 6 MiB R8 AAB）。',
  'editions.play.b1': '自由使用本地 SAF 文件、公开 GitHub/Forgejo 链接或 .ncng.json 预设包',
  'editions.play.b2': '零内置二进制文件、零定位权限、零全盘文件访问权限',
  'editions.play.b3': '自动化 CI 持续审计权限白名单与渠道隔离',

  'editions.foss.badge': 'GitHub Releases (FOSS)',
  'editions.foss.title': '开源社区完整版',
  'editions.foss.desc':
    '相同核心引擎与包名（org.mewx.nc），在 GitHub Releases 附带可验证 SHA-256 校验值发布。',
  'editions.foss.b1': '完整包含 Google Play 版全部功能与 9 种社区语言',
  'editions.foss.b2': '内置可选 PS5 / PS4 与社区 ELF 预设包（kstuff-ng、ShadowMount+、ftpsrv 等），支持 Pick Repos… 按需勾选或 Load All',
  'editions.foss.b3':
    '100% 可审计的 Apache-2.0 开源代码，自动化测试覆盖率超 75%',

  'editions.foss.latest': '最新版本',
  'editions.foss.downloadApk': '下载 APK',
  'editions.foss.allReleases': '发布说明',

  'presets.eyebrow': 'Schema v1 · 便携配置文件',
  'presets.title': '预设包 (.ncng.json) 说明文档与在线生成器',
  'presets.subtitle':
    '直接在浏览器本地编写、校验并导出适用于 Netcat NG 的纯文本 JSON 预设包 —— 零服务器上传、不含任何二进制文件。',
  'presets.notice':
    '不含任何二进制文件：.ncng.json 仅保存纯文本元数据与 HTTPS/仓库链接，导入 Netcat NG 前可用任意文本编辑器逐行审阅。',
  'presets.howto.title': '如何在 Netcat NG 中导入与导出',
  'presets.howto.s1': '首次引导页：点击「导入预设包 (.ncng.json)」。',
  'presets.howto.s2': 'Stream 页面：点击「+ 添加」→「导入预设包 (.ncng.json)」。',
  'presets.howto.s3': 'Hosts → Presets：点击「导入」载入配置，或点击「导出」分享你当前的主机与源配置。',
  'presets.downloadDemo': '下载中立示例预设包 (.ncng.json)',

  'presets.catalog.title': '开箱即用预设目录',
  'presets.catalog.subtitle': '一键复制可刷新 HTTPS 订阅链接、复制完整 JSON、下载 .ncng.json，或直接载入下方构造器自行删减仓库 —— Google Play 版与 GitHub FOSS 版均可通用导入。',
  'presets.catalog.importHint': '快捷提示：点击「复制链接」（支持后续一键刷新）或「复制 JSON」→ 打开 Netcat NG → 主机 → 预设 → 导入，在「HTTPS 链接」或「粘贴 JSON」中粘贴即可，导入前支持按需勾选单个仓库（例如只选 kstuff-ng + ShadowMount+）。',
  'presets.catalog.copyUrl': '复制链接',
  'presets.catalog.urlCopied': '链接已复制！',
  'presets.catalog.copyJson': '复制 JSON',
  'presets.catalog.download': '下载',
  'presets.catalog.customize': '载入构造器自定义',
  'presets.catalog.loaded': '已载入！',
  'presets.catalog.badgePs5': 'PS5 · 社区预设目录',
  'presets.catalog.badgePs4': 'PS4 · 社区预设目录',
  'presets.catalog.badgeEmbedded': '嵌入式 · 中性示例',
  'builder.flows': '快捷流程 (Flows)',

  'builder.title': '交互式生成器与实时 Schema 校验器',
  'builder.subtitle':
    '通过左侧表单快速组装预设包，或直接将任意 .ncng.json 粘贴到右侧编辑器实时按 Schema v1 校验。',
  'builder.packName': '预设包名称',
  'builder.packDesc': '简介说明',
  'builder.endpoints': '目标端点 (Endpoints)',
  'builder.addEndpoint': '+ 添加端点',
  'builder.epName': '名称',
  'builder.epHost': '主机 / IP',
  'builder.epPort': '端口',
  'builder.sources': '远程二进制源 (Remote Sources)',
  'builder.addSource': '+ 添加源',
  'builder.srcName': '显示名称',
  'builder.srcKind': '类型',
  'builder.srcRepoOrUrl': 'GitHub 仓库 (owner/repo) 或 HTTPS 链接',
  'builder.srcPattern': '资产匹配模式 (如 *.elf)',
  'builder.macros': '终端快捷宏 (Macros)',
  'builder.addMacro': '+ 添加宏',
  'builder.macroLabel': '按钮名称',
  'builder.macroPayload': '发送内容',
  'builder.jsonTitle': '实时 .ncng.json 预览与校验',
  'builder.loadDemo': '载入实验室示例',
  'builder.format': '格式化 JSON',
  'builder.copy': '复制 JSON',
  'builder.copied': '已复制！',
  'builder.download': '下载 .ncng.json',
  'builder.remove': '移除',
  'builder.validOk': '校验通过：合法的 Netcat NG 预设包 (schemaVersion: 1)',
  'builder.validErr': '发现以下 Schema 校验错误：',

  'schema.title': 'Schema v1 字段规范',
  'schema.th.field': '字段',
  'schema.th.type': '类型',
  'schema.th.notes': '约束与行为说明',
  'schema.f.version': '必须为整数 1。',
  'schema.f.packName': '必填，非空的预设包显示名称。',
  'schema.f.enableModules': '可选模块启用提示："stream"、"listen"、"terminal"。',
  'schema.f.endpoints': '局域网目标数组（host、port 1..65535、bindToWifiLan、halfCloseOnEof、readReplyTimeoutMs、waitForPortTimeoutSec）。',
  'schema.f.remoteSources': 'GITHUB_RELEASE（owner/repo 或 Forgejo HTTPS）或 HTTPS_URL 源数组，支持 assetPattern 与 pinnedTag；拒绝明文 http:// 与 file://。',
  'schema.f.flows': '多步自动化流水线数组，支持 WAIT_FOR_PORT、SEND_SOURCE、DELAY_MS 与 SEND_PACKET (TCP/UDP)。',
  'schema.f.macros': '终端快捷发送宏数组，支持 format (UTF8 | HEX) 与 lineEnding (NONE | LF | CRLF)。',

  'privacy.eyebrow': '生效日期：2026年12月 · Apache-2.0',
  'privacy.title': '隐私政策',
  'privacy.subtitle':
    'Netcat NG 从架构设计上坚持 100% 无服务器与本地优先。我们不运营任何后端服务器，不收集任何个人数据，也不嵌入任何统计或广告 SDK。',
  'privacy.summary.title': 'Google Play 数据安全摘要',
  'privacy.summary.noCollect': '不收集任何用户数据。',
  'privacy.summary.noShare': '不与任何第三方共享数据。',
  'privacy.summary.noTrack': '无广告 SDK、无崩溃遥测、无需注册账号。',
  'privacy.summary.openSource': '100% Apache-2.0 开源代码，可在 GitHub 公开审计。',

  'privacy.s1.title': '1. 零数据收集与零后端服务器',
  'privacy.s1.body':
    'Netcat NG 完全在你的 Android 设备本地运行。开发者（MewX）不为本应用运营任何远程服务器、遥测接口、云同步服务或追踪数据库。你保存的 IP 地址、文件、传输历史、终端日志和偏好设置绝不会离开你的设备，除非你主动发起网络传输或手动导出文件。',

  'privacy.s2.title': '2. 仅由用户主动发起的网络连接',
  'privacy.s2.body':
    '本应用仅在你明确配置并触发操作时建立网络连接：(a) 连接到你输入的局域网 IP/主机名的 TCP/UDP 套接字（用于文件流式传输、流水线、局域网探测或交互终端）；(b) 向你手动添加的公开 GitHub/Forgejo Release API 或 HTTPS 链接发起直接请求。访问第三方主机时，你的设备与目标主机直接通信并受其各自隐私政策约束。',

  'privacy.s3.title': '3. 非可执行本地存储与数据清除',
  'privacy.s3.body':
    '已保存端点、传输历史、宏及可选的本地固定缓存文件均保存在应用私有存储空间（Room SQLite 与 DataStore）中。远程二进制文件严格作为外发 TCP 套接字的不透明字节流处理，绝不会在 Android 上执行、加载或安装。你可以随时在应用内删除记录，或通过「Android 设置 → 应用 → Netcat NG → 清除存储空间」彻底清除全部数据。',

  'privacy.s4.title': '4. Android 权限透明说明',
  'privacy.s4.intro':
    'Netcat NG 仅申请局域网 Netcat 客户端所需的最小网络与前台传输权限，明确不申请定位、全盘文件管理或应用安装权限：',
  'privacy.perm.th.name': '权限名称',
  'privacy.perm.th.purpose': '使用目的',
  'privacy.perm.internet': '用于用户主动发起的 TCP/UDP 套接字通信与可选的 HTTPS/GitHub 下载。',
  'privacy.perm.netState': '检测可用的 Wi-Fi / 以太网局域网接口并稳定绑定 RFC1918 私有网段流量。',
  'privacy.perm.multicast': '在无需定位权限的情况下通过 mDNS 发现和广播局域网内的 _netcat-ng._tcp 设备。',
  'privacy.perm.localNet': 'Android 17+ 访问本地局域网私有设备套接字所需的系统授权。',
  'privacy.perm.fgService': '在息屏或后台期间稳定维持大文件 TCP 流式传输与监听服务不被系统中断。',
  'privacy.perm.notif': '在前台服务传输期间展示实时进度通知与一键取消按钮。',

  'privacy.s5.title': '5. 合法授权使用与联系方式',
  'privacy.s5.body':
    'Netcat NG 是一款通用网络工具，仅限用于你本人拥有或获得明确授权访问的网络与设备。如有隐私疑问、安全反馈或开源相关事宜，请通过 GitHub（github.com/MewX/netcat-ng）提交 Issue 与我们联系。',

  'footer.tagline': '开源现代 Android Netcat 与 Raw TCP/ELF 流式传输客户端（org.mewx.nc）。',
  'footer.license': '基于 Apache License 2.0 开源 · 部署于 Cloudflare Pages · 第三方商标（如 PS4/PS5）归各自所有者所有。',
};
