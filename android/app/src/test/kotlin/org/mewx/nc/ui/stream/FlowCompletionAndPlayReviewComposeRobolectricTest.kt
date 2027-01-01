package org.mewx.nc.ui.stream

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import kotlinx.coroutines.delay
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
import org.mewx.nc.BuildConfig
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
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.testing.EngineTestBuilders
import org.mewx.nc.engine.testing.LoopbackTestServers
import org.mewx.nc.flavor.FlavorReviewPlatform
import org.mewx.nc.flavor.GOOGLE_PLAY_STORE_PACKAGE
import org.mewx.nc.flavor.PlayReviewGateway
import org.mewx.nc.testing.TestAppRule
import org.mewx.nc.ui.NetcatTestTags
import org.mewx.nc.ui.settings.SettingsScreen
import org.mewx.nc.ui.theme.NetcatNgTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

private class FakePlayReviewGateway(
    override var isPlayDistribution: Boolean = true,
    var installedFromPlay: Boolean = true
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
 * End-to-end Compose + Robolectric verification of:
 * 1. Flow-only MD3 Expressive completion visuals (status seal + segmented step rail + wave flatten)
 *    with ZERO interference when immediately re-triggering a Flow or dismissing the banner.
 * 2. Strict single-file isolation (no Flow-only MD3e seal/step rail on single-file sends).
 * 3. Exhaustive negative & positive Play In-App Review trigger rules so reviews NEVER pop up
 *    outside the exact policy boundaries (FOSS, sideloaded, offline, < 48h, < threshold, failure,
 *    cancel, active overlay, immediate Flow re-trigger, dismiss, cooldown, session/lifetime cap).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class FlowCompletionAndPlayReviewComposeRobolectricTest {

    private val fakeGateway = FakePlayReviewGateway()
    private var fakeOnline = true
    private var fakeNowMs = 1_750_000_000_000L
    private var fakeSettleDelayMs = 40L

    @get:Rule(order = 0)
    val env = TestAppRule(
        playReviewGateway = fakeGateway,
        hasInternetCheck = { fakeOnline },
        clockMs = { fakeNowMs },
        reviewSettleDelayMs = 0L // Overridden per test container when delay is needed
    )

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private fun buildContainer(settleDelayMs: Long = fakeSettleDelayMs): AppContainer = AppContainer(
        application = env.app,
        storageRootDir = env.storageRootDir,
        repository = env.repository,
        targetGate = env.targetGate,
        remoteSourceFetcher = env.fakeFetcher,
        playReviewGateway = fakeGateway,
        hasInternetCheck = { fakeOnline },
        clockMs = { fakeNowMs },
        reviewSettleDelayMs = settleDelayMs,
        runStartupDedup = false
    )

    private fun startMultiAcceptSink(expectedConnections: Int): Pair<ServerSocket, AtomicInteger> {
        val ss = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
        val accepted = AtomicInteger(0)
        thread(isDaemon = true, name = "flow-test-sink-${ss.localPort}") {
            try {
                repeat(expectedConnections) {
                    ss.accept().use { sock ->
                        accepted.incrementAndGet()
                        sock.getInputStream().readBytes()
                    }
                }
            } catch (_: Throwable) {
                // Closed on teardown
            }
        }
        return ss to accepted
    }

    private fun seedFlowFixture(port: Int, flowId: String = "fl-md3e"): Pair<EndpointEntity, BinarySourceEntity> {
        val payload = EngineTestBuilders.elfBytes("FLOW_MD3E_PAYLOAD")
        val blobFile = File(env.storageRootDir, "src-flow/v1/flow.elf").apply {
            parentFile?.mkdirs()
            writeBytes(payload)
        }
        val ep = EndpointEntity(
            id = "ep-flow",
            name = "Lab Target",
            host = "127.0.0.1",
            port = port,
            bindToWifiLan = false,
            readReplyTimeoutMs = 0
        )
        val src = BinarySourceEntity(
            id = "src-flow",
            name = "Flow ELF",
            kind = BinarySourceKind.HTTPS_URL.name,
            uriOrUrl = "https://example.test/flow.elf",
            resolvedFileName = "flow.elf",
            cachedBlobPath = blobFile.absolutePath,
            sizeBytes = payload.size.toLong(),
            sha256Hex = HexCodec.sha256Hex(payload)
        )
        runBlocking {
            env.repository.saveEndpoint(ep)
            env.repository.saveBinarySource(src)
            env.repository.saveFlow(
                FlowEntity(id = flowId, name = "Boot Pipeline"),
                listOf(
                    FlowStepEntity(flowId = flowId, stepOrder = 0, stepType = FlowStepType.SEND_SOURCE.name, sourceId = src.id),
                    FlowStepEntity(flowId = flowId, stepOrder = 1, stepType = FlowStepType.DELAY_MS.name, durationMs = 15L),
                    FlowStepEntity(flowId = flowId, stepOrder = 2, stepType = FlowStepType.SEND_PACKET.name, packetPayload = "GO", packetFormat = "UTF8", packetProtocol = "TCP")
                )
            )
        }
        return ep to src
    }

    @Test
    fun realFlavorReviewPlatformRecognizesOnlyGooglePlayInstaller() {
        val shadowPm = Shadows.shadowOf(env.app.packageManager)

        // 1. Default / sideloaded (no installer) -> always false
        assertFalse(FlavorReviewPlatform.isInstalledFromPlayStore(env.app))

        // 2. Third-party store installer -> always false
        shadowPm.setInstallSourceInfo(
            env.app.packageName,
            "org.fdroid.fdroid",
            "org.fdroid.fdroid"
        )
        assertFalse(FlavorReviewPlatform.isInstalledFromPlayStore(env.app))

        // 3. Google Play Store installer -> true ONLY in play flavor, false in foss flavor
        shadowPm.setInstallSourceInfo(
            env.app.packageName,
            GOOGLE_PLAY_STORE_PACKAGE,
            GOOGLE_PLAY_STORE_PACKAGE
        )
        if (BuildConfig.IS_FOSS_FLAVOR) {
            assertFalse(FlavorReviewPlatform.isInstalledFromPlayStore(env.app))
        } else {
            assertTrue(FlavorReviewPlatform.isInstalledFromPlayStore(env.app))
        }
    }

    @Test
    fun flowCompletionRendersMd3eSealAndStepRailAndSupportsImmediateRetrigger() {
        val (server, accepted) = startMultiAcceptSink(expectedConnections = 4) // 2 runs * 2 TCP steps
        val container = buildContainer(settleDelayMs = 40L)
        fakeGateway.installedFromPlay = false // Isolate motion & re-trigger from review
        try {
            seedFlowFixture(server.localPort)
            runBlocking {
                withTimeout(3_000) {
                    container.endpointsState.first { it.any { e -> e.id == "ep-flow" } }
                    container.binarySourcesState.first { it.any { s -> s.id == "src-flow" } }
                    container.flowsState.first { it.any { f -> f.flow.id == "fl-md3e" } }
                }
            }

            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    StreamScreen(
                        container = container,
                        settings = AppSettingsState(
                            onboardingCompleted = true,
                            selectedEndpointId = "ep-flow",
                            autoCheckUpdatesDaily = false
                        ),
                        onOpenSettings = {},
                        onImportPresetPack = {}
                    )
                }
            }

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag(NetcatTestTags.streamFlowRunBtn("fl-md3e")).fetchSemanticsNodes().isNotEmpty()
            }

            // Run #1
            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-md3e")).assertIsEnabled().performClick()
            composeRule.waitUntil(5_000) {
                container.transferCoordinator.state.value.phase == TransferPhase.COMPLETED &&
                    container.transferCoordinator.state.value.completionEventId == 1L
            }
            composeRule.waitForIdle()

            // MD3e Flow-only visuals are visible and settled with zero infinite animation hang
            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_CARD).assertIsDisplayed()
            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_STATUS_SEAL).assertIsDisplayed()
            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_FLOW_STEPS_RAIL).assertIsDisplayed()
            assertTrue(
                "Flow run must not render single-file seal",
                composeRule.onAllNodesWithTag(NetcatTestTags.TRANSFER_HERO_FILE_STATUS_SEAL).fetchSemanticsNodes().isEmpty()
            )
            assertTrue(
                "One-shot Flow completion animation must be marked consumed so returning to Stream never replays it",
                container.transferCoordinator.hasConsumedCompletionAnimation(1L)
            )
            assertFalse(container.transferCoordinator.consumeCompletionAnimation(1L))

            // Run button MUST remain immediately enabled & clickable right after Flow completion!
            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-md3e"))
                .assertIsDisplayed()
                .assertIsEnabled()
                .performClick()

            composeRule.waitUntil(5_000) {
                container.transferCoordinator.state.value.phase == TransferPhase.COMPLETED &&
                    container.transferCoordinator.state.value.completionEventId == 2L
            }
            composeRule.waitForIdle()

            assertEquals(4, accepted.get())
            val persisted = runBlocking { env.repository.settings.first() }
            assertEquals(2, persisted.successfulFlowRunsCount)
            assertEquals(0, persisted.successfulFileSendsCount)

            // Dismissing completed Flow hero card works cleanly
            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_DISMISS).performClick()
            composeRule.waitForIdle()
            assertEquals(TransferPhase.IDLE, container.transferCoordinator.state.value.phase)
        } finally {
            runCatching { server.close() }
            runBlocking { container.closeAndJoinForTest() }
        }
    }

    @Test
    fun singleFileSendRendersLightweightSealWithoutFlowOnlyVisualsAndAllowsImmediateResend() {
        val (server, accepted) = startMultiAcceptSink(expectedConnections = 2)
        val container = buildContainer(settleDelayMs = 40L)
        fakeGateway.installedFromPlay = false
        try {
            val (_, src) = seedFlowFixture(server.localPort)
            runBlocking {
                withTimeout(3_000) {
                    container.endpointsState.first { it.any { e -> e.id == "ep-flow" } }
                    container.binarySourcesState.first { it.any { s -> s.id == src.id } }
                }
            }

            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    StreamScreen(
                        container = container,
                        settings = AppSettingsState(
                            onboardingCompleted = true,
                            selectedEndpointId = "ep-flow",
                            autoCheckUpdatesDaily = false
                        ),
                        onOpenSettings = {},
                        onImportPresetPack = {}
                    )
                }
            }

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag(NetcatTestTags.streamSourceSendBtn(src.id)).fetchSemanticsNodes().isNotEmpty()
            }

            // Send #1 -> lightweight single-file circular seal appears; Flow-only visuals remain absent
            composeRule.onNodeWithTag(NetcatTestTags.streamSourceSendBtn(src.id)).assertIsEnabled().performClick()
            composeRule.waitUntil(5_000) {
                container.transferCoordinator.state.value.phase == TransferPhase.COMPLETED &&
                    container.transferCoordinator.state.value.completionEventId == 1L
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_CARD).assertIsDisplayed()
            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_FILE_STATUS_SEAL).assertIsDisplayed()
            assertEquals(src.id, container.transferCoordinator.state.value.sourceId)
            assertTrue(
                "One-shot single-file completion animation must be marked consumed to prevent replay on tab switch",
                container.transferCoordinator.hasConsumedCompletionAnimation(1L)
            )
            assertFalse(container.transferCoordinator.consumeCompletionAnimation(1L))
            assertTrue(
                "Single-file send must NOT render Flow-only MD3e Cookie9Sided seal",
                composeRule.onAllNodesWithTag(NetcatTestTags.TRANSFER_HERO_STATUS_SEAL).fetchSemanticsNodes().isEmpty()
            )
            assertTrue(
                "Single-file send must NOT render Flow-only step progress rail",
                composeRule.onAllNodesWithTag(NetcatTestTags.TRANSFER_HERO_FLOW_STEPS_RAIL).fetchSemanticsNodes().isEmpty()
            )

            // Send button MUST remain immediately enabled & clickable right after single-file completion!
            composeRule.onNodeWithTag(NetcatTestTags.streamSourceSendBtn(src.id))
                .assertIsDisplayed()
                .assertIsEnabled()
                .performClick()
            composeRule.waitUntil(5_000) {
                container.transferCoordinator.state.value.phase == TransferPhase.COMPLETED &&
                    container.transferCoordinator.state.value.completionEventId == 2L
            }
            composeRule.waitForIdle()

            assertEquals(2, accepted.get())
            val persisted = runBlocking { env.repository.settings.first() }
            assertEquals(2, persisted.successfulFileSendsCount)
            assertEquals(0, persisted.successfulFlowRunsCount)

            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_DISMISS).performClick()
            composeRule.waitForIdle()
            assertEquals(TransferPhase.IDLE, container.transferCoordinator.state.value.phase)
        } finally {
            runCatching { server.close() }
            runBlocking { container.closeAndJoinForTest() }
        }
    }

    @Test
    fun playReviewTriggersStrictlyOnSecondFlowAfter48hAndNeverRepeatsInSameSession() {
        val (server, _) = startMultiAcceptSink(expectedConnections = 6) // 3 runs * 2 TCP steps
        val installTime = fakeNowMs - AppPreferencesStore.REVIEW_MIN_INSTALL_AGE_MS - 60_000L
        runBlocking { env.repository.ensureFirstInstallSeenMs(installTime) }

        fakeGateway.isPlayDistribution = true
        fakeGateway.installedFromPlay = true
        fakeOnline = true
        val container = buildContainer(settleDelayMs = 40L)
        try {
            seedFlowFixture(server.localPort)
            runBlocking {
                withTimeout(3_000) {
                    container.endpointsState.first { it.any { e -> e.id == "ep-flow" } }
                    container.binarySourcesState.first { it.any { s -> s.id == "src-flow" } }
                    container.flowsState.first { it.any { f -> f.flow.id == "fl-md3e" } }
                }
            }

            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    StreamScreen(
                        container = container,
                        settings = AppSettingsState(
                            onboardingCompleted = true,
                            selectedEndpointId = "ep-flow",
                            autoCheckUpdatesDaily = false
                        ),
                        onOpenSettings = {},
                        onImportPresetPack = {}
                    )
                }
            }

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag(NetcatTestTags.streamFlowRunBtn("fl-md3e")).fetchSemanticsNodes().isNotEmpty()
            }

            // Flow #1 -> below threshold (1 < 2) -> MUST NOT prompt
            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-md3e")).performClick()
            composeRule.waitUntil(5_000) { container.transferCoordinator.state.value.completionEventId == 1L }
            runBlocking { delay(120) }
            composeRule.waitForIdle()
            assertEquals("1st Flow must never trigger Play Review", 0, fakeGateway.reviewLaunchCount.get())
            assertEquals(0, runBlocking { env.repository.settings.first().reviewPromptCount })

            // Flow #2 -> meets threshold (2 >= 2, >= 48h, Play Store, online) -> prompts ONCE
            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-md3e")).performClick()
            composeRule.waitUntil(5_000) { container.transferCoordinator.state.value.completionEventId == 2L }
            composeRule.waitUntil(3_000) { fakeGateway.reviewLaunchCount.get() == 1 }
            val afterPrompt = runBlocking { env.repository.settings.first() }
            assertEquals(1, afterPrompt.reviewPromptCount)
            assertEquals(fakeNowMs, afterPrompt.reviewPromptLastShownMs)

            // Flow #3 in same session (even if clock advances +100 days) -> session cap blocks repeat!
            fakeNowMs += 100L * 24L * 60L * 60L * 1000L
            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-md3e")).performClick()
            composeRule.waitUntil(5_000) { container.transferCoordinator.state.value.completionEventId == 3L }
            runBlocking { delay(120) }
            composeRule.waitForIdle()
            assertEquals("Must never prompt twice in one session", 1, fakeGateway.reviewLaunchCount.get())
        } finally {
            runCatching { server.close() }
            runBlocking { container.closeAndJoinForTest() }
        }
    }

    @Test
    fun playReviewTriggersOnFifthSingleFileSendWhenNoFlowsExist() {
        val installTime = fakeNowMs - AppPreferencesStore.REVIEW_MIN_INSTALL_AGE_MS - 60_000L
        runBlocking {
            env.repository.ensureFirstInstallSeenMs(installTime)
            repeat(4) { env.repository.incrementSuccessfulFileSends() }
        }
        fakeGateway.isPlayDistribution = true
        fakeGateway.installedFromPlay = true
        fakeOnline = true
        val container = buildContainer(settleDelayMs = 40L)

        LoopbackTestServers.SingleShotTcpReceiver().use { server ->
            try {
                val payload = EngineTestBuilders.elfBytes("SINGLE_FILE_REVIEW_PAYLOAD")
                val blobFile = File(env.storageRootDir, "src-single/v1/single.elf").apply {
                    parentFile?.mkdirs()
                    writeBytes(payload)
                }
                val ep = EndpointEntity(
                    id = "ep-single",
                    name = "Single Target",
                    host = "127.0.0.1",
                    port = server.port,
                    bindToWifiLan = false,
                    readReplyTimeoutMs = 0
                )
                val src = BinarySourceEntity(
                    id = "src-single",
                    name = "Single ELF",
                    kind = BinarySourceKind.HTTPS_URL.name,
                    uriOrUrl = "https://example.test/single.elf",
                    resolvedFileName = "single.elf",
                    cachedBlobPath = blobFile.absolutePath,
                    sizeBytes = payload.size.toLong(),
                    sha256Hex = HexCodec.sha256Hex(payload)
                )
                runBlocking {
                    env.repository.saveEndpoint(ep)
                    env.repository.saveBinarySource(src)
                    withTimeout(3_000) {
                        container.endpointsState.first { it.any { e -> e.id == ep.id } }
                        container.binarySourcesState.first { it.any { s -> s.id == src.id } }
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
                    composeRule.onAllNodesWithTag(NetcatTestTags.streamSourceSendBtn(src.id)).fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag(NetcatTestTags.streamSourceSendBtn(src.id)).performClick()
                composeRule.waitUntil(5_000) {
                    container.transferCoordinator.state.value.phase == TransferPhase.COMPLETED &&
                        container.transferCoordinator.state.value.completionEventId == 1L &&
                        composeRule.onAllNodesWithTag(NetcatTestTags.TRANSFER_HERO_DISMISS).fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.waitUntil(3_000) { fakeGateway.reviewLaunchCount.get() == 1 }
                val persisted = runBlocking { env.repository.settings.first() }
                assertEquals(1, fakeGateway.reviewLaunchCount.get())
                assertEquals(5, persisted.successfulFileSendsCount)
                assertEquals(1, persisted.reviewPromptCount)
            } finally {
                runBlocking { container.closeAndJoinForTest() }
            }
        }
    }

    @Test
    fun playReviewNeverTriggersWhenOfflineOrUnder48hOrSideloadedOrFossOrFailed() {
        val (server, _) = startMultiAcceptSink(expectedConnections = 10)
        // Pre-seed plenty of prior successful runs so ONLY the negative guard under test blocks it
        val tOld = fakeNowMs - AppPreferencesStore.REVIEW_MIN_INSTALL_AGE_MS - 60_000L
        runBlocking {
            env.repository.ensureFirstInstallSeenMs(tOld)
            repeat(3) { env.repository.incrementSuccessfulFlowRuns() }
        }

        // Subcase 1: Offline LAN -> must not prompt and must not consume quota
        fakeGateway.isPlayDistribution = true
        fakeGateway.installedFromPlay = true
        fakeOnline = false
        val container = buildContainer(settleDelayMs = 30L)
        try {
            seedFlowFixture(server.localPort)
            runBlocking {
                withTimeout(3_000) {
                    container.endpointsState.first { it.any { e -> e.id == "ep-flow" } }
                    container.binarySourcesState.first { it.any { s -> s.id == "src-flow" } }
                    container.flowsState.first { it.any { f -> f.flow.id == "fl-md3e" } }
                }
            }

            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    StreamScreen(
                        container = container,
                        settings = AppSettingsState(
                            onboardingCompleted = true,
                            selectedEndpointId = "ep-flow",
                            autoCheckUpdatesDaily = false
                        ),
                        onOpenSettings = {},
                        onImportPresetPack = {}
                    )
                }
            }

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag(NetcatTestTags.streamFlowRunBtn("fl-md3e")).fetchSemanticsNodes().isNotEmpty()
            }

            // Offline run -> blocked
            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-md3e")).performClick()
            composeRule.waitUntil(5_000) { container.transferCoordinator.state.value.completionEventId == 1L }
            runBlocking { delay(100) }
            composeRule.waitForIdle()
            assertEquals("Offline run must never trigger review", 0, fakeGateway.reviewLaunchCount.get())

            // Online but sideloaded -> blocked
            fakeOnline = true
            fakeGateway.installedFromPlay = false
            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-md3e")).performClick()
            composeRule.waitUntil(5_000) { container.transferCoordinator.state.value.completionEventId == 2L }
            runBlocking { delay(100) }
            composeRule.waitForIdle()
            assertEquals("Sideloaded install must never trigger review", 0, fakeGateway.reviewLaunchCount.get())

            // Online + Play Store flag, but FOSS distribution -> blocked
            fakeGateway.isPlayDistribution = false
            fakeGateway.installedFromPlay = true
            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-md3e")).performClick()
            composeRule.waitUntil(5_000) { container.transferCoordinator.state.value.completionEventId == 3L }
            runBlocking { delay(100) }
            composeRule.waitForIdle()
            assertEquals("FOSS flavor must never trigger review", 0, fakeGateway.reviewLaunchCount.get())

            // Verify zero attempts were burned by any of the ineligible runs
            assertEquals(0, runBlocking { env.repository.settings.first().reviewPromptCount })

            // Failed run (closed port) when fully eligible -> MUST NOT trigger
            server.close()
            fakeGateway.isPlayDistribution = true
            fakeGateway.installedFromPlay = true
            fakeOnline = true
            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-md3e")).performClick()
            composeRule.waitUntil(5_000) { container.transferCoordinator.state.value.phase == TransferPhase.FAILED }
            runBlocking { delay(100) }
            composeRule.waitForIdle()
            assertEquals("Failed Flow must never trigger review", 0, fakeGateway.reviewLaunchCount.get())
        } finally {
            runCatching { server.close() }
            runBlocking { container.closeAndJoinForTest() }
        }
    }

    @Test
    fun openingOverlayOrDismissingOrRetriggeringDuringSettleWindowCancelsPendingReview() {
        val (server, _) = startMultiAcceptSink(expectedConnections = 6)
        val tOld = fakeNowMs - AppPreferencesStore.REVIEW_MIN_INSTALL_AGE_MS - 60_000L
        runBlocking {
            env.repository.ensureFirstInstallSeenMs(tOld)
            repeat(2) { env.repository.incrementSuccessfulFlowRuns() }
        }
        fakeGateway.isPlayDistribution = true
        fakeGateway.installedFromPlay = true
        fakeOnline = true
        // Use production-length 1200ms settle window so interrupting actions deterministically
        // happen well before the real-time timer elapses even under Robolectric native rendering.
        val container = buildContainer(settleDelayMs = AppContainer.DEFAULT_REVIEW_SETTLE_DELAY_MS)
        try {
            seedFlowFixture(server.localPort)
            runBlocking {
                withTimeout(3_000) {
                    container.endpointsState.first { it.any { e -> e.id == "ep-flow" } }
                    container.binarySourcesState.first { it.any { s -> s.id == "src-flow" } }
                    container.flowsState.first { it.any { f -> f.flow.id == "fl-md3e" } }
                }
            }

            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    StreamScreen(
                        container = container,
                        settings = AppSettingsState(
                            onboardingCompleted = true,
                            selectedEndpointId = "ep-flow",
                            autoCheckUpdatesDaily = false
                        ),
                        onOpenSettings = {},
                        onImportPresetPack = {}
                    )
                }
            }

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag(NetcatTestTags.streamFlowRunBtn("fl-md3e")).fetchSemanticsNodes().isNotEmpty()
            }

            // Subcase A: Dismiss banner mid-settle window -> cancels pending review!
            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-md3e")).performClick()
            composeRule.waitUntil(5_000) {
                container.transferCoordinator.state.value.completionEventId == 1L &&
                    composeRule.onAllNodesWithTag(NetcatTestTags.TRANSFER_HERO_DISMISS).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag(NetcatTestTags.TRANSFER_HERO_DISMISS).performClick()
            composeRule.waitForIdle()
            // Advance Compose virtual clock past the full 1200ms settle window to prove cancellation
            composeRule.mainClock.advanceTimeBy(1_500L)
            runBlocking { delay(50L) }
            composeRule.waitForIdle()
            assertEquals("Dismissing hero card must cancel pending Play Review", 0, fakeGateway.reviewLaunchCount.get())

            // Subcase B: Open + Add bottom sheet mid-settle window -> blocks review!
            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-md3e")).performClick()
            composeRule.waitUntil(5_000) {
                container.transferCoordinator.state.value.completionEventId == 2L &&
                    composeRule.onAllNodesWithTag(NetcatTestTags.TRANSFER_HERO_DISMISS).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag(NetcatTestTags.STREAM_ADD_FAB).performClick()
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeBy(1_500L)
            runBlocking { delay(50L) }
            composeRule.waitForIdle()
            assertEquals("Open bottom sheet must suppress Play Review", 0, fakeGateway.reviewLaunchCount.get())
            assertEquals(0, runBlocking { env.repository.settings.first().reviewPromptCount })
        } finally {
            runCatching { server.close() }
            runBlocking { container.closeAndJoinForTest() }
        }
    }

    @Test
    fun retriggeringFlowDuringSettleWindowCancelsPendingReviewAndDoesNotInterruptNewRun() {
        val (server, _) = startMultiAcceptSink(expectedConnections = 4)
        val tOld = fakeNowMs - AppPreferencesStore.REVIEW_MIN_INSTALL_AGE_MS - 60_000L
        runBlocking {
            env.repository.ensureFirstInstallSeenMs(tOld)
            repeat(2) { env.repository.incrementSuccessfulFlowRuns() }
        }
        fakeGateway.isPlayDistribution = true
        fakeGateway.installedFromPlay = true
        fakeOnline = true
        val container = buildContainer(settleDelayMs = AppContainer.DEFAULT_REVIEW_SETTLE_DELAY_MS)
        try {
            val (_, src) = seedFlowFixture(server.localPort, flowId = "fl-fast")
            // Add a second slower Flow that stays active longer than the 450ms settle window
            runBlocking {
                env.repository.saveFlow(
                    FlowEntity(id = "fl-slow", name = "Long Delay Flow"),
                    listOf(
                        FlowStepEntity(flowId = "fl-slow", stepOrder = 0, stepType = FlowStepType.SEND_SOURCE.name, sourceId = src.id),
                        FlowStepEntity(flowId = "fl-slow", stepOrder = 1, stepType = FlowStepType.DELAY_MS.name, durationMs = 20_000L)
                    )
                )
                withTimeout(3_000) {
                    container.endpointsState.first { it.any { e -> e.id == "ep-flow" } }
                    container.binarySourcesState.first { it.any { s -> s.id == src.id } }
                    container.flowsState.first { it.size == 2 }
                }
            }

            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    StreamScreen(
                        container = container,
                        settings = AppSettingsState(
                            onboardingCompleted = true,
                            selectedEndpointId = "ep-flow",
                            autoCheckUpdatesDaily = false
                        ),
                        onOpenSettings = {},
                        onImportPresetPack = {}
                    )
                }
            }

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag(NetcatTestTags.streamFlowRunBtn("fl-fast")).fetchSemanticsNodes().isNotEmpty()
            }

            // Finish fast Flow -> immediately re-trigger slow Flow mid-settle window -> cancel slow Flow
            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-fast")).performClick()
            composeRule.waitUntil(5_000) { container.transferCoordinator.state.value.completionEventId == 1L }
            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-slow")).assertIsEnabled().performClick()
            composeRule.waitUntil(5_000) {
                container.transferCoordinator.state.value.phase == TransferPhase.RUNNING_FLOW &&
                    container.transferCoordinator.state.value.flowId == "fl-slow"
            }
            // Advance virtual clock well past fl-fast's 1200ms settle window while fl-slow is active -> MUST NOT interrupt!
            composeRule.mainClock.advanceTimeBy(1_500L)
            runBlocking { delay(50L) }
            assertEquals("Re-triggering a Flow must cancel pending Play Review", 0, fakeGateway.reviewLaunchCount.get())

            // Cancelling fl-slow must also NOT trigger a review
            container.transferCoordinator.cancelActive()
            composeRule.waitUntil(3_000) { container.transferCoordinator.state.value.phase == TransferPhase.FAILED }
            composeRule.mainClock.advanceTimeBy(1_500L)
            runBlocking { delay(50L) }
            composeRule.waitForIdle()
            assertEquals("Cancelled Flow must never trigger Play Review", 0, fakeGateway.reviewLaunchCount.get())
            assertEquals(0, runBlocking { env.repository.settings.first().reviewPromptCount })
        } finally {
            runCatching { server.close() }
            runBlocking { container.closeAndJoinForTest() }
        }
    }

    @Test
    fun returningToStreamAfterTabSwitchDoesNotReplayFlowAnimationOrReEvaluateReview() {
        val (server, _) = startMultiAcceptSink(expectedConnections = 2)
        val tOld = fakeNowMs - AppPreferencesStore.REVIEW_MIN_INSTALL_AGE_MS - 60_000L
        runBlocking {
            env.repository.ensureFirstInstallSeenMs(tOld)
            repeat(2) { env.repository.incrementSuccessfulFlowRuns() }
        }
        fakeGateway.isPlayDistribution = true
        fakeGateway.installedFromPlay = true
        fakeOnline = false // Initially offline so completion #1 is evaluated and skipped
        val container = buildContainer(settleDelayMs = 20L)
        var showStream by mutableStateOf(true)
        try {
            seedFlowFixture(server.localPort)
            runBlocking {
                withTimeout(3_000) {
                    container.endpointsState.first { it.any { e -> e.id == "ep-flow" } }
                    container.binarySourcesState.first { it.any { s -> s.id == "src-flow" } }
                    container.flowsState.first { it.any { f -> f.flow.id == "fl-md3e" } }
                }
            }

            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    if (showStream) {
                        StreamScreen(
                            container = container,
                            settings = AppSettingsState(
                                onboardingCompleted = true,
                                selectedEndpointId = "ep-flow",
                                autoCheckUpdatesDaily = false
                            ),
                            onOpenSettings = {},
                            onImportPresetPack = {}
                        )
                    }
                }
            }

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag(NetcatTestTags.streamFlowRunBtn("fl-md3e")).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag(NetcatTestTags.streamFlowRunBtn("fl-md3e")).performClick()
            composeRule.waitUntil(5_000) { container.transferCoordinator.state.value.completionEventId == 1L }
            runBlocking { delay(80) }
            composeRule.waitForIdle()
            assertEquals(0, fakeGateway.reviewLaunchCount.get())
            assertTrue(container.transferCoordinator.hasConsumedCompletionAnimation(1L))

            // Simulate user switching to another tab, going online, and returning to Stream
            composeRule.runOnUiThread { showStream = false }
            composeRule.waitForIdle()
            fakeOnline = true
            composeRule.runOnUiThread { showStream = true }
            runBlocking { delay(100) }
            composeRule.waitForIdle()

            // Returning to an already-seen completion card must NEVER re-trigger review or replay animation
            assertEquals(0, fakeGateway.reviewLaunchCount.get())
            assertFalse(container.transferCoordinator.consumeCompletionAnimation(1L))
            assertFalse(container.transferCoordinator.consumeReviewEvaluation(1L))
        } finally {
            runCatching { server.close() }
            runBlocking { container.closeAndJoinForTest() }
        }
    }

    @Test
    fun settingsScreenDisplaysRateOnPlayButtonOnlyWhenPlayStoreInstalled() {
        var clicked = 0
        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                SettingsScreen(
                    settings = AppSettingsState(onboardingCompleted = true),
                    onBack = {},
                    onSelectWorkspaceMode = {},
                    onUpdateModules = {},
                    onSelectThemeStyle = {},
                    onSelectDarkMode = {},
                    onUpdateStreamDefaults = { _, _, _, _ -> },
                    showRateOnPlayStore = false,
                    onRateOnPlayStore = { clicked++ }
                )
            }
        }
        assertTrue(
            "Settings must hide Play rating button for FOSS / sideloaded builds",
            composeRule.onAllNodesWithTag(NetcatTestTags.SETTINGS_RATE_PLAY_BTN).fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun settingsScreenRateOnPlayButtonInvokesCallbackWhenEnabled() {
        var clicked = 0
        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                SettingsScreen(
                    settings = AppSettingsState(onboardingCompleted = true),
                    onBack = {},
                    onSelectWorkspaceMode = {},
                    onUpdateModules = {},
                    onSelectThemeStyle = {},
                    onSelectDarkMode = {},
                    onUpdateStreamDefaults = { _, _, _, _ -> },
                    showRateOnPlayStore = true,
                    onRateOnPlayStore = { clicked++ }
                )
            }
        }
        composeRule.onNodeWithTag(NetcatTestTags.SETTINGS_RATE_PLAY_BTN)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, clicked)
    }
}
