package org.mewx.nc.data.preset

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.FlowWithSteps
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.data.prefs.WorkspaceMode

class PresetPackCodecTest {

    @Test
    fun roundTripsValidPresetPackAndMapsToEntities() {
        val pack = PresetPackV1(
            schemaVersion = 1,
            packName = "Embedded Lab Kit",
            description = "Raw TCP binary streaming + diagnostics",
            enableModules = listOf("stream", "listen", "terminal"),
            endpoints = listOf(
                PresetEndpointDto(
                    id = "ep-1",
                    name = "Lab Board",
                    host = "192.168.1.50",
                    port = 9000,
                    waitForPortTimeoutSec = 30
                )
            ),
            remoteSources = listOf(
                PresetRemoteSourceDto(
                    id = "src-1",
                    name = "Bootloader ELF",
                    kind = "GITHUB_RELEASE",
                    tag = "Firmware",
                    repo = "https://github.com/owner/example-fw.git",
                    assetPattern = "*.elf",
                    pinnedTag = "v1.8.0"
                ),
                PresetRemoteSourceDto(
                    id = "src-2",
                    name = "Direct Image",
                    kind = "HTTPS_URL",
                    url = "https://example.com/files/image.bin"
                )
            ),
            flows = listOf(
                PresetFlowDto(
                    id = "flow-1",
                    name = "Stage 1 Sequence",
                    steps = listOf(
                        PresetFlowStepDto(type = "WAIT_FOR_PORT", endpointId = "ep-1", timeoutSec = 30),
                        PresetFlowStepDto(type = "SEND_SOURCE", endpointId = "ep-1", sourceId = "src-1"),
                        PresetFlowStepDto(type = "DELAY_MS", durationMs = 2000L)
                    )
                )
            ),
            macros = listOf(
                PresetMacroDto(id = "m-1", label = "PING", payload = "PING", format = "UTF8", lineEnding = "CRLF")
            )
        )

        val encoded = PresetPackCodec.encode(pack)
        val decoded = PresetPackCodec.decode(encoded).getOrThrow()
        assertEquals(pack.packName, decoded.packName)
        assertEquals(1, decoded.endpoints.size)
        assertEquals(2, decoded.remoteSources.size)

        val mapped = PresetPackCodec.toEntities(decoded)
        assertEquals("owner/example-fw", mapped.remoteSources[0].uriOrUrl)
        assertEquals(BinarySourceKind.GITHUB_RELEASE, mapped.remoteSources[0].kindEnum())
        assertEquals("v1.8.0", mapped.remoteSources[0].pinnedTag)
        assertEquals(3, mapped.flowsWithSteps.single().second.size)

        // Verify local SAF sources are stripped when exporting portable packs
        val safPrivate = BinarySourceEntity(
            id = "saf-1",
            name = "Private Local",
            kind = BinarySourceKind.LOCAL_SAF.name,
            uriOrUrl = "content://com.android.externalstorage/doc/123"
        )
        val exported = PresetPackCodec.fromEntities(
            packName = "Exported",
            description = "",
            endpoints = mapped.endpoints,
            sources = mapped.remoteSources + safPrivate,
            flows = mapped.flowsWithSteps.map { (fl, st) -> FlowWithSteps(fl, st) },
            macros = mapped.macros
        )
        assertEquals(2, exported.remoteSources.size)
    }

    @Test
    fun rejectsInvalidSchemaVersionPortUrlAndStepType() {
        val badVersion = """{"schemaVersion":99,"packName":"Bad"}"""
        assertTrue(PresetPackCodec.decode(badVersion).isFailure)

        val badPort = """{"schemaVersion":1,"packName":"Bad","endpoints":[{"name":"X","host":"10.0.0.1","port":70000}]}"""
        assertTrue(PresetPackCodec.decode(badPort).isFailure)

        val badUrlScheme = """{"schemaVersion":1,"packName":"Bad","remoteSources":[{"name":"X","kind":"HTTPS_URL","url":"file:///etc/passwd"}]}"""
        assertTrue(PresetPackCodec.decode(badUrlScheme).isFailure)

        val badStep = """{"schemaVersion":1,"packName":"Bad","flows":[{"name":"F","steps":[{"type":"EXEC_SHELL"}]}]}"""
        assertTrue(PresetPackCodec.decode(badStep).isFailure)
    }

