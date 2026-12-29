package com.pulsedns.app.model

import java.util.Locale

enum class VpnEngineMode(val label: String, val shortLabel: String) {
    TCP_443_OPENVPN("TCP 443 (HTTPS Gibi)", "TCP 443"),
    UDP_AMNEZIA_WG("UDP (AmneziaWG)", "UDP • WG")
}

data class OpenVpnServer(
    val id: String,
    val name: String,
    val hostName: String,
    val ip: String,
    val port: Int,
    val protocol: String,
    val countryLong: String,
    val countryShort: String,
    val pingMs: Int,
    val speedBps: Long,
    val ovpnConfig: String,
    val isCustom: Boolean = false
) {
    val speedMbps: Double
        get() = speedBps / 1_000_000.0

    val formattedSpeed: String
        get() = when {
            speedBps <= 0L -> "Bilinmiyor"
            speedMbps >= 100.0 -> String.format(Locale.US, "%.0f Mbps", speedMbps)
            speedMbps >= 1.0 -> String.format(Locale.US, "%.1f Mbps", speedMbps)
            else -> String.format(Locale.US, "%.0f Kbps", speedBps / 1_000.0)
        }

    val countryFlag: String
        get() {
            val code = countryShort.uppercase(Locale.US)
            if (code.length != 2 || !code.all { it in 'A'..'Z' }) return "🌐"
            val first = 0x1F1E6 + (code[0] - 'A')
            val second = 0x1F1E6 + (code[1] - 'A')
            return String(Character.toChars(first)) + String(Character.toChars(second))
        }

    val endpointPreview: String
        get() = "$ip:$port (${protocol.uppercase(Locale.US)})"
}

sealed interface OpenVpnHealthStatus {
    data object Idle : OpenVpnHealthStatus
    data class Verifying(val message: String = "TCP 443 tüneli doğrulanıyor...") : OpenVpnHealthStatus
    data class Switching(val message: String) : OpenVpnHealthStatus
    data class Healthy(
        val latencyMs: Long,
        val endpoint: String,
        val countryCode: String
    ) : OpenVpnHealthStatus
    data class Stalled(val reason: String) : OpenVpnHealthStatus
}

data class ParsedOpenVpnMetadata(
    val normalizedConfig: String,
    val host: String,
    val port: Int,
    val protocol: String,
    val suggestedName: String
)

/**
 * Pure Kotlin OpenVPN (.ovpn) validator and sanitizer optimized for OpenVPN 3 (libovpn3.so)
 * and restricted networks preferring TCP 443 HTTPS-like transport.
 */
object OpenVpnConfigHelper {

    private val remoteRegex = Regex("^remote\\s+(\\S+)\\s+(\\d+)(?:\\s+(tcp|tcp-client|tcp4|tcp6|udp|udp4|udp6))?$", RegexOption.IGNORE_CASE)
    private val protoRegex = Regex("^proto\\s+(tcp|tcp-client|tcp4|tcp6|udp|udp4|udp6)$", RegexOption.IGNORE_CASE)
    private val cipherRegex = Regex("^cipher\\s+(\\S+)$", RegexOption.IGNORE_CASE)
    private val dataCiphersRegex = Regex("^data-ciphers\\s+(.+)$", RegexOption.IGNORE_CASE)

    // Options that are Windows-only or unsupported/problematic in OpenVPN 3 C++ mobile client
    private val strippedDirectivePrefixes = listOf(
        "block-outside-dns",
        "register-dns",
        "route-method",
        "route-delay",
        "ip-win32",
        "dhcp-option win",
        "comp-lzo",
        "compress",
        "explicit-exit-notify",
        "win-sys",
        "status ",
        "log ",
        "log-append ",
        "management "
    )

