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
        repo.setLastPresetAutoSyncMs(987_654_321L)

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
        assertEquals(987_654_321L, s.lastPresetAutoSyncMs)

        repo.setSelectedEndpointId(null)
        assertNull(repo.settings.first().selectedEndpointId)

        // Daily check gating edge cases (both GitHub sources & URL presets)
        val day = AppPreferencesStore.DAILY_UPDATE_CHECK_INTERVAL_MS
        assertFalse(AppPreferencesStore.shouldRunDailyAutoUpdateCheck(false, 0L, day * 2, true))
        assertFalse(AppPreferencesStore.shouldRunDailyAutoUpdateCheck(true, 0L, day * 2, false))
        assertTrue(AppPreferencesStore.shouldRunDailyAutoUpdateCheck(true, 0L, day * 2, true))
        assertFalse(AppPreferencesStore.shouldRunDailyAutoUpdateCheck(true, 1_000L, 1_000L + day - 1L, true))
        assertTrue(AppPreferencesStore.shouldRunDailyAutoUpdateCheck(true, 1_000L, 1_000L + day, true))

        assertFalse(AppPreferencesStore.shouldRunDailyPresetAutoSync(false, 0L, day * 2, true))
        assertFalse(AppPreferencesStore.shouldRunDailyPresetAutoSync(true, 0L, day * 2, false))
        assertTrue(AppPreferencesStore.shouldRunDailyPresetAutoSync(true, 0L, day * 2, true))
        assertFalse(AppPreferencesStore.shouldRunDailyPresetAutoSync(true, 1_000L, 1_000L + day - 1L, true))
        assertTrue(AppPreferencesStore.shouldRunDailyPresetAutoSync(true, 1_000L, 1_000L + day, true))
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
        val refreshOutcome = repo.updateSavedPresetPackFromRemote(packId, rawPackV2, etag = "\"v2\"").getOrThrow()
        assertTrue(refreshOutcome is PresetSyncOutcome.Updated)
        val refreshed = refreshOutcome as PresetSyncOutcome.Updated
        assertEquals("Lab Bundle v2", refreshed.pack.packName)
        assertEquals("Lab Bundle v2", refreshed.entity.name)
        assertEquals(packUrl, refreshed.entity.sourceUrl)
        assertEquals("\"v2\"", refreshed.entity.cachedEtag)
        assertEquals(setOf("src-one", "src-two"), refreshed.entity.sourceIdList().toSet())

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

    @Test
    fun savePresetPackOnlyRemoteSyncNeverMutatesLibraryAndDeletionStaysSynced() = runBlocking {
        val packUrl = "https://nc.mewx.org/presets/demo-sub.ncng.json"
        val rawV1 = """
            {
              "schemaVersion": 1,
              "packName": "Subscribed Lab",
              "description": "Initial catalog",
              "remoteSources": [
                { "id": "sub-one", "name": "Alpha", "kind": "GITHUB_RELEASE", "repo": "demo/alpha", "assetPattern": "*alpha*.elf" }
              ]
            }
        """.trimIndent()
        val decodedV1 = PresetPackCodec.decode(rawV1).getOrThrow()

        // 1. Pure save with ZERO items imported into Stream library
        val saved = repo.savePresetPackOnly(
            fullPack = decodedV1,
            fullRawJson = rawV1,
            sourceUrl = packUrl,
            etag = "\"etag-1\""
        ).getOrThrow()
        assertEquals(packUrl, saved.sourceUrl)
        assertEquals("\"etag-1\"", saved.cachedEtag)
        assertTrue(saved.autoUpdate)
        assertFalse(saved.hasUnreviewedUpdate)
        assertEquals(0, saved.pendingNewItemsCount)
        assertTrue(repo.binarySources.first().isEmpty())

        // 2. User manually adds Alpha in Stream tab with a random UUID & concrete filename
        repo.saveBinarySource(
            BinarySourceEntity(
                id = "remote-manual-alpha",
                name = "My Custom Alpha",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "demo/alpha",
                assetPattern = "alpha.elf",
                resolvedFileName = "alpha.elf",
                pinnedTag = "v1.0"
            )
        )
        // Live match immediately sees 1/1 source in library!
        val match1 = PresetPackCodec.resolvePackLibraryMatch(
            pack = decodedV1,
            endpoints = repo.endpoints.first(),
            sources = repo.binarySources.first(),
            flows = repo.flows.first(),
            macros = repo.macros.first()
        )
        assertEquals(1, match1.matchedSourceCount)
        assertEquals(setOf("remote-manual-alpha"), match1.matchedSourceIds)

        // 3. Background silent auto-sync: identical content returns Unchanged
        val unchanged = repo.updateSavedPresetPackFromRemote(
            packId = saved.id,
            rawJson = rawV1,
            etag = "\"etag-1\"",
            markUnreviewed = true
        ).getOrThrow()
        assertTrue(unchanged is PresetSyncOutcome.Unchanged)
        assertFalse(repo.savedPresetPacks.first().single().hasUnreviewedUpdate)

        // 4. Background silent auto-sync: upstream adds Beta & changes Alpha's name -> updates ONLY preset_packs, NEVER mutates Stream library!
        val rawV2 = """
            {
              "schemaVersion": 1,
              "packName": "Subscribed Lab",
              "description": "Updated catalog",
              "remoteSources": [
                { "id": "sub-one", "name": "Alpha Renamed Upstream", "kind": "GITHUB_RELEASE", "repo": "demo/alpha", "assetPattern": "*alpha*.elf" },
                { "id": "sub-two", "name": "Beta New", "kind": "GITHUB_RELEASE", "repo": "demo/beta", "assetPattern": "*beta*.elf" }
              ]
            }
        """.trimIndent()
        val updatedRes = repo.updateSavedPresetPackFromRemote(
            packId = saved.id,
            rawJson = rawV2,
            etag = "\"etag-2\"",
            markUnreviewed = true
        ).getOrThrow()
        assertTrue(updatedRes is PresetSyncOutcome.Updated)
        val upd = updatedRes as PresetSyncOutcome.Updated
        assertEquals(1, upd.diff.addedSources)
        assertEquals(1, upd.entity.pendingNewItemsCount)
        assertTrue(upd.entity.hasUnreviewedUpdate)
        assertEquals("\"etag-2\"", upd.entity.cachedEtag)

        // Stream library MUST remain completely untouched (only 1 source, original name & pinnedTag preserved!)
        val liveAfterSync = repo.binarySources.first()
        assertEquals(1, liveAfterSync.size)
        assertEquals("My Custom Alpha", liveAfterSync.single().name)
        assertEquals("v1.0", liveAfterSync.single().pinnedTag)

        // 5. HTTP 304 NotModified updates lastSyncedAtMs cleanly without touching hasUnreviewedUpdate
        repo.recordPresetPackNotModified(saved.id, etag = "\"etag-2\"")
        assertTrue(repo.savedPresetPacks.first().single().hasUnreviewedUpdate)

        // 6. Opening Pick / Apply marks preset reviewed
        repo.markPresetPackReviewed(saved.id)
        val reviewed = repo.savedPresetPacks.first().single()
        assertFalse(reviewed.hasUnreviewedUpdate)
        assertEquals(0, reviewed.pendingNewItemsCount)

        // 7. Deleting preset WITH items uses live resolvePackLibraryMatch -> deletes manually matched remote-manual-alpha too!
        repo.deleteSavedPresetPack(saved.id, alsoDeleteImportedItems = true)
        assertTrue(repo.savedPresetPacks.first().isEmpty())
        assertTrue(repo.binarySources.first().isEmpty())
    }

    @Test
    fun deletingLibraryItemsPrunesTrackedIdsFromSavedPresetPacks() = runBlocking {
        val raw = """
            {
              "schemaVersion": 1,
              "packName": "Prune Test Pack",
              "endpoints": [{ "id": "ep-p", "name": "Host", "host": "192.168.1.9", "port": 9021 }],
              "remoteSources": [{ "id": "src-p", "name": "Tool", "kind": "GITHUB_RELEASE", "repo": "demo/tool", "assetPattern": "*.elf" }],
              "flows": [{ "id": "fl-p", "name": "Flow", "steps": [{ "type": "SEND_SOURCE", "sourceId": "src-p" }] }],
              "macros": [{ "id": "mc-p", "label": "PING", "payload": "PING" }]
            }
        """.trimIndent()
        repo.importPresetPackJson(raw).getOrThrow()
        assertEquals(listOf("src-p"), repo.savedPresetPacks.first().single().sourceIdList())
        assertEquals(listOf("fl-p"), repo.savedPresetPacks.first().single().flowIdList())

        repo.deleteBinarySource("src-p")
        val afterSrcDel = repo.savedPresetPacks.first().single()
        assertTrue(afterSrcDel.sourceIdList().isEmpty())
        assertTrue(afterSrcDel.flowIdList().isEmpty()) // Flow auto-deleted and pruned too

        repo.deleteEndpoint("ep-p")
        repo.deleteMacro("mc-p")
        val afterAllDel = repo.savedPresetPacks.first().single()
        assertTrue(afterAllDel.endpointIdList().isEmpty())
        assertTrue(afterAllDel.macroIdList().isEmpty())
    }

    @Test
    fun migration5To6PreservesSavedPresetPacksWithAutoUpdateDefaults() {
        val helper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(null)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(5) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE `preset_packs` (
                                `id` TEXT NOT NULL,
                                `name` TEXT NOT NULL,
                                `description` TEXT NOT NULL,
                                `sourceUrl` TEXT,
                                `rawJson` TEXT NOT NULL,
                                `endpointIdsCsv` TEXT NOT NULL,
                                `sourceIdsCsv` TEXT NOT NULL,
                                `flowIdsCsv` TEXT NOT NULL,
                                `macroIdsCsv` TEXT NOT NULL,
                                `importedAtMs` INTEGER NOT NULL,
                                `updatedAtMs` INTEGER NOT NULL,
                                PRIMARY KEY(`id`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            INSERT INTO `preset_packs` VALUES (
                                'pack-legacy', 'Legacy Pack', 'Desc', 'https://nc.mewx.org/presets/demo.ncng.json',
                                '{}', '', 's1', '', '', 1000, 2000
                            )
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        try {
            val supportDb = helper.writableDatabase
            NetcatDatabase.MIGRATION_5_6.migrate(supportDb)
            supportDb.query(
                "SELECT id, cachedEtag, autoUpdate, lastSyncedAtMs, pendingNewItemsCount, hasUnreviewedUpdate FROM preset_packs WHERE id = 'pack-legacy'"
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("pack-legacy", cursor.getString(0))
                assertTrue(cursor.isNull(1))
                assertEquals(1, cursor.getInt(2))
                assertEquals(0L, cursor.getLong(3))
                assertEquals(0, cursor.getInt(4))
                assertEquals(0, cursor.getInt(5))
            }
        } finally {
            helper.close()
        }
    }

    @Test
    fun deduplicatesRepeatedPresetUrlsAcrossVariantsAndUpgradesLocalShadowCopies() = runBlocking {
        val raw = """
            {
              "schemaVersion": 1,
              "packName": "Demo Lab Pack",
              "remoteSources": [
                { "id": "d-1", "name": "Tool 1", "kind": "GITHUB_RELEASE", "repo": "demo/one", "assetPattern": "*.elf" }
              ]
            }
        """.trimIndent()
        val decoded = PresetPackCodec.decode(raw).getOrThrow()

        // 1. First saved locally (e.g. JSON paste or older built-in) without sourceUrl
        val localSaved = repo.savePresetPackOnly(decoded, raw, sourceUrl = null).getOrThrow()
        assertEquals(1, repo.savedPresetPacks.first().size)

        // 2. Now saved via URL -> upgrades the local copy in place (still 1 row!)
        val urlSaved = repo.savePresetPackOnly(
            decoded,
            raw,
            sourceUrl = "HTTPS://NC.MEWX.ORG:443/presets/demo-lab.ncng.json/#top",
            etag = "\"v1\""
        ).getOrThrow()
        assertEquals(localSaved.id, urlSaved.id)
        assertEquals("https://nc.mewx.org/presets/demo-lab.ncng.json", urlSaved.sourceUrl)
        assertEquals(1, repo.savedPresetPacks.first().size)

        // 3. Re-saving same URL via another variant -> zero duplicates!
        val urlSavedAgain = repo.savePresetPackOnly(
            decoded,
            raw,
            sourceUrl = "https://nc.mewx.org/presets/demo-lab.ncng.json"
        ).getOrThrow()
        assertEquals(urlSaved.id, urlSavedAgain.id)
        assertEquals(1, repo.savedPresetPacks.first().size)

        // 4. Seed pre-existing duplicate rows directly in DB (simulating legacy data) -> deduplicateSavedPresetPacks consolidates them!
        db.presetPackDao().upsert(
            org.mewx.nc.data.db.SavedPresetPackEntity(
                id = "pack-dup-1",
                name = "Demo Lab Pack",
                sourceUrl = "HTTPS://NC.MEWX.ORG/presets/demo-lab.ncng.json/",
                rawJson = raw,
                sourceIdsCsv = "d-1",
                importedAtMs = 100L,
                updatedAtMs = 500L
            )
        )
        db.presetPackDao().upsert(
            org.mewx.nc.data.db.SavedPresetPackEntity(
                id = "pack-dup-local",
                name = "demo lab pack",
                sourceUrl = null,
                rawJson = raw,
                flowIdsCsv = "f-legacy",
                importedAtMs = 50L,
                updatedAtMs = 200L
            )
        )
        assertEquals(3, repo.savedPresetPacks.first().size)

        val removed = repo.deduplicateSavedPresetPacks()
        assertEquals(2, removed)
        val remaining = repo.savedPresetPacks.first()
        assertEquals(1, remaining.size)
        assertEquals("https://nc.mewx.org/presets/demo-lab.ncng.json", remaining.single().sourceUrl)
        assertTrue("d-1" in remaining.single().sourceIdList())
        assertTrue("f-legacy" in remaining.single().flowIdList())
        assertEquals(50L, remaining.single().importedAtMs)
    }
}
