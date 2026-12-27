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
    fun detectsPrivateHostnamesAndIpv6Ula() {
        assertTrue(PrivateLanSubnet.isPrivateLanHost("nas.local"))
        assertTrue(PrivateLanSubnet.isPrivateLanHost("router.lan"))
        assertTrue(PrivateLanSubnet.isPrivateLanHost("127.0.0.1"))
        assertTrue(PrivateLanSubnet.isPrivateLanHost("fe80::1"))
        assertTrue(PrivateLanSubnet.isPrivateLanHost("fd12:3456:789a::1"))

        assertFalse(PrivateLanSubnet.isPrivateLanHost("github.com"))
        assertFalse(PrivateLanSubnet.isPrivateLanHost("140.82.114.4"))
    }
}
