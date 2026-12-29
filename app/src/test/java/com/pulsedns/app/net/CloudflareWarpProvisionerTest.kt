package com.pulsedns.app.net

import com.pulsedns.app.model.WireGuardConfigHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudflareWarpProvisionerTest {

    private val dummyPrivateKey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
    private val dummyPeerPublicKey = "AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE="

    @Test
    fun buildsValidLowBandwidthWarpConfigByDefault() {
        val addressList = CloudflareWarpProvisioner.buildWarpAddressList(
            ipv4 = "172.16.0.2",
            ipv6 = ""
        )
        val configText = CloudflareWarpProvisioner.buildWarpConfig(
            privateKeyBase64 = dummyPrivateKey,
            addressList = addressList,
            peerPublicKey = dummyPeerPublicKey,
            endpoint = "162.159.192.8:4500"
        )

        val parsedResult = WireGuardConfigHelper.parseAndValidate(
            rawConfig = configText,
            fallbackName = "Cloudflare WARP (Ücretsiz)"
        )
        assertTrue(parsedResult.isSuccess)
        val parsed = parsedResult.getOrThrow()
        assertEquals("Cloudflare WARP (Ücretsiz)", parsed.suggestedName)
        assertEquals("162.159.192.8:4500", parsed.endpoint)
        assertEquals("172.16.0.2/32", parsed.address)
        assertEquals("1.1.1.1, 8.8.8.8", parsed.dns)
        assertTrue(parsed.normalizedConfig.contains("MTU = 1220"))
        assertTrue(parsed.normalizedConfig.contains("AllowedIPs = 0.0.0.0/0"))
        assertTrue(parsed.normalizedConfig.contains("PersistentKeepalive = 15"))
    }

    @Test
    fun handlesIpv4OnlyWarpAddresses() {
        val addressList = CloudflareWarpProvisioner.buildWarpAddressList(
            ipv4 = "172.16.0.2/32",
            ipv6 = ""
        )
        assertEquals("172.16.0.2/32", addressList)
    }
}
