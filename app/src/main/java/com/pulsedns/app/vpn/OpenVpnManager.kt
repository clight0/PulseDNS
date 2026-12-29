package com.pulsedns.app.vpn

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import android.util.Log
import com.pulsedns.app.data.OpenVpnRepository
import com.pulsedns.app.model.AppProtectionMode
import com.pulsedns.app.model.OpenVpnHealthStatus
import com.pulsedns.app.model.OpenVpnServer
import com.pulsedns.app.model.VpnEngineMode
import com.pulsedns.app.net.TunnelHealthChecker
import com.pulsedns.app.net.TunnelProbeResult
import com.pulsedns.app.net.VpnGateClient
import com.tim.basevpn.state.ConnectionState
import com.tim.openvpn.configuration.OpenVPNConfig
import com.tim.openvpn.connection.OpenVPNVpnConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Manages OpenVPN 3 (TCP 443 HTTPS-like obfuscated transport) lifecycle via
 * [OpenVPNVpnConnection] (`io.github.tim06:openvpn:1.1.3` / `libovpn3.so`),
 * performing real HTTP 204 health checks and optional failover to the next TCP 443 server.
 */
class OpenVpnManager(
    private val appContext: Context,
    private val repository: OpenVpnRepository,
    private val wireGuardManagerProvider: () -> WireGuardManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateMutex = Mutex()

    @Volatile
    private var vpnConnection: OpenVPNVpnConnection? = null

    @Volatile
    private var currentServer: OpenVpnServer? = null

    @Volatile
    private var manualDisconnect = false

    private var healthJob: Job? = null

    private fun getOrCreateConnection(): OpenVPNVpnConnection {
        return vpnConnection ?: synchronized(this) {
            vpnConnection ?: OpenVPNVpnConnection(appContext) { state ->
                handleEngineState(state)
            }.also { vpnConnection = it }
        }
    }

    private fun handleEngineState(state: ConnectionState) {
        Log.i(TAG, "OpenVPN state changed: $state")
        val server = currentServer
        when (state) {
            ConnectionState.CONNECTING -> {
                if (server != null && !manualDisconnect) {
                    VpnStateHolder.setOpenVpnConnecting(server)
                    requestTileRefresh()
                }
            }
            ConnectionState.CONNECTED -> {
                if (server != null) {
                    VpnStateHolder.setOpenVpnConnected(server)
                    requestTileRefresh()
                    launchHealthProbe(server)
                }
            }
            ConnectionState.PERMISSION_NOT_GRANTED -> {
                healthJob?.cancel()
                VpnStateHolder.setError("VPN izni verilmedi. OpenVPN bağlantısı için izin gereklidir.")
                requestTileRefresh()
            }
            ConnectionState.DISCONNECTED, ConnectionState.IDLE -> {
                if (VpnStateHolder.activeVpnEngine.value == VpnEngineMode.TCP_443_OPENVPN) {
                    healthJob?.cancel()
                    if (!manualDisconnect && state == ConnectionState.DISCONNECTED) {
                        VpnStateHolder.setOpenVpnHealthStatus(
                            OpenVpnHealthStatus.Stalled("Bağlantı kesildi. Sonraki TCP 443 sunucusunu deneyin.")
                        )
                    }
                    VpnStateHolder.setDisconnected(expectedMode = AppProtectionMode.WIREGUARD_VPN)
                    requestTileRefresh()
                }
            }
            ConnectionState.READYFORCONNECT, ConnectionState.DISCONNECTING -> Unit
        }
    }

    fun connectSelectedAsync() {
        scope.launch {
            val settings = repository.getCurrentSettings()
            var target = settings.selectedServer
            if (target == null) {
                VpnStateHolder.setOpenVpnHealthStatus(
                    OpenVpnHealthStatus.Switching("Canlı TCP 443 sunucuları alınıyor...")
                )
                val fetched = VpnGateClient.fetchLiveTcp443Servers()
                if (fetched.isFailure) {
                    VpnStateHolder.setError(
                        fetched.exceptionOrNull()?.message
                            ?: "TCP 443 sunucu listesi alınamadı. İnternetinizi kontrol edip tekrar deneyin."
                    )
                    return@launch
                }
                val list = fetched.getOrThrow()
                repository.replaceLiveServers(list)
                target = list.firstOrNull()
            }
            if (target == null) {
                VpnStateHolder.setError("Bağlanılacak TCP 443 sunucusu bulunamadı.")
                return@launch
            }
            connect(target)
        }
    }

    fun connectAsync(server: OpenVpnServer) {
        scope.launch {
            connect(server)
        }
    }

    fun tryNextServerAsync() {
        scope.launch {
            val settings = repository.getCurrentSettings()
            val list = settings.allServers
            if (list.isEmpty()) {
                connectSelectedAsync()
                return@launch
            }
            val currentIdx = list.indexOfFirst { it.id == (currentServer?.id ?: settings.selectedServerId) }
            val nextServer = list[(currentIdx + 1) % list.size]
            repository.selectServer(nextServer.id)
            VpnStateHolder.setOpenVpnHealthStatus(
                OpenVpnHealthStatus.Switching("Sıradaki sunucu deneniyor: ${nextServer.countryFlag} ${nextServer.ip}:443")
            )
            connect(nextServer)
        }
    }

    fun recheckHealthAsync() {
        val server = currentServer ?: VpnStateHolder.activeOpenVpnServer.value ?: return
        launchHealthProbe(server)
    }

    fun disconnectAsync() {
        scope.launch {
            disconnect()
        }
    }

    suspend fun connect(server: OpenVpnServer) = withContext(Dispatchers.IO) {
        healthJob?.cancel()
        stateMutex.withLock {
            manualDisconnect = false
            try {
                // Ensure mutually exclusive VPN services are stopped before OpenVPN starts
                when {
                    VpnStateHolder.connectedMode.value == AppProtectionMode.DNS_ONLY -> {
                        DnsVpnService.stop(appContext)
                        delay(250L)
                    }
                    VpnStateHolder.connectedMode.value == AppProtectionMode.WIREGUARD_VPN &&
                        VpnStateHolder.activeVpnEngine.value == VpnEngineMode.UDP_AMNEZIA_WG -> {
                        wireGuardManagerProvider().disconnect()
                        delay(250L)
                    }
                }

                currentServer = server
                repository.selectServer(server.id)
                VpnStateHolder.setOpenVpnConnecting(server)
                requestTileRefresh()

                val conn = getOrCreateConnection()
                try {
                    conn.stop()
                    delay(200L)
                } catch (_: Exception) {
                }

                val ovpnConfig = OpenVPNConfig(
                    name = server.name,
                    host = server.ip,
                    port = server.port,
                    type = if (server.protocol.equals("tcp", ignoreCase = true)) "tcp-client" else "udp",
                    configuration = server.ovpnConfig
                )

                conn.start(
                    ovpnConfig,
                    emptySet(),
                    "PulseDNS • TCP 443 Aktif"
                )
                Log.i(TAG, "Starting OpenVPN TCP 443: ${server.name} (${server.ip}:${server.port})")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start OpenVPN connection", e)
                VpnStateHolder.setError(
                    "TCP 443 VPN başlatılamadı: ${e.message ?: "Bilinmeyen hata"}"
                )
                requestTileRefresh()
            }
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        healthJob?.cancel()
        healthJob = null
        stateMutex.withLock {
            manualDisconnect = true
            try {
                vpnConnection?.stop()
            } catch (e: Exception) {
                Log.w(TAG, "Error stopping OpenVPN connection", e)
            } finally {
                currentServer = null
                if (VpnStateHolder.activeVpnEngine.value == VpnEngineMode.TCP_443_OPENVPN) {
                    VpnStateHolder.setDisconnected(expectedMode = AppProtectionMode.WIREGUARD_VPN)
                }
                requestTileRefresh()
            }
        }
    }

    private fun launchHealthProbe(server: OpenVpnServer) {
        healthJob?.cancel()
        healthJob = scope.launch {
            VpnStateHolder.setOpenVpnHealthStatus(OpenVpnHealthStatus.Verifying())
            delay(1_500L)
            when (val res = TunnelHealthChecker.probe(timeoutSeconds = 7L)) {
                is TunnelProbeResult.Healthy -> {
                    VpnStateHolder.setOpenVpnHealthStatus(
                        OpenVpnHealthStatus.Healthy(
                            latencyMs = res.latencyMs,
                            endpoint = "${server.ip}:${server.port}",
                            countryCode = server.countryShort
                        )
                    )
                    Log.i(TAG, "OpenVPN TCP 443 healthy (${res.latencyMs} ms) via ${server.ip}:${server.port}")
                }
                is TunnelProbeResult.Stalled -> {
                    VpnStateHolder.setOpenVpnHealthStatus(
                        OpenVpnHealthStatus.Stalled(
                            "Sunucu bağlı ancak yanıt yavaş (${res.reason}). 'Sonraki Sunucuyu Dene'ye dokunun."
                        )
                    )
                }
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
        private const val TAG = "OpenVpnManager"
    }
}
