package org.mewx.nc.ui.hosts

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mewx.nc.AppContainer
import org.mewx.nc.DEFAULT_TCP_PORT
import org.mewx.nc.R
import org.mewx.nc.data.PresetSyncOutcome
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.SavedPresetPackEntity
import org.mewx.nc.data.preset.PresetLibraryMatch
import org.mewx.nc.data.preset.PresetPackCodec
import org.mewx.nc.data.preset.PresetPackV1
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.ProbeResult
import org.mewx.nc.engine.TextDocumentResult
import org.mewx.nc.flavor.FlavorPresetCatalog
import org.mewx.nc.ui.NetcatTestTags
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
import java.io.IOException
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

    suspend fun showToast(message: String, duration: Int = Toast.LENGTH_SHORT) {
        withContext(Dispatchers.Main.immediate) {
            Toast.makeText(context, message, duration).show()
        }
    }

    val endpoints by container.endpointsState.collectAsState()
    val sources by container.binarySourcesState.collectAsState()
    val flows by container.flowsState.collectAsState()
    val macros by container.macrosState.collectAsState()
    val history by container.historyState.collectAsState()
    val savedPresetPacks by container.savedPresetPacksState.collectAsState()
    val isSyncingPresets by container.transferCoordinator.isSyncingPresets.collectAsState()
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
    var showImportDialog by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<PendingPresetImport?>(null) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var deletingPreset by remember { mutableStateOf<SavedPresetPackEntity?>(null) }
    var refreshingPackIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingExportJson by remember { mutableStateOf<String?>(null) }
    var pingingEndpointIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val builtInPacks = remember {
        FlavorPresetCatalog.builtInPresetPacks().mapNotNull { entry ->
            PresetPackCodec.decode(entry.rawJson).getOrNull()?.let { decoded ->
                Triple(entry.rawJson, entry.sourceUrl, decoded)
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                if (raw.isNullOrBlank()) {
                    showToast(context.getString(R.string.toast_preset_empty))
                } else {
                    PresetPackCodec.decode(raw).fold(
                        onSuccess = { decoded ->
                            pendingImport = PendingPresetImport(pack = decoded, rawJson = raw)
                        },
                        onFailure = {
                            showToast(
                                context.getString(R.string.toast_preset_invalid, it.message.orEmpty()),
                                Toast.LENGTH_LONG
                            )
                        }
                    )
                }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val customJson = pendingExportJson
        pendingExportJson = null
        if (uri != null) {
            scope.launch {
                val payload = customJson ?: container.repository.exportPresetPackJson("My Netcat NG Pack")
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val out = context.contentResolver.openOutputStream(uri, "w")
                            ?: throw IOException("Unable to open destination file")
                        out.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                    }
                }
                result.fold(
                    onSuccess = { showToast(context.getString(R.string.toast_preset_exported)) },
                    onFailure = { err ->
                        showToast(
                            context.getString(R.string.toast_backup_failed, err.message.orEmpty()),
                            Toast.LENGTH_LONG
                        )
                    }
                )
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
                            modifier = Modifier
                                .weight(1f)
                                .testTag(NetcatTestTags.HOSTS_ADD_ENDPOINT_BTN)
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
                                    val isPinging = ep.id in pingingEndpointIds
                                    TextButton(
                                        enabled = !isPinging,
                                        onClick = {
                                            if (container.targetGate.isTargetBusyOrSettling(ep.host, ep.port)) {
                                                Toast.makeText(
                                                    context,
                                                    context.getString(R.string.toast_target_busy_settling),
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                return@TextButton
                                            }
                                            pingingEndpointIds = pingingEndpointIds + ep.id
                                            scope.launch {
                                                try {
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
                                                    // Trap: after suspending on Room's updateEndpointRtt, unconfined dispatchers
                                                    // may resume on Room's background executor, where raw Toast.makeText crashes.
                                                    showToast(msg)
                                                } finally {
                                                    pingingEndpointIds = pingingEndpointIds - ep.id
                                                }
                                            }
                                        }
                                    ) { Text(stringResource(if (isPinging) R.string.stream_pinging else R.string.action_ping)) }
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
                            shape = RoundedCornerShape(16.dp),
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
                                    PresetPackHelpButton(
                                        modifier = Modifier.size(32.dp),
                                        iconModifier = Modifier.size(20.dp)
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.hosts_presets_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = { showImportDialog = true },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(40.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                ) {
                                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.action_import),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    FilledTonalButton(
                                        onClick = { showSavePresetDialog = true },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    ) {
                                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(R.string.preset_save_current),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            pendingExportJson = null
                                            exportLauncher.launch("netcat-ng-pack.ncng.json")
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(R.string.action_export),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        // Saved & Imported Presets manager (available in BOTH Play and FOSS flavors)
                        val hasUrlPresets = remember(savedPresetPacks) { savedPresetPacks.any { it.hasSourceUrl } }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.preset_saved_section),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            if (hasUrlPresets) {
                                if (isSyncingPresets) {
                                    CircularProgressIndicator(
                                        modifier = Modifier
                                            .padding(horizontal = 8.dp)
                                            .size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    TooltipIconButton(
                                        tooltip = stringResource(R.string.preset_sync_all_tooltip),
                                        icon = Icons.Rounded.Refresh,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(34.dp),
                                        iconModifier = Modifier.size(20.dp),
                                        onClick = {
                                            container.transferCoordinator.syncUrlPresetPacksBatch(
                                                packs = savedPresetPacks,
                                                markUnreviewed = true
                                            ) { summary ->
                                                scope.launch {
                                                    if (summary.checked > 0 && summary.failed < summary.checked) {
                                                        container.repository.setLastPresetAutoSyncMs(System.currentTimeMillis())
                                                    }
                                                    val msg = when {
                                                        summary.updated > 0 -> context.getString(
                                                            R.string.toast_presets_batch_updated,
                                                            summary.updated,
                                                            summary.checked
                                                        )
                                                        summary.failed > 0 && summary.failed == summary.checked -> context.getString(
                                                            R.string.toast_preset_refresh_failed,
                                                            "${summary.failed} failed"
                                                        )
                                                        else -> context.getString(
                                                            R.string.toast_presets_batch_up_to_date,
                                                            summary.checked
                                                        )
                                                    }
                                                    showToast(msg)
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                        if (savedPresetPacks.isEmpty()) {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = stringResource(R.string.preset_saved_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        } else {
                            savedPresetPacks.forEach { savedPack ->
                                key(savedPack.id) {
                                    val decodedPack = remember(savedPack.rawJson) {
                                        PresetPackCodec.decode(savedPack.rawJson).getOrNull()
                                    }
                                    val libraryMatch = remember(savedPack, decodedPack, endpoints, sources, flows, macros) {
                                        PresetPackCodec.resolvePackLibraryMatch(
                                            pack = decodedPack,
                                            endpoints = endpoints,
                                            sources = sources,
                                            flows = flows,
                                            macros = macros,
                                            trackedEndpointIds = savedPack.endpointIdList(),
                                            trackedSourceIds = savedPack.sourceIdList(),
                                            trackedFlowIds = savedPack.flowIdList(),
                                            trackedMacroIds = savedPack.macroIdList()
                                        )
                                    }
                                    val isRefreshing = savedPack.id in refreshingPackIds
                                    Card(
                                        shape = RoundedCornerShape(16.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                        border = if (savedPack.hasUnreviewedUpdate) {
                                            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                                        } else {
                                            null
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = savedPack.name,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (savedPack.hasSourceUrl) {
                                                    Surface(
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                                    ) {
                                                        Text(
                                                            text = stringResource(R.string.preset_card_url_badge),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                                if (savedPack.hasUnreviewedUpdate) {
                                                    Surface(
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = MaterialTheme.colorScheme.tertiaryContainer
                                                    ) {
                                                        Text(
                                                            text = if (savedPack.pendingNewItemsCount > 0) {
                                                                stringResource(R.string.preset_card_updated_new_badge, savedPack.pendingNewItemsCount)
                                                            } else {
                                                                stringResource(R.string.preset_card_updated_badge)
                                                            },
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                                val libraryBadgeText = when {
                                                    decodedPack != null && decodedPack.remoteSources.isNotEmpty() && libraryMatch.matchedSourceCount > 0 ->
                                                        stringResource(
                                                            R.string.preset_card_sources_in_library,
                                                            libraryMatch.matchedSourceCount,
                                                            decodedPack.remoteSources.size
                                                        )
                                                    libraryMatch.totalMatchedCount > 0 ->
                                                        stringResource(R.string.preset_card_in_library, libraryMatch.totalMatchedCount)
                                                    else -> null
                                                }
                                                if (libraryBadgeText != null) {
                                                    Surface(
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = extended.online.copy(alpha = 0.14f)
                                                    ) {
                                                        Text(
                                                            text = libraryBadgeText,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = extended.online,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            savedPack.sourceUrl?.takeIf { it.isNotBlank() }?.let { url ->
                                                Text(
                                                    text = url,
                                                    style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (savedPack.description.isNotBlank()) {
                                                Text(
                                                    text = savedPack.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            decodedPack?.let { dp ->
                                                val liveSummary = formatPresetLiveSummary(dp, libraryMatch)
                                                if (liveSummary.isNotBlank()) {
                                                    Text(
                                                        text = liveSummary,
                                                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                FilledTonalButton(
                                                    onClick = {
                                                        if (decodedPack != null) {
                                                            if (savedPack.hasUnreviewedUpdate) {
                                                                scope.launch { container.repository.markPresetPackReviewed(savedPack.id) }
                                                            }
                                                            pendingImport = PendingPresetImport(
                                                                pack = decodedPack,
                                                                rawJson = savedPack.rawJson,
                                                                sourceUrl = savedPack.sourceUrl,
                                                                existingPackId = savedPack.id,
                                                                etag = savedPack.cachedEtag
                                                            )
                                                        }
                                                    },
                                                    enabled = decodedPack != null && !isRefreshing,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(40.dp),
                                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                                    colors = ButtonDefaults.filledTonalButtonColors(
                                                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                                        contentColor = MaterialTheme.colorScheme.primary
                                                    )
                                                ) {
                                                    Icon(Icons.Rounded.Checklist, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(
                                                        text = stringResource(R.string.preset_card_pick_apply),
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    if (savedPack.hasSourceUrl) {
                                                        if (isRefreshing) {
                                                            Box(
                                                                modifier = Modifier.size(38.dp),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                CircularProgressIndicator(
                                                                    modifier = Modifier.size(18.dp),
                                                                    strokeWidth = 2.dp
                                                                )
                                                            }
                                                        } else {
                                                            TooltipIconButton(
                                                                tooltip = stringResource(R.string.preset_card_refresh_tooltip),
                                                                icon = Icons.Rounded.Refresh,
                                                                tint = MaterialTheme.colorScheme.primary,
                                                                modifier = Modifier.size(38.dp),
                                                                iconModifier = Modifier.size(20.dp),
                                                                onClick = {
                                                                    val url = savedPack.sourceUrl ?: return@TooltipIconButton
                                                                    refreshingPackIds = refreshingPackIds + savedPack.id
                                                                    scope.launch {
                                                                        try {
                                                                            runCatching {
                                                                                when (
                                                                                    val fetched = container.remoteSourceFetcher
                                                                                        .fetchTextDocumentConditional(url, etag = savedPack.cachedEtag)
                                                                                ) {
                                                                                    is TextDocumentResult.NotModified -> {
                                                                                        container.repository.recordPresetPackNotModified(
                                                                                            savedPack.id,
                                                                                            fetched.etag
                                                                                        )
                                                                                        PresetSyncOutcome.Unchanged(savedPack)
                                                                                    }
                                                                                    is TextDocumentResult.Content -> {
                                                                                        container.repository.updateSavedPresetPackFromRemote(
                                                                                            packId = savedPack.id,
                                                                                            rawJson = fetched.text,
                                                                                            etag = fetched.etag,
                                                                                            markUnreviewed = true
                                                                                        ).getOrThrow()
                                                                                    }
                                                                                }
                                                                            }.fold(
                                                                                onSuccess = { outcome ->
                                                                                    when (outcome) {
                                                                                        is PresetSyncOutcome.Unchanged -> {
                                                                                            showToast(
                                                                                                context.getString(
                                                                                                    R.string.toast_preset_up_to_date,
                                                                                                    savedPack.name
                                                                                                )
                                                                                            )
                                                                                        }
                                                                                        is PresetSyncOutcome.Updated -> {
                                                                                            val msg = if (outcome.diff.totalAddedItems > 0) {
                                                                                                context.getString(
                                                                                                    R.string.toast_preset_updated_new,
                                                                                                    outcome.pack.packName,
                                                                                                    outcome.diff.totalAddedItems
                                                                                                )
                                                                                            } else {
                                                                                                context.getString(
                                                                                                    R.string.toast_preset_refreshed,
                                                                                                    outcome.pack.packName,
                                                                                                    outcome.pack.remoteSources.size
                                                                                                )
                                                                                            }
                                                                                            showToast(msg)
                                                                                        }
                                                                                    }
                                                                                },
                                                                                onFailure = { err ->
                                                                                    showToast(
                                                                                        context.getString(
                                                                                            R.string.toast_preset_refresh_failed,
                                                                                            err.message ?: err.javaClass.simpleName
                                                                                        ),
                                                                                        Toast.LENGTH_LONG
                                                                                    )
                                                                                }
                                                                            )
                                                                        } finally {
                                                                            refreshingPackIds = refreshingPackIds - savedPack.id
                                                                        }
                                                                    }
                                                                }
                                                            )
                                                        }
                                                    }
                                                    TooltipIconButton(
                                                        tooltip = stringResource(R.string.preset_card_copy_json_tooltip),
                                                        icon = Icons.Rounded.ContentCopy,
                                                        modifier = Modifier.size(38.dp),
                                                        iconModifier = Modifier.size(20.dp),
                                                        onClick = {
                                                            val cm = context.getSystemService(ClipboardManager::class.java)
                                                            cm.setPrimaryClip(ClipData.newPlainText(savedPack.name, savedPack.rawJson))
                                                            Toast.makeText(context, context.getString(R.string.toast_preset_json_copied), Toast.LENGTH_SHORT).show()
                                                        }
                                                    )
                                                    TooltipIconButton(
                                                        tooltip = stringResource(R.string.preset_card_export_tooltip),
                                                        icon = Icons.Rounded.Download,
                                                        modifier = Modifier.size(38.dp),
                                                        iconModifier = Modifier.size(20.dp),
                                                        onClick = {
                                                            val safeSlug = savedPack.name.lowercase()
                                                                .replace(Regex("[^a-z0-9]+"), "-")
                                                                .trim('-')
                                                                .ifBlank { "preset" }
                                                            pendingExportJson = savedPack.rawJson
                                                            exportLauncher.launch("$safeSlug.ncng.json")
                                                        }
                                                    )
                                                    TooltipIconButton(
                                                        tooltip = stringResource(R.string.action_delete),
                                                        icon = Icons.Rounded.DeleteOutline,
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(38.dp),
                                                        iconModifier = Modifier.size(20.dp),
                                                        onClick = { deletingPreset = savedPack }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Built-in community preset packs (ONLY populated in `foss` flavor; empty in `play` flavor)
                        if (builtInPacks.isNotEmpty()) {
                            Text(stringResource(R.string.hosts_builtin_packs), style = MaterialTheme.typography.titleMedium)
                            builtInPacks.forEachIndexed { idx, (raw, sourceUrl, pack) ->
                                key("builtin-$idx-${pack.packName}") {
                                    val builtInMatch = remember(pack, endpoints, sources, flows, macros) {
                                        PresetPackCodec.resolvePackLibraryMatch(
                                            pack = pack,
                                            endpoints = endpoints,
                                            sources = sources,
                                            flows = flows,
                                            macros = macros
                                        )
                                    }
                                    Card(
                                        shape = RoundedCornerShape(16.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = pack.packName,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (builtInMatch.matchedSourceCount > 0 && pack.remoteSources.isNotEmpty()) {
                                                    Surface(
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = extended.online.copy(alpha = 0.14f)
                                                    ) {
                                                        Text(
                                                            text = stringResource(
                                                                R.string.preset_card_sources_in_library,
                                                                builtInMatch.matchedSourceCount,
                                                                pack.remoteSources.size
                                                            ),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = extended.online,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text(pack.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                                FilledTonalButton(
                                                    onClick = { pickerPackIndex = idx },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(40.dp),
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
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
                                                            container.repository.importPresetPackJson(
                                                                rawJson = raw,
                                                                sourceUrl = sourceUrl
                                                            ).onSuccess { s ->
                                                                Toast.makeText(context, context.getString(R.string.toast_loaded_pack, s.packName), Toast.LENGTH_SHORT).show()
                                                            }
                                                        }
                                                    },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(40.dp),
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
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
            existingSources = sources,
            onLoadFullPack = { rawJson, packName ->
                val matchedUrl = builtInPacks.firstOrNull { it.third.packName == packName }?.second
                pickerPackIndex = null
                scope.launch {
                    container.repository.importPresetPackJson(
                        rawJson = rawJson,
                        sourceUrl = matchedUrl
                    ).onSuccess { s ->
                        Toast.makeText(context, context.getString(R.string.toast_loaded_pack, s.packName), Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onSavePresetOnly = { rawJson, packName, sourceUrl ->
                pickerPackIndex = null
                scope.launch {
                    PresetPackCodec.decode(rawJson).fold(
                        onSuccess = { decoded ->
                            container.repository.savePresetPackOnly(
                                fullPack = decoded,
                                fullRawJson = rawJson,
                                sourceUrl = sourceUrl
                            ).onSuccess { saved ->
                                showToast(context.getString(R.string.toast_preset_saved_only, saved.name))
                            }
                        },
                        onFailure = { err ->
                            showToast(context.getString(R.string.toast_preset_invalid, err.message.orEmpty()), Toast.LENGTH_LONG)
                        }
                    )
                }
            },
            onAddSelectedSources = { pack, pickedSources ->
                val builtInEntry = builtInPacks.firstOrNull { it.third.packName == pack.packName }
                val rawPackJson = builtInEntry?.first ?: PresetPackCodec.encode(pack)
                val builtInUrl = builtInEntry?.second
                pickerPackIndex = null
                scope.launch {
                    val pickedKeys = pickedSources.map { "${it.id}|${it.name}|${it.repo}|${it.url}" }.toSet()
                    val selectedSrcIndices = pack.remoteSources.mapIndexedNotNull { idx, src ->
                        if ("${src.id}|${src.name}|${src.repo}|${src.url}" in pickedKeys) idx else null
                    }.toSet()
                    val combinedSourceIds = existingIds + pickedSources.mapNotNull { it.id.takeIf(String::isNotBlank) }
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
                        sourceUrl = builtInUrl
                    ).onSuccess { summary ->
                        if (endpoints.isEmpty() && summary.endpointsCount > 0) {
                            val autoSelectId = pack.endpoints.firstOrNull()?.id?.takeIf { it.isNotBlank() }
                                ?: container.repository.endpoints.first().firstOrNull()?.id
                            autoSelectId?.let { container.repository.setSelectedEndpointId(it) }
                        }
                        showToast(
                            context.getString(R.string.toast_added_selected_repos, summary.sourcesCount, pack.packName)
                        )
                    }
                }
            },
            onDismiss = { pickerPackIndex = null }
        )
    }

    if (showImportDialog) {
        ImportPresetDialog(
            fetcher = container.remoteSourceFetcher,
            onPickFile = {
                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onPresetLoaded = { loaded ->
                showImportDialog = false
                pendingImport = loaded
            },
            onDismiss = { showImportDialog = false }
        )
    }

    val activePending = pendingImport
    if (activePending != null) {
        PresetPackCherryPickSheet(
            pending = activePending,
            existingEndpointIds = remember(endpoints) { endpoints.map { it.id }.toSet() },
            existingSourceIds = remember(sources) { sources.map { it.id }.toSet() },
            existingFlowIds = remember(flows) { flows.map { it.flow.id }.toSet() },
            existingMacroIds = remember(macros) { macros.map { it.id }.toSet() },
            existingEndpoints = endpoints,
            existingSources = sources,
            existingFlows = flows,
            existingMacros = macros,
            hasAnyEndpoints = endpoints.isNotEmpty(),
            onImportSelected = { epIdxs, srcIdxs, flowIdxs, macroIdxs ->
                pendingImport = null
                scope.launch {
                    val hadNoEndpoints = endpoints.isEmpty()
                    container.repository.importSelectedFromPresetPack(
                        fullPack = activePending.pack,
                        fullRawJson = activePending.rawJson,
                        selectedEndpointIndices = epIdxs,
                        selectedSourceIndices = srcIdxs,
                        selectedFlowIndices = flowIdxs,
                        selectedMacroIndices = macroIdxs,
                        sourceUrl = activePending.sourceUrl,
                        existingPackId = activePending.existingPackId,
                        etag = activePending.etag
                    ).fold(
                        onSuccess = { s ->
                            if (hadNoEndpoints && s.endpointsCount > 0) {
                                val firstExplicitId = epIdxs.minOrNull()?.let { firstIdx ->
                                    activePending.pack.endpoints.getOrNull(firstIdx)?.id
                                        ?.takeIf { it.isNotBlank() }
                                }
                                val autoSelectId = firstExplicitId
                                    ?: container.repository.endpoints.first().firstOrNull()?.id
                                autoSelectId?.let { container.repository.setSelectedEndpointId(it) }
                            }
                            showToast(
                                context.getString(
                                    R.string.toast_preset_imported,
                                    s.packName,
                                    s.endpointsCount,
                                    s.sourcesCount,
                                    s.flowsCount
                                ),
                                Toast.LENGTH_LONG
                            )
                        },
                        onFailure = { err ->
                            showToast(
                                context.getString(R.string.toast_preset_invalid, err.message.orEmpty()),
                                Toast.LENGTH_LONG
                            )
                        }
                    )
                }
            },
            onImportAll = {
                pendingImport = null
                scope.launch {
                    val hadNoEndpoints = endpoints.isEmpty()
                    container.repository.importPresetPack(
                        pack = activePending.pack,
                        rawJson = activePending.rawJson,
                        sourceUrl = activePending.sourceUrl,
                        existingPackId = activePending.existingPackId,
                        etag = activePending.etag
                    ).fold(
                        onSuccess = { s ->
                            if (hadNoEndpoints && s.endpointsCount > 0) {
                                val firstExplicitId = activePending.pack.endpoints.firstOrNull()?.id
                                    ?.takeIf { it.isNotBlank() }
                                val autoSelectId = firstExplicitId
                                    ?: container.repository.endpoints.first().firstOrNull()?.id
                                autoSelectId?.let { container.repository.setSelectedEndpointId(it) }
                            }
                            showToast(
                                context.getString(
                                    R.string.toast_preset_imported,
                                    s.packName,
                                    s.endpointsCount,
                                    s.sourcesCount,
                                    s.flowsCount
                                ),
                                Toast.LENGTH_LONG
                            )
                        },
                        onFailure = { err ->
                            showToast(
                                context.getString(R.string.toast_preset_invalid, err.message.orEmpty()),
                                Toast.LENGTH_LONG
                            )
                        }
                    )
                }
            },
            onSavePresetOnly = if (activePending.existingPackId == null) {
                {
                    pendingImport = null
                    scope.launch {
                        container.repository.savePresetPackOnly(
                            fullPack = activePending.pack,
                            fullRawJson = activePending.rawJson,
                            sourceUrl = activePending.sourceUrl,
                            existingPackId = activePending.existingPackId,
                            etag = activePending.etag
                        ).fold(
                            onSuccess = { saved ->
                                showToast(context.getString(R.string.toast_preset_saved_only, saved.name))
                            },
                            onFailure = { err ->
                                showToast(
                                    context.getString(R.string.toast_preset_invalid, err.message.orEmpty()),
                                    Toast.LENGTH_LONG
                                )
                            }
                        )
                    }
                }
            } else {
                null
            },
            onDismiss = { pendingImport = null }
        )
    }

    if (showSavePresetDialog) {
        val portableCount = remember(sources) {
            sources.count { it.kindEnum() != BinarySourceKind.LOCAL_SAF }
        }
        SavePresetDialog(
            endpointsCount = endpoints.size,
            portableSourcesCount = portableCount,
            flowsCount = flows.size,
            macrosCount = macros.size,
            onSave = { name, desc ->
                showSavePresetDialog = false
                scope.launch {
                    container.repository.saveCurrentSetupAsPresetPack(name, desc).fold(
                        onSuccess = { saved ->
                            showToast(context.getString(R.string.toast_preset_saved, saved.name))
                        },
                        onFailure = { err ->
                            showToast(
                                context.getString(R.string.toast_preset_invalid, err.message.orEmpty()),
                                Toast.LENGTH_LONG
                            )
                        }
                    )
                }
            },
            onDismiss = { showSavePresetDialog = false }
        )
    }

    val activeDeleting = deletingPreset
    if (activeDeleting != null) {
        val linkedCount = remember(activeDeleting, endpoints, sources, flows, macros) {
            val decoded = PresetPackCodec.decode(activeDeleting.rawJson).getOrNull()
            PresetPackCodec.resolvePackLibraryMatch(
                pack = decoded,
                endpoints = endpoints,
                sources = sources,
                flows = flows,
                macros = macros,
                trackedEndpointIds = activeDeleting.endpointIdList(),
                trackedSourceIds = activeDeleting.sourceIdList(),
                trackedFlowIds = activeDeleting.flowIdList(),
                trackedMacroIds = activeDeleting.macroIdList()
            ).totalMatchedCount
        }
        DeletePresetDialog(
            pack = activeDeleting,
            linkedItemsInLibraryCount = linkedCount,
            onDeleteEntryOnly = {
                deletingPreset = null
                scope.launch {
                    container.repository.deleteSavedPresetPack(activeDeleting.id, alsoDeleteImportedItems = false)
                    showToast(context.getString(R.string.toast_preset_deleted, activeDeleting.name))
                }
            },
            onDeleteWithItems = {
                deletingPreset = null
                scope.launch {
                    container.repository.deleteSavedPresetPack(activeDeleting.id, alsoDeleteImportedItems = true)
                    showToast(context.getString(R.string.toast_preset_deleted, activeDeleting.name))
                }
            },
            onDismiss = { deletingPreset = null }
        )
    }

    if (showDiscovery) {
        LanDiscoveryBottomSheet(
            lanStatus = lanStatus,
            discoveryEngine = container.lanDiscovery,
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

@Composable
private fun formatPresetLiveSummary(pack: PresetPackV1, match: PresetLibraryMatch): String {
    fun ratio(matched: Int, total: Int): String = if (matched > 0) "$matched/$total" else "$total"
    val parts = buildList {
        if (pack.endpoints.isNotEmpty()) {
            add(stringResource(R.string.preset_summary_hosts_segment, ratio(match.matchedEndpointCount, pack.endpoints.size)))
        }
        if (pack.remoteSources.isNotEmpty()) {
            add(stringResource(R.string.preset_summary_sources_segment, ratio(match.matchedSourceCount, pack.remoteSources.size)))
        }
        if (pack.flows.isNotEmpty()) {
            add(stringResource(R.string.preset_summary_flows_segment, ratio(match.matchedFlowCount, pack.flows.size)))
        }
        if (pack.macros.isNotEmpty()) {
            add(stringResource(R.string.preset_summary_macros_segment, ratio(match.matchedMacroCount, pack.macros.size)))
        }
    }
    return parts.joinToString(" • ")
}
