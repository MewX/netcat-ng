package org.mewx.nc.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

@Serializable
data class GithubAssetInfo(
    val name: String,
    @SerialName("browser_download_url") val downloadUrl: String,
    val size: Long = -1L,
    @SerialName("content_type") val contentType: String = "application/octet-stream",
    @SerialName("updated_at") val updatedAt: String = "",
    val digest: String? = null
) {
    /**
     * Extracts normalized 64-char lowercase SHA-256 hex when the host returns `"sha256:<hex>"`
     * (supported natively by GitHub Releases API). Returns null when absent or unsupported.
     */
    val sha256Hex: String?
        get() {
            val raw = digest?.trim() ?: return null
            if (!raw.startsWith("sha256:", ignoreCase = true)) return null
            val hex = raw.substringAfter(':').trim().lowercase()
            return if (hex.length == 64 && hex.all { it in '0'..'9' || it in 'a'..'f' }) hex else null
        }
}

@Serializable
internal data class GithubReleaseApiDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String? = null,
    val url: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("published_at") val publishedAt: String = "",
    val prerelease: Boolean = false,
    val draft: Boolean = false,
    val assets: List<GithubAssetInfo> = emptyList()
)

data class ParsedRepoSpec(
    val host: String,
    val owner: String,
    val repo: String,
    val isGithub: Boolean
) {
    /**
     * Canonical identifier stored in database & presets:
     * - GitHub repos remain compact `"owner/repo"` for full backwards compatibility.
     * - Forgejo / Gitea repos keep `"https://{host}/{owner}/{repo}"`.
     */
    val canonicalId: String
        get() = if (isGithub) "$owner/$repo" else "https://$host/$owner/$repo"
}

data class GithubReleaseSummary(
    val repo: String,
    val tagName: String,
    val releaseName: String,
    val htmlUrl: String,
    val publishedAt: String,
    val prerelease: Boolean,
    val matchingAssets: List<GithubAssetInfo>,
    val allAssets: List<GithubAssetInfo>,
    val canonicalRepo: String = repo,
    val releaseNotes: String = ""
)

sealed interface GithubReleaseResult {
    data class Release(
        val repo: String,
        val tagName: String,
        val releaseName: String,
        val htmlUrl: String,
        val publishedAt: String,
        val etag: String?,
        val matchingAssets: List<GithubAssetInfo>,
        val allAssets: List<GithubAssetInfo>,
        val canonicalRepo: String = repo,
        val releaseNotes: String = ""
    ) : GithubReleaseResult

    data class NotModified(val etag: String?) : GithubReleaseResult
}

sealed interface TextDocumentResult {
    data class Content(val text: String, val etag: String?) : TextDocumentResult
    data class NotModified(val etag: String?) : TextDocumentResult
}

enum class RemoteSourceErrorKind {
    NOT_FOUND,
    DMCA_OR_LEGAL_BLOCK,
    RATE_LIMITED,
    ACCESS_DENIED,
    OTHER
}

class RemoteSourceHttpException(
    val httpCode: Int,
    val retryAfterSec: Long? = null,
    message: String,
    val errorKind: RemoteSourceErrorKind = DefaultRemoteSourceFetcher.classifyHttpError(httpCode, message, false)
) : IOException(message) {
    val isNotFound: Boolean get() = errorKind == RemoteSourceErrorKind.NOT_FOUND
    val isDmcaOrLegalBlock: Boolean get() = errorKind == RemoteSourceErrorKind.DMCA_OR_LEGAL_BLOCK
    val isRateLimited: Boolean get() = errorKind == RemoteSourceErrorKind.RATE_LIMITED
}

data class DownloadedBlob(
    val file: File,
    val bytesDownloaded: Long,
    val sha256Hex: String,
    val sourceUrl: String
)

class RemoteStreamHandle(
    val inputStream: InputStream,
    val contentLength: Long,
    private val disconnect: () -> Unit
) : Closeable {
    override fun close() {
        runCatching { inputStream.close() }
        runCatching { disconnect() }
    }
}

