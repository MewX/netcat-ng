package org.mewx.nc.ui.stream

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.engine.DefaultRemoteSourceFetcher
import org.mewx.nc.engine.GithubAssetInfo
import org.mewx.nc.engine.GithubReleaseSummary
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.ui.theme.LocalNetcatExtendedColors
import org.mewx.nc.ui.theme.MonoTelemetryStyle

/**
 * Two-step visual release & asset picker for GitHub and Forgejo/Gitea repositories.
 * Eliminates manual glob wildcard guesswork: paste `owner/repo` or URL, inspect real releases,
 * pick exact version tag + exact `.elf` / `.bin` asset, and pin it cleanly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GithubReleasePickerSheet(
    initialRepo: String = "",
    initialDisplayName: String = "",
    autoFetchOnOpen: Boolean = false,
    onFetchReleases: suspend (repoSpec: String) -> Result<List<GithubReleaseSummary>>,
    onPinSelection: (
        displayName: String,
        canonicalRepo: String,
        releaseTag: String,
        asset: GithubAssetInfo,
        suggestedPattern: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var repoInput by remember { mutableStateOf(initialRepo) }
    var displayName by remember { mutableStateOf(initialDisplayName) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var releases by remember { mutableStateOf<List<GithubReleaseSummary>>(emptyList()) }
    var selectedRelease by remember { mutableStateOf<GithubReleaseSummary?>(null) }
    var selectedAsset by remember { mutableStateOf<GithubAssetInfo?>(null) }
    var canonicalRepo by remember { mutableStateOf("") }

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
                            releases = list
                            if (list.isEmpty()) {
                                errorMsg = "No public releases found for ${spec.canonicalId}"
                            } else {
                                val preferredRel = list.firstOrNull { rel ->
                                    rel.allAssets.any { isBinaryAsset(it.name) }
                                } ?: list.first()
                                selectedRelease = preferredRel
                                selectedAsset = preferredRel.allAssets.firstOrNull { it.name.endsWith(".elf", true) }
                                    ?: preferredRel.allAssets.firstOrNull { it.name.endsWith(".bin", true) }
                                    ?: preferredRel.allAssets.firstOrNull()
                            }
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

    LaunchedEffect(autoFetchOnOpen, initialRepo) {
        if (autoFetchOnOpen && initialRepo.isNotBlank()) {
            triggerFetch()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.github_picker_title),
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

            errorMsg?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (releases.isNotEmpty()) {
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text(stringResource(R.string.stream_display_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = stringResource(R.string.github_picker_select_release),
                    style = MaterialTheme.typography.labelLarge
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(releases, key = { it.tagName }) { rel ->
                        val isSel = selectedRelease?.tagName == rel.tagName
                        AssistChip(
                            onClick = {
                                selectedRelease = rel
                                selectedAsset = rel.allAssets.firstOrNull { it.name.endsWith(".elf", true) }
                                    ?: rel.allAssets.firstOrNull { it.name.endsWith(".bin", true) }
                                    ?: rel.allAssets.firstOrNull()
                            },
                            label = {
                                Text(
                                    text = if (rel.prerelease) "${rel.tagName} (pre)" else rel.tagName,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            border = BorderStroke(
                                if (isSel) 1.5.dp else 1.dp,
                                if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            )
                        )
                    }
                }

                val activeRel = selectedRelease
                if (activeRel != null) {
                    Text(
                        text = stringResource(R.string.github_picker_select_asset),
                        style = MaterialTheme.typography.labelLarge
                    )
                    // Put .elf & .bin assets first for quick selection
                    val sortedAssets = remember(activeRel) {
                        activeRel.allAssets.sortedWith(
                            compareByDescending<GithubAssetInfo> { it.name.endsWith(".elf", true) }
                                .thenByDescending { it.name.endsWith(".bin", true) }
                                .thenBy { it.name.lowercase() }
                        )
                    }
                    if (sortedAssets.isEmpty()) {
                        Text(
                            text = stringResource(R.string.github_picker_no_assets),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(190.dp)
                        ) {
                            items(sortedAssets, key = { it.downloadUrl }) { asset ->
                                val isSel = selectedAsset?.downloadUrl == asset.downloadUrl
                                Card(
                                    onClick = { selectedAsset = asset },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isSel) {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainer
                                        }
                                    ),
                                    border = BorderStroke(
                                        if (isSel) 1.5.dp else 1.dp,
                                        if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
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
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = asset.name,
                                                style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodyMedium),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (asset.size > 0) {
                                                Text(
                                                    text = HexCodec.formatBytesReadable(asset.size),
                                                    style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        if (isSel) {
                                            Icon(
                                                Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Button(
                    enabled = selectedRelease != null && selectedAsset != null && canonicalRepo.isNotBlank(),
                    onClick = {
                        val rel = selectedRelease ?: return@Button
                        val asset = selectedAsset ?: return@Button
                        val label = displayName.ifBlank { asset.name.substringBeforeLast('.') }
                        val pattern = DefaultRemoteSourceFetcher.suggestAssetPattern(asset.name)
                        onPinSelection(label, canonicalRepo, rel.tagName, asset, pattern)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.github_picker_pin_and_add))
                }
            } else {
                Text(
                    text = stringResource(R.string.stream_remote_disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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

private fun isBinaryAsset(name: String): Boolean =
    name.endsWith(".elf", ignoreCase = true) || name.endsWith(".bin", ignoreCase = true)
