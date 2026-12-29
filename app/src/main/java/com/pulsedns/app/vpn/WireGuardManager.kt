package com.pulsedns.app.vpn

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import android.util.Log
import com.pulsedns.app.data.WireGuardRepository
import com.pulsedns.app.model.AppProtectionMode
import com.pulsedns.app.model.WireGuardProfile
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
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
import java.io.BufferedReader
import java.io.StringReader

/**
 * Manages userspace WireGuard full-tunnel VPN lifecycle via official [GoBackend].
 */
class WireGuardManager(
    private val appContext: Context,
    private val repository: WireGuardRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateMutex = Mutex()

    @Volatile
    private var backend: GoBackend? = null

    private var statsJob: Job? = null

    private val tunnel = object : Tunnel {
        override fun getName(): String = WG_INTERFACE_NAME

        override fun onStateChange(newState: Tunnel.State) {
            Log.i(TAG, "WireGuard tunnel state changed: $newState")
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
            backend ?: GoBackend(appContext).also { backend = it }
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

    fun disconnectAsync() {
        scope.launch {
            disconnect()
        }
    }

    suspend fun connect(profile: WireGuardProfile) = withContext(Dispatchers.IO) {
        stateMutex.withLock {
            try {
                // Stop DoH-only VpnService if it's currently active so Android releases the TUN cleanly
                if (VpnStateHolder.connectedMode.value == AppProtectionMode.DNS_ONLY) {
                    DnsVpnService.stop(appContext)
                    delay(250L)
                }

                VpnStateHolder.setWgConnecting(profile)
                requestTileRefresh()

                val wgConfig = BufferedReader(StringReader(profile.configText)).use { reader ->
                    Config.parse(reader)
                }

                val goBackend = getOrCreateBackend()

                // Tear down any previous WireGuard tunnel before re-establishing with a new profile
                try {
                    if (goBackend.getState(tunnel) == Tunnel.State.UP) {
                        goBackend.setState(tunnel, Tunnel.State.DOWN, null)
                    }
                } catch (_: Exception) {
                }

                WireGuardForegroundService.start(appContext, profile.name)
                goBackend.setState(tunnel, Tunnel.State.UP, wgConfig)

                VpnStateHolder.setWgConnected(profile)
                startTrafficPolling(goBackend)
                requestTileRefresh()
                Log.i(TAG, "WireGuard tunnel UP: ${profile.name}")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start WireGuard tunnel", e)
                statsJob?.cancel()
                statsJob = null
                WireGuardForegroundService.stop(appContext)
                VpnStateHolder.setError(
                    "WireGuard başlatılamadı: ${e.message ?: "Geçersiz yapılandırma veya izin eksik"}"
                )
                requestTileRefresh()
            }
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        stateMutex.withLock {
            statsJob?.cancel()
            statsJob = null
            try {
                val goBackend = backend
                if (goBackend != null && goBackend.getState(tunnel) == Tunnel.State.UP) {
                    goBackend.setState(tunnel, Tunnel.State.DOWN, null)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error stopping WireGuard tunnel", e)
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
    }
}
