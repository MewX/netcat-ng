package org.mewx.nc.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.mewx.nc.engine.DefaultSocketProvider
import org.mewx.nc.engine.ProbeResult
import org.mewx.nc.engine.RawTcpFileSender
import org.mewx.nc.engine.SocketProvider
import org.mewx.nc.engine.TargetConnectionGate
import java.io.Closeable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

enum class DiscoverySource {
    MDNS,
    SINGLE_PORT_PROBE
}

data class DiscoveredLanHost(
    val ip: String,
    val port: Int,
    val displayName: String,
    val source: DiscoverySource,
    val rttMs: Long? = null,
    val serviceType: String? = null
)

data class SubnetScanProgress(
    val scannedCount: Int,
    val totalCount: Int,
    val foundHosts: List<DiscoveredLanHost>,
    val isFinished: Boolean = false
)

/**
 * Policy-compliant LAN discovery engine (ZERO Location permission):
 * 1. mDNS / DNS-SD via Android [NsdManager] (plus optional `_netcat-ng._tcp` advertisement).
 * 2. Strictly RFC1918-scoped `/24` single-port service probe (never scans public IPs or port ranges).
 */
class LanDiscoveryEngine(
    private val socketProvider: SocketProvider = DefaultSocketProvider,
    private val maxConcurrency: Int = 16,
    private val targetGate: TargetConnectionGate = TargetConnectionGate()
) {
    private val sender = RawTcpFileSender(socketProvider, targetGate)

    suspend fun pingEndpoint(
        host: String,
        port: Int,
        timeoutMs: Int = 1_500,
        bindToWifiLan: Boolean = true
    ): ProbeResult {
        if (targetGate.isTargetBusy(host, port)) {
            return ProbeResult.Unreachable("Transfer in progress")
        }
        return sender.probePort(host = host, port = port, timeoutMs = timeoutMs, bindToWifiLan = bindToWifiLan)
    }

    fun scanSinglePortOnPrivateSlash24(
        localIpv4: String,
        port: Int,
        timeoutMs: Int = 380
    ): Flow<SubnetScanProgress> = flow {
        require(port in 1..65535) { "Port must be between 1 and 65535" }
        val peers = PrivateLanSubnet.deriveScopedSlash24Peers(localIpv4)
        if (peers.isEmpty()) {
            emit(SubnetScanProgress(0, 0, emptyList(), isFinished = true))
            return@flow
        }

        val total = peers.size
        val completed = AtomicInteger(0)
        val found = mutableListOf<DiscoveredLanHost>()
        emit(SubnetScanProgress(0, total, emptyList(), isFinished = false))

        val semaphore = Semaphore(maxConcurrency.coerceIn(4, 32))
        // Process in modest batches of 16 so home routers and embedded TCP stacks aren't flooded
        for (chunk in peers.chunked(16)) {
            val hits = coroutineScope {
                chunk.map { ip ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            if (targetGate.isTargetBusyOrSettling(ip, port)) {
                                completed.incrementAndGet()
                                return@withPermit null
                            }
                            val result = sender.probePort(ip, port, timeoutMs, bindToWifiLan = true)
                            completed.incrementAndGet()
                            if (result is ProbeResult.Reachable) {
                                DiscoveredLanHost(
                                    ip = ip,
                                    port = port,
                                    displayName = ip,
                                    source = DiscoverySource.SINGLE_PORT_PROBE,
                                    rttMs = result.rttMs
                                )
                            } else {
                                null
                            }
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            found += hits
            val currentCompleted = completed.get()
            if (currentCompleted < total) {
                val sorted = found.sortedBy { it.rttMs ?: Long.MAX_VALUE }
                emit(SubnetScanProgress(currentCompleted, total, sorted, isFinished = false))
            }
        }

        emit(
            SubnetScanProgress(
                scannedCount = total,
                totalCount = total,
                foundHosts = found.sortedBy { it.rttMs ?: Long.MAX_VALUE },
                isFinished = true
            )
        )
    }.flowOn(Dispatchers.IO)

    fun discoverMdnsServices(
        context: Context,
        serviceTypes: List<String> = DEFAULT_MDNS_SERVICES
    ): Flow<List<DiscoveredLanHost>> = channelFlow {
        val appCtx = context.applicationContext
        val nsdManager = appCtx.getSystemService(NsdManager::class.java)
        val wifiManager = appCtx.getSystemService(WifiManager::class.java)
        val multicastLock = runCatching {
            wifiManager?.createMulticastLock("netcat-ng-mdns")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        val executor = Executors.newSingleThreadExecutor()
        val foundMap = linkedMapOf<String, DiscoveredLanHost>()
        val activeListeners = mutableListOf<NsdManager.DiscoveryListener>()
        // Trap: NsdManager invokes onServiceFound on binder threads across multiple listeners while
        // awaitClose iterates activeInfoCallbacks on the collector thread. Guard both with callbacksLock
        // + closed flag so a ConcurrentModificationException never leaks multicastLock or executor.
        val callbacksLock = Any()
        val activeInfoCallbacks = mutableListOf<Any>()
        val closed = AtomicBoolean(false)

        // Trap (API 24-33): Android NsdManager rejects overlapping resolveService() calls with
        // FAILURE_ALREADY_ACTIVE (3). Serialize legacy resolveService() requests through a queue.
        val resolveQueue = ArrayDeque<Pair<NsdServiceInfo, String>>()
        var resolveInFlight = false

        fun emitSnapshot() {
            if (closed.get()) return
            synchronized(foundMap) {
                trySend(foundMap.values.toList())
            }
        }

        fun recordResolved(name: String, host: String, port: Int, type: String): String? {
            val cleanHost = host.substringBefore('%').trim()
            if (cleanHost.isBlank() || port <= 0) return null
            val normalizedType = type.trimEnd('.')
            val key = "$cleanHost:$port:$normalizedType"
            synchronized(foundMap) {
                foundMap[key] = DiscoveredLanHost(
                    ip = cleanHost,
                    port = port,
                    displayName = name.ifBlank { cleanHost },
                    source = DiscoverySource.MDNS,
                    serviceType = normalizedType
                )
            }
            emitSnapshot()
            return key
        }

        fun removeByNameAndType(name: String?, type: String?) {
            val targetName = name?.trim().orEmpty()
            if (targetName.isEmpty()) return
            val targetType = type?.trimEnd('.')
            val changed = synchronized(foundMap) {
                val before = foundMap.size
                foundMap.entries.removeIf { (_, host) ->
                    host.displayName == targetName &&
                        (targetType.isNullOrBlank() || host.serviceType == targetType)
                }
                foundMap.size != before
            }
            if (changed) emitSnapshot()
        }

        fun pumpLegacyResolveQueue() {
            val next = synchronized(callbacksLock) {
                if (closed.get() || resolveInFlight || resolveQueue.isEmpty()) return
                resolveInFlight = true
                resolveQueue.removeFirst()
            }
            val (svcInfo, fallbackType) = next
            @Suppress("DEPRECATION")
            val started = runCatching {
                nsdManager.resolveService(
                    svcInfo,
                    object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo?, errorCode: Int) {
                            synchronized(callbacksLock) { resolveInFlight = false }
                            pumpLegacyResolveQueue()
                        }

                        override fun onServiceResolved(info: NsdServiceInfo) {
                            @Suppress("DEPRECATION")
                            val ip = info.host?.hostAddress
                            if (ip != null && !closed.get()) {
                                recordResolved(info.serviceName, ip, info.port, info.serviceType ?: fallbackType)
                            }
                            synchronized(callbacksLock) { resolveInFlight = false }
                            pumpLegacyResolveQueue()
                        }
                    }
                )
            }.isSuccess
            if (!started) {
                synchronized(callbacksLock) { resolveInFlight = false }
                pumpLegacyResolveQueue()
            }
        }

        for (serviceType in serviceTypes) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onStartDiscoveryFailed(sType: String?, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(sType: String?, errorCode: Int) = Unit
                override fun onDiscoveryStarted(regType: String?) = Unit
                override fun onDiscoveryStopped(sType: String?) = Unit
                override fun onServiceLost(serviceInfo: NsdServiceInfo?) {
                    removeByNameAndType(serviceInfo?.serviceName, serviceInfo?.serviceType ?: serviceType)
                }

                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    if (closed.get()) return
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        var lastRecordedKey: String? = null
                        val cb = object : NsdManager.ServiceInfoCallback {
                            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit
                            override fun onServiceLost() {
                                val k = lastRecordedKey ?: return
                                val removed = synchronized(foundMap) { foundMap.remove(k) != null }
                                if (removed) emitSnapshot()
                            }

                            override fun onServiceInfoCallbackUnregistered() = Unit
                            override fun onServiceUpdated(info: NsdServiceInfo) {
                                if (closed.get()) return
                                val ip = info.hostAddresses.firstOrNull { PrivateLanSubnet.isIpv4SiteLocal(it) }?.hostAddress
                                    ?: info.hostAddresses.firstOrNull()?.hostAddress
                                    ?: return
                                lastRecordedKey = recordResolved(
                                    info.serviceName,
                                    ip,
                                    info.port,
                                    info.serviceType ?: serviceType
                                )
                            }
                        }
                        val shouldRegister = synchronized(callbacksLock) {
                            if (closed.get()) {
                                false
                            } else {
                                activeInfoCallbacks += cb
                                true
                            }
                        }
                        if (shouldRegister) {
                            runCatching { nsdManager.registerServiceInfoCallback(serviceInfo, executor, cb) }
                        }
                    } else {
                        synchronized(callbacksLock) {
                            if (!closed.get()) {
                                resolveQueue.addLast(serviceInfo to serviceType)
                            }
                        }
                        pumpLegacyResolveQueue()
                    }
                }
            }
            activeListeners += listener
            runCatching { nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener) }
        }

        awaitClose {
            closed.set(true)
            val callbacksSnapshot = synchronized(callbacksLock) {
                resolveQueue.clear()
                activeInfoCallbacks.toList().also { activeInfoCallbacks.clear() }
            }
            try {
                for (listener in activeListeners) {
                    runCatching { nsdManager.stopServiceDiscovery(listener) }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    for (cb in callbacksSnapshot) {
                        if (cb is NsdManager.ServiceInfoCallback) {
                            runCatching { nsdManager.unregisterServiceInfoCallback(cb) }
                        }
                    }
                }
            } finally {
                runCatching { executor.shutdownNow() }
                runCatching { if (multicastLock?.isHeld == true) multicastLock.release() }
            }
        }
    }

    fun advertiseNetcatListener(
        context: Context,
        port: Int,
        serviceName: String = "Netcat-NG"
    ): Closeable {
        val nsdManager = context.applicationContext.getSystemService(NsdManager::class.java)
        val info = NsdServiceInfo().apply {
            this.serviceName = serviceName
            this.serviceType = NETCAT_NG_SERVICE_TYPE
            this.port = port
        }
        val regListener = object : NsdManager.RegistrationListener {
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) = Unit
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo?) = Unit
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo?) = Unit
        }
        runCatching { nsdManager.registerService(info, NsdManager.PROTOCOL_DNS_SD, regListener) }
        return Closeable {
            runCatching { nsdManager.unregisterService(regListener) }
        }
    }

    companion object {
        const val NETCAT_NG_SERVICE_TYPE: String = "_netcat-ng._tcp."
        val DEFAULT_MDNS_SERVICES: List<String> = listOf(
            NETCAT_NG_SERVICE_TYPE,
            "_http._tcp.",
            "_ssh._tcp.",
            "_ftp._tcp."
        )
    }
}
