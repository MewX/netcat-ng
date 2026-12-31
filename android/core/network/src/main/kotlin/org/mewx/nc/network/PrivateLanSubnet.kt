package org.mewx.nc.network

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Strict RFC1918 / local-scope network classifier and `/24` peer generator.
 * Guarantees LAN discovery NEVER scans public Internet IP ranges.
 */
object PrivateLanSubnet {

    private val IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

    fun isRfc1918Ipv4(ip: String): Boolean {
        val octets = parseIpv4Octets(ip) ?: return false
        val a = octets[0]
        val b = octets[1]
        return when {
            a == 10 -> true
            a == 172 && b in 16..31 -> true
            a == 192 && b == 168 -> true
            else -> false
        }
    }

    fun isPrivateLanHost(host: String): Boolean {
        val trimmed = host.trim().lowercase()
        if (trimmed.isEmpty()) return false

        val ipv4 = parseIpv4Octets(trimmed)
        if (ipv4 != null) {
            val a = ipv4[0]
            val b = ipv4[1]
            return a == 10 ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168) ||
                (a == 169 && b == 254) ||
                a == 127
        }

        if (trimmed == "localhost" ||
            trimmed.endsWith(".local") ||
            trimmed.endsWith(".lan") ||
            trimmed.endsWith(".home") ||
            trimmed.endsWith(".home.arpa") ||
            trimmed.endsWith(".internal")
        ) {
            return true
        }

        if (trimmed.contains(':')) {
            val cleaned = trimmed.removePrefix("[").removeSuffix("]").substringBefore('%')
            // Trap: Reject arbitrary strings containing ':' (e.g. "example.com:9021") BEFORE calling
            // InetAddress.getByName() so we never trigger a blocking DNS lookup on the UI/socket thread.
            if (cleaned.isEmpty() || !cleaned.all { it in '0'..'9' || it in 'a'..'f' || it == ':' || it == '.' }) {
                return false
            }
            return runCatching {
                when (val addr = InetAddress.getByName(cleaned)) {
                    // Trap: Java's InetAddress.getByName("::ffff:192.168.1.10") returns an Inet4Address,
                    // not Inet6Address, so we must classify mapped IPv4 literals explicitly.
                    is Inet4Address -> isPrivateIpv4Octets(addr.address.map { it.toInt() and 0xFF }.toIntArray())
                    is Inet6Address -> addr.isLoopbackAddress ||
                        addr.isLinkLocalAddress ||
                        addr.isSiteLocalAddress ||
                        ((addr.address[0].toInt() and 0xFE) == 0xFC) // fc00::/7 ULA
                    else -> false
                }
            }.getOrDefault(false)
        }

        return false
    }

    private fun isPrivateIpv4Octets(ipv4: IntArray): Boolean {
        if (ipv4.size != 4) return false
        val a = ipv4[0]
        val b = ipv4[1]
        return a == 10 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            (a == 169 && b == 254) ||
            a == 127
    }

    fun formatSlash24Cidr(localIpv4: String): String? {
        if (!isRfc1918Ipv4(localIpv4)) return null
        val o = parseIpv4Octets(localIpv4) ?: return null
        return "${o[0]}.${o[1]}.${o[2]}.0/24"
    }

    /**
     * Returns all 253 peer IPv4 addresses in the local RFC1918 `/24` subnet (excluding `.0`, `.255`,
     * and [localIpv4] itself). Returns an empty list for any non-RFC1918 / public IP address.
     */
    fun deriveScopedSlash24Peers(localIpv4: String): List<String> {
        if (!isRfc1918Ipv4(localIpv4)) return emptyList()
        val o = parseIpv4Octets(localIpv4) ?: return emptyList()
        val prefix = "${o[0]}.${o[1]}.${o[2]}"
        val selfLastOctet = o[3]
        return buildList(253) {
            for (hostPart in 1..254) {
                if (hostPart != selfLastOctet) {
                    add("$prefix.$hostPart")
                }
            }
        }
    }

    fun isIpv4SiteLocal(address: InetAddress): Boolean {
        return address is Inet4Address && !address.isLoopbackAddress && isRfc1918Ipv4(address.hostAddress ?: "")
    }

    private fun parseIpv4Octets(ip: String): IntArray? {
        val match = IPV4_REGEX.matchEntire(ip.trim()) ?: return null
        val out = IntArray(4)
        for (i in 0..3) {
            val v = match.groupValues[i + 1].toIntOrNull() ?: return null
            if (v !in 0..255) return null
            out[i] = v
        }
        return out
    }
}
