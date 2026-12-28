package org.mewx.nc.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.UpstreamSyncStatus
import org.mewx.nc.engine.DownloadedBlob
import org.mewx.nc.engine.GithubAssetInfo
import org.mewx.nc.engine.GithubReleaseResult
import org.mewx.nc.engine.GithubReleaseSummary
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.RemoteSourceErrorKind
import org.mewx.nc.engine.RemoteSourceFetcher
import org.mewx.nc.engine.RemoteSourceHttpException
import org.mewx.nc.engine.RemoteStreamHandle
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files

class RemoteSourceVersionManagerTest {

    private class FakeFetcher : RemoteSourceFetcher {
        var latestRelease: GithubReleaseResult = GithubReleaseResult.NotModified(null)
        var releasesList: List<GithubReleaseSummary> = emptyList()
        var listError: Throwable? = null
        var latestError: Throwable? = null
        val blobsByUrl = mutableMapOf<String, ByteArray>()
        var failDownloadForUrl: String? = null
        var downloadCallCount: Int = 0

        override suspend fun fetchLatestGithubRelease(
            ownerRepo: String,
            assetPattern: String,
            etag: String?
        ): GithubReleaseResult {
            latestError?.let { throw it }
            return latestRelease
        }

        override suspend fun listGithubReleases(
            ownerRepo: String,
            assetPattern: String,
            perPage: Int
        ): List<GithubReleaseSummary> {
            listError?.let { throw it }
            return releasesList
        }

        override suspend fun downloadNonExecutableBlob(
            url: String,
            destinationFile: File,
            onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
        ): DownloadedBlob {
            downloadCallCount++
            if (url == failDownloadForUrl) {
                throw IOException("Simulated download network failure for $url")
            }
            val bytes = blobsByUrl[url] ?: throw IOException("No fake blob registered for $url")
            destinationFile.parentFile?.mkdirs()
            destinationFile.writeBytes(bytes)
            onProgress(bytes.size.toLong(), bytes.size.toLong())
            return DownloadedBlob(
                file = destinationFile,
                bytesDownloaded = bytes.size.toLong(),
                sha256Hex = HexCodec.sha256Hex(bytes),
                sourceUrl = url
            )
        }

        override suspend fun openRemoteStream(url: String): RemoteStreamHandle {
            throw UnsupportedOperationException()
        }
    }

    private fun releaseSummary(
        tag: String,
        asset: GithubAssetInfo,
        repo: String = "demo/tool",
        canonicalRepo: String = repo
    ) = GithubReleaseSummary(
        repo = repo,
        tagName = tag,
        releaseName = tag,
        htmlUrl = "https://github.com/$canonicalRepo/releases/tag/$tag",
        publishedAt = "2026-12-27T00:00:00Z",
        prerelease = false,
        matchingAssets = listOf(asset),
        allAssets = listOf(asset),
        canonicalRepo = canonicalRepo
    )

    @Test
    fun checkForUpdateNotifiesWithoutOverwritingPinnedV18AndSupportsUpgradeAndRollback() = runBlocking {
        val tmpDir = Files.createTempDirectory("ncng-ver-test").toFile()
        try {
            val v18Bytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 8)
            val v19Bytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 9)
            val v18Sha = HexCodec.sha256Hex(v18Bytes)
            val v19Sha = HexCodec.sha256Hex(v19Bytes)

            val fetcher = FakeFetcher().apply {
                blobsByUrl["https://dl.test/tool-1.8.elf"] = v18Bytes
                blobsByUrl["https://dl.test/tool-1.9.elf"] = v19Bytes
            }
            var saved: BinarySourceEntity? = null
            val manager = RemoteSourceVersionManager(tmpDir, fetcher, persistSource = { saved = it })

            val base = BinarySourceEntity(
                id = "src-tool",
                name = "Demo Tool",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "demo/tool",
                assetPattern = "tool-*.elf"
            )

            // 1. User pins & installs v1.8
            val v18Asset = GithubAssetInfo(
                name = "tool-1.8.elf",
                downloadUrl = "https://dl.test/tool-1.8.elf",
                size = v18Bytes.size.toLong(),
                updatedAt = "2026-11-01T00:00:00Z",
                digest = "sha256:$v18Sha"
            )
            val pinnedV18 = manager.installSpecificRelease(base, "v1.8", v18Asset)
            assertEquals("v1.8", pinnedV18.pinnedTag)
            assertEquals(v18Sha, pinnedV18.sha256Hex)
            assertFalse(pinnedV18.hasPendingUpdate)

            // 2. Remote publishes v1.9 alongside intact v1.8 -> checkForUpdate ONLY notifies, NEVER overwrites v1.8!
            val v19Asset = GithubAssetInfo(
                name = "tool-1.9.elf",
                downloadUrl = "https://dl.test/tool-1.9.elf",
                size = v19Bytes.size.toLong(),
                updatedAt = "2026-12-27T00:00:00Z",
                digest = "sha256:$v19Sha"
            )
            fetcher.releasesList = listOf(releaseSummary("v1.9", v19Asset), releaseSummary("v1.8", v18Asset))

            val outcome = manager.checkForUpdate(pinnedV18)
            assertTrue(outcome is UpdateCheckOutcome.UpdateAvailable)
            val notified = (outcome as UpdateCheckOutcome.UpdateAvailable).updatedEntity
            assertEquals("v1.8", notified.pinnedTag)
            assertEquals("v1.9", notified.latestAvailableTag)
            assertEquals(UpstreamSyncStatus.UPDATE_AVAILABLE, notified.upstreamStatusEnum())
            assertTrue(notified.hasPendingUpdate)
            assertEquals(v18Sha, notified.sha256Hex)

            // 3. Sending while update is pending MUST STILL stream v1.8!
            val (resolvedForSend, fileToSend) = manager.ensurePinnedBlobReady(notified)
            assertEquals("v1.8", resolvedForSend.activeVersionTag)
            assertArrayEquals(v18Bytes, fileToSend.readBytes())

            // 4. Failed upgrade attempt MUST NOT corrupt or replace v1.8!
            fetcher.failDownloadForUrl = "https://dl.test/tool-1.9.elf"
            var failed = false
            try {
                manager.applyPendingUpdate(notified)
            } catch (_: IOException) {
                failed = true
            }
            assertTrue(failed)
            assertEquals("v1.8", saved?.pinnedTag)
            assertArrayEquals(v18Bytes, File(notified.cachedBlobPath!!).readBytes())

