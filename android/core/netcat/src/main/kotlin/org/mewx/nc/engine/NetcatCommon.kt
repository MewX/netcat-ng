package org.mewx.nc.engine

import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Socket
import java.net.UnknownHostException
import java.security.MessageDigest

/**
 * Abstraction for creating TCP & UDP sockets so Android's `:core:network` can bind private LAN
 * traffic to an active Wi-Fi/Ethernet [android.net.Network] while `:core:netcat` stays 100% pure JVM.
 *
 * Remains a Kotlin `fun interface` (SAM) so callers implementing only [createSocket] stay source-compatible.
 */
fun interface SocketProvider {
    fun createSocket(host: String, bindToWifiLan: Boolean): Socket

    fun createDatagramSocket(host: String, bindToWifiLan: Boolean): DatagramSocket = DatagramSocket()
}

object DefaultSocketProvider : SocketProvider {
    override fun createSocket(host: String, bindToWifiLan: Boolean): Socket = Socket()

    override fun createDatagramSocket(host: String, bindToWifiLan: Boolean): DatagramSocket = DatagramSocket()
}

enum class TransportProtocol {
    TCP,
    UDP
}

/**
 * Address-family preference mirroring OpenBSD / GNU / Ncat `-4` and `-6` flags.
 */
enum class IpAddressFamily(val cliFlag: String?) {
    AUTO(null),
    IPV4_ONLY("-4"),
    IPV6_ONLY("-6")
}

enum class PayloadFormat {
    UTF8,
    HEX
}

enum class LineEnding(val label: String, val bytes: ByteArray) {
    LF("LF", byteArrayOf('\n'.code.toByte())),
    CRLF("CRLF", byteArrayOf('\r'.code.toByte(), '\n'.code.toByte())),
    CR("CR", byteArrayOf('\r'.code.toByte())),
    NONE("NONE", ByteArray(0))
}

/**
 * Host resolution and IPv4/IPv6 formatting utilities shared across client, listener, and CLI layers.
 */
object NetcatAddresses {

    /**
     * Strips surrounding IPv6 brackets (`[::1]` -> `::1`) and outer whitespace.
     */
    fun normalizeHostLiteral(host: String): String {
        val trimmed = host.trim()
        return if (trimmed.startsWith("[") && trimmed.endsWith("]") && trimmed.length >= 2) {
            trimmed.substring(1, trimmed.length - 1).trim()
        } else {
            trimmed
        }
    }

    /**
     * Resolves [host] to an [InetAddress] honoring [family] (`-4` / `-6` / auto).
     * Throws [UnknownHostException] if no address of the requested family exists.
     */
    fun resolve(host: String, family: IpAddressFamily = IpAddressFamily.AUTO): InetAddress {
        val clean = normalizeHostLiteral(host)
        require(clean.isNotEmpty()) { "Host must not be blank" }
        val candidates = InetAddress.getAllByName(clean)
        return when (family) {
            IpAddressFamily.AUTO -> candidates.first()
            IpAddressFamily.IPV4_ONLY -> candidates.firstOrNull { it is Inet4Address }
                ?: throw UnknownHostException("No IPv4 address available for '$clean' (-4)")
            IpAddressFamily.IPV6_ONLY -> candidates.firstOrNull { it is Inet6Address }
                ?: throw UnknownHostException("No IPv6 address available for '$clean' (-6)")
        }
    }

    /**
     * Resolves a listener bind address:
     * - Explicit [bindAddress] resolves with [family].
     * - `null`/blank with [IpAddressFamily.AUTO] returns `null` (true dual-stack wildcard bind).
     * - `null`/blank with [IpAddressFamily.IPV4_ONLY] returns `0.0.0.0`.
     * - `null`/blank with [IpAddressFamily.IPV6_ONLY] returns `::`.
     */
    fun resolveBindAddress(
        bindAddress: String?,
        family: IpAddressFamily = IpAddressFamily.AUTO
    ): InetAddress? {
        val trimmed = bindAddress?.trim().orEmpty()
        if (trimmed.isNotEmpty()) {
            return resolve(trimmed, family)
        }
        return when (family) {
            IpAddressFamily.AUTO -> null
            IpAddressFamily.IPV4_ONLY -> InetAddress.getByName("0.0.0.0")
            IpAddressFamily.IPV6_ONLY -> InetAddress.getByName("::")
        }
    }

