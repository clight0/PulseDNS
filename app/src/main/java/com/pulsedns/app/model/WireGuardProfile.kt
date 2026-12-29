package com.pulsedns.app.model

import java.util.Base64
import java.util.Locale

enum class AppProtectionMode {
    DNS_ONLY,
    WIREGUARD_VPN
}

data class WireGuardProfile(
    val id: String,
    val name: String,
    val configText: String,
    val endpointPreview: String,
    val addressPreview: String,
    val dnsPreview: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class WireGuardTrafficStats(
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val connectedSinceMs: Long? = null
)

data class ParsedWireGuardMetadata(
    val normalizedConfig: String,
    val endpoint: String,
    val address: String,
    val dns: String,
    val suggestedName: String
)

/**
 * Pure Kotlin WireGuard wg-quick (.conf) validator and metadata extractor.
 */
object WireGuardConfigHelper {

    fun parseAndValidate(
        rawConfig: String,
        fallbackName: String? = null
    ): Result<ParsedWireGuardMetadata> {
        val normalizedLines = rawConfig
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .lines()
            .map { it.trim() }

        var section = ""
        var privateKey: String? = null
        var address: String? = null
        var dns: String? = null
        var peerPublicKey: String? = null
        var endpoint: String? = null
        var allowedIps: String? = null
        var hasInterfaceSection = false
        var hasPeerSection = false

        val cleanLines = mutableListOf<String>()

        for (line in normalizedLines) {
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue
            val stripped = stripInlineComment(line)
            if (stripped.isEmpty()) continue

            when {
                stripped.equals("[Interface]", ignoreCase = true) -> {
                    section = "interface"
                    hasInterfaceSection = true
                    cleanLines.add("[Interface]")
                }
                stripped.equals("[Peer]", ignoreCase = true) -> {
                    section = "peer"
                    hasPeerSection = true
                    cleanLines.add("[Peer]")
                }
                else -> {
                    val eqIndex = stripped.indexOf('=')
                    if (eqIndex <= 0) {
                        return Result.failure(
                            IllegalArgumentException("Geçersiz yapılandırma satırı: $stripped")
                        )
                    }
                    val key = stripped.substring(0, eqIndex).trim()
                    val value = stripped.substring(eqIndex + 1).trim()
                    if (value.isEmpty()) continue

                    when (section) {
                        "interface" -> when (key.lowercase(Locale.US)) {
                            "privatekey" -> privateKey = value
                            "address" -> address = value
                            "dns" -> dns = value
                        }
                        "peer" -> when (key.lowercase(Locale.US)) {
                            "publickey" -> peerPublicKey = value
                            "endpoint" -> endpoint = value
                            "allowedips" -> allowedIps = value
                        }
                        else -> {
                            return Result.failure(
                                IllegalArgumentException("Yapılandırma [Interface] bölümü ile başlamalıdır.")
                            )
                        }
                    }
                    cleanLines.add("$key = $value")
                }
            }
        }

        if (!hasInterfaceSection) {
            return Result.failure(IllegalArgumentException("[Interface] bölümü bulunamadı."))
        }
        if (!hasPeerSection) {
            return Result.failure(IllegalArgumentException("[Peer] bölümü bulunamadı."))
        }
        if (privateKey.isNullOrBlank() || !isValidWireGuardKey(privateKey)) {
            return Result.failure(IllegalArgumentException("Geçerli bir PrivateKey bulunamadı."))
        }
        if (address.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("[Interface] içinde Address alanı eksik."))
        }
        if (peerPublicKey.isNullOrBlank() || !isValidWireGuardKey(peerPublicKey)) {
            return Result.failure(IllegalArgumentException("[Peer] içinde geçerli bir PublicKey bulunamadı."))
        }
        if (endpoint.isNullOrBlank() || !endpoint.contains(':')) {
            return Result.failure(IllegalArgumentException("[Peer] içinde geçerli bir Endpoint (host:port) bulunamadı."))
        }

        // If AllowedIPs was omitted in a minimal config, default to full-tunnel routing
        if (allowedIps.isNullOrBlank()) {
            cleanLines.add("AllowedIPs = 0.0.0.0/0, ::/0")
        }

        // Ensure a safe default DNS is configured if the profile didn't specify one
        val finalDns = if (dns.isNullOrBlank()) {
            val interfaceIdx = cleanLines.indexOfFirst { it.equals("[Interface]", ignoreCase = true) }
            if (interfaceIdx >= 0) {
                cleanLines.add(interfaceIdx + 1, "DNS = 1.1.1.1, 1.0.0.1")
            }
            "1.1.1.1, 1.0.0.1"
        } else {
            dns
        }

        val derivedName = deriveProfileName(fallbackName, endpoint)

        return Result.success(
            ParsedWireGuardMetadata(
                normalizedConfig = cleanLines.joinToString("\n"),
                endpoint = endpoint,
                address = address,
                dns = finalDns,
                suggestedName = derivedName
            )
        )
    }

    fun isValidWireGuardKey(key: String): Boolean {
        val trimmed = key.trim()
        if (trimmed.length != 44 || !trimmed.endsWith('=')) return false
        return try {
            Base64.getDecoder().decode(trimmed).size == 32
        } catch (_: Exception) {
            false
        }
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }

    private fun stripInlineComment(line: String): String {
        val hashIndex = line.indexOf('#')
        return if (hashIndex >= 0) line.substring(0, hashIndex).trim() else line.trim()
    }

    private fun deriveProfileName(fallbackName: String?, endpoint: String): String {
        val cleanFallback = fallbackName
            ?.substringAfterLast('/')
            ?.removeSuffix(".conf")
            ?.removeSuffix(".txt")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (cleanFallback != null) return cleanFallback

        val hostPart = if (endpoint.startsWith("[")) {
            endpoint.substringAfter("[").substringBefore("]")
        } else {
            endpoint.substringBeforeLast(":")
        }
        return "WG • $hostPart"
    }
}
