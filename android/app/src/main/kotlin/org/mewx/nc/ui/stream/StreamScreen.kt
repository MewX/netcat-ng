package org.mewx.nc.ui.stream

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.mewx.nc.AppContainer
import org.mewx.nc.R
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.FlowEntity
import org.mewx.nc.data.db.FlowStepEntity
import org.mewx.nc.data.db.FlowStepType
import org.mewx.nc.data.db.FlowWithSteps
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.engine.DefaultRemoteSourceFetcher
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.ProbeResult
import org.mewx.nc.ui.hosts.LanDiscoveryBottomSheet
import org.mewx.nc.ui.theme.LocalNetcatExtendedColors
import org.mewx.nc.ui.theme.MonoTelemetryStyle
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StreamScreen(
    container: AppContainer,
    settings: AppSettingsState,
    onOpenSettings: () -> Unit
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

    var showDiscoverySheet by remember { mutableStateOf(false) }
    var showAddEndpointDialog by remember { mutableStateOf(false) }
    var showAddRemoteSourceDialog by remember { mutableStateOf(false) }
    var showCreateFlowDialog by remember { mutableStateOf(false) }
    var showOptionsMenu by remember { mutableStateOf(false) }
    var waitForPortOverrideSec by remember(settings.defaultWaitForPortSec) { mutableIntStateOf(settings.defaultWaitForPortSec) }
    var halfCloseOverride by remember(settings.defaultHalfCloseOnEof) { mutableStateOf(settings.defaultHalfCloseOnEof) }
    var pinging by remember { mutableStateOf(false) }
    var showReplyAsHex by remember { mutableStateOf(false) }

    val safPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val added = container.repository.addSafFileSource(uri)
                Toast.makeText(context, context.getString(R.string.toast_added_source, added.name), Toast.LENGTH_SHORT).show()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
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
                            color = if (lanStatus.isLanConnected) extended.online else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showDiscoverySheet = true }) {
                        Icon(Icons.Rounded.Radar, contentDescription = stringResource(R.string.discovery_title))
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.action_settings))
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Active Target Endpoint Card
                item(key = "target-endpoint") {
                    TargetEndpointCard(
                        endpoints = endpoints,
                        activeEndpoint = activeEndpoint,
                        pinging = pinging,
                        onSelectEndpoint = { ep ->
                            scope.launch { container.repository.setSelectedEndpointId(ep.id) }
                        },
                        onPing = { ep ->
                            pinging = true
                            scope.launch {
                                val res = container.lanDiscovery.pingEndpoint(ep.host, ep.port)
                                val rtt = (res as? ProbeResult.Reachable)?.rttMs
                                container.repository.updateEndpointRtt(ep.id, rtt)
                                pinging = false
                                val msg = when (res) {
                                    is ProbeResult.Reachable -> context.getString(R.string.toast_ping_open, ep.host, ep.port, res.rttMs)
                                    is ProbeResult.Unreachable -> context.getString(R.string.toast_ping_unreachable, res.reason)
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onAddEndpoint = { showAddEndpointDialog = true },
                        onScanLan = { showDiscoverySheet = true }
                    )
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

                // 3. Quick Flows Section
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

                if (flows.isEmpty()) {
                    item(key = "flows-empty") {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.stream_flows_empty_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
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

                // 4. Binary Sources Section
                item(key = "sources-header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.stream_binary_sources), style = MaterialTheme.typography.titleMedium)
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
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(stringResource(R.string.stream_no_sources_title), style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = stringResource(R.string.stream_no_sources_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(onClick = { safPicker.launch(arrayOf("*/*")) }) {
                                        Text(stringResource(R.string.stream_pick_local_file))
                                    }
                                    OutlinedButton(onClick = { showAddRemoteSourceDialog = true }) {
                                        Text(stringResource(R.string.stream_add_github_url))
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
                            onRefresh = {
                                Toast.makeText(context, context.getString(R.string.toast_checking_remote, source.uriOrUrl), Toast.LENGTH_SHORT).show()
                                container.transferCoordinator.refreshRemoteSource(source) { res ->
                                    scope.launch {
                                        val msg = res.fold(
                                            onSuccess = {
                                                context.getString(
                                                    R.string.toast_updated_remote,
                                                    it.resolvedFileName.ifBlank { it.name },
                                                    it.cachedTag ?: "OK"
                                                )
                                            },
                                            onFailure = { context.getString(R.string.toast_refresh_failed, it.message.orEmpty()) }
                                        )
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            onDelete = {
                                scope.launch { container.repository.deleteBinarySource(source.id) }
                            }
                        )
                    }
                }
            }

            // Floating MD3 Expressive Toolbar + SplitButton
            HorizontalFloatingToolbar(
                expanded = true,
                colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(
                    toolbarContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    toolbarContentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                FilledTonalButton(
                    onClick = { safPicker.launch(arrayOf("*/*")) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.stream_toolbar_local),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(4.dp))
                FilledTonalButton(
                    onClick = { showAddRemoteSourceDialog = true },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.stream_toolbar_remote),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(4.dp))
                Box {
                    SplitButtonLayout(
                        leadingButton = {
                            SplitButtonDefaults.LeadingButton(
                                onClick = {
                                    waitForPortOverrideSec = if (waitForPortOverrideSec > 0) 0 else 30
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            ) {
                                Text(
                                    text = if (waitForPortOverrideSec > 0) {
                                        stringResource(R.string.stream_mode_wait_sec, waitForPortOverrideSec)
                                    } else {
                                        stringResource(R.string.stream_mode_direct)
                                    },
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        trailingButton = {
                            SplitButtonDefaults.TrailingButton(
                                checked = showOptionsMenu,
                                onCheckedChange = { showOptionsMenu = it },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.action_settings))
                            }
                        }
                    )
                    DropdownMenu(
                        expanded = showOptionsMenu,
                        onDismissRequest = { showOptionsMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        if (halfCloseOverride) R.string.stream_opt_half_close_on
                                        else R.string.stream_opt_half_close_off
                                    )
                                )
                            },
                            onClick = {
                                halfCloseOverride = !halfCloseOverride
                                showOptionsMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.stream_opt_wait_off)) },
                            onClick = { waitForPortOverrideSec = 0; showOptionsMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.stream_opt_wait_30s)) },
                            onClick = { waitForPortOverrideSec = 30; showOptionsMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.stream_opt_wait_60s)) },
                            onClick = { waitForPortOverrideSec = 60; showOptionsMenu = false }
                        )
                    }
                }
            }
        }
    }

    if (showDiscoverySheet) {
        LanDiscoveryBottomSheet(
            lanStatus = lanStatus,
            discoveryEngine = container.lanDiscovery,
            defaultPort = activeEndpoint?.port ?: 9000,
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

    if (showAddEndpointDialog) {
        val defaultHostPrefix = remember(lanStatus.localIpv4) {
            lanStatus.localIpv4?.substringBeforeLast('.')?.plus(".") ?: "192.168.1."
        }
        QuickAddEndpointDialog(
            initialHostPrefix = defaultHostPrefix,
            onDismiss = { showAddEndpointDialog = false },
            onSave = { name, host, port ->
                scope.launch {
                    val ep = EndpointEntity(
                        id = "ep-${UUID.randomUUID()}",
                        name = name,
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
                showAddEndpointDialog = false
            }
        )
    }

    if (showAddRemoteSourceDialog) {
        AddRemoteSourceDialog(
            onDismiss = { showAddRemoteSourceDialog = false },
            onSave = { source ->
                scope.launch { container.repository.saveBinarySource(source) }
                showAddRemoteSourceDialog = false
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
private fun TargetEndpointCard(
    endpoints: List<EndpointEntity>,
    activeEndpoint: EndpointEntity?,
    pinging: Boolean,
    onSelectEndpoint: (EndpointEntity) -> Unit,
    onPing: (EndpointEntity) -> Unit,
    onAddEndpoint: () -> Unit,
    onScanLan: () -> Unit
) {
    val extended = LocalNetcatExtendedColors.current
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(
                                if (activeEndpoint?.lastRttMs != null) extended.online
                                else MaterialTheme.colorScheme.primary
                            )
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.stream_target_endpoint), style = MaterialTheme.typography.labelLarge)
                }
                Row {
                    TextButton(onClick = onScanLan) { Text(stringResource(R.string.stream_scan_lan)) }
                    TextButton(onClick = onAddEndpoint) { Text(stringResource(R.string.stream_new_endpoint)) }
                }
            }

            if (activeEndpoint == null) {
                Text(
                    text = stringResource(R.string.stream_no_endpoint_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(activeEndpoint.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${activeEndpoint.host}:${activeEndpoint.port}",
                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodyMedium),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    FilledTonalButton(
                        enabled = !pinging,
                        onClick = { onPing(activeEndpoint) }
                    ) {
                        Text(
                            text = when {
                                pinging -> stringResource(R.string.stream_pinging)
                                activeEndpoint.lastRttMs != null -> "${activeEndpoint.lastRttMs} ms"
                                else -> stringResource(R.string.action_ping)
                            },
                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelLarge)
                        )
                    }
                }

                if (endpoints.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(endpoints, key = { it.id }) { ep ->
                            val selected = ep.id == activeEndpoint.id
                            AssistChip(
                                onClick = { onSelectEndpoint(ep) },
                                label = { Text("${ep.name} :${ep.port}") },
                                border = BorderStroke(
                                    if (selected) 1.5.dp else 1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                )
                            )
                        }
                    }
                }
            }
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
        TransferPhase.COMPLETED -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val borderColor = when (state.phase) {
        TransferPhase.FAILED -> MaterialTheme.colorScheme.error
        TransferPhase.COMPLETED -> extended.online
        else -> MaterialTheme.colorScheme.primary
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.5.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(state.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "${state.targetLabel} • ${state.statusLine}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (state.isActive) {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
                } else {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_dismiss))
                    }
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
                    IconButton(onClick = { onCopySha(sha) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.action_copy), modifier = Modifier.size(16.dp))
                    }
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
                    text = summary.ifBlank { "Empty flow" },
                    style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete))
            }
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
    onRefresh: () -> Unit,
    onDelete: () -> Unit
) {
    val kind = source.kindEnum()
    val icon = when (kind) {
        BinarySourceKind.LOCAL_SAF -> Icons.Rounded.Description
        BinarySourceKind.GITHUB_RELEASE -> Icons.Rounded.Code
        BinarySourceKind.HTTPS_URL -> Icons.Rounded.Language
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
                Text(source.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val metaText = buildString {
                    when (kind) {
                        BinarySourceKind.LOCAL_SAF -> append("SAF")
                        BinarySourceKind.GITHUB_RELEASE -> append(source.uriOrUrl)
                        BinarySourceKind.HTTPS_URL -> append("HTTPS")
                    }
                    source.cachedTag?.let { append(" • $it") }
                    if (source.sizeBytes > 0) append(" • ${HexCodec.formatBytesReadable(source.sizeBytes)}")
                }
                Text(
                    text = metaText,
                    style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                source.sha256Hex?.let { sha ->
                    Text(
                        text = "SHA: ${sha.take(12)}…",
                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (kind != BinarySourceKind.LOCAL_SAF) {
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.CloudDownload, contentDescription = "Fetch / Refresh")
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete))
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
                Text(stringResource(R.string.action_send))
            }
        }
    }
}