            // 5. Explicit user-triggered upgrade to v1.9 succeeds & preserves v1.8 for rollback!
            fetcher.failDownloadForUrl = null
            val upgradedV19 = manager.applyPendingUpdate(notified)
            assertEquals("v1.9", upgradedV19.pinnedTag)
            assertEquals(UpstreamSyncStatus.NORMAL, upgradedV19.upstreamStatusEnum())
            assertNull(upgradedV19.latestAvailableTag)
            assertTrue(upgradedV19.canRollback)
            assertEquals("v1.8", upgradedV19.previousTag)
            assertArrayEquals(v19Bytes, File(upgradedV19.cachedBlobPath!!).readBytes())

            // 6. Rollback restores v1.8 immediately offline!
            val rolledBack = manager.rollbackToPreviousVersion(upgradedV19)
            assertEquals("v1.8", rolledBack.pinnedTag)
            assertEquals("v1.9", rolledBack.latestAvailableTag)
            assertArrayEquals(v18Bytes, File(rolledBack.cachedBlobPath!!).readBytes())
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun detectsSameTagBinaryMutationPreservesLocalAndSupportsSameTagHashRollback() = runBlocking {
        val tmpDir = Files.createTempDirectory("ncng-sametag-test").toFile()
        try {
            val origBytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 0, 0, 1)
            val mutatedBytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 9, 9, 9, 9)
            val origSha = HexCodec.sha256Hex(origBytes)
            val mutatedSha = HexCodec.sha256Hex(mutatedBytes)

            val fetcher = FakeFetcher().apply {
                blobsByUrl["https://dl.test/v1.8/tool.elf"] = origBytes
            }
            val manager = RemoteSourceVersionManager(tmpDir, fetcher, persistSource = {})
            val base = BinarySourceEntity(
                id = "src-sametag",
                name = "Mutable Tool",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "demo/tool",
                assetPattern = "tool.elf"
            )

            // 1. Pin original v1.8
            val origAsset = GithubAssetInfo(
                name = "tool.elf",
                downloadUrl = "https://dl.test/v1.8/tool.elf",
                size = origBytes.size.toLong(),
                updatedAt = "2026-12-01T10:00:00Z",
                digest = "sha256:$origSha"
            )
            val pinnedOrig = manager.installSpecificRelease(base, "v1.8", origAsset)

            // 2. Author silently re-uploads a different binary under the EXACT SAME TAG v1.8!
            fetcher.blobsByUrl["https://dl.test/v1.8/tool.elf"] = mutatedBytes
            val mutatedAsset = origAsset.copy(
                updatedAt = "2026-12-27T12:00:00Z",
                digest = "sha256:$mutatedSha"
            )
            fetcher.releasesList = listOf(releaseSummary("v1.8", mutatedAsset))

            val outcome = manager.checkForUpdate(pinnedOrig)
            assertTrue(outcome is UpdateCheckOutcome.SameTagBinaryChanged)
            val warned = (outcome as UpdateCheckOutcome.SameTagBinaryChanged).updatedEntity
            assertTrue(warned.isSameTagBinaryChanged)
            assertTrue(warned.hasPendingUpdate)
            assertEquals(origSha, warned.sha256Hex)
            assertEquals(mutatedSha, warned.latestAvailableSha256Hex)

            // 3. Default Send MUST still stream original trusted v1.8 copy!
            val (_, fileToSend) = manager.ensurePinnedBlobReady(warned)
            assertArrayEquals(origBytes, fileToSend.readBytes())

            // 4. User explicitly chooses "Accept & Replace (v1.8)" -> stored at DIFFERENT hash-keyed path!
            val replaced = manager.applyPendingUpdate(warned)
            assertEquals("v1.8", replaced.pinnedTag)
            assertEquals(mutatedSha, replaced.sha256Hex)
            assertEquals(UpstreamSyncStatus.NORMAL, replaced.upstreamStatusEnum())
            assertTrue(replaced.canRollback)
            assertEquals("v1.8", replaced.previousTag)
            assertEquals(origSha, replaced.previousSha256Hex)
            assertNotEquals(replaced.cachedBlobPath, replaced.previousBlobPath)
            assertArrayEquals(mutatedBytes, File(replaced.cachedBlobPath!!).readBytes())
            assertArrayEquals(origBytes, File(replaced.previousBlobPath!!).readBytes())

            // 5. Same-tag rollback restores original trusted v1.8 hash offline!
            val rolledBack = manager.rollbackToPreviousVersion(replaced)
            assertEquals("v1.8", rolledBack.pinnedTag)
            assertEquals(origSha, rolledBack.sha256Hex)
            assertTrue(rolledBack.isSameTagBinaryChanged)
            assertArrayEquals(origBytes, File(rolledBack.cachedBlobPath!!).readBytes())
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun deletedReleaseOr404RepoKeepsLocalCopySendableAndExportable() = runBlocking {
        val tmpDir = Files.createTempDirectory("ncng-yanked-test").toFile()
        try {
            val v18Bytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 4, 2)
            val v19Bytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 9, 9)
            val fetcher = FakeFetcher().apply {
                blobsByUrl["https://dl.test/v1.8.elf"] = v18Bytes
            }
            val manager = RemoteSourceVersionManager(tmpDir, fetcher, persistSource = {})
            val base = BinarySourceEntity(
                id = "src-yanked",
                name = "Rare Tool",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "demo/tool",
                assetPattern = "*.elf"
            )
            val v18Asset = GithubAssetInfo("v1.8.elf", "https://dl.test/v1.8.elf", v18Bytes.size.toLong())
            val pinned = manager.installSpecificRelease(base, "v1.8", v18Asset)

            // Case 1: v1.8 yanked from GitHub, only v1.9 remains
            val v19Asset = GithubAssetInfo("v1.9.elf", "https://dl.test/v1.9.elf", v19Bytes.size.toLong())
            fetcher.releasesList = listOf(releaseSummary("v1.9", v19Asset))
            val yankedOutcome = manager.checkForUpdate(pinned)
            assertTrue(yankedOutcome is UpdateCheckOutcome.UpstreamRemoved)
            val yankedEntity = (yankedOutcome as UpdateCheckOutcome.UpstreamRemoved).updatedEntity
            assertTrue(yankedEntity.isUpstreamRemoved)
            assertEquals("v1.9", yankedOutcome.alternativeLatestTag)

            // Local copy STILL sends offline AND exports cleanly!
            val (_, sendFile) = manager.ensurePinnedBlobReady(yankedEntity)
            assertArrayEquals(v18Bytes, sendFile.readBytes())
            val exported = ByteArrayOutputStream()
            assertEquals(v18Bytes.size.toLong(), manager.exportLocalCopyTo(yankedEntity, exported))
            assertArrayEquals(v18Bytes, exported.toByteArray())

