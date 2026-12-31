package org.mewx.nc

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.data.prefs.EnabledModules
import org.mewx.nc.data.prefs.WorkspaceMode
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.testing.EngineTestBuilders
import org.mewx.nc.engine.testing.LoopbackTestServers
import org.mewx.nc.testing.TestAppRule
import org.mewx.nc.ui.NetcatTestTags
import org.mewx.nc.ui.share.IncomingShareSheet
import org.mewx.nc.ui.stream.TransferPhase
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class MainActivityRobolectricTest {

    @get:Rule(order = 0)
    val env = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    private fun seedCompletedOnboarding(selectedEndpointId: String? = null) = runBlocking {
        env.repository.completeOnboarding(
            workspaceMode = WorkspaceMode.PRO,
            modules = EnabledModules(listenEnabled = true, terminalEnabled = true),
            style = AppThemeStyle.DEEP_COBALT,
            darkMode = DarkModePreference.SYSTEM
        )
        selectedEndpointId?.let { env.repository.setSelectedEndpointId(it) }
        withTimeout(3_000) {
            env.container.loadedSettingsState.first { it?.onboardingCompleted == true }
        }
    }

    @Test
    fun returningUserSkipsOnboardingAndBackHandlerNavigatesSettingsAndTabs() {
        seedCompletedOnboarding()

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val streamTitle = env.app.getString(R.string.nav_stream)
            val hostsTitle = env.app.getString(R.string.nav_hosts)
            val settingsDesc = env.app.getString(R.string.action_settings)
            val onboardingStart = env.app.getString(R.string.onboarding_start)

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText(hostsTitle).fetchSemanticsNodes().isNotEmpty()
            }
            // Onboarding screen must NOT be rendered for returning users
            assertTrue(composeRule.onAllNodesWithText(onboardingStart).fetchSemanticsNodes().isEmpty())

            // Navigate to Hosts tab, then back press returns to Stream
            composeRule.onNodeWithText(hostsTitle).performClick()
            composeRule.waitForIdle()
            controller.get().onBackPressedDispatcher.onBackPressed()
            composeRule.waitForIdle()
            composeRule.onNodeWithText(streamTitle).assertIsDisplayed()

            // Open Settings, then back press closes Settings cleanly
            composeRule.onNodeWithContentDescription(settingsDesc).performClick()
            composeRule.waitUntil(3_000) {
                composeRule.onAllNodesWithText(env.app.getString(R.string.settings_section_about))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            controller.get().onBackPressedDispatcher.onBackPressed()
            composeRule.waitForIdle()
            composeRule.onNodeWithText(hostsTitle).assertIsDisplayed()
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun coldActionSendOpensShareSheetDefaultsToSelectedEndpointStreamsOverLoopbackAndClearsIntent() {
        val payload = EngineTestBuilders.elfBytes("SHARED_COLD_ELF")
        val sharedFile = File(env.tempDir, "shared_cold.elf").apply { writeBytes(payload) }

        LoopbackTestServers.SingleShotTcpReceiver().use { server ->
            // Seed 8 endpoints (>6 to prove no .take(6) truncation!) and select #7
            runBlocking {
                for (i in 1..8) {
                    env.repository.saveEndpoint(
                        EndpointEntity(
                            id = "ep-$i",
                            name = "Target $i",
                            host = "127.0.0.1",
                            port = if (i == 7) server.port else 9000 + i,
                            bindToWifiLan = false,
                            readReplyTimeoutMs = 0,
                            sortOrder = i
                        )
                    )
                }
            }
            seedCompletedOnboarding(selectedEndpointId = "ep-7")
            runBlocking { withTimeout(3_000) { env.container.endpointsState.first { it.size == 8 } } }

            val intent = Intent(env.app, MainActivity::class.java).apply {
                action = Intent.ACTION_SEND
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, Uri.fromFile(sharedFile))
            }
            val controller = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
            try {
                composeRule.waitUntil(5_000) {
                    composeRule.onAllNodesWithText("shared_cold.elf").fetchSemanticsNodes().isNotEmpty()
                }
                // 8th endpoint chip must be reachable in LazyRow (proves >6 endpoints are NOT truncated!)
                composeRule.onNodeWithTag(NetcatTestTags.SHARE_SHEET_ENDPOINTS_ROW)
                    .performScrollToNode(hasTestTag(NetcatTestTags.shareEndpointChip("ep-8")))
                composeRule.onNodeWithTag(NetcatTestTags.shareEndpointChip("ep-8")).assertIsDisplayed()
                // Selected endpoint #7 should be active by default — tap Stream Now directly
                composeRule.onNodeWithTag(NetcatTestTags.SHARE_SHEET_STREAM_BTN).assertIsEnabled().performClick()

                val completed = runBlocking {
                    withTimeout(5_000) {
                        env.container.transferCoordinator.state.first {
                            it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED
                        }
                    }
                }
                assertEquals(TransferPhase.COMPLETED, completed.phase)
                assertEquals(
                    HexCodec.sha256Hex(payload),
                    HexCodec.sha256Hex(runBlocking { withTimeout(3_000) { server.receivedBytes.await() } })
                )
                // Activity intent must be cleared so subsequent config changes cannot replay ACTION_SEND
                assertNotEquals(Intent.ACTION_SEND, controller.get().intent?.action)
            } finally {
                controller.destroy()
            }
        }
    }

    @Test
    fun warmOnNewIntentClipDataSaveToSourcesPersistsAppManagedCopySurvivingOriginalDeletion() {
        seedCompletedOnboarding()
        val payload = EngineTestBuilders.elfBytes("SHARED_CLIPDATA_PERSIST")
        val tempOriginal = File(env.tempDir, "ephemeral_share.elf").apply { writeBytes(payload) }

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText(env.app.getString(R.string.nav_hosts))
                    .fetchSemanticsNodes().isNotEmpty()
            }

            // Deliver warm ACTION_SEND via ClipData ONLY (no EXTRA_STREAM)
            val clipIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                clipData = ClipData.newRawUri("payload", Uri.fromFile(tempOriginal))
            }
            controller.newIntent(clipIntent)

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("ephemeral_share.elf").fetchSemanticsNodes().isNotEmpty()
            }
            // Empty endpoints -> Stream Now must be disabled, Save to Sources enabled
            composeRule.onNodeWithTag(NetcatTestTags.SHARE_SHEET_STREAM_BTN).assertIsNotEnabled()
            composeRule.onNodeWithTag(NetcatTestTags.SHARE_SHEET_SAVE_BTN).assertIsEnabled().performClick()

            val saved = runBlocking {
                withTimeout(5_000) {
                    env.repository.binarySources.first { it.isNotEmpty() }.single()
                }
            }
            assertEquals("ephemeral_share.elf", saved.resolvedFileName)
            assertEquals(HexCodec.sha256Hex(payload), saved.sha256Hex)
            assertNotNull(saved.cachedBlobPath)
            val copiedFile = File(saved.cachedBlobPath!!)
            assertTrue("Saved shared copy must exist inside app storage", copiedFile.isFile)
            assertTrue("Saved copy must be under storageRootDir for automatic cleanup", copiedFile.absolutePath.startsWith(env.storageRootDir.absolutePath))

            // Delete the original external temp file (simulating FileProvider permission revocation on restart)
            assertTrue(tempOriginal.delete())

            // Verify the saved source STILL streams cleanly over loopback TCP!
            LoopbackTestServers.SingleShotTcpReceiver().use { server ->
                val ep = EndpointEntity(id = "ep-1", name = "PS5", host = "127.0.0.1", port = server.port, bindToWifiLan = false, readReplyTimeoutMs = 0)
                env.container.transferCoordinator.sendBinarySource(ep, saved)
                val done = runBlocking {
                    withTimeout(5_000) {
                        env.container.transferCoordinator.state.first {
                            it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED
                        }
                    }
                }
                assertEquals(TransferPhase.COMPLETED, done.phase)
                assertEquals(
                    HexCodec.sha256Hex(payload),
                    HexCodec.sha256Hex(runBlocking { withTimeout(3_000) { server.receivedBytes.await() } })
                )
            }
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun actionSendIgnoredWhenLaunchedFromHistoryOrRecreatedWithSavedInstanceState() {
        seedCompletedOnboarding()
        val sharedFile = File(env.tempDir, "stale_history.elf").apply { writeBytes("STALE".toByteArray()) }

        // 1. FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY must be ignored
        val historyIntent = Intent(env.app, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "application/octet-stream"
            flags = Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY
            putExtra(Intent.EXTRA_STREAM, Uri.fromFile(sharedFile))
        }
        val historyController = Robolectric.buildActivity(MainActivity::class.java, historyIntent).setup()
        try {
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText(env.app.getString(R.string.nav_hosts))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(
                "Share sheet must NOT reopen when launched from Recents history",
                composeRule.onAllNodesWithText("stale_history.elf").fetchSemanticsNodes().isEmpty()
            )
        } finally {
            historyController.destroy()
        }

        // 2. Recreating with non-null savedInstanceState must NOT replay ACTION_SEND
        val freshIntent = Intent(env.app, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, Uri.fromFile(sharedFile))
        }
        val recreatedController = Robolectric.buildActivity(MainActivity::class.java, freshIntent)
            .create(Bundle().apply { putBoolean("restored", true) })
            .start()
            .resume()
            .visible()
        try {
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText(env.app.getString(R.string.nav_hosts))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(
                "Share sheet must NOT replay on config-change recreation",
                composeRule.onAllNodesWithText("stale_history.elf").fetchSemanticsNodes().isEmpty()
            )
        } finally {
            recreatedController.destroy()
        }
    }

    @Test
    @Config(sdk = [32])
    fun actionSendExtraStreamWorksOnPreApi33FallbackPath() {
        seedCompletedOnboarding()
        val sharedFile = File(env.tempDir, "legacy_api32.bin").apply { writeBytes("LEGACY32".toByteArray()) }
        val intent = Intent(env.app, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, Uri.fromFile(sharedFile))
        }
        val controller = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        try {
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("legacy_api32.bin").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("legacy_api32.bin").assertIsDisplayed()
        } finally {
            controller.destroy()
        }
    }
}
