package org.mewx.nc.engine

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.file.Files

class RemoteSourceFetcherTest {

    @Test
    fun normalizesGithubAndForgejoReposAndSuggestsVersionAgnosticPatterns() {
        assertEquals("MewX/netcat-ng", DefaultRemoteSourceFetcher.normalizeOwnerRepo("MewX/netcat-ng"))
        assertEquals(
            "MewX/netcat-ng",
            DefaultRemoteSourceFetcher.normalizeOwnerRepo("https://github.com/MewX/netcat-ng.git/")
        )
        assertEquals(
            "https://git.example.org/team/firmware",
            DefaultRemoteSourceFetcher.normalizeOwnerRepo("https://git.example.org/team/firmware.git/")
        )
        val parsedForgejo = DefaultRemoteSourceFetcher.parseRepoSpec("https://git.example.org/team/firmware")
        assertFalse(parsedForgejo.isGithub)
        assertEquals("git.example.org", parsedForgejo.host)
        assertEquals("team", parsedForgejo.owner)
        assertEquals("firmware", parsedForgejo.repo)

        assertThrows(IllegalArgumentException::class.java) {
            DefaultRemoteSourceFetcher.normalizeOwnerRepo("invalid-repo")
        }
        assertThrows(IllegalArgumentException::class.java) {
            DefaultRemoteSourceFetcher.normalizeOwnerRepo("https://github.com/a/../b")
        }

        assertTrue(DefaultRemoteSourceFetcher.matchesAssetPattern("firmware-v2.ELF", "*.elf"))
        assertTrue(DefaultRemoteSourceFetcher.matchesAssetPattern("stage1.bin", "stage?.bin"))
        assertFalse(DefaultRemoteSourceFetcher.matchesAssetPattern("readme.md", "*.elf"))

        // Version-agnostic pattern suggestion
        assertEquals("debugprobe.elf", DefaultRemoteSourceFetcher.suggestAssetPattern("debugprobe.elf"))
        assertEquals("tool-*.elf", DefaultRemoteSourceFetcher.suggestAssetPattern("tool-14.0.10.elf"))
        assertEquals("probe-riscv-*.elf", DefaultRemoteSourceFetcher.suggestAssetPattern("probe-riscv-v2_0_0.elf"))
        // Asset digest parsing (GitHub native "sha256:<64-hex>")
        val validSha = "4D267CDC7D8775E1F6AFE2DC9E66C6A2E60C4D4BA07F46B8DF595D5B9C47064B"
        assertEquals(
            validSha.lowercase(),
            GithubAssetInfo("a.elf", "https://x/a.elf", digest = "sha256:$validSha").sha256Hex
        )
        assertEquals(null, GithubAssetInfo("a.elf", "https://x/a.elf", digest = "md5:1234").sha256Hex)
        assertEquals(null, GithubAssetInfo("a.elf", "https://x/a.elf", digest = "sha256:tooshort").sha256Hex)
        assertEquals(null, GithubAssetInfo("a.elf", "https://x/a.elf", digest = null).sha256Hex)

        // HTTP error classification (404 vs 451 DMCA vs 403 legal block vs 403/429 rate limit)
        assertEquals(
            RemoteSourceErrorKind.NOT_FOUND,
            DefaultRemoteSourceFetcher.classifyHttpError(404, """{"message":"Not Found"}""", false)
        )
        assertEquals(
            RemoteSourceErrorKind.DMCA_OR_LEGAL_BLOCK,
            DefaultRemoteSourceFetcher.classifyHttpError(451, """{"message":"Repository access blocked"}""", false)
        )
        assertEquals(
            RemoteSourceErrorKind.DMCA_OR_LEGAL_BLOCK,
            DefaultRemoteSourceFetcher.classifyHttpError(403, """{"message":"Repository access blocked (DMCA)"}""", false)
        )
        assertEquals(
            RemoteSourceErrorKind.RATE_LIMITED,
            DefaultRemoteSourceFetcher.classifyHttpError(403, """{"message":"API rate limit exceeded"}""", false)
        )
        assertEquals(
            RemoteSourceErrorKind.RATE_LIMITED,
            DefaultRemoteSourceFetcher.classifyHttpError(429, null, false)
        )
        assertEquals(
            RemoteSourceErrorKind.ACCESS_DENIED,
            DefaultRemoteSourceFetcher.classifyHttpError(403, """{"message":"Forbidden"}""", false)
        )

        // Canonical repo extraction & ownership transfer detection (GitHub & Forgejo)
        assertEquals(
            "moby/moby",
            DefaultRemoteSourceFetcher.extractCanonicalRepo(
                htmlUrl = "https://github.com/moby/moby/releases/tag/v29.0"
            )
        )
        assertEquals(
            "moby/moby",
            DefaultRemoteSourceFetcher.extractCanonicalRepo(
                apiUrl = "https://api.github.com/repos/moby/moby/releases/477365"
            )
        )
        assertEquals(
            "https://codeberg.org/bob/tool",
            DefaultRemoteSourceFetcher.extractCanonicalRepo(
                htmlUrl = "https://codeberg.org/bob/tool/releases/tag/v1.0"
            )
        )
        assertTrue(DefaultRemoteSourceFetcher.isSameRepo("RaspberryPi/DebugProbe", "raspberrypi/debugprobe"))
        assertFalse(DefaultRemoteSourceFetcher.isSameRepo("alice/tool", "bob/tool"))
        assertTrue(DefaultRemoteSourceFetcher.isOwnerChanged("alice/tool", "bob/tool"))
        assertFalse(DefaultRemoteSourceFetcher.isOwnerChanged("alice/old-name", "alice/new-name"))
    }

