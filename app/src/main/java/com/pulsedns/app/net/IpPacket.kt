package com.pulsedns.app.net

import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure Kotlin IPv4 / IPv6 + UDP packet parser and response builder for Android TUN interfaces.
 * Designed specifically for intercepting UDP DNS packets routed to a local virtual DNS server.
 */
data class UdpPacket(
    val ipVersion: Int,
    val sourceAddress: ByteArray,
    val destinationAddress: ByteArray,
    val sourcePort: Int,
    val destinationPort: Int,
    val payload: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is UdpPacket) return false
        return ipVersion == other.ipVersion &&
            sourceAddress.contentEquals(other.sourceAddress) &&
            destinationAddress.contentEquals(other.destinationAddress) &&
            sourcePort == other.sourcePort &&
            destinationPort == other.destinationPort &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = ipVersion
        result = 31 * result + sourceAddress.contentHashCode()
        result = 31 * result + destinationAddress.contentHashCode()
        result = 31 * result + sourcePort
        result = 31 * result + destinationPort
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

object IpPacket {
    const val PROTOCOL_UDP = 17
    const val DNS_PORT = 53
    private const val IPV4_MIN_HEADER_LEN = 20
    private const val IPV6_HEADER_LEN = 40
    private const val UDP_HEADER_LEN = 8

    private val ipIdCounter = AtomicInteger(1)

    /**
     * Parses a raw IP packet read from the TUN interface.
     * Returns a [UdpPacket] if it is a valid, unfragmented IPv4 or IPv6 UDP packet, or null otherwise.
     */
    fun parseUdpPacket(buffer: ByteArray, length: Int = buffer.size): UdpPacket? {
        if (length < IPV4_MIN_HEADER_LEN + UDP_HEADER_LEN || length > buffer.size) return null
        val version = (buffer[0].toInt() ushr 4) and 0x0F
        return when (version) {
            4 -> parseIpv4Udp(buffer, length)
            6 -> parseIpv6Udp(buffer, length)
            else -> null
        }
    }

    private fun parseIpv4Udp(buffer: ByteArray, length: Int): UdpPacket? {
        val ihl = (buffer[0].toInt() and 0x0F) * 4
        if (ihl < IPV4_MIN_HEADER_LEN || ihl + UDP_HEADER_LEN > length) return null

        val totalLength = readUInt16(buffer, 2)
        if (totalLength < ihl + UDP_HEADER_LEN || totalLength > length) return null

        // Ignore IPv4 fragments (More Fragments flag or non-zero Fragment Offset)
        val flagsAndOffset = readUInt16(buffer, 6)
        if ((flagsAndOffset and 0x3FFF) != 0) return null

        val protocol = buffer[9].toInt() and 0xFF
        if (protocol != PROTOCOL_UDP) return null

        val srcAddr = buffer.copyOfRange(12, 16)
        val dstAddr = buffer.copyOfRange(16, 20)

        val udpOffset = ihl
        val srcPort = readUInt16(buffer, udpOffset)
        val dstPort = readUInt16(buffer, udpOffset + 2)
        val udpLength = readUInt16(buffer, udpOffset + 4)

        if (udpLength < UDP_HEADER_LEN || udpOffset + udpLength > totalLength) return null

        val payloadStart = udpOffset + UDP_HEADER_LEN
        val payloadEnd = udpOffset + udpLength
        val payload = buffer.copyOfRange(payloadStart, payloadEnd)

        return UdpPacket(
            ipVersion = 4,
            sourceAddress = srcAddr,
            destinationAddress = dstAddr,
            sourcePort = srcPort,
            destinationPort = dstPort,
            payload = payload
        )
    }

