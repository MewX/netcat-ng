package org.mewx.nc.ui.terminal

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mewx.nc.AppContainer
import org.mewx.nc.DEFAULT_TCP_PORT
import org.mewx.nc.R
import org.mewx.nc.data.db.TerminalMacroEntity
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.data.prefs.WorkspaceMode
import org.mewx.nc.engine.EntryDirection
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.IpAddressFamily
import org.mewx.nc.engine.LineEnding
import org.mewx.nc.engine.NetcatCommandFormatter
import org.mewx.nc.engine.ProxyConfig
import org.mewx.nc.engine.ProxyProtocol
import org.mewx.nc.engine.SessionState
import org.mewx.nc.engine.TlsConfig
import org.mewx.nc.engine.TransportProtocol
import org.mewx.nc.ui.NetcatTestTags
import org.mewx.nc.ui.components.IpFamilySelectorRow
import org.mewx.nc.ui.components.NetcatBrandTopBar
import org.mewx.nc.ui.components.NetcatConnectedButtonGroup
import org.mewx.nc.ui.components.PasteNcCommandDialog
import org.mewx.nc.ui.components.ProxyConfigFields
import org.mewx.nc.ui.components.TooltipIconButton
import org.mewx.nc.ui.theme.LocalNetcatExtendedColors
import org.mewx.nc.ui.theme.MonoTelemetryStyle
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private enum class TerminalViewFormat(val label: String) {
    UTF8("UTF-8"),
    HEX("HEX"),
    DUAL("Dual")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalScreen(
    container: AppContainer,
    settings: AppSettingsState,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val extended = LocalNetcatExtendedColors.current

    val session = container.terminalSession
    val snap by session.snapshot.collectAsState()
    val endpoints by container.endpointsState.collectAsState()
    val macros by container.macrosState.collectAsState()

    var useUdp by remember { mutableStateOf(false) }
    var ipFamily by remember { mutableStateOf(IpAddressFamily.AUTO) }
    var idleTimeoutSec by remember { mutableStateOf(0) }
    var tlsEnabled by remember { mutableStateOf(false) }
    var tlsVerify by remember { mutableStateOf(true) }
    var proxyProtocol by remember { mutableStateOf(ProxyProtocol.SOCKS5) }
    var proxyEndpointText by remember { mutableStateOf("") }
    var viewFormat by remember { mutableStateOf(TerminalViewFormat.UTF8) }
    var sendAsHex by remember { mutableStateOf(false) }
    var lineEnding by remember { mutableStateOf(LineEnding.CRLF) }
    // Trap: do NOT key remember(endpoints) here — Room re-emissions (like RTT updates or adding
    // another host) would wipe out a custom host/port the user is typing in Terminal!
    var hostText by remember { mutableStateOf(endpoints.firstOrNull()?.host ?: "192.168.1.50") }
    var portText by remember { mutableStateOf((endpoints.firstOrNull()?.port ?: DEFAULT_TCP_PORT).toString()) }
    var userEditedTarget by remember { mutableStateOf(endpoints.isNotEmpty()) }
    LaunchedEffect(endpoints) {
        if (!userEditedTarget && endpoints.isNotEmpty()) {
            hostText = endpoints.first().host
            portText = endpoints.first().port.toString()
            userEditedTarget = true
        }
    }
    var inputText by remember { mutableStateOf("") }
    var showAddMacroDialog by remember { mutableStateOf(false) }
    var showTerminalOptionsDialog by remember { mutableStateOf(false) }
    var showPasteNcDialog by remember { mutableStateOf(false) }
    var showExportMenu by remember { mutableStateOf(false) }
    var exportAsHexDump by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    LaunchedEffect(snap.entries.size) {
        if (snap.entries.isNotEmpty()) {
            listState.animateScrollToItem(snap.entries.lastIndex)
        }
    }

    val exportLogLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val logBody = session.formatExportLog(asHexDump = exportAsHexDump)
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val out = context.contentResolver.openOutputStream(uri, "w")
                            ?: throw IOException("Unable to open destination file")
                        out.use { it.write(logBody.toByteArray(Charsets.UTF_8)) }
                    }
                }
                result.fold(
                    onSuccess = {
                        Toast.makeText(context, context.getString(R.string.toast_log_exported), Toast.LENGTH_SHORT).show()
                    },
                    onFailure = { err ->
                        Toast.makeText(
                            context,
                            context.getString(R.string.toast_backup_failed, err.message.orEmpty()),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                )
            }
        }
    }

    val isActive = snap.state == SessionState.CONNECTED || snap.state == SessionState.CONNECTING

    Scaffold(
        topBar = {
            NetcatBrandTopBar(
                title = {
                    Column {
                        Text(stringResource(R.string.terminal_title), style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "TX ${HexCodec.formatBytesReadable(snap.txBytes)} • RX ${HexCodec.formatBytesReadable(snap.rxBytes)}",
                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                            color = extended.onTopBarMuted
                        )
                    }
                },
                actions = {
                    Box {
                        TooltipIconButton(
                            tooltip = stringResource(R.string.action_export_log),
                            icon = Icons.Rounded.Download,
                            onClick = { showExportMenu = true }
                        )
                        DropdownMenu(
                            expanded = showExportMenu,
                            onDismissRequest = { showExportMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_export_text)) },
                                onClick = {
                                    showExportMenu = false
                                    exportAsHexDump = false
                                    exportLogLauncher.launch("netcat-ng-session.txt")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_export_hexdump)) },
                                onClick = {
                                    showExportMenu = false
                                    exportAsHexDump = true
                                    exportLogLauncher.launch("netcat-ng-hexdump.txt")
                                }
                            )
                        }
                    }
                    TooltipIconButton(
                        tooltip = stringResource(R.string.action_clear_log),
                        icon = Icons.Rounded.DeleteSweep,
                        onClick = { session.clearLog() }
                    )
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
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Protocol + MD3e Connected Format bar
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilledTonalButton(
                    onClick = { useUdp = !useUdp },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) { Text(if (useUdp) "UDP" else "TCP") }

                val formats = TerminalViewFormat.entries
                NetcatConnectedButtonGroup(
                    labels = formats.map { it.label },
                    selectedIndex = formats.indexOf(viewFormat).coerceAtLeast(0),
                    onSelect = { idx ->
                        val picked = formats[idx]
                        viewFormat = picked
                        sendAsHex = (picked == TerminalViewFormat.HEX)
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            // Pro Mode $ nc CLI mirror (clickable to configure -4/-6/-w/-c/-X/-x or paste nc command)
            if (settings.workspaceMode == WorkspaceMode.PRO) {
                val cmdPreview = NetcatCommandFormatter.formatTerminalCommand(
                    host = hostText.trim(),
                    port = portText.toIntOrNull() ?: DEFAULT_TCP_PORT,
                    protocol = if (useUdp) TransportProtocol.UDP else TransportProtocol.TCP,
                    ipFamily = ipFamily,
                    lineEnding = lineEnding,
                    idleTimeoutSec = idleTimeoutSec,
                    tlsEnabled = !useUdp && tlsEnabled,
                    tlsVerify = tlsVerify,
                    proxySpec = if (!useUdp) proxyEndpointText.trim().takeIf { it.isNotEmpty() } else null,
                    proxyProtocolFlag = if (!useUdp && proxyEndpointText.isNotBlank()) proxyProtocol.openBsdFlag else null
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .clickable { showTerminalOptionsDialog = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$ $cmdPreview",
                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (endpoints.size > 1 && !isActive) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    items(endpoints.take(6), key = { it.id }) { ep ->
                        AssistChip(
                            onClick = {
                                userEditedTarget = true
                                hostText = ep.host
                                portText = ep.port.toString()
                            },
                            label = { Text("${ep.name} :${ep.port}") }
                        )
                    }
                }
            }

            // Connection bar
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = hostText,
                    onValueChange = {
                        userEditedTarget = true
                        hostText = it
                    },
                    label = { Text(stringResource(R.string.label_host_ip)) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1.7f)
                        .testTag(NetcatTestTags.TERMINAL_HOST_INPUT)
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = {
                        userEditedTarget = true
                        portText = it.filter(Char::isDigit).take(5)
                    },
                    label = { Text(stringResource(R.string.label_port)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(0.9f)
                        .testTag(NetcatTestTags.TERMINAL_PORT_INPUT)
                )
                Button(
                    modifier = Modifier.testTag(NetcatTestTags.TERMINAL_CONNECT_BTN),
                    onClick = {
                        if (isActive) {
                            session.disconnect()
                        } else {
                            val p = portText.toIntOrNull()
                            if (hostText.isBlank() || p == null || p !in 1..65535) {
                                Toast.makeText(context, context.getString(R.string.toast_invalid_host_port), Toast.LENGTH_SHORT).show()
                            } else if (useUdp) {
                                session.startUdpClient(
                                    host = hostText.trim(),
                                    port = p,
                                    ipFamily = ipFamily,
                                    idleTimeoutMs = idleTimeoutSec * 1_000
                                )
                            } else {
                                val parsedProxy = proxyEndpointText.trim().takeIf { it.isNotEmpty() }?.let { spec ->
                                    runCatching { ProxyConfig.parse(spec, proxyProtocol) }.getOrElse { err ->
                                        Toast.makeText(context, err.message ?: "Invalid proxy", Toast.LENGTH_SHORT).show()
                                        return@Button
                                    }
                                }
                                session.connectTcp(
                                    host = hostText.trim(),
                                    port = p,
                                    ipFamily = ipFamily,
                                    idleTimeoutMs = idleTimeoutSec * 1_000,
                                    tlsConfig = if (tlsEnabled) TlsConfig(enabled = true, verifyCertificate = tlsVerify) else null,
                                    proxyConfig = parsedProxy
                                )
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isActive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primaryContainer,
                        contentColor = if (isActive) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Text(stringResource(if (isActive) R.string.action_close else R.string.action_open))
                }
            }

            // Log viewport
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                val timeFmt = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(snap.entries, key = { it.id }) { entry ->
                        val bg = when (entry.direction) {
                            EntryDirection.TX -> extended.brandGlow.copy(alpha = 0.14f)
                            EntryDirection.RX -> MaterialTheme.colorScheme.surfaceContainerHigh
                            EntryDirection.SYSTEM -> MaterialTheme.colorScheme.surfaceContainerLow
                        }
                        val dirColor = when (entry.direction) {
                            EntryDirection.TX -> MaterialTheme.colorScheme.primary
                            EntryDirection.RX -> extended.online
                            EntryDirection.SYSTEM -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(bg)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${entry.direction} • ${timeFmt.format(Date(entry.timestampMs))}",
                                    style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                                    color = dirColor
                                )
                                if (entry.bytes.isNotEmpty()) {
                                    Text(
                                        text = "${entry.bytes.size} B",
                                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (entry.direction == EntryDirection.SYSTEM || viewFormat != TerminalViewFormat.HEX) {
                                Text(
                                    text = entry.utf8Text.trimEnd('\r', '\n'),
                                    style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall)
                                )
                            }
                            if (entry.direction != EntryDirection.SYSTEM && viewFormat != TerminalViewFormat.UTF8) {
                                Text(
                                    text = entry.hexText,
                                    style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }
                    }
                }
            }

            // Pinned Macro Chips + TCP EOF (-N) action bar
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (!useUdp && snap.state == SessionState.CONNECTED && !snap.outputHalfClosed && !tlsEnabled) {
                    item(key = "send-eof") {
                        AssistChip(
                            onClick = {
                                scope.launch {
                                    session.shutdownOutput()
                                        .onSuccess {
                                            Toast.makeText(context, context.getString(R.string.toast_eof_sent), Toast.LENGTH_SHORT).show()
                                        }
                                        .onFailure {
                                            Toast.makeText(context, it.message, Toast.LENGTH_SHORT).show()
                                        }
                                }
                            },
                            label = { Text(stringResource(R.string.terminal_send_eof)) }
                        )
                    }
                }
                items(macros, key = { it.id }) { macro ->
                    AssistChip(
                        onClick = {
                            scope.launch {
                                val res = if (macro.format.equals("HEX", ignoreCase = true)) {
                                    session.sendHex(macro.payload)
                                } else {
                                    val le = runCatching { LineEnding.valueOf(macro.lineEnding) }.getOrDefault(LineEnding.CRLF)
                                    session.sendText(macro.payload, le)
                                }
                                res.onFailure { Toast.makeText(context, it.message, Toast.LENGTH_SHORT).show() }
                            }
                        },
                        label = { Text(macro.label) }
                    )
                }
                item(key = "add-macro") {
                    AssistChip(
                        modifier = Modifier.testTag(NetcatTestTags.TERMINAL_ADD_MACRO_BTN),
                        onClick = { showAddMacroDialog = true },
                        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(stringResource(R.string.terminal_add_macro)) }
                    )
                }
            }

            // Composer
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            stringResource(
                                if (sendAsHex) R.string.terminal_input_hex_hint else R.string.terminal_input_utf8_hint
                            )
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(NetcatTestTags.TERMINAL_INPUT_FIELD)
                )
                FilledTonalButton(
                    onClick = {
                        val entries = LineEnding.entries
                        lineEnding = entries[(entries.indexOf(lineEnding) + 1) % entries.size]
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Text(if (sendAsHex) "HEX" else lineEnding.label, style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelMedium))
                }
                TooltipIconButton(
                    tooltip = stringResource(R.string.action_send),
                    icon = Icons.AutoMirrored.Rounded.Send,
                    tint = MaterialTheme.colorScheme.primary,
                    enabled = inputText.isNotEmpty() && snap.state == SessionState.CONNECTED,
                    modifier = Modifier.testTag(NetcatTestTags.TERMINAL_SEND_BTN),
                    onClick = {
                        val text = inputText
                        scope.launch {
                            val res = if (sendAsHex) session.sendHex(text) else session.sendText(text, lineEnding)
                            res.onSuccess { inputText = "" }
                                .onFailure { Toast.makeText(context, it.message, Toast.LENGTH_SHORT).show() }
                        }
                    }
                )
            }
        }
    }

    if (showAddMacroDialog) {
        AddMacroDialog(
            onDismiss = { showAddMacroDialog = false },
            onSave = { macro ->
                scope.launch { container.repository.saveMacro(macro) }
                showAddMacroDialog = false
            }
        )
    }

    if (showTerminalOptionsDialog) {
        val optionsSheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        )
        ModalBottomSheet(
            onDismissRequest = { showTerminalOptionsDialog = false },
            sheetState = optionsSheetState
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
                        showTerminalOptionsDialog = false
                        showPasteNcDialog = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.nc_paste_cmd_button))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(stringResource(R.string.nc_opt_ip_family), style = MaterialTheme.typography.labelLarge)
                IpFamilySelectorRow(selected = ipFamily, onSelect = { ipFamily = it })

                Text(stringResource(R.string.nc_opt_idle_timeout), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(0, 10, 30).forEach { sec ->
                        val selected = idleTimeoutSec == sec
                        FilledTonalButton(
                            onClick = { idleTimeoutSec = sec },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            colors = if (selected) ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ) else ButtonDefaults.filledTonalButtonColors()
                        ) {
                            Text(
                                if (sec == 0) stringResource(R.string.nc_opt_timeout_none)
                                else stringResource(R.string.nc_opt_timeout_sec, sec)
                            )
                        }
                    }
                }

                if (!useUdp) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(stringResource(R.string.nc_opt_tls_enable), modifier = Modifier.weight(1f))
                        Switch(checked = tlsEnabled, onCheckedChange = { tlsEnabled = it })
                    }
                    if (tlsEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stringResource(R.string.nc_opt_tls_verify), modifier = Modifier.weight(1f))
                            Switch(checked = tlsVerify, onCheckedChange = { tlsVerify = it })
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ProxyConfigFields(
                        protocol = proxyProtocol,
                        onSelectProtocol = { proxyProtocol = it },
                        endpointText = proxyEndpointText,
                        onEndpointChange = { proxyEndpointText = it }
                    )
                }

                TextButton(
                    onClick = { showTerminalOptionsDialog = false },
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
                userEditedTarget = true
                parsed.host?.let { hostText = it }
                portText = parsed.port.toString()
                useUdp = (parsed.protocol == TransportProtocol.UDP)
                ipFamily = parsed.ipFamily
                lineEnding = parsed.lineEnding
                idleTimeoutSec = parsed.timeoutSec
                tlsEnabled = parsed.tlsEnabled
                tlsVerify = parsed.tlsVerify
                if (parsed.proxyConfig != null) {
                    proxyProtocol = parsed.proxyConfig!!.protocol
                    proxyEndpointText = parsed.proxyConfig!!.formatEndpoint()
                } else {
                    proxyEndpointText = ""
                }
                showPasteNcDialog = false
                Toast.makeText(context, context.getString(R.string.toast_nc_cmd_applied, raw), Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun AddMacroDialog(
    onDismiss: () -> Unit,
    onSave: (TerminalMacroEntity) -> Unit
) {
    var label by remember { mutableStateOf("") }
    var payload by remember { mutableStateOf("") }
    var isHex by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.terminal_dialog_macro_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(stringResource(R.string.terminal_macro_label_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = payload,
                    onValueChange = { payload = it },
                    label = {
                        Text(
                            stringResource(
                                if (isHex) R.string.terminal_macro_hex_hint else R.string.terminal_macro_text_hint
                            )
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.terminal_macro_send_hex))
                    androidx.compose.material3.Switch(checked = isHex, onCheckedChange = { isHex = it })
                }
            }
        },
        confirmButton = {
            Button(
                enabled = label.isNotBlank() && payload.isNotBlank(),
                onClick = {
                    onSave(
                        TerminalMacroEntity(
                            id = "macro-${UUID.randomUUID()}",
                            label = label.trim(),
                            payload = payload,
                            format = if (isHex) "HEX" else "UTF8",
                            lineEnding = if (isHex) "NONE" else "CRLF"
                        )
                    )
                }
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}
