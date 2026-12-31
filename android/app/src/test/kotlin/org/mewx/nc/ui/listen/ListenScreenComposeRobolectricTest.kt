package org.mewx.nc.ui.listen

import android.content.ClipboardManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.R
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.testing.TestAppRule
import org.mewx.nc.ui.NetcatTestTags
import org.mewx.nc.ui.theme.NetcatNgTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class ListenScreenComposeRobolectricTest {

    @get:Rule(order = 0)
    val env = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @Test
    fun portValidationCopyCommandAndQrDialogWorkCleanly() {
        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                ListenScreen(container = env.container, onOpenSettings = {})
            }
        }

        // Privileged port (< 1024) shows error and disables start
        composeRule.onNodeWithTag(NetcatTestTags.LISTEN_PORT_INPUT).performTextClearance()
        composeRule.onNodeWithTag(NetcatTestTags.LISTEN_PORT_INPUT).performTextInput("80")
        composeRule.onNodeWithText(env.app.getString(R.string.listen_port_err_privileged)).assertIsDisplayed()
        composeRule.onNodeWithTag(NetcatTestTags.LISTEN_START_STOP_BTN).performScrollTo().assertIsNotEnabled()

        // Out-of-range port (> 65535) shows range error
        composeRule.onNodeWithTag(NetcatTestTags.LISTEN_PORT_INPUT).performScrollTo().performTextClearance()
        composeRule.onNodeWithTag(NetcatTestTags.LISTEN_PORT_INPUT).performTextInput("70000")
        composeRule.onNodeWithText(env.app.getString(R.string.listen_port_err_range)).assertIsDisplayed()

        // Valid port -> Copy command copies nc command to clipboard & QR dialog opens cleanly
        composeRule.onNodeWithTag(NetcatTestTags.LISTEN_PORT_INPUT).performTextClearance()
        composeRule.onNodeWithTag(NetcatTestTags.LISTEN_PORT_INPUT).performTextInput("9123")
        composeRule.onNodeWithTag(NetcatTestTags.LISTEN_COPY_CMD_BTN).performScrollTo().performClick()
        val cm = env.app.getSystemService(ClipboardManager::class.java)
        val copied = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue("Expected copied nc command with port 9123, got: $copied", copied.contains("9123"))

        composeRule.onNodeWithTag(NetcatTestTags.LISTEN_QR_BTN).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(env.app.getString(R.string.listen_qr_title)).assertIsDisplayed()
        composeRule.onNodeWithText(env.app.getString(R.string.action_close)).performClick()
    }

    @Test
    fun tcpServerModeReceivesLoopbackClientMessageAndSendsAutoReply() {
        val port = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                ListenScreen(container = env.container, onOpenSettings = {})
            }
        }

        // Switch to TCP/UDP Server mode, set ephemeral port & auto-reply, and start server
        composeRule.onNodeWithText(env.app.getString(R.string.listen_tab_server)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(NetcatTestTags.LISTEN_PORT_INPUT).performTextClearance()
        composeRule.onNodeWithTag(NetcatTestTags.LISTEN_PORT_INPUT).performTextInput(port.toString())
        composeRule.onNodeWithText(env.app.getString(R.string.listen_auto_reply_label)).performScrollTo().performTextInput("PONG")
        composeRule.onNodeWithText(env.app.getString(R.string.listen_start_server)).performScrollTo().assertIsEnabled().performClick()

        val stopLabel = env.app.getString(R.string.listen_stop_server, port)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(stopLabel).fetchSemanticsNodes().isNotEmpty()
        }

        // Connect a real loopback TCP client, send "HELLO_SRV\n", read "PONG" auto-reply
        val replyFromServer = CompletableDeferred<String>()
        val clientThread = thread(isDaemon = true) {
            runCatching {
                Socket(InetAddress.getLoopbackAddress(), port).use { sock ->
                    sock.soTimeout = 3_000
                    sock.getOutputStream().write("HELLO_SRV\n".toByteArray(Charsets.UTF_8))
                    sock.getOutputStream().flush()
                    val buf = ByteArray(64)
                    val n = sock.getInputStream().read(buf)
                    replyFromServer.complete(if (n > 0) String(buf, 0, n, Charsets.UTF_8) else "")
                }
            }.onFailure { replyFromServer.completeExceptionally(it) }
        }

        val reply = runBlocking { withTimeout(5_000) { replyFromServer.await() } }
        assertEquals("PONG", reply)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("HELLO_SRV", substring = true).fetchSemanticsNodes().isNotEmpty()
        }

        // Stop server cleanly
        composeRule.onNodeWithText(stopLabel).performScrollTo().performClick()
        composeRule.waitUntil(3_000) {
            composeRule.onAllNodesWithText(env.app.getString(R.string.listen_start_server)).fetchSemanticsNodes().isNotEmpty()
        }
        clientThread.join(1_000)
    }
}
