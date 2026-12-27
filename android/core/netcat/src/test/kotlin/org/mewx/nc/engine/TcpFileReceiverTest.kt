package org.mewx.nc.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.random.Random

class TcpFileReceiverTest {

    @Test
    fun rejectsPrivilegedPortsByDefault() {
        assertThrows(IllegalArgumentException::class.java) {
            TcpReceiveConfig(port = 80, allowPrivilegedPort = false)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TcpReceiveConfig(port = 1023, allowPrivilegedPort = false)
        }
    }

    @Test
    fun receivesOneMiBFromRawTcpFileSenderWithMatchingSha256() = runBlocking {
        val payload = Random(99).nextBytes(1024 * 1024)
        val outBuf = ByteArrayOutputStream()
        val portReady = CompletableDeferred<Int>()

        val receiver = TcpFileReceiver()
        val recvJob = async(Dispatchers.IO) {
            val collected = mutableListOf<ReceiveEvent>()
            receiver.receiveSingleFile(
                config = TcpReceiveConfig(port = 0, allowEphemeralZero = true),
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
            config = TcpSendConfig("127.0.0.1", boundPort, readReplyTimeoutMs = 0, bindToWifiLan = false),
            totalBytes = payload.size.toLong(),
            openInputStream = { ByteArrayInputStream(payload) }
        ).toList()

        val recvEvents = recvJob.await()
        val sendDone = sendEvents.filterIsInstance<TransferEvent.Completed>().single()
        val recvDone = recvEvents.filterIsInstance<ReceiveEvent.Completed>().single()

        assertArrayEquals(payload, outBuf.toByteArray())
        assertEquals(sendDone.sha256Hex, recvDone.sha256Hex)
        assertEquals(payload.size.toLong(), recvDone.bytesReceived)
    }
}
