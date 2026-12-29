package com.pulsedns.app.vpn

import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.pulsedns.app.MainActivity
import com.pulsedns.app.PulseDnsApp
import com.pulsedns.app.model.AppProtectionMode
import com.pulsedns.app.model.VpnConnectionState
import com.pulsedns.app.model.VpnEngineMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Quick Settings Tile allowing one-tap toggle of PulseDNS (DoH, OpenVPN TCP 443, or AmneziaWG)
 * directly from the Android notification shade.
 */
class DnsTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        val state = VpnStateHolder.connectionState.value
        val app = application as PulseDnsApp

        if (state == VpnConnectionState.CONNECTED || state == VpnConnectionState.CONNECTING) {
            when (VpnStateHolder.connectedMode.value) {
                AppProtectionMode.WIREGUARD_VPN -> {
                    if (VpnStateHolder.activeVpnEngine.value == VpnEngineMode.TCP_443_OPENVPN) {
                        app.openVpnManager.disconnectAsync()
                    } else {
                        app.wireGuardManager.disconnectAsync()
                    }
                }
                else -> DnsVpnService.stop(this)
            }
            updateTileState()
            return
        }

        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            launchAppForConsent()
            return
        }

        tileScope.launch {
            val wgSettings = app.wireGuardRepository.getCurrentSettings()
            if (wgSettings.activeMode == AppProtectionMode.WIREGUARD_VPN) {
                val ovpnSettings = app.openVpnRepository.getCurrentSettings()
                if (ovpnSettings.engineMode == VpnEngineMode.TCP_443_OPENVPN) {
                    app.openVpnManager.connectSelectedAsync()
                } else {
                    val profile = wgSettings.selectedProfile
                    if (profile != null) {
                        app.wireGuardManager.connect(profile)
                    } else {
                        launchAppForConsent()
                    }
                }
            } else {
                DnsVpnService.start(this@DnsTileService)
            }
        }
        updateTileState()
    }

    private fun launchAppForConsent() {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_AUTO_CONNECT, true)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                10,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(launchIntent)
        }
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        val state = VpnStateHolder.connectionState.value
        val mode = VpnStateHolder.connectedMode.value
        val activeLabel = when (mode) {
            AppProtectionMode.WIREGUARD_VPN -> {
                if (VpnStateHolder.activeVpnEngine.value == VpnEngineMode.TCP_443_OPENVPN) {
                    VpnStateHolder.activeOpenVpnServer.value?.let { "TCP 443 • ${it.countryShort}" }
                        ?: "TCP 443"
                } else {
                    VpnStateHolder.activeWgProfile.value?.name ?: "AmneziaWG"
                }
            }
            else -> VpnStateHolder.activeServer.value?.name ?: "DoH Aktif"
        }

        tile.state = when (state) {
            VpnConnectionState.CONNECTED, VpnConnectionState.CONNECTING -> Tile.STATE_ACTIVE
            VpnConnectionState.DISCONNECTED, VpnConnectionState.ERROR -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when (state) {
                VpnConnectionState.CONNECTED -> activeLabel
                VpnConnectionState.CONNECTING -> "Bağlanıyor..."
                else -> "Kapalı"
            }
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        tileScope.cancel()
        super.onDestroy()
    }
}
