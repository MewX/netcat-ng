package org.mewx.nc.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.UpstreamSyncStatus
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.RemoteSourceErrorKind
import org.mewx.nc.engine.RemoteSourceHttpException
import org.mewx.nc.engine.testing.EngineTestBuilders
import org.mewx.nc.engine.testing.FakeRemoteSourceFetcher
import java.io.File
import java.io.IOException

/**
 * Payload-safety counter-regression suite for [RemoteSourceVersionManager]:
 * - Cross-platform shared repo isolation (PS4 vs PS5 ELFs must NEVER cross-contaminate)
 * - Variant preservation on upgrade (`app-14xx.elf` never silently swapped to shorter `app.elf`)
 * - API failures during `applyPendingUpdate` never bypassing multi-ELF / transfer guards
 * - On-disk cache integrity verification (corrupted/truncated blobs never streamed or rolled back)
 * - Rollback URL/timestamp cleanup (no stale v1.9 downloadUrl left on rolled-back v1.8)
 * - Full `HTTPS_URL`, `UpToDate`, `InitialMetadataDiscovered`, size/timestamp mutation, and orphan boundaries
 */
class RemoteSourceMultiAssetRegressionTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun sharedPs4Ps5RepoNeverPromotesOrDownloadsWrongPlatformElf() = runBlocking {
        val ps4Bytes = EngineTestBuilders.elfBytes("PS4DRIVE_V10")
        val ps5Bytes = EngineTestBuilders.elfBytes("PS5DRIVE_V11")
        val ps4Asset = EngineTestBuilders.asset("ps4drive.elf", ps4Bytes, "https://dl.test/v1.0/ps4drive.elf")
        val ps5OnlyAsset = EngineTestBuilders.asset("ps5drive.elf", ps5Bytes, "https://dl.test/v1.1/ps5drive.elf")

        val fetcher = FakeRemoteSourceFetcher().apply {
            registerBlob(ps4Asset.downloadUrl, ps4Bytes)
            registerBlob(ps5OnlyAsset.downloadUrl, ps5Bytes)
            // v1.1 is a PS5-only hotfix; v1.0 has ps4drive.elf
            registerRelease(
                "phantomptr/ps5drive",
                listOf(
                    EngineTestBuilders.releaseSummary("v1.1", listOf(ps5OnlyAsset), repo = "phantomptr/ps5drive"),
                    EngineTestBuilders.releaseSummary("v1.0", listOf(ps4Asset), repo = "phantomptr/ps5drive")
                )
            )
        }
        val manager = RemoteSourceVersionManager(tmp.newFolder("blobs"), fetcher, persistSource = {})
        val ps4Source = DataTestBuilders.githubSource(
            id = "ps4-ps4drive",
            name = "PS4Drive",
            repo = "phantomptr/ps5drive",
            assetPattern = "ps4drive.elf"
        )

        // 1) Initial download MUST skip PS5-only v1.1 and install PS4 v1.0
        val (installed, file) = manager.ensurePinnedBlobReady(ps4Source)
        assertEquals("v1.0", installed.pinnedTag)
        assertEquals("ps4drive.elf", installed.resolvedFileName)
        assertArrayEquals(ps4Bytes, file.readBytes())

        // 2) Update check MUST report UpToDate (never promote PS5-only v1.1 as an update for PS4!)
        val check = manager.checkForUpdate(installed)
        assertTrue("PS5-only v1.1 must NOT trigger update for PS4 source, got $check", check is UpdateCheckOutcome.UpToDate)

