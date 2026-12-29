package com.pulsedns.app.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

sealed interface TunnelProbeResult {
    data class Healthy(val latencyMs: Long) : TunnelProbeResult
    data class Stalled(val reason: String) : TunnelProbeResult
}

/**
 * Performs a real lightweight HTTP 204 connectivity probe through the active VPN tunnel
 * (zero keep-alive reuse) so the UI never displays a false "Connected" status when packets stall.
 */
object TunnelHealthChecker {

    private val probeUrls = listOf(
        "https://cp.cloudflare.com/generate_204",
        "https://www.google.com/generate_204",
        "https://connectivitycheck.gstatic.com/generate_204"
    )

    suspend fun probe(timeoutSeconds: Long = 5L): TunnelProbeResult = withContext(Dispatchers.IO) {
        val client = OkHttpClient.Builder()
            .connectionPool(ConnectionPool(0, 1, TimeUnit.MILLISECONDS))
            .connectTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .callTimeout(timeoutSeconds + 2L, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()

        var lastError = "Tünel üzerinden internet yanıtı alınamadı."
        try {
            for (url in probeUrls) {
                val startNs = System.nanoTime()
                try {
                    val req = Request.Builder()
                        .url(url)
                        .header("Connection", "close")
                        .header("Cache-Control", "no-store")
                        .get()
                        .build()

                    client.newCall(req).execute().use { res ->
                        if (res.code == 204 || res.isSuccessful) {
                            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                            return@withContext TunnelProbeResult.Healthy(latencyMs)
                        }
                        lastError = "Bağlantı testi HTTP ${res.code} döndürdü."
                    }
                } catch (e: Exception) {
                    lastError = e.message?.takeIf { it.isNotBlank() } ?: lastError
                }
            }
            TunnelProbeResult.Stalled(lastError)
        } finally {
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }
}
