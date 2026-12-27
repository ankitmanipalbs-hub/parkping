package com.parkping.app.data

enum class ContactMode(val label: String, val description: String) {
    PRIVATE("Private", "Only callback & anonymous chat. Your number stays hidden."),
    ASK_FIRST("Ask First", "Scanner requests call/WhatsApp; you approve for 15 minutes."),
    DIRECT("Direct", "Show your Call & WhatsApp buttons directly on the sticker page.")
}

enum class StickerStatus(val label: String) {
    ACTIVE("Active"),
    PAUSED("Paused"),
    REVOKED("Revoked")
}

enum class CallRequestState(val label: String) {
    NONE("None"),
    PENDING("Requested"),
    APPROVED("Approved"),
    DENIED("Declined")
}

enum class AlertType {
    CALLBACK_REQUEST,
    MESSAGE,
    CALL_ACCESS_REQUEST
}

enum class Urgency {
    NORMAL,
    URGENT
}

enum class VehicleType(val label: String) {
    SEDAN("Sedan"),
    SUV("SUV"),
    HATCHBACK("Hatchback"),
    BIKE("Bike"),
    EV("EV"),
    VAN("Van")
}

enum class PlateDisplayMode(val label: String) {
    FULL("Full Plate"),
    MASKED("Masked"),
    HIDDEN("Hidden")
}

enum class QrDotStyle(val label: String) {
    SQUARE("Square"),
    ROUNDED("Rounded"),
    DOTS("Dots")
}

enum class QrEyeStyle(val label: String) {
    SHARP("Sharp"),
    ROUNDED("Rounded"),
    PILL("Pill")
}

enum class QrEmblem(val label: String) {
    CAR("Car"),
    PHONE_CHAT("Chat"),
    SHIELD("Shield"),
    NONE("None")
}

enum class StickerTemplate(
    val label: String,
    val primaryHex: Long,
    val accentHex: Long,
    val backgroundHex: Long,
    val surfaceHex: Long,
    val textHex: Long,
    val subtextHex: Long,
    val isDark: Boolean = false
) {
    CLEAN_PEARL(
        label = "Clean Pearl",
        primaryHex = 0xFF1D4ED8,
        accentHex = 0xFF10B981,
        backgroundHex = 0xFFFFFFFF,
        surfaceHex = 0xFFF1F5F9,
        textHex = 0xFF0F172A,
        subtextHex = 0xFF475569
    ),
    HAZARD_AMBER(
        label = "Hazard Amber",
        primaryHex = 0xFFD97706,
        accentHex = 0xFF0F172A,
        backgroundHex = 0xFFFFFBEB,
        surfaceHex = 0xFFFEF3C7,
        textHex = 0xFF111827,
        subtextHex = 0xFF78350F
    ),
    EMERALD_COMMUNITY(
        label = "Emerald",
        primaryHex = 0xFF059669,
        accentHex = 0xFF065F46,
        backgroundHex = 0xFFECFDF5,
        surfaceHex = 0xFFD1FAE5,
        textHex = 0xFF064E3B,
        subtextHex = 0xFF047857
    ),
    ROYAL_INDIGO(
        label = "Royal Indigo",
        primaryHex = 0xFF4F46E5,
        accentHex = 0xFF0EA5E9,
        backgroundHex = 0xFFEEF2FF,
        surfaceHex = 0xFFE0E7FF,
        textHex = 0xFF1E1B4B,
        subtextHex = 0xFF3730A3
    ),
    MIDNIGHT_CARBON(
        label = "Midnight",
        primaryHex = 0xFF38BDF8,
        accentHex = 0xFF34D399,
        backgroundHex = 0xFF0F172A,
        surfaceHex = 0xFF1E293B,
        textHex = 0xFFF8FAFC,
        subtextHex = 0xFFCBD5E1,
        isDark = true
    ),
    CLASSIC_LOW_INK(
        label = "Low Ink B&W",
        primaryHex = 0xFF111827,
        accentHex = 0xFF374151,
        backgroundHex = 0xFFFFFFFF,
        surfaceHex = 0xFFF3F4F6,
        textHex = 0xFF111827,
        subtextHex = 0xFF4B5563
    )
}

