package org.mewx.nc.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Base64

class ProxyTunnelTest {

    @Test
    fun parsesProxyConfigsAndProtocols() {
        assertEquals(ProxyProtocol.SOCKS4, ProxyProtocol.fromCliFlag("4"))
        assertEquals(ProxyProtocol.SOCKS4, ProxyProtocol.fromCliFlag("socks4a"))
        assertEquals(ProxyProtocol.SOCKS5, ProxyProtocol.fromCliFlag("5"))
        assertEquals(ProxyProtocol.HTTP_CONNECT, ProxyProtocol.fromCliFlag("connect"))
        assertThrows(IllegalArgumentException::class.java) { ProxyProtocol.fromCliFlag("ftp") }

        val v6 = ProxyConfig.parse("[::1]:1081", ProxyProtocol.SOCKS5, "u", "p")
        assertEquals("::1", v6.host)
        assertEquals(1081, v6.port)
        assertEquals("[::1]:1081", v6.formatEndpoint())

        val defaultPort = ProxyConfig.parse("proxy.local", ProxyProtocol.HTTP_CONNECT)
        assertEquals("proxy.local", defaultPort.host)
        assertEquals(3128, defaultPort.port)

        assertThrows(IllegalArgumentException::class.java) { ProxyConfig.parse("") }
        assertThrows(IllegalArgumentException::class.java) { ProxyConfig.parse("host:badport") }
        assertThrows(IllegalArgumentException::class.java) { ProxyConfig(host = "h", port = 0) }
    }

    @Test
    fun socks4AndSocks4aTunnelAndRejections() = runBlocking {
        val echoServer = ServerSocket(0, 4, InetAddress.getLoopbackAddress())
        val echoPort = echoServer.localPort
        val echoJob = launch(Dispatchers.IO) {
            echoServer.use { ss ->
                repeat(2) {
                    ss.accept().use { s ->
                        val msg = s.getInputStream().readNBytes(5)
                        s.getOutputStream().write(("ECHO:" + msg.toString(Charsets.UTF_8)).toByteArray())
                        s.getOutputStream().flush()
                    }
                }
            }
        }

        val proxyServer = ServerSocket(0, 4, InetAddress.getLoopbackAddress())
        val proxyPort = proxyServer.localPort
        val proxyJob = launch(Dispatchers.IO) {
            proxyServer.use { ss ->
                // 1) SOCKS4 IPv4 success, 2) SOCKS4a domain success, 3) SOCKS4 reject (0x5B)
                repeat(3) { idx ->
                    ss.accept().use { client ->
                        val inp = DataInputStream(client.getInputStream())
                        val out = client.getOutputStream()
                        assertEquals(0x04, inp.readUnsignedByte())
                        assertEquals(0x01, inp.readUnsignedByte())
                        val dstPort = inp.readUnsignedShort()
                        val ip = ByteArray(4).also { inp.readFully(it) }
                        // Read USERID NUL
                        while (inp.readUnsignedByte() != 0) {
                            // consume username byte
                        }
                        val host = if (ip[0] == 0.toByte() && ip[1] == 0.toByte() && ip[2] == 0.toByte() && ip[3] != 0.toByte()) {
                            val sb = StringBuilder()
                            while (true) {
                                val b = inp.readUnsignedByte()
                                if (b == 0) break
                                sb.append(b.toChar())
                            }
                            sb.toString()
                        } else {
                            InetAddress.getByAddress(ip).hostAddress
                        }

                        if (idx == 2) {
                            out.write(byteArrayOf(0x00, 0x5B, 0, 0, 0, 0, 0, 0))
                            out.flush()
                        } else {
                            Socket(host, dstPort).use { upstream ->
                                out.write(byteArrayOf(0x00, 0x5A, 0, 0, 0, 0, 0, 0))
                                out.flush()
                                relayTwoWay(client, upstream)
                            }
                        }
                    }
                }
            }
        }

        val proxyCfg = ProxyConfig(ProxyProtocol.SOCKS4, "127.0.0.1", proxyPort, username = "mewx")
        // 1. SOCKS4 literal IPv4
        ProxyTunnel.connect(DefaultSocketProvider, proxyCfg, "127.0.0.1", echoPort, bindToWifiLan = false).use { s ->
            s.getOutputStream().write("HELLO".toByteArray())
            s.getOutputStream().flush()
            assertEquals("ECHO:HELLO", s.getInputStream().readNBytes(10).toString(Charsets.UTF_8))
        }
        // 2. SOCKS4a domain name
        ProxyTunnel.connect(DefaultSocketProvider, proxyCfg, "localhost", echoPort, bindToWifiLan = false).use { s ->
            s.getOutputStream().write("WORLD".toByteArray())
            s.getOutputStream().flush()
            assertEquals("ECHO:WORLD", s.getInputStream().readNBytes(10).toString(Charsets.UTF_8))
        }
        // 3. SOCKS4 rejection
        assertThrows(IOException::class.java) {
            ProxyTunnel.connect(DefaultSocketProvider, proxyCfg, "127.0.0.1", echoPort, bindToWifiLan = false)
        }

        proxyJob.join()
        echoJob.join()
    }

