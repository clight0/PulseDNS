package com.pulsedns.app.net

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.InetAddress

class IpPacketTest {

    @Test
    fun ipv4UdpRoundTripAndResponseSwap() {
        val clientIp = InetAddress.getByName("10.111.222.1").address
        val dnsIp = InetAddress.getByName("10.111.222.2").address
        val queryPayload = DnsMessage.buildProbeQuery("example.com", 0xBEEF)

        val requestRaw = IpPacket.buildIpv4UdpPacket(
            srcAddr = clientIp,
            dstAddr = dnsIp,
            srcPort = 54321,
            dstPort = 53,
            payload = queryPayload
        )

        // RFC 1071 property: checksum over header including checksum field must be 0
        assertEquals(0, IpPacket.computeIpv4HeaderChecksum(requestRaw, 0, 20))

        val parsedRequest = IpPacket.parseUdpPacket(requestRaw)
        assertNotNull(parsedRequest)
        parsedRequest!!
        assertEquals(4, parsedRequest.ipVersion)
        assertArrayEquals(clientIp, parsedRequest.sourceAddress)
        assertArrayEquals(dnsIp, parsedRequest.destinationAddress)
        assertEquals(54321, parsedRequest.sourcePort)
        assertEquals(53, parsedRequest.destinationPort)
        assertArrayEquals(queryPayload, parsedRequest.payload)

        // Odd-length response payload to exercise odd-byte checksum padding
        val responsePayload = byteArrayOf(0xBE.toByte(), 0xEF.toByte(), 0x81.toByte(), 0x80.toByte(), 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x7F)
        val responseRaw = IpPacket.buildUdpResponse(parsedRequest, responsePayload)

        assertEquals(0, IpPacket.computeIpv4HeaderChecksum(responseRaw, 0, 20))
        // Recomputing UDP checksum over already-checksummed segment yields 0x0000 -> mapped to 0xFFFF
        assertEquals(
            0xFFFF,
            IpPacket.computeUdpChecksumIpv4(dnsIp, clientIp, responseRaw, 20, 8 + responsePayload.size)
        )

        val parsedResponse = IpPacket.parseUdpPacket(responseRaw)
        assertNotNull(parsedResponse)
        parsedResponse!!
        assertArrayEquals(dnsIp, parsedResponse.sourceAddress)
        assertArrayEquals(clientIp, parsedResponse.destinationAddress)
        assertEquals(53, parsedResponse.sourcePort)
        assertEquals(54321, parsedResponse.destinationPort)
        assertArrayEquals(responsePayload, parsedResponse.payload)
    }

    @Test
    fun ipv6UdpRoundTripAndResponseSwap() {
        val clientIp = InetAddress.getByName("fd00:1:fd00:1:fd00:1:fd00:1").address
        val dnsIp = InetAddress.getByName("fd00:1:fd00:1:fd00:1:fd00:2").address
        val queryPayload = DnsMessage.buildProbeQuery("cloudflare.com", 0x1234)

        val requestRaw = IpPacket.buildIpv6UdpPacket(
            srcAddr = clientIp,
            dstAddr = dnsIp,
            srcPort = 49152,
            dstPort = 53,
            payload = queryPayload
        )

        val parsedRequest = IpPacket.parseUdpPacket(requestRaw)
        assertNotNull(parsedRequest)
        parsedRequest!!
        assertEquals(6, parsedRequest.ipVersion)
        assertArrayEquals(clientIp, parsedRequest.sourceAddress)
        assertArrayEquals(dnsIp, parsedRequest.destinationAddress)
        assertEquals(49152, parsedRequest.sourcePort)
        assertEquals(53, parsedRequest.destinationPort)
        assertArrayEquals(queryPayload, parsedRequest.payload)

        val responsePayload = DnsMessage.buildServFailResponse(queryPayload)!!
        val responseRaw = IpPacket.buildUdpResponse(parsedRequest, responsePayload)

        // Verify IPv6 pseudo-header UDP checksum is non-zero and valid
        val udpChecksumField = IpPacket.readUInt16(responseRaw, 46)
        assert(udpChecksumField != 0)
        assertEquals(
            0xFFFF,
            IpPacket.computeUdpChecksumIpv6(dnsIp, clientIp, responseRaw, 40, 8 + responsePayload.size)
        )

        val parsedResponse = IpPacket.parseUdpPacket(responseRaw)
        assertNotNull(parsedResponse)
        parsedResponse!!
        assertArrayEquals(dnsIp, parsedResponse.sourceAddress)
        assertArrayEquals(clientIp, parsedResponse.destinationAddress)
        assertEquals(53, parsedResponse.sourcePort)
        assertEquals(49152, parsedResponse.destinationPort)
        assertArrayEquals(responsePayload, parsedResponse.payload)
    }

    @Test
    fun rejectsNonUdpAndMalformedPackets() {
        val clientIp = InetAddress.getByName("10.111.222.1").address
        val dnsIp = InetAddress.getByName("10.111.222.2").address
        val validPacket = IpPacket.buildIpv4UdpPacket(clientIp, dnsIp, 12345, 53, byteArrayOf(1, 2, 3))

        // Change protocol from UDP (17) to TCP (6)
        val tcpPacket = validPacket.copyOf()
        tcpPacket[9] = 6
        assertNull(IpPacket.parseUdpPacket(tcpPacket))

        // Set More Fragments flag
        val fragmentedPacket = validPacket.copyOf()
        fragmentedPacket[6] = 0x20
        assertNull(IpPacket.parseUdpPacket(fragmentedPacket))

        // Too short buffer
        assertNull(IpPacket.parseUdpPacket(ByteArray(10)))
    }
}
