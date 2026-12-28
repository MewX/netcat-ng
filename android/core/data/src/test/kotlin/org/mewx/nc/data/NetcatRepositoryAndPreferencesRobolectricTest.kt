package org.mewx.nc.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.FlowEntity
import org.mewx.nc.data.db.FlowStepEntity
import org.mewx.nc.data.db.FlowStepType
import org.mewx.nc.data.db.NetcatDatabase
import org.mewx.nc.data.db.TerminalMacroEntity
import org.mewx.nc.data.db.TransferDirection
import org.mewx.nc.data.db.TransferHistoryEntity
import org.mewx.nc.data.prefs.AppPreferencesStore
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.data.prefs.EnabledModules
import org.mewx.nc.data.prefs.WorkspaceMode
import org.mewx.nc.data.preset.PresetPackCodec
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NetcatRepositoryAndPreferencesRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: NetcatDatabase
    private lateinit var prefs: AppPreferencesStore
    private lateinit var repo: NetcatRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, NetcatDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = AppPreferencesStore(context)
        repo = NetcatRepository(context = context, db = db, prefs = prefs)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun preferencesStorePersistsSettingsAndEvaluatesDailyCheckWindow() = runBlocking {
        repo.completeOnboarding(
            workspaceMode = WorkspaceMode.PRO,
            modules = EnabledModules(listenEnabled = true, terminalEnabled = true),
            style = AppThemeStyle.DEEP_COBALT,
            darkMode = DarkModePreference.DARK
        )
        var s = repo.settings.first()
        assertTrue(s.onboardingCompleted)
        assertEquals(WorkspaceMode.PRO, s.workspaceMode)
        assertEquals(AppThemeStyle.DEEP_COBALT, s.themeStyle)
        assertEquals(DarkModePreference.DARK, s.darkMode)
        assertTrue(s.autoCheckUpdatesDaily)
        assertEquals(0L, s.lastAutoUpdateCheckMs)

        repo.setWorkspaceMode(WorkspaceMode.SIMPLE)
        s = repo.settings.first()
        assertEquals(WorkspaceMode.SIMPLE, s.workspaceMode)
        assertFalse(s.enabledModules.listenEnabled)
        assertFalse(s.enabledModules.terminalEnabled)

        repo.setEnabledModules(EnabledModules(listenEnabled = true, terminalEnabled = false))
        repo.setThemeStyle(AppThemeStyle.DYNAMIC_SYSTEM)
        repo.setDarkMode(DarkModePreference.LIGHT)
        repo.setSelectedEndpointId("ep-42")
        repo.updateDefaultStreamOptions(bindWifi = false, halfClose = false, replyMs = 99_999, waitPortSec = 999)
        repo.setAutoProbeTargetOnResume(true)
        repo.setAutoCheckUpdatesDaily(false)
        repo.setLastAutoUpdateCheckMs(123_456_789L)

        s = repo.settings.first()
        assertTrue(s.enabledModules.listenEnabled)
        assertEquals(AppThemeStyle.DYNAMIC_SYSTEM, s.themeStyle)
        assertEquals(DarkModePreference.LIGHT, s.darkMode)
        assertEquals("ep-42", s.selectedEndpointId)
        assertFalse(s.defaultBindToWifiLan)
        assertFalse(s.defaultHalfCloseOnEof)
        assertEquals(30_000, s.defaultReadReplyMs) // clamped
        assertEquals(300, s.defaultWaitForPortSec) // clamped
        assertTrue(s.autoProbeTargetOnResume)
        assertFalse(s.autoCheckUpdatesDaily)
        assertEquals(123_456_789L, s.lastAutoUpdateCheckMs)

        repo.setSelectedEndpointId(null)
        assertNull(repo.settings.first().selectedEndpointId)

        // Daily check gating edge cases
        val day = AppPreferencesStore.DAILY_UPDATE_CHECK_INTERVAL_MS
        assertFalse(AppPreferencesStore.shouldRunDailyAutoUpdateCheck(false, 0L, day * 2, true))
        assertFalse(AppPreferencesStore.shouldRunDailyAutoUpdateCheck(true, 0L, day * 2, false))
        assertTrue(AppPreferencesStore.shouldRunDailyAutoUpdateCheck(true, 0L, day * 2, true))
        assertFalse(AppPreferencesStore.shouldRunDailyAutoUpdateCheck(true, 1_000L, 1_000L + day - 1L, true))
        assertTrue(AppPreferencesStore.shouldRunDailyAutoUpdateCheck(true, 1_000L, 1_000L + day, true))
    }

    @Test
    fun repositoryCrudPresetRoundTripAndFlowDeletionConsistency() = runBlocking {
        // Endpoint CRUD
        val ep = EndpointEntity(id = "ep-1", name = "Lab Box", host = "192.168.1.50", port = 9021)
        repo.saveEndpoint(ep)
        repo.updateEndpointRtt("ep-1", 12L)
        assertEquals(12L, repo.endpoints.first().first().lastRttMs)

        // Binary source CRUD + Flow referencing both sources
        val srcA = BinarySourceEntity(id = "src-a", name = "Alpha", kind = BinarySourceKind.GITHUB_RELEASE.name, uriOrUrl = "owner/alpha")
        val srcB = BinarySourceEntity(id = "src-b", name = "Beta", kind = BinarySourceKind.GITHUB_RELEASE.name, uriOrUrl = "owner/beta")
        repo.saveBinarySource(srcA)
        repo.saveBinarySource(srcB)
        assertNotNull(repo.getBinarySource("src-a"))

        // Create a dummy pinned blob on disk to verify deletion cleanup
        val blobDir = File(File(context.filesDir, "pinned_blobs"), "src-a").apply { mkdirs() }
        val blobFile = File(blobDir, "a.elf").apply { writeBytes(byteArrayOf(0x7F, 0x45, 0x4C, 0x46)) }
        assertTrue(blobFile.exists())

        val flow = FlowEntity(id = "flow-1", name = "Connect → Alpha → Beta")
        val steps = listOf(
            FlowStepEntity(flowId = "flow-1", stepOrder = 0, stepType = FlowStepType.WAIT_FOR_PORT.name, timeoutSec = 30),
            FlowStepEntity(flowId = "flow-1", stepOrder = 1, stepType = FlowStepType.SEND_SOURCE.name, sourceId = "src-a"),
            FlowStepEntity(flowId = "flow-1", stepOrder = 2, stepType = FlowStepType.DELAY_MS.name, durationMs = 3000),
            FlowStepEntity(flowId = "flow-1", stepOrder = 3, stepType = FlowStepType.SEND_SOURCE.name, sourceId = "src-b")
        )
        repo.saveFlow(flow, steps)

        // Macros + History
        repo.saveMacro(TerminalMacroEntity(id = "m-1", label = "PING", payload = "PING"))
        val histId = repo.recordHistory(
            TransferHistoryEntity(
                direction = TransferDirection.SEND_FILE.name,
                title = "Alpha",
                host = "192.168.1.50",
                port = 9021,
                bytesTransferred = 1024L,
                durationMs = 20L,
                succeeded = true
            )
        )
        assertEquals(1, repo.history.first().size)

        // Export & re-import preset pack JSON
        val exportedJson = repo.exportPresetPackJson("Test Export")
        val importSummary = repo.importPresetPackJson(exportedJson, applyEnabledModules = false).getOrThrow()
        assertEquals("Test Export", importSummary.packName)
        assertEquals(1, importSummary.endpointsCount)
        assertEquals(2, importSummary.sourcesCount)
        assertEquals(1, importSummary.flowsCount)
        assertEquals(1, importSummary.macrosCount)

        // Delete src-a -> disk blob deleted, Flow step pruned & delay collapsed, leaving Connect -> src-b
        repo.deleteBinarySource("src-a")
        assertFalse(blobFile.exists())
        val updatedFlows = repo.flows.first()
        assertEquals(1, updatedFlows.size)
        assertEquals(2, updatedFlows.first().orderedSteps.size)
        assertEquals("src-b", updatedFlows.first().orderedSteps[1].sourceId)

        // Delete src-b -> Flow now has zero send steps -> automatically deleted!
        repo.deleteBinarySources(listOf("src-b"))
        assertTrue(repo.flows.first().isEmpty())

        // Clean up remaining records
        repo.deleteHistoryItem(histId)
        assertTrue(repo.history.first().isEmpty())
        repo.recordHistory(
            TransferHistoryEntity(
                direction = TransferDirection.TERMINAL_SESSION.name,
                title = "Term",
                host = "127.0.0.1",
                port = 9021,
                bytesTransferred = 5L,
                durationMs = 1L,
                succeeded = true
            )
        )
        repo.clearHistory()
        assertTrue(repo.history.first().isEmpty())

        repo.deleteMacro("m-1")
        assertTrue(repo.macros.first().isEmpty())
        repo.deleteEndpoint("ep-1")
        assertTrue(repo.endpoints.first().isEmpty())
    }

    @Test
    fun savedPresetPackLifecycleImportSelectedSaveRefreshAndCascadeDelete() = runBlocking {
        val rawPackV1 = """
            {
              "schemaVersion": 1,
              "packName": "Lab Bundle",
              "description": "Two sources and one flow",
              "endpoints": [
                { "id": "ep-lab", "name": "Lab Target", "host": "192.168.1.50", "port": 9021 }
              ],
              "remoteSources": [
                { "id": "src-one", "name": "Tool One", "kind": "GITHUB_RELEASE", "repo": "demo/one", "assetPattern": "*.elf" },
                { "id": "src-two", "name": "Tool Two", "kind": "GITHUB_RELEASE", "repo": "demo/two", "assetPattern": "*.elf" }
              ],
              "flows": [
                {
                  "id": "fl-one",
                  "name": "Connect -> One",
                  "steps": [
                    { "type": "WAIT_FOR_PORT", "timeoutSec": 15 },
                    { "type": "SEND_SOURCE", "sourceId": "src-one" }
                  ]
                }
              ],
              "macros": [
                { "id": "mc-ping", "label": "PING", "payload": "PING" }
              ]
            }
        """.trimIndent()
        val packV1 = PresetPackCodec.decode(rawPackV1).getOrThrow()
        val packUrl = "https://nc.mewx.org/presets/lab-bundle.ncng.json"

        // 1. Cherry-pick ONLY ep-lab + src-one + fl-one (skip src-two & mc-ping)
        val firstSummary = repo.importSelectedFromPresetPack(
            fullPack = packV1,
            fullRawJson = rawPackV1,
            selectedEndpointIndices = setOf(0),
            selectedSourceIndices = setOf(0),
            selectedFlowIndices = setOf(0),
            selectedMacroIndices = emptySet(),
            sourceUrl = packUrl
        ).getOrThrow()
        assertEquals(1, firstSummary.endpointsCount)
        assertEquals(1, firstSummary.sourcesCount)
        assertEquals(1, firstSummary.flowsCount)
        assertEquals(0, firstSummary.macrosCount)
        assertNotNull(firstSummary.savedPackId)
        assertEquals(listOf("src-one"), repo.binarySources.first().map { it.id })

        val savedPacks1 = repo.savedPresetPacks.first()
        assertEquals(1, savedPacks1.size)
        val packId = savedPacks1.first().id
        assertEquals(packUrl, savedPacks1.first().sourceUrl)
        assertEquals(rawPackV1, savedPacks1.first().rawJson) // Full blueprint preserved!
        assertEquals(listOf("src-one"), savedPacks1.first().sourceIdList())

        // 2. Re-open same saved preset and pick src-two + mc-ping -> IDs merge without duplicating pack row
        repo.importSelectedFromPresetPack(
            fullPack = packV1,
            fullRawJson = rawPackV1,
            selectedEndpointIndices = emptySet(),
            selectedSourceIndices = setOf(1),
            selectedFlowIndices = emptySet(),
            selectedMacroIndices = setOf(0),
            sourceUrl = packUrl,
            existingPackId = packId
        ).getOrThrow()
        val mergedPack = repo.savedPresetPacks.first().single()
        assertEquals(setOf("src-one", "src-two"), mergedPack.sourceIdList().toSet())
        assertEquals(listOf("mc-ping"), mergedPack.macroIdList())

        // 3. Refresh from remote URL updates name/description/rawJson while keeping tracked IDs
        val rawPackV2 = rawPackV1.replace("Lab Bundle", "Lab Bundle v2")
        val (refreshedEntity, refreshedDecoded) = repo.updateSavedPresetPackFromRemote(packId, rawPackV2).getOrThrow()
        assertEquals("Lab Bundle v2", refreshedDecoded.packName)
        assertEquals("Lab Bundle v2", refreshedEntity.name)
        assertEquals(packUrl, refreshedEntity.sourceUrl)
        assertEquals(setOf("src-one", "src-two"), refreshedEntity.sourceIdList().toSet())

        // 4. Save current setup as a local preset snapshot
        val localSnapshot = repo.saveCurrentSetupAsPresetPack("My Snapshot", "Custom backup").getOrThrow()
        assertEquals("My Snapshot", localSnapshot.name)
        assertNull(localSnapshot.sourceUrl)
        assertEquals(2, repo.savedPresetPacks.first().size)

        // 5. Delete local snapshot entry ONLY -> library items stay intact!
        repo.deleteSavedPresetPack(localSnapshot.id, alsoDeleteImportedItems = false)
        assertEquals(1, repo.savedPresetPacks.first().size)
        assertEquals(2, repo.binarySources.first().size)
        assertEquals(1, repo.endpoints.first().size)

        // 6. Delete URL pack WITH imported items -> removes pack, sources (+ disk blobs), endpoints, flows, macros!
        val blobDir = File(File(context.filesDir, "pinned_blobs"), "src-one").apply { mkdirs() }
        val blobFile = File(blobDir, "one.elf").apply { writeBytes(byteArrayOf(0x7F, 0x45, 0x4C, 0x46)) }
        repo.deleteSavedPresetPack(packId, alsoDeleteImportedItems = true)
        assertTrue(repo.savedPresetPacks.first().isEmpty())
        assertTrue(repo.binarySources.first().isEmpty())
        assertTrue(repo.endpoints.first().isEmpty())
        assertTrue(repo.flows.first().isEmpty())
        assertTrue(repo.macros.first().isEmpty())
        assertFalse(blobFile.exists())
    }

    @Test
    fun reimportingOrApplyingPresetPreservesDownloadedStateAndDeduplicatesManualRepos() = runBlocking {
        // 1. Seed two already-downloaded ELFs:
        //    - "src-exact" matches the pack by exact ID
        //    - "src-manual-uuid" was added manually with a random UUID, matching canonical repo + assetPattern
        val blob1 = File(File(context.filesDir, "pinned_blobs"), "src-exact/v1.8/tool1.elf").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(0x7F, 0x45, 0x4C, 0x46, 1, 2, 3, 4))
        }
        val blob2 = File(File(context.filesDir, "pinned_blobs"), "src-manual-uuid/v2.0/tool2.elf").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(0x7F, 0x45, 0x4C, 0x46, 5, 6, 7, 8))
        }
        repo.saveBinarySource(
            BinarySourceEntity(
                id = "src-exact",
                name = "Tool One",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "demo/one",
                assetPattern = "*.elf",
                resolvedFileName = "tool1.elf",
                resolvedDownloadUrl = "https://github.com/demo/one/releases/download/v1.8/tool1.elf",
                cachedBlobPath = blob1.absolutePath,
                cachedTag = "v1.8",
                pinnedTag = "v1.8",
                sizeBytes = 65_536L,
                sha256Hex = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                latestAvailableTag = "v1.9"
            )
        )
        repo.saveBinarySource(
            BinarySourceEntity(
                id = "src-manual-uuid",
                name = "Manual Tool Two",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "Demo/Two",
                assetPattern = "tool2.elf",
                resolvedFileName = "tool2.elf",
                cachedBlobPath = blob2.absolutePath,
                cachedTag = "v2.0",
                pinnedTag = "v2.0",
                sizeBytes = 32_768L,
                sha256Hex = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
            )
        )

        val rawPack = """
            {
              "schemaVersion": 1,
              "packName": "Downloaded Safe Pack",
              "remoteSources": [
                { "id": "src-exact", "name": "Tool One", "kind": "GITHUB_RELEASE", "repo": "demo/one", "assetPattern": "*.elf" },
                { "id": "pack-two", "name": "Tool Two", "kind": "GITHUB_RELEASE", "repo": "demo/two", "assetPattern": "tool2.elf" },
                { "id": "pack-three", "name": "Tool Three", "kind": "GITHUB_RELEASE", "repo": "demo/three", "assetPattern": "*.elf" }
              ],
              "flows": [
                {
                  "id": "fl-chain",
                  "name": "One -> Two",
                  "steps": [
                    { "type": "SEND_SOURCE", "sourceId": "src-exact" },
                    { "type": "SEND_SOURCE", "sourceId": "pack-two" }
                  ]
                }
              ]
            }
        """.trimIndent()
        val pack = PresetPackCodec.decode(rawPack).getOrThrow()

        // Re-import ALL items (including already-downloaded Tool One & manually-added Tool Two)
        repo.importSelectedFromPresetPack(
            fullPack = pack,
            fullRawJson = rawPack,
            selectedEndpointIndices = emptySet(),
            selectedSourceIndices = setOf(0, 1, 2),
            selectedFlowIndices = setOf(0),
            selectedMacroIndices = emptySet()
        ).getOrThrow()

        val allSources = repo.binarySources.first()
        // Zero duplicates: exactly 3 sources (src-exact, src-manual-uuid, pack-three)
        assertEquals(3, allSources.size)

        val exactAfter = allSources.first { it.id == "src-exact" }
        assertEquals(blob1.absolutePath, exactAfter.cachedBlobPath)
        assertEquals("v1.8", exactAfter.pinnedTag)
        assertEquals("v1.8", exactAfter.cachedTag)
        assertEquals(65_536L, exactAfter.sizeBytes)
        assertEquals("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", exactAfter.sha256Hex)
        assertEquals("v1.9", exactAfter.latestAvailableTag)

        val manualAfter = allSources.first { it.id == "src-manual-uuid" }
        assertEquals(blob2.absolutePath, manualAfter.cachedBlobPath)
        assertEquals("v2.0", manualAfter.pinnedTag)
        assertEquals(32_768L, manualAfter.sizeBytes)
        assertEquals("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", manualAfter.sha256Hex)

        // Imported Flow step referencing "pack-two" must be remapped to existing "src-manual-uuid"!
        val flowSteps = repo.flows.first().single().orderedSteps
        assertEquals("src-exact", flowSteps[0].sourceId)
        assertEquals("src-manual-uuid", flowSteps[1].sourceId)
    }
}