enum class StickerPrintLayout(
    val label: String,
    val subtitle: String,
    val columns: Int,
    val rows: Int
) {
    A4_FOUR_UP("4-up A4 Sheet", "2×2 with cut lines & crop marks", 2, 2),
    A4_TWO_UP("2-up A4 Large", "Big windshield stickers", 1, 2),
    PHOTO_4X6("4×6\" Photo", "Single glossy/matte photo sticker", 1, 1),
    DASH_CARD_35X25("3.5×2.5\" Card", "Compact dashboard or bike card", 1, 1)
}

enum class VibrationPattern(val label: String) {
    DOUBLE_PULSE("Double Pulse"),
    CONTINUOUS("Continuous"),
    GENTLE("Gentle"),
    OFF("Off")
}

data class QrPaletteColor(val id: String, val label: String, val argb: Int) {
    companion object {
        val OBSIDIAN = QrPaletteColor("obsidian", "Obsidian", 0xFF111827.toInt())
        val DEEP_NAVY = QrPaletteColor("navy", "Deep Navy", 0xFF1E3A8A.toInt())
        val FOREST = QrPaletteColor("forest", "Forest", 0xFF065F46.toInt())
        val SLATE = QrPaletteColor("slate", "Slate", 0xFF334155.toInt())
        val ESPRESSO = QrPaletteColor("espresso", "Espresso", 0xFF451A03.toInt())

        val ALL = listOf(OBSIDIAN, DEEP_NAVY, FOREST, SLATE, ESPRESSO)

        fun byId(id: String): QrPaletteColor = ALL.firstOrNull { it.id == id } ?: OBSIDIAN
    }
}

data class StickerStyleConfig(
    val template: StickerTemplate = StickerTemplate.CLEAN_PEARL,
    val headline: String = "Need me to move?",
    val plateDisplayMode: PlateDisplayMode = PlateDisplayMode.MASKED,
    val qrDotStyle: QrDotStyle = QrDotStyle.ROUNDED,
    val qrEyeStyle: QrEyeStyle = QrEyeStyle.ROUNDED,
    val qrColorId: String = QrPaletteColor.OBSIDIAN.id,
    val qrEmblem: QrEmblem = QrEmblem.CAR,
    val showActionRow: Boolean = true,
    val showCommunityFooter: Boolean = true,
    val useOfflineVCard: Boolean = false
) {
    val qrColor: QrPaletteColor get() = QrPaletteColor.byId(qrColorId)
}

enum class ChannelVisibility(val label: String) {
    HIDDEN("Hidden"),
    ASK_FIRST("Ask First"),
    DIRECT("Direct")
}

enum class EmergencyVisibility(val label: String) {
    HIDDEN("Hidden"),
    DIRECT("Direct")
}

/**
 * Granular per-user / per-vehicle controls over exactly what info is shown
 * when a ParkPing QR code is scanned (privacy-first defaults).
 */
