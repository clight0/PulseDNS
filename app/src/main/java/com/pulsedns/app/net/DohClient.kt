package com.pulsedns.app.net

import com.pulsedns.app.model.DnsServer
import com.pulsedns.app.model.ServerTestResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.random.Random

data class DohQueryResult(
    val responseBytes: ByteArray,
    val latencyMs: Long
)

/**
 * RFC 8484 DNS-over-HTTPS client using OkHttp with HTTP/2 multiplexing and
 * built-in bootstrap IP resolution to avoid circular DNS lookups or ISP DNS hijacking.
 */
class DohClient(private val server: DnsServer) {

    private val client: OkHttpClient = buildOkHttpClient(server)

    fun resolve(queryBytes: ByteArray): DohQueryResult {
        val startNs = System.nanoTime()
        val requestBody = queryBytes.toRequestBody(DNS_MESSAGE_MEDIA_TYPE)
        val request = Request.Builder()
            .url(server.dohUrl)
            .header("Accept", DNS_MESSAGE_MIME)
            .post(requestBody)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("DoH sunucusu HTTP ${response.code} döndürdü")
            }
            val body = response.body ?: throw IOException("DoH yanıt gövdesi boş")
            val bytes = body.bytes()
            if (bytes.size < 12 || bytes.size > MAX_DNS_RESPONSE_BYTES) {
                throw IOException("Geçersiz DNS yanıt boyutu: ${bytes.size}")
            }
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            return DohQueryResult(responseBytes = bytes, latencyMs = latencyMs)
        }
    }

    fun close() {
        client.dispatcher.cancelAll()
        client.connectionPool.evictAll()
    }

    companion object {
        private const val DNS_MESSAGE_MIME = "application/dns-message"
        private val DNS_MESSAGE_MEDIA_TYPE = DNS_MESSAGE_MIME.toMediaType()
        private const val MAX_DNS_RESPONSE_BYTES = 65_535

        private fun buildOkHttpClient(server: DnsServer): OkHttpClient {
            val targetHost = try {
                URI(server.dohUrl).host
            } catch (_: Exception) {
                null
            }

            val bootstrapAddresses = server.bootstrapIps.mapNotNull { ip ->
                try {
                    InetAddress.getByName(ip)
                } catch (_: Exception) {
                    null
                }
            }

            val customDns = if (!targetHost.isNullOrBlank() && bootstrapAddresses.isNotEmpty()) {
                object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> {
                        return if (hostname.equals(targetHost, ignoreCase = true)) {
                            bootstrapAddresses
                        } else {
                            Dns.SYSTEM.lookup(hostname)
                        }
                    }
                }
            } else {
                Dns.SYSTEM
            }

            return OkHttpClient.Builder()
                .dns(customDns)
                .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
                .connectionPool(ConnectionPool(5, 5, TimeUnit.MINUTES))
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .writeTimeout(5, TimeUnit.SECONDS)
                .callTimeout(8, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }

        suspend fun testServer(server: DnsServer): ServerTestResult = withContext(Dispatchers.IO) {
            val client = DohClient(server)
            try {
                val txId = Random.nextInt(1, 0xFFFF)
                val probeQuery = DnsMessage.buildProbeQuery(domain = "example.com", transactionId = txId)
                val result = client.resolve(probeQuery)
                if (!DnsMessage.isValidResponse(result.responseBytes, txId)) {
                    return@withContext ServerTestResult.Failure("Sunucu geçerli bir DNS yanıtı vermedi.")
                }
                ServerTestResult.Success(
                    latencyMs = result.latencyMs,
                    serverName = server.name
                )
            } catch (e: Exception) {
                ServerTestResult.Failure(
                    e.message?.takeIf { it.isNotBlank() }
                        ?: "DoH sunucusuna bağlanılamadı."
                )
            } finally {
                client.close()
            }
        }
    }
}