    @Test
    fun defaultPreferencesUseDeepCobaltThemeAndRequireOnboarding() {
        val defaults = AppSettingsState()
        assertEquals(AppThemeStyle.DEEP_COBALT, defaults.themeStyle)
        assertEquals(DarkModePreference.SYSTEM, defaults.darkMode)
        assertEquals(WorkspaceMode.SIMPLE, defaults.workspaceMode)
        assertEquals(false, defaults.onboardingCompleted)
        assertEquals(true, defaults.defaultBindToWifiLan)
        assertEquals(true, defaults.defaultHalfCloseOnEof)
        assertEquals(0, defaults.defaultReadReplyMs)
        assertEquals(false, defaults.autoProbeTargetOnResume)
    }

    @Test
    fun countPackItemsInLibraryMatchesBothExactIdAndCanonicalRepoUrl() {
        val pack = PresetPackV1(
            schemaVersion = 1,
            packName = "Mixed Pack",
            endpoints = listOf(
                PresetEndpointDto(id = "ep-pack", name = "Lab", host = "192.168.1.50", port = 9021)
            ),
            remoteSources = listOf(
                PresetRemoteSourceDto(
                    id = "pack-probe",
                    name = "Debug Probe",
                    kind = "GITHUB_RELEASE",
                    repo = "raspberrypi/debugprobe",
                    assetPattern = "debugprobe.elf"
                ),
                PresetRemoteSourceDto(
                    id = "pack-bm",
                    name = "Black Magic",
                    kind = "GITHUB_RELEASE",
                    repo = "blackmagic-debug/blackmagic",
                    assetPattern = "*riscv*.elf"
                ),
                PresetRemoteSourceDto(
                    id = "pack-direct",
                    name = "Direct BIN",
                    kind = "HTTPS_URL",
                    url = "https://example.org/test.bin"
                )
            )
        )

        // User already added Debug Probe manually with a random UUID & case-variant repo, and Black Magic by exact ID
        val liveSources = listOf(
            BinarySourceEntity(
                id = "src-manual-uuid-1",
                name = "My Debug Probe",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "https://github.com/RaspberryPi/DebugProbe",
                assetPattern = "debugprobe.elf"
            ),
            BinarySourceEntity(
                id = "pack-bm",
                name = "Black Magic",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "blackmagic-debug/blackmagic",
                assetPattern = "*riscv*.elf"
            )
        )
        val liveEndpoints = listOf(
            org.mewx.nc.data.db.EndpointEntity(
                id = "ep-manual-uuid",
                name = "Custom Name",
                host = "192.168.1.50",
                port = 9021
            )
        )

        // Even with empty trackedSourceIds, countPackItemsInLibrary detects all 3 live items without double counting!
        val count = PresetPackCodec.countPackItemsInLibrary(
            pack = pack,
            endpoints = liveEndpoints,
            sources = liveSources,
            flows = emptyList(),
            macros = emptyList(),
            trackedSourceIds = listOf("pack-bm") // overlaps with decoded pack -> must NOT double-count
        )
        assertEquals(3, count)
        assertEquals(
            "https://github.com/raspberrypi/debugprobe",
            org.mewx.nc.engine.DefaultRemoteSourceFetcher.buildProjectUrl("raspberrypi/debugprobe")
        )
        assertEquals(
            "https://codeberg.org/alice/fw",
            org.mewx.nc.engine.DefaultRemoteSourceFetcher.buildProjectUrl("https://codeberg.org/alice/fw.git")
        )
    }

    @Test
    fun embeddedElfDemoPresetPackInRepoRootDecodesCleanly() {
        // Test CWD is android/core/data, so repo root is ../../..
        val demoFile = java.io.File("../../../presets/embedded-elf-demo.ncng.json")
        assertTrue("Expected demo preset pack at ${demoFile.canonicalPath}", demoFile.isFile)
        val pack = PresetPackCodec.decode(demoFile.readText()).getOrThrow()
        val mapped = PresetPackCodec.toEntities(pack)
        assertEquals(4, mapped.remoteSources.size)
        assertTrue(mapped.remoteSources.all { it.kindEnum() == BinarySourceKind.GITHUB_RELEASE })
        assertTrue(mapped.remoteSources.all { it.assetPattern.endsWith(".elf") })
    }

