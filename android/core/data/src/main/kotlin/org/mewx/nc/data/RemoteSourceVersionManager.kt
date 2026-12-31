package org.mewx.nc.data

import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.UpstreamSyncStatus
import org.mewx.nc.engine.DefaultRemoteSourceFetcher
import org.mewx.nc.engine.GithubAssetInfo
import org.mewx.nc.engine.GithubReleaseResult
import org.mewx.nc.engine.GithubReleaseSummary
import org.mewx.nc.engine.RemoteSourceFetcher
import org.mewx.nc.engine.RemoteSourceHttpException
import java.io.File
import java.io.IOException
import java.io.OutputStream

/**
 * Thrown when a downloaded release binary fails SHA-256 verification — either against the upstream
 * GitHub API `digest` on initial install/upgrade, or against the user's previously trusted
 * [expectedSha256] (TOFU) when re-downloading a pinned tag.
 */
class PinnedHashMismatchException(
    val tag: String,
    val expectedSha256: String,
    val actualSha256: String
) : IOException(
    "Integrity check failed for $tag: expected SHA-256 ${expectedSha256.take(12)}…, got ${actualSha256.take(12)}…"
)

/**
 * Thrown when a repository silently redirects (HTTP 301) to a different owner or renamed repo and
 * no local copy exists yet. Aborts download before fetching any bytes from an unapproved owner.
 */
class RepoOwnershipTransferredException(
    val configuredRepo: String,
    val redirectedRepo: String,
    val ownerChanged: Boolean,
    val hasLocalCopy: Boolean
) : IOException(
    if (ownerChanged) {
        "Repository '$configuredRepo' transferred to a different owner '$redirectedRepo'. Review and explicitly trust before downloading."
    } else {
        "Repository '$configuredRepo' was renamed to '$redirectedRepo'. Confirm migration before downloading."
    }
)

/**
 * Thrown when an uncached remote source is deleted (HTTP 404) or blocked/taken down (HTTP 451 / DMCA).
 */
class UpstreamUnavailableException(
    val repo: String,
    val isDmcaBlocked: Boolean,
    val httpCode: Int?,
    val hasLocalCopy: Boolean,
    message: String
) : IOException(message)

enum class AssetSelectionPromptReason {
    /** Initial download (or unpinned release) offers multiple runnable payload files. */
    INITIAL_MULTIPLE_ASSETS,
    /** Upgrade target release introduced multiple or newly added payload variants (e.g. 1 -> N). */
    UPGRADE_MULTIPLE_VARIANTS,
    /** Upgrade target release consolidated or renamed the previously pinned filename (e.g. N -> 1). */
    UPGRADE_ASSET_CONSOLIDATED
}

/**
 * Thrown before downloading bytes whenever user confirmation is required to select an exact
 * payload asset from a release (e.g., multiple `.elf` files in a release, a `1 -> N` upgrade
 * adding firmware-specific builds, or an `N -> 1` consolidation removing the old variant name).
 */
class MultiplePayloadAssetsException(
    val source: BinarySourceEntity,
    val targetRelease: GithubReleaseSummary,
    val preloadedReleases: List<GithubReleaseSummary>,
    val candidateAssets: List<GithubAssetInfo>,
    val reason: AssetSelectionPromptReason
) : IOException(
    when (reason) {
        AssetSelectionPromptReason.INITIAL_MULTIPLE_ASSETS ->
            "Release ${targetRelease.tagName} has ${candidateAssets.size} payload files — choose one explicitly."
        AssetSelectionPromptReason.UPGRADE_MULTIPLE_VARIANTS ->
            "Release ${targetRelease.tagName} includes ${candidateAssets.size} payload variants — review release notes and choose one."
        AssetSelectionPromptReason.UPGRADE_ASSET_CONSOLIDATED ->
            "Release ${targetRelease.tagName} changed payload file naming (${candidateAssets.firstOrNull()?.name ?: "new file"}) — confirm before updating."
    }
)

enum class BinarySourceLifecycleState {
    /** Remote source with no usable local binary yet; must be downloaded before sending. */
    NOT_DOWNLOADED,
    /** Currently downloading from GitHub / Forgejo / HTTPS. */
    DOWNLOADING,
    /** Local SAF file or pinned local copy is ready for offline LAN streaming. */
    READY,
    /** Local pinned copy is ready to send AND a newer release tag is available upstream. */
    READY_UPDATE_AVAILABLE,
    /** Local pinned copy is intact & sendable offline, while upstream has a warning (hash changed, removed, DMCA, or transferred). */
    READY_WITH_ALERT,
    /** No local copy exists AND upstream is blocked/removed/transferred — requires user review before downloading. */
    BLOCKED_NEEDS_REVIEW
}

sealed interface UpdateCheckOutcome {
    data class UpdateAvailable(
        val updatedEntity: BinarySourceEntity,
        val currentTag: String,
        val latestTag: String,
        val latestFileName: String
    ) : UpdateCheckOutcome

    data class SameTagBinaryChanged(
        val updatedEntity: BinarySourceEntity,
        val tag: String,
        val localSha256: String?,
        val remoteSha256: String?,
        val localSizeBytes: Long,
        val remoteSizeBytes: Long,
        val remoteUpdatedAt: String
    ) : UpdateCheckOutcome

    data class UpstreamRemoved(
        val updatedEntity: BinarySourceEntity,
        val pinnedTag: String?,
        val alternativeLatestTag: String?,
        val reason: String,
        val hasLocalCopy: Boolean = true,
        val isDmcaBlocked: Boolean = false,
        val httpCode: Int? = null
    ) : UpdateCheckOutcome

    data class RepoTransferred(
        val updatedEntity: BinarySourceEntity,
        val configuredRepo: String,
        val redirectedRepo: String,
        val ownerChanged: Boolean,
        val hasLocalCopy: Boolean
    ) : UpdateCheckOutcome

    data class UpToDate(
        val updatedEntity: BinarySourceEntity,
        val currentTag: String
    ) : UpdateCheckOutcome

    data class InitialMetadataDiscovered(
        val updatedEntity: BinarySourceEntity,
        val latestTag: String,
        val latestFileName: String
    ) : UpdateCheckOutcome
}

/**
 * Pure-Kotlin versioned release, integrity, & disaster-resilience manager for remote binary sources.
 *
 * Security & Reliability Invariants:
 * 1. **Persistent non-cache storage**: Pinned binaries are stored under `<storageRoot>/<id>/<tag>-<sha8>/<file>`
 *    (callers pass `context.filesDir/pinned_blobs` so Android low-storage cache eviction NEVER deletes
 *    a pinned binary whose upstream release or repo was later deleted/blocked).
 * 2. **Non-destructive update checks**: [checkForUpdate] NEVER overwrites the user's pinned file or hash.
 *    - Detects newer tags (`v1.8` -> `v1.9` -> [UpdateCheckOutcome.UpdateAvailable]).
 *    - Detects silent binary mutations under the SAME tag via GitHub `asset.digest` (SHA-256), falling
 *      back to `size` / `updated_at` ([UpdateCheckOutcome.SameTagBinaryChanged]).
 *    - Detects deleted/private repos (HTTP 404), yanked releases, AND DMCA / legal blocks (HTTP 451 /
 *      blocked 403), cleanly handling BOTH cached (offline-ready) and uncached sources
 *      ([UpdateCheckOutcome.UpstreamRemoved]).
 *    - Detects silent repository ownership transfers or renames (`alice/app` -> `bob/app`) via canonical
 *      release URLs, pausing downloads/updates until explicit user approval ([UpdateCheckOutcome.RepoTransferred]).
 * 3. **Hash-keyed atomic upgrades & same-tag rollback**: Accepting a newer version OR a same-tag re-upload
 *    writes to `<tag>-<newSha8>/` and retains the previous copy in `previous*` for 1-tap offline rollback,
 *    even when both copies share the exact same tag name!
 * 4. **TOFU (Trust On First Use) re-download guard**: If a local file is lost and re-fetched for a pinned
 *    tag that already had a trusted `sha256Hex`, a mismatched hash aborts with [PinnedHashMismatchException]
 *    rather than silently streaming an unverified binary.
 */
