package org.mewx.nc.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mewx.nc.engine.HexCodec.toHexCompact
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.UnknownHostException

class HexCodecTest {
    @Test
    fun encodeAndDecodeRoundTripWithFormatting() {
        val raw = byteArrayOf(0x00, 0x7F, 0x80.toByte(), 0xFF.toByte(), 0xDE.toByte(), 0xAD.toByte())
        assertEquals("00 7f 80 ff de ad", HexCodec.encode(raw, spaced = true))
        assertEquals("007f80ffdead", HexCodec.encode(raw, spaced = false))
        assertEquals("007f80ffdead", raw.toHexCompact())
        assertEquals("", HexCodec.encode(ByteArray(0)))
        assertArrayEquals(raw, HexCodec.decode("0x00 7F:80-FF, de ad"))
    }

    @Test
    fun decodeRejectsInvalidInputs() {
        val invalidInputs = listOf(
            "   ",
            "abc",
            "zz",
            "0x",
            "::-,",
            "0x1",
            "a0x1", // mid-token 0x must NOT silently strip to 0xA1
            "\u0660\u0661" // Arabic-Indic Unicode digits must be rejected
        )
        for (bad in invalidInputs) {
            assertThrows("Expected rejection for hex input '$bad'", IllegalArgumentException::class.java) {
                HexCodec.decode(bad)
            }
        }
        assertArrayEquals(byteArrayOf(0x0A, 0x1B), HexCodec.decode("0X0a, 0x1B"))
    }

    @Test
    fun sha256MatchesStandardVector() {
        // SHA-256("abc")
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            HexCodec.sha256Hex("abc".toByteArray(Charsets.UTF_8))
        )
        // SHA-256("")
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            HexCodec.sha256Hex(ByteArray(0))
        )
    }

    @Test
    fun canonicalHexDumpFormatsEmptySingleAndMultiLineWithAsciiMasking() {
        assertEquals("", HexCodec.formatCanonicalHexDump(ByteArray(0)))
        assertThrows(IllegalArgumentException::class.java) {
            HexCodec.formatCanonicalHexDump(byteArrayOf(1), bytesPerLine = 7)
        }

        val sample = "Hello World!\n".toByteArray(Charsets.UTF_8) + byteArrayOf(0x00, 0x7F, 0xFF.toByte(), 0x41, 0x42)
        val dump = HexCodec.formatCanonicalHexDump(sample)
        val lines = dump.lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("00000000  48 65 6c 6c 6f 20 57 6f  72 6c 64 21 0a 00 7f ff "))
        assertTrue(lines[0].endsWith("|Hello World!....|"))
        assertTrue(lines[1].startsWith("00000010  41 42 "))
        assertTrue(lines[1].endsWith("|AB|"))
    }

    @Test
    fun formatsReadableSizesAndSpeeds() {
        assertEquals("Unknown", HexCodec.formatBytesReadable(-1))
        assertEquals("512 B", HexCodec.formatBytesReadable(512))
        assertEquals("2.0 KB", HexCodec.formatBytesReadable(2048))
        assertEquals("1.50 MB", HexCodec.formatBytesReadable((1.5 * 1024 * 1024).toLong()))
        assertEquals("2.00 GB", HexCodec.formatBytesReadable(2L * 1024 * 1024 * 1024))
        assertEquals("0 B/s", HexCodec.formatSpeedReadable(0))
        assertEquals("0 B/s", HexCodec.formatSpeedReadable(-5))
        assertEquals("10.00 MB/s", HexCodec.formatSpeedReadable(10L * 1024 * 1024))
    }

    @Test
    fun netcatAddressesResolvesAndFormatsIpv4AndIpv6() {
        assertEquals("::1", NetcatAddresses.normalizeHostLiteral(" [::1] "))
        assertEquals("127.0.0.1", NetcatAddresses.normalizeHostLiteral(" 127.0.0.1 "))
        assertEquals("127.0.0.1:9021", NetcatAddresses.formatHostPort("127.0.0.1", 9021))
        assertEquals("[::1]:9021", NetcatAddresses.formatHostPort("::1", 9021))
        assertEquals("[::1]:9021", NetcatAddresses.formatHostPort("[::1]", 9021))

        assertTrue(NetcatAddresses.resolve("127.0.0.1", IpAddressFamily.IPV4_ONLY) is Inet4Address)
        assertTrue(NetcatAddresses.resolve("[::1]", IpAddressFamily.IPV6_ONLY) is Inet6Address)
        assertThrows(UnknownHostException::class.java) {
            NetcatAddresses.resolve("127.0.0.1", IpAddressFamily.IPV6_ONLY)
        }
        assertThrows(UnknownHostException::class.java) {
            NetcatAddresses.resolve("::1", IpAddressFamily.IPV4_ONLY)
        }
        assertThrows(IllegalArgumentException::class.java) {
            NetcatAddresses.resolve("   ")
        }

        assertNull(NetcatAddresses.resolveBindAddress(null, IpAddressFamily.AUTO))
        assertTrue(NetcatAddresses.resolveBindAddress(null, IpAddressFamily.IPV4_ONLY) is Inet4Address)
        assertTrue(NetcatAddresses.resolveBindAddress(null, IpAddressFamily.IPV6_ONLY) is Inet6Address)
        assertEquals("127.0.0.1", NetcatAddresses.resolveBindAddress("127.0.0.1")?.hostAddress)
    }
}
