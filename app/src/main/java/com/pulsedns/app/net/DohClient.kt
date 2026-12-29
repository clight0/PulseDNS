package com.pulsedns.app.net

import com.pulsedns.app.model.DnsPresetServers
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
 * RFC 8484 DNS-over-HTTPS client using OkHttp with HTTP/2 multiplexing,
 * bootstrap IP resolution, and automatic multi-provider failover for restricted networks.
 */
class DohClient(private val primaryServer: DnsServer) {

    private val serverChain: List<DnsServer> = buildFailoverChain(primaryServer)
    private val clients: Map<String, OkHttpClient> = serverChain.associate { server ->
        server.id to buildOkHttpClient(server)
    }

    fun resolve(queryBytes: ByteArray): DohQueryResult {
        var lastError: Exception? = null
        for (server in serverChain) {
            val client = clients[server.id] ?: continue
            try {
                return executeQuery(client, server, queryBytes)
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IOException("Hiçbir DoH sunucusundan yanıt alınamadı.")
    }

    private fun executeQuery(
        client: OkHttpClient,
        server: DnsServer,
        queryBytes: ByteArray
    ): DohQueryResult {
        val startNs = System.nanoTime()
        val requestBody = queryBytes.toRequestBody(DNS_MESSAGE_MEDIA_TYPE)
        val request = Request.Builder()
            .url(server.dohUrl)
            .header("Accept", DNS_MESSAGE_MIME)
            .post(requestBody)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("DoH sunucusu HTTP ${response.code} döndürdü (${server.name})")
            }
            val body = response.body ?: throw IOException("DoH yanıt gövdesi boş (${server.name})")
            val bytes = body.bytes()
            if (bytes.size < 12 || bytes.size > MAX_DNS_RESPONSE_BYTES) {
                throw IOException("Geçersiz DNS yanıt boyutu: ${bytes.size}")
            }
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            return DohQueryResult(responseBytes = bytes, latencyMs = latencyMs)
        }
    }

    fun close() {
        clients.values.forEach { client ->
            client.dispatcher.cancelAll()
            client.connectionPool.evictAll()
        }
    }

    companion object {
        private const val DNS_MESSAGE_MIME = "application/dns-message"
        private val DNS_MESSAGE_MEDIA_TYPE = DNS_MESSAGE_MIME.toMediaType()
        private const val MAX_DNS_RESPONSE_BYTES = 65_535

        private fun buildFailoverChain(primary: DnsServer): List<DnsServer> {
            val fallbacks = listOf(
                DnsPresetServers.GOOGLE_ID,
                DnsPresetServers.QUAD9_ID,
                DnsPresetServers.ADGUARD_ID,
                DnsPresetServers.CLOUDFLARE_ID
            ).mapNotNull { id ->
                DnsPresetServers.presets.firstOrNull { it.id == id && it.id != primary.id }
            }
            return listOf(primary) + fallbacks.take(2)
        }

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
                .connectionPool(ConnectionPool(4, 5, TimeUnit.MINUTES))
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .writeTimeout(4, TimeUnit.SECONDS)
                .callTimeout(6, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }

        suspend fun testServer(server: DnsServer): ServerTestResult = withContext(Dispatchers.IO) {
            val client = buildOkHttpClient(server)
            try {
                val txId = Random.nextInt(1, 0xFFFF)
                val probeQuery = DnsMessage.buildProbeQuery(domain = "example.com", transactionId = txId)
                val startNs = System.nanoTime()
                val req = Request.Builder()
                    .url(server.dohUrl)
                    .header("Accept", DNS_MESSAGE_MIME)
                    .post(probeQuery.toRequestBody(DNS_MESSAGE_MEDIA_TYPE))
                    .build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) {
                        return@withContext ServerTestResult.Failure("HTTP ${res.code} hatası")
                    }
                    val body = res.body ?: return@withContext ServerTestResult.Failure("Boş DoH yanıtı")
                    val bytes = body.bytes()
                    val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    if (!DnsMessage.isValidResponse(bytes, txId)) {
                        return@withContext ServerTestResult.Failure("Sunucu geçerli bir DNS yanıtı vermedi.")
                    }
                    ServerTestResult.Success(
                        latencyMs = latencyMs,
                        serverName = server.name
                    )
                }
            } catch (e: Exception) {
                ServerTestResult.Failure(
                    e.message?.takeIf { it.isNotBlank() }
                        ?: "DoH sunucusuna bağlanılamadı."
                )
            } finally {
                client.dispatcher.cancelAll()
                client.connectionPool.evictAll()
            }
        }
    }
}
