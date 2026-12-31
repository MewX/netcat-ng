package org.mewx.nc.ui.listen

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.mewx.nc.AppContainer
import org.mewx.nc.DEFAULT_TCP_PORT
import org.mewx.nc.R
import org.mewx.nc.data.db.TransferDirection
import org.mewx.nc.data.db.TransferHistoryEntity
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.InteractiveSocketSession
import org.mewx.nc.engine.IpAddressFamily
import org.mewx.nc.engine.LineEnding
import org.mewx.nc.engine.NetcatCommandFormatter
import org.mewx.nc.engine.ReceiveEvent
import org.mewx.nc.engine.SessionState
import org.mewx.nc.engine.TcpReceiveConfig
import org.mewx.nc.engine.TransportProtocol
import org.mewx.nc.service.TransferForegroundService
import org.mewx.nc.ui.NetcatTestTags
import org.mewx.nc.ui.components.IpFamilySelectorRow
import org.mewx.nc.ui.components.NetcatBrandTopBar
import org.mewx.nc.ui.components.NetcatConnectedButtonGroup
import org.mewx.nc.ui.components.QrCodeBitmap
import org.mewx.nc.ui.components.TooltipIconButton
import org.mewx.nc.ui.theme.LocalNetcatExtendedColors
import org.mewx.nc.ui.theme.MonoTelemetryStyle
import java.io.Closeable
import java.io.IOException

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ListenScreen(
    container: AppContainer,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val extended = LocalNetcatExtendedColors.current
    val lanStatus by container.networkBinder.status.collectAsState()

    var fileReceiveMode by remember { mutableStateOf(true) }
    var portText by remember { mutableStateOf(DEFAULT_TCP_PORT.toString()) }
    var ipFamily by remember { mutableStateOf(IpAddressFamily.AUTO) }
    var broadcastMdns by remember { mutableStateOf(true) }
    var outputUri by remember { mutableStateOf<Uri?>(null) }
    var outputFileName by remember { mutableStateOf("received.bin") }
    var statusText by remember { mutableStateOf(context.getString(R.string.listen_status_idle)) }
    var receivedSha by remember { mutableStateOf<String?>(null) }
    var listening by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }
    var listenJob by remember { mutableStateOf<Job?>(null) }
    var mdnsHandle by remember { mutableStateOf<Closeable?>(null) }
    var previousCancelHandler by remember { mutableStateOf<(() -> Unit)?>(null) }
    var activeCancelHandler by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun restoreCancelHandler() {
        val owned = activeCancelHandler
        if (owned != null && TransferForegroundService.cancelHandler === owned) {
            TransferForegroundService.cancelHandler = previousCancelHandler
        }
        activeCancelHandler = null
        previousCancelHandler = null
    }

    fun stopFileReceive() {
        listenJob?.cancel()
        listenJob = null
        runCatching { mdnsHandle?.close() }
        mdnsHandle = null
        if (listening) {
            listening = false
            TransferForegroundService.stop(context)
        }
        restoreCancelHandler()
    }

    // Ephemeral TCP/UDP log server mode
    val logServer = remember { InteractiveSocketSession(container.networkBinder, maxEntries = 2_000) }
    val logSnap by logServer.snapshot.collectAsState()
    var logUseUdp by remember { mutableStateOf(false) }
    var keepOpen by remember { mutableStateOf(true) }
    var autoReplyText by remember { mutableStateOf("") }
    var interactiveReplyText by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose {
            // Trap: navigating away from ListenScreen while receiving MUST stop the foreground
            // service and restore TransferCoordinator's cancelHandler so notifications never stick.
            stopFileReceive()
            logServer.close()
        }
    }

    val createDocLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            outputUri = uri
            outputFileName = org.mewx.nc.data.NetcatRepository.inspectSafUri(context, uri).displayName
        }
    }

    val portNum = portText.toIntOrNull()
    val portError = when {
        portNum == null -> stringResource(R.string.listen_port_err_empty)
        portNum in 1..1023 -> stringResource(R.string.listen_port_err_privileged)
        portNum !in 1024..65535 -> stringResource(R.string.listen_port_err_range)
        else -> null
    }
    val localIp = when {
        ipFamily == IpAddressFamily.IPV6_ONLY && !lanStatus.localIpv6.isNullOrBlank() -> lanStatus.localIpv6!!
        else -> lanStatus.localIpv4 ?: lanStatus.localIpv6 ?: "<phone-ip>"
    }
    val ncCommand = NetcatCommandFormatter.formatPeerSendCommand(
        localAddress = localIp,
        port = portNum ?: DEFAULT_TCP_PORT,
        fileName = "file.bin",
        ipFamily = ipFamily
    )
    val serverCliMirror = NetcatCommandFormatter.formatListenCommand(
        port = portNum ?: DEFAULT_TCP_PORT,
        protocol = if (logUseUdp) TransportProtocol.UDP else TransportProtocol.TCP,
        keepOpen = keepOpen,
        ipFamily = ipFamily
    )

    Scaffold(
        topBar = {
            NetcatBrandTopBar(
                title = { Text(stringResource(R.string.listen_title)) },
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            NetcatConnectedButtonGroup(
                labels = listOf(
                    stringResource(R.string.listen_tab_file),
                    stringResource(R.string.listen_tab_server)
                ),
                selectedIndex = if (fileReceiveMode) 0 else 1,
                onSelect = { fileReceiveMode = (it == 0) }
            )

            OutlinedTextField(
                value = portText,
                onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                label = { Text(stringResource(R.string.listen_port_label)) },
                isError = portError != null,
                supportingText = portError?.let { { Text(it) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(NetcatTestTags.LISTEN_PORT_INPUT)
            )

            IpFamilySelectorRow(
                selected = ipFamily,
                onSelect = { ipFamily = it }
            )

            if (fileReceiveMode) {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (listening) {
                            CircularWavyProgressIndicator(modifier = Modifier.size(64.dp))
                        }
                        Text(
                            text = "$localIp:${portNum ?: DEFAULT_TCP_PORT}",
                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.headlineSmall),
                            color = MaterialTheme.colorScheme.primary
                        )
                        lanStatus.localIpv6?.takeIf { it != localIp }?.let { v6 ->
                            Text(
                                text = stringResource(R.string.listen_ipv6_label, v6),
                                style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (receivedSha != null) extended.online else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        receivedSha?.let { sha ->
                            Text(
                                text = "SHA-256: ${sha.take(20)}…",
                                style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                                color = extended.online
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "$ $ncCommand",
                                style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                                modifier = Modifier.weight(1f)
                            )
                            TooltipIconButton(
                                tooltip = stringResource(R.string.action_copy_command),
                                icon = Icons.Rounded.ContentCopy,
                                modifier = Modifier.testTag(NetcatTestTags.LISTEN_COPY_CMD_BTN),
                                iconModifier = Modifier.size(18.dp),
                                onClick = {
                                    val cm = context.getSystemService(ClipboardManager::class.java)
                                    cm.setPrimaryClip(ClipData.newPlainText("nc command", ncCommand))
                                    Toast.makeText(context, context.getString(R.string.toast_copied_command), Toast.LENGTH_SHORT).show()
                                }
                            )
                            TooltipIconButton(
                                tooltip = stringResource(R.string.action_show_qr),
                                icon = Icons.Rounded.QrCode2,
                                modifier = Modifier.testTag(NetcatTestTags.LISTEN_QR_BTN),
                                iconModifier = Modifier.size(18.dp),
                                onClick = { showQrDialog = true }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.listen_output_file_label), style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = if (outputUri != null) outputFileName else stringResource(R.string.listen_output_file_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(onClick = { createDocLauncher.launch("received.bin") }) {
                                Text(stringResource(R.string.action_choose))
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stringResource(R.string.listen_broadcast_mdns), style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = broadcastMdns, onCheckedChange = { broadcastMdns = it })
                        }

                        Button(
                            enabled = portError == null && (listening || outputUri != null),
                            onClick = {
                                if (listening) {
                                    stopFileReceive()
                                    statusText = context.getString(R.string.listen_status_stopped)
                                } else {
                                    val targetUri = outputUri ?: return@Button
                                    val validPort = portNum ?: return@Button
                                    receivedSha = null
                                    listening = true
                                    statusText = "Listening on :$validPort…"
                                    if (broadcastMdns) {
                                        mdnsHandle = container.lanDiscovery.advertiseNetcatListener(context, validPort)
                                    }
                                    previousCancelHandler = TransferForegroundService.cancelHandler
                                    val handler: () -> Unit = {
                                        scope.launch {
                                            stopFileReceive()
                                            statusText = context.getString(R.string.listen_status_stopped)
                                        }
                                    }
                                    activeCancelHandler = handler
                                    TransferForegroundService.cancelHandler = handler
                                    TransferForegroundService.startOrUpdate(context, "Listening TCP :$validPort", "Waiting for incoming stream…")
                                    listenJob = scope.launch {
                                        try {
                                            container.tcpReceiver.receiveSingleFile(
                                                config = TcpReceiveConfig(port = validPort, ipFamily = ipFamily),
                                                openOutputStream = {
                                                    context.contentResolver.openOutputStream(targetUri, "w")
                                                        ?: throw IOException("Unable to open SAF output file")
                                                }
                                            ).collect { ev ->
                                                when (ev) {
                                                    is ReceiveEvent.Listening -> statusText = "Listening on :${ev.boundPort}…"
                                                    is ReceiveEvent.PeerConnected -> statusText = "Connected from ${ev.remoteAddress}:${ev.remotePort}"
                                                    is ReceiveEvent.Receiving -> {
                                                        statusText = "${HexCodec.formatBytesReadable(ev.bytesReceived)} • ${HexCodec.formatSpeedReadable(ev.bytesPerSec)}"
                                                        TransferForegroundService.startOrUpdate(context, "Receiving $outputFileName", statusText)
                                                    }
                                                    is ReceiveEvent.Completed -> {
                                                        listening = false
                                                        receivedSha = ev.sha256Hex
                                                        statusText = "Saved ${HexCodec.formatBytesReadable(ev.bytesReceived)} from ${ev.remoteAddress}"
                                                        runCatching { mdnsHandle?.close() }
                                                        mdnsHandle = null
                                                        TransferForegroundService.stop(context)
                                                        restoreCancelHandler()
                                                        container.repository.recordHistory(
                                                            TransferHistoryEntity(
                                                                direction = TransferDirection.RECEIVE_FILE.name,
                                                                title = outputFileName,
                                                                host = ev.remoteAddress,
                                                                port = validPort,
                                                                bytesTransferred = ev.bytesReceived,
                                                                durationMs = ev.durationMs,
                                                                sha256Hex = ev.sha256Hex,
                                                                succeeded = true
                                                            )
                                                        )
                                                    }
                                                    is ReceiveEvent.Failed -> {
                                                        listening = false
                                                        statusText = "Error: ${ev.message}"
                                                        runCatching { mdnsHandle?.close() }
                                                        mdnsHandle = null
                                                        TransferForegroundService.stop(context)
                                                        restoreCancelHandler()
                                                    }
                                                }
                                            }
                                        } finally {
                                            if (listening) {
                                                listening = false
                                                runCatching { mdnsHandle?.close() }
                                                mdnsHandle = null
                                                TransferForegroundService.stop(context)
                                            }
                                            restoreCancelHandler()
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(NetcatTestTags.LISTEN_START_STOP_BTN),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (listening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primaryContainer,
                                contentColor = if (listening) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        ) {
                            Text(stringResource(if (listening) R.string.listen_stop else R.string.listen_start))
                        }
                    }
                }
            } else {
                // Ephemeral TCP/UDP log server mode
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = { logUseUdp = false },
                        modifier = Modifier.weight(1f),
                        colors = if (!logUseUdp) ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) else ButtonDefaults.filledTonalButtonColors()
                    ) { Text(stringResource(R.string.listen_tcp_server)) }
                    FilledTonalButton(
                        onClick = { logUseUdp = true },
                        modifier = Modifier.weight(1f),
                        colors = if (logUseUdp) ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) else ButtonDefaults.filledTonalButtonColors()
                    ) { Text(stringResource(R.string.listen_udp_server)) }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(stringResource(R.string.listen_keep_open), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = keepOpen, onCheckedChange = { keepOpen = it })
                }

                Text(
                    text = "$ $serverCliMirror",
                    style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                    color = MaterialTheme.colorScheme.primary
                )

                OutlinedTextField(
                    value = autoReplyText,
                    onValueChange = { autoReplyText = it },
                    label = { Text(stringResource(R.string.listen_auto_reply_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                val serverActive = logSnap.state == SessionState.LISTENING
                Button(
                    enabled = portError == null,
                    onClick = {
                        if (serverActive) {
                            logServer.disconnect()
                        } else {
                            val p = portNum ?: return@Button
                            val replyBytes = autoReplyText.takeIf { it.isNotEmpty() }?.toByteArray(Charsets.UTF_8)
                            if (logUseUdp) {
                                logServer.startUdpServer(
                                    port = p,
                                    autoReplyBytes = replyBytes,
                                    ipFamily = ipFamily,
                                    keepOpen = keepOpen
                                )
                            } else {
                                logServer.startTcpServer(
                                    port = p,
                                    autoReplyBytes = replyBytes,
                                    ipFamily = ipFamily,
                                    keepOpen = keepOpen
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (serverActive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primaryContainer,
                        contentColor = if (serverActive) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Text(
                        if (serverActive) stringResource(R.string.listen_stop_server, logSnap.boundPort)
                        else stringResource(R.string.listen_start_server)
                    )
                }

                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${logSnap.statusDetail} • RX ${HexCodec.formatBytesReadable(logSnap.rxBytes)}",
                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelMedium),
                            color = MaterialTheme.colorScheme.primary
                        )
                        logSnap.entries.takeLast(80).forEach { e ->
                            Text(
                                text = "[${e.direction}] ${e.peer}: ${e.utf8Text.trimEnd()}",
                                style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall)
                            )
                        }
                    }
                }

                // Interactive manual reply to active TCP client or last UDP sender
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = interactiveReplyText,
                        onValueChange = { interactiveReplyText = it },
                        placeholder = { Text(stringResource(R.string.listen_reply_hint)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    TooltipIconButton(
                        tooltip = stringResource(R.string.action_send),
                        icon = Icons.AutoMirrored.Rounded.Send,
                        tint = MaterialTheme.colorScheme.primary,
                        enabled = serverActive && interactiveReplyText.isNotEmpty(),
                        onClick = {
                            val msg = interactiveReplyText
                            scope.launch {
                                logServer.sendText(msg, LineEnding.LF)
                                    .onSuccess { interactiveReplyText = "" }
                                    .onFailure { Toast.makeText(context, it.message, Toast.LENGTH_SHORT).show() }
                            }
                        }
                    )
                }
            }
        }
    }

    if (showQrDialog) {
        val qrBitmap = remember(ncCommand) { QrCodeBitmap.generate(ncCommand) }
        AlertDialog(
            onDismissRequest = { showQrDialog = false },
            title = { Text(stringResource(R.string.listen_qr_title)) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    qrBitmap?.let { bmp ->
                        Image(bitmap = bmp, contentDescription = stringResource(R.string.listen_qr_title), modifier = Modifier.size(220.dp))
                    }
                    Text(ncCommand, style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall))
                }
            },
            confirmButton = { TextButton(onClick = { showQrDialog = false }) { Text(stringResource(R.string.action_close)) } }
        )
    }
}
