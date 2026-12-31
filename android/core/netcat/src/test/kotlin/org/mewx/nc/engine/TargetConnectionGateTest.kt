package org.mewx.nc.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class TargetConnectionGateTest {

    @Test
    fun serializesTransfersAndProbesStrictlyPerTarget() = runBlocking {
        val gate = TargetConnectionGate()
        val concurrent = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val events = mutableListOf<String>()

        val transferEntered = CompletableDeferred<Unit>()
        val releaseTransfer = CompletableDeferred<Unit>()
        val transferJob = async(Dispatchers.Default) {
            gate.withExclusiveTarget("192.168.1.50", 9021, settleAfterMs = 0L) {
                val now = concurrent.incrementAndGet()
                maxConcurrent.accumulateAndGet(now, ::maxOf)
                synchronized(events) { events += "transfer-start" }
                assertTrue(gate.isTargetBusy("192.168.1.50", 9021))
                transferEntered.complete(Unit)
                releaseTransfer.await()
                synchronized(events) { events += "transfer-end" }
                concurrent.decrementAndGet()
            }
        }

        // Wait deterministically until transfer owns the lock, then launch contending probe & transfer
        transferEntered.await()
        val probeJob = async(Dispatchers.Default) {
            gate.withProbePermit("192.168.1.50", 9021) {
                val now = concurrent.incrementAndGet()
                maxConcurrent.accumulateAndGet(now, ::maxOf)
                synchronized(events) { events += "probe" }
                concurrent.decrementAndGet()
            }
        }
        val secondTransferJob = async(Dispatchers.Default) {
            gate.withExclusiveTarget("192.168.1.50", 9021) {
                val now = concurrent.incrementAndGet()
                maxConcurrent.accumulateAndGet(now, ::maxOf)
                synchronized(events) { events += "second-transfer" }
                concurrent.decrementAndGet()
            }
        }
        // Brief yield so contenders queue on the mutex before releasing the first holder
        delay(20L)
        releaseTransfer.complete(Unit)

        awaitAll(transferJob, probeJob, secondTransferJob)

        assertEquals(1, maxConcurrent.get())
        assertFalse(gate.isTargetBusy("192.168.1.50", 9021))
        assertEquals("transfer-start", events[0])
        assertEquals("transfer-end", events[1])
    }

    @Test
    fun tracksSettleWindowAndExpiresCleanly() = runBlocking {
        var fakeClock = 1_000L
        val gate = TargetConnectionGate(nowMs = { fakeClock })

        assertFalse(gate.isTargetBusyOrSettling("192.168.86.131", 9021))
        assertEquals(0L, gate.remainingSettleMs("192.168.86.131", 9021))

        gate.withExclusiveTarget("192.168.86.131", 9021, settleAfterMs = 15_000L) {
            assertTrue(gate.isTargetBusy("192.168.86.131", 9021))
            assertTrue(gate.isTargetBusyOrSettling("192.168.86.131", 9021))
        }

        assertFalse(gate.isTargetBusy("192.168.86.131", 9021))
        assertTrue(gate.isTargetBusyOrSettling("192.168.86.131", 9021))
        assertEquals(15_000L, gate.remainingSettleMs("192.168.86.131", 9021))

        // Different port on same host is NOT blocked
        assertFalse(gate.isTargetBusyOrSettling("192.168.86.131", 9020))

        fakeClock += 10_000L
        assertEquals(5_000L, gate.remainingSettleMs("192.168.86.131", 9021))

        fakeClock += 5_000L
        assertFalse(gate.isTargetBusyOrSettling("192.168.86.131", 9021))
        assertEquals(0L, gate.remainingSettleMs("192.168.86.131", 9021))

        gate.markSettling("192.168.86.131", 9021, 5_000L)
        assertTrue(gate.isTargetBusyOrSettling("192.168.86.131", 9021))
        gate.clearSettle("192.168.86.131", 9021)
        assertFalse(gate.isTargetBusyOrSettling("192.168.86.131", 9021))
    }

    @Test
    fun reserveTargetsKeepsBusyAcrossNestedExclusiveCallsAndNormalizesIpv6Keys() = runBlocking {
        var fakeClock = 10_000L
        val gate = TargetConnectionGate(nowMs = { fakeClock })

        val release = gate.reserveTargets(listOf("[::1]" to 9021, "::1" to 9021), settleAfterMs = 5_000L)
        assertTrue(gate.isTargetBusy("::1", 9021))
        assertTrue(gate.isTargetBusy("[::1]", 9021))

        // Inner exclusive send on the same target must not deadlock with the outer reservation
        gate.withExclusiveTarget("::1", 9021) {
            assertTrue(gate.isTargetBusy("::1", 9021))
        }
        // Still busy after inner step exits (e.g. during Flow Delay step)
        assertTrue(gate.isTargetBusy("::1", 9021))

        // Release is idempotent and arms the settle window
        release()
        release()
        assertFalse(gate.isTargetBusy("::1", 9021))
        assertTrue(gate.isTargetBusyOrSettling("[::1]", 9021))
        assertEquals(5_000L, gate.remainingSettleMs("::1", 9021))

        // Probe-closed tracking window expires cleanly
        gate.recordProbeClosed("192.168.86.131", 9021)
        assertTrue(gate.wasRecentlyProbed("192.168.86.131", 9021, windowMs = 6_000L))
        fakeClock += 6_001L
        assertFalse(gate.wasRecentlyProbed("192.168.86.131", 9021, windowMs = 6_000L))
    }

    @Test
    fun withTargetReservationReleasesOnExceptionAndSettleWindowIsMonotonic() = runBlocking<Unit> {
        var fakeClock = 5_000L
        val gate = TargetConnectionGate(nowMs = { fakeClock })

        // Exception inside withTargetReservation must still release busy count
        val thrown = runCatching {
            gate.withTargetReservation(listOf("10.0.0.5" to 9021), settleAfterMs = 2_000L) {
                assertTrue(gate.isTargetBusy("10.0.0.5", 9021))
                error("boom")
            }
        }.exceptionOrNull()
        assertEquals("boom", thrown?.message)
        assertFalse(gate.isTargetBusy("10.0.0.5", 9021))
        assertEquals(2_000L, gate.remainingSettleMs("10.0.0.5", 9021))

        // Shorter markSettling must NOT shorten an existing longer settle window
        gate.markSettling("10.0.0.5", 9021, durationMs = 10_000L)
        gate.markSettling("10.0.0.5", 9021, durationMs = 1_000L)
        assertEquals(10_000L, gate.remainingSettleMs("10.0.0.5", 9021))

        // Non-positive settle/window values are safe no-ops
        gate.markSettling("10.0.0.6", 9021, durationMs = 0L)
        assertFalse(gate.isTargetBusyOrSettling("10.0.0.6", 9021))
        gate.recordProbeClosed("10.0.0.6", 9021)
        assertFalse(gate.wasRecentlyProbed("10.0.0.6", 9021, windowMs = 0L))
    }
}
