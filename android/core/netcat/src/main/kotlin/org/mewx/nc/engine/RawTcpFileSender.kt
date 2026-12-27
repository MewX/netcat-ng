package org.mewx.nc.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest

data class TcpSendConfig(
    val host: String,
    val port: Int,
    val connectTimeoutMs: Int = 5_000,
    val halfCloseOnEof: Boolean = true,
    val readReplyTimeoutMs: Int = 1_500,
    val waitForPortTimeoutSec: Int = 0,
    val waitForPortPollIntervalMs: Long = 1_000L,
    val bindToWifiLan: Boolean = true,
    val bufferSizeBytes: Int = NetcatEngineInfo.DEFAULT_BUFFER_SIZE_BYTES,
    val maxReplyBytes: Int = 64 * 1024
) {
    init {
        require(host.isNotBlank()) { "Host must not be blank" }
        require(port in 1..65535) { "Port must be between 1 and 65535, got $port" }
        require(connectTimeoutMs > 0) { "connectTimeoutMs must be > 0" }
        require(bufferSizeBytes in 4096..(4 * 1024 * 1024)) { "bufferSizeBytes out of safe range" }
    }
}

sealed interface TransferEvent {
    data class WaitingForPort(
        val attempt: Int,
        val elapsedMs: Long,
        val timeoutMs: Long
    ) : TransferEvent

    data object Connecting : TransferEvent

    data class Streaming(
        val bytesSent: Long,
        val totalBytes: Long,
        val bytesPerSec: Long
    ) : TransferEvent {
        val fraction: Float
            get() = if (totalBytes > 0) (bytesSent.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else -1f
    }

    data class WaitingReply(val bytesSent: Long) : TransferEvent

    data class Completed(
        val bytesSent: Long,
        val durationMs: Long,
        val sha256Hex: String,
        val replyBytes: ByteArray
    ) : TransferEvent {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Completed) return false
            return bytesSent == other.bytesSent &&
                durationMs == other.durationMs &&
                sha256Hex == other.sha256Hex &&
                replyBytes.contentEquals(other.replyBytes)
        }

        override fun hashCode(): Int {
            var result = bytesSent.hashCode()
            result = 31 * result + durationMs.hashCode()
            result = 31 * result + sha256Hex.hashCode()
            result = 31 * result + replyBytes.contentHashCode()
            return result
        }
    }

    data class Failed(
        val message: String,
        val cause: Throwable? = null
    ) : TransferEvent
}

sealed interface ProbeResult {
    data class Reachable(val rttMs: Long) : ProbeResult
    data class Unreachable(val reason: String) : ProbeResult
}

/**
 * Precision Raw TCP file streamer implementing Netcat (`nc host port < file`) semantics:
 * - Reuses the first connected socket from Wait-for-Port so single-shot `nc -l` peers never drop.
 * - Streams in buffered chunks while computing a live SHA-256 digest.
 * - Sends TCP FIN via [Socket.shutdownOutput] on EOF when [TcpSendConfig.halfCloseOnEof] is true.
 * - Optionally reads peer reply bytes up to [TcpSendConfig.maxReplyBytes].
 */
