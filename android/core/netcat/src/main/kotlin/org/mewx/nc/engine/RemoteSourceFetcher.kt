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
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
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
    val allAssets: List<GithubAssetInfo>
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
        val allAssets: List<GithubAssetInfo>
    ) : GithubReleaseResult

    data class NotModified(val etag: String?) : GithubReleaseResult
}

class RemoteSourceHttpException(
    val httpCode: Int,
    val retryAfterSec: Long? = null,
    message: String
) : IOException(message)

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
                allAssets = latest.allAssets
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
}

class DefaultRemoteSourceFetcher(
    private val githubApiBaseUrl: String = "https://api.github.com",
    private val userAgent: String = "Netcat-NG/0.1 (https://github.com/MewX/netcat-ng)",
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 20_000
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
                allAssets = chosen.allAssets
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
                    allAssets = first.allAssets
                )
            }
            if (code !in 200..299) {
                throw buildHttpError(conn, code, spec.canonicalId)
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val dto = json.decodeFromString(GithubReleaseApiDto.serializer(), body)
            val matched = dto.assets.filter { matchesAssetPattern(it.name, assetPattern) }
            GithubReleaseResult.Release(
                repo = spec.canonicalId,
                tagName = dto.tagName,
                releaseName = dto.name.ifBlank { dto.tagName },
                htmlUrl = dto.htmlUrl,
                publishedAt = dto.publishedAt,
                etag = conn.getHeaderField("ETag"),
                matchingAssets = matched,
                allAssets = dto.assets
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
            "https://${spec.host}/api/v1/repos/${spec.owner}/${spec.repo}/releases?limit=$clamped"
        }
        val conn = openConnectionWithRedirects(endpoint) { c ->
            c.setRequestProperty("Accept", "application/vnd.github+json, application/json")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw buildHttpError(conn, code, spec.canonicalId)
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val dtos = json.decodeFromString(ListSerializer(GithubReleaseApiDto.serializer()), body)
            dtos.filterNot { it.draft }.map { dto ->
                val matched = dto.assets.filter { matchesAssetPattern(it.name, assetPattern) }
                GithubReleaseSummary(
                    repo = spec.canonicalId,
                    tagName = dto.tagName,
                    releaseName = dto.name.ifBlank { dto.tagName },
                    htmlUrl = dto.htmlUrl,
                    publishedAt = dto.publishedAt,
                    prerelease = dto.prerelease,
                    matchingAssets = matched,
                    allAssets = dto.assets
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
            handle.use { streamHandle ->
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
                        onProgress(totalRead, streamHandle.contentLength)
                    }
                    fos.fd.sync()
                }
            }
            if (totalRead <= 0L) {
                throw IOException("Downloaded file is empty (0 bytes) from $url")
            }
            // Enforce strictly non-executable permissions on cached data blobs
            tempFile.setExecutable(false, false)
            if (destinationFile.exists()) destinationFile.delete()
            if (!tempFile.renameTo(destinationFile)) {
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
        val conn = openConnectionWithRedirects(url)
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

    private fun openConnectionWithRedirects(
        url: String,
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
                validateDownloadUrl(currentUrl)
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
        val detail = when {
            code == 404 -> "Repository or release not found ($target)"
            code == 429 || (code == 403 && rateRemaining == 0L) -> {
                val waitMsg = waitSec?.let { " Try again in ~${(it / 60L).coerceAtLeast(1L)} min." } ?: ""
                "API rate limit exceeded (HTTP $code).$waitMsg"
            }
            code == 403 -> "Access denied (HTTP 403) for $target"
            else -> {
                val errBody = runCatching { conn.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty()
                "HTTP $code for $target${if (errBody.isNotBlank()) ": ${errBody.take(160)}" else ""}"
            }
        }
        return RemoteSourceHttpException(code, waitSec, detail)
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

    companion object {
        private val OWNER_REPO_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
        private val SEGMENT_REGEX = Regex("^[A-Za-z0-9_.-]+$")
        private val VERSION_IN_NAME_REGEX = Regex("(?<=[^A-Za-z0-9])v?\\d+(?:[._-]\\d+)+(?:-[A-Za-z0-9]+)?")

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

            val stripped = trimmed.removePrefix("github.com/").removePrefix("www.github.com/")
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

        /**
         * Turns a picked asset filename into a stable update-matching glob pattern:
         * - `"ps5upload-14.0.10.elf"` -> `"ps5upload-*.elf"`
         * - `"blackmagic-native-riscv-v2_0_0.elf"` -> `"blackmagic-native-riscv-*.elf"`
         * - `"debugprobe.elf"` -> `"debugprobe.elf"` (exact match preserved)
         */
        fun suggestAssetPattern(fileName: String): String {
            val trimmed = fileName.trim()
            if (trimmed.isEmpty()) return "*"
            val replaced = VERSION_IN_NAME_REGEX.replace(trimmed, "*")
            return replaced.replace(Regex("\\*{2,}"), "*")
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
    }
}