    @Test
    fun socks5NoAuthAndUserPassAuthAndErrorCodesAndTlsOverSocks5() = runBlocking {
        val srvBundle = TlsTestFixtures.serverBundle
        val tlsEchoServer = TlsSupport.createServerSocket(
            port = 0,
            bindAddress = "127.0.0.1",
            serverConfig = TlsServerConfig(srvBundle.pkcs12Bytes, srvBundle.password)
        )
        val tlsEchoPort = tlsEchoServer.localPort
        val tlsEchoJob = launch(Dispatchers.IO) {
            tlsEchoServer.use { ss ->
                ss.accept().use { sock ->
                    val msg = sock.getInputStream().readNBytes(7).toString(Charsets.UTF_8)
                    sock.getOutputStream().write(("TLS:$msg").toByteArray())
                    sock.getOutputStream().flush()
                }
            }
        }

        val plainEchoServer = ServerSocket(0, 4, InetAddress.getLoopbackAddress())
        val plainEchoPort = plainEchoServer.localPort
        val plainEchoJob = launch(Dispatchers.IO) {
            plainEchoServer.use { ss ->
                ss.accept().use { sock ->
                    val msg = sock.getInputStream().readNBytes(4).toString(Charsets.UTF_8)
                    sock.getOutputStream().write(("OK:$msg").toByteArray())
                    sock.getOutputStream().flush()
                }
            }
        }

        val proxyServer = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
        val proxyPort = proxyServer.localPort
        val proxyJob = launch(Dispatchers.IO) {
            proxyServer.use { ss ->
                // 1) no-auth domain -> plain echo, 2) user/pass -> TLS echo, 3) bad password, 4) refused reply 0x05
                repeat(4) { idx ->
                    ss.accept().use { client ->
                        val inp = DataInputStream(client.getInputStream())
                        val out = client.getOutputStream()
                        assertEquals(0x05, inp.readUnsignedByte())
                        val nMethods = inp.readUnsignedByte()
                        val methods = ByteArray(nMethods).also { inp.readFully(it) }

                        if (idx == 0 || idx == 3) {
                            assertTrue(methods.contains(0x00))
                            out.write(byteArrayOf(0x05, 0x00))
                            out.flush()
                        } else {
                            assertTrue(methods.contains(0x02))
                            out.write(byteArrayOf(0x05, 0x02))
                            out.flush()
                            assertEquals(0x01, inp.readUnsignedByte())
                            val uLen = inp.readUnsignedByte()
                            val user = ByteArray(uLen).also { inp.readFully(it) }.toString(Charsets.UTF_8)
                            val pLen = inp.readUnsignedByte()
                            val pass = ByteArray(pLen).also { inp.readFully(it) }.toString(Charsets.UTF_8)
                            if (user == "alice" && pass == "secret") {
                                out.write(byteArrayOf(0x01, 0x00))
                                out.flush()
                            } else {
                                out.write(byteArrayOf(0x01, 0x01))
                                out.flush()
                                return@use
                            }
                        }

                        assertEquals(0x05, inp.readUnsignedByte())
                        assertEquals(0x01, inp.readUnsignedByte())
                        assertEquals(0x00, inp.readUnsignedByte())
                        val atyp = inp.readUnsignedByte()
                        val host = when (atyp) {
                            0x01 -> InetAddress.getByAddress(ByteArray(4).also { inp.readFully(it) }).hostAddress
                            0x04 -> InetAddress.getByAddress(ByteArray(16).also { inp.readFully(it) }).hostAddress
                            0x03 -> {
                                val len = inp.readUnsignedByte()
                                ByteArray(len).also { inp.readFully(it) }.toString(Charsets.UTF_8)
                            }
                            else -> error("Unexpected ATYP $atyp")
                        }
                        val dstPort = inp.readUnsignedShort()
                        if (idx == 3) {
                            out.write(byteArrayOf(0x05, 0x05, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                            out.flush()
                            return@use
                        }
                        Socket(host, dstPort).use { upstream ->
                            out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 127, 0, 0, 1, 0, 0))
                            out.flush()
                            relayTwoWay(client, upstream)
                        }
                    }
                }
            }
        }

        // 1. SOCKS5 no-auth with domain target
        val noAuthProxy = ProxyConfig(ProxyProtocol.SOCKS5, "127.0.0.1", proxyPort)
        ProxyTunnel.connect(DefaultSocketProvider, noAuthProxy, "localhost", plainEchoPort, bindToWifiLan = false).use { s ->
            s.getOutputStream().write("PING".toByteArray())
            s.getOutputStream().flush()
            assertEquals("OK:PING", s.getInputStream().readNBytes(7).toString(Charsets.UTF_8))
        }

        // 2. TLS-over-SOCKS5 with RFC 1929 user/pass auth
        val authProxy = ProxyConfig(ProxyProtocol.SOCKS5, "127.0.0.1", proxyPort, "alice", "secret")
        val tunneled = ProxyTunnel.connect(DefaultSocketProvider, authProxy, "127.0.0.1", tlsEchoPort, bindToWifiLan = false)
        TlsSupport.wrapClientSocket(
            tunneled,
            "localhost",
            tlsEchoPort,
            TlsConfig(enabled = true, verifyCertificate = true, customCaPem = srvBundle.certificatePem)
        ).use { ssl ->
            ssl.getOutputStream().write("SECURED".toByteArray())
            ssl.getOutputStream().flush()
            assertEquals("TLS:SECURED", ssl.getInputStream().readNBytes(11).toString(Charsets.UTF_8))
        }

        // 3. Bad SOCKS5 credentials fail
        val badAuthProxy = ProxyConfig(ProxyProtocol.SOCKS5, "127.0.0.1", proxyPort, "alice", "wrong")
        assertThrows(IOException::class.java) {
            ProxyTunnel.connect(DefaultSocketProvider, badAuthProxy, "127.0.0.1", plainEchoPort, bindToWifiLan = false)
        }

        // 4. SOCKS5 connection refused (0x05)
        val err = assertThrows(IOException::class.java) {
            ProxyTunnel.connect(DefaultSocketProvider, noAuthProxy, "127.0.0.1", plainEchoPort, bindToWifiLan = false)
        }
        assertTrue(err.message!!.contains("connection refused"))

        proxyJob.join()
        plainEchoJob.join()
        tlsEchoJob.join()
    }

