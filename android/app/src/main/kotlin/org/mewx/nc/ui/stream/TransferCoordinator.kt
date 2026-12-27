package org.mewx.nc.ui.stream

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.mewx.nc.data.NetcatRepository
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.FlowStepType
import org.mewx.nc.data.db.FlowWithSteps
import org.mewx.nc.data.db.TransferDirection
import org.mewx.nc.data.db.TransferHistoryEntity
import org.mewx.nc.engine.FlowRunEvent
import org.mewx.nc.engine.FlowRunner
import org.mewx.nc.engine.FlowStepSpec
import org.mewx.nc.engine.GithubReleaseResult
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.RawTcpFileSender
import org.mewx.nc.engine.RemoteSourceFetcher
import org.mewx.nc.engine.TcpSendConfig
import org.mewx.nc.engine.TransferEvent
import org.mewx.nc.engine.TransportProtocol
import org.mewx.nc.network.LocalNetworkPermissionGuard
import org.mewx.nc.service.TransferForegroundService
import java.io.File
import java.io.FileInputStream
import java.io.IOException

enum class TransferPhase {
    IDLE,
    PREPARING,
    WAITING_FOR_PORT,
    STREAMING,
    RUNNING_FLOW,
    COMPLETED,
    FAILED
}

data class ActiveTransferUiState(
    val phase: TransferPhase = TransferPhase.IDLE,
    val title: String = "",
    val targetLabel: String = "",
    val statusLine: String = "",
    val progressFraction: Float = -1f, // < 0 means indeterminate wavy
    val speedLabel: String = "",
    val bytesLabel: String = "",
    val sha256Hex: String? = null,
    val replyPreviewUtf8: String? = null,
    val replyPreviewHex: String? = null,
    val flowStepIndex: Int = 0,
    val flowTotalSteps: Int = 0,
    val errorDetail: String? = null
) {
    val isActive: Boolean
        get() = phase == TransferPhase.PREPARING ||
            phase == TransferPhase.WAITING_FOR_PORT ||
            phase == TransferPhase.STREAMING ||
            phase == TransferPhase.RUNNING_FLOW
}

/**
 * Application-scoped transfer & flow execution coordinator that bridges `:core:netcat`,
 * `:core:data`, Android SAF URIs, and [TransferForegroundService].
 */
