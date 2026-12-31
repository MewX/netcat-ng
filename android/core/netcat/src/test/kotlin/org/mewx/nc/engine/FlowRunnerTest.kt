package org.mewx.nc.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket

class FlowRunnerTest {

    @Test
    fun executesMultiStepTcpDelayAndUdpPipelineEndToEndWithReplies() = runBlocking {
        val fileA = "STAGE_1_BINARY_DATA".repeat(200).toByteArray(Charsets.UTF_8)
        val fileB = "STAGE_2_BINARY_DATA".repeat(150).toByteArray(Charsets.UTF_8)
        val tcpPacketPayload = "CMD_RELOAD\n".toByteArray(Charsets.UTF_8)
        val udpPayload = "DONE_PING".toByteArray(Charsets.UTF_8)

        val tcpServer = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
        val tcpPort = tcpServer.localPort
        val udpServer = DatagramSocket(0, InetAddress.getLoopbackAddress())
        val udpPort = udpServer.localPort

        val tcpJob = async(Dispatchers.IO) {
            val captured = mutableListOf<ByteArray>()
            tcpServer.use { ss ->
                // 1) WaitForPort hands live socket straight to fileA (ZERO throwaway 0-byte probe!),
                // 2) fileB, 3) TCP SendPacket (with reply)
                repeat(3) { idx ->
                    ss.accept().use { s ->
                        val bytes = s.getInputStream().readBytes()
                        if (bytes.isNotEmpty()) captured += bytes
                        if (idx == 2) {
                            s.getOutputStream().write("TCP-PONG".toByteArray())
                            s.getOutputStream().flush()
                        }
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
                val reply = "UDP-PONG".toByteArray()
                ds.send(DatagramPacket(reply, reply.size, pkt.address, pkt.port))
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
                label = "TCP Command",
                host = "127.0.0.1",
                port = tcpPort,
                protocol = TransportProtocol.TCP,
                payload = tcpPacketPayload,
                waitForReplyMs = 1_500,
                bindToWifiLan = false
            ),
            FlowStepSpec.SendPacket(
                label = "Notify UDP",
                host = "127.0.0.1",
                port = udpPort,
                protocol = TransportProtocol.UDP,
                payload = udpPayload,
                waitForReplyMs = 1_500,
                bindToWifiLan = false
            )
        )

        val events = runner.runFlow(steps).toList()
        val completed = events.filterIsInstance<FlowRunEvent.FlowCompleted>().single()
        val tcpReceived = tcpJob.await()
        val udpReceived = udpJob.await()

        assertEquals(6, completed.results.size)
        assertEquals(3, tcpReceived.size)
        assertArrayEquals(fileA, tcpReceived[0])
        assertArrayEquals(fileB, tcpReceived[1])
        assertArrayEquals(tcpPacketPayload, tcpReceived[2])
        assertArrayEquals(udpPayload, udpReceived)
        assertEquals("TCP-PONG", completed.results[4].replyBytes.toString(Charsets.UTF_8))
        assertEquals("UDP-PONG", completed.results[5].replyBytes.toString(Charsets.UTF_8))
        assertEquals(
            (fileA.size + fileB.size + tcpPacketPayload.size + udpPayload.size).toLong(),
            completed.results.sumOf { it.bytesTransferred }
        )
        assertTrue(events.any { it is FlowRunEvent.StepProgress })
    }

    @Test
    fun handlesEmptyFlowWaitTimeoutStreamFailurePacketFailureAndDelayCancellation() = runBlocking {
        val runner = FlowRunner()

        // 1) Empty steps list completes immediately
        val emptyEvents = runner.runFlow(emptyList()).toList()
        val emptyDone = emptyEvents.filterIsInstance<FlowRunEvent.FlowCompleted>().single()
        assertEquals(0L, emptyDone.totalDurationMs)
        assertTrue(emptyDone.results.isEmpty())

        val deadPort = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }

        // 2) WaitForPort timeout halts pipeline before step 1
        val waitFailEvents = runner.runFlow(
            listOf(
                FlowStepSpec.WaitForPort("Wait Dead", "127.0.0.1", deadPort, timeoutSec = 1, pollIntervalMs = 150L, bindToWifiLan = false),
                FlowStepSpec.Delay("Unreachable Delay", 100L)
            )
        ).toList()
        val waitFailed = waitFailEvents.filterIsInstance<FlowRunEvent.FlowFailed>().single()
        assertEquals(0, waitFailed.stepIndex)
        assertTrue(waitFailed.message.contains("did not open"))

        // 3) SendStream failure halts pipeline
        val streamFailEvents = runner.runFlow(
            listOf(
                FlowStepSpec.SendStream(
                    label = "Bad Stream",
                    config = TcpSendConfig("127.0.0.1", deadPort, connectTimeoutMs = 300, bindToWifiLan = false),
                    openInputStream = { ByteArrayInputStream("abc".toByteArray()) }
                ),
                FlowStepSpec.Delay("Skipped", 100L)
            )
        ).toList()
        assertEquals(0, streamFailEvents.filterIsInstance<FlowRunEvent.FlowFailed>().single().stepIndex)

        // 4) TCP SendPacket failure halts pipeline
        val pktFailEvents = runner.runFlow(
            listOf(
                FlowStepSpec.SendPacket(
                    label = "Bad TCP Packet",
                    host = "127.0.0.1",
                    port = deadPort,
                    protocol = TransportProtocol.TCP,
                    payload = "hi".toByteArray(),
                    bindToWifiLan = false
                )
            )
        ).toList()
        assertEquals(0, pktFailEvents.filterIsInstance<FlowRunEvent.FlowFailed>().single().stepIndex)

        // 5) Cooperative cancellation during Delay exits promptly
        val startMs = System.currentTimeMillis()
        var cancelled = false
        val job = launch {
            try {
                runner.runFlow(listOf(FlowStepSpec.Delay("Long Wait", 10_000L))).collect { }
            } catch (_: CancellationException) {
                cancelled = true
            }
        }
        delay(200L)
        job.cancel()
        job.join()
        assertTrue(cancelled)
        assertTrue(System.currentTimeMillis() - startMs < 2_000L)

        // 6) Data model equality & hashCode coverage
        val p1 = FlowStepSpec.SendPacket("L", "127.0.0.1", 9021, TransportProtocol.UDP, byteArrayOf(1, 2))
        val p2 = FlowStepSpec.SendPacket("L", "127.0.0.1", 9021, TransportProtocol.UDP, byteArrayOf(1, 2))
        val p3 = FlowStepSpec.SendPacket("L", "127.0.0.1", 9021, TransportProtocol.TCP, byteArrayOf(3))
        assertEquals(p1, p2)
        assertEquals(p1.hashCode(), p2.hashCode())
        assertTrue(p1 != p3)

        val r1 = FlowStepResult(0, "L", "ok", 10L, "sha", 5L, byteArrayOf(9))
        val r2 = FlowStepResult(0, "L", "ok", 10L, "sha", 5L, byteArrayOf(9))
        val r3 = FlowStepResult(1, "L", "ok", 10L, "sha", 5L, byteArrayOf(8))
        assertEquals(r1, r2)
        assertEquals(r1.hashCode(), r2.hashCode())
        assertTrue(r1 != r3)
    }

    @Test
    fun waitForPortHandsLiveSocketToNextSendStreamWithoutThrowawayProbeConnection() = runBlocking {
        val payload = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte()) +
            "SINGLE_SHOT_LOADER_PAYLOAD".repeat(128).toByteArray(Charsets.UTF_8)

        // Single-shot listener that accepts EXACTLY ONE connection (like `nc -l` or a single-shot loader).
        // If WaitForPort sent a throwaway 0-byte probe first, SendStream would fail with Connection Refused!
        val singleShotServer = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val port = singleShotServer.localPort
        val acceptedCount = java.util.concurrent.atomic.AtomicInteger(0)
        val serverJob = async(Dispatchers.IO) {
            singleShotServer.use { ss ->
                ss.accept().use { sock ->
                    acceptedCount.incrementAndGet()
                    sock.getInputStream().readBytes()
                }
            }
        }

        val runner = FlowRunner()
        val events = runner.runFlow(
            listOf(
                FlowStepSpec.WaitForPort("Connect", "127.0.0.1", port, timeoutSec = 3, bindToWifiLan = false),
                FlowStepSpec.SendStream(
                    label = "Send ELF",
                    config = TcpSendConfig("127.0.0.1", port, readReplyTimeoutMs = 0, bindToWifiLan = false),
                    totalBytes = payload.size.toLong(),
                    openInputStream = { ByteArrayInputStream(payload) }
                )
            )
        ).toList()

        val received = serverJob.await()
        val completed = events.filterIsInstance<FlowRunEvent.FlowCompleted>().single()
        assertEquals(1, acceptedCount.get())
        assertEquals(2, completed.results.size)
        assertArrayEquals(payload, received)
        assertEquals(HexCodec.sha256Hex(payload), completed.results[1].sha256Hex)
    }

