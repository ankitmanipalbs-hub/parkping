package com.parkping.app.notifications

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.parkping.app.ParkPingApp
import com.parkping.app.data.IncomingAlertPayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles one-tap actions from the incoming alert notification:
 * Dismiss, Coming in 2m, Approve Call (15m), Decline.
 */
class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val payload = CarAlertRingService.readPayload(intent)

        // Immediately stop ringing and clear notification
        CarAlertRingService.stopAlert(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(CarAlertRingService.NOTIFICATION_ID)

        if (payload == null) return
        val app = context.applicationContext as? ParkPingApp ?: return
        val pendingResult = goAsync()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = app.activeRepository
                repo.recordIncomingAlert(payload)
                when (action) {
                    ACTION_COMING_2M -> {
                        repo.sendReply(payload.sessionId, "Coming down in 2 minutes!")
                    }
                    ACTION_APPROVE_CALL_15M -> {
                        repo.decideCallRequest(payload.sessionId, approve = true, durationMinutes = 15)
                        repo.sendReply(payload.sessionId, "Approved! You can call or WhatsApp me for the next 15 minutes.")
                    }
                    ACTION_DENY_CALL -> {
                        repo.decideCallRequest(payload.sessionId, approve = false)
                        repo.sendReply(payload.sessionId, "Please use chat or leave a callback number here.")
                    }
                    ACTION_DISMISS -> {
                        repo.markSessionRead(payload.sessionId)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_DISMISS = "com.parkping.app.notif.DISMISS"
        const val ACTION_COMING_2M = "com.parkping.app.notif.COMING_2M"
        const val ACTION_APPROVE_CALL_15M = "com.parkping.app.notif.APPROVE_CALL_15M"
        const val ACTION_DENY_CALL = "com.parkping.app.notif.DENY_CALL"

        fun createPendingIntent(
            context: Context,
            action: String,
            payload: IncomingAlertPayload,
            requestCode: Int
        ): PendingIntent {
            val intent = Intent(context, NotificationActionReceiver::class.java).apply {
                this.action = action
                CarAlertRingService.putPayloadExtras(this, payload)
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
