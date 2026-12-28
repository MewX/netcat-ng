package org.mewx.nc.ui.stream

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.data.NetcatRepository
import org.mewx.nc.data.UpdateCheckOutcome
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.FlowEntity
import org.mewx.nc.data.db.FlowStepEntity
import org.mewx.nc.data.db.FlowStepType
import org.mewx.nc.data.db.FlowWithSteps
import org.mewx.nc.engine.DownloadedBlob
import org.mewx.nc.engine.FlowRunner
import org.mewx.nc.engine.GithubAssetInfo
import org.mewx.nc.engine.GithubReleaseResult
import org.mewx.nc.engine.GithubReleaseSummary
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.RawTcpFileSender
import org.mewx.nc.engine.RemoteSourceFetcher
import org.mewx.nc.engine.RemoteStreamHandle
import org.mewx.nc.engine.TextDocumentResult
import org.mewx.nc.service.TransferForegroundService
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TransferCoordinatorRobolectricTest {

    private lateinit var context: Context
    private lateinit var repository: NetcatRepository
    private lateinit var fakeFetcher: FakeCoordinatorFetcher
    private lateinit var coordinator: TransferCoordinator

    private class FakeCoordinatorFetcher : RemoteSourceFetcher {
        var latestTag = "v1.8"
        var payloadBytes = "ELF_V1_8_BINARY_DATA".toByteArray()
        var redirectedRepo: String? = null
        var releases: List<GithubReleaseSummary> = emptyList()
        var textDocumentResponder: ((url: String, etag: String?) -> TextDocumentResult)? = null

        private fun currentAsset(): GithubAssetInfo = GithubAssetInfo(
            name = "tool-$latestTag.elf",
            downloadUrl = "https://github.com/${redirectedRepo ?: "owner/tool"}/releases/download/$latestTag/tool-$latestTag.elf",
            size = payloadBytes.size.toLong(),
            updatedAt = "2026-12-27T00:00:00Z",
            digest = "sha256:${HexCodec.sha256Hex(payloadBytes)}"
        )

        override suspend fun fetchLatestGithubRelease(
            ownerRepo: String,
            assetPattern: String,
            etag: String?
        ): GithubReleaseResult {
            val asset = currentAsset()
            return GithubReleaseResult.Release(
                repo = ownerRepo,
                tagName = latestTag,
                releaseName = "Release $latestTag",
                htmlUrl = "https://github.com/${redirectedRepo ?: ownerRepo}/releases/tag/$latestTag",
                publishedAt = "2026-12-27T00:00:00Z",
                etag = "etag-$latestTag",
                matchingAssets = listOf(asset),
                allAssets = listOf(asset),
                canonicalRepo = redirectedRepo ?: ownerRepo
            )
        }

        override suspend fun listGithubReleases(
            ownerRepo: String,
            assetPattern: String,
            perPage: Int
        ): List<GithubReleaseSummary> {
            if (releases.isNotEmpty()) return releases
            val asset = currentAsset()
            return listOf(
                GithubReleaseSummary(
                    repo = ownerRepo,
                    tagName = latestTag,
                    releaseName = "Release $latestTag",
                    htmlUrl = "https://github.com/${redirectedRepo ?: ownerRepo}/releases/tag/$latestTag",
                    publishedAt = "2026-12-27T00:00:00Z",
                    prerelease = false,
                    matchingAssets = listOf(asset),
                    allAssets = listOf(asset),
                    canonicalRepo = redirectedRepo ?: ownerRepo
                )
            )
        }

        override suspend fun openRemoteStream(url: String): RemoteStreamHandle =
            RemoteStreamHandle(ByteArrayInputStream(payloadBytes), payloadBytes.size.toLong()) {}

        override suspend fun fetchTextDocumentConditional(
            url: String,
            etag: String?,
            maxBytes: Long
        ): TextDocumentResult {
            val responder = textDocumentResponder ?: throw UnsupportedOperationException("No responder set")
            return responder(url, etag)
        }

        override suspend fun downloadNonExecutableBlob(
            downloadUrl: String,
            destinationFile: File,
            onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
        ): DownloadedBlob {
            destinationFile.parentFile?.mkdirs()
            destinationFile.writeBytes(payloadBytes)
            onProgress(payloadBytes.size.toLong(), payloadBytes.size.toLong())
            return DownloadedBlob(
                file = destinationFile,
                bytesDownloaded = payloadBytes.size.toLong(),
                sha256Hex = HexCodec.sha256Hex(payloadBytes),
                sourceUrl = downloadUrl
            )
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repository = NetcatRepository(context)
        runBlocking { repository.clearHistory() }
        fakeFetcher = FakeCoordinatorFetcher()
        val sender = RawTcpFileSender()
        coordinator = TransferCoordinator(
            context = context,
            repository = repository,
            sender = sender,
            remoteFetcher = fakeFetcher,
            flowRunner = FlowRunner(sender)
        )
    }

    @After
    fun tearDown() {
        coordinator.cancelActive()
    }

    @Test
    fun downloadUpdateRollbackAndBatchCheckLifecycle() = runBlocking {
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

        // 2. Upstream releases v1.9 -> batch check detects 1 update without overwriting v1.8
        fakeFetcher.latestTag = "v1.9"
        fakeFetcher.payloadBytes = "ELF_V1_9_BINARY_DATA".toByteArray()
        val oldAsset = GithubAssetInfo(
            name = "tool-v1.8.elf",
            downloadUrl = "https://github.com/owner/tool/releases/download/v1.8/tool-v1.8.elf",
            size = downloaded.sizeBytes,
            updatedAt = "2026-12-27T00:00:00Z",
            digest = "sha256:${downloaded.sha256Hex}"
        )
        val newAsset = GithubAssetInfo(
            name = "tool-v1.9.elf",
            downloadUrl = "https://github.com/owner/tool/releases/download/v1.9/tool-v1.9.elf",
            size = fakeFetcher.payloadBytes.size.toLong(),
            updatedAt = "2026-12-28T00:00:00Z",
            digest = "sha256:${HexCodec.sha256Hex(fakeFetcher.payloadBytes)}"
        )
        fakeFetcher.releases = listOf(
            GithubReleaseSummary(
                repo = "owner/tool",
                tagName = "v1.9",
                releaseName = "v1.9",
                htmlUrl = "https://github.com/owner/tool/releases/tag/v1.9",
                publishedAt = "2026-12-28T00:00:00Z",
                prerelease = false,
                matchingAssets = listOf(newAsset),
                allAssets = listOf(newAsset),
                canonicalRepo = "owner/tool"
            ),
            GithubReleaseSummary(
                repo = "owner/tool",
                tagName = "v1.8",
                releaseName = "v1.8",
                htmlUrl = "https://github.com/owner/tool/releases/tag/v1.8",
                publishedAt = "2026-12-27T00:00:00Z",
                prerelease = false,
                matchingAssets = listOf(oldAsset),
                allAssets = listOf(oldAsset),
                canonicalRepo = "owner/tool"
            )
        )

        val batchDone = CompletableDeferred<BatchUpdateSummary>()
        coordinator.checkUpdatesBatch(listOf(downloaded)) { batchDone.complete(it) }
        val summary = withTimeout(5_000) { batchDone.await() }
        assertEquals(1, summary.checked)
        assertEquals(1, summary.updatesFound)

        val refreshed = repository.getBinarySource("src-tool")!!
        assertEquals("v1.8", refreshed.activeVersionTag)
        assertEquals("v1.9", refreshed.latestAvailableTag)
        assertTrue(refreshed.hasPendingUpdate)

        // 3. Apply pending update -> upgrades to v1.9 and retains v1.8 for rollback
        val upgradeDone = CompletableDeferred<Result<BinarySourceEntity>>()
        coordinator.applyPendingUpdate(refreshed) { upgradeDone.complete(it) }
        val upgraded = withTimeout(5_000) { upgradeDone.await() }.getOrThrow()
        assertEquals("v1.9", upgraded.activeVersionTag)
        assertEquals("v1.8", upgraded.previousTag)

        // 4. Rollback offline -> returns to v1.8
        val rollbackDone = CompletableDeferred<Result<BinarySourceEntity>>()
        coordinator.rollbackToPreviousVersion(upgraded) { rollbackDone.complete(it) }
        val rolledBack = withTimeout(5_000) { rollbackDone.await() }.getOrThrow()
        assertEquals("v1.8", rolledBack.activeVersionTag)

        // 5. List releases for picker + repoint repository
        val listed = coordinator.listReleasesForPicker("owner/tool").getOrThrow()
        assertEquals(2, listed.size)

        val repointDone = CompletableDeferred<Result<BinarySourceEntity>>()
        coordinator.repointRepository(rolledBack, "mirror/tool") { repointDone.complete(it) }
        val repointed = withTimeout(5_000) { repointDone.await() }.getOrThrow()
        assertEquals("mirror/tool", repointed.uriOrUrl)

        // 5b. Clear local cache -> deletes local blobs and reverts to NOT_DOWNLOADED
        val clearDone = CompletableDeferred<Result<BinarySourceEntity>>()
        coordinator.clearLocalCache(repointed) { clearDone.complete(it) }
        val cleared = withTimeout(5_000) { clearDone.await() }.getOrThrow()
        assertNull(cleared.cachedBlobPath)
        assertNull(cleared.pinnedTag)
        assertFalse(File(downloaded.cachedBlobPath!!).exists())

        // 6. Batch download for a brand-new source
        fakeFetcher.releases = emptyList()
        val src2 = BinarySourceEntity(id = "src-two", name = "Two", kind = BinarySourceKind.GITHUB_RELEASE.name, uriOrUrl = "owner/two", assetPattern = "*.elf")
        repository.saveBinarySource(src2)
        val batchDl = CompletableDeferred<Pair<Int, Int>>()
        coordinator.downloadSources(listOf(src2)) { ok, fail, _ -> batchDl.complete(ok to fail) }
        assertEquals(1 to 0, withTimeout(5_000) { batchDl.await() })
    }

    @Test
    fun sendBinarySourceAndRunFlowOverLoopbackTcp() = runBlocking {
        // Prepare cached blob
        val payload = "NETCAT_NG_LOOPBACK_TEST_PAYLOAD".toByteArray()
        val blobFile = File(context.filesDir, "test_loopback.bin").apply { writeBytes(payload) }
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

        // Spin up loopback TCP server that accepts 3 connections (sendBinarySource + WaitForPort + Flow SendStream)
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

            // 1. Direct sendBinarySource
            coordinator.sendBinarySource(endpoint, source)
            val completedState = withTimeout(5_000) {
                coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
            }
            assertEquals(TransferPhase.COMPLETED, completedState.phase)
            assertEquals("ACK_OK", completedState.replyPreviewUtf8)
            assertEquals(HexCodec.sha256Hex(payload), completedState.sha256Hex)
            coordinator.dismissBanner()
            assertEquals(TransferPhase.IDLE, coordinator.state.value.phase)

            // 2. Run Quick Flow (WaitForPort -> SendSource -> Delay(50ms) -> SendPacket)
            val flowWithSteps = FlowWithSteps(
                flow = FlowEntity(id = "fl-loop", name = "Loopback Flow"),
                steps = listOf(
                    FlowStepEntity(flowId = "fl-loop", stepOrder = 0, stepType = FlowStepType.WAIT_FOR_PORT.name, timeoutSec = 5),
                    FlowStepEntity(flowId = "fl-loop", stepOrder = 1, stepType = FlowStepType.SEND_SOURCE.name, sourceId = "src-send"),
                    FlowStepEntity(flowId = "fl-loop", stepOrder = 2, stepType = FlowStepType.DELAY_MS.name, durationMs = 50L),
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
            val flowHistory = recorded.first { it.direction == org.mewx.nc.data.db.TransferDirection.RUN_FLOW.name }
            assertEquals(payload.size.toLong() + "PING".length.toLong(), flowHistory.bytesTransferred)
            assertTrue(flowHistory.succeeded)
        }
    }

    @Test
    fun sendCachedGithubReleaseDoesNotOverwritePinnedHashInRepository() = runBlocking {
        val diskBytes = "ACTUAL_BYTES_SENT_OVER_TCP".toByteArray()
        val blobFile = File(context.filesDir, "test_immutable_gh.elf").apply { writeBytes(diskBytes) }
        val pinnedSha = "a".repeat(64)
        val pinnedSize = 999L
        val source = BinarySourceEntity(
            id = "src-gh-immutable",
            name = "Pinned Release ELF",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "owner/tool",
            assetPattern = "*.elf",
            pinnedTag = "v1.8",
            cachedTag = "v1.8",
            cachedBlobPath = blobFile.absolutePath,
            sizeBytes = pinnedSize,
            sha256Hex = pinnedSha
        )
        repository.saveBinarySource(source)

        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { server ->
            val port = server.localPort
            val serverThread = Thread {
                runCatching {
                    server.accept().use { sock ->
                        sock.soTimeout = 1000
                        sock.getInputStream().readBytes()
                    }
                }
            }.apply { start() }

            val endpoint = EndpointEntity(
                id = "ep-immutable",
                name = "Loopback",
                host = "127.0.0.1",
                port = port,
                bindToWifiLan = false,
                halfCloseOnEof = true,
                readReplyTimeoutMs = 200
            )
            repository.saveEndpoint(endpoint)

            coordinator.sendBinarySource(endpoint, source)
            val completed = withTimeout(5_000) {
                coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
            }
            serverThread.join(2000)

            assertEquals(TransferPhase.COMPLETED, completed.phase)
            assertEquals(HexCodec.sha256Hex(diskBytes), completed.sha256Hex)

            val stored = repository.getBinarySource("src-gh-immutable")!!
            assertEquals("Pinned GitHub release SHA-256 must not be silently overwritten", pinnedSha, stored.sha256Hex)
            assertEquals("Pinned GitHub release size must not be silently overwritten", pinnedSize, stored.sizeBytes)
        }
    }

    @Test
    fun transferForegroundServiceHandlesStartStopAndCancel() {
        var cancelled = false
        TransferForegroundService.cancelHandler = { cancelled = true }

        val controller = Robolectric.buildService(TransferForegroundService::class.java).create()
        val service = controller.get()
        assertNull(service.onBind(null))

        val startIntent = Intent(context, TransferForegroundService::class.java).apply {
            action = "org.mewx.nc.action.UPDATE_TRANSFER"
            putExtra("extra_title", "Streaming kstuff-ng")
            putExtra("extra_detail", "50%")
            putExtra("extra_progress", 50)
        }
        service.onStartCommand(startIntent, 0, 1)

        val cancelIntent = Intent(context, TransferForegroundService::class.java).apply {
            action = "org.mewx.nc.action.CANCEL_TRANSFER"
        }
        service.onStartCommand(cancelIntent, 0, 2)
        assertTrue(cancelled)

        val stopIntent = Intent(context, TransferForegroundService::class.java).apply {
            action = "org.mewx.nc.action.STOP_TRANSFER"
        }
        service.onStartCommand(stopIntent, 0, 3)

        TransferForegroundService.startOrUpdate(context, "Title", "Detail", 10)
        TransferForegroundService.stop(context)
        TransferForegroundService.cancelHandler = null
        controller.destroy()
    }

    @Test
    fun sendBinarySourceSupportsUdpProtocolAndAdvancedStreamOptions() = runBlocking {
        val payload = "UDP_STREAM_COORDINATOR_PAYLOAD".toByteArray()
        val blobFile = File(context.filesDir, "test_udp_stream.bin").apply { writeBytes(payload) }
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

        java.net.DatagramSocket(0, InetAddress.getByName("127.0.0.1")).use { ds ->
            ds.soTimeout = 3_000
            val udpPort = ds.localPort
            var received = ByteArray(0)
            val srvThread = Thread {
                runCatching {
                    val buf = ByteArray(2048)
                    val pkt = java.net.DatagramPacket(buf, buf.size)
                    ds.receive(pkt)
                    received = pkt.data.copyOfRange(pkt.offset, pkt.offset + pkt.length)
                    val ack = "U-ACK".toByteArray()
                    ds.send(java.net.DatagramPacket(ack, ack.size, pkt.address, pkt.port))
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
                    protocol = org.mewx.nc.engine.TransportProtocol.UDP,
                    ipFamily = org.mewx.nc.engine.IpAddressFamily.IPV4_ONLY,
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
        val blobFile = File(context.filesDir, "test_single_flight.elf").apply { writeBytes(payload) }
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

        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { server ->
            val port = server.localPort
            val received = CompletableDeferred<ByteArray>()
            val serverThread = Thread {
                runCatching {
                    server.accept().use { sock ->
                        val data = sock.getInputStream().readBytes()
                        received.complete(data)
                    }
                }
            }.apply { start() }

            val endpoint = EndpointEntity(
                id = "ep-sf",
                name = "SingleFlight",
                host = "127.0.0.1",
                port = port,
                bindToWifiLan = false,
                halfCloseOnEof = true,
                readReplyTimeoutMs = 0
            )
            repository.saveEndpoint(endpoint)

            // Slow first send slightly with chunkDelayMs so second send arrives while in-flight
            val startedFirst = coordinator.sendBinarySource(
                endpoint = endpoint,
                source = source,
                advancedOptions = StreamSendOptions(chunkDelayMs = 250L, readReplyTimeoutMs = 0)
            )
            assertTrue(startedFirst)

            // Wait until first transfer is actively streaming/preparing
            withTimeout(3_000) {
                coordinator.state.first { it.isActive }
            }

            // Concurrent send and concurrent flow MUST be rejected without cancelling the first transfer
            val startedSecond = coordinator.sendBinarySource(endpoint, source)
            assertFalse("Second concurrent send must be rejected while first is active", startedSecond)
            val flow = FlowWithSteps(
                flow = FlowEntity(id = "fl-sf", name = "Blocked Flow"),
                steps = listOf(FlowStepEntity(flowId = "fl-sf", stepOrder = 0, stepType = FlowStepType.DELAY_MS.name, durationMs = 50L))
            )
            assertFalse("Concurrent flow must be rejected while send is active", coordinator.runFlow(flow, listOf(endpoint), listOf(source), endpoint))

            val done = withTimeout(5_000) {
                coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
            }
            serverThread.join(2_000)
            assertEquals(TransferPhase.COMPLETED, done.phase)
            assertEquals(HexCodec.sha256Hex(payload), HexCodec.sha256Hex(received.await()))
        }
    }

    @Test
    fun syncUrlPresetPacksBatchHandles304UpdatesErrorsAndNeverMutatesLibrary() = runBlocking {
        // Clean any pre-existing preset packs or sources from earlier tests sharing the singleton DB
        repository.savedPresetPacks.first().forEach { repository.deleteSavedPresetPack(it.id, alsoDeleteImportedItems = false) }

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

        // Seed 1 existing library source to verify silent preset sync NEVER modifies Stream library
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
            org.mewx.nc.data.preset.PresetPackCodec.decode(rawUpdV1).getOrThrow(),
            rawUpdV1,
            sourceUrl = urlUpdated,
            etag = "\"a-v1\""
        ).getOrThrow()
        val p304 = repository.savePresetPackOnly(
            org.mewx.nc.data.preset.PresetPackCodec.decode(rawNotMod).getOrThrow(),
            rawNotMod,
            sourceUrl = urlNotMod,
            etag = "\"b-v1\""
        ).getOrThrow()
        val pFail = repository.savePresetPackOnly(
            org.mewx.nc.data.preset.PresetPackCodec.decode(rawFail).getOrThrow(),
            rawFail,
            sourceUrl = urlFailing,
            etag = "\"c-v1\""
        ).getOrThrow()
        val pLocal = repository.savePresetPackOnly(
            org.mewx.nc.data.preset.PresetPackCodec.decode(rawFail.replace("Sync Pack C", "Local Only")).getOrThrow(),
            rawFail.replace("Sync Pack C", "Local Only"),
            sourceUrl = null
        ).getOrThrow()

        val seenEtags = mutableMapOf<String, String?>()
        fakeFetcher.textDocumentResponder = { url, etag ->
            seenEtags[url] = etag
            when (url) {
                urlUpdated -> TextDocumentResult.Content(rawUpdV2, "\"a-v2\"")
                urlNotMod -> TextDocumentResult.NotModified("\"b-v1\"")
                urlFailing -> throw java.io.IOException("Simulated offline error")
                else -> throw AssertionError("Unexpected URL fetched: $url")
            }
        }

        val done = CompletableDeferred<PresetBatchSyncSummary>()
        coordinator.syncUrlPresetPacksBatch(
            packs = listOf(pUpd, p304, pFail, pLocal),
            markUnreviewed = true
        ) { done.complete(it) }

        val summary = withTimeout(5_000) { done.await() }
        assertEquals(3, summary.checked) // pLocal excluded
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
        assertEquals(rawFail, failAfter.rawJson) // Preserved intact on network failure!
        assertFalse(failAfter.hasUnreviewedUpdate)

        // Existing Stream library source MUST remain 100% untouched!
        val srcA1 = repository.getBinarySource("sync-a-1")!!
        assertEquals("Pinned User Name A1", srcA1.name)
        assertEquals("v1.0", srcA1.pinnedTag)
        assertNull(repository.getBinarySource("sync-a-2"))

        // Clean up test records
        listOf(pUpd, p304, pFail, pLocal).forEach { repository.deleteSavedPresetPack(it.id, alsoDeleteImportedItems = false) }
        repository.deleteBinarySource("sync-a-1")
    }
}