class RemoteSourceVersionManager(
    private val storageRootDir: File,
    private val fetcher: RemoteSourceFetcher,
    private val persistSource: suspend (BinarySourceEntity) -> Unit,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    /**
     * Checks upstream releases in ONE API call without mutating the user's pinned local copy.
     */
    suspend fun checkForUpdate(source: BinarySourceEntity): UpdateCheckOutcome {
        require(source.kindEnum() == BinarySourceKind.GITHUB_RELEASE) {
            "Update check only applies to GitHub / Forgejo release sources"
        }
        val currentTag = source.activeVersionTag
        val checkedAt = nowMs()
        val hasLocalFile = hasUsableLocalCopy(source)

        val releases = try {
            fetcher.listGithubReleases(source.uriOrUrl, source.assetPattern, perPage = RELEASE_PAGE_SIZE)
        } catch (httpErr: RemoteSourceHttpException) {
            if (httpErr.isNotFound || httpErr.isDmcaOrLegalBlock) {
                return markUpstreamUnavailable(
                    source = source,
                    pinnedTag = currentTag,
                    altLatest = null,
                    altAsset = null,
                    checkedAt = checkedAt,
                    reason = httpErr.message ?: "Repository unavailable (HTTP ${httpErr.httpCode})",
                    hasLocalCopy = hasLocalFile,
                    isDmcaBlocked = httpErr.isDmcaOrLegalBlock,
                    httpCode = httpErr.httpCode
                )
            }
            // Transient errors (rate limit 429/403, 5xx) must NOT overwrite existing status
            throw httpErr
        }

        // 0. Ownership transfer / rename guard BEFORE touching tags or suggesting downloads!
        val transferredTo = detectTransferredRepo(source.uriOrUrl, releases)
        if (transferredTo != null) {
            return markRepoTransferred(
                source = source,
                redirectedRepo = transferredTo,
                checkedAt = checkedAt,
                hasLocalCopy = hasLocalFile
            )
        }

        val latestRel = pickNewestUsableRelease(releases, source.assetPattern, currentPinnedTag = currentTag)
        val latestAsset = latestRel?.let { selectAssetWithFallback(it, source.assetPattern) }

        // 1. Repository exists, but has zero public releases
        if (releases.isEmpty()) {
            return markUpstreamUnavailable(
                source = source,
                pinnedTag = currentTag,
                altLatest = null,
                altAsset = null,
                checkedAt = checkedAt,
                reason = "No public releases available in ${source.uriOrUrl}",
                hasLocalCopy = hasLocalFile,
                isDmcaBlocked = false,
                httpCode = null
            )
        }

        // 2. Source has never been downloaded/pinned yet
        if (currentTag == null) {
            if (latestRel == null || latestAsset == null) {
                throw IOException("No release asset matched '${source.assetPattern}' in ${source.uriOrUrl}")
            }
            val updated = source.copy(
                upstreamStatus = UpstreamSyncStatus.NORMAL.name,
                upstreamStatusDetail = null,
                redirectedRepo = null,
                latestAvailableTag = latestRel.tagName,
                latestAvailableFileName = latestAsset.name,
                latestAvailableDownloadUrl = latestAsset.downloadUrl,
                latestAvailableSizeBytes = latestAsset.size,
                latestAvailableSha256Hex = latestAsset.sha256Hex,
                latestAvailableUpdatedAt = latestAsset.updatedAt.takeIf { it.isNotBlank() },
                lastCheckedAtMs = checkedAt
            )
            persistSource(updated)
            return UpdateCheckOutcome.InitialMetadataDiscovered(updated, latestRel.tagName, latestAsset.name)
        }

        // 3. Inspect our exact pinned tag inside the fetched release window
        val pinnedRel = releases.firstOrNull { it.tagName == currentTag }
        if (pinnedRel != null) {
            // Prefer exact resolvedFileName match so a user pinned to `tool-alt.elf` with a broad
            // pattern (`*tool*.elf`) is never falsely compared against shorter `tool.elf`.
            val pinnedAsset = selectPinnedAssetOnRelease(pinnedRel, source.resolvedFileName, source.assetPattern)
            if (pinnedAsset == null) {
                // Release tag still exists, but the matching binary asset was deleted from it!
                return markUpstreamUnavailable(
                    source = source,
                    pinnedTag = currentTag,
                    altLatest = latestRel?.takeIf { it.tagName != currentTag },
                    altAsset = if (latestRel?.tagName != currentTag) latestAsset else null,
                    checkedAt = checkedAt,
                    reason = "Asset matching '${source.assetPattern}' was removed from release $currentTag",
                    hasLocalCopy = hasLocalFile,
                    isDmcaBlocked = false,
                    httpCode = null
                )
            }
            if (isSameTagAssetMutated(source, pinnedAsset)) {
                val updated = source.copy(
                    upstreamStatus = UpstreamSyncStatus.SAME_TAG_BINARY_CHANGED.name,
                    upstreamStatusDetail = null,
                    redirectedRepo = null,
                    latestAvailableTag = pinnedRel.tagName,
                    latestAvailableFileName = pinnedAsset.name,
                    latestAvailableDownloadUrl = pinnedAsset.downloadUrl,
                    latestAvailableSizeBytes = pinnedAsset.size,
                    latestAvailableSha256Hex = pinnedAsset.sha256Hex,
                    latestAvailableUpdatedAt = pinnedAsset.updatedAt.takeIf { it.isNotBlank() },
                    lastCheckedAtMs = checkedAt
                )
                persistSource(updated)
                return UpdateCheckOutcome.SameTagBinaryChanged(
                    updatedEntity = updated,
                    tag = currentTag,
                    localSha256 = source.sha256Hex,
                    remoteSha256 = pinnedAsset.sha256Hex,
                    localSizeBytes = source.sizeBytes,
                    remoteSizeBytes = pinnedAsset.size,
                    remoteUpdatedAt = pinnedAsset.updatedAt
                )
            }
        } else if (releases.size < RELEASE_PAGE_SIZE) {
            // We received EVERY release in the repo (< page size) and our pinned tag is genuinely gone!
            return markUpstreamUnavailable(
                source = source,
                pinnedTag = currentTag,
                altLatest = latestRel,
                altAsset = latestAsset,
                checkedAt = checkedAt,
                reason = "Release '$currentTag' was deleted or yanked upstream",
                hasLocalCopy = hasLocalFile,
                isDmcaBlocked = false,
                httpCode = null
            )
        }

        // 4. Pinned tag is intact (or older than page window): check if a newer release exists
        if (latestRel != null && latestAsset != null && latestRel.tagName != currentTag) {
            val updated = source.copy(
                upstreamStatus = UpstreamSyncStatus.UPDATE_AVAILABLE.name,
                upstreamStatusDetail = null,
                redirectedRepo = null,
                latestAvailableTag = latestRel.tagName,
                latestAvailableFileName = latestAsset.name,
                latestAvailableDownloadUrl = latestAsset.downloadUrl,
                latestAvailableSizeBytes = latestAsset.size,
                latestAvailableSha256Hex = latestAsset.sha256Hex,
                latestAvailableUpdatedAt = latestAsset.updatedAt.takeIf { it.isNotBlank() },
                lastCheckedAtMs = checkedAt
            )
            persistSource(updated)
            return UpdateCheckOutcome.UpdateAvailable(updated, currentTag, latestRel.tagName, latestAsset.name)
        }

        // 5. Same tag and exact same binary -> genuinely up to date!
        val updated = source.copy(
            upstreamStatus = UpstreamSyncStatus.NORMAL.name,
            upstreamStatusDetail = null,
            redirectedRepo = null,
            latestAvailableTag = null,
            latestAvailableFileName = null,
            latestAvailableDownloadUrl = null,
            latestAvailableSizeBytes = -1L,
            latestAvailableSha256Hex = null,
            latestAvailableUpdatedAt = null,
            lastCheckedAtMs = checkedAt
        )
        persistSource(updated)
        return UpdateCheckOutcome.UpToDate(updated, currentTag)
    }

    private suspend fun markUpstreamUnavailable(
        source: BinarySourceEntity,
        pinnedTag: String?,
        altLatest: GithubReleaseSummary?,
        altAsset: GithubAssetInfo?,
        checkedAt: Long,
        reason: String,
        hasLocalCopy: Boolean,
        isDmcaBlocked: Boolean,
        httpCode: Int?
    ): UpdateCheckOutcome.UpstreamRemoved {
        val status = if (isDmcaBlocked) {
            UpstreamSyncStatus.UPSTREAM_DMCA_BLOCKED
        } else {
            UpstreamSyncStatus.UPSTREAM_REMOVED
        }
        val updated = source.copy(
            upstreamStatus = status.name,
            upstreamStatusDetail = reason,
            redirectedRepo = null,
            latestAvailableTag = altLatest?.tagName,
            latestAvailableFileName = altAsset?.name,
            latestAvailableDownloadUrl = altAsset?.downloadUrl,
            latestAvailableSizeBytes = altAsset?.size ?: -1L,
            latestAvailableSha256Hex = altAsset?.sha256Hex,
            latestAvailableUpdatedAt = altAsset?.updatedAt?.takeIf { it.isNotBlank() },
            lastCheckedAtMs = checkedAt
        )
        persistSource(updated)
        return UpdateCheckOutcome.UpstreamRemoved(
            updatedEntity = updated,
            pinnedTag = pinnedTag,
            alternativeLatestTag = altLatest?.tagName,
            reason = reason,
            hasLocalCopy = hasLocalCopy,
            isDmcaBlocked = isDmcaBlocked,
            httpCode = httpCode
        )
    }

    private suspend fun markRepoTransferred(
        source: BinarySourceEntity,
        redirectedRepo: String,
        checkedAt: Long,
        hasLocalCopy: Boolean
    ): UpdateCheckOutcome.RepoTransferred {
        val ownerChanged = DefaultRemoteSourceFetcher.isOwnerChanged(source.uriOrUrl, redirectedRepo)
        val detail = if (ownerChanged) {
            "Owner changed: ${source.uriOrUrl} -> $redirectedRepo"
        } else {
            "Repository renamed: ${source.uriOrUrl} -> $redirectedRepo"
        }
        val updated = source.copy(
            upstreamStatus = UpstreamSyncStatus.REPO_TRANSFERRED.name,
            upstreamStatusDetail = detail,
            redirectedRepo = redirectedRepo,
            latestAvailableTag = null,
            latestAvailableFileName = null,
            latestAvailableDownloadUrl = null,
            latestAvailableSizeBytes = -1L,
            latestAvailableSha256Hex = null,
            latestAvailableUpdatedAt = null,
            lastCheckedAtMs = checkedAt
        )
        persistSource(updated)
        return UpdateCheckOutcome.RepoTransferred(
            updatedEntity = updated,
            configuredRepo = source.uriOrUrl,
            redirectedRepo = redirectedRepo,
            ownerChanged = ownerChanged,
            hasLocalCopy = hasLocalCopy
        )
    }

    /**
     * Ensures a ready-to-stream local blob exists on disk, strictly honoring the user's pinned version.
     * - If local file exists -> ALWAYS returns it offline (even if upstream was deleted, DMCA-blocked,
     *   mutated, or transferred to another owner!).
     * - If local file is missing -> guards against HTTP 404/451 (persisting status), guards against
     *   unapproved repository ownership transfers BEFORE downloading any bytes, and enforces TOFU
     *   SHA-256 verification when a prior trusted hash exists.
     */
    suspend fun ensurePinnedBlobReady(
        source: BinarySourceEntity,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Pair<BinarySourceEntity, File> {
        val existingFile = source.cachedBlobPath?.let { File(it) }?.takeIf { it.isFile && it.length() > 0L }
        if (existingFile != null) {
            // Trap: Never blindly stream an on-disk cached file without checking recorded size & SHA-256.
            // A truncated or corrupted blob on disk must be purged and re-fetched via TOFU verification.
            if (verifyLocalBlobIntegrity(existingFile, source.sizeBytes, source.sha256Hex)) {
                return source to existingFile
            }
            runCatching { existingFile.delete() }
        }

        // If previously flagged as transferred and uncached, block download until user explicitly trusts or repoints
        if (source.isRepoTransferred && !source.redirectedRepo.isNullOrBlank()) {
            val target = source.redirectedRepo
            val ownerChanged = DefaultRemoteSourceFetcher.isOwnerChanged(source.uriOrUrl, target)
            throw RepoOwnershipTransferredException(
                configuredRepo = source.uriOrUrl,
                redirectedRepo = target,
                ownerChanged = ownerChanged,
                hasLocalCopy = false
            )
        }

        return when (source.kindEnum()) {
            BinarySourceKind.HTTPS_URL -> runGuardingUpstreamHttp(source) {
                val resolvedName = source.resolvedFileName.ifBlank { deriveFileNameFromUrl(source.uriOrUrl) }
                val dest = downloadIntoHashKeyedPath(
                    sourceId = source.id,
                    tagName = "direct",
                    fileName = resolvedName,
                    url = source.uriOrUrl,
                    expectedTrustedSha256 = source.sha256Hex,
                    onMismatch = null,
                    onProgress = onProgress
                )
                val updated = source.copy(
                    resolvedFileName = resolvedName,
                    resolvedDownloadUrl = source.uriOrUrl,
                    cachedBlobPath = dest.file.absolutePath,
                    sizeBytes = dest.bytesDownloaded,
                    sha256Hex = dest.sha256Hex,
                    upstreamStatus = UpstreamSyncStatus.NORMAL.name,
                    upstreamStatusDetail = null,
                    redirectedRepo = null,
                    updatedAtMs = nowMs()
                )
                persistSource(updated)
                updated to dest.file
            }
            BinarySourceKind.GITHUB_RELEASE -> runGuardingUpstreamHttp(source) {
                val pinned = source.activeVersionTag
                val expectedSha = source.sha256Hex?.takeIf { it.isNotBlank() }

                // 1) Re-download exact pinned URL with TOFU hash guard if we had a trusted hash before
                if (!pinned.isNullOrBlank() && source.resolvedDownloadUrl.isNotBlank()) {
                    val fileName = source.resolvedFileName.ifBlank { "release.blob" }
                    val dest = downloadIntoHashKeyedPath(
                        sourceId = source.id,
                        tagName = pinned,
                        fileName = fileName,
                        url = source.resolvedDownloadUrl,
                        expectedTrustedSha256 = expectedSha,
                        onMismatch = { actualSha, actualSize ->
                            persistSource(
                                source.copy(
                                    upstreamStatus = UpstreamSyncStatus.SAME_TAG_BINARY_CHANGED.name,
                                    upstreamStatusDetail = null,
                                    redirectedRepo = null,
                                    latestAvailableTag = pinned,
                                    latestAvailableFileName = fileName,
                                    latestAvailableDownloadUrl = source.resolvedDownloadUrl,
                                    latestAvailableSizeBytes = actualSize,
                                    latestAvailableSha256Hex = actualSha,
                                    lastCheckedAtMs = nowMs()
                                )
                            )
                        },
                        onProgress = onProgress
                    )
                    val updated = source.copy(
                        pinnedTag = pinned,
                        cachedTag = pinned,
                        cachedBlobPath = dest.file.absolutePath,
                        sizeBytes = dest.bytesDownloaded,
                        sha256Hex = dest.sha256Hex,
                        upstreamStatus = UpstreamSyncStatus.NORMAL.name,
                        upstreamStatusDetail = null,
                        redirectedRepo = null,
                        updatedAtMs = nowMs()
                    )
                    persistSource(updated)
                    return@runGuardingUpstreamHttp updated to dest.file
                }

                // 2) Pinned tag without URL -> locate exact tag in release list (with transfer guard!)
                if (!pinned.isNullOrBlank()) {
                    val releases = fetcher.listGithubReleases(source.uriOrUrl, source.assetPattern, perPage = 25)
                    detectTransferredRepo(source.uriOrUrl, releases)?.let { transferredTo ->
                        val outcome = markRepoTransferred(source, transferredTo, nowMs(), hasLocalCopy = false)
                        throw RepoOwnershipTransferredException(
                            configuredRepo = outcome.configuredRepo,
                            redirectedRepo = outcome.redirectedRepo,
                            ownerChanged = outcome.ownerChanged,
                            hasLocalCopy = false
                        )
                    }
                    val targetRel = releases.firstOrNull { it.tagName == pinned }
                    if (targetRel == null) {
                        val reason = "Pinned release '$pinned' was not found in ${source.uriOrUrl}"
                        markUpstreamUnavailable(
                            source = source,
                            pinnedTag = pinned,
                            altLatest = pickNewestUsableRelease(releases, source.assetPattern),
                            altAsset = pickNewestUsableRelease(releases, source.assetPattern)?.let {
                                selectPreferredAsset(it.matchingAssets, it.allAssets, source.assetPattern)
                            },
                            checkedAt = nowMs(),
                            reason = reason,
                            hasLocalCopy = false,
                            isDmcaBlocked = false,
                            httpCode = 404
                        )
                        throw UpstreamUnavailableException(
                            repo = source.uriOrUrl,
                            isDmcaBlocked = false,
                            httpCode = 404,
                            hasLocalCopy = false,
                            message = reason
                        )
                    }
                    val asset = selectPreferredAsset(targetRel.matchingAssets, targetRel.allAssets, source.assetPattern)
                        ?: throw IOException("No asset matching '${source.assetPattern}' in release $pinned")
                    if (expectedSha != null && asset.sha256Hex != null && !asset.sha256Hex.equals(expectedSha, true)) {
                        persistSource(
                            source.copy(
                                upstreamStatus = UpstreamSyncStatus.SAME_TAG_BINARY_CHANGED.name,
                                upstreamStatusDetail = null,
                                redirectedRepo = null,
                                latestAvailableTag = pinned,
                                latestAvailableFileName = asset.name,
                                latestAvailableDownloadUrl = asset.downloadUrl,
                                latestAvailableSizeBytes = asset.size,
                                latestAvailableSha256Hex = asset.sha256Hex,
                                latestAvailableUpdatedAt = asset.updatedAt.takeIf { it.isNotBlank() },
                                lastCheckedAtMs = nowMs()
                            )
                        )
                        throw PinnedHashMismatchException(pinned, expectedSha, asset.sha256Hex!!)
                    }
                    val installed = installSpecificRelease(
                        source = source,
                        tagName = targetRel.tagName,
                        asset = asset,
                        expectedShaOverride = expectedSha,
                        onHashMismatch = if (expectedSha != null) {
                            { actualSha, actualSize ->
                                persistSource(
                                    source.copy(
                                        upstreamStatus = UpstreamSyncStatus.SAME_TAG_BINARY_CHANGED.name,
                                        upstreamStatusDetail = null,
                                        redirectedRepo = null,
                                        latestAvailableTag = pinned,
                                        latestAvailableFileName = asset.name,
                                        latestAvailableDownloadUrl = asset.downloadUrl,
                                        latestAvailableSizeBytes = actualSize,
                                        latestAvailableSha256Hex = actualSha,
                                        latestAvailableUpdatedAt = asset.updatedAt.takeIf { it.isNotBlank() },
                                        lastCheckedAtMs = nowMs()
                                    )
                                )
                            }
                        } else {
                            null
                        },
                        onProgress = onProgress
                    )
                    return@runGuardingUpstreamHttp installed to File(installed.cachedBlobPath!!)
                }

                // 3) First-time download (unpinned preset): list releases once so we can guard ownership,
                // inspect multi-ELF ambiguity, and pre-populate the Picker with release notes if needed!
                var releases = fetcher.listGithubReleases(source.uriOrUrl, source.assetPattern, perPage = PICKER_RELEASE_PAGE_SIZE)
                if (releases.isEmpty()) {
                    val latestRes = fetcher.fetchLatestGithubRelease(source.uriOrUrl, source.assetPattern, etag = null)
                    val latest = latestRes as? GithubReleaseResult.Release
                        ?: throw IOException("Unable to resolve initial release for ${source.uriOrUrl}")
                    releases = listOf(
                        GithubReleaseSummary(
                            repo = latest.repo,
                            tagName = latest.tagName,
                            releaseName = latest.releaseName,
                            htmlUrl = latest.htmlUrl,
                            publishedAt = latest.publishedAt,
                            prerelease = false,
                            matchingAssets = latest.matchingAssets,
                            allAssets = latest.allAssets,
                            canonicalRepo = latest.canonicalRepo,
                            releaseNotes = latest.releaseNotes
                        )
                    )
                }
                detectTransferredRepo(source.uriOrUrl, releases)?.let { transferredTo ->
                    val outcome = markRepoTransferred(source, transferredTo, nowMs(), hasLocalCopy = false)
                    throw RepoOwnershipTransferredException(
                        configuredRepo = outcome.configuredRepo,
                        redirectedRepo = outcome.redirectedRepo,
                        ownerChanged = outcome.ownerChanged,
                        hasLocalCopy = false
                    )
                }
                val rel = pickNewestUsableRelease(releases, source.assetPattern)
                    ?: throw IOException("No public releases with downloadable assets found in ${source.uriOrUrl}")
                val trimmedPattern = source.assetPattern.trim()
                val explicitPattern = trimmedPattern.isNotEmpty() && trimmedPattern != "*"
                if (explicitPattern) {
                    val directMatched = rel.allAssets.filter {
                        DefaultRemoteSourceFetcher.matchesAssetPattern(it.name, trimmedPattern)
                    }
                    // Trap: On initial download with an explicit assetPattern (e.g. "ps4drive.elf"),
                    // never silently fall back to an unrelated single binary and overwrite assetPattern.
                    if (directMatched.isEmpty()) {
                        throw IOException(
                            "No release asset matched '${source.assetPattern}' in ${rel.repo} (${rel.tagName})"
                        )
                    }
                }
                val primaryCandidates = primarySelectableCandidates(rel, source.assetPattern)
                if (primaryCandidates.size > 1) {
                    throw MultiplePayloadAssetsException(
                        source = source,
                        targetRelease = rel,
                        preloadedReleases = releases,
                        candidateAssets = primaryCandidates,
                        reason = AssetSelectionPromptReason.INITIAL_MULTIPLE_ASSETS
                    )
                }
                val asset = primaryCandidates.firstOrNull()
                    ?: selectAssetWithFallback(rel, source.assetPattern)
                    ?: throw IOException(
                        "No release asset matched '${source.assetPattern}' in ${rel.repo} (${rel.tagName})"
                    )
                val installed = installSpecificRelease(
                    source = source,
                    tagName = rel.tagName,
                    asset = asset,
                    updateAssetPattern = DefaultRemoteSourceFetcher.isRunnablePayloadAsset(asset.name),
                    onProgress = onProgress
                )
                installed to File(installed.cachedBlobPath!!)
            }
            BinarySourceKind.LOCAL_SAF -> throw IllegalArgumentException("LOCAL_SAF sources are read directly via ContentResolver")
        }
    }

    private suspend inline fun <T> runGuardingUpstreamHttp(
        source: BinarySourceEntity,
        block: () -> T
    ): T {
        return try {
            block()
        } catch (httpErr: RemoteSourceHttpException) {
            if (httpErr.isNotFound || httpErr.isDmcaOrLegalBlock) {
                val reason = httpErr.message ?: "Repository unavailable (HTTP ${httpErr.httpCode})"
                markUpstreamUnavailable(
                    source = source,
                    pinnedTag = source.activeVersionTag,
                    altLatest = null,
                    altAsset = null,
                    checkedAt = nowMs(),
                    reason = reason,
                    hasLocalCopy = hasUsableLocalCopy(source),
                    isDmcaBlocked = httpErr.isDmcaOrLegalBlock,
                    httpCode = httpErr.httpCode
                )
                throw UpstreamUnavailableException(
                    repo = source.uriOrUrl,
                    isDmcaBlocked = httpErr.isDmcaOrLegalBlock,
                    httpCode = httpErr.httpCode,
                    hasLocalCopy = hasUsableLocalCopy(source),
                    message = reason
                )
            }
            throw httpErr
        }
    }

    /**
     * Explicitly trusts a detected repository transfer/rename (`alice/app` -> `bob/app`), migrating
     * `uriOrUrl` while preserving any existing local pinned binary untouched.
     */
    suspend fun trustTransferredRepo(source: BinarySourceEntity): BinarySourceEntity {
        val targetRepo = source.redirectedRepo?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("No transferred repository recorded for ${source.name}")
        val normalized = DefaultRemoteSourceFetcher.normalizeOwnerRepo(targetRepo)
        val hasLocal = hasUsableLocalCopy(source)
        val updated = source.copy(
            uriOrUrl = normalized,
            upstreamStatus = UpstreamSyncStatus.NORMAL.name,
            upstreamStatusDetail = null,
            redirectedRepo = null,
            cachedEtag = null,
            resolvedDownloadUrl = if (hasLocal) source.resolvedDownloadUrl else "",
            updatedAtMs = nowMs()
        )
        persistSource(updated)
        return updated
    }

    /**
     * Manually repoints a GitHub/Forgejo source to a new repository (e.g. a trusted fork or mirror
     * after 404/DMCA takedown). Preserves any local pinned copy intact until user chooses a new release.
     */
    suspend fun repointRepository(source: BinarySourceEntity, newRepoInput: String): BinarySourceEntity {
        require(source.kindEnum() == BinarySourceKind.GITHUB_RELEASE) {
            "Repository repointing only applies to GitHub / Forgejo sources"
        }
        val normalized = DefaultRemoteSourceFetcher.normalizeOwnerRepo(newRepoInput)
        val hasLocal = hasUsableLocalCopy(source)
        val updated = source.copy(
            uriOrUrl = normalized,
            upstreamStatus = UpstreamSyncStatus.NORMAL.name,
            upstreamStatusDetail = null,
            redirectedRepo = null,
            cachedEtag = null,
            latestAvailableTag = null,
            latestAvailableFileName = null,
            latestAvailableDownloadUrl = null,
            latestAvailableSizeBytes = -1L,
            latestAvailableSha256Hex = null,
            latestAvailableUpdatedAt = null,
            resolvedDownloadUrl = if (hasLocal) source.resolvedDownloadUrl else "",
            resolvedFileName = if (hasLocal) source.resolvedFileName else "",
            pinnedTag = if (hasLocal) source.pinnedTag else null,
            cachedTag = if (hasLocal) source.cachedTag else null,
            sha256Hex = if (hasLocal) source.sha256Hex else null,
            sizeBytes = if (hasLocal) source.sizeBytes else -1L,
            updatedAtMs = nowMs()
        )
        persistSource(updated)
        return updated
    }

    /**
     * Non-destructively updates a source's display name and (optionally) its repository URL.
     * Preserves any existing pinned local copy untouched so users can rename or switch forks
     * without forcing a re-download.
     */
    suspend fun updateSourceMetadata(
        source: BinarySourceEntity,
        newName: String? = null,
        newRepoInput: String? = null
    ): BinarySourceEntity {
        val cleanName = newName?.trim()?.takeIf { it.isNotBlank() } ?: source.name
        val cleanRepo = newRepoInput?.trim()?.takeIf { it.isNotBlank() }
        if (cleanRepo != null && source.kindEnum() == BinarySourceKind.GITHUB_RELEASE) {
            val normalized = DefaultRemoteSourceFetcher.normalizeOwnerRepo(cleanRepo)
            if (!DefaultRemoteSourceFetcher.isSameRepo(source.uriOrUrl, normalized)) {
                val repointed = repointRepository(source.copy(name = cleanName), normalized)
                return repointed
            }
        }
        if (cleanName == source.name) return source
        val updated = source.copy(name = cleanName, updatedAtMs = nowMs())
        persistSource(updated)
        return updated
    }

    /**
     * Explicitly applies a pending update (`v1.8 -> v1.9`) OR accepts a same-tag re-upload (`v1.8` new hash).
     * Atomically preserves the old binary in `previous*` for 1-tap offline rollback; on failure, old copy is untouched.
     *
     * Guards upgrade transitions across single-ELF and multi-ELF releases:
     * - `1 -> N` (or `N -> N` when new variants appear / pinned variant vanishes): throws
     *   [MultiplePayloadAssetsException] so the user reviews release notes and explicitly chooses.
     * - `N -> 1` (multi-variant consolidated back into a single renamed binary): throws
     *   [MultiplePayloadAssetsException] with [AssetSelectionPromptReason.UPGRADE_ASSET_CONSOLIDATED]
     *   so the user sees the consolidation notes and confirms the new filename.
     */
    suspend fun applyPendingUpdate(
        source: BinarySourceEntity,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): BinarySourceEntity {
        val targetTag = source.latestAvailableTag?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("No pending update available for ${source.name}")
        val targetUrl = source.latestAvailableDownloadUrl?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Missing download URL for pending update $targetTag")
        val targetFileName = source.latestAvailableFileName?.takeIf { it.isNotBlank() }
            ?: source.resolvedFileName.ifBlank { "asset.blob" }

        // For cross-tag GitHub upgrades (not same-tag re-upload), inspect the target & pinned
        // release asset lists to catch 1 -> N splits, new variants, or N -> 1 consolidations!
        val isCrossTagUpgrade = source.kindEnum() == BinarySourceKind.GITHUB_RELEASE &&
            !source.isSameTagBinaryChanged &&
            source.activeVersionTag != null &&
            source.activeVersionTag != targetTag

        var resolvedAsset = GithubAssetInfo(
            name = targetFileName,
            downloadUrl = targetUrl,
            size = source.latestAvailableSizeBytes,
            updatedAt = source.latestAvailableUpdatedAt.orEmpty(),
            digest = source.latestAvailableSha256Hex?.let { "sha256:$it" }
        )

        return runGuardingUpstreamHttp(source) {
            if (isCrossTagUpgrade) {
                // Trap: Never swallow listGithubReleases errors here — silently falling through on
                // rate-limit/404 would bypass multi-ELF disambiguation and repo-transfer protection.
                val releases = fetcher.listGithubReleases(
                    source.uriOrUrl,
                    source.assetPattern,
                    perPage = PICKER_RELEASE_PAGE_SIZE
                )
                if (releases.isNotEmpty()) {
                    detectTransferredRepo(source.uriOrUrl, releases)?.let { transferredTo ->
                        val outcome = markRepoTransferred(source, transferredTo, nowMs(), hasLocalCopy = hasUsableLocalCopy(source))
                        throw RepoOwnershipTransferredException(
                            configuredRepo = outcome.configuredRepo,
                            redirectedRepo = outcome.redirectedRepo,
                            ownerChanged = outcome.ownerChanged,
                            hasLocalCopy = outcome.hasLocalCopy
                        )
                    }
                    val targetRel = releases.firstOrNull { it.tagName == targetTag }
                    val pinnedRel = releases.firstOrNull { it.tagName == source.activeVersionTag }
                    if (targetRel != null) {
                        val promptReason = evaluateUpgradeAssetPrompt(source, pinnedRel, targetRel)
                        if (promptReason != null) {
                            val candidates = primarySelectableCandidates(targetRel, "*")
                                .ifEmpty { targetRel.allAssets }
                            throw MultiplePayloadAssetsException(
                                source = source,
                                targetRelease = targetRel,
                                preloadedReleases = releases,
                                candidateAssets = candidates,
                                reason = promptReason
                            )
                        }
                        // Trap: Prefer exact/templated match on source.resolvedFileName before pattern
                        // fallback so a user pinned to `app-14xx.elf` with wildcard `*` never gets
                        // silently switched to shorter `app.elf`.
                        val matchedLive = selectPinnedAssetOnRelease(targetRel, source.resolvedFileName, source.assetPattern)
                            ?: selectAssetWithFallback(targetRel, source.assetPattern)
                        if (matchedLive != null) {
                            resolvedAsset = matchedLive
                        }
                    }
                }
            }

            installSpecificRelease(source, targetTag, resolvedAsset, onProgress = onProgress)
        }
    }

    /**
     * Downloads and activates a user-chosen release tag & asset into a hash-keyed persistent path
     * (`<id>/<tag>-<sha8>/<file>`). Verifies both the upstream declared `asset.size` (truncation guard)
     * and `asset.sha256Hex` (or [expectedShaOverride] for TOFU re-downloads) before persisting.
     * Preserves previous copy whenever tag OR SHA-256 differs!
     */
    suspend fun installSpecificRelease(
        source: BinarySourceEntity,
        tagName: String,
        asset: GithubAssetInfo,
        etag: String? = null,
        updateAssetPattern: Boolean = false,
        expectedShaOverride: String? = null,
        onHashMismatch: (suspend (actualSha: String, actualSize: Long) -> Unit)? = null,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): BinarySourceEntity {
        val placed = downloadIntoHashKeyedPath(
            sourceId = source.id,
            tagName = tagName,
            fileName = asset.name,
            url = asset.downloadUrl,
            expectedTrustedSha256 = expectedShaOverride?.takeIf { it.isNotBlank() } ?: asset.sha256Hex,
            expectedSizeBytes = asset.size.takeIf { it > 0L },
            onMismatch = onHashMismatch,
            onProgress = onProgress
        )

        val currentTag = source.activeVersionTag
        val currentBlobExists = hasUsableLocalCopy(source)
        val isDifferentContent = currentTag != tagName ||
            (source.sha256Hex != null && !source.sha256Hex.equals(placed.sha256Hex, ignoreCase = true))
        val preservePrevious = currentBlobExists && !currentTag.isNullOrBlank() && isDifferentContent

        val nextPattern = if (updateAssetPattern) {
            DefaultRemoteSourceFetcher.suggestAssetPattern(asset.name)
        } else {
            source.assetPattern
        }

        val clearsPending = source.latestAvailableTag == tagName ||
            source.isSameTagBinaryChanged ||
            source.isUpstreamUnavailable
        val updated = source.copy(
            assetPattern = nextPattern,
            pinnedTag = tagName,
            cachedTag = tagName,
            pinnedAssetUpdatedAt = asset.updatedAt.takeIf { it.isNotBlank() },
            resolvedFileName = asset.name,
            resolvedDownloadUrl = asset.downloadUrl,
            cachedBlobPath = placed.file.absolutePath,
            cachedEtag = etag ?: source.cachedEtag,
            sizeBytes = placed.bytesDownloaded,
            sha256Hex = placed.sha256Hex,
            upstreamStatus = if (clearsPending) UpstreamSyncStatus.NORMAL.name else source.upstreamStatus,
            upstreamStatusDetail = if (clearsPending) null else source.upstreamStatusDetail,
            redirectedRepo = if (clearsPending) null else source.redirectedRepo,
            latestAvailableTag = if (clearsPending) null else source.latestAvailableTag,
            latestAvailableFileName = if (clearsPending) null else source.latestAvailableFileName,
            latestAvailableDownloadUrl = if (clearsPending) null else source.latestAvailableDownloadUrl,
            latestAvailableSizeBytes = if (clearsPending) -1L else source.latestAvailableSizeBytes,
            latestAvailableSha256Hex = if (clearsPending) null else source.latestAvailableSha256Hex,
            latestAvailableUpdatedAt = if (clearsPending) null else source.latestAvailableUpdatedAt,
            previousTag = if (preservePrevious) currentTag else source.previousTag,
            previousFileName = if (preservePrevious) source.resolvedFileName else source.previousFileName,
            previousBlobPath = if (preservePrevious) source.cachedBlobPath else source.previousBlobPath,
            previousSha256Hex = if (preservePrevious) source.sha256Hex else source.previousSha256Hex,
            previousSizeBytes = if (preservePrevious) source.sizeBytes else source.previousSizeBytes,
            updatedAtMs = nowMs()
        )
        persistSource(updated)
        return updated
    }

    /**
     * Offline rollback to the immediately preceding cached version (supports BOTH cross-tag rollback
     * `v1.9 -> v1.8` AND same-tag hash rollback `v1.8 (new hash) -> v1.8 (old hash)`!).
     */
    suspend fun rollbackToPreviousVersion(source: BinarySourceEntity): BinarySourceEntity {
        val prevTag = source.previousTag?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("No previous version recorded for ${source.name}")
        val prevPath = source.previousBlobPath?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Previous version file path missing for ${source.name}")
        val prevFile = File(prevPath)
        if (!prevFile.isFile || prevFile.length() <= 0L) {
            throw IOException("Cached file for previous version $prevTag is no longer on disk")
        }
        if (!verifyLocalBlobIntegrity(prevFile, source.previousSizeBytes, source.previousSha256Hex)) {
            throw IOException("Cached file for previous version $prevTag failed integrity verification on disk")
        }

        val currentTag = source.activeVersionTag
        val currentPath = source.cachedBlobPath
        val sameTagRollback = currentTag == prevTag
        val nextStatus = when {
            sameTagRollback -> UpstreamSyncStatus.SAME_TAG_BINARY_CHANGED.name
            currentTag != null -> UpstreamSyncStatus.UPDATE_AVAILABLE.name
            else -> UpstreamSyncStatus.NORMAL.name
        }

        val updated = source.copy(
            pinnedTag = prevTag,
            cachedTag = prevTag,
            resolvedFileName = source.previousFileName.orEmpty().ifBlank { prevFile.name },
            // Trap: Clear the newer version's download URL and timestamp so deleting the rolled-back
            // cache later routes through tag-lookup + TOFU verification instead of downloading the newer tag.
            resolvedDownloadUrl = "",
            pinnedAssetUpdatedAt = null,
            cachedBlobPath = prevFile.absolutePath,
            sha256Hex = source.previousSha256Hex,
            sizeBytes = if (source.previousSizeBytes > 0L) source.previousSizeBytes else prevFile.length(),
            upstreamStatus = nextStatus,
            latestAvailableTag = currentTag ?: source.latestAvailableTag,
            latestAvailableFileName = source.resolvedFileName.takeIf { it.isNotBlank() } ?: source.latestAvailableFileName,
            latestAvailableDownloadUrl = source.resolvedDownloadUrl.takeIf { it.isNotBlank() } ?: source.latestAvailableDownloadUrl,
            latestAvailableSizeBytes = if (source.sizeBytes > 0L) source.sizeBytes else source.latestAvailableSizeBytes,
            latestAvailableSha256Hex = source.sha256Hex ?: source.latestAvailableSha256Hex,
            previousTag = currentTag,
            previousFileName = source.resolvedFileName,
            previousBlobPath = currentPath,
            previousSha256Hex = source.sha256Hex,
            previousSizeBytes = source.sizeBytes,
            updatedAtMs = nowMs()
        )
        persistSource(updated)
        return updated
    }

    /**
     * Deletes all locally cached binaries for [source] under `<storageRoot>/<safeId>` and resets
     * cached/pinned metadata so the source cleanly transitions back to `NOT_DOWNLOADED` (switching
     * the card action from `Send` back to `Download`).
     *
     * For `GITHUB_RELEASE` sources, also resets `assetPattern` back to `"*"` so any previously
     * narrowed literal filename does not silently skip the release/asset picker on re-download.
     * Retains repo-level alerts (`REPO_TRANSFERRED`, repo-wide `UPSTREAM_REMOVED`,
     * `UPSTREAM_DMCA_BLOCKED`) while clearing local-copy-relative states (`UPDATE_AVAILABLE`,
     * `SAME_TAG_BINARY_CHANGED`, or a yanked tag when alternative releases still exist).
     */
    suspend fun clearLocalCache(source: BinarySourceEntity): BinarySourceEntity {
        require(source.kindEnum() != BinarySourceKind.LOCAL_SAF) {
            "Local SAF sources do not have an app-managed download cache"
        }
        deleteLocalBlobsForSource(storageRootDir, source.id)

        val repoItselfUnavailable = source.isUpstreamDmcaBlocked ||
            (source.isUpstreamRemoved && source.latestAvailableTag.isNullOrBlank())
        val keepUpstreamAlert = source.isRepoTransferred || repoItselfUnavailable
        val updated = source.copy(
            assetPattern = if (source.kindEnum() == BinarySourceKind.GITHUB_RELEASE) "*" else source.assetPattern,
            resolvedFileName = "",
            resolvedDownloadUrl = "",
            cachedBlobPath = null,
            cachedTag = null,
            cachedEtag = null,
            sizeBytes = -1L,
            sha256Hex = null,
            pinnedTag = null,
            pinnedAssetUpdatedAt = null,
            latestAvailableTag = null,
            latestAvailableFileName = null,
            latestAvailableDownloadUrl = null,
            latestAvailableSizeBytes = -1L,
            latestAvailableSha256Hex = null,
            latestAvailableUpdatedAt = null,
            previousTag = null,
            previousFileName = null,
            previousBlobPath = null,
            previousSha256Hex = null,
            previousSizeBytes = -1L,
            upstreamStatus = if (keepUpstreamAlert) source.upstreamStatus else UpstreamSyncStatus.NORMAL.name,
            upstreamStatusDetail = if (keepUpstreamAlert) source.upstreamStatusDetail else null,
            redirectedRepo = if (source.isRepoTransferred) source.redirectedRepo else null,
            updatedAtMs = nowMs()
        )
        persistSource(updated)
        return updated
    }

    /**
     * Exports the local pinned copy to an external [OutputStream] (e.g. Android SAF `CreateDocument`)
     * so users can back up a rare, deleted, or DMCA-blocked ELF binary safely.
     */
    fun exportLocalCopyTo(source: BinarySourceEntity, output: OutputStream): Long {
        val localFile = source.cachedBlobPath?.let { File(it) }?.takeIf { it.isFile && it.length() > 0L }
            ?: throw IOException("No local downloaded copy available to export for ${source.name}")
        return localFile.inputStream().use { input ->
            input.copyTo(output, bufferSize = 64 * 1024)
        }
    }

    suspend fun listReleasesForPicker(repoSpec: String): List<GithubReleaseSummary> =
        fetcher.listGithubReleases(repoSpec, assetPattern = "*", perPage = PICKER_RELEASE_PAGE_SIZE)

    fun versionedFileFor(sourceId: String, tagName: String, fileName: String, sha256Hex: String? = null): File {
        val safeId = sanitizeSegment(sourceId, "src")
        val safeTag = sanitizeSegment(tagName, "latest")
        val hashSuffix = sha256Hex?.take(8)?.takeIf { it.isNotBlank() }?.let { "-$it" }.orEmpty()
        val safeFile = sanitizeSegment(fileName, "payload.blob")
        val dir = File(File(storageRootDir, safeId), "$safeTag$hashSuffix")
        dir.mkdirs()
        return File(dir, safeFile)
    }

    private data class PlacedBlob(
        val file: File,
        val bytesDownloaded: Long,
        val sha256Hex: String
    )

    private suspend fun downloadIntoHashKeyedPath(
        sourceId: String,
        tagName: String,
        fileName: String,
        url: String,
        expectedTrustedSha256: String?,
        expectedSizeBytes: Long? = null,
        onMismatch: (suspend (actualSha: String, actualSize: Long) -> Unit)?,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
    ): PlacedBlob {
        val stagingDir = File(File(storageRootDir, sanitizeSegment(sourceId, "src")), "_incoming").apply { mkdirs() }
        val stagingFile = File(stagingDir, "${System.nanoTime()}.tmp")
        try {
            val downloaded = fetcher.downloadNonExecutableBlob(url, stagingFile, onProgress)
            if (expectedSizeBytes != null && expectedSizeBytes > 0L && downloaded.bytesDownloaded != expectedSizeBytes) {
                stagingFile.delete()
                throw IOException(
                    "Downloaded file size mismatch for $fileName ($tagName): expected $expectedSizeBytes bytes but received ${downloaded.bytesDownloaded} bytes"
                )
            }
            if (expectedTrustedSha256 != null && !downloaded.sha256Hex.equals(expectedTrustedSha256, ignoreCase = true)) {
                stagingFile.delete()
                onMismatch?.invoke(downloaded.sha256Hex, downloaded.bytesDownloaded)
                throw PinnedHashMismatchException(tagName, expectedTrustedSha256, downloaded.sha256Hex)
            }
            val finalFile = versionedFileFor(sourceId, tagName, fileName, downloaded.sha256Hex)
            if (finalFile.exists()) finalFile.delete()
            if (!stagingFile.renameTo(finalFile)) {
                stagingFile.copyTo(finalFile, overwrite = true)
                stagingFile.delete()
            }
            finalFile.setExecutable(false, false)
            return PlacedBlob(finalFile, downloaded.bytesDownloaded, downloaded.sha256Hex)
        } catch (t: Throwable) {
            stagingFile.delete()
            throw t
        }
    }

    companion object {
        private const val RELEASE_PAGE_SIZE = 20
        private const val PICKER_RELEASE_PAGE_SIZE = 25

        fun hasUsableLocalCopy(source: BinarySourceEntity): Boolean {
            val path = source.cachedBlobPath ?: return false
            val f = File(path)
            return f.isFile && f.length() > 0L
        }

        /**
         * Verifies on-disk cached blob integrity against recorded [expectedSizeBytes] and
         * 64-char hex [expectedSha256Hex] before streaming or rolling back.
         */
        fun verifyLocalBlobIntegrity(
            file: File,
            expectedSizeBytes: Long,
            expectedSha256Hex: String?
        ): Boolean {
            if (!file.isFile || file.length() <= 0L) return false
            if (expectedSizeBytes > 0L && file.length() != expectedSizeBytes) return false
            val expectedSha = expectedSha256Hex?.trim()?.lowercase()
            if (!expectedSha.isNullOrBlank() && expectedSha.length == 64 &&
                expectedSha.all { it in '0'..'9' || it in 'a'..'f' }
            ) {
                val actualSha = runCatching { computeFileSha256Hex(file) }.getOrNull() ?: return false
                if (!actualSha.equals(expectedSha, ignoreCase = true)) return false
            }
            return true
        }

        private fun computeFileSha256Hex(file: File): String {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(64 * 1024)
            file.inputStream().use { inp ->
                while (true) {
                    val n = inp.read(buf)
                    if (n == -1) break
                    if (n > 0) digest.update(buf, 0, n)
                }
            }
            return org.mewx.nc.engine.HexCodec.encode(digest.digest(), spaced = false)
        }

        private fun deriveFileNameFromUrl(rawUrl: String): String = runCatching {
            val seg = java.net.URI(rawUrl.trim()).path.orEmpty().substringAfterLast('/').trim()
            seg.takeIf { it.isNotBlank() } ?: "payload.blob"
        }.getOrDefault("payload.blob")

        /**
         * Returns `true` when [source] holds a local downloaded copy that is no longer recoverable
         * from upstream (repo/release deleted or DMCA-blocked, same-tag binary mutated upstream, or
         * the full fetched release list no longer contains the currently pinned tag).
         */
        fun isLocalCopyOrphan(
            source: BinarySourceEntity,
            hasLocalCopy: Boolean = hasUsableLocalCopy(source),
            fetchedReleases: List<GithubReleaseSummary>? = null
        ): Boolean {
            if (!hasLocalCopy || source.kindEnum() == BinarySourceKind.LOCAL_SAF) return false
            if (source.isUpstreamUnavailable || source.isSameTagBinaryChanged) return true
            val pinned = source.activeVersionTag
            if (!pinned.isNullOrBlank() &&
                fetchedReleases != null &&
                fetchedReleases.size < PICKER_RELEASE_PAGE_SIZE &&
                fetchedReleases.none { it.tagName == pinned }
            ) {
                return true
            }
            return false
        }

        /**
         * Pure-Kotlin classifier deriving the exact UI lifecycle state for a [BinarySourceEntity].
         */
        fun computeLifecycleState(
            source: BinarySourceEntity,
            isDownloading: Boolean = false,
            hasLocalCopy: Boolean = hasUsableLocalCopy(source)
        ): BinarySourceLifecycleState {
            if (isDownloading) return BinarySourceLifecycleState.DOWNLOADING
            if (source.kindEnum() == BinarySourceKind.LOCAL_SAF) {
                return BinarySourceLifecycleState.READY
            }
            val hasUpstreamAlert = source.isRepoTransferred ||
                source.isSameTagBinaryChanged ||
                source.isUpstreamUnavailable
            if (!hasLocalCopy) {
                return if (hasUpstreamAlert) {
                    BinarySourceLifecycleState.BLOCKED_NEEDS_REVIEW
                } else {
                    BinarySourceLifecycleState.NOT_DOWNLOADED
                }
            }
            if (hasUpstreamAlert) {
                return BinarySourceLifecycleState.READY_WITH_ALERT
            }
            if (source.hasPendingUpdate) {
                return BinarySourceLifecycleState.READY_UPDATE_AVAILABLE
            }
            return BinarySourceLifecycleState.READY
        }

        /** Removes the persistent `pinned_blobs/<safeId>` directory when a source is deleted. */
        fun deleteLocalBlobsForSource(storageRootDir: File, sourceId: String) {
            val safeId = sanitizeSegment(sourceId, "src")
            val dir = File(storageRootDir, safeId)
            if (dir.exists()) {
                runCatching { dir.deleteRecursively() }
            }
        }

        /**
         * Returns the canonical redirected repo string if any fetched release points to a different
         * owner or renamed repository than [configuredRepo]; otherwise returns null.
         */
        fun detectTransferredRepo(configuredRepo: String, releases: List<GithubReleaseSummary>): String? {
            for (rel in releases) {
                val canonical = rel.canonicalRepo.takeIf { it.isNotBlank() }
                    ?: DefaultRemoteSourceFetcher.extractCanonicalRepo(
                        htmlUrl = rel.htmlUrl,
                        assetUrl = rel.allAssets.firstOrNull()?.downloadUrl
                    )
                    ?: continue
                if (!DefaultRemoteSourceFetcher.isSameRepo(configuredRepo, canonical)) {
                    return canonical
                }
            }
            return null
        }

        fun isSameTagAssetMutated(source: BinarySourceEntity, remoteAsset: GithubAssetInfo): Boolean {
            val remoteSha = remoteAsset.sha256Hex
            val localSha = source.sha256Hex?.takeIf { it.isNotBlank() }
            if (remoteSha != null && localSha != null) {
                return !remoteSha.equals(localSha, ignoreCase = true)
            }
            if (remoteAsset.size > 0L && source.sizeBytes > 0L && remoteAsset.size != source.sizeBytes) {
                return true
            }
            val remoteUpdated = remoteAsset.updatedAt.trim()
            val localUpdated = source.pinnedAssetUpdatedAt?.trim().orEmpty()
            if (remoteUpdated.isNotEmpty() && localUpdated.isNotEmpty() && remoteUpdated != localUpdated) {
                return true
            }
            return false
        }

        fun pickNewestUsableRelease(
            releases: List<GithubReleaseSummary>,
            assetPattern: String,
            currentPinnedTag: String? = null
        ): GithubReleaseSummary? {
            if (releases.isEmpty()) return null
            // 1) Prefer newest stable release matching pattern, then prerelease matching pattern
            val directMatch = releases.firstOrNull { !it.prerelease && selectPreferredAsset(it.matchingAssets, it.allAssets, assetPattern) != null }
                ?: releases.firstOrNull { selectPreferredAsset(it.matchingAssets, it.allAssets, assetPattern) != null }

            // 2) N -> 1 consolidation / asset rename fallback: if a newer release sits AHEAD of
            // currentPinnedTag (or nothing matched the pattern at all) and ships runnable payload
            // binaries compatible with the pattern's platform tag, surface it so updates aren't missed!
            val newestRunnable = releases.firstOrNull {
                !it.prerelease && hasCompatibleRunnableAssets(it, assetPattern)
            } ?: releases.firstOrNull { hasCompatibleRunnableAssets(it, assetPattern) }

            if (directMatch == null) return newestRunnable
            if (currentPinnedTag != null && directMatch.tagName == currentPinnedTag && newestRunnable != null && newestRunnable.tagName != currentPinnedTag) {
                val directIdx = releases.indexOf(directMatch)
                val runnableIdx = releases.indexOf(newestRunnable)
                if (runnableIdx in 0 until directIdx) {
                    return newestRunnable
                }
            }
            return directMatch
        }

        private fun extractPlatformTag(nameOrPattern: String): String? {
            val lower = nameOrPattern.lowercase()
            val hasPs4 = lower.contains("ps4")
            val hasPs5 = lower.contains("ps5")
            return when {
                hasPs4 && !hasPs5 -> "ps4"
                hasPs5 && !hasPs4 -> "ps5"
                else -> null
            }
        }

        /**
         * Prevents shared multi-platform repositories (e.g. shipping both PS4 and PS5 builds) from
         * cross-matching or silently downloading an opposing platform's binary when an asset pattern
         * matches nothing in a single-platform release.
         */
        internal fun isPlatformCompatible(assetName: String, assetPattern: String): Boolean {
            val patternTag = extractPlatformTag(assetPattern)
            val assetTag = extractPlatformTag(assetName)
            if (patternTag != null) {
                return assetTag == patternTag
            }
            val trimmed = assetPattern.trim()
            if (trimmed.isNotEmpty() && trimmed != "*" && assetTag != null) {
                return false
            }
            return true
        }

        private fun hasCompatibleRunnableAssets(rel: GithubReleaseSummary, assetPattern: String): Boolean {
            return rel.allAssets.any {
                DefaultRemoteSourceFetcher.isRunnablePayloadAsset(it.name) &&
                    isPlatformCompatible(it.name, assetPattern)
            }
        }

        /**
         * Resolves a user's currently pinned variant inside [release], preferring an exact match on
         * [resolvedFileName] (and then its version-templated glob) before falling back to
         * [selectPreferredAsset] so secondary variants like `app-14xx.elf` never silently switch to `app.elf`.
         */
        fun selectPinnedAssetOnRelease(
            release: GithubReleaseSummary,
            resolvedFileName: String,
            assetPattern: String
        ): GithubAssetInfo? {
            val trimmedFile = resolvedFileName.trim()
            if (trimmedFile.isNotEmpty()) {
                release.allAssets.firstOrNull { it.name.equals(trimmedFile, ignoreCase = true) }
                    ?.let { return it }
                val template = DefaultRemoteSourceFetcher.suggestAssetPattern(trimmedFile)
                if (template != "*" && !template.equals(trimmedFile, ignoreCase = true)) {
                    val templated = release.allAssets.filter {
                        DefaultRemoteSourceFetcher.matchesAssetPattern(it.name, template)
                    }
                    if (templated.size == 1) return templated.first()
                }
            }
            return selectPreferredAsset(release.matchingAssets, release.allAssets, assetPattern)
        }

        /**
         * Returns the known streamable payload candidates (`.elf`, `.bin`, `.hex`, `.uf2`, `.lua`,
         * `.js`, `.jar`) to present for selection in [release], scoped by [assetPattern] when it
         * matches and falling back to platform-compatible known payload files when [assetPattern]
         * matched nothing (e.g. `N -> 1` consolidation or renamed build).
         */
        fun primarySelectableCandidates(
            release: GithubReleaseSummary,
            assetPattern: String
        ): List<GithubAssetInfo> {
            val trimmed = assetPattern.trim()
            val scoped = if (trimmed.isEmpty() || trimmed == "*") {
                release.allAssets
            } else {
                release.matchingAssets.ifEmpty {
                    release.allAssets.filter { DefaultRemoteSourceFetcher.matchesAssetPattern(it.name, trimmed) }
                }.ifEmpty {
                    release.allAssets.filter { isPlatformCompatible(it.name, trimmed) }
                }
            }
            val known = scoped.filter { DefaultRemoteSourceFetcher.isRunnablePayloadAsset(it.name) }
            if (known.isNotEmpty()) {
                return known.sortedWith(
                    compareBy<GithubAssetInfo>(
                        { DefaultRemoteSourceFetcher.knownPayloadExtensionPriority(it.name) },
                        { it.name.length },
                        { it.name.lowercase() }
                    )
                )
            }
            return scoped
        }

        /**
         * Selects the best asset matching [assetPattern], falling back to platform-compatible
         * runnable payload assets when an `N -> 1` consolidation or filename rename causes
         * [assetPattern] to match nothing.
         */
        fun selectAssetWithFallback(
            release: GithubReleaseSummary,
            assetPattern: String
        ): GithubAssetInfo? {
            return selectPreferredAsset(release.matchingAssets, release.allAssets, assetPattern)
                ?: selectPreferredAsset(
                    matching = release.allAssets.filter {
                        DefaultRemoteSourceFetcher.isRunnablePayloadAsset(it.name) &&
                            isPlatformCompatible(it.name, assetPattern)
                    },
                    all = release.allAssets.filter { isPlatformCompatible(it.name, assetPattern) },
                    pattern = "*"
                )
        }

        /**
         * Determines whether upgrading [source] from [pinnedRel] to [targetRel] requires opening
         * the interactive release/asset picker with release notes instead of silently downloading:
         * - `1 -> N`: old release had <= 1 runnable payload, new release now ships >= 2.
         * - `N -> N` with changed variants: new release added/changed runnable variant names or
         *   dropped the user's pinned filename.
         * - `N -> 1` (or single-file rename): pinned filename no longer matches [source.assetPattern]
         *   and new release consolidated to a different filename.
         */
        fun evaluateUpgradeAssetPrompt(
            source: BinarySourceEntity,
            pinnedRel: GithubReleaseSummary?,
            targetRel: GithubReleaseSummary
        ): AssetSelectionPromptReason? {
            val targetPrimary = targetRel.allAssets.filter { DefaultRemoteSourceFetcher.isRunnablePayloadAsset(it.name) }
            if (targetPrimary.isEmpty()) return null

            val pinnedPrimary = pinnedRel?.allAssets?.filter { DefaultRemoteSourceFetcher.isRunnablePayloadAsset(it.name) }

            val pinnedFile = source.resolvedFileName.trim()
            val targetTemplates = targetPrimary.map {
                DefaultRemoteSourceFetcher.suggestAssetPattern(it.name).lowercase()
            }.toSet()
            val pinnedTemplates = pinnedPrimary?.map {
                DefaultRemoteSourceFetcher.suggestAssetPattern(it.name).lowercase()
            }?.toSet()

            // Case 1: Target release has multiple runnable payloads
            if (targetPrimary.size > 1) {
                // 1 -> N transition (old release only had 1 file, new release split into multiple!)
                if (pinnedTemplates != null && pinnedTemplates.size <= 1) {
                    return AssetSelectionPromptReason.UPGRADE_MULTIPLE_VARIANTS
                }
                // User's pinned filename vanished or pattern matches multiple targets
                val exactStillPresent = pinnedFile.isNotBlank() && targetPrimary.any { it.name.equals(pinnedFile, ignoreCase = true) }
                val patternMatchedPrimary = targetPrimary.filter { DefaultRemoteSourceFetcher.matchesAssetPattern(it.name, source.assetPattern) }
                if (!exactStillPresent && patternMatchedPrimary.size != 1) {
                    return AssetSelectionPromptReason.UPGRADE_MULTIPLE_VARIANTS
                }
                // N -> N where new variant templates were introduced (ignoring version-number bumps)
                if (pinnedTemplates != null && (targetTemplates - pinnedTemplates).isNotEmpty()) {
                    return AssetSelectionPromptReason.UPGRADE_MULTIPLE_VARIANTS
                }
                return null
            }

            // Case 2: Target release has exactly 1 runnable payload (check N -> 1 consolidation / rename)
            val onlyAsset = targetPrimary.first()
            val patternMatchesSingle = DefaultRemoteSourceFetcher.matchesAssetPattern(onlyAsset.name, source.assetPattern)
            val sameAsPinned = pinnedFile.isNotBlank() && onlyAsset.name.equals(pinnedFile, ignoreCase = true)
            if (!sameAsPinned && !patternMatchesSingle) {
                return AssetSelectionPromptReason.UPGRADE_ASSET_CONSOLIDATED
            }
            return null
        }

        fun sanitizeSegment(raw: String, fallback: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.contains("..")) return fallback
            val cleaned = trimmed
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .trimStart('.')
                .take(80)
            return if (cleaned.isBlank() || cleaned.none { it.isLetterOrDigit() }) fallback else cleaned
        }

        private val CHECKSUM_OR_TEXT_EXTENSIONS = listOf(
            ".sha256", ".sha512", ".sha1", ".md5", ".sig", ".asc", ".txt"
        )
        private val ARCHIVE_EXTENSIONS = listOf(
            ".zip", ".7z", ".tar.gz", ".tgz", ".tar.xz", ".rar"
        )

        private fun assetExtensionPriority(fileName: String): Int {
            val lower = fileName.lowercase()
            return when {
                lower.endsWith(".elf") -> 0
                lower.endsWith(".bin") -> 1
                lower.endsWith(".hex") || lower.endsWith(".uf2") -> 2
                lower.endsWith(".lua") || lower.endsWith(".js") || lower.endsWith(".jar") -> 3
                ARCHIVE_EXTENSIONS.any { lower.endsWith(it) } -> 5
                CHECKSUM_OR_TEXT_EXTENSIONS.any { lower.endsWith(it) } -> 6
                else -> 4
            }
        }

        /**
         * Deterministically picks the canonical binary asset when multiple files match [pattern].
         *
         * Ranking order (prevents alphabetical hazards where suffixed builds like `tool-alt.elf`
         * or `daemon-install.elf` sort before `tool.elf` / `daemon.elf` because '-' < '.'):
         * 1. Exact case-insensitive literal match when [pattern] contains no wildcards.
         * 2. Binary extension priority (`.elf` > `.bin` > `.lua`/`.js` > other > archives > checksums).
         * 3. Shortest filename first (canonical base build over suffixed/special-variant builds).
         * 4. Case-insensitive lexicographical tie-breaker.
         */
        fun selectPreferredAsset(
            matching: List<GithubAssetInfo>,
            all: List<GithubAssetInfo>,
            pattern: String
        ): GithubAssetInfo? {
            val trimmedPattern = pattern.trim()
            val candidates = when {
                matching.isNotEmpty() -> matching
                trimmedPattern == "*" || trimmedPattern.isEmpty() -> all
                else -> return null
            }
            if (candidates.isEmpty()) return null

            val isLiteralPattern = trimmedPattern.isNotEmpty() &&
                !trimmedPattern.contains('*') &&
                !trimmedPattern.contains('?')
            val comparator = compareBy<GithubAssetInfo>(
                { if (isLiteralPattern && it.name.equals(trimmedPattern, ignoreCase = true)) 0 else 1 },
                { assetExtensionPriority(it.name) },
                { it.name.length },
                { it.name.lowercase() }
            )
            return candidates.minWithOrNull(comparator)
        }
    }
}
