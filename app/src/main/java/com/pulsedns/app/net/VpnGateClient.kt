package com.pulsedns.app.net

import com.pulsedns.app.model.OpenVpnConfigHelper
import com.pulsedns.app.model.OpenVpnServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Base64
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Fetches live, free, zero-account OpenVPN TCP 443 servers from VPNGate's public feed
 * (certificate-only configs that mimic HTTPS traffic over TCP port 443).
 */
object VpnGateClient {

    private const val VPNGATE_API_URL = "https://www.vpngate.net/api/iphone/"
    private const val MAX_SERVERS_RETURNED = 15

    private val europeanCountryCodes = setOf(
        "TR", "RO", "BG", "DE", "NL", "FR", "GB", "CH", "SE", "FI", "PL", "AT", "IT", "ES", "CZ", "HU", "UA", "RS"
    )

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12L, TimeUnit.SECONDS)
        .readTimeout(20L, TimeUnit.SECONDS)
        .callTimeout(25L, TimeUnit.SECONDS)
        .build()

    suspend fun fetchLiveTcp443Servers(): Result<List<OpenVpnServer>> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(VPNGATE_API_URL)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) PulseDNS/1.5")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("VPNGate sunucu listesi alınamadı (HTTP ${response.code}).")
                    )
                }
                val csv = response.body?.string().orEmpty()
                if (csv.isBlank()) {
                    return@withContext Result.failure(
                        IllegalStateException("VPNGate boş yanıt döndürdü.")
                    )
                }
                val servers = parseCsvToTcp443Servers(csv)
                if (servers.isEmpty()) {
                    return@withContext Result.failure(
                        IllegalStateException("Şu an aktif TCP 443 sunucusu bulunamadı. Tekrar deneyin.")
                    )
                }
                Result.success(servers)
            }
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    "Canlı TCP 443 sunucuları alınamadı: ${e.message ?: "Ağ hatası"}",
                    e
                )
            )
        }
    }

    /**
     * Pure Kotlin CSV parser (unit-testable without Android stubs).
     * Strictly keeps only configs using TCP transport on port 443 with embedded certificates.
     */
    fun parseCsvToTcp443Servers(
        csvText: String,
        maxResults: Int = MAX_SERVERS_RETURNED
    ): List<OpenVpnServer> {
        val seenIps = HashSet<String>()
        val results = mutableListOf<OpenVpnServer>()

        for (rawLine in csvText.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("*") || line.startsWith("#")) continue

            val cols = line.split(',')
            if (cols.size < 15) continue

            val hostName = cols[0].trim()
            val ip = cols[1].trim()
            val pingMs = cols[3].trim().toIntOrNull() ?: 999
            val speedBps = cols[4].trim().toLongOrNull() ?: 0L
            val countryLong = cols[5].trim().ifEmpty { "Unknown" }
            val countryShort = cols[6].trim().uppercase(Locale.US).ifEmpty { "XX" }
            val base64Config = cols[14].trim()

            if (ip.isEmpty() || base64Config.isEmpty() || !seenIps.add(ip)) continue

            val decodedConfig = try {
                String(Base64.getDecoder().decode(base64Config), Charsets.UTF_8)
            } catch (_: Exception) {
                continue
            }

            // Skip configs that require interactive username/password (only keep zero-account cert configs)
            val parsed = OpenVpnConfigHelper.parseAndSanitize(
                rawConfig = decodedConfig,
                fallbackName = "$countryLong • $hostName"
            ).getOrNull() ?: continue

            if (parsed.protocol != "tcp" || parsed.port != 443) continue
            val lowerCfg = parsed.normalizedConfig.lowercase(Locale.US)
            if (!lowerCfg.contains("<cert>") || !lowerCfg.contains("<key>")) continue

            val serverId = "vg_${ip}_${parsed.port}"
            val displayName = "$countryLong (TCP 443)"
            results.add(
                OpenVpnServer(
                    id = serverId,
                    name = displayName,
                    hostName = hostName,
                    ip = ip,
                    port = parsed.port,
                    protocol = "tcp",
                    countryLong = countryLong,
                    countryShort = countryShort,
                    pingMs = pingMs.coerceAtLeast(0),
                    speedBps = speedBps.coerceAtLeast(0L),
                    ovpnConfig = parsed.normalizedConfig,
                    isCustom = false
                )
            )
        }

        // Prioritize nearby European servers (e.g., RO/BG/DE) first, then lowest ping, then fastest speed.
        return results
            .sortedWith(
                compareBy<OpenVpnServer> { if (it.countryShort in europeanCountryCodes) 0 else 1 }
                    .thenBy { if (it.pingMs in 1..900) it.pingMs else 999 }
                    .thenByDescending { it.speedBps }
            )
            .take(maxResults)
    }
}
