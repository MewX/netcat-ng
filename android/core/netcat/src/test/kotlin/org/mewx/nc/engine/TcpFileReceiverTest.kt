package org.mewx.nc.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.random.Random

class TcpFileReceiverTest {

    @Test
    fun rejectsPrivilegedAndOutOfRangePortsByDefault() {
        assertThrows(IllegalArgumentException::class.java) {
            TcpReceiveConfig(port = 80, allowPrivilegedPort = false)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TcpReceiveConfig(port = 1023, allowPrivilegedPort = false)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TcpReceiveConfig(port = -1, allowPrivilegedPort = true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TcpReceiveConfig(port = 65536, allowPrivilegedPort = true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TcpReceiveConfig(port = 9021, acceptTimeoutMs = -1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TcpReceiveConfig(port = 9021, readIdleTimeoutMs = -1)
        }
        // Explicitly allowing privileged port constructs cleanly
        val priv = TcpReceiveConfig(port = 443, allowPrivilegedPort = true)
        assertEquals(443, priv.port)

        val cfg1 = TcpReceiveConfig(port = 9021, autoReplyBytes = byteArrayOf(1, 2))
        val cfg2 = TcpReceiveConfig(port = 9021, autoReplyBytes = byteArrayOf(1, 2))
        val cfg3 = TcpReceiveConfig(port = 9022, autoReplyBytes = byteArrayOf(3))
        assertEquals(cfg1, cfg2)
        assertEquals(cfg1.hashCode(), cfg2.hashCode())
        assertTrue(cfg1 != cfg3)
    }

    @Test
    fun receivesOneMiBFromRawTcpFileSenderWithMatchingSha256AndAutoReply() = runBlocking {
        val payload = Random(99).nextBytes(1024 * 1024)
        val outBuf = ByteArrayOutputStream()
        val portReady = CompletableDeferred<Int>()

        val receiver = TcpFileReceiver()
        val recvJob = async(Dispatchers.IO) {
            val collected = mutableListOf<ReceiveEvent>()
            receiver.receiveSingleFile(
                config = TcpReceiveConfig(
                    port = 0,
                    allowEphemeralZero = true,
                    bindAddress = "127.0.0.1",
                    autoReplyBytes = "RECV-OK\n".toByteArray()
                ),
                openOutputStream = { outBuf }
            ).collect { ev ->
                collected += ev
                if (ev is ReceiveEvent.Listening) portReady.complete(ev.boundPort)
            }
            collected
        }

        val boundPort = portReady.await()
        val sender = RawTcpFileSender()
        val sendEvents = sender.sendStream(
            config = TcpSendConfig("127.0.0.1", boundPort, readReplyTimeoutMs = 2_000, bindToWifiLan = false),
            totalBytes = payload.size.toLong(),
            openInputStream = { ByteArrayInputStream(payload) }
        ).toList()

        val recvEvents = recvJob.await()
        val sendDone = sendEvents.filterIsInstance<TransferEvent.Completed>().single()
        val recvDone = recvEvents.filterIsInstance<ReceiveEvent.Completed>().single()

        assertArrayEquals(payload, outBuf.toByteArray())
        assertEquals(sendDone.sha256Hex, recvDone.sha256Hex)
        assertEquals(payload.size.toLong(), recvDone.bytesReceived)
        assertEquals("RECV-OK\n", sendDone.replyBytes.toString(Charsets.UTF_8))
    }

    @Test
    fun dualStackWildcardListenerAcceptsBothIpv4AndIpv6InKeepOpenMode() = runBlocking {
        assumeTrue("IPv6 loopback unavailable", TlsTestFixtures.ipv6LoopbackAvailable)
        val payloads = listOf(
            "FILE_1_IPV4".repeat(100).toByteArray(),
            "FILE_2_IPV6".repeat(120).toByteArray(),
            ByteArray(0) // 0-byte empty file on 3rd connection
        )
        val buffers = List(3) { ByteArrayOutputStream() }
        val portReady = CompletableDeferred<Int>()

        val recvJob = async(Dispatchers.IO) {
            val collected = mutableListOf<ReceiveEvent>()
            TcpFileReceiver().receiveMultipleFiles(
                config = TcpReceiveConfig(port = 0, allowEphemeralZero = true, bindAddress = null, ipFamily = IpAddressFamily.AUTO),
                maxConnections = 3,
                openOutputStreamForConnection = { idx, _ -> buffers[idx - 1] }
            ).collect { ev ->
                collected += ev
                if (ev is ReceiveEvent.Listening) portReady.complete(ev.boundPort)
            }
            collected
        }

        val boundPort = portReady.await()
        val sender = RawTcpFileSender()

        // 1) IPv4
        sender.sendStream(
            TcpSendConfig("127.0.0.1", boundPort, readReplyTimeoutMs = 0, bindToWifiLan = false, ipFamily = IpAddressFamily.IPV4_ONLY),
            payloads[0].size.toLong()
        ) { ByteArrayInputStream(payloads[0]) }.toList()

        // 2) IPv6
        sender.sendStream(
            TcpSendConfig("::1", boundPort, readReplyTimeoutMs = 0, bindToWifiLan = false, ipFamily = IpAddressFamily.IPV6_ONLY),
            payloads[1].size.toLong()
        ) { ByteArrayInputStream(payloads[1]) }.toList()

        // 3) 0-byte IPv4
        sender.sendStream(
            TcpSendConfig("127.0.0.1", boundPort, readReplyTimeoutMs = 0, bindToWifiLan = false),
            0L
        ) { ByteArrayInputStream(payloads[2]) }.toList()

        val recvEvents = recvJob.await()
        val completions = recvEvents.filterIsInstance<ReceiveEvent.Completed>()
        assertEquals(3, completions.size)
        for (i in 0..2) {
            assertEquals(i + 1, completions[i].connectionIndex)
            assertArrayEquals(payloads[i], buffers[i].toByteArray())
            assertEquals(HexCodec.sha256Hex(payloads[i]), completions[i].sha256Hex)
        }
    }

    @Test
    fun handlesPortConflictAcceptTimeoutIdleReadTimeoutAndCancellationRebind() = runBlocking {
        // 1) Port already in use -> Failed
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { occupied ->
            val conflictEvents = TcpFileReceiver().receiveSingleFile(
                TcpReceiveConfig(port = occupied.localPort, bindAddress = "127.0.0.1", reuseAddress = false)
            ) { ByteArrayOutputStream() }.toList()
            assertTrue(conflictEvents.any { it is ReceiveEvent.Failed })
        }

        // 2) Accept timeout -> Failed
        val acceptTimeoutEvents = TcpFileReceiver().receiveSingleFile(
            TcpReceiveConfig(port = 0, allowEphemeralZero = true, acceptTimeoutMs = 150)
        ) { ByteArrayOutputStream() }.toList()
        val acceptFailed = acceptTimeoutEvents.filterIsInstance<ReceiveEvent.Failed>().single()
        assertTrue(acceptFailed.message.contains("Timed out"))

        // 3) Stalled peer triggers readIdleTimeoutMs -> Failed
        val idlePortReady = CompletableDeferred<Int>()
        val idleJob = async(Dispatchers.IO) {
            val collected = mutableListOf<ReceiveEvent>()
            TcpFileReceiver().receiveSingleFile(
                TcpReceiveConfig(port = 0, allowEphemeralZero = true, readIdleTimeoutMs = 180)
            ) { ByteArrayOutputStream() }.collect { ev ->
                collected += ev
                if (ev is ReceiveEvent.Listening) idlePortReady.complete(ev.boundPort)
            }
            collected
        }
        val idlePort = idlePortReady.await()
        Socket("127.0.0.1", idlePort).use { stalledClient ->
            stalledClient.getOutputStream().write("PARTIAL".toByteArray())
            stalledClient.getOutputStream().flush()
            // Stay connected without sending EOF until receiver times out
            delay(400L)
        }
        val idleEvents = idleJob.await()
        assertTrue(idleEvents.any { it is ReceiveEvent.Failed })

        // 4) Cancel while waiting in accept() releases port immediately for rebind
        val cancelPortReady = CompletableDeferred<Int>()
        val cancelJob = launch(Dispatchers.IO) {
            TcpFileReceiver().receiveSingleFile(
                TcpReceiveConfig(port = 0, allowEphemeralZero = true, bindAddress = "127.0.0.1")
            ) { ByteArrayOutputStream() }.collect { ev ->
                if (ev is ReceiveEvent.Listening) cancelPortReady.complete(ev.boundPort)
            }
        }
        val boundPort = cancelPortReady.await()
        cancelJob.cancel()
        cancelJob.join()
        // Must be able to rebind the released port cleanly
        ServerSocket(boundPort, 1, InetAddress.getLoopbackAddress()).use { rebound ->
            assertEquals(boundPort, rebound.localPort)
        }
    }

    @Test
    fun receivesTlsEncryptedFileOverSslServerSocket() = runBlocking {
        val srvBundle = TlsTestFixtures.serverBundle
        val payload = Random(55).nextBytes(48 * 1024)
        val outBuf = ByteArrayOutputStream()
        val portReady = CompletableDeferred<Int>()

        val recvJob = async(Dispatchers.IO) {
            val collected = mutableListOf<ReceiveEvent>()
            TcpFileReceiver().receiveSingleFile(
                config = TcpReceiveConfig(
                    port = 0,
                    allowEphemeralZero = true,
                    bindAddress = "127.0.0.1",
                    tlsServerConfig = TlsServerConfig(srvBundle.pkcs12Bytes, srvBundle.password)
                ),
                openOutputStream = { outBuf }
            ).collect { ev ->
                collected += ev
                if (ev is ReceiveEvent.Listening) portReady.complete(ev.boundPort)
            }
            collected
        }

        val tlsPort = portReady.await()
        val sendDone = RawTcpFileSender().sendStream(
            config = TcpSendConfig(
                host = "localhost",
                port = tlsPort,
                readReplyTimeoutMs = 0,
                bindToWifiLan = false,
                tlsConfig = TlsConfig(enabled = true, verifyCertificate = true, customCaPem = srvBundle.certificatePem)
            ),
            totalBytes = payload.size.toLong(),
            openInputStream = { ByteArrayInputStream(payload) }
        ).toList().filterIsInstance<TransferEvent.Completed>().single()

        val recvDone = recvJob.await().filterIsInstance<ReceiveEvent.Completed>().single()
        assertArrayEquals(payload, outBuf.toByteArray())
        assertEquals(sendDone.sha256Hex, recvDone.sha256Hex)
    }

    @Test
    fun cancellationDuringActiveClientReadUnblocksPromptlyAndReleasesPort() = runBlocking<Unit> {
        withTimeout(5_000L) {
            val portReady = CompletableDeferred<Int>()
            val peerConnected = CompletableDeferred<Unit>()
            val recvJob = launch(Dispatchers.IO) {
                TcpFileReceiver().receiveSingleFile(
                    TcpReceiveConfig(
                        port = 0,
                        allowEphemeralZero = true,
                        bindAddress = "127.0.0.1",
                        readIdleTimeoutMs = 0 // Infinite read timeout — cancel MUST still unblock!
                    )
                ) { ByteArrayOutputStream() }.collect { ev ->
                    if (ev is ReceiveEvent.Listening) portReady.complete(ev.boundPort)
                    if (ev is ReceiveEvent.PeerConnected) peerConnected.complete(Unit)
                }
            }

            val port = portReady.await()
            Socket("127.0.0.1", port).use { silentClient ->
                silentClient.getOutputStream().write("STALLED".toByteArray())
                silentClient.getOutputStream().flush()
                peerConnected.await()

                val startMs = System.currentTimeMillis()
                recvJob.cancelAndJoin()
                val elapsedMs = System.currentTimeMillis() - startMs
                assertTrue("Cancelling active client read must unblock immediately, took ${elapsedMs}ms", elapsedMs < 1_000L)
            }
            ServerSocket(port, 1, InetAddress.getLoopbackAddress()).use { rebound ->
                assertEquals(port, rebound.localPort)
            }
        }
    }

    @Test
    fun peerMidStreamResetEmitsFailedAndKeepOpenIsolatesFailedConnection() = runBlocking<Unit> {
        withTimeout(5_000L) {
            val portReady = CompletableDeferred<Int>()
            val goodOut = ByteArrayOutputStream()
            val recvJob = async(Dispatchers.IO) {
                val collected = mutableListOf<ReceiveEvent>()
                TcpFileReceiver().receiveMultipleFiles(
                    config = TcpReceiveConfig(port = 0, allowEphemeralZero = true, bindAddress = "127.0.0.1"),
                    maxConnections = 1 // Failed client #1 must NOT consume the 1 completed connection budget!
                ) { idx, _ ->
                    if (idx == 1) ByteArrayOutputStream() else goodOut
                }.collect { ev ->
                    collected += ev
                    if (ev is ReceiveEvent.Listening) portReady.complete(ev.boundPort)
                }
                collected
            }

            val port = portReady.await()
            // Client 1: sends partial bytes then aborts with TCP RST (SO_LINGER=0)
            Socket("127.0.0.1", port).use { rstClient ->
                rstClient.getOutputStream().write("TRUNCATED".toByteArray())
                rstClient.getOutputStream().flush()
                rstClient.setSoLinger(true, 0)
            }

            // Client 2: sends complete payload with clean EOF — must still succeed in -lk mode!
            val validPayload = "COMPLETE_SECOND_CLIENT".toByteArray()
            val sendDone = RawTcpFileSender().sendStream(
                config = TcpSendConfig("127.0.0.1", port, bindToWifiLan = false),
                totalBytes = validPayload.size.toLong(),
                openInputStream = { ByteArrayInputStream(validPayload) }
            ).toList().filterIsInstance<TransferEvent.Completed>().single()

            val events = recvJob.await()
            assertTrue("Expected Failed event for RST client #1", events.any { it is ReceiveEvent.Failed })
            val completed = events.filterIsInstance<ReceiveEvent.Completed>().single()
            assertEquals(sendDone.sha256Hex, completed.sha256Hex)
            assertArrayEquals(validPayload, goodOut.toByteArray())
        }
    }
}
