package org.mewx.nc.engine

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files

class RemoteSourceFetcherTest {

    @Test
    fun normalizesOwnerRepoAndMatchesGlobPatterns() {
        assertEquals("MewX/netcat-ng", DefaultRemoteSourceFetcher.normalizeOwnerRepo("MewX/netcat-ng"))
        assertEquals(
            "MewX/netcat-ng",
            DefaultRemoteSourceFetcher.normalizeOwnerRepo("https://github.com/MewX/netcat-ng.git/")
        )
        assertThrows(IllegalArgumentException::class.java) {
            DefaultRemoteSourceFetcher.normalizeOwnerRepo("invalid-repo")
        }

        assertTrue(DefaultRemoteSourceFetcher.matchesAssetPattern("firmware-v2.ELF", "*.elf"))
        assertTrue(DefaultRemoteSourceFetcher.matchesAssetPattern("stage1.bin", "stage?.bin"))
        assertFalse(DefaultRemoteSourceFetcher.matchesAssetPattern("readme.md", "*.elf"))
    }

    @Test
    fun fetchesGithubReleaseParsesAssetsHonorsEtagAndDownloadsNonExecutableBlob() = runBlocking {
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
                  "tag_name": "v1.2.0",
                  "name": "Sample v1.2.0",
                  "html_url": "$baseUrl/release/v1.2.0",
                  "published_at": "2026-12-27T00:00:00Z",
                  "assets": [
                    {
                      "name": "tool.elf",
                      "browser_download_url": "$baseUrl/redirect-blob",
                      "size": ${blobBytes.size}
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

            val first = fetcher.fetchLatestGithubRelease("demo/sample", assetPattern = "*.elf")
            assertTrue(first is GithubReleaseResult.Release)
            val rel = first as GithubReleaseResult.Release
            assertEquals("v1.2.0", rel.tagName)
            assertEquals(1, rel.matchingAssets.size)
            assertEquals("tool.elf", rel.matchingAssets.first().name)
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

                // Also verify direct stream relay (zero disk write)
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
}
