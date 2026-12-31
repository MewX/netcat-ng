package org.mewx.nc.network

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.engine.ProbeResult
import org.mewx.nc.engine.SocketProvider
import org.mewx.nc.engine.TargetConnectionGate
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LocalNetworkBinderAndDiscoveryRobolectricTest {

    @Test
    fun localNetworkBinderTracksWifiAndEthernetAndCreatesSockets() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val shadowCm = shadowOf(cm)

        val activeNet = cm.activeNetwork
        assertNotNull(activeNet)

        val wifiCaps = ShadowNetworkCapabilities.newInstance()
        shadowOf(wifiCaps).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        shadowCm.setNetworkCapabilities(activeNet, wifiCaps)

        val linkAddrCtor = LinkAddress::class.java.getDeclaredConstructor(InetAddress::class.java, Int::class.javaPrimitiveType)
        linkAddrCtor.isAccessible = true
        val props = LinkProperties().apply {
            setLinkAddresses(
                listOf(
                    linkAddrCtor.newInstance(InetAddress.getByName("192.168.86.140"), 24),
                    linkAddrCtor.newInstance(InetAddress.getByName("fd00::140"), 64)
                )
            )
        }
        shadowCm.setLinkProperties(activeNet, props)

        val binder = LocalNetworkBinder(context)
        try {
            val status = binder.status.value
            assertTrue(status.isLanConnected)
            assertEquals("Wi-Fi", status.transportLabel)
            assertEquals("192.168.86.140", status.localIpv4)
            assertEquals("192.168.86.0/24", status.subnetCidr)
            assertNotNull(status.localIpv6)
            assertEquals(InetAddress.getByName("fd00::140"), InetAddress.getByName(status.localIpv6))

            // Private LAN host & public host TCP + UDP socket creation both succeed
            binder.createSocket("192.168.86.50", bindToWifiLan = true).use { assertNotNull(it) }
            binder.createSocket("8.8.8.8", bindToWifiLan = true).use { assertNotNull(it) }
            binder.createSocket("192.168.86.50", bindToWifiLan = false).use { assertNotNull(it) }
            binder.createDatagramSocket("192.168.86.50", bindToWifiLan = true).use { assertNotNull(it) }
            binder.createDatagramSocket("8.8.8.8", bindToWifiLan = true).use { assertNotNull(it) }
            binder.createDatagramSocket("192.168.86.50", bindToWifiLan = false).use { assertNotNull(it) }

            // Switch to Ethernet transport
            val ethCaps = ShadowNetworkCapabilities.newInstance()
            shadowOf(ethCaps).addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            shadowCm.setNetworkCapabilities(activeNet, ethCaps)
            binder.refreshFromActiveNetwork()
            assertEquals("Ethernet", binder.status.value.transportLabel)

            // Clear active network -> clears stale status cleanly
            shadowCm.setNetworkCapabilities(activeNet, null)
            binder.refreshFromActiveNetwork()
            assertFalse("Clearing LAN capabilities must mark status offline", binder.status.value.isLanConnected)
            assertEquals("Offline", binder.status.value.transportLabel)
        } finally {
            binder.close()
        }
    }

    @Test
    fun localNetworkBinderExcludesVpnAndFallsBackFromWifiToEthernetOnLoss() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val shadowCm = shadowOf(cm)

        val wifiNet: Network = ShadowNetwork.newInstance(101)
        val ethNet: Network = ShadowNetwork.newInstance(102)
        val vpnOverWifiNet: Network = ShadowNetwork.newInstance(103)

        val wifiCaps = ShadowNetworkCapabilities.newInstance().apply {
            shadowOf(this).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        }
        val ethCaps = ShadowNetworkCapabilities.newInstance().apply {
            shadowOf(this).addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
        }
        val vpnCaps = ShadowNetworkCapabilities.newInstance().apply {
            shadowOf(this).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            shadowOf(this).addTransportType(NetworkCapabilities.TRANSPORT_VPN)
        }

        val linkAddrCtor = LinkAddress::class.java.getDeclaredConstructor(InetAddress::class.java, Int::class.javaPrimitiveType)
        linkAddrCtor.isAccessible = true
        val wifiProps = LinkProperties().apply {
            setLinkAddresses(listOf(linkAddrCtor.newInstance(InetAddress.getByName("192.168.10.20"), 24)))
        }
        val ethProps = LinkProperties().apply {
            setLinkAddresses(listOf(linkAddrCtor.newInstance(InetAddress.getByName("10.0.5.12"), 24)))
        }

        shadowCm.setNetworkCapabilities(wifiNet, wifiCaps)
        shadowCm.setLinkProperties(wifiNet, wifiProps)
        shadowCm.setNetworkCapabilities(ethNet, ethCaps)
        shadowCm.setLinkProperties(ethNet, ethProps)
        shadowCm.setNetworkCapabilities(vpnOverWifiNet, vpnCaps)
        shadowCm.setLinkProperties(vpnOverWifiNet, wifiProps)

        // Ensure initial default network is offline so we drive transitions cleanly via callbacks
        cm.activeNetwork?.let { shadowCm.setNetworkCapabilities(it, null) }

        val binder = LocalNetworkBinder(context)
        try {
            // VPN-over-Wi-Fi must be rejected
            binder.networkCallback.onAvailable(vpnOverWifiNet)
            assertFalse("VPN transport over Wi-Fi must NOT be selected as LAN network", binder.status.value.isLanConnected)

            // Bring up Ethernet, then Wi-Fi
            binder.networkCallback.onAvailable(ethNet)
            assertTrue(binder.status.value.isLanConnected)
            assertEquals("Ethernet", binder.status.value.transportLabel)
            assertEquals("10.0.5.12", binder.status.value.localIpv4)

            binder.networkCallback.onAvailable(wifiNet)
            assertEquals("Wi-Fi", binder.status.value.transportLabel)
            assertEquals("192.168.10.20", binder.status.value.localIpv4)

            // Losing Wi-Fi must fall back to still-active Ethernet instead of going Offline
            binder.networkCallback.onLost(wifiNet)
            assertTrue("Ethernet must remain connected after Wi-Fi loss", binder.status.value.isLanConnected)
            assertEquals("Ethernet", binder.status.value.transportLabel)
            assertEquals("10.0.5.12", binder.status.value.localIpv4)

            // Losing Ethernet goes Offline
            binder.networkCallback.onLost(ethNet)
            assertFalse(binder.status.value.isLanConnected)
        } finally {
            binder.close()
        }
    }

    @Test
    fun permissionGuardChecksApi37GrantAndDenyAndDiagnosticsForIpv6AndMdns() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        // Explicitly test API 37 runtime permission check (previously short-circuited on SDK 35)
        shadowOf(app).denyPermissions(LocalNetworkPermissionGuard.PERMISSION_ACCESS_LOCAL_NETWORK)
        assertFalse(LocalNetworkPermissionGuard.isGranted(app, sdkInt = 37))

        shadowOf(app).grantPermissions(LocalNetworkPermissionGuard.PERMISSION_ACCESS_LOCAL_NETWORK)
        assertTrue(LocalNetworkPermissionGuard.isGranted(app, sdkInt = 37))

        // Diagnostics trigger for private IPv6 and .local hosts on API 37, never for public hosts
        assertNotNull(LocalNetworkPermissionGuard.buildTimeoutDiagnostic("fe80::1", isLocalNetworkGranted = false, sdkInt = 37))
        assertNotNull(LocalNetworkPermissionGuard.buildTimeoutDiagnostic("ps5.local", isLocalNetworkGranted = false, sdkInt = 37))
        assertNull(LocalNetworkPermissionGuard.buildTimeoutDiagnostic("8.8.8.8", isLocalNetworkGranted = false, sdkInt = 37))
    }

    @Test
    fun lanDiscoveryRespectsBusyTargetGateValidatesPortsAndAvoidsDuplicateFinalEmission() = runBlocking {
        val gate = TargetConnectionGate()
        val engine = LanDiscoveryEngine(targetGate = gate)

        // Busy target in gate -> pingEndpoint immediately returns Unreachable("Transfer in progress")
        val release = gate.reserveTargets(listOf("192.168.1.50" to 9021), settleAfterMs = 0L)
        try {
            val res = engine.pingEndpoint("192.168.1.50", 9021)
            assertTrue(res is ProbeResult.Unreachable)
            assertEquals("Transfer in progress", (res as ProbeResult.Unreachable).reason)
        } finally {
            release()
        }

        // Invalid scan ports throw IllegalArgumentException
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { engine.scanSinglePortOnPrivateSlash24("192.168.1.10", 0).toList() }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { engine.scanSinglePortOnPrivateSlash24("192.168.1.10", 65536).toList() }
        }

        // Busy/settling IP is skipped during /24 scan without connecting
        val probedHosts = mutableListOf<String>()
        val recordingProvider = SocketProvider { host, _ ->
            synchronized(probedHosts) { probedHosts += host }
            object : Socket() {
                override fun connect(endpoint: java.net.SocketAddress?, timeout: Int) {
                    throw java.net.ConnectException("fast-refused")
                }
            }
        }
        gate.markSettling("192.168.250.5", 9021, durationMs = 30_000L)
        val sweepEngine = LanDiscoveryEngine(socketProvider = recordingProvider, targetGate = gate)
        val updates = sweepEngine.scanSinglePortOnPrivateSlash24("192.168.250.1", 9021, timeoutMs = 50).toList()

        assertFalse("Settling host must not be probed during /24 sweep", probedHosts.contains("192.168.250.5"))
        // Must not emit two consecutive 253/253 updates (isFinished=false then isFinished=true)
        assertEquals(1, updates.count { it.scannedCount == 253 })
        assertTrue(updates.last().isFinished)
    }

    @Test
    fun lanDiscoveryRejectsPublicSubnetAndHandlesMdnsLifecycle() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = LanDiscoveryEngine(maxConcurrency = 8)

        // Public IPv4 yields finished empty scan immediately (zero packets sent)
        val publicResult = engine.scanSinglePortOnPrivateSlash24("8.8.8.8", 9021, timeoutMs = 50).toList()
        assertEquals(1, publicResult.size)
        assertTrue(publicResult.first().isFinished)
        assertTrue(publicResult.first().foundHosts.isEmpty())

        // mDNS listener advertisement registers & closes cleanly
        val adv = engine.advertiseNetcatListener(context, port = 9021, serviceName = "Netcat-Test")
        adv.close()

        // mDNS discovery starts & cancels cleanly without crashing
        val job = launch {
            engine.discoverMdnsServices(context, listOf(LanDiscoveryEngine.NETCAT_NG_SERVICE_TYPE)).take(1).collect {}
        }
        kotlinx.coroutines.delay(100)
        job.cancel()

        // Permission guard works cleanly on API 35 (< API 37 -> granted) and flags missing permission on API 37
        assertTrue(LocalNetworkPermissionGuard.isGranted(context))
        assertEquals(null, LocalNetworkPermissionGuard.buildTimeoutDiagnostic("192.168.1.50", isLocalNetworkGranted = true, sdkInt = 37))
        assertNotNull(LocalNetworkPermissionGuard.buildTimeoutDiagnostic("192.168.1.50", isLocalNetworkGranted = false, sdkInt = 37))
    }

    @Test
    fun lanDiscoverySweepFindsOpenStubbedPeer() = runBlocking {
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { server ->
            val openPort = server.localPort
            val acceptThread = Thread {
                runCatching { server.accept().close() }
            }.apply { start() }

            // SocketProvider that redirects only 192.168.250.2 to our local loopback ServerSocket
            // and fails fast on all other IPs so the entire /24 finishes in milliseconds!
            val fastProvider = SocketProvider { host, _ ->
                if (host == "192.168.250.2") {
                    object : Socket() {
                        override fun connect(endpoint: java.net.SocketAddress?, timeout: Int) {
                            super.connect(java.net.InetSocketAddress("127.0.0.1", openPort), timeout)
                        }
                    }
                } else {
                    object : Socket() {
                        override fun connect(endpoint: java.net.SocketAddress?, timeout: Int) {
                            throw java.net.ConnectException("fast-refused")
                        }
                    }
                }
            }

            val engine = LanDiscoveryEngine(socketProvider = fastProvider, maxConcurrency = 32)
            val updates = engine.scanSinglePortOnPrivateSlash24("192.168.250.1", openPort, timeoutMs = 200).toList()
            acceptThread.join(1000)

            assertTrue(updates.size >= 2)
            val finalProgress = updates.last()
            assertTrue(finalProgress.isFinished)
            assertEquals(253, finalProgress.totalCount)
            assertEquals(253, finalProgress.scannedCount)
            assertEquals(1, finalProgress.foundHosts.size)
            assertEquals("192.168.250.2", finalProgress.foundHosts.first().ip)
            assertFalse(finalProgress.foundHosts.first().rttMs == null)
        }
    }
}
