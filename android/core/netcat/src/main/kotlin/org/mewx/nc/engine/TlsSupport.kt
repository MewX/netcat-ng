package org.mewx.nc.engine

import java.io.ByteArrayInputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.KeyManager
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * TLS client configuration mirroring OpenBSD `nc -c` / Nmap `ncat --ssl` options:
 * - `-c` / `--ssl`: [enabled]
 * - `-T noverify`: [verifyCertificate] = false
 * - `-T noname`: [verifyHostname] = false
 * - `-H hash`: [pinnedCertSha256]
 * - `-R CAfile`: [customCaPem]
 * - `-C` / `-K` client cert: [clientCertPkcs12Bytes] + [clientCertPassword]
 */
data class TlsConfig(
    val enabled: Boolean = false,
    val serverName: String? = null,
    val verifyCertificate: Boolean = true,
    val verifyHostname: Boolean = true,
    val pinnedCertSha256: String? = null,
    val customCaPem: String? = null,
    val clientCertPkcs12Bytes: ByteArray? = null,
    val clientCertPassword: CharArray? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TlsConfig) return false
        return enabled == other.enabled &&
            serverName == other.serverName &&
            verifyCertificate == other.verifyCertificate &&
            verifyHostname == other.verifyHostname &&
            pinnedCertSha256 == other.pinnedCertSha256 &&
            customCaPem == other.customCaPem &&
            ((clientCertPkcs12Bytes == null && other.clientCertPkcs12Bytes == null) ||
                (clientCertPkcs12Bytes != null && other.clientCertPkcs12Bytes != null && clientCertPkcs12Bytes.contentEquals(other.clientCertPkcs12Bytes))) &&
            ((clientCertPassword == null && other.clientCertPassword == null) ||
                (clientCertPassword != null && other.clientCertPassword != null && clientCertPassword.contentEquals(other.clientCertPassword)))
    }

    override fun hashCode(): Int {
        var result = enabled.hashCode()
        result = 31 * result + (serverName?.hashCode() ?: 0)
        result = 31 * result + verifyCertificate.hashCode()
        result = 31 * result + verifyHostname.hashCode()
        result = 31 * result + (pinnedCertSha256?.hashCode() ?: 0)
        result = 31 * result + (customCaPem?.hashCode() ?: 0)
        result = 31 * result + (clientCertPkcs12Bytes?.contentHashCode() ?: 0)
        result = 31 * result + (clientCertPassword?.contentHashCode() ?: 0)
        return result
    }
}

/**
 * TLS server configuration mirroring `nc -l -c -C cert -K key` / `ncat -l --ssl`.
 */
data class TlsServerConfig(
    val keystorePkcs12Bytes: ByteArray,
    val keystorePassword: CharArray,
    val keyPassword: CharArray = keystorePassword,
    val requireClientCert: Boolean = false,
    val trustCaPem: String? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TlsServerConfig) return false
        return keystorePkcs12Bytes.contentEquals(other.keystorePkcs12Bytes) &&
            keystorePassword.contentEquals(other.keystorePassword) &&
            keyPassword.contentEquals(other.keyPassword) &&
            requireClientCert == other.requireClientCert &&
            trustCaPem == other.trustCaPem
    }

    override fun hashCode(): Int {
        var result = keystorePkcs12Bytes.contentHashCode()
        result = 31 * result + keystorePassword.contentHashCode()
        result = 31 * result + keyPassword.contentHashCode()
        result = 31 * result + requireClientCert.hashCode()
        result = 31 * result + (trustCaPem?.hashCode() ?: 0)
        return result
    }
}

data class TlsPeerInfo(
    val protocol: String,
    val cipherSuite: String,
    val subject: String,
    val sha256Hex: String,
    val certificatePem: String
)

/**
 * Pure-JDK TLS socket wrapper and server socket factory (zero external dependencies).
 * Works over direct sockets, Wi-Fi-bound sockets, and SOCKS/HTTP-CONNECT proxy tunnels alike.
 */
object TlsSupport {

    fun normalizeSha256Pin(rawPin: String): String {
        val stripped = rawPin.trim()
            .lowercase()
            .removePrefix("sha256:")
            .replace(":", "")
            .replace(" ", "")
        require(stripped.length == 64 && stripped.all { it in '0'..'9' || it in 'a'..'f' }) {
            "TLS certificate SHA-256 pin must be 64 hex characters (got '${rawPin.trim()}')"
        }
        return stripped
    }

    fun certificateSha256Hex(cert: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        return HexCodec.encode(digest, spaced = false)
    }

    fun formatCertificatePem(cert: X509Certificate): String {
        val base64 = Base64.getMimeEncoder(64, "\n".toByteArray(Charsets.US_ASCII))
            .encodeToString(cert.encoded)
        return "-----BEGIN CERTIFICATE-----\n$base64\n-----END CERTIFICATE-----"
    }

    fun extractPeerInfo(sslSocket: SSLSocket): TlsPeerInfo? = runCatching {
        val session = sslSocket.session
        val leaf = session.peerCertificates.firstOrNull() as? X509Certificate ?: return null
        TlsPeerInfo(
            protocol = session.protocol ?: "TLS",
            cipherSuite = session.cipherSuite ?: "unknown",
            subject = leaf.subjectX500Principal?.name ?: "unknown",
            sha256Hex = certificateSha256Hex(leaf),
            certificatePem = formatCertificatePem(leaf)
        )
    }.getOrNull()

