package org.mewx.nc.ui.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.mewx.nc.R
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.data.prefs.EnabledModules
import org.mewx.nc.network.LocalNetworkPermissionGuard
import org.mewx.nc.ui.theme.LocalNetcatExtendedColors

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnboardingScreen(
    initialModules: EnabledModules,
    initialThemeStyle: AppThemeStyle,
    initialDarkMode: DarkModePreference,
    onPreviewThemeChanged: (AppThemeStyle, DarkModePreference) -> Unit,
    onImportPresetJsonClick: () -> Unit,
    onComplete: (EnabledModules, AppThemeStyle, DarkModePreference) -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()

    var listenEnabled by remember { mutableStateOf(initialModules.listenEnabled) }
    var terminalEnabled by remember { mutableStateOf(initialModules.terminalEnabled) }
    var themeStyle by remember { mutableStateOf(initialThemeStyle) }
    var darkMode by remember { mutableStateOf(initialDarkMode) }

    val context = LocalContext.current
    var localNetGranted by remember {
        mutableStateOf(LocalNetworkPermissionGuard.isGranted(context))
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        localNetGranted = LocalNetworkPermissionGuard.isGranted(context)
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            // Header & Step Indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.app_short_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(3) { idx ->
                        val active = pagerState.currentPage == idx
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(if (active) 24.dp else 8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                )
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f)
            ) { page ->
                when (page) {
                    0 -> StepWorkspacePresets(
                        listenEnabled = listenEnabled,
                        terminalEnabled = terminalEnabled,
                        onListenToggle = { listenEnabled = it },
                        onTerminalToggle = { terminalEnabled = it },
                        onImportPresetJsonClick = onImportPresetJsonClick
                    )
                    1 -> StepNetworkPermissions(
                        localNetGranted = localNetGranted,
                        requiresLocalNet = LocalNetworkPermissionGuard.requiresRuntimePermission(),
                        onRequestPermissions = {
                            val reqs = buildList {
                                if (LocalNetworkPermissionGuard.requiresRuntimePermission()) {
                                    add(LocalNetworkPermissionGuard.PERMISSION_ACCESS_LOCAL_NETWORK)
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                            if (reqs.isNotEmpty()) permLauncher.launch(reqs.toTypedArray())
                        }
                    )
                    else -> StepThemePreview(
                        themeStyle = themeStyle,
                        darkMode = darkMode,
                        onSelectTheme = { style, mode ->
                            themeStyle = style
                            darkMode = mode
                            onPreviewThemeChanged(style, mode)
                        }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (pagerState.currentPage > 0) {
                    TextButton(onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) } }) {
                        Text(stringResource(R.string.action_back))
                    }
                } else {
                    TextButton(
                        onClick = {
                            onComplete(
                                EnabledModules(listenEnabled, terminalEnabled),
                                themeStyle,
                                darkMode
                            )
                        }
                    ) {
                        Text(stringResource(R.string.action_skip))
                    }
                }

                if (pagerState.currentPage < 2) {
                    Button(
                        onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Text(stringResource(R.string.action_next))
                    }
                } else {
                    Button(
                        onClick = {
                            onComplete(
                                EnabledModules(listenEnabled, terminalEnabled),
                                themeStyle,
                                darkMode
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Text(stringResource(R.string.onboarding_start))
                    }
                }
            }
        }
    }
}

@Composable
private fun StepWorkspacePresets(
    listenEnabled: Boolean,
    terminalEnabled: Boolean,
    onListenToggle: (Boolean) -> Unit,
    onTerminalToggle: (Boolean) -> Unit,
    onImportPresetJsonClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.onboarding_workspace_title),
            style = MaterialTheme.typography.headlineMedium
        )
        Text(
            text = stringResource(R.string.onboarding_workspace_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(4.dp))

        ModulePresetCard(
            icon = Icons.Rounded.RocketLaunch,
            title = stringResource(R.string.module_stream_title),
            subtitle = stringResource(R.string.module_stream_subtitle),
            checked = true,
            locked = true,
            onCheckedChange = {}
        )
        ModulePresetCard(
            icon = Icons.Rounded.Hearing,
            title = stringResource(R.string.module_listen_title),
            subtitle = stringResource(R.string.module_listen_subtitle),
            checked = listenEnabled,
            locked = false,
            onCheckedChange = onListenToggle
        )
        ModulePresetCard(
            icon = Icons.Rounded.Terminal,
            title = stringResource(R.string.module_terminal_title),
            subtitle = stringResource(R.string.module_terminal_subtitle),
            checked = terminalEnabled,
            locked = false,
            onCheckedChange = onTerminalToggle
        )

        Spacer(Modifier.height(4.dp))

        OutlinedButton(
            onClick = onImportPresetJsonClick,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.onboarding_import_preset))
        }
    }
}