@Composable
private fun QuickAddEndpointDialog(
    initialHostPrefix: String,
    onDismiss: () -> Unit,
    onSave: (name: String, host: String, port: Int) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf(initialHostPrefix) }
    var portText by remember { mutableStateOf("9000") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.stream_dialog_add_endpoint)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.stream_endpoint_label_hint)) }, singleLine = true)
                OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text(stringResource(R.string.label_host_ip)) }, singleLine = true)
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                    label = { Text(stringResource(R.string.label_port_range)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            }
        },
        confirmButton = {
            val port = portText.toIntOrNull()
            Button(
                enabled = host.isNotBlank() && port != null && port in 1..65535,
                onClick = { onSave(name.ifBlank { "${host.trim()}:$port" }, host.trim(), port!!) }
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
private fun AddRemoteSourceDialog(
    onDismiss: () -> Unit,
    onSave: (BinarySourceEntity) -> Unit
) {
    var isGithub by remember { mutableStateOf(true) }
    var name by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var assetPattern by remember { mutableStateOf("*.elf") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.stream_dialog_add_remote)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = { isGithub = true; errorMsg = null },
                        modifier = Modifier.weight(1f),
                        colors = if (isGithub) ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) else ButtonDefaults.filledTonalButtonColors()
                    ) { Text(stringResource(R.string.stream_github_repo)) }
                    FilledTonalButton(
                        onClick = { isGithub = false; errorMsg = null },
                        modifier = Modifier.weight(1f),
                        colors = if (!isGithub) ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) else ButtonDefaults.filledTonalButtonColors()
                    ) { Text(stringResource(R.string.stream_https_url)) }
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.stream_display_name)) }, singleLine = true)
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it; errorMsg = null },
                    label = {
                        Text(
                            stringResource(
                                if (isGithub) R.string.stream_github_hint else R.string.stream_https_hint
                            )
                        )
                    },
                    singleLine = true
                )
                if (isGithub) {
                    OutlinedTextField(
                        value = assetPattern,
                        onValueChange = { assetPattern = it },
                        label = { Text(stringResource(R.string.stream_asset_filter)) },
                        singleLine = true
                    )
                }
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
                    if (isGithub) DefaultRemoteSourceFetcher.normalizeOwnerRepo(target)
                    else {
                        DefaultRemoteSourceFetcher.validateDownloadUrl(target)
                        target.trim()
                    }
                }
                validated.fold(
                    onSuccess = { normalized ->
                        onSave(
                            BinarySourceEntity(
                                id = "remote-${UUID.randomUUID()}",
                                name = name.ifBlank { normalized.substringAfterLast('/') },
                                kind = if (isGithub) BinarySourceKind.GITHUB_RELEASE.name else BinarySourceKind.HTTPS_URL.name,
                                uriOrUrl = normalized,
                                assetPattern = if (isGithub) assetPattern.ifBlank { "*" } else "*"
                            )
                        )
                    },
                    onFailure = { errorMsg = it.message ?: "Invalid repository or URL" }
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
                    androidx.compose.material3.Switch(checked = waitBeforeSend, onCheckedChange = { waitBeforeSend = it })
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
