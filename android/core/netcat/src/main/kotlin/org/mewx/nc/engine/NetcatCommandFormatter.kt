package org.mewx.nc.engine

/**
 * Generates semantically accurate OpenBSD `nc(1)` CLI mirror commands for Stream, Listen, and
 * Terminal screens — ensuring flags match real OpenBSD `nc` behavior (e.g., `-w` is strictly
 * connect/idle timeout, never Wait-for-Port polling; `-N` is shutdown(2) half-close).
 */
object NetcatCommandFormatter {

    fun formatStreamCommand(
        host: String,
        port: Int,
        fileName: String = "file.bin",
        protocol: TransportProtocol = TransportProtocol.TCP,
        halfCloseOnEof: Boolean = true,
        connectTimeoutSec: Int = 0,
        postEofWaitSec: Int? = null,
        ipFamily: IpAddressFamily = IpAddressFamily.AUTO,
        sourceAddress: String? = null,
        sourcePort: Int = 0,
        chunkDelaySec: Int = 0,
        tlsEnabled: Boolean = false,
        tlsVerify: Boolean = true,
        proxySpec: String? = null,
        proxyProtocolFlag: String? = null
    ): String {
        val parts = mutableListOf("nc")
        ipFamily.cliFlag?.let { parts += it }
        if (protocol == TransportProtocol.UDP) parts += "-u"
        if (protocol == TransportProtocol.TCP && halfCloseOnEof) parts += "-N"
        if (protocol == TransportProtocol.TCP && tlsEnabled) {
            parts += "-c"
            if (!tlsVerify) {
                parts += "-T"
                parts += "noverify"
            }
        }
        if (connectTimeoutSec > 0) {
            parts += "-w"
            parts += connectTimeoutSec.toString()
        }
        if (postEofWaitSec != null) {
            parts += "-q"
            parts += postEofWaitSec.toString()
        }
        if (chunkDelaySec > 0) {
            parts += "-i"
            parts += chunkDelaySec.toString()
        }
        if (!sourceAddress.isNullOrBlank()) {
            parts += "-s"
            parts += NetcatAddresses.normalizeHostLiteral(sourceAddress)
        }
        if (sourcePort > 0) {
            parts += "-p"
            parts += sourcePort.toString()
        }
        if (!proxySpec.isNullOrBlank()) {
            if (!proxyProtocolFlag.isNullOrBlank()) {
                parts += "-X"
                parts += proxyProtocolFlag.trim()
            }
            parts += "-x"
            parts += proxySpec.trim()
        }
        parts += NetcatAddresses.normalizeHostLiteral(host).ifBlank { "<host>" }
        parts += port.toString()
        val safeFile = quoteArgIfNeeded(fileName.ifBlank { "file.bin" })
        return "${parts.joinToString(" ")} < $safeFile"
    }

    /**
     * Formats the peer-side send command shown on the Listen (File Receive) card so another host
     * can stream a file directly to this device using OpenBSD/Linux/macOS `nc`.
     */
    fun formatPeerSendCommand(
        localAddress: String,
        port: Int,
        fileName: String = "file.bin",
        ipFamily: IpAddressFamily = IpAddressFamily.AUTO
    ): String {
        val cleanAddr = NetcatAddresses.normalizeHostLiteral(localAddress).ifBlank { "<phone-ip>" }
        val inferredFamily = when {
            ipFamily != IpAddressFamily.AUTO -> ipFamily
            cleanAddr.contains(':') -> IpAddressFamily.IPV6_ONLY
            else -> IpAddressFamily.AUTO
        }
        return formatStreamCommand(
            host = cleanAddr,
            port = port,
            fileName = fileName,
            protocol = TransportProtocol.TCP,
            halfCloseOnEof = true,
            ipFamily = inferredFamily
        )
    }

    fun formatListenCommand(
        port: Int,
        protocol: TransportProtocol = TransportProtocol.TCP,
        keepOpen: Boolean = false,
        bindAddress: String? = null,
        ipFamily: IpAddressFamily = IpAddressFamily.AUTO,
        idleTimeoutSec: Int = 0,
        tlsEnabled: Boolean = false,
        outputFileName: String? = null
    ): String {
        val parts = mutableListOf("nc")
        ipFamily.cliFlag?.let { parts += it }
        parts += "-l"
        if (keepOpen) parts += "-k"
        if (protocol == TransportProtocol.UDP) parts += "-u"
        if (protocol == TransportProtocol.TCP && tlsEnabled) parts += "-c"
        if (idleTimeoutSec > 0) {
            parts += "-w"
            parts += idleTimeoutSec.toString()
        }
        if (!bindAddress.isNullOrBlank()) {
            parts += NetcatAddresses.normalizeHostLiteral(bindAddress)
        }
        parts += port.toString()
        val base = parts.joinToString(" ")
        return if (!outputFileName.isNullOrBlank()) {
            "$base > ${quoteArgIfNeeded(outputFileName)}"
        } else {
            base
        }
    }

    fun formatTerminalCommand(
        host: String,
        port: Int,
        protocol: TransportProtocol = TransportProtocol.TCP,
        ipFamily: IpAddressFamily = IpAddressFamily.AUTO,
        lineEnding: LineEnding = LineEnding.LF,
        idleTimeoutSec: Int = 0,
        sourceAddress: String? = null,
        sourcePort: Int = 0,
        tlsEnabled: Boolean = false,
        tlsVerify: Boolean = true,
        proxySpec: String? = null,
        proxyProtocolFlag: String? = null,
        zeroIoProbe: Boolean = false
    ): String {
        val parts = mutableListOf("nc")
        ipFamily.cliFlag?.let { parts += it }
        if (protocol == TransportProtocol.UDP) parts += "-u"
        if (zeroIoProbe) parts += "-z"
        if (lineEnding == LineEnding.CRLF && !zeroIoProbe) parts += "-C"
        if (protocol == TransportProtocol.TCP && tlsEnabled) {
            parts += "-c"
            if (!tlsVerify) {
                parts += "-T"
                parts += "noverify"
            }
        }
        if (idleTimeoutSec > 0) {
            parts += "-w"
            parts += idleTimeoutSec.toString()
        }
        if (!sourceAddress.isNullOrBlank()) {
            parts += "-s"
            parts += NetcatAddresses.normalizeHostLiteral(sourceAddress)
        }
        if (sourcePort > 0) {
            parts += "-p"
            parts += sourcePort.toString()
        }
        if (!proxySpec.isNullOrBlank()) {
            if (!proxyProtocolFlag.isNullOrBlank()) {
                parts += "-X"
                parts += proxyProtocolFlag.trim()
            }
            parts += "-x"
            parts += proxySpec.trim()
        }
        parts += NetcatAddresses.normalizeHostLiteral(host).ifBlank { "<host>" }
        parts += port.toString()
        return parts.joinToString(" ")
    }

    private fun quoteArgIfNeeded(value: String): String {
        val trimmed = value.trim()
        // Quote redirection characters (<, >) alongside spaces and quotes so parser round-trips stay exact.
        return if (trimmed.any { it.isWhitespace() || it == '\'' || it == '"' || it == '<' || it == '>' }) {
            "'${trimmed.replace("'", "'\\''")}'"
        } else {
            trimmed
        }
    }
}
