package com.pulsedns.app.net

import java.io.ByteArrayOutputStream

data class DnsQueryInfo(
    val transactionId: Int,
    val domain: String,
    val queryType: Int
)

/**
 * Pure Kotlin RFC 1035 DNS wire-format utilities:
 * - Extracts transaction ID, queried domain (QNAME), and QTYPE
 * - Builds probe queries for server latency testing
 * - Builds SERVFAIL fallback responses when upstream DoH fails
 */
object DnsMessage {
    private const val DNS_HEADER_LEN = 12
    const val TYPE_A = 1
    const val TYPE_AAAA = 28
    const val CLASS_IN = 1

    fun parseQueryInfo(dnsBytes: ByteArray): DnsQueryInfo? {
        if (dnsBytes.size < DNS_HEADER_LEN) return null

        val transactionId = ((dnsBytes[0].toInt() and 0xFF) shl 8) or (dnsBytes[1].toInt() and 0xFF)
        val qdCount = ((dnsBytes[4].toInt() and 0xFF) shl 8) or (dnsBytes[5].toInt() and 0xFF)
        if (qdCount < 1) {
            return DnsQueryInfo(transactionId = transactionId, domain = "", queryType = 0)
        }

        val labels = mutableListOf<String>()
        var offset = DNS_HEADER_LEN
        var jumped = false
        var endOfNameOffset = -1
        var guard = 0

        while (offset < dnsBytes.size && guard < 128) {
            guard++
            val len = dnsBytes[offset].toInt() and 0xFF
            if (len == 0) {
                if (!jumped) {
                    endOfNameOffset = offset + 1
                }
                break
            }
            if ((len and 0xC0) == 0xC0) {
                if (offset + 1 >= dnsBytes.size) return null
                val pointer = ((len and 0x3F) shl 8) or (dnsBytes[offset + 1].toInt() and 0xFF)
                if (pointer >= dnsBytes.size) return null
                if (!jumped) {
                    endOfNameOffset = offset + 2
                }
                offset = pointer
                jumped = true
                continue
            }
            offset++
            if (offset + len > dnsBytes.size) return null
            labels.add(String(dnsBytes, offset, len, Charsets.US_ASCII))
            offset += len
        }

        if (endOfNameOffset < 0 || endOfNameOffset + 4 > dnsBytes.size) {
            return DnsQueryInfo(
                transactionId = transactionId,
                domain = labels.joinToString("."),
                queryType = 0
            )
        }

        val qType = ((dnsBytes[endOfNameOffset].toInt() and 0xFF) shl 8) or
            (dnsBytes[endOfNameOffset + 1].toInt() and 0xFF)

        return DnsQueryInfo(
            transactionId = transactionId,
            domain = labels.joinToString("."),
            queryType = qType
        )
    }

    /**
     * Synthesizes a DNS SERVFAIL (RCODE=2) response for [queryBytes] so waiting clients
     * fail fast instead of hanging on UDP retransmission timeouts.
     */
    fun buildServFailResponse(queryBytes: ByteArray): ByteArray? {
        if (queryBytes.size < DNS_HEADER_LEN) return null

        val response = ByteArray(DNS_HEADER_LEN)
        // Copy Transaction ID
        response[0] = queryBytes[0]
        response[1] = queryBytes[1]
        // Flags: QR=1 (response), preserve Opcode & RD bit
        val rdBit = queryBytes[2].toInt() and 0x01
        val opcode = queryBytes[2].toInt() and 0x78
        response[2] = (0x80 or opcode or rdBit).toByte()
        // Flags byte 2: RA=1 (0x80), RCODE=2 (SERVFAIL)
        response[3] = (0x80 or 0x02).toByte()
        // Zero counts for clean SERVFAIL header
        return response
    }

    /**
     * Builds a standard recursive DNS A-record query in RFC 1035 wire format.
     */
    fun buildProbeQuery(domain: String = "example.com", transactionId: Int = 0x51A7): ByteArray {
        val out = ByteArrayOutputStream(64)
        // Transaction ID
        out.write((transactionId ushr 8) and 0xFF)
        out.write(transactionId and 0xFF)
        // Flags: Standard query, RD=1 (0x0100)
        out.write(0x01)
        out.write(0x00)
        // QDCOUNT = 1
        out.write(0x00)
        out.write(0x01)
        // ANCOUNT, NSCOUNT, ARCOUNT = 0
        repeat(6) { out.write(0x00) }

        // QNAME labels
        for (label in domain.trim('.').split('.')) {
            val bytes = label.toByteArray(Charsets.US_ASCII)
            require(bytes.size in 1..63) { "Invalid DNS label: $label" }
            out.write(bytes.size)
            out.write(bytes)
        }
        out.write(0x00) // Root label terminator

        // QTYPE = A (1)
        out.write(0x00)
        out.write(TYPE_A)
        // QCLASS = IN (1)
        out.write(0x00)
        out.write(CLASS_IN)

        return out.toByteArray()
    }

    fun isValidResponse(responseBytes: ByteArray, expectedTransactionId: Int): Boolean {
        if (responseBytes.size < DNS_HEADER_LEN) return false
        val txId = ((responseBytes[0].toInt() and 0xFF) shl 8) or (responseBytes[1].toInt() and 0xFF)
        val isResponse = (responseBytes[2].toInt() and 0x80) != 0
        return txId == (expectedTransactionId and 0xFFFF) && isResponse
    }
}
