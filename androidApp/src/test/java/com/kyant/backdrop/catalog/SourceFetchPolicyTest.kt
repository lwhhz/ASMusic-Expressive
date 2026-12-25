package com.kyant.backdrop.catalog

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceFetchPolicyTest {
    @Test
    fun privateAndReservedIpv4AreBlocked() {
        val blocked =
            listOf(
                "0.0.0.0",
                "10.0.0.1",
                "100.64.0.1",
                "100.127.255.254",
                "127.0.0.1",
                "169.254.1.1",
                "172.16.0.1",
                "172.31.255.254",
                "192.0.0.1",
                "192.168.1.1",
                "198.18.0.1",
                "198.19.255.254",
                "224.0.0.1",
                "255.255.255.255",
            )
        blocked.forEach { ip -> assertTrue("$ip should be blocked", SourceFetchPolicy.isBlockedAddress(ip)) }
        val publicIps = listOf("1.1.1.1", "8.8.8.8", "100.63.255.255", "100.128.0.1", "172.15.255.255", "172.32.0.1", "223.5.5.5")
        publicIps.forEach { ip -> assertFalse("$ip should be allowed", SourceFetchPolicy.isBlockedAddress(ip)) }
    }

    @Test
    fun privateAndMappedIpv6AreBlocked() {
        val blocked =
            listOf(
                "::",
                "::1",
                "fe80::1",
                "fc00::1",
                "fd12:3456:789a::1",
                "ff02::1",
                "2001:db8::1",
                "::ffff:127.0.0.1",
                "::ffff:7f00:1",
                "0:0:0:0:0:ffff:127.0.0.1",
                "0:0:0:0:0:ffff:7f00:1",
                "::ffff:10.0.0.1",
                "64:ff9b::127.0.0.1",
                "64:ff9b:1::1",
                "fe80::1%wlan0",
            )
        blocked.forEach { ip -> assertTrue("$ip should be blocked", SourceFetchPolicy.isBlockedAddress(ip)) }
        val publicIps = listOf("2606:4700:4700::1111", "2400:3200::1", "::ffff:8.8.8.8")
        publicIps.forEach { ip -> assertFalse("$ip should be allowed", SourceFetchPolicy.isBlockedAddress(ip)) }
    }

    @Test
    fun localHostnamesAreBlocked() {
        val blocked = listOf("localhost", "LOCALHOST.", "a.localhost", "printer.local", "api.internal", "router.home.arpa")
        blocked.forEach { host -> assertTrue("$host should be blocked", SourceFetchPolicy.isBlockedHostname(host)) }
        val allowed = listOf("api.example.com", "cdn.example.com.", "notlocalhost.com")
        allowed.forEach { host -> assertFalse("$host should be allowed", SourceFetchPolicy.isBlockedHostname(host)) }
    }

    @Test
    fun headerAndMethodValidationRejectsInjection() {
        assertTrue(SourceFetchPolicy.isValidMethod("POST"))
        assertFalse(SourceFetchPolicy.isValidMethod("GET / HTTP/1.1"))
        assertTrue(SourceFetchPolicy.isValidHeaderName("Content-Type"))
        assertFalse(SourceFetchPolicy.isValidHeaderName("Bad Header"))
        assertFalse(SourceFetchPolicy.isValidHeaderName("x\r\ny"))
    }
}
