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
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.DatagramPacket
import java.net.Socket
import java.net.SocketTimeoutException

sealed interface FlowStepSpec {
    val label: String

    data class WaitForPort(
        override val label: String,
        val host: String,
        val port: Int,
        val timeoutSec: Int = 30,
        val pollIntervalMs: Long = 1_000L,
        val bindToWifiLan: Boolean = true,
        val ipFamily: IpAddressFamily = IpAddressFamily.AUTO
    ) : FlowStepSpec

    data class SendStream(
        override val label: String,
        val config: TcpSendConfig,
        val totalBytes: Long = -1L,
        val openInputStream: () -> InputStream
    ) : FlowStepSpec

    data class Delay(
        override val label: String,
        val durationMs: Long
    ) : FlowStepSpec

    data class SendPacket(
        override val label: String,
        val host: String,
        val port: Int,
        val protocol: TransportProtocol = TransportProtocol.TCP,
        val payload: ByteArray,
        val waitForReplyMs: Int = 500,
        val bindToWifiLan: Boolean = true,
        val ipFamily: IpAddressFamily = IpAddressFamily.AUTO,
        val broadcast: Boolean = false
    ) : FlowStepSpec {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is SendPacket) return false
            return label == other.label &&
                host == other.host &&
                port == other.port &&
                protocol == other.protocol &&
                payload.contentEquals(other.payload) &&
                waitForReplyMs == other.waitForReplyMs &&
                bindToWifiLan == other.bindToWifiLan &&
                ipFamily == other.ipFamily &&
                broadcast == other.broadcast
        }

        override fun hashCode(): Int {
            var result = label.hashCode()
            result = 31 * result + host.hashCode()
            result = 31 * result + port
            result = 31 * result + protocol.hashCode()
            result = 31 * result + payload.contentHashCode()
            result = 31 * result + waitForReplyMs
            result = 31 * result + bindToWifiLan.hashCode()
            result = 31 * result + ipFamily.hashCode()
            result = 31 * result + broadcast.hashCode()
            return result
        }
    }
}

data class FlowStepResult(
    val stepIndex: Int,
    val label: String,
    val summary: String,
    val durationMs: Long,
    val sha256Hex: String? = null,
    val bytesTransferred: Long = 0L,
    val replyBytes: ByteArray = ByteArray(0)
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FlowStepResult) return false
        return stepIndex == other.stepIndex &&
            label == other.label &&
            summary == other.summary &&
            durationMs == other.durationMs &&
            sha256Hex == other.sha256Hex &&
            bytesTransferred == other.bytesTransferred &&
            replyBytes.contentEquals(other.replyBytes)
    }

    override fun hashCode(): Int {
        var result = stepIndex
        result = 31 * result + label.hashCode()
        result = 31 * result + summary.hashCode()
        result = 31 * result + durationMs.hashCode()
        result = 31 * result + (sha256Hex?.hashCode() ?: 0)
        result = 31 * result + bytesTransferred.hashCode()
        result = 31 * result + replyBytes.contentHashCode()
        return result
    }
}

sealed interface FlowRunEvent {
    data class StepStarted(val stepIndex: Int, val totalSteps: Int, val label: String) : FlowRunEvent
    data class StepProgress(
        val stepIndex: Int,
        val totalSteps: Int,
        val detail: String,
        val fraction: Float
    ) : FlowRunEvent
    data class StepCompleted(val stepIndex: Int, val totalSteps: Int, val result: FlowStepResult) : FlowRunEvent
    data class FlowCompleted(val totalDurationMs: Long, val results: List<FlowStepResult>) : FlowRunEvent
    data class FlowFailed(val stepIndex: Int, val label: String, val message: String, val cause: Throwable? = null) : FlowRunEvent
}

/**
 * Executes multi-step Netcat pipelines sequentially (WaitForPort -> SendStream -> Delay -> SendPacket)
 * with live progress ticks and cooperative coroutine cancellation.
 */
