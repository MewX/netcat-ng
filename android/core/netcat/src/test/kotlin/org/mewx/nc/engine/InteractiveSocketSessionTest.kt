package org.mewx.nc.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket

class InteractiveSocketSessionTest {

    @Test
    fun tcpClientAndServerExchangeTextAndHexWithAutoReplyAndSingleSummary() = runBlocking {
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

            // Verify CRLF, CR, NONE line endings and HEX sending
            assertTrue(client.sendText("A", LineEnding.CRLF).isSuccess)
            assertTrue(client.sendText("B", LineEnding.CR).isSuccess)
            assertTrue(client.sendHex("DE AD BE EF").isSuccess)
            assertTrue(client.sendHex("ZZZ").isFailure)

            val serverSeenHex = withTimeout(3_000) {
                server.snapshot.first { snap -> snap.entries.any { it.direction == EntryDirection.RX && it.hexText.contains("de ad be ef") } }
            }
            assertTrue(serverSeenHex.rxBytes >= 14L)

            // Export both plain-text and canonical nc -o hexdump
            val textExport = client.formatExportLog(asHexDump = false)
            val hexExport = client.formatExportLog(asHexDump = true)
            assertTrue(textExport.contains("PING"))
            assertTrue(hexExport.contains("00000000"))
            assertTrue(hexExport.contains("de ad be ef"))

            // Disconnect emits exactly one session summary
            client.disconnect()
            client.disconnect()
            assertEquals(1, summaries.size)
            assertEquals("127.0.0.1", summaries[0].host)
            assertEquals(listenSnap.boundPort, summaries[0].port)
            assertEquals(14L, summaries[0].txBytes)
            assertTrue(summaries[0].rxBytes >= 5L)
            assertTrue(summaries[0].succeeded)

            // clearLog resets entries and byte counters
            client.clearLog()
            assertEquals(0, client.snapshot.value.entries.size)
            assertEquals(0L, client.snapshot.value.txBytes)
            assertEquals(0L, client.snapshot.value.rxBytes)
        } finally {
            client.close()
            server.close()
        }
    }

    @Test
    fun tcpHalfCloseShutdownOutputLetsServerFinishAndReply() = runBlocking {
        val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val port = server.localPort
        val allowReply = kotlinx.coroutines.CompletableDeferred<Unit>()
        val srvJob = async(Dispatchers.IO) {
            server.use { ss ->
                ss.accept().use { sock ->
                    // Server waits specifically for client FIN before responding
                    val req = sock.getInputStream().readBytes().toString(Charsets.UTF_8)
                    allowReply.await()
                    sock.getOutputStream().write(("DONE:$req").toByteArray(Charsets.UTF_8))
                    sock.getOutputStream().flush()
                    req
                }
            }
        }

        val client = InteractiveSocketSession(maxEntries = 100)
        try {
            client.connectTcp("127.0.0.1", port, bindToWifiLan = false)
            withTimeout(3_000) { client.snapshot.first { it.state == SessionState.CONNECTED } }

            assertTrue(client.sendText("REQ", LineEnding.NONE).isSuccess)
            assertTrue(client.shutdownOutput().isSuccess)
            assertTrue(client.snapshot.value.outputHalfClosed)

            // Further sends after half-close must fail cleanly while connection is still half-open
            assertTrue(client.sendText("LATE", LineEnding.NONE).isFailure)

            // Release server reply -> client must still receive post-EOF reply!
            allowReply.complete(Unit)
            val finalSnap = withTimeout(3_000) {
                client.snapshot.first { snap ->
                    snap.entries.any { it.direction == EntryDirection.RX && it.utf8Text == "DONE:REQ" } &&
                        snap.state == SessionState.DISCONNECTED
                }
            }
            assertEquals("REQ", srvJob.await())
            assertFalse(finalSnap.outputHalfClosed)
        } finally {
            allowReply.complete(Unit)
            client.close()
        }
    }

    @Test
    fun tcpServerSingleShotVsKeepOpenAndIdleTimeoutAndRecvLimit() = runBlocking {
        // 1) Single-shot (`keepOpen = false`) exits after 1 client disconnects
        val singleServer = InteractiveSocketSession(maxEntries = 100)
        val client = InteractiveSocketSession(maxEntries = 100)
        try {
            singleServer.startTcpServer(port = 0, allowEphemeralZero = true, keepOpen = false)
            val port = withTimeout(3_000) {
                singleServer.snapshot.first { it.state == SessionState.LISTENING && it.boundPort > 0 }.boundPort
            }
            client.connectTcp("127.0.0.1", port, bindToWifiLan = false)
            withTimeout(3_000) { client.snapshot.first { it.state == SessionState.CONNECTED } }
            client.sendText("ONCE", LineEnding.NONE)
            withTimeout(3_000) { singleServer.snapshot.first { it.rxBytes >= 4L } }
            client.disconnect()
            withTimeout(3_000) { singleServer.snapshot.first { it.state == SessionState.DISCONNECTED } }
        } finally {
            client.close()
            singleServer.close()
        }

        // 2) Client idle timeout (`-w`) disconnects cleanly when server is silent
        val silentServer = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val silentPort = silentServer.localPort
        val holdJob = async(Dispatchers.IO) {
            silentServer.use { ss ->
                ss.accept().use { delay(500L) }
            }
        }
        val timeoutClient = InteractiveSocketSession(maxEntries = 50)
        try {
            timeoutClient.connectTcp("127.0.0.1", silentPort, bindToWifiLan = false, idleTimeoutMs = 150)
            val snap = withTimeout(3_000) {
                timeoutClient.snapshot.first { it.state == SessionState.DISCONNECTED }
            }
            assertEquals("Idle timeout", snap.statusDetail)
            holdJob.await()
        } finally {
            timeoutClient.close()
        }

        // 3) `-W` maxRecvPackets stops reading after N chunks
        val burstServer = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val burstPort = burstServer.localPort
        val burstJob = async(Dispatchers.IO) {
            burstServer.use { ss ->
                ss.accept().use { sock ->
                    val out = sock.getOutputStream()
                    repeat(5) { i ->
                        runCatching {
                            out.write("PKT$i\n".toByteArray())
                            out.flush()
                            delay(60L)
                        }
                    }
                }
            }
        }
        val limitClient = InteractiveSocketSession(maxEntries = 50)
        try {
            limitClient.connectTcp("127.0.0.1", burstPort, bindToWifiLan = false, maxRecvPackets = 2)
            withTimeout(3_000) {
                limitClient.snapshot.first { it.state == SessionState.DISCONNECTED }
            }
            val rxCount = limitClient.snapshot.value.entries.count { it.direction == EntryDirection.RX }
            assertEquals(2, rxCount)
            burstJob.await()
        } finally {
            limitClient.close()
        }
    }

    @Test
    fun udpClientServerRoundTripInteractiveServerReplyLargePacketAndRingBuffer() = runBlocking {
        val server = InteractiveSocketSession(maxEntries = 50)
        val client = InteractiveSocketSession(maxEntries = 5)
        try {
            server.startUdpServer(port = 0, autoReplyBytes = null, allowEphemeralZero = true)
            val listenSnap = withTimeout(3_000) {
                server.snapshot.first { it.state == SessionState.LISTENING && it.boundPort > 0 }
            }

            // Sending on UDP_SERVER before any peer packet fails cleanly
            assertTrue(server.sendText("EARLY", LineEnding.NONE).isFailure)

            client.startUdpClient("127.0.0.1", listenSnap.boundPort, bindToWifiLan = false, broadcast = true)
            withTimeout(3_000) {
                client.snapshot.first { it.state == SessionState.CONNECTED }
            }

            // Send large 16 KiB UDP datagram
            val bigPayload = ByteArray(16 * 1024) { 'U'.code.toByte() }
            assertTrue(client.sendRaw(bigPayload).isSuccess)
            withTimeout(3_000) {
                server.snapshot.first { it.rxBytes >= bigPayload.size.toLong() && it.lastPeer != null }
            }

            // UDP_SERVER sends interactive manual reply back to the last UDP peer!
            assertTrue(server.sendText("MANUAL-UDP-REPLY", LineEnding.NONE).isSuccess)
            withTimeout(3_000) {
                client.snapshot.first { snap -> snap.entries.any { it.direction == EntryDirection.RX && it.utf8Text == "MANUAL-UDP-REPLY" } }
            }

            // Ring buffer caps client entries at maxEntries = 5
            repeat(8) { i ->
                assertTrue(client.sendText("MSG_$i", LineEnding.NONE).isSuccess)
                delay(15L)
            }
            assertTrue("Ring buffer should cap entries at 5", client.snapshot.value.entries.size <= 5)
        } finally {
            client.close()
            server.close()
        }
    }

    @Test
    fun connectionRefusedErrorIdleSendRejectionAndIpv6AndTlsInteractiveSessions() = runBlocking {
        // 1) Sending when idle fails cleanly; connection refused sets ERROR & failed summary
        val summaries = mutableListOf<TerminalSessionSummary>()
        val deadPort = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
        val errClient = InteractiveSocketSession(onSessionEnded = { summaries += it })
        try {
            assertTrue(errClient.sendText("NOPE").isFailure)
            assertTrue(errClient.shutdownOutput().isFailure)
            errClient.connectTcp("127.0.0.1", deadPort, timeoutMs = 500, bindToWifiLan = false)
            withTimeout(3_000) { errClient.snapshot.first { it.state == SessionState.ERROR } }
            assertEquals(1, summaries.size)
            assertFalse(summaries[0].succeeded)
        } finally {
            errClient.close()
        }

        // 2) TLS interactive session (client <-> TLS server)
        val srvBundle = TlsTestFixtures.serverBundle
        val tlsServer = InteractiveSocketSession()
        val tlsClient = InteractiveSocketSession()
        try {
            tlsServer.startTcpServer(
                port = 0,
                autoReplyBytes = "SEC-PONG\n".toByteArray(),
                allowEphemeralZero = true,
                bindAddress = "127.0.0.1",
                tlsServerConfig = TlsServerConfig(srvBundle.pkcs12Bytes, srvBundle.password)
            )
            val tlsPort = withTimeout(3_000) {
                tlsServer.snapshot.first { it.state == SessionState.LISTENING && it.boundPort > 0 }.boundPort
            }
            tlsClient.connectTcp(
                host = "localhost",
                port = tlsPort,
                bindToWifiLan = false,
                tlsConfig = TlsConfig(enabled = true, verifyCertificate = true, customCaPem = srvBundle.certificatePem)
            )
            withTimeout(3_000) { tlsClient.snapshot.first { it.state == SessionState.CONNECTED } }
            // TLS sockets cleanly reject half-close with an informative error
            assertTrue(tlsClient.shutdownOutput().isFailure)
            assertTrue(tlsClient.sendText("SEC-PING", LineEnding.LF).isSuccess)
            withTimeout(3_000) {
                tlsClient.snapshot.first { snap -> snap.entries.any { it.direction == EntryDirection.RX && it.utf8Text == "SEC-PONG\n" } }
            }
        } finally {
            tlsClient.close()
            tlsServer.close()
        }

        // 3) IPv6 TCP & UDP interactive sessions with bracketed `[::1]:port` peer formatting
        assumeTrue("IPv6 loopback unavailable", TlsTestFixtures.ipv6LoopbackAvailable)
        val v6Server = InteractiveSocketSession()
        val v6Client = InteractiveSocketSession()
        try {
            v6Server.startTcpServer(
                port = 0,
                autoReplyBytes = "V6OK".toByteArray(),
                allowEphemeralZero = true,
                bindAddress = "::1",
                ipFamily = IpAddressFamily.IPV6_ONLY
            )
            val v6Port = withTimeout(3_000) {
                v6Server.snapshot.first { it.state == SessionState.LISTENING && it.boundPort > 0 }.boundPort
            }
            v6Client.connectTcp("[::1]", v6Port, bindToWifiLan = false, ipFamily = IpAddressFamily.IPV6_ONLY)
            withTimeout(3_000) { v6Client.snapshot.first { it.state == SessionState.CONNECTED } }
            assertTrue(v6Client.sendText("HI6", LineEnding.NONE).isSuccess)
            val snap = withTimeout(3_000) {
                v6Client.snapshot.first { s -> s.entries.any { it.direction == EntryDirection.RX && it.utf8Text == "V6OK" } }
            }
            assertTrue("Expected bracketed IPv6 peer, got ${snap.lastPeer}", snap.lastPeer?.startsWith("[::1]:") == true)
        } finally {
            v6Client.close()
            v6Server.close()
        }
    }

    @Test
    fun coversUdpSingleShotIdleTimeoutRecvLimitSourceBindAndServerIdleAndProxyConnect() = runBlocking {
        // 1) UDP server single-shot (`keepOpen = false`) + autoReply + client source bind + maxRecvPackets
        val udpServer = InteractiveSocketSession()
        val udpClient = InteractiveSocketSession()
        try {
            udpServer.startUdpServer(
                port = 0,
                autoReplyBytes = "U-OK".toByteArray(),
                allowEphemeralZero = true,
                bindAddress = "127.0.0.1",
                keepOpen = false,
                broadcast = true
            )
            val uPort = withTimeout(3_000) {
                udpServer.snapshot.first { it.state == SessionState.LISTENING && it.boundPort > 0 }.boundPort
            }
            val srcPort = java.net.DatagramSocket(0, InetAddress.getLoopbackAddress()).use { it.localPort }
            udpClient.startUdpClient(
                host = "127.0.0.1",
                port = uPort,
                bindToWifiLan = false,
                sourceAddress = "127.0.0.1",
                sourcePort = srcPort,
                maxRecvPackets = 1
            )
            withTimeout(3_000) { udpClient.snapshot.first { it.state == SessionState.CONNECTED && it.boundPort == srcPort } }
            assertTrue(udpClient.sendText("ONE", LineEnding.NONE).isSuccess)
            withTimeout(3_000) { udpServer.snapshot.first { it.state == SessionState.DISCONNECTED } }
            withTimeout(3_000) { udpClient.snapshot.first { it.state == SessionState.DISCONNECTED } }
        } finally {
            udpClient.close()
            udpServer.close()
        }

        // 2) UDP client & server idle timeouts + invalid host error
        val idleUdpServer = InteractiveSocketSession()
        val idleUdpClient = InteractiveSocketSession()
        try {
            idleUdpServer.startUdpServer(port = 0, allowEphemeralZero = true, idleTimeoutMs = 120)
            withTimeout(3_000) { idleUdpServer.snapshot.first { it.state == SessionState.DISCONNECTED } }

            idleUdpClient.startUdpClient("127.0.0.1", 9021, bindToWifiLan = false, idleTimeoutMs = 120)
            withTimeout(3_000) { idleUdpClient.snapshot.first { it.state == SessionState.DISCONNECTED } }

            idleUdpClient.startUdpClient("127.0.0.1", 9021, bindToWifiLan = false, ipFamily = IpAddressFamily.IPV6_ONLY)
            withTimeout(3_000) { idleUdpClient.snapshot.first { it.state == SessionState.ERROR } }
        } finally {
            idleUdpClient.close()
            idleUdpServer.close()
        }

        // 3) TCP server idle timeout, maxRecvPackets, and client source bind + HTTP CONNECT proxy connect
        val tcpSrv = InteractiveSocketSession()
        val tcpCli = InteractiveSocketSession()
        try {
            tcpSrv.startTcpServer(port = 0, allowEphemeralZero = true, keepOpen = true, idleTimeoutMs = 200, maxRecvPackets = 1)
            val tPort = withTimeout(3_000) {
                tcpSrv.snapshot.first { it.state == SessionState.LISTENING && it.boundPort > 0 }.boundPort
            }
            val localSrcPort = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
            tcpCli.connectTcp("127.0.0.1", tPort, bindToWifiLan = false, sourceAddress = "127.0.0.1", sourcePort = localSrcPort)
            withTimeout(3_000) { tcpCli.snapshot.first { it.state == SessionState.CONNECTED } }
            assertTrue(tcpCli.sendText("M1", LineEnding.NONE).isSuccess)
            withTimeout(3_000) { tcpCli.snapshot.first { it.state == SessionState.DISCONNECTED } }

            // TerminalEntry equality & hashCode
            val e1 = TerminalEntry(1L, 100L, EntryDirection.TX, "127.0.0.1:9021", byteArrayOf(1, 2))
            val e2 = TerminalEntry(1L, 100L, EntryDirection.TX, "127.0.0.1:9021", byteArrayOf(1, 2))
            val e3 = TerminalEntry(2L, 100L, EntryDirection.RX, "127.0.0.1:9021", byteArrayOf(3))
            assertEquals(e1, e2)
            assertEquals(e1.hashCode(), e2.hashCode())
            assertFalse(e1 == e3)
        } finally {
            tcpCli.close()
            tcpSrv.close()
        }
    }

    @Test
    fun tcpDisconnectLandsCleanlyInDisconnectedWithoutErrorAndRapidReconnectDoesNotRace() = runBlocking<Unit> {
        val srv = InteractiveSocketSession()
        val cli = InteractiveSocketSession(maxEntries = 3)
        try {
            srv.startTcpServer(port = 0, autoReplyBytes = "OK".toByteArray(), allowEphemeralZero = true, bindAddress = "127.0.0.1")
            val port = withTimeout(3_000) {
                srv.snapshot.first { it.state == SessionState.LISTENING && it.boundPort > 0 }.boundPort
            }

            // 1) Connect then intentionally disconnect -> must remain DISCONNECTED (never ERROR: Socket closed)
            cli.connectTcp("127.0.0.1", port, bindToWifiLan = false)
            withTimeout(3_000) { cli.snapshot.first { it.state == SessionState.CONNECTED } }
            cli.disconnect()
            kotlinx.coroutines.delay(100L)
            assertEquals(SessionState.DISCONNECTED, cli.snapshot.value.state)
            assertTrue(
                "Intentional disconnect must not append an Error entry",
                cli.snapshot.value.entries.none { it.utf8Text.startsWith("Error:") }
            )

            // 2) Rapid back-to-back reconnect must leave the latest session healthy and usable
            repeat(5) {
                cli.connectTcp("127.0.0.1", port, bindToWifiLan = false)
            }
            withTimeout(3_000) { cli.snapshot.first { it.state == SessionState.CONNECTED } }
            assertTrue(cli.sendText("FINAL", LineEnding.NONE).isSuccess)
            withTimeout(3_000) {
                cli.snapshot.first { s -> s.entries.any { it.direction == EntryDirection.RX && it.utf8Text == "OK" } }
            }
            assertEquals(SessionState.CONNECTED, cli.snapshot.value.state)
            // Ring buffer bounded at maxEntries = 3, keeping the newest entries in FIFO order
            assertEquals(3, cli.snapshot.value.entries.size)
            assertEquals("OK", cli.snapshot.value.entries.last().utf8Text)
        } finally {
            cli.close()
            srv.close()
        }
    }

    @Test
    fun clearLogPreservesSessionSummaryDeltasAndKeepOpenServerSurvivesEarlyPeerClose() = runBlocking<Unit> {
        val summaries = mutableListOf<TerminalSessionSummary>()
        val srv = InteractiveSocketSession()
        val cli = InteractiveSocketSession(onSessionEnded = { summaries += it })
        try {
            srv.startTcpServer(
                port = 0,
                autoReplyBytes = "AUTO-REPLY".toByteArray(),
                allowEphemeralZero = true,
                bindAddress = "127.0.0.1",
                keepOpen = true
            )
            val port = withTimeout(3_000) {
                srv.snapshot.first { it.state == SessionState.LISTENING && it.boundPort > 0 }.boundPort
            }

            // Peer 1 writes and aborts with RST before reading auto-reply — -lk server must stay LISTENING!
            java.net.Socket("127.0.0.1", port).use { rstPeer ->
                rstPeer.getOutputStream().write("EARLY_RST".toByteArray())
                rstPeer.getOutputStream().flush()
                rstPeer.setSoLinger(true, 0)
            }

            // Peer 2 connects cleanly, exchanges data, clears log, then disconnects -> summary must keep real byte counts
            cli.connectTcp("127.0.0.1", port, bindToWifiLan = false)
            withTimeout(3_000) { cli.snapshot.first { it.state == SessionState.CONNECTED } }
            assertTrue(cli.sendText("HELLO", LineEnding.NONE).isSuccess)
            withTimeout(3_000) {
                cli.snapshot.first { s -> s.entries.any { it.direction == EntryDirection.RX && it.utf8Text == "AUTO-REPLY" } }
            }
            cli.clearLog()
            assertEquals(0L, cli.snapshot.value.txBytes)
            cli.disconnect()

            val summary = summaries.single()
            assertEquals(5L, summary.txBytes)
            assertEquals(10L, summary.rxBytes)
            assertEquals(SessionState.LISTENING, srv.snapshot.value.state)
        } finally {
            cli.close()
            srv.close()
        }
    }

    @Test
    fun connectTcpOverHttpConnectProxySucceeds() = runBlocking<Unit> {
        val targetSrv = InteractiveSocketSession()
        val cli = InteractiveSocketSession()
        val proxyServer = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        try {
            targetSrv.startTcpServer(port = 0, autoReplyBytes = "PROXY_PONG".toByteArray(), allowEphemeralZero = true, bindAddress = "127.0.0.1")
            val targetPort = withTimeout(3_000) {
                targetSrv.snapshot.first { it.state == SessionState.LISTENING && it.boundPort > 0 }.boundPort
            }
            val proxyPort = proxyServer.localPort
            val proxyJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                runCatching {
                    proxyServer.use { ss ->
                        ss.accept().use { client ->
                            val cIn = client.getInputStream()
                            val cOut = client.getOutputStream()
                            // Drain HTTP CONNECT headers until \r\n\r\n
                            val headerBuf = StringBuilder()
                            while (!headerBuf.endsWith("\r\n\r\n")) {
                                val b = cIn.read()
                                if (b == -1) return@use
                                headerBuf.append(b.toChar())
                            }
                            java.net.Socket("127.0.0.1", targetPort).use { up ->
                                cOut.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
                                cOut.flush()
                                val t1 = launch { runCatching { cIn.copyTo(up.getOutputStream()) } }
                                val t2 = launch { runCatching { up.getInputStream().copyTo(cOut) } }
                                t1.join()
                                t2.join()
                            }
                        }
                    }
                }
            }

            cli.connectTcp(
                host = "127.0.0.1",
                port = targetPort,
                bindToWifiLan = false,
                proxyConfig = ProxyConfig(ProxyProtocol.HTTP_CONNECT, "127.0.0.1", proxyPort)
            )
            withTimeout(3_000) { cli.snapshot.first { it.state == SessionState.CONNECTED } }
            assertTrue(cli.sendText("PING", LineEnding.NONE).isSuccess)
            withTimeout(3_000) {
                cli.snapshot.first { s -> s.entries.any { it.direction == EntryDirection.RX && it.utf8Text == "PROXY_PONG" } }
            }
            proxyJob.cancel()
        } finally {
            cli.close()
            targetSrv.close()
            runCatching { proxyServer.close() }
        }
    }
}
