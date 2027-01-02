package com.parkping.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Talks to the zero-cost Cloudflare Worker API contract using OkHttp + org.json.
 */
class RemoteParkPingRepository(
    private val baseUrlProvider: () -> String,
    private val tokenProvider: () -> String,
    private val client: OkHttpClient = defaultClient()
) : ParkPingRepository {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val _vehicles = MutableStateFlow<List<VehicleSticker>>(emptyList())
    override val vehicles: StateFlow<List<VehicleSticker>> = _vehicles.asStateFlow()

    private val _sessions = MutableStateFlow<List<AlertSession>>(emptyList())
    override val sessions: StateFlow<List<AlertSession>> = _sessions.asStateFlow()

    suspend fun registerOwner(displayName: String, fcmToken: String? = null): Result<OwnerProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = PhoneUtils.validateSafeHttpBaseUrl(baseUrlProvider())
                val body = JSONObject().apply {
                    put("displayName", displayName)
                    if (!fcmToken.isNullOrBlank()) put("fcmToken", fcmToken)
                }
                val req = Request.Builder()
                    .url("$base/api/owners/register")
                    .post(body.toString().toRequestBody(jsonMedia))
                    .build()
                val res = executeJson(req)
                OwnerProfile(
                    ownerId = res.getString("ownerId"),
                    ownerToken = res.getString("ownerToken"),
                    displayName = displayName,
                    recoveryCode = res.optString("recoveryCode", ""),
                    serverBaseUrl = base,
                    demoModeEnabled = false,
                    onboardingCompleted = true
                )
            }
        }

    suspend fun updateFcmToken(fcmToken: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val base = PhoneUtils.validateSafeHttpBaseUrl(baseUrlProvider())
            val body = JSONObject().put("fcmToken", fcmToken)
            val req = authedRequest("$base/api/owners/fcm-token")
                .put(body.toString().toRequestBody(jsonMedia))
                .build()
            executeJson(req)
            Unit
        }
    }

    override suspend fun refresh(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val base = PhoneUtils.validateSafeHttpBaseUrl(baseUrlProvider())
            val stickersReq = authedRequest("$base/api/owner/stickers").get().build()
            val stickersJson = executeJsonRaw(stickersReq)
            val parsedVehicles = parseVehiclesResponse(stickersJson)
            _vehicles.value = parsedVehicles

            val sessionsReq = authedRequest("$base/api/owner/sessions").get().build()
            val sessionsJson = executeJsonRaw(sessionsReq)
            _sessions.value = parseSessionsResponse(sessionsJson)
        }
    }

    override suspend fun saveVehicle(vehicle: VehicleSticker): Result<VehicleSticker> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = PhoneUtils.validateSafeHttpBaseUrl(baseUrlProvider())
                val payload = JSONObject().apply {
                    put("displayName", vehicle.displayName)
                    put("plateText", vehicle.plateText)
                    put("showPlate", vehicle.shareSettings.showPlate != PlateDisplayMode.HIDDEN)
                    put("vehicleType", vehicle.vehicleType.name)
                    put("note", vehicle.note)
                    put("communityLabel", vehicle.communityLabel)
                    put("contactMode", vehicle.shareSettings.toLegacyContactMode().name)
                    put("status", vehicle.status.name)
                    vehicle.phoneE164?.let { put("phoneE164", it) }
                    vehicle.whatsappE164?.let { put("whatsappE164", it) }
                    vehicle.ownerDisplayName?.takeIf { it.isNotBlank() }?.let { put("ownerDisplayName", it) }
                    vehicle.emergencyPhoneE164?.takeIf { it.isNotBlank() }?.let { put("emergencyPhoneE164", it) }
                    put("shareSettings", shareSettingsToJson(vehicle.shareSettings))
                }
                val isExisting = _vehicles.value.any { it.stickerId == vehicle.stickerId }
                val req = if (isExisting && vehicle.stickerId.isNotBlank()) {
                    authedRequest("$base/api/owner/stickers/${vehicle.stickerId}")
                        .patch(payload.toString().toRequestBody(jsonMedia))
                        .build()
                } else {
                    authedRequest("$base/api/owner/stickers")
                        .post(payload.toString().toRequestBody(jsonMedia))
                        .build()
                }
                val res = executeJson(req)
                val saved = parseVehicle(res.optJSONObject("sticker") ?: res)
                    .copy(style = vehicle.style)
                _vehicles.update { list ->
                    val idx = list.indexOfFirst { it.stickerId == saved.stickerId }
                    if (idx >= 0) list.toMutableList().apply { set(idx, saved) }
                    else listOf(saved) + list
                }
                saved
            }
        }

    override suspend fun deleteVehicle(stickerId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val base = PhoneUtils.validateSafeHttpBaseUrl(baseUrlProvider())
            val req = authedRequest("$base/api/owner/stickers/$stickerId").delete().build()
            executeJsonRaw(req)
            _vehicles.update { it.filterNot { v -> v.stickerId == stickerId } }
        }
    }

    override suspend fun setVehicleStatus(stickerId: String, status: StickerStatus): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = PhoneUtils.validateSafeHttpBaseUrl(baseUrlProvider())
                val body = JSONObject().put("status", status.name)
                val req = authedRequest("$base/api/owner/stickers/$stickerId")
                    .patch(body.toString().toRequestBody(jsonMedia))
                    .build()
                executeJson(req)
                _vehicles.update { list ->
                    list.map { if (it.stickerId == stickerId) it.copy(status = status) else it }
                }
            }
        }

    override suspend fun updateStickerStyle(stickerId: String, style: StickerStyleConfig): Result<Unit> {
        _vehicles.update { list ->
            list.map { if (it.stickerId == stickerId) it.copy(style = style) else it }
        }
        return Result.success(Unit)
    }

    override suspend fun sendReply(sessionId: String, text: String): Result<ChatMessage> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = PhoneUtils.validateSafeHttpBaseUrl(baseUrlProvider())
                val body = JSONObject().put("text", text.trim())
                val req = authedRequest("$base/api/owner/sessions/$sessionId/reply")
                    .post(body.toString().toRequestBody(jsonMedia))
                    .build()
                val res = executeJson(req)
                val msg = parseMessage(res.optJSONObject("message") ?: res)
                _sessions.update { list ->
                    list.map { s ->
                        if (s.sessionId == sessionId) {
                            s.copy(unread = false, messages = s.messages + msg)
                        } else s
                    }
                }
                msg
            }
        }

    override suspend fun decideCallRequest(
        sessionId: String,
        approve: Boolean,
        durationMinutes: Int
    ): Result<AlertSession> = withContext(Dispatchers.IO) {
        runCatching {
            val base = PhoneUtils.validateSafeHttpBaseUrl(baseUrlProvider())
            val body = JSONObject().apply {
                put("decision", if (approve) "APPROVE" else "DENY")
                if (approve) put("durationMinutes", durationMinutes)
            }
            val req = authedRequest("$base/api/owner/sessions/$sessionId/call-decision")
                .post(body.toString().toRequestBody(jsonMedia))
                .build()
            val res = executeJson(req)
            val newState = res.optString("callRequestState", if (approve) "APPROVED" else "DENIED")
                .let { st -> CallRequestState.entries.firstOrNull { it.name == st } ?: CallRequestState.NONE }
            val expiresMs = if (approve && res.has("grantExpiresAt") && !res.isNull("grantExpiresAt")) {
                parseEpochMillis(res.get("grantExpiresAt"))
            } else null

            var updated: AlertSession? = null
            _sessions.update { list ->
                list.map { s ->
                    if (s.sessionId == sessionId) {
                        val next = s.copy(callRequestState = newState, grantExpiresAtMs = expiresMs, unread = false)
                        updated = next
                        next
                    } else s
                }
            }
            updated ?: AlertSession(
                sessionId = sessionId,
                stickerId = "",
                vehicleName = "",
                plateText = "",
                alertType = AlertType.CALL_ACCESS_REQUEST,
                urgency = Urgency.NORMAL,
                reason = "",
                messagePreview = "",
                callRequestState = newState,
                grantExpiresAtMs = expiresMs,
                unread = false,
                createdAtMs = System.currentTimeMillis()
            )
        }
    }

    override suspend fun blockSession(sessionId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val base = PhoneUtils.validateSafeHttpBaseUrl(baseUrlProvider())
            val req = authedRequest("$base/api/owner/sessions/$sessionId/block")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            executeJson(req)
            _sessions.update { list ->
                list.map { s ->
                    if (s.sessionId == sessionId) {
                        s.copy(status = "BLOCKED", callRequestState = CallRequestState.DENIED, grantExpiresAtMs = null)
                    } else s
                }
            }
        }
    }

    override suspend fun markSessionRead(sessionId: String) {
        _sessions.update { list ->
            list.map { if (it.sessionId == sessionId) it.copy(unread = false) else it }
        }
    }

    override suspend fun recordIncomingAlert(payload: IncomingAlertPayload): AlertSession {
        val existing = _sessions.value.firstOrNull { it.sessionId == payload.sessionId }
        if (existing != null) return existing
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
            } else CallRequestState.NONE,
            unread = true,
            createdAtMs = System.currentTimeMillis(),
            messages = listOf(
                ChatMessage("push_${payload.sessionId}", "SCANNER", payload.messagePreview, System.currentTimeMillis())
            )
        )
        _sessions.update { listOf(session) + it }
        return session
    }

    private fun authedRequest(url: String): Request.Builder {
        val token = tokenProvider()
        if (token.isBlank()) {
            throw UnauthorizedException("Missing owner Bearer token")
        }
        return Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
    }

    private fun executeJson(request: Request): JSONObject {
        val raw = executeJsonRaw(request)
        return if (raw.isBlank()) JSONObject() else JSONObject(raw)
    }

    private fun executeJsonRaw(request: Request): String {
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (response.code == 401) {
                throw UnauthorizedException("HTTP 401: ${body.take(240)}")
            }
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${body.take(240)}")
            }
            return body
        }
    }

    class UnauthorizedException(message: String) : IOException(message)

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        internal fun parseVehiclesResponse(raw: String): List<VehicleSticker> {
            val arr = if (raw.trimStart().startsWith("[")) JSONArray(raw)
            else JSONObject(raw).optJSONArray("stickers") ?: JSONArray()
            return (0 until arr.length()).map { parseVehicle(arr.getJSONObject(it)) }
        }

        internal fun shareSettingsToJson(settings: ShareSettings): JSONObject = JSONObject().apply {
            put("showOwnerName", settings.showOwnerName)
            put("showVehicleName", settings.showVehicleName)
            put("showPlate", settings.showPlate.name)
            put("showNote", settings.showNote)
            put("showCommunityLabel", settings.showCommunityLabel)
            put("showPhoneCall", settings.showPhoneCall.name)
            put("showWhatsApp", settings.showWhatsApp.name)
            put("allowCallbackRequest", settings.allowCallbackRequest)
            put("allowLiveChat", settings.allowLiveChat)
            put("showEmergencyContact", settings.showEmergencyContact.name)
        }

        internal fun parseShareSettingsJson(raw: String): ShareSettings =
            runCatching { parseShareSettings(JSONObject(raw), ContactMode.ASK_FIRST, true) }
                .getOrDefault(ShareSettings())

        internal fun parseShareSettings(
            obj: JSONObject?,
            legacyContactMode: ContactMode,
            legacyShowPlate: Boolean
        ): ShareSettings {
            if (obj == null) return ShareSettings.fromLegacy(legacyContactMode, legacyShowPlate)
            val defaults = ShareSettings.fromLegacy(legacyContactMode, legacyShowPlate)
            return ShareSettings(
                showOwnerName = obj.optBoolean("showOwnerName", defaults.showOwnerName),
                showVehicleName = obj.optBoolean("showVehicleName", defaults.showVehicleName),
                showPlate = obj.optString("showPlate", defaults.showPlate.name).let { p ->
                    PlateDisplayMode.entries.firstOrNull { it.name.equals(p, ignoreCase = true) } ?: defaults.showPlate
                },
                showNote = obj.optBoolean("showNote", defaults.showNote),
                showCommunityLabel = obj.optBoolean("showCommunityLabel", defaults.showCommunityLabel),
                showPhoneCall = obj.optString("showPhoneCall", defaults.showPhoneCall.name).let { c ->
                    ChannelVisibility.entries.firstOrNull { it.name.equals(c, ignoreCase = true) } ?: defaults.showPhoneCall
                },
                showWhatsApp = obj.optString("showWhatsApp", defaults.showWhatsApp.name).let { c ->
                    ChannelVisibility.entries.firstOrNull { it.name.equals(c, ignoreCase = true) } ?: defaults.showWhatsApp
                },
                allowCallbackRequest = obj.optBoolean("allowCallbackRequest", defaults.allowCallbackRequest),
                allowLiveChat = obj.optBoolean("allowLiveChat", defaults.allowLiveChat),
                showEmergencyContact = obj.optString("showEmergencyContact", defaults.showEmergencyContact.name).let { e ->
                    EmergencyVisibility.entries.firstOrNull { it.name.equals(e, ignoreCase = true) } ?: defaults.showEmergencyContact
                }
            )
        }

        internal fun parseVehicle(obj: JSONObject): VehicleSticker {
            val contactMode = obj.optString("contactMode", "ASK_FIRST").let { m ->
                ContactMode.entries.firstOrNull { it.name.equals(m, ignoreCase = true) } ?: ContactMode.ASK_FIRST
            }
            val showPlateBool = obj.optBoolean("showPlate", true)
            val shareSettings = parseShareSettings(obj.optJSONObject("shareSettings"), contactMode, showPlateBool)
            return VehicleSticker(
                stickerId = obj.optString("stickerId", obj.optString("id")),
                displayName = obj.optString("displayName", "My Vehicle"),
                plateText = obj.optString("plateText", ""),
                showPlate = shareSettings.showPlate != PlateDisplayMode.HIDDEN,
                vehicleType = obj.optString("vehicleType", "SUV").let { t ->
                    VehicleType.entries.firstOrNull { it.name.equals(t, ignoreCase = true) } ?: VehicleType.SUV
                },
                note = obj.optString("note", ""),
                communityLabel = obj.optString("communityLabel", ""),
                contactMode = shareSettings.toLegacyContactMode(),
                status = obj.optString("status", "ACTIVE").let { s ->
                    StickerStatus.entries.firstOrNull { it.name.equals(s, ignoreCase = true) } ?: StickerStatus.ACTIVE
                },
                phoneE164 = obj.optString("phoneE164").takeIf { it.isNotBlank() && it != "null" },
                whatsappE164 = obj.optString("whatsappE164").takeIf { it.isNotBlank() && it != "null" },
                ownerDisplayName = obj.optString("ownerDisplayName").takeIf { it.isNotBlank() && it != "null" },
                emergencyPhoneE164 = obj.optString("emergencyPhoneE164").takeIf { it.isNotBlank() && it != "null" },
                shareSettings = shareSettings
            )
        }

        internal fun parseSessionsResponse(raw: String): List<AlertSession> {
            val arr = if (raw.trimStart().startsWith("[")) JSONArray(raw)
            else JSONObject(raw).optJSONArray("sessions") ?: JSONArray()
            return (0 until arr.length()).map { parseSession(arr.getJSONObject(it)) }
        }

        internal fun parseSession(obj: JSONObject): AlertSession {
            val messagesArr = obj.optJSONArray("messages") ?: JSONArray()
            val msgs = (0 until messagesArr.length()).map { parseMessage(messagesArr.getJSONObject(it)) }
            val reason = obj.optString("reason", "Other")
            val alertType = obj.optString("alertType", "MESSAGE").let { a ->
                AlertType.entries.firstOrNull { it.name.equals(a, ignoreCase = true) } ?: AlertType.MESSAGE
            }
            val urgency = obj.optString("urgency", if (ParkPingConstants.isUrgentReason(reason)) "URGENT" else "NORMAL")
                .let { u -> Urgency.entries.firstOrNull { it.name.equals(u, ignoreCase = true) } ?: Urgency.NORMAL }
            val callState = obj.optString("callRequestState", "NONE").let { c ->
                CallRequestState.entries.firstOrNull { it.name.equals(c, ignoreCase = true) } ?: CallRequestState.NONE
            }
            return AlertSession(
                sessionId = obj.optString("sessionId", obj.optString("id")),
                stickerId = obj.optString("stickerId", ""),
                vehicleName = obj.optString("vehicleName", "Vehicle"),
                plateText = obj.optString("plateText", ""),
                alertType = alertType,
                urgency = urgency,
                reason = reason,
                messagePreview = obj.optString("messagePreview", msgs.firstOrNull()?.text.orEmpty()),
                scannerName = obj.optString("scannerName").takeIf { it.isNotBlank() && it != "null" },
                callbackPhone = obj.optString("callbackPhone").takeIf { it.isNotBlank() && it != "null" },
                status = obj.optString("status", "OPEN"),
                callRequestState = callState,
                grantExpiresAtMs = if (obj.has("grantExpiresAt") && !obj.isNull("grantExpiresAt")) {
                    parseEpochMillis(obj.get("grantExpiresAt"))
                } else null,
                unread = obj.optBoolean("unread", false),
                createdAtMs = if (obj.has("createdAt")) parseEpochMillis(obj.get("createdAt")) else System.currentTimeMillis(),
                messages = msgs
            )
        }

        internal fun parseMessage(obj: JSONObject): ChatMessage = ChatMessage(
            id = obj.optString("id", "msg_${System.nanoTime()}"),
            sender = obj.optString("sender", "OWNER").uppercase(),
            text = obj.optString("text", ""),
            timestampMs = if (obj.has("createdAt")) parseEpochMillis(obj.get("createdAt")) else System.currentTimeMillis()
        )

        private fun parseEpochMillis(value: Any?): Long = when (value) {
            is Number -> {
                val n = value.toLong()
                if (n < 10_000_000_000L) n * 1000L else n
            }
            is String -> value.toLongOrNull()?.let { if (it < 10_000_000_000L) it * 1000L else it }
                ?: runCatching { java.time.Instant.parse(value).toEpochMilli() }.getOrDefault(System.currentTimeMillis())
            else -> System.currentTimeMillis()
        }
    }
}