class FlowRunner(
    private val sender: RawTcpFileSender = RawTcpFileSender(),
    private val socketProvider: SocketProvider = DefaultSocketProvider
) {
    fun runFlow(steps: List<FlowStepSpec>): Flow<FlowRunEvent> = flow {
        if (steps.isEmpty()) {
            emit(FlowRunEvent.FlowCompleted(0L, emptyList()))
            return@flow
        }

        val flowStartNs = System.nanoTime()
        val results = mutableListOf<FlowStepResult>()
        val total = steps.size
        var handedOffSocket: Pair<FlowStepSpec.WaitForPort, Socket>? = null
        val flowTargets = steps.mapNotNull { step ->
            when (step) {
                is FlowStepSpec.WaitForPort -> step.host to step.port
                is FlowStepSpec.SendStream -> step.config.host to step.config.port
                is FlowStepSpec.SendPacket -> if (step.protocol == TransportProtocol.TCP) step.host to step.port else null
                is FlowStepSpec.Delay -> null
            }
        }

        val releaseReservation = sender.targetGate.reserveTargets(flowTargets, settleAfterMs = 0L)
        try {
            for ((index, step) in steps.withIndex()) {
                currentCoroutineContext().ensureActive()
                emit(FlowRunEvent.StepStarted(index, total, step.label))
                val stepStartNs = System.nanoTime()

                try {
                    when (step) {
                        is FlowStepSpec.WaitForPort -> {
                            handedOffSocket?.let { (_, stale) ->
                                sender.abortSocketWithRst(stale)
                                handedOffSocket = null
                            }
                            val nextStream = steps.getOrNull(index + 1) as? FlowStepSpec.SendStream
                            // Normalize bracketed IPv6 literals ([::1] vs ::1) so WaitForPort -> SendStream
                            // still reuses the live socket without sending a throwaway probe.
                            val canReuseForNextStream = nextStream != null &&
                                NetcatAddresses.normalizeHostLiteral(nextStream.config.host)
                                    .equals(NetcatAddresses.normalizeHostLiteral(step.host), ignoreCase = true) &&
                                nextStream.config.port == step.port &&
                                nextStream.config.bindToWifiLan == step.bindToWifiLan &&
                                nextStream.config.ipFamily == step.ipFamily &&
                                nextStream.config.proxyConfig == null &&
                                nextStream.config.tlsConfig?.enabled != true &&
                                nextStream.config.sourceAddress.isNullOrBlank() &&
                                nextStream.config.sourcePort == 0

                            val deadlineMs = System.currentTimeMillis() + step.timeoutSec.coerceAtLeast(1) * 1000L
                            var attempt = 0
                            var reachableRtt = -1L
                            val displayTarget = NetcatAddresses.formatHostPort(step.host, step.port)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                attempt++
                                val now = System.currentTimeMillis()
                                val remaining = deadlineMs - now
                                val fraction = (1f - (remaining.toFloat() / (step.timeoutSec.coerceAtLeast(1) * 1000f))).coerceIn(0f, 1f)
                                emit(
                                    FlowRunEvent.StepProgress(
                                        index,
                                        total,
                                        "Probing $displayTarget (attempt #$attempt)",
                                        fraction
                                    )
                                )
                                val attemptTimeoutMs = minOf(1_500L, remaining.coerceAtLeast(300L)).toInt()
                                if (canReuseForNextStream) {
                                    // Connect once and hand the live socket directly to the following SendStream step
                                    // so single-connection listeners never see a throwaway 0-byte probe before the ELF.
                                    val connected = sender.tryConnectForReuse(
                                        host = step.host,
                                        port = step.port,
                                        timeoutMs = attemptTimeoutMs,
                                        bindToWifiLan = step.bindToWifiLan,
                                        ipFamily = step.ipFamily
                                    )
                                    if (connected != null) {
                                        handedOffSocket = step to connected.first
                                        reachableRtt = connected.second
                                        break
                                    }
                                } else {
                                    val probe = sender.probePort(
                                        host = step.host,
                                        port = step.port,
                                        timeoutMs = attemptTimeoutMs,
                                        bindToWifiLan = step.bindToWifiLan,
                                        ipFamily = step.ipFamily
                                    )
                                    if (probe is ProbeResult.Reachable) {
                                        reachableRtt = probe.rttMs
                                        break
                                    }
                                }
                                if (System.currentTimeMillis() >= deadlineMs) {
                                    emit(
                                        FlowRunEvent.FlowFailed(
                                            index,
                                            step.label,
                                            "Port $displayTarget did not open within ${step.timeoutSec}s"
                                        )
                                    )
                                    return@flow
                                }
                                val pollMs = step.pollIntervalMs.coerceAtLeast(10L)
                                delay(minOf(pollMs, (deadlineMs - System.currentTimeMillis()).coerceAtLeast(50L)))
                            }
                            val dur = ((System.nanoTime() - stepStartNs) / 1_000_000L).coerceAtLeast(1L)
                            val res = FlowStepResult(index, step.label, "Port open (${reachableRtt} ms)", dur)
                            results += res
                            emit(FlowRunEvent.StepCompleted(index, total, res))
                        }

                        is FlowStepSpec.SendStream -> {
                            val reusedSocket = handedOffSocket?.let { (origin, sock) ->
                                handedOffSocket = null
                                if (NetcatAddresses.normalizeHostLiteral(origin.host)
                                        .equals(NetcatAddresses.normalizeHostLiteral(step.config.host), ignoreCase = true) &&
                                    origin.port == step.config.port &&
                                    !sock.isClosed
                                ) {
                                    sock
                                } else {
                                    sender.abortSocketWithRst(sock)
                                    null
                                }
                            }
                            var completed: TransferEvent.Completed? = null
                            var failed: TransferEvent.Failed? = null
                            val streamFlow = if (reusedSocket != null) {
                                sender.sendStreamWithPreconnectedSocket(
                                    config = step.config,
                                    totalBytes = step.totalBytes,
                                    preconnectedSocket = reusedSocket,
                                    openInputStream = step.openInputStream
                                )
                            } else {
                                sender.sendStream(step.config, step.totalBytes, step.openInputStream)
                            }
                            streamFlow.collect { ev ->
                                when (ev) {
                                    is TransferEvent.WaitingForPort -> {
                                        val frac = if (ev.timeoutMs > 0) (ev.elapsedMs.toFloat() / ev.timeoutMs).coerceIn(0f, 1f) else -1f
                                        emit(FlowRunEvent.StepProgress(index, total, "Waiting for port (#${ev.attempt})", frac))
                                    }
                                    is TransferEvent.Connecting -> {
                                        emit(FlowRunEvent.StepProgress(index, total, "Connecting…", -1f))
                                    }
                                    is TransferEvent.Streaming -> {
                                        emit(
                                            FlowRunEvent.StepProgress(
                                                index,
                                                total,
                                                "${HexCodec.formatBytesReadable(ev.bytesSent)} · ${HexCodec.formatSpeedReadable(ev.bytesPerSec)}",
                                                ev.fraction
                                            )
                                        )
                                    }
                                    is TransferEvent.WaitingReply -> {
                                        emit(FlowRunEvent.StepProgress(index, total, "Half-closed · waiting for reply…", 1f))
                                    }
                                    is TransferEvent.Completed -> completed = ev
                                    is TransferEvent.Failed -> failed = ev
                                }
                            }
                            val err = failed
                            if (err != null) {
                                emit(FlowRunEvent.FlowFailed(index, step.label, err.message, err.cause))
                                return@flow
                            }
                            val done = completed ?: run {
                                emit(FlowRunEvent.FlowFailed(index, step.label, "Stream ended unexpectedly"))
                                return@flow
                            }
                            val res = FlowStepResult(
                                stepIndex = index,
                                label = step.label,
                                summary = "Sent ${HexCodec.formatBytesReadable(done.bytesSent)} in ${done.durationMs} ms",
                                durationMs = done.durationMs,
                                sha256Hex = done.sha256Hex,
                                bytesTransferred = done.bytesSent,
                                replyBytes = done.replyBytes
                            )
                            results += res
                            emit(FlowRunEvent.StepCompleted(index, total, res))
                        }

                        is FlowStepSpec.Delay -> {
                            handedOffSocket?.let { (_, stale) ->
                                sender.abortSocketWithRst(stale)
                                handedOffSocket = null
                            }
                            val totalMs = step.durationMs.coerceAtLeast(0L)
                            val delayStart = System.currentTimeMillis()
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val elapsed = System.currentTimeMillis() - delayStart
                                if (elapsed >= totalMs) break
                                val remainingSec = (totalMs - elapsed) / 1000.0
                                val frac = if (totalMs > 0) (elapsed.toFloat() / totalMs).coerceIn(0f, 1f) else 1f
                                emit(
                                    FlowRunEvent.StepProgress(
                                        index,
                                        total,
                                        String.format(java.util.Locale.US, "Waiting %.1fs…", remainingSec),
                                        frac
                                    )
                                )
                                delay(minOf(100L, totalMs - elapsed))
                            }
                            val dur = ((System.nanoTime() - stepStartNs) / 1_000_000L).coerceAtLeast(1L)
                            val res = FlowStepResult(index, step.label, "Waited ${totalMs} ms", dur)
                            results += res
                            emit(FlowRunEvent.StepCompleted(index, total, res))
                        }

                        is FlowStepSpec.SendPacket -> {
                            handedOffSocket?.let { (_, stale) ->
                                sender.abortSocketWithRst(stale)
                                handedOffSocket = null
                            }
                            when (step.protocol) {
                                TransportProtocol.TCP -> {
                                    var completed: TransferEvent.Completed? = null
                                    var failed: TransferEvent.Failed? = null
                                    sender.sendStream(
                                        config = TcpSendConfig(
                                            host = step.host,
                                            port = step.port,
                                            halfCloseOnEof = true,
                                            readReplyTimeoutMs = step.waitForReplyMs,
                                            bindToWifiLan = step.bindToWifiLan,
                                            ipFamily = step.ipFamily
                                        ),
                                        totalBytes = step.payload.size.toLong(),
                                        openInputStream = { ByteArrayInputStream(step.payload) }
                                    ).collect { ev ->
                                        if (ev is TransferEvent.Completed) completed = ev
                                        if (ev is TransferEvent.Failed) failed = ev
                                    }
                                    val err = failed
                                    if (err != null) {
                                        emit(FlowRunEvent.FlowFailed(index, step.label, err.message, err.cause))
                                        return@flow
                                    }
                                    val done = completed ?: run {
                                        emit(FlowRunEvent.FlowFailed(index, step.label, "TCP packet stream ended unexpectedly"))
                                        return@flow
                                    }
                                    val res = FlowStepResult(
                                        stepIndex = index,
                                        label = step.label,
                                        summary = "Sent ${done.bytesSent} B TCP",
                                        durationMs = done.durationMs,
                                        sha256Hex = done.sha256Hex,
                                        bytesTransferred = done.bytesSent,
                                        replyBytes = done.replyBytes
                                    )
                                    results += res
                                    emit(FlowRunEvent.StepCompleted(index, total, res))
                                }

                                TransportProtocol.UDP -> {
                                    var replyBytes = ByteArray(0)
                                    socketProvider.createDatagramSocket(step.host, step.bindToWifiLan).use { ds ->
                                        if (step.broadcast) {
                                            runCatching { ds.broadcast = true }
                                        }
                                        val addr = NetcatAddresses.resolve(step.host, step.ipFamily)
                                        val pkt = DatagramPacket(step.payload, step.payload.size, addr, step.port)
                                        ds.send(pkt)
                                        if (step.waitForReplyMs > 0) {
                                            ds.soTimeout = step.waitForReplyMs
                                            val rxBuf = ByteArray(8192)
                                            val rxPkt = DatagramPacket(rxBuf, rxBuf.size)
                                            coroutineScope {
                                                val done = java.util.concurrent.atomic.AtomicBoolean(false)
                                                // Trap: DatagramSocket.receive() ignores coroutine cancel; close ds immediately.
                                                val watcher = launch(
                                                    Dispatchers.IO,
                                                    start = CoroutineStart.UNDISPATCHED
                                                ) {
                                                    try {
                                                        awaitCancellation()
                                                    } finally {
                                                        if (!done.get()) runCatching { ds.close() }
                                                    }
                                                }
                                                try {
                                                    ds.receive(rxPkt)
                                                    replyBytes = rxPkt.data.copyOfRange(rxPkt.offset, rxPkt.offset + rxPkt.length)
                                                } catch (_: SocketTimeoutException) {
                                                    // No reply received within window
                                                } catch (ioe: java.io.IOException) {
                                                    currentCoroutineContext().ensureActive()
                                                    throw ioe
                                                } finally {
                                                    done.set(true)
                                                    watcher.cancel()
                                                }
                                            }
                                        }
                                    }
                                    val dur = ((System.nanoTime() - stepStartNs) / 1_000_000L).coerceAtLeast(1L)
                                    val res = FlowStepResult(
                                        stepIndex = index,
                                        label = step.label,
                                        summary = "Sent ${step.payload.size} B UDP",
                                        durationMs = dur,
                                        sha256Hex = HexCodec.sha256Hex(step.payload),
                                        bytesTransferred = step.payload.size.toLong(),
                                        replyBytes = replyBytes
                                    )
                                    results += res
                                    emit(FlowRunEvent.StepCompleted(index, total, res))
                                }
                            }
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    emit(FlowRunEvent.FlowFailed(index, step.label, t.message ?: "Step failed", t))
                    return@flow
                }
            }
        } finally {
            handedOffSocket?.let { (_, sock) ->
                sender.abortSocketWithRst(sock)
                handedOffSocket = null
            }
            releaseReservation()
        }

        val totalDurationMs = ((System.nanoTime() - flowStartNs) / 1_000_000L).coerceAtLeast(1L)
        emit(FlowRunEvent.FlowCompleted(totalDurationMs, results))
    }.flowOn(Dispatchers.IO)
}
