package org.mewx.nc

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.ui.NetcatAppShell
import org.mewx.nc.ui.navigation.NetcatTab
import org.mewx.nc.ui.onboarding.OnboardingScreen
import org.mewx.nc.ui.settings.SettingsScreen
import org.mewx.nc.ui.theme.NetcatNgTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as NetcatApplication).container

        setContent {
            NetcatRootApp(container = container)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NetcatRootApp(container: AppContainer) {
    val settings by container.repository.settings.collectAsState(initial = AppSettingsState())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var previewStyle by remember(settings.themeStyle) { mutableStateOf<AppThemeStyle?>(null) }
    var previewDarkMode by remember(settings.darkMode) { mutableStateOf<DarkModePreference?>(null) }
    var selectedTab by remember { mutableStateOf(NetcatTab.STREAM) }
    var showSettings by remember { mutableStateOf(false) }

    val importPresetLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
                if (!raw.isNullOrBlank()) {
                    container.repository.importPresetPackJson(raw, applyEnabledModules = true)
                }
            }
        }
    }

    NetcatNgTheme(
        darkModePreference = previewDarkMode ?: settings.darkMode,
        themeStyle = previewStyle ?: settings.themeStyle
    ) {
        when {
            !settings.onboardingCompleted -> {
                OnboardingScreen(
                    initialModules = settings.enabledModules,
                    initialThemeStyle = previewStyle ?: settings.themeStyle,
                    initialDarkMode = previewDarkMode ?: settings.darkMode,
                    onPreviewThemeChanged = { style, mode ->
                        previewStyle = style
                        previewDarkMode = mode
                    },
                    onImportPresetJsonClick = {
                        importPresetLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    onComplete = { modules, style, mode ->
                        scope.launch {
                            container.repository.completeOnboarding(modules, style, mode)
                            previewStyle = null
                            previewDarkMode = null
                        }
                    }
                )
            }

            showSettings -> {
                SettingsScreen(
                    settings = settings,
                    onBack = { showSettings = false },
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
                    }
                )
            }

            else -> {
                NetcatAppShell(
                    enabledModules = settings.enabledModules,
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTab = it }
                ) { tab ->
                    Scaffold(
                        topBar = {
                            TopAppBar(
                                title = { Text("Netcat NG • ${tab.label}") },
                                actions = {
                                    IconButton(onClick = { showSettings = true }) {
                                        Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                                    }
                                }
                            )
                        }
                    ) { inner ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(inner),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${tab.label} Workspace",
                                style = MaterialTheme.typography.titleLarge
                            )
                        }
                    }
                }
            }
        }
    }
}
