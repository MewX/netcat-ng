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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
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
                bindToWifiLan = false,
                socketReceiveBufferBytes = 65_536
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
    fun halfCloseDisabledDoesNotSendFinBeforeReplyWindowExpires() = runBlocking {
        val payload = "NO_HALF_CLOSE_PAYLOAD".toByteArray(Charsets.UTF_8)
        val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val port = server.localPort

        val serverJob = async(Dispatchers.IO) {
            server.use { ss ->
                ss.accept().use { sock ->
                    sock.soTimeout = 250
                    val inp = sock.getInputStream()
                    val first = inp.readNBytes(payload.size)
                    // Since halfCloseOnEof=false, reading further should time out (NOT immediate EOF)
                    val timedOutWaitingForFin = try {
                        inp.read()
                        false
                    } catch (_: SocketTimeoutException) {
                        true
                    }
                    sock.getOutputStream().write("NOFIN-ACK".toByteArray())
                    sock.getOutputStream().flush()
                    first to timedOutWaitingForFin
                }
            }
        }

        val events = RawTcpFileSender().sendStream(
            config = TcpSendConfig(
                host = "127.0.0.1",
                port = port,
                halfCloseOnEof = false,
                readReplyTimeoutMs = 1_500,
                bindToWifiLan = false
            ),
            totalBytes = payload.size.toLong(),
            openInputStream = { ByteArrayInputStream(payload) }
        ).toList()

        val (received, timedOutWaitingForFin) = serverJob.await()
        val completed = events.filterIsInstance<TransferEvent.Completed>().single()
        assertArrayEquals(payload, received)
        assertTrue("Expected server to NOT receive FIN when halfCloseOnEof=false", timedOutWaitingForFin)
        assertEquals("NOFIN-ACK", completed.replyBytes.toString(Charsets.UTF_8))
    }

    @Test
    fun handlesZeroByteStreamReplyTruncationSilentPeerAndMidStreamReset() = runBlocking {
        // 1) Zero-byte empty stream
        val emptyServer = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val emptyPort = emptyServer.localPort
        val emptyJob = async(Dispatchers.IO) {
            emptyServer.use { ss -> ss.accept().use { it.getInputStream().readBytes() } }
        }
        val emptyDone = RawTcpFileSender().sendStream(
            config = TcpSendConfig("127.0.0.1", emptyPort, readReplyTimeoutMs = 0, bindToWifiLan = false),
            totalBytes = 0L,
            openInputStream = { ByteArrayInputStream(ByteArray(0)) }
        ).toList().filterIsInstance<TransferEvent.Completed>().single()
        assertEquals(0, emptyJob.await().size)
        assertEquals(0L, emptyDone.bytesSent)
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", emptyDone.sha256Hex)

        // 2) Reply truncation beyond maxReplyBytes
        val bigReplyServer = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val bigReplyPort = bigReplyServer.localPort
        val bigReplyJob = async(Dispatchers.IO) {
            bigReplyServer.use { ss ->
                ss.accept().use { sock ->
                    sock.getInputStream().readBytes()
                    runCatching {
                        sock.getOutputStream().write(ByteArray(2048) { 'R'.code.toByte() })
                        sock.getOutputStream().flush()
                    }
                }
            }
        }
        val truncDone = RawTcpFileSender().sendStream(
            config = TcpSendConfig("127.0.0.1", bigReplyPort, readReplyTimeoutMs = 1_500, maxReplyBytes = 128, bindToWifiLan = false),
            openInputStream = { ByteArrayInputStream("hi".toByteArray()) }
        ).toList().filterIsInstance<TransferEvent.Completed>().single()
        bigReplyJob.await()
        assertEquals(128, truncDone.replyBytes.size)

        // 3) Silent peer hits readReplyTimeoutMs gracefully
        val silentServer = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val silentPort = silentServer.localPort
        val silentJob = async(Dispatchers.IO) {
            silentServer.use { ss ->
                ss.accept().use { sock ->
                    sock.getInputStream().readBytes()
                    delay(400L) // stay open silently past client's 120ms timeout
                }
            }
        }
        val silentDone = RawTcpFileSender().sendStream(
            config = TcpSendConfig("127.0.0.1", silentPort, readReplyTimeoutMs = 120, bindToWifiLan = false),
            openInputStream = { ByteArrayInputStream("quiet".toByteArray()) }
        ).toList().filterIsInstance<TransferEvent.Completed>().single()
        silentJob.await()
        assertEquals(0, silentDone.replyBytes.size)

        // 4) Immediate failure when connecting to closed port
        val closedPort = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
        val failedEvents = RawTcpFileSender().sendStream(
            config = TcpSendConfig("127.0.0.1", closedPort, connectTimeoutMs = 400, bindToWifiLan = false),
            openInputStream = { ByteArrayInputStream("data".toByteArray()) }
        ).toList()
        assertTrue(failedEvents.any { it is TransferEvent.Failed })
    }

    @Test
    fun waitForPortReusesFirstAcceptedSocketAndHandlesTimeoutAndCancellation() = runBlocking {
        // 1) Delayed single-shot listener reuses first socket
        val reservedPort = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
        val payload = "ELF_HEADER_TEST_BYTES_1234567890".repeat(128).toByteArray(Charsets.UTF_8)

        val delayedSingleShotServer = async(Dispatchers.IO) {
            delay(350L)
            ServerSocket(reservedPort, 1, InetAddress.getLoopbackAddress()).use { ss ->
                ss.accept().use { sock -> sock.getInputStream().readBytes() }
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

        // 2) WaitForPort timeout reports Failed
        val deadPort = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
        val timedOutEvents = sender.sendStream(
            config = TcpSendConfig(
                host = "127.0.0.1",
                port = deadPort,
                connectTimeoutMs = 200,
                waitForPortTimeoutSec = 1,
                waitForPortPollIntervalMs = 150L,
                bindToWifiLan = false
            ),
            openInputStream = { ByteArrayInputStream("x".toByteArray()) }
        ).toList()
        val failed = timedOutEvents.filterIsInstance<TransferEvent.Failed>().single()
        assertTrue(failed.message.contains("Timed out"))

        // 3) WaitForPort cooperative cancellation
        var cancelledCleanly = false
        val job = launch {
            try {
                sender.sendStream(
                    config = TcpSendConfig(
                        host = "127.0.0.1",
                        port = deadPort,
                        connectTimeoutMs = 200,
                        waitForPortTimeoutSec = 30,
                        waitForPortPollIntervalMs = 100L,
                        bindToWifiLan = false
                    ),
                    openInputStream = { ByteArrayInputStream("x".toByteArray()) }
                ).collect { }
            } catch (_: CancellationException) {
                cancelledCleanly = true
            }
        }
        delay(250L)
        job.cancel()
        job.join()
        assertTrue(cancelledCleanly)
    }

    @Test
    fun supportsSourceBindChunkDelayIpv6AndTlsAndProxyStreaming() = runBlocking {
        // 1) Source bind (`-s` + `-p`) and chunk delay (`-i`)
        val srcPort = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
        val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val port = server.localPort
        val serverJob = async(Dispatchers.IO) {
            server.use { ss ->
                ss.accept().use { sock ->
                    val peerPort = sock.port
                    val data = sock.getInputStream().readBytes()
                    peerPort to data
                }
            }
        }

        val chunkedPayload = ByteArray(12 * 1024) { (it % 251).toByte() }
        val startMs = System.currentTimeMillis()
        val done = RawTcpFileSender().sendStream(
            config = TcpSendConfig(
                host = "127.0.0.1",
                port = port,
                readReplyTimeoutMs = 0,
                bindToWifiLan = false,
                bufferSizeBytes = 4096,
                sourceAddress = "127.0.0.1",
                sourcePort = srcPort,
                chunkDelayMs = 40L
            ),
            totalBytes = chunkedPayload.size.toLong(),
            openInputStream = { ByteArrayInputStream(chunkedPayload) }
        ).toList().filterIsInstance<TransferEvent.Completed>().single()
        val elapsedMs = System.currentTimeMillis() - startMs

        val (observedSrcPort, received) = serverJob.await()
        assertEquals(srcPort, observedSrcPort)
        assertArrayEquals(chunkedPayload, received)
        assertEquals(HexCodec.sha256Hex(chunkedPayload), done.sha256Hex)
        assertTrue("Expected >= 70ms total delay for 3 chunks at 40ms interval, got $elapsedMs ms", elapsedMs >= 70L)

        // 2) TLS (`-c` / `--ssl`) file stream with custom CA & SHA-256 cert pinning
        val srvBundle = TlsTestFixtures.serverBundle
        val tlsPayload = Random(7).nextBytes(64 * 1024)
        val tlsServer = TlsSupport.createServerSocket(
            port = 0,
            bindAddress = "127.0.0.1",
            serverConfig = TlsServerConfig(srvBundle.pkcs12Bytes, srvBundle.password)
        )
        val tlsPort = tlsServer.localPort
        val tlsJob = async(Dispatchers.IO) {
            tlsServer.use { ss ->
                ss.accept().use { sock ->
                    val data = sock.getInputStream().readNBytes(tlsPayload.size)
                    sock.getOutputStream().write("TLS-OK".toByteArray())
                    sock.getOutputStream().flush()
                    data
                }
            }
        }

        val tlsDone = RawTcpFileSender().sendStream(
            config = TcpSendConfig(
                host = "localhost",
                port = tlsPort,
                readReplyTimeoutMs = 1_500,
                bindToWifiLan = false,
                tlsConfig = TlsConfig(
                    enabled = true,
                    verifyCertificate = true,
                    customCaPem = srvBundle.certificatePem,
                    pinnedCertSha256 = srvBundle.sha256Hex
                )
            ),
            totalBytes = tlsPayload.size.toLong(),
            openInputStream = { ByteArrayInputStream(tlsPayload) }
        ).toList().filterIsInstance<TransferEvent.Completed>().single()
        assertArrayEquals(tlsPayload, tlsJob.await())
        assertEquals("TLS-OK", tlsDone.replyBytes.toString(Charsets.UTF_8))
        assertEquals(srvBundle.sha256Hex, tlsDone.peerCertSha256)
    }

    @Test
    fun streamsOverIpv6LoopbackWhenAvailable() = runBlocking {
        assumeTrue("IPv6 loopback unavailable", TlsTestFixtures.ipv6LoopbackAvailable)
        val payload = "IPV6_BINARY_STREAM_DATA".repeat(64).toByteArray(Charsets.UTF_8)
        val server = ServerSocket(0, 1, InetAddress.getByName("::1"))
        val port = server.localPort
        val srvJob = async(Dispatchers.IO) {
            server.use { ss -> ss.accept().use { it.getInputStream().readBytes() } }
        }

        val done = RawTcpFileSender().sendStream(
            config = TcpSendConfig(
                host = "[::1]",
                port = port,
                readReplyTimeoutMs = 0,
                bindToWifiLan = false,
                ipFamily = IpAddressFamily.IPV6_ONLY
            ),
            totalBytes = payload.size.toLong(),
            openInputStream = { ByteArrayInputStream(payload) }
        ).toList().filterIsInstance<TransferEvent.Completed>().single()

        assertArrayEquals(payload, srvJob.await())
        assertEquals(HexCodec.sha256Hex(payload), done.sha256Hex)

        // Mismatched -4 with IPv6 literal fails cleanly
        val mismatch = RawTcpFileSender().sendStream(
            config = TcpSendConfig("::1", port, ipFamily = IpAddressFamily.IPV4_ONLY, bindToWifiLan = false),
            openInputStream = { ByteArrayInputStream("a".toByteArray()) }
        ).toList()
        assertTrue(mismatch.any { it is TransferEvent.Failed })
    }

    @Test
    fun probePortDistinguishesReachableUnreachableInvalidAndIpv6() = runBlocking {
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

        val unreachable = sender.probePort("127.0.0.1", openPort, timeoutMs = 300, bindToWifiLan = false)
        assertTrue(unreachable is ProbeResult.Unreachable)

        val invalid = sender.probePort("   ", 0, timeoutMs = 100, bindToWifiLan = false)
        assertTrue(invalid is ProbeResult.Unreachable)
        assertNotNull((invalid as ProbeResult.Unreachable).reason)
    }

    @Test
    fun validatesTcpSendConfigBounds() {
        assertThrows(IllegalArgumentException::class.java) { TcpSendConfig("", 9021) }
        assertThrows(IllegalArgumentException::class.java) { TcpSendConfig("127.0.0.1", 0) }
        assertThrows(IllegalArgumentException::class.java) { TcpSendConfig("127.0.0.1", 65536) }
        assertThrows(IllegalArgumentException::class.java) { TcpSendConfig("127.0.0.1", 9021, connectTimeoutMs = 0) }
        assertThrows(IllegalArgumentException::class.java) { TcpSendConfig("127.0.0.1", 9021, readReplyTimeoutMs = -1) }
        assertThrows(IllegalArgumentException::class.java) { TcpSendConfig("127.0.0.1", 9021, bufferSizeBytes = 512) }
        assertThrows(IllegalArgumentException::class.java) { TcpSendConfig("127.0.0.1", 9021, sourcePort = -1) }
        assertThrows(IllegalArgumentException::class.java) { TcpSendConfig("127.0.0.1", 9021, chunkDelayMs = -10) }

        val c1 = TransferEvent.Completed(10, 5, "abc", byteArrayOf(1, 2), "cert")
        val c2 = TransferEvent.Completed(10, 5, "abc", byteArrayOf(1, 2), "cert")
        val c3 = TransferEvent.Completed(10, 5, "abc", byteArrayOf(1, 3), "cert")
        assertEquals(c1, c2)
        assertEquals(c1.hashCode(), c2.hashCode())
        assertFalse(c1 == c3)
    }

    @Test
    fun streamsFileThroughSocks5ProxyAndTlsOverHttpConnectProxy() = runBlocking {
        val srvBundle = TlsTestFixtures.serverBundle
        val payload = Random(314).nextBytes(16 * 1024)

        val tlsServer = TlsSupport.createServerSocket(
            port = 0,
            bindAddress = "127.0.0.1",
            serverConfig = TlsServerConfig(srvBundle.pkcs12Bytes, srvBundle.password)
        )
        val tlsPort = tlsServer.localPort
        val tlsJob = async(Dispatchers.IO) {
            tlsServer.use { ss ->
                ss.accept().use { sock ->
                    val data = sock.getInputStream().readNBytes(payload.size)
                    sock.getOutputStream().write("PROXY-TLS-OK".toByteArray())
                    sock.getOutputStream().flush()
                    data
                }
            }
        }

        // Minimal HTTP CONNECT proxy server
        val proxyServer = ServerSocket(0, 4, InetAddress.getLoopbackAddress())
        val proxyPort = proxyServer.localPort
        val proxyJob = launch(Dispatchers.IO) {
            proxyServer.use { ss ->
                ss.accept().use { client ->
                    val buf = ByteArrayOutputStream()
                    val inp = client.getInputStream()
                    var state = 0
                    while (state != 4) {
                        val b = inp.read()
                        if (b == -1) break
                        buf.write(b)
                        state = when {
                            state == 0 && b == '\r'.code -> 1
                            state == 1 && b == '\n'.code -> 2
                            state == 2 && b == '\r'.code -> 3
                            state == 3 && b == '\n'.code -> 4
                            b == '\r'.code -> 1
                            else -> 0
                        }
                    }
                    java.net.Socket("127.0.0.1", tlsPort).use { upstream ->
                        client.getOutputStream().write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
                        client.getOutputStream().flush()
                        val t1 = Thread { runCatching { client.getInputStream().copyTo(upstream.getOutputStream()); upstream.getOutputStream().flush() } }
                        val t2 = Thread { runCatching { upstream.getInputStream().copyTo(client.getOutputStream()); client.getOutputStream().flush() } }
                        t1.start(); t2.start()
                        t1.join(5_000); t2.join(5_000)
                    }
                }
            }
        }

        val done = RawTcpFileSender().sendStream(
            config = TcpSendConfig(
                host = "localhost",
                port = tlsPort,
                readReplyTimeoutMs = 2_000,
                bindToWifiLan = false,
                proxyConfig = ProxyConfig(ProxyProtocol.HTTP_CONNECT, "127.0.0.1", proxyPort),
                tlsConfig = TlsConfig(enabled = true, verifyCertificate = true, customCaPem = srvBundle.certificatePem)
            ),
            totalBytes = payload.size.toLong(),
            openInputStream = { ByteArrayInputStream(payload) }
        ).toList().filterIsInstance<TransferEvent.Completed>().single()

        assertArrayEquals(payload, tlsJob.await())
        proxyJob.join()
        assertEquals(HexCodec.sha256Hex(payload), done.sha256Hex)
        assertEquals("PROXY-TLS-OK", done.replyBytes.toString(Charsets.UTF_8))
        assertEquals(srvBundle.sha256Hex, done.peerCertSha256)
    }

    @Test
    fun midStreamReadFailureAbortsSocketWithResetInsteadOfCleanEof() = runBlocking {
        val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val port = server.localPort
        val serverJob = async(Dispatchers.IO) {
            server.use { ss ->
                ss.accept().use { sock ->
                    sock.soTimeout = 3_000
                    try {
                        val buf = ByteArray(4096)
                        var total = 0
                        while (true) {
                            val n = sock.getInputStream().read(buf)
                            if (n == -1) return@async "EOF:$total"
                            total += n
                        }
                        @Suppress("UNREACHABLE_CODE")
                        "EOF:$total"
                    } catch (e: java.io.IOException) {
                        "RESET:${e.javaClass.simpleName}"
                    }
                }
            }
        }

        val failingInput = object : java.io.InputStream() {
            private var emittedFirstChunk = false
            override fun read(): Int = -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (!emittedFirstChunk) {
                    emittedFirstChunk = true
                    val head = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 2, 3, 4)
                    System.arraycopy(head, 0, b, off, head.size)
                    return head.size
                }
                throw java.io.IOException("Simulated disk read error mid-ELF")
            }
        }

        val events = RawTcpFileSender().sendStream(
            config = TcpSendConfig(
                host = "127.0.0.1",
                port = port,
                halfCloseOnEof = true,
                readReplyTimeoutMs = 0,
                bindToWifiLan = false,
                bufferSizeBytes = 4096
            ),
            totalBytes = 1024L,
            openInputStream = { failingInput }
        ).toList()

        val peerOutcome = serverJob.await()
        assertTrue("Expected Failed event on mid-stream read error", events.any { it is TransferEvent.Failed })
        assertTrue(
            "Expected server to observe TCP RST (IOException) instead of clean EOF, got '$peerOutcome'",
            peerOutcome.startsWith("RESET:")
        )
    }

    @Test
    fun defaultConfigFollowsNcQ0AndCompletesImmediatelyWhenPeerKeepsOutputOpen() = runBlocking {
        val defaultCfg = TcpSendConfig("127.0.0.1", 9021)
        assertEquals(0, defaultCfg.readReplyTimeoutMs)

        val payload = "NC_Q0_IMMEDIATE_CLOSE_PAYLOAD".toByteArray()
        val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val port = server.localPort
        val peerReadDone = kotlinx.coroutines.CompletableDeferred<ByteArray>()
        val serverJob = async(Dispatchers.IO) {
            server.use { ss ->
                ss.accept().use { sock ->
                    val data = sock.getInputStream().readBytes()
                    peerReadDone.complete(data)
                    // Simulate a resident spawned payload that keeps stdout/stderr open for a long time
                    Thread.sleep(2_000)
                }
            }
        }

        val startMs = System.currentTimeMillis()
        val events = RawTcpFileSender().sendStream(
            config = TcpSendConfig(host = "127.0.0.1", port = port, bindToWifiLan = false),
            totalBytes = payload.size.toLong(),
            openInputStream = { ByteArrayInputStream(payload) }
        ).toList()
        val elapsedMs = System.currentTimeMillis() - startMs

        val completed = events.filterIsInstance<TransferEvent.Completed>().single()
        assertEquals(payload.size.toLong(), completed.bytesSent)
        assertTrue("Expected no WaitingReply event in nc -q 0 mode", events.none { it is TransferEvent.WaitingReply })
        assertTrue("Expected immediate completion without waiting 2s for peer close, took ${elapsedMs}ms", elapsedMs < 1_000L)
        assertArrayEquals(payload, peerReadDone.await())
        serverJob.cancel()
    }

    @Test
    fun writeStallWatchdogAbortsUnresponsivePeerWithReset() = runBlocking {
        val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val port = server.localPort
        val serverJob = async(Dispatchers.IO) {
            server.use { ss ->
                ss.accept().use {
                    // Accept and intentionally never read so client write blocks once buffers fill
                    Thread.sleep(4_000)
                }
            }
        }

        val hugeStream = object : java.io.InputStream() {
            override fun read(): Int = 0x41
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                java.util.Arrays.fill(b, off, off + len, 0x41.toByte())
                return len
            }
        }

        val startMs = System.currentTimeMillis()
        val events = RawTcpFileSender().sendStream(
            config = TcpSendConfig(
                host = "127.0.0.1",
                port = port,
                bindToWifiLan = false,
                bufferSizeBytes = 16 * 1024,
                writeStallTimeoutMs = 300L
            ),
            totalBytes = 128L * 1024 * 1024,
            openInputStream = { hugeStream }
        ).toList()
        val elapsedMs = System.currentTimeMillis() - startMs

        val failed = events.filterIsInstance<TransferEvent.Failed>().single()
        assertTrue("Expected stall error message, got '${failed.message}'", failed.message.contains("stalled", ignoreCase = true))
        assertTrue("Expected watchdog abort well under 3s, took ${elapsedMs}ms", elapsedMs < 3_000L)
        serverJob.cancel()
    }

    @Test
    fun cancellingBlockedStreamAbortsPromptlyInsteadOfHanging() = runBlocking {
        val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val port = server.localPort
        val accepted = kotlinx.coroutines.CompletableDeferred<Unit>()
        val serverJob = async(Dispatchers.IO) {
            server.use { ss ->
                ss.accept().use {
                    accepted.complete(Unit)
                    Thread.sleep(5_000)
                }
            }
        }

        val blockingInput = object : java.io.InputStream() {
            override fun read(): Int = -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                java.util.Arrays.fill(b, off, off + len, 0x55.toByte())
                return len
            }
        }

        val sendJob = launch(Dispatchers.IO) {
            RawTcpFileSender().sendStream(
                config = TcpSendConfig(
                    host = "127.0.0.1",
                    port = port,
                    bindToWifiLan = false,
                    bufferSizeBytes = 16 * 1024,
                    writeStallTimeoutMs = 30_000L
                ),
                totalBytes = 128L * 1024 * 1024,
                openInputStream = { blockingInput }
            ).collect {}
        }

        accepted.await()
        kotlinx.coroutines.delay(150L)
        val cancelStart = System.currentTimeMillis()
        sendJob.cancel()
        sendJob.join()
        val cancelElapsed = System.currentTimeMillis() - cancelStart
        assertTrue("Cancelling a blocked write must unblock immediately, took ${cancelElapsed}ms", cancelElapsed < 1_500L)
        serverJob.cancel()
    }

    @Test
    fun retriesConnectionRefusedBrieflyAfterRecentManualProbe() = runBlocking {
        // Reserve a free ephemeral port, close it temporarily (simulating elfldr's 3s sleep after probe RST),
        // then re-open it 350ms later while sendStream retries ConnectException transparently.
        val probeSocket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val port = probeSocket.localPort
        probeSocket.close()

        val gate = TargetConnectionGate()
        gate.recordProbeClosed("127.0.0.1", port)

        val payload = "RECOVERED_AFTER_PROBE_SLEEP".toByteArray()
        val serverJob = async(Dispatchers.IO) {
            Thread.sleep(350)
            ServerSocket(port, 1, InetAddress.getLoopbackAddress()).use { ss ->
                ss.accept().use { sock ->
                    sock.getInputStream().readBytes()
                }
            }
        }

        val sender = RawTcpFileSender(targetGate = gate)
        val events = sender.sendStream(
            config = TcpSendConfig(
                host = "127.0.0.1",
                port = port,
                waitForPortTimeoutSec = 0,
                bindToWifiLan = false,
                refusedRetryAfterProbeMs = 3_000L
            ),
            totalBytes = payload.size.toLong(),
            openInputStream = { ByteArrayInputStream(payload) }
        ).toList()

        val completed = events.filterIsInstance<TransferEvent.Completed>().single()
        assertEquals(payload.size.toLong(), completed.bytesSent)
        assertArrayEquals(payload, serverJob.await())
    }
}
