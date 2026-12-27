package org.mewx.nc.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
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
    @SerialName("updated_at") val updatedAt: String = ""
)

@Serializable
internal data class GithubReleaseApiDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("published_at") val publishedAt: String = "",
    val assets: List<GithubAssetInfo> = emptyList()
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
 * Pluggable interface for fetching user-specified remote binary data streams (GitHub Releases or
 * direct HTTPS URLs). All fetched files are treated strictly as opaque non-executable byte blobs
 * destined exclusively for remote LAN targets — never executed on Android.
 */
interface RemoteSourceFetcher {
    suspend fun fetchLatestGithubRelease(
        ownerRepo: String,
        assetPattern: String = "*",
        etag: String? = null
    ): GithubReleaseResult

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
        val normalized = normalizeOwnerRepo(ownerRepo)
        val endpoint = "${githubApiBaseUrl.trimEnd('/')}/repos/$normalized/releases/latest"
        val conn = openConnection(endpoint)
        try {
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            if (!etag.isNullOrBlank()) {
                conn.setRequestProperty("If-None-Match", etag)
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                return@withContext GithubReleaseResult.NotModified(conn.getHeaderField("ETag") ?: etag)
            }
            if (code !in 200..299) {
                val errBody = runCatching { conn.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty()
                throw IOException("GitHub API HTTP $code for $normalized: ${errBody.take(200)}")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val dto = json.decodeFromString(GithubReleaseApiDto.serializer(), body)
            val matched = dto.assets.filter { matchesAssetPattern(it.name, assetPattern) }
            GithubReleaseResult.Release(
                repo = normalized,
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
        var currentUrl = url
        var redirects = 0
        while (redirects <= 5) {
            val conn = openConnection(currentUrl)
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IOException("Redirect without Location header from $currentUrl")
                currentUrl = URI(currentUrl).resolve(loc).toString()
                validateDownloadUrl(currentUrl)
                redirects++
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IOException("HTTP $code downloading $currentUrl")
            }
            return@withContext RemoteStreamHandle(
                inputStream = conn.inputStream,
                contentLength = conn.contentLengthLong,
                disconnect = { conn.disconnect() }
            )
        }
        throw IOException("Too many redirects for $url")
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

        fun normalizeOwnerRepo(input: String): String {
            var trimmed = input.trim().removeSuffix("/")
            trimmed = trimmed
                .removePrefix("https://github.com/")
                .removePrefix("http://github.com/")
                .removePrefix("github.com/")
            val parts = trimmed.split("/").filter { it.isNotBlank() }
            require(parts.size >= 2) { "Expected GitHub repository in 'owner/repo' format, got: $input" }
            val candidate = "${parts[0]}/${parts[1].removeSuffix(".git")}"
            require(OWNER_REPO_REGEX.matches(candidate)) { "Invalid GitHub repository name: $candidate" }
            return candidate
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
