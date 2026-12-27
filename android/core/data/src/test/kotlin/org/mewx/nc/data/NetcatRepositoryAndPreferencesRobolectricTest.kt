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
}
