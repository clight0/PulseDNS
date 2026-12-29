package com.pulsedns.app.model

import java.net.InetAddress
import java.net.URI

data class DnsServer(
    val id: String,
    val name: String,
    val dohUrl: String,
    val description: String,
    val bootstrapIps: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val isCustom: Boolean = false
)

object DnsPresetServers {
    const val CLOUDFLARE_ID = "cloudflare"
    const val GOOGLE_ID = "google"
    const val QUAD9_ID = "quad9"
    const val ADGUARD_ID = "adguard"
    const val CLOUDFLARE_SECURITY_ID = "cloudflare_security"

    val presets: List<DnsServer> = listOf(
        DnsServer(
            id = CLOUDFLARE_ID,
            name = "Cloudflare",
            dohUrl = "https://cloudflare-dns.com/dns-query",
            description = "Yüksek hız ve gizlilik odaklı, günlük tutmayan DNS-over-HTTPS.",
            bootstrapIps = listOf("1.1.1.1", "1.0.0.1"),
            tags = listOf("Hızlı", "Gizlilik")
        ),
        DnsServer(
            id = GOOGLE_ID,
            name = "Google Public DNS",
            dohUrl = "https://dns.google/dns-query",
            description = "Küresel anycast ağıyla kararlı ve düşük gecikmeli DNS çözümü.",
            bootstrapIps = listOf("8.8.8.8", "8.8.4.4"),
            tags = listOf("Kararlı", "Global")
        ),
        DnsServer(
            id = QUAD9_ID,
            name = "Quad9",
            dohUrl = "https://dns.quad9.net/dns-query",
            description = "Zararlı yazılım ve oltalama alan adlarını engelleyen güvenlik DNS'i.",
            bootstrapIps = listOf("9.9.9.9", "149.112.112.112"),
            tags = listOf("Güvenlik", "Koruma")
        ),
        DnsServer(
            id = ADGUARD_ID,
            name = "AdGuard DNS",
            dohUrl = "https://dns.adguard-dns.com/dns-query",
            description = "Reklam ve takipçi alan adlarını DNS düzeyinde filtreler.",
            bootstrapIps = listOf("94.140.14.14", "94.140.15.15"),
            tags = listOf("Reklam Engelleme", "Gizlilik")
        ),
        DnsServer(
            id = CLOUDFLARE_SECURITY_ID,
            name = "Cloudflare Güvenlik",
            dohUrl = "https://security.cloudflare-dns.com/dns-query",
            description = "Cloudflare hızı ile zararlı yazılım alan adlarına karşı ek koruma.",
            bootstrapIps = listOf("1.1.1.2", "1.0.0.2"),
            tags = listOf("Hızlı", "Güvenlik")
        )
    )

    val defaultServer: DnsServer = presets.first()
}

enum class VpnConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

data class VpnStats(
    val totalQueries: Long = 0L,
    val failedQueries: Long = 0L,
    val lastLatencyMs: Long? = null,
    val avgLatencyMs: Long? = null,
    val connectedSinceMs: Long? = null,
    val lastQueriedDomain: String? = null
)

sealed interface ServerTestResult {
    data object Idle : ServerTestResult
    data object Testing : ServerTestResult
    data class Success(val latencyMs: Long, val serverName: String) : ServerTestResult
    data class Failure(val message: String) : ServerTestResult
}

object DnsUrlValidator {
    private val ipv4Regex = Regex(
        "^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$"
    )

    fun validateDohUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return "DoH URL alanı boş bırakılamaz."
        if (trimmed.any { it.isWhitespace() }) return "URL boşluk içeremez."

        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return "Geçerli bir HTTPS URL'si girin."
        }

        if (!uri.scheme.equals("https", ignoreCase = true)) {
            return "DoH sunucu adresi https:// ile başlamalıdır."
        }
        val host = uri.host
        if (host.isNullOrBlank() || (!host.contains('.') && !host.contains(':'))) {
            return "Geçerli bir sunucu alan adı veya IP adresi girin."
        }
        return null
    }

    fun parseBootstrapIps(rawIps: String): Result<List<String>> {
        val trimmed = rawIps.trim()
        if (trimmed.isEmpty()) return Result.success(emptyList())

        val items = trimmed.split(",", ";", " ")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        for (ip in items) {
            if (!isValidIpLiteral(ip)) {
                return Result.failure(
                    IllegalArgumentException("Geçersiz bootstrap IP adresi: $ip")
                )
            }
        }
        return Result.success(items)
    }

    fun isValidIpLiteral(value: String): Boolean {
        if (ipv4Regex.matches(value)) return true
        if (!value.contains(':')) return false
        return try {
            InetAddress.getByName(value)
            // Ensure no hostname resolution occurred by validating characters strictly
            value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
        } catch (_: Exception) {
            false
        }
    }
}
