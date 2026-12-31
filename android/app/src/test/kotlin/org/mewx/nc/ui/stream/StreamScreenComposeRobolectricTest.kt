package org.mewx.nc.ui.stream

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.AppContainer
import org.mewx.nc.R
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
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.testing.EngineTestBuilders
import org.mewx.nc.engine.testing.LoopbackTestServers
import org.mewx.nc.testing.TestAppRule
import org.mewx.nc.ui.NetcatTestTags
import org.mewx.nc.ui.components.TargetProbeStatus
import org.mewx.nc.ui.theme.NetcatNgTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
// Trap: omit w412dp qualifiers because Compose Material3 AlertDialog + OutlinedTextField hits
// an infinite measure/layout loop in Robolectric under certain non-default width qualifiers.
@Config(sdk = [35])
class StreamScreenComposeRobolectricTest {

    @get:Rule(order = 0)
    val env = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @Test
    fun emptyStreamScreenInlineFirstTargetValidationAndAddHttpsDialog() {
        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                StreamScreen(
                    container = env.container,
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

        val step1Title = env.app.getString(R.string.send_step1_title)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(step1Title).fetchSemanticsNodes().isNotEmpty()
        }
        val logoNode = composeRule.onNodeWithTag(NetcatTestTags.HOME_BRAND_LOGO, useUnmergedTree = true).assertIsDisplayed()
        val titleNode = composeRule.onNodeWithText(env.app.getString(R.string.app_short_name), useUnmergedTree = true).assertIsDisplayed()
        assertTrue(logoNode.getUnclippedBoundsInRoot().right <= titleNode.getUnclippedBoundsInRoot().left)

        // Default host prefix ends with '.' -> Save must stay disabled until complete IP entered
        composeRule.onNodeWithText(env.app.getString(R.string.action_save)).assertIsNotEnabled()
        composeRule.onNodeWithText(env.app.getString(R.string.label_host_ip)).performTextReplacement("192.168.1.50")
        composeRule.onNodeWithText(env.app.getString(R.string.action_save)).assertIsEnabled().performClick()

        val savedEp = runBlocking { withTimeout(3_000) { env.repository.endpoints.first { it.isNotEmpty() }.single() } }
        assertEquals("192.168.1.50", savedEp.host)
        assertEquals(9021, savedEp.port)

        // Open + Add FAB -> HTTPS URL dialog validates & saves
        composeRule.onNodeWithTag(NetcatTestTags.STREAM_ADD_FAB).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(env.app.getString(R.string.stream_https_url)).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(env.app.getString(R.string.stream_display_name)).performTextReplacement("Firmware")
        composeRule.onNodeWithText(env.app.getString(R.string.stream_https_hint)).performTextReplacement("ftp://bad.test/a.bin")
        composeRule.onNodeWithText(env.app.getString(R.string.action_add)).performClick()
        composeRule.waitForIdle()
        // Rejects non-http(s) scheme without closing dialog
        composeRule.onNodeWithText("Unsupported URL scheme", substring = true).assertIsDisplayed()

        composeRule.onNodeWithText(env.app.getString(R.string.stream_https_hint)).performTextReplacement("https://example.test/fw.elf")
        composeRule.onNodeWithText(env.app.getString(R.string.action_add)).performClick()

        val addedSrc = runBlocking { withTimeout(3_000) { env.repository.binarySources.first { it.isNotEmpty() }.single() } }
        assertEquals("Firmware", addedSrc.name)
        assertEquals("https://example.test/fw.elf", addedSrc.uriOrUrl)
    }

