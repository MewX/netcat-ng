package org.mewx.nc.flavor

/**
 * GitHub Releases (FOSS) distribution catalog.
 * Source-isolated in `app/src/foss/`: NEVER compiled into the Google Play (`play`) artifact.
 *
 * Curated directly from:
 * - phantomptr/ps5upload (`payload_library/catalogue.rs`)
 * - phantomptr/ps4upload (`payload_catalog.rs`)
 * - phantomptr/ps5drive (`ps5drive.elf` / `ps4drive.elf`)
 *
 * All entries are links only — zero binaries are bundled in the APK.
 */
object FlavorPresetCatalog {
    val isCommunityEdition: Boolean = true

    fun builtInPresetPackJsonList(): List<String> = listOf(
        PS5_CORE_ELF_PACK_JSON,
        PS5_EXTENDED_ELF_PACK_JSON,
        PS4_COMMUNITY_ELF_PACK_JSON
    )

    private val PS5_CORE_ELF_PACK_JSON = """
        {
          "schemaVersion": 1,
          "packName": "PS5 Core ELF Pack (ps5upload Catalog)",
          "description": "Essential PS5 ELF loader repos synced from phantomptr/ps5upload (elfldr, ps5upload, kstuff variants, ShadowMount+, etaHEN, nexHEN, OnionHEN, ps5drive, ftpsrv, websrv, klogsrv, nanoDNS).",
          "enableModules": ["stream"],
          "endpoints": [
            {
              "id": "foss-ps5-9021",
              "name": "PS5 ELF Loader",
              "host": "192.168.1.50",
              "port": 9021,
              "bindToWifiLan": true,
              "halfCloseOnEof": true,
              "readReplyTimeoutMs": 1500,
              "waitForPortTimeoutSec": 30
            }
          ],
          "remoteSources": [
            {
              "id": "ps5-elfldr",
              "name": "elfldr",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "ps5-payload-dev/elfldr",
              "assetPattern": "*elfldr-ps5*.elf"
            },
            {
              "id": "ps5-ps5upload",
              "name": "ps5upload (phantomptr)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "phantomptr/ps5upload",
              "assetPattern": "ps5upload-*.elf"
            },
            {
              "id": "ps5-kstuff-echostretch",
              "name": "kstuff-lite (EchoStretch)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "EchoStretch/kstuff-lite",
              "assetPattern": "*kstuff*.elf"
            },
            {
              "id": "ps5-kstuff-drakmor",
              "name": "kstuff-lite (drakmor)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "drakmor/kstuff-lite",
              "assetPattern": "*kstuff*.elf"
            },
            {
              "id": "ps5-kstuff-ng",
              "name": "kstuff-ng (EchoStretch)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "EchoStretch/kstuff-ng",
              "assetPattern": "*kstuff*.elf"
            },
            {
              "id": "ps5-shadowmountplus",
              "name": "ShadowMount+",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "drakmor/shadowMountPlus",
              "assetPattern": "*shadowmountplus*.elf"
            },
            {
              "id": "ps5-etahen",
              "name": "etaHEN",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "etaHEN/etaHEN",
              "assetPattern": "*etaHEN*"
            },
            {
              "id": "ps5-nexhen",
              "name": "nexHEN (PS5)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "ItsJokerZz/nexHEN",
              "assetPattern": "*nexHEN-PS5*.elf"
            },
            {
              "id": "ps5-onionhen",
              "name": "OnionHEN",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "aydencharles/onionHEN",
              "assetPattern": "*OnionHEN*.elf"
            },
            {
              "id": "ps5-ps5drive",
              "name": "PS5Drive (phantomptr)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "phantomptr/ps5drive",
              "assetPattern": "ps5drive.elf"
            },
            {
              "id": "ps5-ftpsrv",
              "name": "ftpsrv (PS5)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "ps5-payload-dev/ftpsrv",
              "assetPattern": "*ftpsrv*ps5*.elf"
            },
            {
              "id": "ps5-websrv",
              "name": "websrv",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "ps5-payload-dev/websrv",
              "assetPattern": "*websrv*.elf"
            },
            {
              "id": "ps5-klogsrv",
              "name": "klogsrv (PS5)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "ps5-payload-dev/klogsrv",
              "assetPattern": "*klogsrv*ps5*.elf"
            },
            {
              "id": "ps5-nanodns",
              "name": "nanoDNS (PS5)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "drakmor/nanoDNS",
              "assetPattern": "nanodns.elf"
            }
          ],
          "flows": [
            {
              "id": "foss-ps5-boot-flow",
              "name": "Wait 9021 -> kstuff -> ShadowMount+",
              "description": "Waits for port 9021, sends kstuff-lite, pauses 3s, then sends ShadowMount+.",
              "steps": [
                { "type": "WAIT_FOR_PORT", "endpointId": "foss-ps5-9021", "timeoutSec": 30 },
                { "type": "SEND_SOURCE", "endpointId": "foss-ps5-9021", "sourceId": "ps5-kstuff-echostretch" },
                { "type": "DELAY_MS", "durationMs": 3000 },
                { "type": "SEND_SOURCE", "endpointId": "foss-ps5-9021", "sourceId": "ps5-shadowmountplus" }
              ]
            }
          ]
        }
    """.trimIndent()

