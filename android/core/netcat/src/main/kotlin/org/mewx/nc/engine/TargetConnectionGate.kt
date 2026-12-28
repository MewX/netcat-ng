package org.mewx.nc.engine

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Coordinates strict single-flight TCP access per `(host, port)` across transfers, flows,
 * reachability probes, and LAN scans.
 *
 * Why this exists:
 * Single-threaded raw TCP listeners (such as embedded firmware loaders and console ELF loaders on
 * port 9021) serve one connection at a time. Overlapping a background reachability probe or a
 * double-tapped send with an active stream—or probing right while a newly spawned payload is
 * initializing—can wedge the listener or cause unpredictable peer behavior.
 */
class TargetConnectionGate(
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    private val targetMutexes = ConcurrentHashMap<String, Mutex>()
    private val activeCounts = ConcurrentHashMap<String, AtomicInteger>()
    private val settlingUntilMs = ConcurrentHashMap<String, Long>()

    private fun mutexFor(key: String): Mutex = targetMutexes.computeIfAbsent(key) { Mutex() }

    private fun activeCounterFor(key: String): AtomicInteger =
        activeCounts.computeIfAbsent(key) { AtomicInteger(0) }

    /**
     * Runs a transfer/stream operation exclusively for `(host, port)`. No concurrent send or
     * reachability probe may touch the same `(host, port)` while [block] executes.
     */
    suspend fun <T> withExclusiveTarget(
        host: String,
        port: Int,
        settleAfterMs: Long = 0L,
        block: suspend () -> T
    ): T {
        val key = targetKey(host, port)
        val mutex = mutexFor(key)
        val counter = activeCounterFor(key)
        return mutex.withLock {
            counter.incrementAndGet()
            try {
                block()
            } finally {
                counter.decrementAndGet()
                if (settleAfterMs > 0L) {
                    markSettling(host, port, settleAfterMs)
                }
            }
        }
    }

    /**
     * Serializes a lightweight probe against active transfers and other probes for `(host, port)`.
     */
    suspend fun <T> withProbePermit(
        host: String,
        port: Int,
        block: suspend () -> T
    ): T {
        val key = targetKey(host, port)
        return mutexFor(key).withLock { block() }
    }

    fun markSettling(
        host: String,
        port: Int,
        durationMs: Long = DEFAULT_SETTLE_WINDOW_MS
    ) {
        if (durationMs <= 0L) return
        val key = targetKey(host, port)
        val until = nowMs() + durationMs
        settlingUntilMs.merge(key, until) { old, next -> maxOf(old, next) }
    }

    fun clearSettle(host: String, port: Int) {
        settlingUntilMs.remove(targetKey(host, port))
    }

    fun isTargetBusy(host: String, port: Int): Boolean {
        val key = targetKey(host, port)
        return (activeCounts[key]?.get() ?: 0) > 0
    }

    fun remainingSettleMs(host: String, port: Int): Long {
        val key = targetKey(host, port)
        val until = settlingUntilMs[key] ?: return 0L
        val remaining = until - nowMs()
        if (remaining <= 0L) {
            settlingUntilMs.remove(key, until)
            return 0L
        }
        return remaining
    }

    fun isTargetBusyOrSettling(host: String, port: Int): Boolean =
        isTargetBusy(host, port) || remainingSettleMs(host, port) > 0L

    companion object {
        const val DEFAULT_SETTLE_WINDOW_MS: Long = 15_000L

        fun targetKey(host: String, port: Int): String =
            "${host.trim().lowercase(Locale.ROOT)}:$port"
    }
}