@Composable
private fun ModulePresetCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    locked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val containerColor = if (checked) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val border = if (checked) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Card(
        onClick = { if (!locked) onCheckedChange(!checked) },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = border,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Checkbox(
                checked = checked,
                enabled = !locked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}

@Composable
private fun StepNetworkPermissions(
    localNetGranted: Boolean,
    requiresLocalNet: Boolean,
    onRequestPermissions: () -> Unit
) {
    val extended = LocalNetcatExtendedColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = stringResource(R.string.onboarding_network_title),
            style = MaterialTheme.typography.headlineMedium
        )
        Text(
            text = stringResource(R.string.onboarding_network_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.onboarding_wifi_card_title), style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = if (requiresLocalNet) {
                        stringResource(R.string.onboarding_wifi_android17_desc)
                    } else {
                        stringResource(R.string.onboarding_wifi_legacy_desc)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (localNetGranted && !requiresLocalNet) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = extended.online, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.onboarding_sockets_ready), style = MaterialTheme.typography.labelLarge, color = extended.online)
                    }
                }
                FilledTonalButton(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(
                            if (requiresLocalNet && !localNetGranted) R.string.onboarding_grant_local_and_notif
                            else R.string.onboarding_grant_notif
                        )
                    )
                }
            }
        }

        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(stringResource(R.string.onboarding_oss_title), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.onboarding_oss_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun StepThemePreview(
    themeStyle: AppThemeStyle,
    darkMode: DarkModePreference,
    onSelectTheme: (AppThemeStyle, DarkModePreference) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.onboarding_theme_title), style = MaterialTheme.typography.headlineMedium)
        }
        Text(
            text = stringResource(R.string.onboarding_theme_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        ThemeOptionRow(
            title = stringResource(R.string.theme_midnight_title),
            subtitle = stringResource(R.string.theme_midnight_desc),
            swatchA = Color(0xFF003791),
            swatchB = Color(0xFF090A0F),
            selected = themeStyle == AppThemeStyle.MIDNIGHT_BLACK,
            onClick = { onSelectTheme(AppThemeStyle.MIDNIGHT_BLACK, darkMode) }
        )
        ThemeOptionRow(
            title = stringResource(R.string.theme_oled_title),
            subtitle = stringResource(R.string.theme_oled_desc),
            swatchA = Color(0xFF003791),
            swatchB = Color(0xFF000000),
            selected = themeStyle == AppThemeStyle.PURE_OLED,
            onClick = { onSelectTheme(AppThemeStyle.PURE_OLED, DarkModePreference.DARK) }
        )
        ThemeOptionRow(
            title = stringResource(R.string.theme_cobalt_title),
            subtitle = stringResource(R.string.theme_cobalt_desc),
            swatchA = Color(0xFF00439C),
            swatchB = Color(0xFF050D21),
            selected = themeStyle == AppThemeStyle.DEEP_COBALT,
            onClick = { onSelectTheme(AppThemeStyle.DEEP_COBALT, DarkModePreference.DARK) }
        )
        ThemeOptionRow(
            title = stringResource(R.string.theme_dynamic_title),
            subtitle = stringResource(R.string.theme_dynamic_desc),
            swatchA = MaterialTheme.colorScheme.primary,
            swatchB = MaterialTheme.colorScheme.tertiary,
            selected = themeStyle == AppThemeStyle.DYNAMIC_SYSTEM,
            onClick = { onSelectTheme(AppThemeStyle.DYNAMIC_SYSTEM, DarkModePreference.SYSTEM) }
        )

        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.brightness_mode), style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DarkModePreference.entries.forEach { mode ->
                val active = darkMode == mode
                val labelRes = when (mode) {
                    DarkModePreference.SYSTEM -> R.string.brightness_system
                    DarkModePreference.DARK -> R.string.brightness_dark
                    DarkModePreference.LIGHT -> R.string.brightness_light
                }
                FilledTonalButton(
                    onClick = { onSelectTheme(themeStyle, mode) },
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
                    Text(stringResource(labelRes), fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun ThemeOptionRow(
    title: String,
    subtitle: String,
    swatchA: Color,
    swatchB: Color,
    selected: Boolean,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer
        ),
        border = BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(swatchA))
                Box(Modifier.size(22.dp).clip(CircleShape).background(swatchB))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
