package org.mewx.nc.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLSocket

enum class SessionMode {
    TCP_CLIENT,
    UDP_CLIENT,
    TCP_SERVER,
    UDP_SERVER
}

enum class EntryDirection {
    TX,
    RX,
    SYSTEM
}

data class TerminalEntry(
    val id: Long,
    val timestampMs: Long,
    val direction: EntryDirection,
    val peer: String,
    val bytes: ByteArray,
    val textOverride: String? = null
) {
    val utf8Text: String
        get() = textOverride ?: bytes.toString(Charsets.UTF_8)

    val hexText: String
        get() = if (textOverride != null) "" else HexCodec.encode(bytes, spaced = true)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TerminalEntry) return false
        return id == other.id &&
            timestampMs == other.timestampMs &&
            direction == other.direction &&
            peer == other.peer &&
            bytes.contentEquals(other.bytes) &&
            textOverride == other.textOverride
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + timestampMs.hashCode()
        result = 31 * result + direction.hashCode()
        result = 31 * result + peer.hashCode()
        result = 31 * result + bytes.contentHashCode()
        result = 31 * result + (textOverride?.hashCode() ?: 0)
        return result
    }
}

enum class SessionState {
    IDLE,
    CONNECTING,
    CONNECTED,
    LISTENING,
    DISCONNECTED,
    ERROR
}

data class SessionSnapshot(
    val state: SessionState = SessionState.IDLE,
    val statusDetail: String = "Idle",
    val boundPort: Int = 0,
    val txBytes: Long = 0L,
    val rxBytes: Long = 0L,
    val entries: List<TerminalEntry> = emptyList(),
    val outputHalfClosed: Boolean = false,
    val lastPeer: String? = null
)

data class TerminalSessionSummary(
    val mode: SessionMode,
    val host: String,
    val port: Int,
    val txBytes: Long,
    val rxBytes: Long,
    val durationMs: Long,
    val succeeded: Boolean,
    val errorMessage: String? = null
)

/**
 * Interactive TCP/UDP Client & Server engine backed by a bounded ring buffer ([maxEntries])
 * so high-frequency streams never stall Compose UI rendering.
 *
 * Supports full Netcat semantics:
 * - `-4`/`-6` IP family selection, `-s`/`-p` source/bind addressing, `SO_REUSEADDR`
 * - `-N` / `Ctrl+D` TCP half-close ([shutdownOutput]) while continuing to read peer responses
 * - `-k` keep-open vs single-shot `-l` server lifecycle
 * - `-w` idle read timeout & `-W` receive packet limit
 * - UDP Wi-Fi LAN binding via [SocketProvider.createDatagramSocket], `SO_BROADCAST`, and
 *   interactive replies to the latest UDP peer in `UDP_SERVER` mode
 * - Canonical `nc -o` hexdump and plain-text session log formatting ([formatExportLog])
 */
