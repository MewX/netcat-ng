package org.mewx.nc

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.flavor.FlavorPresetCatalog
import org.mewx.nc.ui.NetcatAppShell
import org.mewx.nc.ui.hosts.HostsScreen
import org.mewx.nc.ui.listen.ListenScreen
import org.mewx.nc.ui.navigation.NetcatTab
import org.mewx.nc.ui.onboarding.OnboardingScreen
import org.mewx.nc.ui.settings.SettingsScreen
import org.mewx.nc.ui.share.IncomingShareSheet
import org.mewx.nc.ui.stream.StreamScreen
import org.mewx.nc.ui.terminal.TerminalScreen
import org.mewx.nc.ui.theme.NetcatNgTheme

class MainActivity : ComponentActivity() {

    private val incomingShareUri = MutableStateFlow<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)
        val container = (application as NetcatApplication).container

        setContent {
            NetcatRootApp(
                container = container,
                incomingShareFlow = incomingShareUri,
                onClearIncomingShare = { incomingShareUri.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (uri != null) {
                incomingShareUri.value = uri
            }
        }
    }
}

@Composable
private fun NetcatRootApp(
    container: AppContainer,
    incomingShareFlow: MutableStateFlow<Uri?>,
    onClearIncomingShare: () -> Unit
) {
    val settings by container.settingsState.collectAsState()
    val endpoints by container.endpointsState.collectAsState()
    val sharedUri by incomingShareFlow.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var selectedTab by remember { mutableStateOf(NetcatTab.STREAM) }
    var showSettings by remember { mutableStateOf(false) }
    val streamListState = rememberLazyListState()
    var hostsSubTab by remember { mutableIntStateOf(0) }

    val visibleTabs = remember(settings.enabledModules) {
        NetcatTab.visibleTabs(settings.enabledModules)
    }
    val effectiveTab = if (selectedTab in visibleTabs) selectedTab else NetcatTab.STREAM

    BackHandler(enabled = showSettings) {
        showSettings = false
    }
    BackHandler(
        enabled = settings.onboardingCompleted && !showSettings && effectiveTab != NetcatTab.STREAM
    ) {
        selectedTab = NetcatTab.STREAM
    }

    val importPresetLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
                if (!raw.isNullOrBlank()) {
                    container.repository.importPresetPackJson(raw, applyEnabledModules = true).fold(
                        onSuccess = {
                            Toast.makeText(
                                context,
                                context.getString(
                                    R.string.toast_preset_imported,
                                    it.packName,
                                    it.endpointsCount,
                                    it.sourcesCount,
                                    it.flowsCount
                                ),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onFailure = {
                            Toast.makeText(
                                context,
                                context.getString(R.string.toast_preset_invalid, it.message.orEmpty()),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                }
            }
        }
    }

    NetcatNgTheme(
        darkModePreference = settings.darkMode,
        themeStyle = settings.themeStyle
    ) {
        when {
            !settings.onboardingCompleted -> {
                OnboardingScreen(
                    initialWorkspaceMode = settings.workspaceMode,
                    onImportPresetJsonClick = {
                        importPresetLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    onLoadStarterCommunityPack = FlavorPresetCatalog.builtInPresetPackJsonList().firstOrNull()?.let { packJson ->
                        {
                            scope.launch {
                                container.repository.importPresetPackJson(packJson).onSuccess {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.toast_loaded_pack, it.packName),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    },
                    onComplete = { mode, modules ->
                        scope.launch {
                            container.repository.completeOnboarding(
                                workspaceMode = mode,
                                modules = modules,
                                style = settings.themeStyle,
                                darkMode = settings.darkMode
                            )
                        }
                    }
                )
            }

            showSettings -> {
                SettingsScreen(
                    settings = settings,
                    onBack = { showSettings = false },
                    onSelectWorkspaceMode = { mode ->
                        scope.launch { container.repository.setWorkspaceMode(mode) }
                    },
                    onUpdateModules = { modules ->
                        scope.launch { container.repository.setEnabledModules(modules) }
                    },
                    onSelectThemeStyle = { style ->
                        scope.launch { container.repository.setThemeStyle(style) }
                    },
                    onSelectDarkMode = { mode ->
                        scope.launch { container.repository.setDarkMode(mode) }
                    },
                    onUpdateStreamDefaults = { bindWifi, halfClose, replyMs, waitPortSec ->
                        scope.launch {
                            container.repository.updateDefaultStreamOptions(bindWifi, halfClose, replyMs, waitPortSec)
                        }
                    },
                    onToggleAutoCheckUpdates = { enabled ->
                        scope.launch { container.repository.setAutoCheckUpdatesDaily(enabled) }
                    }
                )
            }

            else -> {
                NetcatAppShell(
                    enabledModules = settings.enabledModules,
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTab = it }
                ) { tab ->
                    when (tab) {
                        NetcatTab.STREAM -> StreamScreen(
                            container = container,
                            settings = settings,
                            listState = streamListState,
                            onOpenSettings = { showSettings = true },
                            onImportPresetPack = {
                                importPresetLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            }
                        )
                        NetcatTab.LISTEN -> ListenScreen(
                            container = container,
                            onOpenSettings = { showSettings = true }
                        )
                        NetcatTab.TERMINAL -> TerminalScreen(
                            container = container,
                            settings = settings,
                            onOpenSettings = { showSettings = true }
                        )
                        NetcatTab.HOSTS -> HostsScreen(
                            container = container,
                            subTab = hostsSubTab,
                            onSelectSubTab = { hostsSubTab = it },
                            onOpenSettings = { showSettings = true },
                            onJumpToStream = { selectedTab = NetcatTab.STREAM }
                        )
                    }
                }
            }
        }

        val activeShareUri = sharedUri
        if (activeShareUri != null && settings.onboardingCompleted) {
            IncomingShareSheet(
                sharedUri = activeShareUri,
                endpoints = endpoints,
                onStreamNow = { ep, name, size ->
                    container.transferCoordinator.sendSharedUri(ep, activeShareUri, name, size)
                    selectedTab = NetcatTab.STREAM
                    onClearIncomingShare()
                },
                onSaveToSources = {
                    scope.launch {
                        val added = container.repository.addSafFileSource(activeShareUri)
                        Toast.makeText(context, context.getString(R.string.toast_saved_to_sources, added.name), Toast.LENGTH_SHORT).show()
                        onClearIncomingShare()
                    }
                },
                onDismiss = onClearIncomingShare
            )
        }
    }
}
