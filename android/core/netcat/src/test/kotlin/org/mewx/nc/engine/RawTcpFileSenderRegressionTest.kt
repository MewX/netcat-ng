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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mewx.nc.engine.testing.EngineTestBuilders
import org.mewx.nc.engine.testing.LoopbackTestServers
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.random.Random

/**
 * Focused, single-invariant counter-regression tests for [RawTcpFileSender] covering peer RSTs,
 * SOCKS5 streaming, paced-transfer watchdog safety, reply-wait cancellation/deadlines, TLS
 * fail-fast behavior, and probe RST/gate tracking.
 */
class RawTcpFileSenderRegressionTest {

    @Test
    fun peerMidStreamResetEmitsFailedEvent() = runBlocking<Unit> {
        withTimeout(5_000L) {
            LoopbackTestServers.ResettingTcpServer(bytesBeforeReset = 4096).use { server ->
                val largePayload = Random(404).nextBytes(2 * 1024 * 1024)
                val events = RawTcpFileSender().sendStream(
                    config = TcpSendConfig(
                        host = "127.0.0.1",
                        port = server.port,
                        bindToWifiLan = false,
                        bufferSizeBytes = 16 * 1024,
                        chunkDelayMs = 2L
                    ),
                    totalBytes = largePayload.size.toLong(),
                    openInputStream = { ByteArrayInputStream(largePayload) }
                ).toList()

                server.resetSent.await()
                assertTrue("Expected Failed event on peer mid-stream TCP RST", events.any { it is TransferEvent.Failed })
                assertTrue("Must not emit Completed after peer RST", events.none { it is TransferEvent.Completed })
            }
        }
    }

