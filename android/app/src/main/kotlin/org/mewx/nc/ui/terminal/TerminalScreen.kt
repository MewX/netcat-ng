package org.mewx.nc.ui.terminal

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.mewx.nc.AppContainer
import org.mewx.nc.DEFAULT_TCP_PORT
import org.mewx.nc.R
import org.mewx.nc.data.db.TerminalMacroEntity
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.data.prefs.WorkspaceMode
import org.mewx.nc.engine.EntryDirection
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.LineEnding
import org.mewx.nc.engine.SessionState
import org.mewx.nc.ui.components.NetcatBrandTopBar
import org.mewx.nc.ui.components.NetcatConnectedButtonGroup
import org.mewx.nc.ui.components.TooltipIconButton
import org.mewx.nc.ui.theme.LocalNetcatExtendedColors
import org.mewx.nc.ui.theme.MonoTelemetryStyle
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
    val endpoints by container.repository.endpoints.collectAsState(initial = emptyList())
    val macros by container.repository.macros.collectAsState(initial = emptyList())

    var useUdp by remember { mutableStateOf(false) }
    var viewFormat by remember { mutableStateOf(TerminalViewFormat.UTF8) }
    var sendAsHex by remember { mutableStateOf(false) }
    var lineEnding by remember { mutableStateOf(LineEnding.CRLF) }
    var hostText by remember(endpoints) { mutableStateOf(endpoints.firstOrNull()?.host ?: "192.168.1.50") }
    var portText by remember(endpoints) { mutableStateOf((endpoints.firstOrNull()?.port ?: DEFAULT_TCP_PORT).toString()) }
    var inputText by remember { mutableStateOf("") }
    var showAddMacroDialog by remember { mutableStateOf(false) }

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
                val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
                val logBody = snap.entries.joinToString("\n") { e ->
                    val ts = fmt.format(Date(e.timestampMs))
                    "[$ts] [${e.direction}] ${e.peer}: ${e.utf8Text.replace("\r", "\\r").replace("\n", "\\n")}"
                }
                runCatching {
                    context.contentResolver.openOutputStream(uri, "w")?.use { it.write(logBody.toByteArray()) }
                }.onSuccess {
                    Toast.makeText(context, context.getString(R.string.toast_log_exported), Toast.LENGTH_SHORT).show()
                }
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
                    TooltipIconButton(
                        tooltip = stringResource(R.string.action_export_log),
                        icon = Icons.Rounded.Download,
                        onClick = { exportLogLauncher.launch("netcat-ng-session.txt") }
                    )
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

            // Pro Mode $ nc CLI mirror & quick saved host picker
            if (settings.workspaceMode == WorkspaceMode.PRO) {
                val cmdPreview = if (useUdp) "nc -u ${hostText.trim()} $portText" else "nc ${hostText.trim()} $portText"
                Text(
                    text = "$ $cmdPreview",
                    style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (endpoints.size > 1 && !isActive) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    items(endpoints.take(6), key = { it.id }) { ep ->
                        AssistChip(
                            onClick = {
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
                    onValueChange = { hostText = it },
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
                Button(
                    onClick = {
                        if (isActive) {
                            session.disconnect()
                        } else {
                            val p = portText.toIntOrNull()
                            if (hostText.isBlank() || p == null || p !in 1..65535) {
                                Toast.makeText(context, context.getString(R.string.toast_invalid_host_port), Toast.LENGTH_SHORT).show()
                            } else if (useUdp) {
                                session.startUdpClient(hostText.trim(), p)
                            } else {
                                session.connectTcp(hostText.trim(), p)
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

            // Pinned Macro Chips bar
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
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
                    modifier = Modifier.weight(1f)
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
                    enabled = inputText.isNotEmpty() && isActive,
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
