package org.mewx.nc.engine

import java.io.File
import java.net.Inet6Address
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.security.KeyStore
import java.security.cert.X509Certificate

/**
 * Pure-JVM ephemeral X.509 / PKCS12 fixture generator using the active JDK's `keytool`
 * so TLS tests work identically on JDK 17/21/25 (Windows & Linux) with zero hardcoded certs
 * and zero internal `sun.*` API dependencies.
 */
object TlsTestFixtures {

    data class CertBundle(
        val pkcs12Bytes: ByteArray,
        val password: CharArray,
        val certificatePem: String,
        val sha256Hex: String
    )

    val serverBundle: CertBundle by lazy {
        generateSelfSignedBundle(
            alias = "netcat-server",
            dname = "CN=localhost, O=NetcatNG-Test",
            sanExt = "san=dns:localhost,ip:127.0.0.1,ip:::1",
            password = "changeit"
        )
    }

    val clientBundle: CertBundle by lazy {
        generateSelfSignedBundle(
            alias = "netcat-client",
            dname = "CN=client.local, O=NetcatNG-Test",
            sanExt = "san=dns:client.local",
            password = "clientpass"
        )
    }

    val otherBundle: CertBundle by lazy {
        generateSelfSignedBundle(
            alias = "netcat-other",
            dname = "CN=other.example, O=NetcatNG-Test",
            sanExt = "san=dns:other.example",
            password = "otherpass"
        )
    }

    val ipv6LoopbackAvailable: Boolean by lazy {
        runCatching {
            val v6 = InetAddress.getByName("::1")
            if (v6 !is Inet6Address) return@runCatching false
            ServerSocket(0, 1, v6).use { true }
        }.getOrDefault(false)
    }

    private fun generateSelfSignedBundle(
        alias: String,
        dname: String,
        sanExt: String,
        password: String
    ): CertBundle {
        val tempDir = Files.createTempDirectory("netcat-ng-tls-test-").toFile()
        try {
            val keystoreFile = File(tempDir, "$alias.p12")
            val javaHome = System.getProperty("java.home")
            val isWindows = System.getProperty("os.name").lowercase().contains("win")
            val keytoolExe = File(javaHome, if (isWindows) "bin/keytool.exe" else "bin/keytool")
            val keytoolCmd = if (keytoolExe.isFile) keytoolExe.absolutePath else "keytool"

            val proc = ProcessBuilder(
                keytoolCmd,
                "-genkeypair",
                "-alias", alias,
                "-keyalg", "RSA",
                "-keysize", "2048",
                "-validity", "365",
                "-storetype", "PKCS12",
                "-keystore", keystoreFile.absolutePath,
                "-storepass", password,
                "-keypass", password,
                "-dname", dname,
                "-ext", sanExt
            ).redirectErrorStream(true).start()

            val output = proc.inputStream.bufferedReader().readText()
            val exit = proc.waitFor()
            check(exit == 0) { "keytool failed (exit $exit): $output" }

            val p12Bytes = keystoreFile.readBytes()
            val ks = KeyStore.getInstance("PKCS12")
            keystoreFile.inputStream().use { ks.load(it, password.toCharArray()) }
            val cert = ks.getCertificate(alias) as X509Certificate
            return CertBundle(
                pkcs12Bytes = p12Bytes,
                password = password.toCharArray(),
                certificatePem = TlsSupport.formatCertificatePem(cert),
                sha256Hex = TlsSupport.certificateSha256Hex(cert)
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