data class ShareSettings(
    val showOwnerName: Boolean = false,
    val showVehicleName: Boolean = true,
    val showPlate: PlateDisplayMode = PlateDisplayMode.MASKED,
    val showNote: Boolean = true,
    val showCommunityLabel: Boolean = true,
    val showPhoneCall: ChannelVisibility = ChannelVisibility.ASK_FIRST,
    val showWhatsApp: ChannelVisibility = ChannelVisibility.ASK_FIRST,
    val allowCallbackRequest: Boolean = true,
    val allowLiveChat: Boolean = true,
    val showEmergencyContact: EmergencyVisibility = EmergencyVisibility.HIDDEN
) {
    /** Derives legacy ContactMode for backward compatibility with older API consumers. */
    fun toLegacyContactMode(): ContactMode = when {
        showPhoneCall == ChannelVisibility.DIRECT || showWhatsApp == ChannelVisibility.DIRECT -> ContactMode.DIRECT
        showPhoneCall == ChannelVisibility.ASK_FIRST || showWhatsApp == ChannelVisibility.ASK_FIRST -> ContactMode.ASK_FIRST
        else -> ContactMode.PRIVATE
    }

    /** True if the scanner has at least one way to reach the owner. */
    fun hasAnyContactMethod(): Boolean =
        allowCallbackRequest ||
            allowLiveChat ||
            showPhoneCall != ChannelVisibility.HIDDEN ||
            showWhatsApp != ChannelVisibility.HIDDEN ||
            showEmergencyContact == EmergencyVisibility.DIRECT

    companion object {
        fun maxPrivacy() = ShareSettings(
            showOwnerName = false,
            showVehicleName = true,
            showPlate = PlateDisplayMode.HIDDEN,
            showNote = true,
            showCommunityLabel = false,
            showPhoneCall = ChannelVisibility.HIDDEN,
            showWhatsApp = ChannelVisibility.HIDDEN,
            allowCallbackRequest = true,
            allowLiveChat = true,
            showEmergencyContact = EmergencyVisibility.HIDDEN
        )

        fun balancedAskFirst() = ShareSettings()

        fun openDirect() = ShareSettings(
            showOwnerName = true,
            showVehicleName = true,
            showPlate = PlateDisplayMode.MASKED,
            showNote = true,
            showCommunityLabel = true,
            showPhoneCall = ChannelVisibility.DIRECT,
            showWhatsApp = ChannelVisibility.DIRECT,
            allowCallbackRequest = true,
            allowLiveChat = true,
            showEmergencyContact = EmergencyVisibility.DIRECT
        )

        fun fromLegacy(contactMode: ContactMode, showPlate: Boolean): ShareSettings {
            val channel = when (contactMode) {
                ContactMode.PRIVATE -> ChannelVisibility.HIDDEN
                ContactMode.ASK_FIRST -> ChannelVisibility.ASK_FIRST
                ContactMode.DIRECT -> ChannelVisibility.DIRECT
            }
            return ShareSettings(
                showPlate = if (showPlate) PlateDisplayMode.MASKED else PlateDisplayMode.HIDDEN,
                showPhoneCall = channel,
                showWhatsApp = channel
            )
        }
    }
}

/** Exact projection of what a public scanner sees on the ParkPing web page. */
data class ScannerPreviewSnapshot(
    val ownerDisplayName: String?,
    val vehicleDisplayName: String?,
    val plateText: String?,
    val note: String?,
    val communityLabel: String?,
    val showCallbackTab: Boolean,
    val showChatTab: Boolean,
    val phoneCallMode: ChannelVisibility,
    val whatsAppMode: ChannelVisibility,
    val showEmergencyPill: Boolean,
    val emergencyPhoneDisplay: String?
) {
    companion object {
        fun fromVehicle(vehicle: VehicleSticker, defaultOwnerName: String = ""): ScannerPreviewSnapshot {
            val s = vehicle.shareSettings
            val isActive = vehicle.status == StickerStatus.ACTIVE
            val ownerName = vehicle.ownerDisplayName?.takeIf { it.isNotBlank() }
                ?: defaultOwnerName.takeIf { it.isNotBlank() }
            val maskedOrFullPlate = PhoneUtils.formatPlateForDisplay(vehicle.plateText, s.showPlate)
                .takeIf { it.isNotBlank() }
            val hasEmergency = isActive &&
                s.showEmergencyContact == EmergencyVisibility.DIRECT &&
                !vehicle.emergencyPhoneE164.isNullOrBlank()
            return ScannerPreviewSnapshot(
                ownerDisplayName = if (s.showOwnerName) ownerName else null,
                vehicleDisplayName = if (s.showVehicleName) vehicle.displayName.takeIf { it.isNotBlank() } else null,
                plateText = maskedOrFullPlate,
                note = if (s.showNote) vehicle.note.takeIf { it.isNotBlank() } else null,
                communityLabel = if (s.showCommunityLabel) vehicle.communityLabel.takeIf { it.isNotBlank() } else null,
                showCallbackTab = isActive && s.allowCallbackRequest,
                showChatTab = isActive && s.allowLiveChat,
                phoneCallMode = if (isActive && !vehicle.phoneE164.isNullOrBlank()) s.showPhoneCall else ChannelVisibility.HIDDEN,
                whatsAppMode = if (isActive && !(vehicle.whatsappE164 ?: vehicle.phoneE164).isNullOrBlank()) s.showWhatsApp else ChannelVisibility.HIDDEN,
                showEmergencyPill = hasEmergency,
                emergencyPhoneDisplay = if (hasEmergency) PhoneUtils.formatPhoneDisplay(vehicle.emergencyPhoneE164) else null
            )
        }
    }
}

