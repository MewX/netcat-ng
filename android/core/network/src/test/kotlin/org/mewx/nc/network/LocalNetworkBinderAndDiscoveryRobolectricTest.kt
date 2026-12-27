package org.mewx.nc.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.LinkProperties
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.engine.SocketProvider
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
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

            // Clear active network -> falls back cleanly
            shadowCm.setNetworkCapabilities(activeNet, null)
            binder.refreshFromActiveNetwork()
        } finally {
            binder.close()
        }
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
