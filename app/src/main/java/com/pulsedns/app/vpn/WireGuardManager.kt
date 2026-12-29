package com.pulsedns.app.vpn

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import android.util.Log
import com.pulsedns.app.data.WireGuardRepository
import com.pulsedns.app.model.AppProtectionMode
import com.pulsedns.app.model.VpnEngineMode
import com.pulsedns.app.model.WireGuardDpiMode
import com.pulsedns.app.model.WireGuardHealthStatus
import com.pulsedns.app.model.WireGuardProfile
import com.pulsedns.app.model.WireGuardTuningHelper
import com.pulsedns.app.model.WireGuardTuningOptions
import com.pulsedns.app.net.TunnelHealthChecker
import com.pulsedns.app.net.TunnelProbeResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.amnezia.awg.backend.GoBackend
import org.amnezia.awg.backend.NoopTunnelActionHandler
import org.amnezia.awg.backend.Tunnel
import org.amnezia.awg.config.Config
import java.io.BufferedReader
import java.io.StringReader

/**
 * Manages userspace AmneziaWG / WireGuard full-tunnel VPN lifecycle via [GoBackend]
 * with DPI-bypass obfuscation (junk packets Jc/Jmin/Jmax),
 * low-bandwidth tuning (IPv4-only, MTU 1220/1180, keepalive 15s),
 * real HTTP 204 health checks, and automatic failover.
 */
