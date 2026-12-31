package org.mewx.nc.flavor

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.BuildConfig
import org.mewx.nc.R
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.data.prefs.WorkspaceMode
import org.mewx.nc.data.preset.PresetPackCodec
import org.mewx.nc.engine.DefaultRemoteSourceFetcher
import org.mewx.nc.testing.TestAppRule
import org.mewx.nc.ui.NetcatTestTags
import org.mewx.nc.ui.hosts.HostsScreen
import org.mewx.nc.ui.onboarding.OnboardingScreen
import org.mewx.nc.ui.stream.StreamScreen
import org.mewx.nc.ui.theme.NetcatNgTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Flavor-aware UI & catalog isolation gate:
 * - In `play` flavor (`!BuildConfig.IS_FOSS_FLAVOR`), negatively asserts that ZERO community
 *   preset buttons, sheets, or built-in pack listings appear anywhere in Onboarding, Stream, or Hosts.
 * - In `foss` flavor (`BuildConfig.IS_FOSS_FLAVOR`), verifies cross-pack ID/URL uniqueness and
 *   valid `parseRepoSpec` across all built-in community preset packs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class PlayFlavorIsolationComposeRobolectricTest {

    @get:Rule(order = 0)
    val env = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @Test
    fun playFlavorHidesAllCommunityPresetsOnOnboardingStreamAndHosts() {
        if (BuildConfig.IS_FOSS_FLAVOR) {
            // In FOSS flavor, verify built-in catalog cross-pack integrity instead
            val builtIn = FlavorPresetCatalog.builtInPresetPacks()
            assertTrue("FOSS flavor must expose built-in preset packs", builtIn.isNotEmpty())
            val seenPackNames = mutableSetOf<String>()
            val seenUrls = mutableSetOf<String>()
            val seenSourceIds = mutableSetOf<String>()
            for (entry in builtIn) {
                val url = requireNotNull(entry.sourceUrl) { "Built-in preset pack must have a sourceUrl" }
                assertTrue("Duplicate built-in preset URL: $url", seenUrls.add(url))
                val pack = PresetPackCodec.decode(entry.rawJson).getOrThrow()
                assertTrue("Duplicate built-in packName: ${pack.packName}", seenPackNames.add(pack.packName))
                for (src in pack.remoteSources) {
                    if (src.id.isNotBlank()) {
                        assertTrue("Cross-pack duplicate source ID: ${src.id}", seenSourceIds.add(src.id))
                    }
                    if (src.kind.equals("GITHUB_RELEASE", ignoreCase = true)) {
                        val repo = requireNotNull(src.repo) { "GITHUB_RELEASE source '${src.name}' missing repo" }
                        DefaultRemoteSourceFetcher.parseRepoSpec(repo)
                    }
                }
            }
            return
        }

        // Play flavor assertions:
        assertEquals(0, FlavorPresetCatalog.builtInPresetPacks().size)

        // 1. Onboarding hides "Load Starter Community Pack"
        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                OnboardingScreen(
                    initialWorkspaceMode = WorkspaceMode.SIMPLE,
                    onImportPresetJsonClick = {},
                    onLoadStarterCommunityPack = null,
                    onComplete = { _, _ -> }
                )
            }
        }
        assertTrue(
            composeRule.onAllNodesWithText(env.app.getString(R.string.onboarding_load_community_pack))
                .fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun playFlavorStreamAddSheetAndHostsPresetsHideCommunityPacks() {
        if (BuildConfig.IS_FOSS_FLAVOR) return

        // Stream + Add sheet must NOT show Community Preset Packs row
        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                StreamScreen(
                    container = env.container,
                    settings = AppSettingsState(onboardingCompleted = true, autoCheckUpdatesDaily = false),
                    onOpenSettings = {},
                    onImportPresetPack = {}
                )
            }
        }
        composeRule.onNodeWithTag(NetcatTestTags.STREAM_ADD_FAB).performClick()
        composeRule.waitForIdle()
        assertTrue(
            "Play flavor must hide Community Preset Packs option in Stream + Add sheet",
            composeRule.onAllNodesWithText(env.app.getString(R.string.community_presets_title))
                .fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun playFlavorHostsPresetsTabHidesBuiltInCommunitySection() {
        if (BuildConfig.IS_FOSS_FLAVOR) return

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                HostsScreen(
                    container = env.container,
                    subTab = 1,
                    onOpenSettings = {},
                    onJumpToStream = {}
                )
            }
        }
        assertTrue(
            "Play flavor must hide Built-in Community Packs section in Hosts -> Presets",
            composeRule.onAllNodesWithText(env.app.getString(R.string.hosts_builtin_packs))
                .fetchSemanticsNodes().isEmpty()
        )
        assertTrue(
            "Play flavor must never render Pick Repos button",
            composeRule.onAllNodesWithText(env.app.getString(R.string.hosts_pick_repos))
                .fetchSemanticsNodes().isEmpty()
        )
    }
}
