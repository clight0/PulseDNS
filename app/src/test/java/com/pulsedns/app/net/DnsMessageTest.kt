package com.pulsedns.app.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsMessageTest {

    @Test
    fun buildsAndParsesProbeQuery() {
        val query = DnsMessage.buildProbeQuery(domain = "dns.google", transactionId = 0x2A7F)
        val info = DnsMessage.parseQueryInfo(query)

        assertNotNull(info)
        info!!
        assertEquals(0x2A7F, info.transactionId)
        assertEquals("dns.google", info.domain)
        assertEquals(DnsMessage.TYPE_A, info.queryType)
    }

    @Test
    fun buildsValidServFailResponse() {
        val query = DnsMessage.buildProbeQuery(domain = "example.com", transactionId = 0xABCD)
        val servFail = DnsMessage.buildServFailResponse(query)

        assertNotNull(servFail)
        servFail!!
        assertTrue(DnsMessage.isValidResponse(servFail, 0xABCD))
        assertFalse(DnsMessage.isValidResponse(servFail, 0x1111))

        // RCODE = 2 (SERVFAIL) in lower 4 bits of byte 3
        val rcode = servFail[3].toInt() and 0x0F
        assertEquals(2, rcode)
        // RA bit = 1
        assertTrue((servFail[3].toInt() and 0x80) != 0)
    }

    @Test
    fun handlesTooShortPacketsGracefully() {
        assertNull(DnsMessage.parseQueryInfo(ByteArray(5)))
        assertNull(DnsMessage.buildServFailResponse(ByteArray(11)))
        assertFalse(DnsMessage.isValidResponse(ByteArray(8), 0x1234))
    }
}