class WireGuardManager(
    private val appContext: Context,
    private val repository: WireGuardRepository,
    private val openVpnManagerProvider: (() -> OpenVpnManager)? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateMutex = Mutex()

    @Volatile
    private var backend: GoBackend? = null

    private var statsJob: Job? = null
    private var healthJob: Job? = null

    private val tunnel = object : Tunnel {
        override fun getName(): String = WG_INTERFACE_NAME

        override fun isIpv4ResolutionPreferred(): Boolean = true

        override fun onStateChange(newState: Tunnel.State) {
            Log.i(TAG, "AmneziaWG tunnel state changed: $newState")
            if (newState == Tunnel.State.DOWN &&
                VpnStateHolder.connectedMode.value == AppProtectionMode.WIREGUARD_VPN
            ) {
                statsJob?.cancel()
                statsJob = null
                WireGuardForegroundService.stop(appContext)
                VpnStateHolder.setDisconnected(expectedMode = AppProtectionMode.WIREGUARD_VPN)
                requestTileRefresh()
            }
        }
    }

    private fun getOrCreateBackend(): GoBackend {
        return backend ?: synchronized(this) {
            backend ?: GoBackend(appContext, NoopTunnelActionHandler()).also { backend = it }
        }
    }

    fun connectSelectedAsync() {
        scope.launch {
            val profile = repository.getCurrentSettings().selectedProfile
            if (profile == null) {
                VpnStateHolder.setError("Önce bir WireGuard yapılandırması (.conf veya QR) ekleyin.")
                return@launch
            }
            connect(profile)
        }
    }

    fun connectAsync(profile: WireGuardProfile) {
        scope.launch {
            connect(profile)
        }
    }

    fun optimizeCurrentProfileAsync() {
        scope.launch {
            val settings = repository.getCurrentSettings()
            val profile = settings.selectedProfile ?: run {
                VpnStateHolder.setError("Optimize edilecek bir WireGuard profili seçili değil.")
                return@launch
            }
            if (VpnStateHolder.connectedMode.value == AppProtectionMode.DNS_ONLY) {
                DnsVpnService.stop(appContext)
                delay(250L)
            }
            runAutoOptimization(profile, settings.tuning)
        }
    }

    fun recheckHealthAsync() {
        scope.launch {
            val profile = VpnStateHolder.activeWgProfile.value ?: return@launch
            val tuning = repository.getCurrentSettings().tuning
            val currentEndpoint = WireGuardTuningHelper.extractConfigField(profile.configText, "Endpoint")
                ?: profile.endpointPreview
            VpnStateHolder.setWgHealthStatus(WireGuardHealthStatus.Verifying("Tünel test ediliyor..."))
            when (val res = TunnelHealthChecker.probe(timeoutSeconds = 6L)) {
                is TunnelProbeResult.Healthy -> {
                    VpnStateHolder.setWgHealthStatus(
                        WireGuardHealthStatus.Healthy(
                            latencyMs = res.latencyMs,
                            endpoint = currentEndpoint,
                            mtu = tuning.mtu,
                            dpiMode = tuning.dpiMode
                        )
                    )
                }
                is TunnelProbeResult.Stalled -> {
                    VpnStateHolder.setWgHealthStatus(
                        WireGuardHealthStatus.Stalled(
                            "Tünel bağlı görünüyor ancak internet akışı durdu (${res.reason})."
                        )
                    )
                }
            }
        }
    }

    fun disconnectAsync() {
        scope.launch {
            disconnect()
        }
    }

    suspend fun connect(profile: WireGuardProfile) = withContext(Dispatchers.IO) {
        healthJob?.cancel()
        val settings = repository.getCurrentSettings()
        val tuning = settings.tuning

        val currentHost = WireGuardTuningHelper.extractEndpointHost(profile.endpointPreview)
        val tunedEndpointOverride = if (WireGuardTuningHelper.isWarpProfile(profile) && currentHost.isNotBlank()) {
            "$currentHost:${tuning.preferredWarpPort}"
        } else {
            null
        }
        val tunedConfig = WireGuardTuningHelper.applyTuning(
            rawConfig = profile.configText,
            options = tuning,
            overrideEndpoint = tunedEndpointOverride
        )
        val activeEndpoint = WireGuardTuningHelper.extractConfigField(tunedConfig, "Endpoint")
            ?: profile.endpointPreview
        val tunedProfile = profile.copy(
            configText = tunedConfig,
            endpointPreview = activeEndpoint,
            addressPreview = WireGuardTuningHelper.extractConfigField(tunedConfig, "Address") ?: profile.addressPreview,
            dnsPreview = WireGuardTuningHelper.extractConfigField(tunedConfig, "DNS") ?: profile.dnsPreview
        )

        val started = bringUpTunnel(tunedProfile)
        if (!started) return@withContext

        healthJob = scope.launch {
            VpnStateHolder.setWgHealthStatus(WireGuardHealthStatus.Verifying("Bağlantı test ediliyor..."))
            delay(1_200L)

            when (val probe = TunnelHealthChecker.probe(timeoutSeconds = 6L)) {
                is TunnelProbeResult.Healthy -> {
                    VpnStateHolder.setWgHealthStatus(
                        WireGuardHealthStatus.Healthy(
                            latencyMs = probe.latencyMs,
                            endpoint = activeEndpoint,
                            mtu = tuning.mtu,
                            dpiMode = tuning.dpiMode
                        )
                    )
                    Log.i(TAG, "Tunnel healthy (${probe.latencyMs} ms) via $activeEndpoint MTU ${tuning.mtu} DPI=${tuning.dpiMode}")
                }
                is TunnelProbeResult.Stalled -> {
                    Log.w(TAG, "Initial probe stalled via $activeEndpoint DPI=${tuning.dpiMode}: ${probe.reason}")
                    if (tuning.autoOptimizeOnStall) {
                        runAutoOptimization(profile, tuning)
                    } else {
                        VpnStateHolder.setWgHealthStatus(
                            WireGuardHealthStatus.Stalled(
                                "Tünel açıldı fakat internet yanıt vermiyor. Otomatik Onar'ı deneyin."
                            )
                        )
                    }
                }
            }
        }
    }

    private suspend fun runAutoOptimization(
        baseProfile: WireGuardProfile,
        tuning: WireGuardTuningOptions
    ) {
        if (!WireGuardTuningHelper.isWarpProfile(baseProfile)) {
            val attempts = listOf(
                Pair(WireGuardDpiMode.STRONG_QUIC, 1220),
                Pair(WireGuardDpiMode.STRONG_QUIC, 1180),
                Pair(WireGuardDpiMode.STANDARD, 1180)
            )
            for ((dpi, mtu) in attempts) {
                VpnStateHolder.setWgHealthStatus(
                    WireGuardHealthStatus.Optimizing("${dpi.label} • MTU $mtu deneniyor...")
                )
                val tunedConfig = WireGuardTuningHelper.applyTuning(
                    rawConfig = baseProfile.configText,
                    options = tuning,
                    overrideMtu = mtu,
                    overrideIpv4Only = true,
                    overrideDpiMode = dpi
                )
                val candidateProfile = baseProfile.copy(configText = tunedConfig)
                if (!bringUpTunnel(candidateProfile)) continue
                delay(1_100L)
                val probe = TunnelHealthChecker.probe(timeoutSeconds = 5L)
                if (probe is TunnelProbeResult.Healthy) {
                    repository.setMtu(mtu)
                    repository.setDpiMode(dpi)
                    repository.setIpv4Only(true)
                    VpnStateHolder.setWgHealthStatus(
                        WireGuardHealthStatus.Healthy(
                            latencyMs = probe.latencyMs,
                            endpoint = candidateProfile.endpointPreview,
                            mtu = mtu,
                            dpiMode = dpi
                        )
                    )
                    return
                }
            }
            VpnStateHolder.setWgHealthStatus(
                WireGuardHealthStatus.Stalled("Bu ağda seçili sunucudan internet yanıtı alınamadı.")
            )
            return
        }

        val candidates = WireGuardTuningHelper.buildWarpFailoverCandidates(
            currentEndpoint = baseProfile.endpointPreview,
            preferredPort = tuning.preferredWarpPort,
            startingMtu = tuning.mtu
        ).take(MAX_AUTO_OPTIMIZE_ATTEMPTS)

        for ((index, candidate) in candidates.withIndex()) {
            VpnStateHolder.setWgHealthStatus(
                WireGuardHealthStatus.Optimizing(
                    "Kısıtlı ağ aşılıyor (${index + 1}/${candidates.size}): ${candidate.label}"
                )
            )
            val tunedConfig = WireGuardTuningHelper.applyTuning(
                rawConfig = baseProfile.configText,
                options = tuning,
                overrideEndpoint = candidate.endpoint,
                overrideMtu = candidate.mtu,
                overrideIpv4Only = candidate.ipv4Only,
                overrideDpiMode = candidate.dpiMode
            )
            val addressPreview = WireGuardTuningHelper.extractConfigField(tunedConfig, "Address")
                ?: baseProfile.addressPreview
            val dnsPreview = WireGuardTuningHelper.extractConfigField(tunedConfig, "DNS")
                ?: baseProfile.dnsPreview
            val candidateProfile = baseProfile.copy(
                configText = tunedConfig,
                endpointPreview = candidate.endpoint,
                addressPreview = addressPreview,
                dnsPreview = dnsPreview
            )

            if (!bringUpTunnel(candidateProfile)) continue
            delay(1_100L)

            val probe = TunnelHealthChecker.probe(timeoutSeconds = 5L)
            if (probe is TunnelProbeResult.Healthy) {
                val workingPort = candidate.endpoint.substringAfterLast(":").toIntOrNull()
                    ?: tuning.preferredWarpPort
                repository.setPreferredWarpPort(workingPort)
                repository.setMtu(candidate.mtu)
                repository.setDpiMode(candidate.dpiMode)
                repository.setIpv4Only(candidate.ipv4Only)
                repository.updateProfileConfig(
                    profileId = baseProfile.id,
                    newConfigText = tunedConfig,
                    newEndpointPreview = candidate.endpoint,
                    newAddressPreview = addressPreview,
                    newDnsPreview = dnsPreview
                )
                VpnStateHolder.setWgHealthStatus(
                    WireGuardHealthStatus.Healthy(
                        latencyMs = probe.latencyMs,
                        endpoint = candidate.endpoint,
                        mtu = candidate.mtu,
                        dpiMode = candidate.dpiMode
                    )
                )
                Log.i(TAG, "Auto-optimize succeeded: ${candidate.endpoint} MTU ${candidate.mtu} DPI=${candidate.dpiMode}")
                return
            }
        }

        VpnStateHolder.setWgHealthStatus(
            WireGuardHealthStatus.Stalled(
                "Bu ağ tüm UDP VPN portlarını engelliyor olabilir. Yedekli Şifreli DNS (DoH) modunu veya farklı bir ağ deneyin."
            )
        )
    }

    private suspend fun bringUpTunnel(profile: WireGuardProfile): Boolean = withContext(Dispatchers.IO) {
        stateMutex.withLock {
            try {
                when {
                    VpnStateHolder.connectedMode.value == AppProtectionMode.DNS_ONLY -> {
                        DnsVpnService.stop(appContext)
                        delay(250L)
                    }
                    VpnStateHolder.connectedMode.value == AppProtectionMode.WIREGUARD_VPN &&
                        VpnStateHolder.activeVpnEngine.value == VpnEngineMode.TCP_443_OPENVPN -> {
                        openVpnManagerProvider?.invoke()?.disconnect()
                        delay(250L)
                    }
                }

                VpnStateHolder.setWgConnecting(profile)
                requestTileRefresh()

                val wgConfig = BufferedReader(StringReader(profile.configText)).use { reader ->
                    Config.parse(reader)
                }

                val goBackend = getOrCreateBackend()

                try {
                    if (goBackend.getState(tunnel) == Tunnel.State.UP) {
                        goBackend.setState(tunnel, Tunnel.State.DOWN, null)
                        delay(150L)
                    }
                } catch (_: Exception) {
                }

                WireGuardForegroundService.start(appContext, profile.name)
                goBackend.setState(tunnel, Tunnel.State.UP, wgConfig)

                VpnStateHolder.setWgConnected(profile)
                startTrafficPolling(goBackend)
                requestTileRefresh()
                Log.i(TAG, "AmneziaWG tunnel UP: ${profile.name} (${profile.endpointPreview})")
                true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start AmneziaWG tunnel", e)
                statsJob?.cancel()
                statsJob = null
                WireGuardForegroundService.stop(appContext)
                VpnStateHolder.setError(
                    "VPN başlatılamadı: ${e.message ?: "Geçersiz yapılandırma veya izin eksik"}"
                )
                requestTileRefresh()
                false
            }
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        healthJob?.cancel()
        healthJob = null
        stateMutex.withLock {
            statsJob?.cancel()
            statsJob = null
            try {
                val goBackend = backend
                if (goBackend != null && goBackend.getState(tunnel) == Tunnel.State.UP) {
                    goBackend.setState(tunnel, Tunnel.State.DOWN, null)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error stopping AmneziaWG tunnel", e)
            } finally {
                WireGuardForegroundService.stop(appContext)
                VpnStateHolder.setDisconnected(expectedMode = AppProtectionMode.WIREGUARD_VPN)
                requestTileRefresh()
            }
        }
    }

    private fun startTrafficPolling(goBackend: GoBackend) {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (isActive && VpnStateHolder.connectedMode.value == AppProtectionMode.WIREGUARD_VPN) {
                try {
                    val stats = goBackend.getStatistics(tunnel)
                    VpnStateHolder.updateWgTraffic(
                        rxBytes = stats.totalRx(),
                        txBytes = stats.totalTx()
                    )
                } catch (_: Exception) {
                }
                delay(1_000L)
            }
        }
    }

    private fun requestTileRefresh() {
        try {
            TileService.requestListeningState(
                appContext,
                ComponentName(appContext, DnsTileService::class.java)
            )
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val TAG = "WireGuardManager"
        private const val WG_INTERFACE_NAME = "pulsedns0"
        private const val MAX_AUTO_OPTIMIZE_ATTEMPTS = 6
    }
}
