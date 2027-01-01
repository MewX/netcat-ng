package org.mewx.nc.data.prefs

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Isolated temp-file DataStore tests for [AppPreferencesStore] covering untouched fresh defaults,
 * legacy mode/theme normalization, invalid enum recovery, on-disk file corruption recovery,
 * negative clamping, and NTP backward clock-skew handling.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppPreferencesStoreRegressionTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun openIsolatedStore(file: File): Pair<AppPreferencesStore, CoroutineScope> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val ds = PreferenceDataStoreFactory.create(
            corruptionHandler = AppPreferencesStore.createCorruptionHandler(),
            scope = scope,
            produceFile = { file }
        )
        return AppPreferencesStore(ds) to scope
    }

    @Test
    fun freshUntouchedDataStoreReturnsSafeDefaultsAndClampsNegativeOptions() = runBlocking {
        val file = File(tmp.newFolder("fresh"), "prefs.preferences_pb")
        val (store, scope) = openIsolatedStore(file)
        try {
            val s = store.settings.first()
            assertFalse(s.onboardingCompleted)
            assertEquals(WorkspaceMode.SIMPLE, s.workspaceMode)
            assertEquals(AppThemeStyle.DEEP_COBALT, s.themeStyle)
            assertEquals(DarkModePreference.SYSTEM, s.darkMode)
            assertTrue(s.defaultBindToWifiLan)
            assertTrue(s.defaultHalfCloseOnEof)
            assertEquals(0, s.defaultReadReplyMs)
            assertEquals(0, s.defaultWaitForPortSec)
            assertFalse(s.autoProbeTargetOnResume)
            assertTrue(s.autoCheckUpdatesDaily)
            assertNull(s.selectedEndpointId)

            // Negative lower bounds must clamp to 0
            store.updateDefaultStreamOptions(
                bindToWifiLan = true,
                halfCloseOnEof = true,
                readReplyMs = -500,
                waitForPortSec = -10
            )
            val clamped = store.settings.first()
            assertEquals(0, clamped.defaultReadReplyMs)
            assertEquals(0, clamped.defaultWaitForPortSec)

            // Switching back to PRO re-enables both Listen and Terminal
            store.setWorkspaceMode(WorkspaceMode.SIMPLE)
            assertFalse(store.settings.first().enabledModules.listenEnabled)
            store.setWorkspaceMode(WorkspaceMode.PRO)
            assertTrue(store.settings.first().enabledModules.listenEnabled)
            assertTrue(store.settings.first().enabledModules.terminalEnabled)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun legacyWorkspaceModeAndThemeStringsAndCorruptEnumsNormalizeSafely() = runBlocking {
        val file = File(tmp.newFolder("legacy"), "prefs.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val ds = PreferenceDataStoreFactory.create(
            corruptionHandler = AppPreferencesStore.createCorruptionHandler(),
            scope = scope,
            produceFile = { file }
        )
        try {
            // Legacy install: onboardingCompleted=true, listen=true, NO workspace_mode key, legacy PURE_OLED, corrupt dark_mode
            ds.edit { prefs ->
                prefs[booleanPreferencesKey("onboarding_completed")] = true
                prefs[booleanPreferencesKey("module_listen_enabled")] = true
                prefs[booleanPreferencesKey("module_terminal_enabled")] = false
                prefs[stringPreferencesKey("theme_style")] = AppThemeStyle.PURE_OLED.name
                prefs[stringPreferencesKey("dark_mode")] = "INVALID_MODE_VALUE"
            }
            val store = AppPreferencesStore(ds)
            val s = store.settings.first()
            assertEquals(WorkspaceMode.PRO, s.workspaceMode)
            assertEquals(AppThemeStyle.DEEP_COBALT, s.themeStyle)
            assertEquals(DarkModePreference.SYSTEM, s.darkMode)

            // Legacy SIMPLE install (both modules off) + corrupt workspace_mode key
            ds.edit { prefs ->
                prefs[stringPreferencesKey("workspace_mode")] = "CORRUPT_ENUM"
                prefs[booleanPreferencesKey("module_listen_enabled")] = false
                prefs[booleanPreferencesKey("module_terminal_enabled")] = false
            }
            assertEquals(WorkspaceMode.SIMPLE, store.settings.first().workspaceMode)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun corruptedDataStoreFileOnDiskRecoversCleanlyInsteadOfCrashing() = runBlocking {
        val file = File(tmp.newFolder("corrupt"), "prefs.preferences_pb")
        file.writeBytes(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x00, 0x13, 0x37, 0x42))

        val (store, scope) = openIsolatedStore(file)
        try {
            val recovered = store.settings.first()
            assertFalse(recovered.onboardingCompleted)
            assertEquals(AppThemeStyle.DEEP_COBALT, recovered.themeStyle)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun dailyAutoCheckAndPresetAutoSyncRecoverFromBackwardClockSkew() {
        val futureSavedTs = 10_000_000_000L
        val earlierNowTs = 5_000_000_000L
        assertTrue(
            "Backward NTP clock jump must not permanently lock out daily update checks",
            AppPreferencesStore.shouldRunDailyAutoUpdateCheck(
                enabled = true,
                lastCheckMs = futureSavedTs,
                nowMs = earlierNowTs,
                hasDownloadedGithubSources = true
            )
        )
        assertTrue(
            "Backward NTP clock jump must not permanently lock out daily preset auto-sync",
            AppPreferencesStore.shouldRunDailyPresetAutoSync(
                enabled = true,
                lastSyncMs = futureSavedTs,
                nowMs = earlierNowTs,
                hasAutoUpdatablePresets = true
            )
        )
    }

    @Test
    fun reviewTrackingPersistsIdempotentInstallTimeCountersAndAttemptTimestamp() = runBlocking {
        val file = File(tmp.newFolder("review-prefs"), "prefs.preferences_pb")
        val (store, scope) = openIsolatedStore(file)
        try {
            val initial = store.settings.first()
            assertEquals(0L, initial.firstInstallSeenMs)
            assertEquals(0, initial.successfulFlowRunsCount)
            assertEquals(0, initial.successfulFileSendsCount)
            assertEquals(0L, initial.reviewPromptLastShownMs)
            assertEquals(0, initial.reviewPromptCount)

            // Invalid <= 0 timestamps are ignored
            store.ensureFirstInstallSeenMs(0L)
            store.ensureFirstInstallSeenMs(-100L)
            assertEquals(0L, store.settings.first().firstInstallSeenMs)

            // First valid timestamp wins; subsequent calls never overwrite it
            val t0 = 1_700_000_000_000L
            store.ensureFirstInstallSeenMs(t0)
            store.ensureFirstInstallSeenMs(t0 + 999_999L)
            assertEquals(t0, store.settings.first().firstInstallSeenMs)

            store.incrementSuccessfulFlowRuns()
            store.incrementSuccessfulFlowRuns()
            store.incrementSuccessfulFileSends()
            val afterCounts = store.settings.first()
            assertEquals(2, afterCounts.successfulFlowRunsCount)
            assertEquals(1, afterCounts.successfulFileSendsCount)

            val tPrompt = t0 + AppPreferencesStore.REVIEW_MIN_INSTALL_AGE_MS + 1_000L
            store.recordReviewPromptAttempt(tPrompt)
            val afterPrompt = store.settings.first()
            assertEquals(1, afterPrompt.reviewPromptCount)
            assertEquals(tPrompt, afterPrompt.reviewPromptLastShownMs)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun playReviewPolicyEnforcesEveryStrictEligibilityBoundaryFailClosed() {
        val tInstall = 1_700_000_000_000L
        val tEligible = tInstall + AppPreferencesStore.REVIEW_MIN_INSTALL_AGE_MS

        // 1. Positive baselines: Flow threshold (>= 2) OR single-file threshold (>= 5)
        assertTrue(
            AppPreferencesStore.shouldTriggerPlayReviewPrompt(
                isPlayFlavor = true,
                installedFromPlayStore = true,
                hasInternet = true,
                successfulFlowRuns = 2,
                successfulFileSends = 0,
                firstInstallSeenMs = tInstall,
                lastPromptMs = 0L,
                promptCount = 0,
                nowMs = tEligible
            )
        )
        assertTrue(
            AppPreferencesStore.shouldTriggerPlayReviewPrompt(
                isPlayFlavor = true,
                installedFromPlayStore = true,
                hasInternet = true,
                successfulFlowRuns = 0,
                successfulFileSends = 5,
                firstInstallSeenMs = tInstall,
                lastPromptMs = 0L,
                promptCount = 0,
                nowMs = tEligible
            )
        )

        // 2. Non-Play flavor (FOSS) must NEVER trigger
        assertFalse(
            AppPreferencesStore.shouldTriggerPlayReviewPrompt(
                isPlayFlavor = false,
                installedFromPlayStore = true,
                hasInternet = true,
                successfulFlowRuns = 10,
                successfulFileSends = 20,
                firstInstallSeenMs = tInstall,
                lastPromptMs = 0L,
                promptCount = 0,
                nowMs = tEligible
            )
        )

        // 3. Sideloaded APK (not installed from com.android.vending) must NEVER trigger
        assertFalse(
            AppPreferencesStore.shouldTriggerPlayReviewPrompt(
                isPlayFlavor = true,
                installedFromPlayStore = false,
                hasInternet = true,
                successfulFlowRuns = 10,
                successfulFileSends = 20,
                firstInstallSeenMs = tInstall,
                lastPromptMs = 0L,
                promptCount = 0,
                nowMs = tEligible
            )
        )

        // 4. Offline LAN must NEVER trigger
        assertFalse(
            AppPreferencesStore.shouldTriggerPlayReviewPrompt(
                isPlayFlavor = true,
                installedFromPlayStore = true,
                hasInternet = false,
                successfulFlowRuns = 10,
                successfulFileSends = 20,
                firstInstallSeenMs = tInstall,
                lastPromptMs = 0L,
                promptCount = 0,
                nowMs = tEligible
            )
        )

        // 5. Just below BOTH usage thresholds (1 flow & 4 files) must NEVER trigger
        assertFalse(
            AppPreferencesStore.shouldTriggerPlayReviewPrompt(
                isPlayFlavor = true,
                installedFromPlayStore = true,
                hasInternet = true,
                successfulFlowRuns = 1,
                successfulFileSends = 4,
                firstInstallSeenMs = tInstall,
                lastPromptMs = 0L,
                promptCount = 0,
                nowMs = tEligible
            )
        )

        // 6. Uninitialized install time, 1ms short of 48h, or backward install clock must NEVER trigger
        assertFalse(
            AppPreferencesStore.shouldTriggerPlayReviewPrompt(
                isPlayFlavor = true,
                installedFromPlayStore = true,
                hasInternet = true,
                successfulFlowRuns = 5,
                successfulFileSends = 10,
                firstInstallSeenMs = 0L,
                lastPromptMs = 0L,
                promptCount = 0,
                nowMs = tEligible
            )
        )
        assertFalse(
            AppPreferencesStore.shouldTriggerPlayReviewPrompt(
                isPlayFlavor = true,
                installedFromPlayStore = true,
                hasInternet = true,
                successfulFlowRuns = 5,
                successfulFileSends = 10,
                firstInstallSeenMs = tInstall,
                lastPromptMs = 0L,
                promptCount = 0,
                nowMs = tEligible - 1L
            )
        )
        assertFalse(
            AppPreferencesStore.shouldTriggerPlayReviewPrompt(
                isPlayFlavor = true,
                installedFromPlayStore = true,
                hasInternet = true,
                successfulFlowRuns = 5,
                successfulFileSends = 10,
                firstInstallSeenMs = tInstall,
                lastPromptMs = 0L,
                promptCount = 0,
                nowMs = tInstall - 5_000L
            )
        )

        // 7. 90-day cooldown: 1ms before expiry -> false; backward clock skew -> false; at 90d -> true
        val tFirstPrompt = tEligible
        val tCooldownBoundary = tFirstPrompt + AppPreferencesStore.REVIEW_COOLDOWN_MS
        assertFalse(
            AppPreferencesStore.shouldTriggerPlayReviewPrompt(
                isPlayFlavor = true,
                installedFromPlayStore = true,
                hasInternet = true,
                successfulFlowRuns = 5,
                successfulFileSends = 10,
                firstInstallSeenMs = tInstall,
                lastPromptMs = tFirstPrompt,
                promptCount = 1,
                nowMs = tCooldownBoundary - 1L
            )
        )
        assertFalse(
            AppPreferencesStore.shouldTriggerPlayReviewPrompt(
                isPlayFlavor = true,
                installedFromPlayStore = true,
                hasInternet = true,
                successfulFlowRuns = 5,
                successfulFileSends = 10,
                firstInstallSeenMs = tInstall,
                lastPromptMs = tFirstPrompt,
                promptCount = 1,
                nowMs = tFirstPrompt - 1_000L
            )
        )
        assertTrue(
            AppPreferencesStore.shouldTriggerPlayReviewPrompt(
                isPlayFlavor = true,
                installedFromPlayStore = true,
                hasInternet = true,
                successfulFlowRuns = 5,
                successfulFileSends = 10,
                firstInstallSeenMs = tInstall,
                lastPromptMs = tFirstPrompt,
                promptCount = 1,
                nowMs = tCooldownBoundary
            )
        )

        // 8. Lifetime cap (2 prompts) & negative corruption must NEVER trigger even after a year
        assertFalse(
            AppPreferencesStore.shouldTriggerPlayReviewPrompt(
                isPlayFlavor = true,
                installedFromPlayStore = true,
                hasInternet = true,
                successfulFlowRuns = 100,
                successfulFileSends = 100,
                firstInstallSeenMs = tInstall,
                lastPromptMs = tFirstPrompt,
                promptCount = AppPreferencesStore.REVIEW_MAX_LIFETIME_PROMPTS,
                nowMs = tFirstPrompt + 365L * 24L * 60L * 60L * 1000L
            )
        )
        assertFalse(
            AppPreferencesStore.shouldTriggerPlayReviewPrompt(
                isPlayFlavor = true,
                installedFromPlayStore = true,
                hasInternet = true,
                successfulFlowRuns = 100,
                successfulFileSends = 100,
                firstInstallSeenMs = tInstall,
                lastPromptMs = 0L,
                promptCount = -1,
                nowMs = tEligible
            )
        )
    }
}
