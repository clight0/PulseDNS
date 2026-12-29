package com.pulsedns.app.vpn

import com.pulsedns.app.model.AppProtectionMode
import com.pulsedns.app.model.DnsServer
import com.pulsedns.app.model.OpenVpnHealthStatus
import com.pulsedns.app.model.OpenVpnServer
import com.pulsedns.app.model.VpnConnectionState
import com.pulsedns.app.model.VpnEngineMode
import com.pulsedns.app.model.VpnStats
import com.pulsedns.app.model.WireGuardHealthStatus
import com.pulsedns.app.model.WireGuardProfile
import com.pulsedns.app.model.WireGuardTrafficStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Shared in-process state container synchronizing [DnsVpnService], [WireGuardManager],
 * [OpenVpnManager], [DnsTileService], and the Compose UI.
 */
object VpnStateHolder {

    private val _connectionState = MutableStateFlow(VpnConnectionState.DISCONNECTED)
    val connectionState: StateFlow<VpnConnectionState> = _connectionState.asStateFlow()

    private val _connectedMode = MutableStateFlow<AppProtectionMode?>(null)
    val connectedMode: StateFlow<AppProtectionMode?> = _connectedMode.asStateFlow()

    private val _activeVpnEngine = MutableStateFlow<VpnEngineMode?>(null)
    val activeVpnEngine: StateFlow<VpnEngineMode?> = _activeVpnEngine.asStateFlow()

    private val _activeServer = MutableStateFlow<DnsServer?>(null)
    val activeServer: StateFlow<DnsServer?> = _activeServer.asStateFlow()

    private val _activeWgProfile = MutableStateFlow<WireGuardProfile?>(null)
    val activeWgProfile: StateFlow<WireGuardProfile?> = _activeWgProfile.asStateFlow()

    private val _activeOpenVpnServer = MutableStateFlow<OpenVpnServer?>(null)
    val activeOpenVpnServer: StateFlow<OpenVpnServer?> = _activeOpenVpnServer.asStateFlow()

    private val _stats = MutableStateFlow(VpnStats())
    val stats: StateFlow<VpnStats> = _stats.asStateFlow()

    private val _wgStats = MutableStateFlow(WireGuardTrafficStats())
    val wgStats: StateFlow<WireGuardTrafficStats> = _wgStats.asStateFlow()

    private val _wgHealthStatus = MutableStateFlow<WireGuardHealthStatus>(WireGuardHealthStatus.Idle)
    val wgHealthStatus: StateFlow<WireGuardHealthStatus> = _wgHealthStatus.asStateFlow()

    private val _openVpnHealthStatus = MutableStateFlow<OpenVpnHealthStatus>(OpenVpnHealthStatus.Idle)
    val openVpnHealthStatus: StateFlow<OpenVpnHealthStatus> = _openVpnHealthStatus.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    @Volatile
    private var latencySumMs: Long = 0L

    @Volatile
    private var successCount: Long = 0L

    fun setConnecting(server: DnsServer) {
        _lastError.value = null
        _connectedMode.value = AppProtectionMode.DNS_ONLY
        _activeVpnEngine.value = null
        _activeServer.value = server
        _activeWgProfile.value = null
        _activeOpenVpnServer.value = null
        _wgHealthStatus.value = WireGuardHealthStatus.Idle
        _openVpnHealthStatus.value = OpenVpnHealthStatus.Idle
        _connectionState.value = VpnConnectionState.CONNECTING
    }

    fun setConnected(server: DnsServer) {
        latencySumMs = 0L
        successCount = 0L
        _lastError.value = null
        _connectedMode.value = AppProtectionMode.DNS_ONLY
        _activeVpnEngine.value = null
        _activeServer.value = server
        _activeWgProfile.value = null
        _activeOpenVpnServer.value = null
        _stats.value = VpnStats(connectedSinceMs = System.currentTimeMillis())
        _wgStats.value = WireGuardTrafficStats()
        _wgHealthStatus.value = WireGuardHealthStatus.Idle
        _openVpnHealthStatus.value = OpenVpnHealthStatus.Idle
        _connectionState.value = VpnConnectionState.CONNECTED
    }

    fun setWgConnecting(profile: WireGuardProfile) {
        _lastError.value = null
        _connectedMode.value = AppProtectionMode.WIREGUARD_VPN
        _activeVpnEngine.value = VpnEngineMode.UDP_AMNEZIA_WG
        _activeWgProfile.value = profile
        _activeOpenVpnServer.value = null
        _activeServer.value = null
        _wgHealthStatus.value = WireGuardHealthStatus.Verifying()
        _openVpnHealthStatus.value = OpenVpnHealthStatus.Idle
        _connectionState.value = VpnConnectionState.CONNECTING
    }

