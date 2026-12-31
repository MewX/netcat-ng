package org.mewx.nc.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NetcatCommandParserAndFormatterTest {

    @Test
    fun parsesOpenBsdGnuAndNcatClientInvocations() {
        val basic = NetcatCommandParser.parse("$ nc -4 -N -w 5 -q 2 -i 1 -s 192.168.1.10 -p 40000 -O 65536 -I 32768 192.168.1.50 9021 < payload.elf")
        assertEquals(ParsedCommandMode.CLIENT, basic.mode)
        assertEquals("192.168.1.50", basic.host)
        assertEquals(9021, basic.port)
        assertEquals(TransportProtocol.TCP, basic.protocol)
        assertEquals(IpAddressFamily.IPV4_ONLY, basic.ipFamily)
        assertTrue(basic.halfCloseOnEof)
        assertEquals(5, basic.timeoutSec)
        assertEquals(2, basic.postEofWaitSec)
        assertEquals(1, basic.intervalSec)
        assertEquals("192.168.1.10", basic.sourceAddress)
        assertEquals(40000, basic.sourcePort)
        assertEquals(65536, basic.sendBufferBytes)
        assertEquals(32768, basic.receiveBufferBytes)
        assertEquals("payload.elf", basic.inputFileHint)

        val udpIpv6 = NetcatCommandParser.parse("nc -6uC -W 3 [::1] 9999")
        assertEquals(TransportProtocol.UDP, udpIpv6.protocol)
        assertEquals(IpAddressFamily.IPV6_ONLY, udpIpv6.ipFamily)
        assertEquals(LineEnding.CRLF, udpIpv6.lineEnding)
        assertEquals(3, udpIpv6.maxRecvPackets)
        assertEquals("::1", udpIpv6.host)
        assertEquals(9999, udpIpv6.port)

        val ncatLong = NetcatCommandParser.parse(
            "ncat --ipv4 --no-shutdown --crlf --wait=10s --delay=2s --source 127.0.0.1 --source-port=50500 --ssl --proxy=127.0.0.1:1080 --proxy-type=socks5 --proxy-auth=alice:secret example.com 443"
        )
        assertEquals(ParsedCommandMode.CLIENT, ncatLong.mode)
        assertFalse(ncatLong.halfCloseOnEof)
        assertEquals(LineEnding.CRLF, ncatLong.lineEnding)
        assertEquals(10, ncatLong.timeoutSec)
        assertEquals(2, ncatLong.intervalSec)
        assertTrue(ncatLong.tlsEnabled)
        assertNotNull(ncatLong.toTlsConfig())
        assertEquals(ProxyProtocol.SOCKS5, ncatLong.proxyConfig?.protocol)
        assertEquals("127.0.0.1", ncatLong.proxyConfig?.host)
        assertEquals(1080, ncatLong.proxyConfig?.port)
        assertEquals("alice", ncatLong.proxyConfig?.username)
        assertEquals("secret", ncatLong.proxyConfig?.password)
    }

    @Test
    fun parsesListenAndProbeModesAcrossOpenBsdAndGnuSyntax() {
        val openBsdListen = NetcatCommandParser.parse("nc -lk 9021 > 'my output.bin'")
        assertEquals(ParsedCommandMode.LISTEN, openBsdListen.mode)
        assertTrue(openBsdListen.keepOpen)
        assertEquals(9021, openBsdListen.port)
        assertNull(openBsdListen.host)
        assertEquals("my output.bin", openBsdListen.outputFileHint)

        val gnuListen = NetcatCommandParser.parse("netcat -l -u -p 9022")
        assertEquals(ParsedCommandMode.LISTEN, gnuListen.mode)
        assertEquals(TransportProtocol.UDP, gnuListen.protocol)
        assertEquals(9022, gnuListen.port)
        assertFalse(gnuListen.keepOpen)

        val boundListen = NetcatCommandParser.parse("nc -l 127.0.0.1 9023")
        assertEquals(ParsedCommandMode.LISTEN, boundListen.mode)
        assertEquals("127.0.0.1", boundListen.host)
        assertEquals(9023, boundListen.port)

        val hostPlusPFlag = NetcatCommandParser.parse("nc -l -p 9024 127.0.0.1")
        assertEquals("127.0.0.1", hostPlusPFlag.host)
        assertEquals(9024, hostPlusPFlag.port)

        val probe = NetcatCommandParser.parse("nc -zv -w 3 192.168.1.50 9021")
        assertEquals(ParsedCommandMode.PROBE, probe.mode)
        assertTrue(probe.verbose)
        assertEquals(3, probe.timeoutSec)
        assertEquals("192.168.1.50", probe.host)
        assertEquals(9021, probe.port)
    }

    @Test
    fun parsesTlsPinNoVerifyAndProxyFlags() {
        val pin = "a".repeat(64)
        val cmd = NetcatCommandParser.parse(
            "nc -c -T noverify -T noname -H sha256:$pin -X connect -x proxy.local:3128 -P bob:pw host.local 8443"
        )
        assertTrue(cmd.tlsEnabled)
        assertFalse(cmd.tlsVerify)
        assertFalse(cmd.tlsVerifyHostname)
        assertEquals(pin, cmd.tlsPinnedSha256)
        assertEquals(ProxyProtocol.HTTP_CONNECT, cmd.proxyConfig?.protocol)
        assertEquals("proxy.local", cmd.proxyConfig?.host)
        assertEquals(3128, cmd.proxyConfig?.port)
        assertEquals("bob", cmd.proxyConfig?.username)
        assertEquals("pw", cmd.proxyConfig?.password)
    }

    @Test
    fun blocksUnsafeShellExecPortRangesAndUnsupportedFlags() {
        val blockedCommands = listOf(
            "nc -e /bin/sh 192.168.1.50 9021",
            "ncat --exec /bin/sh 192.168.1.50 9021",
            "ncat --sh-exec 'id' 192.168.1.50 9021",
            "ncat --lua-exec script.lua 192.168.1.50 9021",
            "nc -c /bin/sh 192.168.1.50 9021",
            "nc -c \"sh -i\" 192.168.1.50 9021",
            "nc -z 192.168.1.50 80-443",
            "nc -z 192.168.1.50 80,443",
            "nc -z 192.168.1.50 80 443",
            "nc -r 192.168.1.50 9021",
            "nc -U /tmp/sock",
            "nc -F 192.168.1.50 9021",
            "nc -l 80", // privileged port blocked by default
            "nc -k 192.168.1.50 9021", // -k without -l
            "nc -cu 192.168.1.50 9021", // TLS + UDP
            "nc -zl 9021", // -z + -l
            "nc \"unterminated",
            "   "
        )
        for (bad in blockedCommands) {
            assertThrows("Should reject: $bad", IllegalArgumentException::class.java) {
                NetcatCommandParser.parse(bad)
            }
        }
        // Privileged listen port allowed only when explicitly opted in
        val priv = NetcatCommandParser.parse("nc -l 80", allowPrivilegedListenPort = true)
        assertEquals(80, priv.port)
    }

    @Test
    fun formatterAndParserRoundTripAcrossAllModes() {
        val streamCmd = NetcatCommandFormatter.formatStreamCommand(
            host = "192.168.1.50",
            port = 9021,
            fileName = "firmware v1.elf",
            halfCloseOnEof = true,
            connectTimeoutSec = 5,
            postEofWaitSec = 2,
            ipFamily = IpAddressFamily.IPV4_ONLY,
            sourcePort = 45000,
            tlsEnabled = true,
            tlsVerify = false,
            proxySpec = "127.0.0.1:1080",
            proxyProtocolFlag = "5"
        )
        assertEquals(
            "nc -4 -N -c -T noverify -w 5 -q 2 -p 45000 -X 5 -x 127.0.0.1:1080 192.168.1.50 9021 < 'firmware v1.elf'",
            streamCmd
        )
        val parsedStream = NetcatCommandParser.parse(streamCmd)
        assertEquals("192.168.1.50", parsedStream.host)
        assertEquals(9021, parsedStream.port)
        assertEquals(IpAddressFamily.IPV4_ONLY, parsedStream.ipFamily)
        assertTrue(parsedStream.tlsEnabled)
        assertFalse(parsedStream.tlsVerify)
        assertEquals(45000, parsedStream.sourcePort)
        assertEquals("firmware v1.elf", parsedStream.inputFileHint)

        val listenCmd = NetcatCommandFormatter.formatListenCommand(
            port = 9021,
            protocol = TransportProtocol.TCP,
            keepOpen = true,
            bindAddress = "127.0.0.1",
            ipFamily = IpAddressFamily.IPV4_ONLY,
            outputFileName = "capture.bin"
        )
        assertEquals("nc -4 -l -k 127.0.0.1 9021 > capture.bin", listenCmd)
        val parsedListen = NetcatCommandParser.parse(listenCmd)
        assertEquals(ParsedCommandMode.LISTEN, parsedListen.mode)
        assertTrue(parsedListen.keepOpen)
        assertEquals("127.0.0.1", parsedListen.host)
        assertEquals(9021, parsedListen.port)
        assertEquals("capture.bin", parsedListen.outputFileHint)

        val peerIpv6Cmd = NetcatCommandFormatter.formatPeerSendCommand("::1", 9021, "file.bin")
        assertEquals("nc -6 -N ::1 9021 < file.bin", peerIpv6Cmd)

        val termCmd = NetcatCommandFormatter.formatTerminalCommand(
            host = "192.168.1.50",
            port = 9021,
            protocol = TransportProtocol.UDP,
            lineEnding = LineEnding.CRLF,
            idleTimeoutSec = 15
        )
        assertEquals("nc -u -C -w 15 192.168.1.50 9021", termCmd)
        val parsedTerm = NetcatCommandParser.parse(termCmd)
        assertEquals(TransportProtocol.UDP, parsedTerm.protocol)
        assertEquals(LineEnding.CRLF, parsedTerm.lineEnding)
        assertEquals(15, parsedTerm.timeoutSec)

        // Cover remaining formatter & parser option permutations
        val udpStream = NetcatCommandFormatter.formatStreamCommand(
            host = "",
            port = 9021,
            fileName = "",
            protocol = TransportProtocol.UDP,
            chunkDelaySec = 2,
            sourceAddress = "192.168.1.2"
        )
        assertEquals("nc -u -i 2 -s 192.168.1.2 <host> 9021 < file.bin", udpStream)

        val tlsListen = NetcatCommandFormatter.formatListenCommand(
            port = 9443,
            protocol = TransportProtocol.TCP,
            keepOpen = false,
            idleTimeoutSec = 30,
            tlsEnabled = true
        )
        assertEquals("nc -l -c -w 30 9443", tlsListen)

        val udpListen = NetcatCommandFormatter.formatListenCommand(port = 9444, protocol = TransportProtocol.UDP)
        assertEquals("nc -l -u 9444", udpListen)

        val probeTerm = NetcatCommandFormatter.formatTerminalCommand(
            host = "192.168.1.50",
            port = 443,
            ipFamily = IpAddressFamily.IPV4_ONLY,
            tlsEnabled = true,
            tlsVerify = false,
            sourceAddress = "192.168.1.2",
            sourcePort = 41000,
            proxySpec = "127.0.0.1:3128",
            proxyProtocolFlag = "connect",
            zeroIoProbe = true
        )
        assertEquals("nc -4 -z -c -T noverify -s 192.168.1.2 -p 41000 -X connect -x 127.0.0.1:3128 192.168.1.50 443", probeTerm)

        val longListen = NetcatCommandParser.parse(
            "ncat --listen --keep-open --udp --ipv6 --verbose --idle-timeout 20 --proxy-auth useronly -- 9050"
        )
        assertEquals(ParsedCommandMode.LISTEN, longListen.mode)
        assertTrue(longListen.keepOpen)
        assertEquals(TransportProtocol.UDP, longListen.protocol)
        assertEquals(IpAddressFamily.IPV6_ONLY, longListen.ipFamily)
        assertEquals(20, longListen.timeoutSec)
        assertEquals(9050, longListen.port)

        val longProbe = NetcatCommandParser.parse("nc --zero --ssl-verify -n -T lowdelay -q -1 -p42000 \"127.0.0.1\" 443")
        assertEquals(ParsedCommandMode.PROBE, longProbe.mode)
        assertTrue(longProbe.tlsEnabled)
        assertEquals(-1, longProbe.postEofWaitSec)
        assertEquals(42000, longProbe.sourcePort)
    }

    @Test
    fun blocksBundledDashCShellExecAndRoundTripsQuotesRedirectionsAndNegativeWait() {
        // Table-driven security blocklist including bundled -c shell attempts
        val blockedCommands = listOf(
            "nc -cl /bin/sh 9021",
            "nc -vc /bin/bash 9021",
            "nc -c sh 192.168.1.50 9021",
            "nc -l -e /bin/sh 9021",
            "nc 192.168.1.50 80:90",
            "nc -w 0 192.168.1.50 9021",
            "nc -Z 192.168.1.50 9021",
            "nc -l",
            "nc -w"
        )
        for (cmd in blockedCommands) {
            assertThrows("Expected rejection for '$cmd'", IllegalArgumentException::class.java) {
                NetcatCommandParser.parse(cmd)
            }
        }

        // Legitimate bundled -cl <port> (TLS listen) MUST still parse cleanly
        val tlsListen = NetcatCommandParser.parse("nc -cl 9443")
        assertEquals(ParsedCommandMode.LISTEN, tlsListen.mode)
        assertTrue(tlsListen.tlsEnabled)
        assertEquals(9443, tlsListen.port)

        // Formatter -> Parser round-trip with single quote, redirection char, and -q -1
        val trickyNames = listOf(
            "bob's payload.elf",
            "stage1>stage2.bin",
            "my \"quoted\" file.elf"
        )
        for (name in trickyNames) {
            val formatted = NetcatCommandFormatter.formatStreamCommand(
                host = "192.168.1.50",
                port = 9021,
                fileName = name,
                postEofWaitSec = -1
            )
            val parsed = NetcatCommandParser.parse(formatted)
            assertEquals("Round-trip filename mismatch for $name (cmd=$formatted)", name, parsed.inputFileHint)
            assertEquals(-1, parsed.postEofWaitSec)
        }

        // Empty quoted argument must NOT be dropped and shift subsequent host into -P
        val emptyAuth = NetcatCommandParser.parse("""nc -x 127.0.0.1:1080 -P "" 192.168.1.50 9021""")
        assertEquals("192.168.1.50", emptyAuth.host)
        assertEquals(9021, emptyAuth.port)
        assertNull(emptyAuth.proxyConfig?.username)
    }
}
