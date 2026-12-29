package com.pulsedns.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WireGuardConfigHelperTest {

    // Valid 32-byte base64 test keys (synthetic dummy bytes, not real credentials)
    private val dummyPrivateKey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
    private val dummyPublicKey = "AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE="

    @Test
    fun parsesValidProtonStyleWireGuardConfig() {
        val sampleConfig = """
            # Proton VPN Free sample
            [Interface]
            PrivateKey = $dummyPrivateKey
            Address = 10.2.0.2/32
            DNS = 10.2.0.1

            [Peer]
            PublicKey = $dummyPublicKey
            AllowedIPs = 0.0.0.0/0, ::/0
            Endpoint = 185.159.157.1:51820
        """.trimIndent()

        val result = WireGuardConfigHelper.parseAndValidate(
            rawConfig = sampleConfig,
            fallbackName = "NL-FREE-1.conf"
        )
        assertTrue(result.isSuccess)
        val parsed = result.getOrThrow()
        assertEquals("NL-FREE-1", parsed.suggestedName)
        assertEquals("185.159.157.1:51820", parsed.endpoint)
        assertEquals("10.2.0.2/32", parsed.address)
        assertEquals("10.2.0.1", parsed.dns)
        assertTrue(parsed.normalizedConfig.contains("PrivateKey = $dummyPrivateKey"))
        assertTrue(parsed.normalizedConfig.contains("Endpoint = 185.159.157.1:51820"))
    }

    @Test
    fun fillsDefaultDnsAndAllowedIpsWhenOmitted() {
        val minimalConfig = """
            [Interface]
            PrivateKey = $dummyPrivateKey
            Address = 10.66.66.2/32

            [Peer]
            PublicKey = $dummyPublicKey
            Endpoint = vpn.example.com:51820
        """.trimIndent()

        val result = WireGuardConfigHelper.parseAndValidate(minimalConfig)
        assertTrue(result.isSuccess)
        val parsed = result.getOrThrow()
        assertEquals("WG • vpn.example.com", parsed.suggestedName)
        assertEquals("1.1.1.1, 1.0.0.1", parsed.dns)
        assertTrue(parsed.normalizedConfig.contains("DNS = 1.1.1.1, 1.0.0.1"))
        assertTrue(parsed.normalizedConfig.contains("AllowedIPs = 0.0.0.0/0, ::/0"))
    }

    @Test
    fun rejectsMalformedConfigsAndKeys() {
        assertFalse(WireGuardConfigHelper.isValidWireGuardKey("too-short"))
        assertTrue(WireGuardConfigHelper.isValidWireGuardKey(dummyPrivateKey))

        val missingPeer = """
            [Interface]
            PrivateKey = $dummyPrivateKey
            Address = 10.0.0.2/32
        """.trimIndent()
        assertTrue(WireGuardConfigHelper.parseAndValidate(missingPeer).isFailure)

        val badKey = """
            [Interface]
            PrivateKey = not-a-valid-key
            Address = 10.0.0.2/32

            [Peer]
            PublicKey = $dummyPublicKey
            Endpoint = 1.2.3.4:51820
        """.trimIndent()
        assertTrue(WireGuardConfigHelper.parseAndValidate(badKey).isFailure)
    }

    @Test
    fun formatsTrafficByteCounts() {
        assertEquals("512 B", WireGuardConfigHelper.formatBytes(512))
        assertEquals("2.0 KB", WireGuardConfigHelper.formatBytes(2048))
        assertEquals("1.50 MB", WireGuardConfigHelper.formatBytes((1.5 * 1024 * 1024).toLong()))
        assertEquals("1.00 GB", WireGuardConfigHelper.formatBytes(1024L * 1024L * 1024L))
    }
}
