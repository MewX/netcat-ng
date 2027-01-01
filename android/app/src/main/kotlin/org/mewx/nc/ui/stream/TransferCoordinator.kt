package org.mewx.nc.ui.stream

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import org.mewx.nc.data.MultiplePayloadAssetsException
import org.mewx.nc.data.NetcatRepository
import org.mewx.nc.data.PresetSyncOutcome
import org.mewx.nc.data.RemoteSourceVersionManager
import org.mewx.nc.data.UpdateCheckOutcome
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.FlowStepType
import org.mewx.nc.data.db.FlowWithSteps
import org.mewx.nc.data.db.SavedPresetPackEntity
import org.mewx.nc.data.db.TransferDirection
import org.mewx.nc.data.db.TransferHistoryEntity
import org.mewx.nc.engine.FlowRunEvent
import org.mewx.nc.engine.FlowRunner
import org.mewx.nc.engine.FlowStepSpec
import org.mewx.nc.engine.GithubAssetInfo
import org.mewx.nc.engine.GithubReleaseSummary
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.IpAddressFamily
import org.mewx.nc.engine.NetcatAddresses
import org.mewx.nc.engine.ProxyConfig
import org.mewx.nc.engine.RawTcpFileSender
import org.mewx.nc.engine.RawUdpFileSender
import org.mewx.nc.engine.RemoteSourceFetcher
import org.mewx.nc.engine.TargetConnectionGate
import org.mewx.nc.engine.TcpSendConfig
import org.mewx.nc.engine.TextDocumentResult
import org.mewx.nc.engine.TlsConfig
import org.mewx.nc.engine.TransferEvent
import org.mewx.nc.engine.TransportProtocol
import org.mewx.nc.engine.UdpSendConfig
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

data class SourceDownloadProgress(
    val sourceId: String,
    val bytesRead: Long = 0L,
    val totalBytes: Long = -1L
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else -1f
}

data class BatchUpdateSummary(
    val checked: Int,
    val updatesFound: Int,
    val alertsFound: Int,
    val upToDate: Int,
    val failed: Int
)

data class PresetBatchSyncSummary(
    val checked: Int,
    val updated: Int,
    val unchanged: Int,
    val newItemsDiscovered: Int,
    val failed: Int
)

data class StreamSendOptions(
    val protocol: TransportProtocol = TransportProtocol.TCP,
    val ipFamily: IpAddressFamily = IpAddressFamily.AUTO,
    val connectTimeoutMs: Int = 5_000,
    val readReplyTimeoutMs: Int? = null,
    val sourceAddress: String? = null,
    val sourcePort: Int = 0,
    val chunkDelayMs: Long = 0L,
    val tlsConfig: TlsConfig? = null,
    val proxyConfig: ProxyConfig? = null
)

data class ActiveTransferUiState(
    val phase: TransferPhase = TransferPhase.IDLE,
    val title: String = "",
    val targetLabel: String = "",
    val statusLine: String = "",
    val progressFraction: Float = -1f, // < 0 means indeterminate wavy
    val speedLabel: String = "",
    val bytesLabel: String = "",
    val sha256Hex: String? = null,
    val peerCertSha256: String? = null,
    val versionTag: String? = null,
    val fileName: String? = null,
    val replyPreviewUtf8: String? = null,
    val replyPreviewHex: String? = null,
    val flowStepIndex: Int = 0,
    val flowTotalSteps: Int = 0,
    val errorDetail: String? = null,
    val isFlowRun: Boolean = false,
    val flowId: String? = null,
    val sourceId: String? = null,
    val completedStepCount: Int = 0,
    val completionEventId: Long = 0L
) {
    val isActive: Boolean
        get() = phase == TransferPhase.PREPARING ||
            phase == TransferPhase.WAITING_FOR_PORT ||
            phase == TransferPhase.STREAMING ||
            phase == TransferPhase.RUNNING_FLOW
}

/**
 * Application-scoped transfer, versioned release, & flow coordinator that bridges `:core:netcat`,
 * `:core:data`, Android SAF URIs, and [TransferForegroundService].
 */
