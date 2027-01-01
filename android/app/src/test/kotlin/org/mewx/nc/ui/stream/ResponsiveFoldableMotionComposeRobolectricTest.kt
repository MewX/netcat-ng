package org.mewx.nc.ui.stream

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import org.mewx.nc.data.prefs.AppPreferencesStore
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.data.prefs.EnabledModules
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.testing.EngineTestBuilders
import org.mewx.nc.flavor.PlayReviewGateway
import org.mewx.nc.testing.TestAppRule
import org.mewx.nc.ui.NetcatAppShell
import org.mewx.nc.ui.NetcatTestTags
import org.mewx.nc.ui.navigation.NetcatTab
import org.mewx.nc.ui.settings.SettingsScreen
import org.mewx.nc.ui.theme.NetcatNgTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

private class ResponsiveFakePlayReviewGateway(
    override var isPlayDistribution: Boolean = true,
    var installedFromPlay: Boolean = false
) : PlayReviewGateway {
    val reviewLaunchCount = AtomicInteger(0)
    val storeOpenCount = AtomicInteger(0)

    override fun isInstalledFromPlayStore(context: Context): Boolean =
        isPlayDistribution && installedFromPlay

    override suspend fun requestAndLaunchReview(activity: Activity): Boolean {
        reviewLaunchCount.incrementAndGet()
        return true
    }

    override fun openPlayStoreListing(context: Context): Boolean {
        storeOpenCount.incrementAndGet()
        return true
    }
}

/**
 * Multi-form-factor & foldable Compose + Robolectric verification covering:
 * 1. Narrow foldable cover displays (`320dp` wide, e.g., Galaxy Z Fold cover screen) with both
 *    default and `1.3x` accessibility font scale — verifying Flow & single-file MD3e motion seals,
 *    step rail, SHA-256 copy button, Dismiss button, and Run/Send CTAs never clip off-screen.
 * 2. Unfolded foldable inner screens (`840dp x 700dp`, `NavigationRail` active) & tablets
 *    (`1024dp x 768dp`) — verifying centered `760dp` max-width layout balance on Stream & Settings.
 * 3. Short-height landscape phones (`915dp x 412dp`) — verifying single-file seal & hero card
 *    remain cleanly visible and centered.
 * 4. Fold/unfold remount transitions — verifying one-shot completion animation and Play Review
 *    never replay or duplicate when crossing configuration / NavigationRail breakpoints.
 */
@RunWith(RobolectricTestRunner::class)
class ResponsiveFoldableMotionComposeRobolectricTest {

    private val fakeGateway = ResponsiveFakePlayReviewGateway()
    private var fakeNowMs = 1_750_000_000_000L

    @get:Rule(order = 0)
    val env = TestAppRule(
        playReviewGateway = fakeGateway,
        hasInternetCheck = { true },
        clockMs = { fakeNowMs },
        reviewSettleDelayMs = 40L
    )

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private fun buildContainer(settleDelayMs: Long = 40L): AppContainer = AppContainer(
        application = env.app,
        storageRootDir = env.storageRootDir,
        repository = env.repository,
        targetGate = env.targetGate,
        remoteSourceFetcher = env.fakeFetcher,
        playReviewGateway = fakeGateway,
        hasInternetCheck = { true },
        clockMs = { fakeNowMs },
        reviewSettleDelayMs = settleDelayMs,
        runStartupDedup = false
    )

    private fun startMultiAcceptSink(expectedConnections: Int): ServerSocket {
        val ss = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
        thread(isDaemon = true, name = "responsive-sink-${ss.localPort}") {
            try {
                repeat(expectedConnections) {
                    ss.accept().use { sock -> sock.getInputStream().readBytes() }
                }
            } catch (_: Throwable) {
                // Closed on teardown
            }
        }
        return ss
    }

