package org.mewx.nc.engine

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Base64

enum class ProxyProtocol(val openBsdFlag: String, val defaultPort: Int) {
    SOCKS4("4", 1080),
    SOCKS5("5", 1080),
    HTTP_CONNECT("connect", 3128);

    companion object {
        fun fromCliFlag(flag: String): ProxyProtocol = when (flag.trim().lowercase()) {
            "4", "socks4", "socks4a" -> SOCKS4
            "5", "socks5" -> SOCKS5
            "connect", "http", "https" -> HTTP_CONNECT
            else -> throw IllegalArgumentException("Unsupported proxy protocol '$flag' (expected 4, 5, or connect)")
        }
    }
}

/**
 * Proxy tunneling configuration mirroring OpenBSD `nc -X <proto> -x <host[:port]> [-P <user>]`
 * and Nmap `ncat --proxy <host[:port]> --proxy-type <type> --proxy-auth <user:pass>`.
 */
data class ProxyConfig(
    val protocol: ProxyProtocol = ProxyProtocol.SOCKS5,
    val host: String,
    val port: Int = protocol.defaultPort,
    val username: String? = null,
    val password: String? = null
) {
    init {
        require(host.isNotBlank()) { "Proxy host must not be blank" }
        require(port in 1..65535) { "Proxy port must be between 1 and 65535, got $port" }
    }

    fun formatEndpoint(): String = NetcatAddresses.formatHostPort(host, port)

    companion object {
        /**
         * Parses `host:port`, `[::1]:1080`, or bare `host` (applying [protocol.defaultPort]).
         */
        fun parse(
            endpointSpec: String,
            protocol: ProxyProtocol = ProxyProtocol.SOCKS5,
            username: String? = null,
            password: String? = null
        ): ProxyConfig {
            val trimmed = endpointSpec.trim()
            require(trimmed.isNotEmpty()) { "Proxy address must not be blank" }
            val (parsedHost, parsedPort) = if (trimmed.startsWith("[")) {
                val closeIdx = trimmed.indexOf(']')
                require(closeIdx > 1) { "Invalid bracketed IPv6 proxy address: $trimmed" }
                val h = trimmed.substring(1, closeIdx)
                val rest = trimmed.substring(closeIdx + 1)
                val p = when {
                    rest.isEmpty() -> protocol.defaultPort
                    rest.startsWith(":") -> rest.substring(1).toIntOrNull()
                        ?: throw IllegalArgumentException("Invalid proxy port in '$trimmed'")
                    else -> throw IllegalArgumentException("Unexpected trailing characters in bracketed proxy address: '$trimmed'")
                }
                h to p
            } else {
                val colonCount = trimmed.count { it == ':' }
                if (colonCount == 1) {
                    val idx = trimmed.lastIndexOf(':')
                    val h = trimmed.substring(0, idx)
                    val p = trimmed.substring(idx + 1).toIntOrNull()
                        ?: throw IllegalArgumentException("Invalid proxy port in '$trimmed'")
                    h to p
                } else {
                    trimmed to protocol.defaultPort
                }
            }
            return ProxyConfig(
                protocol = protocol,
                host = parsedHost,
                port = parsedPort,
                username = username?.takeIf { it.isNotEmpty() },
                password = password
            )
        }
    }
}

/**
 * Pure-JVM implementation of SOCKS4 / SOCKS4a, SOCKS5 (RFC 1928 + RFC 1929), and HTTP CONNECT
 * (RFC 9110 §9.3.6) TCP tunneling. Reads protocol responses strictly byte-accurately without
 * buffering ahead into the tunneled application payload stream.
 */
object ProxyTunnel {

    fun connect(
        socketProvider: SocketProvider,
        proxy: ProxyConfig,
        targetHost: String,
        targetPort: Int,
        connectTimeoutMs: Int = 5_000,
        bindToWifiLan: Boolean = true,
        ipFamily: IpAddressFamily = IpAddressFamily.AUTO,
        sourceAddress: String? = null,
        sourcePort: Int = 0
    ): Socket {
        val cleanTarget = NetcatAddresses.normalizeHostLiteral(targetHost)
        require(cleanTarget.isNotEmpty()) { "Target host must not be blank" }
        require(targetPort in 1..65535) { "Target port must be between 1 and 65535" }

        val proxyAddr = NetcatAddresses.resolve(proxy.host, ipFamily)
        val socket = socketProvider.createSocket(proxy.host, bindToWifiLan)
        try {
            if (!sourceAddress.isNullOrBlank() || sourcePort > 0) {
                runCatching { socket.reuseAddress = true }
                val localAddr = if (!sourceAddress.isNullOrBlank()) {
                    NetcatAddresses.resolve(sourceAddress, ipFamily)
                } else {
                    null
                }
                socket.bind(InetSocketAddress(localAddr, sourcePort))
            }
            socket.connect(InetSocketAddress(proxyAddr, proxy.port), connectTimeoutMs)
            socket.soTimeout = connectTimeoutMs

            when (proxy.protocol) {
                ProxyProtocol.SOCKS4 -> handshakeSocks4(socket, proxy, cleanTarget, targetPort)
                ProxyProtocol.SOCKS5 -> handshakeSocks5(socket, proxy, cleanTarget, targetPort)
                ProxyProtocol.HTTP_CONNECT -> handshakeHttpConnect(socket, proxy, cleanTarget, targetPort)
            }

            socket.soTimeout = 0
            return socket
        } catch (t: Throwable) {
            runCatching { socket.close() }
            throw t
        }
    }

