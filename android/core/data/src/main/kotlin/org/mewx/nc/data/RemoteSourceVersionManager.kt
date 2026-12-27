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
 * Thrown when re-downloading a previously pinned tag returns bytes whose SHA-256 no longer matches
 * the user's previously trusted [expectedSha256]. Prevents silently streaming a mutated binary.
 */
class PinnedHashMismatchException(
    val tag: String,
    val expectedSha256: String,
    val actualSha256: String
) : IOException(
    "Integrity check failed for $tag: expected SHA-256 ${expectedSha256.take(12)}…, got ${actualSha256.take(12)}…"
)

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
        val pinnedTag: String,
        val alternativeLatestTag: String?,
        val reason: String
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
 *    a pinned binary whose upstream release was later yanked).
 * 2. **Non-destructive update checks**: [checkForUpdate] NEVER overwrites the user's pinned file or hash.
 *    - Detects newer tags (`v1.8` -> `v1.9` -> [UpdateCheckOutcome.UpdateAvailable]).
 *    - Detects silent binary mutations under the SAME tag via GitHub `asset.digest` (SHA-256), falling
 *      back to `size` / `updated_at` ([UpdateCheckOutcome.SameTagBinaryChanged]).
 *    - Detects deleted/yanked releases or 404 repos while keeping local copies 100% intact and sendable
 *      ([UpdateCheckOutcome.UpstreamRemoved]).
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
            if (httpErr.httpCode == 404 && currentTag != null && hasLocalFile) {
                return markUpstreamRemoved(
                    source = source,
                    pinnedTag = currentTag,
                    altLatest = null,
                    altAsset = null,
                    checkedAt = checkedAt,
                    reason = httpErr.message ?: "Repository or releases removed (HTTP 404)"
                )
            }
            throw httpErr
        }

        val latestRel = pickNewestUsableRelease(releases, source.assetPattern)
        val latestAsset = latestRel?.let { selectPreferredAsset(it.matchingAssets, it.allAssets, source.assetPattern) }

        // 1. Source has never been downloaded/pinned yet
        if (currentTag == null) {
            if (latestRel == null || latestAsset == null) {
                throw IOException("No release asset matched '${source.assetPattern}' in ${source.uriOrUrl}")
            }
            val updated = source.copy(
                upstreamStatus = UpstreamSyncStatus.NORMAL.name,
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

        // 2. Repository exists, but has zero releases left while we still have a valid local copy
        if (releases.isEmpty()) {
            if (hasLocalFile) {
                return markUpstreamRemoved(
                    source = source,
                    pinnedTag = currentTag,
                    altLatest = null,
                    altAsset = null,
                    checkedAt = checkedAt,
                    reason = "All public releases were removed from ${source.uriOrUrl}"
                )
            }
            throw IOException("No public releases found for ${source.uriOrUrl}")
        }

        // 3. Inspect our exact pinned tag inside the fetched release window
        val pinnedRel = releases.firstOrNull { it.tagName == currentTag }
        if (pinnedRel != null) {
            val pinnedAsset = selectPreferredAsset(pinnedRel.matchingAssets, pinnedRel.allAssets, source.assetPattern)
            if (pinnedAsset == null && hasLocalFile) {
                // Release tag still exists, but the matching binary asset was deleted from it!
                return markUpstreamRemoved(
                    source = source,
                    pinnedTag = currentTag,
                    altLatest = latestRel?.takeIf { it.tagName != currentTag },
                    altAsset = if (latestRel?.tagName != currentTag) latestAsset else null,
                    checkedAt = checkedAt,
                    reason = "Asset matching '${source.assetPattern}' was removed from release $currentTag"
                )
            }
            if (pinnedAsset != null && isSameTagAssetMutated(source, pinnedAsset)) {
                val updated = source.copy(
                    upstreamStatus = UpstreamSyncStatus.SAME_TAG_BINARY_CHANGED.name,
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
        } else if (releases.size < RELEASE_PAGE_SIZE && hasLocalFile) {
            // We received EVERY release in the repo (< page size) and our pinned tag is genuinely gone!
            return markUpstreamRemoved(
                source = source,
                pinnedTag = currentTag,
                altLatest = latestRel,
                altAsset = latestAsset,
                checkedAt = checkedAt,
                reason = "Release '$currentTag' was deleted or yanked upstream"
            )
        }

        // 4. Pinned tag is intact (or older than page window): check if a newer release exists
        if (latestRel != null && latestAsset != null && latestRel.tagName != currentTag) {
            val updated = source.copy(
                upstreamStatus = UpstreamSyncStatus.UPDATE_AVAILABLE.name,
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

    private suspend fun markUpstreamRemoved(
        source: BinarySourceEntity,
        pinnedTag: String,
        altLatest: GithubReleaseSummary?,
        altAsset: GithubAssetInfo?,
        checkedAt: Long,
        reason: String
    ): UpdateCheckOutcome.UpstreamRemoved {
        val updated = source.copy(
            upstreamStatus = UpstreamSyncStatus.UPSTREAM_REMOVED.name,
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
            reason = reason
        )
    }

    /**
     * Ensures a ready-to-stream local blob exists on disk, strictly honoring the user's pinned version.
     * - If local file exists -> ALWAYS returns it offline (even if upstream was deleted or changed!).
     * - If local file is missing AND a previous trusted `sha256Hex` existed for a pinned tag -> enforces
     *   TOFU integrity check on re-download, throwing [PinnedHashMismatchException] if the binary mutated!
     */
    suspend fun ensurePinnedBlobReady(
        source: BinarySourceEntity,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Pair<BinarySourceEntity, File> {
        val existingFile = source.cachedBlobPath?.let { File(it) }?.takeIf { it.isFile && it.length() > 0L }
        if (existingFile != null) {
            return source to existingFile
        }

        return when (source.kindEnum()) {
            BinarySourceKind.HTTPS_URL -> {
                val dest = downloadIntoHashKeyedPath(
                    sourceId = source.id,
                    tagName = "direct",
                    fileName = source.resolvedFileName.ifBlank { "payload.blob" },
                    url = source.uriOrUrl,
                    expectedTrustedSha256 = source.sha256Hex,
                    onMismatch = null,
                    onProgress = onProgress
                )
                val updated = source.copy(
                    resolvedDownloadUrl = source.uriOrUrl,
                    cachedBlobPath = dest.file.absolutePath,
                    sizeBytes = dest.bytesDownloaded,
                    sha256Hex = dest.sha256Hex,
                    upstreamStatus = UpstreamSyncStatus.NORMAL.name,
                    updatedAtMs = nowMs()
                )
                persistSource(updated)
                updated to dest.file
            }
            BinarySourceKind.GITHUB_RELEASE -> {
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
                        updatedAtMs = nowMs()
                    )
                    persistSource(updated)
                    return updated to dest.file
                }

                // 2) Pinned tag without URL -> locate exact tag in release list
                if (!pinned.isNullOrBlank()) {
                    val releases = fetcher.listGithubReleases(source.uriOrUrl, source.assetPattern, perPage = 25)
                    val targetRel = releases.firstOrNull { it.tagName == pinned }
                        ?: throw IOException("Pinned release '$pinned' was not found in ${source.uriOrUrl}")
                    val asset = selectPreferredAsset(targetRel.matchingAssets, targetRel.allAssets, source.assetPattern)
                        ?: throw IOException("No asset matching '${source.assetPattern}' in release $pinned")
                    if (expectedSha != null && asset.sha256Hex != null && !asset.sha256Hex.equals(expectedSha, true)) {
                        persistSource(
                            source.copy(
                                upstreamStatus = UpstreamSyncStatus.SAME_TAG_BINARY_CHANGED.name,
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
                    val installed = installSpecificRelease(source, targetRel.tagName, asset, onProgress = onProgress)
                    return installed to File(installed.cachedBlobPath!!)
                }

                // 3) First-time download (unpinned preset): fetch latest ONCE and pin that version!
                val relResult = fetcher.fetchLatestGithubRelease(source.uriOrUrl, source.assetPattern, etag = null)
                val rel = relResult as? GithubReleaseResult.Release
                    ?: throw IOException("Unable to resolve initial release for ${source.uriOrUrl}")
                val asset = selectPreferredAsset(rel.matchingAssets, rel.allAssets, source.assetPattern)
                    ?: throw IOException(
                        "No release asset matched '${source.assetPattern}' in ${rel.repo} (${rel.tagName})"
                    )
                val installed = installSpecificRelease(
                    source = source,
                    tagName = rel.tagName,
                    asset = asset,
                    etag = rel.etag,
                    onProgress = onProgress
                )
                installed to File(installed.cachedBlobPath!!)
            }
            BinarySourceKind.LOCAL_SAF -> throw IllegalArgumentException("LOCAL_SAF sources are read directly via ContentResolver")
        }
    }

    /**
     * Explicitly applies a pending update (`v1.8 -> v1.9`) OR accepts a same-tag re-upload (`v1.8` new hash).
     * Atomically preserves the old binary in `previous*` for 1-tap offline rollback; on failure, old copy is untouched.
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
        val asset = GithubAssetInfo(
            name = targetFileName,
            downloadUrl = targetUrl,
            size = source.latestAvailableSizeBytes,
            updatedAt = source.latestAvailableUpdatedAt.orEmpty(),
            digest = source.latestAvailableSha256Hex?.let { "sha256:$it" }
        )
        return installSpecificRelease(source, targetTag, asset, onProgress = onProgress)
    }

    /**
     * Downloads and activates a user-chosen release tag & asset into a hash-keyed persistent path
     * (`<id>/<tag>-<sha8>/<file>`). Preserves previous copy whenever tag OR SHA-256 differs!
     */
    suspend fun installSpecificRelease(
        source: BinarySourceEntity,
        tagName: String,
        asset: GithubAssetInfo,
        etag: String? = null,
        updateAssetPattern: Boolean = false,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): BinarySourceEntity {
        val placed = downloadIntoHashKeyedPath(
            sourceId = source.id,
            tagName = tagName,
            fileName = asset.name,
            url = asset.downloadUrl,
            expectedTrustedSha256 = null, // Explicit user action accepts the chosen release's hash
            onMismatch = null,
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

        val clearsPending = source.latestAvailableTag == tagName || source.isSameTagBinaryChanged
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
     * Exports the local pinned copy to an external [OutputStream] (e.g. Android SAF `CreateDocument`)
     * so users can back up a rare or yanked ELF binary safely.
     */
    fun exportLocalCopyTo(source: BinarySourceEntity, output: OutputStream): Long {
        val localFile = source.cachedBlobPath?.let { File(it) }?.takeIf { it.isFile && it.length() > 0L }
            ?: throw IOException("No local downloaded copy available to export for ${source.name}")
        return localFile.inputStream().use { input ->
            input.copyTo(output, bufferSize = 64 * 1024)
        }
    }

    suspend fun listReleasesForPicker(repoSpec: String): List<GithubReleaseSummary> =
        fetcher.listGithubReleases(repoSpec, assetPattern = "*", perPage = 15)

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
        onMismatch: (suspend (actualSha: String, actualSize: Long) -> Unit)?,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
    ): PlacedBlob {
        val stagingDir = File(File(storageRootDir, sanitizeSegment(sourceId, "src")), "_incoming").apply { mkdirs() }
        val stagingFile = File(stagingDir, "${System.nanoTime()}.tmp")
        try {
            val downloaded = fetcher.downloadNonExecutableBlob(url, stagingFile, onProgress)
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

        fun hasUsableLocalCopy(source: BinarySourceEntity): Boolean {
            val path = source.cachedBlobPath ?: return false
            val f = File(path)
            return f.isFile && f.length() > 0L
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
            assetPattern: String
        ): GithubReleaseSummary? {
            if (releases.isEmpty()) return null
            // Prefer newest stable release with a matching asset; fall back to prerelease if no stable matches
            return releases.firstOrNull { !it.prerelease && selectPreferredAsset(it.matchingAssets, it.allAssets, assetPattern) != null }
                ?: releases.firstOrNull { selectPreferredAsset(it.matchingAssets, it.allAssets, assetPattern) != null }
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

        fun selectPreferredAsset(
            matching: List<GithubAssetInfo>,
            all: List<GithubAssetInfo>,
            pattern: String
        ): GithubAssetInfo? {
            if (matching.isNotEmpty()) {
                return matching.firstOrNull { it.name.endsWith(".elf", ignoreCase = true) }
                    ?: matching.firstOrNull { it.name.endsWith(".bin", ignoreCase = true) }
                    ?: matching.first()
            }
            if (pattern.trim() == "*" || pattern.isBlank()) {
                return all.firstOrNull { it.name.endsWith(".elf", ignoreCase = true) }
                    ?: all.firstOrNull { it.name.endsWith(".bin", ignoreCase = true) }
                    ?: all.firstOrNull()
            }
            return null
        }
    }
}
