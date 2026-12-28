package org.mewx.nc.ui.stream

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.AppContainer
import org.mewx.nc.NetcatApplication
import org.mewx.nc.ui.components.TargetProbeStatus
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.FlowEntity
import org.mewx.nc.data.db.FlowStepEntity
import org.mewx.nc.data.db.FlowStepType
import org.mewx.nc.data.db.UpstreamSyncStatus
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.data.prefs.WorkspaceMode
import org.mewx.nc.ui.theme.NetcatNgTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class StreamScreenComposeRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun clearDb() {
        val app = ApplicationProvider.getApplicationContext<NetcatApplication>()
        app.container.clearCachedTargetProbes()
        runBlocking {
            app.container.repository.flows.first().forEach { app.container.repository.deleteFlow(it.flow.id) }
            val srcIds = app.container.repository.binarySources.first().map { it.id }
            app.container.repository.deleteBinarySources(srcIds)
            app.container.repository.endpoints.first().forEach { app.container.repository.deleteEndpoint(it.id) }
            app.container.repository.clearHistory()
        }
    }

    @Test
    fun emptyStreamScreenShowsInlineTargetSetupAndAddSheet() {
        val app = ApplicationProvider.getApplicationContext<NetcatApplication>()
        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                StreamScreen(
                    container = app.container,
                    settings = AppSettingsState(
                        onboardingCompleted = true,
                        workspaceMode = WorkspaceMode.SIMPLE,
                        autoCheckUpdatesDaily = false
                    ),
                    onOpenSettings = {},
                    onImportPresetPack = {}
                )
            }
        }

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Where are you sending?").fetchSemanticsNodes().isNotEmpty()
        }
        val logoNode = composeRule.onNodeWithTag("home_brand_logo", useUnmergedTree = true).assertIsDisplayed()
        val titleNode = composeRule.onNodeWithText("Netcat NG", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(logoNode.getUnclippedBoundsInRoot().right <= titleNode.getUnclippedBoundsInRoot().left)
        composeRule.onNodeWithText("Where are you sending?").assertIsDisplayed()
        composeRule.onNodeWithText("No binary sources yet").assertIsDisplayed()

        // Open + Add sheet -> verify options & open GitHub / Forgejo picker sheet
        composeRule.onNodeWithText("Add", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Add or Send File").assertIsDisplayed()
        composeRule.onNodeWithText("HTTPS URL").assertIsDisplayed()
        composeRule.onNodeWithText("Add from GitHub / Forgejo").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Fetch Releases").assertIsDisplayed()
    }

    @Test
    fun populatedStreamScreenVerifiesLifecycleStatesFlowsAndBatchManage() {
        val app = ApplicationProvider.getApplicationContext<NetcatApplication>()
        val cachedFile = File(app.filesDir, "pinned_blobs/src-ready/v1.8/kstuff.elf").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(0x7F, 0x45, 0x4C, 0x46, 1, 2, 3, 4))
        }
        val cachedAlertFile = File(app.filesDir, "pinned_blobs/src-dmca/v1.0/rare.elf").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(0x7F, 0x45, 0x4C, 0x46, 5, 6, 7, 8))
        }

        runBlocking {
            val ep = EndpointEntity(id = "ep-ps5", name = "PS5", host = "127.0.0.1", port = 19021, bindToWifiLan = false)
            app.container.repository.saveEndpoint(ep)
            app.container.repository.saveBinarySource(
                BinarySourceEntity(
                    id = "src-ready",
                    name = "kstuff-ng",
                    kind = BinarySourceKind.GITHUB_RELEASE.name,
                    uriOrUrl = "EchoStretch/kstuff-ng",
                    pinnedTag = "v1.8",
                    cachedTag = "v1.8",
                    cachedBlobPath = cachedFile.absolutePath,
                    sizeBytes = cachedFile.length(),
                    sha256Hex = "0123456789abcdef0123456789abcdef",
                    latestAvailableTag = "v1.9",
                    latestAvailableDownloadUrl = "https://github.com/EchoStretch/kstuff-ng/releases/download/v1.9/kstuff.elf",
                    upstreamStatus = UpstreamSyncStatus.UPDATE_AVAILABLE.name,
                    sortOrder = 0
                )
            )
            app.container.repository.saveBinarySource(
                BinarySourceEntity(
                    id = "src-undl",
                    name = "ShadowMount+",
                    kind = BinarySourceKind.GITHUB_RELEASE.name,
                    uriOrUrl = "drakmor/shadowMountPlus",
                    sortOrder = 1
                )
            )
            app.container.repository.saveBinarySource(
                BinarySourceEntity(
                    id = "src-dmca",
                    name = "Archived Tool",
                    kind = BinarySourceKind.GITHUB_RELEASE.name,
                    uriOrUrl = "owner/archived",
                    pinnedTag = "v1.0",
                    cachedTag = "v1.0",
                    cachedBlobPath = cachedAlertFile.absolutePath,
                    sizeBytes = cachedAlertFile.length(),
                    upstreamStatus = UpstreamSyncStatus.UPSTREAM_DMCA_BLOCKED.name,
                    sortOrder = 2
                )
            )
            app.container.repository.saveBinarySource(
                BinarySourceEntity(
                    id = "src-transfer",
                    name = "Moved Tool",
                    kind = BinarySourceKind.GITHUB_RELEASE.name,
                    uriOrUrl = "alice/moved",
                    upstreamStatus = UpstreamSyncStatus.REPO_TRANSFERRED.name,
                    redirectedRepo = "bob/moved",
                    sortOrder = 3
                )
            )
            app.container.repository.saveFlow(
                FlowEntity(id = "fl-boot", name = "Connect → kstuff-ng → ShadowMount+"),
                listOf(
                    FlowStepEntity(flowId = "fl-boot", stepOrder = 0, stepType = FlowStepType.WAIT_FOR_PORT.name, timeoutSec = 30),
                    FlowStepEntity(flowId = "fl-boot", stepOrder = 1, stepType = FlowStepType.SEND_SOURCE.name, sourceId = "src-ready"),
                    FlowStepEntity(flowId = "fl-boot", stepOrder = 2, stepType = FlowStepType.DELAY_MS.name, durationMs = 3000),
                    FlowStepEntity(flowId = "fl-boot", stepOrder = 3, stepType = FlowStepType.SEND_SOURCE.name, sourceId = "src-undl")
                )
            )
            // Ensure hot app-scoped StateFlows have observed all Room writes before mounting UI
            withTimeout(5_000) {
                app.container.endpointsState.first { list -> list.any { it.id == "ep-ps5" } }
                app.container.binarySourcesState.first { list ->
                    list.any { it.id == "src-ready" } &&
                        list.any { it.id == "src-undl" } &&
                        list.any { it.id == "src-dmca" } &&
                        list.any { it.id == "src-transfer" }
                }
                app.container.flowsState.first { list -> list.any { it.flow.id == "fl-boot" && it.steps.size == 4 } }
            }
        }

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                StreamScreen(
                    container = app.container,
                    settings = AppSettingsState(
                        onboardingCompleted = true,
                        workspaceMode = WorkspaceMode.PRO,
                        selectedEndpointId = "ep-ps5",
                        autoCheckUpdatesDaily = false
                    ),
                    onOpenSettings = {},
                    onImportPresetPack = {}
                )
            }
        }

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Connect → kstuff-ng → ShadowMount+").fetchSemanticsNodes().isNotEmpty()
        }

        // Pro mode live `$ nc` CLI bar & Quick Flow pill steps (`Connect`, `kstuff-ng`, `3s`, `ShadowMount+`)
        composeRule.onNodeWithText("Connect → kstuff-ng → ShadowMount+").assertIsDisplayed()
        composeRule.onNodeWithText("Connect").assertIsDisplayed()
        composeRule.onNodeWithText("3s").assertIsDisplayed()
        composeRule.onNodeWithText("1 file(s) need download first").assertIsDisplayed()

        // Tapping the Quick Flow card directly opens Edit Quick Flow
        composeRule.onNodeWithText("Connect → kstuff-ng → ShadowMount+").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Edit Quick Flow").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        // Scroll through LazyColumn to verify all cards & borderless bottom footers render cleanly
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Update available → v1.9"))
        composeRule.onNodeWithText("Update available → v1.9").assertIsDisplayed()
        composeRule.onAllNodesWithText("Download").onFirst().assertIsEnabled()

        // Tapping Update footer opens Pick Version / Edit sheet directly (no Version & Updates dialog)
        composeRule.onNodeWithText("Update available → v1.9").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Edit Source & Release").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        // Open downloaded GitHub ELF `⋮` menu and verify redesigned 6-item menu & Clear Cache -> Download transition
        composeRule.onAllNodesWithContentDescription("More options")[1].performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Pick Version / Edit").assertIsDisplayed()
        composeRule.onNodeWithText("Check for Updates").assertIsDisplayed()
        composeRule.onNodeWithText("View Project").assertIsDisplayed()
        composeRule.onNodeWithText("Export File").assertIsDisplayed()
        composeRule.onNodeWithText("Clear Cache").assertIsDisplayed()
        composeRule.onNodeWithText("Delete").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Version & Updates").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Copy SHA-256").fetchSemanticsNodes().isEmpty())

        // Clearing cache deletes local blob and switches kstuff-ng from Send back to Download
        composeRule.onNodeWithText("Clear Cache").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Update available → v1.9").fetchSemanticsNodes().isEmpty()
        }
        assertTrue("Local cached file should be deleted on Clear Cache", !cachedFile.exists())

        // Clearing cache on an upstream-unavailable DMCA local-only orphan shows confirmation dialog
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Archived Tool"))
        composeRule.onNodeWithText("Archived Tool").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("More options").let { nodes ->
            // Open Archived Tool's menu (second-to-last visible card before Moved Tool)
            val count = nodes.fetchSemanticsNodes().size
            nodes[count - 2].performClick()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Clear Cache").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Clear local-only copy?").assertIsDisplayed()
        composeRule.onNodeWithText("Export File").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()
        assertTrue("Cancelling orphan Clear Cache must preserve local file", cachedAlertFile.exists())

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Moved Tool"))
        composeRule.onNodeWithText("Moved Tool").assertIsDisplayed()
        composeRule.onAllNodesWithText("Review").onFirst().assertIsDisplayed()

        // Scroll back to header & exercise Batch Manage mode -> Select All -> Delete confirmation dialog
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Manage"))
        composeRule.onNodeWithText("Manage").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Select All").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("4 selected").assertIsDisplayed()
        composeRule.onNodeWithText("Create Flow").assertIsEnabled()
        composeRule.onNodeWithText("Delete (4)").assertIsEnabled().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Delete 4 item(s)?").assertIsDisplayed()
        composeRule.onNodeWithText("Referenced by Quick Flow(s):", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        // Exit selection mode cleanly
        composeRule.onNodeWithText("Done").performClick()
        composeRule.waitForIdle()

        // Scroll to top & open Target Switcher sheet
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("PS5 (127.0.0.1:19021)"))
        composeRule.onNodeWithText("PS5 (127.0.0.1:19021)").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Switch or Edit Target").assertIsDisplayed()
    }

    @Test
    fun returningToStreamUsesCachedProbeStatusWithoutFlashingChecking() {
        val app = ApplicationProvider.getApplicationContext<NetcatApplication>()
        val ep = EndpointEntity(id = "ep-cached", name = "PS5", host = "127.0.0.1", port = 19022, bindToWifiLan = false)
        runBlocking {
            app.container.repository.saveEndpoint(ep)
            // Wait until hot endpointsState reflects the saved endpoint
            withTimeout(5_000) {
                app.container.endpointsState.first { list -> list.any { it.id == "ep-cached" } }
            }
        }
        val key = AppContainer.endpointProbeKey(ep)
        app.container.recordTargetProbe(key, TargetProbeStatus.Connected(7L), System.currentTimeMillis())

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                StreamScreen(
                    container = app.container,
                    settings = AppSettingsState(
                        onboardingCompleted = true,
                        workspaceMode = WorkspaceMode.SIMPLE,
                        selectedEndpointId = "ep-cached",
                        autoCheckUpdatesDaily = false
                    ),
                    onOpenSettings = {},
                    onImportPresetPack = {}
                )
            }
        }

        // Synchronously on Frame 0, cached "Connected • 7 ms" is displayed instead of flashing "Checking…"
        composeRule.onNodeWithText("Connected • 7 ms").assertIsDisplayed()
        assert(composeRule.onAllNodesWithText("Checking…").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun defaultStreamScreenStaysPassiveWithoutAutoProbeAndEnablesDirectSend() {
        val app = ApplicationProvider.getApplicationContext<NetcatApplication>()
        val cachedFile = File(app.filesDir, "pinned_blobs/src-direct/v1.0/payload.elf").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(0x7F, 0x45, 0x4C, 0x46, 9, 9, 9, 9))
        }

        // Open a real loopback listener and verify StreamScreen does NOT touch it automatically
        val acceptedCount = java.util.concurrent.atomic.AtomicInteger(0)
        java.net.ServerSocket(0, 2, java.net.InetAddress.getLoopbackAddress()).use { server ->
            server.soTimeout = 500
            val acceptThread = Thread {
                runCatching {
                    server.accept().use { acceptedCount.incrementAndGet() }
                }
            }.apply { start() }

            val ep = EndpointEntity(
                id = "ep-passive",
                name = "Passive Target",
                host = "127.0.0.1",
                port = server.localPort,
                bindToWifiLan = false
            )
            runBlocking {
                app.container.repository.saveEndpoint(ep)
                app.container.repository.saveBinarySource(
                    BinarySourceEntity(
                        id = "src-direct",
                        name = "Direct ELF",
                        kind = BinarySourceKind.GITHUB_RELEASE.name,
                        uriOrUrl = "owner/direct",
                        resolvedFileName = "payload.elf",
                        pinnedTag = "v1.0",
                        cachedTag = "v1.0",
                        cachedBlobPath = cachedFile.absolutePath,
                        sizeBytes = cachedFile.length()
                    )
                )
                withTimeout(5_000) {
                    app.container.endpointsState.first { list -> list.any { it.id == "ep-passive" } }
                    app.container.binarySourcesState.first { list -> list.any { it.id == "src-direct" } }
                }
            }

            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    StreamScreen(
                        container = app.container,
                        settings = AppSettingsState(
                            onboardingCompleted = true,
                            workspaceMode = WorkspaceMode.SIMPLE,
                            selectedEndpointId = "ep-passive",
                            autoCheckUpdatesDaily = false
                        ),
                        onOpenSettings = {},
                        onImportPresetPack = {}
                    )
                }
            }

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("Passive Target (127.0.0.1:${server.localPort})").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Ready").assertIsDisplayed()
            composeRule.onNodeWithText("Check").assertIsDisplayed()
            composeRule.onAllNodesWithText("Send").onFirst().assertIsEnabled()

            acceptThread.join(1_000)
            assertTrue("StreamScreen must not auto-probe target on launch by default", acceptedCount.get() == 0)
        }
    }
}