            // Case 2: Whole repo deleted (HTTP 404)
            fetcher.listError = RemoteSourceHttpException(404, message = "Repository not found")
            val repoDeleted = manager.checkForUpdate(pinned)
            assertTrue(repoDeleted is UpdateCheckOutcome.UpstreamRemoved)
            assertNull((repoDeleted as UpdateCheckOutcome.UpstreamRemoved).alternativeLatestTag)
            assertArrayEquals(v18Bytes, File(repoDeleted.updatedEntity.cachedBlobPath!!).readBytes())
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun tofuGuardAbortsRedownloadIfLocalFileMissingAndUpstreamHashChanged() = runBlocking {
        val tmpDir = Files.createTempDirectory("ncng-tofu-test").toFile()
        try {
            val origBytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 2, 3)
            val tamperedBytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 6, 6, 6)
            val origSha = HexCodec.sha256Hex(origBytes)
            val tamperedSha = HexCodec.sha256Hex(tamperedBytes)

            val fetcher = FakeFetcher().apply {
                blobsByUrl["https://dl.test/tool.elf"] = origBytes
            }
            var persisted: BinarySourceEntity? = null
            val manager = RemoteSourceVersionManager(tmpDir, fetcher, persistSource = { persisted = it })
            val base = BinarySourceEntity(
                id = "src-tofu",
                name = "TOFU Tool",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "demo/tool",
                assetPattern = "tool.elf"
            )
            val asset = GithubAssetInfo("tool.elf", "https://dl.test/tool.elf", origBytes.size.toLong())
            val pinned = manager.installSpecificRelease(base, "v1.8", asset)

            // Simulate local file accidentally deleted AND remote binary silently swapped
            File(pinned.cachedBlobPath!!).delete()
            fetcher.blobsByUrl["https://dl.test/tool.elf"] = tamperedBytes