    private val PS5_EXTENDED_ELF_PACK_JSON = """
        {
          "schemaVersion": 1,
          "packName": "PS5 Extended Utilities Pack (ps5upload Catalog)",
          "description": "Full extended PS5 utility ELF catalog from phantomptr/ps5upload (shsrv, ps5-mvfg, dumper, Itemzflow, CheatRunner, Autoloader, Payload Manager, BackPork, Hush, Remote Play Unlock, ps5debug-NG, plus Forgejo-hosted tools).",
          "enableModules": ["stream"],
          "remoteSources": [
            {
              "id": "ps5-mvfg",
              "name": "ps5-mvfg",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "Swordpdf/ps5-mvfg",
              "assetPattern": "*auto-mvfg120*.elf"
            },
            {
              "id": "ps5-app-dumper",
              "name": "ps5-app-dumper",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "EchoStretch/ps5-app-dumper",
              "assetPattern": "*dumper*.elf"
            },
            {
              "id": "ps5-itemzflow",
              "name": "Itemzflow",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "LightningMods/Itemzflow",
              "assetPattern": "*itemzflow*"
            },
            {
              "id": "ps5-cheatrunner",
              "name": "CheatRunner",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "notmaj0r/CheatRunner",
              "assetPattern": "*.elf"
            },
            {
              "id": "ps5-shsrv",
              "name": "shsrv (Telnet + ELF Launcher)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "ps5-payload-dev/shsrv",
              "assetPattern": "*shsrv*.elf"
            },
            {
              "id": "ps5-webkit-autoloader",
              "name": "WebKit Autoloader",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "itsPLK/ps5-webkit-autoloader",
              "assetPattern": "*webkit-autoloader-installer*.elf"
            },
            {
              "id": "ps5-payload-manager",
              "name": "Payload Manager (itsPLK)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "itsPLK/ps5-payload-manager",
              "assetPattern": "*pldmgr*.elf"
            },
            {
              "id": "ps5-backpork",
              "name": "BackPork",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "BestPig/BackPork",
              "assetPattern": "*ps5-backpork*.elf"
            },
            {
              "id": "ps5-hush",
              "name": "Hush",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "disco-trooper/hush",
              "assetPattern": "*hush*.elf"
            },
            {
              "id": "ps5-remoteplay-unlock",
              "name": "Remote Play Unlock",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "earthonion/remoteplay_unlock",
              "assetPattern": "*remoteplay_unlock*.elf"
            },
            {
              "id": "ps5-debug-ng",
              "name": "ps5debug-NG",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "Pharaoh2k/ps5debug-NG",
              "assetPattern": "*ps5debug-ng*.elf"
            },
            {
              "id": "ps5-lz4-compression",
              "name": "LZ4 Compression (Forgejo)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "https://theghostonline.dev/theghostonline/PS5-LZ4-Compression",
              "assetPattern": "*lz4-compression*.elf"
            },
            {
              "id": "ps5-np-fake-signin",
              "name": "NP Fake Sign-in (PS5)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "https://git.etawen.dev/earthonion/np-fake-signin",
              "assetPattern": "*np-fake-signin-ps5*.elf"
            },
            {
              "id": "ps5-garlic-worker",
              "name": "Garlic Worker (PS5)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "https://git.etawen.dev/earthonion/garlic-worker",
              "assetPattern": "*garlic-worker-ps5*.elf"
            },
            {
              "id": "ps5-garlic-savemgr",
              "name": "Garlic SaveMgr",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "https://git.etawen.dev/earthonion/garlic-savemgr",
              "assetPattern": "*garlic-savemgr*.elf"
            }
          ]
        }
    """.trimIndent()