    private fun parseIpv6Udp(buffer: ByteArray, length: Int): UdpPacket? {
        if (length < IPV6_HEADER_LEN + UDP_HEADER_LEN) return null

        val payloadLength = readUInt16(buffer, 4)
        if (payloadLength < UDP_HEADER_LEN || IPV6_HEADER_LEN + payloadLength > length) return null

        val nextHeader = buffer[6].toInt() and 0xFF
        if (nextHeader != PROTOCOL_UDP) return null

        val srcAddr = buffer.copyOfRange(8, 24)
        val dstAddr = buffer.copyOfRange(24, 40)

        val udpOffset = IPV6_HEADER_LEN
        val srcPort = readUInt16(buffer, udpOffset)
        val dstPort = readUInt16(buffer, udpOffset + 2)
        val udpLength = readUInt16(buffer, udpOffset + 4)

        if (udpLength < UDP_HEADER_LEN || udpLength > payloadLength) return null

        val payloadStart = udpOffset + UDP_HEADER_LEN
        val payloadEnd = udpOffset + udpLength
        val payload = buffer.copyOfRange(payloadStart, payloadEnd)

        return UdpPacket(
            ipVersion = 6,
            sourceAddress = srcAddr,
            destinationAddress = dstAddr,
            sourcePort = srcPort,
            destinationPort = dstPort,
            payload = payload
        )
    }

    /**
     * Synthesizes a valid IPv4 or IPv6 UDP response packet swapping source and destination
     * addresses and ports from [request], wrapping [responsePayload].
     */
    fun buildUdpResponse(request: UdpPacket, responsePayload: ByteArray): ByteArray {
        return when (request.ipVersion) {
            4 -> buildIpv4UdpPacket(
                srcAddr = request.destinationAddress,
                dstAddr = request.sourceAddress,
                srcPort = request.destinationPort,
                dstPort = request.sourcePort,
                payload = responsePayload
            )
            6 -> buildIpv6UdpPacket(
                srcAddr = request.destinationAddress,
                dstAddr = request.sourceAddress,
                srcPort = request.destinationPort,
                dstPort = request.sourcePort,
                payload = responsePayload
            )
            else -> throw IllegalArgumentException("Unsupported IP version: ${request.ipVersion}")
        }
    }

    fun buildIpv4UdpPacket(
        srcAddr: ByteArray,
        dstAddr: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray
    ): ByteArray {
        require(srcAddr.size == 4 && dstAddr.size == 4) { "IPv4 addresses must be 4 bytes" }
        val udpLength = UDP_HEADER_LEN + payload.size
        val totalLength = IPV4_MIN_HEADER_LEN + udpLength
        require(totalLength <= 65535) { "IPv4 packet exceeds maximum length" }

        val packet = ByteArray(totalLength)

        // IPv4 Header (20 bytes)
        packet[0] = 0x45.toByte() // Version 4, IHL 5 (20 bytes)
        packet[1] = 0x00 // DSCP / ECN
        writeUInt16(packet, 2, totalLength)
        writeUInt16(packet, 4, ipIdCounter.getAndIncrement() and 0xFFFF)
        writeUInt16(packet, 6, 0x4000) // Don't Fragment
        packet[8] = 64 // TTL
        packet[9] = PROTOCOL_UDP.toByte()
        // Checksum bytes 10..11 filled after header is populated
        System.arraycopy(srcAddr, 0, packet, 12, 4)
        System.arraycopy(dstAddr, 0, packet, 16, 4)

        val ipChecksum = computeIpv4HeaderChecksum(packet, 0, IPV4_MIN_HEADER_LEN)
        writeUInt16(packet, 10, ipChecksum)

        // UDP Header (8 bytes)
        val udpOffset = IPV4_MIN_HEADER_LEN
        writeUInt16(packet, udpOffset, srcPort)
        writeUInt16(packet, udpOffset + 2, dstPort)
        writeUInt16(packet, udpOffset + 4, udpLength)
        writeUInt16(packet, udpOffset + 6, 0)

        // Payload
        System.arraycopy(payload, 0, packet, udpOffset + UDP_HEADER_LEN, payload.size)

        val udpChecksum = computeUdpChecksumIpv4(srcAddr, dstAddr, packet, udpOffset, udpLength)
        writeUInt16(packet, udpOffset + 6, udpChecksum)

        return packet
    }

