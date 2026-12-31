package org.mewx.nc.integration

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.FlowEntity
import org.mewx.nc.data.db.FlowStepEntity
import org.mewx.nc.data.db.FlowStepType
import org.mewx.nc.data.db.FlowWithSteps
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.testing.EngineTestBuilders
import org.mewx.nc.engine.testing.LoopbackTestServers
import org.mewx.nc.testing.TestAppRule
import org.mewx.nc.ui.stream.TransferPhase
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/**
 * Cross-layer integration test for chained Quick Flows (`Wait-for-Port -> Send File -> Delay -> Send Packet`)
 * and mid-Flow cancellation recovery across `TransferCoordinator`, `FlowRunner`, `RawTcpFileSender`,
 * and `TargetConnectionGate`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FlowAndCancellationIntegrationTest {

    @get:Rule
    val env = TestAppRule()

    @Test
    fun waitForPortHandsOffSingleSocketDirectlyToSendSourceWithoutThrowawayProbe(): Unit = runBlocking {
        val payload = EngineTestBuilders.elfBytes("HANDOFF_SINGLE_SHOT_ELF")
        val blobFile = File(env.tempDir, "handoff.elf").apply { writeBytes(payload) }
        val source = BinarySourceEntity(
            id = "src-handoff",
            name = "Handoff ELF",
            kind = BinarySourceKind.HTTPS_URL.name,
            uriOrUrl = "https://example.com/handoff.elf",
            resolvedFileName = "handoff.elf",
            cachedBlobPath = blobFile.absolutePath,
            sizeBytes = payload.size.toLong(),
            sha256Hex = HexCodec.sha256Hex(payload)
        )
        env.repository.saveBinarySource(source)

        // Reserve an ephemeral port, close it so initial attempts see ECONNREFUSED, then bind
        // a strict 2-accept server (1 for handed-off ELF, 1 for final TCP packet) after 250ms.
        // If Wait-for-Port burned a throwaway probe connection, accept #1 would receive 0 bytes!
        val reservedPort = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
        val acceptedCount = AtomicInteger(0)
        val firstPayload = CompletableDeferred<ByteArray>()
        val secondPacket = CompletableDeferred<ByteArray>()
        val serverStarted = CompletableDeferred<Unit>()
        val liveServer = AtomicReference<ServerSocket?>(null)

        val serverThread = thread(isDaemon = true, name = "delayed-handoff-srv") {
            try {
                Thread.sleep(250)
                ServerSocket(reservedPort, 4, InetAddress.getLoopbackAddress()).use { ss ->
                    liveServer.set(ss)
                    serverStarted.complete(Unit)
                    // Connection 1 MUST be the handed-off SendStream socket carrying the full ELF!
                    ss.accept().use { sock ->
                        acceptedCount.incrementAndGet()
                        val out = ByteArrayOutputStream()
                        sock.getInputStream().copyTo(out)
                        firstPayload.complete(out.toByteArray())
                    }
                    // Connection 2 is the post-delay SendPacket ("DONE")
                    ss.accept().use { sock ->
                        acceptedCount.incrementAndGet()
                        val out = ByteArrayOutputStream()
                        sock.getInputStream().copyTo(out)
                        secondPacket.complete(out.toByteArray())
                    }
                }
            } catch (t: Throwable) {
                if (!firstPayload.isCompleted) firstPayload.completeExceptionally(t)
                if (!secondPacket.isCompleted) secondPacket.completeExceptionally(t)
            }
        }

        try {
            val endpoint = EndpointEntity(
                id = "ep-handoff",
                name = "SingleShotTarget",
                host = "127.0.0.1",
                port = reservedPort,
                bindToWifiLan = false,
                halfCloseOnEof = true,
                readReplyTimeoutMs = 0
            )
            env.repository.saveEndpoint(endpoint)

            val flow = FlowWithSteps(
                flow = FlowEntity(id = "fl-handoff", name = "Single-Shot Boot Flow"),
                steps = listOf(
                    FlowStepEntity(flowId = "fl-handoff", stepOrder = 0, stepType = FlowStepType.WAIT_FOR_PORT.name, timeoutSec = 5),
                    FlowStepEntity(flowId = "fl-handoff", stepOrder = 1, stepType = FlowStepType.SEND_SOURCE.name, sourceId = source.id),
                    FlowStepEntity(flowId = "fl-handoff", stepOrder = 2, stepType = FlowStepType.DELAY_MS.name, durationMs = 20L),
                    FlowStepEntity(flowId = "fl-handoff", stepOrder = 3, stepType = FlowStepType.SEND_PACKET.name, packetPayload = "DONE", packetFormat = "UTF8", packetProtocol = "TCP")
                )
            )

            assertTrue(env.container.transferCoordinator.runFlow(flow, listOf(endpoint), listOf(source), endpoint))
            val terminal = withTimeout(6_000) {
                env.container.transferCoordinator.state.first {
                    it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED
                }
            }
            assertEquals("Flow failed: ${terminal.errorDetail}", TransferPhase.COMPLETED, terminal.phase)
            assertEquals(
                "Wait-for-Port + SendStream must reuse 1 socket (zero throwaway probe) + 1 socket for SendPacket",
                2,
                acceptedCount.get()
            )
            assertEquals(
                HexCodec.sha256Hex(payload),
                HexCodec.sha256Hex(withTimeout(3_000) { firstPayload.await() })
            )
            assertEquals("DONE", withTimeout(3_000) { secondPacket.await() }.toString(Charsets.UTF_8))
            assertTrue("Touched target must enter settling window after Flow", env.targetGate.isTargetBusyOrSettling("127.0.0.1", reservedPort))
        } finally {
            runCatching { liveServer.get()?.close() }
            serverThread.interrupt()
        }
    }

    @Test
    fun midFlowCancellationUnlocksTargetGateAndAllowsImmediateFollowUpSend(): Unit = runBlocking {
        val payload = EngineTestBuilders.elfBytes("POST_CANCEL_RECOVERY_ELF")
        val blobFile = File(env.tempDir, "recovery.elf").apply { writeBytes(payload) }
        val source = BinarySourceEntity(
            id = "src-rec",
            name = "Recovery ELF",
            kind = BinarySourceKind.HTTPS_URL.name,
            uriOrUrl = "https://example.com/recovery.elf",
            cachedBlobPath = blobFile.absolutePath,
            sizeBytes = payload.size.toLong(),
            sha256Hex = HexCodec.sha256Hex(payload)
        )
        env.repository.saveBinarySource(source)

        LoopbackTestServers.SingleShotTcpReceiver().use { firstReceiver ->
            val ep1 = EndpointEntity(
                id = "ep-1",
                name = "Target 1",
                host = "127.0.0.1",
                port = firstReceiver.port,
                bindToWifiLan = false,
                readReplyTimeoutMs = 0
            )
            val flowWithLongDelay = FlowWithSteps(
                flow = FlowEntity(id = "fl-mid-cancel", name = "Mid-Cancel Flow"),
                steps = listOf(
                    FlowStepEntity(flowId = "fl-mid-cancel", stepOrder = 0, stepType = FlowStepType.SEND_SOURCE.name, sourceId = source.id),
                    FlowStepEntity(flowId = "fl-mid-cancel", stepOrder = 1, stepType = FlowStepType.DELAY_MS.name, durationMs = 30_000L),
                    FlowStepEntity(flowId = "fl-mid-cancel", stepOrder = 2, stepType = FlowStepType.SEND_PACKET.name, packetPayload = "NEVER", packetFormat = "UTF8", packetProtocol = "TCP")
                )
            )
            assertTrue(env.container.transferCoordinator.runFlow(flowWithLongDelay, listOf(ep1), listOf(source), ep1))

            // Wait until step 1 finished and step 2 (Delay) has started
            withTimeout(5_000) { firstReceiver.receivedBytes.await() }
            withTimeout(5_000) {
                env.container.transferCoordinator.state.first {
                    it.phase == TransferPhase.RUNNING_FLOW && it.flowStepIndex == 1
                }
            }

            // Cancel mid-Flow and verify TargetConnectionGate releases promptly on IO teardown
            env.container.transferCoordinator.cancelActive()
            assertEquals("Cancelled", env.container.transferCoordinator.state.value.statusLine)
            withTimeout(2_000) {
                while (env.targetGate.isTargetBusy("127.0.0.1", firstReceiver.port)) {
                    delay(10)
                }
            }
            assertFalse("Target gate must NOT stay busy after mid-Flow cancel", env.targetGate.isTargetBusy("127.0.0.1", firstReceiver.port))

            // Immediate follow-up Send on a fresh target MUST succeed without rejection or deadlock!
            LoopbackTestServers.SingleShotTcpReceiver().use { secondReceiver ->
                val ep2 = EndpointEntity(
                    id = "ep-2",
                    name = "Target 2",
                    host = "127.0.0.1",
                    port = secondReceiver.port,
                    bindToWifiLan = false,
                    readReplyTimeoutMs = 0
                )
                assertTrue(env.container.transferCoordinator.sendBinarySource(ep2, source))
                val done = withTimeout(5_000) {
                    env.container.transferCoordinator.state.first {
                        it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED
                    }
                }
                assertEquals(TransferPhase.COMPLETED, done.phase)
                assertEquals(
                    HexCodec.sha256Hex(payload),
                    HexCodec.sha256Hex(withTimeout(3_000) { secondReceiver.receivedBytes.await() })
                )
            }
        }
    }
}
