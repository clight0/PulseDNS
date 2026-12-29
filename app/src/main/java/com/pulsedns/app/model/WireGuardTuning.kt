package com.pulsedns.app.model

import java.util.Locale

enum class WireGuardDnsPreset(val id: String, val label: String, val dnsValue: String) {
    CLOUDFLARE_GOOGLE("cf_google", "1.1.1.1 + 8.8.8.8", "1.1.1.1, 8.8.8.8"),
    GOOGLE_QUAD9("google_q9", "8.8.8.8 + 9.9.9.9", "8.8.8.8, 9.9.9.9"),
    CLOUDFLARE_ONLY("cf", "1.1.1.1 + 1.0.0.1", "1.1.1.1, 1.0.0.1");

    companion object {
        fun fromId(raw: String?): WireGuardDnsPreset {
            return entries.firstOrNull { it.id == raw } ?: CLOUDFLARE_GOOGLE
        }
    }
}

/**
 * Client-side AmneziaWG DPI obfuscation presets.
 * Only modifies client-originated junk packets / mimicry packets (Jc, Jmin, Jmax, I1),
 * so they remain 100% compatible with standard WireGuard servers (including Cloudflare WARP).
 */
enum class WireGuardDpiMode(val id: String, val label: String, val description: String) {
    OFF("off", "Kapalı", "Standart WireGuard paketleri"),
    STANDARD("standard", "DPI Gizleme (Önerilen)", "Rastgele junk paketleri (Jc=4)"),
    STRONG_QUIC("strong_quic", "Güçlü DPI (Jc=8)", "Yoğun junk paketleri (40–128 B)");

    companion object {
        fun fromId(raw: String?): WireGuardDpiMode {
            return entries.firstOrNull { it.id == raw } ?: STANDARD
        }
    }
}

data class WireGuardTuningOptions(
    val ipv4Only: Boolean = true,
    val mtu: Int = DEFAULT_LOW_SPEED_MTU,
    val preferredWarpPort: Int = DEFAULT_PREFERRED_PORT,
    val dnsPreset: WireGuardDnsPreset = WireGuardDnsPreset.CLOUDFLARE_GOOGLE,
    val dpiMode: WireGuardDpiMode = WireGuardDpiMode.STANDARD,
    val keepaliveSeconds: Int = DEFAULT_LOW_SPEED_KEEPALIVE,
    val autoOptimizeOnStall: Boolean = true
) {
    companion object {
        const val MTU_ULTRA_LOW = 1180
        const val DEFAULT_LOW_SPEED_MTU = 1220
        const val MTU_STANDARD = 1280

        const val DEFAULT_PREFERRED_PORT = 4500
        const val DEFAULT_LOW_SPEED_KEEPALIVE = 15

        // QUIC v1 Initial-like signature packet (client-side only; ignored by non-AWG peers like WARP)
        const val QUIC_MIMICRY_I1 = "<b 0xc00000000108><r 8><b 0x0000440000><r 16>"

        val mtuOptions = listOf(
            MTU_ULTRA_LOW to "1180 (Çok Yavaş)",
            DEFAULT_LOW_SPEED_MTU to "1220 (Önerilen)",
            MTU_STANDARD to "1280 (Standart)"
        )

        val warpPortOptions = listOf(4500, 500, 1701, 2408)
    }
}

sealed interface WireGuardHealthStatus {
    data object Idle : WireGuardHealthStatus
    data class Verifying(val attemptLabel: String = "") : WireGuardHealthStatus
    data class Optimizing(val progressText: String) : WireGuardHealthStatus
    data class Healthy(
        val latencyMs: Long,
        val endpoint: String,
        val mtu: Int,
        val dpiMode: WireGuardDpiMode = WireGuardDpiMode.STANDARD
    ) : WireGuardHealthStatus
    data class Stalled(val reason: String) : WireGuardHealthStatus
}

data class WarpTuningCandidate(
    val endpoint: String,
    val mtu: Int,
    val ipv4Only: Boolean,
    val dpiMode: WireGuardDpiMode,
    val label: String
)

/**
 * Safe WireGuard / AmneziaWG config optimizer designed for slow, high-loss,
 * or DPI-restricted networks.
 */
object WireGuardTuningHelper {

    private val awgClientKeys = setOf("jc", "jmin", "jmax", "i1")

    private val warpHosts = listOf(
        "162.159.192.1",
        "162.159.192.8",
        "162.159.195.1",
        "162.159.195.2",
        "188.114.96.1",
        "188.114.97.1",
        "188.114.98.1",
        "188.114.99.1"
    )

    fun isWarpProfile(profile: WireGuardProfile): Boolean {
        if (profile.name.contains("warp", ignoreCase = true)) return true
        return isWarpEndpoint(profile.endpointPreview) || isWarpConfigText(profile.configText)
    }

