package org.mewx.nc.flavor

/**
 * GitHub Releases (FOSS) distribution catalog.
 * Source-isolated in `app/src/foss/`: NEVER compiled into the Google Play (`play`) artifact.
 * Provides optional one-tap open-source community preset packs (`.ncng.json` v1).
 */
object FlavorPresetCatalog {
    val isCommunityEdition: Boolean = true

    fun builtInPresetPackJsonList(): List<String> = listOf(
        PS5_COMMUNITY_ELF_PACK_JSON,
        PS4_COMMUNITY_BIN_PACK_JSON
    )

    private val PS5_COMMUNITY_ELF_PACK_JSON = """
        {
          "schemaVersion": 1,
          "packName": "PS5 Open-Source ELF Lab (Port 9021)",
          "description": "Starter endpoints and open-source GitHub ELF repos for PS5 ELF loaders (edit host IP before use).",
          "enableModules": ["stream", "listen"],
          "endpoints": [
            {
              "id": "foss-ps5-9021",
              "name": "PS5 ELF Loader",
              "host": "192.168.1.50",
              "port": 9021,
              "bindToWifiLan": true,
              "halfCloseOnEof": true,
              "readReplyTimeoutMs": 1500,
              "waitForPortTimeoutSec": 20
            }
          ],
          "remoteSources": [
            {
              "id": "foss-kstuff",
              "name": "kstuff (EchoStretch)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "EchoStretch/kstuff",
              "assetPattern": "*.elf"
            },
            {
              "id": "foss-websrv",
              "name": "websrv (ps5-payload-dev)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "ps5-payload-dev/websrv",
              "assetPattern": "*.elf"
            },
            {
              "id": "foss-ftpsrv",
              "name": "ftpsrv (ps5-payload-dev)",
              "kind": "GITHUB_RELEASE",
              "tag": "PS5 ELF",
              "repo": "ps5-payload-dev/ftpsrv",
              "assetPattern": "*.elf"
            }
          ],
          "flows": [
            {
              "id": "foss-ps5-boot-flow",
              "name": "Wait Port 9021 -> Send kstuff",
              "description": "Waits for port 9021 to open and streams kstuff ELF automatically.",
              "steps": [
                { "type": "WAIT_FOR_PORT", "endpointId": "foss-ps5-9021", "timeoutSec": 30 },
                { "type": "SEND_SOURCE", "endpointId": "foss-ps5-9021", "sourceId": "foss-kstuff" }
              ]
            }
          ]
        }
    """.trimIndent()

    private val PS4_COMMUNITY_BIN_PACK_JSON = """
        {
          "schemaVersion": 1,
          "packName": "PS4 BinLoader Lab (Port 9090)",
          "description": "Starter endpoint for PS4 network BinLoader sessions (edit host IP before use).",
          "enableModules": ["stream"],
          "endpoints": [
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
          ]
        }
    """.trimIndent()
}
