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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.mewx.nc.R
import org.mewx.nc.data.prefs.EnabledModules
import org.mewx.nc.data.prefs.WorkspaceMode
import org.mewx.nc.flavor.FlavorPresetCatalog
import org.mewx.nc.network.LocalNetworkPermissionGuard
import org.mewx.nc.ui.components.NetcatBrandLogo
import org.mewx.nc.ui.components.PresetPackHelpButton
import org.mewx.nc.ui.theme.LocalNetcatExtendedColors

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnboardingScreen(
    initialWorkspaceMode: WorkspaceMode,
    onImportPresetJsonClick: () -> Unit,
    onLoadStarterCommunityPack: (() -> Unit)? = null,
    onComplete: (WorkspaceMode, EnabledModules) -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { 2 })
    val scope = rememberCoroutineScope()

    var selectedMode by remember { mutableStateOf(initialWorkspaceMode) }

    val context = LocalContext.current
    var localNetGranted by remember {
        mutableStateOf(LocalNetworkPermissionGuard.isGranted(context))
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        localNetGranted = LocalNetworkPermissionGuard.isGranted(context)
    }

    fun modulesForMode(mode: WorkspaceMode): EnabledModules = when (mode) {
        WorkspaceMode.SIMPLE -> EnabledModules(listenEnabled = false, terminalEnabled = false)
        WorkspaceMode.PRO -> EnabledModules(listenEnabled = true, terminalEnabled = true)
    }

    val extended = LocalNetcatExtendedColors.current

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(extended.topBarStart, extended.topBarEnd)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        NetcatBrandLogo(
                            size = 36.dp,
                            modifier = Modifier.testTag("onboarding_brand_logo")
                        )
                        Text(
                            text = stringResource(R.string.app_short_name),
                            style = MaterialTheme.typography.titleLarge,
                            color = extended.onTopBar
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(2) { idx ->
                            val active = pagerState.currentPage == idx
                            Box(
                                modifier = Modifier
                                    .height(8.dp)
                                    .width(if (active) 24.dp else 8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (active) extended.onTopBar
                                        else extended.onTopBar.copy(alpha = 0.35f)
                                    )
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(extended.topBarAccentLine)
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f)
                ) { page ->
                    when (page) {
                        0 -> StepWorkspaceMode(
                            selectedMode = selectedMode,
                            onSelectMode = { selectedMode = it },
                            onImportPresetJsonClick = onImportPresetJsonClick,
                            onLoadStarterCommunityPack = onLoadStarterCommunityPack
                        )
                        else -> StepNetworkPermissions(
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
                                onComplete(selectedMode, modulesForMode(selectedMode))
                            }
                        ) {
                            Text(stringResource(R.string.action_skip))
                        }
                    }

                    if (pagerState.currentPage < 1) {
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
                                onComplete(selectedMode, modulesForMode(selectedMode))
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
}

@Composable
private fun StepWorkspaceMode(
    selectedMode: WorkspaceMode,
    onSelectMode: (WorkspaceMode) -> Unit,
    onImportPresetJsonClick: () -> Unit,
    onLoadStarterCommunityPack: (() -> Unit)?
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

        ModeChoiceCard(
            icon = Icons.Rounded.Bolt,
            title = stringResource(R.string.mode_simple_title),
            subtitle = stringResource(R.string.mode_simple_desc),
            selected = selectedMode == WorkspaceMode.SIMPLE,
            onClick = { onSelectMode(WorkspaceMode.SIMPLE) }
        )

        ModeChoiceCard(
            icon = Icons.Rounded.Terminal,
            title = stringResource(R.string.mode_pro_title),
            subtitle = stringResource(R.string.mode_pro_desc),
            selected = selectedMode == WorkspaceMode.PRO,
            onClick = { onSelectMode(WorkspaceMode.PRO) }
        )

        Spacer(Modifier.height(4.dp))

        if (FlavorPresetCatalog.isCommunityEdition && onLoadStarterCommunityPack != null) {
            FilledTonalButton(
                onClick = onLoadStarterCommunityPack,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.onboarding_load_community_pack))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            OutlinedButton(
                onClick = onImportPresetJsonClick,
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.onboarding_import_preset))
            }
            PresetPackHelpButton()
        }
    }
}

@Composable
private fun ModeChoiceCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val border = if (selected) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Card(
        onClick = onClick,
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
                    .size(48.dp)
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
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            RadioButton(selected = selected, onClick = onClick)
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
                if (localNetGranted) {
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
