package com.pulsedns.app.vpn

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.pulsedns.app.MainActivity
import com.pulsedns.app.PulseDnsApp
import com.pulsedns.app.R

/**
 * Keeps the WireGuard full-tunnel connection alive in the background with a persistent
 * status notification and a one-tap Disconnect action.
 */
class WireGuardForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                (application as PulseDnsApp).wireGuardManager.disconnectAsync()
                stopSelfCleanly()
                return START_NOT_STICKY
            }
            ACTION_STOP_NOTIFICATION -> {
                stopSelfCleanly()
                return START_NOT_STICKY
            }
            else -> {
                val profileName = intent?.getStringExtra(EXTRA_PROFILE_NAME)
                    ?: VpnStateHolder.activeWgProfile.value?.name
                    ?: "WireGuard"
                val notification = buildNotification(profileName)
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
                return START_STICKY
            }
        }
    }

    private fun buildNotification(profileName: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            21,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val disconnectIntent = PendingIntent.getService(
            this,
            22,
            Intent(this, WireGuardForegroundService::class.java).apply {
                action = ACTION_DISCONNECT
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, PulseDnsApp.NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_dns)
            .setContentTitle(getString(R.string.wg_notification_title))
            .setContentText(getString(R.string.wg_notification_text, profileName))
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

    private fun stopSelfCleanly() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        private const val NOTIFICATION_ID = 1002
        private const val EXTRA_PROFILE_NAME = "extra_profile_name"
        const val ACTION_START = "com.pulsedns.app.action.WG_FGS_START"
        const val ACTION_STOP_NOTIFICATION = "com.pulsedns.app.action.WG_FGS_STOP"
        const val ACTION_DISCONNECT = "com.pulsedns.app.action.WG_DISCONNECT"

        fun start(context: Context, profileName: String) {
            val intent = Intent(context, WireGuardForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PROFILE_NAME, profileName)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, WireGuardForegroundService::class.java).apply {
                action = ACTION_STOP_NOTIFICATION
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }
    }
}
