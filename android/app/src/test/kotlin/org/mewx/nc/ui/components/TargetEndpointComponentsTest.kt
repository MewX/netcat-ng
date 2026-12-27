package org.mewx.nc.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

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
}