    private fun seedFixture(port: Int): Pair<EndpointEntity, BinarySourceEntity> {
        val payload = EngineTestBuilders.elfBytes("FOLDABLE_RESPONSIVE_PAYLOAD")
        val blobFile = File(env.storageRootDir, "src-resp/v1/payload_long_filename.elf").apply {
            parentFile?.mkdirs()
            writeBytes(payload)
        }
        val ep = EndpointEntity(
            id = "ep-resp",
            name = "Lab Devkit 192.168.100.123",
            host = "127.0.0.1",
            port = port,
            bindToWifiLan = false,
            readReplyTimeoutMs = 0
        )
        val src = BinarySourceEntity(
            id = "src-resp",
            name = "Payload Binary Loader",
            kind = BinarySourceKind.HTTPS_URL.name,
            uriOrUrl = "https://example.test/payload.elf",
            resolvedFileName = "payload_long_filename.elf",
            pinnedTag = "v2.4.1-rc1",
            cachedBlobPath = blobFile.absolutePath,
            sizeBytes = payload.size.toLong(),
            sha256Hex = HexCodec.sha256Hex(payload)
        )
        runBlocking {
            env.repository.saveEndpoint(ep)
            env.repository.saveBinarySource(src)
            env.repository.saveFlow(
                FlowEntity(id = "fl-resp", name = "Full Multi-Step Pipeline"),
                listOf(
                    FlowStepEntity(flowId = "fl-resp", stepOrder = 0, stepType = FlowStepType.SEND_SOURCE.name, sourceId = src.id),
                    FlowStepEntity(flowId = "fl-resp", stepOrder = 1, stepType = FlowStepType.DELAY_MS.name, durationMs = 15L),
                    FlowStepEntity(flowId = "fl-resp", stepOrder = 2, stepType = FlowStepType.SEND_PACKET.name, packetPayload = "OK", packetFormat = "UTF8", packetProtocol = "TCP")
                )
            )
        }
        return ep to src
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h640dp-xxhdpi")
    fun foldableCoverDisplayNarrow320dpRendersFlowAndSingleFileMotionWithoutClipping() {
        val server = startMultiAcceptSink(expectedConnections = 3)
        val container = buildContainer()
        try {
            val (ep, src) = seedFixture(server.localPort)
            runBlocking {
                withTimeout(3_000) {
                    container.endpointsState.first { it.any { e -> e.id == ep.id } }
                    container.binarySourcesState.first { it.any { s -> s.id == src.id } }
                    container.flowsState.first { it.any { f -> f.flow.id == "fl-resp" } }
                }
            }

            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    StreamScreen(
                        container = container,
                        settings = AppSettingsState(
                            onboardingCompleted = true,
                            selectedEndpointId = ep.id,
                            autoCheckUpdatesDaily = false
                        ),
                        onOpenSettings = {},
                        onImportPresetPack = {}
                    )
                }
            }

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag(NetcatTestTags.streamFlowRunBtn("fl-resp")).fetchSemanticsNodes().isNotEmpty()
            }

            // 1. Flow completion on 320dp foldable cover display
            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-resp")).performClick()
            composeRule.waitUntil(5_000) { container.transferCoordinator.state.value.completionEventId == 1L }
            composeRule.waitForIdle()

