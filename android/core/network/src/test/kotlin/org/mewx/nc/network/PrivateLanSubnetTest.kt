package org.mewx.nc.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateLanSubnetTest {

    @Test
    fun classifiesRfc1918AndRejectsPublicIps() {
        assertTrue(PrivateLanSubnet.isRfc1918Ipv4("192.168.1.50"))
        assertTrue(PrivateLanSubnet.isRfc1918Ipv4("10.0.0.1"))
        assertTrue(PrivateLanSubnet.isRfc1918Ipv4("172.16.5.2"))
        assertTrue(PrivateLanSubnet.isRfc1918Ipv4("172.31.255.254"))

        assertFalse(PrivateLanSubnet.isRfc1918Ipv4("8.8.8.8"))
        assertFalse(PrivateLanSubnet.isRfc1918Ipv4("1.1.1.1"))
        assertFalse(PrivateLanSubnet.isRfc1918Ipv4("172.15.0.1"))
        assertFalse(PrivateLanSubnet.isRfc1918Ipv4("172.32.0.1"))
        assertFalse(PrivateLanSubnet.isRfc1918Ipv4("192.169.1.1"))
    }

    @Test
    fun derivesExactly253PeersForPrivateSlash24AndBlocksPublicRanges() {
        val peers = PrivateLanSubnet.deriveScopedSlash24Peers("192.168.50.24")
        assertEquals(253, peers.size)
        assertFalse(peers.contains("192.168.50.24"))
        assertFalse(peers.contains("192.168.50.0"))
        assertFalse(peers.contains("192.168.50.255"))
        assertTrue(peers.contains("192.168.50.1"))
        assertTrue(peers.contains("192.168.50.254"))

        assertEquals("192.168.50.0/24", PrivateLanSubnet.formatSlash24Cidr("192.168.50.24"))
        assertTrue(PrivateLanSubnet.deriveScopedSlash24Peers("8.8.8.8").isEmpty())
        assertNull(PrivateLanSubnet.formatSlash24Cidr("8.8.8.8"))
    }

    @Test
    fun detectsPrivateHostnamesIpv6VariantsMappedIpv4AndRejectsNonIpWithColon() {
        val privateHosts = listOf(
            "nas.local",
            "router.lan",
            "printer.home",
            "box.home.arpa",
            "svc.internal",
            "localhost",
            "127.0.0.1",
            "169.254.10.20",
            "fe80::1",
            "[fe80::1]",
            "fe80::1%wlan0",
            "fc00::1",
            "fd12:3456:789a::1",
            "::1",
            "::ffff:192.168.1.10",
            "::ffff:10.0.0.5",
            "::ffff:127.0.0.1"
        )
        for (h in privateHosts) {
            assertTrue("Expected '$h' to be classified as private LAN host", PrivateLanSubnet.isPrivateLanHost(h))
        }

        val nonPrivateHosts = listOf(
            "",
            "   ",
            "github.com",
            "140.82.114.4",
            "2001:4860:4860::8888",
            "fe00::1",
            "::ffff:8.8.8.8",
            "192.168.1.256",
            "192.168.1",
            // Must reject host:port immediately without performing a DNS lookup
            "example.com:9021",
            "192.168.1.50:9021"
        )
        for (h in nonPrivateHosts) {
            assertFalse("Expected '$h' NOT to be classified as private LAN host", PrivateLanSubnet.isPrivateLanHost(h))
        }

        // isIpv4SiteLocal helper + .0/.255 slash24 peer boundary (254 peers when local is .0 or .255)
        assertTrue(PrivateLanSubnet.isIpv4SiteLocal(java.net.InetAddress.getByName("192.168.1.50")))
        assertFalse(PrivateLanSubnet.isIpv4SiteLocal(java.net.InetAddress.getByName("127.0.0.1")))
        assertFalse(PrivateLanSubnet.isIpv4SiteLocal(java.net.InetAddress.getByName("8.8.8.8")))
        assertFalse(PrivateLanSubnet.isIpv4SiteLocal(java.net.InetAddress.getByName("fe80::1")))
        assertEquals(254, PrivateLanSubnet.deriveScopedSlash24Peers("192.168.1.0").size)
        assertEquals(254, PrivateLanSubnet.deriveScopedSlash24Peers("192.168.1.255").size)
    }
}