    fun buildIpv6UdpPacket(
        srcAddr: ByteArray,
        dstAddr: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray
    ): ByteArray {
        require(srcAddr.size == 16 && dstAddr.size == 16) { "IPv6 addresses must be 16 bytes" }
        val udpLength = UDP_HEADER_LEN + payload.size
        require(udpLength <= 65535) { "IPv6 UDP payload exceeds maximum length" }

        val packet = ByteArray(IPV6_HEADER_LEN + udpLength)

        // IPv6 Header (40 bytes)
        packet[0] = 0x60.toByte() // Version 6
        packet[1] = 0
        packet[2] = 0
        packet[3] = 0
        writeUInt16(packet, 4, udpLength)
        packet[6] = PROTOCOL_UDP.toByte() // Next Header: UDP
        packet[7] = 64 // Hop Limit
        System.arraycopy(srcAddr, 0, packet, 8, 16)
        System.arraycopy(dstAddr, 0, packet, 24, 16)

        // UDP Header (8 bytes)
        val udpOffset = IPV6_HEADER_LEN
        writeUInt16(packet, udpOffset, srcPort)
        writeUInt16(packet, udpOffset + 2, dstPort)
        writeUInt16(packet, udpOffset + 4, udpLength)
        writeUInt16(packet, udpOffset + 6, 0)

        // Payload
        System.arraycopy(payload, 0, packet, udpOffset + UDP_HEADER_LEN, payload.size)

        val udpChecksum = computeUdpChecksumIpv6(srcAddr, dstAddr, packet, udpOffset, udpLength)
        writeUInt16(packet, udpOffset + 6, udpChecksum)

        return packet
    }

    internal fun computeIpv4HeaderChecksum(buffer: ByteArray, offset: Int, length: Int): Int {
        val sum = accumulate16BitWords(0L, buffer, offset, length)
        return finalizeChecksum(sum)
    }

    internal fun computeUdpChecksumIpv4(
        srcAddr: ByteArray,
        dstAddr: ByteArray,
        udpSegment: ByteArray,
        udpOffset: Int,
        udpLength: Int
    ): Int {
        var sum = 0L
        sum = accumulate16BitWords(sum, srcAddr, 0, 4)
        sum = accumulate16BitWords(sum, dstAddr, 0, 4)
        sum += PROTOCOL_UDP.toLong()
        sum += udpLength.toLong()
        sum = accumulate16BitWords(sum, udpSegment, udpOffset, udpLength)
        val checksum = finalizeChecksum(sum)
        return if (checksum == 0) 0xFFFF else checksum
    }

    internal fun computeUdpChecksumIpv6(
        srcAddr: ByteArray,
        dstAddr: ByteArray,
        udpSegment: ByteArray,
        udpOffset: Int,
        udpLength: Int
    ): Int {
        var sum = 0L
        sum = accumulate16BitWords(sum, srcAddr, 0, 16)
        sum = accumulate16BitWords(sum, dstAddr, 0, 16)
        sum += (udpLength ushr 16).toLong()
        sum += (udpLength and 0xFFFF).toLong()
        sum += PROTOCOL_UDP.toLong()
        sum = accumulate16BitWords(sum, udpSegment, udpOffset, udpLength)
        val checksum = finalizeChecksum(sum)
        return if (checksum == 0) 0xFFFF else checksum
    }

    private fun accumulate16BitWords(initial: Long, data: ByteArray, offset: Int, length: Int): Long {
        var sum = initial
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            val word = ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            sum += word.toLong()
            i += 2
        }
        if (i < end) {
            val lastWord = (data[i].toInt() and 0xFF) shl 8
            sum += lastWord.toLong()
        }
        return sum
    }

    private fun finalizeChecksum(rawSum: Long): Int {
        var sum = rawSum
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFFL) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFFL).toInt()
    }

    internal fun readUInt16(buffer: ByteArray, offset: Int): Int {
        return ((buffer[offset].toInt() and 0xFF) shl 8) or (buffer[offset + 1].toInt() and 0xFF)
    }

    private fun writeUInt16(buffer: ByteArray, offset: Int, value: Int) {
        buffer[offset] = ((value ushr 8) and 0xFF).toByte()
        buffer[offset + 1] = (value and 0xFF).toByte()
    }
}
