package org.mewx.nc.ui.hosts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import android.widget.Toast
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.mewx.nc.R
import org.mewx.nc.network.DiscoveredLanHost
import org.mewx.nc.network.LanConnectionStatus
import org.mewx.nc.network.LanDiscoveryEngine
import org.mewx.nc.DEFAULT_TCP_PORT
import org.mewx.nc.ui.NetcatTestTags
import org.mewx.nc.ui.components.NetcatConnectedButtonGroup
import org.mewx.nc.ui.theme.LocalNetcatExtendedColors
import org.mewx.nc.ui.theme.MonoTelemetryStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LanDiscoveryBottomSheet(
    lanStatus: LanConnectionStatus,
    discoveryEngine: LanDiscoveryEngine,
    defaultPort: Int = DEFAULT_TCP_PORT,
    onSelectHost: (DiscoveredLanHost) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val extended = LocalNetcatExtendedColors.current

    var useMdns by remember { mutableStateOf(false) }
    var portText by remember { mutableStateOf(defaultPort.toString()) }
    var scanning by remember { mutableStateOf(false) }
    var progressFraction by remember { mutableStateOf(0f) }
    var scannedCount by remember { mutableStateOf(0) }
    var totalCount by remember { mutableStateOf(0) }
    var results by remember { mutableStateOf<List<DiscoveredLanHost>>(emptyList()) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    DisposableEffect(Unit) {
        onDispose { activeJob?.cancel() }
    }

    ModalBottomSheet(onDismissRequest = {
        activeJob?.cancel()
        onDismiss()
    }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Radar, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(stringResource(R.string.discovery_title), style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = lanStatus.subnetCidr?.let { stringResource(R.string.discovery_subnet_hint, it) }
                            ?: stringResource(R.string.discovery_connect_wifi_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            NetcatConnectedButtonGroup(
                labels = listOf(
                    stringResource(R.string.discovery_mode_port),
                    stringResource(R.string.discovery_mode_mdns)
                ),
                selectedIndex = if (!useMdns) 0 else 1,
                onSelect = { idx ->
                    activeJob?.cancel()
                    scanning = false
                    useMdns = (idx == 1)
                }
            )

            if (!useMdns) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                        label = { Text(stringResource(R.string.discovery_target_port)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = !scanning && lanStatus.localIpv4 != null && (portText.toIntOrNull() in 1..65535),
                        modifier = Modifier.testTag(NetcatTestTags.LAN_SCAN_BTN),
                        onClick = {
                            val ip = lanStatus.localIpv4 ?: return@Button
                            val port = portText.toIntOrNull() ?: return@Button
                            activeJob?.cancel()
                            results = emptyList()
                            scanning = true
                            activeJob = scope.launch {
                                try {
                                    discoveryEngine.scanSinglePortOnPrivateSlash24(ip, port).collect { p ->
                                        scannedCount = p.scannedCount
                                        totalCount = p.totalCount
                                        progressFraction = if (p.totalCount > 0) p.scannedCount.toFloat() / p.totalCount else 0f
                                        results = p.foundHosts
                                        if (p.isFinished) scanning = false
                                    }
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    Toast.makeText(
                                        context,
                                        t.message ?: t.javaClass.simpleName,
                                        Toast.LENGTH_LONG
                                    ).show()
                                } finally {
                                    scanning = false
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Text(stringResource(R.string.action_scan))
                    }
                }
            } else {
                Button(
                    onClick = {
                        if (scanning) {
                            activeJob?.cancel()
                            scanning = false
                        } else {
                            results = emptyList()
                            scanning = true
                            activeJob = scope.launch {
                                try {
                                    discoveryEngine.discoverMdnsServices(context).collect { list ->
                                        results = list
                                    }
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    Toast.makeText(
                                        context,
                                        t.message ?: t.javaClass.simpleName,
                                        Toast.LENGTH_LONG
                                    ).show()
                                } finally {
                                    scanning = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Text(stringResource(if (scanning) R.string.discovery_stop_mdns else R.string.discovery_start_mdns))
                }
            }

            if (scanning) {
                if (!useMdns && totalCount > 0) {
                    LinearWavyProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = stringResource(R.string.discovery_probed_progress, scannedCount, totalCount),
                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            if (results.isEmpty() && !scanning) {
                Text(
                    text = stringResource(R.string.discovery_empty_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                ) {
                    items(results, key = { "${it.ip}:${it.port}:${it.serviceType}" }) { host ->
                        Card(
                            onClick = {
                                activeJob?.cancel()
                                onSelectHost(host)
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(host.displayName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = buildString {
                                            append("${host.ip}:${host.port}")
                                            host.serviceType?.let { append(" • $it") }
                                        },
                                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    host.rttMs?.let { rtt ->
                                        Text(
                                            text = "${rtt} ms",
                                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelMedium),
                                            color = extended.online
                                        )
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.action_save), tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
