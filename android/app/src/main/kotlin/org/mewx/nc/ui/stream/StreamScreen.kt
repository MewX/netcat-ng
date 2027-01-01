package org.mewx.nc.ui.stream

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.mewx.nc.AppContainer
import org.mewx.nc.DEFAULT_TCP_PORT
import org.mewx.nc.R
import org.mewx.nc.data.AssetSelectionPromptReason
import org.mewx.nc.data.BinarySourceLifecycleState
import org.mewx.nc.data.MultiplePayloadAssetsException
import org.mewx.nc.data.NetcatRepository
import org.mewx.nc.data.RemoteSourceVersionManager
import org.mewx.nc.data.UpdateCheckOutcome
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.FlowEntity
import org.mewx.nc.data.db.FlowStepEntity
import org.mewx.nc.data.db.FlowStepType
import org.mewx.nc.data.db.FlowWithSteps
import org.mewx.nc.data.prefs.AppPreferencesStore
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.data.prefs.WorkspaceMode
import org.mewx.nc.data.preset.PresetPackCodec
import org.mewx.nc.data.preset.PresetPackV1
import org.mewx.nc.engine.DefaultRemoteSourceFetcher
import org.mewx.nc.engine.GithubReleaseSummary
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.IpAddressFamily
import org.mewx.nc.engine.NetcatCommandFormatter
import org.mewx.nc.engine.ProbeResult
import org.mewx.nc.engine.ProxyConfig
import org.mewx.nc.engine.ProxyProtocol
import org.mewx.nc.engine.TlsConfig
import org.mewx.nc.engine.TransportProtocol
import org.mewx.nc.flavor.FlavorPresetCatalog
import org.mewx.nc.flavor.findActivity
import org.mewx.nc.ui.NetcatTestTags
import org.mewx.nc.ui.components.EndpointEditorDialog
import org.mewx.nc.ui.components.EndpointOctetBadge
import org.mewx.nc.ui.components.FlowStatusSeal
import org.mewx.nc.ui.components.FlowStepProgressRail
import org.mewx.nc.ui.components.FlowTrackSlot
import org.mewx.nc.ui.components.SingleFileStatusSeal
import org.mewx.nc.ui.components.SingleFileTrackSlot
import org.mewx.nc.ui.components.IpFamilySelectorRow
import org.mewx.nc.ui.components.NetcatBrandLogo
import org.mewx.nc.ui.components.NetcatBrandTopBar
import org.mewx.nc.ui.components.NetcatConnectedButtonGroup
import org.mewx.nc.ui.components.PasteNcCommandDialog
import org.mewx.nc.ui.components.PresetPackHelpButton
import org.mewx.nc.ui.components.ProxyConfigFields
import org.mewx.nc.ui.components.TargetProbeStatus
import org.mewx.nc.ui.components.TooltipIconButton
import org.mewx.nc.ui.components.formatEndpointTitle
import org.mewx.nc.ui.hosts.LanDiscoveryBottomSheet
import org.mewx.nc.ui.theme.LocalNetcatExtendedColors
import org.mewx.nc.ui.theme.MonoTelemetryStyle
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StreamScreen(
    container: AppContainer,
    settings: AppSettingsState,
    onOpenSettings: () -> Unit,
    onImportPresetPack: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
    hasExternalOverlay: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val extended = LocalNetcatExtendedColors.current

    val endpoints by container.endpointsState.collectAsState()
    val sources by container.binarySourcesState.collectAsState()
    val flows by container.flowsState.collectAsState()
    val lanStatus by container.networkBinder.status.collectAsState()
    val activeTransfer by container.transferCoordinator.state.collectAsState()
    val activeDownloads by container.transferCoordinator.activeDownloads.collectAsState()
    val isCheckingUpdates by container.transferCoordinator.isCheckingUpdates.collectAsState()
    val cachedTargetProbes by container.cachedTargetProbes.collectAsState()

    val sourcesById = remember(sources) { sources.associateBy { it.id } }
    val activeEndpoint = remember(endpoints, settings.selectedEndpointId) {
        endpoints.firstOrNull { it.id == settings.selectedEndpointId } ?: endpoints.firstOrNull()
    }
    val defaultHostPrefix = remember(lanStatus.localIpv4) {
        lanStatus.localIpv4?.substringBeforeLast('.')?.plus(".") ?: "192.168.1."
    }

    var showDiscoverySheet by remember { mutableStateOf(false) }
    var showTargetSwitcherSheet by remember { mutableStateOf(false) }
    var showEndpointEditorDialog by remember { mutableStateOf(false) }
    var editingEndpoint by remember { mutableStateOf<EndpointEntity?>(null) }
    var showAddMenuSheet by remember { mutableStateOf(false) }
    var showCommunityPresetSheet by remember { mutableStateOf(false) }
    var showGithubPickerSheet by remember { mutableStateOf(false) }
    var githubPickerTargetSourceId by remember { mutableStateOf<String?>(null) }
    var githubPickerPreloadedReleases by remember { mutableStateOf<List<GithubReleaseSummary>?>(null) }
    var githubPickerFocusTag by remember { mutableStateOf<String?>(null) }
    var githubPickerPromptReason by remember { mutableStateOf<AssetSelectionPromptReason?>(null) }
    var editingSimpleSource by remember { mutableStateOf<BinarySourceEntity?>(null) }
    var showHttpsDialog by remember { mutableStateOf(false) }
    var showFlowEditorSheet by remember { mutableStateOf(false) }
    var editingFlow by remember { mutableStateOf<FlowWithSteps?>(null) }
    var flowInitialSourceIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var showNcOptionsDialog by remember { mutableStateOf(false) }
    var showPasteNcDialog by remember { mutableStateOf(false) }
    var backupPendingSource by remember { mutableStateOf<BinarySourceEntity?>(null) }
    var pendingClearCacheSource by remember { mutableStateOf<BinarySourceEntity?>(null) }

    // Batch management mode for Files & ELF Library (Back exits selection mode first)
    var selectionMode by remember { mutableStateOf(false) }
    val selectedSourceIds = remember { mutableStateListOf<String>() }
    var pendingDeleteSourceIds by remember { mutableStateOf<List<String>?>(null) }

    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedSourceIds.clear()
    }

    LaunchedEffect(sources) {
        val validIds = sources.map { it.id }.toSet()
        selectedSourceIds.removeAll { it !in validIds }
        if (sources.isEmpty() && selectionMode) {
            selectionMode = false
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val src = backupPendingSource
        backupPendingSource = null
        if (uri != null && src != null) {
            scope.launch {
                val res = container.transferCoordinator.exportLocalCopy(src, uri)
                val msg = res.fold(
                    onSuccess = { context.getString(R.string.toast_backup_exported, src.resolvedFileName.ifBlank { src.name }) },
                    onFailure = { context.getString(R.string.toast_backup_failed, it.message.orEmpty()) }
                )
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    var waitForPortOverrideSec by remember(settings.defaultWaitForPortSec) { mutableIntStateOf(settings.defaultWaitForPortSec) }
    var halfCloseOverride by remember(settings.defaultHalfCloseOnEof) { mutableStateOf(settings.defaultHalfCloseOnEof) }
    var protocolOverride by remember { mutableStateOf(TransportProtocol.TCP) }
    var ipFamilyOverride by remember { mutableStateOf(IpAddressFamily.AUTO) }
    var connectTimeoutSecOverride by remember { mutableIntStateOf(5) }
    var replyTimeoutMsOverride by remember(settings.defaultReadReplyMs) { mutableIntStateOf(settings.defaultReadReplyMs) }
    var tlsEnabledOverride by remember { mutableStateOf(false) }
    var tlsVerifyOverride by remember { mutableStateOf(true) }
    var proxyProtocolOverride by remember { mutableStateOf(ProxyProtocol.SOCKS5) }
    var proxyEndpointOverride by remember { mutableStateOf("") }
    var showReplyAsHex by remember { mutableStateOf(false) }

    // Passive-by-default reachability status (NetCat GUI / nc -q0 compatible):
    // When autoProbeTargetOnResume is false (default), StreamScreen NEVER opens unsolicited
    // 0-byte TCP connections to the target; status reflects last known state / completed sends
    // until the user explicitly taps Check / Re-check.
    val activeEndpointKey = activeEndpoint?.let { AppContainer.endpointProbeKey(it) }
    val cachedProbe = activeEndpointKey?.let { cachedTargetProbes[it] }
    var probeStatus by remember(activeEndpointKey) {
        val initial = cachedProbe?.status
            ?: activeEndpoint?.lastRttMs?.let { TargetProbeStatus.Connected(it) }
            ?: if (settings.autoProbeTargetOnResume) TargetProbeStatus.Checking else TargetProbeStatus.Standby
        mutableStateOf<TargetProbeStatus>(initial)
    }
    var manualProbeNonce by remember { mutableIntStateOf(0) }
    var lastHandledManualNonce by remember(activeEndpointKey) { mutableIntStateOf(0) }
    val isTransferActive by rememberUpdatedState(activeTransfer.isActive)
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(
        activeEndpointKey,
        lanStatus.localIpv4,
        manualProbeNonce,
        settings.autoProbeTargetOnResume,
        lifecycleOwner
    ) {
        val ep = activeEndpoint ?: return@LaunchedEffect
        val key = activeEndpointKey ?: return@LaunchedEffect
        val isManualTrigger = manualProbeNonce != lastHandledManualNonce
        lastHandledManualNonce = manualProbeNonce

        if (!isManualTrigger && !settings.autoProbeTargetOnResume) {
            val latestCached = container.cachedTargetProbes.value[key]
            if (latestCached != null && probeStatus != latestCached.status) {
                probeStatus = latestCached.status
            } else if (latestCached == null && probeStatus == TargetProbeStatus.Checking) {
                probeStatus = ep.lastRttMs?.let { TargetProbeStatus.Connected(it) } ?: TargetProbeStatus.Standby
            }
            return@LaunchedEffect
        }

        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var isFirstLoop = true
            while (true) {
                if (isTransferActive || container.targetGate.isTargetBusy(ep.host, ep.port)) {
                    if (isManualTrigger && !settings.autoProbeTargetOnResume) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.toast_transfer_already_active),
                            Toast.LENGTH_SHORT
                        ).show()
                        break
                    }
                    delay(2_000)
                    continue
                }
                if (!(isManualTrigger && isFirstLoop)) {
                    val settleRemainingMs = container.targetGate.remainingSettleMs(ep.host, ep.port)
                    if (settleRemainingMs > 0L) {
                        delay(settleRemainingMs.coerceAtMost(15_000L))
                        continue
                    }
                }
                val latestCached = container.cachedTargetProbes.value[key]
                if (isFirstLoop) {
                    isFirstLoop = false
                    if (isManualTrigger) {
                        probeStatus = TargetProbeStatus.Checking
                    } else if (latestCached != null) {
                        // Sync to cached status without flashing Checking; wait before re-probing if still fresh
                        if (probeStatus != latestCached.status) {
                            probeStatus = latestCached.status
                        }
                        if (!AppContainer.shouldRunImmediateBackgroundProbe(latestCached, System.currentTimeMillis())) {
                            if (latestCached.status is TargetProbeStatus.Connected) {
                                break
                            }
                            val remaining = (AppContainer.PROBE_CACHE_TTL_MS - (System.currentTimeMillis() - latestCached.checkedAtMs))
                                .coerceIn(1_000L, 15_000L)
                            delay(remaining)
                            continue
                        }
                    }
                }
                val res = container.lanDiscovery.pingEndpoint(
                    host = ep.host,
                    port = ep.port,
                    timeoutMs = 1_200,
                    bindToWifiLan = ep.bindToWifiLan
                )
                when (res) {
                    is ProbeResult.Reachable -> {
                        if (ep.lastRttMs != res.rttMs) {
                            container.repository.updateEndpointRtt(ep.id, res.rttMs)
                        }
                        val next = TargetProbeStatus.Connected(res.rttMs)
                        container.recordTargetProbe(key, next)
                        if (probeStatus != next) {
                            probeStatus = next
                        }
                        break
                    }
                    is ProbeResult.Unreachable -> {
                        if (ep.lastRttMs != null) {
                            container.repository.updateEndpointRtt(ep.id, null)
                        }
                        val next = TargetProbeStatus.NotAnswering(reason = res.reason)
                        container.recordTargetProbe(key, next)
                        if (probeStatus !is TargetProbeStatus.NotAnswering) {
                            probeStatus = next
                        }
                        if (!settings.autoProbeTargetOnResume) {
                            break
                        }
                        delay(15_000)
                    }
                }
            }
        }
    }

    val hasBlockingUiOverlay = hasExternalOverlay ||
        selectionMode ||
        showDiscoverySheet ||
        showTargetSwitcherSheet ||
        showEndpointEditorDialog ||
        showAddMenuSheet ||
        showCommunityPresetSheet ||
        showGithubPickerSheet ||
        editingSimpleSource != null ||
        showHttpsDialog ||
        showFlowEditorSheet ||
        showNcOptionsDialog ||
        showPasteNcDialog ||
        pendingClearCacheSource != null ||
        pendingDeleteSourceIds != null
    val hasBlockingUiOverlayState by rememberUpdatedState(hasBlockingUiOverlay)
    val latestTransferState by rememberUpdatedState(activeTransfer)

    // Strict, policy-compliant Play Store In-App Review trigger:
    // - Fires ONLY on the `play` flavor when installed from Google Play (`com.android.vending`),
    //   online, >= 48h after first launch, >= 2 successful Flows OR >= 5 successful single-file sends,
    //   respecting 90-day cooldown and 2x lifetime cap.
    // - Waits calmly after completion so Flow / single-file MD3e motion finishes first; cancels
    //   immediately if the user re-triggers a Flow, starts any transfer, dismisses the card, or
    //   opens any sheet/dialog.
    // - Captures immutable key snapshots (`reviewTransferPhase`, `reviewCompletionId`) so an
    //   earlier PREPARING/STREAMING effect resuming after a sub-frame LAN send can NEVER read
    //   the delegated `activeTransfer` state and prematurely steal `consumeReviewEvaluation`.
    val reviewTransferPhase = activeTransfer.phase
    val reviewCompletionId = activeTransfer.completionEventId
    LaunchedEffect(reviewTransferPhase, reviewCompletionId, lifecycleOwner) {
        if (reviewTransferPhase != TransferPhase.COMPLETED) return@LaunchedEffect
        if (reviewCompletionId <= 0L) return@LaunchedEffect
        if (!container.playReviewGateway.isPlayDistribution) return@LaunchedEffect
        if (!container.transferCoordinator.consumeReviewEvaluation(reviewCompletionId)) return@LaunchedEffect

        val settleDelay = container.reviewSettleDelayMs
        if (settleDelay > 0L) {
            delay(settleDelay)
        }

        if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
        val liveTransfer = latestTransferState
        if (liveTransfer.phase != TransferPhase.COMPLETED || liveTransfer.completionEventId != reviewCompletionId) {
            return@LaunchedEffect
        }
        if (hasBlockingUiOverlayState) return@LaunchedEffect
        val activity = context.findActivity() ?: return@LaunchedEffect
        if (activity.isFinishing || activity.isDestroyed) return@LaunchedEffect

        val installedFromPlay = container.playReviewGateway.isInstalledFromPlayStore(context)
        val online = container.hasInternetCheck(context)
        val freshSettings = container.repository.settings.first()
        val nowMs = container.clockMs()
        val eligible = AppPreferencesStore.shouldTriggerPlayReviewPrompt(
            isPlayFlavor = container.playReviewGateway.isPlayDistribution,
            installedFromPlayStore = installedFromPlay,
            hasInternet = online,
            successfulFlowRuns = freshSettings.successfulFlowRunsCount,
            successfulFileSends = freshSettings.successfulFileSendsCount,
            firstInstallSeenMs = freshSettings.firstInstallSeenMs,
            lastPromptMs = freshSettings.reviewPromptLastShownMs,
            promptCount = freshSettings.reviewPromptCount,
            nowMs = nowMs
        )
        if (!eligible) return@LaunchedEffect
        if (!container.transferCoordinator.tryClaimSessionReviewSlot()) return@LaunchedEffect

        container.repository.recordReviewPromptAttempt(nowMs)
        container.playReviewGateway.requestAndLaunchReview(activity)
    }

    val transferPhaseForProbe = activeTransfer.phase
    LaunchedEffect(transferPhaseForProbe) {
        when (transferPhaseForProbe) {
            TransferPhase.COMPLETED -> {
                if (probeStatus !is TargetProbeStatus.Connected) {
                    val connected = TargetProbeStatus.Connected(activeEndpoint?.lastRttMs ?: 1L)
                    probeStatus = connected
                    activeEndpointKey?.let { container.recordTargetProbe(it, connected) }
                }
            }
            TransferPhase.FAILED -> {
                // Do not auto-probe immediately after a transfer error so single-threaded listeners
                // are never hit with an extra socket right after a dropped/timed-out connection.
            }
            else -> Unit
        }
    }

    fun resetGithubPickerState() {
        showGithubPickerSheet = false
        githubPickerTargetSourceId = null
        githubPickerPreloadedReleases = null
        githubPickerFocusTag = null
        githubPickerPromptReason = null
    }

    fun openGithubPicker(
        source: BinarySourceEntity?,
        focusTag: String? = null,
        preloaded: List<GithubReleaseSummary>? = null,
        reason: AssetSelectionPromptReason? = null
    ) {
        githubPickerTargetSourceId = source?.id
        githubPickerPreloadedReleases = preloaded
        githubPickerFocusTag = focusTag
        githubPickerPromptReason = reason
        showGithubPickerSheet = true
    }

    fun openGithubPickerForAmbiguous(ex: MultiplePayloadAssetsException) {
        openGithubPicker(
            source = ex.source,
            focusTag = ex.targetRelease.tagName,
            preloaded = ex.preloadedReleases,
            reason = ex.reason
        )
    }

    fun launchExportFile(source: BinarySourceEntity) {
        backupPendingSource = source
        val suggestedName = source.resolvedFileName.ifBlank { "${source.name}.bin" }
        exportBackupLauncher.launch(suggestedName)
    }

    fun performClearCache(source: BinarySourceEntity) {
        container.transferCoordinator.clearLocalCache(source) { res ->
            res.onFailure { err ->
                scope.launch {
                    Toast.makeText(
                        context,
                        context.getString(R.string.toast_refresh_failed, err.message.orEmpty()),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    fun openUrlInBrowser(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(
                context,
                context.getString(R.string.preset_help_open_failed, url),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val githubPickerTargetSource = remember(sources, githubPickerTargetSourceId) {
        githubPickerTargetSourceId?.let { id -> sources.firstOrNull { it.id == id } }
    }

    val safSavePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val added = container.repository.addSafFileSource(uri)
                Toast.makeText(context, context.getString(R.string.toast_added_source, added.name), Toast.LENGTH_SHORT).show()
            }
        }
    }

    val safOneShotPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val ep = activeEndpoint
            if (ep == null) {
                Toast.makeText(context, context.getString(R.string.toast_select_endpoint_first), Toast.LENGTH_SHORT).show()
            } else {
                val meta = NetcatRepository.inspectSafUri(context, uri)
                val started = container.transferCoordinator.sendSharedUri(
                    endpoint = ep,
                    uri = uri,
                    displayName = meta.displayName,
                    sizeBytes = meta.sizeBytes,
                    overrideWaitForPortSec = waitForPortOverrideSec,
                    overrideHalfClose = halfCloseOverride,
                    overrideReadReplyMs = replyTimeoutMsOverride
                )
                if (!started) {
                    Toast.makeText(context, context.getString(R.string.toast_transfer_already_active), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // NetCat GUI / nc -q0 parity: never lock Send behind a mandatory 0-byte reachability probe.
    val canStartDirectSend = activeEndpoint != null && !activeTransfer.isActive
    val hasDownloadedGithubSources = remember(sources) {
        sources.any {
            it.kindEnum() == BinarySourceKind.GITHUB_RELEASE &&
                RemoteSourceVersionManager.hasUsableLocalCopy(it)
        }
    }

    // Silent background auto-check for downloaded GitHub/Forgejo sources (~once per 24h when online).
    // Never overwrites pinned local versions; skips air-gapped offline LANs so the 24h window isn't wasted.
    LaunchedEffect(
        settings.autoCheckUpdatesDaily,
        settings.lastAutoUpdateCheckMs,
        hasDownloadedGithubSources,
        lifecycleOwner
    ) {
        if (!AppPreferencesStore.shouldRunDailyAutoUpdateCheck(
                enabled = settings.autoCheckUpdatesDaily,
                lastCheckMs = settings.lastAutoUpdateCheckMs,
                nowMs = System.currentTimeMillis(),
                hasDownloadedGithubSources = hasDownloadedGithubSources
            )
        ) {
            return@LaunchedEffect
        }
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!hasInternetCapability(context)) return@repeatOnLifecycle
            // Trap: read live binarySourcesState.value rather than the LaunchedEffect closure's
            // stale snapshot so newly downloaded sources are included in the daily batch check.
            container.transferCoordinator.checkUpdatesBatch(container.binarySourcesState.value) { summary ->
                if (summary.checked > 0 && summary.failed < summary.checked) {
                    scope.launch {
                        container.repository.setLastAutoUpdateCheckMs(System.currentTimeMillis())
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            NetcatBrandTopBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        NetcatBrandLogo(modifier = Modifier.testTag("home_brand_logo"))
                        Column {
                            Text(
                                text = stringResource(R.string.app_short_name),
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (lanStatus.isLanConnected) {
                                    "${lanStatus.transportLabel} • ${lanStatus.localIpv4 ?: stringResource(R.string.lan_connected)}"
                                } else {
                                    stringResource(R.string.lan_offline)
                                },
                                style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                                color = if (lanStatus.isLanConnected) extended.onTopBarOnline else extended.onTopBarMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    TooltipIconButton(
                        tooltip = stringResource(R.string.action_settings),
                        icon = Icons.Rounded.Settings,
                        onClick = onOpenSettings
                    )
                }
            )
        },
        bottomBar = {
            if (selectionMode) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 3.dp,
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            enabled = selectedSourceIds.isNotEmpty(),
                            onClick = {
                                val orderedIds = sources
                                    .filter { it.id in selectedSourceIds }
                                    .map { it.id }
                                editingFlow = null
                                flowInitialSourceIds = orderedIds
                                selectionMode = false
                                selectedSourceIds.clear()
                                showFlowEditorSheet = true
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.batch_action_create_flow), maxLines = 1, softWrap = false)
                        }
                        Button(
                            enabled = selectedSourceIds.isNotEmpty(),
                            onClick = { pendingDeleteSourceIds = selectedSourceIds.toList() },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.batch_action_delete, selectedSourceIds.size),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            if (!selectionMode) {
                ExtendedFloatingActionButton(
                    onClick = { showAddMenuSheet = true },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.send_add_fab)) },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.testTag(NetcatTestTags.STREAM_ADD_FAB)
                )
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val horizontalPad = ((maxWidth - 760.dp) / 2).coerceAtLeast(16.dp)
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = horizontalPad, end = horizontalPad, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            // 1. Compact Target Zone (Inline first-run setup OR single sleek target pill)
            item(key = "target-zone") {
                if (activeEndpoint == null) {
                    InlineFirstTargetCard(
                        initialHostPrefix = defaultHostPrefix,
                        onScanLan = { showDiscoverySheet = true },
                        onSave = { host, port ->
                            scope.launch {
                                val ep = EndpointEntity(
                                    id = "ep-${UUID.randomUUID()}",
                                    name = "$host:$port",
                                    host = host,
                                    port = port,
                                    bindToWifiLan = settings.defaultBindToWifiLan,
                                    halfCloseOnEof = settings.defaultHalfCloseOnEof,
                                    readReplyTimeoutMs = settings.defaultReadReplyMs,
                                    waitForPortTimeoutSec = settings.defaultWaitForPortSec
                                )
                                container.repository.saveEndpoint(ep)
                                container.repository.setSelectedEndpointId(ep.id)
                            }
                        }
                    )
                } else {
                    CompactTargetBar(
                        endpoint = activeEndpoint,
                        probeStatus = probeStatus,
                        autoWaitEnabled = waitForPortOverrideSec > 0,
                        isTransferActive = activeTransfer.isActive,
                        onEditTarget = {
                            editingEndpoint = activeEndpoint
                            showEndpointEditorDialog = true
                        },
                        onOpenSwitcher = { showTargetSwitcherSheet = true },
                        onRetryProbe = { manualProbeNonce++ },
                        onToggleAutoWait = {
                            waitForPortOverrideSec = if (waitForPortOverrideSec > 0) 0 else 30
                        }
                    )
                }
            }

            // 1b. Netcat Pro Live CLI Mirror Bar (ONLY in Pro mode when target exists)
            if (settings.workspaceMode == WorkspaceMode.PRO && activeEndpoint != null) {
                item(key = "nc-cli-mirror") {
                    val sampleName = sources.firstOrNull()?.resolvedFileName?.takeIf { it.isNotBlank() }
                        ?: sources.firstOrNull()?.name
                        ?: "file.elf"
                    val ncCmd = NetcatCommandFormatter.formatStreamCommand(
                        host = activeEndpoint.host,
                        port = activeEndpoint.port,
                        fileName = sampleName,
                        protocol = protocolOverride,
                        halfCloseOnEof = halfCloseOverride,
                        connectTimeoutSec = if (connectTimeoutSecOverride != 5) connectTimeoutSecOverride else 0,
                        postEofWaitSec = if (replyTimeoutMsOverride == 0) {
                            0
                        } else {
                            (replyTimeoutMsOverride / 1_000).coerceAtLeast(1)
                        },
                        ipFamily = ipFamilyOverride,
                        tlsEnabled = protocolOverride == TransportProtocol.TCP && tlsEnabledOverride,
                        tlsVerify = tlsVerifyOverride,
                        proxySpec = if (protocolOverride == TransportProtocol.TCP) proxyEndpointOverride.trim().takeIf { it.isNotEmpty() } else null,
                        proxyProtocolFlag = if (protocolOverride == TransportProtocol.TCP && proxyEndpointOverride.isNotBlank()) proxyProtocolOverride.openBsdFlag else null
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                            .clickable { showNcOptionsDialog = true }
                            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "$ $ncCmd",
                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TooltipIconButton(
                            tooltip = stringResource(R.string.action_copy_command),
                            icon = Icons.Rounded.ContentCopy,
                            iconModifier = Modifier.size(16.dp),
                            onClick = {
                                val cm = context.getSystemService(ClipboardManager::class.java)
                                cm.setPrimaryClip(ClipData.newPlainText("nc command", ncCmd))
                                Toast.makeText(context, context.getString(R.string.send_cli_copied), Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }

            // 2. Active Transfer / Flow Progress Hero Card
            if (activeTransfer.phase != TransferPhase.IDLE) {
                item(key = "active-transfer") {
                    ActiveTransferHeroCard(
                        state = activeTransfer,
                        showReplyAsHex = showReplyAsHex,
                        hasConsumedFlowAnimation = { eventId ->
                            container.transferCoordinator.hasConsumedCompletionAnimation(eventId)
                        },
                        onConsumeFlowAnimation = { eventId ->
                            container.transferCoordinator.consumeCompletionAnimation(eventId)
                        },
                        onToggleReplyHex = { showReplyAsHex = !showReplyAsHex },
                        onCopySha = { sha ->
                            val cm = context.getSystemService(ClipboardManager::class.java)
                            cm.setPrimaryClip(ClipData.newPlainText("SHA-256", sha))
                            Toast.makeText(context, context.getString(R.string.toast_sha_copied), Toast.LENGTH_SHORT).show()
                        },
                        onCancel = { container.transferCoordinator.cancelActive() },
                        onDismiss = { container.transferCoordinator.dismissBanner() }
                    )
                }
            }

            // 3. Progressive Flows Section (Hidden when 0 flows & <2 files so first-time UX stays zero-clutter!)
            if (flows.isNotEmpty()) {
                item(key = "flows-header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.stream_quick_flows),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(onClick = {
                            editingFlow = null
                            flowInitialSourceIds = emptyList()
                            showFlowEditorSheet = true
                        }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.stream_new_flow),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                items(flows, key = { "flow-${it.flow.id}" }) { fws ->
                    val isJustCompletedFlow = activeTransfer.isFlowRun &&
                        activeTransfer.phase == TransferPhase.COMPLETED &&
                        activeTransfer.flowId == fws.flow.id
                    FlowCard(
                        flowWithSteps = fws,
                        sourcesById = sourcesById,
                        activeDownloads = activeDownloads,
                        hasActiveEndpoint = activeEndpoint != null,
                        isTransferActive = activeTransfer.isActive,
                        justCompleted = isJustCompletedFlow,
                        onRun = {
                            val started = container.transferCoordinator.runFlow(
                                flowWithSteps = fws,
                                endpoints = endpoints,
                                sources = sources,
                                fallbackEndpoint = activeEndpoint,
                                overrideReadReplyMs = replyTimeoutMsOverride
                            )
                            if (!started) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.toast_transfer_already_active),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onDownloadMissing = { missingSources ->
                            container.transferCoordinator.downloadSources(
                                sources = missingSources,
                                onAmbiguous = { ex ->
                                    scope.launch {
                                        openGithubPickerForAmbiguous(ex)
                                    }
                                }
                            ) { _, fail, firstErr ->
                                if (fail > 0) {
                                    scope.launch {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.toast_refresh_failed, firstErr ?: "$fail failed"),
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            }
                        },
                        onEdit = {
                            editingFlow = fws
                            flowInitialSourceIds = emptyList()
                            showFlowEditorSheet = true
                        },
                        onDelete = {
                            scope.launch { container.repository.deleteFlow(fws.flow.id) }
                        }
                    )
                }
            }

            // 4. Files & ELF Library (The Star of the Screen)
            item(key = "sources-header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectionMode) {
                        Text(
                            text = stringResource(R.string.batch_selected_count, selectedSourceIds.size),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val allSelected = sources.isNotEmpty() && selectedSourceIds.size == sources.size
                            TextButton(onClick = {
                                if (allSelected) {
                                    selectedSourceIds.clear()
                                } else {
                                    selectedSourceIds.clear()
                                    selectedSourceIds.addAll(sources.map { it.id })
                                }
                            }) {
                                Text(
                                    stringResource(
                                        if (allSelected) R.string.action_clear_selection else R.string.action_select_all
                                    )
                                )
                            }
                            TextButton(onClick = {
                                selectionMode = false
                                selectedSourceIds.clear()
                            }) {
                                Text(stringResource(R.string.action_done))
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = stringResource(R.string.send_files_title),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Text(
                                text = stringResource(R.string.stream_sources_saved_count, sources.size),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (hasDownloadedGithubSources) {
                                if (isCheckingUpdates) {
                                    CircularProgressIndicator(
                                        modifier = Modifier
                                            .padding(horizontal = 8.dp)
                                            .size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    TooltipIconButton(
                                        tooltip = stringResource(R.string.action_check_all_updates),
                                        icon = Icons.Rounded.SystemUpdateAlt,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        onClick = {
                                            container.transferCoordinator.checkUpdatesBatch(sources) { summary ->
                                                scope.launch {
                                                    if (summary.checked > 0 && summary.failed < summary.checked) {
                                                        container.repository.setLastAutoUpdateCheckMs(System.currentTimeMillis())
                                                    }
                                                    val msg = when {
                                                        summary.updatesFound > 0 -> context.getString(
                                                            R.string.toast_batch_updates_found,
                                                            summary.updatesFound,
                                                            summary.checked
                                                        )
                                                        summary.alertsFound > 0 -> context.getString(
                                                            R.string.toast_batch_alerts_found,
                                                            summary.alertsFound
                                                        )
                                                        summary.failed > 0 && summary.checked == summary.failed -> context.getString(
                                                            R.string.toast_refresh_failed,
                                                            "${summary.failed} failed"
                                                        )
                                                        else -> context.getString(
                                                            R.string.toast_batch_up_to_date,
                                                            summary.checked
                                                        )
                                                    }
                                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                            if (sources.isNotEmpty()) {
                                TextButton(onClick = {
                                    selectionMode = true
                                    selectedSourceIds.clear()
                                }) {
                                    Text(stringResource(R.string.action_manage))
                                }
                            }
                        }
                    }
                }
            }

            if (sources.isEmpty()) {
                item(key = "sources-empty") {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(stringResource(R.string.stream_no_sources_title), style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = stringResource(R.string.send_no_files_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (FlavorPresetCatalog.isCommunityEdition) {
                                Button(
                                    onClick = { showCommunityPresetSheet = true },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.community_presets_title))
                                }
                            }
                        }
                    }
                }
            } else {
                items(sources, key = { "src-${it.id}" }) { source ->
                    val downloadProgress = activeDownloads[source.id]
                    val isSelected = source.id in selectedSourceIds
                    val isJustCompletedSource = !activeTransfer.isFlowRun &&
                        activeTransfer.phase == TransferPhase.COMPLETED &&
                        activeTransfer.sourceId == source.id
                    BinarySourceCard(
                        source = source,
                        downloadProgress = downloadProgress,
                        canSend = canStartDirectSend,
                        selectionMode = selectionMode,
                        selected = isSelected,
                        justCompleted = isJustCompletedSource,
                        onToggleSelect = {
                            if (isSelected) selectedSourceIds.remove(source.id) else selectedSourceIds.add(source.id)
                        },
                        onEnterSelectionMode = {
                            if (!selectionMode) {
                                selectionMode = true
                                selectedSourceIds.clear()
                                selectedSourceIds.add(source.id)
                            }
                        },
                        onDownload = {
                            container.transferCoordinator.downloadSource(source) { res ->
                                res.onFailure { err ->
                                    scope.launch {
                                        if (err is MultiplePayloadAssetsException) {
                                            openGithubPickerForAmbiguous(err)
                                        } else {
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.toast_refresh_failed, err.message.orEmpty()),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                }
                            }
                        },
                        onSend = {
                            val ep = activeEndpoint
                            if (ep == null) {
                                Toast.makeText(context, context.getString(R.string.toast_select_endpoint_first), Toast.LENGTH_SHORT).show()
                            } else {
                                val parsedProxy = if (settings.workspaceMode == WorkspaceMode.PRO &&
                                    protocolOverride == TransportProtocol.TCP &&
                                    proxyEndpointOverride.isNotBlank()
                                ) {
                                    runCatching { ProxyConfig.parse(proxyEndpointOverride.trim(), proxyProtocolOverride) }.getOrElse { err ->
                                        Toast.makeText(context, err.message ?: "Invalid proxy", Toast.LENGTH_SHORT).show()
                                        return@BinarySourceCard
                                    }
                                } else {
                                    null
                                }
                                val adv = if (settings.workspaceMode == WorkspaceMode.PRO) {
                                    StreamSendOptions(
                                        protocol = protocolOverride,
                                        ipFamily = ipFamilyOverride,
                                        connectTimeoutMs = connectTimeoutSecOverride * 1_000,
                                        readReplyTimeoutMs = replyTimeoutMsOverride,
                                        tlsConfig = if (protocolOverride == TransportProtocol.TCP && tlsEnabledOverride) {
                                            TlsConfig(enabled = true, verifyCertificate = tlsVerifyOverride)
                                        } else {
                                            null
                                        },
                                        proxyConfig = parsedProxy
                                    )
                                } else {
                                    StreamSendOptions(readReplyTimeoutMs = replyTimeoutMsOverride)
                                }
                                val started = container.transferCoordinator.sendBinarySource(
                                    endpoint = ep,
                                    source = source,
                                    overrideWaitForPortSec = waitForPortOverrideSec,
                                    overrideHalfClose = halfCloseOverride,
                                    advancedOptions = adv
                                )
                                if (!started) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.toast_transfer_already_active),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        onOpenUpdatePicker = {
                            openGithubPicker(
                                source = source,
                                focusTag = source.latestAvailableTag
                            )
                        },
                        onOpenAlertReview = {
                            openGithubPicker(
                                source = source,
                                focusTag = if (source.isSameTagBinaryChanged) source.activeVersionTag else null
                            )
                        },
                        onRenameOrEdit = {
                            if (source.kindEnum() == BinarySourceKind.GITHUB_RELEASE) {
                                openGithubPicker(source = source)
                            } else {
                                editingSimpleSource = source
                            }
                        },
                        onCheckUpdate = {
                            container.transferCoordinator.checkForUpdate(source) { res ->
                                scope.launch {
                                    val msg = res.fold(
                                        onSuccess = { outcome -> formatUpdateCheckOutcome(context, source, outcome) },
                                        onFailure = { context.getString(R.string.toast_refresh_failed, it.message.orEmpty()) }
                                    )
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        onViewProject = { projectUrl -> openUrlInBrowser(projectUrl) },
                        onExportFile = { launchExportFile(source) },
                        onClearCache = {
                            if (RemoteSourceVersionManager.isLocalCopyOrphan(source)) {
                                pendingClearCacheSource = source
                            } else {
                                performClearCache(source)
                            }
                        },
                        onDelete = {
                            val affected = NetcatRepository.findFlowsReferencingSources(flows, setOf(source.id))
                            val isOrphan = RemoteSourceVersionManager.isLocalCopyOrphan(source)
                            if (affected.isNotEmpty() || isOrphan) {
                                pendingDeleteSourceIds = listOf(source.id)
                            } else {
                                scope.launch { container.repository.deleteBinarySource(source.id) }
                            }
                        }
                    )
                }

                // Progressive Flow creation hint appears naturally once user has >= 2 files
                if (flows.isEmpty() && sources.size >= 2 && !selectionMode) {
                    item(key = "progressive-flow-chip") {
                        AssistChip(
                            onClick = {
                                editingFlow = null
                                flowInitialSourceIds = emptyList()
                                showFlowEditorSheet = true
                            },
                            leadingIcon = { Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(stringResource(R.string.send_chain_flow_chip)) }
                        )
                    }
                }
            }
            }
        }
    }

    // Add Source / Quick Send Bottom Sheet
    if (showAddMenuSheet) {
        ModalBottomSheet(onDismissRequest = { showAddMenuSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(stringResource(R.string.send_add_sheet_title), style = MaterialTheme.typography.titleLarge)
                if (FlavorPresetCatalog.isCommunityEdition) {
                    AddActionRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = stringResource(R.string.community_presets_title),
                        subtitle = stringResource(R.string.community_presets_desc),
                        onClick = {
                            showAddMenuSheet = false
                            showCommunityPresetSheet = true
                        }
                    )
                }
                AddActionRow(
                    icon = Icons.Rounded.Description,
                    title = stringResource(R.string.send_add_local_save),
                    subtitle = stringResource(R.string.send_add_local_save_desc),
                    onClick = {
                        showAddMenuSheet = false
                        safSavePicker.launch(arrayOf("*/*"))
                    }
                )
                AddActionRow(
                    icon = Icons.AutoMirrored.Rounded.Send,
                    title = stringResource(R.string.send_add_local_once),
                    subtitle = stringResource(R.string.send_add_local_once_desc),
                    onClick = {
                        showAddMenuSheet = false
                        safOneShotPicker.launch(arrayOf("*/*"))
                    }
                )
                AddActionRow(
                    icon = Icons.Rounded.Code,
                    title = stringResource(R.string.github_picker_title),
                    subtitle = stringResource(R.string.send_add_github_desc),
                    onClick = {
                        showAddMenuSheet = false
                        openGithubPicker(source = null)
                    }
                )
                AddActionRow(
                    icon = Icons.Rounded.Language,
                    title = stringResource(R.string.stream_https_url),
                    subtitle = stringResource(R.string.send_add_https_desc),
                    onClick = {
                        showAddMenuSheet = false
                        showHttpsDialog = true
                    }
                )
                AddActionRow(
                    icon = Icons.Rounded.UploadFile,
                    title = stringResource(R.string.onboarding_import_preset),
                    subtitle = stringResource(R.string.send_add_import_desc),
                    trailing = { PresetPackHelpButton() },
                    onClick = {
                        showAddMenuSheet = false
                        onImportPresetPack()
                    }
                )
            }
        }
    }

    // Built-in Community Preset Packs cherry-picker (ONLY reachable in `foss` flavor)
    if (showCommunityPresetSheet && FlavorPresetCatalog.isCommunityEdition) {
        val existingIds = remember(sources) { sources.map { it.id }.toSet() }
        val builtInEntriesByName = remember {
            FlavorPresetCatalog.builtInPresetPacks().mapNotNull { entry ->
                PresetPackCodec.decode(entry.rawJson).getOrNull()?.let { it.packName to entry }
            }.toMap()
        }
        CommunityPresetPickerSheet(
            existingSourceIds = existingIds,
            existingSources = sources,
            onLoadFullPack = { rawJson, packName ->
                showCommunityPresetSheet = false
                scope.launch {
                    val matchedUrl = builtInEntriesByName[packName]?.sourceUrl
                    container.repository.importPresetPackJson(
                        rawJson = rawJson,
                        sourceUrl = matchedUrl
                    ).fold(
                        onSuccess = { summary ->
                            Toast.makeText(
                                context,
                                context.getString(R.string.toast_loaded_pack, summary.packName),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(
                                context,
                                context.getString(R.string.toast_preset_invalid, err.message.orEmpty()),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                }
            },
            onSavePresetOnly = { rawJson, _, sourceUrl ->
                showCommunityPresetSheet = false
                scope.launch {
                    PresetPackCodec.decode(rawJson).fold(
                        onSuccess = { decoded ->
                            container.repository.savePresetPackOnly(
                                fullPack = decoded,
                                fullRawJson = rawJson,
                                sourceUrl = sourceUrl
                            ).onSuccess { saved ->
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.toast_preset_saved_only, saved.name),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onFailure = { err ->
                            Toast.makeText(
                                context,
                                context.getString(R.string.toast_preset_invalid, err.message.orEmpty()),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                }
            },
            onAddSelectedSources = { pack, pickedSources ->
                showCommunityPresetSheet = false
                scope.launch {
                    val entry = builtInEntriesByName[pack.packName]
                    val rawPackJson = entry?.rawJson ?: PresetPackCodec.encode(pack)
                    val pickedKeys = pickedSources.map { "${it.id}|${it.name}|${it.repo}|${it.url}" }.toSet()
                    val selectedSrcIndices = pack.remoteSources.mapIndexedNotNull { idx, src ->
                        if ("${src.id}|${src.name}|${src.repo}|${src.url}" in pickedKeys) idx else null
                    }.toSet()
                    val presentPackIds = pack.remoteSources.mapNotNull { src ->
                        if (src.id.isNotBlank() && PresetPackCodec.findMatchingSource(src, sources) != null) src.id else null
                    }
                    val combinedSourceIds = existingIds + presentPackIds + pickedSources.mapNotNull { it.id.takeIf(String::isNotBlank) }
                    val selectedFlowIndices = pack.flows.mapIndexedNotNull { idx, fl ->
                        val requiredIds = fl.steps
                            .filter { it.type.equals("SEND_SOURCE", ignoreCase = true) }
                            .mapNotNull { it.sourceId?.takeIf(String::isNotBlank) }
                        if (requiredIds.isNotEmpty() && requiredIds.all { it in combinedSourceIds }) idx else null
                    }.toSet()
                    val selectedEpIndices = if (endpoints.isEmpty() && pack.endpoints.isNotEmpty()) setOf(0) else emptySet()
                    container.repository.importSelectedFromPresetPack(
                        fullPack = pack,
                        fullRawJson = rawPackJson,
                        selectedEndpointIndices = selectedEpIndices,
                        selectedSourceIndices = selectedSrcIndices,
                        selectedFlowIndices = selectedFlowIndices,
                        selectedMacroIndices = emptySet(),
                        sourceUrl = entry?.sourceUrl
                    ).onSuccess { summary ->
                        if (endpoints.isEmpty()) {
                            pack.endpoints.firstOrNull()?.id?.takeIf { it.isNotBlank() }?.let {
                                container.repository.setSelectedEndpointId(it)
                            }
                        }
                        Toast.makeText(
                            context,
                            context.getString(R.string.toast_added_selected_repos, summary.sourcesCount, pack.packName),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            onDismiss = { showCommunityPresetSheet = false }
        )
    }

    // Target Switcher Bottom Sheet
    if (showTargetSwitcherSheet) {
        ModalBottomSheet(onDismissRequest = { showTargetSwitcherSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(stringResource(R.string.send_target_switch), style = MaterialTheme.typography.titleLarge)
                endpoints.forEach { ep ->
                    val isSelected = ep.id == activeEndpoint?.id
                    Card(
                        onClick = {
                            scope.launch { container.repository.setSelectedEndpointId(ep.id) }
                            showTargetSwitcherSheet = false
                        },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) MaterialTheme.colorScheme.surfaceContainerHigh
                            else MaterialTheme.colorScheme.surfaceContainer
                        ),
                        border = BorderStroke(
                            if (isSelected) 1.5.dp else 1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            EndpointOctetBadge(
                                host = ep.host,
                                port = ep.port,
                                probeStatus = when {
                                    isSelected -> probeStatus
                                    ep.lastRttMs != null -> TargetProbeStatus.Connected(ep.lastRttMs!!)
                                    else -> null
                                },
                                ringColor = if (isSelected) MaterialTheme.colorScheme.surfaceContainerHigh
                                else MaterialTheme.colorScheme.surfaceContainer
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = formatEndpointTitle(ep.name, ep.host, ep.port),
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${ep.host}:${ep.port}",
                                    style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            TooltipIconButton(
                                tooltip = stringResource(R.string.target_action_edit),
                                icon = Icons.Rounded.Edit,
                                onClick = {
                                    showTargetSwitcherSheet = false
                                    editingEndpoint = ep
                                    showEndpointEditorDialog = true
                                }
                            )
                            TooltipIconButton(
                                tooltip = stringResource(R.string.action_delete),
                                icon = Icons.Rounded.DeleteOutline,
                                onClick = {
                                    scope.launch {
                                        container.repository.deleteEndpoint(ep.id)
                                        if (ep.id == settings.selectedEndpointId) {
                                            container.repository.setSelectedEndpointId(null)
                                        }
                                    }
                                    if (endpoints.size <= 1) {
                                        showTargetSwitcherSheet = false
                                    }
                                }
                            )
                            if (isSelected) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            showTargetSwitcherSheet = false
                            showDiscoverySheet = true
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.stream_scan_lan))
                    }
                    OutlinedButton(
                        onClick = {
                            showTargetSwitcherSheet = false
                            editingEndpoint = null
                            showEndpointEditorDialog = true
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.hosts_add_host))
                    }
                }
            }
        }
    }

    // Visual GitHub / Forgejo Release & Asset Picker (Add New, Edit Metadata, Update, Alert Review, or Multi-Asset Pick)
    if (showGithubPickerSheet) {
        val editing = githubPickerTargetSource
        val editingHasLocal = editing?.let { RemoteSourceVersionManager.hasUsableLocalCopy(it) } == true
        val shouldAutoFetch = editing != null &&
            githubPickerPreloadedReleases.isNullOrEmpty() &&
            !editing.isRepoTransferred &&
            !editing.isUpstreamUnavailable
        GithubReleasePickerSheet(
            initialRepo = editing?.uriOrUrl.orEmpty(),
            initialDisplayName = editing?.name.orEmpty(),
            autoFetchOnOpen = shouldAutoFetch,
            isEditing = editing != null,
            initialPinnedTag = editing?.activeVersionTag,
            initialResolvedFileName = editing?.resolvedFileName,
            hasLocalCachedCopy = editingHasLocal,
            editingSource = editing,
            preloadedReleases = githubPickerPreloadedReleases,
            initialFocusTag = githubPickerFocusTag,
            promptReason = githubPickerPromptReason,
            onFetchReleases = { repoSpec -> container.transferCoordinator.listReleasesForPicker(repoSpec) },
            onPinSelection = { displayName, canonicalRepo, releaseTag, asset, pattern ->
                resetGithubPickerState()
                val targetEntity = editing?.copy(
                    name = displayName,
                    uriOrUrl = canonicalRepo,
                    assetPattern = pattern
                ) ?: BinarySourceEntity(
                    id = "remote-${UUID.randomUUID()}",
                    name = displayName,
                    kind = BinarySourceKind.GITHUB_RELEASE.name,
                    uriOrUrl = canonicalRepo,
                    assetPattern = pattern,
                    pinnedTag = releaseTag,
                    resolvedFileName = asset.name,
                    resolvedDownloadUrl = asset.downloadUrl,
                    sizeBytes = asset.size
                )
                // Trap: await saveBinarySource BEFORE invoking installSpecificRelease so an async
                // initial insert cannot race and overwrite the downloaded cachedBlobPath/sha256Hex.
                scope.launch {
                    container.repository.saveBinarySource(targetEntity)
                    container.transferCoordinator.installSpecificRelease(
                        source = targetEntity,
                        tagName = releaseTag,
                        asset = asset,
                        updateAssetPattern = true
                    ) { res ->
                        res.onFailure { err ->
                            scope.launch {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.toast_refresh_failed, err.message.orEmpty()),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                }
            },
            onSaveMetadataOnly = { newName, newRepo ->
                val target = editing
                resetGithubPickerState()
                if (target != null) {
                    container.transferCoordinator.updateSourceMetadata(
                        source = target,
                        newName = newName,
                        newRepoInput = newRepo
                    ) { res ->
                        res.onFailure { err ->
                            scope.launch {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.toast_refresh_failed, err.message.orEmpty()),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                }
            },
            onTrustTransferredRepo = editing?.let { target ->
                {
                    container.transferCoordinator.trustTransferredRepo(target) { res ->
                        res.onFailure { err ->
                            scope.launch {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.toast_refresh_failed, err.message.orEmpty()),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                }
            },
            onAcceptSameTagReplacement = editing?.let { target ->
                {
                    resetGithubPickerState()
                    container.transferCoordinator.applyPendingUpdate(target) { res ->
                        res.onFailure { err ->
                            scope.launch {
                                if (err is MultiplePayloadAssetsException) {
                                    openGithubPickerForAmbiguous(err)
                                } else {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.toast_refresh_failed, err.message.orEmpty()),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        }
                    }
                }
            },
            onExportLocalCopy = editing?.takeIf { editingHasLocal }?.let { target ->
                { launchExportFile(target) }
            },
            onOpenReleaseUrl = { url -> openUrlInBrowser(url) },
            onCancel = { resetGithubPickerState() },
            onDismiss = { resetGithubPickerState() }
        )
    }

    val simpleToEdit = editingSimpleSource
    if (simpleToEdit != null) {
        EditSimpleSourceDialog(
            source = simpleToEdit,
            onSave = { newName, newUrl ->
                editingSimpleSource = null
                scope.launch {
                    val effectiveUrl = newUrl ?: simpleToEdit.uriOrUrl
                    val urlChanged = simpleToEdit.kindEnum() == BinarySourceKind.HTTPS_URL &&
                        effectiveUrl != simpleToEdit.uriOrUrl
                    // Trap: editing an HTTPS_URL source to a new URL MUST invalidate any cached
                    // blob/hash/etag from the old URL, otherwise Send would stream the old file!
                    val updated = if (urlChanged) {
                        RemoteSourceVersionManager.deleteLocalBlobsForSource(container.storageRootDir, simpleToEdit.id)
                        simpleToEdit.copy(
                            name = newName,
                            uriOrUrl = effectiveUrl,
                            resolvedFileName = "",
                            resolvedDownloadUrl = "",
                            cachedBlobPath = null,
                            cachedEtag = null,
                            sizeBytes = 0L,
                            sha256Hex = null,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    } else {
                        simpleToEdit.copy(
                            name = newName,
                            uriOrUrl = effectiveUrl,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    }
                    if (updated.name != simpleToEdit.name || urlChanged) {
                        container.repository.saveBinarySource(updated)
                    }
                }
            },
            onCancel = { editingSimpleSource = null }
        )
    }

    val clearCacheTarget = pendingClearCacheSource
    if (clearCacheTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingClearCacheSource = null },
            title = { Text(stringResource(R.string.orphan_clear_cache_confirm_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.orphan_clear_cache_confirm_body, clearCacheTarget.name),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedButton(
                        onClick = { launchExportFile(clearCacheTarget) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_export_file))
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingClearCacheSource = null
                        performClearCache(clearCacheTarget)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.action_clear_cache))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingClearCacheSource = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showHttpsDialog) {
        AddHttpsSourceDialog(
            onDismiss = { showHttpsDialog = false },
            onSave = { source ->
                scope.launch { container.repository.saveBinarySource(source) }
                showHttpsDialog = false
            }
        )
    }

    if (showNcOptionsDialog) {
        val ncOptionsSheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        )
        ModalBottomSheet(
            onDismissRequest = { showNcOptionsDialog = false },
            sheetState = ncOptionsSheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.send_nc_options_title),
                    style = MaterialTheme.typography.titleLarge
                )
                OutlinedButton(
                    onClick = {
                        showNcOptionsDialog = false
                        showPasteNcDialog = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.nc_paste_cmd_button))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(stringResource(R.string.nc_opt_protocol_label), style = MaterialTheme.typography.labelLarge)
                NetcatConnectedButtonGroup(
                    labels = listOf("TCP", "UDP (-u)"),
                    selectedIndex = if (protocolOverride == TransportProtocol.TCP) 0 else 1,
                    onSelect = { idx ->
                        protocolOverride = if (idx == 0) TransportProtocol.TCP else TransportProtocol.UDP
                    }
                )

                Text(stringResource(R.string.nc_opt_ip_family), style = MaterialTheme.typography.labelLarge)
                IpFamilySelectorRow(
                    selected = ipFamilyOverride,
                    onSelect = { ipFamilyOverride = it }
                )

                if (protocolOverride == TransportProtocol.TCP) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(stringResource(R.string.stream_opt_half_close_off), modifier = Modifier.weight(1f))
                        Switch(checked = halfCloseOverride, onCheckedChange = { halfCloseOverride = it })
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(0 to R.string.stream_mode_direct, 30 to R.string.stream_mode_wait_sec, 60 to R.string.stream_mode_wait_sec).forEach { (sec, resId) ->
                            val selected = waitForPortOverrideSec == sec
                            FilledTonalButton(
                                onClick = { waitForPortOverrideSec = sec },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 6.dp),
                                colors = if (selected) ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ) else ButtonDefaults.filledTonalButtonColors()
                            ) {
                                Text(
                                    text = if (sec == 0) stringResource(resId) else stringResource(resId, sec),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    Text(stringResource(R.string.nc_opt_connect_timeout), style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(5, 10, 30).forEach { sec ->
                            val selected = connectTimeoutSecOverride == sec
                            FilledTonalButton(
                                onClick = { connectTimeoutSecOverride = sec },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 6.dp),
                                colors = if (selected) ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ) else ButtonDefaults.filledTonalButtonColors()
                            ) {
                                Text(stringResource(R.string.nc_opt_timeout_sec, sec), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }

                Text(stringResource(R.string.nc_opt_reply_wait), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(0, 1_500, 5_000).forEach { ms ->
                        val selected = replyTimeoutMsOverride == ms
                        FilledTonalButton(
                            onClick = { replyTimeoutMsOverride = ms },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            colors = if (selected) ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ) else ButtonDefaults.filledTonalButtonColors()
                        ) {
                            Text(
                                text = when (ms) {
                                    0 -> stringResource(R.string.nc_opt_timeout_none)
                                    1_500 -> "1.5s"
                                    else -> stringResource(R.string.nc_opt_timeout_sec, ms / 1_000)
                                },
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                if (protocolOverride == TransportProtocol.TCP) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(stringResource(R.string.nc_opt_tls_enable), modifier = Modifier.weight(1f))
                        Switch(checked = tlsEnabledOverride, onCheckedChange = { tlsEnabledOverride = it })
                    }
                    if (tlsEnabledOverride) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stringResource(R.string.nc_opt_tls_verify), modifier = Modifier.weight(1f))
                            Switch(checked = tlsVerifyOverride, onCheckedChange = { tlsVerifyOverride = it })
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ProxyConfigFields(
                        protocol = proxyProtocolOverride,
                        onSelectProtocol = { proxyProtocolOverride = it },
                        endpointText = proxyEndpointOverride,
                        onEndpointChange = { proxyEndpointOverride = it }
                    )
                }

                TextButton(
                    onClick = { showNcOptionsDialog = false },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(stringResource(R.string.action_close))
                }
            }
        }
    }

    if (showPasteNcDialog) {
        PasteNcCommandDialog(
            onDismiss = { showPasteNcDialog = false },
            onApply = { parsed, raw ->
                protocolOverride = parsed.protocol
                ipFamilyOverride = parsed.ipFamily
                halfCloseOverride = parsed.halfCloseOnEof
                if (parsed.timeoutSec > 0) connectTimeoutSecOverride = parsed.timeoutSec
                parsed.postEofWaitSec?.let { q -> if (q >= 0) replyTimeoutMsOverride = q * 1_000 }
                tlsEnabledOverride = parsed.tlsEnabled
                tlsVerifyOverride = parsed.tlsVerify
                if (parsed.proxyConfig != null) {
                    proxyProtocolOverride = parsed.proxyConfig!!.protocol
                    proxyEndpointOverride = parsed.proxyConfig!!.formatEndpoint()
                } else {
                    proxyEndpointOverride = ""
                }
                val parsedHost = parsed.host
                if (!parsedHost.isNullOrBlank()) {
                    scope.launch {
                        val existing = endpoints.firstOrNull {
                            it.host.equals(parsedHost, ignoreCase = true) && it.port == parsed.port
                        }
                        val epId = if (existing != null) {
                            existing.id
                        } else {
                            val newEp = EndpointEntity(
                                id = "ep-${UUID.randomUUID()}",
                                name = "$parsedHost:${parsed.port}",
                                host = parsedHost,
                                port = parsed.port,
                                halfCloseOnEof = parsed.halfCloseOnEof,
                                readReplyTimeoutMs = replyTimeoutMsOverride
                            )
                            container.repository.saveEndpoint(newEp)
                            newEp.id
                        }
                        container.repository.setSelectedEndpointId(epId)
                    }
                }
                showPasteNcDialog = false
                Toast.makeText(context, context.getString(R.string.toast_nc_cmd_applied, raw), Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showDiscoverySheet) {
        LanDiscoveryBottomSheet(
            lanStatus = lanStatus,
            discoveryEngine = container.lanDiscovery,
            defaultPort = activeEndpoint?.port ?: DEFAULT_TCP_PORT,
            onSelectHost = { found ->
                scope.launch {
                    val existing = container.endpointsState.value.firstOrNull {
                        it.host.equals(found.ip, ignoreCase = true) && it.port == found.port
                    }
                    val ep = existing?.copy(lastRttMs = found.rttMs ?: existing.lastRttMs)
                        ?: EndpointEntity(
                            id = "ep-${UUID.randomUUID()}",
                            name = found.displayName,
                            host = found.ip,
                            port = found.port,
                            lastRttMs = found.rttMs
                        )
                    container.repository.saveEndpoint(ep)
                    container.repository.setSelectedEndpointId(ep.id)
                }
                showDiscoverySheet = false
            },
            onDismiss = { showDiscoverySheet = false }
        )
    }

    if (showEndpointEditorDialog) {
        val currentEditing = editingEndpoint
        EndpointEditorDialog(
            existing = currentEditing,
            initialHostPrefix = defaultHostPrefix,
            onDismiss = {
                showEndpointEditorDialog = false
                editingEndpoint = null
            },
            onDelete = currentEditing?.let { target ->
                {
                    scope.launch {
                        container.repository.deleteEndpoint(target.id)
                        if (target.id == settings.selectedEndpointId) {
                            container.repository.setSelectedEndpointId(null)
                        }
                    }
                    showEndpointEditorDialog = false
                    editingEndpoint = null
                }
            },
            onSave = { name, host, port ->
                scope.launch {
                    val ep = if (currentEditing != null) {
                        currentEditing.copy(
                            name = name,
                            host = host,
                            port = port,
                            lastRttMs = null
                        )
                    } else {
                        EndpointEntity(
                            id = "ep-${UUID.randomUUID()}",
                            name = name,
                            host = host,
                            port = port,
                            bindToWifiLan = settings.defaultBindToWifiLan,
                            halfCloseOnEof = settings.defaultHalfCloseOnEof,
                            readReplyTimeoutMs = settings.defaultReadReplyMs,
                            waitForPortTimeoutSec = settings.defaultWaitForPortSec
                        )
                    }
                    container.repository.saveEndpoint(ep)
                    container.repository.setSelectedEndpointId(ep.id)
                    manualProbeNonce++
                }
                showEndpointEditorDialog = false
                editingEndpoint = null
            }
        )
    }

    if (showFlowEditorSheet) {
        FlowEditorSheet(
            existing = editingFlow,
            sources = sources,
            initialSourceIds = flowInitialSourceIds,
            activeEndpointLabel = activeEndpoint?.let { formatEndpointTitle(it.name, it.host, it.port) },
            onDismiss = {
                showFlowEditorSheet = false
                editingFlow = null
                flowInitialSourceIds = emptyList()
            },
            onSave = { flow, steps ->
                scope.launch { container.repository.saveFlow(flow, steps) }
                showFlowEditorSheet = false
                editingFlow = null
                flowInitialSourceIds = emptyList()
            }
        )
    }

    val toDeleteIds = pendingDeleteSourceIds
    if (toDeleteIds != null) {
        val deleteSet = toDeleteIds.toSet()
        val affectedFlows = remember(flows, toDeleteIds) {
            NetcatRepository.findFlowsReferencingSources(flows, deleteSet)
        }
        AlertDialog(
            onDismissRequest = { pendingDeleteSourceIds = null },
            title = { Text(stringResource(R.string.batch_delete_confirm_title, toDeleteIds.size)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.batch_delete_confirm_body, toDeleteIds.size),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (affectedFlows.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.batch_delete_flows_affected,
                                affectedFlows.joinToString(", ") { it.flow.name }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch { container.repository.deleteBinarySources(toDeleteIds) }
                        pendingDeleteSourceIds = null
                        selectionMode = false
                        selectedSourceIds.clear()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSourceIds = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun InlineFirstTargetCard(
    initialHostPrefix: String,
    onScanLan: () -> Unit,
    onSave: (host: String, port: Int) -> Unit
) {
    var host by remember(initialHostPrefix) { mutableStateOf(initialHostPrefix) }
    var portText by remember { mutableStateOf(DEFAULT_TCP_PORT.toString()) }
    val port = portText.toIntOrNull()

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.send_step1_title), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text(stringResource(R.string.label_host_ip)) },
                    singleLine = true,
                    modifier = Modifier.weight(1.7f)
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                    label = { Text(stringResource(R.string.label_port)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(0.9f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onScanLan, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.stream_scan_lan), maxLines = 1, softWrap = false)
                }
                Button(
                    enabled = host.isNotBlank() && !host.endsWith(".") && port != null && port in 1..65535,
                    onClick = { onSave(host.trim(), port!!) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
}

@Composable
private fun CompactTargetBar(
    endpoint: EndpointEntity,
    probeStatus: TargetProbeStatus,
    autoWaitEnabled: Boolean,
    isTransferActive: Boolean = false,
    onEditTarget: () -> Unit,
    onOpenSwitcher: () -> Unit,
    onRetryProbe: () -> Unit,
    onToggleAutoWait: () -> Unit
) {
    val extended = LocalNetcatExtendedColors.current
    val isStandby = probeStatus is TargetProbeStatus.Standby
    val isNotAnswering = probeStatus is TargetProbeStatus.NotAnswering
    val isChecking = probeStatus is TargetProbeStatus.Checking
    val borderColor by animateColorAsState(
        targetValue = when (probeStatus) {
            is TargetProbeStatus.Connected -> extended.online.copy(alpha = 0.5f)
            TargetProbeStatus.Checking -> extended.brandGlow.copy(alpha = 0.45f)
            TargetProbeStatus.Standby, is TargetProbeStatus.NotAnswering -> MaterialTheme.colorScheme.outlineVariant
        },
        label = "target-border-color"
    )

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(NetcatTestTags.STREAM_TARGET_BAR)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenSwitcher),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EndpointOctetBadge(
                    host = endpoint.host,
                    port = endpoint.port,
                    probeStatus = probeStatus,
                    ringColor = MaterialTheme.colorScheme.surfaceContainer
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = formatEndpointTitle(endpoint.name, endpoint.host, endpoint.port),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isChecking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 1.8.dp
                            )
                        }
                        val statusText = when (probeStatus) {
                            TargetProbeStatus.Standby -> stringResource(R.string.target_status_ready)
                            TargetProbeStatus.Checking -> stringResource(R.string.target_status_checking)
                            is TargetProbeStatus.Connected -> stringResource(R.string.target_status_connected, probeStatus.rttMs)
                            is TargetProbeStatus.NotAnswering -> stringResource(R.string.target_status_not_answering)
                        }
                        val statusColor = when (probeStatus) {
                            is TargetProbeStatus.Connected -> extended.online
                            TargetProbeStatus.Standby, TargetProbeStatus.Checking, is TargetProbeStatus.NotAnswering ->
                                MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(
                            text = statusText,
                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                            color = statusColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                TooltipIconButton(
                    tooltip = stringResource(R.string.target_action_edit),
                    icon = Icons.Rounded.Edit,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = onEditTarget
                )
                TooltipIconButton(
                    tooltip = stringResource(R.string.send_target_switch),
                    icon = Icons.Rounded.MoreHoriz,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = onOpenSwitcher
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    enabled = !isChecking && !isTransferActive,
                    onClick = onRetryProbe,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = when {
                            isChecking -> stringResource(R.string.stream_pinging)
                            isStandby -> stringResource(R.string.target_action_check)
                            isNotAnswering -> stringResource(R.string.target_action_retry)
                            else -> stringResource(R.string.target_action_recheck)
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                }
                FilterChip(
                    selected = autoWaitEnabled,
                    onClick = onToggleAutoWait,
                    leadingIcon = { Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = {
                        Text(
                            text = if (autoWaitEnabled) {
                                stringResource(R.string.send_auto_wait_on)
                            } else {
                                stringResource(R.string.send_auto_wait)
                            },
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun AddActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            trailing?.invoke()
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ActiveTransferHeroCard(
    state: ActiveTransferUiState,
    showReplyAsHex: Boolean,
    hasConsumedFlowAnimation: (Long) -> Boolean,
    onConsumeFlowAnimation: (Long) -> Boolean,
    onToggleReplyHex: () -> Unit,
    onCopySha: (String) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    val extended = LocalNetcatExtendedColors.current
    val motionScheme = MaterialTheme.motionScheme
    val view = LocalView.current

    val isFlow = state.isFlowRun
    val animateFreshCompletion = remember(state.phase, state.completionEventId) {
        state.phase == TransferPhase.COMPLETED &&
            state.completionEventId > 0L &&
            !hasConsumedFlowAnimation(state.completionEventId)
    }

    LaunchedEffect(animateFreshCompletion, state.completionEventId, isFlow) {
        if (animateFreshCompletion && onConsumeFlowAnimation(state.completionEventId)) {
            // Reserve CONFIRM haptic strictly for multi-step Flow milestones so rapid repeated
            // single-file sends stay calm and quiet.
            if (isFlow && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            }
        }
    }

    val containerColor = when (state.phase) {
        TransferPhase.FAILED -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val targetBorderColor = when (state.phase) {
        TransferPhase.FAILED -> MaterialTheme.colorScheme.error
        TransferPhase.COMPLETED -> extended.online
        else -> extended.brandGlow
    }
    val effectsSpec = if (isFlow) motionScheme.defaultEffectsSpec<androidx.compose.ui.graphics.Color>() else motionScheme.fastEffectsSpec()
    val borderColor by animateColorAsState(
        targetValue = targetBorderColor,
        animationSpec = effectsSpec,
        label = "hero-border-color"
    )
    val targetGlowColor = when {
        state.phase == TransferPhase.FAILED -> containerColor
        isFlow && state.phase == TransferPhase.COMPLETED -> extended.online.copy(alpha = 0.16f)
        !isFlow && state.phase == TransferPhase.COMPLETED -> extended.online.copy(alpha = 0.10f)
        else -> extended.brandBlue.copy(alpha = 0.16f)
    }
    val glowColor by animateColorAsState(
        targetValue = targetGlowColor,
        animationSpec = effectsSpec,
        label = "hero-glow-color"
    )

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.5.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(NetcatTestTags.TRANSFER_HERO_CARD)
    ) {
        val heroBgModifier = if (state.phase != TransferPhase.FAILED) {
            Modifier.background(
                Brush.verticalGradient(
                    colors = listOf(
                        glowColor,
                        containerColor
                    )
                )
            )
        } else {
            Modifier
        }
        Column(
            modifier = heroBgModifier
                .then(
                    if (isFlow) Modifier.animateContentSize(animationSpec = motionScheme.defaultSpatialSpec())
                    else Modifier
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isFlow) {
                    FlowStatusSeal(
                        phase = state.phase,
                        completionEventId = state.completionEventId,
                        animateFreshCompletion = animateFreshCompletion
                    )
                    Spacer(Modifier.width(12.dp))
                } else {
                    SingleFileStatusSeal(
                        phase = state.phase,
                        completionEventId = state.completionEventId,
                        animateFreshCompletion = animateFreshCompletion
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = state.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        state.versionTag?.let { ver ->
                            Text(
                                text = ver,
                                style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    val bannerFileName = state.fileName
                        ?.takeIf { it.isNotBlank() && !it.equals(state.title, ignoreCase = true) }
                    if (bannerFileName != null) {
                        Text(
                            text = bannerFileName,
                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "${state.targetLabel} • ${state.statusLine}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state.isActive) {
                    TextButton(
                        onClick = onCancel,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.testTag(NetcatTestTags.TRANSFER_HERO_CANCEL)
                    ) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                } else {
                    TooltipIconButton(
                        tooltip = stringResource(R.string.action_dismiss),
                        icon = Icons.Rounded.Close,
                        onClick = onDismiss,
                        modifier = Modifier.testTag(NetcatTestTags.TRANSFER_HERO_DISMISS)
                    )
                }
            }

            if (isFlow && state.flowTotalSteps > 0) {
                FlowStepProgressRail(
                    phase = state.phase,
                    activeStepIndex = state.flowStepIndex,
                    completedStepCount = state.completedStepCount,
                    totalSteps = state.flowTotalSteps
                )
            }

            if (isFlow && (state.phase == TransferPhase.RUNNING_FLOW || state.phase == TransferPhase.COMPLETED)) {
                // Keep FlowTrackSlot at a fixed 10.dp height across RUNNING_FLOW -> COMPLETED
                // without transient active-only rows below it so FlowCard's Run button below never
                // shifts vertically underneath the user's thumb when a Flow finishes.
                FlowTrackSlot(
                    phase = state.phase,
                    progressFraction = state.progressFraction,
                    completionEventId = state.completionEventId,
                    animateFreshCompletion = animateFreshCompletion
                )
            } else if (!isFlow && (state.isActive || state.phase == TransferPhase.COMPLETED)) {
                SingleFileTrackSlot(
                    phase = state.phase,
                    isActive = state.isActive,
                    progressFraction = state.progressFraction,
                    completionEventId = state.completionEventId,
                    animateFreshCompletion = animateFreshCompletion
                )
                if (state.isActive && (state.speedLabel.isNotBlank() || state.bytesLabel.isNotBlank())) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.speedLabel,
                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.titleMedium),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = state.bytesLabel,
                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            state.sha256Hex?.let { sha ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "SHA-256: ${sha.take(16)}…${sha.takeLast(8)}",
                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                        color = extended.online,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    TooltipIconButton(
                        tooltip = stringResource(R.string.action_copy_sha),
                        icon = Icons.Rounded.ContentCopy,
                        onClick = { onCopySha(sha) },
                        modifier = Modifier.size(32.dp),
                        iconModifier = Modifier.size(16.dp)
                    )
                }
            }

            if (!state.replyPreviewUtf8.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.stream_peer_reply),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onToggleReplyHex) {
                        Text(
                            text = stringResource(
                                if (showReplyAsHex) R.string.stream_view_utf8 else R.string.stream_view_hex
                            ),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                Text(
                    text = if (showReplyAsHex) state.replyPreviewHex.orEmpty() else state.replyPreviewUtf8,
                    style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .padding(10.dp)
                )
            }

            state.errorDetail?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FlowCard(
    flowWithSteps: FlowWithSteps,
    sourcesById: Map<String, BinarySourceEntity>,
    activeDownloads: Map<String, SourceDownloadProgress>,
    hasActiveEndpoint: Boolean,
    isTransferActive: Boolean,
    justCompleted: Boolean = false,
    onRun: () -> Unit,
    onDownloadMissing: (List<BinarySourceEntity>) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val extended = LocalNetcatExtendedColors.current
    val connectLabel = stringResource(R.string.flow_step_connect)
    val missingStepLabel = stringResource(R.string.flow_missing_step)
    val orderedSteps = flowWithSteps.orderedSteps
    var menuExpanded by remember { mutableStateOf(false) }

    val sendSourceSteps = orderedSteps.filter { it.stepTypeEnum() == FlowStepType.SEND_SOURCE }
    val missingCount = sendSourceSteps.count { it.sourceId == null || it.sourceId !in sourcesById }
    val referencedSources = sendSourceSteps.mapNotNull { it.sourceId?.let { id -> sourcesById[id] } }.distinctBy { it.id }
    val undownloadedSources = referencedSources.filter {
        it.kindEnum() != BinarySourceKind.LOCAL_SAF && !RemoteSourceVersionManager.hasUsableLocalCopy(it)
    }
    val isFlowDownloading = undownloadedSources.any { it.id in activeDownloads }
    val canRun = !isTransferActive &&
        hasActiveEndpoint &&
        orderedSteps.isNotEmpty() &&
        missingCount == 0 &&
        undownloadedSources.isEmpty()

    val completedBorderColor by animateColorAsState(
        targetValue = if (justCompleted) extended.online.copy(alpha = 0.45f) else androidx.compose.ui.graphics.Color.Transparent,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "flow-card-completed-border"
    )

    Card(
        onClick = onEdit,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = if (justCompleted || completedBorderColor.alpha > 0.01f) {
            BorderStroke(1.dp, completedBorderColor)
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = flowWithSteps.flow.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box {
                        TooltipIconButton(
                            tooltip = stringResource(R.string.action_more_options),
                            icon = Icons.Rounded.MoreVert,
                            onClick = { menuExpanded = true }
                        )
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.flow_edit_title)) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    menuExpanded = false
                                    onEdit()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_delete)) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                }
                            )
                        }
                    }
                    when {
                        missingCount == 0 && isFlowDownloading -> {
                            FilledTonalButton(
                                enabled = false,
                                onClick = {},
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            }
                        }
                        missingCount == 0 && undownloadedSources.isNotEmpty() -> {
                            FilledTonalButton(
                                onClick = { onDownloadMissing(undownloadedSources) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.action_download), maxLines = 1, softWrap = false)
                            }
                        }
                        else -> {
                            Button(
                                enabled = canRun,
                                onClick = onRun,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.testTag(NetcatTestTags.streamFlowRunBtn(flowWithSteps.flow.id)),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(stringResource(R.string.action_run), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }

                if (orderedSteps.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        orderedSteps.forEachIndexed { idx, step ->
                            val stepType = step.stepTypeEnum()
                            val matchedSource = if (stepType == FlowStepType.SEND_SOURCE) {
                                step.sourceId?.let { sourcesById[it] }
                            } else {
                                null
                            }
                            val isMissing = stepType == FlowStepType.SEND_SOURCE && matchedSource == null
                            val (stepIcon, stepLabel, pillBg, pillFg) = when (stepType) {
                                FlowStepType.WAIT_FOR_PORT -> FlowStepVisual(
                                    icon = Icons.Rounded.Wifi,
                                    label = connectLabel,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                FlowStepType.SEND_SOURCE -> if (isMissing) {
                                    FlowStepVisual(
                                        icon = Icons.Rounded.WarningAmber,
                                        label = missingStepLabel,
                                        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f),
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                } else {
                                    FlowStepVisual(
                                        icon = if (matchedSource?.kindEnum() == BinarySourceKind.LOCAL_SAF) {
                                            Icons.Rounded.Description
                                        } else {
                                            Icons.Rounded.Code
                                        },
                                        label = matchedSource?.name ?: missingStepLabel,
                                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.11f),
                                        contentColor = MaterialTheme.colorScheme.primary
                                    )
                                }
                                FlowStepType.DELAY_MS -> FlowStepVisual(
                                    icon = Icons.Rounded.Schedule,
                                    label = NetcatRepository.formatFlowDuration(step.durationMs),
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowStepType.SEND_PACKET -> FlowStepVisual(
                                    icon = Icons.Rounded.Terminal,
                                    label = "Pkt(${step.packetProtocol})",
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = pillBg
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = stepIcon,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                        tint = pillFg
                                    )
                                    Text(
                                        text = stepLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = pillFg,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (idx < orderedSteps.lastIndex) {
                                Text(
                                    text = "→",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                )
                            }
                        }
                    }
                }
            }

            when {
                missingCount > 0 -> {
                    CardBottomActionRow(
                        icon = Icons.Rounded.WarningAmber,
                        label = stringResource(R.string.flow_missing_sources_hint),
                        trailingLabel = stringResource(R.string.flow_edit_action),
                        accentColor = MaterialTheme.colorScheme.error,
                        onClick = onEdit
                    )
                }
                undownloadedSources.isNotEmpty() -> {
                    CardBottomActionRow(
                        icon = Icons.Rounded.Download,
                        label = stringResource(R.string.flow_needs_download_count, undownloadedSources.size),
                        trailingLabel = if (isFlowDownloading) {
                            stringResource(R.string.action_downloading)
                        } else {
                            stringResource(R.string.action_download)
                        },
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = if (isFlowDownloading) null else ({ onDownloadMissing(undownloadedSources) })
                    )
                }
                !hasActiveEndpoint -> {
                    CardBottomActionRow(
                        icon = Icons.Rounded.WarningAmber,
                        label = stringResource(R.string.toast_select_endpoint_first),
                        trailingLabel = null,
                        accentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = null
                    )
                }
            }
        }
    }
}

@Composable
private fun CardBottomActionRow(
    icon: ImageVector,
    label: String,
    trailingLabel: String?,
    accentColor: androidx.compose.ui.graphics.Color,
    onClick: (() -> Unit)?
) {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = accentColor
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = accentColor,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!trailingLabel.isNullOrBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = trailingLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = accentColor,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
                if (onClick != null) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = accentColor
                    )
                }
            }
        }
    }
}

private data class FlowStepVisual(
    val icon: ImageVector,
    val label: String,
    val containerColor: androidx.compose.ui.graphics.Color,
    val contentColor: androidx.compose.ui.graphics.Color
)

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BinarySourceCard(
    source: BinarySourceEntity,
    downloadProgress: SourceDownloadProgress?,
    canSend: Boolean,
    selectionMode: Boolean,
    selected: Boolean,
    justCompleted: Boolean = false,
    onToggleSelect: () -> Unit,
    onEnterSelectionMode: () -> Unit,
    onDownload: () -> Unit,
    onSend: () -> Unit,
    onOpenUpdatePicker: () -> Unit,
    onOpenAlertReview: () -> Unit,
    onRenameOrEdit: () -> Unit,
    onCheckUpdate: () -> Unit,
    onViewProject: (String) -> Unit,
    onExportFile: () -> Unit,
    onClearCache: () -> Unit,
    onDelete: () -> Unit
) {
    val kind = source.kindEnum()
    val extended = LocalNetcatExtendedColors.current
    val icon = when (kind) {
        BinarySourceKind.LOCAL_SAF -> Icons.Rounded.Description
        BinarySourceKind.GITHUB_RELEASE -> Icons.Rounded.Code
        BinarySourceKind.HTTPS_URL -> Icons.Rounded.Language
    }
    var menuExpanded by remember { mutableStateOf(false) }

    val hasLocalFile = remember(source.cachedBlobPath, source.updatedAtMs) {
        RemoteSourceVersionManager.hasUsableLocalCopy(source)
    }
    val lifecycleState = remember(source, downloadProgress != null, hasLocalFile) {
        RemoteSourceVersionManager.computeLifecycleState(
            source = source,
            isDownloading = downloadProgress != null,
            hasLocalCopy = hasLocalFile
        )
    }

    val cardContainer = if (selectionMode && selected) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val completedBorderColor by animateColorAsState(
        targetValue = if (!selectionMode && justCompleted) {
            extended.online.copy(alpha = 0.35f)
        } else {
            androidx.compose.ui.graphics.Color.Transparent
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "source-card-completed-border"
    )
    val cardBorder = when {
        selectionMode && selected -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        !selectionMode && lifecycleState == BinarySourceLifecycleState.READY_UPDATE_AVAILABLE ->
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        !selectionMode && (justCompleted || completedBorderColor.alpha > 0.01f) ->
            BorderStroke(1.dp, completedBorderColor)
        else -> null
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = cardContainer),
        border = cardBorder,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = {
                    if (selectionMode) onToggleSelect()
                },
                onLongClick = onEnterSelectionMode
            )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectionMode) {
                    Checkbox(
                        checked = selected,
                        onCheckedChange = { onToggleSelect() }
                    )
                    Spacer(Modifier.width(4.dp))
                } else {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                    Spacer(Modifier.width(12.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = source.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaText = when (lifecycleState) {
                        BinarySourceLifecycleState.DOWNLOADING -> {
                            val pct = downloadProgress?.fraction?.takeIf { it >= 0f }?.let { "${(it * 100).toInt()}%" }
                            val readTxt = downloadProgress?.bytesRead?.takeIf { it > 0L }?.let { HexCodec.formatBytesReadable(it) }
                            when {
                                pct != null && readTxt != null -> stringResource(R.string.status_downloading_pct, pct, readTxt)
                                readTxt != null -> "${stringResource(R.string.action_downloading)} ($readTxt)"
                                else -> stringResource(R.string.action_downloading)
                            }
                        }
                        BinarySourceLifecycleState.NOT_DOWNLOADED,
                        BinarySourceLifecycleState.BLOCKED_NEEDS_REVIEW -> {
                            val latest = source.latestAvailableTag?.takeIf { it.isNotBlank() }
                            if (latest != null) {
                                "${stringResource(R.string.version_badge_unpinned)} • $latest"
                            } else {
                                stringResource(R.string.version_badge_unpinned)
                            }
                        }
                        else -> buildString {
                            when (kind) {
                                BinarySourceKind.LOCAL_SAF -> append("Local")
                                BinarySourceKind.GITHUB_RELEASE -> {
                                    append(source.activeVersionTag ?: stringResource(R.string.status_ready))
                                }
                                BinarySourceKind.HTTPS_URL -> append("HTTPS")
                            }
                            if (source.sizeBytes > 0) append(" • ${HexCodec.formatBytesReadable(source.sizeBytes)}")
                        }
                    }
                    Text(
                        text = metaText,
                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                        color = if (lifecycleState == BinarySourceLifecycleState.DOWNLOADING) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val resolvedFile = source.resolvedFileName
                        .takeIf { it.isNotBlank() && !it.equals(source.name, ignoreCase = true) }
                    if (resolvedFile != null && hasLocalFile) {
                        Text(
                            text = resolvedFile,
                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (!selectionMode) {
                    Box {
                        TooltipIconButton(
                            tooltip = stringResource(R.string.action_more_options),
                            icon = Icons.Rounded.MoreVert,
                            onClick = { menuExpanded = true },
                            modifier = Modifier.testTag(NetcatTestTags.streamSourceMenuBtn(source.id))
                        )
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (kind == BinarySourceKind.GITHUB_RELEASE) {
                                                R.string.action_pick_version_edit
                                            } else {
                                                R.string.action_rename_edit
                                            }
                                        )
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Edit,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onRenameOrEdit()
                                }
                            )
                            if (kind == BinarySourceKind.GITHUB_RELEASE) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.version_check_updates)) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.SystemUpdateAlt,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onCheckUpdate()
                                    }
                                )
                                val projectUrl = remember(source.uriOrUrl) {
                                    DefaultRemoteSourceFetcher.buildProjectUrl(source.uriOrUrl)
                                }
                                if (projectUrl != null) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_view_project)) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.OpenInNew,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            onViewProject(projectUrl)
                                        }
                                    )
                                }
                            }
                            if (kind != BinarySourceKind.LOCAL_SAF && hasLocalFile) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_export_file)) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.SaveAlt,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onExportFile()
                                    }
                                )
                            }
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                            )
                            if (kind != BinarySourceKind.LOCAL_SAF && hasLocalFile && downloadProgress == null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_clear_cache)) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.DeleteSweep,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onClearCache()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.action_delete),
                                        color = MaterialTheme.colorScheme.error
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                }
                            )
                        }
                    }

                    when (lifecycleState) {
                        BinarySourceLifecycleState.NOT_DOWNLOADED -> {
                            FilledTonalButton(
                                onClick = onDownload,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.testTag(NetcatTestTags.streamSourceDownloadBtn(source.id))
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.action_download), maxLines = 1, softWrap = false)
                            }
                        }
                        BinarySourceLifecycleState.DOWNLOADING -> {
                            FilledTonalButton(
                                enabled = false,
                                onClick = {},
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            }
                        }
                        BinarySourceLifecycleState.BLOCKED_NEEDS_REVIEW -> {
                            FilledTonalButton(
                                onClick = onOpenAlertReview,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                )
                            ) {
                                Icon(Icons.Rounded.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.action_review), maxLines = 1, softWrap = false)
                            }
                        }
                        BinarySourceLifecycleState.READY,
                        BinarySourceLifecycleState.READY_UPDATE_AVAILABLE,
                        BinarySourceLifecycleState.READY_WITH_ALERT -> {
                            Button(
                                enabled = canSend,
                                onClick = onSend,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.testTag(NetcatTestTags.streamSourceSendBtn(source.id)),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.action_send), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            // Borderless flat card-bottom status & update footer (NO button border)
            if (!selectionMode && kind == BinarySourceKind.GITHUB_RELEASE) {
                val latest = source.latestAvailableTag
                val currentTag = source.activeVersionTag
                val redirected = source.redirectedRepo
                when {
                    source.isRepoTransferred && !redirected.isNullOrBlank() -> {
                        CardBottomActionRow(
                            icon = Icons.Rounded.SwapHoriz,
                            label = stringResource(R.string.version_badge_transferred, redirected),
                            trailingLabel = stringResource(R.string.action_review),
                            accentColor = MaterialTheme.colorScheme.error,
                            onClick = onOpenAlertReview
                        )
                    }
                    source.isSameTagBinaryChanged && currentTag != null -> {
                        CardBottomActionRow(
                            icon = Icons.Rounded.WarningAmber,
                            label = stringResource(R.string.version_badge_changed, currentTag),
                            trailingLabel = stringResource(R.string.action_review),
                            accentColor = MaterialTheme.colorScheme.error,
                            onClick = onOpenAlertReview
                        )
                    }
                    source.isUpstreamUnavailable -> {
                        val isDmca = source.isUpstreamDmcaBlocked
                        val accent = if (hasLocalFile) extended.warning else MaterialTheme.colorScheme.error
                        val labelRes = when {
                            isDmca && hasLocalFile -> R.string.version_badge_dmca_local
                            isDmca -> R.string.version_badge_dmca_nocache
                            hasLocalFile -> R.string.version_badge_removed
                            else -> R.string.version_badge_removed_nocache
                        }
                        CardBottomActionRow(
                            icon = Icons.Rounded.WarningAmber,
                            label = stringResource(labelRes),
                            trailingLabel = stringResource(R.string.action_review),
                            accentColor = accent,
                            onClick = onOpenAlertReview
                        )
                    }
                    lifecycleState == BinarySourceLifecycleState.READY_UPDATE_AVAILABLE && latest != null -> {
                        CardBottomActionRow(
                            icon = Icons.Rounded.SystemUpdateAlt,
                            label = stringResource(R.string.version_footer_update_to, latest),
                            trailingLabel = stringResource(R.string.action_update_short),
                            accentColor = MaterialTheme.colorScheme.primary,
                            onClick = onOpenUpdatePicker
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddHttpsSourceDialog(
    onDismiss: () -> Unit,
    onSave: (BinarySourceEntity) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.stream_https_url)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.stream_display_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it; errorMsg = null },
                    label = { Text(stringResource(R.string.stream_https_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = stringResource(R.string.stream_remote_disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val validated = runCatching {
                    DefaultRemoteSourceFetcher.validateDownloadUrl(target)
                    target.trim()
                }
                validated.fold(
                    onSuccess = { cleanUrl ->
                        onSave(
                            BinarySourceEntity(
                                id = "https-${UUID.randomUUID()}",
                                name = name.ifBlank { cleanUrl.substringAfterLast('/').ifBlank { "HTTPS File" } },
                                kind = BinarySourceKind.HTTPS_URL.name,
                                uriOrUrl = cleanUrl,
                                assetPattern = "*"
                            )
                        )
                    },
                    onFailure = { errorMsg = it.message ?: "Invalid URL" }
                )
            }) { Text(stringResource(R.string.action_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
private fun EditSimpleSourceDialog(
    source: BinarySourceEntity,
    onSave: (newName: String, newUrl: String?) -> Unit,
    onCancel: () -> Unit
) {
    val isHttps = source.kindEnum() == BinarySourceKind.HTTPS_URL
    var name by remember(source.id) { mutableStateOf(source.name) }
    var url by remember(source.id) { mutableStateOf(source.uriOrUrl) }
    var errorMsg by remember(source.id) { mutableStateOf<String?>(null) }

    fun autoSaveIfValidAndChanged() {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            onCancel()
            return
        }
        val cleanUrl = if (isHttps) {
            runCatching {
                DefaultRemoteSourceFetcher.validateDownloadUrl(url)
                url.trim()
            }.getOrNull()
        } else {
            null
        }
        val changed = cleanName != source.name.trim() || (cleanUrl != null && cleanUrl != source.uriOrUrl)
        if (changed) {
            onSave(cleanName, cleanUrl)
        } else {
            onCancel()
        }
    }

    AlertDialog(
        onDismissRequest = { autoSaveIfValidAndChanged() },
        title = { Text(stringResource(R.string.action_rename_edit)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorMsg = null },
                    label = { Text(stringResource(R.string.stream_display_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isHttps) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it; errorMsg = null },
                        label = { Text(stringResource(R.string.stream_https_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    val cleanName = name.trim()
                    if (isHttps) {
                        val validUrl = runCatching {
                            DefaultRemoteSourceFetcher.validateDownloadUrl(url)
                            url.trim()
                        }
                        validUrl.fold(
                            onSuccess = { onSave(cleanName, it) },
                            onFailure = { errorMsg = it.message ?: "Invalid URL" }
                        )
                    } else {
                        onSave(cleanName, null)
                    }
                }
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

internal fun hasInternetCapability(context: Context): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
    val active = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(active) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

private fun formatUpdateCheckOutcome(
    context: Context,
    source: BinarySourceEntity,
    outcome: UpdateCheckOutcome
): String = when (outcome) {
    is UpdateCheckOutcome.UpdateAvailable -> context.getString(
        R.string.toast_update_available,
        outcome.latestTag,
        outcome.currentTag
    )
    is UpdateCheckOutcome.SameTagBinaryChanged -> context.getString(
        R.string.toast_same_tag_changed,
        outcome.tag
    )
    is UpdateCheckOutcome.RepoTransferred -> context.getString(
        R.string.toast_repo_transferred,
        outcome.configuredRepo,
        outcome.redirectedRepo
    )
    is UpdateCheckOutcome.UpstreamRemoved -> {
        val label = outcome.pinnedTag ?: source.uriOrUrl
        when {
            outcome.isDmcaBlocked && outcome.hasLocalCopy -> context.getString(R.string.toast_dmca_cached, label)
            outcome.isDmcaBlocked -> context.getString(R.string.toast_dmca_nocache, source.uriOrUrl)
            outcome.hasLocalCopy -> context.getString(R.string.toast_upstream_removed, label)
            else -> context.getString(R.string.toast_upstream_removed_nocache, source.uriOrUrl)
        }
    }
    is UpdateCheckOutcome.UpToDate -> context.getString(
        R.string.toast_up_to_date,
        outcome.currentTag
    )
    is UpdateCheckOutcome.InitialMetadataDiscovered -> context.getString(
        R.string.toast_updated_remote,
        outcome.latestFileName,
        outcome.latestTag
    )
}
