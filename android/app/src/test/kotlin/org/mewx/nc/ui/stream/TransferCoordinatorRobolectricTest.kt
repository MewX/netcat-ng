package org.mewx.nc.ui.stream

import android.net.Uri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.data.MultiplePayloadAssetsException
import org.mewx.nc.data.UpdateCheckOutcome
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.FlowEntity
import org.mewx.nc.data.db.FlowStepEntity
import org.mewx.nc.data.db.FlowStepType
import org.mewx.nc.data.db.FlowWithSteps
import org.mewx.nc.data.db.TransferDirection
import org.mewx.nc.data.preset.PresetPackCodec
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.IpAddressFamily
import org.mewx.nc.engine.TextDocumentResult
import org.mewx.nc.engine.TransportProtocol
import org.mewx.nc.engine.testing.EngineTestBuilders
import org.mewx.nc.engine.testing.LoopbackTestServers
import org.mewx.nc.service.TransferForegroundService
import org.mewx.nc.testing.TestAppRule
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TransferCoordinatorRobolectricTest {

    @get:Rule
    val env = TestAppRule()

    private val coordinator get() = env.container.transferCoordinator
    private val repository get() = env.repository
    private val fakeFetcher get() = env.fakeFetcher

    @Test
    fun downloadUpdateRollbackInstallSpecificTrustMetadataExportAndClearLifecycle() = runBlocking {
        val bytesV18 = EngineTestBuilders.elfBytes("ELF_V1_8_BINARY_DATA")
        val bytesV19 = EngineTestBuilders.elfBytes("ELF_V1_9_BINARY_DATA")
        val assetV18 = EngineTestBuilders.asset(
            name = "tool-v1.8.elf",
            bytes = bytesV18,
            downloadUrl = "https://github.com/owner/tool/releases/download/v1.8/tool-v1.8.elf"
        )
        val assetV19 = EngineTestBuilders.asset(
            name = "tool-v1.9.elf",
            bytes = bytesV19,
            downloadUrl = "https://github.com/owner/tool/releases/download/v1.9/tool-v1.9.elf"
        )
        fakeFetcher.registerBlob(assetV18.downloadUrl, bytesV18)
        fakeFetcher.registerBlob(assetV19.downloadUrl, bytesV19)
        fakeFetcher.registerRelease(
            "owner/tool",
            listOf(EngineTestBuilders.releaseSummary("v1.8", listOf(assetV18), repo = "owner/tool"))
        )

        val source = BinarySourceEntity(
            id = "src-tool",
            name = "Tool ELF",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "owner/tool",
            assetPattern = "*.elf"
        )
        repository.saveBinarySource(source)

        // 1. Download single source without any endpoint
        val dlResult = CompletableDeferred<Result<BinarySourceEntity>>()
        coordinator.downloadSource(source) { dlResult.complete(it) }
        val downloaded = withTimeout(5_000) { dlResult.await() }.getOrThrow()
        assertEquals("v1.8", downloaded.activeVersionTag)
        assertNotNull(downloaded.cachedBlobPath)
        assertTrue(File(downloaded.cachedBlobPath!!).isFile)

        // 2. Export local copy to destination file URI
        val exportFile = File(env.tempDir, "exported_v18.elf")
        val exportedBytes = coordinator.exportLocalCopy(downloaded, Uri.fromFile(exportFile)).getOrThrow()
        assertEquals(bytesV18.size.toLong(), exportedBytes)
        assertEquals(HexCodec.sha256Hex(bytesV18), HexCodec.sha256Hex(exportFile.readBytes()))

        // 3. Upstream releases v1.9 -> single checkForUpdate AND batch check detect update without overwriting v1.8
        fakeFetcher.registerRelease(
            "owner/tool",
            listOf(
                EngineTestBuilders.releaseSummary("v1.9", listOf(assetV19), repo = "owner/tool"),
                EngineTestBuilders.releaseSummary("v1.8", listOf(assetV18), repo = "owner/tool")
            )
        )
        val singleCheck = CompletableDeferred<Result<UpdateCheckOutcome>>()
        coordinator.checkForUpdate(downloaded) { singleCheck.complete(it) }
        val singleOutcome = withTimeout(5_000) { singleCheck.await() }.getOrThrow()
        assertTrue(singleOutcome is UpdateCheckOutcome.UpdateAvailable)

        val batchDone = CompletableDeferred<BatchUpdateSummary>()
        coordinator.checkUpdatesBatch(listOf(repository.getBinarySource("src-tool")!!)) { batchDone.complete(it) }
        val summary = withTimeout(5_000) { batchDone.await() }
        assertEquals(1, summary.checked)
        assertEquals(1, summary.updatesFound)

        val refreshed = repository.getBinarySource("src-tool")!!
        assertEquals("v1.8", refreshed.activeVersionTag)
        assertEquals("v1.9", refreshed.latestAvailableTag)
        assertTrue(refreshed.hasPendingUpdate)

        // 4. Apply pending update -> upgrades to v1.9 and retains v1.8 for rollback
        val upgradeDone = CompletableDeferred<Result<BinarySourceEntity>>()
        coordinator.applyPendingUpdate(refreshed) { upgradeDone.complete(it) }
        val upgraded = withTimeout(5_000) { upgradeDone.await() }.getOrThrow()
        assertEquals("v1.9", upgraded.activeVersionTag)
        assertEquals("v1.8", upgraded.previousTag)

        // 5. Rollback offline -> returns to v1.8
        val rollbackDone = CompletableDeferred<Result<BinarySourceEntity>>()
        coordinator.rollbackToPreviousVersion(upgraded) { rollbackDone.complete(it) }
        val rolledBack = withTimeout(5_000) { rollbackDone.await() }.getOrThrow()
        assertEquals("v1.8", rolledBack.activeVersionTag)

        // 6. Install specific release tag + asset directly
        val installDone = CompletableDeferred<Result<BinarySourceEntity>>()
        coordinator.installSpecificRelease(rolledBack, "v1.9", assetV19, updateAssetPattern = true) {
            installDone.complete(it)
        }
        val installed = withTimeout(5_000) { installDone.await() }.getOrThrow()
        assertEquals("v1.9", installed.activeVersionTag)
        assertEquals("tool-*.elf", installed.assetPattern)

        // 7. Repo transfer detection + trustTransferredRepo + updateSourceMetadata
        fakeFetcher.registerRelease(
            "owner/tool",
            listOf(
                EngineTestBuilders.releaseSummary("v1.9", listOf(assetV19), repo = "owner/tool", canonicalRepo = "neworg/tool")
            )
        )
        val xferCheck = CompletableDeferred<Result<UpdateCheckOutcome>>()
        coordinator.checkForUpdate(installed) { xferCheck.complete(it) }
        assertTrue(withTimeout(5_000) { xferCheck.await() }.getOrThrow() is UpdateCheckOutcome.RepoTransferred)

        val trustDone = CompletableDeferred<Result<BinarySourceEntity>>()
        coordinator.trustTransferredRepo(repository.getBinarySource("src-tool")!!) { trustDone.complete(it) }
        val trusted = withTimeout(5_000) { trustDone.await() }.getOrThrow()
        assertEquals("neworg/tool", trusted.uriOrUrl)

        val metaDone = CompletableDeferred<Result<BinarySourceEntity>>()
        coordinator.updateSourceMetadata(trusted, newName = "Renamed Tool") { metaDone.complete(it) }
        val renamed = withTimeout(5_000) { metaDone.await() }.getOrThrow()
        assertEquals("Renamed Tool", renamed.name)

        // 8. List releases for picker + repoint repository
        val listed = coordinator.listReleasesForPicker("owner/tool").getOrThrow()
        assertEquals(1, listed.size)

        val repointDone = CompletableDeferred<Result<BinarySourceEntity>>()
        coordinator.repointRepository(renamed, "mirror/tool") { repointDone.complete(it) }
        val repointed = withTimeout(5_000) { repointDone.await() }.getOrThrow()
        assertEquals("mirror/tool", repointed.uriOrUrl)

        // 9. Clear local cache -> deletes local blobs and reverts to NOT_DOWNLOADED
        val clearDone = CompletableDeferred<Result<BinarySourceEntity>>()
        coordinator.clearLocalCache(repointed) { clearDone.complete(it) }
        val cleared = withTimeout(5_000) { clearDone.await() }.getOrThrow()
        assertNull(cleared.cachedBlobPath)
        assertNull(cleared.pinnedTag)
        assertFalse(File(installed.cachedBlobPath!!).exists())

        // 10. Batch download for a brand-new source
        fakeFetcher.registerRelease(
            "owner/two",
            listOf(EngineTestBuilders.releaseSummary("v1.9", listOf(assetV19), repo = "owner/two"))
        )
        val src2 = BinarySourceEntity(
            id = "src-two",
            name = "Two",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "owner/two",
            assetPattern = "*.elf"
        )
        repository.saveBinarySource(src2)
        val batchDl = CompletableDeferred<Pair<Int, Int>>()
        coordinator.downloadSources(listOf(src2)) { ok, fail, _ -> batchDl.complete(ok to fail) }
        assertEquals(1 to 0, withTimeout(5_000) { batchDl.await() })
    }

    @Test
    fun sendBinarySourceAndRunFlowOverLoopbackTcp() = runBlocking {
        val payload = "NETCAT_NG_LOOPBACK_TEST_PAYLOAD".toByteArray()
        val blobFile = File(env.tempDir, "test_loopback.bin").apply { writeBytes(payload) }
        val source = BinarySourceEntity(
            id = "src-send",
            name = "Loopback Payload",
            kind = BinarySourceKind.HTTPS_URL.name,
            uriOrUrl = "https://example.com/test.bin",
            cachedBlobPath = blobFile.absolutePath,
            sizeBytes = payload.size.toLong(),
            sha256Hex = HexCodec.sha256Hex(payload)
        )
        repository.saveBinarySource(source)

        ServerSocket(0, 10, InetAddress.getByName("127.0.0.1")).use { server ->
            val port = server.localPort
            val receivedChunks = mutableListOf<ByteArray>()
            val serverThread = Thread {
                repeat(4) {
                    runCatching {
                        server.accept().use { sock ->
                            sock.soTimeout = 1000
                            val data = sock.getInputStream().readBytes()
                            if (data.isNotEmpty()) {
                                synchronized(receivedChunks) { receivedChunks += data }
                                sock.getOutputStream().write("ACK_OK".toByteArray())
                                sock.getOutputStream().flush()
                            }
                        }
                    }
                }
            }.apply { start() }

            val endpoint = EndpointEntity(
                id = "ep-loop",
                name = "Loopback",
                host = "127.0.0.1",
                port = port,
                bindToWifiLan = false,
                halfCloseOnEof = true,
                readReplyTimeoutMs = 500
            )
            repository.saveEndpoint(endpoint)

            coordinator.sendBinarySource(endpoint, source)
            val completedState = withTimeout(5_000) {
                coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
            }
            assertEquals(TransferPhase.COMPLETED, completedState.phase)
            assertEquals("ACK_OK", completedState.replyPreviewUtf8)
            assertEquals(HexCodec.sha256Hex(payload), completedState.sha256Hex)
            coordinator.dismissBanner()
            assertEquals(TransferPhase.IDLE, coordinator.state.value.phase)

            val flowWithSteps = FlowWithSteps(
                flow = FlowEntity(id = "fl-loop", name = "Loopback Flow"),
                steps = listOf(
                    FlowStepEntity(flowId = "fl-loop", stepOrder = 0, stepType = FlowStepType.WAIT_FOR_PORT.name, timeoutSec = 5),
                    FlowStepEntity(flowId = "fl-loop", stepOrder = 1, stepType = FlowStepType.SEND_SOURCE.name, sourceId = "src-send"),
                    FlowStepEntity(flowId = "fl-loop", stepOrder = 2, stepType = FlowStepType.DELAY_MS.name, durationMs = 20L),
                    FlowStepEntity(flowId = "fl-loop", stepOrder = 3, stepType = FlowStepType.SEND_PACKET.name, packetPayload = "PING", packetFormat = "UTF8", packetProtocol = "TCP")
                )
            )
            coordinator.runFlow(flowWithSteps, listOf(endpoint), listOf(source), fallbackEndpoint = endpoint)
            val flowDone = withTimeout(5_000) {
                coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
            }
            assertEquals(TransferPhase.COMPLETED, flowDone.phase)

            serverThread.join(2000)
            assertTrue(receivedChunks.size >= 2)
            val recorded = withTimeout(3_000) { repository.history.first { it.size >= 2 } }
            assertEquals(2, recorded.size)
            val flowHistory = recorded.first { it.direction == TransferDirection.RUN_FLOW.name }
            assertEquals(payload.size.toLong() + "PING".length.toLong(), flowHistory.bytesTransferred)
            assertTrue(flowHistory.succeeded)
        }
    }

    @Test
    fun sendValidCachedGithubReleaseDoesNotOverwritePinnedHashInRepository() = runBlocking {
        val diskBytes = EngineTestBuilders.elfBytes("VERIFIED_PINNED_ELF")
        val blobFile = File(env.tempDir, "valid_cached_gh.elf").apply { writeBytes(diskBytes) }
        val pinnedSha = HexCodec.sha256Hex(diskBytes)
        val pinnedSize = diskBytes.size.toLong()
        val originalUpdatedAt = 12_345L
        val source = BinarySourceEntity(
            id = "src-gh-valid",
            name = "Pinned Release ELF",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "owner/tool",
            assetPattern = "*.elf",
            pinnedTag = "v1.8",
            cachedTag = "v1.8",
            cachedBlobPath = blobFile.absolutePath,
            sizeBytes = pinnedSize,
            sha256Hex = pinnedSha,
            updatedAtMs = originalUpdatedAt
        )
        repository.saveBinarySource(source)

        LoopbackTestServers.SingleShotTcpReceiver().use { server ->
            val endpoint = EndpointEntity(
                id = "ep-valid-gh",
                name = "Loopback",
                host = "127.0.0.1",
                port = server.port,
                bindToWifiLan = false,
                halfCloseOnEof = true,
                readReplyTimeoutMs = 0
            )
            coordinator.sendBinarySource(endpoint, source)
            val completed = withTimeout(5_000) {
                coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
            }
            assertEquals(TransferPhase.COMPLETED, completed.phase)
            assertEquals(pinnedSha, completed.sha256Hex)
            assertEquals(pinnedSha, HexCodec.sha256Hex(withTimeout(3_000) { server.receivedBytes.await() }))
            assertEquals("Valid cached blob must not re-fetch upstream", 0, fakeFetcher.downloadCallCount)

            val stored = repository.getBinarySource("src-gh-valid")!!
            assertEquals(pinnedSha, stored.sha256Hex)
            assertEquals(pinnedSize, stored.sizeBytes)
            assertEquals("Valid GitHub release send must not rewrite Room metadata", originalUpdatedAt, stored.updatedAtMs)
        }
    }

    @Test
    fun sendCorruptedCachedGithubReleasePurgesAndRedownloadsInsteadOfStreamingCorruptBytes() = runBlocking {
        val legitimateBytes = EngineTestBuilders.elfBytes("LEGIT_V1_8_BYTES")
        val corruptBytes = "TAMPERED_CORRUPT_DISK_BYTES".toByteArray()
        val pinnedSha = HexCodec.sha256Hex(legitimateBytes)
        val corruptFile = File(env.storageRootDir, "src-gh-corrupt/v1.8/tool.elf").apply {
            parentFile?.mkdirs()
            writeBytes(corruptBytes)
        }
        val asset = EngineTestBuilders.asset(
            name = "tool.elf",
            bytes = legitimateBytes,
            downloadUrl = "https://github.com/owner/tool/releases/download/v1.8/tool.elf"
        )
        fakeFetcher.registerBlob(asset.downloadUrl, legitimateBytes)
        fakeFetcher.registerRelease(
            "owner/tool",
            listOf(EngineTestBuilders.releaseSummary("v1.8", listOf(asset), repo = "owner/tool"))
        )

        val source = BinarySourceEntity(
            id = "src-gh-corrupt",
            name = "Pinned Release ELF",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "owner/tool",
            assetPattern = "tool.elf",
            resolvedFileName = "tool.elf",
            resolvedDownloadUrl = asset.downloadUrl,
            pinnedTag = "v1.8",
            cachedTag = "v1.8",
            cachedBlobPath = corruptFile.absolutePath,
            sizeBytes = legitimateBytes.size.toLong(),
            sha256Hex = pinnedSha
        )
        repository.saveBinarySource(source)

        LoopbackTestServers.SingleShotTcpReceiver().use { server ->
            val endpoint = EndpointEntity(
                id = "ep-corrupt-gh",
                name = "Loopback",
                host = "127.0.0.1",
                port = server.port,
                bindToWifiLan = false,
                halfCloseOnEof = true,
                readReplyTimeoutMs = 0
            )
            coordinator.sendBinarySource(endpoint, source)
            val completed = withTimeout(5_000) {
                coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
            }
            assertEquals(TransferPhase.COMPLETED, completed.phase)
            val wireBytes = withTimeout(3_000) { server.receivedBytes.await() }
            assertEquals("Must stream verified re-downloaded bytes, NEVER corrupt disk bytes", pinnedSha, HexCodec.sha256Hex(wireBytes))
            assertEquals(1, fakeFetcher.downloadCallCount)
        }
    }

    @Test
    fun sendLocalSafFileRefreshesMutableHashAndSendSharedUriExcludesShareTemp() = runBlocking {
        val localFile = File(env.tempDir, "local_payload.bin").apply { writeBytes("MUTABLE_LOCAL_V2".toByteArray()) }
        val localSource = BinarySourceEntity(
            id = "src-local-saf",
            name = "Local Payload",
            kind = BinarySourceKind.LOCAL_SAF.name,
            uriOrUrl = Uri.fromFile(localFile).toString(),
            resolvedFileName = "local_payload.bin",
            sizeBytes = 1L,
            sha256Hex = "0".repeat(64)
        )
        repository.saveBinarySource(localSource)

        LoopbackTestServers.SingleShotTcpReceiver().use { server ->
            val ep = EndpointEntity(id = "ep-saf", name = "Loop", host = "127.0.0.1", port = server.port, bindToWifiLan = false, readReplyTimeoutMs = 0)
            coordinator.sendBinarySource(ep, localSource)
            val done = withTimeout(5_000) {
                coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
            }
            assertEquals(TransferPhase.COMPLETED, done.phase)
            val expectedSha = HexCodec.sha256Hex("MUTABLE_LOCAL_V2".toByteArray())
            assertEquals(expectedSha, HexCodec.sha256Hex(withTimeout(3_000) { server.receivedBytes.await() }))

            val refreshed = repository.getBinarySource("src-local-saf")!!
            assertEquals("Mutable LOCAL_SAF hash should refresh after send", expectedSha, refreshed.sha256Hex)
            assertEquals("MUTABLE_LOCAL_V2".length.toLong(), refreshed.sizeBytes)
        }

        // sendSharedUri uses id="share-temp", which must NOT be saved as a sourceId in history or binary_sources
        LoopbackTestServers.SingleShotTcpReceiver().use { server ->
            val ep = EndpointEntity(id = "ep-share", name = "Loop", host = "127.0.0.1", port = server.port, bindToWifiLan = false, readReplyTimeoutMs = 0)
            assertTrue(
                coordinator.sendSharedUri(
                    endpoint = ep,
                    uri = Uri.fromFile(localFile),
                    displayName = "shared.bin",
                    sizeBytes = localFile.length()
                )
            )
            val done = withTimeout(5_000) {
                coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
            }
            assertEquals(TransferPhase.COMPLETED, done.phase)
            assertNull("share-temp must never be persisted to binary_sources", repository.getBinarySource("share-temp"))
            val history = repository.history.first()
            val shareEntry = history.first { it.title == "shared.bin" }
            assertNull("share-temp must be stripped from history.sourceId", shareEntry.sourceId)
        }
    }

    @Test
    fun sendUnreadableLocalSafFailsBeforeConnectingToTargetPort() = runBlocking {
        val missingFile = File(env.tempDir, "does_not_exist.elf")
        val source = BinarySourceEntity(
            id = "src-missing-saf",
            name = "Deleted Local ELF",
            kind = BinarySourceKind.LOCAL_SAF.name,
            uriOrUrl = Uri.fromFile(missingFile).toString(),
            resolvedFileName = "does_not_exist.elf",
            sizeBytes = 100L
        )
        LoopbackTestServers.SingleShotTcpReceiver().use { server ->
            val ep = EndpointEntity(id = "ep-saf-err", name = "PS5", host = "127.0.0.1", port = server.port, bindToWifiLan = false)
            coordinator.sendBinarySource(ep, source)
            val failed = withTimeout(5_000) {
                coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
            }
            assertEquals(TransferPhase.FAILED, failed.phase)
            assertEquals("Preparation failed", failed.statusLine)
            assertEquals("Target single-shot listener must NOT be touched when SAF URI is unreadable", 0, server.acceptedCount.get())
            assertFalse("Unreached target must NOT enter settling gate", env.targetGate.isTargetBusyOrSettling("127.0.0.1", server.port))
        }
    }

    @Test
    fun sendUncachedGithubReleaseDownloadsAndStreamsEndToEnd() = runBlocking {
        val payload = EngineTestBuilders.elfBytes("UNCACHED_REMOTE_ELF")
        val asset = EngineTestBuilders.asset(
            name = "kstuff.elf",
            bytes = payload,
            downloadUrl = "https://github.com/demo/kstuff/releases/download/v2.0/kstuff.elf"
        )
        fakeFetcher.registerBlob(asset.downloadUrl, payload)
        fakeFetcher.registerRelease(
            "demo/kstuff",
            listOf(EngineTestBuilders.releaseSummary("v2.0", listOf(asset), repo = "demo/kstuff"))
        )
        val source = BinarySourceEntity(
            id = "src-uncached",
            name = "kstuff",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "demo/kstuff",
            assetPattern = "*.elf"
        )
        repository.saveBinarySource(source)

        LoopbackTestServers.SingleShotTcpReceiver(replyBytes = "LOADED".toByteArray()).use { server ->
            val ep = EndpointEntity(id = "ep-u", name = "PS5", host = "127.0.0.1", port = server.port, bindToWifiLan = false, readReplyTimeoutMs = 500)
            coordinator.sendBinarySource(ep, source)
            val done = withTimeout(5_000) {
                coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
            }
            assertEquals(TransferPhase.COMPLETED, done.phase)
            assertEquals("v2.0", done.versionTag)
            assertEquals("kstuff.elf", done.fileName)
            assertEquals("LOADED", done.replyPreviewUtf8)
            assertEquals(HexCodec.sha256Hex(payload), HexCodec.sha256Hex(withTimeout(3_000) { server.receivedBytes.await() }))
        }
    }

    @Test
    fun sendAmbiguousMultiElfReleaseFailsBeforeTouchingTarget() = runBlocking {
        val a1 = EngineTestBuilders.asset("ps4.elf", EngineTestBuilders.elfBytes("PS4"))
        val a2 = EngineTestBuilders.asset("ps5.elf", EngineTestBuilders.elfBytes("PS5"))
        fakeFetcher.registerRelease(
            "demo/multi",
            listOf(EngineTestBuilders.releaseSummary("v1.0", listOf(a1, a2), repo = "demo/multi"))
        )
        val source = BinarySourceEntity(
            id = "src-multi",
            name = "Multi ELF",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "demo/multi",
            assetPattern = "*.elf"
        )
        repository.saveBinarySource(source)

        LoopbackTestServers.SingleShotTcpReceiver().use { server ->
            val ep = EndpointEntity(id = "ep-m", name = "PS5", host = "127.0.0.1", port = server.port, bindToWifiLan = false)
            coordinator.sendBinarySource(ep, source)
            val failed = withTimeout(5_000) {
                coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
            }
            assertEquals(TransferPhase.FAILED, failed.phase)
            assertEquals("Preparation failed", failed.statusLine)
            assertTrue(failed.errorDetail.orEmpty().contains("2", ignoreCase = true) || failed.errorDetail.orEmpty().contains("asset", ignoreCase = true))
            assertEquals("Ambiguous release must NEVER touch target port", 0, server.acceptedCount.get())
        }

        // Batch downloadSources routes MultiplePayloadAssetsException to onAmbiguous callback
        val ambiguous = CompletableDeferred<MultiplePayloadAssetsException>()
        val done = CompletableDeferred<Pair<Int, Int>>()
        coordinator.downloadSources(
            sources = listOf(source),
            onAmbiguous = { ambiguous.complete(it) },
            onComplete = { ok, fail, _ -> done.complete(ok to fail) }
        )
        val ex = withTimeout(5_000) { ambiguous.await() }
        assertEquals(2, ex.candidateAssets.size)
        assertEquals(0 to 0, withTimeout(5_000) { done.await() })
    }

    @Test
    fun rapidCancelActiveNeverDeadlocksSubsequentTransferAndPreservesCancelledState() = runBlocking {
        val payload = EngineTestBuilders.elfBytes("FOLLOW_UP_PAYLOAD")
        val asset = EngineTestBuilders.asset("gate.elf", payload)
        fakeFetcher.registerBlob(asset.downloadUrl, payload)
        fakeFetcher.registerRelease(
            "demo/gate",
            listOf(EngineTestBuilders.releaseSummary("v1.0", listOf(asset), repo = "demo/gate"))
        )

        // Repeat immediate start+cancel cycles to stress CoroutineStart.LAZY early-cancel lock release
        val blockedSource = BinarySourceEntity(
            id = "src-gate",
            name = "Gated Source",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "demo/gate",
            assetPattern = "*.elf"
        )
        val epDummy = EndpointEntity(id = "ep-d", name = "Loop", host = "127.0.0.1", port = 1, bindToWifiLan = false)
        repeat(10) {
            fakeFetcher.downloadGate = CompletableDeferred()
            assertTrue("Cycle $it must not be deadlocked by prior early cancel", coordinator.sendBinarySource(epDummy, blockedSource))
            coordinator.cancelActive()
            fakeFetcher.downloadGate?.complete(Unit)
            // Wait briefly for state to settle into FAILED (Cancelled)
            withTimeout(3_000) {
                coordinator.state.first { !it.isActive }
            }
            assertEquals("Cancelled", coordinator.state.value.statusLine)
        }

        // Now verify a real transfer immediately succeeds after all those rapid cancels
        fakeFetcher.downloadGate = null
        val okFile = File(env.tempDir, "ok.bin").apply { writeBytes(payload) }
        val okSource = BinarySourceEntity(
            id = "src-ok",
            name = "OK",
            kind = BinarySourceKind.HTTPS_URL.name,
            uriOrUrl = "https://example.com/ok.bin",
            cachedBlobPath = okFile.absolutePath,
            sizeBytes = payload.size.toLong(),
            sha256Hex = HexCodec.sha256Hex(payload)
        )
        LoopbackTestServers.SingleShotTcpReceiver().use { server ->
            val ep = EndpointEntity(id = "ep-ok", name = "Loop", host = "127.0.0.1", port = server.port, bindToWifiLan = false, readReplyTimeoutMs = 0)
            assertTrue(coordinator.sendBinarySource(ep, okSource))
            val done = withTimeout(5_000) {
                coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
            }
            assertEquals(TransferPhase.COMPLETED, done.phase)
            assertEquals(HexCodec.sha256Hex(payload), HexCodec.sha256Hex(withTimeout(3_000) { server.receivedBytes.await() }))
        }
    }

    @Test
    fun cancelActiveDuringWaitForPortAndDuringFlowCleanlyRecoversForFollowUpSend() = runBlocking {
        val unusedPort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val payload = "WAIT_CANCEL_TEST".toByteArray()
        val blobFile = File(env.tempDir, "wait_cancel.bin").apply { writeBytes(payload) }
        val source = BinarySourceEntity(
            id = "src-wait",
            name = "Wait Cancel",
            kind = BinarySourceKind.HTTPS_URL.name,
            uriOrUrl = "https://example.com/w.bin",
            cachedBlobPath = blobFile.absolutePath,
            sizeBytes = payload.size.toLong(),
            sha256Hex = HexCodec.sha256Hex(payload)
        )
        val waitEp = EndpointEntity(
            id = "ep-closed",
            name = "Closed",
            host = "127.0.0.1",
            port = unusedPort,
            bindToWifiLan = false,
            waitForPortTimeoutSec = 30
        )

        // 1. Cancel mid-Wait-for-Port
        assertTrue(coordinator.sendBinarySource(waitEp, source))
        withTimeout(5_000) {
            coordinator.state.first { it.phase == TransferPhase.WAITING_FOR_PORT }
        }
        coordinator.cancelActive()
        assertEquals(TransferPhase.FAILED, coordinator.state.value.phase)
        assertEquals("Cancelled", coordinator.state.value.statusLine)

        // 2. Cancel mid-Flow (long delay)
        val longFlow = FlowWithSteps(
            flow = FlowEntity(id = "fl-cancel", name = "Long Delay Flow"),
            steps = listOf(
                FlowStepEntity(flowId = "fl-cancel", stepOrder = 0, stepType = FlowStepType.DELAY_MS.name, durationMs = 30_000L)
            )
        )
        assertTrue(coordinator.runFlow(longFlow, emptyList(), emptyList(), null))
        withTimeout(5_000) {
            coordinator.state.first { it.phase == TransferPhase.RUNNING_FLOW && it.statusLine.contains("Step 1/1") }
        }
        coordinator.cancelActive()
        assertEquals(TransferPhase.FAILED, coordinator.state.value.phase)
        assertEquals("Cancelled", coordinator.state.value.statusLine)

        // 3. Follow-up real transfer immediately succeeds
        LoopbackTestServers.SingleShotTcpReceiver().use { server ->
            val okEp = EndpointEntity(id = "ep-rec", name = "Loop", host = "127.0.0.1", port = server.port, bindToWifiLan = false, readReplyTimeoutMs = 0)
            assertTrue(coordinator.sendBinarySource(okEp, source))
            val done = withTimeout(5_000) {
                coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
            }
            assertEquals(TransferPhase.COMPLETED, done.phase)
        }
    }

    @Test
    fun sendFailureRecordsFailedHistoryEntryWithErrorDetail() = runBlocking {
        val unusedPort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val payload = "FAIL_TEST".toByteArray()
        val blobFile = File(env.tempDir, "fail.bin").apply { writeBytes(payload) }
        val source = BinarySourceEntity(
            id = "src-fail",
            name = "Fail Payload",
            kind = BinarySourceKind.HTTPS_URL.name,
            uriOrUrl = "https://example.com/fail.bin",
            cachedBlobPath = blobFile.absolutePath,
            sizeBytes = payload.size.toLong(),
            sha256Hex = HexCodec.sha256Hex(payload)
        )
        val ep = EndpointEntity(
            id = "ep-refused",
            name = "Refused",
            host = "127.0.0.1",
            port = unusedPort,
            bindToWifiLan = false,
            waitForPortTimeoutSec = 0
        )

        coordinator.sendBinarySource(ep, source)
        val failed = withTimeout(5_000) {
            coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
        }
        assertEquals(TransferPhase.FAILED, failed.phase)
        assertEquals("Transfer failed", failed.statusLine)
        assertFalse(failed.errorDetail.isNullOrBlank())

        val hist = withTimeout(3_000) { repository.history.first { it.isNotEmpty() } }.single()
        assertFalse(hist.succeeded)
        assertEquals(TransferDirection.SEND_FILE.name, hist.direction)
        assertEquals("src-fail", hist.sourceId)
        assertFalse(hist.errorMessage.isNullOrBlank())
    }

    @Test
    fun flowFailedRecordsPartialBytesAndPrepFailureDoesNotMarkTargetsSettling() = runBlocking {
        val payload = "STEP1_PARTIAL_BYTES".toByteArray()
        val blobFile = File(env.tempDir, "partial.bin").apply { writeBytes(payload) }
        val source = BinarySourceEntity(
            id = "src-p",
            name = "Step 1 File",
            kind = BinarySourceKind.HTTPS_URL.name,
            uriOrUrl = "https://example.com/p.bin",
            cachedBlobPath = blobFile.absolutePath,
            sizeBytes = payload.size.toLong(),
            sha256Hex = HexCodec.sha256Hex(payload)
        )
        val unusedPort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }

        // 1. Prep failure (step 2 references missing source) must NOT mark step 1's target settling
        val prepFailEp = EndpointEntity(id = "ep-prep", name = "Prep", host = "127.0.0.1", port = 19999, bindToWifiLan = false)
        val prepFailFlow = FlowWithSteps(
            flow = FlowEntity(id = "fl-prep-fail", name = "Prep Fail"),
            steps = listOf(
                FlowStepEntity(flowId = "fl-prep-fail", stepOrder = 0, stepType = FlowStepType.WAIT_FOR_PORT.name, endpointId = "ep-prep", timeoutSec = 2),
                FlowStepEntity(flowId = "fl-prep-fail", stepOrder = 1, stepType = FlowStepType.SEND_SOURCE.name, endpointId = "ep-prep", sourceId = "non-existent")
            )
        )
        coordinator.runFlow(prepFailFlow, listOf(prepFailEp), listOf(source), prepFailEp)
        val prepDone = withTimeout(5_000) {
            coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
        }
        assertEquals(TransferPhase.FAILED, prepDone.phase)
        assertEquals("Flow preparation failed", prepDone.statusLine)
        assertFalse(
            "Target must not be marked settling when flow failed during preparation",
            env.targetGate.isTargetBusyOrSettling("127.0.0.1", 19999)
        )

        // 2. Runtime step 2 failure records step 1's partial bytes in transfer_history
        LoopbackTestServers.SingleShotTcpReceiver().use { server ->
            val okEp = EndpointEntity(id = "ep-s1", name = "S1", host = "127.0.0.1", port = server.port, bindToWifiLan = false, readReplyTimeoutMs = 0)
            val badEp = EndpointEntity(id = "ep-s2", name = "S2", host = "127.0.0.1", port = unusedPort, bindToWifiLan = false)
            val partialFlow = FlowWithSteps(
                flow = FlowEntity(id = "fl-partial", name = "Partial Fail Flow"),
                steps = listOf(
                    FlowStepEntity(flowId = "fl-partial", stepOrder = 0, stepType = FlowStepType.SEND_SOURCE.name, endpointId = "ep-s1", sourceId = "src-p"),
                    FlowStepEntity(flowId = "fl-partial", stepOrder = 1, stepType = FlowStepType.SEND_PACKET.name, endpointId = "ep-s2", packetPayload = "DEAD", packetFormat = "HEX", packetProtocol = "TCP")
                )
            )
            coordinator.runFlow(partialFlow, listOf(okEp, badEp), listOf(source), okEp)
            val flowFailed = withTimeout(5_000) {
                coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
            }
            assertEquals(TransferPhase.FAILED, flowFailed.phase)
            assertTrue(flowFailed.statusLine.contains("step 2", ignoreCase = true))

            val hist = withTimeout(3_000) { repository.history.first { it.isNotEmpty() } }.first()
            assertFalse(hist.succeeded)
            assertEquals(payload.size.toLong(), hist.bytesTransferred)
        }
    }

    @Test
    fun runFlowSupportsHexUdpAndPerStepEndpoints() = runBlocking {
        DatagramSocket(0, InetAddress.getByName("127.0.0.1")).use { ds ->
            ds.soTimeout = 3_000
            val receivedUdp = CompletableDeferred<ByteArray>()
            val udpThread = Thread {
                runCatching {
                    val buf = ByteArray(1024)
                    val pkt = DatagramPacket(buf, buf.size)
                    ds.receive(pkt)
                    receivedUdp.complete(pkt.data.copyOfRange(pkt.offset, pkt.offset + pkt.length))
                }
            }.apply { start() }

            LoopbackTestServers.SingleShotTcpReceiver().use { tcpServer ->
                val epTcp = EndpointEntity(id = "ep-tcp", name = "TCP", host = "127.0.0.1", port = tcpServer.port, bindToWifiLan = false, readReplyTimeoutMs = 0)
                val epUdp = EndpointEntity(id = "ep-udp", name = "UDP", host = "127.0.0.1", port = ds.localPort, bindToWifiLan = false)
                val flow = FlowWithSteps(
                    flow = FlowEntity(id = "fl-multi-ep", name = "Multi-Endpoint HEX/UDP"),
                    steps = listOf(
                        FlowStepEntity(flowId = "fl-multi-ep", stepOrder = 0, stepType = FlowStepType.SEND_PACKET.name, endpointId = "ep-tcp", packetPayload = "DE AD BE EF", packetFormat = "HEX", packetProtocol = "TCP"),
                        FlowStepEntity(flowId = "fl-multi-ep", stepOrder = 1, stepType = FlowStepType.SEND_PACKET.name, endpointId = "ep-udp", packetPayload = "CA FE", packetFormat = "HEX", packetProtocol = "UDP")
                    )
                )
                coordinator.runFlow(flow, listOf(epTcp, epUdp), emptyList(), fallbackEndpoint = null)
                val done = withTimeout(5_000) {
                    coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
                }
                udpThread.join(2000)
                assertEquals(TransferPhase.COMPLETED, done.phase)
                assertEquals("DE AD BE EF", HexCodec.encode(withTimeout(3_000) { tcpServer.receivedBytes.await() }).uppercase())
                assertEquals("CA FE", HexCodec.encode(withTimeout(3_000) { receivedUdp.await() }).uppercase())
            }
        }
    }

    @Test
    fun atomicDownloadSlotGuardPreventsDuplicateConcurrentDownloads(): Unit = runBlocking {
        val payload = EngineTestBuilders.elfBytes("ATOMIC_SLOT")
        val asset = EngineTestBuilders.asset("slot.elf", payload)
        fakeFetcher.registerBlob(asset.downloadUrl, payload)
        fakeFetcher.registerRelease(
            "demo/slot",
            listOf(EngineTestBuilders.releaseSummary("v1.0", listOf(asset), repo = "demo/slot"))
        )
        fakeFetcher.downloadStarted = CompletableDeferred()
        fakeFetcher.downloadGate = CompletableDeferred()

        val source = BinarySourceEntity(
            id = "src-slot",
            name = "Slot",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "demo/slot",
            assetPattern = "*.elf"
        )
        repository.saveBinarySource(source)

        val firstDone = CompletableDeferred<Result<BinarySourceEntity>>()
        var secondCalled = false
        // Call twice back-to-back synchronously before IO coroutine can run
        coordinator.downloadSource(source) { firstDone.complete(it) }
        coordinator.downloadSource(source) { secondCalled = true }
        assertTrue("Slot must be claimed synchronously before IO dispatch", source.id in coordinator.activeDownloads.value)

        withTimeout(3_000) { fakeFetcher.downloadStarted!!.await() }
        fakeFetcher.downloadGate!!.complete(Unit)
        assertTrue(withTimeout(5_000) { firstDone.await() }.isSuccess)
        assertEquals("Second duplicate download call must be ignored", 1, fakeFetcher.downloadCallCount)
        assertFalse(secondCalled)
        withTimeout(3_000) {
            coordinator.activeDownloads.first { source.id !in it }
        }
    }

    @Test
    fun sendBinarySourceSupportsUdpProtocolAndAdvancedStreamOptions() = runBlocking {
        val payload = "UDP_STREAM_COORDINATOR_PAYLOAD".toByteArray()
        val blobFile = File(env.tempDir, "test_udp_stream.bin").apply { writeBytes(payload) }
        val source = BinarySourceEntity(
            id = "src-udp",
            name = "UDP Payload",
            kind = BinarySourceKind.HTTPS_URL.name,
            uriOrUrl = "https://example.com/test_udp_stream.bin",
            cachedBlobPath = blobFile.absolutePath,
            sizeBytes = payload.size.toLong(),
            sha256Hex = HexCodec.sha256Hex(payload)
        )
        repository.saveBinarySource(source)

        DatagramSocket(0, InetAddress.getByName("127.0.0.1")).use { ds ->
            ds.soTimeout = 3_000
            val udpPort = ds.localPort
            var received = ByteArray(0)
            val srvThread = Thread {
                runCatching {
                    val buf = ByteArray(2048)
                    val pkt = DatagramPacket(buf, buf.size)
                    ds.receive(pkt)
                    received = pkt.data.copyOfRange(pkt.offset, pkt.offset + pkt.length)
                    val ack = "U-ACK".toByteArray()
                    ds.send(DatagramPacket(ack, ack.size, pkt.address, pkt.port))
                }
            }.apply { start() }

            val endpoint = EndpointEntity(
                id = "ep-udp",
                name = "UDP Loopback",
                host = "127.0.0.1",
                port = udpPort,
                bindToWifiLan = false,
                readReplyTimeoutMs = 500
            )
            repository.saveEndpoint(endpoint)

            coordinator.sendBinarySource(
                endpoint = endpoint,
                source = source,
                advancedOptions = StreamSendOptions(
                    protocol = TransportProtocol.UDP,
                    ipFamily = IpAddressFamily.IPV4_ONLY,
                    readReplyTimeoutMs = 400
                )
            )
            val done = withTimeout(5_000) {
                coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
            }
            srvThread.join(2_000)

            assertEquals(TransferPhase.COMPLETED, done.phase)
            assertEquals(HexCodec.sha256Hex(payload), done.sha256Hex)
            assertEquals("U-ACK", done.replyPreviewUtf8)
            assertEquals(String(payload), String(received))
        }
    }

    @Test
    fun rejectsConcurrentSendAndFlowWhileTransferIsInFlightWithoutCancellingFirst() = runBlocking {
        val payload = ByteArray(128 * 1024) { (it % 251).toByte() }
        val blobFile = File(env.tempDir, "test_single_flight.elf").apply { writeBytes(payload) }
        val source = BinarySourceEntity(
            id = "src-sf",
            name = "Single Flight ELF",
            kind = BinarySourceKind.HTTPS_URL.name,
            uriOrUrl = "https://example.com/sf.elf",
            resolvedFileName = "sf.elf",
            cachedBlobPath = blobFile.absolutePath,
            sizeBytes = payload.size.toLong(),
            sha256Hex = HexCodec.sha256Hex(payload)
        )
        repository.saveBinarySource(source)

        LoopbackTestServers.SingleShotTcpReceiver().use { server ->
            val endpoint = EndpointEntity(
                id = "ep-sf",
                name = "SingleFlight",
                host = "127.0.0.1",
                port = server.port,
                bindToWifiLan = false,
                halfCloseOnEof = true,
                readReplyTimeoutMs = 0
            )
            repository.saveEndpoint(endpoint)

            val startedFirst = coordinator.sendBinarySource(
                endpoint = endpoint,
                source = source,
                advancedOptions = StreamSendOptions(chunkDelayMs = 200L, readReplyTimeoutMs = 0)
            )
            assertTrue(startedFirst)

            withTimeout(3_000) {
                coordinator.state.first { it.isActive }
            }

            assertFalse("Second concurrent send must be rejected while first is active", coordinator.sendBinarySource(endpoint, source))
            val flow = FlowWithSteps(
                flow = FlowEntity(id = "fl-sf", name = "Blocked Flow"),
                steps = listOf(FlowStepEntity(flowId = "fl-sf", stepOrder = 0, stepType = FlowStepType.DELAY_MS.name, durationMs = 50L))
            )
            assertFalse("Concurrent flow must be rejected while send is active", coordinator.runFlow(flow, listOf(endpoint), listOf(source), endpoint))

            val done = withTimeout(5_000) {
                coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
            }
            assertEquals(TransferPhase.COMPLETED, done.phase)
            assertEquals(HexCodec.sha256Hex(payload), HexCodec.sha256Hex(withTimeout(3_000) { server.receivedBytes.await() }))
        }
    }

    @Test
    fun syncUrlPresetPacksBatchHandles304UpdatesErrorsAndNeverMutatesLibrary() = runBlocking {
        val urlUpdated = "https://nc.mewx.org/presets/sync-upd.ncng.json"
        val urlNotMod = "https://nc.mewx.org/presets/sync-304.ncng.json"
        val urlFailing = "https://nc.mewx.org/presets/sync-err.ncng.json"

        val rawUpdV1 = """
            {
              "schemaVersion": 1,
              "packName": "Sync Pack A",
              "remoteSources": [
                { "id": "sync-a-1", "name": "Tool A1", "kind": "GITHUB_RELEASE", "repo": "demo/a1", "assetPattern": "*.elf" }
              ]
            }
        """.trimIndent()
        val rawUpdV2 = """
            {
              "schemaVersion": 1,
              "packName": "Sync Pack A",
              "remoteSources": [
                { "id": "sync-a-1", "name": "Tool A1 Upstream", "kind": "GITHUB_RELEASE", "repo": "demo/a1", "assetPattern": "*.elf" },
                { "id": "sync-a-2", "name": "Tool A2 New", "kind": "GITHUB_RELEASE", "repo": "demo/a2", "assetPattern": "*.elf" }
              ]
            }
        """.trimIndent()
        val rawNotMod = """
            {
              "schemaVersion": 1,
              "packName": "Sync Pack B",
              "remoteSources": [
                { "id": "sync-b-1", "name": "Tool B1", "kind": "GITHUB_RELEASE", "repo": "demo/b1", "assetPattern": "*.elf" }
              ]
            }
        """.trimIndent()
        val rawFail = """
            {
              "schemaVersion": 1,
              "packName": "Sync Pack C",
              "remoteSources": []
            }
        """.trimIndent()

        repository.saveBinarySource(
            BinarySourceEntity(
                id = "sync-a-1",
                name = "Pinned User Name A1",
                kind = BinarySourceKind.GITHUB_RELEASE.name,
                uriOrUrl = "demo/a1",
                pinnedTag = "v1.0"
            )
        )

        val pUpd = repository.savePresetPackOnly(
            PresetPackCodec.decode(rawUpdV1).getOrThrow(),
            rawUpdV1,
            sourceUrl = urlUpdated,
            etag = "\"a-v1\""
        ).getOrThrow()
        val p304 = repository.savePresetPackOnly(
            PresetPackCodec.decode(rawNotMod).getOrThrow(),
            rawNotMod,
            sourceUrl = urlNotMod,
            etag = "\"b-v1\""
        ).getOrThrow()
        val pFail = repository.savePresetPackOnly(
            PresetPackCodec.decode(rawFail).getOrThrow(),
            rawFail,
            sourceUrl = urlFailing,
            etag = "\"c-v1\""
        ).getOrThrow()
        val pLocal = repository.savePresetPackOnly(
            PresetPackCodec.decode(rawFail.replace("Sync Pack C", "Local Only")).getOrThrow(),
            rawFail.replace("Sync Pack C", "Local Only"),
            sourceUrl = null
        ).getOrThrow()

        val seenEtags = mutableMapOf<String, String?>()
        fakeFetcher.textDocumentResponder = { url, etag ->
            seenEtags[url] = etag
            when (url) {
                urlUpdated -> TextDocumentResult.Content(rawUpdV2, "\"a-v2\"")
                urlNotMod -> TextDocumentResult.NotModified("\"b-v1\"")
                urlFailing -> throw IOException("Simulated offline error")
                else -> throw AssertionError("Unexpected URL fetched: $url")
            }
        }

        val done = CompletableDeferred<PresetBatchSyncSummary>()
        coordinator.syncUrlPresetPacksBatch(
            packs = listOf(pUpd, p304, pFail, pLocal),
            markUnreviewed = true
        ) { done.complete(it) }

        val summary = withTimeout(5_000) { done.await() }
        assertEquals(3, summary.checked)
        assertEquals(1, summary.updated)
        assertEquals(1, summary.unchanged)
        assertEquals(1, summary.newItemsDiscovered)
        assertEquals(1, summary.failed)
        assertEquals("\"a-v1\"", seenEtags[urlUpdated])
        assertEquals("\"b-v1\"", seenEtags[urlNotMod])
        assertFalse(coordinator.isSyncingPresets.value)

        val savedAfter = repository.savedPresetPacks.first().associateBy { it.id }
        val updAfter = savedAfter[pUpd.id]!!
        assertEquals("\"a-v2\"", updAfter.cachedEtag)
        assertTrue(updAfter.hasUnreviewedUpdate)
        assertEquals(1, updAfter.pendingNewItemsCount)

        val failAfter = savedAfter[pFail.id]!!
        assertEquals(rawFail, failAfter.rawJson)
        assertFalse(failAfter.hasUnreviewedUpdate)

        val srcA1 = repository.getBinarySource("sync-a-1")!!
        assertEquals("Pinned User Name A1", srcA1.name)
        assertEquals("v1.0", srcA1.pinnedTag)
        assertNull(repository.getBinarySource("sync-a-2"))
    }

    @Test
    fun closeStopsForegroundServiceAndClearsOwnedCancelHandler() {
        assertNotNull(TransferForegroundService.cancelHandler)
        coordinator.close()
        assertNull("close() must clear its own cancelHandler to prevent memory leaks", TransferForegroundService.cancelHandler)
        val stopped = shadowOf(env.app).nextStoppedService
        assertNotNull("close() must stop TransferForegroundService", stopped)
        assertEquals(TransferForegroundService::class.java.name, stopped.component?.className)
    }
}