/**
 * Pluggable interface for fetching user-specified remote binary data streams (GitHub, Forgejo/Gitea
 * Releases, or direct HTTPS URLs). All fetched files are treated strictly as opaque non-executable
 * byte blobs destined exclusively for remote LAN targets — never executed on Android.
 */
interface RemoteSourceFetcher {
    suspend fun fetchLatestGithubRelease(
        ownerRepo: String,
        assetPattern: String = "*",
        etag: String? = null
    ): GithubReleaseResult

    suspend fun listGithubReleases(
        ownerRepo: String,
        assetPattern: String = "*",
        perPage: Int = 15
    ): List<GithubReleaseSummary> = when (val latest = fetchLatestGithubRelease(ownerRepo, assetPattern, null)) {
        is GithubReleaseResult.Release -> listOf(
            GithubReleaseSummary(
                repo = latest.repo,
                tagName = latest.tagName,
                releaseName = latest.releaseName,
                htmlUrl = latest.htmlUrl,
                publishedAt = latest.publishedAt,
                prerelease = false,
                matchingAssets = latest.matchingAssets,
                allAssets = latest.allAssets,
                canonicalRepo = latest.canonicalRepo,
                releaseNotes = latest.releaseNotes
            )
        )
        is GithubReleaseResult.NotModified -> emptyList()
    }

    suspend fun downloadNonExecutableBlob(
        url: String,
        destinationFile: File,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): DownloadedBlob

    suspend fun openRemoteStream(url: String): RemoteStreamHandle

    /**
     * Downloads a bounded UTF-8 text document (e.g. a `.ncng.json` Preset Pack) over HTTPS.
     */
    suspend fun fetchTextDocument(url: String, maxBytes: Long = 2L * 1024L * 1024L): String {
        throw UnsupportedOperationException("fetchTextDocument not implemented")
    }

    /**
     * Conditionally downloads a bounded UTF-8 text document using HTTP `If-None-Match` when [etag]
     * is supplied, returning [TextDocumentResult.NotModified] on HTTP 304 without downloading body bytes.
     */
    suspend fun fetchTextDocumentConditional(
        url: String,
        etag: String? = null,
        maxBytes: Long = 2L * 1024L * 1024L
    ): TextDocumentResult = TextDocumentResult.Content(fetchTextDocument(url, maxBytes), etag = null)
}