    fun wrapClientSocket(
        rawSocket: Socket,
        host: String,
        port: Int,
        config: TlsConfig,
        handshakeTimeoutMs: Int = 10_000,
        onHandshakeComplete: ((TlsPeerInfo) -> Unit)? = null
    ): SSLSocket {
        var sslSocket: SSLSocket? = null
        try {
            // Trap: Validate pin and build SSLContext inside try/catch so invalid config or corrupt
            // PKCS12/PEM closes rawSocket instead of leaking an open TCP file descriptor.
            val normalizedPin = config.pinnedCertSha256?.takeIf { it.isNotBlank() }?.let { normalizeSha256Pin(it) }
            val context = buildClientContext(config)
            val cleanHost = NetcatAddresses.normalizeHostLiteral(config.serverName?.takeIf { it.isNotBlank() } ?: host)
            val created = context.socketFactory.createSocket(rawSocket, cleanHost, port, true) as SSLSocket
            sslSocket = created
            val params = created.sslParameters
            if (isValidSniHostname(cleanHost)) {
                params.serverNames = listOf(SNIHostName(cleanHost))
            }
            if (config.verifyCertificate && config.verifyHostname) {
                params.endpointIdentificationAlgorithm = "HTTPS"
            } else {
                params.endpointIdentificationAlgorithm = null
            }
            created.sslParameters = params
            val prevTimeout = rawSocket.soTimeout
            if (handshakeTimeoutMs > 0) {
                created.soTimeout = handshakeTimeoutMs
            }
            created.startHandshake()
            created.soTimeout = prevTimeout

            val peerInfo = extractPeerInfo(created)
            if (normalizedPin != null) {
                val actual = peerInfo?.sha256Hex
                if (actual == null || !actual.equals(normalizedPin, ignoreCase = true)) {
                    throw SSLPeerUnverifiedException(
                        "TLS certificate SHA-256 mismatch: expected $normalizedPin, got ${actual ?: "none"}"
                    )
                }
            }
            if (peerInfo != null) {
                onHandshakeComplete?.invoke(peerInfo)
            }
            return created
        } catch (t: Throwable) {
            runCatching { (sslSocket ?: rawSocket).close() }
            throw t
        }
    }

    fun createServerSocket(
        port: Int,
        bindAddress: String? = null,
        ipFamily: IpAddressFamily = IpAddressFamily.AUTO,
        reuseAddress: Boolean = true,
        acceptTimeoutMs: Int = 0,
        serverConfig: TlsServerConfig
    ): SSLServerSocket {
        val context = buildServerContext(serverConfig)
        val ss = context.serverSocketFactory.createServerSocket() as SSLServerSocket
        try {
            runCatching { ss.reuseAddress = reuseAddress }
            ss.needClientAuth = serverConfig.requireClientCert
            val resolvedBind = NetcatAddresses.resolveBindAddress(bindAddress, ipFamily)
            val endpoint = if (resolvedBind != null) InetSocketAddress(resolvedBind, port) else InetSocketAddress(port)
            ss.bind(endpoint, 8)
            if (acceptTimeoutMs > 0) {
                ss.soTimeout = acceptTimeoutMs
            }
            return ss
        } catch (t: Throwable) {
            runCatching { ss.close() }
            throw t
        }
    }

    private fun buildClientContext(config: TlsConfig): SSLContext {
        val keyManagers: Array<KeyManager>? = if (config.clientCertPkcs12Bytes != null) {
            loadPkcs12KeyManagers(config.clientCertPkcs12Bytes, config.clientCertPassword ?: CharArray(0))
        } else {
            null
        }
        val trustManagers: Array<TrustManager>? = when {
            !config.verifyCertificate -> arrayOf(TrustAllX509Manager)
            !config.customCaPem.isNullOrBlank() -> loadPemTrustManagers(config.customCaPem)
            else -> null // system default truststore
        }
        return SSLContext.getInstance("TLS").apply {
            init(keyManagers, trustManagers, SecureRandom())
        }
    }

    private fun buildServerContext(config: TlsServerConfig): SSLContext {
        val keyManagers = loadPkcs12KeyManagers(config.keystorePkcs12Bytes, config.keystorePassword, config.keyPassword)
        val trustManagers: Array<TrustManager>? = if (!config.trustCaPem.isNullOrBlank()) {
            loadPemTrustManagers(config.trustCaPem)
        } else {
            null
        }
        return SSLContext.getInstance("TLS").apply {
            init(keyManagers, trustManagers, SecureRandom())
        }
    }

    private fun loadPkcs12KeyManagers(
        pkcs12Bytes: ByteArray,
        storePassword: CharArray,
        keyPassword: CharArray = storePassword
    ): Array<KeyManager> {
        val ks = KeyStore.getInstance("PKCS12")
        ByteArrayInputStream(pkcs12Bytes).use { ks.load(it, storePassword) }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(ks, keyPassword)
        return kmf.keyManagers
    }

    private fun loadPemTrustManagers(pemBundle: String): Array<TrustManager> {
        val cf = CertificateFactory.getInstance("X.509")
        val certs = ByteArrayInputStream(pemBundle.toByteArray(Charsets.UTF_8)).use { cf.generateCertificates(it) }
        require(certs.isNotEmpty()) { "Custom CA PEM contains no valid X.509 certificates" }
        val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
        certs.forEachIndexed { idx, cert -> ks.setCertificateEntry("ca-$idx", cert) }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(ks)
        return tmf.trustManagers
    }

    internal fun isValidSniHostname(host: String): Boolean {
        if (host.isBlank() || host.contains(':')) return false
        val ipv4Parts = host.split('.')
        if (ipv4Parts.size == 4 && ipv4Parts.all { p -> p.isNotEmpty() && p.all(Char::isDigit) }) {
            return false
        }
        return runCatching { SNIHostName(host); true }.getOrDefault(false)
    }

    private object TrustAllX509Manager : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
}