    @Test
    fun editHttpsSourceUrlInvalidatesStaleCachedBlob() {
        val oldBytes = EngineTestBuilders.elfBytes("OLD_HTTPS_BINARY")
        val blobFile = File(env.storageRootDir, "src-https-1/https/old.elf").apply {
            parentFile?.mkdirs()
            writeBytes(oldBytes)
        }
        runBlocking {
            env.repository.saveEndpoint(EndpointEntity(id = "ep-1", name = "Lab", host = "127.0.0.1", port = 9021, bindToWifiLan = false))
            env.repository.saveBinarySource(
                BinarySourceEntity(
                    id = "src-https-1",
                    name = "Direct FW",
                    kind = BinarySourceKind.HTTPS_URL.name,
                    uriOrUrl = "https://example.test/v1.elf",
                    resolvedFileName = "old.elf",
                    cachedBlobPath = blobFile.absolutePath,
                    sizeBytes = oldBytes.size.toLong(),
                    sha256Hex = HexCodec.sha256Hex(oldBytes)
                )
            )
            withTimeout(3_000) { env.container.binarySourcesState.first { it.any { s -> s.id == "src-https-1" } } }
        }

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                StreamScreen(
                    container = env.container,
                    settings = AppSettingsState(onboardingCompleted = true, selectedEndpointId = "ep-1", autoCheckUpdatesDaily = false),
                    onOpenSettings = {},
                    onImportPresetPack = {}
                )
            }
        }

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Direct FW").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(NetcatTestTags.streamSourceMenuBtn("src-https-1")).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(env.app.getString(R.string.action_rename_edit)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(env.app.getString(R.string.stream_https_hint)).performTextReplacement("https://example.test/v2.elf")
        composeRule.onNodeWithText(env.app.getString(R.string.action_save)).performClick()

        val updated = runBlocking {
            withTimeout(3_000) {
                env.repository.binarySources.first { list ->
                    list.firstOrNull { it.id == "src-https-1" }?.uriOrUrl == "https://example.test/v2.elf"
                }.single()
            }
        }
        assertNull("Editing HTTPS URL must clear stale cachedBlobPath", updated.cachedBlobPath)
        assertNull("Editing HTTPS URL must clear stale sha256Hex", updated.sha256Hex)
        assertFalse("Old blob file on disk must be deleted", blobFile.exists())
    }

    @Test
    fun activeTransferHeroCardStreamsShowsReplyHexToggleAndDismisses() {
        val payload = EngineTestBuilders.elfBytes("HERO_STREAM_TEST")
        val blobFile = File(env.storageRootDir, "src-hero/v1/hero.elf").apply {
            parentFile?.mkdirs()
            writeBytes(payload)
        }
        LoopbackTestServers.SingleShotTcpReceiver(replyBytes = "OK!".toByteArray()).use { server ->
            runBlocking {
                env.repository.saveEndpoint(
                    EndpointEntity(id = "ep-hero", name = "Loop", host = "127.0.0.1", port = server.port, bindToWifiLan = false, readReplyTimeoutMs = 500)
                )
                env.repository.saveBinarySource(
                    BinarySourceEntity(
                        id = "src-hero",
                        name = "Hero ELF",
                        kind = BinarySourceKind.HTTPS_URL.name,
                        uriOrUrl = "https://example.test/hero.elf",
                        resolvedFileName = "hero.elf",
                        cachedBlobPath = blobFile.absolutePath,
                        sizeBytes = payload.size.toLong(),
                        sha256Hex = HexCodec.sha256Hex(payload)
                    )
                )
                withTimeout(3_000) {
                    env.container.endpointsState.first { it.any { e -> e.id == "ep-hero" } }
                    env.container.binarySourcesState.first { it.any { s -> s.id == "src-hero" } }
                }
            }

            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    StreamScreen(
                        container = env.container,
                        settings = AppSettingsState(
                            onboardingCompleted = true,
                            selectedEndpointId = "ep-hero",
                            autoCheckUpdatesDaily = false,
                            defaultReadReplyMs = 500
                        ),
                        onOpenSettings = {},
                        onImportPresetPack = {}
                    )
                }
            }

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("Hero ELF").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag(NetcatTestTags.streamSourceSendBtn("src-hero")).assertIsEnabled().performClick()

            // Wait for Hero Card to show peer reply ("OK!")
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("OK!").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_CARD).assertIsDisplayed()
            // Toggle reply preview UTF-8 -> HEX ("4f 4b 21")
            composeRule.onNodeWithText(env.app.getString(R.string.stream_view_hex)).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("4f 4b 21", ignoreCase = true).assertIsDisplayed()
            // Dismiss completed banner
            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_DISMISS).performClick()
            composeRule.waitForIdle()
            assertEquals(TransferPhase.IDLE, env.container.transferCoordinator.state.value.phase)
        }
    }

    @Test
    fun multiElfDownloadAutomaticallyOpensGithubReleasePickerAndOrphanDeletePrompts() {
        val a1 = EngineTestBuilders.asset("app-ps4.elf", EngineTestBuilders.elfBytes("PS4"))
        val a2 = EngineTestBuilders.asset("app-ps5.elf", EngineTestBuilders.elfBytes("PS5"))
        env.fakeFetcher.registerRelease(
            "demo/multi",
            listOf(EngineTestBuilders.releaseSummary("v1.0", listOf(a1, a2), repo = "demo/multi"))
        )
        val dmcaFile = File(env.storageRootDir, "src-dmca/v1.0/rare.elf").apply {
            parentFile?.mkdirs()
            writeBytes(EngineTestBuilders.elfBytes("RARE_DMCA"))
        }

        runBlocking {
            env.repository.saveEndpoint(EndpointEntity(id = "ep-1", name = "PS5", host = "127.0.0.1", port = 19021, bindToWifiLan = false))
            env.repository.saveBinarySource(
                BinarySourceEntity(
                    id = "src-multi",
                    name = "MultiApp",
                    kind = BinarySourceKind.GITHUB_RELEASE.name,
                    uriOrUrl = "demo/multi",
                    assetPattern = "*.elf",
                    sortOrder = 0
                )
            )
            env.repository.saveBinarySource(
                BinarySourceEntity(
                    id = "src-dmca",
                    name = "Rare DMCA ELF",
                    kind = BinarySourceKind.GITHUB_RELEASE.name,
                    uriOrUrl = "owner/dmca",
                    pinnedTag = "v1.0",
                    cachedTag = "v1.0",
                    cachedBlobPath = dmcaFile.absolutePath,
                    sizeBytes = dmcaFile.length(),
                    upstreamStatus = UpstreamSyncStatus.UPSTREAM_DMCA_BLOCKED.name,
                    sortOrder = 1
                )
            )
            withTimeout(3_000) {
                env.container.binarySourcesState.first { it.size == 2 }
            }
        }

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                StreamScreen(
                    container = env.container,
                    settings = AppSettingsState(onboardingCompleted = true, selectedEndpointId = "ep-1", autoCheckUpdatesDaily = false),
                    onOpenSettings = {},
                    onImportPresetPack = {}
                )
            }
        }

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("MultiApp").fetchSemanticsNodes().isNotEmpty()
        }
        // Tapping Download on multi-ELF release triggers MultiplePayloadAssetsException -> opens picker!
        composeRule.onNodeWithTag(NetcatTestTags.streamSourceDownloadBtn("src-multi")).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("app-ps5.elf", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("app-ps4.elf", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(env.app.getString(R.string.action_cancel)).performClick()
        composeRule.waitForIdle()

        // Deleting an orphan (DMCA local-only) binary MUST show confirmation dialog instead of deleting immediately!
        composeRule.onNodeWithTag(NetcatTestTags.streamSourceMenuBtn("src-dmca")).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(env.app.getString(R.string.action_delete)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(env.app.getString(R.string.batch_delete_confirm_title, 1)).assertIsDisplayed()
        composeRule.onNodeWithText(env.app.getString(R.string.action_cancel)).performClick()
        composeRule.waitForIdle()
        assertNotNull("Cancelling orphan delete must preserve source in Room", runBlocking { env.repository.getBinarySource("src-dmca") })
        assertTrue("Cancelling orphan delete must preserve file on disk", dmcaFile.exists())
    }

    @Test
    fun populatedStreamScreenVerifiesLifecycleStatesFlowsAndConfirmedBatchDelete() {
        val cachedFile = File(env.storageRootDir, "src-ready/v1.8/kstuff.elf").apply {
            parentFile?.mkdirs()
            writeBytes(EngineTestBuilders.elfBytes("KSTUFF_V18"))
        }
        val cachedAlertFile = File(env.storageRootDir, "src-dmca/v1.0/rare.elf").apply {
            parentFile?.mkdirs()
            writeBytes(EngineTestBuilders.elfBytes("RARE_V10"))
        }

        runBlocking {
            env.repository.saveEndpoint(EndpointEntity(id = "ep-ps5", name = "PS5", host = "127.0.0.1", port = 19021, bindToWifiLan = false))
            env.repository.saveBinarySource(
                BinarySourceEntity(
                    id = "src-ready",
                    name = "kstuff-ng",
                    kind = BinarySourceKind.GITHUB_RELEASE.name,
                    uriOrUrl = "EchoStretch/kstuff-ng",
                    pinnedTag = "v1.8",
                    cachedTag = "v1.8",
                    cachedBlobPath = cachedFile.absolutePath,
                    sizeBytes = cachedFile.length(),
                    sha256Hex = HexCodec.sha256Hex(cachedFile.readBytes()),
                    latestAvailableTag = "v1.9",
                    latestAvailableDownloadUrl = "https://github.com/EchoStretch/kstuff-ng/releases/download/v1.9/kstuff.elf",
                    upstreamStatus = UpstreamSyncStatus.UPDATE_AVAILABLE.name,
                    sortOrder = 0
                )
            )
            env.repository.saveBinarySource(
                BinarySourceEntity(
                    id = "src-undl",
                    name = "ShadowMount+",
                    kind = BinarySourceKind.GITHUB_RELEASE.name,
                    uriOrUrl = "drakmor/shadowMountPlus",
                    sortOrder = 1
                )
            )
            env.repository.saveBinarySource(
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
            env.repository.saveBinarySource(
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
            env.repository.saveFlow(
                FlowEntity(id = "fl-boot", name = "Connect → kstuff-ng → ShadowMount+"),
                listOf(
                    FlowStepEntity(flowId = "fl-boot", stepOrder = 0, stepType = FlowStepType.WAIT_FOR_PORT.name, timeoutSec = 30),
                    FlowStepEntity(flowId = "fl-boot", stepOrder = 1, stepType = FlowStepType.SEND_SOURCE.name, sourceId = "src-ready"),
                    FlowStepEntity(flowId = "fl-boot", stepOrder = 2, stepType = FlowStepType.DELAY_MS.name, durationMs = 3000),
                    FlowStepEntity(flowId = "fl-boot", stepOrder = 3, stepType = FlowStepType.SEND_SOURCE.name, sourceId = "src-undl")
                )
            )
            withTimeout(5_000) {
                env.container.endpointsState.first { it.any { e -> e.id == "ep-ps5" } }
                env.container.binarySourcesState.first { it.size == 4 }
                env.container.flowsState.first { it.any { f -> f.flow.id == "fl-boot" && f.steps.size == 4 } }
            }
        }

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                StreamScreen(
                    container = env.container,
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
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Update available → v1.9"))
        composeRule.onNodeWithTag(NetcatTestTags.streamSourceMenuBtn("src-ready")).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(env.app.getString(R.string.action_clear_cache)).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Update available → v1.9").fetchSemanticsNodes().isEmpty()
        }
        assertFalse("Local cached file should be deleted on Clear Cache", cachedFile.exists())

        // Batch Manage -> Select All -> Confirm Delete deletes all 4 sources and cleans up dependent Flow!
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(env.app.getString(R.string.action_manage)))
        composeRule.onNodeWithText(env.app.getString(R.string.action_manage)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(env.app.getString(R.string.action_select_all)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(env.app.getString(R.string.batch_action_delete, 4)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(env.app.getString(R.string.batch_delete_confirm_title, 4)).assertIsDisplayed()
        composeRule.onNodeWithText(env.app.getString(R.string.action_delete)).performClick()

        runBlocking {
            withTimeout(5_000) {
                env.repository.binarySources.first { it.isEmpty() }
                env.repository.flows.first { it.isEmpty() }
            }
        }
    }

    @Test
    fun returningToStreamUsesCachedProbeStatusAndStaysPassiveByDefault() {
        val cachedFile = File(env.storageRootDir, "src-direct/v1.0/payload.elf").apply {
            parentFile?.mkdirs()
            writeBytes(EngineTestBuilders.elfBytes("DIRECT_PASSIVE"))
        }
        val acceptedCount = AtomicInteger(0)
        ServerSocket(0, 2, InetAddress.getLoopbackAddress()).use { server ->
            server.soTimeout = 400
            val acceptThread = Thread {
                runCatching { server.accept().use { acceptedCount.incrementAndGet() } }
            }.apply { start() }

            val ep = EndpointEntity(id = "ep-passive", name = "Passive Target", host = "127.0.0.1", port = server.localPort, bindToWifiLan = false)
            runBlocking {
                env.repository.saveEndpoint(ep)
                env.repository.saveBinarySource(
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
                    env.container.endpointsState.first { it.any { e -> e.id == "ep-passive" } }
                    env.container.binarySourcesState.first { it.any { s -> s.id == "src-direct" } }
                }
            }
            env.container.recordTargetProbe(AppContainer.endpointProbeKey(ep), TargetProbeStatus.Connected(7L), System.currentTimeMillis())

            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    StreamScreen(
                        container = env.container,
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

            composeRule.onNodeWithText("Connected • 7 ms").assertIsDisplayed()
            assertTrue(composeRule.onAllNodesWithText("Checking…").fetchSemanticsNodes().isEmpty())
            composeRule.onNodeWithTag(NetcatTestTags.streamSourceSendBtn("src-direct")).assertIsEnabled()

            acceptThread.join(1_000)
            assertEquals("StreamScreen must never auto-probe target by default", 0, acceptedCount.get())
        }
    }
}
