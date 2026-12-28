package org.mewx.nc.ui

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.BuildConfig
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.FlowEntity
import org.mewx.nc.data.db.FlowStepEntity
import org.mewx.nc.data.db.FlowStepType
import org.mewx.nc.data.db.FlowWithSteps
import org.mewx.nc.data.db.SavedPresetPackEntity
import org.mewx.nc.data.db.UpstreamSyncStatus
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.data.preset.PresetPackCodec
import org.mewx.nc.engine.DownloadedBlob
import org.mewx.nc.engine.GithubAssetInfo
import org.mewx.nc.engine.GithubReleaseResult
import org.mewx.nc.engine.GithubReleaseSummary
import org.mewx.nc.engine.RemoteSourceFetcher
import org.mewx.nc.engine.RemoteStreamHandle
import org.mewx.nc.network.LanConnectionStatus
import org.mewx.nc.network.LanDiscoveryEngine
import org.mewx.nc.ui.components.EndpointEditorDialog
import org.mewx.nc.ui.components.EndpointOctetBadge
import org.mewx.nc.ui.components.PresetPackHelpButton
import org.mewx.nc.ui.components.PresetPackHelpDialog
import org.mewx.nc.ui.components.QrCodeBitmap
import org.mewx.nc.ui.components.TargetProbeStatus
import org.mewx.nc.ui.hosts.DeletePresetDialog
import org.mewx.nc.ui.hosts.ImportPresetDialog
import org.mewx.nc.ui.hosts.LanDiscoveryBottomSheet
import org.mewx.nc.ui.hosts.PendingPresetImport
import org.mewx.nc.ui.hosts.PresetPackCherryPickSheet
import org.mewx.nc.ui.hosts.SavePresetDialog
import org.mewx.nc.ui.share.IncomingShareSheet
import org.mewx.nc.ui.stream.CommunityPresetPickerSheet
import org.mewx.nc.ui.stream.FlowEditorSheet
import org.mewx.nc.ui.stream.GithubReleasePickerSheet
import org.mewx.nc.ui.theme.NetcatNgTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class SheetsAndDialogsComposeRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun githubReleasePickerFetchesAndPinsAsset() {
        var pinnedTag: String? = null
        var pinnedAsset: GithubAssetInfo? = null
        val asset = GithubAssetInfo(
            name = "kstuff-ng.elf",
            downloadUrl = "https://github.com/EchoStretch/kstuff-ng/releases/download/v1.9/kstuff-ng.elf",
            size = 131072L
        )
        val releases = listOf(
            GithubReleaseSummary(
                repo = "EchoStretch/kstuff-ng",
                tagName = "v1.9",
                releaseName = "v1.9",
                htmlUrl = "https://github.com/EchoStretch/kstuff-ng/releases/tag/v1.9",
                publishedAt = "2026-12-27T00:00:00Z",
                prerelease = false,
                matchingAssets = listOf(asset),
                allAssets = listOf(asset),
                canonicalRepo = "EchoStretch/kstuff-ng"
            )
        )

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                GithubReleasePickerSheet(
                    initialRepo = "EchoStretch/kstuff-ng",
                    initialDisplayName = "kstuff-ng",
                    autoFetchOnOpen = true,
                    onFetchReleases = { Result.success(releases) },
                    onPinSelection = { _, _, tag, chosen, _ ->
                        pinnedTag = tag
                        pinnedAsset = chosen
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.waitUntil(3_000) {
            composeRule.onAllNodesWithText("v1.9").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("v1.9").assertIsDisplayed()
        composeRule.onNodeWithText("kstuff-ng.elf", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Pin & Add").assertIsEnabled().performClick()
        assertEquals("v1.9", pinnedTag)
        assertEquals("kstuff-ng.elf", pinnedAsset?.name)
    }

    @Test
    fun githubReleasePickerForcesChoiceOnMultiElfShowsReleaseNotesAndHidesNonElfByDefault() {
        var pinnedAsset: GithubAssetInfo? = null
        val elf14xx = GithubAssetInfo(
            name = "tool-14xx.elf",
            downloadUrl = "https://example.com/v1.06/tool-14xx.elf",
            size = 2_173_752L
        )
        val elfBase = GithubAssetInfo(
            name = "tool.elf",
            downloadUrl = "https://example.com/v1.06/tool.elf",
            size = 2_094_664L
        )
        val binAlt = GithubAssetInfo(
            name = "tool.bin",
            downloadUrl = "https://example.com/v1.06/tool.bin",
            size = 1_048_576L
        )
        val shaFile = GithubAssetInfo(
            name = "tool.elf.sha256",
            downloadUrl = "https://example.com/v1.06/tool.elf.sha256",
            size = 77L
        )
        val zipFile = GithubAssetInfo(
            name = "tool-src.zip",
            downloadUrl = "https://example.com/v1.06/tool-src.zip",
            size = 900_000L
        )
        val releases = listOf(
            GithubReleaseSummary(
                repo = "demo/tool",
                tagName = "v1.06",
                releaseName = "v1.06",
                htmlUrl = "https://github.com/demo/tool/releases/tag/v1.06",
                publishedAt = "2026-12-28T00:00:00Z",
                prerelease = false,
                matchingAssets = listOf(elf14xx, elfBase, binAlt),
                allAssets = listOf(elf14xx, elfBase, binAlt, shaFile, zipFile),
                canonicalRepo = "demo/tool",
                releaseNotes = "## Pick your build\n| Target | File |\n|---|---|\n| Standard | `tool.elf` |\n| Alt | `tool-14xx.elf` |"
            )
        )

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                GithubReleasePickerSheet(
                    initialRepo = "demo/tool",
                    initialDisplayName = "Demo Tool",
                    preloadedReleases = releases,
                    onFetchReleases = { Result.success(releases) },
                    onPinSelection = { _, _, _, chosen, _ -> pinnedAsset = chosen },
                    onDismiss = {}
                )
            }
        }

        // Multi-file warning sits strictly under the selected version chip and ABOVE Release Notes (which defaults to collapsed);
        // known `.elf` & `.bin` files show by default while `.sha256` & `.zip` stay collapsed!
        val versionBounds = composeRule.onNodeWithText("v1.06").assertIsDisplayed().getUnclippedBoundsInRoot()
        val warningBounds = composeRule.onNodeWithText("contains 3 payload files", substring = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val notesHeaderBounds = composeRule.onNodeWithText("Release Notes", substring = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Warning banner should be directly below version selector",
            warningBounds.top >= versionBounds.bottom
        )
        assertTrue(
            "Warning banner should appear above Release Notes card",
            warningBounds.bottom <= notesHeaderBounds.top
        )
        composeRule.onNodeWithText("Release Notes", substring = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Pick your build", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("tool.elf").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("tool-14xx.elf").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("tool.bin").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("tool.elf.sha256").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("tool-src.zip").fetchSemanticsNodes().isEmpty())

        // Primary CTA MUST stay disabled until user explicitly selects a file
        composeRule.onNodeWithText("Select a file").assertIsNotEnabled()

        // Expanding "Other release files" reveals `.sha256` & `.zip`
        composeRule.onNodeWithText("Show other release files (2)").performScrollTo().performClick()
        composeRule.onNodeWithText("tool.elf.sha256").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("tool-src.zip").performScrollTo().assertIsDisplayed()

        // Selecting `tool.elf` unlocks the CTA and pins the exact chosen file
        composeRule.onNodeWithText("tool.elf").performScrollTo().performClick()
        composeRule.onNodeWithText("Pin & Add").assertIsEnabled().performClick()
        assertEquals("tool.elf", pinnedAsset?.name)
    }

    @Test
    fun githubReleasePickerAutoSelectsPinnedVersionSupportsMetadataSaveAndExplicitCancel() {
        var savedName: String? = null
        var pinCalls = 0
        var cancelCalls = 0

        val v106Elf = GithubAssetInfo("tool.elf", "https://example.com/v1.06/tool.elf", 2000L)
        val v105Elf = GithubAssetInfo("tool.elf", "https://example.com/v1.05/tool.elf", 1900L)
        val releases = listOf(
            GithubReleaseSummary("demo/tool", "v1.06", "v1.06", "", "2026-12-28T00:00:00Z", false, listOf(v106Elf), listOf(v106Elf)),
            GithubReleaseSummary("demo/tool", "v1.05", "v1.05", "", "2026-12-01T00:00:00Z", false, listOf(v105Elf), listOf(v105Elf))
        )

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                GithubReleasePickerSheet(
                    initialRepo = "demo/tool",
                    initialDisplayName = "Original Name",
                    isEditing = true,
                    initialPinnedTag = "v1.05",
                    initialResolvedFileName = "tool.elf",
                    hasLocalCachedCopy = true,
                    preloadedReleases = releases,
                    onFetchReleases = { Result.success(releases) },
                    onPinSelection = { _, _, _, _, _ -> pinCalls++ },
                    onSaveMetadataOnly = { name, _ -> savedName = name },
                    onCancel = { cancelCalls++ },
                    onDismiss = {}
                )
            }
        }

        // Auto-selects pinned v1.05 + tool.elf (shows Pinned badge, CTA is "Done" with no re-download)
        composeRule.onNodeWithText("Pinned").assertIsDisplayed()
        composeRule.onNodeWithText("Done").assertIsEnabled()

        // Rename Display Name ONLY -> CTA switches to "Save", saving without re-downloading!
        composeRule.onNodeWithText("Original Name").performTextReplacement("Renamed Tool")
        composeRule.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals("Renamed Tool", savedName)
        assertEquals(0, pinCalls)

        // Explicit Cancel button works cleanly
        composeRule.onNodeWithText("Cancel").assertIsEnabled().performClick()
        assertEquals(1, cancelCalls)
    }

    @Test
    fun githubReleasePickerRendersTransferredAlertAndTrustAction() {
        val transferred = BinarySourceEntity(
            id = "src-tr",
            name = "Moved Tool",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "alice/tool",
            upstreamStatus = UpstreamSyncStatus.REPO_TRANSFERRED.name,
            redirectedRepo = "bob/tool"
        )
        var trusted = false

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                GithubReleasePickerSheet(
                    initialRepo = transferred.uriOrUrl,
                    initialDisplayName = transferred.name,
                    isEditing = true,
                    editingSource = transferred,
                    onFetchReleases = { Result.success(emptyList()) },
                    onPinSelection = { _, _, _, _, _ -> },
                    onTrustTransferredRepo = { trusted = true },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("Repo moved → bob/tool").assertIsDisplayed()
        composeRule.onNodeWithText("Trust & Migrate to bob/tool").performClick()
        assertTrue(trusted)
    }

    @Test
    fun githubReleasePickerRendersDmcaAlertAndGuardsOrphanUpgradeWithExportAndReplace() {
        var exported = false
        var pinnedTag: String? = null
        val cachedFile = java.io.File.createTempFile("dmca_cached", ".elf").apply {
            writeBytes(byteArrayOf(0x7F, 0x45, 0x4C, 0x46))
            deleteOnExit()
        }
        val dmcaCached = BinarySourceEntity(
            id = "src-dmca",
            name = "Archived ELF",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "owner/archived",
            pinnedTag = "v1.0",
            cachedTag = "v1.0",
            resolvedFileName = "archived.elf",
            cachedBlobPath = cachedFile.absolutePath,
            sizeBytes = cachedFile.length(),
            upstreamStatus = UpstreamSyncStatus.UPSTREAM_DMCA_BLOCKED.name,
            upstreamStatusDetail = "HTTP 451"
        )
        val mirrorAsset = GithubAssetInfo("archived.elf", "https://example.com/v2.0/archived.elf", 4096L)
        val releases = listOf(
            GithubReleaseSummary("mirror/archived", "v2.0", "v2.0", "", "2026-12-28T00:00:00Z", false, listOf(mirrorAsset), listOf(mirrorAsset))
        )

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                GithubReleasePickerSheet(
                    initialRepo = dmcaCached.uriOrUrl,
                    initialDisplayName = dmcaCached.name,
                    isEditing = true,
                    initialPinnedTag = dmcaCached.activeVersionTag,
                    initialResolvedFileName = dmcaCached.resolvedFileName,
                    hasLocalCachedCopy = true,
                    editingSource = dmcaCached,
                    preloadedReleases = releases,
                    onFetchReleases = { Result.success(releases) },
                    onPinSelection = { _, _, tag, _, _ -> pinnedTag = tag },
                    onExportLocalCopy = { exported = true },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("Local only (blocked / 451)").assertIsDisplayed()
        // Attempting to upgrade over an orphan copy MUST show confirmation dialog with Export File option first
        composeRule.onNodeWithText("Pin & Download").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Replace local-only copy?").assertIsDisplayed()
        composeRule.onNodeWithText("Export File").performClick()
        assertTrue(exported)
        assertEquals(null, pinnedTag)
        // Confirming Replace proceeds with the upgrade
        composeRule.onNodeWithText("Replace").performClick()
        assertEquals("v2.0", pinnedTag)
    }

    @Test
    fun flowEditorSheetCreatesAndEditsQuickFlow() {
        val sources = listOf(
            BinarySourceEntity(id = "s1", name = "kstuff-ng", kind = BinarySourceKind.GITHUB_RELEASE.name, uriOrUrl = "EchoStretch/kstuff-ng"),
            BinarySourceEntity(id = "s2", name = "ShadowMount+", kind = BinarySourceKind.GITHUB_RELEASE.name, uriOrUrl = "drakmor/shadowMountPlus")
        )
        var savedFlow: FlowEntity? = null
        var savedSteps: List<FlowStepEntity> = emptyList()

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                FlowEditorSheet(
                    existing = null,
                    sources = sources,
                    initialSourceIds = listOf("s1"),
                    activeEndpointLabel = "PS5 (192.168.1.50:9021)",
                    onDismiss = {},
                    onSave = { f, st ->
                        savedFlow = f
                        savedSteps = st
                    }
                )
            }
        }

        composeRule.onNodeWithText("ShadowMount+").performScrollTo().performClick()
        composeRule.onNodeWithText("2s").performScrollTo().performClick()
        composeRule.onNodeWithText("Create").performClick()

        assertNotNull(savedFlow)
        assertEquals(4, savedSteps.size)
        assertEquals(FlowStepType.WAIT_FOR_PORT.name, savedSteps[0].stepType)
        assertEquals("s1", savedSteps[1].sourceId)
        assertEquals(2000L, savedSteps[2].durationMs)
        assertEquals("s2", savedSteps[3].sourceId)
        assertTrue(savedSteps.all { it.endpointId == null })
    }

    @Test
    fun communityPresetPickerRendersAndSelectsInFossFlavor() {
        if (!BuildConfig.IS_FOSS_FLAVOR) return
        var pickedCount = 0

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                CommunityPresetPickerSheet(
                    initialPackIndex = 0,
                    existingSourceIds = setOf("ps5-kstuff-ng"),
                    onLoadFullPack = { _, _ -> },
                    onAddSelectedSources = { _, list -> pickedCount = list.size },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("kstuff-ng (EchoStretch)").assertIsDisplayed()
        composeRule.onNodeWithText("Added").assertIsDisplayed()
        composeRule.onNodeWithText("ShadowMount+").performClick()
        composeRule.onNodeWithText("Add Selected (1)").performClick()
        assertEquals(1, pickedCount)
    }

    @Test
    fun githubReleasePickerRendersSameTagChangedAlertAndGuardsReplacement() {
        val changed = BinarySourceEntity(
            id = "src-ch",
            name = "Mutated ELF",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "owner/mutated",
            pinnedTag = "v1.0",
            cachedTag = "v1.0",
            sha256Hex = "aaaa1111bbbb2222cccc3333dddd4444",
            latestAvailableTag = "v1.0",
            latestAvailableDownloadUrl = "https://github.com/owner/mutated/releases/download/v1.0/mutated.elf",
            latestAvailableSha256Hex = "ffff9999eeee8888dddd7777cccc6666",
            upstreamStatus = UpstreamSyncStatus.SAME_TAG_BINARY_CHANGED.name
        )
        var accepted = false
        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                GithubReleasePickerSheet(
                    initialRepo = changed.uriOrUrl,
                    initialDisplayName = changed.name,
                    isEditing = true,
                    initialPinnedTag = changed.activeVersionTag,
                    hasLocalCachedCopy = true,
                    editingSource = changed,
                    onFetchReleases = { Result.success(emptyList()) },
                    onPinSelection = { _, _, _, _, _ -> },
                    onAcceptSameTagReplacement = { accepted = true },
                    onDismiss = {}
                )
            }
        }
        composeRule.onNodeWithText("Accept & Replace (v1.0)").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Replace local-only copy?").assertIsDisplayed()
        composeRule.onNodeWithText("Replace").performClick()
        assertTrue(accepted)
    }

    @Test
    fun endpointOctetBadgesAndQrBitmapRender() {
        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                Column {
                    EndpointOctetBadge("192.168.86.131", 9021, TargetProbeStatus.Connected(4L))
                    EndpointOctetBadge("192.168.86.131", 9021, TargetProbeStatus.Checking)
                    EndpointOctetBadge("192.168.86.131", 9021, TargetProbeStatus.NotAnswering("timeout"))
                    EndpointOctetBadge("lab-box.local", 8080, null)
                    PresetPackHelpButton()
                }
            }
        }
        composeRule.onAllNodesWithText("131").onFirst().assertIsDisplayed()
        composeRule.onNodeWithText("LAB").assertIsDisplayed()
        val bmp = QrCodeBitmap.generate("nc 192.168.86.140 9021 < file.bin", sizePx = 128)
        assertNotNull(bmp)
        assertEquals(128, bmp!!.width)
    }

    @Test
    fun incomingShareSheetStreamsAndSaves() {
        var streamedName: String? = null
        var savedToSources = false
        val ep = EndpointEntity(id = "ep-1", name = "PS5", host = "192.168.86.131", port = 9021)

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                IncomingShareSheet(
                    sharedUri = Uri.parse("content://docs/payload.elf"),
                    endpoints = listOf(ep),
                    onStreamNow = { _, name, _ -> streamedName = name },
                    onSaveToSources = { savedToSources = true },
                    onDismiss = {}
                )
            }
        }
        composeRule.onNodeWithText("Save to Sources").performClick()
        assertTrue(savedToSources)
        composeRule.onNodeWithText("Stream Now").performClick()
        assertTrue(!streamedName.isNullOrBlank())
    }

    @Test
    fun presetHelpDialogAndLanDiscoverySheetRenderCleanly() {
        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                PresetPackHelpDialog(onDismiss = {})
                LanDiscoveryBottomSheet(
                    lanStatus = LanConnectionStatus(true, "Wi-Fi", "192.168.86.140", "192.168.86.0/24"),
                    discoveryEngine = LanDiscoveryEngine(),
                    onSelectHost = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.onAllNodesWithText("Preset Packs (.ncng.json)").onFirst().assertIsDisplayed()
        val docsIconBounds = composeRule.onNodeWithTag("preset_help_docs_icon", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val exampleIconBounds = composeRule.onNodeWithTag("preset_help_example_icon", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val docsExtBounds = composeRule.onNodeWithTag("preset_help_docs_external", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val exampleExtBounds = composeRule.onNodeWithTag("preset_help_example_external", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertEquals(docsIconBounds.left, exampleIconBounds.left)
        assertEquals(docsExtBounds.right, exampleExtBounds.right)
        composeRule.onNodeWithText("LAN Discovery").assertIsDisplayed()
        composeRule.onNodeWithText("mDNS Zero-Conf").performClick()
    }

    @Test
    fun importPresetDialogFetchesUrlAndValidatesPastedJson() {
        val sampleJson = """
            {
              "schemaVersion": 1,
              "packName": "Remote Lab Pack",
              "endpoints": [
                { "id": "ep-1", "name": "Receiver", "host": "192.168.1.50", "port": 9021 }
              ],
              "remoteSources": [
                { "id": "s-1", "name": "Debug Probe", "kind": "GITHUB_RELEASE", "repo": "raspberrypi/debugprobe", "assetPattern": "*.elf" }
              ]
            }
        """.trimIndent()
        val fakeFetcher = object : RemoteSourceFetcher {
            override suspend fun fetchLatestGithubRelease(ownerRepo: String, assetPattern: String, etag: String?) =
                GithubReleaseResult.NotModified(null)
            override suspend fun downloadNonExecutableBlob(url: String, destinationFile: java.io.File, onProgress: (Long, Long) -> Unit): DownloadedBlob =
                throw UnsupportedOperationException()
            override suspend fun openRemoteStream(url: String): RemoteStreamHandle =
                throw UnsupportedOperationException()
            override suspend fun fetchTextDocument(url: String, maxBytes: Long): String = sampleJson
        }
        var loaded: PendingPresetImport? = null

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                ImportPresetDialog(
                    fetcher = fakeFetcher,
                    onPickFile = {},
                    onPresetLoaded = { loaded = it },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("Import Preset Pack").assertIsDisplayed()
        composeRule.onNodeWithText("Paste from Clipboard").assertDoesNotExist()
        composeRule.onNodeWithText("HTTPS URL").assertIsDisplayed()
        composeRule.onNodeWithText("Paste JSON").assertIsDisplayed()
        composeRule.onNodeWithText("Pick .ncng.json File").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("https://nc.mewx.org/presets/embedded-elf-demo.ncng.json")
        composeRule.onNodeWithText("Preview & Pick").performClick()
        composeRule.waitUntil(3_000) { loaded != null }
        assertEquals("Remote Lab Pack", loaded?.pack?.packName)
        assertEquals("https://nc.mewx.org/presets/embedded-elf-demo.ncng.json", loaded?.sourceUrl)

        loaded = null
        composeRule.onNodeWithText("Paste JSON").performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement(sampleJson)
        composeRule.onNodeWithText("Preview & Pick").performClick()
        composeRule.waitUntil(3_000) { loaded != null }
        assertEquals("Remote Lab Pack", loaded?.pack?.packName)
        assertNull(loaded?.sourceUrl)
    }

    @Test
    fun presetPackCherryPickSheetSelectsSubsetAndAutoSelectsCompatibleFlow() {
        val raw = """
            {
              "schemaVersion": 1,
              "packName": "Multi-Repo Lab Pack",
              "description": "Contains 5 tools and a flow",
              "endpoints": [
                { "id": "ep-lab", "name": "Lab Box", "host": "192.168.1.50", "port": 9021 }
              ],
              "remoteSources": [
                { "id": "s-1", "name": "Alpha Tool", "kind": "GITHUB_RELEASE", "repo": "demo/alpha" },
                { "id": "s-2", "name": "Beta Tool", "kind": "GITHUB_RELEASE", "repo": "demo/beta" },
                { "id": "s-3", "name": "Gamma Tool", "kind": "GITHUB_RELEASE", "repo": "demo/gamma" },
                { "id": "s-4", "name": "Delta Tool", "kind": "GITHUB_RELEASE", "repo": "demo/delta" },
                { "id": "s-5", "name": "Epsilon Tool", "kind": "GITHUB_RELEASE", "repo": "demo/epsilon" }
              ],
              "flows": [
                {
                  "id": "fl-ab",
                  "name": "Alpha -> Beta Flow",
                  "steps": [
                    { "type": "WAIT_FOR_PORT", "timeoutSec": 20 },
                    { "type": "SEND_SOURCE", "sourceId": "s-1" },
                    { "type": "SEND_SOURCE", "sourceId": "s-2" }
                  ]
                }
              ]
            }
        """.trimIndent()
        val pending = PendingPresetImport(pack = PresetPackCodec.decode(raw).getOrThrow(), rawJson = raw)
        var pickedEp: Set<Int> = emptySet()
        var pickedSrc: Set<Int> = emptySet()
        var pickedFlow: Set<Int> = emptySet()

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                PresetPackCherryPickSheet(
                    pending = pending,
                    existingEndpointIds = emptySet(),
                    existingSourceIds = emptySet(),
                    existingFlowIds = emptySet(),
                    existingMacroIds = emptySet(),
                    hasAnyEndpoints = false,
                    onImportSelected = { ep, src, fl, _ ->
                        pickedEp = ep
                        pickedSrc = src
                        pickedFlow = fl
                    },
                    onImportAll = {},
                    onDismiss = {}
                )
            }
        }

        // Large pack (>4 sources): endpoint auto-checked (1), sources unchecked initially; selecting Alpha & Beta auto-selects compatible flow!
        composeRule.onNodeWithText("Multi-Repo Lab Pack").assertIsDisplayed()
        composeRule.onNodeWithText("Alpha Tool").performClick()
        composeRule.onNodeWithText("Beta Tool").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Import Selected (4)").assertIsEnabled().performClick()

        assertEquals(setOf(0), pickedEp)
        assertEquals(setOf(0, 1), pickedSrc)
        assertEquals(setOf(0), pickedFlow)
    }

    @Test
    fun deletePresetDialogInvokesEntryOnlyAndCascadeCallbacks() {
        var deletedWithItems: Boolean? = null
        val entity = SavedPresetPackEntity(
            id = "p-1",
            name = "My Saved Lab",
            rawJson = "{}",
            sourceIdsCsv = "s-1,s-2"
        )

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                DeletePresetDialog(
                    pack = entity,
                    linkedItemsInLibraryCount = 2,
                    onDeleteEntryOnly = { deletedWithItems = false },
                    onDeleteWithItems = { deletedWithItems = true },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("Delete Preset & Items (2)").performClick()
        assertEquals(true, deletedWithItems)
        composeRule.onNodeWithText("Remove Preset Only").performClick()
        assertEquals(false, deletedWithItems)
    }

    @Test
    fun savePresetDialogValidatesAndInvokesCallback() {
        var savedName: String? = null

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                SavePresetDialog(
                    endpointsCount = 1,
                    portableSourcesCount = 2,
                    flowsCount = 1,
                    macrosCount = 0,
                    onSave = { name, _ -> savedName = name },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("Preset Name").performTextReplacement("Home Lab")
        composeRule.onNodeWithText("Save").performClick()
        assertEquals("Home Lab", savedName)
    }

    @Test
    fun presetPackCherryPickSheetAllowsZeroSelectionPureSaveAndMatchesNarrowedManualSources() {
        val largePackRaw = """
            {
              "schemaVersion": 1,
              "packName": "Large Remote Pack",
              "remoteSources": [
                { "id": "p-1", "name": "Alpha", "kind": "GITHUB_RELEASE", "repo": "demo/alpha", "assetPattern": "*alpha*.elf" },
                { "id": "p-2", "name": "Beta", "kind": "GITHUB_RELEASE", "repo": "demo/beta", "assetPattern": "*beta*.elf" },
                { "id": "p-3", "name": "Gamma", "kind": "GITHUB_RELEASE", "repo": "demo/gamma", "assetPattern": "*gamma*.elf" },
                { "id": "p-4", "name": "Delta", "kind": "GITHUB_RELEASE", "repo": "demo/delta", "assetPattern": "*delta*.elf" },
                { "id": "p-5", "name": "Epsilon", "kind": "GITHUB_RELEASE", "repo": "demo/epsilon", "assetPattern": "*epsilon*.elf" }
              ]
            }
        """.trimIndent()
        val largePending = PendingPresetImport(
            pack = PresetPackCodec.decode(largePackRaw).getOrThrow(),
            rawJson = largePackRaw,
            sourceUrl = "https://nc.mewx.org/presets/large.ncng.json"
        )
        // Manually added Alpha with narrowed concrete filename (should match *alpha*.elf and display Added!)
        val manualAlpha = BinarySourceEntity(
            id = "remote-manual-alpha",
            name = "My Alpha",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "demo/alpha",
            assetPattern = "alpha.elf",
            resolvedFileName = "alpha.elf"
        )
        var savedOnlyCount = 0

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                PresetPackCherryPickSheet(
                    pending = largePending,
                    existingSources = listOf(manualAlpha),
                    hasAnyEndpoints = true,
                    onImportSelected = { _, _, _, _ -> },
                    onImportAll = {},
                    onSavePresetOnly = { savedOnlyCount++ },
                    onDismiss = {}
                )
            }
        }

        // Large pack starts with 0 selected -> primary button is ENABLED as "Save Preset Only"
        composeRule.onNodeWithText("Added").assertIsDisplayed()
        composeRule.onNodeWithText("Save Preset Only").assertIsDisplayed().assertIsEnabled().performClick()
        assertEquals(1, savedOnlyCount)
    }

    @Test
    fun presetPackCherryPickSheetShowsSecondarySaveOnlyForAutoSelectedSmallPack() {
        val smallPackRaw = """
            {
              "schemaVersion": 1,
              "packName": "Small Lab Pack",
              "remoteSources": [
                { "id": "s-1", "name": "One", "kind": "GITHUB_RELEASE", "repo": "demo/one", "assetPattern": "*.elf" },
                { "id": "s-2", "name": "Two", "kind": "GITHUB_RELEASE", "repo": "demo/two", "assetPattern": "*.elf" }
              ]
            }
        """.trimIndent()
        val pending = PendingPresetImport(
            pack = PresetPackCodec.decode(smallPackRaw).getOrThrow(),
            rawJson = smallPackRaw,
            sourceUrl = "https://nc.mewx.org/presets/small.ncng.json"
        )
        var savedOnlyCount = 0

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.DARK, themeStyle = AppThemeStyle.DEEP_COBALT) {
                PresetPackCherryPickSheet(
                    pending = pending,
                    hasAnyEndpoints = true,
                    onImportSelected = { _, _, _, _ -> },
                    onImportAll = {},
                    onSavePresetOnly = { savedOnlyCount++ },
                    onDismiss = {}
                )
            }
        }

        // Small pack auto-selects 2 sources -> primary button is Import Selected (2), AND 1-tap skip-items button works
        composeRule.onNodeWithText("Import Selected (2)").assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithText("Save preset only (import items later)").assertIsDisplayed().performClick()
        assertEquals(1, savedOnlyCount)
    }

    @Test
    fun communityPresetPickerSupportsPureSaveWithCanonicalUrlInFossFlavor() {
        if (!BuildConfig.IS_FOSS_FLAVOR) return
        var savedPackName: String? = null
        var savedUrl: String? = null

        composeRule.setContent {
            NetcatNgTheme(darkModePreference = DarkModePreference.LIGHT, themeStyle = AppThemeStyle.DEEP_COBALT) {
                CommunityPresetPickerSheet(
                    initialPackIndex = 0,
                    onLoadFullPack = { _, _ -> },
                    onAddSelectedSources = { _, _ -> },
                    onSavePresetOnly = { _, name, url ->
                        savedPackName = name
                        savedUrl = url
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("Save Preset Only").assertIsDisplayed().assertIsEnabled().performClick()
        assertNotNull(savedPackName)
        assertEquals("https://nc.mewx.org/presets/ps5-core.ncng.json", savedUrl)
    }
}