            var caught: PinnedHashMismatchException? = null
            try {
                manager.ensurePinnedBlobReady(pinned)
            } catch (e: PinnedHashMismatchException) {
                caught = e
            }
            assertEquals("v1.8", caught?.tag)
            assertEquals(origSha, caught?.expectedSha256)
            assertEquals(tamperedSha, caught?.actualSha256)
            assertEquals(UpstreamSyncStatus.SAME_TAG_BINARY_CHANGED, persisted?.upstreamStatusEnum())
            assertEquals(tamperedSha, persisted?.latestAvailableSha256Hex)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun dmca451AndDeleted404HandleBothCachedAndUncachedSourcesAndAllowRepointing() = runBlocking {
        val tmpDir = Files.createTempDirectory("ncng-dmca-test").toFile()
        try {
            val cachedBytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 5, 5)
            val fetcher = FakeFetcher().apply {
                blobsByUrl["https://dl.test/v1.0.elf"] = cachedBytes
            }
            var persisted: BinarySourceEntity? = null
            val manager = RemoteSourceVersionManager(tmpDir, fetcher, persistSource = { persisted = it })

            val uncached = BinarySourceEntity(
                id = "src-uncached",
                name = "Uncached Repo",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "alice/gone",
                assetPattern = "*.elf"
            )

            // 1. Uncached source hitting HTTP 451 DMCA on Send -> persists UPSTREAM_DMCA_BLOCKED & throws typed exception
            fetcher.latestError = RemoteSourceHttpException(
                httpCode = 451,
                message = "Repository access blocked (HTTP 451)",
                errorKind = RemoteSourceErrorKind.DMCA_OR_LEGAL_BLOCK
            )
            var dmcaSendErr: UpstreamUnavailableException? = null
            try {
                manager.ensurePinnedBlobReady(uncached)
            } catch (e: UpstreamUnavailableException) {
                dmcaSendErr = e
            }
            assertEquals(true, dmcaSendErr?.isDmcaBlocked)
            assertEquals(451, dmcaSendErr?.httpCode)
            assertEquals(false, dmcaSendErr?.hasLocalCopy)
            assertEquals(UpstreamSyncStatus.UPSTREAM_DMCA_BLOCKED, persisted?.upstreamStatusEnum())

            // 2. Uncached source hitting HTTP 404 on checkForUpdate -> persists UPSTREAM_REMOVED with hasLocalCopy=false
            fetcher.listError = RemoteSourceHttpException(404, message = "Not found", errorKind = RemoteSourceErrorKind.NOT_FOUND)
            val uncached404 = manager.checkForUpdate(uncached)
            assertTrue(uncached404 is UpdateCheckOutcome.UpstreamRemoved)
            assertFalse((uncached404 as UpdateCheckOutcome.UpstreamRemoved).hasLocalCopy)
            assertFalse(uncached404.isDmcaBlocked)
            assertEquals(UpstreamSyncStatus.UPSTREAM_REMOVED, uncached404.updatedEntity.upstreamStatusEnum())

            // 3. Cached source hitting HTTP 451 DMCA -> marks UPSTREAM_DMCA_BLOCKED, local copy stays sendable offline!
            fetcher.listError = null
            fetcher.latestError = null
            val baseCached = BinarySourceEntity(
                id = "src-cached-dmca",
                name = "Cached Tool",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "alice/taken-down",
                assetPattern = "*.elf"
            )
            val pinned = manager.installSpecificRelease(
                baseCached,
                "v1.0",
                GithubAssetInfo("v1.0.elf", "https://dl.test/v1.0.elf", cachedBytes.size.toLong())
            )
            fetcher.listError = RemoteSourceHttpException(
                httpCode = 451,
                message = "Repository access blocked (DMCA)",
                errorKind = RemoteSourceErrorKind.DMCA_OR_LEGAL_BLOCK
            )
            val cachedDmca = manager.checkForUpdate(pinned) as UpdateCheckOutcome.UpstreamRemoved
            assertTrue(cachedDmca.hasLocalCopy)
            assertTrue(cachedDmca.isDmcaBlocked)
            assertEquals(UpstreamSyncStatus.UPSTREAM_DMCA_BLOCKED, cachedDmca.updatedEntity.upstreamStatusEnum())

            // Local copy STILL sends offline untouched!
            val (_, sendFile) = manager.ensurePinnedBlobReady(cachedDmca.updatedEntity)
            assertArrayEquals(cachedBytes, sendFile.readBytes())

            // 4. Rate limit (HTTP 429) must NOT overwrite existing status!
            fetcher.listError = RemoteSourceHttpException(429, retryAfterSec = 60, message = "Rate limited", errorKind = RemoteSourceErrorKind.RATE_LIMITED)
            var rateLimitThrown = false
            try {
                manager.checkForUpdate(pinned)
            } catch (e: RemoteSourceHttpException) {
                rateLimitThrown = e.isRateLimited
            }
            assertTrue(rateLimitThrown)

            // 5. Repointing to a trusted fork preserves cached local copy while clearing DMCA flag!
            val repointed = manager.repointRepository(cachedDmca.updatedEntity, "https://github.com/trusted-mirror/tool")
            assertEquals("trusted-mirror/tool", repointed.uriOrUrl)
            assertEquals(UpstreamSyncStatus.NORMAL, repointed.upstreamStatusEnum())
            assertEquals("v1.0", repointed.pinnedTag)
            assertArrayEquals(cachedBytes, File(repointed.cachedBlobPath!!).readBytes())
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun repoOwnershipTransferBlocksUncachedDownloadAndProtectsCachedCopyUntilExplicitTrust() = runBlocking {
        val tmpDir = Files.createTempDirectory("ncng-transfer-test").toFile()
        try {
            val trustedBytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 1)
            val newOwnerBytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 2, 2)
            val fetcher = FakeFetcher().apply {
                blobsByUrl["https://github.com/alice/app/releases/download/v1.0/app.elf"] = trustedBytes
                blobsByUrl["https://github.com/bob/app/releases/download/v2.0/app.elf"] = newOwnerBytes
            }
            var persisted: BinarySourceEntity? = null
            val manager = RemoteSourceVersionManager(tmpDir, fetcher, persistSource = { persisted = it })

            // --- Case A: UNCACHED source silently redirects alice/app -> bob/app on first Send! ---
            val uncached = BinarySourceEntity(
                id = "src-xfer-uncached",
                name = "Uncached App",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "alice/app",
                assetPattern = "*.elf"
            )
            val bobAsset = GithubAssetInfo(
                name = "app.elf",
                downloadUrl = "https://github.com/bob/app/releases/download/v2.0/app.elf",
                size = newOwnerBytes.size.toLong()
            )
            fetcher.latestRelease = GithubReleaseResult.Release(
                repo = "alice/app",
                tagName = "v2.0",
                releaseName = "v2.0",
                htmlUrl = "https://github.com/bob/app/releases/tag/v2.0",
                publishedAt = "2026-12-27T00:00:00Z",
                etag = null,
                matchingAssets = listOf(bobAsset),
                allAssets = listOf(bobAsset),
                canonicalRepo = "bob/app"
            )

            var xferErr: RepoOwnershipTransferredException? = null
            try {
                manager.ensurePinnedBlobReady(uncached)
            } catch (e: RepoOwnershipTransferredException) {
                xferErr = e
            }
            assertEquals("alice/app", xferErr?.configuredRepo)
            assertEquals("bob/app", xferErr?.redirectedRepo)
            assertEquals(true, xferErr?.ownerChanged)
            assertEquals(false, xferErr?.hasLocalCopy)
            assertEquals(0, fetcher.downloadCallCount) // CRITICAL: ZERO bytes downloaded from unapproved new owner!
            assertEquals(UpstreamSyncStatus.REPO_TRANSFERRED, persisted?.upstreamStatusEnum())
            assertEquals("bob/app", persisted?.redirectedRepo)
            assertEquals("alice/app", persisted?.uriOrUrl) // Original config not silently overwritten

            // User explicitly reviews and trusts transfer -> migrates uriOrUrl to bob/app, now Send succeeds!
            val trustedUncached = manager.trustTransferredRepo(persisted!!)
            assertEquals("bob/app", trustedUncached.uriOrUrl)
            assertEquals(UpstreamSyncStatus.NORMAL, trustedUncached.upstreamStatusEnum())
            assertNull(trustedUncached.redirectedRepo)
            val (downloadedAfterTrust, fileAfterTrust) = manager.ensurePinnedBlobReady(trustedUncached)
            assertEquals("v2.0", downloadedAfterTrust.pinnedTag)
            assertArrayEquals(newOwnerBytes, fileAfterTrust.readBytes())

            // --- Case B: CACHED source detects transfer during checkForUpdate -> local copy stays active offline! ---
            val baseCached = BinarySourceEntity(
                id = "src-xfer-cached",
                name = "Cached App",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "alice/app",
                assetPattern = "*.elf"
            )
            val aliceAsset = GithubAssetInfo(
                name = "app.elf",
                downloadUrl = "https://github.com/alice/app/releases/download/v1.0/app.elf",
                size = trustedBytes.size.toLong()
            )
            val pinnedAlice = manager.installSpecificRelease(baseCached, "v1.0", aliceAsset)
            fetcher.releasesList = listOf(releaseSummary("v2.0", bobAsset, repo = "alice/app", canonicalRepo = "bob/app"))

            val outcome = manager.checkForUpdate(pinnedAlice)
            assertTrue(outcome is UpdateCheckOutcome.RepoTransferred)
            val xferOutcome = outcome as UpdateCheckOutcome.RepoTransferred
            assertTrue(xferOutcome.ownerChanged)
            assertTrue(xferOutcome.hasLocalCopy)
            assertEquals("bob/app", xferOutcome.redirectedRepo)
            assertEquals(UpstreamSyncStatus.REPO_TRANSFERRED, xferOutcome.updatedEntity.upstreamStatusEnum())
            assertEquals("alice/app", xferOutcome.updatedEntity.uriOrUrl)

            // Sending MUST still stream Alice's trusted local copy offline!
            val (_, localFile) = manager.ensurePinnedBlobReady(xferOutcome.updatedEntity)
            assertArrayEquals(trustedBytes, localFile.readBytes())

            // Trusting transfer migrates repo URL while keeping Alice's pinned v1.0 file until user updates!
            val migratedCached = manager.trustTransferredRepo(xferOutcome.updatedEntity)
            assertEquals("bob/app", migratedCached.uriOrUrl)
            assertEquals("v1.0", migratedCached.pinnedTag)
            assertArrayEquals(trustedBytes, File(migratedCached.cachedBlobPath!!).readBytes())
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun firstDownloadAndUpgradeRejectCorruptedDigestWithoutOverwritingOldCopy() = runBlocking {
        val tmpDir = Files.createTempDirectory("ncng-digest-verify-test").toFile()
        try {
            val v18Good = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 8, 0, 0)
            val v18Corrupt = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 8, 9, 9)
            val v19Good = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 9, 0, 0)
            val v19Corrupt = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 9, 9, 9)
            val v18GoodSha = HexCodec.sha256Hex(v18Good)
            val v18CorruptSha = HexCodec.sha256Hex(v18Corrupt)
            val v19GoodSha = HexCodec.sha256Hex(v19Good)
            val v19CorruptSha = HexCodec.sha256Hex(v19Corrupt)

            val fetcher = FakeFetcher().apply {
                blobsByUrl["https://dl.test/v1.8.elf"] = v18Corrupt
                blobsByUrl["https://dl.test/v1.9.elf"] = v19Corrupt
            }
            var saved: BinarySourceEntity? = null
            val manager = RemoteSourceVersionManager(tmpDir, fetcher, persistSource = { saved = it })
            val base = BinarySourceEntity(
                id = "src-digest",
                name = "Digest Verified Tool",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "demo/tool",
                assetPattern = "*.elf"
            )

            // 1. First-time download: GitHub API reports v18GoodSha, but CDN serves corrupted bytes of identical length
            val v18Asset = GithubAssetInfo(
                name = "v1.8.elf",
                downloadUrl = "https://dl.test/v1.8.elf",
                size = v18Good.size.toLong(),
                digest = "sha256:$v18GoodSha"
            )
            fetcher.latestRelease = GithubReleaseResult.Release(
                repo = "demo/tool",
                tagName = "v1.8",
                releaseName = "v1.8",
                htmlUrl = "https://github.com/demo/tool/releases/tag/v1.8",
                publishedAt = "2026-12-27T00:00:00Z",
                etag = null,
                matchingAssets = listOf(v18Asset),
                allAssets = listOf(v18Asset),
                canonicalRepo = "demo/tool"
            )

            var firstErr: PinnedHashMismatchException? = null
            try {
                manager.ensurePinnedBlobReady(base)
            } catch (e: PinnedHashMismatchException) {
                firstErr = e
            }
            assertEquals("v1.8", firstErr?.tag)
            assertEquals(v18GoodSha, firstErr?.expectedSha256)
            assertEquals(v18CorruptSha, firstErr?.actualSha256)
            assertNull("Corrupted initial download must not be persisted", saved)
            val leftoverFiles = tmpDir.walkTopDown().filter { it.isFile }.toList()
            assertTrue("No temp or final files should remain after digest mismatch: $leftoverFiles", leftoverFiles.isEmpty())

            // 2. Clean first install succeeds once CDN serves authentic v1.8 bytes
            fetcher.blobsByUrl["https://dl.test/v1.8.elf"] = v18Good
            val (pinnedV18, v18File) = manager.ensurePinnedBlobReady(base)
            assertEquals("v1.8", pinnedV18.pinnedTag)
            assertEquals(v18GoodSha, pinnedV18.sha256Hex)
            assertArrayEquals(v18Good, v18File.readBytes())

            // 3. Explicit upgrade to v1.9 fails if CDN returns bytes that disagree with GitHub API digest
            val v19Asset = GithubAssetInfo(
                name = "v1.9.elf",
                downloadUrl = "https://dl.test/v1.9.elf",
                size = v19Good.size.toLong(),
                digest = "sha256:$v19GoodSha"
            )
            fetcher.releasesList = listOf(releaseSummary("v1.9", v19Asset), releaseSummary("v1.8", v18Asset))
            val updateOutcome = manager.checkForUpdate(pinnedV18) as UpdateCheckOutcome.UpdateAvailable
            val notified = updateOutcome.updatedEntity

            var upgradeErr: PinnedHashMismatchException? = null
            try {
                manager.applyPendingUpdate(notified)
            } catch (e: PinnedHashMismatchException) {
                upgradeErr = e
            }
            assertEquals("v1.9", upgradeErr?.tag)
            assertEquals(v19GoodSha, upgradeErr?.expectedSha256)
            assertEquals(v19CorruptSha, upgradeErr?.actualSha256)
            assertEquals("v1.8", saved?.pinnedTag)
            assertEquals(v18GoodSha, saved?.sha256Hex)
            assertArrayEquals(v18Good, File(pinnedV18.cachedBlobPath!!).readBytes())
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun installSpecificReleaseRejectsTruncatedAssetSizeEvenWithoutDigest() = runBlocking {
        val tmpDir = Files.createTempDirectory("ncng-size-guard-test").toFile()
        try {
            val truncatedBytes = ByteArray(32) { 0x42 }
            val fetcher = FakeFetcher().apply {
                blobsByUrl["https://dl.test/legacy.elf"] = truncatedBytes
            }
            var saved: BinarySourceEntity? = null
            val manager = RemoteSourceVersionManager(tmpDir, fetcher, persistSource = { saved = it })
            val base = BinarySourceEntity(
                id = "src-size-guard",
                name = "Legacy Asset",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "demo/legacy",
                assetPattern = "*.elf"
            )
            val assetWithoutDigest = GithubAssetInfo(
                name = "legacy.elf",
                downloadUrl = "https://dl.test/legacy.elf",
                size = 128L,
                digest = null
            )

            var caught: IOException? = null
            try {
                manager.installSpecificRelease(base, "v1.0", assetWithoutDigest)
            } catch (e: IOException) {
                caught = e
            }
            assertTrue("Expected IOException on size mismatch", caught != null)
            assertTrue(
                "Unexpected message: ${caught?.message}",
                caught?.message?.contains("128") == true && caught.message?.contains("32") == true
            )
            assertNull("Truncated release must not be persisted", saved)
            assertTrue(tmpDir.walkTopDown().filter { it.isFile }.toList().isEmpty())
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun pinnedTagRedownloadWithoutUrlEnforcesTofuEvenWhenApiDigestMissing() = runBlocking {
        val tmpDir = Files.createTempDirectory("ncng-tofu-nodigest-test").toFile()
        try {
            val origBytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 2, 3, 4)
            val tamperedBytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 9, 8, 7, 6, 5)
            val origSha = HexCodec.sha256Hex(origBytes)
            val tamperedSha = HexCodec.sha256Hex(tamperedBytes)

            val fetcher = FakeFetcher().apply {
                blobsByUrl["https://dl.test/v1.8/forgejo.elf"] = tamperedBytes
            }
            var persisted: BinarySourceEntity? = null
            val manager = RemoteSourceVersionManager(tmpDir, fetcher, persistSource = { persisted = it })

            // Pinned tag with prior trusted hash, local file gone, and resolvedDownloadUrl empty (forces branch 2)
            val uncachedPinned = BinarySourceEntity(
                id = "src-forgejo-tofu",
                name = "Forgejo Tool",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "demo/tool",
                assetPattern = "forgejo.elf",
                pinnedTag = "v1.8",
                cachedTag = "v1.8",
                resolvedDownloadUrl = "",
                cachedBlobPath = null,
                sha256Hex = origSha,
                sizeBytes = origBytes.size.toLong()
            )
            val noDigestMutatedAsset = GithubAssetInfo(
                name = "forgejo.elf",
                downloadUrl = "https://dl.test/v1.8/forgejo.elf",
                size = tamperedBytes.size.toLong(),
                digest = null
            )
            fetcher.releasesList = listOf(releaseSummary("v1.8", noDigestMutatedAsset))

            var caught: PinnedHashMismatchException? = null
            try {
                manager.ensurePinnedBlobReady(uncachedPinned)
            } catch (e: PinnedHashMismatchException) {
                caught = e
            }
            assertEquals("v1.8", caught?.tag)
            assertEquals(origSha, caught?.expectedSha256)
            assertEquals(tamperedSha, caught?.actualSha256)
            assertEquals(UpstreamSyncStatus.SAME_TAG_BINARY_CHANGED, persisted?.upstreamStatusEnum())
            assertEquals(tamperedSha, persisted?.latestAvailableSha256Hex)
            assertTrue(tmpDir.walkTopDown().filter { it.isFile }.toList().isEmpty())
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun sanitizeSegmentRejectsPathTraversal() {
        assertEquals("latest", RemoteSourceVersionManager.sanitizeSegment("../..", "latest"))
        assertEquals("v1.8.0", RemoteSourceVersionManager.sanitizeSegment("v1.8.0", "latest"))
        assertEquals("release_2026_12", RemoteSourceVersionManager.sanitizeSegment("release/2026:12", "latest"))
    }

    @Test
    fun selectPreferredAssetPrefersCanonicalBaseElfOverAlphabeticallyEarlierVariantSuffixes() {
        // Real-world hazard: GitHub lists `kstuff-14xx.elf` BEFORE `kstuff.elf` because '-' (45) < '.' (46).
        // Wildcard matching MUST pick canonical `kstuff.elf`, while exact pattern picks `kstuff-14xx.elf`.
        val kstuff14xx = GithubAssetInfo("kstuff-14xx.elf", "https://dl.test/kstuff-14xx.elf", 2_173_752)
        val kstuff14xxSha = GithubAssetInfo("kstuff-14xx.elf.sha256", "https://dl.test/kstuff-14xx.elf.sha256", 82)
        val kstuffBase = GithubAssetInfo("kstuff.elf", "https://dl.test/kstuff.elf", 2_094_664)
        val kstuffSha = GithubAssetInfo("kstuff.elf.sha256", "https://dl.test/kstuff.elf.sha256", 77)
        val kstuffAll = listOf(kstuff14xx, kstuff14xxSha, kstuffBase, kstuffSha)

        val wildcardPick = RemoteSourceVersionManager.selectPreferredAsset(
            matching = listOf(kstuff14xx, kstuffBase),
            all = kstuffAll,
            pattern = "*kstuff*.elf"
        )
        assertEquals("kstuff.elf", wildcardPick?.name)

        val exact14xxPick = RemoteSourceVersionManager.selectPreferredAsset(
            matching = listOf(kstuff14xx),
            all = kstuffAll,
            pattern = "kstuff-14xx.elf"
        )
        assertEquals("kstuff-14xx.elf", exact14xxPick?.name)

        // Second real-world hazard: `ftpsrv-ps5-install.elf` sorts before `ftpsrv-ps5.elf`
        val ftpInstall = GithubAssetInfo("ftpsrv-ps5-install.elf", "https://dl.test/ftpsrv-ps5-install.elf", 100)
        val ftpBase = GithubAssetInfo("ftpsrv-ps5.elf", "https://dl.test/ftpsrv-ps5.elf", 100)
        val ftpPick = RemoteSourceVersionManager.selectPreferredAsset(
            matching = listOf(ftpInstall, ftpBase),
            all = listOf(ftpInstall, ftpBase),
            pattern = "*ftpsrv*ps5*.elf"
        )
        assertEquals("ftpsrv-ps5.elf", ftpPick?.name)

        // Third real-world hazard: mixed release with tar.xz, SHA256SUMS.txt, and base + variant ELFs
        val tar = GithubAssetInfo("fgng-lsfg4-kit-2.tar.xz", "https://dl.test/kit.tar.xz", 500)
        val variant = GithubAssetInfo("ps5-fg-ng-1.0.0-lsfg4.elf", "https://dl.test/variant.elf", 500)
        val base = GithubAssetInfo("ps5-fg-ng-1.0.0.elf", "https://dl.test/base.elf", 500)
        val sums = GithubAssetInfo("SHA256SUMS.txt", "https://dl.test/SHA256SUMS.txt", 100)
        val mixedPick = RemoteSourceVersionManager.selectPreferredAsset(
            matching = emptyList(),
            all = listOf(tar, variant, base, sums),
            pattern = "*"
        )
        assertEquals("ps5-fg-ng-1.0.0.elf", mixedPick?.name)
    }

    @Test
    fun handlesMultiElfInitialDownloadAndSingleMultiUpgradeTransitions() = runBlocking {
        val tmpDir = Files.createTempDirectory("ncng-multi-elf-test").toFile()
        try {
            val v105Bytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 5)
            val v106StdBytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 6, 0)
            val v106AltBytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 6, 1)
            val v107StdBytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 7, 0)

            val fetcher = FakeFetcher().apply {
                blobsByUrl["https://dl.test/v1.05/app.elf"] = v105Bytes
                blobsByUrl["https://dl.test/v1.06/app.elf"] = v106StdBytes
                blobsByUrl["https://dl.test/v1.06/app-14xx.elf"] = v106AltBytes
                blobsByUrl["https://dl.test/v1.07/app.elf"] = v107StdBytes
            }
            var saved: BinarySourceEntity? = null
            val manager = RemoteSourceVersionManager(tmpDir, fetcher, persistSource = { saved = it })

            val v105Asset = GithubAssetInfo("app.elf", "https://dl.test/v1.05/app.elf", v105Bytes.size.toLong())
            val v106Std = GithubAssetInfo("app.elf", "https://dl.test/v1.06/app.elf", v106StdBytes.size.toLong())
            val v106Alt = GithubAssetInfo("app-14xx.elf", "https://dl.test/v1.06/app-14xx.elf", v106AltBytes.size.toLong())
            val v106Sha = GithubAssetInfo("app.elf.sha256", "https://dl.test/v1.06/app.elf.sha256", 64)
            val v107Std = GithubAssetInfo("app.elf", "https://dl.test/v1.07/app.elf", v107StdBytes.size.toLong())
            val v107Alt = GithubAssetInfo("app-14xx.elf", "https://dl.test/v1.07/app-14xx.elf", v107StdBytes.size.toLong())
            val v107Extra = GithubAssetInfo("app-15xx.elf", "https://dl.test/v1.07/app-15xx.elf", v107StdBytes.size.toLong())

            fun rel(tag: String, assets: List<GithubAssetInfo>, notes: String = "") = GithubReleaseSummary(
                repo = "demo/app",
                tagName = tag,
                releaseName = tag,
                htmlUrl = "https://github.com/demo/app/releases/tag/$tag",
                publishedAt = "2026-12-28T00:00:00Z",
                prerelease = false,
                matchingAssets = assets,
                allAssets = assets,
                canonicalRepo = "demo/app",
                releaseNotes = notes
            )

            // 1) 0 -> N: Unpinned wildcard source on multi-ELF release MUST throw MultiplePayloadAssetsException (ZERO downloads)
            val unpinned = BinarySourceEntity(
                id = "src-multi",
                name = "Demo App",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "demo/app",
                assetPattern = "*app*.elf"
            )
            val rel106 = rel("v1.06", listOf(v106Alt, v106Std, v106Sha), notes = "Pick app.elf or app-14xx.elf")
            val rel105 = rel("v1.05", listOf(v105Asset), notes = "Single ELF release")
            fetcher.releasesList = listOf(rel106, rel105)

            var initialPrompt: MultiplePayloadAssetsException? = null
            try {
                manager.ensurePinnedBlobReady(unpinned)
            } catch (ex: MultiplePayloadAssetsException) {
                initialPrompt = ex
            }
            assertEquals(AssetSelectionPromptReason.INITIAL_MULTIPLE_ASSETS, initialPrompt?.reason)
            assertEquals(2, initialPrompt?.candidateAssets?.size)
            assertEquals("v1.06", initialPrompt?.targetRelease?.tagName)
            assertEquals(0, fetcher.downloadCallCount)

            // 2) 1 -> N: Pinned on v1.05 (1 ELF) -> updating to v1.06 (2 ELFs) MUST prompt with UPGRADE_MULTIPLE_VARIANTS!
            val pinned105 = manager.installSpecificRelease(unpinned, "v1.05", v105Asset, updateAssetPattern = true)
            assertEquals("app.elf", pinned105.assetPattern)
            val upd105To106 = manager.checkForUpdate(pinned105) as UpdateCheckOutcome.UpdateAvailable
            assertEquals("v1.06", upd105To106.latestTag)

            var splitPrompt: MultiplePayloadAssetsException? = null
            try {
                manager.applyPendingUpdate(upd105To106.updatedEntity)
            } catch (ex: MultiplePayloadAssetsException) {
                splitPrompt = ex
            }
            assertEquals(AssetSelectionPromptReason.UPGRADE_MULTIPLE_VARIANTS, splitPrompt?.reason)
            assertEquals("v1.06", splitPrompt?.targetRelease?.tagName)
            assertEquals(2, splitPrompt?.candidateAssets?.size)

            // 3) N -> N (same variant set): Pinned on v1.06 app.elf -> v1.07 with SAME [app.elf, app-14xx.elf] upgrades directly!
            val pinned106Std = manager.installSpecificRelease(pinned105, "v1.06", v106Std, updateAssetPattern = true)
            val rel107Same = rel("v1.07", listOf(v107Alt, v107Std))
            fetcher.releasesList = listOf(rel107Same, rel106)
            val upd106To107 = manager.checkForUpdate(pinned106Std) as UpdateCheckOutcome.UpdateAvailable
            val upgraded107 = manager.applyPendingUpdate(upd106To107.updatedEntity)
            assertEquals("v1.07", upgraded107.pinnedTag)
            assertEquals("app.elf", upgraded107.resolvedFileName)

            // 4) N -> N+ (new variant added): v1.07 adds app-15xx.elf -> MUST prompt!
            val rel107Expanded = rel("v1.07", listOf(v107Alt, v107Extra, v107Std))
            fetcher.releasesList = listOf(rel107Expanded, rel106)
            val upd106ToExpanded = manager.checkForUpdate(pinned106Std) as UpdateCheckOutcome.UpdateAvailable
            var expandedPrompt: MultiplePayloadAssetsException? = null
            try {
                manager.applyPendingUpdate(upd106ToExpanded.updatedEntity)
            } catch (ex: MultiplePayloadAssetsException) {
                expandedPrompt = ex
            }
            assertEquals(AssetSelectionPromptReason.UPGRADE_MULTIPLE_VARIANTS, expandedPrompt?.reason)
            assertEquals(3, expandedPrompt?.candidateAssets?.size)

            // 5) N -> 1 (reverse consolidation): Pinned on v1.06 app-14xx.elf -> v1.07 merges back into ONLY [app.elf]!
            val pinned106Alt = manager.installSpecificRelease(pinned105, "v1.06", v106Alt, updateAssetPattern = true)
            assertEquals("app-14xx.elf", pinned106Alt.assetPattern)
            val rel107Consolidated = GithubReleaseSummary(
                repo = "demo/app",
                tagName = "v1.07",
                releaseName = "v1.07 Unified",
                htmlUrl = "https://github.com/demo/app/releases/tag/v1.07",
                publishedAt = "2026-12-28T00:00:00Z",
                prerelease = false,
                matchingAssets = emptyList(), // old pattern `app-14xx.elf` matches nothing!
                allAssets = listOf(v107Std),
                canonicalRepo = "demo/app",
                releaseNotes = "Merged 14xx into unified app.elf"
            )
            fetcher.releasesList = listOf(rel107Consolidated, rel106)
            val consolidatedCheck = manager.checkForUpdate(pinned106Alt)
            assertTrue("Expected UpdateAvailable even when N -> 1 renamed asset", consolidatedCheck is UpdateCheckOutcome.UpdateAvailable)
            val updConsolidated = consolidatedCheck as UpdateCheckOutcome.UpdateAvailable
            assertEquals("v1.07", updConsolidated.latestTag)
            assertEquals("app.elf", updConsolidated.latestFileName)

            var consolidatedPrompt: MultiplePayloadAssetsException? = null
            try {
                manager.applyPendingUpdate(updConsolidated.updatedEntity)
            } catch (ex: MultiplePayloadAssetsException) {
                consolidatedPrompt = ex
            }
            assertEquals(AssetSelectionPromptReason.UPGRADE_ASSET_CONSOLIDATED, consolidatedPrompt?.reason)
            assertEquals(listOf("app.elf"), consolidatedPrompt?.candidateAssets?.map { it.name })

            // 6) Non-destructive metadata update preserves pinned local file intact
            val renamed = manager.updateSourceMetadata(pinned106Alt, newName = "My Custom App", newRepoInput = "fork/app")
            assertEquals("My Custom App", renamed.name)
            assertEquals("fork/app", renamed.uriOrUrl)
            assertEquals("v1.06", renamed.pinnedTag)
            assertEquals(pinned106Alt.cachedBlobPath, renamed.cachedBlobPath)
            assertEquals("My Custom App", saved?.name)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun clearLocalCacheDeletesBlobsRevertsToNotDownloadedAndOrphanDetectionWorks() = runBlocking {
        val tmpDir = Files.createTempDirectory("ncng-clear-cache-test").toFile()
        try {
            val bytesV1 = "ELF_V1_CACHE".toByteArray()
            val bytesV2 = "ELF_V2_CACHE".toByteArray()
            val fetcher = FakeFetcher().apply {
                blobsByUrl["https://dl.test/v1.0/tool.elf"] = bytesV1
                blobsByUrl["https://dl.test/v2.0/tool.elf"] = bytesV2
            }
            var saved: BinarySourceEntity? = null
            val manager = RemoteSourceVersionManager(
                storageRootDir = tmpDir,
                fetcher = fetcher,
                persistSource = { saved = it },
                nowMs = { 9_000_000L }
            )
            val assetV1 = GithubAssetInfo("tool.elf", "https://dl.test/v1.0/tool.elf", bytesV1.size.toLong())
            val assetV2 = GithubAssetInfo("tool.elf", "https://dl.test/v2.0/tool.elf", bytesV2.size.toLong())
            val base = BinarySourceEntity(
                id = "src-cache",
                name = "Cache Tool",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "owner/tool",
                assetPattern = "*tool*.elf"
            )

            // Install v1.0 then v2.0 (with updateAssetPattern = true narrowing pattern to "tool.elf")
            val pinnedV1 = manager.installSpecificRelease(base, "v1.0", assetV1, updateAssetPattern = true)
            val pinnedV2 = manager.installSpecificRelease(pinnedV1, "v2.0", assetV2, updateAssetPattern = true)
                .copy(
                    upstreamStatus = UpstreamSyncStatus.UPDATE_AVAILABLE.name,
                    latestAvailableTag = "v3.0"
                )
            assertEquals("tool.elf", pinnedV2.assetPattern)
            assertTrue(RemoteSourceVersionManager.hasUsableLocalCopy(pinnedV2))
            assertFalse(RemoteSourceVersionManager.isLocalCopyOrphan(pinnedV2))

            // Orphan detection: yanked tag missing from full fetched release list
            val onlyV3 = listOf(
                GithubReleaseSummary(
                    repo = "owner/tool",
                    tagName = "v3.0",
                    releaseName = "v3.0",
                    htmlUrl = "https://github.com/owner/tool/releases/tag/v3.0",
                    publishedAt = "2026-12-28T00:00:00Z",
                    prerelease = false,
                    matchingAssets = listOf(assetV2),
                    allAssets = listOf(assetV2)
                )
            )
            assertTrue(RemoteSourceVersionManager.isLocalCopyOrphan(pinnedV2, fetchedReleases = onlyV3))
            assertTrue(
                RemoteSourceVersionManager.isLocalCopyOrphan(
                    pinnedV2.copy(upstreamStatus = UpstreamSyncStatus.UPSTREAM_DMCA_BLOCKED.name)
                )
            )
            assertTrue(
                RemoteSourceVersionManager.isLocalCopyOrphan(
                    pinnedV2.copy(upstreamStatus = UpstreamSyncStatus.SAME_TAG_BINARY_CHANGED.name)
                )
            )

            // Clear cache removes blobs on disk, resets narrowed assetPattern to "*", and reverts to NOT_DOWNLOADED
            val cleared = manager.clearLocalCache(pinnedV2)
            assertFalse(File(pinnedV2.cachedBlobPath!!).exists())
            assertFalse(File(pinnedV1.cachedBlobPath!!).exists())
            assertFalse(RemoteSourceVersionManager.hasUsableLocalCopy(cleared))
            assertEquals(BinarySourceLifecycleState.NOT_DOWNLOADED, RemoteSourceVersionManager.computeLifecycleState(cleared))
            assertNull(cleared.cachedBlobPath)
            assertNull(cleared.pinnedTag)
            assertNull(cleared.cachedTag)
            assertNull(cleared.sha256Hex)
            assertNull(cleared.previousBlobPath)
            assertNull(cleared.latestAvailableTag)
            assertEquals("", cleared.resolvedFileName)
            assertEquals(-1L, cleared.sizeBytes)
            assertEquals("*", cleared.assetPattern)
            assertEquals(UpstreamSyncStatus.NORMAL.name, cleared.upstreamStatus)
            assertEquals(cleared, saved)

            // Re-downloading a multi-asset release after Clear Cache MUST prompt the picker again!
            val assetAlt = GithubAssetInfo("tool-alt.elf", "https://dl.test/v2.0/tool-alt.elf", bytesV2.size.toLong())
            fetcher.releasesList = listOf(
                GithubReleaseSummary(
                    repo = "owner/tool",
                    tagName = "v2.0",
                    releaseName = "v2.0",
                    htmlUrl = "https://github.com/owner/tool/releases/tag/v2.0",
                    publishedAt = "2026-12-28T00:00:00Z",
                    prerelease = false,
                    matchingAssets = listOf(assetV2, assetAlt),
                    allAssets = listOf(assetV2, assetAlt)
                )
            )
            var reprompt: MultiplePayloadAssetsException? = null
            try {
                manager.ensurePinnedBlobReady(cleared)
            } catch (ex: MultiplePayloadAssetsException) {
                reprompt = ex
            }
            assertEquals(AssetSelectionPromptReason.INITIAL_MULTIPLE_ASSETS, reprompt?.reason)
            assertEquals(2, reprompt?.candidateAssets?.size)

            // Repo-level alerts (DMCA / REPO_TRANSFERRED) stay intact after clearLocalCache
            val dmcaCleared = manager.clearLocalCache(
                pinnedV2.copy(
                    upstreamStatus = UpstreamSyncStatus.UPSTREAM_DMCA_BLOCKED.name,
                    upstreamStatusDetail = "HTTP 451",
                    latestAvailableTag = null
                )
            )
            assertEquals(UpstreamSyncStatus.UPSTREAM_DMCA_BLOCKED.name, dmcaCleared.upstreamStatus)
            assertEquals(BinarySourceLifecycleState.BLOCKED_NEEDS_REVIEW, RemoteSourceVersionManager.computeLifecycleState(dmcaCleared))

            val xferCleared = manager.clearLocalCache(
                pinnedV2.copy(
                    upstreamStatus = UpstreamSyncStatus.REPO_TRANSFERRED.name,
                    redirectedRepo = "other/tool"
                )
            )
            assertEquals(UpstreamSyncStatus.REPO_TRANSFERRED.name, xferCleared.upstreamStatus)
            assertEquals("other/tool", xferCleared.redirectedRepo)
            assertEquals(BinarySourceLifecycleState.BLOCKED_NEEDS_REVIEW, RemoteSourceVersionManager.computeLifecycleState(xferCleared))
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
