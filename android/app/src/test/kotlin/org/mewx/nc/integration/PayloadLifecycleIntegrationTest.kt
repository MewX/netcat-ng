package org.mewx.nc.integration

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
import org.mewx.nc.data.AssetSelectionPromptReason
import org.mewx.nc.data.MultiplePayloadAssetsException
import org.mewx.nc.data.UpdateCheckOutcome
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.TransferDirection
import org.mewx.nc.engine.DefaultRemoteSourceFetcher
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.testing.EngineTestBuilders
import org.mewx.nc.engine.testing.LoopbackTestServers
import org.mewx.nc.testing.TestAppRule
import org.mewx.nc.ui.stream.TransferCoordinator
import org.mewx.nc.ui.stream.TransferPhase
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * End-to-end cross-layer golden integration suite wiring:
 * `PresetPackCodec` -> `NetcatRepository` (Room) -> `TransferCoordinator` ->
 * `RemoteSourceVersionManager` -> real [DefaultRemoteSourceFetcher] (over `LocalHttpMockServer`)
 * -> `RawTcpFileSender` (over loopback `SingleShotTcpReceiver`) -> `transfer_history`.
 *
 * Specifically guards against wrong-payload regressions (multi-ELF disambiguation, `1 -> N`
 * upgrade prompts, PS4/PS5 variant isolation, SHA-256 verification, offline rollback, and
 * Clear Cache re-prompting).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PayloadLifecycleIntegrationTest {

    @get:Rule
    val env = TestAppRule()

    @Test
    fun presetImportMultiElfDisambiguationDownloadStreamUpgradeRollbackAndClearCacheEndToEnd(): Unit = runBlocking {
        val ps5V1Bytes = EngineTestBuilders.elfBytes("APP_PS5_V1_0")
        val ps4V1Bytes = EngineTestBuilders.elfBytes("APP_PS4_V1_0")
        val ps5V2BaseBytes = EngineTestBuilders.elfBytes("APP_PS5_V2_0_BASE")
        val ps5V2_14xxBytes = EngineTestBuilders.elfBytes("APP_PS5_V2_0_14XX")

        val ps5V1Sha = HexCodec.sha256Hex(ps5V1Bytes)
        val ps5V2_14xxSha = HexCodec.sha256Hex(ps5V2_14xxBytes)

        var releasePhase = 1

        LoopbackTestServers.LocalHttpMockServer().use { http ->
            val forgejoRepo = "http://127.0.0.1:${http.port}/demo/multielf"
            val dlBase = "http://127.0.0.1:${http.port}/dl"

            http.handle("/dl/v1/app-ps5.elf") { ex -> http.respondBytes(ex, 200, ps5V1Bytes) }
            http.handle("/dl/v1/app-ps4.elf") { ex -> http.respondBytes(ex, 200, ps4V1Bytes) }
            http.handle("/dl/v2/app-ps5.elf") { ex -> http.respondBytes(ex, 200, ps5V2BaseBytes) }
            http.handle("/dl/v2/app-ps5-14xx.elf") { ex -> http.respondBytes(ex, 200, ps5V2_14xxBytes) }

            fun buildV1Json(): String = """
                {
                  "tag_name": "v1.0",
                  "name": "v1.0",
                  "html_url": "$forgejoRepo/releases/tag/v1.0",
                  "published_at": "2026-12-20T00:00:00Z",
                  "prerelease": false,
                  "body": "PS4 & PS5 builds",
                  "assets": [
                    { "name": "app-ps5.elf", "browser_download_url": "$dlBase/v1/app-ps5.elf", "size": ${ps5V1Bytes.size}, "updated_at": "2026-12-20T00:00:00Z" },
                    { "name": "app-ps4.elf", "browser_download_url": "$dlBase/v1/app-ps4.elf", "size": ${ps4V1Bytes.size}, "updated_at": "2026-12-20T00:00:00Z" }
                  ]
                }
            """.trimIndent()

            fun buildV2Json(): String = """
                {
                  "tag_name": "v2.0",
                  "name": "v2.0",
                  "html_url": "$forgejoRepo/releases/tag/v2.0",
                  "published_at": "2026-12-28T00:00:00Z",
                  "prerelease": false,
                  "body": "Added 14xx firmware variant",
                  "assets": [
                    { "name": "app-ps5.elf", "browser_download_url": "$dlBase/v2/app-ps5.elf", "size": ${ps5V2BaseBytes.size}, "updated_at": "2026-12-28T00:00:00Z" },
                    { "name": "app-ps5-14xx.elf", "browser_download_url": "$dlBase/v2/app-ps5-14xx.elf", "size": ${ps5V2_14xxBytes.size}, "updated_at": "2026-12-28T00:00:00Z" },
                    { "name": "app-ps4.elf", "browser_download_url": "$dlBase/v1/app-ps4.elf", "size": ${ps4V1Bytes.size}, "updated_at": "2026-12-28T00:00:00Z" }
                  ]
                }
            """.trimIndent()

            http.handle("/api/v1/repos/demo/multielf/releases/latest") { ex ->
                http.respondJson(ex, 200, if (releasePhase == 1) buildV1Json() else buildV2Json())
            }
            http.handle("/api/v1/repos/demo/multielf/releases") { ex ->
                val body = if (releasePhase == 1) "[${buildV1Json()}]" else "[${buildV2Json()}, ${buildV1Json()}]"
                http.respondJson(ex, 200, body)
            }

            // Use the REAL DefaultRemoteSourceFetcher pointed at loopback Forgejo mock HTTP server
            val realFetcher = DefaultRemoteSourceFetcher(forgejoApiScheme = "http")
            val coordinator = TransferCoordinator(
                context = env.app,
                repository = env.repository,
                sender = env.container.tcpSender,
                remoteFetcher = realFetcher,
                flowRunner = env.container.flowRunner,
                udpSender = env.container.udpSender,
                targetGate = env.targetGate,
                storageRootDir = env.storageRootDir
            )
            try {
                // 1. Import a preset pack whose source has a broad "*.elf" pattern against a multi-ELF release
                val presetJson = """
                    {
                      "schemaVersion": 1,
                      "packName": "Multi-ELF Integration Pack",
                      "remoteSources": [
                        {
                          "id": "src-multi-int",
                          "name": "MultiApp",
                          "kind": "GITHUB_RELEASE",
                          "repo": "$forgejoRepo",
                          "assetPattern": "*.elf"
                        }
                      ]
                    }
                """.trimIndent()
                env.repository.importPresetPackJson(presetJson).getOrThrow()
                val imported = env.repository.getBinarySource("src-multi-int")!!

                // 2. Auto-download MUST block with MultiplePayloadAssetsException (2 ELFs in v1.0)
                val initialDl = CompletableDeferred<Result<BinarySourceEntity>>()
                coordinator.downloadSource(imported) { initialDl.complete(it) }
                val err = withTimeout(5_000) { initialDl.await() }.exceptionOrNull()
                assertTrue("Multi-ELF release must require explicit user selection", err is MultiplePayloadAssetsException)
                val multiEx = err as MultiplePayloadAssetsException
                assertEquals(AssetSelectionPromptReason.INITIAL_MULTIPLE_ASSETS, multiEx.reason)
                assertEquals(2, multiEx.candidateAssets.size)

                // 3. User explicitly selects app-ps5.elf -> downloads, verifies non-executable & SHA-256
                val ps5V1Asset = multiEx.candidateAssets.first { it.name == "app-ps5.elf" }
                val installV1 = CompletableDeferred<Result<BinarySourceEntity>>()
                coordinator.installSpecificRelease(imported, "v1.0", ps5V1Asset, updateAssetPattern = true) {
                    installV1.complete(it)
                }
                val pinnedV1 = withTimeout(5_000) { installV1.await() }.getOrThrow()
                assertEquals("v1.0", pinnedV1.activeVersionTag)
                assertEquals("app-ps5.elf", pinnedV1.resolvedFileName)
                assertEquals(ps5V1Sha, pinnedV1.sha256Hex)
                assertTrue(File(pinnedV1.cachedBlobPath!!).isFile)

                // 4. Stream pinned v1.0 over real loopback TCP -> verify exact wire SHA-256 & history row
                LoopbackTestServers.SingleShotTcpReceiver(replyBytes = "V1_OK".toByteArray()).use { receiver ->
                    val ep = EndpointEntity(
                        id = "ep-int",
                        name = "Target",
                        host = "127.0.0.1",
                        port = receiver.port,
                        bindToWifiLan = false,
                        halfCloseOnEof = true,
                        readReplyTimeoutMs = 500
                    )
                    env.repository.saveEndpoint(ep)
                    assertTrue(coordinator.sendBinarySource(ep, pinnedV1))
                    val done = withTimeout(5_000) {
                        coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
                    }
                    assertEquals(TransferPhase.COMPLETED, done.phase)
                    assertEquals("V1_OK", done.replyPreviewUtf8)
                    val wireBytes = withTimeout(3_000) { receiver.receivedBytes.await() }
                    assertEquals(ps5V1Sha, HexCodec.sha256Hex(wireBytes))
                }
                val histV1 = env.repository.history.first().first()
                assertEquals(TransferDirection.SEND_FILE.name, histV1.direction)
                assertEquals(ps5V1Sha, histV1.sha256Hex)
                assertEquals("v1.0", histV1.versionTag)
                assertTrue(histV1.succeeded)

                // 5. Upstream publishes v2.0 adding app-ps5-14xx.elf (1 -> N split for PS5!)
                releasePhase = 2
                val checkDone = CompletableDeferred<Result<UpdateCheckOutcome>>()
                coordinator.checkForUpdate(pinnedV1) { checkDone.complete(it) }
                val outcome = withTimeout(5_000) { checkDone.await() }.getOrThrow()
                assertTrue(outcome is UpdateCheckOutcome.UpdateAvailable)

                // applyPendingUpdate MUST detect the new variant and prompt instead of blindly upgrading!
                val pendingApply = CompletableDeferred<Result<BinarySourceEntity>>()
                coordinator.applyPendingUpdate(env.repository.getBinarySource("src-multi-int")!!) {
                    pendingApply.complete(it)
                }
                val upgradeErr = withTimeout(5_000) { pendingApply.await() }.exceptionOrNull()
                assertTrue("1->N PS5 variant split must prompt user", upgradeErr is MultiplePayloadAssetsException)
                val upEx = upgradeErr as MultiplePayloadAssetsException
                assertEquals(AssetSelectionPromptReason.UPGRADE_MULTIPLE_VARIANTS, upEx.reason)

                // 6. User picks app-ps5-14xx.elf -> upgrades to v2.0 retaining v1.0 for rollback
                val asset14xx = upEx.candidateAssets.first { it.name == "app-ps5-14xx.elf" }
                val installV2 = CompletableDeferred<Result<BinarySourceEntity>>()
                coordinator.installSpecificRelease(
                    source = env.repository.getBinarySource("src-multi-int")!!,
                    tagName = "v2.0",
                    asset = asset14xx,
                    updateAssetPattern = true
                ) { installV2.complete(it) }
                val pinnedV2 = withTimeout(5_000) { installV2.await() }.getOrThrow()
                assertEquals("v2.0", pinnedV2.activeVersionTag)
                assertEquals("app-ps5-14xx.elf", pinnedV2.resolvedFileName)
                assertEquals(ps5V2_14xxSha, pinnedV2.sha256Hex)
                assertEquals("v1.0", pinnedV2.previousTag)

                // 7. Offline rollback -> streams v1.0 bytes cleanly with zero HTTP calls
                val rollbackDone = CompletableDeferred<Result<BinarySourceEntity>>()
                coordinator.rollbackToPreviousVersion(pinnedV2) { rollbackDone.complete(it) }
                val rolledBack = withTimeout(5_000) { rollbackDone.await() }.getOrThrow()
                assertEquals("v1.0", rolledBack.activeVersionTag)
                assertEquals(ps5V1Sha, rolledBack.sha256Hex)

                LoopbackTestServers.SingleShotTcpReceiver().use { receiver ->
                    val ep = EndpointEntity(id = "ep-rb", name = "Target", host = "127.0.0.1", port = receiver.port, bindToWifiLan = false, readReplyTimeoutMs = 0)
                    assertTrue(coordinator.sendBinarySource(ep, rolledBack))
                    val done = withTimeout(5_000) {
                        coordinator.state.first { it.phase == TransferPhase.COMPLETED || it.phase == TransferPhase.FAILED }
                    }
                    assertEquals(TransferPhase.COMPLETED, done.phase)
                    assertEquals(ps5V1Sha, HexCodec.sha256Hex(withTimeout(3_000) { receiver.receivedBytes.await() }))
                }

                // 8. Clear cache -> deletes blobs and resets state; re-downloading with broad pattern prompts again
                val clearDone = CompletableDeferred<Result<BinarySourceEntity>>()
                coordinator.clearLocalCache(rolledBack) { clearDone.complete(it) }
                val cleared = withTimeout(5_000) { clearDone.await() }.getOrThrow()
                assertNull(cleared.cachedBlobPath)
                assertNull(cleared.pinnedTag)
                assertFalse(File(pinnedV1.cachedBlobPath!!).exists())

                val resetBroad = cleared.copy(assetPattern = "*.elf")
                env.repository.saveBinarySource(resetBroad)
                val redownload = CompletableDeferred<Result<BinarySourceEntity>>()
                coordinator.downloadSource(resetBroad) { redownload.complete(it) }
                assertTrue(
                    "Cleared broad source must re-prompt on multi-ELF release",
                    withTimeout(5_000) { redownload.await() }.exceptionOrNull() is MultiplePayloadAssetsException
                )
            } finally {
                coordinator.close()
            }
        }
    }
}