class TransferCoordinator(
    private val context: Context,
    private val repository: NetcatRepository,
    private val sender: RawTcpFileSender,
    private val remoteFetcher: RemoteSourceFetcher,
    private val flowRunner: FlowRunner
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(ActiveTransferUiState())
    val state: StateFlow<ActiveTransferUiState> = _state.asStateFlow()

    @Volatile
    private var currentJob: Job? = null

    init {
        TransferForegroundService.cancelHandler = { cancelActive() }
    }

    fun dismissBanner() {
        if (!_state.value.isActive) {
            _state.value = ActiveTransferUiState()
        }
    }

    fun cancelActive() {
        currentJob?.cancel()
        currentJob = null
        TransferForegroundService.stop(appContext)
        _state.update {
            if (it.isActive) it.copy(phase = TransferPhase.FAILED, statusLine = "Cancelled", errorDetail = "Cancelled by user")
            else it
        }
    }

    fun refreshRemoteSource(source: BinarySourceEntity, onResult: (Result<BinarySourceEntity>) -> Unit = {}) {
        scope.launch {
            val result = runCatching { ensureRemoteSourceCached(source, forceCheck = true) }
            onResult(result)
        }
    }

    fun sendBinarySource(
        endpoint: EndpointEntity,
        source: BinarySourceEntity,
        overrideWaitForPortSec: Int? = null,
        overrideHalfClose: Boolean? = null
    ) {
        currentJob?.cancel()
        val targetStr = "${endpoint.host}:${endpoint.port}"
        val waitSec = overrideWaitForPortSec ?: endpoint.waitForPortTimeoutSec
        val halfClose = overrideHalfClose ?: endpoint.halfCloseOnEof

        currentJob = scope.launch {
            _state.value = ActiveTransferUiState(
                phase = TransferPhase.PREPARING,
                title = source.name,
                targetLabel = targetStr,
                statusLine = "Preparing source…",
                progressFraction = -1f
            )
            TransferForegroundService.startOrUpdate(appContext, "Streaming ${source.name}", "Preparing → $targetStr")

            try {
                val (totalBytes, opener) = resolveSourceStream(source)
                val config = TcpSendConfig(
                    host = endpoint.host,
                    port = endpoint.port,
                    halfCloseOnEof = halfClose,
                    readReplyTimeoutMs = endpoint.readReplyTimeoutMs,
                    waitForPortTimeoutSec = waitSec,
                    bindToWifiLan = endpoint.bindToWifiLan
                )

                var lastCompleted: TransferEvent.Completed? = null
                var lastFailure: TransferEvent.Failed? = null

                sender.sendStream(config, totalBytes, opener).collect { ev ->
                    when (ev) {
                        is TransferEvent.WaitingForPort -> {
                            val frac = if (ev.timeoutMs > 0) (ev.elapsedMs.toFloat() / ev.timeoutMs).coerceIn(0f, 1f) else -1f
                            val detail = "Waiting for $targetStr (attempt #${ev.attempt})…"
                            _state.update {
                                it.copy(
                                    phase = TransferPhase.WAITING_FOR_PORT,
                                    statusLine = detail,
                                    progressFraction = frac
                                )
                            }
                            TransferForegroundService.startOrUpdate(appContext, "Waiting for port", detail)
                        }
                        is TransferEvent.Connecting -> {
                            _state.update { it.copy(phase = TransferPhase.PREPARING, statusLine = "Connecting to $targetStr…", progressFraction = -1f) }
                        }
                        is TransferEvent.Streaming -> {
                            val pct = if (ev.fraction >= 0f) (ev.fraction * 100).toInt() else -1
                            val speed = HexCodec.formatSpeedReadable(ev.bytesPerSec)
                            val bytesTxt = if (ev.totalBytes > 0) {
                                "${HexCodec.formatBytesReadable(ev.bytesSent)} / ${HexCodec.formatBytesReadable(ev.totalBytes)}"
                            } else {
                                HexCodec.formatBytesReadable(ev.bytesSent)
                            }
                            _state.update {
                                it.copy(
                                    phase = TransferPhase.STREAMING,
                                    statusLine = "Streaming to $targetStr",
                                    progressFraction = ev.fraction,
                                    speedLabel = speed,
                                    bytesLabel = bytesTxt
                                )
                            }
                            TransferForegroundService.startOrUpdate(appContext, "Streaming ${source.name}", "$bytesTxt • $speed", pct)
                        }
                        is TransferEvent.WaitingReply -> {
                            _state.update { it.copy(statusLine = "EOF sent (half-closed) • awaiting reply…", progressFraction = 1f) }
                        }
                        is TransferEvent.Completed -> lastCompleted = ev
                        is TransferEvent.Failed -> lastFailure = ev
                    }
                }

                val err = lastFailure
                val done = lastCompleted
                if (err != null) {
                    val diag = LocalNetworkPermissionGuard.buildTimeoutDiagnostic(
                        host = endpoint.host,
                        isLocalNetworkGranted = LocalNetworkPermissionGuard.isGranted(appContext)
                    )
                    val fullMsg = if (diag != null) "${err.message}\n$diag" else err.message
                    _state.update {
                        it.copy(phase = TransferPhase.FAILED, statusLine = "Transfer failed", errorDetail = fullMsg)
                    }
                    repository.recordHistory(
                        TransferHistoryEntity(
                            direction = TransferDirection.SEND_FILE.name,
                            title = source.name,
                            host = endpoint.host,
                            port = endpoint.port,
                            bytesTransferred = 0L,
                            durationMs = 0L,
                            sourceId = source.id,
                            endpointId = endpoint.id,
                            succeeded = false,
                            errorMessage = fullMsg
                        )
                    )
                } else if (done != null) {
                    val replyUtf8 = if (done.replyBytes.isNotEmpty()) done.replyBytes.toString(Charsets.UTF_8) else null
                    val replyHex = if (done.replyBytes.isNotEmpty()) HexCodec.encode(done.replyBytes) else null
                    _state.update {
                        it.copy(
                            phase = TransferPhase.COMPLETED,
                            statusLine = "Sent ${HexCodec.formatBytesReadable(done.bytesSent)} in ${done.durationMs} ms",
                            progressFraction = 1f,
                            bytesLabel = HexCodec.formatBytesReadable(done.bytesSent),
                            sha256Hex = done.sha256Hex,
                            replyPreviewUtf8 = replyUtf8,
                            replyPreviewHex = replyHex
                        )
                    }
                    if (source.sha256Hex != done.sha256Hex || source.sizeBytes != done.bytesSent) {
                        repository.saveBinarySource(
                            source.copy(
                                sha256Hex = done.sha256Hex,
                                sizeBytes = done.bytesSent,
                                updatedAtMs = System.currentTimeMillis()
                            )
                        )
                    }
                    repository.recordHistory(
                        TransferHistoryEntity(
                            direction = TransferDirection.SEND_FILE.name,
                            title = source.name,
                            host = endpoint.host,
                            port = endpoint.port,
                            bytesTransferred = done.bytesSent,
                            durationMs = done.durationMs,
                            sha256Hex = done.sha256Hex,
                            replyPreview = replyUtf8?.take(512),
                            sourceId = source.id,
                            endpointId = endpoint.id,
                            succeeded = true
                        )
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val msg = t.message ?: t.javaClass.simpleName
                _state.update { it.copy(phase = TransferPhase.FAILED, statusLine = "Preparation failed", errorDetail = msg) }
            } finally {
                TransferForegroundService.stop(appContext)
            }
        }
    }

    fun sendSharedUri(endpoint: EndpointEntity, uri: Uri, displayName: String, sizeBytes: Long) {
        val tempSource = BinarySourceEntity(
            id = "share-temp",
            name = displayName,
            kind = BinarySourceKind.LOCAL_SAF.name,
            uriOrUrl = uri.toString(),
            resolvedFileName = displayName,
            sizeBytes = sizeBytes
        )
        sendBinarySource(endpoint, tempSource)
    }

    fun runFlow(
        flowWithSteps: FlowWithSteps,
        endpoints: List<EndpointEntity>,
        sources: List<BinarySourceEntity>,
        fallbackEndpoint: EndpointEntity?
    ) {
        currentJob?.cancel()
        val endpointsById = endpoints.associateBy { it.id }
        val sourcesById = sources.associateBy { it.id }

        currentJob = scope.launch {
            val ordered = flowWithSteps.orderedSteps
            _state.value = ActiveTransferUiState(
                phase = TransferPhase.RUNNING_FLOW,
                title = flowWithSteps.flow.name,
                targetLabel = "${ordered.size} steps",
                statusLine = "Preparing flow…",
                flowStepIndex = 0,
                flowTotalSteps = ordered.size
            )
            TransferForegroundService.startOrUpdate(appContext, "Flow: ${flowWithSteps.flow.name}", "Preparing…")

            try {
                val specs = ordered.mapIndexed { idx, step ->
                    val ep = step.endpointId?.let { endpointsById[it] } ?: fallbackEndpoint
                    when (step.stepTypeEnum()) {
                        FlowStepType.WAIT_FOR_PORT -> {
                            requireNotNull(ep) { "Step ${idx + 1} (Wait for Port) requires an endpoint" }
                            FlowStepSpec.WaitForPort(
                                label = "Wait ${ep.host}:${ep.port}",
                                host = ep.host,
                                port = ep.port,
                                timeoutSec = step.timeoutSec.coerceAtLeast(1),
                                bindToWifiLan = ep.bindToWifiLan
                            )
                        }
                        FlowStepType.SEND_SOURCE -> {
                            requireNotNull(ep) { "Step ${idx + 1} (Send File) requires an endpoint" }
                            val src = step.sourceId?.let { sourcesById[it] }
                                ?: error("Step ${idx + 1} references missing source '${step.sourceId}'")
                            val (size, opener) = resolveSourceStream(src)
                            FlowStepSpec.SendStream(
                                label = "Send ${src.name}",
                                config = TcpSendConfig(
                                    host = ep.host,
                                    port = ep.port,
                                    halfCloseOnEof = ep.halfCloseOnEof,
                                    readReplyTimeoutMs = ep.readReplyTimeoutMs,
                                    bindToWifiLan = ep.bindToWifiLan
                                ),
                                totalBytes = size,
                                openInputStream = opener
                            )
                        }
                        FlowStepType.DELAY_MS -> {
                            FlowStepSpec.Delay(
                                label = "Delay ${step.durationMs} ms",
                                durationMs = step.durationMs
                            )
                        }
                        FlowStepType.SEND_PACKET -> {
                            requireNotNull(ep) { "Step ${idx + 1} (Send Packet) requires an endpoint" }
                            val payloadBytes = if (step.packetFormat.equals("HEX", ignoreCase = true)) {
                                HexCodec.decode(step.packetPayload)
                            } else {
                                step.packetPayload.toByteArray(Charsets.UTF_8)
                            }
                            FlowStepSpec.SendPacket(
                                label = "Packet → ${ep.host}:${ep.port}",
                                host = ep.host,
                                port = ep.port,
                                protocol = runCatching { TransportProtocol.valueOf(step.packetProtocol.uppercase()) }
                                    .getOrDefault(TransportProtocol.TCP),
                                payload = payloadBytes,
                                bindToWifiLan = ep.bindToWifiLan
                            )
                        }
                    }
                }

                flowRunner.runFlow(specs).collect { ev ->
                    when (ev) {
                        is FlowRunEvent.StepStarted -> {
                            val line = "Step ${ev.stepIndex + 1}/${ev.totalSteps}: ${ev.label}"
                            _state.update {
                                it.copy(
                                    phase = TransferPhase.RUNNING_FLOW,
                                    statusLine = line,
                                    flowStepIndex = ev.stepIndex,
                                    flowTotalSteps = ev.totalSteps,
                                    progressFraction = -1f
                                )
                            }
                            TransferForegroundService.startOrUpdate(appContext, flowWithSteps.flow.name, line)
                        }
                        is FlowRunEvent.StepProgress -> {
                            val line = "Step ${ev.stepIndex + 1}/${ev.totalSteps} • ${ev.detail}"
                            _state.update {
                                it.copy(statusLine = line, progressFraction = ev.fraction)
                            }
                            val pct = if (ev.fraction >= 0f) (ev.fraction * 100).toInt() else -1
                            TransferForegroundService.startOrUpdate(appContext, flowWithSteps.flow.name, line, pct)
                        }
                        is FlowRunEvent.StepCompleted -> {
                            _state.update { it.copy(sha256Hex = ev.result.sha256Hex ?: it.sha256Hex) }
                        }
                        is FlowRunEvent.FlowCompleted -> {
                            val lastSha = ev.results.lastOrNull { it.sha256Hex != null }?.sha256Hex
                            _state.update {
                                it.copy(
                                    phase = TransferPhase.COMPLETED,
                                    statusLine = "Completed ${ev.results.size} steps in ${ev.totalDurationMs} ms",
                                    progressFraction = 1f,
                                    sha256Hex = lastSha
                                )
                            }
                            repository.recordHistory(
                                TransferHistoryEntity(
                                    direction = TransferDirection.RUN_FLOW.name,
                                    title = flowWithSteps.flow.name,
                                    host = fallbackEndpoint?.host ?: "flow",
                                    port = fallbackEndpoint?.port ?: 0,
                                    bytesTransferred = 0L,
                                    durationMs = ev.totalDurationMs,
                                    sha256Hex = lastSha,
                                    succeeded = true
                                )
                            )
                        }
                        is FlowRunEvent.FlowFailed -> {
                            _state.update {
                                it.copy(
                                    phase = TransferPhase.FAILED,
                                    statusLine = "Failed at step ${ev.stepIndex + 1}: ${ev.label}",
                                    errorDetail = ev.message
                                )
                            }
                            repository.recordHistory(
                                TransferHistoryEntity(
                                    direction = TransferDirection.RUN_FLOW.name,
                                    title = flowWithSteps.flow.name,
                                    host = fallbackEndpoint?.host ?: "flow",
                                    port = fallbackEndpoint?.port ?: 0,
                                    bytesTransferred = 0L,
                                    durationMs = 0L,
                                    succeeded = false,
                                    errorMessage = ev.message
                                )
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _state.update {
                    it.copy(phase = TransferPhase.FAILED, statusLine = "Flow preparation failed", errorDetail = t.message)
                }
            } finally {
                TransferForegroundService.stop(appContext)
            }
        }
    }

    private suspend fun resolveSourceStream(source: BinarySourceEntity): Pair<Long, () -> java.io.InputStream> {
        return when (source.kindEnum()) {
            BinarySourceKind.LOCAL_SAF -> {
                val uri = Uri.parse(source.uriOrUrl)
                val meta = NetcatRepository.inspectSafUri(appContext, uri)
                val size = if (meta.sizeBytes > 0) meta.sizeBytes else source.sizeBytes
                size to {
                    appContext.contentResolver.openInputStream(uri)
                        ?: throw IOException("Unable to open local SAF file '${source.name}'. Please re-select the file.")
                }
            }
            BinarySourceKind.GITHUB_RELEASE, BinarySourceKind.HTTPS_URL -> {
                val existingPath = source.cachedBlobPath
                val cachedFile = existingPath?.let { File(it) }?.takeIf { it.isFile && it.length() > 0L }
                val readySource = if (cachedFile != null) {
                    source
                } else {
                    _state.update { it.copy(statusLine = "Fetching remote data blob (${source.uriOrUrl})…") }
                    ensureRemoteSourceCached(source, forceCheck = false)
                }
                val blobFile = File(readySource.cachedBlobPath ?: error("Missing cached blob path"))
                blobFile.length() to { FileInputStream(blobFile) }
            }
        }
    }

    private suspend fun ensureRemoteSourceCached(
        source: BinarySourceEntity,
        forceCheck: Boolean
    ): BinarySourceEntity {
        val cacheDir = File(appContext.cacheDir, "remote_blobs").apply { mkdirs() }
        val safeFileName = source.id.replace(Regex("[^A-Za-z0-9_.-]"), "_") + ".blob"
        val destFile = File(cacheDir, safeFileName)

        return when (source.kindEnum()) {
            BinarySourceKind.GITHUB_RELEASE -> {
                val relResult = remoteFetcher.fetchLatestGithubRelease(
                    ownerRepo = source.uriOrUrl,
                    assetPattern = source.assetPattern,
                    etag = if (forceCheck) source.cachedEtag else null
                )
                when (relResult) {
                    is GithubReleaseResult.NotModified -> {
                        if (destFile.isFile && destFile.length() > 0L) source
                        else {
                            val dlUrl = source.resolvedDownloadUrl.takeIf { it.isNotBlank() }
                                ?: error("Release unchanged but no cached blob found; clear cache and retry")
                            val blob = remoteFetcher.downloadNonExecutableBlob(dlUrl, destFile)
                            val updated = source.copy(
                                cachedBlobPath = blob.file.absolutePath,
                                sizeBytes = blob.bytesDownloaded,
                                sha256Hex = blob.sha256Hex,
                                updatedAtMs = System.currentTimeMillis()
                            )
                            repository.saveBinarySource(updated)
                            updated
                        }
                    }
                    is GithubReleaseResult.Release -> {
                        val asset = relResult.matchingAssets.firstOrNull()
                            ?: relResult.allAssets.firstOrNull()
                            ?: error("No matching release asset found for '${source.assetPattern}' in ${relResult.repo} (${relResult.tagName})")
                        val blob = remoteFetcher.downloadNonExecutableBlob(asset.downloadUrl, destFile)
                        val updated = source.copy(
                            resolvedFileName = asset.name,
                            resolvedDownloadUrl = asset.downloadUrl,
                            cachedBlobPath = blob.file.absolutePath,
                            cachedTag = relResult.tagName,
                            cachedEtag = relResult.etag,
                            sizeBytes = blob.bytesDownloaded,
                            sha256Hex = blob.sha256Hex,
                            updatedAtMs = System.currentTimeMillis()
                        )
                        repository.saveBinarySource(updated)
                        updated
                    }
                }
            }
            BinarySourceKind.HTTPS_URL -> {
                val blob = remoteFetcher.downloadNonExecutableBlob(source.uriOrUrl, destFile)
                val updated = source.copy(
                    resolvedDownloadUrl = source.uriOrUrl,
                    cachedBlobPath = blob.file.absolutePath,
                    sizeBytes = blob.bytesDownloaded,
                    sha256Hex = blob.sha256Hex,
                    updatedAtMs = System.currentTimeMillis()
                )
                repository.saveBinarySource(updated)
                updated
            }
            BinarySourceKind.LOCAL_SAF -> source
        }
    }
}