class InteractiveSocketSession(
    private val socketProvider: SocketProvider = DefaultSocketProvider,
    private val maxEntries: Int = 5_000,
    private val onSessionEnded: ((TerminalSessionSummary) -> Unit)? = null
) : Closeable {

    private data class ActiveSessionMeta(
        val mode: SessionMode,
        val host: String,
        val port: Int,
        val startedAtMs: Long,
        val sessionTxBytes: AtomicLong = AtomicLong(0L),
        val sessionRxBytes: AtomicLong = AtomicLong(0L),
        @Volatile var connectedOnce: Boolean = false
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val idCounter = AtomicLong(1L)
    // Trap: Monotonic generation token prevents a dying previous coroutine's catch/finally block
    // from clobbering DISCONNECTED -> ERROR or closing a newly reconnected session's socket.
    private val sessionGen = AtomicLong(0L)
    private val activeSessionMeta = AtomicReference<ActiveSessionMeta?>(null)

    private val _snapshot = MutableStateFlow(SessionSnapshot())
    val snapshot: StateFlow<SessionSnapshot> = _snapshot.asStateFlow()

    @Volatile private var activeJob: Job? = null
    @Volatile private var tcpSocket: Socket? = null
    @Volatile private var tcpServer: ServerSocket? = null
    @Volatile private var udpSocket: DatagramSocket? = null
    @Volatile private var activeMode: SessionMode? = null
    @Volatile private var udpRemoteHost: String = ""
    @Volatile private var udpRemotePort: Int = 0
    @Volatile private var udpIpFamily: IpAddressFamily = IpAddressFamily.AUTO
    @Volatile private var lastUdpPeer: InetSocketAddress? = null

    fun connectTcp(
        host: String,
        port: Int,
        timeoutMs: Int = 5_000,
        bindToWifiLan: Boolean = true,
        ipFamily: IpAddressFamily = IpAddressFamily.AUTO,
        sourceAddress: String? = null,
        sourcePort: Int = 0,
        idleTimeoutMs: Int = 0,
        maxRecvPackets: Int = 0,
        tlsConfig: TlsConfig? = null,
        proxyConfig: ProxyConfig? = null,
        socketConfigurator: ((Socket) -> Socket)? = null
    ) {
        disconnect()
        val myGen = sessionGen.incrementAndGet()
        val cleanHost = host.trim()
        activeMode = SessionMode.TCP_CLIENT
        val meta = ActiveSessionMeta(
            mode = SessionMode.TCP_CLIENT,
            host = cleanHost,
            port = port,
            startedAtMs = System.currentTimeMillis()
        )
        activeSessionMeta.set(meta)
        val displayTarget = NetcatAddresses.formatHostPort(cleanHost, port)
        _snapshot.update {
            it.copy(
                state = SessionState.CONNECTING,
                statusDetail = "Connecting to $displayTarget…",
                outputHalfClosed = false,
                lastPeer = displayTarget
            )
        }

        activeJob = scope.launch {
            var localSocket: Socket? = null
            try {
                val baseSocket = if (proxyConfig != null) {
                    ProxyTunnel.connect(
                        socketProvider = socketProvider,
                        proxy = proxyConfig,
                        targetHost = cleanHost,
                        targetPort = port,
                        connectTimeoutMs = timeoutMs,
                        bindToWifiLan = bindToWifiLan,
                        ipFamily = ipFamily,
                        sourceAddress = sourceAddress,
                        sourcePort = sourcePort
                    )
                } else {
                    val resolved = NetcatAddresses.resolve(cleanHost, ipFamily)
                    val s = socketProvider.createSocket(cleanHost, bindToWifiLan)
                    localSocket = s
                    // Expose socket before blocking connect() so disconnect() can interrupt it immediately.
                    if (sessionGen.get() != myGen) {
                        runCatching { s.close() }
                        return@launch
                    }
                    tcpSocket = s
                    if (!sourceAddress.isNullOrBlank() || sourcePort > 0) {
                        runCatching { s.reuseAddress = true }
                        val localAddr = if (!sourceAddress.isNullOrBlank()) {
                            NetcatAddresses.resolve(sourceAddress, ipFamily)
                        } else {
                            null
                        }
                        s.bind(InetSocketAddress(localAddr, sourcePort))
                    }
                    s.tcpNoDelay = true
                    s.connect(InetSocketAddress(resolved, port), timeoutMs)
                    s
                }
                localSocket = baseSocket
                if (sessionGen.get() != myGen) {
                    runCatching { baseSocket.close() }
                    return@launch
                }
                tcpSocket = baseSocket
                baseSocket.tcpNoDelay = true
                var peerTlsInfo: TlsPeerInfo? = null
                val tlsWrapped = if (tlsConfig != null && tlsConfig.enabled) {
                    TlsSupport.wrapClientSocket(
                        rawSocket = baseSocket,
                        host = cleanHost,
                        port = port,
                        config = tlsConfig,
                        handshakeTimeoutMs = timeoutMs,
                        onHandshakeComplete = { peerTlsInfo = it }
                    )
                } else {
                    baseSocket
                }
                val socket = if (socketConfigurator != null) {
                    socketConfigurator(tlsWrapped)
                } else {
                    tlsWrapped
                }
                localSocket = socket
                if (sessionGen.get() != myGen) {
                    runCatching { socket.close() }
                    return@launch
                }
                if (idleTimeoutMs > 0) {
                    socket.soTimeout = idleTimeoutMs
                }
                tcpSocket = socket
                meta.connectedOnce = true
                val tlsBadge = peerTlsInfo?.let { " [${it.protocol}]" }.orEmpty()
                _snapshot.update {
                    it.copy(
                        state = SessionState.CONNECTED,
                        statusDetail = "Connected to $displayTarget$tlsBadge",
                        outputHalfClosed = false,
                        lastPeer = displayTarget
                    )
                }
                if (proxyConfig != null) {
                    appendSystem("Tunneled via ${proxyConfig.protocol.openBsdFlag} proxy ${proxyConfig.formatEndpoint()}")
                }
                appendSystem("Connected to $displayTarget$tlsBadge")
                peerTlsInfo?.let { info ->
                    appendSystem("TLS ${info.protocol} (${info.cipherSuite}) • SHA-256 ${info.sha256Hex.take(16)}…")
                }

                val buf = ByteArray(8192)
                val inp = socket.getInputStream()
                var recvCount = 0
                var reachedRecvLimit = false
                try {
                    while (isActive && sessionGen.get() == myGen) {
                        val n = inp.read(buf)
                        if (n == -1) break
                        if (n > 0) {
                            val copy = buf.copyOf(n)
                            appendData(EntryDirection.RX, displayTarget, copy, meta)
                            recvCount++
                            if (maxRecvPackets > 0 && recvCount >= maxRecvPackets) {
                                reachedRecvLimit = true
                                appendSystem("Reached receive limit ($maxRecvPackets packets)")
                                break
                            }
                        }
                    }
                    if (sessionGen.get() == myGen) {
                        if (!reachedRecvLimit) {
                            appendSystem("Peer closed connection")
                        }
                        _snapshot.update {
                            it.copy(state = SessionState.DISCONNECTED, statusDetail = "Disconnected", outputHalfClosed = false)
                        }
                        emitSessionEndedIfActive(expectedMeta = meta, succeeded = true, errorMessage = null)
                    }
                } catch (_: SocketTimeoutException) {
                    if (sessionGen.get() == myGen) {
                        appendSystem("Idle timeout reached (${idleTimeoutMs} ms)")
                        _snapshot.update {
                            it.copy(state = SessionState.DISCONNECTED, statusDetail = "Idle timeout", outputHalfClosed = false)
                        }
                        emitSessionEndedIfActive(expectedMeta = meta, succeeded = true, errorMessage = null)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                // Trap: Intentional disconnect() closes tcpSocket while inp.read() is blocked,
                // throwing SocketException("Socket closed"). Ignore it when superseded by disconnect/reconnect.
                if (sessionGen.get() == myGen) {
                    val errMsg = t.message ?: t.javaClass.simpleName
                    appendSystem("Error: $errMsg")
                    _snapshot.update { it.copy(state = SessionState.ERROR, statusDetail = errMsg, outputHalfClosed = false) }
                    emitSessionEndedIfActive(
                        expectedMeta = meta,
                        succeeded = meta.connectedOnce,
                        errorMessage = if (meta.connectedOnce) null else errMsg
                    )
                }
            } finally {
                runCatching { localSocket?.close() }
                if (localSocket != null && tcpSocket === localSocket) {
                    tcpSocket = null
                }
            }
        }
    }

    fun startUdpClient(
        host: String,
        port: Int,
        bindToWifiLan: Boolean = true,
        ipFamily: IpAddressFamily = IpAddressFamily.AUTO,
        sourceAddress: String? = null,
        sourcePort: Int = 0,
        idleTimeoutMs: Int = 0,
        broadcast: Boolean = false,
        maxRecvPackets: Int = 0
    ) {
        disconnect()
        val myGen = sessionGen.incrementAndGet()
        activeMode = SessionMode.UDP_CLIENT
        udpRemoteHost = host.trim()
        udpRemotePort = port
        udpIpFamily = ipFamily
        val meta = ActiveSessionMeta(
            mode = SessionMode.UDP_CLIENT,
            host = udpRemoteHost,
            port = udpRemotePort,
            startedAtMs = System.currentTimeMillis(),
            connectedOnce = true
        )
        activeSessionMeta.set(meta)
        val displayTarget = NetcatAddresses.formatHostPort(udpRemoteHost, udpRemotePort)

        activeJob = scope.launch {
            var localSocket: DatagramSocket? = null
            try {
                // Validate host resolution early so `-4`/`-6` mismatches report cleanly
                NetcatAddresses.resolve(udpRemoteHost, ipFamily)
                val ds = if (!sourceAddress.isNullOrBlank() || sourcePort > 0) {
                    val unbound = DatagramSocket(null)
                    try {
                        runCatching { unbound.reuseAddress = true }
                        val localAddr = if (!sourceAddress.isNullOrBlank()) {
                            NetcatAddresses.resolve(sourceAddress, ipFamily)
                        } else {
                            null
                        }
                        unbound.bind(InetSocketAddress(localAddr, sourcePort))
                        unbound
                    } catch (t: Throwable) {
                        runCatching { unbound.close() }
                        throw t
                    }
                } else {
                    socketProvider.createDatagramSocket(udpRemoteHost, bindToWifiLan)
                }
                localSocket = ds
                if (sessionGen.get() != myGen) {
                    runCatching { ds.close() }
                    return@launch
                }
                if (broadcast) {
                    runCatching { ds.broadcast = true }
                }
                if (idleTimeoutMs > 0) {
                    ds.soTimeout = idleTimeoutMs
                }
                udpSocket = ds
                _snapshot.update {
                    it.copy(
                        state = SessionState.CONNECTED,
                        boundPort = ds.localPort,
                        statusDetail = "UDP ready → $displayTarget (local :${ds.localPort})",
                        outputHalfClosed = false,
                        lastPeer = displayTarget
                    )
                }
                appendSystem("UDP socket open on :${ds.localPort} targeting $displayTarget")

                val buf = ByteArray(65_507)
                var recvCount = 0
                try {
                    while (isActive && sessionGen.get() == myGen) {
                        val pkt = DatagramPacket(buf, buf.size)
                        ds.receive(pkt)
                        val data = pkt.data.copyOfRange(pkt.offset, pkt.offset + pkt.length)
                        val peer = NetcatAddresses.formatHostPort(pkt.address.hostAddress ?: "unknown", pkt.port)
                        appendData(EntryDirection.RX, peer, data, meta)
                        recvCount++
                        if (maxRecvPackets > 0 && recvCount >= maxRecvPackets) {
                            appendSystem("Reached receive limit ($maxRecvPackets packets)")
                            break
                        }
                    }
                    if (sessionGen.get() == myGen) {
                        _snapshot.update { it.copy(state = SessionState.DISCONNECTED, statusDetail = "Disconnected") }
                        emitSessionEndedIfActive(expectedMeta = meta, succeeded = true, errorMessage = null)
                    }
                } catch (_: SocketTimeoutException) {
                    if (sessionGen.get() == myGen) {
                        appendSystem("UDP idle timeout reached (${idleTimeoutMs} ms)")
                        _snapshot.update { it.copy(state = SessionState.DISCONNECTED, statusDetail = "Idle timeout") }
                        emitSessionEndedIfActive(expectedMeta = meta, succeeded = true, errorMessage = null)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (sessionGen.get() == myGen && (localSocket == null || !localSocket.isClosed)) {
                    val errMsg = t.message ?: t.javaClass.simpleName
                    appendSystem("UDP error: $errMsg")
                    _snapshot.update { it.copy(state = SessionState.ERROR, statusDetail = errMsg) }
                    emitSessionEndedIfActive(expectedMeta = meta, succeeded = false, errorMessage = errMsg)
                }
            } finally {
                runCatching { localSocket?.close() }
                if (localSocket != null && udpSocket === localSocket) {
                    udpSocket = null
                }
            }
        }
    }

    fun startTcpServer(
        port: Int,
        autoReplyBytes: ByteArray? = null,
        allowEphemeralZero: Boolean = false,
        bindAddress: String? = null,
        ipFamily: IpAddressFamily = IpAddressFamily.AUTO,
        keepOpen: Boolean = true,
        idleTimeoutMs: Int = 0,
        maxRecvPackets: Int = 0,
        tlsServerConfig: TlsServerConfig? = null,
        serverSocketFactory: (() -> ServerSocket)? = null
    ) {
        require(port in 1024..65535 || (allowEphemeralZero && port == 0)) {
            "Listen port must be between 1024 and 65535"
        }
        disconnect()
        val myGen = sessionGen.incrementAndGet()
        activeMode = SessionMode.TCP_SERVER

        activeJob = scope.launch {
            var localServer: ServerSocket? = null
            try {
                val ss = when {
                    serverSocketFactory != null -> serverSocketFactory()
                    tlsServerConfig != null -> TlsSupport.createServerSocket(
                        port = port,
                        bindAddress = bindAddress,
                        ipFamily = ipFamily,
                        reuseAddress = true,
                        serverConfig = tlsServerConfig
                    )
                    else -> {
                        val created = ServerSocket()
                        try {
                            runCatching { created.reuseAddress = true }
                            val resolvedBind = NetcatAddresses.resolveBindAddress(bindAddress, ipFamily)
                            val ep = if (resolvedBind != null) InetSocketAddress(resolvedBind, port) else InetSocketAddress(port)
                            created.bind(ep, 8)
                            created
                        } catch (t: Throwable) {
                            runCatching { created.close() }
                            throw t
                        }
                    }
                }
                localServer = ss
                if (sessionGen.get() != myGen) {
                    runCatching { ss.close() }
                    return@launch
                }
                tcpServer = ss
                val modeTag = if (keepOpen) "-lk" else "-l"
                _snapshot.update {
                    it.copy(
                        state = SessionState.LISTENING,
                        boundPort = ss.localPort,
                        statusDetail = "Listening TCP ($modeTag) :${ss.localPort}",
                        outputHalfClosed = false,
                        lastPeer = null
                    )
                }
                appendSystem("TCP server listening ($modeTag) on :${ss.localPort}")

                while (isActive && sessionGen.get() == myGen) {
                    val client = ss.accept()
                    if (sessionGen.get() != myGen) {
                        runCatching { client.close() }
                        break
                    }
                    tcpSocket = client
                    if (idleTimeoutMs > 0) {
                        client.soTimeout = idleTimeoutMs
                    }
                    val peer = NetcatAddresses.formatHostPort(client.inetAddress?.hostAddress ?: "unknown", client.port)
                    _snapshot.update { it.copy(lastPeer = peer, outputHalfClosed = false) }
                    appendSystem("Peer connected: $peer")
                    val buf = ByteArray(8192)
                    var recvCount = 0
                    try {
                        client.use { s ->
                            val inp = s.getInputStream()
                            val out = s.getOutputStream()
                            while (isActive && sessionGen.get() == myGen) {
                                val n = try {
                                    inp.read(buf)
                                } catch (_: SocketTimeoutException) {
                                    appendSystem("Peer idle timeout ($peer)")
                                    break
                                } catch (_: java.io.IOException) {
                                    // Peer reset or closed; isolate inside this client session so -lk keeps listening.
                                    break
                                }
                                if (n == -1) break
                                if (n > 0) {
                                    val copy = buf.copyOf(n)
                                    appendData(EntryDirection.RX, peer, copy)
                                    if (autoReplyBytes != null && autoReplyBytes.isNotEmpty()) {
                                        // Trap: Isolate auto-reply write failures so a client closing early
                                        // does not abort a keep-open (-lk) TCP server.
                                        val sentReply = runCatching {
                                            out.write(autoReplyBytes)
                                            out.flush()
                                        }.isSuccess
                                        if (sentReply) {
                                            appendData(EntryDirection.TX, peer, autoReplyBytes)
                                        } else {
                                            break
                                        }
                                    }
                                    recvCount++
                                    if (maxRecvPackets > 0 && recvCount >= maxRecvPackets) {
                                        appendSystem("Reached receive limit ($maxRecvPackets packets)")
                                        break
                                    }
                                }
                            }
                        }
                    } finally {
                        if (tcpSocket === client) tcpSocket = null
                        if (sessionGen.get() == myGen) {
                            _snapshot.update { it.copy(outputHalfClosed = false) }
                            appendSystem("Peer disconnected: $peer")
                        }
                    }
                    if (!keepOpen) {
                        if (sessionGen.get() == myGen) {
                            _snapshot.update { it.copy(state = SessionState.DISCONNECTED, statusDetail = "Completed single-shot (-l)") }
                        }
                        break
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (sessionGen.get() == myGen && (localServer == null || !localServer.isClosed)) {
                    val msg = t.message ?: t.javaClass.simpleName
                    appendSystem("Server error: $msg")
                    _snapshot.update { it.copy(state = SessionState.ERROR, statusDetail = msg) }
                }
            } finally {
                runCatching { localServer?.close() }
                if (localServer != null && tcpServer === localServer) {
                    tcpServer = null
                }
            }
        }
    }

    fun startUdpServer(
        port: Int,
        autoReplyBytes: ByteArray? = null,
        allowEphemeralZero: Boolean = false,
        bindAddress: String? = null,
        ipFamily: IpAddressFamily = IpAddressFamily.AUTO,
        keepOpen: Boolean = true,
        idleTimeoutMs: Int = 0,
        broadcast: Boolean = false,
        maxRecvPackets: Int = 0
    ) {
        require(port in 1024..65535 || (allowEphemeralZero && port == 0)) {
            "Listen port must be between 1024 and 65535"
        }
        disconnect()
        val myGen = sessionGen.incrementAndGet()
        activeMode = SessionMode.UDP_SERVER
        lastUdpPeer = null

        activeJob = scope.launch {
            var localSocket: DatagramSocket? = null
            try {
                val ds = DatagramSocket(null)
                try {
                    runCatching { ds.reuseAddress = true }
                    val resolvedBind = NetcatAddresses.resolveBindAddress(bindAddress, ipFamily)
                    val ep = if (resolvedBind != null) InetSocketAddress(resolvedBind, port) else InetSocketAddress(port)
                    ds.bind(ep)
                } catch (t: Throwable) {
                    runCatching { ds.close() }
                    throw t
                }
                localSocket = ds
                if (sessionGen.get() != myGen) {
                    runCatching { ds.close() }
                    return@launch
                }
                if (broadcast) {
                    runCatching { ds.broadcast = true }
                }
                if (idleTimeoutMs > 0) {
                    ds.soTimeout = idleTimeoutMs
                }
                udpSocket = ds
                val modeTag = if (keepOpen) "-luk" else "-lu"
                _snapshot.update {
                    it.copy(
                        state = SessionState.LISTENING,
                        boundPort = ds.localPort,
                        statusDetail = "Listening UDP ($modeTag) :${ds.localPort}",
                        lastPeer = null
                    )
                }
                appendSystem("UDP server listening ($modeTag) on :${ds.localPort}")

                val buf = ByteArray(65_507)
                var recvCount = 0
                try {
                    while (isActive && sessionGen.get() == myGen) {
                        val pkt = DatagramPacket(buf, buf.size)
                        ds.receive(pkt)
                        val data = pkt.data.copyOfRange(pkt.offset, pkt.offset + pkt.length)
                        lastUdpPeer = InetSocketAddress(pkt.address, pkt.port)
                        val peer = NetcatAddresses.formatHostPort(pkt.address.hostAddress ?: "unknown", pkt.port)
                        _snapshot.update { it.copy(lastPeer = peer) }
                        appendData(EntryDirection.RX, peer, data)
                        if (autoReplyBytes != null && autoReplyBytes.isNotEmpty()) {
                            val replyPkt = DatagramPacket(autoReplyBytes, autoReplyBytes.size, pkt.address, pkt.port)
                            ds.send(replyPkt)
                            appendData(EntryDirection.TX, peer, autoReplyBytes)
                        }
                        recvCount++
                        if ((!keepOpen) || (maxRecvPackets > 0 && recvCount >= maxRecvPackets)) {
                            if (sessionGen.get() == myGen) {
                                _snapshot.update { it.copy(state = SessionState.DISCONNECTED, statusDetail = "UDP listener completed") }
                            }
                            break
                        }
                    }
                } catch (_: SocketTimeoutException) {
                    if (sessionGen.get() == myGen) {
                        appendSystem("UDP server idle timeout (${idleTimeoutMs} ms)")
                        _snapshot.update { it.copy(state = SessionState.DISCONNECTED, statusDetail = "Idle timeout") }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (sessionGen.get() == myGen && (localSocket == null || !localSocket.isClosed)) {
                    val msg = t.message ?: t.javaClass.simpleName
                    appendSystem("UDP server error: $msg")
                    _snapshot.update { it.copy(state = SessionState.ERROR, statusDetail = msg) }
                }
            } finally {
                runCatching { localSocket?.close() }
                if (localSocket != null && udpSocket === localSocket) {
                    udpSocket = null
                }
            }
        }
    }

    /**
     * Sends a TCP FIN half-close (`shutdown(SHUT_WR)` / `nc -N` / `Ctrl+D`) on the active TCP
     * socket while keeping the RX reader open to capture the peer's final reply.
     */
    suspend fun shutdownOutput(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val mode = activeMode
            require(mode == SessionMode.TCP_CLIENT || mode == SessionMode.TCP_SERVER) {
                "TCP half-close (EOF) is only supported on active TCP connections"
            }
            val sock = tcpSocket ?: error("No active TCP connection")
            if (sock is SSLSocket) {
                error("TLS sockets do not support TCP half-close; close the session to send TLS close_notify")
            }
            if (!sock.isOutputShutdown) {
                sock.shutdownOutput()
            }
            _snapshot.update { it.copy(outputHalfClosed = true) }
            appendSystem("Sent TCP EOF (half-closed output)")
        }
    }

    suspend fun sendText(text: String, lineEnding: LineEnding = LineEnding.LF): Result<Int> {
        val bytes = text.toByteArray(Charsets.UTF_8) + lineEnding.bytes
        return sendRaw(bytes)
    }

    suspend fun sendHex(hexInput: String): Result<Int> = runCatching {
        val bytes = HexCodec.decode(hexInput)
        sendRaw(bytes).getOrThrow()
    }

    suspend fun sendRaw(bytes: ByteArray): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            when (activeMode) {
                SessionMode.TCP_CLIENT, SessionMode.TCP_SERVER -> {
                    val sock = tcpSocket ?: error("No active TCP connection")
                    if (sock.isOutputShutdown) error("TCP output is already half-closed (EOF sent)")
                    val out = sock.getOutputStream()
                    out.write(bytes)
                    out.flush()
                    val peer = NetcatAddresses.formatHostPort(sock.inetAddress?.hostAddress ?: "peer", sock.port)
                    appendData(EntryDirection.TX, peer, bytes)
                    bytes.size
                }
                SessionMode.UDP_CLIENT -> {
                    val ds = udpSocket ?: error("UDP socket not open")
                    val addr = NetcatAddresses.resolve(udpRemoteHost, udpIpFamily)
                    val pkt = DatagramPacket(bytes, bytes.size, addr, udpRemotePort)
                    ds.send(pkt)
                    appendData(EntryDirection.TX, NetcatAddresses.formatHostPort(udpRemoteHost, udpRemotePort), bytes)
                    bytes.size
                }
                SessionMode.UDP_SERVER -> {
                    val ds = udpSocket ?: error("UDP server socket not open")
                    val peerAddr = lastUdpPeer ?: error("No UDP peer has sent a packet yet")
                    val pkt = DatagramPacket(bytes, bytes.size, peerAddr.address, peerAddr.port)
                    ds.send(pkt)
                    val peer = NetcatAddresses.formatHostPort(peerAddr.address.hostAddress ?: "unknown", peerAddr.port)
                    appendData(EntryDirection.TX, peer, bytes)
                    bytes.size
                }
                else -> error("Session is not in a sendable mode")
            }
        }
    }

    /**
     * Formats the current session transcript either as timestamped UTF-8 lines or canonical
     * `nc -o` offset/hex/ASCII hexdump.
     */
    fun formatExportLog(asHexDump: Boolean = false): String {
        val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        val entries = _snapshot.value.entries
        if (!asHexDump) {
            return entries.joinToString("\n") { e ->
                val ts = fmt.format(Date(e.timestampMs))
                "[$ts] [${e.direction}] ${e.peer}: ${e.utf8Text.replace("\r", "\\r").replace("\n", "\\n")}"
            }
        }
        return entries.joinToString("\n") { e ->
            val ts = fmt.format(Date(e.timestampMs))
            if (e.direction == EntryDirection.SYSTEM || e.bytes.isEmpty()) {
                "# [$ts] [${e.direction}] ${e.peer}: ${e.utf8Text}"
            } else {
                val dirSym = if (e.direction == EntryDirection.TX) ">" else "<"
                val header = "$dirSym [$ts] ${e.peer} (${e.bytes.size} bytes)"
                "$header\n${HexCodec.formatCanonicalHexDump(e.bytes)}"
            }
        }
    }

    fun clearLog() {
        _snapshot.update { it.copy(entries = emptyList(), txBytes = 0L, rxBytes = 0L) }
    }

    fun disconnect() {
        sessionGen.incrementAndGet()
        emitSessionEndedIfActive(expectedMeta = null, succeeded = true, errorMessage = null)
        runCatching { tcpSocket?.close() }
        runCatching { tcpServer?.close() }
        runCatching { udpSocket?.close() }
        tcpSocket = null
        tcpServer = null
        udpSocket = null
        lastUdpPeer = null
        activeJob?.cancel()
        activeJob = null
        activeMode = null
        _snapshot.update {
            if (it.state == SessionState.IDLE) it
            else it.copy(state = SessionState.DISCONNECTED, statusDetail = "Disconnected", outputHalfClosed = false)
        }
    }

    private fun emitSessionEndedIfActive(
        expectedMeta: ActiveSessionMeta?,
        succeeded: Boolean,
        errorMessage: String?
    ) {
        val meta = if (expectedMeta != null) {
            if (!activeSessionMeta.compareAndSet(expectedMeta, null)) return
            expectedMeta
        } else {
            activeSessionMeta.getAndSet(null) ?: return
        }
        val txDelta = meta.sessionTxBytes.get()
        val rxDelta = meta.sessionRxBytes.get()
        val duration = (System.currentTimeMillis() - meta.startedAtMs).coerceAtLeast(1L)
        runCatching {
            onSessionEnded?.invoke(
                TerminalSessionSummary(
                    mode = meta.mode,
                    host = meta.host,
                    port = meta.port,
                    txBytes = txDelta,
                    rxBytes = rxDelta,
                    durationMs = duration,
                    succeeded = succeeded && meta.connectedOnce,
                    errorMessage = errorMessage
                )
            )
        }
    }

    override fun close() {
        disconnect()
        scope.cancel()
    }

    private fun appendSystem(message: String) {
        val entry = TerminalEntry(
            id = idCounter.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            direction = EntryDirection.SYSTEM,
            peer = "local",
            bytes = ByteArray(0),
            textOverride = message
        )
        pushEntry(entry, 0L, 0L)
    }

    private fun appendData(
        direction: EntryDirection,
        peer: String,
        bytes: ByteArray,
        targetMeta: ActiveSessionMeta? = activeSessionMeta.get()
    ) {
        val entry = TerminalEntry(
            id = idCounter.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            direction = direction,
            peer = peer,
            bytes = bytes
        )
        val txDelta = if (direction == EntryDirection.TX) bytes.size.toLong() else 0L
        val rxDelta = if (direction == EntryDirection.RX) bytes.size.toLong() else 0L
        // Track per-session byte counters independently of UI snapshot so clearLog() never zeroes summary deltas.
        if (txDelta > 0L) targetMeta?.sessionTxBytes?.addAndGet(txDelta)
        if (rxDelta > 0L) targetMeta?.sessionRxBytes?.addAndGet(rxDelta)
        pushEntry(entry, txDelta, rxDelta)
    }

    private fun pushEntry(entry: TerminalEntry, txDelta: Long, rxDelta: Long) {
        _snapshot.update { current ->
            val nextEntries = if (current.entries.size >= maxEntries) {
                current.entries.drop(current.entries.size - maxEntries + 1) + entry
            } else {
                current.entries + entry
            }
            current.copy(
                txBytes = current.txBytes + txDelta,
                rxBytes = current.rxBytes + rxDelta,
                entries = nextEntries
            )
        }
    }
}
