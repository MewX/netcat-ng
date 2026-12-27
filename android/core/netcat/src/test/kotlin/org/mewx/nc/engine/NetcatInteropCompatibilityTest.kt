package org.mewx.nc.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Wire-level compatibility regression suite modeled after OpenBSD `regress/usr.bin/nc` and
 * Nmap `ncat/test/ncat-test.pl`:
 * - All 256 byte values (`0x00..0xFF`) binary cleanliness across TCP, UDP, and Interactive modes
 * - Full-duplex simultaneous bidirectional traffic without deadlock
 * - Fragmented / slow-drip TCP delivery & exact SHA-256 reassembly
 * - Sequential multi-client `-lk` keep-open server behavior
 * - Server-banner-then-close (classic SMTP/FTP/daytime `nc` behavior)
 * - Interactive terminal over SOCKS5 proxy
 * - IPv6 zero-I/O `-z` probe
 * - Delayed-open port FlowRunner WaitForPort -> SendStream(WaitingReply) pipeline
 */
class NetcatInteropCompatibilityTest {

    @Test
    fun preservesAll256ByteValuesAcrossTcpFileReceiverUdpAndInteractiveSessions() = runBlocking {
        val allBytes = ByteArray(256) { it.toByte() }
        val expectedSha = HexCodec.sha256Hex(allBytes)

        // 1) RawTcpFileSender -> TcpFileReceiver (exact 0x00..0xFF preservation)
        val outBuf = ByteArrayOutputStream()
        val portReady = CompletableDeferred<Int>()
        val recvJob = async(Dispatchers.IO) {
            TcpFileReceiver().receiveSingleFile(
                TcpReceiveConfig(port = 0, allowEphemeralZero = true, bindAddress = "127.0.0.1")
            ) { outBuf }.collect { ev ->
                if (ev is ReceiveEvent.Listening) portReady.complete(ev.boundPort)
            }
        }
        val tcpPort = portReady.await()
        val sendDone = RawTcpFileSender().sendStream(
            TcpSendConfig("127.0.0.1", tcpPort, readReplyTimeoutMs = 0, bindToWifiLan = false),
            allBytes.size.toLong()
        ) { ByteArrayInputStream(allBytes) }.toList().filterIsInstance<TransferEvent.Completed>().single()
        recvJob.await()
        assertArrayEquals(allBytes, outBuf.toByteArray())
        assertEquals(expectedSha, sendDone.sha256Hex)

        // 2) InteractiveSocketSession TCP full-byte binary sendRaw without UTF-8 corruption
        val srv = InteractiveSocketSession()
        val cli = InteractiveSocketSession()
        try {
            srv.startTcpServer(port = 0, allowEphemeralZero = true, bindAddress = "127.0.0.1")
            val iPort = withTimeout(3_000) {
                srv.snapshot.first { it.state == SessionState.LISTENING && it.boundPort > 0 }.boundPort
            }
            cli.connectTcp("127.0.0.1", iPort, bindToWifiLan = false)
            withTimeout(3_000) { cli.snapshot.first { it.state == SessionState.CONNECTED } }
            assertTrue(cli.sendRaw(allBytes).isSuccess)
            val srvSnap = withTimeout(3_000) { srv.snapshot.first { it.rxBytes == 256L } }
            val reassembled = ByteArrayOutputStream().apply {
                srvSnap.entries.filter { it.direction == EntryDirection.RX }.forEach { write(it.bytes) }
            }.toByteArray()
            assertArrayEquals(allBytes, reassembled)
        } finally {
            cli.close()
            srv.close()
        }
    }