    fun isWarpConfigText(configText: String): Boolean {
        val lower = configText.lowercase(Locale.US)
        return lower.contains("engage.cloudflareclient.com") ||
            lower.contains("162.159.192.") ||
            lower.contains("162.159.193.") ||
            lower.contains("162.159.195.") ||
            lower.contains("188.114.96.") ||
            lower.contains("188.114.97.") ||
            lower.contains("188.114.98.") ||
            lower.contains("188.114.99.")
    }

    fun isWarpEndpoint(endpoint: String): Boolean {
        val lower = endpoint.trim().lowercase(Locale.US)
        return lower.startsWith("engage.cloudflareclient.com") ||
            lower.startsWith("162.159.192.") ||
            lower.startsWith("162.159.193.") ||
            lower.startsWith("162.159.195.") ||
            lower.startsWith("188.114.96.") ||
            lower.startsWith("188.114.97.") ||
            lower.startsWith("188.114.98.") ||
            lower.startsWith("188.114.99.")
    }

    /**
     * Generates an ordered list of AmneziaWG/WARP endpoint, port, MTU, and DPI obfuscation
     * fallback candidates tailored for restricted/throttled ISP networks.
     */
    fun buildWarpFailoverCandidates(
        currentEndpoint: String,
        preferredPort: Int,
        startingMtu: Int
    ): List<WarpTuningCandidate> {
        val currentHost = extractEndpointHost(currentEndpoint).ifBlank { "162.159.192.8" }
        val safeMtu = startingMtu.coerceIn(1180, 1280)
        val altHosts = warpHosts.filterNot { it == currentHost }

        return listOf(
            WarpTuningCandidate(
                endpoint = "$currentHost:$preferredPort",
                mtu = safeMtu,
                ipv4Only = true,
                dpiMode = WireGuardDpiMode.STRONG_QUIC,
                label = "Güçlü DPI (QUIC) • Port $preferredPort • MTU $safeMtu"
            ),
            WarpTuningCandidate(
                endpoint = "${altHosts.firstOrNull() ?: "162.159.195.1"}:4500",
                mtu = WireGuardTuningOptions.MTU_ULTRA_LOW,
                ipv4Only = true,
                dpiMode = WireGuardDpiMode.STRONG_QUIC,
                label = "QUIC DPI • Port 4500 • MTU 1180"
            ),
            WarpTuningCandidate(
                endpoint = "$currentHost:500",
                mtu = WireGuardTuningOptions.MTU_ULTRA_LOW,
                ipv4Only = true,
                dpiMode = WireGuardDpiMode.STRONG_QUIC,
                label = "QUIC DPI • Port 500 • MTU 1180"
            ),
            WarpTuningCandidate(
                endpoint = "${altHosts.getOrNull(1) ?: "188.114.96.1"}:1701",
                mtu = WireGuardTuningOptions.MTU_ULTRA_LOW,
                ipv4Only = true,
                dpiMode = WireGuardDpiMode.STANDARD,
                label = "DPI Gizleme • 188.114.96.1:1701"
            ),
            WarpTuningCandidate(
                endpoint = "${altHosts.getOrNull(2) ?: "188.114.97.1"}:2408",
                mtu = WireGuardTuningOptions.MTU_ULTRA_LOW,
                ipv4Only = true,
                dpiMode = WireGuardDpiMode.STRONG_QUIC,
                label = "QUIC DPI • 188.114.97.1:2408"
            ),
            WarpTuningCandidate(
                endpoint = "${altHosts.getOrNull(3) ?: "188.114.98.1"}:4500",
                mtu = WireGuardTuningOptions.MTU_ULTRA_LOW,
                ipv4Only = true,
                dpiMode = WireGuardDpiMode.OFF,
                label = "Standart • 188.114.98.1:4500"
            )
        ).distinctBy { "${it.endpoint}|${it.mtu}|${it.dpiMode}" }
    }