class TransferCoordinator(
    private val context: Context,
    private val repository: NetcatRepository,
    private val sender: RawTcpFileSender,
    private val remoteFetcher: RemoteSourceFetcher,
    private val flowRunner: FlowRunner,
    private val udpSender: RawUdpFileSender = RawUdpFileSender(),
    private val targetGate: TargetConnectionGate = TargetConnectionGate(),
    storageRootDir: File = File(context.applicationContext.filesDir, "pinned_blobs")
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val transferMutex = Mutex()
    private val transferInFlight = AtomicBoolean(false)
    private val completionSeq = AtomicLong(0L)
    private val lastAnimatedCompletionId = AtomicLong(0L)
    private val lastReviewEvaluatedCompletionId = AtomicLong(0L)
    private val sessionReviewSlotClaimed = AtomicBoolean(false)

    private val versionManager = RemoteSourceVersionManager(
        storageRootDir = storageRootDir,
        fetcher = remoteFetcher,
        persistSource = { repository.saveBinarySource(it) }
    )

    private val _state = MutableStateFlow(ActiveTransferUiState())
    val state: StateFlow<ActiveTransferUiState> = _state.asStateFlow()

    private val _activeDownloads = MutableStateFlow<Map<String, SourceDownloadProgress>>(emptyMap())
    val activeDownloads: StateFlow<Map<String, SourceDownloadProgress>> = _activeDownloads.asStateFlow()

    private val _isCheckingUpdates = MutableStateFlow(false)
    val isCheckingUpdates: StateFlow<Boolean> = _isCheckingUpdates.asStateFlow()

    private val _isSyncingPresets = MutableStateFlow(false)
    val isSyncingPresets: StateFlow<Boolean> = _isSyncingPresets.asStateFlow()

    @Volatile
    private var currentJob: Job? = null

    @Volatile
    private var currentCancelFlag: AtomicBoolean? = null

    @Volatile
    private var currentReleaseLock: (() -> Unit)? = null

    private val ownedCancelHandler: () -> Unit = { cancelActive() }

    init {
        TransferForegroundService.cancelHandler = ownedCancelHandler
    }

    fun dismissBanner() {
        if (!_state.value.isActive) {
            _state.value = ActiveTransferUiState()
        }
    }

    fun hasConsumedCompletionAnimation(eventId: Long): Boolean =
        eventId > 0L && eventId <= lastAnimatedCompletionId.get()

    /**
     * Atomically claims one-shot Flow completion motion/haptic playback for [eventId].
     * Prevents re-playing the animation when switching tabs or rotating the screen.
     */
    fun consumeCompletionAnimation(eventId: Long): Boolean {
        if (eventId <= 0L) return false
        while (true) {
            val prev = lastAnimatedCompletionId.get()
            if (eventId <= prev) return false
            if (lastAnimatedCompletionId.compareAndSet(prev, eventId)) return true
        }
    }

    /**
     * Atomically claims one-shot Play Review eligibility evaluation for [eventId].
     */
    fun consumeReviewEvaluation(eventId: Long): Boolean {
        if (eventId <= 0L) return false
        while (true) {
            val prev = lastReviewEvaluatedCompletionId.get()
            if (eventId <= prev) return false
            if (lastReviewEvaluatedCompletionId.compareAndSet(prev, eventId)) return true
        }
    }

    /**
     * Ensures at most one Play Review flow is ever launched within a single app process session.
     */
    fun tryClaimSessionReviewSlot(): Boolean = sessionReviewSlotClaimed.compareAndSet(false, true)

    fun cancelActive() {
        // Trap: set cancel flag and transition state to "Cancelled" BEFORE releasing the
        // single-flight lock and cancelling the job so:
        // 1) any in-flight IO progress callback via updateOwnedState() sees cancelledByUser=true
        //    and cannot clobber "Cancelled" or resurrect an active phase,
        // 2) an immediate follow-up transfer sees the cancelled state settle cleanly and is not
        //    falsely rejected while socket teardown unwinds (transferMutex still serializes I/O).
        val flag = currentCancelFlag
        val job = currentJob
        val release = currentReleaseLock
        flag?.set(true)
        _state.update {
            if (it.isActive) it.copy(phase = TransferPhase.FAILED, statusLine = "Cancelled", errorDetail = "Cancelled by user")
            else it
        }
        release?.invoke()
        job?.cancel()
        TransferForegroundService.stop(appContext)
    }

    /**
     * Atomically updates [_state] only while [ownerJob] is still the active transfer and has not
     * been cancelled by the user. Checking [cancelledByUser] inside the CAS lambda guarantees a
     * concurrently cancelled transfer can never clobber the "Cancelled" banner or resurrect an
     * active phase.
     */
    private inline fun updateOwnedState(
        ownerJob: Job?,
        cancelledByUser: AtomicBoolean,
        crossinline transform: (ActiveTransferUiState) -> ActiveTransferUiState
    ) {
        _state.update { cur ->
            if (cancelledByUser.get() || (ownerJob != null && currentJob !== ownerJob)) cur
            else transform(cur)
        }
    }

    private fun startOrUpdateServiceIfOwned(
        ownerJob: Job?,
        cancelledByUser: AtomicBoolean,
        title: String,
        detail: String,
        progressPct: Int = -1
    ) {
        if (!cancelledByUser.get() && (ownerJob == null || currentJob === ownerJob)) {
            TransferForegroundService.startOrUpdate(appContext, title, detail, progressPct)
        }
    }

    fun close() {
        currentCancelFlag?.set(true)
        val job = currentJob
        currentReleaseLock?.invoke()
        job?.cancel()
        currentJob = null
        currentCancelFlag = null
        currentReleaseLock = null
        transferInFlight.set(false)
        TransferForegroundService.stop(appContext)
        if (TransferForegroundService.cancelHandler === ownedCancelHandler) {
            TransferForegroundService.cancelHandler = null
        }
        scope.cancel()
    }

    /**
     * Atomically reserves a per-source download slot BEFORE launching onto [Dispatchers.IO]
     * so rapid double-taps cannot start concurrent downloads writing to the same blob path.
     */
    private fun tryClaimDownloadSlot(sourceId: String): Boolean {
        while (true) {
            val current = _activeDownloads.value
            if (sourceId in current) return false
            val next = current + (sourceId to SourceDownloadProgress(sourceId))
            if (_activeDownloads.compareAndSet(current, next)) return true
        }
    }

    private fun releaseDownloadSlot(sourceId: String) {
        _activeDownloads.update { it - sourceId }
    }

    /**
     * Downloads and pins a single remote source (GitHub/Forgejo/HTTPS) without requiring a target IP.
     */
    fun downloadSource(
        source: BinarySourceEntity,
        onResult: (Result<BinarySourceEntity>) -> Unit = {}
    ) {
        if (!tryClaimDownloadSlot(source.id)) return
        val job = scope.launch {
            try {
                val result = runCatching {
                    val (updated, _) = versionManager.ensurePinnedBlobReady(source) { read, total ->
                        _activeDownloads.update { map ->
                            map + (source.id to SourceDownloadProgress(source.id, read, total))
                        }
                    }
                    updated
                }
                onResult(result)
            } finally {
                releaseDownloadSlot(source.id)
            }
        }
        job.invokeOnCompletion { releaseDownloadSlot(source.id) }
    }

    /**
     * Sequentially downloads a list of undownloaded remote sources with per-item progress.
     */
    fun downloadSources(
        sources: List<BinarySourceEntity>,
        onAmbiguous: (MultiplePayloadAssetsException) -> Unit = {},
        onComplete: (succeeded: Int, failed: Int, firstError: String?) -> Unit = { _, _, _ -> }
    ) {
        val pending = sources
            .distinctBy { it.id }
            .filter {
                it.kindEnum() != BinarySourceKind.LOCAL_SAF &&
                    !RemoteSourceVersionManager.hasUsableLocalCopy(it) &&
                    it.id !in _activeDownloads.value
            }
        if (pending.isEmpty()) {
            onComplete(0, 0, null)
            return
        }
        scope.launch {
            var succeeded = 0
            var failed = 0
            var firstError: String? = null
            var firstAmbiguous: MultiplePayloadAssetsException? = null
            for (src in pending) {
                if (!tryClaimDownloadSlot(src.id)) continue
                try {
                    val res = runCatching {
                        versionManager.ensurePinnedBlobReady(src) { read, total ->
                            _activeDownloads.update { map ->
                                map + (src.id to SourceDownloadProgress(src.id, read, total))
                            }
                        }
                    }
                    if (res.isSuccess) {
                        succeeded++
                    } else {
                        val err = res.exceptionOrNull()
                        if (err is MultiplePayloadAssetsException) {
                            if (firstAmbiguous == null) firstAmbiguous = err
                        } else {
                            failed++
                            if (firstError == null) firstError = err?.message
                        }
                    }
                } finally {
                    releaseDownloadSlot(src.id)
                }
            }
            firstAmbiguous?.let { onAmbiguous(it) }
            onComplete(succeeded, failed, firstError)
        }
    }

    /**
     * Checks updates for downloaded GitHub/Forgejo sources only (conserving API quota).
     */
    fun checkUpdatesBatch(
        sources: List<BinarySourceEntity>,
        onComplete: (BatchUpdateSummary) -> Unit = {}
    ) {
        val targets = sources.filter {
            it.kindEnum() == BinarySourceKind.GITHUB_RELEASE &&
                RemoteSourceVersionManager.hasUsableLocalCopy(it)
        }
        if (targets.isEmpty()) {
            if (!_isCheckingUpdates.value) {
                onComplete(BatchUpdateSummary(0, 0, 0, 0, 0))
            }
            return
        }
        if (!_isCheckingUpdates.compareAndSet(false, true)) return
        val job = scope.launch {
            var updates = 0
            var alerts = 0
            var upToDate = 0
            var failed = 0
            try {
                for (src in targets) {
                    val res = runCatching { versionManager.checkForUpdate(src) }
                    res.fold(
                        onSuccess = { outcome ->
                            when (outcome) {
                                is UpdateCheckOutcome.UpdateAvailable -> updates++
                                is UpdateCheckOutcome.SameTagBinaryChanged,
                                is UpdateCheckOutcome.RepoTransferred,
                                is UpdateCheckOutcome.UpstreamRemoved -> alerts++
                                is UpdateCheckOutcome.UpToDate,
                                is UpdateCheckOutcome.InitialMetadataDiscovered -> upToDate++
                            }
                        },
                        onFailure = { failed++ }
                    )
                }
            } finally {
                _isCheckingUpdates.value = false
            }
            onComplete(
                BatchUpdateSummary(
                    checked = targets.size,
                    updatesFound = updates,
                    alertsFound = alerts,
                    upToDate = upToDate,
                    failed = failed
                )
            )
        }
        job.invokeOnCompletion { _isCheckingUpdates.value = false }
    }

    /**
     * Silently checks URL-subscribed preset packs for upstream `.ncng.json` updates using ETag
     * conditional requests (`If-None-Match` -> HTTP 304). Updates ONLY stored preset blueprints
     * and never touches any existing library item (`binary_sources`, `endpoints`, `flows`, `macros`).
     */
    fun syncUrlPresetPacksBatch(
        packs: List<SavedPresetPackEntity>,
        markUnreviewed: Boolean = true,
        onComplete: (PresetBatchSyncSummary) -> Unit = {}
    ) {
        val targets = packs.filter { it.hasSourceUrl && it.autoUpdate }
        if (targets.isEmpty()) {
            if (!_isSyncingPresets.value) {
                onComplete(PresetBatchSyncSummary(0, 0, 0, 0, 0))
            }
            return
        }
        if (!_isSyncingPresets.compareAndSet(false, true)) return
        val job = scope.launch {
            var updated = 0
            var unchanged = 0
            var newItems = 0
            var failed = 0
            try {
                for (pack in targets) {
                    val url = pack.sourceUrl?.trim()?.takeIf { it.isNotBlank() } ?: continue
                    val res = runCatching {
                        when (val fetched = remoteFetcher.fetchTextDocumentConditional(url, etag = pack.cachedEtag)) {
                            is TextDocumentResult.NotModified -> {
                                repository.recordPresetPackNotModified(pack.id, fetched.etag)
                                PresetSyncOutcome.Unchanged(pack)
                            }
                            is TextDocumentResult.Content -> {
                                repository.updateSavedPresetPackFromRemote(
                                    packId = pack.id,
                                    rawJson = fetched.text,
                                    etag = fetched.etag,
                                    markUnreviewed = markUnreviewed
                                ).getOrThrow()
                            }
                        }
                    }
                    res.fold(
                        onSuccess = { outcome ->
                            when (outcome) {
                                is PresetSyncOutcome.Updated -> {
                                    updated++
                                    newItems += outcome.diff.totalAddedItems
                                }
                                is PresetSyncOutcome.Unchanged -> unchanged++
                            }
                        },
                        onFailure = { failed++ }
                    )
                }
            } finally {
                _isSyncingPresets.value = false
            }
            onComplete(
                PresetBatchSyncSummary(
                    checked = targets.size,
                    updated = updated,
                    unchanged = unchanged,
                    newItemsDiscovered = newItems,
                    failed = failed
                )
            )
        }
        job.invokeOnCompletion { _isSyncingPresets.value = false }
    }

    /**
     * Non-destructive update check: NEVER overwrites the user's pinned/cached version.
     */
    fun checkForUpdate(source: BinarySourceEntity, onResult: (Result<UpdateCheckOutcome>) -> Unit = {}) {
        scope.launch {
            val result = runCatching { versionManager.checkForUpdate(source) }
            onResult(result)
        }
    }

    /**
     * Explicitly upgrades a source to its pending `latestAvailableTag` (retaining previous copy for rollback).
     */
    fun applyPendingUpdate(source: BinarySourceEntity, onResult: (Result<BinarySourceEntity>) -> Unit = {}) {
        if (!tryClaimDownloadSlot(source.id)) return
        val job = scope.launch {
            try {
                val result = runCatching {
                    versionManager.applyPendingUpdate(source) { read, total ->
                        _activeDownloads.update { map ->
                            map + (source.id to SourceDownloadProgress(source.id, read, total))
                        }
                    }
                }
                onResult(result)
            } finally {
                releaseDownloadSlot(source.id)
            }
        }
        job.invokeOnCompletion { releaseDownloadSlot(source.id) }
    }

    /**
     * Downloads and pins a specific release tag + asset selected by the user.
     */
    fun installSpecificRelease(
        source: BinarySourceEntity,
        tagName: String,
        asset: GithubAssetInfo,
        updateAssetPattern: Boolean = false,
        onResult: (Result<BinarySourceEntity>) -> Unit = {}
    ) {
        if (!tryClaimDownloadSlot(source.id)) return
        val job = scope.launch {
            try {
                val result = runCatching {
                    versionManager.installSpecificRelease(
                        source = source,
                        tagName = tagName,
                        asset = asset,
                        updateAssetPattern = updateAssetPattern,
                        onProgress = { read, total ->
                            _activeDownloads.update { map ->
                                map + (source.id to SourceDownloadProgress(source.id, read, total))
                            }
                        }
                    )
                }
                onResult(result)
            } finally {
                releaseDownloadSlot(source.id)
            }
        }
        job.invokeOnCompletion { releaseDownloadSlot(source.id) }
    }

    /**
     * Offline rollback to the previously cached version if present on disk.
     */
    fun rollbackToPreviousVersion(source: BinarySourceEntity, onResult: (Result<BinarySourceEntity>) -> Unit = {}) {
        scope.launch {
            val result = runCatching { versionManager.rollbackToPreviousVersion(source) }
            onResult(result)
        }
    }

    /**
     * Explicitly trusts and migrates a transferred/renamed repository (`alice/app` -> `bob/app`).
     */
    fun trustTransferredRepo(source: BinarySourceEntity, onResult: (Result<BinarySourceEntity>) -> Unit = {}) {
        scope.launch {
            val result = runCatching { versionManager.trustTransferredRepo(source) }
            onResult(result)
        }
    }

    /**
     * Repoints a GitHub/Forgejo source to a user-entered mirror/fork URL while keeping any local copy intact.
     */
    fun repointRepository(
        source: BinarySourceEntity,
        newRepoInput: String,
        onResult: (Result<BinarySourceEntity>) -> Unit = {}
    ) {
        scope.launch {
            val result = runCatching { versionManager.repointRepository(source, newRepoInput) }
            onResult(result)
        }
    }

    /**
     * Non-destructively updates a source's display name and/or repository URL while preserving
     * any pinned local binary untouched.
     */
    fun updateSourceMetadata(
        source: BinarySourceEntity,
        newName: String? = null,
        newRepoInput: String? = null,
        onResult: (Result<BinarySourceEntity>) -> Unit = {}
    ) {
        scope.launch {
            val result = runCatching { versionManager.updateSourceMetadata(source, newName, newRepoInput) }
            onResult(result)
        }
    }

    /**
     * Deletes locally cached binaries for a remote source and reverts its state to `NOT_DOWNLOADED`
     * so the UI action switches from `Send` back to `Download`.
     */
    fun clearLocalCache(
        source: BinarySourceEntity,
        onResult: (Result<BinarySourceEntity>) -> Unit = {}
    ) {
        if (source.id in _activeDownloads.value) return
        scope.launch {
            val result = runCatching { versionManager.clearLocalCache(source) }
            onResult(result)
        }
    }

    /**
     * Exports the local pinned copy to a user-chosen SAF [Uri] for safe offline backup.
     */
    suspend fun exportLocalCopy(source: BinarySourceEntity, destinationUri: Uri): Result<Long> = runCatching {
        val out = appContext.contentResolver.openOutputStream(destinationUri, "w")
            ?: throw IOException("Unable to open destination file")
        out.use { versionManager.exportLocalCopyTo(source, it) }
    }

    suspend fun listReleasesForPicker(repoSpec: String): Result<List<GithubReleaseSummary>> =
        runCatching { versionManager.listReleasesForPicker(repoSpec) }

    fun sendBinarySource(
        endpoint: EndpointEntity,
        source: BinarySourceEntity,
        overrideWaitForPortSec: Int? = null,
        overrideHalfClose: Boolean? = null,
        advancedOptions: StreamSendOptions = StreamSendOptions()
    ): Boolean {
        if (!transferInFlight.compareAndSet(false, true)) {
            return false
        }
        val targetStr = NetcatAddresses.formatHostPort(endpoint.host, endpoint.port)
        val waitSec = overrideWaitForPortSec ?: endpoint.waitForPortTimeoutSec
        val halfClose = overrideHalfClose ?: endpoint.halfCloseOnEof
        val replyTimeoutMs = advancedOptions.readReplyTimeoutMs ?: endpoint.readReplyTimeoutMs

        val cancelledByUser = AtomicBoolean(false)
        val releasedFlag = AtomicBoolean(false)
        var releaseLockFn: (() -> Unit)? = null
        fun releaseFlightLock(ownerJob: Job?) {
            if (releasedFlag.compareAndSet(false, true)) {
                if (ownerJob == null || currentJob === ownerJob) {
                    currentJob = null
                }
                if (currentCancelFlag === cancelledByUser) {
                    currentCancelFlag = null
                }
                if (currentReleaseLock === releaseLockFn) {
                    currentReleaseLock = null
                }
                transferInFlight.set(false)
            }
        }

        val initialState = ActiveTransferUiState(
            phase = TransferPhase.PREPARING,
            title = source.name,
            targetLabel = targetStr,
            statusLine = "Preparing source…",
            versionTag = source.activeVersionTag,
            fileName = source.resolvedFileName.takeIf { it.isNotBlank() },
            progressFraction = -1f,
            isFlowRun = false,
            sourceId = source.id.takeIf { it != "share-temp" }
        )

        val launched = scope.launch(start = CoroutineStart.LAZY) {
            val selfJob = coroutineContext[Job]
            try {
                transferMutex.withLock {
                    if (cancelledByUser.get()) return@withLock
                    startOrUpdateServiceIfOwned(selfJob, cancelledByUser, "Streaming ${source.name}", "Preparing → $targetStr")

                    var touchedTarget = false
                    var terminalState: ActiveTransferUiState? = null
                    try {
                        val resolved = resolveSourceStream(source) { transform ->
                            updateOwnedState(selfJob, cancelledByUser, transform)
                        }
                        val activeSource = resolved.updatedSource
                        val totalBytes = resolved.totalBytes
                        val opener = resolved.opener
                        val sentVersion = activeSource.activeVersionTag
                        val sentFileName = activeSource.resolvedFileName.takeIf { it.isNotBlank() }
                        updateOwnedState(selfJob, cancelledByUser) { it.copy(versionTag = sentVersion, fileName = sentFileName) }

                        touchedTarget = true
                        val eventFlow = if (advancedOptions.protocol == TransportProtocol.UDP) {
                            udpSender.sendStream(
                                config = UdpSendConfig(
                                    host = endpoint.host,
                                    port = endpoint.port,
                                    interPacketDelayMs = advancedOptions.chunkDelayMs,
                                    readReplyTimeoutMs = replyTimeoutMs,
                                    bindToWifiLan = endpoint.bindToWifiLan,
                                    ipFamily = advancedOptions.ipFamily,
                                    sourceAddress = advancedOptions.sourceAddress,
                                    sourcePort = advancedOptions.sourcePort
                                ),
                                totalBytes = totalBytes,
                                openInputStream = opener
                            )
                        } else {
                            val config = TcpSendConfig(
                                host = endpoint.host,
                                port = endpoint.port,
                                connectTimeoutMs = advancedOptions.connectTimeoutMs,
                                halfCloseOnEof = halfClose,
                                readReplyTimeoutMs = replyTimeoutMs,
                                waitForPortTimeoutSec = waitSec,
                                bindToWifiLan = endpoint.bindToWifiLan,
                                ipFamily = advancedOptions.ipFamily,
                                sourceAddress = advancedOptions.sourceAddress,
                                sourcePort = advancedOptions.sourcePort,
                                chunkDelayMs = advancedOptions.chunkDelayMs,
                                tlsConfig = advancedOptions.tlsConfig,
                                proxyConfig = advancedOptions.proxyConfig
                            )
                            sender.sendStream(config, totalBytes, opener)
                        }

                        var lastCompleted: TransferEvent.Completed? = null
                        var lastFailure: TransferEvent.Failed? = null

                        eventFlow.collect { ev ->
                            when (ev) {
                                is TransferEvent.WaitingForPort -> {
                                    val frac = if (ev.timeoutMs > 0) (ev.elapsedMs.toFloat() / ev.timeoutMs).coerceIn(0f, 1f) else -1f
                                    val detail = "Waiting for $targetStr (attempt #${ev.attempt})…"
                                    updateOwnedState(selfJob, cancelledByUser) {
                                        it.copy(
                                            phase = TransferPhase.WAITING_FOR_PORT,
                                            statusLine = detail,
                                            versionTag = sentVersion,
                                            fileName = sentFileName,
                                            progressFraction = frac
                                        )
                                    }
                                    startOrUpdateServiceIfOwned(selfJob, cancelledByUser, "Waiting for port", detail)
                                }
                                is TransferEvent.Connecting -> {
                                    updateOwnedState(selfJob, cancelledByUser) {
                                        it.copy(
                                            phase = TransferPhase.PREPARING,
                                            statusLine = "Connecting to $targetStr…",
                                            versionTag = sentVersion,
                                            fileName = sentFileName,
                                            progressFraction = -1f
                                        )
                                    }
                                }
                                is TransferEvent.Streaming -> {
                                    val pct = if (ev.fraction >= 0f) (ev.fraction * 100).toInt() else -1
                                    val speed = HexCodec.formatSpeedReadable(ev.bytesPerSec)
                                    val bytesTxt = if (ev.totalBytes > 0) {
                                        "${HexCodec.formatBytesReadable(ev.bytesSent)} / ${HexCodec.formatBytesReadable(ev.totalBytes)}"
                                    } else {
                                        HexCodec.formatBytesReadable(ev.bytesSent)
                                    }
                                    updateOwnedState(selfJob, cancelledByUser) {
                                        it.copy(
                                            phase = TransferPhase.STREAMING,
                                            statusLine = "Streaming to $targetStr",
                                            versionTag = sentVersion,
                                            fileName = sentFileName,
                                            progressFraction = ev.fraction,
                                            speedLabel = speed,
                                            bytesLabel = bytesTxt
                                        )
                                    }
                                    startOrUpdateServiceIfOwned(selfJob, cancelledByUser, "Streaming ${activeSource.name}", "$bytesTxt • $speed", pct)
                                }
                                is TransferEvent.WaitingReply -> {
                                    updateOwnedState(selfJob, cancelledByUser) { it.copy(statusLine = "EOF sent (half-closed) • awaiting reply…", progressFraction = 1f) }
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
                            repository.recordHistory(
                                TransferHistoryEntity(
                                    direction = TransferDirection.SEND_FILE.name,
                                    title = activeSource.name,
                                    host = endpoint.host,
                                    port = endpoint.port,
                                    bytesTransferred = 0L,
                                    durationMs = 0L,
                                    sourceId = activeSource.id.takeIf { it != "share-temp" },
                                    endpointId = endpoint.id,
                                    succeeded = false,
                                    errorMessage = fullMsg,
                                    versionTag = sentVersion
                                )
                            )
                            terminalState = _state.value.copy(
                                phase = TransferPhase.FAILED,
                                statusLine = "Transfer failed",
                                errorDetail = fullMsg
                            )
                        } else if (done != null) {
                            val replyUtf8 = if (done.replyBytes.isNotEmpty()) done.replyBytes.toString(Charsets.UTF_8) else null
                            val replyHex = if (done.replyBytes.isNotEmpty()) HexCodec.encode(done.replyBytes) else null
                            // Only refresh stored hash/size for mutable local SAF files; never silently
                            // overwrite pinned hashes belonging to GITHUB_RELEASE or HTTPS_URL sources.
                            if (activeSource.id != "share-temp" &&
                                activeSource.kindEnum() == BinarySourceKind.LOCAL_SAF &&
                                (activeSource.sha256Hex != done.sha256Hex || activeSource.sizeBytes != done.bytesSent)
                            ) {
                                repository.saveBinarySource(
                                    activeSource.copy(
                                        sha256Hex = done.sha256Hex,
                                        sizeBytes = done.bytesSent,
                                        updatedAtMs = System.currentTimeMillis()
                                    )
                                )
                            }
                            repository.recordHistory(
                                TransferHistoryEntity(
                                    direction = TransferDirection.SEND_FILE.name,
                                    title = activeSource.name,
                                    host = endpoint.host,
                                    port = endpoint.port,
                                    bytesTransferred = done.bytesSent,
                                    durationMs = done.durationMs,
                                    sha256Hex = done.sha256Hex,
                                    replyPreview = replyUtf8?.take(512),
                                    sourceId = activeSource.id.takeIf { it != "share-temp" },
                                    endpointId = endpoint.id,
                                    succeeded = true,
                                    versionTag = sentVersion
                                )
                            )
                            repository.incrementSuccessfulFileSends()
                            val completionId = completionSeq.incrementAndGet()
                            terminalState = _state.value.copy(
                                phase = TransferPhase.COMPLETED,
                                statusLine = "Sent ${HexCodec.formatBytesReadable(done.bytesSent)} in ${done.durationMs} ms",
                                progressFraction = 1f,
                                bytesLabel = HexCodec.formatBytesReadable(done.bytesSent),
                                sha256Hex = done.sha256Hex,
                                peerCertSha256 = done.peerCertSha256,
                                versionTag = sentVersion,
                                fileName = sentFileName,
                                replyPreviewUtf8 = replyUtf8,
                                replyPreviewHex = replyHex,
                                isFlowRun = false,
                                flowId = null,
                                sourceId = activeSource.id.takeIf { it != "share-temp" },
                                completionEventId = completionId
                            )
                        } else {
                            terminalState = _state.value.copy(
                                phase = TransferPhase.FAILED,
                                statusLine = "Transfer ended unexpectedly",
                                errorDetail = "Stream closed without a completion or error event."
                            )
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        val msg = t.message ?: t.javaClass.simpleName
                        terminalState = _state.value.copy(
                            phase = TransferPhase.FAILED,
                            statusLine = "Preparation failed",
                            errorDetail = msg
                        )
                    } finally {
                        if (touchedTarget) {
                            // Give single-threaded listeners / newly spawned payloads a quiet settle window
                            // before automatic background reachability probes touch this host:port again.
                            targetGate.markSettling(endpoint.host, endpoint.port)
                        }
                        val stillOwner = currentJob === selfJob && !cancelledByUser.get()
                        if (stillOwner) {
                            TransferForegroundService.stop(appContext)
                        }
                        releaseFlightLock(selfJob)
                        if (stillOwner) {
                            terminalState?.let { next ->
                                _state.update { cur -> if (cancelledByUser.get()) cur else next }
                            }
                        }
                    }
                }
            } finally {
                releaseFlightLock(selfJob)
            }
        }
        releaseLockFn = { releaseFlightLock(launched) }
        // Trap: CoroutineStart.LAZY jobs cancelled before starting never run their body or finally
        // block. Attaching invokeOnCompletion guarantees transferInFlight can never deadlock.
        launched.invokeOnCompletion { releaseFlightLock(launched) }
        currentCancelFlag = cancelledByUser
        currentReleaseLock = releaseLockFn
        currentJob = launched
        // Publish PREPARING synchronously before launch so immediate cancelActive() always sees
        // an active state and transitions cleanly to "Cancelled".
        _state.value = initialState
        launched.start()
        return true
    }

    fun sendSharedUri(
        endpoint: EndpointEntity,
        uri: Uri,
        displayName: String,
        sizeBytes: Long,
        overrideWaitForPortSec: Int? = null,
        overrideHalfClose: Boolean? = null,
        overrideReadReplyMs: Int? = null
    ): Boolean {
        val tempSource = BinarySourceEntity(
            id = "share-temp",
            name = displayName,
            kind = BinarySourceKind.LOCAL_SAF.name,
            uriOrUrl = uri.toString(),
            resolvedFileName = displayName,
            sizeBytes = sizeBytes
        )
        return sendBinarySource(
            endpoint = endpoint,
            source = tempSource,
            overrideWaitForPortSec = overrideWaitForPortSec,
            overrideHalfClose = overrideHalfClose,
            advancedOptions = StreamSendOptions(readReplyTimeoutMs = overrideReadReplyMs)
        )
    }

    fun runFlow(
        flowWithSteps: FlowWithSteps,
        endpoints: List<EndpointEntity>,
        sources: List<BinarySourceEntity>,
        fallbackEndpoint: EndpointEntity?,
        overrideReadReplyMs: Int? = null
    ): Boolean {
        if (!transferInFlight.compareAndSet(false, true)) {
            return false
        }
        val endpointsById = endpoints.associateBy { it.id }
        val sourcesById = sources.associateBy { it.id }

        val cancelledByUser = AtomicBoolean(false)
        val releasedFlag = AtomicBoolean(false)
        var releaseLockFn: (() -> Unit)? = null
        fun releaseFlightLock(ownerJob: Job?) {
            if (releasedFlag.compareAndSet(false, true)) {
                if (ownerJob == null || currentJob === ownerJob) {
                    currentJob = null
                }
                if (currentCancelFlag === cancelledByUser) {
                    currentCancelFlag = null
                }
                if (currentReleaseLock === releaseLockFn) {
                    currentReleaseLock = null
                }
                transferInFlight.set(false)
            }
        }

        val ordered = flowWithSteps.orderedSteps
        val initialFlowState = ActiveTransferUiState(
            phase = TransferPhase.RUNNING_FLOW,
            title = flowWithSteps.flow.name,
            targetLabel = "${ordered.size} steps",
            statusLine = "Preparing flow…",
            flowStepIndex = 0,
            flowTotalSteps = ordered.size,
            isFlowRun = true,
            flowId = flowWithSteps.flow.id,
            completedStepCount = 0,
            completionEventId = 0L
        )

        val launched = scope.launch(start = CoroutineStart.LAZY) {
            val selfJob = coroutineContext[Job]
            try {
                transferMutex.withLock {
                    if (cancelledByUser.get()) return@withLock
                    startOrUpdateServiceIfOwned(selfJob, cancelledByUser, "Flow: ${flowWithSteps.flow.name}", "Preparing…")

                    // Record targets per step and only add to touchedTargets once FlowRunner
                    // actually starts that step, so prep failures never block target probes.
                    val stepTargets = mutableMapOf<Int, Pair<String, Int>>()
                    val touchedTargets = LinkedHashSet<Pair<String, Int>>()
                    val stepFileNames = mutableMapOf<Int, String>()
                    var terminalState: ActiveTransferUiState? = null
                    try {
                        val specs = ordered.mapIndexed { idx, step ->
                            val ep = step.endpointId?.takeIf { it.isNotBlank() }?.let { endpointsById[it] } ?: fallbackEndpoint
                            when (step.stepTypeEnum()) {
                                FlowStepType.WAIT_FOR_PORT -> {
                                    requireNotNull(ep) { "Step ${idx + 1} (Connect) requires an active target" }
                                    stepTargets[idx] = ep.host to ep.port
                                    FlowStepSpec.WaitForPort(
                                        label = "Connect ${ep.host}:${ep.port}",
                                        host = ep.host,
                                        port = ep.port,
                                        timeoutSec = step.timeoutSec.coerceAtLeast(1),
                                        bindToWifiLan = ep.bindToWifiLan
                                    )
                                }
                                FlowStepType.SEND_SOURCE -> {
                                    requireNotNull(ep) { "Step ${idx + 1} (Send File) requires an active target" }
                                    stepTargets[idx] = ep.host to ep.port
                                    val src = step.sourceId?.let { sourcesById[it] }
                                        ?: error("Step ${idx + 1} references missing source '${step.sourceId}'")
                                    val resolved = resolveSourceStream(src) { transform ->
                                        updateOwnedState(selfJob, cancelledByUser, transform)
                                    }
                                    resolved.updatedSource.resolvedFileName.takeIf { it.isNotBlank() }?.let { fn ->
                                        stepFileNames[idx] = fn
                                    }
                                    FlowStepSpec.SendStream(
                                        label = "Send ${src.name}",
                                        config = TcpSendConfig(
                                            host = ep.host,
                                            port = ep.port,
                                            halfCloseOnEof = ep.halfCloseOnEof,
                                            readReplyTimeoutMs = overrideReadReplyMs ?: ep.readReplyTimeoutMs,
                                            bindToWifiLan = ep.bindToWifiLan
                                        ),
                                        totalBytes = resolved.totalBytes,
                                        openInputStream = resolved.opener
                                    )
                                }
                                FlowStepType.DELAY_MS -> {
                                    FlowStepSpec.Delay(
                                        label = "Wait ${NetcatRepository.formatFlowDuration(step.durationMs)}",
                                        durationMs = step.durationMs
                                    )
                                }
                                FlowStepType.SEND_PACKET -> {
                                    requireNotNull(ep) { "Step ${idx + 1} (Send Packet) requires an endpoint" }
                                    stepTargets[idx] = ep.host to ep.port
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

                        val flowStartNs = System.nanoTime()
                        var flowBytesSent = 0L
                        var completedSteps = 0
                        flowRunner.runFlow(specs).collect { ev ->
                            when (ev) {
                                is FlowRunEvent.StepStarted -> {
                                    stepTargets[ev.stepIndex]?.let { touchedTargets += it }
                                    val line = "Step ${ev.stepIndex + 1}/${ev.totalSteps}: ${ev.label}"
                                    updateOwnedState(selfJob, cancelledByUser) {
                                        it.copy(
                                            phase = TransferPhase.RUNNING_FLOW,
                                            statusLine = line,
                                            fileName = stepFileNames[ev.stepIndex] ?: it.fileName,
                                            flowStepIndex = ev.stepIndex,
                                            flowTotalSteps = ev.totalSteps,
                                            progressFraction = -1f
                                        )
                                    }
                                    startOrUpdateServiceIfOwned(selfJob, cancelledByUser, flowWithSteps.flow.name, line)
                                }
                                is FlowRunEvent.StepProgress -> {
                                    val line = "Step ${ev.stepIndex + 1}/${ev.totalSteps} • ${ev.detail}"
                                    updateOwnedState(selfJob, cancelledByUser) {
                                        it.copy(statusLine = line, progressFraction = ev.fraction)
                                    }
                                    val pct = if (ev.fraction >= 0f) (ev.fraction * 100).toInt() else -1
                                    startOrUpdateServiceIfOwned(selfJob, cancelledByUser, flowWithSteps.flow.name, line, pct)
                                }
                                is FlowRunEvent.StepCompleted -> {
                                    flowBytesSent += ev.result.bytesTransferred
                                    completedSteps++
                                    val doneCount = completedSteps
                                    updateOwnedState(selfJob, cancelledByUser) {
                                        it.copy(
                                            sha256Hex = ev.result.sha256Hex ?: it.sha256Hex,
                                            bytesLabel = if (flowBytesSent > 0L) HexCodec.formatBytesReadable(flowBytesSent) else it.bytesLabel,
                                            completedStepCount = doneCount
                                        )
                                    }
                                }
                                is FlowRunEvent.FlowCompleted -> {
                                    val lastSha = ev.results.lastOrNull { it.sha256Hex != null }?.sha256Hex
                                    val totalBytes = ev.results.sumOf { it.bytesTransferred }
                                    val bytesTxt = if (totalBytes > 0L) HexCodec.formatBytesReadable(totalBytes) else ""
                                    val statusSuffix = if (bytesTxt.isNotEmpty()) " • $bytesTxt" else ""
                                    repository.recordHistory(
                                        TransferHistoryEntity(
                                            direction = TransferDirection.RUN_FLOW.name,
                                            title = flowWithSteps.flow.name,
                                            host = fallbackEndpoint?.host ?: "flow",
                                            port = fallbackEndpoint?.port ?: 0,
                                            bytesTransferred = totalBytes,
                                            durationMs = ev.totalDurationMs,
                                            sha256Hex = lastSha,
                                            succeeded = true
                                        )
                                    )
                                    repository.incrementSuccessfulFlowRuns()
                                    val completionId = completionSeq.incrementAndGet()
                                    terminalState = _state.value.copy(
                                        phase = TransferPhase.COMPLETED,
                                        statusLine = "Completed ${ev.results.size} steps in ${ev.totalDurationMs} ms$statusSuffix",
                                        progressFraction = 1f,
                                        bytesLabel = bytesTxt,
                                        sha256Hex = lastSha,
                                        isFlowRun = true,
                                        flowId = flowWithSteps.flow.id,
                                        completedStepCount = ev.results.size,
                                        completionEventId = completionId
                                    )
                                }
                                is FlowRunEvent.FlowFailed -> {
                                    val elapsedMs = ((System.nanoTime() - flowStartNs) / 1_000_000L).coerceAtLeast(1L)
                                    repository.recordHistory(
                                        TransferHistoryEntity(
                                            direction = TransferDirection.RUN_FLOW.name,
                                            title = flowWithSteps.flow.name,
                                            host = fallbackEndpoint?.host ?: "flow",
                                            port = fallbackEndpoint?.port ?: 0,
                                            bytesTransferred = flowBytesSent,
                                            durationMs = elapsedMs,
                                            succeeded = false,
                                            errorMessage = ev.message
                                        )
                                    )
                                    terminalState = _state.value.copy(
                                        phase = TransferPhase.FAILED,
                                        statusLine = "Failed at step ${ev.stepIndex + 1}: ${ev.label}",
                                        errorDetail = ev.message
                                    )
                                }
                            }
                        }
                        if (terminalState == null) {
                            terminalState = _state.value.copy(
                                phase = TransferPhase.FAILED,
                                statusLine = "Flow ended unexpectedly",
                                errorDetail = "Flow closed without a completion or error event."
                            )
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        terminalState = _state.value.copy(
                            phase = TransferPhase.FAILED,
                            statusLine = "Flow preparation failed",
                            errorDetail = t.message
                        )
                    } finally {
                        for ((host, port) in touchedTargets) {
                            targetGate.markSettling(host, port)
                        }
                        val stillOwner = currentJob === selfJob && !cancelledByUser.get()
                        if (stillOwner) {
                            TransferForegroundService.stop(appContext)
                        }
                        releaseFlightLock(selfJob)
                        if (stillOwner) {
                            terminalState?.let { next ->
                                _state.update { cur -> if (cancelledByUser.get()) cur else next }
                            }
                        }
                    }
                }
            } finally {
                releaseFlightLock(selfJob)
            }
        }
        releaseLockFn = { releaseFlightLock(launched) }
        launched.invokeOnCompletion { releaseFlightLock(launched) }
        currentCancelFlag = cancelledByUser
        currentReleaseLock = releaseLockFn
        currentJob = launched
        _state.value = initialFlowState
        launched.start()
        return true
    }

    private data class ResolvedStream(
        val updatedSource: BinarySourceEntity,
        val totalBytes: Long,
        val opener: () -> java.io.InputStream
    )

    private suspend fun resolveSourceStream(
        source: BinarySourceEntity,
        updateState: ((ActiveTransferUiState) -> ActiveTransferUiState) -> Unit
    ): ResolvedStream {
        return when (source.kindEnum()) {
            BinarySourceKind.LOCAL_SAF -> {
                val uri = Uri.parse(source.uriOrUrl)
                // Trap: verify the SAF URI can actually be opened BEFORE RawTcpFileSender opens a
                // TCP connection to a single-shot target port (like PS5 9021), otherwise a revoked
                // permission or deleted file would consume the target listener with 0 bytes!
                try {
                    val probe = appContext.contentResolver.openInputStream(uri)
                        ?: throw IOException("Unable to open local SAF file '${source.name}'. Please re-select the file.")
                    probe.close()
                } catch (e: IOException) {
                    throw e
                } catch (e: Throwable) {
                    throw IOException("Unable to open local SAF file '${source.name}': ${e.message ?: e.javaClass.simpleName}", e)
                }
                val meta = NetcatRepository.inspectSafUri(appContext, uri)
                val size = if (meta.sizeBytes > 0) meta.sizeBytes else source.sizeBytes
                ResolvedStream(source, size) {
                    appContext.contentResolver.openInputStream(uri)
                        ?: throw IOException("Unable to open local SAF file '${source.name}'. Please re-select the file.")
                }
            }
            BinarySourceKind.GITHUB_RELEASE, BinarySourceKind.HTTPS_URL -> {
                val hasCached = source.cachedBlobPath?.let { File(it) }?.let { it.isFile && it.length() > 0L } == true
                if (!hasCached) {
                    updateState {
                        it.copy(statusLine = "Downloading ${source.activeVersionTag ?: "latest"} (${source.uriOrUrl})…")
                    }
                }
                val (updated, blobFile) = versionManager.ensurePinnedBlobReady(source) { read, total ->
                    val frac = if (total > 0L) (read.toFloat() / total.toFloat()).coerceIn(0f, 1f) else -1f
                    updateState {
                        it.copy(
                            statusLine = "Downloading ${source.name} (${HexCodec.formatBytesReadable(read)})…",
                            progressFraction = frac
                        )
                    }
                }
                ResolvedStream(updated, blobFile.length()) { FileInputStream(blobFile) }
            }
        }
    }
}
