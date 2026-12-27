package com.parkping.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/**
 * Fully interactive offline demo repository so ParkPing works out of the box
 * with realistic Indian vehicle stickers, callback requests, anonymous chats,
 * and simulated incoming car-ring alerts.
 */
class LocalDemoRepository(
    private val clock: () -> Long = { System.currentTimeMillis() }
) : ParkPingRepository {

    private val _vehicles = MutableStateFlow(seedVehicles())
    override val vehicles: StateFlow<List<VehicleSticker>> = _vehicles.asStateFlow()

    private val _sessions = MutableStateFlow(seedSessions(clock()))
    override val sessions: StateFlow<List<AlertSession>> = _sessions.asStateFlow()

    override suspend fun refresh(): Result<Unit> = Result.success(Unit)

    override suspend fun saveVehicle(vehicle: VehicleSticker): Result<VehicleSticker> {
        val normalizedPhone = vehicle.phoneE164?.let { PhoneUtils.normalizePhoneToE164(it) }
        val normalizedWa = vehicle.whatsappE164?.let { PhoneUtils.normalizePhoneToE164(it) } ?: normalizedPhone
        val normalizedEmergency = vehicle.emergencyPhoneE164?.let { PhoneUtils.normalizePhoneToE164(it) }
        val id = vehicle.stickerId.ifBlank { "stk_${UUID.randomUUID().toString().take(8)}" }
        val cleaned = vehicle.copy(
            stickerId = id,
            plateText = vehicle.plateText.trim().uppercase().replace(Regex("\\s+"), " "),
            phoneE164 = normalizedPhone,
            whatsappE164 = normalizedWa,
            ownerDisplayName = vehicle.ownerDisplayName?.trim()?.takeIf { it.isNotBlank() },
            emergencyPhoneE164 = normalizedEmergency,
            showPlate = vehicle.shareSettings.showPlate != PlateDisplayMode.HIDDEN,
            contactMode = vehicle.shareSettings.toLegacyContactMode()
        )
        _vehicles.update { list ->
            val idx = list.indexOfFirst { it.stickerId == cleaned.stickerId }
            if (idx >= 0) {
                list.toMutableList().apply { set(idx, cleaned) }
            } else {
                listOf(cleaned) + list
            }
        }
        return Result.success(cleaned)
    }

    override suspend fun deleteVehicle(stickerId: String): Result<Unit> {
        _vehicles.update { list -> list.filterNot { it.stickerId == stickerId } }
        return Result.success(Unit)
    }

    override suspend fun setVehicleStatus(stickerId: String, status: StickerStatus): Result<Unit> {
        _vehicles.update { list ->
            list.map { if (it.stickerId == stickerId) it.copy(status = status) else it }
        }
        return Result.success(Unit)
    }

    override suspend fun updateStickerStyle(stickerId: String, style: StickerStyleConfig): Result<Unit> {
        _vehicles.update { list ->
            list.map { if (it.stickerId == stickerId) it.copy(style = style) else it }
        }
        return Result.success(Unit)
    }

    override suspend fun sendReply(sessionId: String, text: String): Result<ChatMessage> {
        val clean = text.trim()
        require(clean.isNotEmpty()) { "Reply cannot be empty" }
        val msg = ChatMessage(
            id = "msg_${UUID.randomUUID().toString().take(8)}",
            sender = "OWNER",
            text = clean,
            timestampMs = clock()
        )
        _sessions.update { list ->
            list.map { s ->
                if (s.sessionId == sessionId) {
                    s.copy(
                        unread = false,
                        messages = s.messages + msg
                    )
                } else s
            }
        }
        return Result.success(msg)
    }

    override suspend fun decideCallRequest(
        sessionId: String,
        approve: Boolean,
        durationMinutes: Int
    ): Result<AlertSession> {
        var updated: AlertSession? = null
        val expiresAt = if (approve) clock() + durationMinutes * 60_000L else null
        val nextState = if (approve) CallRequestState.APPROVED else CallRequestState.DENIED
        _sessions.update { list ->
            list.map { s ->
                if (s.sessionId == sessionId) {
                    val next = s.copy(
                        callRequestState = nextState,
                        grantExpiresAtMs = expiresAt,
                        unread = false
                    )
                    updated = next
                    next
                } else s
            }
        }
        val result = updated
        return if (result != null) Result.success(result)
        else Result.failure(NoSuchElementException("Session not found: $sessionId"))
    }

    override suspend fun blockSession(sessionId: String): Result<Unit> {
        _sessions.update { list ->
            list.map { s ->
                if (s.sessionId == sessionId) {
                    s.copy(
                        status = "BLOCKED",
                        callRequestState = CallRequestState.DENIED,
                        grantExpiresAtMs = null,
                        unread = false
                    )
                } else s
            }
        }
        return Result.success(Unit)
    }

    override suspend fun markSessionRead(sessionId: String) {
        _sessions.update { list ->
            list.map { if (it.sessionId == sessionId) it.copy(unread = false) else it }
        }
    }

    override suspend fun recordIncomingAlert(payload: IncomingAlertPayload): AlertSession {
        val existing = _sessions.value.firstOrNull { it.sessionId == payload.sessionId }
        if (existing != null) return existing

        val now = clock()
        val session = AlertSession(
            sessionId = payload.sessionId,
            stickerId = payload.stickerId,
            vehicleName = payload.vehicleName,
            plateText = payload.plateText,
            alertType = payload.alertType,
            urgency = payload.urgency,
            reason = payload.reason,
            messagePreview = payload.messagePreview,
            scannerName = payload.scannerName,
            callbackPhone = payload.callbackPhone,
            status = "OPEN",
            callRequestState = if (payload.alertType == AlertType.CALL_ACCESS_REQUEST) {
                CallRequestState.PENDING
            } else {
                CallRequestState.NONE
            },
            unread = true,
            createdAtMs = now,
            messages = listOf(
                ChatMessage(
                    id = "msg_${UUID.randomUUID().toString().take(8)}",
                    sender = "SCANNER",
                    text = payload.messagePreview.ifBlank { "${payload.reason} — please check your vehicle." },
                    timestampMs = now
                )
            )
        )
        _sessions.update { listOf(session) + it }
        return session
    }

    fun buildDemoIncomingPayload(urgent: Boolean = false): IncomingAlertPayload {
        val vehicle = _vehicles.value.firstOrNull() ?: seedVehicles().first()
        val id = "ses_demo_${UUID.randomUUID().toString().take(6)}"
        return if (urgent) {
            IncomingAlertPayload(
                alertType = AlertType.CALL_ACCESS_REQUEST,
                urgency = Urgency.URGENT,
                stickerId = vehicle.stickerId,
                sessionId = id,
                vehicleName = vehicle.displayName,
                plateText = vehicle.plateText,
                reason = "Towing / Emergency",
                messagePreview = "Traffic police tow van is near Gate 2! Please rush immediately.",
                callbackPhone = "+919876543210",
                scannerName = "Security Desk",
                isTestAlert = true
            )
        } else {
            IncomingAlertPayload(
                alertType = AlertType.CALLBACK_REQUEST,
                urgency = Urgency.NORMAL,
                stickerId = vehicle.stickerId,
                sessionId = id,
                vehicleName = vehicle.displayName,
                plateText = vehicle.plateText,
                reason = "Blocking exit",
                messagePreview = "Hi! Your car is blocking my driveway exit. Could you please move it?",
                callbackPhone = "+919820012345",
                scannerName = "Rohan (Neighbour)",
                isTestAlert = true
            )
        }
    }

    companion object {
        fun seedVehicles(): List<VehicleSticker> = listOf(
            VehicleSticker(
                stickerId = "creta-ev-demo",
                displayName = "Hyundai Creta EV",
                plateText = "KA 01 AB 1234",
                showPlate = true,
                vehicleType = VehicleType.EV,
                note = "Parked near Block B • Usually back in 2 mins",
                communityLabel = "Palm Meadows RWA • Community Care",
                contactMode = ContactMode.ASK_FIRST,
                status = StickerStatus.ACTIVE,
                phoneE164 = "+919876500001",
                whatsappE164 = "+919876500001",
                ownerDisplayName = "Aarav Sharma",
                emergencyPhoneE164 = "+919876599999",
                shareSettings = ShareSettings.balancedAskFirst(),
                style = StickerStyleConfig(
                    template = StickerTemplate.CLEAN_PEARL,
                    headline = "Need me to move?",
                    plateDisplayMode = PlateDisplayMode.MASKED,
                    qrDotStyle = QrDotStyle.ROUNDED,
                    qrEyeStyle = QrEyeStyle.ROUNDED,
                    qrColorId = QrPaletteColor.DEEP_NAVY.id,
                    qrEmblem = QrEmblem.CAR
                )
            ),
            VehicleSticker(
                stickerId = "classic-350-demo",
                displayName = "Royal Enfield Classic",
                plateText = "22 BH 4821 AB",
                showPlate = true,
                vehicleType = VehicleType.BIKE,
                note = "Helmet lock on left side",
                communityLabel = "Indiranagar Welfare Drive",
                contactMode = ContactMode.PRIVATE,
                status = StickerStatus.ACTIVE,
                phoneE164 = "+919876500001",
                whatsappE164 = "+919876500001",
                ownerDisplayName = "Aarav Sharma",
                shareSettings = ShareSettings.maxPrivacy().copy(showPlate = PlateDisplayMode.MASKED),
                style = StickerStyleConfig(
                    template = StickerTemplate.HAZARD_AMBER,
                    headline = "Parking Issue? Scan Me",
                    plateDisplayMode = PlateDisplayMode.MASKED,
                    qrDotStyle = QrDotStyle.DOTS,
                    qrEyeStyle = QrEyeStyle.PILL,
                    qrColorId = QrPaletteColor.OBSIDIAN.id,
                    qrEmblem = QrEmblem.SHIELD
                )
            )
        )

        private fun seedSessions(now: Long): List<AlertSession> = listOf(
            AlertSession(
                sessionId = "ses_demo_101",
                stickerId = "creta-ev-demo",
                vehicleName = "Hyundai Creta EV",
                plateText = "KA 01 AB 1234",
                alertType = AlertType.CALLBACK_REQUEST,
                urgency = Urgency.NORMAL,
                reason = "Blocking exit",
                messagePreview = "Hi! Your car is blocking the ramp. Left my number for a quick callback.",
                scannerName = "Ananya Verma",
                callbackPhone = "+919876543210",
                status = "OPEN",
                callRequestState = CallRequestState.PENDING,
                unread = true,
                createdAtMs = now - 2 * 60_000L,
                messages = listOf(
                    ChatMessage(
                        id = "m1",
                        sender = "SCANNER",
                        text = "Hi! Your car is blocking the basement ramp exit. Please call back when you can.",
                        timestampMs = now - 2 * 60_000L
                    )
                )
            ),
            AlertSession(
                sessionId = "ses_demo_102",
                stickerId = "classic-350-demo",
                vehicleName = "Royal Enfield Classic",
                plateText = "22 BH 4821 AB",
                alertType = AlertType.MESSAGE,
                urgency = Urgency.NORMAL,
                reason = "Lights on",
                messagePreview = "Hey, your parking lights look like they're still on.",
                scannerName = "Gate Security",
                callbackPhone = null,
                status = "OPEN",
                callRequestState = CallRequestState.NONE,
                unread = false,
                createdAtMs = now - 45 * 60_000L,
                messages = listOf(
                    ChatMessage(
                        id = "m2",
                        sender = "SCANNER",
                        text = "Hey, your parking lights look like they're still on.",
                        timestampMs = now - 45 * 60_000L
                    ),
                    ChatMessage(
                        id = "m3",
                        sender = "OWNER",
                        text = "Thank you so much for letting me know! Coming right away.",
                        timestampMs = now - 43 * 60_000L
                    )
                )
            )
        )
    }
}
