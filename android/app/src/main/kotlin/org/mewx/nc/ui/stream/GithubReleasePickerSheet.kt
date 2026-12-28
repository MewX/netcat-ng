package org.mewx.nc.ui.stream

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.mewx.nc.R
import org.mewx.nc.data.AssetSelectionPromptReason
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.engine.DefaultRemoteSourceFetcher
import org.mewx.nc.engine.GithubAssetInfo
import org.mewx.nc.engine.GithubReleaseSummary
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.ui.theme.LocalNetcatExtendedColors
import org.mewx.nc.ui.theme.MonoTelemetryStyle

internal data class PartitionedReleaseAssets(
    val primaryAssets: List<GithubAssetInfo>,
    val otherAssets: List<GithubAssetInfo>,
    val isElfOnlyPrimary: Boolean
)

/**
 * Partitions a release's files so `.elf` builds appear first by default and all non-`.elf`
 * files (`.sha256`, `.zip`, `.txt`, `.bin`, etc.) stay hidden behind a manual expand toggle.
 * If a release contains zero `.elf` files (e.g. `.bin`-only repos), runnable payload binaries
 * are shown by default and sidecar files remain hidden.
 */
internal fun partitionReleaseAssets(allAssets: List<GithubAssetInfo>): PartitionedReleaseAssets {
    val sortByCanonicalName = compareBy<GithubAssetInfo>({ it.name.length }, { it.name.lowercase() })
    val elfAssets = allAssets
        .filter { DefaultRemoteSourceFetcher.isElfAsset(it.name) }
        .sortedWith(sortByCanonicalName)
    if (elfAssets.isNotEmpty()) {
        val others = allAssets
            .filterNot { DefaultRemoteSourceFetcher.isElfAsset(it.name) }
            .sortedBy { it.name.lowercase() }
        return PartitionedReleaseAssets(
            primaryAssets = elfAssets,
            otherAssets = others,
            isElfOnlyPrimary = true
        )
    }

    val runnableAssets = allAssets
        .filter { DefaultRemoteSourceFetcher.isRunnablePayloadAsset(it.name) }
        .sortedWith(sortByCanonicalName)
    if (runnableAssets.isNotEmpty()) {
        val others = allAssets
            .filterNot { DefaultRemoteSourceFetcher.isRunnablePayloadAsset(it.name) }
            .sortedBy { it.name.lowercase() }
        return PartitionedReleaseAssets(
            primaryAssets = runnableAssets,
            otherAssets = others,
            isElfOnlyPrimary = false
        )
    }

    return PartitionedReleaseAssets(
        primaryAssets = allAssets.sortedBy { it.name.lowercase() },
        otherAssets = emptyList(),
        isElfOnlyPrimary = false
    )
}

