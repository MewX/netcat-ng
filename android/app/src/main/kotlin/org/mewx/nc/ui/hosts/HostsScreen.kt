package org.mewx.nc.ui.hosts

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.mewx.nc.AppContainer
import org.mewx.nc.DEFAULT_TCP_PORT
import org.mewx.nc.R
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.preset.PresetPackCodec
import org.mewx.nc.data.preset.PresetPackV1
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
import org.mewx.nc.ui.stream.CommunityPresetPickerSheet
import org.mewx.nc.ui.theme.LocalNetcatExtendedColors
import org.mewx.nc.ui.theme.MonoTelemetryStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostsScreen(
    container: AppContainer,
    onOpenSettings: () -> Unit,
    onJumpToStream: () -> Unit,
    subTab: Int? = null,
    onSelectSubTab: ((Int) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val extended = LocalNetcatExtendedColors.current

    val endpoints by container.endpointsState.collectAsState()
    val sources by container.binarySourcesState.collectAsState()
    val history by container.historyState.collectAsState()
    val lanStatus by container.networkBinder.status.collectAsState()

    var localSubTab by remember { mutableIntStateOf(0) } // 0=Endpoints, 1=Presets, 2=History
    val activeSubTab = subTab ?: localSubTab
    val setSubTab: (Int) -> Unit = { idx ->
        if (onSelectSubTab != null) onSelectSubTab(idx) else localSubTab = idx
    }
    var showDiscovery by remember { mutableStateOf(false) }
    var showHostEditorDialog by remember { mutableStateOf(false) }
    var editingEndpoint by remember { mutableStateOf<EndpointEntity?>(null) }
    var pickerPackIndex by remember { mutableStateOf<Int?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
                if (raw.isNullOrBlank()) {
                    Toast.makeText(context, context.getString(R.string.toast_preset_empty), Toast.LENGTH_SHORT).show()
                } else {
                    container.repository.importPresetPackJson(raw).fold(
                        onSuccess = { s ->
                            Toast.makeText(
                                context,
                                context.getString(
                                    R.string.toast_preset_imported,
                                    s.packName,
                                    s.endpointsCount,
                                    s.sourcesCount,
                                    s.flowsCount
                                ),
                                Toast.LENGTH_LONG
                            ).show()
                        },
                        onFailure = {
                            Toast.makeText(
                                context,
                                context.getString(R.string.toast_preset_invalid, it.message.orEmpty()),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                val payload = container.repository.exportPresetPackJson("My Netcat NG Pack")
                runCatching {
                    context.contentResolver.openOutputStream(uri, "w")?.use { it.write(payload.toByteArray()) }
                }.onSuccess {
                    Toast.makeText(context, context.getString(R.string.toast_preset_exported), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Scaffold(
        topBar = {
            NetcatBrandTopBar(
                title = { Text(stringResource(R.string.hosts_title)) },
                actions = {
                    TooltipIconButton(
                        tooltip = stringResource(R.string.action_settings),
                        icon = Icons.Rounded.Settings,
                        onClick = onOpenSettings
                    )
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val tabLabels = listOf(
                R.string.hosts_tab_endpoints,
                R.string.hosts_tab_presets,
                R.string.hosts_tab_history
            )
            SecondaryTabRow(
                selectedTabIndex = activeSubTab,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                tabLabels.forEachIndexed { idx, labelRes ->
                    Tab(
                        selected = activeSubTab == idx,
                        onClick = { setSubTab(idx) },
                        text = {
                            Text(
                                text = stringResource(labelRes),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        selectedContentColor = MaterialTheme.colorScheme.primary,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (activeSubTab) {
                0 -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { showDiscovery = true },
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
                                editingEndpoint = null
                                showHostEditorDialog = true
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.hosts_add_host))
                        }
                    }

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        items(endpoints, key = { it.id }) { ep ->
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
                                    EndpointOctetBadge(
                                        host = ep.host,
                                        port = ep.port,
                                        probeStatus = ep.lastRttMs?.let { TargetProbeStatus.Connected(it) },
                                        ringColor = MaterialTheme.colorScheme.surfaceContainer
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(formatEndpointTitle(ep.name, ep.host, ep.port), style = MaterialTheme.typography.titleSmall)
                                        ep.lastRttMs?.let { rtt ->
                                            Text(
                                                text = stringResource(R.string.target_status_connected, rtt),
                                                style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                                                color = extended.online
                                            )
                                        }
                                    }
                                    TextButton(onClick = {
                                        scope.launch {
                                            val res = container.lanDiscovery.pingEndpoint(
                                                host = ep.host,
                                                port = ep.port,
                                                bindToWifiLan = ep.bindToWifiLan
                                            )
                                            val rtt = (res as? ProbeResult.Reachable)?.rttMs
                                            container.repository.updateEndpointRtt(ep.id, rtt)
                                            val msg = when (res) {
                                                is ProbeResult.Reachable -> context.getString(R.string.toast_ping_open, ep.host, ep.port, res.rttMs)
                                                is ProbeResult.Unreachable -> context.getString(R.string.toast_ping_unreachable, res.reason)
                                            }
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    }) { Text(stringResource(R.string.action_ping)) }
                                    TooltipIconButton(
                                        tooltip = stringResource(R.string.target_action_edit),
                                        icon = Icons.Rounded.Edit,
                                        onClick = {
                                            editingEndpoint = ep
                                            showHostEditorDialog = true
                                        }
                                    )
                                    TooltipIconButton(
                                        tooltip = stringResource(R.string.action_delete),
                                        icon = Icons.Rounded.DeleteOutline,
                                        onClick = {
                                            scope.launch { container.repository.deleteEndpoint(ep.id) }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                1 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.hosts_presets_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    PresetPackHelpButton()
                                }
                                Text(
                                    text = stringResource(R.string.hosts_presets_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    ) {
                                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(stringResource(R.string.action_import))
                                    }
                                    OutlinedButton(
                                        onClick = { exportLauncher.launch("netcat-ng-pack.ncng.json") },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(stringResource(R.string.action_export))
                                    }
                                }
                            }
                        }

                        // Built-in community preset packs (ONLY populated in `foss` flavor; empty in `play` flavor)
                        val builtInPacks = remember {
                            FlavorPresetCatalog.builtInPresetPackJsonList().mapNotNull { raw ->
                                PresetPackCodec.decode(raw).getOrNull()?.let { raw to it }
                            }
                        }
                        if (builtInPacks.isNotEmpty()) {
                            Text(stringResource(R.string.hosts_builtin_packs), style = MaterialTheme.typography.titleMedium)
                            builtInPacks.forEachIndexed { idx, (raw, pack) ->
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(pack.packName, style = MaterialTheme.typography.titleSmall)
                                        Text(pack.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                            FilledTonalButton(
                                                onClick = { pickerPackIndex = idx },
                                                modifier = Modifier.weight(1f),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                                                colors = ButtonDefaults.filledTonalButtonColors(
                                                    containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                                    contentColor = MaterialTheme.colorScheme.primary
                                                )
                                            ) {
                                                Icon(Icons.Rounded.Checklist, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = stringResource(R.string.hosts_pick_repos),
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    scope.launch {
                                                        container.repository.importPresetPackJson(raw).onSuccess { s ->
                                                            Toast.makeText(context, context.getString(R.string.toast_loaded_pack, s.packName), Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.weight(1f),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.hosts_load_all),
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.hosts_recorded_count, history.size), style = MaterialTheme.typography.labelLarge)
                        if (history.isNotEmpty()) {
                            TextButton(onClick = { scope.launch { container.repository.clearHistory() } }) {
                                Text(stringResource(R.string.action_clear_all))
                            }
                        }
                    }
                    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.US) }
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        items(history, key = { it.id }) { item ->
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = buildString {
                                                append(item.title)
                                                item.versionTag?.takeIf { it.isNotBlank() }?.let { append(" ($it)") }
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = if (item.succeeded) "OK" else "FAIL",
                                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelMedium),
                                            color = if (item.succeeded) extended.online else MaterialTheme.colorScheme.error
                                        )
                                        TooltipIconButton(
                                            tooltip = stringResource(R.string.action_delete),
                                            icon = Icons.Rounded.DeleteOutline,
                                            modifier = Modifier.size(32.dp),
                                            iconModifier = Modifier.size(16.dp),
                                            onClick = {
                                                scope.launch { container.repository.deleteHistoryItem(item.id) }
                                            }
                                        )
                                    }
                                    Text(
                                        text = "${item.host}:${item.port} • ${HexCodec.formatBytesReadable(item.bytesTransferred)} • ${item.durationMs} ms • ${fmt.format(Date(item.timestampMs))}",
                                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    item.replyPreview?.takeIf { it.isNotBlank() }?.let { preview ->
                                        Text(
                                            text = preview,
                                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    item.sha256Hex?.let { sha ->
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                            Text("SHA: ${sha.take(18)}…", style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall))
                                            Row {
                                                TooltipIconButton(
                                                    tooltip = stringResource(R.string.action_copy_sha),
                                                    icon = Icons.Rounded.ContentCopy,
                                                    modifier = Modifier.size(32.dp),
                                                    iconModifier = Modifier.size(16.dp),
                                                    onClick = {
                                                        val cm = context.getSystemService(ClipboardManager::class.java)
                                                        cm.setPrimaryClip(ClipData.newPlainText("SHA-256", sha))
                                                        Toast.makeText(context, context.getString(R.string.toast_sha_copied), Toast.LENGTH_SHORT).show()
                                                    }
                                                )
                                                val ep = endpoints.firstOrNull { it.id == item.endpointId }
                                                val src = sources.firstOrNull { it.id == item.sourceId }
                                                if (ep != null && src != null) {
                                                    TooltipIconButton(
                                                        tooltip = stringResource(R.string.action_resend),
                                                        icon = Icons.Rounded.Replay,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(32.dp),
                                                        iconModifier = Modifier.size(18.dp),
                                                        onClick = {
                                                            container.transferCoordinator.sendBinarySource(ep, src)
                                                            onJumpToStream()
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    item.errorMessage?.let { err ->
                                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }

    val activePickerIdx = pickerPackIndex
    if (activePickerIdx != null && FlavorPresetCatalog.isCommunityEdition) {
        val existingIds = remember(sources) { sources.map { it.id }.toSet() }
        CommunityPresetPickerSheet(
            initialPackIndex = activePickerIdx,
            existingSourceIds = existingIds,
            onLoadFullPack = { rawJson, _ ->
                pickerPackIndex = null
                scope.launch {
                    container.repository.importPresetPackJson(rawJson).onSuccess { s ->
                        Toast.makeText(context, context.getString(R.string.toast_loaded_pack, s.packName), Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onAddSelectedSources = { pack, pickedSources ->
                pickerPackIndex = null
                scope.launch {
                    val combinedSourceIds = existingIds + pickedSources.mapNotNull { it.id.takeIf(String::isNotBlank) }
                    val compatibleFlows = pack.flows.filter { fl ->
                        val requiredIds = fl.steps
                            .filter { it.type.equals("SEND_SOURCE", ignoreCase = true) }
                            .mapNotNull { it.sourceId?.takeIf(String::isNotBlank) }
                        requiredIds.isNotEmpty() && requiredIds.all { it in combinedSourceIds }
                    }
                    val partialPack = PresetPackV1(
                        schemaVersion = pack.schemaVersion,
                        packName = pack.packName,
                        description = pack.description,
                        endpoints = if (endpoints.isEmpty()) pack.endpoints.take(1) else emptyList(),
                        remoteSources = pickedSources,
                        flows = compatibleFlows
                    )
                    val mapped = PresetPackCodec.toEntities(partialPack)
                    mapped.endpoints.forEach { ep ->
                        container.repository.saveEndpoint(ep)
                        container.repository.setSelectedEndpointId(ep.id)
                    }
                    mapped.remoteSources.forEach { src ->
                        container.repository.saveBinarySource(src)
                    }
                    mapped.flowsWithSteps.forEach { (fl, steps) ->
                        container.repository.saveFlow(fl, steps)
                    }
                    Toast.makeText(
                        context,
                        context.getString(R.string.toast_added_selected_repos, mapped.remoteSources.size, pack.packName),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onDismiss = { pickerPackIndex = null }
        )
    }

    if (showDiscovery) {
        LanDiscoveryBottomSheet(
            lanStatus = lanStatus,
            discoveryEngine = container.lanDiscovery,
            onSelectHost = { found ->
                scope.launch {
                    val ep = EndpointEntity(
                        id = "ep-${UUID.randomUUID()}",
                        name = found.displayName,
                        host = found.ip,
                        port = found.port,
                        lastRttMs = found.rttMs
                    )
                    container.repository.saveEndpoint(ep)
                    container.repository.setSelectedEndpointId(ep.id)
                }
                showDiscovery = false
            },
            onDismiss = { showDiscovery = false }
        )
    }

    if (showHostEditorDialog) {
        val defaultHostPrefix = remember(lanStatus.localIpv4) {
            lanStatus.localIpv4?.substringBeforeLast('.')?.plus(".") ?: "192.168.1."
        }
        val currentEditing = editingEndpoint
        EndpointEditorDialog(
            existing = currentEditing,
            initialHostPrefix = defaultHostPrefix,
            onDismiss = {
                showHostEditorDialog = false
                editingEndpoint = null
            },
            onDelete = currentEditing?.let { target ->
                {
                    scope.launch {
                        container.repository.deleteEndpoint(target.id)
                    }
                    showHostEditorDialog = false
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
                            port = port
                        )
                    }
                    container.repository.saveEndpoint(ep)
                    container.repository.setSelectedEndpointId(ep.id)
                }
                showHostEditorDialog = false
                editingEndpoint = null
            }
        )
    }
}
