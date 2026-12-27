package org.mewx.nc.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.mewx.nc.BuildConfig
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.data.prefs.EnabledModules

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettingsState,
    onBack: () -> Unit,
    onUpdateModules: (EnabledModules) -> Unit,
    onSelectThemeStyle: (AppThemeStyle) -> Unit,
    onSelectDarkMode: (DarkModePreference) -> Unit,
    onUpdateStreamDefaults: (bindWifi: Boolean, halfClose: Boolean, replyMs: Int, waitPortSec: Int) -> Unit
) {
    val context = LocalContext.current
    var showLicensesDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SectionCard(title = "Workspace Modules") {
                SwitchRow(
                    title = "LAN Listener (nc -l)",
                    subtitle = "Receive raw TCP files or run TCP/UDP log listener",
                    checked = settings.enabledModules.listenEnabled,
                    onCheckedChange = {
                        onUpdateModules(settings.enabledModules.copy(listenEnabled = it))
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SwitchRow(
                    title = "Socket Terminal",
                    subtitle = "Interactive TCP/UDP console with UTF-8 / HEX & Macro Chips",
                    checked = settings.enabledModules.terminalEnabled,
                    onCheckedChange = {
                        onUpdateModules(settings.enabledModules.copy(terminalEnabled = it))
                    }
                )
            }

            SectionCard(title = "Cobalt & Midnight Theme") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    DarkModePreference.entries.forEach { mode ->
                        val active = settings.darkMode == mode
                        FilledTonalButton(
                            onClick = { onSelectDarkMode(mode) },
                            modifier = Modifier.weight(1f),
                            colors = if (active) {
                                ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            } else {
                                ButtonDefaults.filledTonalButtonColors()
                            }
                        ) {
                            Text(mode.name.lowercase().replaceFirstChar { it.uppercase() })
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        AppThemeStyle.MIDNIGHT_BLACK to "Midnight Black (#090A0F + #003791)",
                        AppThemeStyle.PURE_OLED to "Pure OLED (#000000 + #003791)",
                        AppThemeStyle.DEEP_COBALT to "Deep Cobalt (#050D21 + #00439C)",
                        AppThemeStyle.DYNAMIC_SYSTEM to "System Dynamic Color (Material You)"
                    ).forEach { (style, label) ->
                        val selected = settings.themeStyle == style
                        OutlinedButton(
                            onClick = { onSelectThemeStyle(style) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = if (selected) {
                                ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            } else {
                                ButtonDefaults.outlinedButtonColors()
                            }
                        ) {
                            Text(label)
                        }
                    }
                }
            }

            SectionCard(title = "Default Raw TCP Stream Options") {
                SwitchRow(
                    title = "Force Wi-Fi / Ethernet LAN Binding",
                    subtitle = "Route private RFC1918 traffic over Wi-Fi even if cellular data is active",
                    checked = settings.defaultBindToWifiLan,
                    onCheckedChange = {
                        onUpdateStreamDefaults(
                            it,
                            settings.defaultHalfCloseOnEof,
                            settings.defaultReadReplyMs,
                            settings.defaultWaitForPortSec
                        )
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SwitchRow(
                    title = "TCP Half-Close on EOF (shutdownOutput)",
                    subtitle = "Signal EOF immediately after final byte while keeping peer reply open",
                    checked = settings.defaultHalfCloseOnEof,
                    onCheckedChange = {
                        onUpdateStreamDefaults(
                            settings.defaultBindToWifiLan,
                            it,
                            settings.defaultReadReplyMs,
                            settings.defaultWaitForPortSec
                        )
                    }
                )
            }

            SectionCard(title = "About & Open Source") {
                val edition = if (BuildConfig.IS_FOSS_FLAVOR) "FOSS Edition (GitHub)" else "Play Edition"
                Text(
                    text = "Netcat NG v${BuildConfig.VERSION_NAME} • $edition",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "100% local, serverless, Apache-2.0 open-source network utility. Use only on devices and networks you own or have explicit authorization to access.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/MewX/netcat-ng")))
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Code, contentDescription = null)
                        Text(" GitHub")
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://nc.mewx.org")))
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Language, contentDescription = null)
                        Text(" nc.mewx.org")
                    }
                }
                TextButton(onClick = { showLicensesDialog = true }) {
                    Text("Open Source Licenses (Apache-2.0)")
                }
            }
        }
    }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            title = { Text("Open Source Licenses") },
            text = {
                Text(
                    text = "Netcat NG is licensed under the Apache License, Version 2.0.\n\n" +
                        "Core dependencies:\n" +
                        "• AndroidX Jetpack Compose & Material 3 Expressive (Apache-2.0)\n" +
                        "• Kotlin Coroutines & Serialization (Apache-2.0)\n" +
                        "• AndroidX Room & DataStore (Apache-2.0)\n" +
                        "• ZXing Core (Apache-2.0)"
                )
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
