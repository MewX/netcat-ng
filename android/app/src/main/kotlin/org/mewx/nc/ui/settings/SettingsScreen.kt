package org.mewx.nc.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.mewx.nc.BuildConfig
import org.mewx.nc.R
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.data.prefs.EnabledModules
import org.mewx.nc.data.prefs.WorkspaceMode
import org.mewx.nc.ui.NetcatTestTags
import org.mewx.nc.ui.components.NetcatBrandTopBar
import org.mewx.nc.ui.components.NetcatConnectedButtonGroup
import org.mewx.nc.ui.components.TooltipIconButton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettingsState,
    onBack: () -> Unit,
    onSelectWorkspaceMode: (WorkspaceMode) -> Unit,
    onUpdateModules: (EnabledModules) -> Unit,
    onSelectThemeStyle: (AppThemeStyle) -> Unit,
    onSelectDarkMode: (DarkModePreference) -> Unit,
    onUpdateStreamDefaults: (bindWifi: Boolean, halfClose: Boolean, replyMs: Int, waitPortSec: Int) -> Unit,
    onToggleAutoCheckUpdates: (Boolean) -> Unit = {},
    onToggleAutoProbeTarget: (Boolean) -> Unit = {},
    showRateOnPlayStore: Boolean = false,
    onRateOnPlayStore: () -> Unit = {}
) {
    val context = LocalContext.current
    var showLicensesDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            NetcatBrandTopBar(
                title = { Text(stringResource(R.string.action_settings)) },
                navigationIcon = {
                    TooltipIconButton(
                        tooltip = stringResource(R.string.action_back),
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        onClick = onBack
                    )
                }
            )
        }
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val horizontalPad = ((maxWidth - 760.dp) / 2).coerceAtLeast(16.dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPad, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            SectionCard(title = stringResource(R.string.settings_section_mode)) {
                listOf(
                    WorkspaceMode.SIMPLE to (R.string.mode_simple_title to R.string.mode_simple_desc),
                    WorkspaceMode.PRO to (R.string.mode_pro_title to R.string.mode_pro_desc)
                ).forEach { (mode, resPair) ->
                    val selected = settings.workspaceMode == mode
                    OutlinedButton(
                        onClick = { onSelectWorkspaceMode(mode) },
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
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(stringResource(resPair.first), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(resPair.second), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            SectionCard(title = stringResource(R.string.settings_section_modules)) {
                SwitchRow(
                    title = stringResource(R.string.module_listen_title),
                    subtitle = stringResource(R.string.module_listen_subtitle),
                    checked = settings.enabledModules.listenEnabled,
                    onCheckedChange = {
                        onUpdateModules(settings.enabledModules.copy(listenEnabled = it))
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SwitchRow(
                    title = stringResource(R.string.module_terminal_title),
                    subtitle = stringResource(R.string.module_terminal_subtitle),
                    checked = settings.enabledModules.terminalEnabled,
                    onCheckedChange = {
                        onUpdateModules(settings.enabledModules.copy(terminalEnabled = it))
                    }
                )
            }

            SectionCard(title = stringResource(R.string.settings_section_theme)) {
                val brightnessModes = DarkModePreference.entries
                NetcatConnectedButtonGroup(
                    labels = brightnessModes.map { mode ->
                        stringResource(
                            when (mode) {
                                DarkModePreference.SYSTEM -> R.string.brightness_system
                                DarkModePreference.DARK -> R.string.brightness_dark
                                DarkModePreference.LIGHT -> R.string.brightness_light
                            }
                        )
                    },
                    selectedIndex = brightnessModes.indexOf(settings.darkMode).coerceAtLeast(0),
                    onSelect = { idx -> onSelectDarkMode(brightnessModes[idx]) }
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SwitchRow(
                        title = stringResource(R.string.theme_dynamic_title),
                        subtitle = stringResource(R.string.theme_dynamic_desc),
                        checked = settings.themeStyle == AppThemeStyle.DYNAMIC_SYSTEM,
                        onCheckedChange = { enabled ->
                            onSelectThemeStyle(
                                if (enabled) AppThemeStyle.DYNAMIC_SYSTEM else AppThemeStyle.DEEP_COBALT
                            )
                        }
                    )
                }
            }

            SectionCard(title = stringResource(R.string.settings_section_stream_defaults)) {
                SwitchRow(
                    title = stringResource(R.string.settings_wifi_bind_title),
                    subtitle = stringResource(R.string.settings_wifi_bind_subtitle),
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
                    title = stringResource(R.string.settings_half_close_title),
                    subtitle = stringResource(R.string.settings_half_close_subtitle),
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
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.settings_reply_wait_title),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = stringResource(R.string.settings_reply_wait_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val replyOptions = listOf(0, 1_500, 5_000)
                    val selectedReplyIdx = when {
                        settings.defaultReadReplyMs <= 0 -> 0
                        settings.defaultReadReplyMs <= 2_500 -> 1
                        else -> 2
                    }
                    NetcatConnectedButtonGroup(
                        labels = listOf(
                            stringResource(R.string.settings_reply_wait_none),
                            "1.5s",
                            stringResource(R.string.nc_opt_timeout_sec, 5)
                        ),
                        selectedIndex = selectedReplyIdx,
                        onSelect = { idx ->
                            onUpdateStreamDefaults(
                                settings.defaultBindToWifiLan,
                                settings.defaultHalfCloseOnEof,
                                replyOptions[idx],
                                settings.defaultWaitForPortSec
                            )
                        }
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SwitchRow(
                    title = stringResource(R.string.settings_auto_probe_title),
                    subtitle = stringResource(R.string.settings_auto_probe_subtitle),
                    checked = settings.autoProbeTargetOnResume,
                    onCheckedChange = onToggleAutoProbeTarget
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SwitchRow(
                    title = stringResource(R.string.settings_auto_update_title),
                    subtitle = stringResource(R.string.settings_auto_update_subtitle),
                    checked = settings.autoCheckUpdatesDaily,
                    onCheckedChange = onToggleAutoCheckUpdates
                )
            }

            SectionCard(title = stringResource(R.string.settings_section_about)) {
                val edition = stringResource(
                    if (BuildConfig.IS_FOSS_FLAVOR) R.string.settings_edition_foss
                    else R.string.settings_edition_play
                )
                Text(
                    text = "${stringResource(R.string.app_short_name)} v${BuildConfig.VERSION_NAME} • $edition",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = stringResource(R.string.settings_about_desc),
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
                        Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("GitHub", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://nc.mewx.org")))
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("nc.mewx.org", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://nc.mewx.org/privacy")))
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.PrivacyTip, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.settings_privacy_policy),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/MewX/netcat-ng/issues"))
                                )
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.settings_report_bug),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (showRateOnPlayStore) {
                    OutlinedButton(
                        onClick = onRateOnPlayStore,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(NetcatTestTags.SETTINGS_RATE_PLAY_BTN)
                    ) {
                        Icon(Icons.Rounded.StarOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.settings_rate_google_play),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                TextButton(onClick = { showLicensesDialog = true }) {
                    Text(stringResource(R.string.settings_open_source_licenses))
                }
            }
            }
        }
    }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            title = { Text(stringResource(R.string.settings_licenses_title)) },
            text = {
                Text(text = stringResource(R.string.settings_licenses_body))
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false }) { Text(stringResource(R.string.action_close)) }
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