            val heroBounds = composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_CARD)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            val sealBounds = composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_STATUS_SEAL)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            val railBounds = composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_FLOW_STEPS_RAIL)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            val dismissBounds = composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_DISMISS)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()

            assertTrue("Hero card must fit 320dp cover width: $heroBounds", heroBounds.right <= 321.dp)
            assertTrue("Flow seal must fit inside hero card: $sealBounds", sealBounds.left >= heroBounds.left && sealBounds.right <= heroBounds.right)
            assertTrue("Flow step rail must have positive width inside hero: $railBounds", railBounds.right - railBounds.left >= 180.dp && railBounds.right <= heroBounds.right)
            assertTrue("Dismiss button must not clip past right edge on 320dp cover: $dismissBounds", dismissBounds.right <= 321.dp)

            // 2. Single-file send on 320dp foldable cover display (including SHA-256 copy button!)
            composeRule.onNode(hasScrollAction()).performScrollToKey("src-${src.id}")
            composeRule.onNodeWithTag(NetcatTestTags.streamSourceSendBtn(src.id))
                .assertIsDisplayed()
                .assertIsEnabled()
                .performClick()
            composeRule.waitUntil(5_000) { container.transferCoordinator.state.value.completionEventId == 2L }
            composeRule.waitForIdle()

            composeRule.onNode(hasScrollAction()).performScrollToKey("active-transfer")
            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_CARD).assertIsDisplayed()
            val fileSealBounds = composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_FILE_STATUS_SEAL)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            val copyShaDesc = env.app.getString(R.string.action_copy_sha)
            val copyShaBounds = composeRule.onNodeWithContentDescription(copyShaDesc)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()

            assertTrue("Single-file seal must stay inside 320dp cover: $fileSealBounds", fileSealBounds.right <= 321.dp)
            assertTrue(
                "SHA-256 copy icon must NEVER be pushed off-screen on 320dp cover display: $copyShaBounds",
                copyShaBounds.left >= 0.dp && copyShaBounds.right <= 321.dp
            )
        } finally {
            runCatching { server.close() }
            runBlocking { container.closeAndJoinForTest() }
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h640dp-xxhdpi", fontScale = 1.3f)
    fun narrowCoverScreenWithLargeFontScale130KeepsHeroCardAndRetriggerUsable() {
        val server = startMultiAcceptSink(expectedConnections = 4)
        val container = buildContainer()
        try {
            val (ep, src) = seedFixture(server.localPort)
            runBlocking {
                withTimeout(3_000) {
                    container.endpointsState.first { it.any { e -> e.id == ep.id } }
                    container.binarySourcesState.first { it.any { s -> s.id == src.id } }
                    container.flowsState.first { it.any { f -> f.flow.id == "fl-resp" } }
                }
            }

            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    StreamScreen(
                        container = container,
                        settings = AppSettingsState(
                            onboardingCompleted = true,
                            selectedEndpointId = ep.id,
                            autoCheckUpdatesDaily = false
                        ),
                        onOpenSettings = {},
                        onImportPresetPack = {}
                    )
                }
            }

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag(NetcatTestTags.streamFlowRunBtn("fl-resp")).fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-resp")).performScrollTo().performClick()
            composeRule.waitUntil(5_000) { container.transferCoordinator.state.value.completionEventId == 1L }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_CARD).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_STATUS_SEAL).assertIsDisplayed()
            val dismissBounds = composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_DISMISS)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            assertTrue("Dismiss icon must stay inside 320dp even at 1.3x font scale: $dismissBounds", dismissBounds.right <= 321.dp)

            // Immediate re-trigger still works cleanly under large font scale
            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-resp"))
                .performScrollTo()
                .assertIsEnabled()
                .performClick()
            composeRule.waitUntil(5_000) { container.transferCoordinator.state.value.completionEventId == 2L }
            composeRule.waitForIdle()
            assertEquals(TransferPhase.COMPLETED, container.transferCoordinator.state.value.phase)
        } finally {
            runCatching { server.close() }
            runBlocking { container.closeAndJoinForTest() }
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w840dp-h700dp-xxhdpi")
    fun foldableUnfoldedInnerScreenUsesNavigationRailAndCentersMotionCardsCleanly() {
        val server = startMultiAcceptSink(expectedConnections = 3)
        val container = buildContainer()
        try {
            val (ep, src) = seedFixture(server.localPort)
            runBlocking {
                withTimeout(3_000) {
                    container.endpointsState.first { it.any { e -> e.id == ep.id } }
                    container.binarySourcesState.first { it.any { s -> s.id == src.id } }
                    container.flowsState.first { it.any { f -> f.flow.id == "fl-resp" } }
                }
            }

            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    NetcatAppShell(
                        enabledModules = EnabledModules(),
                        selectedTab = NetcatTab.STREAM,
                        onSelectTab = {}
                    ) {
                        StreamScreen(
                            container = container,
                            settings = AppSettingsState(
                                onboardingCompleted = true,
                                selectedEndpointId = ep.id,
                                autoCheckUpdatesDaily = false
                            ),
                            onOpenSettings = {},
                            onImportPresetPack = {}
                        )
                    }
                }
            }

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag(NetcatTestTags.streamFlowRunBtn("fl-resp")).fetchSemanticsNodes().isNotEmpty()
            }

            // Flow completion inside unfolded foldable inner screen with NavigationRail
            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-resp")).performClick()
            composeRule.waitUntil(5_000) { container.transferCoordinator.state.value.completionEventId == 1L }
            composeRule.waitForIdle()

            val heroBounds = composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_CARD)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_STATUS_SEAL).assertIsDisplayed()
            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_FLOW_STEPS_RAIL).assertIsDisplayed()

            val heroWidth = heroBounds.right - heroBounds.left
            assertTrue("NavigationRail should offset content from left edge on 840dp foldable: $heroBounds", heroBounds.left >= 80.dp)
            assertTrue("Hero card width should stay <= 764dp on wide unfolded foldable: $heroWidth", heroWidth <= 764.dp)
            assertTrue("Hero card should not clip past 840dp viewport: $heroBounds", heroBounds.right <= 841.dp)

            // Single-file completion inside unfolded foldable inner screen (scroll source clear of FAB)
            composeRule.onNode(hasScrollAction()).performScrollToKey("src-${src.id}")
            composeRule.onNodeWithTag(NetcatTestTags.streamSourceSendBtn(src.id))
                .assertIsDisplayed()
                .assertIsEnabled()
                .performClick()
            composeRule.waitUntil(5_000) { container.transferCoordinator.state.value.completionEventId == 2L }
            composeRule.waitForIdle()

            composeRule.onNode(hasScrollAction()).performScrollToKey("active-transfer")
            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_FILE_STATUS_SEAL).assertIsDisplayed()
            assertTrue(
                composeRule.onAllNodesWithTag(NetcatTestTags.TRANSFER_HERO_STATUS_SEAL).fetchSemanticsNodes().isEmpty()
            )
        } finally {
            runCatching { server.close() }
            runBlocking { container.closeAndJoinForTest() }
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w915dp-h412dp-xxhdpi")
    fun landscapeShortHeightRendersSingleFileMotionAndCentersCardCleanly() {
        val server = startMultiAcceptSink(expectedConnections = 1)
        val container = buildContainer()
        try {
            val (ep, src) = seedFixture(server.localPort)
            runBlocking {
                withTimeout(3_000) {
                    container.endpointsState.first { it.any { e -> e.id == ep.id } }
                    container.binarySourcesState.first { it.any { s -> s.id == src.id } }
                }
            }

            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    NetcatAppShell(
                        enabledModules = EnabledModules(),
                        selectedTab = NetcatTab.STREAM,
                        onSelectTab = {}
                    ) {
                        StreamScreen(
                            container = container,
                            settings = AppSettingsState(
                                onboardingCompleted = true,
                                selectedEndpointId = ep.id,
                                autoCheckUpdatesDaily = false
                            ),
                            onOpenSettings = {},
                            onImportPresetPack = {}
                        )
                    }
                }
            }

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag(NetcatTestTags.streamFlowRunBtn("fl-resp")).fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNode(hasScrollAction()).performScrollToKey("src-${src.id}")
            composeRule.onNodeWithTag(NetcatTestTags.streamSourceSendBtn(src.id))
                .assertIsDisplayed()
                .assertIsEnabled()
                .performClick()
            composeRule.waitUntil(5_000) { container.transferCoordinator.state.value.completionEventId == 1L }
            composeRule.waitForIdle()

            composeRule.onNode(hasScrollAction()).performScrollToKey("active-transfer")
            val heroBounds = composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_CARD)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_FILE_STATUS_SEAL).assertIsDisplayed()
            val heroWidth = heroBounds.right - heroBounds.left
            assertTrue("Landscape hero card width must be capped <= 764dp: $heroWidth", heroWidth <= 764.dp)
            assertTrue("Landscape hero card must stay within 915dp width: $heroBounds", heroBounds.right <= 916.dp)
        } finally {
            runCatching { server.close() }
            runBlocking { container.closeAndJoinForTest() }
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1024dp-h768dp-xxhdpi")
    fun tabletWidthCentersSettingsAboutAndRateOnPlayButtonCleanly() {
        var rateClicks = 0
        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                SettingsScreen(
                    settings = AppSettingsState(onboardingCompleted = true),
                    onBack = {},
                    onSelectWorkspaceMode = {},
                    onUpdateModules = {},
                    onSelectThemeStyle = {},
                    onSelectDarkMode = {},
                    onUpdateStreamDefaults = { _, _, _, _ -> },
                    showRateOnPlayStore = true,
                    onRateOnPlayStore = { rateClicks++ }
                )
            }
        }

        val btnBounds = composeRule.onNodeWithTag(NetcatTestTags.SETTINGS_RATE_PLAY_BTN)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val btnWidth = btnBounds.right - btnBounds.left
        assertTrue("Settings Rate button should be centered with max content width <= 764dp on 1024dp tablet: $btnWidth", btnWidth <= 764.dp)
        assertTrue("Settings Rate button should have balanced horizontal margin on 1024dp tablet: $btnBounds", btnBounds.left >= 100.dp)

        composeRule.onNodeWithTag(NetcatTestTags.SETTINGS_RATE_PLAY_BTN).performClick()
        assertEquals(1, rateClicks)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w700dp-h840dp-xxhdpi")
    fun foldUnfoldRemountDoesNotReplayCompletionAnimationOrDuplicatePlayReview() {
        val server = startMultiAcceptSink(expectedConnections = 2)
        val installTime = fakeNowMs - AppPreferencesStore.REVIEW_MIN_INSTALL_AGE_MS - 60_000L
        runBlocking {
            env.repository.ensureFirstInstallSeenMs(installTime)
            env.repository.incrementSuccessfulFlowRuns() // Next Flow is #2 -> eligible once!
        }
        fakeGateway.isPlayDistribution = true
        fakeGateway.installedFromPlay = true
        val container = buildContainer(settleDelayMs = 40L)
        try {
            val (ep, src) = seedFixture(server.localPort)
            runBlocking {
                withTimeout(3_000) {
                    container.endpointsState.first { it.any { e -> e.id == ep.id } }
                    container.binarySourcesState.first { it.any { s -> s.id == src.id } }
                    container.flowsState.first { it.any { f -> f.flow.id == "fl-resp" } }
                }
            }

            var foldPostureGeneration by mutableIntStateOf(0)
            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    // Key change simulates StreamScreen unmounting & remounting when folding/unfolding
                    // across NetcatAppShell's 600dp ShortNavigationBar <-> NavigationRail breakpoint.
                    key(foldPostureGeneration) {
                        StreamScreen(
                            container = container,
                            settings = AppSettingsState(
                                onboardingCompleted = true,
                                selectedEndpointId = ep.id,
                                autoCheckUpdatesDaily = false
                            ),
                            onOpenSettings = {},
                            onImportPresetPack = {}
                        )
                    }
                }
            }

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag(NetcatTestTags.streamFlowRunBtn("fl-resp")).fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-resp")).performClick()
            composeRule.waitUntil(5_000) { container.transferCoordinator.state.value.completionEventId == 1L }
            composeRule.waitUntil(3_000) { fakeGateway.reviewLaunchCount.get() == 1 }
            composeRule.waitForIdle()
            assertTrue(container.transferCoordinator.hasConsumedCompletionAnimation(1L))

            // Simulate folding / unfolding posture transition (remount StreamScreen)
            foldPostureGeneration = 1
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeBy(500L)
            composeRule.waitForIdle()

            // Settled Flow seal & rail stay visible cleanly with zero animation replay and zero duplicate review
            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_CARD).assertIsDisplayed()
            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_STATUS_SEAL).assertIsDisplayed()
            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_FLOW_STEPS_RAIL).assertIsDisplayed()
            assertFalse("Fold/unfold remount must never replay consumed completion animation", container.transferCoordinator.consumeCompletionAnimation(1L))
            assertEquals("Fold/unfold remount must never re-trigger Play Review", 1, fakeGateway.reviewLaunchCount.get())
        } finally {
            runCatching { server.close() }
            runBlocking { container.closeAndJoinForTest() }
        }
    }
}
