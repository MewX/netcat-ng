package org.mewx.nc.engine

enum class ParsedCommandMode {
    CLIENT,
    LISTEN,
    PROBE
}

/**
 * Structured result of parsing a standard `nc` / `netcat` / `ncat` command line.
 * Supports OpenBSD `nc`, GNU `netcat`, and Nmap `ncat` flag aliases while strictly blocking
 * unsafe shell-execution and multi-port-scanning flags.
 */
data class ParsedNetcatCommand(
    val mode: ParsedCommandMode,
    val host: String? = null,
    val port: Int,
    val protocol: TransportProtocol = TransportProtocol.TCP,
    val ipFamily: IpAddressFamily = IpAddressFamily.AUTO,
    val keepOpen: Boolean = false,
    val halfCloseOnEof: Boolean = true,
    val lineEnding: LineEnding = LineEnding.LF,
    val timeoutSec: Int = 0,
    val postEofWaitSec: Int? = null,
    val intervalSec: Int = 0,
    val sourceAddress: String? = null,
    val sourcePort: Int = 0,
    val maxRecvPackets: Int = 0,
    val receiveBufferBytes: Int = 0,
    val sendBufferBytes: Int = 0,
    val tlsEnabled: Boolean = false,
    val tlsVerify: Boolean = true,
    val tlsVerifyHostname: Boolean = true,
    val tlsPinnedSha256: String? = null,
    val proxyConfig: ProxyConfig? = null,
    val verbose: Boolean = false,
    val inputFileHint: String? = null,
    val outputFileHint: String? = null
) {
    fun toTlsConfig(): TlsConfig? = if (!tlsEnabled) null else TlsConfig(
        enabled = true,
        verifyCertificate = tlsVerify,
        verifyHostname = tlsVerifyHostname,
        pinnedCertSha256 = tlsPinnedSha256
    )
}

/**
 * Pure-Kotlin safe parser for `nc` / `netcat` / `ncat` CLI invocations.
 * Never executes external processes or shell commands.
 */
object NetcatCommandParser {

