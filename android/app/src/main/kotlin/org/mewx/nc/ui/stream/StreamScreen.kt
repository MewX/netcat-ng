package org.mewx.nc.ui.stream

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.mewx.nc.AppContainer
import org.mewx.nc.DEFAULT_TCP_PORT
import org.mewx.nc.R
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
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.data.prefs.WorkspaceMode
import org.mewx.nc.data.preset.PresetPackCodec
import org.mewx.nc.data.preset.PresetPackV1
import org.mewx.nc.engine.DefaultRemoteSourceFetcher
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.ProbeResult
import org.mewx.nc.flavor.FlavorPresetCatalog
import org.mewx.nc.ui.components.EndpointEditorDialog
import org.mewx.nc.ui.components.EndpointOctetBadge
import org.mewx.nc.ui.components.NetcatBrandTopBar
import org.mewx.nc.ui.components.PresetPackHelpButton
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
    onImportPresetPack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val extended = LocalNetcatExtendedColors.current

    val endpoints by container.repository.endpoints.collectAsState(initial = emptyList())
    val sources by container.repository.binarySources.collectAsState(initial = emptyList())
    val flows by container.repository.flows.collectAsState(initial = emptyList())
    val lanStatus by container.networkBinder.status.collectAsState()
    val activeTransfer by container.transferCoordinator.state.collectAsState()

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
    var githubPickerTargetSource by remember { mutableStateOf<BinarySourceEntity?>(null) }
    var showHttpsDialog by remember { mutableStateOf(false) }
    var showCreateFlowDialog by remember { mutableStateOf(false) }
    var showNcOptionsDialog by remember { mutableStateOf(false) }
    var versionDialogSourceId by remember { mutableStateOf<String?>(null) }
    var versionBusy by remember { mutableStateOf(false) }
    var backupPendingSource by remember { mutableStateOf<BinarySourceEntity?>(null) }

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
    var showReplyAsHex by remember { mutableStateOf(false) }

    // Live automatic reachability probe: checks immediately on load/switch/edit/manual Retry, then
    // silently re-checks every 15s while `NotAnswering` in foreground WITHOUT flashing text.
    var probeStatus by remember(activeEndpoint?.id, activeEndpoint?.host, activeEndpoint?.port) {
        mutableStateOf<TargetProbeStatus>(TargetProbeStatus.Checking)
    }
    var manualProbeNonce by remember { mutableIntStateOf(0) }
    val isTransferActive by rememberUpdatedState(activeTransfer.isActive)
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(
        activeEndpoint?.id,
        activeEndpoint?.host,
        activeEndpoint?.port,
        activeEndpoint?.bindToWifiLan,
        lanStatus.localIpv4,
        manualProbeNonce,
        lifecycleOwner
    ) {
        val ep = activeEndpoint ?: return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var firstAttempt = true
            while (true) {
                if (isTransferActive) {
                    delay(2_000)
                    continue
                }
                if (firstAttempt) {
                    probeStatus = TargetProbeStatus.Checking
                    firstAttempt = false
                }
                val res = container.lanDiscovery.pingEndpoint(
                    host = ep.host,
                    port = ep.port,
                    timeoutMs = 1_200,
                    bindToWifiLan = ep.bindToWifiLan
                )
                when (res) {
                    is ProbeResult.Reachable -> {
                        container.repository.updateEndpointRtt(ep.id, res.rttMs)
                        probeStatus = TargetProbeStatus.Connected(res.rttMs)
                        break
                    }
                    is ProbeResult.Unreachable -> {
                        container.repository.updateEndpointRtt(ep.id, null)
                        probeStatus = TargetProbeStatus.NotAnswering(reason = res.reason)
                        delay(15_000)
                    }
                }
            }
        }
    }

    LaunchedEffect(activeTransfer.phase) {
        when (activeTransfer.phase) {
            TransferPhase.COMPLETED -> {
                if (probeStatus !is TargetProbeStatus.Connected) {
                    probeStatus = TargetProbeStatus.Connected(activeEndpoint?.lastRttMs ?: 1L)
                }
            }
            TransferPhase.FAILED -> {
                if (activeTransfer.errorDetail != "Cancelled by user") {
                    manualProbeNonce++
                }
            }
            else -> Unit
        }
    }

    val versionDialogSource = remember(sources, versionDialogSourceId) {
        versionDialogSourceId?.let { id -> sources.firstOrNull { it.id == id } }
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
                container.transferCoordinator.sendSharedUri(
                    endpoint = ep,
                    uri = uri,
                    displayName = meta.displayName,
                    sizeBytes = meta.sizeBytes,
                    overrideWaitForPortSec = waitForPortOverrideSec,
                    overrideHalfClose = halfCloseOverride
                )
            }
        }
    }

    Scaffold(
        topBar = {
            NetcatBrandTopBar(
                title = {
                    Column {
                        Text(stringResource(R.string.app_short_name), style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = if (lanStatus.isLanConnected) {
                                "${lanStatus.transportLabel} • ${lanStatus.localIpv4 ?: stringResource(R.string.lan_connected)}"
                            } else {
                                stringResource(R.string.lan_offline)
                            },
                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                            color = if (lanStatus.isLanConnected) extended.onTopBarOnline else extended.onTopBarMuted
                        )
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
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddMenuSheet = true },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.send_add_fab)) },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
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
                    val flags = buildString {
                        if (halfCloseOverride) append("-N ")
                        if (waitForPortOverrideSec > 0) append("-w $waitForPortOverrideSec ")
                    }
                    val ncCmd = "nc ${flags}${activeEndpoint.host} ${activeEndpoint.port} < $sampleName"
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.stream_quick_flows), style = MaterialTheme.typography.titleMedium)
                        }
                        TextButton(onClick = { showCreateFlowDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.stream_new_flow))
                        }
                    }
                }
                items(flows, key = { "flow-${it.flow.id}" }) { fws ->
                    FlowCard(
                        flowWithSteps = fws,
                        enabled = !activeTransfer.isActive,
                        onRun = {
                            container.transferCoordinator.runFlow(
                                flowWithSteps = fws,
                                endpoints = endpoints,
                                sources = sources,
                                fallbackEndpoint = activeEndpoint
                            )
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
                    Text(stringResource(R.string.send_files_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = stringResource(R.string.stream_sources_saved_count, sources.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                    BinarySourceCard(
                        source = source,
                        canSend = activeEndpoint != null && !activeTransfer.isActive,
                        onSend = {
                            val ep = activeEndpoint
                            if (ep == null) {
                                Toast.makeText(context, context.getString(R.string.toast_select_endpoint_first), Toast.LENGTH_SHORT).show()
                            } else {
                                container.transferCoordinator.sendBinarySource(
                                    endpoint = ep,
                                    source = source,
                                    overrideWaitForPortSec = waitForPortOverrideSec,
                                    overrideHalfClose = halfCloseOverride
                                )
                            }
                        },
                        onOpenVersionDialog = { versionDialogSourceId = source.id },
                        onCheckUpdate = {
                            Toast.makeText(context, context.getString(R.string.toast_checking_remote, source.uriOrUrl), Toast.LENGTH_SHORT).show()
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
                        onCopySha = { sha ->
                            val cm = context.getSystemService(ClipboardManager::class.java)
                            cm.setPrimaryClip(ClipData.newPlainText("SHA-256", sha))
                            Toast.makeText(context, context.getString(R.string.toast_sha_copied), Toast.LENGTH_SHORT).show()
                        },
                        onDelete = {
                            scope.launch { container.repository.deleteBinarySource(source.id) }
                        }
                    )
                }

                // Progressive Flow creation hint appears naturally once user has >= 2 files
                if (flows.isEmpty() && sources.size >= 2) {
                    item(key = "progressive-flow-chip") {
                        AssistChip(
                            onClick = { showCreateFlowDialog = true },
                            leadingIcon = { Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(stringResource(R.string.send_chain_flow_chip)) }
                        )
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
                        githubPickerTargetSource = null
                        showGithubPickerSheet = true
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
        CommunityPresetPickerSheet(
            onLoadFullPack = { rawJson, _ ->
                showCommunityPresetSheet = false
                scope.launch {
                    container.repository.importPresetPackJson(rawJson).fold(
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
            onAddSelectedSources = { pack, pickedSources ->
                showCommunityPresetSheet = false
                scope.launch {
                    val partialPack = PresetPackV1(
                        schemaVersion = pack.schemaVersion,
                        packName = pack.packName,
                        description = pack.description,
                        endpoints = if (endpoints.isEmpty()) pack.endpoints.take(1) else emptyList(),
                        remoteSources = pickedSources
                    )
                    val mapped = PresetPackCodec.toEntities(partialPack)
                    mapped.endpoints.forEach { ep ->
                        container.repository.saveEndpoint(ep)
                        container.repository.setSelectedEndpointId(ep.id)
                    }
                    mapped.remoteSources.forEach { src ->
                        container.repository.saveBinarySource(src)
                    }
                    Toast.makeText(
                        context,
                        context.getString(R.string.toast_added_selected_repos, mapped.remoteSources.size, pack.packName),
                        Toast.LENGTH_SHORT
                    ).show()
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

    // Visual GitHub / Forgejo Release & Asset Picker (Add New OR Switch Version on Existing Source)
    if (showGithubPickerSheet) {
        val editing = githubPickerTargetSource
        GithubReleasePickerSheet(
            initialRepo = editing?.uriOrUrl.orEmpty(),
            initialDisplayName = editing?.name.orEmpty(),
            autoFetchOnOpen = editing != null,
            onFetchReleases = { repoSpec -> container.transferCoordinator.listReleasesForPicker(repoSpec) },
            onPinSelection = { displayName, canonicalRepo, releaseTag, asset, pattern ->
                showGithubPickerSheet = false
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
                scope.launch { container.repository.saveBinarySource(targetEntity) }
                Toast.makeText(
                    context,
                    context.getString(R.string.toast_checking_remote, "$displayName ($releaseTag)"),
                    Toast.LENGTH_SHORT
                ).show()
                container.transferCoordinator.installSpecificRelease(
                    source = targetEntity,
                    tagName = releaseTag,
                    asset = asset,
                    updateAssetPattern = true
                ) { res ->
                    scope.launch {
                        val msg = res.fold(
                            onSuccess = { context.getString(R.string.toast_version_pinned, it.name, releaseTag) },
                            onFailure = { context.getString(R.string.toast_refresh_failed, it.message.orEmpty()) }
                        )
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                }
                githubPickerTargetSource = null
            },
            onDismiss = {
                showGithubPickerSheet = false
                githubPickerTargetSource = null
            }
        )
    }

    // Version & Non-Destructive Update Dialog
    if (versionDialogSource != null) {
        SourceVersionDialog(
            source = versionDialogSource,
            busy = versionBusy,
            onCheckUpdates = {
                versionBusy = true
                container.transferCoordinator.checkForUpdate(versionDialogSource) { res ->
                    scope.launch {
                        versionBusy = false
                        val msg = res.fold(
                            onSuccess = { outcome -> formatUpdateCheckOutcome(context, versionDialogSource, outcome) },
                            onFailure = { context.getString(R.string.toast_refresh_failed, it.message.orEmpty()) }
                        )
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                }
            },
            onApplyUpdate = {
                versionBusy = true
                container.transferCoordinator.applyPendingUpdate(versionDialogSource) { res ->
                    scope.launch {
                        versionBusy = false
                        val msg = res.fold(
                            onSuccess = {
                                context.getString(R.string.toast_version_pinned, it.name, it.activeVersionTag ?: "OK")
                            },
                            onFailure = { context.getString(R.string.toast_refresh_failed, it.message.orEmpty()) }
                        )
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                }
            },
            onRollback = {
                versionBusy = true
                container.transferCoordinator.rollbackToPreviousVersion(versionDialogSource) { res ->
                    scope.launch {
                        versionBusy = false
                        val msg = res.fold(
                            onSuccess = { context.getString(R.string.toast_rolled_back, it.activeVersionTag ?: "") },
                            onFailure = { context.getString(R.string.toast_refresh_failed, it.message.orEmpty()) }
                        )
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                }
            },
            onExportLocalBackup = {
                backupPendingSource = versionDialogSource
                val suggestedName = versionDialogSource.resolvedFileName.ifBlank { "${versionDialogSource.name}.bin" }
                exportBackupLauncher.launch(suggestedName)
            },
            onTrustTransferredRepo = {
                versionBusy = true
                container.transferCoordinator.trustTransferredRepo(versionDialogSource) { res ->
                    scope.launch {
                        versionBusy = false
                        val msg = res.fold(
                            onSuccess = { context.getString(R.string.toast_repo_migrated, it.uriOrUrl) },
                            onFailure = { context.getString(R.string.toast_refresh_failed, it.message.orEmpty()) }
                        )
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                }
            },
            onRepointRepository = { newRepo ->
                versionBusy = true
                container.transferCoordinator.repointRepository(versionDialogSource, newRepo) { res ->
                    scope.launch {
                        versionBusy = false
                        val msg = res.fold(
                            onSuccess = { context.getString(R.string.toast_repo_migrated, it.uriOrUrl) },
                            onFailure = { context.getString(R.string.toast_refresh_failed, it.message.orEmpty()) }
                        )
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                }
            },
            onBrowseAllReleases = {
                githubPickerTargetSource = versionDialogSource
                versionDialogSourceId = null
                showGithubPickerSheet = true
            },
            onDismiss = { versionDialogSourceId = null }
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
        AlertDialog(
            onDismissRequest = { showNcOptionsDialog = false },
            title = { Text(stringResource(R.string.send_nc_options_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                }
            },
            confirmButton = {
                TextButton(onClick = { showNcOptionsDialog = false }) { Text(stringResource(R.string.action_close)) }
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
                    val newEp = EndpointEntity(
                        id = "ep-${UUID.randomUUID()}",
                        name = found.displayName,
                        host = found.ip,
                        port = found.port,
                        lastRttMs = found.rttMs
                    )
                    container.repository.saveEndpoint(newEp)
                    container.repository.setSelectedEndpointId(newEp.id)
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

    if (showCreateFlowDialog) {
        CreateFlowDialog(
            endpoints = endpoints,
            sources = sources,
            defaultEndpointId = activeEndpoint?.id,
            onDismiss = { showCreateFlowDialog = false },
            onSave = { flow, steps ->
                scope.launch { container.repository.saveFlow(flow, steps) }
                showCreateFlowDialog = false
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
    onEditTarget: () -> Unit,
    onOpenSwitcher: () -> Unit,
    onRetryProbe: () -> Unit,
    onToggleAutoWait: () -> Unit
) {
    val extended = LocalNetcatExtendedColors.current
    val isNotAnswering = probeStatus is TargetProbeStatus.NotAnswering
    val isChecking = probeStatus is TargetProbeStatus.Checking
    val borderColor = when (probeStatus) {
        is TargetProbeStatus.Connected -> extended.online.copy(alpha = 0.5f)
        TargetProbeStatus.Checking -> extended.brandGlow.copy(alpha = 0.45f)
        is TargetProbeStatus.NotAnswering -> MaterialTheme.colorScheme.outlineVariant
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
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
                            TargetProbeStatus.Checking -> stringResource(R.string.target_status_checking)
                            is TargetProbeStatus.Connected -> stringResource(R.string.target_status_connected, probeStatus.rttMs)
                            is TargetProbeStatus.NotAnswering -> stringResource(R.string.target_status_not_answering)
                        }
                        val statusColor = when (probeStatus) {
                            is TargetProbeStatus.Connected -> extended.online
                            TargetProbeStatus.Checking, is TargetProbeStatus.NotAnswering ->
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
                    enabled = !isChecking,
                    onClick = onRetryProbe,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = when {
                            isChecking -> stringResource(R.string.stream_pinging)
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
    onToggleReplyHex: () -> Unit,
    onCopySha: (String) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    val extended = LocalNetcatExtendedColors.current
    val containerColor = when (state.phase) {
        TransferPhase.FAILED -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val borderColor = when (state.phase) {
        TransferPhase.FAILED -> MaterialTheme.colorScheme.error
        TransferPhase.COMPLETED -> extended.online
        else -> extended.brandGlow
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.5.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        val heroBgModifier = if (state.phase != TransferPhase.FAILED) {
            Modifier.background(
                Brush.verticalGradient(
                    colors = listOf(
                        extended.brandBlue.copy(alpha = 0.16f),
                        containerColor
                    )
                )
            )
        } else {
            Modifier
        }
        Column(modifier = heroBgModifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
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
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Text(
                        text = "${state.targetLabel} • ${state.statusLine}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (state.isActive) {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
                } else {
                    TooltipIconButton(
                        tooltip = stringResource(R.string.action_dismiss),
                        icon = Icons.Rounded.Close,
                        onClick = onDismiss
                    )
                }
            }

            if (state.isActive) {
                if (state.progressFraction >= 0f) {
                    LinearWavyProgressIndicator(
                        progress = { state.progressFraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (state.speedLabel.isNotBlank() || state.bytesLabel.isNotBlank()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = state.speedLabel,
                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.titleMedium),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = state.bytesLabel,
                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall)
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
                        color = extended.online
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
                    Text(stringResource(R.string.stream_peer_reply), style = MaterialTheme.typography.labelMedium)
                    TextButton(onClick = onToggleReplyHex) {
                        Text(
                            stringResource(
                                if (showReplyAsHex) R.string.stream_view_utf8 else R.string.stream_view_hex
                            )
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

@Composable
private fun FlowCard(
    flowWithSteps: FlowWithSteps,
    enabled: Boolean,
    onRun: () -> Unit,
    onDelete: () -> Unit
) {
    val summary = flowWithSteps.orderedSteps.joinToString(" → ") { st ->
        when (st.stepTypeEnum()) {
            FlowStepType.WAIT_FOR_PORT -> "Wait(${st.timeoutSec}s)"
            FlowStepType.SEND_SOURCE -> "Send"
            FlowStepType.DELAY_MS -> "Delay(${st.durationMs}ms)"
            FlowStepType.SEND_PACKET -> "Pkt(${st.packetProtocol})"
        }
    }
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(flowWithSteps.flow.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = summary.ifBlank { "—" },
                    style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TooltipIconButton(
                tooltip = stringResource(R.string.action_delete),
                icon = Icons.Rounded.DeleteOutline,
                onClick = onDelete
            )
            Button(
                enabled = enabled && flowWithSteps.steps.isNotEmpty(),
                onClick = onRun,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.action_run))
            }
        }
    }
}

@Composable
private fun BinarySourceCard(
    source: BinarySourceEntity,
    canSend: Boolean,
    onSend: () -> Unit,
    onOpenVersionDialog: () -> Unit,
    onCheckUpdate: () -> Unit,
    onCopySha: (String) -> Unit,
    onDelete: () -> Unit
) {
    val kind = source.kindEnum()
    val icon = when (kind) {
        BinarySourceKind.LOCAL_SAF -> Icons.Rounded.Description
        BinarySourceKind.GITHUB_RELEASE -> Icons.Rounded.Code
        BinarySourceKind.HTTPS_URL -> Icons.Rounded.Language
    }
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = source.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaText = buildString {
                        when (kind) {
                            BinarySourceKind.LOCAL_SAF -> append("Local")
                            BinarySourceKind.GITHUB_RELEASE -> {
                                append(source.activeVersionTag ?: stringResource(R.string.version_badge_unpinned))
                            }
                            BinarySourceKind.HTTPS_URL -> append("HTTPS")
                        }
                        if (source.sizeBytes > 0) append(" • ${HexCodec.formatBytesReadable(source.sizeBytes)}")
                    }
                    Text(
                        text = metaText,
                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box {
                    TooltipIconButton(
                        tooltip = stringResource(R.string.action_more_options),
                        icon = Icons.Rounded.MoreVert,
                        onClick = { menuExpanded = true }
                    )
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        if (kind == BinarySourceKind.GITHUB_RELEASE) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.version_check_updates)) },
                                onClick = {
                                    menuExpanded = false
                                    onCheckUpdate()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.version_dialog_title)) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenVersionDialog()
                                }
                            )
                        }
                        source.sha256Hex?.let { sha ->
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_copy_sha)) },
                                onClick = {
                                    menuExpanded = false
                                    onCopySha(sha)
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_delete)) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
                Button(
                    enabled = canSend,
                    onClick = onSend,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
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

            // Non-destructive upstream status badges (transfer, same-tag mutation, DMCA/451, 404/removed, or update)
            val extended = LocalNetcatExtendedColors.current
            val latest = source.latestAvailableTag
            val currentTag = source.activeVersionTag
            val redirected = source.redirectedRepo
            val hasLocalFile = remember(source.cachedBlobPath) {
                RemoteSourceVersionManager.hasUsableLocalCopy(source)
            }
            if (kind == BinarySourceKind.GITHUB_RELEASE) {
                when {
                    source.isRepoTransferred && !redirected.isNullOrBlank() -> {
                        AssistChip(
                            onClick = onOpenVersionDialog,
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.SwapHoriz,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.version_badge_transferred, redirected),
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                        )
                    }
                    source.isSameTagBinaryChanged && currentTag != null -> {
                        AssistChip(
                            onClick = onOpenVersionDialog,
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.version_badge_changed, currentTag),
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                        )
                    }
                    source.isUpstreamUnavailable -> {
                        val isDmca = source.isUpstreamDmcaBlocked
                        val accent = if (hasLocalFile) extended.warning else MaterialTheme.colorScheme.error
                        val chipBg = if (hasLocalFile) {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        } else {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                        }
                        val labelRes = when {
                            isDmca && hasLocalFile -> R.string.version_badge_dmca_local
                            isDmca -> R.string.version_badge_dmca_nocache
                            hasLocalFile -> R.string.version_badge_removed
                            else -> R.string.version_badge_removed_nocache
                        }
                        AssistChip(
                            onClick = onOpenVersionDialog,
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = accent
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(labelRes),
                                    color = accent,
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(containerColor = chipBg),
                            border = BorderStroke(1.dp, accent)
                        )
                    }
                    source.hasPendingUpdate && latest != null -> {
                        AssistChip(
                            onClick = onOpenVersionDialog,
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.SystemUpdateAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.version_badge_update, latest),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.stream_display_name)) }, singleLine = true)
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it; errorMsg = null },
                    label = { Text(stringResource(R.string.stream_https_hint)) },
                    singleLine = true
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
private fun CreateFlowDialog(
    endpoints: List<EndpointEntity>,
    sources: List<BinarySourceEntity>,
    defaultEndpointId: String?,
    onDismiss: () -> Unit,
    onSave: (FlowEntity, List<FlowStepEntity>) -> Unit
) {
    var flowName by remember { mutableStateOf("Boot Stream Sequence") }
    var waitBeforeSend by remember { mutableStateOf(true) }
    var delayMsText by remember { mutableStateOf("2000") }
    val pickedSourceIds = remember { mutableStateListOf<String>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.stream_dialog_create_flow)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = flowName, onValueChange = { flowName = it }, label = { Text(stringResource(R.string.stream_flow_name)) }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.stream_flow_wait_first), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = waitBeforeSend, onCheckedChange = { waitBeforeSend = it })
                }
                OutlinedTextField(
                    value = delayMsText,
                    onValueChange = { delayMsText = it.filter(Char::isDigit).take(6) },
                    label = { Text(stringResource(R.string.stream_flow_delay_ms)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Text(stringResource(R.string.stream_flow_pick_sources), style = MaterialTheme.typography.labelMedium)
                if (sources.isEmpty()) {
                    Text(stringResource(R.string.stream_flow_need_source), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                } else {
                    sources.forEach { src ->
                        val count = pickedSourceIds.count { it == src.id }
                        OutlinedButton(
                            onClick = { pickedSourceIds.add(src.id) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (count > 0) "${src.name} (×$count)" else "+ ${src.name}")
                        }
                    }
                    if (pickedSourceIds.isNotEmpty()) {
                        TextButton(onClick = { pickedSourceIds.clear() }) {
                            Text(stringResource(R.string.stream_flow_clear_selected, pickedSourceIds.size))
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = flowName.isNotBlank() && pickedSourceIds.isNotEmpty(),
                onClick = {
                    val flowId = "flow-${UUID.randomUUID()}"
                    val delayMs = delayMsText.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                    val epId = defaultEndpointId ?: endpoints.firstOrNull()?.id
                    val steps = buildList {
                        var order = 0
                        if (waitBeforeSend) {
                            add(FlowStepEntity(flowId = flowId, stepOrder = order++, stepType = FlowStepType.WAIT_FOR_PORT.name, endpointId = epId, timeoutSec = 30))
                        }
                        pickedSourceIds.forEachIndexed { idx, sid ->
                            add(FlowStepEntity(flowId = flowId, stepOrder = order++, stepType = FlowStepType.SEND_SOURCE.name, endpointId = epId, sourceId = sid))
                            if (delayMs > 0L && idx < pickedSourceIds.lastIndex) {
                                add(FlowStepEntity(flowId = flowId, stepOrder = order++, stepType = FlowStepType.DELAY_MS.name, durationMs = delayMs))
                            }
                        }
                    }
                    onSave(FlowEntity(id = flowId, name = flowName.trim()), steps)
                }
            ) { Text(stringResource(R.string.action_create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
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
