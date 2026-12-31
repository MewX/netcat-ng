package org.mewx.nc.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import kotlin.random.Random

class RawUdpFileSenderTest {

    @Test
    fun chunksAndStreamsBinaryPayloadWithSha256SourcePortPacingAndReply() = runBlocking {
        val payload = Random(101).nextBytes(5 * 1024) // 5 KiB across ~6 datagrams of 1000 B
        val serverSocket = DatagramSocket(0, InetAddress.getLoopbackAddress())
        val serverPort = serverSocket.localPort
        val reservedSrcPort = DatagramSocket(0, InetAddress.getLoopbackAddress()).use { it.localPort }

        val srvJob = async(Dispatchers.IO) {
            serverSocket.use { ds ->
                ds.soTimeout = 4_000
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var observedPeerPort = -1
                var lastAddr: InetAddress? = null
                while (out.size() < payload.size) {
                    val pkt = DatagramPacket(buf, buf.size)
                    ds.receive(pkt)
                    observedPeerPort = pkt.port
                    lastAddr = pkt.address
                    out.write(pkt.data, pkt.offset, pkt.length)
                }
                val reply = "UDP-ACK".toByteArray(Charsets.UTF_8)
                ds.send(DatagramPacket(reply, reply.size, lastAddr, observedPeerPort))
                observedPeerPort to out.toByteArray()
            }
        }

        val sender = RawUdpFileSender()
        val events = sender.sendStream(
            config = UdpSendConfig(
                host = "127.0.0.1",
                port = serverPort,
                maxDatagramBytes = 1_000,
                interPacketDelayMs = 10L,
                readReplyTimeoutMs = 400,
                bindToWifiLan = false,
                sourceAddress = "127.0.0.1",
                sourcePort = reservedSrcPort,
                broadcast = true
            ),
            totalBytes = payload.size.toLong(),
            openInputStream = { ByteArrayInputStream(payload) }
        ).toList()

        val (peerPort, received) = srvJob.await()
        val done = events.filterIsInstance<TransferEvent.Completed>().single()
        assertEquals(reservedSrcPort, peerPort)
        assertArrayEquals(payload, received)
        assertEquals(payload.size.toLong(), done.bytesSent)
        assertEquals(HexCodec.sha256Hex(payload), done.sha256Hex)
        assertEquals("UDP-ACK", done.replyBytes.toString(Charsets.UTF_8))
    }

    @Test
    fun streamsOverIpv6AndHandlesEmptyPayloadAndValidationErrors() = runBlocking {
        // Invalid config bounds
        assertThrows(IllegalArgumentException::class.java) { UdpSendConfig("", 9021) }
        assertThrows(IllegalArgumentException::class.java) { UdpSendConfig("127.0.0.1", 0) }
        assertThrows(IllegalArgumentException::class.java) { UdpSendConfig("127.0.0.1", 9021, maxDatagramBytes = 0) }
        assertThrows(IllegalArgumentException::class.java) { UdpSendConfig("127.0.0.1", 9021, interPacketDelayMs = -1) }
        assertThrows(IllegalArgumentException::class.java) { UdpSendConfig("127.0.0.1", 9021, sourcePort = 70000) }

        // Invalid IP family mismatch fails cleanly
        val failed = RawUdpFileSender().sendStream(
            config = UdpSendConfig("127.0.0.1", 9021, ipFamily = IpAddressFamily.IPV6_ONLY, bindToWifiLan = false),
            openInputStream = { ByteArrayInputStream("hi".toByteArray()) }
        ).toList()
        assertTrue(failed.any { it is TransferEvent.Failed })

        assumeTrue("IPv6 loopback unavailable", TlsTestFixtures.ipv6LoopbackAvailable)
        val v6Server = DatagramSocket(0, InetAddress.getByName("::1"))
        val v6Port = v6Server.localPort
        val data = "IPV6_UDP_FILE".toByteArray(Charsets.UTF_8)
        val srvJob = async(Dispatchers.IO) {
            v6Server.use { ds ->
                ds.soTimeout = 3_000
                val buf = ByteArray(1024)
                val pkt = DatagramPacket(buf, buf.size)
                ds.receive(pkt)
                pkt.data.copyOfRange(pkt.offset, pkt.offset + pkt.length)
            }
        }
        val done = RawUdpFileSender().sendStream(
            config = UdpSendConfig("[::1]", v6Port, ipFamily = IpAddressFamily.IPV6_ONLY, bindToWifiLan = false),
            totalBytes = data.size.toLong(),
            openInputStream = { ByteArrayInputStream(data) }
        ).toList().filterIsInstance<TransferEvent.Completed>().single()
        assertArrayEquals(data, srvJob.await())
        assertEquals(HexCodec.sha256Hex(data), done.sha256Hex)
    }

