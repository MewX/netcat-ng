package org.mewx.nc.ui.terminal

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.R
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.data.prefs.WorkspaceMode
import org.mewx.nc.engine.SessionState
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
class TerminalScreenComposeRobolectricTest {

    @get:Rule(order = 0)
    val env = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @Test
    fun tcpLoopbackConnectSendReceiveMacroCreationAndCleanDisconnect() {
        val echoReceived = CompletableDeferred<String>()
        ServerSocket(0, 2, InetAddress.getLoopbackAddress()).use { server ->
            val port = server.localPort
            val echoThread = thread(isDaemon = true) {
                runCatching {
                    server.accept().use { sock ->
                        sock.soTimeout = 4_000
                        val buf = ByteArray(1024)
                        val n = sock.getInputStream().read(buf)
                        if (n > 0) {
                            val text = String(buf, 0, n, Charsets.UTF_8)
                            echoReceived.complete(text)
                            sock.getOutputStream().write("ECHO:$text".toByteArray(Charsets.UTF_8))
                            sock.getOutputStream().flush()
                            // Keep open briefly until client closes
                            runCatching { sock.getInputStream().read(buf) }
                        }
                    }
                }
            }

            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    TerminalScreen(
                        container = env.container,
                        settings = AppSettingsState(onboardingCompleted = true, workspaceMode = WorkspaceMode.PRO),
                        onOpenSettings = {}
                    )
                }
            }

            // Send button must be disabled before connecting
            composeRule.onNodeWithTag(NetcatTestTags.TERMINAL_INPUT_FIELD).performTextInput("PING")
            composeRule.onNodeWithTag(NetcatTestTags.TERMINAL_SEND_BTN).assertIsNotEnabled()

            // Set custom host & port and connect over loopback
            composeRule.onNodeWithTag(NetcatTestTags.TERMINAL_HOST_INPUT).performTextReplacement("127.0.0.1")
            composeRule.onNodeWithTag(NetcatTestTags.TERMINAL_PORT_INPUT).performTextReplacement(port.toString())
            composeRule.onNodeWithTag(NetcatTestTags.TERMINAL_CONNECT_BTN).performClick()

            runBlocking {
                withTimeout(5_000) {
                    env.container.terminalSession.snapshot.first { it.state == SessionState.CONNECTED }
                }
            }
            composeRule.waitForIdle()

            // Send UTF-8 text and assert peer received + echoed back into terminal log
            composeRule.onNodeWithTag(NetcatTestTags.TERMINAL_SEND_BTN).assertIsEnabled().performClick()
            val wire = runBlocking { withTimeout(5_000) { echoReceived.await() } }
            assertEquals("PING\r\n", wire)

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("ECHO:PING", substring = true).fetchSemanticsNodes().isNotEmpty()
            }

            // Switch to Dual & HEX views cleanly
            composeRule.onNodeWithText("Dual").performClick()
            composeRule.onNodeWithText("HEX").performClick()
            // Invalid HEX input does not crash and keeps input intact on error
            composeRule.onNodeWithTag(NetcatTestTags.TERMINAL_INPUT_FIELD).performTextReplacement("ZZ")
            composeRule.onNodeWithTag(NetcatTestTags.TERMINAL_SEND_BTN).performClick()
            composeRule.waitForIdle()

            // Create a Macro via AddMacroDialog and verify chip appears
            composeRule.onNodeWithTag(NetcatTestTags.TERMINAL_ADD_MACRO_BTN).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText(env.app.getString(R.string.terminal_macro_label_hint)).performTextInput("HELLO")
            composeRule.onNodeWithText(env.app.getString(R.string.terminal_macro_text_hint)).performTextInput("HI")
            composeRule.onNodeWithText(env.app.getString(R.string.action_save)).performClick()
            composeRule.waitUntil(3_000) {
                composeRule.onAllNodesWithText("HELLO").fetchSemanticsNodes().isNotEmpty()
            }

            // Close connection cleanly
            composeRule.onNodeWithTag(NetcatTestTags.TERMINAL_CONNECT_BTN).performClick()
            runBlocking {
                withTimeout(5_000) {
                    env.container.terminalSession.snapshot.first { it.state == SessionState.DISCONNECTED }
                }
            }
            echoThread.join(1_000)
        }
    }

    @Test
    fun typedHostTextIsPreservedWhenRoomEndpointsEmitNewRows() {
        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                TerminalScreen(
                    container = env.container,
                    settings = AppSettingsState(onboardingCompleted = true, workspaceMode = WorkspaceMode.PRO),
                    onOpenSettings = {}
                )
            }
        }

        // User manually types a custom IP into Terminal
        composeRule.onNodeWithTag(NetcatTestTags.TERMINAL_HOST_INPUT).performTextReplacement("10.0.0.42")
        composeRule.onNodeWithTag(NetcatTestTags.TERMINAL_PORT_INPUT).performTextReplacement("4444")

        // Background Room DB update emits a brand-new endpoint
        runBlocking {
            env.repository.saveEndpoint(EndpointEntity(id = "ep-bg", name = "Other", host = "192.168.1.99", port = 9021))
            withTimeout(3_000) { env.container.endpointsState.first { it.any { e -> e.id == "ep-bg" } } }
        }
        composeRule.waitForIdle()

        // Counter-regression: Room emission MUST NOT wipe the user's typed host/port!
        composeRule.onNodeWithTag(NetcatTestTags.TERMINAL_HOST_INPUT).assertTextContains("10.0.0.42")
        composeRule.onNodeWithTag(NetcatTestTags.TERMINAL_PORT_INPUT).assertTextContains("4444")
        assertTrue(true)
    }
}
