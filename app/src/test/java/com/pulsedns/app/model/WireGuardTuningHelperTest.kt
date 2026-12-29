package com.pulsedns.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WireGuardTuningHelperTest {

    private val dummyPrivateKey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
    private val dummyPublicKey = "AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE="

    @Test
    fun injectsAmneziaWgStandardDpiJunkPacketsAndIpv4Only() {
        val original = """
            [Interface]
            PrivateKey = $dummyPrivateKey
            Address = 172.16.0.2/32, 2606:4700:110:844d::1/128
            DNS = 1.1.1.1, 1.0.0.1
            MTU = 1280

            [Peer]
            PublicKey = $dummyPublicKey
            AllowedIPs = 0.0.0.0/0, ::/0
            Endpoint = 162.159.192.8:2408
            PersistentKeepalive = 25
        """.trimIndent()

        val tuned = WireGuardTuningHelper.applyTuning(
            rawConfig = original,
            options = WireGuardTuningOptions(
                ipv4Only = true,
                mtu = 1220,
                preferredWarpPort = 4500,
                dnsPreset = WireGuardDnsPreset.CLOUDFLARE_GOOGLE,
                dpiMode = WireGuardDpiMode.STANDARD,
                keepaliveSeconds = 15
            ),
            overrideEndpoint = "162.159.192.8:4500"
        )

        assertTrue(tuned.contains("PrivateKey = $dummyPrivateKey"))
        assertTrue(tuned.contains("PublicKey = $dummyPublicKey"))
        assertTrue(tuned.contains("Address = 172.16.0.2/32"))
        assertFalse(tuned.contains("2606:4700"))
        assertTrue(tuned.contains("AllowedIPs = 0.0.0.0/0"))
        assertFalse(tuned.contains("::/0"))
        assertTrue(tuned.contains("MTU = 1220"))
        assertTrue(tuned.contains("DNS = 1.1.1.1, 8.8.8.8"))
        assertTrue(tuned.contains("Endpoint = 162.159.192.8:4500"))
        assertTrue(tuned.contains("PersistentKeepalive = 15"))
        assertTrue(tuned.contains("Jc = 4"))
        assertTrue(tuned.contains("Jmin = 40"))
        assertTrue(tuned.contains("Jmax = 70"))
        assertFalse(tuned.contains("I1 ="))
    }

    @Test
    fun injectsStrongQuicMimicryPacketForRestrictedNetworks() {
        val original = """
            [Interface]
            PrivateKey = $dummyPrivateKey
            Address = 172.16.0.2/32

            [Peer]
            PublicKey = $dummyPublicKey
            Endpoint = 162.159.192.8:4500
        """.trimIndent()

        val tuned = WireGuardTuningHelper.applyTuning(
            rawConfig = original,
            options = WireGuardTuningOptions(dpiMode = WireGuardDpiMode.STRONG_QUIC)
        )

        assertTrue(tuned.contains("Jc = 8"))
        assertTrue(tuned.contains("Jmin = 40"))
        assertTrue(tuned.contains("Jmax = 128"))
    }

    @Test
    fun preservesServerMatchedAmneziaHeaders() {
        val serverAwg = """
            [Interface]
            PrivateKey = $dummyPrivateKey
            Address = 10.8.0.2/32
            S1 = 55
            H1 = 1234567
            Jc = 7

            [Peer]
            PublicKey = $dummyPublicKey
            Endpoint = 91.200.1.2:51820
        """.trimIndent()

        val tuned = WireGuardTuningHelper.applyTuning(
            rawConfig = serverAwg,
            options = WireGuardTuningOptions(dpiMode = WireGuardDpiMode.STRONG_QUIC)
        )

        assertTrue(tuned.contains("S1 = 55"))
        assertTrue(tuned.contains("H1 = 1234567"))
        assertTrue(tuned.contains("Jc = 7"))
        assertFalse(tuned.contains("I1 ="))
    }

    @Test
    fun buildsOrderedWarpFailoverCandidatesStartingWithStrongQuic() {
        val candidates = WireGuardTuningHelper.buildWarpFailoverCandidates(
            currentEndpoint = "162.159.192.8:2408",
            preferredPort = 4500,
            startingMtu = 1220
        )

        assertTrue(candidates.size >= 5)
        assertEquals(WireGuardDpiMode.STRONG_QUIC, candidates.first().dpiMode)
        assertEquals("162.159.192.8:4500", candidates.first().endpoint)
        assertTrue(candidates.any { it.mtu == 1180 })
        assertTrue(candidates.any { it.endpoint.contains("188.114.") })
    }

    @Test
    fun detectsWarpVsCustomProfilesSafely() {
        val warp = WireGuardProfile(
            id = "1",
            name = "Cloudflare WARP (Ücretsiz)",
            configText = "[Peer]\nEndpoint = 162.159.192.8:2408",
            endpointPreview = "162.159.192.8:2408",
            addressPreview = "172.16.0.2/32",
            dnsPreview = "1.1.1.1"
        )
        val custom = WireGuardProfile(
            id = "2",
            name = "Ev Router",
            configText = "[Peer]\nEndpoint = 85.100.1.2:51820",
            endpointPreview = "85.100.1.2:51820",
            addressPreview = "10.0.0.2/32",
            dnsPreview = "9.9.9.9"
        )

        assertTrue(WireGuardTuningHelper.isWarpProfile(warp))
        assertFalse(WireGuardTuningHelper.isWarpProfile(custom))
    }
}
