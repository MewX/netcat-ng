package org.mewx.nc.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicReference

data class TcpReceiveConfig(
    val port: Int,
    val allowPrivilegedPort: Boolean = false,
    val allowEphemeralZero: Boolean = false,
    val bufferSizeBytes: Int = NetcatEngineInfo.DEFAULT_BUFFER_SIZE_BYTES,
    val bindAddress: String? = null,
    val ipFamily: IpAddressFamily = IpAddressFamily.AUTO,
    val reuseAddress: Boolean = true,
    val acceptTimeoutMs: Int = 0,
    val readIdleTimeoutMs: Int = 0,
    val autoReplyBytes: ByteArray? = null,
    val tlsServerConfig: TlsServerConfig? = null
) {
    init {
        val valid = when {
            allowEphemeralZero && port == 0 -> true
            allowPrivilegedPort -> port in 1..65535
            else -> port in 1024..65535
        }
        require(valid) {
            if (!allowPrivilegedPort && port in 1..1023) {
                "Port $port is privileged (< 1024) and requires root on Android. Choose a port between 1024 and 65535."
            } else {
                "Invalid listen port: $port"
            }
        }
        require(bufferSizeBytes in 4096..(4 * 1024 * 1024)) { "bufferSizeBytes out of safe range" }
        require(acceptTimeoutMs >= 0) { "acceptTimeoutMs must be >= 0" }
        require(readIdleTimeoutMs >= 0) { "readIdleTimeoutMs must be >= 0" }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TcpReceiveConfig) return false
        return port == other.port &&
            allowPrivilegedPort == other.allowPrivilegedPort &&
            allowEphemeralZero == other.allowEphemeralZero &&
            bufferSizeBytes == other.bufferSizeBytes &&
            bindAddress == other.bindAddress &&
            ipFamily == other.ipFamily &&
            reuseAddress == other.reuseAddress &&
            acceptTimeoutMs == other.acceptTimeoutMs &&
            readIdleTimeoutMs == other.readIdleTimeoutMs &&
            ((autoReplyBytes == null && other.autoReplyBytes == null) ||
                (autoReplyBytes != null && other.autoReplyBytes != null && autoReplyBytes.contentEquals(other.autoReplyBytes))) &&
            tlsServerConfig == other.tlsServerConfig
    }

    override fun hashCode(): Int {
        var result = port
        result = 31 * result + allowPrivilegedPort.hashCode()
        result = 31 * result + allowEphemeralZero.hashCode()
        result = 31 * result + bufferSizeBytes
        result = 31 * result + (bindAddress?.hashCode() ?: 0)
        result = 31 * result + ipFamily.hashCode()
        result = 31 * result + reuseAddress.hashCode()
        result = 31 * result + acceptTimeoutMs
        result = 31 * result + readIdleTimeoutMs
        result = 31 * result + (autoReplyBytes?.contentHashCode() ?: 0)
        result = 31 * result + (tlsServerConfig?.hashCode() ?: 0)
        return result
    }
}

sealed interface ReceiveEvent {
    data class Listening(val boundPort: Int) : ReceiveEvent
    data class PeerConnected(val remoteAddress: String, val remotePort: Int) : ReceiveEvent
    data class Receiving(val bytesReceived: Long, val bytesPerSec: Long) : ReceiveEvent
    data class Completed(
        val remoteAddress: String,
        val bytesReceived: Long,
        val durationMs: Long,
        val sha256Hex: String,
        val connectionIndex: Int = 1
    ) : ReceiveEvent
    data class Failed(val message: String, val cause: Throwable? = null) : ReceiveEvent
}

/**
 * Implements `nc -l [-k] [-4|-6] [-s addr] [-w timeout] <port> > output`:
 * - Dual-stack wildcard bind by default (accepts both IPv4 and IPv6 clients).
 * - Supports explicit `-s` bind address, `-4`/`-6` family, `SO_REUSEADDR`, `-w` accept/read idle timeouts,
 *   optional reply bytes after EOF, and `-k` sequential multi-file reception ([receiveMultipleFiles]).
 */
class TcpFileReceiver {
    fun receiveSingleFile(
        config: TcpReceiveConfig,
        openOutputStream: () -> OutputStream
    ): Flow<ReceiveEvent> = receiveInternal(
        config = config,
        keepOpen = false,
        maxConnections = 1,
        openOutputStreamForConnection = { _, _ -> openOutputStream() }
    )

    /**
     * Implements `nc -l -k`: stays listening across multiple sequential peer connections until
     * cancelled or [maxConnections] (if > 0) have completed.
     */
    fun receiveMultipleFiles(
        config: TcpReceiveConfig,
        maxConnections: Int = 0,
        openOutputStreamForConnection: (connectionIndex: Int, remoteAddress: String) -> OutputStream
    ): Flow<ReceiveEvent> = receiveInternal(
        config = config,
        keepOpen = true,
        maxConnections = maxConnections,
        openOutputStreamForConnection = openOutputStreamForConnection
    )

