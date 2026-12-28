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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mewx.nc.data.prefs.AppPreferencesStore
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.data.preset.PresetPackCodec
import org.mewx.nc.flavor.FlavorPresetCatalog
import org.mewx.nc.ui.NetcatAppShell
import org.mewx.nc.ui.hosts.HostsScreen
import org.mewx.nc.ui.hosts.ImportPresetDialog
import org.mewx.nc.ui.hosts.PendingPresetImport
import org.mewx.nc.ui.hosts.PresetPackCherryPickSheet
import org.mewx.nc.ui.listen.ListenScreen
import org.mewx.nc.ui.navigation.NetcatTab
import org.mewx.nc.ui.onboarding.OnboardingScreen
import org.mewx.nc.ui.settings.SettingsScreen
import org.mewx.nc.ui.share.IncomingShareSheet
import org.mewx.nc.ui.stream.StreamScreen
import org.mewx.nc.ui.stream.hasInternetCapability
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
    val sources by container.binarySourcesState.collectAsState()
    val flows by container.flowsState.collectAsState()
    val macros by container.macrosState.collectAsState()
    val savedPresetPacks by container.savedPresetPacksState.collectAsState()
    val sharedUri by incomingShareFlow.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val hasAutoUpdatablePresets = remember(savedPresetPacks) {
        savedPresetPacks.any { it.hasSourceUrl && it.autoUpdate }
    }

    // Silent app-level daily background refresh for URL-subscribed Preset Packs (ETag / 304).
    // Updates only saved preset blueprints and badges — NEVER touches existing Stream library items.
    LaunchedEffect(
        settings.onboardingCompleted,
        settings.autoCheckUpdatesDaily,
        settings.lastPresetAutoSyncMs,
        hasAutoUpdatablePresets,
        lifecycleOwner
    ) {
        if (!settings.onboardingCompleted) return@LaunchedEffect
        if (!AppPreferencesStore.shouldRunDailyPresetAutoSync(
                enabled = settings.autoCheckUpdatesDaily,
                lastSyncMs = settings.lastPresetAutoSyncMs,
                nowMs = System.currentTimeMillis(),
                hasAutoUpdatablePresets = hasAutoUpdatablePresets
            )
        ) {
            return@LaunchedEffect
        }
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!hasInternetCapability(context)) return@repeatOnLifecycle
            container.transferCoordinator.syncUrlPresetPacksBatch(
                packs = container.savedPresetPacksState.value,
                markUnreviewed = true
            ) { summary ->
                if (summary.checked > 0 && summary.failed < summary.checked) {
                    scope.launch {
                        container.repository.setLastPresetAutoSyncMs(System.currentTimeMillis())
                    }
                }
            }
        }
    }

    suspend fun showToast(message: String, duration: Int = Toast.LENGTH_SHORT) {
        withContext(Dispatchers.Main.immediate) {
            Toast.makeText(context, message, duration).show()
        }
    }

    var selectedTab by remember { mutableStateOf(NetcatTab.STREAM) }
    var showSettings by remember { mutableStateOf(false) }
    val streamListState = rememberLazyListState()
    var hostsSubTab by remember { mutableIntStateOf(0) }
    var showGlobalImportDialog by remember { mutableStateOf(false) }
    var pendingGlobalImport by remember { mutableStateOf<PendingPresetImport?>(null) }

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
                    PresetPackCodec.decode(raw).fold(
                        onSuccess = { decoded ->
                            pendingGlobalImport = PendingPresetImport(pack = decoded, rawJson = raw)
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
                        showGlobalImportDialog = true
                    },
                    onLoadStarterCommunityPack = FlavorPresetCatalog.builtInPresetPacks().firstOrNull()?.let { starter ->
                        {
                            scope.launch {
                                container.repository.importPresetPackJson(
                                    rawJson = starter.rawJson,
                                    sourceUrl = starter.sourceUrl
                                ).onSuccess {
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
                    },
                    onToggleAutoProbeTarget = { enabled ->
                        scope.launch { container.repository.setAutoProbeTargetOnResume(enabled) }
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
                                showGlobalImportDialog = true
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

        if (showGlobalImportDialog) {
            ImportPresetDialog(
                fetcher = container.remoteSourceFetcher,
                onPickFile = {
                    importPresetLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                onPresetLoaded = { loaded ->
                    showGlobalImportDialog = false
                    pendingGlobalImport = loaded
                },
                onDismiss = { showGlobalImportDialog = false }
            )
        }

        val activeGlobalImport = pendingGlobalImport
        if (activeGlobalImport != null) {
            PresetPackCherryPickSheet(
                pending = activeGlobalImport,
                existingEndpointIds = remember(endpoints) { endpoints.map { it.id }.toSet() },
                existingSourceIds = remember(sources) { sources.map { it.id }.toSet() },
                existingFlowIds = remember(flows) { flows.map { it.flow.id }.toSet() },
                existingMacroIds = remember(macros) { macros.map { it.id }.toSet() },
                existingEndpoints = endpoints,
                existingSources = sources,
                existingFlows = flows,
                existingMacros = macros,
                hasAnyEndpoints = endpoints.isNotEmpty(),
                onImportSelected = { epIdxs, srcIdxs, flowIdxs, macroIdxs ->
                    pendingGlobalImport = null
                    scope.launch {
                        val hadNoEndpoints = endpoints.isEmpty()
                        container.repository.importSelectedFromPresetPack(
                            fullPack = activeGlobalImport.pack,
                            fullRawJson = activeGlobalImport.rawJson,
                            selectedEndpointIndices = epIdxs,
                            selectedSourceIndices = srcIdxs,
                            selectedFlowIndices = flowIdxs,
                            selectedMacroIndices = macroIdxs,
                            sourceUrl = activeGlobalImport.sourceUrl,
                            applyEnabledModules = !settings.onboardingCompleted,
                            etag = activeGlobalImport.etag
                        ).fold(
                            onSuccess = { s ->
                                if (hadNoEndpoints) {
                                    epIdxs.minOrNull()?.let { firstIdx ->
                                        activeGlobalImport.pack.endpoints.getOrNull(firstIdx)?.id
                                            ?.takeIf { it.isNotBlank() }
                                            ?.let { container.repository.setSelectedEndpointId(it) }
                                    }
                                }
                                showToast(
                                    context.getString(
                                        R.string.toast_preset_imported,
                                        s.packName,
                                        s.endpointsCount,
                                        s.sourcesCount,
                                        s.flowsCount
                                    ),
                                    Toast.LENGTH_LONG
                                )
                            },
                            onFailure = { err ->
                                showToast(
                                    context.getString(R.string.toast_preset_invalid, err.message.orEmpty()),
                                    Toast.LENGTH_LONG
                                )
                            }
                        )
                    }
                },
                onImportAll = {
                    pendingGlobalImport = null
                    scope.launch {
                        val hadNoEndpoints = endpoints.isEmpty()
                        container.repository.importPresetPack(
                            pack = activeGlobalImport.pack,
                            rawJson = activeGlobalImport.rawJson,
                            sourceUrl = activeGlobalImport.sourceUrl,
                            applyEnabledModules = !settings.onboardingCompleted,
                            etag = activeGlobalImport.etag
                        ).fold(
                            onSuccess = { s ->
                                if (hadNoEndpoints) {
                                    activeGlobalImport.pack.endpoints.firstOrNull()?.id
                                        ?.takeIf { it.isNotBlank() }
                                        ?.let { container.repository.setSelectedEndpointId(it) }
                                }
                                showToast(
                                    context.getString(
                                        R.string.toast_preset_imported,
                                        s.packName,
                                        s.endpointsCount,
                                        s.sourcesCount,
                                        s.flowsCount
                                    ),
                                    Toast.LENGTH_LONG
                                )
                            },
                            onFailure = { err ->
                                showToast(
                                    context.getString(R.string.toast_preset_invalid, err.message.orEmpty()),
                                    Toast.LENGTH_LONG
                                )
                            }
                        )
                    }
                },
                onSavePresetOnly = if (activeGlobalImport.existingPackId == null) {
                    {
                        pendingGlobalImport = null
                        scope.launch {
                            container.repository.savePresetPackOnly(
                                fullPack = activeGlobalImport.pack,
                                fullRawJson = activeGlobalImport.rawJson,
                                sourceUrl = activeGlobalImport.sourceUrl,
                                existingPackId = activeGlobalImport.existingPackId,
                                etag = activeGlobalImport.etag
                            ).fold(
                                onSuccess = { saved ->
                                    showToast(context.getString(R.string.toast_preset_saved_only, saved.name))
                                },
                                onFailure = { err ->
                                    showToast(
                                        context.getString(R.string.toast_preset_invalid, err.message.orEmpty()),
                                        Toast.LENGTH_LONG
                                    )
                                }
                            )
                        }
                    }
                } else {
                    null
                },
                onDismiss = { pendingGlobalImport = null }
            )
        }

        val activeShareUri = sharedUri
        if (activeShareUri != null && settings.onboardingCompleted) {
            IncomingShareSheet(
                sharedUri = activeShareUri,
                endpoints = endpoints,
                onStreamNow = { ep, name, size ->
                    val started = container.transferCoordinator.sendSharedUri(
                        endpoint = ep,
                        uri = activeShareUri,
                        displayName = name,
                        sizeBytes = size,
                        overrideReadReplyMs = settings.defaultReadReplyMs
                    )
                    if (!started) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.toast_transfer_already_active),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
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
