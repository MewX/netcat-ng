package org.mewx.nc.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.random.Random

class RawTcpFileSenderTest {

    @Test
    fun streamsTwoMiBWithHalfCloseAndCapturesPeerReply() = runBlocking {
        val payload = Random(42).nextBytes(2 * 1024 * 1024)
        val expectedSha = HexCodec.sha256Hex(payload)
        val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val port = server.localPort

        val serverJob = async(Dispatchers.IO) {
            server.use { ss ->
                ss.accept().use { sock ->
                    val received = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    val inp = sock.getInputStream()
                    // Server reads strictly until client sends TCP FIN (shutdownOutput)
                    while (true) {
                        val n = inp.read(buf)
                        if (n == -1) break
                        received.write(buf, 0, n)
                    }
                    val reply = "OK ${received.size()}\n".toByteArray(Charsets.UTF_8)
                    sock.getOutputStream().write(reply)
                    sock.getOutputStream().flush()
                    received.toByteArray()
                }
            }
        }

        val sender = RawTcpFileSender()
        val events = sender.sendStream(
            config = TcpSendConfig(
                host = "127.0.0.1",
                port = port,
                halfCloseOnEof = true,
                readReplyTimeoutMs = 2_000,
                bindToWifiLan = false
            ),
            totalBytes = payload.size.toLong(),
            openInputStream = { ByteArrayInputStream(payload) }
        ).toList()

        val receivedBytes = serverJob.await()
        val completed = events.filterIsInstance<TransferEvent.Completed>().single()

        assertArrayEquals(payload, receivedBytes)
        assertEquals(payload.size.toLong(), completed.bytesSent)
        assertEquals(expectedSha, completed.sha256Hex)
        assertEquals("OK ${payload.size}\n", completed.replyBytes.toString(Charsets.UTF_8))
        assertTrue(events.any { it is TransferEvent.WaitingReply })
    }

    @Test
    fun waitForPortReusesFirstAcceptedSocketForSingleShotListener() = runBlocking {
        // Reserve an ephemeral port then close it so the port starts closed
        val reservedPort = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
        val payload = "ELF_HEADER_TEST_BYTES_1234567890".repeat(128).toByteArray(Charsets.UTF_8)

        val delayedSingleShotServer = async(Dispatchers.IO) {
            delay(350L)
            ServerSocket(reservedPort, 1, InetAddress.getLoopbackAddress()).use { ss ->
                // Accepts ONLY ONCE (identical to single-shot `nc -l`)
                ss.accept().use { sock ->
                    sock.getInputStream().readBytes()
                }
            }
        }

        val sender = RawTcpFileSender()
        val events = sender.sendStream(
            config = TcpSendConfig(
                host = "127.0.0.1",
                port = reservedPort,
                halfCloseOnEof = true,
                readReplyTimeoutMs = 0,
                waitForPortTimeoutSec = 5,
                waitForPortPollIntervalMs = 100L,
                bindToWifiLan = false
            ),
            totalBytes = payload.size.toLong(),
            openInputStream = { ByteArrayInputStream(payload) }
        ).toList()

        val received = delayedSingleShotServer.await()
        val completed = events.filterIsInstance<TransferEvent.Completed>().single()

        assertTrue(events.any { it is TransferEvent.WaitingForPort })
        assertArrayEquals(payload, received)
        assertEquals(HexCodec.sha256Hex(payload), completed.sha256Hex)
    }

    @Test
    fun probePortDistinguishesReachableAndUnreachable() = runBlocking {
        val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val openPort = server.localPort
        val acceptJob = async(Dispatchers.IO) {
            server.use { ss -> runCatching { ss.accept().close() } }
        }

        val sender = RawTcpFileSender()
        val reachable = sender.probePort("127.0.0.1", openPort, timeoutMs = 1_000, bindToWifiLan = false)
        acceptJob.await()
        assertTrue(reachable is ProbeResult.Reachable)
        assertTrue((reachable as ProbeResult.Reachable).rttMs >= 1L)

        // Now server is closed -> probe should report Unreachable
        val unreachable = sender.probePort("127.0.0.1", openPort, timeoutMs = 300, bindToWifiLan = false)
        assertTrue(unreachable is ProbeResult.Unreachable)
    }
}