    @Test
    fun findMatchingSourceHandlesNarrowedPatternsResolvedFilenamesAndMultiVariantIsolation() {
        val packA = PresetPackV1(
            schemaVersion = 1,
            packName = "Board A Pack",
            remoteSources = listOf(
                PresetRemoteSourceDto(
                    id = "boarda-loader",
                    name = "Loader",
                    kind = "GITHUB_RELEASE",
                    repo = "org/loader-ng",
                    assetPattern = "*loader*.elf"
                ),
                PresetRemoteSourceDto(
                    id = "boarda-bundle",
                    name = "Bundle",
                    kind = "GITHUB_RELEASE",
                    repo = "org/bundle",
                    assetPattern = "*bundle*"
                ),
                PresetRemoteSourceDto(
                    id = "boarda-srv",
                    name = "Srv (BoardA)",
                    kind = "GITHUB_RELEASE",
                    repo = "org/srv",
                    assetPattern = "srv-boarda.elf"
                )
            )
        )
        val packB = PresetPackV1(
            schemaVersion = 1,
            packName = "Board B Pack",
            remoteSources = listOf(
                PresetRemoteSourceDto(
                    id = "boardb-srv",
                    name = "Srv (BoardB)",
                    kind = "GITHUB_RELEASE",
                    repo = "org/srv",
                    assetPattern = "*srv-boardb*.elf"
                )
            )
        )

        // Manual GitHub additions produce random UUIDs and concrete filenames/templates via suggestAssetPattern
        val manualLoader = BinarySourceEntity(
            id = "remote-uuid-1",
            name = "loader-ng",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "org/loader-ng",
            assetPattern = "loader.elf",
            resolvedFileName = "loader.elf"
        )
        val manualBundle = BinarySourceEntity(
            id = "remote-uuid-2",
            name = "bundle",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "org/bundle",
            assetPattern = "bundle-*.bin",
            resolvedFileName = "bundle-2.5.bin"
        )
        val manualSrvA = BinarySourceEntity(
            id = "remote-uuid-3",
            name = "srv",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "org/srv",
            assetPattern = "srv-boarda.elf",
            resolvedFileName = "srv-boarda.elf"
        )
        // Cleared-cache manual loader resets assetPattern -> "*" and resolvedFileName -> ""
        val clearedManualLoader = manualLoader.copy(assetPattern = "*", resolvedFileName = "")
        // Cleared-cache preset-imported boarda-srv keeps its explicit preset ID
        val clearedPresetSrvA = BinarySourceEntity(
            id = "boarda-srv",
            name = "Srv (BoardA)",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "org/srv",
            assetPattern = "*",
            resolvedFileName = ""
        )

        val liveList = listOf(manualLoader, manualBundle, manualSrvA)
        val matchA = PresetPackCodec.resolvePackLibraryMatch(
            pack = packA,
            endpoints = emptyList(),
            sources = liveList,
            flows = emptyList(),
            macros = emptyList()
        )
        assertEquals(3, matchA.matchedSourceCount)
        assertEquals(setOf("remote-uuid-1", "remote-uuid-2", "remote-uuid-3"), matchA.matchedSourceIds)

        // Multi-variant safety: srv-boarda.elf MUST NOT match Board B's *srv-boardb*.elf!
        val matchB = PresetPackCodec.resolvePackLibraryMatch(
            pack = packB,
            endpoints = emptyList(),
            sources = liveList,
            flows = emptyList(),
            macros = emptyList()
        )
        assertEquals(0, matchB.matchedSourceCount)

        // Cleared-cache manual loader still matches *loader*.elf via repo/name token check
        assertEquals(
            "remote-uuid-1",
            PresetPackCodec.findMatchingSource(packA.remoteSources[0], listOf(clearedManualLoader))?.id
        )
        // Cleared-cache boarda-srv matches boarda-srv by exact ID, and MUST NOT match boardb-srv!
        assertEquals(
            "boarda-srv",
            PresetPackCodec.findMatchingSource(packA.remoteSources[2], listOf(clearedPresetSrvA))?.id
        )
        assertEquals(
            null,
            PresetPackCodec.findMatchingSource(packB.remoteSources[0], listOf(clearedPresetSrvA))
        )
        // Cleared-cache manual srv (generic name) MUST NOT falsely match boardb-specific pattern
        val clearedManualSrv = manualSrvA.copy(assetPattern = "*", resolvedFileName = "")
        assertEquals(
            null,
            PresetPackCodec.findMatchingSource(packB.remoteSources[0], listOf(clearedManualSrv))
        )
    }

