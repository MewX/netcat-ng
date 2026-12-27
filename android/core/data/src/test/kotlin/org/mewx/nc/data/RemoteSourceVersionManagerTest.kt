package org.mewx.nc.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.engine.DownloadedBlob
import org.mewx.nc.engine.GithubAssetInfo
import org.mewx.nc.engine.GithubReleaseResult
import org.mewx.nc.engine.GithubReleaseSummary
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.RemoteSourceFetcher
import org.mewx.nc.engine.RemoteStreamHandle
import java.io.File
import java.io.IOException
import java.nio.file.Files

class RemoteSourceVersionManagerTest {

    private class FakeFetcher : RemoteSourceFetcher {
        var latestRelease: GithubReleaseResult = GithubReleaseResult.NotModified(null)
        var releasesList: List<GithubReleaseSummary> = emptyList()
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
        ): List<GithubReleaseSummary> = releasesList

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

    @Test
    fun checkForUpdateNotifiesWithoutOverwritingPinnedV18AndSendUsesV18() = runBlocking {
        val tmpDir = Files.createTempDirectory("ncng-ver-test").toFile()
        try {
            val v18Bytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 8)
            val v19Bytes = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 9)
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
            val v18Asset = GithubAssetInfo("tool-1.8.elf", "https://dl.test/tool-1.8.elf", v18Bytes.size.toLong())
            val pinnedV18 = manager.installSpecificRelease(base, "v1.8", v18Asset)
            assertEquals("v1.8", pinnedV18.pinnedTag)
            assertEquals("v1.8", pinnedV18.activeVersionTag)
            assertFalse(pinnedV18.hasPendingUpdate)
            assertEquals(HexCodec.sha256Hex(v18Bytes), pinnedV18.sha256Hex)

            // 2. Remote publishes v1.9 -> checkForUpdate MUST ONLY notify, NEVER overwrite v1.8!
            val v19Asset = GithubAssetInfo("tool-1.9.elf", "https://dl.test/tool-1.9.elf", v19Bytes.size.toLong())
            fetcher.latestRelease = GithubReleaseResult.Release(
                repo = "demo/tool",
                tagName = "v1.9",
                releaseName = "v1.9",
                htmlUrl = "https://github.com/demo/tool/releases/tag/v1.9",
                publishedAt = "2026-12-27T00:00:00Z",
                etag = "\"etag-19\"",
                matchingAssets = listOf(v19Asset),
                allAssets = listOf(v19Asset)
            )

            val outcome = manager.checkForUpdate(pinnedV18)
            assertTrue(outcome is UpdateCheckOutcome.UpdateAvailable)
            val notified = (outcome as UpdateCheckOutcome.UpdateAvailable).updatedEntity
            assertEquals("v1.8", notified.pinnedTag)
            assertEquals("v1.8", notified.cachedTag)
            assertEquals("v1.9", notified.latestAvailableTag)
            assertTrue(notified.hasPendingUpdate)
            assertEquals(HexCodec.sha256Hex(v18Bytes), notified.sha256Hex)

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
            assertEquals("v1.9", upgradedV19.activeVersionTag)
            assertNull(upgradedV19.latestAvailableTag)
            assertFalse(upgradedV19.hasPendingUpdate)
            assertTrue(upgradedV19.canRollback)
            assertEquals("v1.8", upgradedV19.previousTag)
            assertArrayEquals(v19Bytes, File(upgradedV19.cachedBlobPath!!).readBytes())

            // 6. Rollback restores v1.8 immediately offline!
            val rolledBack = manager.rollbackToPreviousVersion(upgradedV19)
            assertEquals("v1.8", rolledBack.pinnedTag)
            assertEquals("v1.8", rolledBack.activeVersionTag)
            assertEquals("v1.9", rolledBack.latestAvailableTag)
            assertArrayEquals(v18Bytes, File(rolledBack.cachedBlobPath!!).readBytes())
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
