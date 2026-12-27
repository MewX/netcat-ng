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
        val blobsByUrl = mutableMapOf<String, ByteArray>()
        var failDownloadForUrl: String? = null

        override suspend fun fetchLatestGithubRelease(
            ownerRepo: String,
            assetPattern: String,
            etag: String?
        ): GithubReleaseResult = latestRelease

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

    private fun releaseSummary(tag: String, asset: GithubAssetInfo) = GithubReleaseSummary(
        repo = "demo/tool",
        tagName = tag,
        releaseName = tag,
        htmlUrl = "https://github.com/demo/tool/releases/tag/$tag",
        publishedAt = "2026-12-27T00:00:00Z",
        prerelease = false,
        matchingAssets = listOf(asset),
        allAssets = listOf(asset)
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
    fun sanitizeSegmentRejectsPathTraversal() {
        assertEquals("latest", RemoteSourceVersionManager.sanitizeSegment("../..", "latest"))
        assertEquals("v1.8.0", RemoteSourceVersionManager.sanitizeSegment("v1.8.0", "latest"))
        assertEquals("release_2026_12", RemoteSourceVersionManager.sanitizeSegment("release/2026:12", "latest"))
    }
}
