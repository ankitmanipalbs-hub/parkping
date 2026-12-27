package com.parkping.app

import com.parkping.app.data.CallRequestState
import com.parkping.app.data.ChannelVisibility
import com.parkping.app.data.ContactMode
import com.parkping.app.data.EmergencyVisibility
import com.parkping.app.data.LocalDemoRepository
import com.parkping.app.data.PlateDisplayMode
import com.parkping.app.data.RemoteParkPingRepository
import com.parkping.app.data.ScannerPreviewSnapshot
import com.parkping.app.data.ShareSettings
import com.parkping.app.data.StickerStatus
import com.parkping.app.data.VehicleSticker
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepositoryStateTest {

    @Test
    fun demoRepositorySupportsVehicleCrudAndStatusToggle() = runTest {
        val repo = LocalDemoRepository(clock = { 1_000_000L })
        val initialCount = repo.vehicles.value.size
        assertTrue(initialCount >= 2)

        val added = repo.saveVehicle(
            VehicleSticker(
                stickerId = "",
                displayName = "Tata Nexon EV",
                plateText = "mh 12 ab 4321",
                phoneE164 = "9876543210",
                emergencyPhoneE164 = "9820012345",
                shareSettings = ShareSettings.maxPrivacy()
            )
        ).getOrThrow()

        assertEquals(initialCount + 1, repo.vehicles.value.size)
        assertEquals("MH 12 AB 4321", added.plateText)
        assertEquals("+919876543210", added.phoneE164)
        assertEquals("+919820012345", added.emergencyPhoneE164)
        assertEquals(ContactMode.PRIVATE, added.contactMode)
        assertFalse(added.showPlate)

        repo.setVehicleStatus(added.stickerId, StickerStatus.PAUSED).getOrThrow()
        assertEquals(
            StickerStatus.PAUSED,
            repo.vehicles.value.first { it.stickerId == added.stickerId }.status
        )

        repo.deleteVehicle(added.stickerId).getOrThrow()
        assertEquals(initialCount, repo.vehicles.value.size)
    }

    @Test
    fun demoRepositoryHandlesIncomingAlertReplyApproveDenyAndBlock() = runTest {
        var now = 1_700_000_000_000L
        val repo = LocalDemoRepository(clock = { now })

        val payload = repo.buildDemoIncomingPayload(urgent = true)
        val session = repo.recordIncomingAlert(payload)
        assertEquals(CallRequestState.PENDING, session.callRequestState)
        assertTrue(session.unread)

        repo.sendReply(session.sessionId, "Coming down in 2 minutes!").getOrThrow()
        val afterReply = repo.sessions.value.first { it.sessionId == session.sessionId }
        assertFalse(afterReply.unread)
        assertEquals(2, afterReply.messages.size)
        assertEquals("OWNER", afterReply.messages.last().sender)

        val approved = repo.decideCallRequest(session.sessionId, approve = true, durationMinutes = 15).getOrThrow()
        assertEquals(CallRequestState.APPROVED, approved.callRequestState)
        assertEquals(now + 15 * 60_000L, approved.grantExpiresAtMs)

        repo.blockSession(session.sessionId).getOrThrow()
        val blocked = repo.sessions.value.first { it.sessionId == session.sessionId }
        assertEquals("BLOCKED", blocked.status)
        assertEquals(CallRequestState.DENIED, blocked.callRequestState)
        assertNull(blocked.grantExpiresAtMs)
    }

    @Test
    fun shareSettingsSerializationRoundTripAndDefaults() {
        val custom = ShareSettings(
            showOwnerName = true,
            showVehicleName = false,
            showPlate = PlateDisplayMode.FULL,
            showNote = false,
            showCommunityLabel = true,
            showPhoneCall = ChannelVisibility.DIRECT,
            showWhatsApp = ChannelVisibility.HIDDEN,
            allowCallbackRequest = false,
            allowLiveChat = true,
            showEmergencyContact = EmergencyVisibility.DIRECT
        )
        val json = RemoteParkPingRepository.shareSettingsToJson(custom)
        val decoded = RemoteParkPingRepository.parseShareSettingsJson(json.toString())
        assertEquals(custom, decoded)
        assertEquals(ContactMode.DIRECT, decoded.toLegacyContactMode())
        assertTrue(decoded.hasAnyContactMethod())

        // All contact channels off triggers hasAnyContactMethod() == false
        val none = ShareSettings(
            showPhoneCall = ChannelVisibility.HIDDEN,
            showWhatsApp = ChannelVisibility.HIDDEN,
            allowCallbackRequest = false,
            allowLiveChat = false,
            showEmergencyContact = EmergencyVisibility.HIDDEN
        )
        assertFalse(none.hasAnyContactMethod())
    }

    @Test
    fun scannerPreviewStrictlyHonorsEveryShareSettingToggle() {
        val vehicle = VehicleSticker(
            stickerId = "v1",
            displayName = "Hyundai Creta EV",
            plateText = "KA 01 AB 1234",
            note = "Near Gate 2",
            communityLabel = "Palm Meadows RWA",
            phoneE164 = "+919876500001",
            whatsappE164 = "+919876500001",
            ownerDisplayName = "Aarav Sharma",
            emergencyPhoneE164 = "+919876599999",
            status = StickerStatus.ACTIVE,
            shareSettings = ShareSettings.maxPrivacy()
        )

        val privatePreview = ScannerPreviewSnapshot.fromVehicle(vehicle)
        assertNull(privatePreview.ownerDisplayName)
        assertEquals("Hyundai Creta EV", privatePreview.vehicleDisplayName)
        assertNull(privatePreview.plateText)
        assertEquals("Near Gate 2", privatePreview.note)
        assertNull(privatePreview.communityLabel)
        assertTrue(privatePreview.showCallbackTab)
        assertTrue(privatePreview.showChatTab)
        assertEquals(ChannelVisibility.HIDDEN, privatePreview.phoneCallMode)
        assertEquals(ChannelVisibility.HIDDEN, privatePreview.whatsAppMode)
        assertFalse(privatePreview.showEmergencyPill)
        assertNull(privatePreview.emergencyPhoneDisplay)

        val openPreview = ScannerPreviewSnapshot.fromVehicle(
            vehicle.copy(shareSettings = ShareSettings.openDirect().copy(showPlate = PlateDisplayMode.FULL))
        )
        assertEquals("Aarav Sharma", openPreview.ownerDisplayName)
        assertEquals("KA 01 AB 1234", openPreview.plateText)
        assertEquals("Palm Meadows RWA", openPreview.communityLabel)
        assertEquals(ChannelVisibility.DIRECT, openPreview.phoneCallMode)
        assertEquals(ChannelVisibility.DIRECT, openPreview.whatsAppMode)
        assertTrue(openPreview.showEmergencyPill)
        assertNotNull(openPreview.emergencyPhoneDisplay)

        // Paused stickers hide all interactive actions even in Open Direct mode
        val pausedPreview = ScannerPreviewSnapshot.fromVehicle(
            vehicle.copy(status = StickerStatus.PAUSED, shareSettings = ShareSettings.openDirect())
        )
        assertFalse(pausedPreview.showCallbackTab)
        assertFalse(pausedPreview.showChatTab)
        assertEquals(ChannelVisibility.HIDDEN, pausedPreview.phoneCallMode)
        assertEquals(ChannelVisibility.HIDDEN, pausedPreview.whatsAppMode)
        assertFalse(pausedPreview.showEmergencyPill)
    }
}
