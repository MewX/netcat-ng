package org.mewx.nc.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class AppThemeStyle {
    MIDNIGHT_BLACK, // Legacy alias -> normalized to DEEP_COBALT
    PURE_OLED,      // Legacy alias -> normalized to DEEP_COBALT
    DEEP_COBALT,    // Default: Cobalt Light (Day) + Deep Cobalt Night (#040C20 & #00439C)
    DYNAMIC_SYSTEM  // Optional Android 12+ Material You wallpaper colors (Light & Dark)
}

enum class DarkModePreference {
    SYSTEM,
    DARK,
    LIGHT
}

/**
 * High-level user experience mode:
 * - [SIMPLE]: Clean 2-tab Quick File & ELF Sender (ideal for single-purpose LAN ELF streaming).
 * - [PRO]: Full 4-tab Netcat Toolkit with `$ nc` CLI command mirror, Listen (`nc -l`), Terminal, and Flows.
 */
enum class WorkspaceMode {
    SIMPLE,
    PRO
}

data class EnabledModules(
    val listenEnabled: Boolean = true,
    val terminalEnabled: Boolean = true
)

data class AppSettingsState(
    val onboardingCompleted: Boolean = false,
    val workspaceMode: WorkspaceMode = WorkspaceMode.SIMPLE,
    val themeStyle: AppThemeStyle = AppThemeStyle.DEEP_COBALT,
    val darkMode: DarkModePreference = DarkModePreference.SYSTEM,
    val enabledModules: EnabledModules = EnabledModules(),
    val selectedEndpointId: String? = null,
    val defaultBindToWifiLan: Boolean = true,
    val defaultHalfCloseOnEof: Boolean = true,
    val defaultReadReplyMs: Int = 0,
    val defaultWaitForPortSec: Int = 0,
    val autoProbeTargetOnResume: Boolean = false,
    val autoCheckUpdatesDaily: Boolean = true,
    val lastAutoUpdateCheckMs: Long = 0L,
    val lastPresetAutoSyncMs: Long = 0L,
    val firstInstallSeenMs: Long = 0L,
    val successfulFlowRunsCount: Int = 0,
    val successfulFileSendsCount: Int = 0,
    val reviewPromptLastShownMs: Long = 0L,
    val reviewPromptCount: Int = 0
)

// Trap: Without a ReplaceFileCorruptionHandler, a power-loss-corrupted preferences_pb file throws
// CorruptionException on every read and permanently bricks app startup until user clears app data.
private val prefsCorruptionHandler = ReplaceFileCorruptionHandler<Preferences> { emptyPreferences() }

private val Context.netcatPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "netcat_ng_prefs",
    corruptionHandler = prefsCorruptionHandler
)

/**
 * Primary constructor accepts an injected [DataStore] so tests can run against an isolated
 * temporary preferences file (avoiding DataStore's single-active-instance-per-file trap and
 * cross-test preference leakage).
 */
