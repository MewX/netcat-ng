package org.mewx.nc.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.mewx.nc.DEFAULT_TCP_PORT
import org.mewx.nc.R
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.ui.theme.LocalNetcatExtendedColors
import org.mewx.nc.ui.theme.MonoTelemetryStyle

/**
 * Live reachability state of the active TCP target endpoint.
 */
sealed interface TargetProbeStatus {
    data object Standby : TargetProbeStatus
    data object Checking : TargetProbeStatus
    data class Connected(val rttMs: Long) : TargetProbeStatus
    data class NotAnswering(val reason: String? = null) : TargetProbeStatus
}

/**
 * Extracts a short high-contrast badge label for an endpoint's left squircle icon:
 * - IPv4 (`192.168.86.131`) -> last octet `"131"`
 * - Hostname (`lab-box.local`) -> up to 3 uppercase characters `"LAB"`
 * - Fallback -> last 3 digits of port
 */
fun extractEndpointBadgeText(host: String, port: Int): String {
    val trimmed = host.trim()
    val parts = trimmed.split(".")
    if (parts.size == 4 && parts.all { p -> p.isNotEmpty() && p.all(Char::isDigit) && (p.toIntOrNull() in 0..255) }) {
        return parts[3]
    }
    val alnum = trimmed.substringBefore('.').filter { it.isLetterOrDigit() }
    if (alnum.isNotEmpty()) {
        return alnum.take(3).uppercase()
    }
    return port.toString().takeLast(3)
}

/**
 * Formats `"Name (192.168.86.131:9021)"` cleanly without duplicating host:port when the saved
 * label already equals the raw address.
 */
fun formatEndpointTitle(name: String, host: String, port: Int): String {
    val cleanName = name.trim()
    val cleanHost = host.trim()
    val hostPort = "$cleanHost:$port"
    return when {
        cleanName.isEmpty() || cleanName.equals(hostPort, ignoreCase = true) || cleanName.equals(cleanHost, ignoreCase = true) ->
            hostPort
        else -> "$cleanName ($hostPort)"
    }
}

/**
 * Squircle IP-octet badge (`131`) with a subtle overlaid status dot:
 * - Keeps a calm Cobalt-tinted container for standby/checking states (never harsh red blocks).
 * - Uses emerald-teal when connected and a muted warm amber/coral dot when not answering.
 */
@Composable
fun EndpointOctetBadge(
    host: String,
    port: Int,
    probeStatus: TargetProbeStatus?,
    ringColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    modifier: Modifier = Modifier
) {
    val extended = LocalNetcatExtendedColors.current
    val badgeBg = when (probeStatus) {
        is TargetProbeStatus.Connected -> extended.onlineContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val badgeFg = when (probeStatus) {
        is TargetProbeStatus.Connected -> extended.online
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    val dotColor = when (probeStatus) {
        is TargetProbeStatus.Connected -> extended.online
        is TargetProbeStatus.NotAnswering -> extended.offlineDot
        TargetProbeStatus.Checking -> extended.brandGlow
        TargetProbeStatus.Standby, null -> null
    }
    val badgeText = remember(host, port) { extractEndpointBadgeText(host, port) }

    Box(modifier = modifier.size(46.dp)) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .align(Alignment.Center)
                .clip(RoundedCornerShape(14.dp))
                .background(badgeBg),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = badgeText,
                style = MonoTelemetryStyle.merge(MaterialTheme.typography.titleSmall),
                fontWeight = FontWeight.Bold,
                color = badgeFg,
                maxLines = 1
            )
        }
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .align(Alignment.BottomEnd)
                    .offset(x = 1.dp, y = 1.dp)
                    .clip(CircleShape)
                    .background(dotColor)
                    .border(2.dp, ringColor, CircleShape)
            )
        }
    }
}

/**
 * Unified dialog for adding, editing, or clearing/removing an endpoint's name, IP, or port.
 */
@Composable
fun EndpointEditorDialog(
    existing: EndpointEntity? = null,
    initialHostPrefix: String = "192.168.1.",
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onSave: (name: String, host: String, port: Int) -> Unit
) {
    val isEditing = existing != null
    var name by remember(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var host by remember(existing?.id, initialHostPrefix) {
        mutableStateOf(existing?.host ?: initialHostPrefix)
    }
    var portText by remember(existing?.id) {
        mutableStateOf((existing?.port ?: DEFAULT_TCP_PORT).toString())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (isEditing) R.string.target_dialog_edit_title
                    else R.string.stream_dialog_add_endpoint
                )
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.stream_endpoint_label_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text(stringResource(R.string.label_host_ip)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                    label = { Text(stringResource(R.string.label_port_range)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                if (isEditing && onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.target_action_remove))
                    }
                }
            }
        },
        confirmButton = {
            val port = portText.toIntOrNull()
            Button(
                enabled = host.isNotBlank() && port != null && port in 1..65535,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                onClick = {
                    val cleanHost = host.trim()
                    val cleanPort = port!!
                    // If editing an auto-named "oldIp:oldPort" endpoint, refresh label to new host:port
                    val oldAutoName = existing?.let { "${it.host}:${it.port}" }
                    val trimmedName = name.trim()
                    val finalName = when {
                        trimmedName.isBlank() -> "$cleanHost:$cleanPort"
                        oldAutoName != null && trimmedName == oldAutoName -> "$cleanHost:$cleanPort"
                        else -> trimmedName
                    }
                    onSave(finalName, cleanHost, cleanPort)
                }
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
