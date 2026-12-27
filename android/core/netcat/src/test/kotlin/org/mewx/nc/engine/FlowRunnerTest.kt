package org.mewx.nc.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket

class FlowRunnerTest {

    @Test
    fun executesMultiStepTcpDelayAndUdpPipelineEndToEnd() = runBlocking {
        val fileA = "STAGE_1_BINARY_DATA".repeat(200).toByteArray(Charsets.UTF_8)
        val fileB = "STAGE_2_BINARY_DATA".repeat(150).toByteArray(Charsets.UTF_8)
        val udpPayload = "DONE_PING".toByteArray(Charsets.UTF_8)

        val tcpServer = ServerSocket(0, 4, InetAddress.getLoopbackAddress())
        val tcpPort = tcpServer.localPort
        val udpServer = DatagramSocket(0, InetAddress.getLoopbackAddress())
        val udpPort = udpServer.localPort

        val tcpJob = async(Dispatchers.IO) {
            val captured = mutableListOf<ByteArray>()
            tcpServer.use { ss ->
                // 1) WaitForPort probe, 2) fileA, 3) fileB
                repeat(3) {
                    ss.accept().use { s ->
                        val bytes = s.getInputStream().readBytes()
                        if (bytes.isNotEmpty()) captured += bytes
                    }
                }
            }
            captured
        }

        val udpJob = async(Dispatchers.IO) {
            udpServer.use { ds ->
                ds.soTimeout = 5_000
                val buf = ByteArray(1024)
                val pkt = DatagramPacket(buf, buf.size)
                ds.receive(pkt)
                pkt.data.copyOfRange(pkt.offset, pkt.offset + pkt.length)
            }
        }

        val runner = FlowRunner()
        val steps = listOf(
            FlowStepSpec.WaitForPort("Wait TCP", "127.0.0.1", tcpPort, timeoutSec = 3, bindToWifiLan = false),
            FlowStepSpec.SendStream(
                label = "Send Stage 1",
                config = TcpSendConfig("127.0.0.1", tcpPort, readReplyTimeoutMs = 0, bindToWifiLan = false),
                totalBytes = fileA.size.toLong(),
                openInputStream = { ByteArrayInputStream(fileA) }
            ),
            FlowStepSpec.Delay("Pause 150ms", 150L),
            FlowStepSpec.SendStream(
                label = "Send Stage 2",
                config = TcpSendConfig("127.0.0.1", tcpPort, readReplyTimeoutMs = 0, bindToWifiLan = false),
                totalBytes = fileB.size.toLong(),
                openInputStream = { ByteArrayInputStream(fileB) }
            ),
            FlowStepSpec.SendPacket(
                label = "Notify UDP",
                host = "127.0.0.1",
                port = udpPort,
                protocol = TransportProtocol.UDP,
                payload = udpPayload,
                bindToWifiLan = false
            )
        )

        val events = runner.runFlow(steps).toList()
        val completed = events.filterIsInstance<FlowRunEvent.FlowCompleted>().single()
        val tcpReceived = tcpJob.await()
        val udpReceived = udpJob.await()

        assertEquals(5, completed.results.size)
        assertEquals(2, tcpReceived.size)
        assertArrayEquals(fileA, tcpReceived[0])
        assertArrayEquals(fileB, tcpReceived[1])
        assertArrayEquals(udpPayload, udpReceived)
        assertEquals(HexCodec.sha256Hex(fileA), completed.results[1].sha256Hex)
        assertEquals(HexCodec.sha256Hex(fileB), completed.results[3].sha256Hex)
        assertEquals(fileA.size.toLong(), completed.results[1].bytesTransferred)
        assertEquals(fileB.size.toLong(), completed.results[3].bytesTransferred)
        assertEquals(udpPayload.size.toLong(), completed.results[4].bytesTransferred)
        assertEquals(
            (fileA.size + fileB.size + udpPayload.size).toLong(),
            completed.results.sumOf { it.bytesTransferred }
        )
        assertTrue(events.any { it is FlowRunEvent.StepProgress })
    }
}