    fun parse(
        commandLine: String,
        allowPrivilegedListenPort: Boolean = false
    ): ParsedNetcatCommand {
        val rawTokens = tokenize(commandLine)
        require(rawTokens.isNotEmpty()) { "Command must not be empty" }

        var idx = 0
        // Optional leading shell prompt `$` and binary name (`nc`, `netcat`, `ncat`, `nc.openbsd`, `nc.traditional`)
        if (rawTokens[idx] == "$") idx++
        if (idx < rawTokens.size) {
            val baseName = rawTokens[idx].substringAfterLast('/').substringAfterLast('\\').lowercase()
            if (baseName in setOf("nc", "netcat", "ncat", "nc.openbsd", "nc.traditional")) {
                idx++
            }
        }

        var listen = false
        var probe = false
        var protocol = TransportProtocol.TCP
        var ipFamily = IpAddressFamily.AUTO
        var keepOpen = false
        var halfClose = true
        var lineEnding = LineEnding.LF
        var timeoutSec = 0
        var postEofWaitSec: Int? = null
        var intervalSec = 0
        var sourceAddress: String? = null
        var sourcePort = 0
        var explicitPortFlag: Int? = null
        var maxRecvPackets = 0
        var recvBuf = 0
        var sendBuf = 0
        var tlsEnabled = false
        var tlsVerify = true
        var tlsVerifyHostname = true
        var tlsPinnedHash: String? = null
        var proxyProto = ProxyProtocol.SOCKS5
        var proxyEndpoint: String? = null
        var proxyUser: String? = null
        var proxyPass: String? = null
        var verbose = false
        var inputFileHint: String? = null
        var outputFileHint: String? = null

        val positionals = mutableListOf<String>()
        var optionsEnded = false

        fun requireNextValue(flagName: String): String {
            idx++
            require(idx < rawTokens.size) { "Option '$flagName' requires an argument" }
            return rawTokens[idx]
        }

        while (idx < rawTokens.size) {
            val tok = rawTokens[idx]
            // Simple shell redirection hints (`< file.bin` or `> out.bin`)
            if (tok == "<") {
                inputFileHint = requireNextValue("<")
                idx++
                continue
            }
            if (tok == ">") {
                outputFileHint = requireNextValue(">")
                idx++
                continue
            }
            if (tok == "--") {
                optionsEnded = true
                idx++
                continue
            }

            if (!optionsEnded && tok.startsWith("--")) {
                val eq = tok.indexOf('=')
                val optName = if (eq > 0) tok.substring(0, eq) else tok
                val inlineVal = if (eq > 0) tok.substring(eq + 1) else null
                fun nextLongVal(): String = inlineVal ?: requireNextValue(optName)

                when (optName.lowercase()) {
                    "--exec", "--sh-exec", "--lua-exec" ->
                        throw IllegalArgumentException("Remote command execution ('$optName') is blocked for security and Google Play compliance")
                    "--listen" -> listen = true
                    "--keep-open" -> keepOpen = true
                    "--udp" -> protocol = TransportProtocol.UDP
                    "--ipv4" -> ipFamily = IpAddressFamily.IPV4_ONLY
                    "--ipv6" -> ipFamily = IpAddressFamily.IPV6_ONLY
                    "--crlf" -> lineEnding = LineEnding.CRLF
                    "--no-shutdown" -> halfClose = false
                    "--ssl" -> tlsEnabled = true
                    "--ssl-verify" -> {
                        tlsEnabled = true
                        tlsVerify = true
                    }
                    "--verbose" -> verbose = true
                    "--zero" -> probe = true
                    "--wait", "--idle-timeout" -> timeoutSec = parsePositiveDurationSec(nextLongVal(), optName)
                    "--delay" -> intervalSec = parsePositiveDurationSec(nextLongVal(), optName)
                    "--source" -> sourceAddress = nextLongVal()
                    "--source-port" -> {
                        val p = parsePort(nextLongVal(), optName)
                        sourcePort = p
                        explicitPortFlag = p
                    }
                    "--proxy" -> proxyEndpoint = nextLongVal()
                    "--proxy-type" -> proxyProto = ProxyProtocol.fromCliFlag(nextLongVal())
                    "--proxy-auth" -> {
                        val creds = nextLongVal()
                        val sep = creds.indexOf(':')
                        if (sep >= 0) {
                            proxyUser = creds.substring(0, sep)
                            proxyPass = creds.substring(sep + 1)
                        } else {
                            proxyUser = creds
                        }
                    }
                    else -> throw IllegalArgumentException("Unsupported option: $optName")
                }
                idx++
                continue
            }

            if (!optionsEnded && tok.startsWith("-") && tok.length > 1) {
                var cIdx = 1
                while (cIdx < tok.length) {
                    val ch = tok[cIdx]
                    fun nextShortVal(flag: String): String {
                        val rest = tok.substring(cIdx + 1)
                        return if (rest.isNotEmpty()) {
                            cIdx = tok.length
                            rest
                        } else {
                            requireNextValue(flag)
                        }
                    }

                    when (ch) {
                        'e' -> throw IllegalArgumentException("Remote command execution ('-e') is blocked for security and Google Play compliance")
                        'r' -> throw IllegalArgumentException("Random multi-port scanning ('-r') is not supported")
                        'U' -> throw IllegalArgumentException("Unix-domain filesystem sockets ('-U') are not supported on Android")
                        'F' -> throw IllegalArgumentException("File descriptor passing ('-F') is not supported on Android")
                        '4' -> ipFamily = IpAddressFamily.IPV4_ONLY
                        '6' -> ipFamily = IpAddressFamily.IPV6_ONLY
                        'u' -> protocol = TransportProtocol.UDP
                        'l' -> listen = true
                        'k' -> keepOpen = true
                        'N' -> halfClose = true
                        'C' -> lineEnding = LineEnding.CRLF
                        'c' -> {
                            // OpenBSD `-c` enables TLS (boolean). Detect & reject traditional/Ncat `-c <shell cmd>`
                            // even when bundled with other short flags (e.g., `nc -cl /bin/sh 9021`).
                            if (idx + 1 < rawTokens.size) {
                                val peek = rawTokens[idx + 1]
                                if (looksLikeShellCommand(peek)) {
                                    throw IllegalArgumentException("Remote shell execution ('-c $peek') is blocked for security and Google Play compliance")
                                }
                            }
                            tlsEnabled = true
                        }
                        'z' -> probe = true
                        'v' -> verbose = true
                        'n' -> Unit // numeric-only DNS hint (accepted for compatibility)
                        'w' -> timeoutSec = parsePositiveDurationSec(nextShortVal("-w"), "-w")
                        'q' -> postEofWaitSec = parseIntValue(nextShortVal("-q"), "-q")
                        'i' -> intervalSec = parsePositiveDurationSec(nextShortVal("-i"), "-i")
                        's' -> sourceAddress = nextShortVal("-s")
                        'p' -> {
                            val p = parsePort(nextShortVal("-p"), "-p")
                            sourcePort = p
                            explicitPortFlag = p
                        }
                        'W' -> maxRecvPackets = parsePositiveInt(nextShortVal("-W"), "-W")
                        'I' -> recvBuf = parsePositiveInt(nextShortVal("-I"), "-I")
                        'O' -> sendBuf = parsePositiveInt(nextShortVal("-O"), "-O")
                        'H' -> {
                            tlsEnabled = true
                            tlsPinnedHash = TlsSupport.normalizeSha256Pin(nextShortVal("-H"))
                        }
                        'T' -> {
                            val kw = nextShortVal("-T").trim().lowercase()
                            when (kw) {
                                "noverify" -> {
                                    tlsEnabled = true
                                    tlsVerify = false
                                }
                                "noname" -> {
                                    tlsEnabled = true
                                    tlsVerifyHostname = false
                                }
                                else -> Unit // IP ToS keyword accepted gracefully
                            }
                        }
                        'X' -> proxyProto = ProxyProtocol.fromCliFlag(nextShortVal("-X"))
                        'x' -> proxyEndpoint = nextShortVal("-x")
                        'P' -> {
                            val creds = nextShortVal("-P")
                            val sep = creds.indexOf(':')
                            if (sep >= 0) {
                                proxyUser = creds.substring(0, sep)
                                proxyPass = creds.substring(sep + 1)
                            } else {
                                proxyUser = creds
                            }
                        }
                        else -> throw IllegalArgumentException("Unsupported flag: -$ch")
                    }
                    cIdx++
                }
                idx++
                continue
            }

            positionals += tok
            idx++
        }

        if (keepOpen && !listen) {
            throw IllegalArgumentException("Option '-k' requires listen mode ('-l')")
        }
        if (tlsEnabled && protocol == TransportProtocol.UDP) {
            throw IllegalArgumentException("TLS ('-c' / '--ssl') cannot be combined with UDP ('-u')")
        }
        if (probe && listen) {
            throw IllegalArgumentException("Zero-I/O probe ('-z') cannot be combined with listen mode ('-l')")
        }

        val proxyConfig = proxyEndpoint?.let {
            ProxyConfig.parse(it, proxyProto, proxyUser, proxyPass)
        }

        return if (listen) {
            // Supports: `nc -l 9021`, `nc -l -p 9021`, `nc -l 127.0.0.1 9021`, `nc -l -s 127.0.0.1 -p 9021`
            val (bindHost, listenPort) = when (positionals.size) {
                0 -> {
                    val p = explicitPortFlag
                        ?: throw IllegalArgumentException("Listen mode ('-l') requires a port (e.g., 'nc -l 9021')")
                    sourceAddress to p
                }
                1 -> {
                    val maybePort = positionals[0].toIntOrNull()
                    if (maybePort != null) {
                        sourceAddress to parsePort(positionals[0], "port")
                    } else {
                        val p = explicitPortFlag
                            ?: throw IllegalArgumentException("Listen mode requires a numeric port, got '${positionals[0]}'")
                        positionals[0] to p
                    }
                }
                2 -> {
                    positionals[0] to parsePort(positionals[1], "port")
                }
                else -> throw IllegalArgumentException("Too many positional arguments for listen mode: $positionals")
            }
            if (!allowPrivilegedListenPort && listenPort in 1..1023) {
                throw IllegalArgumentException("Listen port $listenPort is privileged (< 1024); choose 1024–65535 on Android")
            }
            ParsedNetcatCommand(
                mode = ParsedCommandMode.LISTEN,
                host = bindHost?.let { NetcatAddresses.normalizeHostLiteral(it) },
                port = listenPort,
                protocol = protocol,
                ipFamily = ipFamily,
                keepOpen = keepOpen,
                halfCloseOnEof = halfClose,
                lineEnding = lineEnding,
                timeoutSec = timeoutSec,
                postEofWaitSec = postEofWaitSec,
                intervalSec = intervalSec,
                sourceAddress = bindHost?.let { NetcatAddresses.normalizeHostLiteral(it) },
                sourcePort = 0,
                maxRecvPackets = maxRecvPackets,
                receiveBufferBytes = recvBuf,
                sendBufferBytes = sendBuf,
                tlsEnabled = tlsEnabled,
                tlsVerify = tlsVerify,
                tlsVerifyHostname = tlsVerifyHostname,
                tlsPinnedSha256 = tlsPinnedHash,
                proxyConfig = null,
                verbose = verbose,
                inputFileHint = inputFileHint,
                outputFileHint = outputFileHint
            )
        } else {
            require(positionals.size == 2) {
                if (positionals.size > 2) {
                    "Multi-port scanning or extra arguments are not supported; specify a single <host> <port>"
                } else {
                    "Expected <host> <port> (e.g., 'nc 192.168.1.50 9021')"
                }
            }
            val targetHost = NetcatAddresses.normalizeHostLiteral(positionals[0])
            require(targetHost.isNotBlank()) { "Target host must not be blank" }
            val portRaw = positionals[1]
            if (portRaw.contains('-') || portRaw.contains(',') || portRaw.contains(':')) {
                throw IllegalArgumentException("Port ranges/lists ('$portRaw') are not supported; specify a single port")
            }
            val targetPort = parsePort(portRaw, "port")
            ParsedNetcatCommand(
                mode = if (probe) ParsedCommandMode.PROBE else ParsedCommandMode.CLIENT,
                host = targetHost,
                port = targetPort,
                protocol = protocol,
                ipFamily = ipFamily,
                keepOpen = false,
                halfCloseOnEof = halfClose,
                lineEnding = lineEnding,
                timeoutSec = timeoutSec,
                postEofWaitSec = postEofWaitSec,
                intervalSec = intervalSec,
                sourceAddress = sourceAddress?.let { NetcatAddresses.normalizeHostLiteral(it) },
                sourcePort = sourcePort,
                maxRecvPackets = maxRecvPackets,
                receiveBufferBytes = recvBuf,
                sendBufferBytes = sendBuf,
                tlsEnabled = tlsEnabled,
                tlsVerify = tlsVerify,
                tlsVerifyHostname = tlsVerifyHostname,
                tlsPinnedSha256 = tlsPinnedHash,
                proxyConfig = proxyConfig,
                verbose = verbose,
                inputFileHint = inputFileHint,
                outputFileHint = outputFileHint
            )
        }
    }

