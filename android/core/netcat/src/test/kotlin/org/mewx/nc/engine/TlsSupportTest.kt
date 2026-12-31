package org.mewx.nc.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mewx.nc.engine.testing.LoopbackTestServers
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocket

class TlsSupportTest {

    @Test
    fun customCaVerificationAndSha256PinAndPemExportSucceed() = runBlocking {
        val srvBundle = TlsTestFixtures.serverBundle
        val serverConfig = TlsServerConfig(
            keystorePkcs12Bytes = srvBundle.pkcs12Bytes,
            keystorePassword = srvBundle.password
        )
        val server = TlsSupport.createServerSocket(
            port = 0,
            bindAddress = "127.0.0.1",
            serverConfig = serverConfig
        )
        val port = server.localPort

        val serverJob = async(Dispatchers.IO) {
            server.use { ss ->
                ss.accept().use { client ->
                    val data = client.getInputStream().readNBytes(5)
                    client.getOutputStream().write("PONG!".toByteArray())
                    client.getOutputStream().flush()
                    data.toString(Charsets.UTF_8)
                }
            }
        }

        val raw = Socket().apply { connect(InetSocketAddress("127.0.0.1", port), 3_000) }
        var capturedPeer: TlsPeerInfo? = null
        val colonPin = "SHA256:" + srvBundle.sha256Hex.chunked(2).joinToString(":")
        TlsSupport.wrapClientSocket(
            rawSocket = raw,
            host = "localhost",
            port = port,
            config = TlsConfig(
                enabled = true,
                serverName = "localhost",
                verifyCertificate = true,
                verifyHostname = true,
                customCaPem = srvBundle.certificatePem,
                pinnedCertSha256 = colonPin
            ),
            onHandshakeComplete = { capturedPeer = it }
        ).use { ssl ->
            ssl.getOutputStream().write("HELLO".toByteArray())
            ssl.getOutputStream().flush()
            val reply = ssl.getInputStream().readNBytes(5).toString(Charsets.UTF_8)
            assertEquals("PONG!", reply)
        }

        assertEquals("HELLO", serverJob.await())
        assertNotNull(capturedPeer)
        val peer = capturedPeer!!
        assertEquals(srvBundle.sha256Hex, peer.sha256Hex)
        assertTrue(peer.certificatePem.contains("BEGIN CERTIFICATE"))
    }

    @Test
    fun rejectsUntrustedSelfSignedCertAndPinMismatchAndHostnameMismatch() = runBlocking {
        val srvBundle = TlsTestFixtures.serverBundle
        val serverConfig = TlsServerConfig(
            keystorePkcs12Bytes = srvBundle.pkcs12Bytes,
            keystorePassword = srvBundle.password
        )
        val server = TlsSupport.createServerSocket(port = 0, bindAddress = "127.0.0.1", serverConfig = serverConfig)
        val port = server.localPort

        val serverJob = async(Dispatchers.IO) {
            server.use { ss ->
                repeat(4) {
                    runCatching {
                        ss.accept().use { sock ->
                            (sock as SSLSocket).startHandshake()
                            sock.getInputStream().read()
                        }
                    }
                }
            }
        }

        // 1. Default truststore rejects self-signed cert
        assertThrows(SSLHandshakeException::class.java) {
            val raw = Socket().apply { connect(InetSocketAddress("127.0.0.1", port), 3_000) }
            TlsSupport.wrapClientSocket(raw, "localhost", port, TlsConfig(enabled = true, verifyCertificate = true))
        }

        // 2. Pin mismatch throws SSLPeerUnverifiedException even when verifyCertificate = false
        assertThrows(SSLPeerUnverifiedException::class.java) {
            val raw = Socket().apply { connect(InetSocketAddress("127.0.0.1", port), 3_000) }
            TlsSupport.wrapClientSocket(
                raw,
                "127.0.0.1",
                port,
                TlsConfig(enabled = true, verifyCertificate = false, pinnedCertSha256 = "f".repeat(64))
            )
        }

        // 3. Hostname mismatch fails when verifyHostname = true
        assertThrows(SSLHandshakeException::class.java) {
            val raw = Socket().apply { connect(InetSocketAddress("127.0.0.1", port), 3_000) }
            TlsSupport.wrapClientSocket(
                raw,
                "wrong-host.example",
                port,
                TlsConfig(enabled = true, verifyCertificate = true, verifyHostname = true, customCaPem = srvBundle.certificatePem)
            )
        }

        // 4. `-T noname` (verifyHostname = false) succeeds with trusted CA despite mismatched hostname
        val raw4 = Socket().apply { connect(InetSocketAddress("127.0.0.1", port), 3_000) }
        TlsSupport.wrapClientSocket(
            raw4,
            "wrong-host.example",
            port,
            TlsConfig(enabled = true, verifyCertificate = true, verifyHostname = false, customCaPem = srvBundle.certificatePem)
        ).use { ssl ->
            assertTrue(ssl.session.isValid)
        }

        serverJob.await()
    }

