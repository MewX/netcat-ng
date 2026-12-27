package org.mewx.nc.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mewx.nc.AppContainer
import org.mewx.nc.CachedTargetProbe
import org.mewx.nc.data.db.EndpointEntity

class TargetEndpointComponentsTest {

    @Test
    fun extractsIpv4LastOctetOrHostnameBadgeCleanly() {
        assertEquals("131", extractEndpointBadgeText("192.168.86.131", 9021))
        assertEquals("1", extractEndpointBadgeText("127.0.0.1", 9021))
        assertEquals("254", extractEndpointBadgeText(" 10.0.0.254 ", 9021))
        assertEquals("LAB", extractEndpointBadgeText("lab-box.local", 9021))
        assertEquals("021", extractEndpointBadgeText(":::", 9021))
    }

    @Test
    fun formatsEndpointTitleWithoutDuplicatingRawHostPort() {
        assertEquals(
            "Lab Device (192.168.86.131:9021)",
            formatEndpointTitle("Lab Device", "192.168.86.131", 9021)
        )
        assertEquals(
            "192.168.86.131:9021",
            formatEndpointTitle("192.168.86.131:9021", "192.168.86.131", 9021)
        )
        assertEquals(
            "192.168.86.131:9021",
            formatEndpointTitle("192.168.86.131", "192.168.86.131", 9021)
        )
        assertEquals(
            "192.168.86.131:9021",
            formatEndpointTitle("   ", "192.168.86.131", 9021)
        )
    }

    @Test
    fun probeCacheKeyAndTtlPreventFlashOnTabReturn() {
        val ep = EndpointEntity(id = "ep-1", name = "PS5", host = "192.168.86.131", port = 9021, bindToWifiLan = true)
        val key = AppContainer.endpointProbeKey(ep)
        assertEquals("ep-1|192.168.86.131|9021|true", key)

        val now = 100_000L
        assertTrue(AppContainer.shouldRunImmediateBackgroundProbe(null, now))
        val fresh = CachedTargetProbe(key, TargetProbeStatus.Connected(5L), checkedAtMs = now - 3_000L)
        assertFalse(AppContainer.shouldRunImmediateBackgroundProbe(fresh, now))
        val stale = CachedTargetProbe(key, TargetProbeStatus.Connected(5L), checkedAtMs = now - AppContainer.PROBE_CACHE_TTL_MS)
        assertTrue(AppContainer.shouldRunImmediateBackgroundProbe(stale, now))
    }
}
