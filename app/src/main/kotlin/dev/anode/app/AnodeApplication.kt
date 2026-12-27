package dev.anode.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class AnodeApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val monitor = NotificationChannel(
                CHANNEL_MONITOR,
                "Battery Monitor",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Persistent live battery telemetry notification"
                setShowBadge(false)
            }
            val alerts = NotificationChannel(
                CHANNEL_ALERTS,
                "Battery Alerts",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "High temperature and charge target alerts"
            }
            nm.createNotificationChannel(monitor)
            nm.createNotificationChannel(alerts)
        }
    }

    companion object {
        const val CHANNEL_MONITOR = "anode_monitor"
        const val CHANNEL_ALERTS = "anode_alerts"
    }
}
