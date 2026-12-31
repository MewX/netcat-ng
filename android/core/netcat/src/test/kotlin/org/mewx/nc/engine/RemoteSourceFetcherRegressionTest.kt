package org.mewx.nc.engine

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mewx.nc.engine.testing.EngineTestBuilders
import org.mewx.nc.engine.testing.LoopbackTestServers
import java.io.File
import java.io.IOException
import java.nio.file.Files

/**
 * Counter-regression tests for [DefaultRemoteSourceFetcher] covering redirects, HTTPS downgrade
 * blocking, prerelease 404 fallback, live Forgejo/Gitea HTTP, chunked streaming byte caps,
 * atomic cache preservation, rate-limit headers, and repo/glob edge cases.
 */
class RemoteSourceFetcherRegressionTest {

    @Test
    fun redirectsRejectExcessiveHopsMissingLocationAndHttpsDowngrade() = runBlocking<Unit> {
        withTimeout(5_000L) {
            LoopbackTestServers.LocalHttpMockServer().use { http ->
                http.handle("/loop") { ex ->
                    ex.responseHeaders.add("Location", "${http.baseUrl}/loop")
                    ex.sendResponseHeaders(302, -1)
                }
                http.handle("/noloc") { ex ->
                    ex.sendResponseHeaders(302, -1)
                }
                http.handle("/downgrade") { ex ->
                    ex.responseHeaders.add("Location", "http://example.com/evil.ncng.json")
                    ex.sendResponseHeaders(302, -1)
                }

                val fetcher = DefaultRemoteSourceFetcher(githubApiBaseUrl = http.baseUrl)
                val dest = Files.createTempFile("ncng-redir", ".blob").toFile()
                try {
                    val loopErr = runCatching { fetcher.downloadNonExecutableBlob("${http.baseUrl}/loop", dest) }.exceptionOrNull()
                    assertTrue("Expected Too many redirects, got $loopErr", loopErr?.message?.contains("Too many redirects") == true)

                    val noLocErr = runCatching { fetcher.downloadNonExecutableBlob("${http.baseUrl}/noloc", dest) }.exceptionOrNull()
                    assertTrue("Expected missing Location error, got $noLocErr", noLocErr?.message?.contains("Location") == true)

                    val downgradeErr = runCatching {
                        fetcher.fetchTextDocumentConditional("${http.baseUrl}/downgrade")
                    }.exceptionOrNull()
                    assertTrue(
                        "HTTPS/loopback preset fetch MUST reject redirect downgrade to remote http://, got $downgradeErr",
                        downgradeErr is IllegalArgumentException
                    )
                } finally {
                    dest.delete()
                }
            }
        }
    }

    @Test
    fun latestRelease404FallsBackToPrereleaseListAndLiveForgejoWorks() = runBlocking<Unit> {
        withTimeout(5_000L) {
            LoopbackTestServers.LocalHttpMockServer().use { http ->
                // GitHub prerelease-only repo: /latest -> 404, /releases -> returns prerelease
                http.handle("/repos/demo/preonly/releases/latest") { ex ->
                    http.respondJson(ex, 404, """{"message":"Not Found"}""")
                }
                http.handle("/repos/demo/preonly/releases") { ex ->
                    http.respondJson(
                        ex,
                        200,
                        """
                        [
                          {
                            "tag_name": "v2.0-beta1",
                            "name": "",
                            "html_url": "https://github.com/demo/preonly/releases/tag/v2.0-beta1",
                            "prerelease": true,
                            "draft": false,
                            "assets": [
                              {"name": "tool-beta.elf", "browser_download_url": "${http.baseUrl}/dl/tool-beta.elf", "size": 12}
                            ]
                          }
                        ]
                        """.trimIndent()
                    )
                }
                // Live Forgejo/Gitea API route: /api/v1/repos/{owner}/{repo}/releases
                http.handle("/api/v1/repos/forgeuser/myelf/releases") { ex ->
                    http.respondJson(
                        ex,
                        200,
                        """
                        [
                          {
                            "tag_name": "v3.1",
                            "name": "Forgejo 3.1",
                            "html_url": "http://127.0.0.1:${http.port}/forgeuser/myelf/releases/tag/v3.1",
                            "prerelease": false,
                            "draft": false,
                            "assets": [
                              {"name": "myelf.elf", "browser_download_url": "${http.baseUrl}/dl/myelf.elf", "size": 16}
                            ]
                          }
                        ]
                        """.trimIndent()
                    )
                }

                val fetcher = DefaultRemoteSourceFetcher(
                    githubApiBaseUrl = http.baseUrl,
                    forgejoApiScheme = "http"
                )

                val preResult = fetcher.fetchLatestGithubRelease("demo/preonly", "*.elf")
                assertTrue(preResult is GithubReleaseResult.Release)
                val preRelease = preResult as GithubReleaseResult.Release
                assertEquals("v2.0-beta1", preRelease.tagName)
                assertEquals("v2.0-beta1", preRelease.releaseName) // blank name falls back to tagName
                assertEquals(listOf("tool-beta.elf"), preRelease.matchingAssets.map { it.name })

                val forgeSpec = "http://127.0.0.1:${http.port}/forgeuser/myelf"
                val forgeLatest = fetcher.fetchLatestGithubRelease(forgeSpec, "*.elf") as GithubReleaseResult.Release
                assertEquals("v3.1", forgeLatest.tagName)
                assertEquals("Forgejo 3.1", forgeLatest.releaseName)
                assertEquals(listOf("myelf.elf"), forgeLatest.matchingAssets.map { it.name })
            }
        }
    }