    private fun handshakeSocks4(socket: Socket, proxy: ProxyConfig, targetHost: String, targetPort: Int) {
        val out = socket.getOutputStream()
        val inp = DataInputStream(socket.getInputStream())
        val ipv4Bytes = tryParseIpv4Literal(targetHost)
        val userBytes = (proxy.username ?: "").toByteArray(Charsets.UTF_8)

        val req = ByteArrayOutputStream()
        req.write(0x04) // VN = 4
        req.write(0x01) // CD = CONNECT
        req.write((targetPort ushr 8) and 0xFF)
        req.write(targetPort and 0xFF)
        if (ipv4Bytes != null) {
            req.write(ipv4Bytes)
            req.write(userBytes)
            req.write(0x00)
        } else {
            // SOCKS4a: 0.0.0.1 signals domain name follows USERID NUL
            req.write(byteArrayOf(0x00, 0x00, 0x00, 0x01))
            req.write(userBytes)
            req.write(0x00)
            req.write(targetHost.toByteArray(Charsets.UTF_8))
            req.write(0x00)
        }
        out.write(req.toByteArray())
        out.flush()

        val resp = ByteArray(8)
        inp.readFully(resp)
        val vn = resp[0].toInt() and 0xFF
        if (vn != 0x00) {
            throw IOException("SOCKS4 proxy ${proxy.formatEndpoint()} returned invalid reply version 0x${vn.toString(16)}")
        }
        val status = resp[1].toInt() and 0xFF
        if (status != 0x5A) {
            val detail = when (status) {
                0x5B -> "request rejected or failed"
                0x5C -> "client identd unreachable"
                0x5D -> "client identd user mismatch"
                else -> "unknown status 0x${status.toString(16)}"
            }
            throw IOException("SOCKS4 proxy ${proxy.formatEndpoint()} rejected CONNECT to $targetHost:$targetPort ($detail)")
        }
    }

    private fun handshakeSocks5(socket: Socket, proxy: ProxyConfig, targetHost: String, targetPort: Int) {
        val out = socket.getOutputStream()
        val inp = DataInputStream(socket.getInputStream())
        val username = proxy.username
        val hasAuth = !username.isNullOrEmpty()

        // 1. Greeting
        if (hasAuth) {
            out.write(byteArrayOf(0x05, 0x02, 0x00, 0x02))
        } else {
            out.write(byteArrayOf(0x05, 0x01, 0x00))
        }
        out.flush()

        val ver = inp.readUnsignedByte()
        if (ver != 0x05) throw IOException("SOCKS5 proxy returned unsupported version $ver")
        val method = inp.readUnsignedByte()
        when (method) {
            0x00 -> Unit // No authentication required
            0x02 -> {
                if (username.isNullOrEmpty()) throw IOException("SOCKS5 proxy requires username/password authentication")
                val userBytes = username.toByteArray(Charsets.UTF_8)
                val passBytes = (proxy.password ?: "").toByteArray(Charsets.UTF_8)
                require(userBytes.size <= 255 && passBytes.size <= 255) { "SOCKS5 credentials exceed 255 bytes" }
                val authReq = ByteArrayOutputStream()
                authReq.write(0x01) // RFC 1929 subnegotiation version
                authReq.write(userBytes.size)
                authReq.write(userBytes)
                authReq.write(passBytes.size)
                authReq.write(passBytes)
                out.write(authReq.toByteArray())
                out.flush()

                val authVer = inp.readUnsignedByte()
                val authStatus = inp.readUnsignedByte()
                if (authVer != 0x01 || authStatus != 0x00) {
                    throw IOException("SOCKS5 username/password authentication failed (status=$authStatus)")
                }
            }
            0xFF -> throw IOException("SOCKS5 proxy rejected all authentication methods")
            else -> throw IOException("SOCKS5 proxy selected unsupported auth method 0x${method.toString(16)}")
        }

        // 2. CONNECT Request
        val req = ByteArrayOutputStream()
        req.write(0x05) // VER
        req.write(0x01) // CMD = CONNECT
        req.write(0x00) // RSV
        val ipv4 = tryParseIpv4Literal(targetHost)
        val ipv6 = if (ipv4 == null && targetHost.contains(':')) tryParseIpv6Literal(targetHost) else null
        when {
            ipv4 != null -> {
                req.write(0x01) // ATYP = IPv4
                req.write(ipv4)
            }
            ipv6 != null -> {
                req.write(0x04) // ATYP = IPv6
                req.write(ipv6)
            }
            else -> {
                val hostBytes = targetHost.toByteArray(Charsets.UTF_8)
                require(hostBytes.size <= 255) { "Target hostname exceeds 255 bytes for SOCKS5" }
                req.write(0x03) // ATYP = DOMAINNAME
                req.write(hostBytes.size)
                req.write(hostBytes)
            }
        }
        req.write((targetPort ushr 8) and 0xFF)
        req.write(targetPort and 0xFF)
        out.write(req.toByteArray())
        out.flush()

        // 3. CONNECT Reply
        val repVer = inp.readUnsignedByte()
        if (repVer != 0x05) throw IOException("Invalid SOCKS5 reply version $repVer")
        val repCode = inp.readUnsignedByte()
        inp.readUnsignedByte() // RSV
        val atyp = inp.readUnsignedByte()
        when (atyp) {
            0x01 -> inp.readFully(ByteArray(4))
            0x04 -> inp.readFully(ByteArray(16))
            0x03 -> {
                val len = inp.readUnsignedByte()
                inp.readFully(ByteArray(len))
            }
            else -> throw IOException("Invalid SOCKS5 reply ATYP 0x${atyp.toString(16)}")
        }
        inp.readFully(ByteArray(2)) // BND.PORT

        if (repCode != 0x00) {
            val detail = when (repCode) {
                0x01 -> "general SOCKS server failure"
                0x02 -> "connection not allowed by ruleset"
                0x03 -> "network unreachable"
                0x04 -> "host unreachable"
                0x05 -> "connection refused"
                0x06 -> "TTL expired"
                0x07 -> "command not supported"
                0x08 -> "address type not supported"
                else -> "code 0x${repCode.toString(16)}"
            }
            throw IOException("SOCKS5 CONNECT failed: $detail")
        }
    }

