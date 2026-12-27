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
    fun defaultPreferencesUseMidnightBlackThemeAndRequireOnboarding() {
        val defaults = AppSettingsState()
        assertEquals(AppThemeStyle.MIDNIGHT_BLACK, defaults.themeStyle)
        assertEquals(DarkModePreference.SYSTEM, defaults.darkMode)
        assertEquals(WorkspaceMode.SIMPLE, defaults.workspaceMode)
        assertEquals(false, defaults.onboardingCompleted)
        assertEquals(true, defaults.defaultBindToWifiLan)
        assertEquals(true, defaults.defaultHalfCloseOnEof)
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
}
