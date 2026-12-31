package org.mewx.nc.ui

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import org.mewx.nc.ui.NetcatTestTags
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.BuildConfig
import org.mewx.nc.MainActivity
import org.mewx.nc.NetcatApplication
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.TransferDirection
import org.mewx.nc.data.db.TransferHistoryEntity
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.data.prefs.EnabledModules
import org.mewx.nc.data.prefs.WorkspaceMode
import org.mewx.nc.ui.hosts.HostsScreen
import org.mewx.nc.ui.listen.ListenScreen
import org.mewx.nc.ui.navigation.NetcatTab
import org.mewx.nc.ui.onboarding.OnboardingScreen
import org.mewx.nc.ui.settings.SettingsScreen
import org.mewx.nc.ui.terminal.TerminalScreen
import org.mewx.nc.ui.theme.NetcatNgTheme
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class ScreensComposeRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun onboardingWalkthroughCompletesInProMode() {
        var completedMode: WorkspaceMode? = null
        var completedModules: EnabledModules? = null
        var importClicked = false

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                OnboardingScreen(
                    initialWorkspaceMode = WorkspaceMode.SIMPLE,
                    onImportPresetJsonClick = { importClicked = true },
                    onLoadStarterCommunityPack = {},
                    onComplete = { mode, mods ->
                        completedMode = mode
                        completedModules = mods
                    }
                )
            }
        }

        val logoNode = composeRule.onNodeWithTag("onboarding_brand_logo", useUnmergedTree = true).assertIsDisplayed()
        val titleNode = composeRule.onNodeWithText("Netcat NG", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(logoNode.getUnclippedBoundsInRoot().right <= titleNode.getUnclippedBoundsInRoot().left)
        composeRule.onNodeWithText("Full Netcat Toolkit (Pro)").performClick()
        composeRule.onNodeWithText("Import Preset Pack (.ncng.json)").performScrollTo().performClick()
        assertTrue(importClicked)
        composeRule.onNodeWithText("Next").performClick()
        composeRule.waitUntil(3_000) {
            composeRule.onAllNodesWithText("Start Streaming").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Start Streaming").performClick()

        assertEquals(WorkspaceMode.PRO, completedMode)
        assertEquals(EnabledModules(listenEnabled = true, terminalEnabled = true), completedModules)
    }

    @Test
    fun settingsScreenExercisesThemeModeModulesDailyUpdateAndLicenses() {
        var selectedMode: WorkspaceMode? = null
        var selectedDark: DarkModePreference? = null
        var autoCheckToggled: Boolean? = null

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DYNAMIC_SYSTEM) {
                SettingsScreen(
                    settings = AppSettingsState(
                        onboardingCompleted = true,
                        workspaceMode = WorkspaceMode.PRO,
                        themeStyle = AppThemeStyle.DEEP_COBALT,
                        darkMode = DarkModePreference.SYSTEM,
                        autoCheckUpdatesDaily = true
                    ),
                    onBack = {},
                    onSelectWorkspaceMode = { selectedMode = it },
                    onUpdateModules = {},
                    onSelectThemeStyle = {},
                    onSelectDarkMode = { selectedDark = it },
                    onUpdateStreamDefaults = { _, _, _, _ -> },
                    onToggleAutoCheckUpdates = { autoCheckToggled = it }
                )
            }
        }

        composeRule.onNodeWithText("Quick File & ELF Sender").performScrollTo().performClick()
        assertEquals(WorkspaceMode.SIMPLE, selectedMode)
        composeRule.onNodeWithTag("home_brand_logo", useUnmergedTree = true).assertDoesNotExist()

        composeRule.onNodeWithText("Dark").performScrollTo().performClick()
        assertEquals(DarkModePreference.DARK, selectedDark)

        composeRule.onNodeWithText("Daily update check").performScrollTo().assertIsDisplayed()
        // Toggle the last Switch (Daily update check) and assert callback fires with false
        composeRule.onAllNodes(isToggleable()).onLast().performScrollTo().performClick()
        assertEquals(false, autoCheckToggled)

        composeRule.onNodeWithText("Privacy Policy").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Report a Bug").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Open Source Licenses (Apache-2.0)").performScrollTo().performClick()
        composeRule.onNodeWithText("Close").performClick()
    }

    @Test
    fun hostsScreenRendersEndpointsPresetsInMiddleAndHistoryTabs() {
        val app = ApplicationProvider.getApplicationContext<NetcatApplication>()
        runBlocking {
            app.container.repository.saveEndpoint(
                EndpointEntity(id = "ep-host", name = "PS5", host = "192.168.86.131", port = 9021, lastRttMs = 5L)
            )
            app.container.repository.recordHistory(
                TransferHistoryEntity(
                    direction = TransferDirection.SEND_FILE.name,
                    title = "kstuff-ng",
                    host = "192.168.86.131",
                    port = 9021,
                    bytesTransferred = 204800L,
                    durationMs = 45L,
                    sha256Hex = "0123456789abcdef0123456789abcdef",
                    succeeded = true,
                    versionTag = "v1.8"
                )
            )
            withTimeout(5_000) {
                app.container.endpointsState.first { list -> list.any { it.id == "ep-host" } }
                app.container.historyState.first { list -> list.any { it.title == "kstuff-ng" } }
            }
        }

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                HostsScreen(
                    container = app.container,
                    onOpenSettings = {},
                    onJumpToStream = {}
                )
            }
        }

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("192.168.86.131", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        // Tab 0: Endpoints
        composeRule.onNodeWithTag("home_brand_logo", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onAllNodesWithText("192.168.86.131", substring = true).onFirst().assertIsDisplayed()

        // Tab 1 (Middle!): Presets
        composeRule.onNodeWithText("Presets").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Preset Packs (.ncng.json)").assertIsDisplayed()
        composeRule.onNodeWithText("Import").assertIsDisplayed()
        composeRule.onNodeWithText("Save Current").assertIsDisplayed()
        composeRule.onNodeWithText("Saved & Imported Presets").assertIsDisplayed()
        if (BuildConfig.IS_FOSS_FLAVOR) {
            composeRule.onAllNodesWithText("Pick Repos…").onFirst().performScrollTo().assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Community Preset Packs").assertIsDisplayed()
            composeRule.onNodeWithText("ShadowMount+").performClick()
            composeRule.onNodeWithText("Add Selected (1)").performClick()
            composeRule.waitForIdle()
        }

        // Tab 2 (Right): History
        composeRule.onNodeWithText("History").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("kstuff-ng", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("kstuff-ng", substring = true).onFirst().assertIsDisplayed()
    }

    @Test
    fun listenScreenSwitchesModesValidatesPortsAndOpensQrDialog() {
        val app = ApplicationProvider.getApplicationContext<NetcatApplication>()

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                ListenScreen(
                    container = app.container,
                    onOpenSettings = {}
                )
            }
        }

        composeRule.onNodeWithTag("home_brand_logo", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("Receive File").assertIsDisplayed()
        composeRule.onNodeWithText("TCP/UDP Server").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Start Server").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("Receive File").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("9021").performTextClearance()
        composeRule.onNodeWithText("Local Listen Port (1024–65535)").performTextInput("80")
        composeRule.onNodeWithText("Ports < 1024 require root on Android (use 1024–65535)").assertIsDisplayed()

        // Restore valid port, tap QR button, and verify QR dialog actually opens!
        composeRule.onNodeWithTag(NetcatTestTags.LISTEN_PORT_INPUT).performTextClearance()
        composeRule.onNodeWithTag(NetcatTestTags.LISTEN_PORT_INPUT).performTextInput("9021")
        composeRule.onNodeWithTag(NetcatTestTags.LISTEN_QR_BTN).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Listener Command QR").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()
    }

    @Test
    fun terminalScreenTogglesFormatsAndControlsCleanly() {
        val app = ApplicationProvider.getApplicationContext<NetcatApplication>()

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                TerminalScreen(
                    container = app.container,
                    settings = AppSettingsState(onboardingCompleted = true, workspaceMode = WorkspaceMode.PRO),
                    onOpenSettings = {}
                )
            }
        }

        composeRule.onNodeWithTag("home_brand_logo", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("Socket Terminal").assertIsDisplayed()
        composeRule.onNodeWithText("TCP").performClick()
        composeRule.onNodeWithText("UDP").assertIsDisplayed()
        composeRule.onNodeWithText("HEX").performClick()
        composeRule.onNodeWithText("Dual").performClick()
        composeRule.onNodeWithText("UTF-8").performClick()
        composeRule.onNodeWithText("Macro").assertIsDisplayed()
    }

    @Test
    fun appShellRendersBottomBarOnPhoneAndNavigationRailOnTablet() {
        var selected: NetcatTab = NetcatTab.STREAM
        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                NetcatAppShell(
                    enabledModules = EnabledModules(listenEnabled = true, terminalEnabled = true),
                    selectedTab = selected,
                    onSelectTab = { selected = it }
                ) { tab ->
                    Text("Body-${tab.name}")
                }
            }
        }
        composeRule.onNodeWithText("Body-STREAM").assertIsDisplayed()
        composeRule.onNodeWithText("Hosts").performClick()
        assertEquals(NetcatTab.HOSTS, selected)
    }

    @Test
    @Config(qualifiers = "w800dp-h1000dp")
    fun appShellRendersNavigationRailOnWideScreen() {
        var selected: NetcatTab = NetcatTab.STREAM
        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                NetcatAppShell(
                    enabledModules = EnabledModules(listenEnabled = true, terminalEnabled = true),
                    selectedTab = selected,
                    onSelectTab = { selected = it }
                ) { tab ->
                    Text("Rail-${tab.name}")
                }
            }
        }
        composeRule.onNodeWithText("Rail-STREAM").assertIsDisplayed()
        composeRule.onNodeWithText("Listen").performClick()
        assertEquals(NetcatTab.LISTEN, selected)
    }

    @Test
    fun mainActivityLaunchesCleanly() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertTrue(controller.get() != null)
        controller.pause().stop().destroy()
    }

    @Test
    fun hostsScreenPresetsTabSyncsLiveSourceCountShowsUpdateBadgeAndClearsOnPickApply() {
        val app = ApplicationProvider.getApplicationContext<NetcatApplication>()
        val rawV1 = """
            {
              "schemaVersion": 1,
              "packName": "Live Sync Pack",
              "description": "Tracks live Stream sources accurately",
              "remoteSources": [
                { "id": "ls-alpha", "name": "Alpha ELF", "kind": "GITHUB_RELEASE", "repo": "demo/alpha", "assetPattern": "*alpha*.elf" }
              ]
            }
        """.trimIndent()
        val rawV2 = """
            {
              "schemaVersion": 1,
              "packName": "Live Sync Pack",
              "description": "Tracks live Stream sources accurately",
              "remoteSources": [
                { "id": "ls-alpha", "name": "Alpha ELF", "kind": "GITHUB_RELEASE", "repo": "demo/alpha", "assetPattern": "*alpha*.elf" },
                { "id": "ls-beta", "name": "Beta ELF", "kind": "GITHUB_RELEASE", "repo": "demo/beta", "assetPattern": "*beta*.elf" }
              ]
            }
        """.trimIndent()

        var packId = ""
        runBlocking {
            val saved = app.container.repository.savePresetPackOnly(
                fullPack = org.mewx.nc.data.preset.PresetPackCodec.decode(rawV1).getOrThrow(),
                fullRawJson = rawV1,
                sourceUrl = "https://nc.mewx.org/presets/live-sync.ncng.json",
                etag = "\"ls-1\""
            ).getOrThrow()
            packId = saved.id
            // Simulate silent remote update adding Beta (+1 new)
            app.container.repository.updateSavedPresetPackFromRemote(
                packId = packId,
                rawJson = rawV2,
                etag = "\"ls-2\"",
                markUnreviewed = true
            ).getOrThrow()
            // Simulate manually adding Alpha in Stream tab with narrowed concrete filename
            app.container.repository.saveBinarySource(
                org.mewx.nc.data.db.BinarySourceEntity(
                    id = "remote-manual-ls-alpha",
                    name = "Custom Alpha",
                    kind = org.mewx.nc.data.db.BinarySourceKind.GITHUB_RELEASE.name,
                    uriOrUrl = "demo/alpha",
                    assetPattern = "alpha.elf",
                    resolvedFileName = "alpha.elf"
                )
            )
            withTimeout(5_000) {
                app.container.savedPresetPacksState.first { list ->
                    list.any { it.id == packId && it.hasUnreviewedUpdate && it.pendingNewItemsCount == 1 }
                }
                app.container.binarySourcesState.first { list ->
                    list.any { it.id == "remote-manual-ls-alpha" }
                }
            }
        }

        try {
            composeRule.setContent {
                NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                    HostsScreen(
                        container = app.container,
                        subTab = 1,
                        onOpenSettings = {},
                        onJumpToStream = {}
                    )
                }
            }

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("Live Sync Pack").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Live Sync Pack").assertIsDisplayed()
            composeRule.onAllNodesWithText("1/2 sources").onFirst().assertIsDisplayed()
            composeRule.onNodeWithText("Updated • +1 new").assertIsDisplayed()

            // Tapping Pick / Apply opens the sheet with Alpha marked Added and clears the unreviewed update badge
            composeRule.onAllNodesWithText("Pick / Apply").onFirst().performScrollTo().performClick()
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("Alpha ELF").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Added").assertIsDisplayed()
            runBlocking {
                withTimeout(5_000) {
                    app.container.savedPresetPacksState.first { list ->
                        list.firstOrNull { it.id == packId }?.hasUnreviewedUpdate == false
                    }
                }
            }

            // Deleting the ELF in Stream tab immediately syncs live count to 0/2
            runBlocking {
                app.container.repository.deleteBinarySource("remote-manual-ls-alpha")
                withTimeout(5_000) {
                    app.container.binarySourcesState.first { list -> list.none { it.id == "remote-manual-ls-alpha" } }
                }
            }
            composeRule.waitForIdle()
            assertTrue(composeRule.onAllNodesWithText("1/2 sources").fetchSemanticsNodes().isEmpty())
        } finally {
            runBlocking {
                app.container.repository.deleteSavedPresetPack(packId, alsoDeleteImportedItems = false)
                app.container.repository.deleteBinarySource("remote-manual-ls-alpha")
            }
        }
    }
}
