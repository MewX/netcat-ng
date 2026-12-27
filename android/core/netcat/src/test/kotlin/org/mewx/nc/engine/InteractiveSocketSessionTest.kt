package org.mewx.nc.engine

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InteractiveSocketSessionTest {

    @Test
    fun tcpClientAndServerExchangeTextAndHexWithAutoReply() = runBlocking {
        val summaries = mutableListOf<TerminalSessionSummary>()
        val server = InteractiveSocketSession(maxEntries = 100)
        val client = InteractiveSocketSession(maxEntries = 100, onSessionEnded = { summaries += it })
        try {
            server.startTcpServer(port = 0, autoReplyBytes = "PONG\n".toByteArray(), allowEphemeralZero = true)
            val listenSnap = withTimeout(3_000) {
                server.snapshot.first { it.state == SessionState.LISTENING && it.boundPort > 0 }
            }

            client.connectTcp("127.0.0.1", listenSnap.boundPort, bindToWifiLan = false)
            withTimeout(3_000) {
                client.snapshot.first { it.state == SessionState.CONNECTED }
            }

            assertTrue(client.sendText("PING", LineEnding.LF).isSuccess)
            val afterPong = withTimeout(3_000) {
                client.snapshot.first { snap -> snap.entries.any { it.direction == EntryDirection.RX && it.utf8Text == "PONG\n" } }
            }
            assertEquals(5L, afterPong.txBytes)
            assertEquals(5L, afterPong.rxBytes)

            assertTrue(client.sendHex("DE AD BE EF").isSuccess)
            val serverSeenHex = withTimeout(3_000) {
                server.snapshot.first { snap -> snap.entries.any { it.direction == EntryDirection.RX && it.hexText == "de ad be ef" } }
            }
            assertTrue(serverSeenHex.rxBytes >= 9L)

            // Disconnecting emits exactly one session summary with accurate TX/RX byte counts
            client.disconnect()
            client.disconnect() // second disconnect must NOT emit duplicate summary
            assertEquals(1, summaries.size)
            assertEquals("127.0.0.1", summaries[0].host)
            assertEquals(listenSnap.boundPort, summaries[0].port)
            assertEquals(9L, summaries[0].txBytes)
            assertTrue(summaries[0].rxBytes >= 5L)
            assertTrue(summaries[0].succeeded)
        } finally {
            client.close()
            server.close()
        }
    }

    @Test
    fun udpClientAndServerRoundTripAndRingBufferCapsEntries() = runBlocking {
        val server = InteractiveSocketSession(maxEntries = 5)
        val client = InteractiveSocketSession(maxEntries = 5)
        try {
            server.startUdpServer(port = 0, autoReplyBytes = "ACK".toByteArray(), allowEphemeralZero = true)
            val listenSnap = withTimeout(3_000) {
                server.snapshot.first { it.state == SessionState.LISTENING && it.boundPort > 0 }
            }

            client.startUdpClient("127.0.0.1", listenSnap.boundPort)
            withTimeout(3_000) {
                client.snapshot.first { it.state == SessionState.CONNECTED }
            }

            repeat(8) { i ->
                assertTrue(client.sendText("MSG_$i", LineEnding.NONE).isSuccess)
                delay(20L)
            }

            val finalClientSnap = withTimeout(3_000) {
                client.snapshot.first { it.rxBytes >= 3L }
            }
            assertTrue("Ring buffer should cap entries at 5", finalClientSnap.entries.size <= 5)
            assertTrue(finalClientSnap.txBytes >= 40L)
        } finally {
            client.close()
            server.close()
        }
    }
}
