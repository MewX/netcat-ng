package org.mewx.nc.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLSocket

data class TcpSendConfig(
    val host: String,
    val port: Int,
    val connectTimeoutMs: Int = 5_000,
    val halfCloseOnEof: Boolean = true,
    val readReplyTimeoutMs: Int = 0,
    val waitForPortTimeoutSec: Int = 0,
    val waitForPortPollIntervalMs: Long = 1_000L,
    val bindToWifiLan: Boolean = true,
    val bufferSizeBytes: Int = NetcatEngineInfo.DEFAULT_BUFFER_SIZE_BYTES,
    val maxReplyBytes: Int = 64 * 1024,
    val ipFamily: IpAddressFamily = IpAddressFamily.AUTO,
    val sourceAddress: String? = null,
    val sourcePort: Int = 0,
    val chunkDelayMs: Long = 0L,
    val socketReceiveBufferBytes: Int = 0,
    val tlsConfig: TlsConfig? = null,
    val proxyConfig: ProxyConfig? = null,
    val writeStallTimeoutMs: Long = 20_000L,
    val refusedRetryAfterProbeMs: Long = 4_000L
) {
    init {
        require(host.isNotBlank()) { "Host must not be blank" }
        require(port in 1..65535) { "Port must be between 1 and 65535, got $port" }
        require(connectTimeoutMs > 0) { "connectTimeoutMs must be > 0" }
        require(readReplyTimeoutMs >= 0) { "readReplyTimeoutMs must be >= 0" }
        require(waitForPortTimeoutSec >= 0) { "waitForPortTimeoutSec must be >= 0" }
        require(waitForPortPollIntervalMs > 0L) { "waitForPortPollIntervalMs must be > 0" }
        require(bufferSizeBytes in 4096..(4 * 1024 * 1024)) { "bufferSizeBytes out of safe range" }
        require(maxReplyBytes >= 0) { "maxReplyBytes must be >= 0" }
        require(sourcePort in 0..65535) { "sourcePort must be between 0 and 65535, got $sourcePort" }
        require(chunkDelayMs >= 0L) { "chunkDelayMs must be >= 0" }
        require(socketReceiveBufferBytes >= 0) { "socketReceiveBufferBytes must be >= 0" }
        require(writeStallTimeoutMs >= 0L) { "writeStallTimeoutMs must be >= 0" }
        require(refusedRetryAfterProbeMs >= 0L) { "refusedRetryAfterProbeMs must be >= 0" }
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
        val replyBytes: ByteArray,
        val peerCertSha256: String? = null
    ) : TransferEvent {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Completed) return false
            return bytesSent == other.bytesSent &&
                durationMs == other.durationMs &&
                sha256Hex == other.sha256Hex &&
                replyBytes.contentEquals(other.replyBytes) &&
                peerCertSha256 == other.peerCertSha256
        }

        override fun hashCode(): Int {
            var result = bytesSent.hashCode()
            result = 31 * result + durationMs.hashCode()
            result = 31 * result + sha256Hex.hashCode()
            result = 31 * result + replyBytes.contentHashCode()
            result = 31 * result + (peerCertSha256?.hashCode() ?: 0)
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
 * - Supports `-4`/`-6` IP family filtering, `-s`/`-p` source bind, `-i` chunk interval, and `-O`/`-I` buffer tuning.
 * - Reuses the first connected socket from Wait-for-Port so single-shot `nc -l` peers never drop.
 * - Streams in buffered chunks while computing a live SHA-256 digest.
 * - Sends TCP FIN via [Socket.shutdownOutput] on EOF when [TcpSendConfig.halfCloseOnEof] is true.
 * - Optionally reads peer reply bytes up to [TcpSendConfig.maxReplyBytes].
 */
class RawTcpFileSender(
    private val socketProvider: SocketProvider = DefaultSocketProvider,
    internal val targetGate: TargetConnectionGate = TargetConnectionGate()
) {
    suspend fun probePort(
        host: String,
        port: Int,
        timeoutMs: Int = 1_500,
        bindToWifiLan: Boolean = true,
        ipFamily: IpAddressFamily = IpAddressFamily.AUTO
    ): ProbeResult = withContext(Dispatchers.IO) {
        if (host.isBlank() || port !in 1..65535) {
            return@withContext ProbeResult.Unreachable("Invalid host or port")
        }
        targetGate.withProbePermit(host, port) {
            val startNs = System.nanoTime()
            var connected = false
            try {
                val resolved = NetcatAddresses.resolve(host, ipFamily)
                val socket = socketProvider.createSocket(host, bindToWifiLan)
                try {
                    withSocketCancelAbort(socket) {
                        socket.use { active ->
                            active.connect(InetSocketAddress(resolved, port), timeoutMs)
                            connected = true
                            // Close 0-byte reachability probes with TCP RST (SO_LINGER=0) instead of FIN
                            // so single-shot loaders never mistake an empty probe for a 0-byte payload EOF.
                            runCatching { active.setSoLinger(true, 0) }
                        }
                    }
                } finally {
                    if (connected) {
                        targetGate.recordProbeClosed(host, port)
                    }
                }
                val rttMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                ProbeResult.Reachable(rttMs)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                currentCoroutineContext().ensureActive()
                ProbeResult.Unreachable(t.message ?: t.javaClass.simpleName)
            }
        }
    }

    /**
     * Opens a connected TCP socket intended to be handed straight into [sendStream] without a
     * throwaway 0-byte probe connection. Returns null when unreachable within [timeoutMs].
     */
    internal suspend fun tryConnectForReuse(
        host: String,
        port: Int,
        timeoutMs: Int = 1_500,
        bindToWifiLan: Boolean = true,
        ipFamily: IpAddressFamily = IpAddressFamily.AUTO
    ): Pair<Socket, Long>? = withContext(Dispatchers.IO) {
        if (host.isBlank() || port !in 1..65535) return@withContext null
        targetGate.withProbePermit(host, port) {
            val startNs = System.nanoTime()
            val resolved = runCatching { NetcatAddresses.resolve(host, ipFamily) }.getOrNull()
                ?: return@withProbePermit null
            val socket = socketProvider.createSocket(host, bindToWifiLan)
            try {
                withSocketCancelAbort(socket) {
                    socket.connect(InetSocketAddress(resolved, port), timeoutMs)
                }
                val rttMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                socket to rttMs
            } catch (ce: CancellationException) {
                abortSocketWithRst(socket)
                throw ce
            } catch (_: Throwable) {
                currentCoroutineContext().ensureActive()
                runCatching { socket.close() }
                null
            }
        }
    }

    internal fun abortSocketWithRst(socket: Socket) {
        runCatching {
            if (!socket.isClosed) {
                socket.setSoLinger(true, 0)
            }
        }
        runCatching { socket.close() }
    }

    private suspend inline fun <T> withSocketCancelAbort(
        socket: Socket,
        crossinline useRstOnCancel: () -> Boolean = { true },
        crossinline block: suspend () -> T
    ): T = coroutineScope {
        val completedNormally = AtomicBoolean(false)
        val cancelWatcher = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                if (!completedNormally.get()) {
                    if (useRstOnCancel()) {
                        abortSocketWithRst(socket)
                    } else {
                        runCatching { socket.close() }
                    }
                }
            }
        }
        try {
            block()
        } finally {
            completedNormally.set(true)
            cancelWatcher.cancel()
        }
    }

    fun sendStream(
        config: TcpSendConfig,
        totalBytes: Long = -1L,
        openInputStream: () -> InputStream
    ): Flow<TransferEvent> = sendStreamInternal(
        config = config,
        totalBytes = totalBytes,
        openInputStream = openInputStream,
        preconnectedSocket = null
    )

    internal fun sendStreamWithPreconnectedSocket(
        config: TcpSendConfig,
        totalBytes: Long = -1L,
        preconnectedSocket: Socket,
        openInputStream: () -> InputStream
    ): Flow<TransferEvent> = sendStreamInternal(
        config = config,
        totalBytes = totalBytes,
        openInputStream = openInputStream,
        preconnectedSocket = preconnectedSocket
    )

    private fun sendStreamInternal(
        config: TcpSendConfig,
        totalBytes: Long,
        openInputStream: () -> InputStream,
        preconnectedSocket: Socket?
    ): Flow<TransferEvent> = flow {
        // Trap: If cancelled while waiting to acquire targetGate, a preconnected socket handed off
        // from FlowRunner would leak open unless we RST-abort it whenever inner ownership isn't reached.
        var preconnectedOwned = false
        try {
            targetGate.withExclusiveTarget(config.host, config.port, settleAfterMs = 0L) {
                val socket = if (preconnectedSocket != null) {
                    preconnectedOwned = true
                    preconnectedSocket
                } else {
                    try {
                        connectWithOptionalWait(config) { event -> emit(event) }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        emit(TransferEvent.Failed(t.message ?: "Failed to connect to ${NetcatAddresses.formatHostPort(config.host, config.port)}", t))
                        return@withExclusiveTarget
                    }
                }

                val startNs = System.nanoTime()
                val digest = MessageDigest.getInstance("SHA-256")
                val payloadFinishedCleanly = AtomicBoolean(false)
                val stalledByWatchdog = AtomicBoolean(false)
                try {
                    withSocketCancelAbort(socket, useRstOnCancel = { !payloadFinishedCleanly.get() }) {
                        socket.tcpNoDelay = false
                        runCatching { socket.sendBufferSize = config.bufferSizeBytes }
                        if (config.socketReceiveBufferBytes > 0) {
                            runCatching { socket.receiveBufferSize = config.socketReceiveBufferBytes }
                        }

                        var sent = 0L
                        var lastEmitNs = startNs
                        var bytesSinceLastEmit = 0L
                        var chunkIndex = 0L
                        val buffer = ByteArray(config.bufferSizeBytes)
                        val lastWriteStartNs = AtomicLong(startNs)
                        // Trap: Only arm the stall watchdog while blocked inside socket out.write()/flush().
                        // Tracking total elapsed time instead would RST-abort healthy paced transfers
                        // whenever chunkDelayMs >= writeStallTimeoutMs (e.g. nc -i pacing).
                        val inBlockingWrite = AtomicBoolean(false)

                        coroutineScope {
                            val watchdogJob = if (config.writeStallTimeoutMs > 0L) {
                                val stallNs = config.writeStallTimeoutMs * 1_000_000L
                                val checkEveryMs = minOf(1_000L, (config.writeStallTimeoutMs / 4L).coerceAtLeast(25L))
                                launch {
                                    while (true) {
                                        delay(checkEveryMs)
                                        if (inBlockingWrite.get() &&
                                            System.nanoTime() - lastWriteStartNs.get() >= stallNs
                                        ) {
                                            stalledByWatchdog.set(true)
                                            abortSocketWithRst(socket)
                                            break
                                        }
                                    }
                                }
                            } else {
                                null
                            }
                            try {
                                openInputStream().use { input ->
                                    val out = socket.getOutputStream()
                                    while (true) {
                                        currentCoroutineContext().ensureActive()
                                        val read = input.read(buffer)
                                        if (read == -1) break
                                        if (read == 0) continue

                                        if (config.chunkDelayMs > 0L && chunkIndex > 0L) {
                                            delay(config.chunkDelayMs)
                                        }
                                        chunkIndex++

                                        lastWriteStartNs.set(System.nanoTime())
                                        inBlockingWrite.set(true)
                                        try {
                                            out.write(buffer, 0, read)
                                            if (config.chunkDelayMs > 0L) {
                                                out.flush()
                                            }
                                        } finally {
                                            inBlockingWrite.set(false)
                                        }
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
                                    lastWriteStartNs.set(System.nanoTime())
                                    inBlockingWrite.set(true)
                                    try {
                                        out.flush()
                                    } finally {
                                        inBlockingWrite.set(false)
                                    }
                                }
                            } finally {
                                watchdogJob?.cancel()
                            }
                        }

                        val elapsedAllNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
                        val finalBps = (sent * 1_000_000_000L) / elapsedAllNs
                        emit(TransferEvent.Streaming(sent, if (totalBytes > 0) totalBytes else sent, finalBps))

                        if (config.halfCloseOnEof && socket !is SSLSocket && !socket.isOutputShutdown) {
                            socket.shutdownOutput()
                        }
                        payloadFinishedCleanly.set(true)

                        val peerCertSha = if (socket is SSLSocket) {
                            TlsSupport.extractPeerInfo(socket)?.sha256Hex
                        } else {
                            null
                        }

                        val replyBytes = if (config.readReplyTimeoutMs > 0 && config.maxReplyBytes > 0) {
                            emit(TransferEvent.WaitingReply(sent))
                            readPeerReply(socket, config.readReplyTimeoutMs, config.maxReplyBytes)
                        } else {
                            if (socket is SSLSocket) {
                                // Drain any post-handshake TLS 1.3 NewSessionTicket records sitting in the
                                // receive buffer so closing the SSLSocket sends clean close_notify + FIN
                                // rather than a TCP RST caused by unread kernel rx bytes.
                                runCatching { readPeerReply(socket, timeoutMs = 40, maxBytes = 4096) }
                            }
                            ByteArray(0)
                        }

                        val durationMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                        val shaHex = HexCodec.encode(digest.digest(), spaced = false)
                        emit(TransferEvent.Completed(sent, durationMs, shaHex, replyBytes, peerCertSha))
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    currentCoroutineContext().ensureActive()
                    val errMsg = if (stalledByWatchdog.get()) {
                        "Send stalled: peer stopped reading for ${config.writeStallTimeoutMs} ms"
                    } else {
                        t.message ?: "Stream failed"
                    }
                    emit(TransferEvent.Failed(errMsg, t))
                } finally {
                    if (!payloadFinishedCleanly.get()) {
                        // Abort incomplete stream with TCP RST (SO_LINGER=0) instead of FIN so
                        // lengthless binary receivers never try to execute a truncated payload.
                        abortSocketWithRst(socket)
                    } else {
                        runCatching { socket.close() }
                    }
                }
            }
        } finally {
            if (preconnectedSocket != null && !preconnectedOwned) {
                abortSocketWithRst(preconnectedSocket)
            }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun openConfiguredSocket(config: TcpSendConfig, connectTimeoutMs: Int): Socket {
        val rawSocket = if (config.proxyConfig != null) {
            ProxyTunnel.connect(
                socketProvider = socketProvider,
                proxy = config.proxyConfig,
                targetHost = config.host,
                targetPort = config.port,
                connectTimeoutMs = connectTimeoutMs,
                bindToWifiLan = config.bindToWifiLan,
                ipFamily = config.ipFamily,
                sourceAddress = config.sourceAddress,
                sourcePort = config.sourcePort
            )
        } else {
            val remoteAddr = NetcatAddresses.resolve(config.host, config.ipFamily)
            val s = socketProvider.createSocket(config.host, config.bindToWifiLan)
            try {
                withSocketCancelAbort(s) {
                    if (!config.sourceAddress.isNullOrBlank() || config.sourcePort > 0) {
                        runCatching { s.reuseAddress = true }
                        val localAddr = if (!config.sourceAddress.isNullOrBlank()) {
                            NetcatAddresses.resolve(config.sourceAddress, config.ipFamily)
                        } else {
                            null
                        }
                        s.bind(InetSocketAddress(localAddr, config.sourcePort))
                    }
                    s.connect(InetSocketAddress(remoteAddr, config.port), connectTimeoutMs)
                }
                s
            } catch (ce: CancellationException) {
                abortSocketWithRst(s)
                throw ce
            } catch (t: Throwable) {
                runCatching { s.close() }
                currentCoroutineContext().ensureActive()
                throw t
            }
        }

        val tls = config.tlsConfig
        return if (tls != null && tls.enabled) {
            try {
                // Wrap TLS handshake with cancel-abort so coroutine cancellation unblocks a hung peer.
                withSocketCancelAbort(rawSocket) {
                    TlsSupport.wrapClientSocket(
                        rawSocket = rawSocket,
                        host = config.host,
                        port = config.port,
                        config = tls,
                        handshakeTimeoutMs = connectTimeoutMs
                    )
                }
            } catch (ce: CancellationException) {
                abortSocketWithRst(rawSocket)
                throw ce
            } catch (t: Throwable) {
                runCatching { rawSocket.close() }
                currentCoroutineContext().ensureActive()
                throw t
            }
        } else {
            rawSocket
        }
    }

    private suspend fun connectWithOptionalWait(
        config: TcpSendConfig,
        emitEvent: suspend (TransferEvent) -> Unit
    ): Socket {
        val waitTimeoutMs = config.waitForPortTimeoutSec.coerceAtLeast(0) * 1000L
        if (waitTimeoutMs <= 0L) {
            emitEvent(TransferEvent.Connecting)
            val retryBudgetMs = if (config.refusedRetryAfterProbeMs > 0L &&
                targetGate.wasRecentlyProbed(config.host, config.port)
            ) {
                config.refusedRetryAfterProbeMs
            } else {
                0L
            }
            if (retryBudgetMs <= 0L) {
                return openConfiguredSocket(config, config.connectTimeoutMs)
            }
            val deadlineMs = System.currentTimeMillis() + retryBudgetMs
            while (true) {
                currentCoroutineContext().ensureActive()
                try {
                    return openConfiguredSocket(config, config.connectTimeoutMs)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (refused: ConnectException) {
                    val remainingMs = deadlineMs - System.currentTimeMillis()
                    if (remainingMs <= 0L) throw refused
                    delay(minOf(500L, remainingMs))
                }
            }
        }

        val startMs = System.currentTimeMillis()
        var attempt = 0
        var lastError: Throwable? = null
        val targetDisplay = NetcatAddresses.formatHostPort(config.host, config.port)
        while (true) {
            currentCoroutineContext().ensureActive()
            attempt++
            val elapsedMs = System.currentTimeMillis() - startMs
            emitEvent(TransferEvent.WaitingForPort(attempt, elapsedMs, waitTimeoutMs))

            val remainingMs = waitTimeoutMs - elapsedMs
            if (remainingMs <= 0L && attempt > 1) {
                throw IOException(
                    "Timed out after ${config.waitForPortTimeoutSec}s waiting for $targetDisplay",
                    lastError
                )
            }

            val probeTimeout = minOf(config.connectTimeoutMs.toLong(), remainingMs.coerceAtLeast(300L)).toInt()
            try {
                return openConfiguredSocket(config, probeTimeout)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: IllegalArgumentException) {
                // Non-recoverable configuration error (e.g. invalid TLS pin or IP family mismatch) — fail fast.
                throw t
            } catch (t: javax.net.ssl.SSLException) {
                // TLS certificate/pin/handshake rejection is permanent — do not burn the wait-for-port budget.
                throw t
            } catch (t: Throwable) {
                lastError = t
            }

            val afterAttemptElapsed = System.currentTimeMillis() - startMs
            if (afterAttemptElapsed >= waitTimeoutMs) {
                throw IOException(
                    "Timed out after ${config.waitForPortTimeoutSec}s waiting for $targetDisplay",
                    lastError
                )
            }
            val sleepMs = minOf(config.waitForPortPollIntervalMs, waitTimeoutMs - afterAttemptElapsed)
            if (sleepMs > 0L) delay(sleepMs)
        }
    }

    private suspend fun readPeerReply(socket: Socket, timeoutMs: Int, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        // Trap: Setting soTimeout once only bounds each individual read(), allowing a slow-drip peer
        // to hold the transfer open indefinitely. Enforce a monotonic total deadline across reads.
        val deadlineNs = System.nanoTime() + timeoutMs.toLong() * 1_000_000L
        try {
            val input = socket.getInputStream()
            val buf = ByteArray(4096)
            while (out.size() < maxBytes) {
                currentCoroutineContext().ensureActive()
                val remainingMs = ((deadlineNs - System.nanoTime()) / 1_000_000L).toInt()
                if (remainingMs <= 0) break
                socket.soTimeout = remainingMs
                val toRead = minOf(buf.size, maxBytes - out.size())
                val n = input.read(buf, 0, toRead)
                if (n == -1) break
                if (n > 0) out.write(buf, 0, n)
            }
        } catch (_: SocketTimeoutException) {
            // Normal end of reply capture window
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            // Trap: If cancellation closed the socket via withSocketCancelAbort, propagate cancellation
            // instead of treating the cancel-induced SocketException as a normal peer EOF.
            currentCoroutineContext().ensureActive()
        }
        return out.toByteArray()
    }
}
