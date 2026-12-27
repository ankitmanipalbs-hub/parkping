package com.parkping.app.data

import kotlinx.coroutines.flow.StateFlow

interface ParkPingRepository {
    val vehicles: StateFlow<List<VehicleSticker>>
    val sessions: StateFlow<List<AlertSession>>

    suspend fun refresh(): Result<Unit>
    suspend fun saveVehicle(vehicle: VehicleSticker): Result<VehicleSticker>
    suspend fun deleteVehicle(stickerId: String): Result<Unit>
    suspend fun setVehicleStatus(stickerId: String, status: StickerStatus): Result<Unit>
    suspend fun updateStickerStyle(stickerId: String, style: StickerStyleConfig): Result<Unit>

    suspend fun sendReply(sessionId: String, text: String): Result<ChatMessage>
    suspend fun decideCallRequest(
        sessionId: String,
        approve: Boolean,
        durationMinutes: Int = 15
    ): Result<AlertSession>
    suspend fun blockSession(sessionId: String): Result<Unit>
    suspend fun markSessionRead(sessionId: String)

    /** Ensures an incoming push session exists locally so quick actions and chat work immediately. */
    suspend fun recordIncomingAlert(payload: IncomingAlertPayload): AlertSession
}