    private fun looksLikeShellCommand(token: String): Boolean {
        val t = token.trim().lowercase()
        return t.startsWith("/") ||
            t.contains(' ') ||
            t in setOf("sh", "bash", "ash", "dash", "zsh", "cmd", "cmd.exe", "powershell", "python", "python3")
    }

    private fun parsePort(raw: String, label: String): Int {
        val p = raw.toIntOrNull()
            ?: throw IllegalArgumentException("Invalid numeric $label: '$raw'")
        require(p in 1..65535) { "Port must be between 1 and 65535, got $p" }
        return p
    }

    private fun parsePositiveInt(raw: String, flag: String): Int {
        val v = raw.toIntOrNull()
            ?: throw IllegalArgumentException("Expected integer for $flag, got '$raw'")
        require(v > 0) { "$flag must be > 0, got $v" }
        return v
    }

    private fun parseIntValue(raw: String, flag: String): Int =
        raw.toIntOrNull() ?: throw IllegalArgumentException("Expected integer for $flag, got '$raw'")

    private fun parsePositiveDurationSec(raw: String, flag: String): Int {
        val cleaned = raw.trim().lowercase().removeSuffix("s")
        val v = cleaned.toIntOrNull()
            ?: throw IllegalArgumentException("Expected duration in seconds for $flag, got '$raw'")
        require(v > 0) { "$flag duration must be > 0, got $v" }
        return v
    }

