package org.mewx.nc.ui.stream

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.data.AssetSelectionPromptReason
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.engine.testing.EngineTestBuilders
import org.mewx.nc.ui.NetcatTestTags
import org.mewx.nc.ui.theme.NetcatNgTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class GithubReleasePickerComposeRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun editingRepoInputClearsStaleReleasesSoOldRepoAssetCannotBePinned() {
        val oldAsset = EngineTestBuilders.asset("old-tool.elf", EngineTestBuilders.elfBytes("OLD"))
        val releases = listOf(EngineTestBuilders.releaseSummary("v1.0", listOf(oldAsset), repo = "alice/old"))

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                GithubReleasePickerSheet(
                    initialRepo = "alice/old",
                    initialDisplayName = "Old Tool",
                    preloadedReleases = releases,
                    onFetchReleases = { Result.success(releases) },
                    onPinSelection = { _, _, _, _, _ -> },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag(NetcatTestTags.pickerAssetRow("old-tool.elf")).assertIsDisplayed()
        composeRule.onNodeWithTag(NetcatTestTags.PICKER_PIN_CTA).assertIsEnabled()

        // Edit repoInput to a different repo -> stale releases MUST disappear and CTA MUST disable!
        composeRule.onNodeWithTag(NetcatTestTags.PICKER_REPO_INPUT).performTextReplacement("bob/different-repo")
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText("old-tool.elf", substring = true).fetchSemanticsNodes().size)
        composeRule.onNodeWithTag(NetcatTestTags.PICKER_PIN_CTA).assertIsNotEnabled()
    }

    @Test
    fun tagSwitchingUpdatesAssetsAndEnforcesExplicitPickOnMultiElfRelease() {
        val v2a = EngineTestBuilders.asset("app-base.elf", EngineTestBuilders.elfBytes("V2A"))
        val v2b = EngineTestBuilders.asset("app-14xx.elf", EngineTestBuilders.elfBytes("V2B"))
        val v1a = EngineTestBuilders.asset("app-legacy.elf", EngineTestBuilders.elfBytes("V1"))
        val releases = listOf(
            EngineTestBuilders.releaseSummary("v2.0", listOf(v2a, v2b), repo = "demo/app"),
            EngineTestBuilders.releaseSummary("v1.0", listOf(v1a), repo = "demo/app")
        )
        var pinnedTag: String? = null
        var pinnedAssetName: String? = null

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                GithubReleasePickerSheet(
                    initialRepo = "demo/app",
                    initialDisplayName = "App",
                    preloadedReleases = releases,
                    onFetchReleases = { Result.success(releases) },
                    onPinSelection = { _, _, tag, asset, _ ->
                        pinnedTag = tag
                        pinnedAssetName = asset.name
                    },
                    onDismiss = {}
                )
            }
        }

        // v2.0 has 2 ELFs -> CTA MUST be disabled until user explicitly taps one
        composeRule.onNodeWithTag(NetcatTestTags.PICKER_PIN_CTA).assertIsNotEnabled()

        // Switch to v1.0 (single ELF) -> auto-selects app-legacy.elf and enables CTA
        composeRule.onNodeWithTag(NetcatTestTags.pickerTagChip("v1.0")).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(NetcatTestTags.pickerAssetRow("app-legacy.elf")).assertIsDisplayed()
        composeRule.onNodeWithTag(NetcatTestTags.PICKER_PIN_CTA).assertIsEnabled()

        // Switch back to v2.0 -> CTA disabled again until explicit tap on app-14xx.elf
        composeRule.onNodeWithTag(NetcatTestTags.pickerTagChip("v2.0")).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(NetcatTestTags.PICKER_PIN_CTA).assertIsNotEnabled()
        composeRule.onNodeWithTag(NetcatTestTags.pickerAssetRow("app-14xx.elf")).performScrollTo().performClick()
        composeRule.onNodeWithTag(NetcatTestTags.PICKER_PIN_CTA).assertIsEnabled().performClick()

        assertEquals("v2.0", pinnedTag)
        assertEquals("app-14xx.elf", pinnedAssetName)
    }

    @Test
    fun upgradeAssetConsolidatedBannerAndFetchErrorsRenderCleanly() {
        val unified = EngineTestBuilders.asset("kstuff.elf", EngineTestBuilders.elfBytes("UNIFIED"))
        val releases = listOf(
            EngineTestBuilders.releaseSummary("v2.0", listOf(unified), repo = "demo/kstuff"),
            EngineTestBuilders.releaseSummary("v2.0", listOf(unified), repo = "demo/kstuff") // duplicate tag resilience!
        )

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                GithubReleasePickerSheet(
                    initialRepo = "demo/kstuff",
                    initialDisplayName = "kstuff",
                    isEditing = true,
                    initialPinnedTag = "v1.9",
                    initialResolvedFileName = "kstuff-14xx.elf",
                    hasLocalCachedCopy = true,
                    preloadedReleases = releases,
                    initialFocusTag = "v2.0",
                    promptReason = AssetSelectionPromptReason.UPGRADE_ASSET_CONSOLIDATED,
                    onFetchReleases = { Result.failure(IOException("API rate limit exceeded")) },
                    onPinSelection = { _, _, _, _, _ -> },
                    onDismiss = {}
                )
            }
        }

        // Consolidated notice must mention both new tag and previously pinned filename
        composeRule.onNodeWithText("kstuff-14xx.elf", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag(NetcatTestTags.PICKER_PIN_CTA).assertIsEnabled()

        // Manual re-fetch hitting network error surfaces error message cleanly
        composeRule.onNodeWithTag(NetcatTestTags.PICKER_FETCH_BTN).performClick()
        composeRule.waitUntil(3_000) {
            composeRule.onAllNodesWithText("API rate limit exceeded", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun explicitCancelDoesNotSaveMetadataEdits() {
        var savedName: String? = null
        var cancelled = false

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                GithubReleasePickerSheet(
                    initialRepo = "demo/tool",
                    initialDisplayName = "Original Name",
                    isEditing = true,
                    onFetchReleases = { Result.success(emptyList()) },
                    onPinSelection = { _, _, _, _, _ -> },
                    onSaveMetadataOnly = { name, _ -> savedName = name },
                    onCancel = { cancelled = true },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("Display Name").performTextReplacement("Edited Name")
        composeRule.onNodeWithText("Cancel").performClick()
        assertEquals(true, cancelled)
        assertNull("Explicit Cancel must not trigger onSaveMetadataOnly", savedName)
    }
}
