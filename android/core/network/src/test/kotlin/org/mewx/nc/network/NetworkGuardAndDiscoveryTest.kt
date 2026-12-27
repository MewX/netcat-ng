package org.mewx.nc.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mewx.nc.engine.ProbeResult
import java.net.InetAddress
import java.net.ServerSocket

class NetworkGuardAndDiscoveryTest {

    @Test
    fun android17PermissionRequirementAndTimeoutDiagnostic() {
        assertFalse(LocalNetworkPermissionGuard.requiresRuntimePermission(sdkInt = 36))
        assertTrue(LocalNetworkPermissionGuard.requiresRuntimePermission(sdkInt = 37))

        assertNull(LocalNetworkPermissionGuard.buildTimeoutDiagnostic("192.168.1.50", isLocalNetworkGranted = true, sdkInt = 37))
        assertNull(LocalNetworkPermissionGuard.buildTimeoutDiagnostic("8.8.8.8", isLocalNetworkGranted = false, sdkInt = 37))
        assertNull(LocalNetworkPermissionGuard.buildTimeoutDiagnostic("192.168.1.50", isLocalNetworkGranted = false, sdkInt = 36))

        val hint = LocalNetworkPermissionGuard.buildTimeoutDiagnostic("192.168.1.50", isLocalNetworkGranted = false, sdkInt = 37)
        assertNotNull(hint)
        assertTrue(hint!!.contains("Android 17"))
    }

    @Test
    fun discoveryRefusesPublicSubnetAndPingsLoopbackEndpoint() = runBlocking {
        val engine = LanDiscoveryEngine()
        val publicScan = engine.scanSinglePortOnPrivateSlash24("8.8.8.8", port = 80).toList()
        assertEquals(1, publicScan.size)
        assertTrue(publicScan.first().isFinished)
        assertEquals(0, publicScan.first().totalCount)

        val ss = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val port = ss.localPort
        val job = async(Dispatchers.IO) { ss.use { runCatching { it.accept().close() } } }
        val result = engine.pingEndpoint("127.0.0.1", port, timeoutMs = 1_000)
        job.await()
        assertTrue(result is ProbeResult.Reachable)
    }
}