    @Test
    fun streamsBinaryFileThroughSocks5ProxyWithExactSha256() = runBlocking<Unit> {
        withTimeout(5_000L) {
            val payload = EngineTestBuilders.elfBytes("SOCKS5_PROXY_PAYLOAD_DATA")
            LoopbackTestServers.SingleShotTcpReceiver(replyBytes = "SOCKS5_ACK".toByteArray()).use { target ->
                val proxyServer = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
                val proxyPort = proxyServer.localPort
                val proxyJob = async(Dispatchers.IO) {
                    proxyServer.use { ss ->
                        ss.accept().use { client ->
                            val cIn = client.getInputStream()
                            val cOut = client.getOutputStream()
                            // Greeting: VER=5, NMETHODS=1, METHOD=0x00 (no auth)
                            val ver = cIn.read()
                            val nMethods = cIn.read()
                            val methods = ByteArray(nMethods)
                            cIn.read(methods)
                            assertEquals(0x05, ver)
                            cOut.write(byteArrayOf(0x05, 0x00))
                            cOut.flush()

                            // Request: VER=5, CMD=1(CONNECT), RSV=0, ATYP=1(IPv4), 4B IP, 2B port
                            val hdr = ByteArray(4)
                            cIn.read(hdr)
                            assertEquals(0x05, hdr[0].toInt())
                            assertEquals(0x01, hdr[1].toInt())
                            assertEquals(0x01, hdr[3].toInt())
                            val addr = ByteArray(4)
                            cIn.read(addr)
                            val portHi = cIn.read()
                            val portLo = cIn.read()
                            val reqPort = (portHi shl 8) or portLo
                            assertEquals(target.port, reqPort)

                            java.net.Socket(InetAddress.getByAddress(addr), reqPort).use { upstream ->
                                // Reply success
                                cOut.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 127, 0, 0, 1, 0, 0))
                                cOut.flush()

                                val c2u = async(Dispatchers.IO) {
                                    runCatching {
                                        cIn.copyTo(upstream.getOutputStream())
                                        upstream.shutdownOutput()
                                    }
                                }
                                val u2c = async(Dispatchers.IO) {
                                    runCatching {
                                        upstream.getInputStream().copyTo(cOut)
                                        cOut.flush()
                                    }
                                }
                                c2u.await()
                                u2c.await()
                            }
                        }
                    }
                }

                val events = RawTcpFileSender().sendStream(
                    config = TcpSendConfig(
                        host = "127.0.0.1",
                        port = target.port,
                        readReplyTimeoutMs = 1_000,
                        bindToWifiLan = false,
                        proxyConfig = ProxyConfig(ProxyProtocol.SOCKS5, "127.0.0.1", proxyPort)
                    ),
                    totalBytes = payload.size.toLong(),
                    openInputStream = { ByteArrayInputStream(payload) }
                ).toList()

                proxyJob.await()
                val done = events.filterIsInstance<TransferEvent.Completed>().single()
                assertArrayEquals(payload, target.receivedBytes.await())
                assertEquals(HexCodec.sha256Hex(payload), done.sha256Hex)
                assertEquals("SOCKS5_ACK", done.replyBytes.toString(Charsets.UTF_8))
            }
        }
    }

    @Test
    fun pacedTransferWithChunkDelayLongerThanWatchdogDoesNotFalseAbort() = runBlocking<Unit> {
        withTimeout(5_000L) {
            val payload = ByteArray(12 * 1024) { (it % 251).toByte() }
            LoopbackTestServers.SingleShotTcpReceiver().use { receiver ->
                val events = RawTcpFileSender().sendStream(
                    config = TcpSendConfig(
                        host = "127.0.0.1",
                        port = receiver.port,
                        bindToWifiLan = false,
                        bufferSizeBytes = 4096, // 3 chunks -> 2 delays of 180ms each
                        chunkDelayMs = 180L,
                        writeStallTimeoutMs = 100L // Shorter than chunkDelayMs — watchdog must NOT trigger!
                    ),
                    totalBytes = payload.size.toLong(),
                    openInputStream = { ByteArrayInputStream(payload) }
                ).toList()

                val completed = events.filterIsInstance<TransferEvent.Completed>().single()
                assertEquals(payload.size.toLong(), completed.bytesSent)
                assertArrayEquals(payload, receiver.receivedBytes.await())
            }
        }
    }

    @Test
    fun cancellingDuringReadPeerReplyUnblocksPromptlyAndDoesNotEmitCompleted() = runBlocking<Unit> {
        withTimeout(5_000L) {
            val payload = "CANCEL_DURING_REPLY".toByteArray()
            val holdGate = CompletableDeferred<Unit>()
            val waitingReply = CompletableDeferred<Unit>()
            var sawCompleted = false

            LoopbackTestServers.SingleShotTcpReceiver(holdAfterEofGate = holdGate).use { receiver ->
                val job = launch(Dispatchers.IO) {
                    RawTcpFileSender().sendStream(
                        config = TcpSendConfig(
                            host = "127.0.0.1",
                            port = receiver.port,
                            readReplyTimeoutMs = 10_000,
                            bindToWifiLan = false
                        ),
                        totalBytes = payload.size.toLong(),
                        openInputStream = { ByteArrayInputStream(payload) }
                    ).collect { ev ->
                        if (ev is TransferEvent.WaitingReply) waitingReply.complete(Unit)
                        if (ev is TransferEvent.Completed) sawCompleted = true
                    }
                }

                waitingReply.await()
                val startMs = System.currentTimeMillis()
                job.cancelAndJoin()
                val elapsedMs = System.currentTimeMillis() - startMs

                assertFalse("Must not emit Completed after cancelling during WaitingReply", sawCompleted)
                assertTrue("Cancel during reply wait must unblock immediately, took ${elapsedMs}ms", elapsedMs < 1_000L)
            }
        }
    }

    @Test
    fun readPeerReplyEnforcesMonotonicTotalDeadlineAgainstSlowDripPeer() = runBlocking<Unit> {
        withTimeout(5_000L) {
            val payload = "DRIP_TEST".toByteArray()
            val stopServer = CompletableDeferred<Unit>()
            val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
            val port = server.localPort
            val serverJob = async(Dispatchers.IO) {
                runCatching {
                    server.use { ss ->
                        ss.accept().use { sock ->
                            sock.getInputStream().readBytes()
                            val out = sock.getOutputStream()
                            // Trickle 1 byte every 60ms — a per-read soTimeout of 250ms would never time out!
                            repeat(40) {
                                if (stopServer.isCompleted) return@use
                                out.write('x'.code)
                                out.flush()
                                kotlinx.coroutines.delay(60L)
                            }
                        }
                    }
                }
            }

            try {
                val startMs = System.currentTimeMillis()
                val events = RawTcpFileSender().sendStream(
                    config = TcpSendConfig(
                        host = "127.0.0.1",
                        port = port,
                        readReplyTimeoutMs = 250,
                        bindToWifiLan = false
                    ),
                    totalBytes = payload.size.toLong(),
                    openInputStream = { ByteArrayInputStream(payload) }
                ).toList()
                val elapsedMs = System.currentTimeMillis() - startMs

                val done = events.filterIsInstance<TransferEvent.Completed>().single()
                assertTrue("Expected some trickled reply bytes", done.replyBytes.isNotEmpty())
                assertTrue("Total reply window must stay bounded near 250ms, took ${elapsedMs}ms", elapsedMs < 1_200L)
            } finally {
                stopServer.complete(Unit)
                runCatching { server.close() }
                serverJob.cancel()
            }
        }
    }

    @Test
    fun waitForPortFailsFastOnTlsPinMismatchInsteadOfRetryingForFullTimeout() = runBlocking<Unit> {
        withTimeout(5_000L) {
            val bundle = TlsTestFixtures.serverBundle
            val tlsServer = TlsSupport.createServerSocket(
                port = 0,
                bindAddress = "127.0.0.1",
                ipFamily = IpAddressFamily.IPV4_ONLY,
                serverConfig = TlsServerConfig(bundle.pkcs12Bytes, bundle.password)
            )
            val port = tlsServer.localPort
            val serverJob = async(Dispatchers.IO) {
                runCatching {
                    tlsServer.use { ss ->
                        ss.accept().use { s -> s.getInputStream().read() }
                    }
                }
            }
            try {
                val startMs = System.currentTimeMillis()
                val events = RawTcpFileSender().sendStream(
                    config = TcpSendConfig(
                        host = "localhost",
                        port = port,
                        waitForPortTimeoutSec = 10,
                        bindToWifiLan = false,
                        tlsConfig = TlsConfig(
                            enabled = true,
                            verifyCertificate = false,
                            pinnedCertSha256 = "0".repeat(64)
                        )
                    ),
                    totalBytes = 4L,
                    openInputStream = { ByteArrayInputStream("TEST".toByteArray()) }
                ).toList()
                val elapsedMs = System.currentTimeMillis() - startMs

                assertTrue(events.any { it is TransferEvent.Failed })
                assertTrue("TLS pin rejection must fail fast instead of retrying for 10s, took ${elapsedMs}ms", elapsedMs < 2_500L)
            } finally {
                runCatching { tlsServer.close() }
                serverJob.cancel()
            }
        }
    }

    @Test
    fun probePortSendsRstAndRecordsGateProbeOnlyWhenReachable() = runBlocking<Unit> {
        withTimeout(5_000L) {
            val gate = TargetConnectionGate()
            val sender = RawTcpFileSender(targetGate = gate)

            LoopbackTestServers.SingleShotTcpReceiver().use { receiver ->
                val result = sender.probePort("127.0.0.1", receiver.port, timeoutMs = 1_000, bindToWifiLan = false)
                assertTrue("Expected Reachable probe result", result is ProbeResult.Reachable)
                assertTrue(gate.wasRecentlyProbed("127.0.0.1", receiver.port))
                // Verify single-shot receiver observed TCP RST rather than clean 0-byte EOF
                val outcome = receiver.peerOutcome.await()
                assertTrue("Expected RST on probe close, got $outcome", outcome.startsWith("RESET:"))
            }

            val closedPort = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
            val unreachable = sender.probePort("127.0.0.1", closedPort, timeoutMs = 500, bindToWifiLan = false)
            assertTrue(unreachable is ProbeResult.Unreachable)
            assertFalse(gate.wasRecentlyProbed("127.0.0.1", closedPort))
        }
    }

    @Test
    fun tryConnectForReuseAndStreamingFractionAndConfigBoundsBehaveCorrectly() = runBlocking<Unit> {
        withTimeout(5_000L) {
            // Streaming.fraction boundary math
            assertEquals(-1f, TransferEvent.Streaming(100, -1, 1000).fraction, 0.0001f)
            assertEquals(-1f, TransferEvent.Streaming(100, 0, 1000).fraction, 0.0001f)
            assertEquals(0.5f, TransferEvent.Streaming(50, 100, 1000).fraction, 0.0001f)
            assertEquals(1f, TransferEvent.Streaming(200, 100, 1000).fraction, 0.0001f)

            // TcpSendConfig additional bounds
            assertThrows(IllegalArgumentException::class.java) { TcpSendConfig("127.0.0.1", 9021, waitForPortTimeoutSec = -1) }
            assertThrows(IllegalArgumentException::class.java) { TcpSendConfig("127.0.0.1", 9021, waitForPortPollIntervalMs = 0) }
            assertThrows(IllegalArgumentException::class.java) { TcpSendConfig("127.0.0.1", 9021, bufferSizeBytes = 5 * 1024 * 1024) }
            assertThrows(IllegalArgumentException::class.java) { TcpSendConfig("127.0.0.1", 9021, maxReplyBytes = -1) }
            assertThrows(IllegalArgumentException::class.java) { TcpSendConfig("127.0.0.1", 9021, sourcePort = 70000) }
            assertThrows(IllegalArgumentException::class.java) { TcpSendConfig("127.0.0.1", 9021, socketReceiveBufferBytes = -1) }
            assertThrows(IllegalArgumentException::class.java) { TcpSendConfig("127.0.0.1", 9021, writeStallTimeoutMs = -1) }
            assertThrows(IllegalArgumentException::class.java) { TcpSendConfig("127.0.0.1", 9021, refusedRetryAfterProbeMs = -1) }

            // tryConnectForReuse: live socket when reachable, null when closed
            val sender = RawTcpFileSender()
            LoopbackTestServers.SingleShotTcpReceiver().use { receiver ->
                val pair = sender.tryConnectForReuse("127.0.0.1", receiver.port, timeoutMs = 1_000, bindToWifiLan = false)
                assertNotNull(pair)
                sender.abortSocketWithRst(pair!!.first)
            }
            val closedPort = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
            assertNull(sender.tryConnectForReuse("127.0.0.1", closedPort, timeoutMs = 500, bindToWifiLan = false))
        }
    }
}