    @Test
    fun resolvePackLibraryMatchIgnoresStaleTrackedIdsAndFallsBackWhenPackIsNull() {
        val pack = PresetPackV1(
            schemaVersion = 1,
            packName = "Trimmed Pack",
            remoteSources = listOf(
                PresetRemoteSourceDto(id = "src-keep", name = "Keep", kind = "GITHUB_RELEASE", repo = "demo/keep", assetPattern = "*.elf")
            )
        )
        val liveSources = listOf(
            BinarySourceEntity(id = "src-keep", name = "Keep", kind = BinarySourceKind.GITHUB_RELEASE.name, uriOrUrl = "demo/keep", assetPattern = "*.elf"),
            BinarySourceEntity(id = "src-old-removed", name = "Old", kind = BinarySourceKind.GITHUB_RELEASE.name, uriOrUrl = "demo/old", assetPattern = "*.elf")
        )

        // Stale trackedSourceIds containing src-old-removed must NOT inflate count when pack decoded cleanly
        val liveMatch = PresetPackCodec.resolvePackLibraryMatch(
            pack = pack,
            endpoints = emptyList(),
            sources = liveSources,
            flows = emptyList(),
            macros = emptyList(),
            trackedSourceIds = listOf("src-keep", "src-old-removed")
        )
        assertEquals(1, liveMatch.matchedSourceCount)
        assertEquals(1, liveMatch.totalMatchedCount)
        assertEquals(setOf("src-keep"), liveMatch.matchedSourceIds)

        // Corrupt/null pack falls back to trackedSourceIds intersected with live library
        val fallbackMatch = PresetPackCodec.resolvePackLibraryMatch(
            pack = null,
            endpoints = emptyList(),
            sources = liveSources,
            flows = emptyList(),
            macros = emptyList(),
            trackedSourceIds = listOf("src-keep", "src-deleted-forever")
        )
        assertEquals(1, fallbackMatch.matchedSourceCount)
        assertEquals(setOf("src-keep"), fallbackMatch.matchedSourceIds)
    }

    @Test
    fun diffPresetPacksDetectsAdditionsRemovalsMetadataAndIgnoresWhitespaceFormatting() {
        val v1 = PresetPackV1(
            schemaVersion = 1,
            packName = "Lab Kit",
            description = "Base",
            remoteSources = listOf(
                PresetRemoteSourceDto(id = "s1", name = "Tool 1", kind = "GITHUB_RELEASE", repo = "demo/one", assetPattern = "*.elf"),
                PresetRemoteSourceDto(id = "s2", name = "Tool 2", kind = "GITHUB_RELEASE", repo = "demo/two", assetPattern = "*.elf")
            )
        )
        val v1SameSemantics = v1.copy(
            packName = "  Lab Kit  ",
            remoteSources = listOf(
                v1.remoteSources[0].copy(repo = "https://github.com/demo/one.git"),
                v1.remoteSources[1]
            )
        )
        val noDiff = PresetPackCodec.diffPresetPacks(v1, v1SameSemantics)
        assertEquals(false, noDiff.hasChanges)
        assertEquals(0, noDiff.totalAddedItems)

        val v2AddedAndRemoved = v1.copy(
            remoteSources = listOf(
                v1.remoteSources[0],
                PresetRemoteSourceDto(id = "s3", name = "Tool 3", kind = "GITHUB_RELEASE", repo = "demo/three", assetPattern = "*.elf"),
                PresetRemoteSourceDto(id = "s4", name = "Tool 4", kind = "GITHUB_RELEASE", repo = "demo/four", assetPattern = "*.elf")
            ),
            flows = listOf(
                PresetFlowDto(id = "f1", name = "Quick Run")
            )
        )
        val diff = PresetPackCodec.diffPresetPacks(v1, v2AddedAndRemoved)
        assertTrue(diff.hasChanges)
        assertEquals(2, diff.addedSources)
        assertEquals(1, diff.removedSources)
        assertEquals(1, diff.addedFlows)
        assertEquals(3, diff.totalAddedItems)

        val v3MetaOnly = v1.copy(description = "Updated description")
        val metaDiff = PresetPackCodec.diffPresetPacks(v1, v3MetaOnly)
        assertTrue(metaDiff.hasChanges)
        assertEquals(0, metaDiff.totalAddedItems)
        assertTrue(metaDiff.metadataChanged)
    }

