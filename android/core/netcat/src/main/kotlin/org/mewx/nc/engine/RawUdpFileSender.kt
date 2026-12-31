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
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.DatagramPacket
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

data class UdpSendConfig(
    val host: String,
    val port: Int,
    val maxDatagramBytes: Int = 1_400,
    val interPacketDelayMs: Long = 0L,
    val readReplyTimeoutMs: Int = 0,
    val maxReplyBytes: Int = 64 * 1024,
    val bindToWifiLan: Boolean = true,
    val ipFamily: IpAddressFamily = IpAddressFamily.AUTO,
    val sourceAddress: String? = null,
    val sourcePort: Int = 0,
    val broadcast: Boolean = false
) {
    init {
        require(host.isNotBlank()) { "Host must not be blank" }
        require(port in 1..65535) { "Port must be between 1 and 65535, got $port" }
        require(maxDatagramBytes in 1..65_507) { "maxDatagramBytes must be between 1 and 65507" }
        require(interPacketDelayMs >= 0L) { "interPacketDelayMs must be >= 0" }
        require(readReplyTimeoutMs >= 0) { "readReplyTimeoutMs must be >= 0" }
        require(maxReplyBytes >= 0) { "maxReplyBytes must be >= 0" }
        require(sourcePort in 0..65535) { "sourcePort must be between 0 and 65535" }
    }
}

/**
 * Implements `nc -u host port < file`: chunks an [InputStream] into MTU-safe UDP datagrams
 * with optional `-i` pacing, `-s`/`-p` source bind, `-4`/`-6` IP family selection, `SO_BROADCAST`,
 * Wi-Fi LAN binding via [SocketProvider.createDatagramSocket], and live SHA-256 verification.
 */
class RawUdpFileSender(
    private val socketProvider: SocketProvider = DefaultSocketProvider
) {
    fun sendStream(
        config: UdpSendConfig,
        totalBytes: Long = -1L,
        openInputStream: () -> InputStream
    ): Flow<TransferEvent> = flow {
        emit(TransferEvent.Connecting)
        val startNs = System.nanoTime()
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            val remoteAddr = NetcatAddresses.resolve(config.host, config.ipFamily)
            val ds = if (!config.sourceAddress.isNullOrBlank() || config.sourcePort > 0) {
                val created = java.net.DatagramSocket(null)
                try {
                    runCatching { created.reuseAddress = true }
                    val localAddr = if (!config.sourceAddress.isNullOrBlank()) {
                        NetcatAddresses.resolve(config.sourceAddress, config.ipFamily)
                    } else {
                        null
                    }
                    created.bind(InetSocketAddress(localAddr, config.sourcePort))
                    created
                } catch (t: Throwable) {
                    // Trap: Prevent FD leak when sourceAddress resolution or bind() fails.
                    runCatching { created.close() }
                    throw t
                }
            } else {
                socketProvider.createDatagramSocket(config.host, config.bindToWifiLan)
            }

            ds.use { socket ->
                if (config.broadcast) {
                    runCatching { socket.broadcast = true }
                }

                var sent = 0L
                var lastEmitNs = startNs
                var bytesSinceEmit = 0L
                var packetsSent = 0L
                val buf = ByteArray(config.maxDatagramBytes)

                openInputStream().use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buf)
                        if (read == -1) break
                        if (read == 0) continue

                        if (config.interPacketDelayMs > 0L && packetsSent > 0L) {
                            delay(config.interPacketDelayMs)
                        }
                        val pkt = DatagramPacket(buf, read, remoteAddr, config.port)
                        socket.send(pkt)
                        digest.update(buf, 0, read)
                        sent += read
                        bytesSinceEmit += read
                        packetsSent++

                        val nowNs = System.nanoTime()
                        val deltaNs = nowNs - lastEmitNs
                        if (deltaNs >= 100_000_000L) {
                            val bps = (bytesSinceEmit * 1_000_000_000L) / deltaNs.coerceAtLeast(1L)
                            emit(TransferEvent.Streaming(sent, totalBytes, bps))
                            lastEmitNs = nowNs
                            bytesSinceEmit = 0L
                        }
                    }
                }

                val elapsedAllNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
                val finalBps = (sent * 1_000_000_000L) / elapsedAllNs
                emit(TransferEvent.Streaming(sent, if (totalBytes > 0) totalBytes else sent, finalBps))

                val replyBytes = if (config.readReplyTimeoutMs > 0 && config.maxReplyBytes > 0) {
                    emit(TransferEvent.WaitingReply(sent))
                    val out = ByteArrayOutputStream()
                    val rxBuf = ByteArray(minOf(65_507, config.maxReplyBytes))
                    val deadlineNs = System.nanoTime() + config.readReplyTimeoutMs.toLong() * 1_000_000L
                    coroutineScope {
                        val done = AtomicBoolean(false)
                        // Trap: DatagramSocket.receive() blocks until soTimeout; close the socket
                        // immediately on coroutine cancellation so Cancel never hangs.
                        val cancelWatcher = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                            try {
                                awaitCancellation()
                            } finally {
                                if (!done.get()) runCatching { socket.close() }
                            }
                        }
                        try {
                            while (out.size() < config.maxReplyBytes) {
                                currentCoroutineContext().ensureActive()
                                val remainingMs = ((deadlineNs - System.nanoTime()) / 1_000_000L).toInt()
                                if (remainingMs <= 0) break
                                socket.soTimeout = remainingMs
                                val rxPkt = DatagramPacket(rxBuf, rxBuf.size)
                                socket.receive(rxPkt)
                                val copyLen = minOf(rxPkt.length, config.maxReplyBytes - out.size())
                                if (copyLen > 0) out.write(rxPkt.data, rxPkt.offset, copyLen)
                            }
                        } catch (_: SocketTimeoutException) {
                            // Normal end of UDP reply window
                        } catch (ioe: IOException) {
                            currentCoroutineContext().ensureActive()
                            throw ioe
                        } finally {
                            done.set(true)
                            cancelWatcher.cancel()
                        }
                    }
                    out.toByteArray()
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
            emit(TransferEvent.Failed(t.message ?: "UDP stream failed", t))
        }
    }.flowOn(Dispatchers.IO)
}