class AppPreferencesStore(
    private val dataStore: DataStore<Preferences>
) {
    constructor(context: Context) : this(context.applicationContext.netcatPrefsDataStore)

    val settings: Flow<AppSettingsState> = dataStore.data.map { prefs ->
        val onboardingCompleted = prefs[KEY_ONBOARDING_COMPLETED] ?: false
        val listen = prefs[KEY_MODULE_LISTEN] ?: true
        val terminal = prefs[KEY_MODULE_TERMINAL] ?: true
        val savedMode = prefs[KEY_WORKSPACE_MODE]?.let {
            runCatching { WorkspaceMode.valueOf(it) }.getOrNull()
        }
        val inferredMode = savedMode ?: if (onboardingCompleted && (listen || terminal)) WorkspaceMode.PRO else WorkspaceMode.SIMPLE
        AppSettingsState(
            onboardingCompleted = onboardingCompleted,
            workspaceMode = inferredMode,
            themeStyle = when (prefs[KEY_THEME_STYLE]) {
                AppThemeStyle.DYNAMIC_SYSTEM.name -> AppThemeStyle.DYNAMIC_SYSTEM
                else -> AppThemeStyle.DEEP_COBALT
            },
            darkMode = prefs[KEY_DARK_MODE]?.let {
                runCatching { DarkModePreference.valueOf(it) }.getOrNull()
            } ?: DarkModePreference.SYSTEM,
            enabledModules = EnabledModules(
                listenEnabled = listen,
                terminalEnabled = terminal
            ),
            selectedEndpointId = prefs[KEY_SELECTED_ENDPOINT_ID],
            defaultBindToWifiLan = prefs[KEY_DEFAULT_WIFI_BIND] ?: true,
            defaultHalfCloseOnEof = prefs[KEY_DEFAULT_HALF_CLOSE] ?: true,
            defaultReadReplyMs = prefs[KEY_DEFAULT_READ_REPLY_MS] ?: 0,
            defaultWaitForPortSec = prefs[KEY_DEFAULT_WAIT_PORT_SEC] ?: 0,
            autoProbeTargetOnResume = prefs[KEY_AUTO_PROBE_ON_RESUME] ?: false,
            autoCheckUpdatesDaily = prefs[KEY_AUTO_CHECK_UPDATES_DAILY] ?: true,
            lastAutoUpdateCheckMs = prefs[KEY_LAST_AUTO_UPDATE_CHECK_MS] ?: 0L,
            lastPresetAutoSyncMs = prefs[KEY_LAST_PRESET_AUTO_SYNC_MS] ?: 0L,
            firstInstallSeenMs = (prefs[KEY_FIRST_INSTALL_SEEN_MS] ?: 0L).coerceAtLeast(0L),
            successfulFlowRunsCount = (prefs[KEY_SUCCESSFUL_FLOW_RUNS_COUNT] ?: 0).coerceAtLeast(0),
            successfulFileSendsCount = (prefs[KEY_SUCCESSFUL_FILE_SENDS_COUNT] ?: 0).coerceAtLeast(0),
            reviewPromptLastShownMs = (prefs[KEY_REVIEW_PROMPT_LAST_SHOWN_MS] ?: 0L).coerceAtLeast(0L),
            reviewPromptCount = (prefs[KEY_REVIEW_PROMPT_COUNT] ?: 0).coerceAtLeast(0)
        )
    }

    suspend fun completeOnboarding(
        workspaceMode: WorkspaceMode,
        enabledModules: EnabledModules,
        themeStyle: AppThemeStyle,
        darkMode: DarkModePreference
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_ONBOARDING_COMPLETED] = true
            prefs[KEY_WORKSPACE_MODE] = workspaceMode.name
            prefs[KEY_MODULE_LISTEN] = enabledModules.listenEnabled
            prefs[KEY_MODULE_TERMINAL] = enabledModules.terminalEnabled
            prefs[KEY_THEME_STYLE] = themeStyle.name
            prefs[KEY_DARK_MODE] = darkMode.name
        }
    }

    suspend fun setWorkspaceMode(mode: WorkspaceMode) {
        dataStore.edit { prefs ->
            prefs[KEY_WORKSPACE_MODE] = mode.name
            when (mode) {
                WorkspaceMode.SIMPLE -> {
                    prefs[KEY_MODULE_LISTEN] = false
                    prefs[KEY_MODULE_TERMINAL] = false
                }
                WorkspaceMode.PRO -> {
                    prefs[KEY_MODULE_LISTEN] = true
                    prefs[KEY_MODULE_TERMINAL] = true
                }
            }
        }
    }

    suspend fun setEnabledModules(enabledModules: EnabledModules) {
        dataStore.edit { prefs ->
            prefs[KEY_MODULE_LISTEN] = enabledModules.listenEnabled
            prefs[KEY_MODULE_TERMINAL] = enabledModules.terminalEnabled
        }
    }

    suspend fun setThemeStyle(style: AppThemeStyle) {
        dataStore.edit { it[KEY_THEME_STYLE] = style.name }
    }

    suspend fun setDarkMode(mode: DarkModePreference) {
        dataStore.edit { it[KEY_DARK_MODE] = mode.name }
    }

    suspend fun setSelectedEndpointId(endpointId: String?) {
        dataStore.edit { prefs ->
            if (endpointId == null) prefs.remove(KEY_SELECTED_ENDPOINT_ID)
            else prefs[KEY_SELECTED_ENDPOINT_ID] = endpointId
        }
    }

    suspend fun updateDefaultStreamOptions(
        bindToWifiLan: Boolean,
        halfCloseOnEof: Boolean,
        readReplyMs: Int,
        waitForPortSec: Int
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_DEFAULT_WIFI_BIND] = bindToWifiLan
            prefs[KEY_DEFAULT_HALF_CLOSE] = halfCloseOnEof
            prefs[KEY_DEFAULT_READ_REPLY_MS] = readReplyMs.coerceIn(0, 30_000)
            prefs[KEY_DEFAULT_WAIT_PORT_SEC] = waitForPortSec.coerceIn(0, 300)
        }
    }

    suspend fun setAutoProbeTargetOnResume(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_PROBE_ON_RESUME] = enabled }
    }

    suspend fun setAutoCheckUpdatesDaily(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_CHECK_UPDATES_DAILY] = enabled }
    }

    suspend fun setLastAutoUpdateCheckMs(timestampMs: Long) {
        dataStore.edit { it[KEY_LAST_AUTO_UPDATE_CHECK_MS] = timestampMs }
    }

    suspend fun setLastPresetAutoSyncMs(timestampMs: Long) {
        dataStore.edit { it[KEY_LAST_PRESET_AUTO_SYNC_MS] = timestampMs }
    }

    suspend fun ensureFirstInstallSeenMs(nowMs: Long) {
        if (nowMs <= 0L) return
        dataStore.edit { prefs ->
            val existing = prefs[KEY_FIRST_INSTALL_SEEN_MS] ?: 0L
            if (existing <= 0L) {
                prefs[KEY_FIRST_INSTALL_SEEN_MS] = nowMs
            }
        }
    }

    suspend fun incrementSuccessfulFlowRuns() {
        dataStore.edit { prefs ->
            val current = (prefs[KEY_SUCCESSFUL_FLOW_RUNS_COUNT] ?: 0).coerceAtLeast(0)
            prefs[KEY_SUCCESSFUL_FLOW_RUNS_COUNT] = if (current == Int.MAX_VALUE) Int.MAX_VALUE else current + 1
        }
    }

    suspend fun incrementSuccessfulFileSends() {
        dataStore.edit { prefs ->
            val current = (prefs[KEY_SUCCESSFUL_FILE_SENDS_COUNT] ?: 0).coerceAtLeast(0)
            prefs[KEY_SUCCESSFUL_FILE_SENDS_COUNT] = if (current == Int.MAX_VALUE) Int.MAX_VALUE else current + 1
        }
    }

    suspend fun recordReviewPromptAttempt(nowMs: Long) {
        dataStore.edit { prefs ->
            val current = (prefs[KEY_REVIEW_PROMPT_COUNT] ?: 0).coerceAtLeast(0)
            prefs[KEY_REVIEW_PROMPT_COUNT] = if (current == Int.MAX_VALUE) Int.MAX_VALUE else current + 1
            prefs[KEY_REVIEW_PROMPT_LAST_SHOWN_MS] = nowMs.coerceAtLeast(0L)
        }
    }

    companion object {
        const val DAILY_UPDATE_CHECK_INTERVAL_MS: Long = 24L * 60L * 60L * 1000L
        const val REVIEW_MIN_FLOW_RUNS: Int = 2
        const val REVIEW_MIN_FILE_SENDS: Int = 5
        const val REVIEW_MIN_INSTALL_AGE_MS: Long = 48L * 60L * 60L * 1000L
        const val REVIEW_COOLDOWN_MS: Long = 90L * 24L * 60L * 60L * 1000L
        const val REVIEW_MAX_LIFETIME_PROMPTS: Int = 2

        fun createCorruptionHandler(): ReplaceFileCorruptionHandler<Preferences> = prefsCorruptionHandler

        fun shouldRunDailyAutoUpdateCheck(
            enabled: Boolean,
            lastCheckMs: Long,
            nowMs: Long,
            hasDownloadedGithubSources: Boolean
        ): Boolean {
            if (!enabled || !hasDownloadedGithubSources) return false
            // Trap: Guard against backward NTP clock correction (nowMs < lastCheckMs) so daily
            // update checks are never locked out until the wall clock catches up.
            if (lastCheckMs <= 0L || nowMs < lastCheckMs) return true
            return (nowMs - lastCheckMs) >= DAILY_UPDATE_CHECK_INTERVAL_MS
        }

        fun shouldRunDailyPresetAutoSync(
            enabled: Boolean,
            lastSyncMs: Long,
            nowMs: Long,
            hasAutoUpdatablePresets: Boolean
        ): Boolean {
            if (!enabled || !hasAutoUpdatablePresets) return false
            if (lastSyncMs <= 0L || nowMs < lastSyncMs) return true
            return (nowMs - lastSyncMs) >= DAILY_UPDATE_CHECK_INTERVAL_MS
        }

        /**
         * Strict, fail-closed eligibility gate for Google Play In-App Review prompts.
         * Never triggers for FOSS builds, sideloaded APKs, offline LANs, new installs (< 48h),
         * below usage threshold (< 2 successful Flows AND < 5 successful single-file sends),
         * within the 90-day cooldown window, past the lifetime cap (2), or on backward clock skew.
         */
        fun shouldTriggerPlayReviewPrompt(
            isPlayFlavor: Boolean,
            installedFromPlayStore: Boolean,
            hasInternet: Boolean,
            successfulFlowRuns: Int,
            successfulFileSends: Int,
            firstInstallSeenMs: Long,
            lastPromptMs: Long,
            promptCount: Int,
            nowMs: Long
        ): Boolean {
            if (!isPlayFlavor || !installedFromPlayStore || !hasInternet) return false
            if (promptCount < 0 || promptCount >= REVIEW_MAX_LIFETIME_PROMPTS) return false
            val meetsUsage = successfulFlowRuns >= REVIEW_MIN_FLOW_RUNS ||
                successfulFileSends >= REVIEW_MIN_FILE_SENDS
            if (!meetsUsage) return false
            if (firstInstallSeenMs <= 0L || nowMs < firstInstallSeenMs) return false
            if ((nowMs - firstInstallSeenMs) < REVIEW_MIN_INSTALL_AGE_MS) return false
            if (lastPromptMs > 0L) {
                if (nowMs < lastPromptMs) return false
                if ((nowMs - lastPromptMs) < REVIEW_COOLDOWN_MS) return false
            }
            return true
        }

        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        private val KEY_WORKSPACE_MODE = stringPreferencesKey("workspace_mode")
        private val KEY_THEME_STYLE = stringPreferencesKey("theme_style")
        private val KEY_DARK_MODE = stringPreferencesKey("dark_mode")
        private val KEY_MODULE_LISTEN = booleanPreferencesKey("module_listen_enabled")
        private val KEY_MODULE_TERMINAL = booleanPreferencesKey("module_terminal_enabled")
        private val KEY_SELECTED_ENDPOINT_ID = stringPreferencesKey("selected_endpoint_id")
        private val KEY_DEFAULT_WIFI_BIND = booleanPreferencesKey("default_wifi_bind")
        private val KEY_DEFAULT_HALF_CLOSE = booleanPreferencesKey("default_half_close")
        private val KEY_DEFAULT_READ_REPLY_MS = intPreferencesKey("default_read_reply_ms")
        private val KEY_DEFAULT_WAIT_PORT_SEC = intPreferencesKey("default_wait_port_sec")
        private val KEY_AUTO_PROBE_ON_RESUME = booleanPreferencesKey("auto_probe_on_resume")
        private val KEY_AUTO_CHECK_UPDATES_DAILY = booleanPreferencesKey("auto_check_updates_daily")
        private val KEY_LAST_AUTO_UPDATE_CHECK_MS = longPreferencesKey("last_auto_update_check_ms")
        private val KEY_LAST_PRESET_AUTO_SYNC_MS = longPreferencesKey("last_preset_auto_sync_ms")
        private val KEY_FIRST_INSTALL_SEEN_MS = longPreferencesKey("first_install_seen_ms")
        private val KEY_SUCCESSFUL_FLOW_RUNS_COUNT = intPreferencesKey("successful_flow_runs_count")
        private val KEY_SUCCESSFUL_FILE_SENDS_COUNT = intPreferencesKey("successful_file_sends_count")
        private val KEY_REVIEW_PROMPT_LAST_SHOWN_MS = longPreferencesKey("review_prompt_last_shown_ms")
        private val KEY_REVIEW_PROMPT_COUNT = intPreferencesKey("review_prompt_count")
    }
}
