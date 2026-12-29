package com.pulsedns.app.vpn

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.pulsedns.app.MainActivity
import com.pulsedns.app.PulseDnsApp
import com.pulsedns.app.R
import com.pulsedns.app.data.DnsSettings
import com.pulsedns.app.model.AppProtectionMode
import com.pulsedns.app.model.DnsServer
import com.pulsedns.app.net.DnsMessage
import com.pulsedns.app.net.DohClient
import com.pulsedns.app.net.IpPacket
import com.pulsedns.app.net.UdpPacket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * Intra-style local Android [VpnService] that intercepts ONLY system DNS traffic
 * by assigning a virtual DNS server IP and adding a /32 (and optional IPv6 /128) route
 * exclusively for that virtual DNS IP. All non-DNS traffic bypasses the TUN completely.
 */
class DnsVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tunWriteLock = Any()
    private val queryConcurrencyLimit = Semaphore(MAX_CONCURRENT_QUERIES)

    @Volatile
    private var vpnInterface: ParcelFileDescriptor? = null

    @Volatile
    private var dohClient: DohClient? = null

    private var tunnelJob: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpnTunnel()
                return START_NOT_STICKY
            }
            ACTION_START, ACTION_RELOAD, SERVICE_INTERFACE, null -> {
                serviceScope.launch {
                    val app = application as PulseDnsApp
                    if (VpnStateHolder.connectedMode.value == AppProtectionMode.WIREGUARD_VPN) {
                        if (VpnStateHolder.activeVpnEngine.value == com.pulsedns.app.model.VpnEngineMode.TCP_443_OPENVPN) {
                            app.openVpnManager.disconnect()
                        } else {
                            app.wireGuardManager.disconnect()
                        }
                    }
                    val settings = app.preferencesRepository.getCurrentSettings()
                    startOrRestartTunnel(settings)
                }
                return START_STICKY
            }
            else -> return START_STICKY
        }
    }

    private fun startOrRestartTunnel(settings: DnsSettings) {
        val server = settings.selectedServer
        Log.i(TAG, "Starting DNS tunnel using ${server.name} (${server.dohUrl})")
        VpnStateHolder.setConnecting(server)

        // Ensure foreground notification is posted promptly
        promoteToForeground(server)

        // Clean up any existing tunnel before creating a new one
        tearDownTunnelResources()

        val pfd = establishTunnel(settings.ipv6Enabled)
        if (pfd == null) {
            Log.e(TAG, "Failed to establish VpnService TUN interface (permission missing or revoked)")
            VpnStateHolder.setError("VPN tüneli oluşturulamadı. Lütfen VPN iznini onaylayın.")
            stopForegroundCompat()
            stopSelf()
            requestTileRefresh()
            return
        }

        val client = DohClient(server)
        vpnInterface = pfd
        dohClient = client
        VpnStateHolder.setConnected(server)
        requestTileRefresh()

        tunnelJob = serviceScope.launch {
            runPacketLoop(pfd, client)
        }
    }

    private fun establishTunnel(ipv6Enabled: Boolean): ParcelFileDescriptor? {
        return try {
            val openAppIntent = PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val builder = Builder()
                .setSession(getString(R.string.app_name))
                .setMtu(TUN_MTU)
                .setConfigureIntent(openAppIntent)
                // Virtual client address + virtual DNS server routed EXCLUSIVELY via /32
                .addAddress(VIRTUAL_IPV4_CLIENT, 24)
                .addDnsServer(VIRTUAL_IPV4_DNS)
                .addRoute(VIRTUAL_IPV4_DNS, 32)

            if (ipv6Enabled) {
                try {
                    builder
                        .addAddress(VIRTUAL_IPV6_CLIENT, 128)
                        .addDnsServer(VIRTUAL_IPV6_DNS)
                        .addRoute(VIRTUAL_IPV6_DNS, 128)
                } catch (e: Exception) {
                    Log.w(TAG, "IPv6 TUN setup unsupported on this network/device, continuing IPv4 only", e)
                }
            }

            // Critical: Exclude our own app so OkHttp DoH requests go directly over Wi-Fi/Cellular
            try {
                builder.addDisallowedApplication(packageName)
            } catch (e: Exception) {
                Log.w(TAG, "Could not disallow own package", e)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setMetered(false)
            }

            builder.establish()
        } catch (e: Exception) {
            Log.e(TAG, "Exception while building VPN interface", e)
            null
        }
    }

    private suspend fun runPacketLoop(pfd: ParcelFileDescriptor, client: DohClient) {
        val inputStream = FileInputStream(pfd.fileDescriptor)
        val outputStream = FileOutputStream(pfd.fileDescriptor)
        val readBuffer = ByteArray(PACKET_BUFFER_SIZE)

        try {
            while (serviceScope.isActive && vpnInterface === pfd) {
                val bytesRead = try {
                    inputStream.read(readBuffer)
                } catch (e: IOException) {
                    // Normal when TUN descriptor is closed during shutdown
                    break
                }

                if (bytesRead <= 0) {
                    if (bytesRead < 0) break
                    continue
                }

                val udpPacket = IpPacket.parseUdpPacket(readBuffer, bytesRead) ?: continue
                if (udpPacket.destinationPort != IpPacket.DNS_PORT || udpPacket.payload.isEmpty()) {
                    continue
                }

                // Dispatch each DNS query concurrently with bounded semaphore
                serviceScope.launch {
                    queryConcurrencyLimit.withPermit {
                        handleDnsPacket(udpPacket, client, outputStream)
                    }
                }
            }
        } catch (_: CancellationException) {
            // Expected on stop/restart
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error in TUN packet loop", e)
        }
    }

    private fun handleDnsPacket(
        requestPacket: UdpPacket,
        client: DohClient,
        outputStream: FileOutputStream
    ) {
        val queryInfo = DnsMessage.parseQueryInfo(requestPacket.payload)
        try {
            val result = client.resolve(requestPacket.payload)
            val responseIpPacket = IpPacket.buildUdpResponse(requestPacket, result.responseBytes)
            writePacketToTun(outputStream, responseIpPacket)
            VpnStateHolder.recordQuerySuccess(queryInfo?.domain, result.latencyMs)
        } catch (e: Exception) {
            Log.w(TAG, "DoH query failed for ${queryInfo?.domain ?: "unknown"}: ${e.message}")
            VpnStateHolder.recordQueryFailure(queryInfo?.domain)
            val servFail = DnsMessage.buildServFailResponse(requestPacket.payload)
            if (servFail != null) {
                val responseIpPacket = IpPacket.buildUdpResponse(requestPacket, servFail)
                writePacketToTun(outputStream, responseIpPacket)
            }
        }
    }

    private fun writePacketToTun(outputStream: FileOutputStream, packet: ByteArray) {
        synchronized(tunWriteLock) {
            try {
                outputStream.write(packet)
            } catch (e: IOException) {
                Log.d(TAG, "Failed writing response packet to TUN (tunnel likely closing): ${e.message}")
            }
        }
    }

    private fun promoteToForeground(server: DnsServer) {
        val notification = buildNotification(server)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(server: DnsServer): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val disconnectIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, DnsVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, PulseDnsApp.NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_dns)
            .setContentTitle(getString(R.string.vpn_notification_title))
            .setContentText(getString(R.string.vpn_notification_text, server.name))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openAppIntent)
            .addAction(
                R.drawable.ic_shield_dns,
                getString(R.string.vpn_action_disconnect),
                disconnectIntent
            )
            .build()
    }

    private fun tearDownTunnelResources() {
        tunnelJob?.cancel()
        tunnelJob = null

        val oldPfd = vpnInterface
        vpnInterface = null
        try {
            oldPfd?.close()
        } catch (_: Exception) {
        }

        val oldClient = dohClient
        dohClient = null
        try {
            oldClient?.close()
        } catch (_: Exception) {
        }
    }

    private fun stopVpnTunnel() {
        Log.i(TAG, "Stopping DNS VPN tunnel")
        tearDownTunnelResources()
        VpnStateHolder.setDisconnected(expectedMode = AppProtectionMode.DNS_ONLY)
        stopForegroundCompat()
        requestTileRefresh()
        stopSelf()
    }

    private fun stopForegroundCompat() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun requestTileRefresh() {
        try {
            TileService.requestListeningState(
                this,
                ComponentName(this, DnsTileService::class.java)
            )
        } catch (_: Exception) {
        }
    }

    override fun onRevoke() {
        Log.w(TAG, "VPN permission revoked by system or another VPN app")
        stopVpnTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        tearDownTunnelResources()
        serviceScope.cancel()
        VpnStateHolder.setDisconnected(expectedMode = AppProtectionMode.DNS_ONLY)
        requestTileRefresh()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "DnsVpnService"
        private const val NOTIFICATION_ID = 1001
        private const val TUN_MTU = 1500
        private const val PACKET_BUFFER_SIZE = 32_768
        private const val MAX_CONCURRENT_QUERIES = 64

        private const val VIRTUAL_IPV4_CLIENT = "10.111.222.1"
        private const val VIRTUAL_IPV4_DNS = "10.111.222.2"
        private const val VIRTUAL_IPV6_CLIENT = "fd00:1:fd00:1:fd00:1:fd00:1"
        private const val VIRTUAL_IPV6_DNS = "fd00:1:fd00:1:fd00:1:fd00:2"

        const val ACTION_START = "com.pulsedns.app.action.START_VPN"
        const val ACTION_STOP = "com.pulsedns.app.action.STOP_VPN"
        const val ACTION_RELOAD = "com.pulsedns.app.action.RELOAD_VPN"

        fun start(context: Context) {
            val intent = Intent(context, DnsVpnService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun reload(context: Context) {
            val intent = Intent(context, DnsVpnService::class.java).apply {
                action = ACTION_RELOAD
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, DnsVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