    @Test
    fun fetchesGithubReleaseListsMultipleVersionsHandlesRateLimitAndDownloadsBlob() = runBlocking {
        val blobBytes = ByteArray(128 * 1024) { (it % 251).toByte() }
        val expectedSha = HexCodec.sha256Hex(blobBytes)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        val baseUrl = "http://127.0.0.1:$port"

        server.createContext("/repos/demo/sample/releases/latest") { ex ->
            val ifNoneMatch = ex.requestHeaders.getFirst("If-None-Match")
            if (ifNoneMatch == "\"etag-v1\"") {
                ex.responseHeaders.add("ETag", "\"etag-v1\"")
                ex.sendResponseHeaders(304, -1)
                ex.close()
                return@createContext
            }
            val payload = """
                {
                  "tag_name": "v1.9.0",
                  "name": "Sample v1.9.0",
                  "html_url": "$baseUrl/release/v1.9.0",
                  "published_at": "2026-12-27T00:00:00Z",
                  "assets": [
                    {
                      "name": "tool-1.9.0.elf",
                      "browser_download_url": "$baseUrl/redirect-blob",
                      "size": ${blobBytes.size},
                      "digest": "sha256:$expectedSha"
                    },
                    {
                      "name": "notes.txt",
                      "browser_download_url": "$baseUrl/notes",
                      "size": 12
                    }
                  ]
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("ETag", "\"etag-v1\"")
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }

        server.createContext("/repos/demo/sample/releases") { ex ->
            val listPayload = """
                [
                  {
                    "tag_name": "v1.9.0",
                    "name": "Sample v1.9.0",
                    "html_url": "$baseUrl/release/v1.9.0",
                    "published_at": "2026-12-27T00:00:00Z",
                    "prerelease": false,
                    "draft": false,
                    "assets": [
                      { "name": "tool-1.9.0.elf", "browser_download_url": "$baseUrl/redirect-blob", "size": ${blobBytes.size} }
                    ]
                  },
                  {
                    "tag_name": "v1.8.0",
                    "name": "Sample v1.8.0",
                    "html_url": "$baseUrl/release/v1.8.0",
                    "published_at": "2026-11-10T00:00:00Z",
                    "prerelease": false,
                    "draft": false,
                    "assets": [
                      { "name": "tool-1.8.0.elf", "browser_download_url": "$baseUrl/raw-blob", "size": ${blobBytes.size} }
                    ]
                  },
                  {
                    "tag_name": "draft-2.0",
                    "draft": true,
                    "assets": []
                  }
                ]
            """.trimIndent().toByteArray(Charsets.UTF_8)
            ex.sendResponseHeaders(200, listPayload.size.toLong())
            ex.responseBody.use { it.write(listPayload) }
        }

        server.createContext("/repos/demo/ratelimited/releases") { ex ->
            ex.responseHeaders.add("X-RateLimit-Remaining", "0")
            ex.responseHeaders.add("Retry-After", "120")
            val body = """{"message":"API rate limit exceeded"}""".toByteArray()
            ex.sendResponseHeaders(403, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }

        server.createContext("/repos/demo/dmca/releases") { ex ->
            val body = """{"message":"Repository access blocked","block":{"reason":"dmca"}}""".toByteArray()
            ex.sendResponseHeaders(451, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }

        server.createContext("/repos/alice/tool/releases") { ex ->
            ex.responseHeaders.add("Location", "/repositories/7691631/releases")
            ex.sendResponseHeaders(301, -1)
            ex.close()
        }

        server.createContext("/repositories/7691631/releases") { ex ->
            val payload = """
                [
                  {
                    "tag_name": "v2.0.0",
                    "name": "Transferred v2.0.0",
                    "url": "https://api.github.com/repos/bob/tool/releases/999",
                    "html_url": "https://github.com/bob/tool/releases/tag/v2.0.0",
                    "published_at": "2026-12-27T00:00:00Z",
                    "prerelease": false,
                    "draft": false,
                    "assets": [
                      { "name": "tool.elf", "browser_download_url": "https://github.com/bob/tool/releases/download/v2.0.0/tool.elf", "size": 100 }
                    ]
                  }
                ]
            """.trimIndent().toByteArray(Charsets.UTF_8)
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }

        server.createContext("/redirect-blob") { ex ->
            ex.responseHeaders.add("Location", "/raw-blob")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }

        server.createContext("/raw-blob") { ex ->
            ex.sendResponseHeaders(200, blobBytes.size.toLong())
            ex.responseBody.use { it.write(blobBytes) }
        }

        server.start()
        try {
            val fetcher = DefaultRemoteSourceFetcher(githubApiBaseUrl = baseUrl)

            // List multiple releases (draft filtered out)
            val versions = fetcher.listGithubReleases("demo/sample", assetPattern = "*.elf")
            assertEquals(2, versions.size)
            assertEquals("v1.9.0", versions[0].tagName)
            assertEquals("v1.8.0", versions[1].tagName)
            assertEquals("tool-1.8.0.elf", versions[1].matchingAssets.single().name)

            // Rate limit surfaces structured RemoteSourceHttpException with retry hint
            var rateLimitedErr: RemoteSourceHttpException? = null
            try {
                fetcher.listGithubReleases("demo/ratelimited")
            } catch (e: RemoteSourceHttpException) {
                rateLimitedErr = e
            }
            assertEquals(403, rateLimitedErr?.httpCode)
            assertEquals(120L, rateLimitedErr?.retryAfterSec)
            assertTrue(rateLimitedErr?.isRateLimited == true)
            assertTrue(rateLimitedErr?.message?.contains("rate limit", ignoreCase = true) == true)

            // DMCA / HTTP 451 surfaces structured DMCA_OR_LEGAL_BLOCK error
            var dmcaErr: RemoteSourceHttpException? = null
            try {
                fetcher.listGithubReleases("demo/dmca")
            } catch (e: RemoteSourceHttpException) {
                dmcaErr = e
            }
            assertEquals(451, dmcaErr?.httpCode)
            assertTrue(dmcaErr?.isDmcaOrLegalBlock == true)

            // Transferred repository (HTTP 301 -> /repositories/<id>/releases) exposes canonicalRepo "bob/tool"
            val transferred = fetcher.listGithubReleases("alice/tool", assetPattern = "*.elf")
            assertEquals(1, transferred.size)
            assertEquals("alice/tool", transferred[0].repo)
            assertEquals("bob/tool", transferred[0].canonicalRepo)

            // Latest release + ETag 304
            val first = fetcher.fetchLatestGithubRelease("demo/sample", assetPattern = "*.elf")
            assertTrue(first is GithubReleaseResult.Release)
            val rel = first as GithubReleaseResult.Release
            assertEquals("v1.9.0", rel.tagName)
            assertEquals(1, rel.matchingAssets.size)
            assertEquals("tool-1.9.0.elf", rel.matchingAssets.first().name)
            assertEquals(expectedSha, rel.matchingAssets.first().sha256Hex)
            assertEquals(2, rel.allAssets.size)

            val second = fetcher.fetchLatestGithubRelease("demo/sample", assetPattern = "*.elf", etag = rel.etag)
            assertTrue(second is GithubReleaseResult.NotModified)

            val tmpDir = Files.createTempDirectory("ncng-blob-test").toFile()
            try {
                val dest = File(tmpDir, "tool.blob")
                val downloaded = fetcher.downloadNonExecutableBlob(rel.matchingAssets.first().downloadUrl, dest)
                assertEquals(blobBytes.size.toLong(), downloaded.bytesDownloaded)
                assertEquals(expectedSha, downloaded.sha256Hex)
                assertArrayEquals(blobBytes, dest.readBytes())

                val relayed = fetcher.openRemoteStream(rel.matchingAssets.first().downloadUrl).use {
                    it.inputStream.readBytes()
                }
                assertArrayEquals(blobBytes, relayed)
            } finally {
                tmpDir.deleteRecursively()
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun downloadNonExecutableBlobRejectsTruncatedStreamAndCleansUpPartFile() = runBlocking {
        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { server ->
            val port = server.localPort
            val partialBody = ByteArray(24) { (it + 1).toByte() }
            val serverThread = Thread {
                runCatching {
                    server.accept().use { sock ->
                        // Drain request headers briefly before responding
                        val reader = sock.getInputStream().bufferedReader(Charsets.US_ASCII)
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val responseHeaders = (
                            "HTTP/1.1 200 OK\r\n" +
                                "Content-Type: application/octet-stream\r\n" +
                                "Content-Length: 100\r\n" +
                                "Connection: close\r\n\r\n"
                            ).toByteArray(Charsets.US_ASCII)
                        sock.getOutputStream().write(responseHeaders)
                        sock.getOutputStream().write(partialBody)
                        sock.getOutputStream().flush()
                    }
                }
            }.apply { start() }

            val tmpDir = Files.createTempDirectory("ncng-trunc-test").toFile()
            try {
                val dest = File(tmpDir, "truncated.elf")
                val part = File(tmpDir, "truncated.elf.part")
                val fetcher = DefaultRemoteSourceFetcher()
                var caught: IOException? = null
                try {
                    fetcher.downloadNonExecutableBlob("http://127.0.0.1:$port/truncated.elf", dest)
                } catch (e: IOException) {
                    caught = e
                }
                assertTrue("Expected IOException on truncated download", caught != null)
                assertFalse("Destination file must not exist after truncated download", dest.exists())
                assertFalse("Temporary .part file must be deleted after failure", part.exists())
            } finally {
                serverThread.join(2000)
                tmpDir.deleteRecursively()
            }
        }

        // Also explicitly verify silent early-EOF (read() returns -1 without throwing) against Content-Length
        val silentEofFetcher = object : DefaultRemoteSourceFetcher() {
            override suspend fun openRemoteStream(url: String): RemoteStreamHandle =
                RemoteStreamHandle(ByteArrayInputStream(ByteArray(24) { 0x5A }), contentLength = 100L) {}
        }
        val tmpDir2 = Files.createTempDirectory("ncng-silent-eof-test").toFile()
        try {
            val dest = File(tmpDir2, "silent-eof.elf")
            val part = File(tmpDir2, "silent-eof.elf.part")
            var caught: IOException? = null
            try {
                silentEofFetcher.downloadNonExecutableBlob("https://example.com/silent-eof.elf", dest)
            } catch (e: IOException) {
                caught = e
            }
            assertTrue("Expected IOException on silent early-EOF", caught != null)
            assertTrue(
                "Expected Content-Length mismatch details, got: ${caught?.message}",
                caught?.message?.contains("100") == true && caught.message?.contains("24") == true
            )
            assertFalse("Destination file must not exist after silent EOF", dest.exists())
            assertFalse("Temporary .part file must be deleted after silent EOF", part.exists())
        } finally {
            tmpDir2.deleteRecursively()
        }
    }

    @Test
    fun fetchTextDocumentReadsValidJsonAndRejectsOversizedOrHttpErrors() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val sampleJson = """{"schemaVersion":1,"packName":"Demo"}"""
        val sampleBytes = sampleJson.toByteArray(Charsets.UTF_8)
        val hugeBytes = "x".repeat(256).toByteArray(Charsets.UTF_8)

        server.createContext("/preset.ncng.json") { ex ->
            ex.sendResponseHeaders(200, sampleBytes.size.toLong())
            ex.responseBody.use { it.write(sampleBytes) }
        }
        server.createContext("/huge.json") { ex ->
            ex.sendResponseHeaders(200, hugeBytes.size.toLong())
            ex.responseBody.use { it.write(hugeBytes) }
        }
        server.createContext("/missing.json") { ex ->
            val err = "Not Found".toByteArray(Charsets.UTF_8)
            ex.sendResponseHeaders(404, err.size.toLong())
            ex.responseBody.use { it.write(err) }
        }

        server.start()
        try {
            val fetcher = DefaultRemoteSourceFetcher()
            assertEquals(sampleJson, fetcher.fetchTextDocument("$baseUrl/preset.ncng.json"))

            var sizeErr: IOException? = null
            try {
                fetcher.fetchTextDocument("$baseUrl/huge.json", maxBytes = 64L)
            } catch (e: IOException) {
                sizeErr = e
            }
            assertTrue("Expected IOException for oversized document", sizeErr != null)

            var httpErr: RemoteSourceHttpException? = null
            try {
                fetcher.fetchTextDocument("$baseUrl/missing.json")
            } catch (e: RemoteSourceHttpException) {
                httpErr = e
            }
            assertEquals(404, httpErr?.httpCode)
            assertTrue(httpErr?.isNotFound == true)

            var schemeErr: IllegalArgumentException? = null
            try {
                fetcher.fetchTextDocument("http://example.com/preset.ncng.json")
            } catch (e: IllegalArgumentException) {
                schemeErr = e
            }
            assertTrue("Plain http:// remote URL must be rejected", schemeErr != null)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun parsesReleaseNotesBodyAndClassifiesRunnableAssets() = runBlocking {
        assertTrue(DefaultRemoteSourceFetcher.isElfAsset("kstuff.elf"))
        assertTrue(DefaultRemoteSourceFetcher.isElfAsset("KSTUFF.ELF"))
        assertFalse(DefaultRemoteSourceFetcher.isElfAsset("kstuff.elf.sha256"))
        assertTrue(DefaultRemoteSourceFetcher.isRunnablePayloadAsset("etaHEN-2.5B.bin"))
        assertTrue(DefaultRemoteSourceFetcher.isRunnablePayloadAsset("debugprobe.uf2"))
        assertTrue(DefaultRemoteSourceFetcher.isRunnablePayloadAsset("firmware.hex"))
        assertFalse(DefaultRemoteSourceFetcher.isRunnablePayloadAsset("archive.zip"))
        assertFalse(DefaultRemoteSourceFetcher.isRunnablePayloadAsset("SHA256SUMS.txt"))

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val listJson = """
            [
              {
                "tag_name": "v1.06",
                "name": "v1.06",
                "body": "## Pick your build\n| FW | File |\n|---|---|\n| 13.60 | `kstuff.elf` |",
                "html_url": "https://github.com/demo/app/releases/tag/v1.06",
                "published_at": "2026-12-27T00:00:00Z",
                "prerelease": false,
                "draft": false,
                "assets": [
                  { "name": "app.elf", "browser_download_url": "$baseUrl/app.elf", "size": 128 }
                ]
              },
              {
                "tag_name": "v1.05",
                "name": "v1.05",
                "body": null,
                "html_url": "https://github.com/demo/app/releases/tag/v1.05",
                "published_at": "2026-12-01T00:00:00Z",
                "prerelease": false,
                "draft": false,
                "assets": []
              }
            ]
        """.trimIndent().toByteArray(Charsets.UTF_8)

        server.createContext("/repos/demo/app/releases") { ex ->
            ex.sendResponseHeaders(200, listJson.size.toLong())
            ex.responseBody.use { it.write(listJson) }
        }
        server.start()
        try {
            val fetcher = DefaultRemoteSourceFetcher(githubApiBaseUrl = baseUrl)
            val list = fetcher.listGithubReleases("demo/app", assetPattern = "*")
            assertEquals(2, list.size)
            assertTrue(list[0].releaseNotes.contains("Pick your build"))
            assertTrue(list[0].releaseNotes.contains("kstuff.elf"))
            assertEquals("", list[1].releaseNotes)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun fetchTextDocumentConditionalSupportsEtagAnd304NotModified() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val baseUrl = "http://127.0.0.1:${server.address.port}"
        var currentEtag = "\"preset-v1\""
        var currentBody = """{"schemaVersion":1,"packName":"Demo v1"}"""
        val receivedIfNoneMatch = mutableListOf<String?>()

        server.createContext("/pack.ncng.json") { ex ->
            val inm = ex.requestHeaders.getFirst("If-None-Match")
            receivedIfNoneMatch += inm
            ex.responseHeaders.add("ETag", currentEtag)
            if (inm == currentEtag) {
                ex.sendResponseHeaders(304, -1L)
                ex.responseBody.close()
            } else {
                val bytes = currentBody.toByteArray(Charsets.UTF_8)
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
        }

        server.start()
        try {
            val fetcher = DefaultRemoteSourceFetcher()

            // 1. Initial fetch returns Content + ETag
            val first = fetcher.fetchTextDocumentConditional("$baseUrl/pack.ncng.json")
            assertTrue(first is TextDocumentResult.Content)
            val firstContent = first as TextDocumentResult.Content
            assertEquals(currentBody, firstContent.text)
            assertEquals("\"preset-v1\"", firstContent.etag)
            assertEquals(null, receivedIfNoneMatch.last())

            // 2. Conditional fetch with matching ETag returns 304 NotModified
            val second = fetcher.fetchTextDocumentConditional("$baseUrl/pack.ncng.json", etag = firstContent.etag)
            assertTrue(second is TextDocumentResult.NotModified)
            assertEquals("\"preset-v1\"", (second as TextDocumentResult.NotModified).etag)
            assertEquals("\"preset-v1\"", receivedIfNoneMatch.last())

            // 3. Server updates ETag + body -> returns fresh Content + new ETag
            currentEtag = "\"preset-v2\""
            currentBody = """{"schemaVersion":1,"packName":"Demo v2"}"""
            val third = fetcher.fetchTextDocumentConditional("$baseUrl/pack.ncng.json", etag = firstContent.etag)
            assertTrue(third is TextDocumentResult.Content)
            val thirdContent = third as TextDocumentResult.Content
            assertEquals(currentBody, thirdContent.text)
            assertEquals("\"preset-v2\"", thirdContent.etag)

            // 4. Default interface implementation delegates cleanly to fetchTextDocument
            val minimalFetcher = object : RemoteSourceFetcher {
                override suspend fun fetchLatestGithubRelease(ownerRepo: String, assetPattern: String, etag: String?) =
                    GithubReleaseResult.NotModified(null)
                override suspend fun downloadNonExecutableBlob(url: String, destinationFile: File, onProgress: (Long, Long) -> Unit) =
                    throw UnsupportedOperationException()
                override suspend fun openRemoteStream(url: String) = throw UnsupportedOperationException()
                override suspend fun fetchTextDocument(url: String, maxBytes: Long) = """{"schemaVersion":1,"packName":"Fallback"}"""
            }
            val fallback = minimalFetcher.fetchTextDocumentConditional("https://example.com/a.ncng.json", etag = "\"old\"")
            assertTrue(fallback is TextDocumentResult.Content)
            assertEquals("""{"schemaVersion":1,"packName":"Fallback"}""", (fallback as TextDocumentResult.Content).text)
            assertEquals(null, fallback.etag)
        } finally {
            server.stop(0)
        }
    }
}