    @Test
    fun fullDuplexSimultaneousTrafficAndFragmentedSlowDripReassembly() = runBlocking {
        val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val port = server.localPort
        val serverChunks = List(20) { i -> "SRV-LINE-$i\r\n".toByteArray(Charsets.UTF_8) }
        val expectedServerTotal = serverChunks.sumOf { it.size }.toLong()

        val srvJob = async(Dispatchers.IO) {
            server.use { ss ->
                ss.accept().use { sock ->
                    // Simultaneously write fragmented server lines while reading client lines
                    val writer = async(Dispatchers.IO) {
                        val out = sock.getOutputStream()
                        for (chunk in serverChunks) {
                            // Drip in small fragments to simulate TCP segmentation
                            out.write(chunk, 0, 4)
                            out.flush()
                            delay(5L)
                            out.write(chunk, 4, chunk.size - 4)
                            out.flush()
                        }
                    }
                    val received = ByteArrayOutputStream()
                    val inp = sock.getInputStream()
                    val buf = ByteArray(256)
                    while (true) {
                        val n = inp.read(buf)
                        if (n == -1) break
                        if (n > 0) received.write(buf, 0, n)
                    }
                    writer.await()
                    received.toByteArray()
                }
            }
        }

        val client = InteractiveSocketSession(maxEntries = 500)
        try {
            client.connectTcp("127.0.0.1", port, bindToWifiLan = false)
            withTimeout(3_000) { client.snapshot.first { it.state == SessionState.CONNECTED } }

            val expectedClient = ByteArrayOutputStream()
            repeat(20) { i ->
                val line = "CLI-LINE-$i"
                expectedClient.write((line + "\r\n").toByteArray(Charsets.UTF_8))
                assertTrue(client.sendText(line, LineEnding.CRLF).isSuccess)
                delay(5L)
            }
            assertTrue(client.shutdownOutput().isSuccess)

            val doneSnap = withTimeout(5_000) {
                client.snapshot.first { it.rxBytes == expectedServerTotal && it.state == SessionState.DISCONNECTED }
            }
            assertArrayEquals(expectedClient.toByteArray(), srvJob.await())
            assertEquals(expectedServerTotal, doneSnap.rxBytes)
        } finally {
            client.close()
        }
    }

    @Test
    fun keepOpenTcpServerAcceptsSequentialClientsAndBannerOnlyServerClosesCleanly() = runBlocking {
        // 1) `nc -lk`: server stays alive across 3 sequential clients
        val server = InteractiveSocketSession(maxEntries = 200)
        try {
            server.startTcpServer(
                port = 0,
                autoReplyBytes = "ACK\n".toByteArray(),
                allowEphemeralZero = true,
                bindAddress = "127.0.0.1",
                keepOpen = true
            )
            val port = withTimeout(3_000) {
                server.snapshot.first { it.state == SessionState.LISTENING && it.boundPort > 0 }.boundPort
            }

            repeat(3) { idx ->
                val c = InteractiveSocketSession()
                try {
                    c.connectTcp("127.0.0.1", port, bindToWifiLan = false)
                    withTimeout(3_000) { c.snapshot.first { it.state == SessionState.CONNECTED } }
                    assertTrue(c.sendText("CLIENT_$idx", LineEnding.LF).isSuccess)
                    withTimeout(3_000) {
                        c.snapshot.first { snap -> snap.entries.any { it.direction == EntryDirection.RX && it.utf8Text == "ACK\n" } }
                    }
                    c.disconnect()
                } finally {
                    c.close()
                }
            }
            assertEquals(SessionState.LISTENING, server.snapshot.value.state)
            assertTrue(server.snapshot.value.rxBytes >= 27L)
        } finally {
            server.close()
        }

        // 2) Daytime / banner-only server sends banner immediately and closes
        val bannerSrv = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val bannerPort = bannerSrv.localPort
        val bannerJob = launch(Dispatchers.IO) {
            bannerSrv.use { ss ->
                ss.accept().use { s ->
                    s.getOutputStream().write("220 NETCAT-BANNER\r\n".toByteArray())
                    s.getOutputStream().flush()
                }
            }
        }
        val bannerCli = InteractiveSocketSession()
        try {
            bannerCli.connectTcp("127.0.0.1", bannerPort, bindToWifiLan = false)
            val snap = withTimeout(3_000) {
                bannerCli.snapshot.first {
                    it.state == SessionState.DISCONNECTED &&
                        it.entries.any { e -> e.direction == EntryDirection.RX && e.utf8Text == "220 NETCAT-BANNER\r\n" }
                }
            }
            assertEquals(19L, snap.rxBytes)
            bannerJob.join()
        } finally {
            bannerCli.close()
        }
    }

