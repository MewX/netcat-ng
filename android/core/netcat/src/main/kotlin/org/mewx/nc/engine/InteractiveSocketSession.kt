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
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong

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
    val entries: List<TerminalEntry> = emptyList()
)

/**
 * Interactive TCP/UDP Client & Server engine backed by a bounded ring buffer ([maxEntries])
 * so high-frequency streams never stall Compose UI rendering.
 */
class InteractiveSocketSession(
    private val socketProvider: SocketProvider = DefaultSocketProvider,
    private val maxEntries: Int = 5_000
) : Closeable {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val idCounter = AtomicLong(1L)

    private val _snapshot = MutableStateFlow(SessionSnapshot())
    val snapshot: StateFlow<SessionSnapshot> = _snapshot.asStateFlow()

    @Volatile private var activeJob: Job? = null
    @Volatile private var tcpSocket: Socket? = null
    @Volatile private var tcpServer: ServerSocket? = null
    @Volatile private var udpSocket: DatagramSocket? = null
    @Volatile private var activeMode: SessionMode? = null
    @Volatile private var udpRemoteHost: String = ""
    @Volatile private var udpRemotePort: Int = 0

    fun connectTcp(
        host: String,
        port: Int,
        timeoutMs: Int = 5_000,
        bindToWifiLan: Boolean = true
    ) {
        disconnect()
        activeMode = SessionMode.TCP_CLIENT
        _snapshot.update { it.copy(state = SessionState.CONNECTING, statusDetail = "Connecting to $host:$port…") }

        activeJob = scope.launch {
            try {
                val socket = socketProvider.createSocket(host, bindToWifiLan)
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(host.trim(), port), timeoutMs)
                tcpSocket = socket
                _snapshot.update { it.copy(state = SessionState.CONNECTED, statusDetail = "Connected to $host:$port") }
                appendSystem("Connected to $host:$port")

                val buf = ByteArray(8192)
                val inp = socket.getInputStream()
                while (isActive) {
                    val n = inp.read(buf)
                    if (n == -1) break
                    if (n > 0) {
                        val copy = buf.copyOf(n)
                        appendData(EntryDirection.RX, "$host:$port", copy)
                    }
                }
                appendSystem("Peer closed connection")
                _snapshot.update { it.copy(state = SessionState.DISCONNECTED, statusDetail = "Disconnected") }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                appendSystem("Error: ${t.message ?: t.javaClass.simpleName}")
                _snapshot.update { it.copy(state = SessionState.ERROR, statusDetail = t.message ?: "Connection error") }
            } finally {
                runCatching { tcpSocket?.close() }
                tcpSocket = null
            }
        }
    }

    fun startUdpClient(host: String, port: Int) {
        disconnect()
        activeMode = SessionMode.UDP_CLIENT
        udpRemoteHost = host.trim()
        udpRemotePort = port

        activeJob = scope.launch {
            try {
                val ds = DatagramSocket()
                udpSocket = ds
                _snapshot.update {
                    it.copy(
                        state = SessionState.CONNECTED,
                        boundPort = ds.localPort,
                        statusDetail = "UDP ready → $udpRemoteHost:$udpRemotePort (local :${ds.localPort})"
                    )
                }
                appendSystem("UDP socket open on :${ds.localPort} targeting $udpRemoteHost:$udpRemotePort")

                val buf = ByteArray(65_507)
                while (isActive) {
                    val pkt = DatagramPacket(buf, buf.size)
                    ds.receive(pkt)
                    val data = pkt.data.copyOfRange(pkt.offset, pkt.offset + pkt.length)
                    val peer = "${pkt.address.hostAddress}:${pkt.port}"
                    appendData(EntryDirection.RX, peer, data)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (udpSocket != null && !udpSocket!!.isClosed) {
                    appendSystem("UDP error: ${t.message}")
                    _snapshot.update { it.copy(state = SessionState.ERROR, statusDetail = t.message ?: "UDP error") }
                }
            } finally {
                runCatching { udpSocket?.close() }
                udpSocket = null
            }
        }
    }

    fun startTcpServer(
        port: Int,
        autoReplyBytes: ByteArray? = null,
        allowEphemeralZero: Boolean = false
    ) {
        require(port in 1024..65535 || (allowEphemeralZero && port == 0)) {
            "Listen port must be between 1024 and 65535"
        }
        disconnect()
        activeMode = SessionMode.TCP_SERVER

        activeJob = scope.launch {
            try {
                val ss = ServerSocket(port)
                tcpServer = ss
                _snapshot.update {
                    it.copy(
                        state = SessionState.LISTENING,
                        boundPort = ss.localPort,
                        statusDetail = "Listening TCP :${ss.localPort}"
                    )
                }
                appendSystem("TCP server listening on :${ss.localPort}")

                while (isActive) {
                    val client = ss.accept()
                    tcpSocket = client
                    val peer = "${client.inetAddress.hostAddress}:${client.port}"
                    appendSystem("Peer connected: $peer")
                    val buf = ByteArray(8192)
                    try {
                        client.use { s ->
                            val inp = s.getInputStream()
                            val out = s.getOutputStream()
                            while (isActive) {
                                val n = inp.read(buf)
                                if (n == -1) break
                                if (n > 0) {
                                    val copy = buf.copyOf(n)
                                    appendData(EntryDirection.RX, peer, copy)
                                    if (autoReplyBytes != null && autoReplyBytes.isNotEmpty()) {
                                        out.write(autoReplyBytes)
                                        out.flush()
                                        appendData(EntryDirection.TX, peer, autoReplyBytes)
                                    }
                                }
                            }
                        }
                    } finally {
                        if (tcpSocket === client) tcpSocket = null
                        appendSystem("Peer disconnected: $peer")
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (tcpServer != null && !tcpServer!!.isClosed) {
                    appendSystem("Server error: ${t.message}")
                    _snapshot.update { it.copy(state = SessionState.ERROR, statusDetail = t.message ?: "Server error") }
                }
            } finally {
                runCatching { tcpServer?.close() }
                tcpServer = null
            }
        }
    }

    fun startUdpServer(
        port: Int,
        autoReplyBytes: ByteArray? = null,
        allowEphemeralZero: Boolean = false
    ) {
        require(port in 1024..65535 || (allowEphemeralZero && port == 0)) {
            "Listen port must be between 1024 and 65535"
        }
        disconnect()
        activeMode = SessionMode.UDP_SERVER

        activeJob = scope.launch {
            try {
                val ds = DatagramSocket(port)
                udpSocket = ds
                _snapshot.update {
                    it.copy(
                        state = SessionState.LISTENING,
                        boundPort = ds.localPort,
                        statusDetail = "Listening UDP :${ds.localPort}"
                    )
                }
                appendSystem("UDP server listening on :${ds.localPort}")

                val buf = ByteArray(65_507)
                while (isActive) {
                    val pkt = DatagramPacket(buf, buf.size)
                    ds.receive(pkt)
                    val data = pkt.data.copyOfRange(pkt.offset, pkt.offset + pkt.length)
                    val peer = "${pkt.address.hostAddress}:${pkt.port}"
                    appendData(EntryDirection.RX, peer, data)
                    if (autoReplyBytes != null && autoReplyBytes.isNotEmpty()) {
                        val replyPkt = DatagramPacket(autoReplyBytes, autoReplyBytes.size, pkt.address, pkt.port)
                        ds.send(replyPkt)
                        appendData(EntryDirection.TX, peer, autoReplyBytes)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (udpSocket != null && !udpSocket!!.isClosed) {
                    appendSystem("UDP server error: ${t.message}")
                    _snapshot.update { it.copy(state = SessionState.ERROR, statusDetail = t.message ?: "UDP server error") }
                }
            } finally {
                runCatching { udpSocket?.close() }
                udpSocket = null
            }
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
                    val out = sock.getOutputStream()
                    out.write(bytes)
                    out.flush()
                    val peer = "${sock.inetAddress?.hostAddress ?: "peer"}:${sock.port}"
                    appendData(EntryDirection.TX, peer, bytes)
                    bytes.size
                }
                SessionMode.UDP_CLIENT -> {
                    val ds = udpSocket ?: error("UDP socket not open")
                    val addr = InetAddress.getByName(udpRemoteHost)
                    val pkt = DatagramPacket(bytes, bytes.size, addr, udpRemotePort)
                    ds.send(pkt)
                    appendData(EntryDirection.TX, "$udpRemoteHost:$udpRemotePort", bytes)
                    bytes.size
                }
                else -> error("Session is not in a sendable mode")
            }
        }
    }

    fun clearLog() {
        _snapshot.update { it.copy(entries = emptyList(), txBytes = 0L, rxBytes = 0L) }
    }

    fun disconnect() {
        runCatching { tcpSocket?.close() }
        runCatching { tcpServer?.close() }
        runCatching { udpSocket?.close() }
        tcpSocket = null
        tcpServer = null
        udpSocket = null
        activeJob?.cancel()
        activeJob = null
        activeMode = null
        _snapshot.update {
            if (it.state == SessionState.IDLE) it
            else it.copy(state = SessionState.DISCONNECTED, statusDetail = "Disconnected")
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

    private fun appendData(direction: EntryDirection, peer: String, bytes: ByteArray) {
        val entry = TerminalEntry(
            id = idCounter.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            direction = direction,
            peer = peer,
            bytes = bytes
        )
        val txDelta = if (direction == EntryDirection.TX) bytes.size.toLong() else 0L
        val rxDelta = if (direction == EntryDirection.RX) bytes.size.toLong() else 0L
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