class RawTcpFileSender(
    private val socketProvider: SocketProvider = DefaultSocketProvider
) {
    suspend fun probePort(
        host: String,
        port: Int,
        timeoutMs: Int = 1_500,
        bindToWifiLan: Boolean = true
    ): ProbeResult = withContext(Dispatchers.IO) {
        if (host.isBlank() || port !in 1..65535) {
            return@withContext ProbeResult.Unreachable("Invalid host or port")
        }
        val startNs = System.nanoTime()
        try {
            socketProvider.createSocket(host, bindToWifiLan).use { socket ->
                socket.connect(InetSocketAddress(host.trim(), port), timeoutMs)
            }
            val rttMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            ProbeResult.Reachable(rttMs)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            ProbeResult.Unreachable(t.message ?: t.javaClass.simpleName)
        }
    }

    fun sendStream(
        config: TcpSendConfig,
        totalBytes: Long = -1L,
        openInputStream: () -> InputStream
    ): Flow<TransferEvent> = flow {
        val socket = try {
            connectWithOptionalWait(config) { event -> emit(event) }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            emit(TransferEvent.Failed(t.message ?: "Failed to connect to ${config.host}:${config.port}", t))
            return@flow
        }

        val startNs = System.nanoTime()
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            socket.use { activeSocket ->
                activeSocket.tcpNoDelay = false
                runCatching { activeSocket.sendBufferSize = config.bufferSizeBytes }

                var sent = 0L
                var lastEmitNs = startNs
                var bytesSinceLastEmit = 0L
                val buffer = ByteArray(config.bufferSizeBytes)

                openInputStream().use { input ->
                    val out = activeSocket.getOutputStream()
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        if (read == 0) continue

                        out.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        sent += read
                        bytesSinceLastEmit += read

                        val nowNs = System.nanoTime()
                        val deltaNs = nowNs - lastEmitNs
                        if (deltaNs >= 100_000_000L) {
                            val bps = (bytesSinceLastEmit * 1_000_000_000L) / deltaNs.coerceAtLeast(1L)
                            emit(TransferEvent.Streaming(sent, totalBytes, bps))
                            lastEmitNs = nowNs
                            bytesSinceLastEmit = 0L
                        }
                    }
                    out.flush()
                }

                val elapsedAllNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
                val finalBps = (sent * 1_000_000_000L) / elapsedAllNs
                emit(TransferEvent.Streaming(sent, if (totalBytes > 0) totalBytes else sent, finalBps))

                if (config.halfCloseOnEof && !activeSocket.isOutputShutdown) {
                    activeSocket.shutdownOutput()
                }

                val replyBytes = if (config.readReplyTimeoutMs > 0) {
                    emit(TransferEvent.WaitingReply(sent))
                    readPeerReply(activeSocket, config.readReplyTimeoutMs, config.maxReplyBytes)
                } else {
                    ByteArray(0)
                }

                val durationMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                val shaHex = HexCodec.encode(digest.digest(), spaced = false)
                emit(TransferEvent.Completed(sent, durationMs, shaHex, replyBytes))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            emit(TransferEvent.Failed(t.message ?: "Stream failed", t))
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun connectWithOptionalWait(
        config: TcpSendConfig,
        emitEvent: suspend (TransferEvent) -> Unit
    ): Socket {
        val waitTimeoutMs = config.waitForPortTimeoutSec.coerceAtLeast(0) * 1000L
        if (waitTimeoutMs <= 0L) {
            emitEvent(TransferEvent.Connecting)
            val s = socketProvider.createSocket(config.host, config.bindToWifiLan)
            try {
                s.connect(InetSocketAddress(config.host.trim(), config.port), config.connectTimeoutMs)
                return s
            } catch (t: Throwable) {
                runCatching { s.close() }
                throw t
            }
        }

        val startMs = System.currentTimeMillis()
        var attempt = 0
        var lastError: Throwable? = null
        while (true) {
            currentCoroutineContext().ensureActive()
            attempt++
            val elapsedMs = System.currentTimeMillis() - startMs
            emitEvent(TransferEvent.WaitingForPort(attempt, elapsedMs, waitTimeoutMs))

            val remainingMs = waitTimeoutMs - elapsedMs
            if (remainingMs <= 0L && attempt > 1) {
                throw IOException(
                    "Timed out after ${config.waitForPortTimeoutSec}s waiting for ${config.host}:${config.port}",
                    lastError
                )
            }

            val probeTimeout = minOf(config.connectTimeoutMs.toLong(), remainingMs.coerceAtLeast(300L)).toInt()
            val candidate = socketProvider.createSocket(config.host, config.bindToWifiLan)
            try {
                candidate.connect(InetSocketAddress(config.host.trim(), config.port), probeTimeout)
                return candidate
            } catch (ce: CancellationException) {
                runCatching { candidate.close() }
                throw ce
            } catch (t: Throwable) {
                runCatching { candidate.close() }
                lastError = t
            }

            val afterAttemptElapsed = System.currentTimeMillis() - startMs
            if (afterAttemptElapsed >= waitTimeoutMs) {
                throw IOException(
                    "Timed out after ${config.waitForPortTimeoutSec}s waiting for ${config.host}:${config.port}",
                    lastError
                )
            }
            val sleepMs = minOf(config.waitForPortPollIntervalMs, waitTimeoutMs - afterAttemptElapsed)
            if (sleepMs > 0L) delay(sleepMs)
        }
    }

    private fun readPeerReply(socket: Socket, timeoutMs: Int, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        try {
            socket.soTimeout = timeoutMs
            val input = socket.getInputStream()
            val buf = ByteArray(4096)
            while (out.size() < maxBytes) {
                val toRead = minOf(buf.size, maxBytes - out.size())
                val n = input.read(buf, 0, toRead)
                if (n == -1) break
                if (n > 0) out.write(buf, 0, n)
            }
        } catch (_: SocketTimeoutException) {
            // Normal end of reply capture window
        } catch (_: IOException) {
            // Peer closed connection after receiving data
        }
        return out.toByteArray()
    }
}
