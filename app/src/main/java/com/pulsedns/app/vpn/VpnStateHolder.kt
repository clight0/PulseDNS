package com.pulsedns.app.vpn

import com.pulsedns.app.model.DnsServer
import com.pulsedns.app.model.VpnConnectionState
import com.pulsedns.app.model.VpnStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Shared in-process state container synchronizing [DnsVpnService], [DnsTileService], and the Compose UI.
 */
object VpnStateHolder {

    private val _connectionState = MutableStateFlow(VpnConnectionState.DISCONNECTED)
    val connectionState: StateFlow<VpnConnectionState> = _connectionState.asStateFlow()

    private val _activeServer = MutableStateFlow<DnsServer?>(null)
    val activeServer: StateFlow<DnsServer?> = _activeServer.asStateFlow()

    private val _stats = MutableStateFlow(VpnStats())
    val stats: StateFlow<VpnStats> = _stats.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    @Volatile
    private var latencySumMs: Long = 0L

    @Volatile
    private var successCount: Long = 0L

    fun setConnecting(server: DnsServer) {
        _lastError.value = null
        _activeServer.value = server
        _connectionState.value = VpnConnectionState.CONNECTING
    }

    fun setConnected(server: DnsServer) {
        latencySumMs = 0L
        successCount = 0L
        _lastError.value = null
        _activeServer.value = server
        _stats.value = VpnStats(connectedSinceMs = System.currentTimeMillis())
        _connectionState.value = VpnConnectionState.CONNECTED
    }

    fun setDisconnected() {
        latencySumMs = 0L
        successCount = 0L
        _activeServer.value = null
        _stats.value = VpnStats()
        _connectionState.value = VpnConnectionState.DISCONNECTED
    }

    fun setError(message: String) {
        _lastError.value = message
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
