package org.mewx.nc.engine

import java.net.Socket
import java.security.MessageDigest

/**
 * Abstraction for creating TCP sockets so Android's `:core:network` can bind private LAN traffic
 * to an active Wi-Fi/Ethernet [android.net.Network.getSocketFactory] while `:core:netcat` stays
 * 100% pure JVM.
 */
fun interface SocketProvider {
    fun createSocket(host: String, bindToWifiLan: Boolean): Socket
}

object DefaultSocketProvider : SocketProvider {
    override fun createSocket(host: String, bindToWifiLan: Boolean): Socket = Socket()
}

enum class TransportProtocol {
    TCP,
    UDP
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
        val cleaned = input
            .replace("0x", "", ignoreCase = true)
            .replace(Regex("[\\s,:-]+"), "")
        require(cleaned.isNotEmpty()) { "Hex input is empty" }
        require(cleaned.length % 2 == 0) { "Hex input must have an even number of digits" }

        val out = ByteArray(cleaned.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(cleaned[i * 2], 16)
            val lo = Character.digit(cleaned[i * 2 + 1], 16)
            require(hi >= 0 && lo >= 0) { "Invalid hex character near index ${i * 2}" }
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return encode(digest, spaced = false)
    }

    fun ByteArray.toHexCompact(): String = encode(this, spaced = false)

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