    @Test
    fun normalizePresetUrlCanonicalizesCaseDefaultPortsTrailingSlashesAndFragments() {
        val expected = "https://nc.mewx.org/presets/embedded-elf-demo.ncng.json"
        assertEquals(expected, PresetPackCodec.normalizePresetUrl("  HTTPS://NC.MEWX.ORG/presets/embedded-elf-demo.ncng.json  "))
        assertEquals(expected, PresetPackCodec.normalizePresetUrl("https://nc.mewx.org:443/presets/embedded-elf-demo.ncng.json/"))
        assertEquals(expected, PresetPackCodec.normalizePresetUrl("https://nc.mewx.org/presets/embedded-elf-demo.ncng.json#top"))
        assertEquals(
            "https://nc.mewx.org/presets/embedded-elf-demo.ncng.json?v=2",
            PresetPackCodec.normalizePresetUrl("HTTPS://NC.MEWX.ORG:443/presets/embedded-elf-demo.ncng.json/?v=2#frag")
        )
        assertEquals(
            "http://127.0.0.1:8080/pack.ncng.json",
            PresetPackCodec.normalizePresetUrl("http://127.0.0.1:8080/pack.ncng.json/")
        )
        // Root path normalization must be consistent across no-slash, single-slash, and multi-slash
        assertEquals("https://example.com", PresetPackCodec.normalizePresetUrl("https://example.com"))
        assertEquals("https://example.com", PresetPackCodec.normalizePresetUrl("https://example.com/"))
        assertEquals("https://example.com", PresetPackCodec.normalizePresetUrl("https://example.com///"))
        assertEquals("", PresetPackCodec.normalizePresetUrl("   "))
    }

    @Test
    fun validateRejectsInvalidStepsRemoteHttpUrlsAndInvalidMacros() {
        val badPacks = listOf(
            """{"schemaVersion":1,"packName":"   "}""",
            """{"schemaVersion":1,"packName":"P","remoteSources":[{"name":"X","kind":"HTTPS_URL","url":"http://example.com/a.bin"}]}""",
            """{"schemaVersion":1,"packName":"P","remoteSources":[{"name":"X","kind":"LOCAL_SAF","url":"content://a"}]}""",
            """{"schemaVersion":1,"packName":"P","flows":[{"name":"F","steps":[{"type":"WAIT_FOR_PORT","timeoutSec":0}]}]}""",
            """{"schemaVersion":1,"packName":"P","flows":[{"name":"F","steps":[{"type":"SEND_SOURCE","sourceId":"  "}]}]}""",
            """{"schemaVersion":1,"packName":"P","flows":[{"name":"F","steps":[{"type":"DELAY_MS","durationMs":-5}]}]}""",
            """{"schemaVersion":1,"packName":"P","flows":[{"name":"F","steps":[{"type":"SEND_PACKET","format":"HEX","payload":"ZZ"}]}]}""",
            """{"schemaVersion":1,"packName":"P","flows":[{"name":"F","steps":[{"type":"SEND_PACKET","protocol":"ICMP"}]}]}""",
            """{"schemaVersion":1,"packName":"P","macros":[{"label":"M","format":"BINARY"}]}""",
            """{"schemaVersion":1,"packName":"P","macros":[{"label":"M","lineEnding":"TAB"}]}"""
        )
        for (raw in badPacks) {
            assertTrue("Expected decode rejection for $raw", PresetPackCodec.decode(raw).isFailure)
        }
    }
}
