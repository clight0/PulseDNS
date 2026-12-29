package com.pulsedns.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.pulsedns.app.data.AnnouncementsRepository
import com.pulsedns.app.data.DnsPreferencesRepository
import com.pulsedns.app.data.WireGuardRepository
import com.pulsedns.app.vpn.WireGuardManager

class PulseDnsApp : Application() {

    lateinit var preferencesRepository: DnsPreferencesRepository
        private set

    lateinit var wireGuardRepository: WireGuardRepository
        private set

    lateinit var announcementsRepository: AnnouncementsRepository
        private set

    lateinit var wireGuardManager: WireGuardManager
        private set

    override fun onCreate() {
        super.onCreate()
        preferencesRepository = DnsPreferencesRepository(this)
        wireGuardRepository = WireGuardRepository(this)
        announcementsRepository = AnnouncementsRepository(this)
        wireGuardManager = WireGuardManager(this, wireGuardRepository)
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            getString(R.string.vpn_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.vpn_notification_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val NOTIFICATION_CHANNEL_ID = "pulsedns_vpn_status"
    }
}