    @Test
    fun handlesZeroBytePayloadSilentReplyTimeoutTruncationAndMidReplyCancellation() = runBlocking<Unit> {
        withTimeout(5_000L) {
            // 1) 0-byte empty payload emits Completed with empty SHA-256
            val silentServer = DatagramSocket(0, InetAddress.getLoopbackAddress())
            try {
                val emptyEvents = RawUdpFileSender().sendStream(
                    config = UdpSendConfig(
                        host = "127.0.0.1",
                        port = silentServer.localPort,
                        readReplyTimeoutMs = 100,
                        bindToWifiLan = false
                    ),
                    totalBytes = 0L,
                    openInputStream = { ByteArrayInputStream(ByteArray(0)) }
                ).toList()
                val emptyDone = emptyEvents.filterIsInstance<TransferEvent.Completed>().single()
                assertEquals(0L, emptyDone.bytesSent)
                assertEquals(HexCodec.sha256Hex(ByteArray(0)), emptyDone.sha256Hex)
                assertEquals(0, emptyDone.replyBytes.size)
            } finally {
                silentServer.close()
            }

            // 2) Multi-datagram reply concatenation & truncation at maxReplyBytes
            val multiReplyServer = DatagramSocket(0, InetAddress.getLoopbackAddress())
            val multiJob = async(Dispatchers.IO) {
                multiReplyServer.use { ds ->
                    ds.soTimeout = 3_000
                    val rx = DatagramPacket(ByteArray(128), 128)
                    ds.receive(rx)
                    val p1 = "AAAA".toByteArray()
                    val p2 = "BBBBCC".toByteArray()
                    ds.send(DatagramPacket(p1, p1.size, rx.address, rx.port))
                    ds.send(DatagramPacket(p2, p2.size, rx.address, rx.port))
                }
            }
            val truncDone = RawUdpFileSender().sendStream(
                config = UdpSendConfig(
                    host = "127.0.0.1",
                    port = multiReplyServer.localPort,
                    readReplyTimeoutMs = 500,
                    maxReplyBytes = 6,
                    bindToWifiLan = false
                ),
                openInputStream = { ByteArrayInputStream("PING".toByteArray()) }
            ).toList().filterIsInstance<TransferEvent.Completed>().single()
            multiJob.await()
            assertEquals("AAAABB", truncDone.replyBytes.toString(Charsets.UTF_8))

            // 3) Cancelling while blocked in socket.receive(rxPkt) unblocks promptly
            val blackhole = DatagramSocket(0, InetAddress.getLoopbackAddress())
            val waitingReply = CompletableDeferred<Unit>()
            try {
                val job = launch(Dispatchers.IO) {
                    RawUdpFileSender().sendStream(
                        config = UdpSendConfig(
                            host = "127.0.0.1",
                            port = blackhole.localPort,
                            readReplyTimeoutMs = 10_000,
                            bindToWifiLan = false
                        ),
                        openInputStream = { ByteArrayInputStream("WAIT".toByteArray()) }
                    ).collect { ev ->
                        if (ev is TransferEvent.WaitingReply) waitingReply.complete(Unit)
                    }
                }
                waitingReply.await()
                val startMs = System.currentTimeMillis()
                job.cancelAndJoin()
                val elapsedMs = System.currentTimeMillis() - startMs
                assertTrue("Cancelling UDP reply wait must unblock immediately, took ${elapsedMs}ms", elapsedMs < 1_000L)
            } finally {
                blackhole.close()
            }

            // 4) Mid-stream InputStream IOException emits Failed
            val failEvents = RawUdpFileSender().sendStream(
                config = UdpSendConfig("127.0.0.1", 9021, bindToWifiLan = false),
                openInputStream = {
                    object : java.io.InputStream() {
                        override fun read(): Int = throw java.io.IOException("Simulated UDP input failure")
                        override fun read(b: ByteArray, off: Int, len: Int): Int =
                            throw java.io.IOException("Simulated UDP input failure")
                    }
                }
            ).toList()
            assertTrue(failEvents.any { it is TransferEvent.Failed })
        }
    }
}
