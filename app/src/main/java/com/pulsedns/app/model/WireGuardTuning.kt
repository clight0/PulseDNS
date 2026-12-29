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

data class WireGuardTuningOptions(
    val ipv4Only: Boolean = true,
    val mtu: Int = DEFAULT_LOW_SPEED_MTU,
    val preferredWarpPort: Int = DEFAULT_PREFERRED_PORT,
    val dnsPreset: WireGuardDnsPreset = WireGuardDnsPreset.CLOUDFLARE_GOOGLE,
    val keepaliveSeconds: Int = DEFAULT_LOW_SPEED_KEEPALIVE,
    val autoOptimizeOnStall: Boolean = true
) {
    companion object {
        const val MTU_ULTRA_LOW = 1180
        const val DEFAULT_LOW_SPEED_MTU = 1220
        const val MTU_STANDARD = 1280

        const val DEFAULT_PREFERRED_PORT = 4500
        const val DEFAULT_LOW_SPEED_KEEPALIVE = 15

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
    data class Healthy(val latencyMs: Long, val endpoint: String, val mtu: Int) : WireGuardHealthStatus
    data class Stalled(val reason: String) : WireGuardHealthStatus
}

data class WarpTuningCandidate(
    val endpoint: String,
    val mtu: Int,
    val ipv4Only: Boolean,
    val label: String
)

/**
 * Safe WireGuard config optimizer designed for slow, high-loss, or ISP-throttled networks.
 */
object WireGuardTuningHelper {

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
     * Generates an ordered list of WARP endpoint/port/MTU fallback candidates
     * prioritizing NAT-T port 4500, IKE 500, alternative IP blocks, and lower MTU values.
     */
    fun buildWarpFailoverCandidates(
        currentEndpoint: String,
        preferredPort: Int,
        startingMtu: Int
    ): List<WarpTuningCandidate> {
        val currentHost = extractEndpointHost(currentEndpoint).ifBlank { "162.159.192.8" }
        val portOrder = buildList {
            add(preferredPort)
            for (p in WireGuardTuningOptions.warpPortOptions) {
                if (p != preferredPort) add(p)
            }
        }

        val candidates = mutableListOf<WarpTuningCandidate>()
        // 1) Try alternative ports on current host with low MTU
        for (port in portOrder) {
            candidates.add(
                WarpTuningCandidate(
                    endpoint = "$currentHost:$port",
                    mtu = startingMtu.coerceIn(1180, 1280),
                    ipv4Only = true,
                    label = "Port $port • MTU $startingMtu"
                )
            )
        }
        // 2) Try different Cloudflare anycast IP blocks with port 4500 and ultra-low MTU 1180
        val altHosts = warpHosts.filterNot { it == currentHost }
        for (host in altHosts.take(4)) {
            candidates.add(
                WarpTuningCandidate(
                    endpoint = "$host:4500",
                    mtu = WireGuardTuningOptions.MTU_ULTRA_LOW,
                    ipv4Only = true,
                    label = "$host:4500 • MTU 1180"
                )
            )
        }
        // 3) Try port 500 on first two alt hosts with ultra-low MTU 1180
        for (host in altHosts.take(2)) {
            candidates.add(
                WarpTuningCandidate(
                    endpoint = "$host:500",
                    mtu = WireGuardTuningOptions.MTU_ULTRA_LOW,
                    ipv4Only = true,
                    label = "$host:500 • MTU 1180"
                )
            )
        }
        return candidates.distinctBy { "${it.endpoint}|${it.mtu}|${it.ipv4Only}" }
    }

    /**
     * Rewrites a WireGuard wg-quick config with low-bandwidth optimizations (MTU, IPv4-only,
     * keepalive, resilient DNS, and optional endpoint swap) while preserving all crypto keys.
     */
    fun applyTuning(
        rawConfig: String,
        options: WireGuardTuningOptions,
        overrideEndpoint: String? = null,
        overrideMtu: Int? = null,
        overrideIpv4Only: Boolean? = null
    ): String {
        val targetMtu = (overrideMtu ?: options.mtu).coerceIn(1140, 1420)
        val targetIpv4Only = overrideIpv4Only ?: options.ipv4Only
        val lines = rawConfig.replace("\r\n", "\n").replace("\r", "\n").lines()

        val interfaceLines = mutableListOf<String>()
        val peerLines = mutableListOf<String>()
        var section = ""

        var sawMtu = false
        var sawDns = false
        var sawKeepalive = false
        var sawAllowedIps = false
        var sawEndpoint = false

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
