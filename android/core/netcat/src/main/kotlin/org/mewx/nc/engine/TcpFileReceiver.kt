package org.mewx.nc.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest

data class TcpReceiveConfig(
    val port: Int,
    val allowPrivilegedPort: Boolean = false,
    val allowEphemeralZero: Boolean = false,
    val bufferSizeBytes: Int = NetcatEngineInfo.DEFAULT_BUFFER_SIZE_BYTES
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
        val sha256Hex: String
    ) : ReceiveEvent
    data class Failed(val message: String, val cause: Throwable? = null) : ReceiveEvent
}

/**
 * Implements `nc -l -p <port> > output`: accepts a single incoming TCP connection and streams all
 * received bytes directly into [openOutputStream] while computing a live SHA-256 digest.
 */
class TcpFileReceiver {
    fun receiveSingleFile(
        config: TcpReceiveConfig,
        openOutputStream: () -> OutputStream
    ): Flow<ReceiveEvent> = channelFlow {
        val server = try {
            ServerSocket(config.port, 1, InetAddress.getByName("0.0.0.0"))
        } catch (t: Throwable) {
            trySend(ReceiveEvent.Failed(t.message ?: "Unable to bind port ${config.port}", t))
            close()
            return@channelFlow
        }

        val job = launch(Dispatchers.IO) {
            try {
                trySend(ReceiveEvent.Listening(server.localPort))
                val client = server.accept()
                client.use { socket ->
                    val remoteHost = socket.inetAddress?.hostAddress ?: "unknown"
                    trySend(ReceiveEvent.PeerConnected(remoteHost, socket.port))

                    val startNs = System.nanoTime()
                    var lastEmitNs = startNs
                    var bytesSinceEmit = 0L
                    var totalReceived = 0L
                    val digest = MessageDigest.getInstance("SHA-256")
                    val buf = ByteArray(config.bufferSizeBytes)

                    openOutputStream().use { out ->
                        val inp = socket.getInputStream()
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
                                trySend(ReceiveEvent.Receiving(totalReceived, bps))
                                lastEmitNs = nowNs
                                bytesSinceEmit = 0L
                            }
                        }
                        out.flush()
                    }

                    val durationMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    val shaHex = HexCodec.encode(digest.digest(), spaced = false)
                    trySend(ReceiveEvent.Completed(remoteHost, totalReceived, durationMs, shaHex))
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (!server.isClosed) {
                    trySend(ReceiveEvent.Failed(t.message ?: "Receive failed", t))
                }
            } finally {
                runCatching { server.close() }
                close()
            }
        }

        awaitClose {
            runCatching { server.close() }
            job.cancel()
        }
    }.flowOn(Dispatchers.IO)
}