    /**
     * Rewrites a WireGuard / AmneziaWG config with low-bandwidth optimizations and
     * optional client-side DPI obfuscation (Jc, Jmin, Jmax, I1) while preserving all crypto keys
     * and any server-matched AmneziaWG fields (S1-S4, H1-H4).
     */
    fun applyTuning(
        rawConfig: String,
        options: WireGuardTuningOptions,
        overrideEndpoint: String? = null,
        overrideMtu: Int? = null,
        overrideIpv4Only: Boolean? = null,
        overrideDpiMode: WireGuardDpiMode? = null
    ): String {
        val targetMtu = (overrideMtu ?: options.mtu).coerceIn(1140, 1420)
        val targetIpv4Only = overrideIpv4Only ?: options.ipv4Only
        val targetDpi = overrideDpiMode ?: options.dpiMode
        val lines = rawConfig.replace("\r\n", "\n").replace("\r", "\n").lines()

        val interfaceLines = mutableListOf<String>()
        val peerLines = mutableListOf<String>()
        var section = ""

        var sawMtu = false
        var sawDns = false
        var sawKeepalive = false
        var sawAllowedIps = false
        var sawEndpoint = false
        var hasServerSideAwgHeaders = false

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue

            when {
                line.equals("[Interface]", ignoreCase = true) -> section = "interface"
                line.equals("[Peer]", ignoreCase = true) -> section = "peer"
                else -> {
                    val eqIdx = line.indexOf('=')
                    if (eqIdx <= 0) continue
                    val key = line.substring(0, eqIdx).trim()
                    val value = line.substring(eqIdx + 1).trim()
                    val keyLower = key.lowercase(Locale.US)

                    if (section == "interface") {
                        if (keyLower in setOf("s1", "s2", "s3", "s4", "h1", "h2", "h3", "h4")) {
                            hasServerSideAwgHeaders = true
                        }
                        when (keyLower) {
                            "address" -> {
                                val filtered = if (targetIpv4Only) {
                                    filterIpv4Addresses(value)
                                } else {
                                    value
                                }
                                interfaceLines.add("Address = $filtered")
                            }
                            "dns" -> {
                                sawDns = true
                                interfaceLines.add("DNS = ${options.dnsPreset.dnsValue}")
                            }
                            "mtu" -> {
                                sawMtu = true
                                interfaceLines.add("MTU = $targetMtu")
                            }
                            in awgClientKeys -> {
                                // Only strip/rewrite client-side DPI keys if the profile isn't a custom server-matched AWG config
                                if (hasServerSideAwgHeaders) {
                                    interfaceLines.add("$key = $value")
                                }
                            }
                            else -> interfaceLines.add("$key = $value")
                        }
                    } else if (section == "peer") {
                        when (keyLower) {
                            "allowedips" -> {
                                sawAllowedIps = true
                                val nextAllowed = if (targetIpv4Only) {
                                    "0.0.0.0/0"
                                } else if (!value.contains("::/0")) {
                                    "0.0.0.0/0, ::/0"
                                } else {
                                    value
                                }
                                peerLines.add("AllowedIPs = $nextAllowed")
                            }
                            "endpoint" -> {
                                sawEndpoint = true
                                val nextEndpoint = overrideEndpoint ?: value
                                peerLines.add("Endpoint = $nextEndpoint")
                            }
                            "persistentkeepalive" -> {
                                sawKeepalive = true
                                peerLines.add("PersistentKeepalive = ${options.keepaliveSeconds}")
                            }
                            else -> peerLines.add("$key = $value")
                        }
                    }
                }
            }
        }

        if (!sawDns) interfaceLines.add("DNS = ${options.dnsPreset.dnsValue}")
        if (!sawMtu) interfaceLines.add("MTU = $targetMtu")

        // Inject client-side AmneziaWG DPI obfuscation (never alters server-matched headers)
        if (!hasServerSideAwgHeaders) {
            when (targetDpi) {
                WireGuardDpiMode.OFF -> Unit
                WireGuardDpiMode.STANDARD -> {
                    interfaceLines.add("Jc = 4")
                    interfaceLines.add("Jmin = 40")
                    interfaceLines.add("Jmax = 70")
                }
                WireGuardDpiMode.STRONG_QUIC -> {
                    interfaceLines.add("Jc = 8")
                    interfaceLines.add("Jmin = 40")
                    interfaceLines.add("Jmax = 128")
                }
            }
        }

        if (!sawAllowedIps) {
            peerLines.add(if (targetIpv4Only) "AllowedIPs = 0.0.0.0/0" else "AllowedIPs = 0.0.0.0/0, ::/0")
        }
        if (!sawEndpoint && !overrideEndpoint.isNullOrBlank()) {
            peerLines.add("Endpoint = $overrideEndpoint")
        }
        if (!sawKeepalive) {
            peerLines.add("PersistentKeepalive = ${options.keepaliveSeconds}")
        }

        return buildString {
            appendLine("[Interface]")
            interfaceLines.forEach { appendLine(it) }
            appendLine()
            appendLine("[Peer]")
            peerLines.forEach { appendLine(it) }
        }.trim()
    }

    fun extractEndpointHost(endpoint: String): String {
        val trimmed = endpoint.trim()
        return if (trimmed.startsWith("[")) {
            trimmed.substringAfter("[").substringBefore("]")
        } else {
            trimmed.substringBeforeLast(":")
        }
    }

    fun extractConfigField(configText: String, fieldName: String): String? {
        for (line in configText.lines()) {
            val trimmed = line.trim()
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx <= 0) continue
            val key = trimmed.substring(0, eqIdx).trim()
            if (key.equals(fieldName, ignoreCase = true)) {
                return trimmed.substring(eqIdx + 1).trim()
            }
        }
        return null
    }

    private fun filterIpv4Addresses(addressField: String): String {
        val parts = addressField.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val ipv4Only = parts.filterNot { it.contains(':') }
        return if (ipv4Only.isNotEmpty()) ipv4Only.joinToString(", ") else addressField
    }
}
