package com.parkping.app.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.parkping.app.R

object NotificationChannels {
    const val CHANNEL_URGENT = "parkping_urgent"
    const val CHANNEL_UPDATES = "parkping_updates"

    fun ensureCreated(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        // Silent high-priority channel: CarAlertRingService owns audio playback via MediaPlayer
        // so users can dynamically change car ringtones anytime without Android 8+ immutable channel limits!
        val urgent = NotificationChannel(
            CHANNEL_URGENT,
            context.getString(R.string.channel_urgent_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_urgent_desc)
            setSound(null, null)
            enableVibration(false)
            enableLights(true)
            setShowBadge(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setAllowBubbles(false)
            }
        }

        val updates = NotificationChannel(
            CHANNEL_UPDATES,
            context.getString(R.string.channel_updates_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.channel_updates_desc)
            setShowBadge(true)
        }

        nm.createNotificationChannel(urgent)
        nm.createNotificationChannel(updates)
    }
}
