package com.pulsedns.app.net

import com.pulsedns.app.model.OpenVpnConfigHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class VpnGateClientTest {

    private fun b64(text: String): String =
        Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))

    private fun makeOvpn(proto: String, ip: String, port: Int, includeClientCert: Boolean = true): String = buildString {
        appendLine("dev tun")
        appendLine("proto $proto")
        appendLine("remote $ip $port")
        appendLine("cipher AES-128-CBC")
        appendLine("auth SHA1")
        appendLine("comp-lzo")
        appendLine("block-outside-dns")
        appendLine("client")
        appendLine("<ca>")
        appendLine("FAKE_CA")
        appendLine("</ca>")
        if (includeClientCert) {
            appendLine("<cert>")
            appendLine("FAKE_CERT")
            appendLine("</cert>")
            appendLine("<key>")
            appendLine("FAKE_KEY")
            appendLine("</key>")
        } else {
            appendLine("auth-user-pass")
        }
    }

    @Test
    fun parseCsv_strictlyFiltersTcp443CertOnlyAndPrioritizesEurope() {
        val jpTcp443 = "jp1,219.100.37.10,100,15,500000000,Japan,JP,10,100,100,op,msg,a,b,${b64(makeOvpn("tcp", "219.100.37.10", 443))}"
        val roTcp443 = "ro1,185.10.10.5,200,45,200000000,Romania,RO,10,100,100,op,msg,a,b,${b64(makeOvpn("tcp", "185.10.10.5", 443))}"
        val udp443 = "jpUdp,219.100.37.11,100,5,900000000,Japan,JP,10,100,100,op,msg,a,b,${b64(makeOvpn("udp", "219.100.37.11", 443))}"
        val tcp1194 = "de1194,10.20.30.40,100,10,900000000,Germany,DE,10,100,100,op,msg,a,b,${b64(makeOvpn("tcp", "10.20.30.40", 1194))}"
        val noCert = "frNoCert,10.20.30.41,100,10,900000000,France,FR,10,100,100,op,msg,a,b,${b64(makeOvpn("tcp", "10.20.30.41", 443, includeClientCert = false))}"
        val badRow = "broken,row,only"

        val csv = listOf(
            "*vpn_servers",
            "#HostName,IP,Score,Ping,Speed,CountryLong,CountryShort,...",
            jpTcp443,
            roTcp443,
            udp443,
            tcp1194,
            noCert,
            badRow,
            "*"
        ).joinToString("\n")

        val parsed = VpnGateClient.parseCsvToTcp443Servers(csv)
        assertEquals(2, parsed.size)
        // European server (Romania) should be prioritized ahead of Japan
        assertEquals("RO", parsed[0].countryShort)
        assertEquals("185.10.10.5", parsed[0].ip)
        assertEquals(443, parsed[0].port)
        assertEquals("tcp", parsed[0].protocol)
        assertEquals("JP", parsed[1].countryShort)
    }

    @Test
    fun sanitizeOvpn_stripsWindowsDirectivesAndNormalizesTcpClient() {
        val raw = makeOvpn("tcp", "185.10.10.5", 443)
        val result = OpenVpnConfigHelper.parseAndSanitize(raw, "turkey-test.ovpn")
        assertTrue(result.isSuccess)
        val meta = result.getOrThrow()
        assertEquals("tcp", meta.protocol)
        assertEquals(443, meta.port)
        assertEquals("185.10.10.5", meta.host)
        assertEquals("turkey-test", meta.suggestedName)
        assertTrue(meta.normalizedConfig.contains("proto tcp-client"))
        assertTrue(meta.normalizedConfig.contains("data-ciphers AES-128-CBC"))
        assertTrue(meta.normalizedConfig.contains("data-ciphers-fallback AES-128-CBC"))
        assertFalse(meta.normalizedConfig.contains("block-outside-dns"))
        assertFalse(meta.normalizedConfig.contains("comp-lzo"))
    }
}