open class DefaultRemoteSourceFetcher(
    private val githubApiBaseUrl: String = "https://api.github.com",
    private val userAgent: String = "Netcat-NG/1.0 (https://github.com/MewX/netcat-ng)",
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 20_000,
    private val forgejoApiScheme: String = "https"
) : RemoteSourceFetcher {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override suspend fun fetchLatestGithubRelease(
        ownerRepo: String,
        assetPattern: String,
        etag: String?
    ): GithubReleaseResult = withContext(Dispatchers.IO) {
        val spec = parseRepoSpec(ownerRepo)
        if (!spec.isGithub) {
            // Forgejo/Gitea hosts expose /api/v1/repos/{owner}/{repo}/releases (not always /latest)
            val list = listGithubReleases(spec.canonicalId, assetPattern, perPage = 10)
            val chosen = list.firstOrNull { it.matchingAssets.isNotEmpty() }
                ?: list.firstOrNull()
                ?: throw IOException("No public releases found for ${spec.canonicalId}")
            return@withContext GithubReleaseResult.Release(
                repo = spec.canonicalId,
                tagName = chosen.tagName,
                releaseName = chosen.releaseName,
                htmlUrl = chosen.htmlUrl,
                publishedAt = chosen.publishedAt,
                etag = null,
                matchingAssets = chosen.matchingAssets,
                allAssets = chosen.allAssets,
                canonicalRepo = chosen.canonicalRepo,
                releaseNotes = chosen.releaseNotes
            )
        }

        val endpoint = "${githubApiBaseUrl.trimEnd('/')}/repos/${spec.owner}/${spec.repo}/releases/latest"
        val conn = openConnectionWithRedirects(endpoint) { c ->
            c.setRequestProperty("Accept", "application/vnd.github+json")
            if (!etag.isNullOrBlank()) {
                c.setRequestProperty("If-None-Match", etag)
            }
        }
        try {
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                return@withContext GithubReleaseResult.NotModified(conn.getHeaderField("ETag") ?: etag)
            }
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                // Some repositories only publish pre-releases (so /releases/latest returns 404).
                // Fall back to /releases?per_page=10 before reporting missing releases.
                conn.disconnect()
                val fallbackList = listGithubReleases(spec.canonicalId, assetPattern, perPage = 10)
                val first = fallbackList.firstOrNull { it.matchingAssets.isNotEmpty() }
                    ?: fallbackList.firstOrNull()
                    ?: throw RemoteSourceHttpException(404, message = "No public releases found for ${spec.canonicalId}")
                return@withContext GithubReleaseResult.Release(
                    repo = spec.canonicalId,
                    tagName = first.tagName,
                    releaseName = first.releaseName,
                    htmlUrl = first.htmlUrl,
                    publishedAt = first.publishedAt,
                    etag = null,
                    matchingAssets = first.matchingAssets,
                    allAssets = first.allAssets,
                    canonicalRepo = first.canonicalRepo,
                    releaseNotes = first.releaseNotes
                )
            }
            if (code !in 200..299) {
                throw buildHttpError(conn, code, spec.canonicalId)
            }
            val body = readBoundedUtf8(conn.inputStream, MAX_API_JSON_BYTES)
            val dto = json.decodeFromString(GithubReleaseApiDto.serializer(), body)
            val matched = dto.assets.filter { matchesAssetPattern(it.name, assetPattern) }
            val canonical = extractCanonicalRepo(dto.htmlUrl, dto.url, dto.assets.firstOrNull()?.downloadUrl)
                ?: spec.canonicalId
            GithubReleaseResult.Release(
                repo = spec.canonicalId,
                tagName = dto.tagName,
                releaseName = dto.name.ifBlank { dto.tagName },
                htmlUrl = dto.htmlUrl,
                publishedAt = dto.publishedAt,
                etag = conn.getHeaderField("ETag"),
                matchingAssets = matched,
                allAssets = dto.assets,
                canonicalRepo = canonical,
                releaseNotes = dto.body.orEmpty().trim()
            )
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun listGithubReleases(
        ownerRepo: String,
        assetPattern: String,
        perPage: Int
    ): List<GithubReleaseSummary> = withContext(Dispatchers.IO) {
        val spec = parseRepoSpec(ownerRepo)
        val clamped = perPage.coerceIn(1, 30)
        val endpoint = if (spec.isGithub) {
            "${githubApiBaseUrl.trimEnd('/')}/repos/${spec.owner}/${spec.repo}/releases?per_page=$clamped"
        } else {
            "${forgejoApiScheme.lowercase()}://${spec.host}/api/v1/repos/${spec.owner}/${spec.repo}/releases?limit=$clamped"
        }
        val conn = openConnectionWithRedirects(endpoint) { c ->
            c.setRequestProperty("Accept", "application/vnd.github+json, application/json")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw buildHttpError(conn, code, spec.canonicalId)
            }
            val body = readBoundedUtf8(conn.inputStream, MAX_API_JSON_BYTES)
            val dtos = json.decodeFromString(ListSerializer(GithubReleaseApiDto.serializer()), body)
            dtos.filterNot { it.draft }.map { dto ->
                val matched = dto.assets.filter { matchesAssetPattern(it.name, assetPattern) }
                val canonical = extractCanonicalRepo(dto.htmlUrl, dto.url, dto.assets.firstOrNull()?.downloadUrl)
                    ?: spec.canonicalId
                GithubReleaseSummary(
                    repo = spec.canonicalId,
                    tagName = dto.tagName,
                    releaseName = dto.name.ifBlank { dto.tagName },
                    htmlUrl = dto.htmlUrl,
                    publishedAt = dto.publishedAt,
                    prerelease = dto.prerelease,
                    matchingAssets = matched,
                    allAssets = dto.assets,
                    canonicalRepo = canonical,
                    releaseNotes = dto.body.orEmpty().trim()
                )
            }
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun downloadNonExecutableBlob(
        url: String,
        destinationFile: File,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
    ): DownloadedBlob = withContext(Dispatchers.IO) {
        validateDownloadUrl(url)
        destinationFile.parentFile?.mkdirs()
        val tempFile = File(destinationFile.parentFile, "${destinationFile.name}.part")
        val digest = MessageDigest.getInstance("SHA-256")
        var totalRead = 0L

        val handle = openRemoteStream(url)
        try {
            var expectedContentLength = -1L
            handle.use { streamHandle ->
                expectedContentLength = streamHandle.contentLength
                val buf = ByteArray(64 * 1024)
                FileOutputStream(tempFile).use { fos ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = streamHandle.inputStream.read(buf)
                        if (n == -1) break
                        if (n == 0) continue
                        fos.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        totalRead += n
                        onProgress(totalRead, expectedContentLength)
                    }
                    fos.fd.sync()
                }
            }
            if (totalRead <= 0L) {
                throw IOException("Downloaded file is empty (0 bytes) from $url")
            }
            if (expectedContentLength > 0L && totalRead != expectedContentLength) {
                throw IOException(
                    "Incomplete download from $url: expected $expectedContentLength bytes (Content-Length) but received $totalRead bytes"
                )
            }
            // Enforce strictly non-executable permissions on cached data blobs
            tempFile.setExecutable(false, false)
            // Trap: Never delete destinationFile before the replacement succeeds — on ENOSPC or
            // interruption, pre-deleting destroys the existing verified cached binary.
            val moved = runCatching {
                Files.move(tempFile.toPath(), destinationFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }.isSuccess
            if (!moved) {
                tempFile.copyTo(destinationFile, overwrite = true)
                tempFile.delete()
            }
            destinationFile.setExecutable(false, false)
            DownloadedBlob(
                file = destinationFile,
                bytesDownloaded = totalRead,
                sha256Hex = HexCodec.encode(digest.digest(), spaced = false),
                sourceUrl = url
            )
        } catch (ce: CancellationException) {
            tempFile.delete()
            throw ce
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    override suspend fun openRemoteStream(url: String): RemoteStreamHandle = withContext(Dispatchers.IO) {
        validateDownloadUrl(url)
        val conn = openConnectionWithRedirects(url) { c ->
            // Request raw identity encoding so Content-Length matches the exact byte stream read
            c.setRequestProperty("Accept-Encoding", "identity")
        }
        val code = conn.responseCode
        if (code !in 200..299) {
            val err = buildHttpError(conn, code, url)
            conn.disconnect()
            throw err
        }
        RemoteStreamHandle(
            inputStream = conn.inputStream,
            contentLength = conn.contentLengthLong,
            disconnect = { conn.disconnect() }
        )
    }

    override suspend fun fetchTextDocument(url: String, maxBytes: Long): String {
        return when (val res = fetchTextDocumentConditional(url, etag = null, maxBytes = maxBytes)) {
            is TextDocumentResult.Content -> res.text
            is TextDocumentResult.NotModified -> throw IOException("Unexpected 304 Not Modified without ETag for $url")
        }
    }

    override suspend fun fetchTextDocumentConditional(
        url: String,
        etag: String?,
        maxBytes: Long
    ): TextDocumentResult = withContext(Dispatchers.IO) {
        validateHttpsOrLoopbackUrl(url)
        require(maxBytes > 0L) { "maxBytes must be positive" }
        val conn = openConnectionWithRedirects(url, requireHttps = true) { c ->
            c.setRequestProperty("Accept", "application/json, text/plain, */*")
            c.setRequestProperty("Accept-Encoding", "identity")
            if (!etag.isNullOrBlank()) {
                c.setRequestProperty("If-None-Match", etag)
            }
        }
        try {
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                return@withContext TextDocumentResult.NotModified(conn.getHeaderField("ETag") ?: etag)
            }
            if (code !in 200..299) {
                throw buildHttpError(conn, code, url)
            }
            val expectedContentLength = conn.contentLengthLong
            if (expectedContentLength > maxBytes) {
                throw IOException("Document exceeds maximum allowed size ($expectedContentLength > $maxBytes bytes) from $url")
            }
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var totalRead = 0L
            conn.inputStream.use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf)
                    if (n == -1) break
                    if (n == 0) continue
                    totalRead += n
                    if (totalRead > maxBytes) {
                        throw IOException("Document exceeds maximum allowed size ($maxBytes bytes) from $url")
                    }
                    out.write(buf, 0, n)
                }
            }
            if (totalRead <= 0L) {
                throw IOException("Downloaded document is empty (0 bytes) from $url")
            }
            if (expectedContentLength > 0L && totalRead != expectedContentLength) {
                throw IOException(
                    "Incomplete document from $url: expected $expectedContentLength bytes (Content-Length) but received $totalRead bytes"
                )
            }
            TextDocumentResult.Content(
                text = out.toByteArray().toString(Charsets.UTF_8),
                etag = conn.getHeaderField("ETag")
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun openConnectionWithRedirects(
        url: String,
        requireHttps: Boolean = false,
        configure: (HttpURLConnection) -> Unit = {}
    ): HttpURLConnection {
        var currentUrl = url
        var redirects = 0
        while (redirects <= 5) {
            val conn = openConnection(currentUrl)
            configure(conn)
            val code = conn.responseCode
            if (code in 300..399 && code != HttpURLConnection.HTTP_NOT_MODIFIED) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IOException("Redirect without Location header from $currentUrl")
                currentUrl = URI(currentUrl).resolve(loc).toString()
                if (requireHttps) validateHttpsOrLoopbackUrl(currentUrl) else validateDownloadUrl(currentUrl)
                redirects++
                continue
            }
            return conn
        }
        throw IOException("Too many redirects for $url")
    }

    private fun buildHttpError(conn: HttpURLConnection, code: Int, target: String): RemoteSourceHttpException {
        val retryAfter = conn.getHeaderField("Retry-After")?.toLongOrNull()
        val rateRemaining = conn.getHeaderField("X-RateLimit-Remaining")?.toLongOrNull()
        val rateReset = conn.getHeaderField("X-RateLimit-Reset")?.toLongOrNull()
        val waitSec = retryAfter ?: if (rateRemaining == 0L && rateReset != null) {
            (rateReset - System.currentTimeMillis() / 1000L).coerceAtLeast(1L)
        } else null
        val errBody = runCatching {
            conn.errorStream?.let { readBoundedUtf8(it, MAX_ERROR_BODY_BYTES) }
        }.getOrNull().orEmpty()
        val kind = classifyHttpError(code, errBody, rateRemaining == 0L)
        val detail = when (kind) {
            RemoteSourceErrorKind.NOT_FOUND -> "Repository or release not found (HTTP 404: $target)"
            RemoteSourceErrorKind.DMCA_OR_LEGAL_BLOCK ->
                "Repository access blocked or taken down upstream (HTTP $code: $target)"
            RemoteSourceErrorKind.RATE_LIMITED -> {
                val waitMsg = waitSec?.let { " Try again in ~${(it / 60L).coerceAtLeast(1L)} min." } ?: ""
                "API rate limit exceeded (HTTP $code).$waitMsg"
            }
            RemoteSourceErrorKind.ACCESS_DENIED -> "Access denied (HTTP 403) for $target"
            RemoteSourceErrorKind.OTHER ->
                "HTTP $code for $target${if (errBody.isNotBlank()) ": ${errBody.take(160)}" else ""}"
        }
        return RemoteSourceHttpException(code, waitSec, detail, kind)
    }

    private fun openConnection(url: String): HttpURLConnection {
        val conn = URI(url).toURL().openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = false
        conn.connectTimeout = connectTimeoutMs
        conn.readTimeout = readTimeoutMs
        conn.requestMethod = "GET"
        conn.setRequestProperty("User-Agent", userAgent)
        return conn
    }

    private fun readBoundedUtf8(input: InputStream, maxBytes: Long): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        input.use { stream ->
            while (true) {
                val n = stream.read(buf)
                if (n == -1) break
                if (n == 0) continue
                total += n
                if (total > maxBytes) {
                    throw IOException("Response body exceeded $maxBytes byte safety limit")
                }
                out.write(buf, 0, n)
            }
        }
        return out.toByteArray().toString(Charsets.UTF_8)
    }

    companion object {
        private const val MAX_API_JSON_BYTES = 4L * 1024L * 1024L
        private const val MAX_ERROR_BODY_BYTES = 8L * 1024L
        private val OWNER_REPO_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
        private val SEGMENT_REGEX = Regex("^[A-Za-z0-9_.-]+$")
        private val VERSION_IN_NAME_REGEX = Regex("(?<=^|[^A-Za-z0-9])v?\\d+(?:[._-]\\d+)+(?:-[A-Za-z0-9]+)?")

        fun parseRepoSpec(input: String): ParsedRepoSpec {
            val trimmed = input.trim().removeSuffix("/")
            require(trimmed.isNotBlank()) { "Repository must not be blank" }

            if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
                val uri = URI(trimmed)
                val scheme = uri.scheme?.lowercase()
                require(scheme == "https" || scheme == "http") { "Unsupported URL scheme '$scheme'" }
                val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("Repository URL host must not be blank")
                val hostWithPort = if (uri.port > 0) "$host:${uri.port}" else host
                val segments = uri.path.split("/").filter { it.isNotBlank() }
                require(segments.size >= 2) { "Expected URL with owner/repo path, got: $input" }
                val owner = segments[0]
                val repo = segments[1].removeSuffix(".git")
                require(owner != "." && owner != ".." && repo != "." && repo != "..") {
                    "Invalid path traversal segment in repository: $input"
                }
                require(SEGMENT_REGEX.matches(owner) && SEGMENT_REGEX.matches(repo)) {
                    "Invalid repository name: $owner/$repo"
                }
                val isGh = host == "github.com" || host == "www.github.com"
                return ParsedRepoSpec(
                    host = if (isGh) "github.com" else hostWithPort,
                    owner = owner,
                    repo = repo,
                    isGithub = isGh
                )
            }

            val stripped = when {
                trimmed.startsWith("www.github.com/", ignoreCase = true) -> trimmed.substring("www.github.com/".length)
                trimmed.startsWith("github.com/", ignoreCase = true) -> trimmed.substring("github.com/".length)
                else -> trimmed
            }
            val parts = stripped.split("/").filter { it.isNotBlank() }
            require(parts.size >= 2) { "Expected GitHub repository in 'owner/repo' format, got: $input" }
            val owner = parts[0]
            val repo = parts[1].removeSuffix(".git")
            require(owner != "." && owner != ".." && repo != "." && repo != "..") {
                "Invalid path traversal segment in repository: $input"
            }
            val candidate = "$owner/$repo"
            require(OWNER_REPO_REGEX.matches(candidate)) { "Invalid GitHub repository name: $candidate" }
            return ParsedRepoSpec(host = "github.com", owner = owner, repo = repo, isGithub = true)
        }

        fun normalizeOwnerRepo(input: String): String = parseRepoSpec(input).canonicalId

        /** Builds a clean browser-openable project URL (`https://github.com/owner/repo`, etc.) from a repo spec. */
        fun buildProjectUrl(repoSpec: String): String? = runCatching {
            val parsed = parseRepoSpec(repoSpec)
            "https://${parsed.host}/${parsed.owner}/${parsed.repo}"
        }.getOrNull()

        fun classifyHttpError(
            code: Int,
            errorBody: String?,
            rateLimitRemainingZero: Boolean
        ): RemoteSourceErrorKind {
            val lower = errorBody.orEmpty().lowercase()
            return when {
                code == 451 -> RemoteSourceErrorKind.DMCA_OR_LEGAL_BLOCK
                code == 404 -> RemoteSourceErrorKind.NOT_FOUND
                code == 429 || (code == 403 && (rateLimitRemainingZero || lower.contains("rate limit"))) ->
                    RemoteSourceErrorKind.RATE_LIMITED
                code == 403 && (
                    lower.contains("repository access blocked") ||
                        lower.contains("dmca") ||
                        lower.contains("unavailable for legal") ||
                        lower.contains("tos violation") ||
                        lower.contains("access to this repository has been disabled")
                    ) -> RemoteSourceErrorKind.DMCA_OR_LEGAL_BLOCK
                code == 403 -> RemoteSourceErrorKind.ACCESS_DENIED
                else -> RemoteSourceErrorKind.OTHER
            }
        }

        /**
         * Extracts the canonical repository identifier from a GitHub or Forgejo/Gitea release
         * `html_url`, API `url`, or asset download URL so silent HTTP 301 ownership transfers or
         * renames (e.g. `alice/tool` -> `bob/tool`) are caught before downloading any binary.
         */
        fun extractCanonicalRepo(
            htmlUrl: String? = null,
            apiUrl: String? = null,
            assetUrl: String? = null
        ): String? {
            for (candidate in listOfNotNull(htmlUrl, assetUrl)) {
                val parsed = extractCanonicalFromHtmlOrAssetUrl(candidate)
                if (parsed != null) return parsed
            }
            if (!apiUrl.isNullOrBlank()) {
                return extractCanonicalFromApiUrl(apiUrl)
            }
            return null
        }

        private fun extractCanonicalFromHtmlOrAssetUrl(rawUrl: String): String? = runCatching {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return null
            val uri = URI(trimmed)
            val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
            // Skip CDN / object-storage hosts that do not encode owner/repo
            if (host.endsWith("githubusercontent.com") || host == "api.github.com") return null
            val segments = uri.path.split("/").filter { it.isNotBlank() }
            if (segments.size < 3 || !segments[2].equals("releases", ignoreCase = true)) return null
            val owner = segments[0]
            val repo = segments[1].removeSuffix(".git")
            if (owner == "." || owner == ".." || repo == "." || repo == "..") return null
            if (!SEGMENT_REGEX.matches(owner) || !SEGMENT_REGEX.matches(repo)) return null
            val isGh = host == "github.com" || host == "www.github.com"
            val hostWithPort = if (uri.port > 0) "$host:${uri.port}" else host
            if (isGh) "$owner/$repo" else "https://$hostWithPort/$owner/$repo"
        }.getOrNull()

        private fun extractCanonicalFromApiUrl(rawUrl: String): String? = runCatching {
            val uri = URI(rawUrl.trim())
            val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
            val segments = uri.path.split("/").filter { it.isNotBlank() }
            // GitHub: /repos/{owner}/{repo}/releases/...
            if (host == "api.github.com" && segments.size >= 3 && segments[0] == "repos") {
                val owner = segments[1]
                val repo = segments[2]
                if (owner != "." && owner != ".." && repo != "." && repo != ".." &&
                    SEGMENT_REGEX.matches(owner) && SEGMENT_REGEX.matches(repo)
                ) return "$owner/$repo"
            }
            // Forgejo/Gitea: /api/v1/repos/{owner}/{repo}/releases/...
            if (segments.size >= 5 && segments[0] == "api" && segments[1] == "v1" && segments[2] == "repos") {
                val owner = segments[3]
                val repo = segments[4]
                if (owner != "." && owner != ".." && repo != "." && repo != ".." &&
                    SEGMENT_REGEX.matches(owner) && SEGMENT_REGEX.matches(repo)
                ) {
                    val hostWithPort = if (uri.port > 0) "$host:${uri.port}" else host
                    return "https://$hostWithPort/$owner/$repo"
                }
            }
            null
        }.getOrNull()

        fun isSameRepo(expectedRepo: String, actualRepo: String): Boolean {
            val a = runCatching { parseRepoSpec(expectedRepo) }.getOrNull() ?: return expectedRepo.equals(actualRepo, true)
            val b = runCatching { parseRepoSpec(actualRepo) }.getOrNull() ?: return expectedRepo.equals(actualRepo, true)
            return a.host.equals(b.host, ignoreCase = true) &&
                a.owner.equals(b.owner, ignoreCase = true) &&
                a.repo.equals(b.repo, ignoreCase = true)
        }

        fun isOwnerChanged(expectedRepo: String, actualRepo: String): Boolean {
            val a = runCatching { parseRepoSpec(expectedRepo) }.getOrNull() ?: return !expectedRepo.equals(actualRepo, true)
            val b = runCatching { parseRepoSpec(actualRepo) }.getOrNull() ?: return !expectedRepo.equals(actualRepo, true)
            return !a.host.equals(b.host, ignoreCase = true) || !a.owner.equals(b.owner, ignoreCase = true)
        }

        /**
         * Turns a picked asset filename into a stable update-matching glob pattern:
         * - `"firmware-14.0.10.elf"` -> `"firmware-*.elf"`
         * - `"blackmagic-native-riscv-v2_0_0.elf"` -> `"blackmagic-native-riscv-*.elf"`
         * - `"debugprobe.elf"` -> `"debugprobe.elf"` (exact match preserved)
         */
        fun suggestAssetPattern(fileName: String): String {
            val trimmed = fileName.trim()
            if (trimmed.isEmpty()) return "*"
            val replaced = VERSION_IN_NAME_REGEX.replace(trimmed, "*")
            return replaced.replace(Regex("\\*{2,}"), "*")
        }

        /**
         * Known streamable binary / firmware / payload file extensions shown by default in the
         * release asset picker (in display priority order). All other release artifacts such as
         * checksums (`.sha256`), archives (`.zip`, `.7z`, `.tar.xz`), and docs stay collapsed.
         */
        val KNOWN_PAYLOAD_EXTENSIONS: List<String> = listOf(
            ".elf", ".bin", ".hex", ".uf2", ".lua", ".js", ".jar"
        )

        fun isElfAsset(fileName: String): Boolean =
            fileName.trim().endsWith(".elf", ignoreCase = true)

        fun isRunnablePayloadAsset(fileName: String): Boolean {
            val lower = fileName.trim().lowercase()
            return KNOWN_PAYLOAD_EXTENSIONS.any { lower.endsWith(it) }
        }

        fun knownPayloadExtensionPriority(fileName: String): Int {
            val lower = fileName.trim().lowercase()
            val idx = KNOWN_PAYLOAD_EXTENSIONS.indexOfFirst { lower.endsWith(it) }
            return if (idx >= 0) idx else KNOWN_PAYLOAD_EXTENSIONS.size
        }

        fun matchesAssetPattern(fileName: String, pattern: String): Boolean {
            val trimmed = pattern.trim()
            if (trimmed.isEmpty() || trimmed == "*") return true
            val regexStr = buildString {
                append("^")
                for (ch in trimmed) {
                    when (ch) {
                        '*' -> append(".*")
                        '?' -> append(".")
                        '.', '(', ')', '+', '|', '^', '$', '@', '%', '[', ']', '{', '}', '\\' -> {
                            append('\\')
                            append(ch)
                        }
                        else -> append(ch)
                    }
                }
                append("$")
            }
            return Regex(regexStr, RegexOption.IGNORE_CASE).matches(fileName)
        }

        fun validateDownloadUrl(url: String) {
            val uri = URI(url.trim())
            val scheme = uri.scheme?.lowercase()
            require(scheme == "https" || scheme == "http") {
                "Unsupported URL scheme '$scheme': only https/http allowed"
            }
            require(!uri.host.isNullOrBlank()) { "URL host must not be blank" }
        }

        fun validateHttpsOrLoopbackUrl(url: String) {
            val uri = URI(url.trim())
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("URL host must not be blank")
            val isLoopback = host == "127.0.0.1" || host == "localhost" || host == "::1" || host == "[::1]"
            require(scheme == "https" || (scheme == "http" && isLoopback)) {
                "Only https:// URLs are allowed for remote preset packs (got '$scheme://$host')"
            }
        }
    }
}