    @Test
    fun keepsTargetReservedBusyInGateThroughoutFlowIncludingDelayStep() = runBlocking<Unit> {
        val payload = "FLOW_GATE_PAYLOAD".toByteArray()
        val server = ServerSocket(0, 4, InetAddress.getLoopbackAddress())
        val port = server.localPort
        val serverJob = async(Dispatchers.IO) {
            server.use { ss ->
                repeat(2) {
                    ss.accept().use { sock -> sock.getInputStream().readBytes() }
                }
            }
        }

        val gate = TargetConnectionGate()
        val sender = RawTcpFileSender(targetGate = gate)
        val runner = FlowRunner(sender = sender)
        var busyDuringDelay = false

        val events = runner.runFlow(
            listOf(
                FlowStepSpec.SendStream(
                    label = "Step 1",
                    config = TcpSendConfig("127.0.0.1", port, bindToWifiLan = false),
                    totalBytes = payload.size.toLong(),
                    openInputStream = { ByteArrayInputStream(payload) }
                ),
                FlowStepSpec.Delay("Pause", 200L),
                FlowStepSpec.SendStream(
                    label = "Step 2",
                    config = TcpSendConfig("127.0.0.1", port, bindToWifiLan = false),
                    totalBytes = payload.size.toLong(),
                    openInputStream = { ByteArrayInputStream(payload) }
                )
            )
        ).toList().also {
            // Also verify busy flag via live collection below
        }
        assertTrue(events.any { it is FlowRunEvent.FlowCompleted })
        serverJob.await()

        // Run a second time collecting live events to inspect gate.isTargetBusy during Step 1 (Delay)
        val server2 = ServerSocket(0, 4, InetAddress.getLoopbackAddress())
        val port2 = server2.localPort
        val serverJob2 = async(Dispatchers.IO) {
            server2.use { ss ->
                ss.accept().use { sock -> sock.getInputStream().readBytes() }
            }
        }
        runner.runFlow(
            listOf(
                FlowStepSpec.SendStream(
                    label = "Send",
                    config = TcpSendConfig("127.0.0.1", port2, bindToWifiLan = false),
                    totalBytes = payload.size.toLong(),
                    openInputStream = { ByteArrayInputStream(payload) }
                ),
                FlowStepSpec.Delay("Wait", 150L)
            )
        ).collect { ev ->
            if (ev is FlowRunEvent.StepProgress && ev.stepIndex == 1) {
                busyDuringDelay = gate.isTargetBusy("127.0.0.1", port2)
            }
        }
        serverJob2.await()
        assertTrue("Target must remain busy in TargetConnectionGate during Flow Delay step", busyDuringDelay)
        assertFalse("Target busy reservation must clear after flow ends", gate.isTargetBusy("127.0.0.1", port2))
    }

