package org.mewx.nc.engine.testing

import kotlinx.coroutines.CompletableDeferred
import org.mewx.nc.engine.DefaultRemoteSourceFetcher
import org.mewx.nc.engine.DownloadedBlob
import org.mewx.nc.engine.GithubAssetInfo
import org.mewx.nc.engine.GithubReleaseResult
import org.mewx.nc.engine.GithubReleaseSummary
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.RemoteSourceFetcher
import org.mewx.nc.engine.RemoteStreamHandle
import org.mewx.nc.engine.TextDocumentResult
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Reusable, thread-safe fake [RemoteSourceFetcher] shared across `:core:netcat`, `:core:data`,
 * and `:app` tests.
 *
 * By default, [autoFilterMatchingAssets] re-applies [DefaultRemoteSourceFetcher.matchesAssetPattern]
 * to `allAssets` so tests exercise the exact glob-filtering contract of the real fetcher instead of
 * hiding pattern mismatches behind pre-populated `matchingAssets`.
 */
class FakeRemoteSourceFetcher(
    var autoFilterMatchingAssets: Boolean = true
) : RemoteSourceFetcher {

    val releasesByRepo = ConcurrentHashMap<String, List<GithubReleaseSummary>>()
    var defaultReleases: List<GithubReleaseSummary> = emptyList()

    val latestByRepo = ConcurrentHashMap<String, GithubReleaseResult>()
    var defaultLatest: GithubReleaseResult? = null

    val listErrorsByRepo = ConcurrentHashMap<String, Throwable>()
    var defaultListError: Throwable? = null
    val latestErrorsByRepo = ConcurrentHashMap<String, Throwable>()
    var defaultLatestError: Throwable? = null

    val blobsByUrl = ConcurrentHashMap<String, ByteArray>()
    val failDownloadByUrl = ConcurrentHashMap<String, Throwable>()

    /** Optional gate awaited before writing bytes — enables deterministic mid-download cancel tests. */
    @Volatile
    var downloadGate: CompletableDeferred<Unit>? = null

    /** Optional gate signalled when [downloadNonExecutableBlob] starts executing. */
    @Volatile
    var downloadStarted: CompletableDeferred<Unit>? = null

    @Volatile
    var textDocumentResponder: ((url: String, etag: String?) -> TextDocumentResult)? = null

    private val _listCallCount = AtomicInteger(0)
    private val _latestCallCount = AtomicInteger(0)
    private val _downloadCallCount = AtomicInteger(0)
    private val _textFetchCallCount = AtomicInteger(0)

    val listCallCount: Int get() = _listCallCount.get()
    val latestCallCount: Int get() = _latestCallCount.get()
    val downloadCallCount: Int get() = _downloadCallCount.get()
    val textFetchCallCount: Int get() = _textFetchCallCount.get()

    fun registerRelease(
        repo: String,
        releases: List<GithubReleaseSummary>
    ) {
        releasesByRepo[repo.lowercase()] = releases
    }

    fun registerBlob(url: String, bytes: ByteArray) {
        blobsByUrl[url] = bytes
    }

    override suspend fun fetchLatestGithubRelease(
        ownerRepo: String,
        assetPattern: String,
        etag: String?
    ): GithubReleaseResult {
        _latestCallCount.incrementAndGet()
        val key = ownerRepo.lowercase()
        (latestErrorsByRepo[key] ?: defaultLatestError)?.let { throw it }
        val explicit = latestByRepo[key] ?: defaultLatest
        if (explicit != null) {
            return if (autoFilterMatchingAssets && explicit is GithubReleaseResult.Release) {
                explicit.copy(
                    matchingAssets = explicit.allAssets.filter {
                        DefaultRemoteSourceFetcher.matchesAssetPattern(it.name, assetPattern)
                    }
                )
            } else {
                explicit
            }
        }
        val first = (releasesByRepo[key] ?: defaultReleases).firstOrNull()
            ?: return GithubReleaseResult.NotModified(etag)
        val filtered = if (autoFilterMatchingAssets) {
            first.allAssets.filter { DefaultRemoteSourceFetcher.matchesAssetPattern(it.name, assetPattern) }
        } else {
            first.matchingAssets
        }
        return GithubReleaseResult.Release(
            repo = first.repo,
            tagName = first.tagName,
            releaseName = first.releaseName,
            htmlUrl = first.htmlUrl,
            publishedAt = first.publishedAt,
            etag = "etag-${first.tagName}",
            matchingAssets = filtered,
            allAssets = first.allAssets,
            canonicalRepo = first.canonicalRepo,
            releaseNotes = first.releaseNotes
        )
    }

    override suspend fun listGithubReleases(
        ownerRepo: String,
        assetPattern: String,
        perPage: Int
    ): List<GithubReleaseSummary> {
        _listCallCount.incrementAndGet()
        val key = ownerRepo.lowercase()
        (listErrorsByRepo[key] ?: defaultListError)?.let { throw it }
        val raw = (releasesByRepo[key] ?: defaultReleases).take(perPage.coerceAtLeast(1))
        if (!autoFilterMatchingAssets) return raw
        return raw.map { summary ->
            summary.copy(
                matchingAssets = summary.allAssets.filter {
                    DefaultRemoteSourceFetcher.matchesAssetPattern(it.name, assetPattern)
                }
            )
        }
    }

    override suspend fun downloadNonExecutableBlob(
        url: String,
        destinationFile: File,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
    ): DownloadedBlob {
        _downloadCallCount.incrementAndGet()
        downloadStarted?.complete(Unit)
        downloadGate?.await()
        failDownloadByUrl[url]?.let { throw it }
        val bytes = blobsByUrl[url] ?: throw IOException("FakeRemoteSourceFetcher: no blob registered for $url")
        destinationFile.parentFile?.mkdirs()
        destinationFile.writeBytes(bytes)
        destinationFile.setExecutable(false, false)
        onProgress(bytes.size.toLong(), bytes.size.toLong())
        return DownloadedBlob(
            file = destinationFile,
            bytesDownloaded = bytes.size.toLong(),
            sha256Hex = HexCodec.sha256Hex(bytes),
            sourceUrl = url
        )
    }

    override suspend fun openRemoteStream(url: String): RemoteStreamHandle {
        failDownloadByUrl[url]?.let { throw it }
        val bytes = blobsByUrl[url] ?: throw IOException("FakeRemoteSourceFetcher: no stream registered for $url")
        return RemoteStreamHandle(
            inputStream = ByteArrayInputStream(bytes),
            contentLength = bytes.size.toLong(),
            disconnect = {}
        )
    }

    override suspend fun fetchTextDocumentConditional(
        url: String,
        etag: String?,
        maxBytes: Long
    ): TextDocumentResult {
        _textFetchCallCount.incrementAndGet()
        val responder = textDocumentResponder
            ?: throw UnsupportedOperationException("FakeRemoteSourceFetcher: no textDocumentResponder configured")
        return responder(url, etag)
    }
}