data class VehicleSticker(
    val stickerId: String,
    val displayName: String,
    val plateText: String,
    val showPlate: Boolean = true,
    val vehicleType: VehicleType = VehicleType.SUV,
    val note: String = "",
    val communityLabel: String = "",
    val contactMode: ContactMode = ContactMode.ASK_FIRST,
    val status: StickerStatus = StickerStatus.ACTIVE,
    val phoneE164: String? = null,
    val whatsappE164: String? = null,
    val ownerDisplayName: String? = null,
    val emergencyPhoneE164: String? = null,
    val shareSettings: ShareSettings = ShareSettings.fromLegacy(contactMode, showPlate),
    val style: StickerStyleConfig = StickerStyleConfig()
)

data class ChatMessage(
    val id: String,
    val sender: String, // "SCANNER" or "OWNER"
    val text: String,
    val timestampMs: Long
)

data class AlertSession(
    val sessionId: String,
    val stickerId: String,
    val vehicleName: String,
    val plateText: String,
    val alertType: AlertType,
    val urgency: Urgency,
    val reason: String,
    val messagePreview: String,
    val scannerName: String? = null,
    val callbackPhone: String? = null,
    val status: String = "OPEN", // OPEN, CLOSED, BLOCKED
    val callRequestState: CallRequestState = CallRequestState.NONE,
    val grantExpiresAtMs: Long? = null,
    val unread: Boolean = true,
    val createdAtMs: Long,
    val messages: List<ChatMessage> = emptyList()
)

data class IncomingAlertPayload(
    val alertType: AlertType,
    val urgency: Urgency,
    val stickerId: String,
    val sessionId: String,
    val vehicleName: String,
    val plateText: String,
    val reason: String,
    val messagePreview: String,
    val callbackPhone: String? = null,
    val scannerName: String? = null,
    val isTestAlert: Boolean = false
)

data class ToneSettings(
    val selectedToneId: String = "car_horn",
    val customToneUri: String? = null,
    val urgentToneId: String = "hazard_urgent",
    val urgentCustomToneUri: String? = null,
    val vibrationPattern: VibrationPattern = VibrationPattern.DOUBLE_PULSE,
    val ringDurationSeconds: Int = 30,
    val urgentOverrideAlarm: Boolean = true
)

data class OwnerProfile(
    val ownerId: String = "",
    val ownerToken: String = "",
    val displayName: String = "ParkPing Owner",
    val recoveryCode: String = "",
    val serverBaseUrl: String = ParkPingConstants.DEFAULT_SERVER_BASE_URL,
    val demoModeEnabled: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val defaultShareSettings: ShareSettings = ShareSettings()
)

object ParkPingConstants {
    const val DEFAULT_SERVER_BASE_URL = "https://parkping.example.workers.dev"

    val QUICK_REASONS = listOf(
        "Blocking exit",
        "Lights on",
        "Towing / Emergency",
        "Window open",
        "Minor scratch",
        "Other"
    )

    val URGENT_REASONS = setOf("Towing / Emergency", "Minor scratch")

    val HEADLINE_PRESETS = listOf(
        "Need me to move?",
        "Parking Issue? Scan Me",
        "Reach Car Owner"
    )

    val OWNER_QUICK_REPLIES = listOf(
        "Coming down in 2 minutes!",
        "Moving the car right away, sorry!",
        "Thank you so much for letting me know!",
        "Please call me on the number I shared."
    )

    fun isUrgentReason(reason: String): Boolean = URGENT_REASONS.contains(reason)
}