    fun parseAndSanitize(
        rawConfig: String,
        fallbackName: String? = null
    ): Result<ParsedOpenVpnMetadata> {
        val cleaned = sanitizeLines(rawConfig)
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("OpenVPN (.ovpn) dosyası boş."))
        }

        val normalized = cleaned.joinToString("\n")
        val lower = normalized.lowercase(Locale.US)
        if (!lower.contains("<ca>") || !lower.contains("</ca>")) {
            return Result.failure(IllegalArgumentException(".ovpn dosyasında <ca> sertifikası eksik."))
        }

        val hasClientCert = lower.contains("<cert>") && lower.contains("<key>")
        val hasAuthUserPass = cleaned.any { it.equals("auth-user-pass", ignoreCase = true) || it.startsWith("auth-user-pass ", ignoreCase = true) }
        if (!hasClientCert && !hasAuthUserPass) {
            return Result.failure(IllegalArgumentException(".ovpn dosyasında istemci sertifikası (<cert>/<key>) bulunamadı."))
        }

        var host: String? = null
        var port: Int? = null
        var protocol = "udp"
        var hasClient = false
        var hasDevTun = false
        var legacyCipher: String? = null
        var hasDataCiphers = false
        var hasDataCiphersFallback = false

        val finalLines = mutableListOf<String>()
        var insideBlock = false

        for (line in cleaned) {
            if (line.startsWith("<") && line.endsWith(">")) {
                if (!line.startsWith("</")) insideBlock = true
                else insideBlock = false
                finalLines.add(line)
                continue
            }

            if (insideBlock) {
                finalLines.add(line)
                continue
            }

            val remoteMatch = remoteRegex.matchEntire(line)
            if (remoteMatch != null) {
                if (host == null) {
                    host = remoteMatch.groupValues[1]
                    port = remoteMatch.groupValues[2].toIntOrNull()
                    val remoteProto = remoteMatch.groupValues.getOrNull(3)?.lowercase(Locale.US)
                    if (!remoteProto.isNullOrBlank()) {
                        protocol = normalizeProto(remoteProto)
                    }
                }
                finalLines.add(line)
                continue
            }

            val protoMatch = protoRegex.matchEntire(line)
            if (protoMatch != null) {
                val p = normalizeProto(protoMatch.groupValues[1])
                protocol = p
                finalLines.add(if (p == "tcp") "proto tcp-client" else "proto udp")
                continue
            }

            if (line.equals("client", ignoreCase = true)) {
                hasClient = true
            } else if (line.startsWith("dev tun", ignoreCase = true)) {
                hasDevTun = true
            }

            val cipherMatch = cipherRegex.matchEntire(line)
            if (cipherMatch != null) {
                legacyCipher = cipherMatch.groupValues[1]
            }
            if (dataCiphersRegex.matches(line)) {
                hasDataCiphers = true
            }
            if (line.startsWith("data-ciphers-fallback ", ignoreCase = true)) {
                hasDataCiphersFallback = true
            }

            finalLines.add(line)
        }

        if (host.isNullOrBlank() || port == null || port !in 1..65535) {
            return Result.failure(IllegalArgumentException(".ovpn dosyasında geçerli bir 'remote <ip> <port>' satırı bulunamadı."))
        }

        // Inject client / dev tun if missing
        val headerLines = mutableListOf<String>()
        if (!hasClient) headerLines.add("client")
        if (!hasDevTun) headerLines.add("dev tun")
        if (!hasDataCiphers && !legacyCipher.isNullOrBlank()) {
            headerLines.add("data-ciphers $legacyCipher")
        }
        if (!hasDataCiphersFallback && !legacyCipher.isNullOrBlank()) {
            headerLines.add("data-ciphers-fallback $legacyCipher")
        }

        val combinedLines = headerLines + finalLines
        val finalConfig = combinedLines.joinToString("\n")
        val derivedName = fallbackName
            ?.substringAfterLast('/')
            ?.removeSuffix(".ovpn")
            ?.removeSuffix(".txt")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "OpenVPN • $host:$port"

        return Result.success(
            ParsedOpenVpnMetadata(
                normalizedConfig = finalConfig,
                host = host,
                port = port,
                protocol = protocol,
                suggestedName = derivedName
            )
        )
    }

    private fun sanitizeLines(rawConfig: String): List<String> {
        val result = mutableListOf<String>()
        var insideBlock = false

        val lines = rawConfig
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .lines()

        for (raw in lines) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.startsWith("<") && trimmed.endsWith(">")) {
                insideBlock = !trimmed.startsWith("</")
                result.add(trimmed)
                continue
            }
            if (insideBlock) {
                result.add(trimmed)
                continue
            }
            if (trimmed.startsWith("#") || trimmed.startsWith(";")) continue

            val lower = trimmed.lowercase(Locale.US)
            if (strippedDirectivePrefixes.any { lower == it || lower.startsWith(it) }) {
                continue
            }
            result.add(trimmed)
        }
        return result
    }

    private fun normalizeProto(raw: String): String {
        return if (raw.lowercase(Locale.US).startsWith("tcp")) "tcp" else "udp"
    }
}