    internal fun tokenize(input: String): List<String> {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        var hasToken = false
        var inSingle = false
        var inDouble = false
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            when {
                inSingle -> {
                    if (ch == '\'') inSingle = false else current.append(ch)
                }
                inDouble -> {
                    if (ch == '\\' && i + 1 < input.length) {
                        i++
                        current.append(input[i])
                    } else if (ch == '"') {
                        inDouble = false
                    } else {
                        current.append(ch)
                    }
                }
                // Trap: Support outside-quote backslash escapes so POSIX single-quote escaping
                // (`'bob'\''s file.bin'`) emitted by NetcatCommandFormatter round-trips cleanly.
                ch == '\\' && i + 1 < input.length -> {
                    hasToken = true
                    i++
                    current.append(input[i])
                }
                ch == '\'' -> {
                    hasToken = true
                    inSingle = true
                }
                ch == '"' -> {
                    hasToken = true
                    inDouble = true
                }
                ch.isWhitespace() -> {
                    if (hasToken) {
                        tokens += current.toString()
                        current.setLength(0)
                        hasToken = false
                    }
                }
                ch == '<' || ch == '>' -> {
                    if (hasToken) {
                        tokens += current.toString()
                        current.setLength(0)
                        hasToken = false
                    }
                    tokens += ch.toString()
                }
                else -> {
                    hasToken = true
                    current.append(ch)
                }
            }
            i++
        }
        require(!inSingle && !inDouble) { "Unterminated quote in command line" }
        if (hasToken) {
            tokens += current.toString()
        }
        return tokens
    }
}
