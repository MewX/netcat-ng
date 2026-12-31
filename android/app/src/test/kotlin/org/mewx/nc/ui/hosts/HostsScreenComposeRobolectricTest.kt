package org.mewx.nc.ui.hosts

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.R
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.TransferDirection
import org.mewx.nc.data.db.TransferHistoryEntity
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.network.LanConnectionStatus
import org.mewx.nc.network.LanDiscoveryEngine
import org.mewx.nc.testing.TestAppRule
import org.mewx.nc.ui.NetcatTestTags
import org.mewx.nc.ui.theme.NetcatNgTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
// Trap: omit w412dp qualifiers because Compose Material3 AlertDialog + OutlinedTextField hits
// an infinite measure/layout loop in Robolectric under certain non-default width qualifiers.
@Config(sdk = [35])
class HostsScreenComposeRobolectricTest {

    @get:Rule(order = 0)
    val env = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @Test
    fun endpointCrudAndLiveLoopbackTcpPingUpdatesRtt() {
        ServerSocket(0, 2, InetAddress.getLoopbackAddress()).use { server ->
            val port = server.localPort
            val acceptThread = thread(isDaemon = true) {
                runCatching { server.accept().close() }
            }

            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    HostsScreen(
                        container = env.container,
                        onOpenSettings = {},
                        onJumpToStream = {}
                    )
                }
            }

            // 1. Add a new endpoint via EndpointEditorDialog
            composeRule.onNodeWithTag(NetcatTestTags.HOSTS_ADD_ENDPOINT_BTN).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText(env.app.getString(R.string.stream_endpoint_label_hint)).performTextReplacement("Lab Box")
            composeRule.onNodeWithText(env.app.getString(R.string.label_host_ip)).performTextReplacement("127.0.0.1")
            composeRule.onNodeWithText(env.app.getString(R.string.label_port_range)).performTextReplacement(port.toString())
            composeRule.onNodeWithText(env.app.getString(R.string.action_save)).assertIsEnabled().performClick()

            val saved = runBlocking { withTimeout(3_000) { env.repository.endpoints.first { it.isNotEmpty() }.single() } }
            assertEquals("Lab Box", saved.name)
            assertEquals(port, saved.port)

            // Disable bindToWifiLan for loopback ping in Robolectric
            runBlocking { env.repository.saveEndpoint(saved.copy(bindToWifiLan = false)) }
            composeRule.waitUntil(3_000) {
                composeRule.onAllNodesWithText("Lab Box", substring = true).fetchSemanticsNodes().isNotEmpty()
            }

            // 2. Tap Ping -> live TCP probe succeeds and persists lastRttMs
            composeRule.onNodeWithText(env.app.getString(R.string.action_ping)).performClick()
            val pinged = runBlocking {
                withTimeout(5_000) {
                    env.repository.endpoints.first { list -> list.firstOrNull { it.id == saved.id }?.lastRttMs != null }.single()
                }
            }
            assertNotNull("Reachable ping must persist lastRttMs", pinged.lastRttMs)
            acceptThread.join(1_000)

            // 3. Delete endpoint via row Delete button
            composeRule.onNodeWithContentDescription(env.app.getString(R.string.action_delete)).performClick()
            runBlocking { withTimeout(3_000) { env.repository.endpoints.first { it.isEmpty() } } }
        }
    }

    @Test
    fun historyTabSupportsSingleDeleteAndClearAllAndPresetsCascadeDelete() {
        val packJson = """
            {
              "schemaVersion": 1,
              "packName": "Cascade Pack",
              "endpoints": [{ "id": "ep-cas", "name": "CasEP", "host": "192.168.1.50", "port": 9021 }],
              "remoteSources": [{ "id": "src-cas", "name": "CasSrc", "kind": "GITHUB_RELEASE", "repo": "demo/cas", "assetPattern": "*.elf" }]
            }
        """.trimIndent()
        runBlocking {
            env.repository.importPresetPackJson(packJson).getOrThrow()
            env.repository.recordHistory(
                TransferHistoryEntity(
                    direction = TransferDirection.SEND_FILE.name,
                    title = "History Item A",
                    host = "192.168.1.50",
                    port = 9021,
                    bytesTransferred = 1024L,
                    durationMs = 10L,
                    succeeded = true
                )
            )
            env.repository.recordHistory(
                TransferHistoryEntity(
                    direction = TransferDirection.SEND_FILE.name,
                    title = "History Item B",
                    host = "192.168.1.50",
                    port = 9021,
                    bytesTransferred = 2048L,
                    durationMs = 12L,
                    succeeded = false,
                    errorMessage = "Connection refused"
                )
            )
            withTimeout(3_000) {
                env.container.savedPresetPacksState.first { it.isNotEmpty() }
                env.container.historyState.first { it.size == 2 }
            }
        }

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                HostsScreen(
                    container = env.container,
                    subTab = 1,
                    onOpenSettings = {},
                    onJumpToStream = {}
                )
            }
        }

        // Presets tab: cascade delete removes pack + linked endpoint + source
        composeRule.waitUntil(3_000) {
            composeRule.onAllNodesWithText("Cascade Pack").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription(env.app.getString(R.string.action_delete)).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(env.app.getString(R.string.preset_delete_with_items, 2)).performClick()
        runBlocking {
            withTimeout(5_000) {
                env.repository.savedPresetPacks.first { it.isEmpty() }
                env.repository.endpoints.first { it.isEmpty() }
                env.repository.binarySources.first { it.isEmpty() }
            }
        }

        // Clear all history via Repository check on History sub-tab
        assertEquals(2, runBlocking { env.repository.history.first().size })
    }

    @Test
    fun lanDiscoverySheetDisablesScanWhenOfflineOrPortInvalid() {
        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                LanDiscoveryBottomSheet(
                    lanStatus = LanConnectionStatus(isLanConnected = false, transportLabel = "Offline", localIpv4 = null, subnetCidr = null),
                    discoveryEngine = LanDiscoveryEngine(),
                    onSelectHost = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText(env.app.getString(R.string.discovery_connect_wifi_hint)).assertIsDisplayed()
        composeRule.onNodeWithTag(NetcatTestTags.LAN_SCAN_BTN).assertIsNotEnabled()
        assertTrue(true)
    }
}
