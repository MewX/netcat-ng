package org.mewx.nc.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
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
}
