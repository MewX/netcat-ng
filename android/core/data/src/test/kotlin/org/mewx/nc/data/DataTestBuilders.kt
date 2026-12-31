package org.mewx.nc.data

import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.FlowEntity
import org.mewx.nc.data.db.FlowStepEntity
import org.mewx.nc.data.db.FlowWithSteps
import org.mewx.nc.data.db.SavedPresetPackEntity
import org.mewx.nc.data.db.UpstreamSyncStatus

/**
 * Concise default-argument builders for `:core:data` Room entities so tests only declare the
 * fields relevant to the scenario under test.
 */
object DataTestBuilders {

    fun endpoint(
        id: String = "ep-1",
        name: String = "Lab Target",
        host: String = "127.0.0.1",
        port: Int = 9021,
        bindToWifiLan: Boolean = false,
        halfCloseOnEof: Boolean = true,
        readReplyTimeoutMs: Int = 0,
        waitForPortTimeoutSec: Int = 0
    ): EndpointEntity = EndpointEntity(
        id = id,
        name = name,
        host = host,
        port = port,
        bindToWifiLan = bindToWifiLan,
        halfCloseOnEof = halfCloseOnEof,
        readReplyTimeoutMs = readReplyTimeoutMs,
        waitForPortTimeoutSec = waitForPortTimeoutSec
    )

    fun githubSource(
        id: String = "src-gh-1",
        name: String = "Demo Tool",
        repo: String = "demo/tool",
        assetPattern: String = "*.elf",
        tag: String = "ELF",
        pinnedTag: String? = null,
        resolvedFileName: String = "",
        resolvedDownloadUrl: String = "",
        cachedBlobPath: String? = null,
        sizeBytes: Long = -1L,
        sha256Hex: String? = null,
        upstreamStatus: UpstreamSyncStatus = UpstreamSyncStatus.NORMAL,
        latestAvailableTag: String? = null,
        latestAvailableFileName: String? = null,
        latestAvailableDownloadUrl: String? = null
    ): BinarySourceEntity = BinarySourceEntity(
        id = id,
        name = name,
        kind = BinarySourceKind.GITHUB_RELEASE.name,
        tag = tag,
        uriOrUrl = repo,
        assetPattern = assetPattern,
        resolvedFileName = resolvedFileName,
        resolvedDownloadUrl = resolvedDownloadUrl,
        cachedBlobPath = cachedBlobPath,
        cachedTag = pinnedTag,
        pinnedTag = pinnedTag,
        sizeBytes = sizeBytes,
        sha256Hex = sha256Hex,
        upstreamStatus = upstreamStatus.name,
        latestAvailableTag = latestAvailableTag,
        latestAvailableFileName = latestAvailableFileName,
        latestAvailableDownloadUrl = latestAvailableDownloadUrl
    )

    fun httpsSource(
        id: String = "src-https-1",
        name: String = "Direct ELF",
        url: String = "https://dl.example.test/direct.elf",
        resolvedFileName: String = "direct.elf",
        cachedBlobPath: String? = null,
        sizeBytes: Long = -1L,
        sha256Hex: String? = null
    ): BinarySourceEntity = BinarySourceEntity(
        id = id,
        name = name,
        kind = BinarySourceKind.HTTPS_URL.name,
        tag = "URL",
        uriOrUrl = url,
        resolvedFileName = resolvedFileName,
        resolvedDownloadUrl = url,
        cachedBlobPath = cachedBlobPath,
        sizeBytes = sizeBytes,
        sha256Hex = sha256Hex
    )

    fun localSafSource(
        id: String = "src-local-1",
        name: String = "Local Payload",
        uri: String = "content://test/payload.elf",
        resolvedFileName: String = "payload.elf",
        sizeBytes: Long = -1L,
        sha256Hex: String? = null
    ): BinarySourceEntity = BinarySourceEntity(
        id = id,
        name = name,
        kind = BinarySourceKind.LOCAL_SAF.name,
        tag = "Local",
        uriOrUrl = uri,
        resolvedFileName = resolvedFileName,
        sizeBytes = sizeBytes,
        sha256Hex = sha256Hex
    )

    fun flowWithSteps(
        id: String = "flow-1",
        name: String = "Test Flow",
        steps: List<FlowStepEntity>
    ): FlowWithSteps = FlowWithSteps(
        flow = FlowEntity(id = id, name = name),
        steps = steps
    )

    fun savedPresetPack(
        id: String = "pack-1",
        name: String = "Demo Pack",
        rawJson: String,
        sourceUrl: String? = null,
        autoUpdate: Boolean = true,
        cachedEtag: String? = null
    ): SavedPresetPackEntity = SavedPresetPackEntity(
        id = id,
        name = name,
        description = "",
        sourceUrl = sourceUrl,
        rawJson = rawJson,
        cachedEtag = cachedEtag,
        autoUpdate = autoUpdate
    )
}