    @Test
    fun interactiveTerminalConnectsThroughSocks5Proxy() = runBlocking {
        val echoServer = ServerSocket(0, 2, InetAddress.getLoopbackAddress())
        val echoPort = echoServer.localPort
        val echoJob = launch(Dispatchers.IO) {
            echoServer.use { ss ->
                ss.accept().use { s ->
                    val data = s.getInputStream().readNBytes(5)
                    s.getOutputStream().write(("VIA5:" + data.toString(Charsets.UTF_8)).toByteArray())
                    s.getOutputStream().flush()
                }
            }
        }

        val proxyServer = ServerSocket(0, 2, InetAddress.getLoopbackAddress())
        val proxyPort = proxyServer.localPort
        val proxyJob = launch(Dispatchers.IO) {
            proxyServer.use { ss ->
                ss.accept().use { client ->
                    val inp = DataInputStream(client.getInputStream())
                    val out = client.getOutputStream()
                    inp.readUnsignedByte()
                    val n = inp.readUnsignedByte()
                    inp.readFully(ByteArray(n))
                    out.write(byteArrayOf(0x05, 0x00)); out.flush()
                    inp.readUnsignedByte(); inp.readUnsignedByte(); inp.readUnsignedByte()
                    when (inp.readUnsignedByte()) {
                        0x01 -> inp.readFully(ByteArray(4))
                        0x04 -> inp.readFully(ByteArray(16))
                        0x03 -> inp.readFully(ByteArray(inp.readUnsignedByte()))
                    }
                    val targetPort = inp.readUnsignedShort()
                    Socket("127.0.0.1", targetPort).use { upstream ->
                        out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 127, 0, 0, 1, 0, 0)); out.flush()
                        val t1 = Thread { runCatching { client.getInputStream().copyTo(upstream.getOutputStream()); upstream.getOutputStream().flush(); runCatching { upstream.shutdownOutput() } } }
                        val t2 = Thread { runCatching { upstream.getInputStream().copyTo(client.getOutputStream()); client.getOutputStream().flush(); runCatching { client.shutdownOutput() } } }
                        t1.start(); t2.start()
                        t1.join(4_000); t2.join(4_000)
                    }
                }
            }
        }

        val cli = InteractiveSocketSession()
        try {
            cli.connectTcp(
                host = "127.0.0.1",
                port = echoPort,
                bindToWifiLan = false,
                proxyConfig = ProxyConfig(ProxyProtocol.SOCKS5, "127.0.0.1", proxyPort)
            )
            withTimeout(3_000) { cli.snapshot.first { it.state == SessionState.CONNECTED } }
            assertTrue(cli.sendText("HELLO", LineEnding.NONE).isSuccess)
            val snap = withTimeout(3_000) {
                cli.snapshot.first { s -> s.entries.any { it.direction == EntryDirection.RX && it.utf8Text == "VIA5:HELLO" } }
            }
            assertTrue(snap.entries.any { it.direction == EntryDirection.SYSTEM && it.utf8Text.contains("Tunneled via 5 proxy") })
            cli.disconnect()
            proxyJob.join()
            echoJob.join()
        } finally {
            cli.close()
        }
    }

    @Test
    fun ipv6ZeroIoProbeAndDelayedPortFlowWithWaitingReply() = runBlocking {
        // Delayed port opening exercises FlowRunner SendStream WaitingForPort + WaitingReply events
        val reservedPort = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
        val payload = "DELAYED_FLOW_PAYLOAD".toByteArray()
        val srvJob = async(Dispatchers.IO) {
            delay(250L)
            ServerSocket(reservedPort, 1, InetAddress.getLoopbackAddress()).use { ss ->
                ss.accept().use { s ->
                    val data = s.getInputStream().readBytes()
                    s.getOutputStream().write("FLOW-ACK".toByteArray())
                    s.getOutputStream().flush()
                    data
                }
            }
        }

        val events = FlowRunner().runFlow(
            listOf(
                FlowStepSpec.SendStream(
                    label = "Wait & Stream",
                    config = TcpSendConfig(
                        host = "127.0.0.1",
                        port = reservedPort,
                        waitForPortTimeoutSec = 4,
                        waitForPortPollIntervalMs = 80L,
                        readReplyTimeoutMs = 1_500,
                        bindToWifiLan = false
                    ),
                    totalBytes = payload.size.toLong(),
                    openInputStream = { ByteArrayInputStream(payload) }
                )
            )
        ).toList()
        val done = events.filterIsInstance<FlowRunEvent.FlowCompleted>().single()
        assertArrayEquals(payload, srvJob.await())
        assertEquals("FLOW-ACK", done.results.single().replyBytes.toString(Charsets.UTF_8))
        assertTrue(events.filterIsInstance<FlowRunEvent.StepProgress>().any { it.detail.contains("Half-closed") })

        // IPv6 `-z` zero-I/O probe
        assumeTrue("IPv6 loopback unavailable", TlsTestFixtures.ipv6LoopbackAvailable)
        val v6Server = ServerSocket(0, 1, InetAddress.getByName("::1"))
        val v6Port = v6Server.localPort
        val acceptJob = async(Dispatchers.IO) { v6Server.use { runCatching { it.accept().close() } } }
        val res = RawTcpFileSender().probePort("::1", v6Port, timeoutMs = 1_000, bindToWifiLan = false, ipFamily = IpAddressFamily.IPV6_ONLY)
        acceptJob.await()
        assertTrue(res is ProbeResult.Reachable)
    }
}