/**
 * Interactive visual release & asset picker for GitHub and Forgejo/Gitea repositories.
 *
 * Key UX guarantees:
 * - Default-shows `.elf` assets only; all other release files stay collapsed until manually expanded.
 * - Renders GitHub / Forgejo release notes directly inside the sheet (auto-expanded on multi-file
 *   releases and upgrade transitions so firmware / build tables are immediately visible).
 * - Forces explicit asset selection whenever a release contains multiple payload files (zero
 *   silent first-item auto-pick) unless matching the user's already-pinned tag & filename.
 * - Auto-selects and scrolls to the currently pinned release & asset when editing a pinned source.
 * - Sticky bottom bar with explicit Cancel + smart Save / Pin & Download CTA; implicit dismiss
 *   (swipe-down / scrim / Back) auto-saves valid Display Name & Repo URL edits unless Cancel is tapped.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GithubReleasePickerSheet(
    initialRepo: String = "",
    initialDisplayName: String = "",
    autoFetchOnOpen: Boolean = false,
    isEditing: Boolean = false,
    initialPinnedTag: String? = null,
    initialResolvedFileName: String? = null,
    hasLocalCachedCopy: Boolean = false,
    preloadedReleases: List<GithubReleaseSummary>? = null,
    initialFocusTag: String? = null,
    promptReason: AssetSelectionPromptReason? = null,
    onFetchReleases: suspend (repoSpec: String) -> Result<List<GithubReleaseSummary>>,
    onPinSelection: (
        displayName: String,
        canonicalRepo: String,
        releaseTag: String,
        asset: GithubAssetInfo,
        suggestedPattern: String
    ) -> Unit,
    onSaveMetadataOnly: (displayName: String, canonicalRepo: String?) -> Unit = { _, _ -> },
    onOpenReleaseUrl: ((String) -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val extended = LocalNetcatExtendedColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val releaseRowState = rememberLazyListState()
    val bodyScrollState = rememberScrollState()

    val initialCanonicalRepo = remember(initialRepo) {
        runCatching { DefaultRemoteSourceFetcher.parseRepoSpec(initialRepo).canonicalId }
            .getOrDefault(initialRepo.trim())
    }

    var repoInput by remember(initialRepo) { mutableStateOf(initialRepo) }
    var displayName by remember(initialDisplayName) { mutableStateOf(initialDisplayName) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var releases by remember { mutableStateOf<List<GithubReleaseSummary>>(emptyList()) }
    var selectedRelease by remember { mutableStateOf<GithubReleaseSummary?>(null) }
    var selectedAsset by remember { mutableStateOf<GithubAssetInfo?>(null) }
    var canonicalRepo by remember(initialCanonicalRepo) { mutableStateOf(initialCanonicalRepo) }
    var showOtherFiles by remember { mutableStateOf(false) }
    var notesExpanded by remember { mutableStateOf(false) }
    var explicitlyCancelled by remember { mutableStateOf(false) }

    fun selectReleaseWithRules(
        rel: GithubReleaseSummary,
        allowPinnedMatch: Boolean
    ) {
        selectedRelease = rel
        val partitioned = partitionReleaseAssets(rel.allAssets)
        val matchesPinnedTag = allowPinnedMatch &&
            !initialPinnedTag.isNullOrBlank() &&
            rel.tagName == initialPinnedTag
        val pinnedFile = initialResolvedFileName?.trim().orEmpty()

        val pinnedMatch = if (matchesPinnedTag && pinnedFile.isNotBlank()) {
            rel.allAssets.firstOrNull { it.name.equals(pinnedFile, ignoreCase = true) }
        } else {
            null
        }

        if (pinnedMatch != null) {
            selectedAsset = pinnedMatch
            // Auto-expand other files ONLY when the already-pinned asset is a non-primary file
            showOtherFiles = partitioned.otherAssets.any { it.downloadUrl == pinnedMatch.downloadUrl }
        } else if (partitioned.primaryAssets.size == 1) {
            selectedAsset = partitioned.primaryAssets.first()
            showOtherFiles = false
        } else {
            // Multiple runnable payloads (or zero primary files): NEVER silently auto-pick!
            selectedAsset = null
            showOtherFiles = partitioned.primaryAssets.isEmpty() && partitioned.otherAssets.isNotEmpty()
        }

        // Auto-expand release notes when multiple payloads exist or an upgrade prompt was triggered
        notesExpanded = partitioned.primaryAssets.size > 1 || promptReason != null
    }

    fun applyLoadedReleases(list: List<GithubReleaseSummary>, repoId: String) {
        releases = list
        if (list.isEmpty()) {
            selectedRelease = null
            selectedAsset = null
            errorMsg = "No public releases found for $repoId"
            return
        }
        errorMsg = null

        val targetIndex = when {
            !initialFocusTag.isNullOrBlank() ->
                list.indexOfFirst { it.tagName == initialFocusTag }
            !initialPinnedTag.isNullOrBlank() ->
                list.indexOfFirst { it.tagName == initialPinnedTag }
            else -> -1
        }.takeIf { it >= 0 }
            ?: list.indexOfFirst { rel ->
                rel.allAssets.any { DefaultRemoteSourceFetcher.isElfAsset(it.name) }
            }.takeIf { it >= 0 }
            ?: list.indexOfFirst { rel ->
                rel.allAssets.any { DefaultRemoteSourceFetcher.isRunnablePayloadAsset(it.name) }
            }.takeIf { it >= 0 }
            ?: 0

        val chosen = list[targetIndex]
        val forceInteractiveUpgrade = !initialFocusTag.isNullOrBlank() && promptReason != null
        selectReleaseWithRules(chosen, allowPinnedMatch = !forceInteractiveUpgrade)

        if (targetIndex > 0) {
            scope.launch {
                runCatching { releaseRowState.animateScrollToItem(targetIndex) }
            }
        }
    }

    fun triggerFetch() {
        val parsed = runCatching { DefaultRemoteSourceFetcher.parseRepoSpec(repoInput) }
        parsed.fold(
            onFailure = { errorMsg = it.message ?: "Invalid repository" },
            onSuccess = { spec ->
                canonicalRepo = spec.canonicalId
                if (displayName.isBlank()) displayName = spec.repo
                errorMsg = null
                loading = true
                scope.launch {
                    onFetchReleases(spec.canonicalId).fold(
                        onSuccess = { list ->
                            loading = false
                            applyLoadedReleases(list, spec.canonicalId)
                        },
                        onFailure = { err ->
                            loading = false
                            errorMsg = err.message ?: err.javaClass.simpleName
                        }
                    )
                }
            }
        )
    }

    LaunchedEffect(preloadedReleases, autoFetchOnOpen, initialRepo) {
        if (!preloadedReleases.isNullOrEmpty()) {
            val spec = runCatching { DefaultRemoteSourceFetcher.parseRepoSpec(initialRepo) }.getOrNull()
            if (spec != null) {
                canonicalRepo = spec.canonicalId
                if (displayName.isBlank()) displayName = spec.repo
            }
            applyLoadedReleases(preloadedReleases, canonicalRepo.ifBlank { initialRepo })
        } else if (autoFetchOnOpen && initialRepo.isNotBlank()) {
            triggerFetch()
        }
    }

    val cleanDisplayName = displayName.trim()
    val parsedRepoForSave = remember(repoInput) {
        runCatching { DefaultRemoteSourceFetcher.parseRepoSpec(repoInput).canonicalId }.getOrNull()
    }
    val nameChanged = isEditing && cleanDisplayName.isNotBlank() && cleanDisplayName != initialDisplayName.trim()
    val repoChanged = isEditing &&
        parsedRepoForSave != null &&
        initialRepo.isNotBlank() &&
        !DefaultRemoteSourceFetcher.isSameRepo(initialRepo, parsedRepoForSave)
    val metadataChanged = nameChanged || repoChanged

    val activeRel = selectedRelease
    val partitioned = remember(activeRel) {
        if (activeRel != null) partitionReleaseAssets(activeRel.allAssets)
        else PartitionedReleaseAssets(emptyList(), emptyList(), isElfOnlyPrimary = true)
    }

    val isSameAsPinned = isEditing &&
        hasLocalCachedCopy &&
        !repoChanged &&
        activeRel != null &&
        selectedAsset != null &&
        !initialPinnedTag.isNullOrBlank() &&
        activeRel.tagName == initialPinnedTag &&
        !initialResolvedFileName.isNullOrBlank() &&
        selectedAsset?.name.equals(initialResolvedFileName, ignoreCase = true)

    val needsExplicitAssetPick = activeRel != null &&
        selectedAsset == null &&
        partitioned.primaryAssets.size > 1

    val saveMetadataOnlyMode = isEditing && (
        isSameAsPinned ||
            (metadataChanged && releases.isEmpty() && !loading)
        )

    fun handleImplicitDismiss() {
        if (!explicitlyCancelled && isEditing && metadataChanged) {
            onSaveMetadataOnly(
                cleanDisplayName.ifBlank { initialDisplayName },
                parsedRepoForSave.takeIf { repoChanged }
            )
        } else {
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = { handleImplicitDismiss() },
        sheetState = sheetState
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Scrollable body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(bodyScrollState)
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(
                        if (isEditing) R.string.github_picker_edit_title else R.string.github_picker_title
                    ),
                    style = MaterialTheme.typography.titleLarge
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = repoInput,
                        onValueChange = { repoInput = it; errorMsg = null },
                        label = { Text(stringResource(R.string.stream_github_hint)) },
                        singleLine = true,
                        enabled = !loading,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = !loading && repoInput.isNotBlank(),
                        onClick = { triggerFetch() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        if (loading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text(stringResource(R.string.github_picker_fetch))
                        }
                    }
                }

                // Always show Display Name when editing (works even offline or while releases load!)
                if (isEditing || releases.isNotEmpty()) {
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text(stringResource(R.string.stream_display_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                errorMsg?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (releases.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.github_picker_select_release),
                        style = MaterialTheme.typography.labelLarge
                    )

                    if (!initialPinnedTag.isNullOrBlank() && releases.none { it.tagName == initialPinnedTag }) {
                        Text(
                            text = stringResource(R.string.github_picker_pinned_not_in_list, initialPinnedTag),
                            style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    LazyRow(
                        state = releaseRowState,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(releases, key = { it.tagName }) { rel ->
                            val isSel = selectedRelease?.tagName == rel.tagName
                            val isPinnedChip = !initialPinnedTag.isNullOrBlank() && rel.tagName == initialPinnedTag
                            AssistChip(
                                onClick = {
                                    selectReleaseWithRules(rel, allowPinnedMatch = true)
                                },
                                leadingIcon = if (isPinnedChip) {
                                    {
                                        Icon(
                                            Icons.Rounded.PushPin,
                                            contentDescription = stringResource(R.string.github_picker_pinned_badge),
                                            modifier = Modifier.size(15.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                } else {
                                    null
                                },
                                label = {
                                    Text(
                                        text = if (rel.prerelease) "${rel.tagName} (pre)" else rel.tagName,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                border = BorderStroke(
                                    if (isSel) 1.5.dp else 1.dp,
                                    if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                )
                            )
                        }
                    }

                    if (activeRel != null) {
                        // Release Notes Panel (auto-expanded for multi-asset releases & upgrades)
                        if (activeRel.releaseNotes.isNotBlank()) {
                            ReleaseNotesCard(
                                release = activeRel,
                                expanded = notesExpanded,
                                onToggleExpand = { notesExpanded = !notesExpanded },
                                onOpenInBrowser = onOpenReleaseUrl?.takeIf { activeRel.htmlUrl.isNotBlank() }?.let { opener ->
                                    { opener(activeRel.htmlUrl) }
                                }
                            )
                        }

                        // Multi-payload / Upgrade consolidation notice banner
                        val showConsolidatedNotice = promptReason == AssetSelectionPromptReason.UPGRADE_ASSET_CONSOLIDATED &&
                            partitioned.primaryAssets.size == 1 &&
                            !initialResolvedFileName.isNullOrBlank()
                        val showMultiAssetNotice = partitioned.primaryAssets.size > 1

                        if (showConsolidatedNotice) {
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.github_picker_consolidated_notice,
                                            activeRel.tagName,
                                            initialResolvedFileName.orEmpty()
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        } else if (showMultiAssetNotice) {
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = extended.warning.copy(alpha = 0.14f)
                                ),
                                border = BorderStroke(1.dp, extended.warning.copy(alpha = 0.55f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = extended.warning,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.github_picker_multi_asset_notice,
                                            partitioned.primaryAssets.size
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        // Asset list section header
                        Text(
                            text = if (partitioned.isElfOnlyPrimary) {
                                stringResource(R.string.github_picker_select_elf_asset)
                            } else {
                                stringResource(R.string.github_picker_select_asset)
                            },
                            style = MaterialTheme.typography.labelLarge
                        )

                        if (partitioned.primaryAssets.isEmpty() && partitioned.otherAssets.isEmpty()) {
                            Text(
                                text = stringResource(R.string.github_picker_no_assets),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                partitioned.primaryAssets.forEach { asset ->
                                    val isSel = selectedAsset?.downloadUrl == asset.downloadUrl
                                    val isCurrentlyPinnedAsset = !initialPinnedTag.isNullOrBlank() &&
                                        activeRel.tagName == initialPinnedTag &&
                                        asset.name.equals(initialResolvedFileName, ignoreCase = true)
                                    val isPreviouslyUsedName = !isCurrentlyPinnedAsset &&
                                        !initialResolvedFileName.isNullOrBlank() &&
                                        asset.name.equals(initialResolvedFileName, ignoreCase = true)
                                    ReleaseAssetRowCard(
                                        asset = asset,
                                        selected = isSel,
                                        badgeText = when {
                                            isCurrentlyPinnedAsset -> stringResource(R.string.github_picker_pinned_badge)
                                            isPreviouslyUsedName -> stringResource(R.string.github_picker_previous_name_badge)
                                            else -> null
                                        },
                                        onClick = { selectedAsset = asset }
                                    )
                                }

                                // Other non-ELF release files collapsed by default!
                                if (partitioned.otherAssets.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showOtherFiles = !showOtherFiles }
                                            .padding(vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (showOtherFiles) R.string.github_picker_hide_other_files
                                                else R.string.github_picker_show_other_files,
                                                partitioned.otherAssets.size
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Icon(
                                            imageVector = if (showOtherFiles) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    if (showOtherFiles) {
                                        partitioned.otherAssets.forEach { asset ->
                                            val isSel = selectedAsset?.downloadUrl == asset.downloadUrl
                                            val isCurrentlyPinnedAsset = !initialPinnedTag.isNullOrBlank() &&
                                                activeRel.tagName == initialPinnedTag &&
                                                asset.name.equals(initialResolvedFileName, ignoreCase = true)
                                            ReleaseAssetRowCard(
                                                asset = asset,
                                                selected = isSel,
                                                badgeText = if (isCurrentlyPinnedAsset) {
                                                    stringResource(R.string.github_picker_pinned_badge)
                                                } else {
                                                    null
                                                },
                                                onClick = { selectedAsset = asset }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (!loading) {
                    Text(
                        text = stringResource(R.string.stream_remote_disclaimer),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Sticky bottom action bar: explicit Cancel + context-aware Save / Pin & Download
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        explicitlyCancelled = true
                        (onCancel ?: onDismiss)()
                    },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
                }

                if (saveMetadataOnlyMode) {
                    Button(
                        enabled = cleanDisplayName.isNotBlank(),
                        onClick = {
                            onSaveMetadataOnly(
                                cleanDisplayName,
                                parsedRepoForSave.takeIf { repoChanged }
                            )
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (metadataChanged) R.string.action_save else R.string.action_done
                            ),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                } else {
                    val canPin = selectedRelease != null && selectedAsset != null && canonicalRepo.isNotBlank()
                    val ctaLabel = when {
                        needsExplicitAssetPick -> stringResource(R.string.github_picker_select_file_cta)
                        isEditing -> stringResource(R.string.github_picker_pin_and_download)
                        else -> stringResource(R.string.github_picker_pin_and_add)
                    }
                    Button(
                        enabled = canPin,
                        onClick = {
                            val rel = selectedRelease ?: return@Button
                            val asset = selectedAsset ?: return@Button
                            val label = cleanDisplayName.ifBlank { asset.name.substringBeforeLast('.') }
                            val pattern = DefaultRemoteSourceFetcher.suggestAssetPattern(asset.name)
                            onPinSelection(label, canonicalRepo, rel.tagName, asset, pattern)
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(ctaLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReleaseNotesCard(
    release: GithubReleaseSummary,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onOpenInBrowser: (() -> Unit)?
) {
    val headingColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val codeColor = MaterialTheme.colorScheme.onSurface
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    val formattedNotes = remember(release.releaseNotes, headingColor, codeBg, codeColor, mutedColor) {
        ReleaseNotesFormatter.toAnnotatedString(
            raw = release.releaseNotes,
            headingColor = headingColor,
            codeBackground = codeBg,
            codeColor = codeColor,
            mutedColor = mutedColor
        )
    }
    var showFullHeight by remember(release.tagName) { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Rounded.Description,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    val dateShort = release.publishedAt.take(10).takeIf { it.length == 10 }
                    Text(
                        text = buildString {
                            append(stringResource(R.string.github_picker_release_notes))
                            if (dateShort != null) append(" • $dateShort")
                        },
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (onOpenInBrowser != null) {
                    TextButton(
                        onClick = onOpenInBrowser,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = stringResource(R.string.action_view_project),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                val notesScroll = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .let { mod ->
                            if (showFullHeight) mod else mod.heightIn(max = 190.dp).verticalScroll(notesScroll)
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = formattedNotes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (formattedNotes.length > 260) {
                    TextButton(
                        onClick = { showFullHeight = !showFullHeight },
                        modifier = Modifier
                            .align(Alignment.End)
                            .padding(end = 6.dp, bottom = 2.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (showFullHeight) R.string.github_picker_show_less
                                else R.string.github_picker_show_more
                            ),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            } else {
                Text(
                    text = formattedNotes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clickable(onClick = onToggleExpand)
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun ReleaseAssetRowCard(
    asset: GithubAssetInfo,
    selected: Boolean,
    badgeText: String?,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.surfaceContainerHigh
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            }
        ),
        border = BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = asset.name,
                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodyMedium),
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!badgeText.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                if (asset.size > 0) {
                    Text(
                        text = HexCodec.formatBytesReadable(asset.size),
                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (selected) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

/**
 * Non-destructive Version & Update Dialog for a GitHub / Forgejo binary source.
 * Clearly shows the user's pinned version, any newly detected version (without overwriting),
 * and provides explicit actions: Update Now, Keep Current, Roll Back, Check for Updates, or Browse All Releases.
 */