    /**
     * Formats `host:port` with RFC 3986 brackets for IPv6 literals (`[::1]:9021`).
     */
    fun formatHostPort(host: String, port: Int): String {
        val clean = normalizeHostLiteral(host)
        return if (clean.contains(':')) "[$clean]:$port" else "$clean:$port"
    }
}

object HexCodec {
    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    fun encode(bytes: ByteArray, spaced: Boolean = true): String {
        if (bytes.isEmpty()) return ""
        val sb = StringBuilder(bytes.size * if (spaced) 3 else 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            if (spaced && i > 0) sb.append(' ')
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }

    fun decode(input: String): ByteArray {
        // Trap: Strip 0x prefixes only at token starts (not mid-byte, so invalid "a0x1" throws
        // instead of silently decoding as 0xA1), and validate strictly ASCII hex digits.
        val cleaned = input
            .replace(Regex("(?<=^|[\\s,:-])0[xX]"), "")
            .replace(Regex("[\\s,:-]+"), "")
        require(cleaned.isNotEmpty()) { "Hex input is empty" }
        require(cleaned.length % 2 == 0) { "Hex input must have an even number of digits" }

        val out = ByteArray(cleaned.length / 2)
        for (i in out.indices) {
            val hi = asciiHexValue(cleaned[i * 2])
            val lo = asciiHexValue(cleaned[i * 2 + 1])
            require(hi >= 0 && lo >= 0) { "Invalid hex character near index ${i * 2}" }
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private fun asciiHexValue(ch: Char): Int = when (ch) {
        in '0'..'9' -> ch - '0'
        in 'a'..'f' -> ch - 'a' + 10
        in 'A'..'F' -> ch - 'A' + 10
        else -> -1
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return encode(digest, spaced = false)
    }

    fun ByteArray.toHexCompact(): String = encode(this, spaced = false)

    /**
     * Formats [bytes] in canonical `nc -o` / `hexdump -C` layout:
     * `00000000  48 65 6c 6c 6f 20 57 6f  72 6c 64 0a              |Hello World.|`
     */
    fun formatCanonicalHexDump(bytes: ByteArray, bytesPerLine: Int = 16): String {
        require(bytesPerLine >= 8 && bytesPerLine % 2 == 0) { "bytesPerLine must be an even integer >= 8" }
        if (bytes.isEmpty()) return ""
        val half = bytesPerLine / 2
        val sb = StringBuilder()
        var offset = 0
        while (offset < bytes.size) {
            if (offset > 0) sb.append('\n')
            sb.append(String.format(java.util.Locale.US, "%08x  ", offset))
            val lineLen = minOf(bytesPerLine, bytes.size - offset)
            for (i in 0 until bytesPerLine) {
                if (i == half) sb.append(' ')
                if (i < lineLen) {
                    val v = bytes[offset + i].toInt() and 0xFF
                    sb.append(HEX_CHARS[v ushr 4])
                    sb.append(HEX_CHARS[v and 0x0F])
                    sb.append(' ')
                } else {
                    sb.append("   ")
                }
            }
            sb.append(" |")
            for (i in 0 until lineLen) {
                val b = bytes[offset + i].toInt() and 0xFF
                sb.append(if (b in 0x20..0x7E) b.toChar() else '.')
            }
            sb.append('|')
            offset += bytesPerLine
        }
        return sb.toString()
    }

    fun formatBytesReadable(bytes: Long): String {
        if (bytes < 0) return "Unknown"
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(java.util.Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(java.util.Locale.US, "%.2f MB", mb)
        val gb = mb / 1024.0
        return String.format(java.util.Locale.US, "%.2f GB", gb)
    }

    fun formatSpeedReadable(bytesPerSec: Long): String {
        if (bytesPerSec <= 0) return "0 B/s"
        return "${formatBytesReadable(bytesPerSec)}/s"
    }
}