    private fun handshakeHttpConnect(socket: Socket, proxy: ProxyConfig, targetHost: String, targetPort: Int) {
        // Trap: Reject CR/LF/whitespace in targetHost to prevent HTTP CONNECT request smuggling / header injection.
        require(targetHost.none { it == '\r' || it == '\n' || it.isWhitespace() }) {
            "Invalid whitespace or control characters in HTTP CONNECT target host"
        }
        val out = socket.getOutputStream()
        val inp = socket.getInputStream()
        val authority = NetcatAddresses.formatHostPort(targetHost, targetPort)

        val headers = buildString {
            append("CONNECT ").append(authority).append(" HTTP/1.1\r\n")
            append("Host: ").append(authority).append("\r\n")
            if (!proxy.username.isNullOrEmpty()) {
                val raw = "${proxy.username}:${proxy.password.orEmpty()}"
                val encoded = Base64.getEncoder().encodeToString(raw.toByteArray(Charsets.UTF_8))
                append("Proxy-Authorization: Basic ").append(encoded).append("\r\n")
            }
            append("\r\n")
        }
        out.write(headers.toByteArray(Charsets.US_ASCII))
        out.flush()

        // Read strictly byte-by-byte until CRLFCRLF so zero payload bytes are over-read
        val headerBuf = ByteArrayOutputStream()
        var state = 0
        while (headerBuf.size() < 16 * 1024) {
            val b = inp.read()
            if (b == -1) throw IOException("HTTP proxy closed connection before completing CONNECT headers")
            headerBuf.write(b)
            state = when {
                state == 0 && b == '\r'.code -> 1
                state == 1 && b == '\n'.code -> 2
                state == 2 && b == '\r'.code -> 3
                state == 3 && b == '\n'.code -> 4
                b == '\r'.code -> 1
                else -> 0
            }
            if (state == 4) break
        }
        if (state != 4) {
            throw IOException("HTTP proxy response headers exceeded 16 KiB limit")
        }

        val responseText = headerBuf.toByteArray().toString(Charsets.ISO_8859_1)
        val statusLine = responseText.substringBefore("\r\n")
        val statusTokens = statusLine.trim().split(Regex(" +"))
        val httpProto = statusTokens.getOrNull(0).orEmpty()
        val statusCode = if (httpProto.startsWith("HTTP/")) statusTokens.getOrNull(1)?.toIntOrNull() else null
        if (statusCode == null) {
            throw IOException("Malformed HTTP proxy status line: $statusLine")
        }
        if (statusCode !in 200..299) {
            throw IOException("HTTP CONNECT proxy rejected tunnel ($statusLine)")
        }
    }

    private fun tryParseIpv4Literal(host: String): ByteArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val out = ByteArray(4)
        for (i in 0..3) {
            val v = parts[i].toIntOrNull() ?: return null
            if (v !in 0..255) return null
            out[i] = v.toByte()
        }
        return out
    }

    private fun tryParseIpv6Literal(host: String): ByteArray? {
        // Only pass strict IPv6 literal syntax to InetAddress.getByName so malformed strings never trigger DNS.
        if (host.isEmpty() || !host.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }) {
            return null
        }
        return runCatching {
            val addr = InetAddress.getByName(host)
            if (addr is Inet6Address) addr.address else null
        }.getOrNull()
    }
}
