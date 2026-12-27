package com.parkping.app.notifications

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.parkping.app.ParkPingApp
import com.parkping.app.data.AlertType
import com.parkping.app.data.IncomingAlertPayload
import com.parkping.app.data.ParkPingConstants
import com.parkping.app.data.Urgency
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives high-priority FCM data-only pushes matching the Worker contract:
 * alertType, urgency, stickerId, sessionId, vehicleName, plateText, reason,
 * messagePreview, callbackPhone, scannerName.
 *
 * Works cleanly even when google-services.json is absent at build time.
 */
class ParkPingMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        if (data.isEmpty()) return

        val reason = data["reason"].orEmpty().ifBlank { "Parking Alert" }
        val alertType = data["alertType"]?.let { name ->
            AlertType.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
        } ?: AlertType.CALLBACK_REQUEST
        val urgency = data["urgency"]?.let { name ->
            Urgency.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
        } ?: if (ParkPingConstants.isUrgentReason(reason)) Urgency.URGENT else Urgency.NORMAL

        val payload = IncomingAlertPayload(
            alertType = alertType,
            urgency = urgency,
            stickerId = data["stickerId"].orEmpty(),
            sessionId = data["sessionId"].orEmpty().ifBlank { "ses_${System.currentTimeMillis()}" },
            vehicleName = data["vehicleName"].orEmpty().ifBlank { "My Vehicle" },
            plateText = data["plateText"].orEmpty(),
            reason = reason,
            messagePreview = data["messagePreview"].orEmpty(),
            callbackPhone = data["callbackPhone"]?.takeIf { it.isNotBlank() },
            scannerName = data["scannerName"]?.takeIf { it.isNotBlank() }
        )

        CarAlertRingService.startAlert(this, payload)
    }

    override fun onNewToken(token: String) {
        val app = application as? ParkPingApp ?: return
        serviceScope.launch {
            val profile = app.preferencesStore.getOwnerProfile()
            if (!profile.demoModeEnabled && profile.ownerToken.isNotBlank()) {
                app.remoteRepository.updateFcmToken(token)
            }
        }
    }
}