    fun setWgConnected(profile: WireGuardProfile) {
        _lastError.value = null
        _connectedMode.value = AppProtectionMode.WIREGUARD_VPN
        _activeVpnEngine.value = VpnEngineMode.UDP_AMNEZIA_WG
        _activeWgProfile.value = profile
        _activeOpenVpnServer.value = null
        _activeServer.value = null
        _stats.value = VpnStats()
        _wgStats.value = WireGuardTrafficStats(connectedSinceMs = System.currentTimeMillis())
        _openVpnHealthStatus.value = OpenVpnHealthStatus.Idle
        _connectionState.value = VpnConnectionState.CONNECTED
    }

    fun setOpenVpnConnecting(server: OpenVpnServer) {
        _lastError.value = null
        _connectedMode.value = AppProtectionMode.WIREGUARD_VPN
        _activeVpnEngine.value = VpnEngineMode.TCP_443_OPENVPN
        _activeOpenVpnServer.value = server
        _activeWgProfile.value = null
        _activeServer.value = null
        _wgHealthStatus.value = WireGuardHealthStatus.Idle
        _openVpnHealthStatus.value = OpenVpnHealthStatus.Verifying("TCP 443 bağlantısı kuruluyor...")
        _connectionState.value = VpnConnectionState.CONNECTING
    }

    fun setOpenVpnConnected(server: OpenVpnServer) {
        _lastError.value = null
        _connectedMode.value = AppProtectionMode.WIREGUARD_VPN
        _activeVpnEngine.value = VpnEngineMode.TCP_443_OPENVPN
        _activeOpenVpnServer.value = server
        _activeWgProfile.value = null
        _activeServer.value = null
        _stats.value = VpnStats()
        _wgStats.value = WireGuardTrafficStats(connectedSinceMs = System.currentTimeMillis())
        _wgHealthStatus.value = WireGuardHealthStatus.Idle
        _connectionState.value = VpnConnectionState.CONNECTED
    }

    fun setWgHealthStatus(status: WireGuardHealthStatus) {
        _wgHealthStatus.value = status
    }

    fun setOpenVpnHealthStatus(status: OpenVpnHealthStatus) {
        _openVpnHealthStatus.value = status
    }

    fun updateWgTraffic(rxBytes: Long, txBytes: Long) {
        _wgStats.update { current ->
            current.copy(rxBytes = rxBytes, txBytes = txBytes)
        }
    }

    fun setDisconnected(expectedMode: AppProtectionMode? = null) {
        if (expectedMode != null && _connectedMode.value != null && _connectedMode.value != expectedMode) {
            return
        }
        latencySumMs = 0L
        successCount = 0L
        _connectedMode.value = null
        _activeVpnEngine.value = null
        _activeServer.value = null
        _activeWgProfile.value = null
        _activeOpenVpnServer.value = null
        _stats.value = VpnStats()
        _wgStats.value = WireGuardTrafficStats()
        _wgHealthStatus.value = WireGuardHealthStatus.Idle
        _openVpnHealthStatus.value = OpenVpnHealthStatus.Idle
        _connectionState.value = VpnConnectionState.DISCONNECTED
    }

    fun setError(message: String) {
        _lastError.value = message
        _connectedMode.value = null
        _activeVpnEngine.value = null
        _wgHealthStatus.value = WireGuardHealthStatus.Idle
        _openVpnHealthStatus.value = OpenVpnHealthStatus.Idle
        _connectionState.value = VpnConnectionState.ERROR
    }

    fun clearError() {
        _lastError.value = null
        if (_connectionState.value == VpnConnectionState.ERROR) {
            _connectionState.value = VpnConnectionState.DISCONNECTED
        }
    }

    fun recordQuerySuccess(domain: String?, latencyMs: Long) {
        synchronized(this) {
            successCount += 1L
            latencySumMs += latencyMs
            val avg = latencySumMs / successCount
            _stats.update { current ->
                current.copy(
                    totalQueries = current.totalQueries + 1L,
                    lastLatencyMs = latencyMs,
                    avgLatencyMs = avg,
                    lastQueriedDomain = domain?.takeIf { it.isNotBlank() } ?: current.lastQueriedDomain
                )
            }
        }
    }

    fun recordQueryFailure(domain: String?) {
        _stats.update { current ->
            current.copy(
                totalQueries = current.totalQueries + 1L,
                failedQueries = current.failedQueries + 1L,
                lastQueriedDomain = domain?.takeIf { it.isNotBlank() } ?: current.lastQueriedDomain
            )
        }
    }
}