    @Test
    fun mutualTlsClientCertVerificationEnforcesRequireClientCert() = runBlocking {
        val srvBundle = TlsTestFixtures.serverBundle
        val cliBundle = TlsTestFixtures.clientBundle
        val serverConfig = TlsServerConfig(
            keystorePkcs12Bytes = srvBundle.pkcs12Bytes,
            keystorePassword = srvBundle.password,
            requireClientCert = true,
            trustCaPem = cliBundle.certificatePem
        )
        val server = TlsSupport.createServerSocket(port = 0, bindAddress = "127.0.0.1", serverConfig = serverConfig)
        val port = server.localPort

        val serverJob = async(Dispatchers.IO) {
            server.use { ss ->
                // First connection: no client cert -> server rejects handshake
                runCatching {
                    ss.accept().use { sock ->
                        (sock as SSLSocket).startHandshake()
                        sock.getInputStream().read()
                    }
                }
                // Second connection: valid mTLS client cert -> succeeds
                ss.accept().use { sock ->
                    val received = sock.getInputStream().readNBytes(4).toString(Charsets.UTF_8)
                    sock.getOutputStream().write("MTLS".toByteArray())
                    sock.getOutputStream().flush()
                    received
                }
            }
        }

        // Connection without client cert fails during handshake or first read
        val noCertFailed = runCatching {
            val raw = Socket().apply { connect(InetSocketAddress("127.0.0.1", port), 3_000) }
            TlsSupport.wrapClientSocket(
                raw,
                "localhost",
                port,
                TlsConfig(enabled = true, verifyCertificate = true, customCaPem = srvBundle.certificatePem)
            ).use { ssl ->
                ssl.getOutputStream().write("X".toByteArray())
                ssl.getInputStream().read()
            }
        }.isFailure
        assertTrue("Expected mTLS server to reject client without certificate", noCertFailed)

        // Connection WITH client cert succeeds
        val rawOk = Socket().apply { connect(InetSocketAddress("127.0.0.1", port), 3_000) }
        TlsSupport.wrapClientSocket(
            rawOk,
            "localhost",
            port,
            TlsConfig(
                enabled = true,
                verifyCertificate = true,
                customCaPem = srvBundle.certificatePem,
                clientCertPkcs12Bytes = cliBundle.pkcs12Bytes,
                clientCertPassword = cliBundle.password
            )
        ).use { ssl ->
            ssl.getOutputStream().write("PING".toByteArray())
            ssl.getOutputStream().flush()
            assertEquals("MTLS", ssl.getInputStream().readNBytes(4).toString(Charsets.UTF_8))
        }

        assertEquals("PING", serverJob.await())
    }

    @Test
    fun validatesPinAndSniHelpers() {
        val hex = "0123456789abcdef".repeat(4)
        assertEquals(hex, TlsSupport.normalizeSha256Pin("sha256:$hex"))
        assertThrows(IllegalArgumentException::class.java) { TlsSupport.normalizeSha256Pin("not-a-pin") }
        assertTrue(TlsSupport.isValidSniHostname("example.com"))
        assertFalse(TlsSupport.isValidSniHostname("127.0.0.1"))
        assertFalse(TlsSupport.isValidSniHostname("::1"))
        assertFalse(TlsSupport.isValidSniHostname(""))

        val tc1 = TlsConfig(enabled = true, serverName = "a", clientCertPkcs12Bytes = byteArrayOf(1), clientCertPassword = "p".toCharArray())
        val tc2 = TlsConfig(enabled = true, serverName = "a", clientCertPkcs12Bytes = byteArrayOf(1), clientCertPassword = "p".toCharArray())
        val tc3 = TlsConfig(enabled = false)
        assertEquals(tc1, tc2)
        assertEquals(tc1.hashCode(), tc2.hashCode())
        assertFalse(tc1 == tc3)

        val ts1 = TlsServerConfig(byteArrayOf(1, 2), "pw".toCharArray(), requireClientCert = true, trustCaPem = "pem")
        val ts2 = TlsServerConfig(byteArrayOf(1, 2), "pw".toCharArray(), requireClientCert = true, trustCaPem = "pem")
        val ts3 = TlsServerConfig(byteArrayOf(3), "pw".toCharArray())
        assertEquals(ts1, ts2)
        assertEquals(ts1.hashCode(), ts2.hashCode())
        assertFalse(ts1 == ts3)

        // Mixed-case Sha256: prefix normalization
        assertEquals(hex, TlsSupport.normalizeSha256Pin("Sha256:$hex"))
    }

