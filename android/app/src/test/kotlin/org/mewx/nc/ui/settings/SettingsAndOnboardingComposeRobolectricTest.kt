package org.mewx.nc.ui.settings

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.NetcatApplication
import org.mewx.nc.R
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.data.prefs.EnabledModules
import org.mewx.nc.data.prefs.WorkspaceMode
import org.mewx.nc.ui.onboarding.OnboardingScreen
import org.mewx.nc.ui.theme.NetcatNgTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class SettingsAndOnboardingComposeRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun settingsScreenFiresEverySwitchSelectorAndBackCallback() {
        val app = ApplicationProvider.getApplicationContext<NetcatApplication>()
        var backClicked = false
        var selectedMode: WorkspaceMode? = null
        val updatedModules = mutableListOf<EnabledModules>()
        var selectedTheme: AppThemeStyle? = null
        var selectedDark: DarkModePreference? = null
        val updatedStreamDefaults = mutableListOf<List<Any>>()
        var autoCheckToggled: Boolean? = null
        var autoProbeToggled: Boolean? = null

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                SettingsScreen(
                    settings = AppSettingsState(
                        onboardingCompleted = true,
                        workspaceMode = WorkspaceMode.PRO,
                        enabledModules = EnabledModules(listenEnabled = true, terminalEnabled = true),
                        themeStyle = AppThemeStyle.DEEP_COBALT,
                        darkMode = DarkModePreference.SYSTEM,
                        defaultBindToWifiLan = true,
                        defaultHalfCloseOnEof = true,
                        defaultReadReplyMs = 0,
                        defaultWaitForPortSec = 0,
                        autoProbeTargetOnResume = false,
                        autoCheckUpdatesDaily = true
                    ),
                    onBack = { backClicked = true },
                    onSelectWorkspaceMode = { selectedMode = it },
                    onUpdateModules = { updatedModules += it },
                    onSelectThemeStyle = { selectedTheme = it },
                    onSelectDarkMode = { selectedDark = it },
                    onUpdateStreamDefaults = { bind, hc, replyMs, waitSec ->
                        updatedStreamDefaults += listOf(bind, hc, replyMs, waitSec)
                    },
                    onToggleAutoCheckUpdates = { autoCheckToggled = it },
                    onToggleAutoProbeTarget = { autoProbeToggled = it }
                )
            }
        }

        // Workspace mode + Dark mode + Reply Wait buttons
        composeRule.onNodeWithText(app.getString(R.string.mode_simple_title)).performScrollTo().performClick()
        assertEquals(WorkspaceMode.SIMPLE, selectedMode)

        composeRule.onNodeWithText(app.getString(R.string.brightness_light)).performScrollTo().performClick()
        assertEquals(DarkModePreference.LIGHT, selectedDark)

        composeRule.onNodeWithText("1.5s").performScrollTo().performClick()
        assertTrue(updatedStreamDefaults.any { it[2] == 1_500 })

        // Toggle all 7 Material Switch rows in order (excluding ToggleButtons in connected groups):
        // 0: Listen, 1: Terminal, 2: Dynamic Color (API >= 31), 3: Wi-Fi Bind, 4: Half-Close, 5: Auto-Probe, 6: Daily Update Check
        val switches = composeRule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        val count = switches.fetchSemanticsNodes().size
        assertEquals("Expected 7 switches on API 35", 7, count)
        for (i in 0 until count) {
            switches[i].performScrollTo().performClick()
        }

        assertEquals(2, updatedModules.size)
        assertEquals(EnabledModules(listenEnabled = false, terminalEnabled = true), updatedModules[0])
        assertEquals(EnabledModules(listenEnabled = true, terminalEnabled = false), updatedModules[1])
        assertEquals(AppThemeStyle.DYNAMIC_SYSTEM, selectedTheme)
        assertTrue("Wi-Fi bind toggle should fire with false", updatedStreamDefaults.any { it[0] == false })
        assertTrue("Half-close toggle should fire with false", updatedStreamDefaults.any { it[1] == false })
        assertEquals(true, autoProbeToggled)
        assertEquals(false, autoCheckToggled)

        // TopBar back button
        composeRule.onNodeWithContentDescription(app.getString(R.string.action_back)).performClick()
        assertTrue(backClicked)
    }

    @Test
    fun onboardingSkipBackAndSimpleModeCompletionWorkCleanly() {
        val app = ApplicationProvider.getApplicationContext<NetcatApplication>()
        var completedMode: WorkspaceMode? = null
        var completedModules: EnabledModules? = null

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                OnboardingScreen(
                    initialWorkspaceMode = WorkspaceMode.SIMPLE,
                    onImportPresetJsonClick = {},
                    onLoadStarterCommunityPack = null,
                    onComplete = { mode, mods ->
                        completedMode = mode
                        completedModules = mods
                    }
                )
            }
        }

        // Advance to page 2 -> verify legacy permission text on API 35 -> go Back -> tap Skip
        composeRule.onNodeWithText(app.getString(R.string.action_next)).performClick()
        composeRule.waitUntil(3_000) {
            composeRule.onAllNodesWithText(app.getString(R.string.onboarding_start)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(app.getString(R.string.onboarding_wifi_legacy_desc)).assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.action_back)).performClick()
        composeRule.waitUntil(3_000) {
            composeRule.onAllNodesWithText(app.getString(R.string.action_skip)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(app.getString(R.string.action_skip)).performClick()

        assertEquals(WorkspaceMode.SIMPLE, completedMode)
        assertEquals(EnabledModules(listenEnabled = false, terminalEnabled = false), completedModules)
    }
}
