package org.mewx.nc.data

import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.engine.DefaultRemoteSourceFetcher
import org.mewx.nc.engine.GithubAssetInfo
import org.mewx.nc.engine.GithubReleaseResult
import org.mewx.nc.engine.GithubReleaseSummary
import org.mewx.nc.engine.RemoteSourceFetcher
import java.io.File
import java.io.IOException

sealed interface UpdateCheckOutcome {
    data class UpdateAvailable(
        val updatedEntity: BinarySourceEntity,
        val currentTag: String,
        val latestTag: String,
        val latestFileName: String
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
 * Pure-Kotlin versioned release & cache manager for remote binary sources (GitHub / Forgejo / HTTPS).
 *
 * Core invariants:
 * 1. [checkForUpdate] NEVER overwrites the user's pinned/cached version or file on disk.
 *    If a newer tag exists (e.g. pinned `v1.8`, remote `v1.9`), it ONLY records `latestAvailable*`
 *    so the UI can notify the user without breaking their working copy.
 * 2. [ensurePinnedBlobReady] ALWAYS serves the user's pinned/cached version when present on disk,
 *    even if a newer update is pending.
 * 3. [applyPendingUpdate] and [installSpecificRelease] download into an isolated versioned path
 *    (`cacheRoot/<safeId>/<safeTag>/<safeFile>`) and atomically retain the previous version for
 *    1-tap [rollbackToPreviousVersion]. If a download fails, the existing pinned copy stays intact.
 */
class RemoteSourceVersionManager(
    private val cacheRootDir: File,
    private val fetcher: RemoteSourceFetcher,
    private val persistSource: suspend (BinarySourceEntity) -> Unit,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    /**
     * Checks whether a newer release is available WITHOUT overwriting the user's active pinned version.
     */
    suspend fun checkForUpdate(source: BinarySourceEntity): UpdateCheckOutcome {
        require(source.kindEnum() == BinarySourceKind.GITHUB_RELEASE) {
            "Update check only applies to GitHub / Forgejo release sources"
        }
        val currentTag = source.activeVersionTag
        val checkedAt = nowMs()

        return when (
            val relResult = fetcher.fetchLatestGithubRelease(
                ownerRepo = source.uriOrUrl,
                assetPattern = source.assetPattern,
                etag = if (currentTag != null) source.cachedEtag else null
            )
        ) {
            is GithubReleaseResult.NotModified -> {
                val updated = source.copy(lastCheckedAtMs = checkedAt)
                persistSource(updated)
                UpdateCheckOutcome.UpToDate(updated, currentTag ?: "")
            }
            is GithubReleaseResult.Release -> {
                val asset = selectPreferredAsset(relResult.matchingAssets, relResult.allAssets, source.assetPattern)
                    ?: throw IOException(
                        "No release asset matched '${source.assetPattern}' in ${relResult.repo} (${relResult.tagName})"
                    )
                if (currentTag == null) {
                    // Source has never been downloaded yet; record metadata without forcing download.
                    val updated = source.copy(
                        latestAvailableTag = relResult.tagName,
                        latestAvailableFileName = asset.name,
                        latestAvailableDownloadUrl = asset.downloadUrl,
                        latestAvailableSizeBytes = asset.size,
                        cachedEtag = relResult.etag ?: source.cachedEtag,
                        lastCheckedAtMs = checkedAt
                    )
                    persistSource(updated)
                    UpdateCheckOutcome.InitialMetadataDiscovered(updated, relResult.tagName, asset.name)
                } else if (relResult.tagName != currentTag) {
                    // Non-destructive notice: preserve pinnedTag, cachedTag, cachedBlobPath, sha256Hex!
                    val updated = source.copy(
                        latestAvailableTag = relResult.tagName,
                        latestAvailableFileName = asset.name,
                        latestAvailableDownloadUrl = asset.downloadUrl,
                        latestAvailableSizeBytes = asset.size,
                        lastCheckedAtMs = checkedAt
                    )
                    persistSource(updated)
                    UpdateCheckOutcome.UpdateAvailable(updated, currentTag, relResult.tagName, asset.name)
                } else {
                    val updated = source.copy(
                        latestAvailableTag = null,
                        latestAvailableFileName = null,
                        latestAvailableDownloadUrl = null,
                        latestAvailableSizeBytes = -1L,
                        cachedEtag = relResult.etag ?: source.cachedEtag,
                        lastCheckedAtMs = checkedAt
                    )
                    persistSource(updated)
                    UpdateCheckOutcome.UpToDate(updated, currentTag)
                }
            }
        }
    }

    /**
     * Ensures a ready-to-stream local blob exists on disk, strictly honoring the user's pinned version.
     * NEVER auto-upgrades to `latestAvailableTag`.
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
                val dest = versionedFileFor(source.id, "direct", source.resolvedFileName.ifBlank { "payload.blob" })
                val blob = fetcher.downloadNonExecutableBlob(source.uriOrUrl, dest, onProgress)
                val updated = source.copy(
                    resolvedDownloadUrl = source.uriOrUrl,
                    cachedBlobPath = blob.file.absolutePath,
                    sizeBytes = blob.bytesDownloaded,
                    sha256Hex = blob.sha256Hex,
                    updatedAtMs = nowMs()
                )
                persistSource(updated)
                updated to blob.file
            }
            BinarySourceKind.GITHUB_RELEASE -> {
                val pinned = source.activeVersionTag
                // 1) If exact pinned URL is already known, download THAT exact pinned version!
                if (!pinned.isNullOrBlank() && source.resolvedDownloadUrl.isNotBlank()) {
                    val fileName = source.resolvedFileName.ifBlank { "release.blob" }
                    val dest = versionedFileFor(source.id, pinned, fileName)
                    val blob = fetcher.downloadNonExecutableBlob(source.resolvedDownloadUrl, dest, onProgress)
                    val updated = source.copy(
                        pinnedTag = pinned,
                        cachedTag = pinned,
                        cachedBlobPath = blob.file.absolutePath,
                        sizeBytes = blob.bytesDownloaded,
                        sha256Hex = blob.sha256Hex,
                        updatedAtMs = nowMs()
                    )
                    persistSource(updated)
                    return updated to blob.file
                }

                // 2) If pinned tag exists without URL, find that specific tag in releases list.
                if (!pinned.isNullOrBlank()) {
                    val releases = fetcher.listGithubReleases(source.uriOrUrl, source.assetPattern, perPage = 25)
                    val targetRel = releases.firstOrNull { it.tagName == pinned }
                        ?: throw IOException("Pinned release '$pinned' was not found in ${source.uriOrUrl}")
                    val asset = selectPreferredAsset(targetRel.matchingAssets, targetRel.allAssets, source.assetPattern)
                        ?: throw IOException("No asset matching '${source.assetPattern}' in release $pinned")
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
     * Explicitly applies a pending update (`latestAvailableTag`) chosen by the user.
     * Preserves the old version in `previous*` for instant rollback; on failure, leaves current version untouched.
     */
    suspend fun applyPendingUpdate(
        source: BinarySourceEntity,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): BinarySourceEntity {
        val targetTag = source.latestAvailableTag?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("No pending update available for ${source.name}")
        val targetUrl = source.latestAvailableDownloadUrl?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Missing download URL for pending update $targetTag")
        val targetFileName = source.latestAvailableFileName?.takeIf { it.isNotBlank() } ?: source.resolvedFileName.ifBlank { "asset.blob" }
        val asset = GithubAssetInfo(
            name = targetFileName,
            downloadUrl = targetUrl,
            size = source.latestAvailableSizeBytes
        )
        return installSpecificRelease(source, targetTag, asset, onProgress = onProgress)
    }

    /**
     * Downloads and activates a user-chosen release tag & asset (e.g. switching from v1.8 to v1.9 or pinning an older tag).
     * Atomically preserves the currently cached version in `previous*` so failures never destroy working copies.
     */
    suspend fun installSpecificRelease(
        source: BinarySourceEntity,
        tagName: String,
        asset: GithubAssetInfo,
        etag: String? = null,
        updateAssetPattern: Boolean = false,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): BinarySourceEntity {
        val dest = versionedFileFor(source.id, tagName, asset.name)
        val blob = fetcher.downloadNonExecutableBlob(asset.downloadUrl, dest, onProgress)

        val currentTag = source.activeVersionTag
        val currentBlobExists = source.cachedBlobPath?.let { File(it) }?.let { it.isFile && it.length() > 0L } == true
        val preservePrevious = currentBlobExists && !currentTag.isNullOrBlank() && currentTag != tagName

        val nextPattern = if (updateAssetPattern) {
            DefaultRemoteSourceFetcher.suggestAssetPattern(asset.name)
        } else {
            source.assetPattern
        }

        val clearsPending = source.latestAvailableTag == tagName
        val updated = source.copy(
            assetPattern = nextPattern,
            pinnedTag = tagName,
            cachedTag = tagName,
            resolvedFileName = asset.name,
            resolvedDownloadUrl = asset.downloadUrl,
            cachedBlobPath = blob.file.absolutePath,
            cachedEtag = etag ?: source.cachedEtag,
            sizeBytes = blob.bytesDownloaded,
            sha256Hex = blob.sha256Hex,
            latestAvailableTag = if (clearsPending) null else source.latestAvailableTag,
            latestAvailableFileName = if (clearsPending) null else source.latestAvailableFileName,
            latestAvailableDownloadUrl = if (clearsPending) null else source.latestAvailableDownloadUrl,
            latestAvailableSizeBytes = if (clearsPending) -1L else source.latestAvailableSizeBytes,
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
     * Rolls back to the immediately preceding cached version without requiring network access.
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
        val updated = source.copy(
            pinnedTag = prevTag,
            cachedTag = prevTag,
            resolvedFileName = source.previousFileName.orEmpty().ifBlank { prevFile.name },
            cachedBlobPath = prevFile.absolutePath,
            sha256Hex = source.previousSha256Hex,
            sizeBytes = if (source.previousSizeBytes > 0L) source.previousSizeBytes else prevFile.length(),
            // Preserve the rolled-from version as latestAvailableTag so user sees it is still newer if desired
            latestAvailableTag = currentTag ?: source.latestAvailableTag,
            latestAvailableFileName = source.resolvedFileName.takeIf { it.isNotBlank() } ?: source.latestAvailableFileName,
            latestAvailableDownloadUrl = source.resolvedDownloadUrl.takeIf { it.isNotBlank() } ?: source.latestAvailableDownloadUrl,
            latestAvailableSizeBytes = if (source.sizeBytes > 0L) source.sizeBytes else source.latestAvailableSizeBytes,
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

    suspend fun listReleasesForPicker(repoSpec: String): List<GithubReleaseSummary> =
        fetcher.listGithubReleases(repoSpec, assetPattern = "*", perPage = 15)

    fun versionedFileFor(sourceId: String, tagName: String, fileName: String): File {
        val safeId = sanitizeSegment(sourceId, "src")
        val safeTag = sanitizeSegment(tagName, "latest")
        val safeFile = sanitizeSegment(fileName, "payload.blob")
        val dir = File(File(cacheRootDir, safeId), safeTag)
        dir.mkdirs()
        return File(dir, safeFile)
    }

    companion object {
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
                // Prefer .elf then .bin within pattern matches if wildcard matched extra files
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