    @Test
    fun httpConnectTunnelBasicAuthBannerZeroOverreadAnd407Rejection() = runBlocking {
        val bannerServer = ServerSocket(0, 4, InetAddress.getLoopbackAddress())
        val bannerPort = bannerServer.localPort
        val bannerJob = launch(Dispatchers.IO) {
            bannerServer.use { ss ->
                ss.accept().use { s ->
                    // Immediately push server banner before client writes anything (tests zero header over-read!)
                    s.getOutputStream().write("220 READY\r\n".toByteArray())
                    s.getOutputStream().flush()
                    val cmd = s.getInputStream().readNBytes(4).toString(Charsets.UTF_8)
                    s.getOutputStream().write(("BYE:$cmd").toByteArray())
                    s.getOutputStream().flush()
                }
            }
        }

        val expectedAuth = "Basic " + Base64.getEncoder().encodeToString("bob:p@ss".toByteArray())
        val proxyServer = ServerSocket(0, 4, InetAddress.getLoopbackAddress())
        val proxyPort = proxyServer.localPort
        val proxyJob = launch(Dispatchers.IO) {
            proxyServer.use { ss ->
                repeat(2) {
                    ss.accept().use { client ->
                        val headerText = readHttpHeaders(client)
                        val lines = headerText.split("\r\n")
                        val reqTarget = lines.first().split(' ')[1]
                        val authHeader = lines.firstOrNull { it.startsWith("Proxy-Authorization:", ignoreCase = true) }
                            ?.substringAfter(':')?.trim()
                        if (authHeader != expectedAuth) {
                            client.getOutputStream().write(
                                "HTTP/1.1 407 Proxy Authentication Required\r\nProxy-Authenticate: Basic\r\n\r\n".toByteArray()
                            )
                            client.getOutputStream().flush()
                        } else {
                            val host = reqTarget.substringBeforeLast(':')
                            val port = reqTarget.substringAfterLast(':').toInt()
                            Socket(host, port).use { upstream ->
                                client.getOutputStream().write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
                                client.getOutputStream().flush()
                                relayTwoWay(client, upstream)
                            }
                        }
                    }
                }
            }
        }

        // 1. Missing auth -> 407 failure
        val noAuth = ProxyConfig(ProxyProtocol.HTTP_CONNECT, "127.0.0.1", proxyPort)
        val err = assertThrows(IOException::class.java) {
            ProxyTunnel.connect(DefaultSocketProvider, noAuth, "127.0.0.1", bannerPort, bindToWifiLan = false)
        }
        assertTrue(err.message!!.contains("407"))

        // 2. Valid Basic auth -> receives full immediate banner with zero over-read
        val withAuth = ProxyConfig(ProxyProtocol.HTTP_CONNECT, "127.0.0.1", proxyPort, "bob", "p@ss")
        ProxyTunnel.connect(DefaultSocketProvider, withAuth, "127.0.0.1", bannerPort, bindToWifiLan = false).use { s ->
            assertEquals("220 READY\r\n", s.getInputStream().readNBytes(11).toString(Charsets.UTF_8))
            s.getOutputStream().write("QUIT".toByteArray())
            s.getOutputStream().flush()
            assertEquals("BYE:QUIT", s.getInputStream().readNBytes(8).toString(Charsets.UTF_8))
        }

        proxyJob.join()
        bannerJob.join()
    }

