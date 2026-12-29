package com.pulsedns.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsServerValidationTest {

    @Test
    fun validatesHttpsDohUrls() {
        assertNull(DnsUrlValidator.validateDohUrl("https://cloudflare-dns.com/dns-query"))
        assertNull(DnsUrlValidator.validateDohUrl("https://dns.google/dns-query"))
        assertNull(DnsUrlValidator.validateDohUrl("https://dns.nextdns.io/a1b2c3"))

        assertNotNull(DnsUrlValidator.validateDohUrl(""))
        assertNotNull(DnsUrlValidator.validateDohUrl("http://cloudflare-dns.com/dns-query"))
        assertNotNull(DnsUrlValidator.validateDohUrl("https://localhost/dns-query"))
        assertNotNull(DnsUrlValidator.validateDohUrl("https://dns.google/dns query"))
    }

    @Test
    fun parsesAndValidatesBootstrapIps() {
        val empty = DnsUrlValidator.parseBootstrapIps("   ")
        assertTrue(empty.isSuccess)
        assertTrue(empty.getOrThrow().isEmpty())

        val valid = DnsUrlValidator.parseBootstrapIps("1.1.1.1, 1.0.0.1, 2606:4700:4700::1111")
        assertTrue(valid.isSuccess)
        assertEquals(listOf("1.1.1.1", "1.0.0.1", "2606:4700:4700::1111"), valid.getOrThrow())

        val invalid = DnsUrlValidator.parseBootstrapIps("1.1.1.1, not-an-ip")
        assertTrue(invalid.isFailure)
    }

    @Test
    fun presetServersAreValid() {
        assertTrue(DnsPresetServers.presets.size >= 4)
        for (preset in DnsPresetServers.presets) {
            assertNull("Invalid preset URL: ${preset.dohUrl}", DnsUrlValidator.validateDohUrl(preset.dohUrl))
            assertTrue("Preset ${preset.name} should have bootstrap IPs", preset.bootstrapIps.isNotEmpty())
            for (ip in preset.bootstrapIps) {
                assertTrue("Invalid bootstrap IP $ip on ${preset.name}", DnsUrlValidator.isValidIpLiteral(ip))
            }
        }
    }
}
