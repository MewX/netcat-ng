package org.mewx.nc.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HexCodecTest {
    @Test
    fun encodeAndDecodeRoundTripWithFormatting() {
        val raw = byteArrayOf(0x00, 0x7F, 0x80.toByte(), 0xFF.toByte(), 0xDE.toByte(), 0xAD.toByte())
        assertEquals("00 7f 80 ff de ad", HexCodec.encode(raw, spaced = true))
        assertEquals("007f80ffdead", HexCodec.encode(raw, spaced = false))
        assertArrayEquals(raw, HexCodec.decode("0x00 7F:80-FF, de ad"))
    }

    @Test
    fun decodeRejectsInvalidInputs() {
        assertThrows(IllegalArgumentException::class.java) { HexCodec.decode("   ") }
        assertThrows(IllegalArgumentException::class.java) { HexCodec.decode("abc") }
        assertThrows(IllegalArgumentException::class.java) { HexCodec.decode("zz") }
    }

    @Test
    fun sha256MatchesStandardVector() {
        // SHA-256("abc")
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            HexCodec.sha256Hex("abc".toByteArray(Charsets.UTF_8))
        )
    }

    @Test
    fun formatsReadableSizesAndSpeeds() {
        assertEquals("512 B", HexCodec.formatBytesReadable(512))
        assertEquals("2.0 KB", HexCodec.formatBytesReadable(2048))
        assertEquals("1.50 MB", HexCodec.formatBytesReadable((1.5 * 1024 * 1024).toLong()))
        assertEquals("10.00 MB/s", HexCodec.formatSpeedReadable(10L * 1024 * 1024))
    }
}