    @Test
    fun handlesSocks5Ipv6TargetAuthMethodRejectionErrorCodesAndHttpEof() = runBlocking {
        // Test SOCKS5 error codes (0x01..0x08 + 0xFF method rejection) and HTTP abrupt EOF
        val proxyServer = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
        val proxyPort = proxyServer.localPort
        val replyCodes = listOf(0x01, 0x02, 0x03, 0x04, 0x06, 0x07, 0x08)

        val srvJob = launch(Dispatchers.IO) {
            proxyServer.use { ss ->
                // 1) Method 0xFF rejected
                ss.accept().use { c ->
                    val inp = DataInputStream(c.getInputStream())
                    inp.readUnsignedByte(); val n = inp.readUnsignedByte(); inp.readFully(ByteArray(n))
                    c.getOutputStream().write(byteArrayOf(0x05, 0xFF.toByte()))
                    c.getOutputStream().flush()
                }
                // 2) SOCKS5 error codes 0x01..0x08 (also exercises IPv6 ATYP=0x04 request encoding)
                for (code in replyCodes) {
                    ss.accept().use { c ->
                        val inp = DataInputStream(c.getInputStream())
                        val out = c.getOutputStream()
                        inp.readUnsignedByte(); val n = inp.readUnsignedByte(); inp.readFully(ByteArray(n))
                        out.write(byteArrayOf(0x05, 0x00)); out.flush()
                        inp.readUnsignedByte(); inp.readUnsignedByte(); inp.readUnsignedByte()
                        when (val atyp = inp.readUnsignedByte()) {
                            0x01 -> inp.readFully(ByteArray(4))
                            0x04 -> inp.readFully(ByteArray(16))
                            0x03 -> inp.readFully(ByteArray(inp.readUnsignedByte()))
                            else -> error("Bad ATYP $atyp")
                        }
                        inp.readUnsignedShort()
                        out.write(byteArrayOf(0x05, code.toByte(), 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                        out.flush()
                    }
                }
                // 3) SOCKS4 0x5C and 0x5D
                for (s4Code in listOf(0x5C, 0x5D)) {
                    ss.accept().use { c ->
                        val inp = DataInputStream(c.getInputStream())
                        inp.readFully(ByteArray(8))
                        while (inp.readUnsignedByte() != 0) {
                            // consume username byte
                        }
                        c.getOutputStream().write(byteArrayOf(0x00, s4Code.toByte(), 0, 0, 0, 0, 0, 0))
                        c.getOutputStream().flush()
                    }
                }
                // 4) HTTP CONNECT abrupt EOF
                ss.accept().use { c ->
                    readHttpHeaders(c)
                    // Close immediately without writing response
                }
            }
        }

        val s5 = ProxyConfig(ProxyProtocol.SOCKS5, "127.0.0.1", proxyPort)
        val srcPort = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
        assertThrows(IOException::class.java) {
            ProxyTunnel.connect(DefaultSocketProvider, s5, "127.0.0.1", 9021, bindToWifiLan = false, sourceAddress = "127.0.0.1", sourcePort = srcPort)
        }
        for (idx in replyCodes.indices) {
            val target = if (idx == 0) "::1" else "127.0.0.1"
            assertThrows(IOException::class.java) {
                ProxyTunnel.connect(DefaultSocketProvider, s5, target, 9021, bindToWifiLan = false)
            }
        }
        val s4 = ProxyConfig(ProxyProtocol.SOCKS4, "127.0.0.1", proxyPort)
        repeat(2) {
            assertThrows(IOException::class.java) {
                ProxyTunnel.connect(DefaultSocketProvider, s4, "127.0.0.1", 9021, bindToWifiLan = false)
            }
        }
        val http = ProxyConfig(ProxyProtocol.HTTP_CONNECT, "127.0.0.1", proxyPort)
        assertThrows(IOException::class.java) {
            ProxyTunnel.connect(DefaultSocketProvider, http, "127.0.0.1", 9021, bindToWifiLan = false)
        }

        srvJob.join()
    }

    @Test
    fun rejectsMalformedBracketedProxyHeaderInjectionAndOversizedHttpHeadersAndSupportsIpv6DomainSocks5Replies() = runBlocking<Unit> {
        // Bracketed IPv6 parse edge cases
        assertEquals(1080, ProxyConfig.parse("[::1]", ProxyProtocol.SOCKS5).port)
        assertThrows(IllegalArgumentException::class.java) { ProxyConfig.parse("[::1]garbage", ProxyProtocol.SOCKS5) }
        assertThrows(IllegalArgumentException::class.java) { ProxyConfig.parse("[::1]8080", ProxyProtocol.SOCKS5) }

        val proxyServer = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
        val port = proxyServer.localPort
        val srvJob = launch(Dispatchers.IO) {
            proxyServer.use { ss ->
                // 1) SOCKS5 reply with ATYP=0x04 (16-byte IPv6 BND.ADDR) + immediate banner byte
                ss.accept().use { c ->
                    val inp = DataInputStream(c.getInputStream())
                    val out = c.getOutputStream()
                    inp.readFully(ByteArray(3))
                    out.write(byteArrayOf(0x05, 0x00))
                    out.flush()
                    inp.readFully(ByteArray(10)) // CONNECT IPv4
                    val bndV6 = ByteArray(16) { it.toByte() }
                    out.write(byteArrayOf(0x05, 0x00, 0x00, 0x04) + bndV6 + byteArrayOf(0x00, 0x50) + "BANNER4".toByteArray())
                    out.flush()
                }
                // 2) SOCKS5 reply with ATYP=0x03 (domain BND.ADDR) + immediate banner byte
                ss.accept().use { c ->
                    val inp = DataInputStream(c.getInputStream())
                    val out = c.getOutputStream()
                    inp.readFully(ByteArray(3))
                    out.write(byteArrayOf(0x05, 0x00))
                    out.flush()
                    inp.readFully(ByteArray(10))
                    val domain = "proxy.local".toByteArray()
                    out.write(byteArrayOf(0x05, 0x00, 0x00, 0x03, domain.size.toByte()) + domain + byteArrayOf(0x00, 0x50) + "BANNER3".toByteArray())
                    out.flush()
                }
                // 3) HTTP CONNECT > 16 KiB header cap rejection (client intentionally closes at 16 KiB)
                ss.accept().use { c ->
                    readHttpHeaders(c)
                    runCatching {
                        val out = c.getOutputStream()
                        out.write("HTTP/1.1 200 OK\r\nX-Pad: ".toByteArray())
                        out.write("A".repeat(17 * 1024).toByteArray())
                        out.write("\r\n\r\n".toByteArray())
                        out.flush()
                    }
                }
                // 4) HTTP CONNECT non-HTTP status line rejection
                ss.accept().use { c ->
                    readHttpHeaders(c)
                    c.getOutputStream().write("GARBAGE 200 OK\r\n\r\n".toByteArray())
                    c.getOutputStream().flush()
                }
                // 5) SOCKS4 invalid VN byte (0x01 instead of 0x00)
                ss.accept().use { c ->
                    val inp = c.getInputStream()
                    val buf = ByteArray(64)
                    inp.read(buf)
                    c.getOutputStream().write(byteArrayOf(0x01, 0x5A, 0, 0, 0, 0, 0, 0))
                    c.getOutputStream().flush()
                }
            }
        }

        val s5 = ProxyConfig(ProxyProtocol.SOCKS5, "127.0.0.1", port)
        ProxyTunnel.connect(DefaultSocketProvider, s5, "127.0.0.1", 9021, bindToWifiLan = false).use { sock ->
            assertEquals("BANNER4", sock.getInputStream().readNBytes(7).toString(Charsets.UTF_8))
        }
        ProxyTunnel.connect(DefaultSocketProvider, s5, "127.0.0.1", 9021, bindToWifiLan = false).use { sock ->
            assertEquals("BANNER3", sock.getInputStream().readNBytes(7).toString(Charsets.UTF_8))
        }

        val http = ProxyConfig(ProxyProtocol.HTTP_CONNECT, "127.0.0.1", port)
        // CRLF injection rejected before opening socket
        assertThrows(IllegalArgumentException::class.java) {
            ProxyTunnel.connect(DefaultSocketProvider, http, "evil.com\r\nX-Injected: 1", 9021, bindToWifiLan = false)
        }
        assertThrows(IOException::class.java) {
            ProxyTunnel.connect(DefaultSocketProvider, http, "127.0.0.1", 9021, bindToWifiLan = false)
        }
        assertThrows(IOException::class.java) {
            ProxyTunnel.connect(DefaultSocketProvider, http, "127.0.0.1", 9021, bindToWifiLan = false)
        }

        val s4 = ProxyConfig(ProxyProtocol.SOCKS4, "127.0.0.1", port)
        assertThrows(IOException::class.java) {
            ProxyTunnel.connect(DefaultSocketProvider, s4, "127.0.0.1", 9021, bindToWifiLan = false)
        }

        srvJob.join()
    }

    private fun readHttpHeaders(socket: Socket): String {
        val buf = java.io.ByteArrayOutputStream()
        val inp = socket.getInputStream()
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
        return buf.toByteArray().toString(Charsets.ISO_8859_1)
    }

    private fun relayTwoWay(a: Socket, b: Socket) {
        val t1 = Thread {
            runCatching {
                a.getInputStream().copyTo(b.getOutputStream())
                b.getOutputStream().flush()
                runCatching { b.shutdownOutput() }
            }
        }
        val t2 = Thread {
            runCatching {
                b.getInputStream().copyTo(a.getOutputStream())
                a.getOutputStream().flush()
                runCatching { a.shutdownOutput() }
            }
        }
        t1.start()
        t2.start()
        t1.join(5_000)
        t2.join(5_000)
    }
}
