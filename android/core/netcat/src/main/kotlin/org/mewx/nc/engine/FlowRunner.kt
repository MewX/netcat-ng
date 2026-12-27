package org.mewx.nc.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress

sealed interface FlowStepSpec {
    val label: String

    data class WaitForPort(
        override val label: String,
        val host: String,
        val port: Int,
        val timeoutSec: Int = 30,
        val pollIntervalMs: Long = 1_000L,
        val bindToWifiLan: Boolean = true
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
        val bindToWifiLan: Boolean = true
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
                bindToWifiLan == other.bindToWifiLan
        }

        override fun hashCode(): Int {
            var result = label.hashCode()
            result = 31 * result + host.hashCode()
            result = 31 * result + port
            result = 31 * result + protocol.hashCode()
            result = 31 * result + payload.contentHashCode()
            result = 31 * result + waitForReplyMs
            result = 31 * result + bindToWifiLan.hashCode()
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
    val bytesTransferred: Long = 0L
)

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

        for ((index, step) in steps.withIndex()) {
            currentCoroutineContext().ensureActive()
            emit(FlowRunEvent.StepStarted(index, total, step.label))
            val stepStartNs = System.nanoTime()

            try {
                when (step) {
                    is FlowStepSpec.WaitForPort -> {
                        val deadlineMs = System.currentTimeMillis() + step.timeoutSec.coerceAtLeast(1) * 1000L
                        var attempt = 0
                        var reachableRtt = -1L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            attempt++
                            val now = System.currentTimeMillis()
                            val remaining = deadlineMs - now
                            val fraction = (1f - (remaining.toFloat() / (step.timeoutSec * 1000f))).coerceIn(0f, 1f)
                            emit(
                                FlowRunEvent.StepProgress(
                                    index,
                                    total,
                                    "Probing ${step.host}:${step.port} (attempt #$attempt)",
                                    fraction
                                )
                            )
                            val probe = sender.probePort(
                                host = step.host,
                                port = step.port,
                                timeoutMs = minOf(1_500L, remaining.coerceAtLeast(300L)).toInt(),
                                bindToWifiLan = step.bindToWifiLan
                            )
                            if (probe is ProbeResult.Reachable) {
                                reachableRtt = probe.rttMs
                                break
                            }
                            if (System.currentTimeMillis() >= deadlineMs) {
                                emit(
                                    FlowRunEvent.FlowFailed(
                                        index,
                                        step.label,
                                        "Port ${step.host}:${step.port} did not open within ${step.timeoutSec}s"
                                    )
                                )
                                return@flow
                            }
                            delay(minOf(step.pollIntervalMs, (deadlineMs - System.currentTimeMillis()).coerceAtLeast(50L)))
                        }
                        val dur = ((System.nanoTime() - stepStartNs) / 1_000_000L).coerceAtLeast(1L)
                        val res = FlowStepResult(index, step.label, "Port open (${reachableRtt} ms)", dur)
                        results += res
                        emit(FlowRunEvent.StepCompleted(index, total, res))
                    }

                    is FlowStepSpec.SendStream -> {
                        var completed: TransferEvent.Completed? = null
                        var failed: TransferEvent.Failed? = null
                        sender.sendStream(step.config, step.totalBytes, step.openInputStream).collect { ev ->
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
                            bytesTransferred = done.bytesSent
                        )
                        results += res
                        emit(FlowRunEvent.StepCompleted(index, total, res))
                    }

                    is FlowStepSpec.Delay -> {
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
                                        bindToWifiLan = step.bindToWifiLan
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
                                    bytesTransferred = done.bytesSent
                                )
                                results += res
                                emit(FlowRunEvent.StepCompleted(index, total, res))
                            }

                            TransportProtocol.UDP -> {
                                DatagramSocket().use { ds ->
                                    val addr = InetAddress.getByName(step.host.trim())
                                    val pkt = DatagramPacket(step.payload, step.payload.size, addr, step.port)
                                    ds.send(pkt)
                                }
                                val dur = ((System.nanoTime() - stepStartNs) / 1_000_000L).coerceAtLeast(1L)
                                val res = FlowStepResult(
                                    stepIndex = index,
                                    label = step.label,
                                    summary = "Sent ${step.payload.size} B UDP",
                                    durationMs = dur,
                                    sha256Hex = HexCodec.sha256Hex(step.payload),
                                    bytesTransferred = step.payload.size.toLong()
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

        val totalDurationMs = ((System.nanoTime() - flowStartNs) / 1_000_000L).coerceAtLeast(1L)
        emit(FlowRunEvent.FlowCompleted(totalDurationMs, results))
    }.flowOn(Dispatchers.IO)
}