@Composable
fun SourceVersionDialog(
    source: BinarySourceEntity,
    busy: Boolean,
    onCheckUpdates: () -> Unit,
    onApplyUpdate: () -> Unit,
    onRollback: () -> Unit,
    onExportLocalBackup: () -> Unit,
    onTrustTransferredRepo: () -> Unit,
    onRepointRepository: (String) -> Unit,
    onBrowseAllReleases: () -> Unit,
    onDismiss: () -> Unit
) {
    val extended = LocalNetcatExtendedColors.current
    val currentTag = source.activeVersionTag
    val redirected = source.redirectedRepo
    val statusDetail = source.upstreamStatusDetail
    val hasLocalFile = remember(source.cachedBlobPath) {
        source.cachedBlobPath?.let { java.io.File(it) }?.let { it.isFile && it.length() > 0L } == true
    }
    var showRepointEditor by remember(source.id) { mutableStateOf(false) }
    var repointInput by remember(source.id, source.uriOrUrl) { mutableStateOf(source.uriOrUrl) }
    val repointValid = remember(repointInput) {
        repointInput.isNotBlank() && runCatching { DefaultRemoteSourceFetcher.normalizeOwnerRepo(repointInput) }.isSuccess
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(source.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = source.uriOrUrl,
                    style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (currentTag != null) {
                        stringResource(R.string.version_current, currentTag)
                    } else {
                        stringResource(R.string.version_badge_unpinned)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )

                if (source.resolvedFileName.isNotBlank()) {
                    Text(
                        text = buildString {
                            append(source.resolvedFileName)
                            if (source.sizeBytes > 0) append(" • ${HexCodec.formatBytesReadable(source.sizeBytes)}")
                        },
                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                source.sha256Hex?.let { sha ->
                    Text(
                        text = "SHA-256: ${sha.take(18)}…",
                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                        color = extended.online
                    )
                }

                val latestTag = source.latestAvailableTag

                // 0) Repository Ownership Transfer / Rename Guard (HIGH-RISK supply-chain card!)
                if (source.isRepoTransferred && !redirected.isNullOrBlank()) {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(
                                    Icons.Rounded.SwapHoriz,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.version_badge_transferred, redirected),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            Text(
                                text = stringResource(
                                    if (hasLocalFile) R.string.version_transferred_notice_cached
                                    else R.string.version_transferred_notice_nocache,
                                    source.uriOrUrl,
                                    redirected
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Button(
                                enabled = !busy,
                                onClick = onTrustTransferredRepo,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                )
                            ) {
                                Text(stringResource(R.string.version_trust_migrate, redirected))
                            }
                        }
                    }
                } else if (source.isSameTagBinaryChanged && currentTag != null) {
                    // 1) Same-Tag Binary Mutation Warning (Amber/Error distinct card with side-by-side SHA-256 diff)
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(
                                    Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.version_badge_changed, currentTag),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            Text(
                                text = stringResource(R.string.version_changed_notice, currentTag),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            val localDesc = buildString {
                                source.sha256Hex?.let { append(it.take(14)).append("…") }
                                if (source.sizeBytes > 0) append(" (${HexCodec.formatBytesReadable(source.sizeBytes)})")
                            }.ifBlank { "—" }
                            val remoteDesc = buildString {
                                source.latestAvailableSha256Hex?.let { append(it.take(14)).append("…") }
                                    ?: source.latestAvailableUpdatedAt?.take(10)?.let { append(it) }
                                if (source.latestAvailableSizeBytes > 0) {
                                    append(" (${HexCodec.formatBytesReadable(source.latestAvailableSizeBytes)})")
                                }
                            }.ifBlank { "—" }
                            Text(
                                text = stringResource(R.string.version_local_hash_label, localDesc),
                                style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = stringResource(R.string.version_remote_hash_label, remoteDesc),
                                style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            if (!source.latestAvailableDownloadUrl.isNullOrBlank()) {
                                Button(
                                    enabled = !busy,
                                    onClick = onApplyUpdate,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    )
                                ) {
                                    Text(stringResource(R.string.version_accept_replace, currentTag))
                                }
                            }
                        }
                    }
                } else if (source.isUpstreamUnavailable) {
                    // 2) Upstream Deleted (404 / yanked) OR DMCA / Legal Block (HTTP 451) — handles BOTH cached & uncached!
                    val isDmca = source.isUpstreamDmcaBlocked
                    val cardBg = if (hasLocalFile) {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    }
                    val accent = if (hasLocalFile) extended.warning else MaterialTheme.colorScheme.error
                    val bodyColor = if (hasLocalFile) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onErrorContainer
                    val titleRes = when {
                        isDmca && hasLocalFile -> R.string.version_badge_dmca_local
                        isDmca -> R.string.version_badge_dmca_nocache
                        hasLocalFile -> R.string.version_badge_removed
                        else -> R.string.version_badge_removed_nocache
                    }
                    val targetLabel = currentTag ?: source.uriOrUrl
                    val bodyText = when {
                        isDmca && hasLocalFile -> stringResource(R.string.version_dmca_notice_cached, targetLabel)
                        isDmca -> stringResource(R.string.version_dmca_notice_nocache, source.uriOrUrl)
                        hasLocalFile -> stringResource(R.string.version_removed_notice, targetLabel)
                        else -> stringResource(R.string.version_removed_notice_nocache, source.uriOrUrl)
                    }
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = cardBg),
                        border = BorderStroke(1.dp, accent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(
                                    Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(titleRes),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = accent
                                )
                            }
                            Text(
                                text = bodyText,
                                style = MaterialTheme.typography.bodySmall,
                                color = bodyColor
                            )
                            if (!statusDetail.isNullOrBlank()) {
                                Text(
                                    text = statusDetail,
                                    style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                                    color = bodyColor.copy(alpha = 0.8f)
                                )
                            }
                            if (latestTag != null && latestTag != currentTag && !source.latestAvailableDownloadUrl.isNullOrBlank()) {
                                Button(
                                    enabled = !busy,
                                    onClick = onApplyUpdate,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                ) {
                                    Text(stringResource(R.string.version_update_now, latestTag))
                                }
                            }
                        }
                    }
                } else if (source.hasPendingUpdate && latestTag != null && currentTag != null) {
                    // 3) Normal Newer Release Available Notice (v1.8 -> v1.9)
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.version_latest_notice, latestTag, currentTag),
                                style = MaterialTheme.typography.bodySmall
                            )
                            source.latestAvailableFileName?.takeIf { it.isNotBlank() }?.let { nextFile ->
                                Text(
                                    text = nextFile,
                                    style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Button(
                                enabled = !busy,
                                onClick = onApplyUpdate,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            ) {
                                Text(stringResource(R.string.version_update_now, latestTag))
                            }
                        }
                    }
                }

                if (source.canRollback && source.previousTag != null) {
                    val prevSha = source.previousSha256Hex
                    val prevLabel = buildString {
                        append(source.previousTag)
                        if (source.previousTag == currentTag && !prevSha.isNullOrBlank()) {
                            append(" (${prevSha.take(8)})")
                        }
                    }
                    OutlinedButton(
                        enabled = !busy,
                        onClick = onRollback,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.version_rollback, prevLabel))
                    }
                }

                if (hasLocalFile) {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = onExportLocalBackup,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.version_export_backup))
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        enabled = !busy,
                        onClick = onCheckUpdates,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.version_check_updates), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                OutlinedButton(
                    enabled = !busy,
                    onClick = onBrowseAllReleases,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.version_switch_other))
                }

                // Inline repository URL editor (e.g. switch to a trusted fork/mirror after 404/DMCA/transfer)
                if (!showRepointEditor) {
                    TextButton(
                        enabled = !busy,
                        onClick = { showRepointEditor = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.version_change_repo))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = repointInput,
                            onValueChange = { repointInput = it },
                            label = { Text(stringResource(R.string.version_change_repo_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            TextButton(
                                onClick = {
                                    repointInput = source.uriOrUrl
                                    showRepointEditor = false
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.action_cancel))
                            }
                            Button(
                                enabled = !busy && repointValid,
                                onClick = {
                                    onRepointRepository(repointInput.trim())
                                    showRepointEditor = false
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.action_save))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    if (currentTag != null && (source.hasPendingUpdate || source.isUpstreamUnavailable || source.isRepoTransferred)) {
                        stringResource(R.string.version_keep_current, currentTag)
                    } else {
                        stringResource(R.string.action_close)
                    }
                )
            }
        }
    )
}