    private val PS4_COMMUNITY_ELF_PACK_JSON = """
        {
          "schemaVersion": 1,
          "packName": "PS4 ELF & BinLoader Pack (ps4upload Catalog)",
          "description": "Complete PS4 ELF & BinLoader catalog synced from phantomptr/ps4upload & ps5drive (nexHEN, GoldHEN, ps4upload, ps4drive, elfldr, ftpsrv-ps4, klogsrv-ps4, nanoDNS-ps4, np-fake-signin-ps4).",
          "enableModules": ["stream"],
          "endpoints": [
            {
              "id": "foss-ps4-9021",
              "name": "PS4 ELF Loader",
              "host": "192.168.1.51",
              "port": 9021,
              "bindToWifiLan": true,
              "halfCloseOnEof": true,
              "readReplyTimeoutMs": 1500,
              "waitForPortTimeoutSec": 20
            },
            {
              "id": "foss-ps4-9090",
              "name": "PS4 BinLoader",
              "host": "192.168.1.51",
              "port": 9090,
              "bindToWifiLan": true,
              "halfCloseOnEof": true,
              "readReplyTimeoutMs": 1000,
              "waitForPortTimeoutSec": 20
            }
          ],
          "remoteSources": [
            {
              "id": "ps4-ps4upload",
              "name": "ps4upload (phantomptr)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS4 ELF",
              "repo": "phantomptr/ps4upload",
              "assetPattern": "ps4upload-*.elf"
            },
            {
              "id": "ps4-ps4drive",
              "name": "PS4Drive (phantomptr)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS4 ELF",
              "repo": "phantomptr/ps5drive",
              "assetPattern": "ps4drive.elf"
            },
            {
              "id": "ps4-nexhen",
              "name": "nexHEN (PS4)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS4 ELF",
              "repo": "ItsJokerZz/nexHEN",
              "assetPattern": "*nexhen-ps4*.elf"
            },
            {
              "id": "ps4-goldhen",
              "name": "GoldHEN",
              "kind": "GITHUB_RELEASE",
              "tag": "PS4 BIN",
              "repo": "GoldHEN/GoldHEN",
              "assetPattern": "*"
            },
            {
              "id": "ps4-elfldr",
              "name": "elfldr (PS4)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS4 ELF",
              "repo": "ps4-payload-dev/elfldr",
              "assetPattern": "*elfldr*.elf"
            },
            {
              "id": "ps4-ftpsrv",
              "name": "ftpsrv (PS4)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS4 ELF",
              "repo": "ps5-payload-dev/ftpsrv",
              "assetPattern": "*ftpsrv-ps4*.elf"
            },
            {
              "id": "ps4-klogsrv",
              "name": "klogsrv (PS4)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS4 ELF",
              "repo": "ps5-payload-dev/klogsrv",
              "assetPattern": "*klogsrv-ps4*.elf"
            },
            {
              "id": "ps4-nanodns",
              "name": "nanoDNS (PS4)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS4 ELF",
              "repo": "drakmor/nanoDNS",
              "assetPattern": "*nanodns-ps4*.elf"
            },
            {
              "id": "ps4-np-fake-signin",
              "name": "NP Fake Sign-in (PS4)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS4 ELF",
              "repo": "https://git.etawen.dev/earthonion/np-fake-signin",
              "assetPattern": "*np-fake-signin-ps4*.elf"
            }
          ]
        }
    """.trimIndent()
}