    @Test
    fun wrapClientSocketClosesRawSocketOnInvalidConfigAndRejectsUntrustedMtlsClientAndTimesOut() = runBlocking<Unit> {
        val srvBundle = TlsTestFixtures.serverBundle
        val cliBundle = TlsTestFixtures.clientBundle
        val otherBundle = TlsTestFixtures.otherBundle

        // 1) Invalid pin throws BEFORE SSLSocket creation -> rawSocket MUST still be closed (no FD leak)
        val rawForBadPin = Socket()
        assertThrows(IllegalArgumentException::class.java) {
            TlsSupport.wrapClientSocket(
                rawSocket = rawForBadPin,
                host = "localhost",
                port = 443,
                config = TlsConfig(enabled = true, pinnedCertSha256 = "bad-pin")
            )
        }
        assertTrue("rawSocket must be closed when pin validation fails", rawForBadPin.isClosed)

        // 2) Handshake timeout against silent plain-TCP server closes socket promptly
        LoopbackTestServers.StallingTcpServer().use { silentPlain ->
            val rawTimeout = Socket().apply { connect(InetSocketAddress("127.0.0.1", silentPlain.port), 2_000) }
            val startMs = System.currentTimeMillis()
            assertThrows(java.net.SocketTimeoutException::class.java) {
                TlsSupport.wrapClientSocket(
                    rawSocket = rawTimeout,
                    host = "localhost",
                    port = silentPlain.port,
                    config = TlsConfig(enabled = true, verifyCertificate = false),
                    handshakeTimeoutMs = 150
                )
            }
            val elapsedMs = System.currentTimeMillis() - startMs
            assertTrue("rawSocket must be closed on handshake timeout", rawTimeout.isClosed)
            assertTrue("Expected fast handshake timeout, took ${elapsedMs}ms", elapsedMs < 2_000L)
        }

        // 3) mTLS server trusting cliBundle rejects untrusted client certificate (otherBundle)
        val tlsSrv = TlsSupport.createServerSocket(
            port = 0,
            bindAddress = "127.0.0.1",
            ipFamily = IpAddressFamily.IPV4_ONLY,
            serverConfig = TlsServerConfig(
                keystorePkcs12Bytes = srvBundle.pkcs12Bytes,
                keystorePassword = srvBundle.password,
                requireClientCert = true,
                trustCaPem = cliBundle.certificatePem
            )
        )
        val mTlsJob = async(Dispatchers.IO) {
            runCatching {
                tlsSrv.use { ss ->
                    ss.accept().use { s -> s.getInputStream().read() }
                }
            }
        }
        val untrustedFailed = runCatching {
            val raw = Socket().apply { connect(InetSocketAddress("127.0.0.1", tlsSrv.localPort), 2_000) }
            TlsSupport.wrapClientSocket(
                rawSocket = raw,
                host = "localhost",
                port = tlsSrv.localPort,
                config = TlsConfig(
                    enabled = true,
                    verifyCertificate = true,
                    customCaPem = srvBundle.certificatePem,
                    clientCertPkcs12Bytes = otherBundle.pkcs12Bytes,
                    clientCertPassword = otherBundle.password
                )
            ).use { ssl ->
                ssl.getOutputStream().write("SHOULD_FAIL".toByteArray())
                ssl.getOutputStream().flush()
                ssl.getInputStream().read()
            }
        }.isFailure
        assertTrue("mTLS server must reject untrusted client cert (otherBundle)", untrustedFailed)
        mTlsJob.await()
    }
}