    @Test
    fun chunkedTextDocumentEnforcesStreamingMaxBytesAndDownloadPreservesExistingBlobOnError() = runBlocking<Unit> {
        withTimeout(5_000L) {
            LoopbackTestServers.LocalHttpMockServer().use { http ->
                // Chunked response (contentLength == -1) exceeding maxBytes = 64
                http.handle("/chunked-big") { ex ->
                    ex.sendResponseHeaders(200, 0) // 0 => Transfer-Encoding: chunked
                    ex.responseBody.use { out ->
                        out.write("A".repeat(256).toByteArray())
                    }
                }
                http.handle("/empty-blob") { ex ->
                    ex.sendResponseHeaders(200, 0)
                    ex.responseBody.close()
                }
                http.handle("/rate-limited") { ex ->
                    val resetEpoch = (System.currentTimeMillis() / 1000L) + 120L
                    http.respondJson(
                        ex,
                        403,
                        """{"message":"API rate limit exceeded"}""",
                        headers = mapOf(
                            "X-RateLimit-Remaining" to "0",
                            "X-RateLimit-Reset" to resetEpoch.toString()
                        )
                    )
                }

                val fetcher = DefaultRemoteSourceFetcher(githubApiBaseUrl = http.baseUrl)

                // Streaming cap enforcement without Content-Length header
                val overflowErr = runCatching {
                    fetcher.fetchTextDocumentConditional("${http.baseUrl}/chunked-big", maxBytes = 64L)
                }.exceptionOrNull()
                assertTrue("Expected streaming maxBytes error, got $overflowErr", overflowErr?.message?.contains("exceeds maximum") == true)

                // Existing destination blob MUST survive a failed 0-byte replacement download
                val dir = Files.createTempDirectory("ncng-atomic").toFile()
                try {
                    val dest = File(dir, "pinned.elf")
                    val original = EngineTestBuilders.elfBytes("ORIGINAL_SAFE_ELF")
                    dest.writeBytes(original)

                    val emptyErr = runCatching {
                        fetcher.downloadNonExecutableBlob("${http.baseUrl}/empty-blob", dest)
                    }.exceptionOrNull()
                    assertTrue(emptyErr is IOException)
                    assertArrayEquals("Existing verified blob must remain intact on failed download", original, dest.readBytes())
                    assertFalse("Temp .part file must be deleted on error", File(dir, "pinned.elf.part").exists())
                } finally {
                    dir.deleteRecursively()
                }

                // Live rate-limit header classification with computed retryAfterSeconds
                val rateErr = runCatching {
                    fetcher.openRemoteStream("${http.baseUrl}/rate-limited")
                }.exceptionOrNull() as? RemoteSourceHttpException
                assertNotNull(rateErr)
                assertEquals(RemoteSourceErrorKind.RATE_LIMITED, rateErr!!.errorKind)
                assertTrue((rateErr.retryAfterSec ?: 0L) in 1L..180L)
            }
        }
    }

    @Test
    fun repoSpecCaseInsensitivityTraversalGuardsGlobMetacharsAndHelpers() {
        // Case-insensitive github.com/ prefix stripping
        assertEquals("Owner/Repo", DefaultRemoteSourceFetcher.parseRepoSpec("GitHub.com/Owner/Repo").canonicalId)
        assertEquals("Owner/Repo", DefaultRemoteSourceFetcher.parseRepoSpec("WWW.GITHUB.COM/Owner/Repo.git").canonicalId)

        // Traversal rejection inside extractCanonicalRepo
        assertNull(DefaultRemoteSourceFetcher.extractCanonicalRepo(htmlUrl = "https://github.com/../secret/releases/tag/v1"))
        assertNull(DefaultRemoteSourceFetcher.extractCanonicalRepo(apiUrl = "https://api.github.com/repos/owner/../releases/1"))
        assertNull(DefaultRemoteSourceFetcher.extractCanonicalRepo(apiUrl = "https://git.example.org/api/v1/repos/../repo/releases/1"))

        // Glob regex metacharacters are escaped properly
        assertTrue(DefaultRemoteSourceFetcher.matchesAssetPattern("shadowMount+(v1)[ps5].elf", "shadowMount+(v1)[ps5].elf"))
        assertFalse(DefaultRemoteSourceFetcher.matchesAssetPattern("shadowMountXXX(v1)[ps5].elf", "shadowMount+(v1)[ps5].elf"))

        // Extension priorities & project URL
        assertTrue(
            DefaultRemoteSourceFetcher.knownPayloadExtensionPriority("a.elf") <
                DefaultRemoteSourceFetcher.knownPayloadExtensionPriority("a.bin")
        )
        assertTrue(
            DefaultRemoteSourceFetcher.knownPayloadExtensionPriority("a.jar") <
                DefaultRemoteSourceFetcher.knownPayloadExtensionPriority("a.zip")
        )
        assertEquals("https://github.com/MewX/netcat-ng", DefaultRemoteSourceFetcher.buildProjectUrl("MewX/netcat-ng"))
        assertNull(DefaultRemoteSourceFetcher.buildProjectUrl("not-a-valid-repo"))
    }
}