        // 3) If ONLY PS5 builds exist in the repo, initial download MUST fail cleanly instead of downloading ps5drive.elf!
        fetcher.registerRelease(
            "phantomptr/ps5drive",
            listOf(EngineTestBuilders.releaseSummary("v1.1", listOf(ps5OnlyAsset), repo = "phantomptr/ps5drive"))
        )
        val err = runCatching { manager.ensurePinnedBlobReady(ps4Source) }.exceptionOrNull()
        assertTrue("Must refuse to download wrong-platform ELF, got $err", err is IOException)
        assertEquals(1, fetcher.downloadCallCount) // Zero download attempts for ps5drive.elf!
    }

    @Test
    fun applyPendingUpdatePreservesPinnedVariantAndNeverSwallowsApiErrors() = runBlocking {
        val v1StdBytes = EngineTestBuilders.elfBytes("V1_STD")
        val v1AltBytes = EngineTestBuilders.elfBytes("V1_14XX")
        val v2StdBytes = EngineTestBuilders.elfBytes("V2_STD")
        val v2AltBytes = EngineTestBuilders.elfBytes("V2_14XX")

        val v1Std = EngineTestBuilders.asset("app.elf", v1StdBytes, "https://dl.test/v1/app.elf")
        val v1Alt = EngineTestBuilders.asset("app-14xx.elf", v1AltBytes, "https://dl.test/v1/app-14xx.elf")
        val v2Std = EngineTestBuilders.asset("app.elf", v2StdBytes, "https://dl.test/v2/app.elf")
        val v2Alt = EngineTestBuilders.asset("app-14xx.elf", v2AltBytes, "https://dl.test/v2/app-14xx.elf")

        val fetcher = FakeRemoteSourceFetcher().apply {
            registerBlob(v1Std.downloadUrl, v1StdBytes)
            registerBlob(v1Alt.downloadUrl, v1AltBytes)
            registerBlob(v2Std.downloadUrl, v2StdBytes)
            registerBlob(v2Alt.downloadUrl, v2AltBytes)
            registerRelease(
                "demo/app",
                listOf(
                    EngineTestBuilders.releaseSummary("v2.0", listOf(v2Alt, v2Std), repo = "demo/app"),
                    EngineTestBuilders.releaseSummary("v1.0", listOf(v1Alt, v1Std), repo = "demo/app")
                )
            )
        }
        val manager = RemoteSourceVersionManager(tmp.newFolder("blobs"), fetcher, persistSource = {})

        // User pinned app-14xx.elf while assetPattern stayed broad ("*app*.elf" / "*")
        val base = DataTestBuilders.githubSource(id = "src-alt", repo = "demo/app", assetPattern = "*app*.elf")
        val pinnedAlt = manager.installSpecificRelease(base, "v1.0", v1Alt, updateAssetPattern = false)
        assertEquals("app-14xx.elf", pinnedAlt.resolvedFileName)
        assertEquals("*app*.elf", pinnedAlt.assetPattern)

        // 1) checkForUpdate MUST compare app-14xx.elf against v1's app-14xx.elf (NOT false SameTagBinaryChanged against app.elf!)
        val check = manager.checkForUpdate(pinnedAlt)
        assertTrue("Expected UpdateAvailable (not false SameTagBinaryChanged), got $check", check is UpdateCheckOutcome.UpdateAvailable)
        val pending = (check as UpdateCheckOutcome.UpdateAvailable).updatedEntity

        // 2) Rate-limit error during applyPendingUpdate MUST propagate instead of bypassing release inspection!
        fetcher.defaultListError = RemoteSourceHttpException(429, 60L, "Rate limited", RemoteSourceErrorKind.RATE_LIMITED)
        val rateErr = runCatching { manager.applyPendingUpdate(pending) }.exceptionOrNull()
        assertTrue("Rate-limit error must not be swallowed during applyPendingUpdate", rateErr is RemoteSourceHttpException)
        fetcher.defaultListError = null

        // 3) Applying pending update MUST download v2's app-14xx.elf — NEVER silently swap to shorter app.elf!
        val upgraded = manager.applyPendingUpdate(pending)
        assertEquals("v2.0", upgraded.pinnedTag)
        assertEquals("app-14xx.elf", upgraded.resolvedFileName)
        assertArrayEquals(v2AltBytes, File(upgraded.cachedBlobPath!!).readBytes())
    }

    @Test
    fun corruptedDiskBlobIsPurgedAndRedownloadedViaTofuAndRollbackClearsStaleUrl() = runBlocking {
        val v1Bytes = EngineTestBuilders.elfBytes("V1_CLEAN_ELF")
        val v2Bytes = EngineTestBuilders.elfBytes("V2_CLEAN_ELF")
        val v1Asset = EngineTestBuilders.asset("tool.elf", v1Bytes, "https://dl.test/v1/tool.elf", updatedAt = "2026-11-01T00:00:00Z")
        val v2Asset = EngineTestBuilders.asset("tool.elf", v2Bytes, "https://dl.test/v2/tool.elf", updatedAt = "2026-12-01T00:00:00Z")

        val fetcher = FakeRemoteSourceFetcher().apply {
            registerBlob(v1Asset.downloadUrl, v1Bytes)
            registerBlob(v2Asset.downloadUrl, v2Bytes)
            registerRelease(
                "demo/tool",
                listOf(
                    EngineTestBuilders.releaseSummary("v2.0", listOf(v2Asset), repo = "demo/tool"),
                    EngineTestBuilders.releaseSummary("v1.0", listOf(v1Asset), repo = "demo/tool")
                )
            )
        }
        val manager = RemoteSourceVersionManager(tmp.newFolder("blobs"), fetcher, persistSource = {})
        val base = DataTestBuilders.githubSource(id = "src-int", repo = "demo/tool", assetPattern = "tool.elf")
        val v1 = manager.installSpecificRelease(base, "v1.0", v1Asset)
        val v2 = manager.installSpecificRelease(v1, "v2.0", v2Asset)

        // 1) Corrupt v2 on disk (same length, flipped byte) -> ensurePinnedBlobReady MUST NOT return corrupt bytes!
        val v2File = File(v2.cachedBlobPath!!)
        v2File.writeBytes(ByteArray(v2Bytes.size) { 0x00 })
        val callsBefore = fetcher.downloadCallCount
        val (_, repairedFile) = manager.ensurePinnedBlobReady(v2)
        assertEquals("Corrupted on-disk cache must trigger verified re-download", callsBefore + 1, fetcher.downloadCallCount)
        assertArrayEquals(v2Bytes, repairedFile.readBytes())

        // 2) Corrupt previous v1 file on disk -> rollbackToPreviousVersion MUST fail with IOException
        val v1File = File(v2.previousBlobPath!!)
        v1File.writeBytes(byteArrayOf(0x01, 0x02)) // truncated!
        val rollbackCorruptErr = runCatching { manager.rollbackToPreviousVersion(v2) }.exceptionOrNull()
        assertTrue("Rollback must reject corrupted previous blob", rollbackCorruptErr is IOException)

        // Restore clean v1 bytes -> rollback succeeds and MUST clear stale v2 resolvedDownloadUrl/updatedAt
        v1File.writeBytes(v1Bytes)
        val rolledBack = manager.rollbackToPreviousVersion(v2)
        assertEquals("v1.0", rolledBack.pinnedTag)
        assertEquals("", rolledBack.resolvedDownloadUrl)
        assertNull(rolledBack.pinnedAssetUpdatedAt)

        // 3) Delete rolled-back v1 file and call ensurePinnedBlobReady -> MUST re-download v1 (NOT v2!)
        File(rolledBack.cachedBlobPath!!).delete()
        val (redownloadedV1, redownloadedFile) = manager.ensurePinnedBlobReady(rolledBack)
        assertEquals("v1.0", redownloadedV1.pinnedTag)
        assertEquals(HexCodec.sha256Hex(v1Bytes), redownloadedV1.sha256Hex)
        assertArrayEquals(v1Bytes, redownloadedFile.readBytes())
    }

    @Test
    fun httpsUrlDownloadPersistsResolvedFileNameAndIsLocalCopyOrphanHandlesEmptyList() = runBlocking {
        val directBytes = EngineTestBuilders.elfBytes("DIRECT_HTTPS_BIN")
        val url = "https://cdn.example.test/releases/my-firmware.elf"
        val fetcher = FakeRemoteSourceFetcher().apply {
            registerBlob(url, directBytes)
        }
        var latestSaved: BinarySourceEntity? = null
        val manager = RemoteSourceVersionManager(tmp.newFolder("blobs"), fetcher, persistSource = { latestSaved = it })

        val src = DataTestBuilders.httpsSource(
            id = "src-direct",
            url = url,
            resolvedFileName = ""
        )
        val (ready, file) = manager.ensurePinnedBlobReady(src)
        assertEquals("my-firmware.elf", ready.resolvedFileName)
        assertEquals(HexCodec.sha256Hex(directBytes), ready.sha256Hex)
        assertArrayEquals(directBytes, file.readBytes())
        assertEquals("my-firmware.elf", latestSaved?.resolvedFileName)

        // clearLocalCache works cleanly on HTTPS_URL and rejects LOCAL_SAF
        val cleared = manager.clearLocalCache(ready)
        assertNull(cleared.cachedBlobPath)
        assertFalse(file.exists())
        val localSrc = DataTestBuilders.localSafSource()
        val localErr = runCatching { manager.clearLocalCache(localSrc) }.exceptionOrNull()
        assertTrue(localErr is IllegalArgumentException)

        // isLocalCopyOrphan MUST return true when upstream returned an explicit emptyList() of releases
        val pinnedGh = DataTestBuilders.githubSource(pinnedTag = "v1.0")
        assertTrue(RemoteSourceVersionManager.isLocalCopyOrphan(pinnedGh, hasLocalCopy = true, fetchedReleases = emptyList()))
        assertFalse(RemoteSourceVersionManager.isLocalCopyOrphan(pinnedGh, hasLocalCopy = false, fetchedReleases = emptyList()))

        // Same-tag fallback mutation checks when digest is null (size change & updatedAt change)
        val noDigestBase = DataTestBuilders.githubSource(
            pinnedTag = "v1.0",
            sizeBytes = 100L
        ).copy(pinnedAssetUpdatedAt = "2026-10-01T00:00:00Z")
        assertTrue(
            RemoteSourceVersionManager.isSameTagAssetMutated(
                noDigestBase,
                EngineTestBuilders.asset("a.elf", size = 104L, updatedAt = "2026-10-01T00:00:00Z", includeDigest = false)
            )
        )
        assertTrue(
            RemoteSourceVersionManager.isSameTagAssetMutated(
                noDigestBase,
                EngineTestBuilders.asset("a.elf", size = 100L, updatedAt = "2026-10-02T00:00:00Z", includeDigest = false)
            )
        )
        assertFalse(
            RemoteSourceVersionManager.isSameTagAssetMutated(
                noDigestBase,
                EngineTestBuilders.asset("a.elf", size = 100L, updatedAt = "2026-10-01T00:00:00Z", includeDigest = false)
            )
        )
    }

    @Test
    fun checkForUpdateHandlesInitialMetadataDiscoveredEmptyReleasesAndMissingAssetOnPinnedTag() = runBlocking {
        val assetBytes = EngineTestBuilders.elfBytes("META_ONLY")
        val v1Asset = EngineTestBuilders.asset("tool.elf", assetBytes, "https://dl.test/v1/tool.elf")
        val fetcher = FakeRemoteSourceFetcher().apply {
            registerRelease("demo/tool", listOf(EngineTestBuilders.releaseSummary("v1.0", listOf(v1Asset), repo = "demo/tool")))
        }
        val manager = RemoteSourceVersionManager(tmp.newFolder("blobs"), fetcher, persistSource = {})

        // 1) Unpinned source -> InitialMetadataDiscovered
        val unpinned = DataTestBuilders.githubSource(id = "src-meta", repo = "demo/tool", assetPattern = "tool.elf")
        val initial = manager.checkForUpdate(unpinned)
        assertTrue(initial is UpdateCheckOutcome.InitialMetadataDiscovered)
        assertEquals("v1.0", (initial as UpdateCheckOutcome.InitialMetadataDiscovered).latestTag)

        // 2) Empty release list -> UpstreamRemoved
        fetcher.registerRelease("demo/tool", emptyList())
        val emptyOutcome = manager.checkForUpdate(unpinned)
        assertTrue(emptyOutcome is UpdateCheckOutcome.UpstreamRemoved)

        // 3) Pinned tag exists, but its matching asset was deleted from the release -> UpstreamRemoved
        val pinned = unpinned.copy(pinnedTag = "v1.0", cachedTag = "v1.0", resolvedFileName = "tool.elf")
        fetcher.registerRelease(
            "demo/tool",
            listOf(
                EngineTestBuilders.releaseSummary(
                    "v1.0",
                    listOf(EngineTestBuilders.asset("notes.txt", size = 10L)),
                    repo = "demo/tool"
                )
            )
        )
        val missingAsset = manager.checkForUpdate(pinned)
        assertTrue(missingAsset is UpdateCheckOutcome.UpstreamRemoved)
        assertEquals(UpstreamSyncStatus.UPSTREAM_REMOVED, (missingAsset as UpdateCheckOutcome.UpstreamRemoved).updatedEntity.upstreamStatusEnum())
    }
}