    private fun receiveInternal(
        config: TcpReceiveConfig,
        keepOpen: Boolean,
        maxConnections: Int,
        openOutputStreamForConnection: (connectionIndex: Int, remoteAddress: String) -> OutputStream
    ): Flow<ReceiveEvent> = channelFlow {
        val server = try {
            openServerSocket(config)
        } catch (t: Throwable) {
            send(ReceiveEvent.Failed(t.message ?: "Unable to bind port ${config.port}", t))
            close()
            return@channelFlow
        }

        // Trap: Closing only ServerSocket in awaitClose leaves an already-connected client blocked
        // forever inside inp.read(buf) when readIdleTimeoutMs == 0. Track and close both sockets.
        val activeClientRef = AtomicReference<Socket?>(null)

        val job = launch(Dispatchers.IO) {
            try {
                send(ReceiveEvent.Listening(server.localPort))
                var connectionIndex = 0
                var completedConnections = 0
                while (isActive) {
                    val client = try {
                        server.accept()
                    } catch (te: SocketTimeoutException) {
                        send(ReceiveEvent.Failed("Timed out waiting for incoming connection after ${config.acceptTimeoutMs} ms", te))
                        break
                    }
                    connectionIndex++
                    try {
                        handleClientSocket(
                            socket = client,
                            activeClientRef = activeClientRef,
                            config = config,
                            connectionIndex = connectionIndex,
                            openOutputStream = openOutputStreamForConnection,
                            emitReliable = { send(it) },
                            emitProgress = { trySend(it) }
                        )
                        completedConnections++
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        currentCoroutineContext().ensureActive()
                        send(ReceiveEvent.Failed(t.message ?: "Receive failed", t))
                        if (!keepOpen) break
                    }

                    if (!keepOpen || (maxConnections > 0 && completedConnections >= maxConnections)) {
                        break
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (!server.isClosed) {
                    send(ReceiveEvent.Failed(t.message ?: "Receive failed", t))
                }
            } finally {
                runCatching { activeClientRef.getAndSet(null)?.close() }
                runCatching { server.close() }
                close()
            }
        }

        awaitClose {
            runCatching { activeClientRef.getAndSet(null)?.close() }
            runCatching { server.close() }
            job.cancel()
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun handleClientSocket(
        socket: Socket,
        activeClientRef: AtomicReference<Socket?>,
        config: TcpReceiveConfig,
        connectionIndex: Int,
        openOutputStream: (connectionIndex: Int, remoteAddress: String) -> OutputStream,
        emitReliable: suspend (ReceiveEvent) -> Unit,
        emitProgress: (ReceiveEvent) -> Unit
    ) {
        activeClientRef.set(socket)
        try {
            socket.use { active ->
                if (config.readIdleTimeoutMs > 0) {
                    active.soTimeout = config.readIdleTimeoutMs
                }
                val remoteHost = active.inetAddress?.hostAddress ?: "unknown"
                emitReliable(ReceiveEvent.PeerConnected(remoteHost, active.port))

                val startNs = System.nanoTime()
                var lastEmitNs = startNs
                var bytesSinceEmit = 0L
                var totalReceived = 0L
                val digest = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(config.bufferSizeBytes)

                openOutputStream(connectionIndex, remoteHost).use { out ->
                    val inp = active.getInputStream()
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = inp.read(buf)
                        if (n == -1) break
                        if (n == 0) continue
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        totalReceived += n
                        bytesSinceEmit += n

                        val nowNs = System.nanoTime()
                        val deltaNs = nowNs - lastEmitNs
                        if (deltaNs >= 100_000_000L) {
                            val bps = (bytesSinceEmit * 1_000_000_000L) / deltaNs.coerceAtLeast(1L)
                            emitProgress(ReceiveEvent.Receiving(totalReceived, bps))
                            lastEmitNs = nowNs
                            bytesSinceEmit = 0L
                        }
                    }
                    out.flush()
                }

                val reply = config.autoReplyBytes
                if (reply != null && reply.isNotEmpty()) {
                    runCatching {
                        val out = active.getOutputStream()
                        out.write(reply)
                        out.flush()
                    }
                }

                val durationMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                val shaHex = HexCodec.encode(digest.digest(), spaced = false)
                // Always deliver terminal Completed via suspending send() so collector backpressure cannot drop it.
                emitReliable(ReceiveEvent.Completed(remoteHost, totalReceived, durationMs, shaHex, connectionIndex))
            }
        } finally {
            activeClientRef.compareAndSet(socket, null)
        }
    }

    internal fun openServerSocket(config: TcpReceiveConfig): ServerSocket {
        val tls = config.tlsServerConfig
        if (tls != null) {
            return TlsSupport.createServerSocket(
                port = config.port,
                bindAddress = config.bindAddress,
                ipFamily = config.ipFamily,
                reuseAddress = config.reuseAddress,
                acceptTimeoutMs = config.acceptTimeoutMs,
                serverConfig = tls
            )
        }
        val bindAddr = NetcatAddresses.resolveBindAddress(config.bindAddress, config.ipFamily)
        val ss = ServerSocket()
        try {
            runCatching { ss.reuseAddress = config.reuseAddress }
            val endpoint = if (bindAddr != null) InetSocketAddress(bindAddr, config.port) else InetSocketAddress(config.port)
            ss.bind(endpoint, 8)
            if (config.acceptTimeoutMs > 0) {
                ss.soTimeout = config.acceptTimeoutMs
            }
            return ss
        } catch (t: Throwable) {
            runCatching { ss.close() }
            throw t
        }
    }
}
