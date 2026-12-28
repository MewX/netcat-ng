package org.mewx.nc.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.mewx.nc.R
import org.mewx.nc.engine.IpAddressFamily
import org.mewx.nc.engine.NetcatCommandParser
import org.mewx.nc.engine.ParsedNetcatCommand
import org.mewx.nc.engine.ProxyProtocol
import org.mewx.nc.ui.theme.MonoTelemetryStyle

@Composable
fun IpFamilySelectorRow(
    selected: IpAddressFamily,
    onSelect: (IpAddressFamily) -> Unit,
    modifier: Modifier = Modifier
) {
    val families = IpAddressFamily.entries
    val labels = listOf(
        stringResource(R.string.nc_opt_ip_auto),
        "IPv4 (-4)",
        "IPv6 (-6)"
    )
    NetcatConnectedButtonGroup(
        labels = labels,
        selectedIndex = families.indexOf(selected).coerceAtLeast(0),
        onSelect = { idx -> onSelect(families[idx]) },
        modifier = modifier
    )
}

@Composable
fun ProxyConfigFields(
    protocol: ProxyProtocol,
    onSelectProtocol: (ProxyProtocol) -> Unit,
    endpointText: String,
    onEndpointChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val protocols = listOf(ProxyProtocol.SOCKS5, ProxyProtocol.SOCKS4, ProxyProtocol.HTTP_CONNECT)
    val labels = listOf("SOCKS5", "SOCKS4", "HTTP")
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.nc_opt_proxy_label),
            style = MaterialTheme.typography.labelLarge
        )
        NetcatConnectedButtonGroup(
            labels = labels,
            selectedIndex = protocols.indexOf(protocol).coerceAtLeast(0),
            onSelect = { idx -> onSelectProtocol(protocols[idx]) }
        )
        OutlinedTextField(
            value = endpointText,
            onValueChange = onEndpointChange,
            placeholder = { Text(stringResource(R.string.nc_opt_proxy_host_hint)) },
            singleLine = true,
            textStyle = MonoTelemetryStyle.merge(MaterialTheme.typography.bodyMedium),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasteNcCommandDialog(
    initialCommand: String = "",
    onDismiss: () -> Unit,
    onApply: (ParsedNetcatCommand, String) -> Unit
) {
    var cmdText by remember(initialCommand) { mutableStateOf(initialCommand) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.nc_paste_cmd_title),
                style = MaterialTheme.typography.titleLarge
            )
            OutlinedTextField(
                value = cmdText,
                onValueChange = {
                    cmdText = it
                    errorMessage = null
                },
                placeholder = { Text(stringResource(R.string.nc_paste_cmd_hint)) },
                isError = errorMessage != null,
                supportingText = errorMessage?.let { msg -> { Text(msg) } },
                textStyle = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    enabled = cmdText.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    onClick = {
                        val result = runCatching { NetcatCommandParser.parse(cmdText) }
                        result.fold(
                            onSuccess = { parsed -> onApply(parsed, cmdText.trim()) },
                            onFailure = { err -> errorMessage = err.message ?: "Invalid command" }
                        )
                    }
                ) {
                    Text(stringResource(R.string.nc_paste_cmd_apply))
                }
            }
        }
    }
}
