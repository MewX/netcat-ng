package org.mewx.nc.engine.testing

import org.mewx.nc.engine.DefaultRemoteSourceFetcher
import org.mewx.nc.engine.GithubAssetInfo
import org.mewx.nc.engine.GithubReleaseSummary
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.TcpSendConfig

/**
 * Concise default-argument builders for `:core:netcat` models so tests only specify fields
 * relevant to the invariant under test.
 */
object EngineTestBuilders {

    fun elfBytes(label: String): ByteArray =
        byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte()) + label.toByteArray(Charsets.UTF_8)

    fun asset(
        name: String = "payload.elf",
        bytes: ByteArray? = null,
        downloadUrl: String = "https://dl.example.test/$name",
        size: Long = bytes?.size?.toLong() ?: 4096L,
        updatedAt: String = "2026-12-27T00:00:00Z",
        includeDigest: Boolean = bytes != null,
        digest: String? = if (includeDigest && bytes != null) "sha256:${HexCodec.sha256Hex(bytes)}" else null
    ): GithubAssetInfo = GithubAssetInfo(
        name = name,
        downloadUrl = downloadUrl,
        size = size,
        updatedAt = updatedAt,
        digest = digest
    )

    fun releaseSummary(
        tag: String = "v1.0",
        assets: List<GithubAssetInfo>,
        repo: String = "demo/tool",
        canonicalRepo: String = repo,
        prerelease: Boolean = false,
        assetPattern: String = "*",
        releaseNotes: String = ""
    ): GithubReleaseSummary = GithubReleaseSummary(
        repo = repo,
        tagName = tag,
        releaseName = tag,
        htmlUrl = if (canonicalRepo.startsWith("http")) {
            "$canonicalRepo/releases/tag/$tag"
        } else {
            "https://github.com/$canonicalRepo/releases/tag/$tag"
        },
        publishedAt = "2026-12-27T00:00:00Z",
        prerelease = prerelease,
        matchingAssets = assets.filter { DefaultRemoteSourceFetcher.matchesAssetPattern(it.name, assetPattern) },
        allAssets = assets,
        canonicalRepo = canonicalRepo,
        releaseNotes = releaseNotes
    )

    fun loopbackTcpConfig(
        port: Int,
        host: String = "127.0.0.1",
        halfCloseOnEof: Boolean = true,
        readReplyTimeoutMs: Int = 0,
        waitForPortTimeoutSec: Int = 0,
        writeStallTimeoutMs: Long = 5_000L
    ): TcpSendConfig = TcpSendConfig(
        host = host,
        port = port,
        halfCloseOnEof = halfCloseOnEof,
        readReplyTimeoutMs = readReplyTimeoutMs,
        waitForPortTimeoutSec = waitForPortTimeoutSec,
        bindToWifiLan = false,
        writeStallTimeoutMs = writeStallTimeoutMs
    )
}