    @Test
    fun ipv6BracketMismatchStillReusesHandedOffSocketAndMidFlowFailureHaltsAndReleasesGate() = runBlocking<Unit> {
        // 1) IPv6 bracketed WaitForPort([::1]) -> SendStream(::1) must reuse the single connection (acceptedCount == 1)
        if (TlsTestFixtures.ipv6LoopbackAvailable) {
            val payload = "IPV6_HANDOFF".toByteArray()
            val acceptedCount = java.util.concurrent.atomic.AtomicInteger(0)
            val v6Server = ServerSocket(0, 4, InetAddress.getByName("::1"))
            val v6Port = v6Server.localPort
            val srvJob = async(Dispatchers.IO) {
                v6Server.use { ss ->
                    ss.accept().use { sock ->
                        acceptedCount.incrementAndGet()
                        sock.getInputStream().readBytes()
                    }
                }
            }
            val events = FlowRunner().runFlow(
                listOf(
                    FlowStepSpec.WaitForPort("Wait", "[::1]", v6Port, timeoutSec = 2, bindToWifiLan = false, ipFamily = IpAddressFamily.IPV6_ONLY),
                    FlowStepSpec.SendStream(
                        label = "Send",
                        config = TcpSendConfig("::1", v6Port, bindToWifiLan = false, ipFamily = IpAddressFamily.IPV6_ONLY),
                        totalBytes = payload.size.toLong(),
                        openInputStream = { ByteArrayInputStream(payload) }
                    )
                )
            ).toList()
            assertEquals(1, acceptedCount.get())
            assertArrayEquals(payload, srvJob.await())
            assertTrue(events.any { it is FlowRunEvent.FlowCompleted })
        }

        // 2) Failure at stepIndex > 0 halts remaining steps and releases TargetConnectionGate
        val gate = TargetConnectionGate()
        val closedPort = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
        var step2Executed = false
        val failedEvents = FlowRunner(sender = RawTcpFileSender(targetGate = gate)).runFlow(
            listOf(
                FlowStepSpec.Delay("Step 0 Delay", 10L),
                FlowStepSpec.SendStream(
                    label = "Step 1 Closed",
                    config = TcpSendConfig("127.0.0.1", closedPort, connectTimeoutMs = 300, bindToWifiLan = false),
                    totalBytes = 4L,
                    openInputStream = { ByteArrayInputStream("FAIL".toByteArray()) }
                ),
                FlowStepSpec.SendStream(
                    label = "Step 2 Skipped",
                    config = TcpSendConfig("127.0.0.1", closedPort, bindToWifiLan = false),
                    totalBytes = 4L,
                    openInputStream = {
                        step2Executed = true
                        ByteArrayInputStream("SKIP".toByteArray())
                    }
                )
            )
        ).toList()

        val failed = failedEvents.filterIsInstance<FlowRunEvent.FlowFailed>().single()
        assertEquals(1, failed.stepIndex)
        assertFalse("Step after FlowFailed must never execute", step2Executed)
        assertFalse("Gate reservation must clear after mid-flow failure", gate.isTargetBusy("127.0.0.1", closedPort))

        // 3) UDP SendPacket silent peer timeout completes with empty reply
        val silentUdp = java.net.DatagramSocket(0, InetAddress.getLoopbackAddress())
        try {
            val udpEvents = FlowRunner().runFlow(
                listOf(
                    FlowStepSpec.SendPacket(
                        label = "UDP Silent",
                        host = "127.0.0.1",
                        port = silentUdp.localPort,
                        protocol = TransportProtocol.UDP,
                        payload = "PING".toByteArray(),
                        waitForReplyMs = 80,
                        bindToWifiLan = false
                    )
                )
            ).toList()
            val done = udpEvents.filterIsInstance<FlowRunEvent.FlowCompleted>().single()
            assertEquals(0, done.results.single().replyBytes.size)
        } finally {
            silentUdp.close()
        }
    }
}
