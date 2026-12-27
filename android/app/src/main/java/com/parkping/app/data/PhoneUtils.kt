package com.parkping.app.data

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object PhoneUtils {
    /**
     * Normalizes Indian (default +91) or international phone input into E.164 format (+<digits>).
     * Returns null if input is invalid.
     */
    fun normalizePhoneToE164(raw: String, defaultCountryCode: String = "91"): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        val hasPlus = trimmed.startsWith("+")
        val digitsOnly = trimmed.filter { it.isDigit() }
        if (digitsOnly.isEmpty()) return null

        return when {
            hasPlus -> {
                if (digitsOnly.length in 8..15) "+$digitsOnly" else null
            }
            digitsOnly.startsWith("00") && digitsOnly.length in 10..17 -> {
                "+${digitsOnly.drop(2)}"
            }
            defaultCountryCode == "91" && digitsOnly.length == 10 && digitsOnly[0] in '6'..'9' -> {
                "+91$digitsOnly"
            }
            defaultCountryCode == "91" && digitsOnly.length == 11 && digitsOnly.startsWith("0") && digitsOnly[1] in '6'..'9' -> {
                "+91${digitsOnly.drop(1)}"
            }
            defaultCountryCode == "91" && digitsOnly.length == 12 && digitsOnly.startsWith("91") && digitsOnly[2] in '6'..'9' -> {
                "+$digitsOnly"
            }
            digitsOnly.length == 10 -> "+$defaultCountryCode$digitsOnly"
            digitsOnly.length in 11..15 -> "+$digitsOnly"
            else -> null
        }
    }

    /** Formats an E.164 number cleanly for UI display (friendly grouping for +91 numbers). */
    fun formatPhoneDisplay(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val e164 = normalizePhoneToE164(raw) ?: return raw.trim()
        return if (e164.startsWith("+91") && e164.length == 13) {
            val local = e164.substring(3)
            "+91 ${local.substring(0, 5)} ${local.substring(5)}"
        } else {
            e164
        }
    }

    /**
     * Masks license plates for public display while keeping them recognizable.
     * Supports:
     * - Standard Indian plates: "KA 01 AB 1234" -> "KA 01 •• 1234"
     * - BH-series plates:       "22 BH 1234 AA" -> "22 BH •••• AA"
     * - Generic plates:         masks middle characters.
     */
    fun maskPlate(plate: String): String {
        val normalized = plate.trim().uppercase().replace(Regex("\\s+"), " ")
        if (normalized.isEmpty()) return ""

        // BH-series: e.g., 22 BH 1234 AA or 22BH1234AA
        val bhRegex = Regex("^(\\d{2})\\s*BH\\s*(\\d{4})\\s*([A-Z]{1,2})$")
        bhRegex.matchEntire(normalized)?.let { m ->
            val yr = m.groupValues[1]
            val series = m.groupValues[3]
            return "$yr BH •••• $series"
        }

        // Standard Indian: e.g., KA 01 AB 1234, DL 3C AB 1234, or KA01AB1234
        val stdRegex = Regex("^([A-Z]{2})\\s*(\\d{2}|\\d[A-Z]?)\\s*([A-Z]{1,3})\\s*(\\d{1,4})$")
        stdRegex.matchEntire(normalized)?.let { m ->
            val state = m.groupValues[1]
            val rto = m.groupValues[2]
            val letters = m.groupValues[3]
            val digits = m.groupValues[4]
            val dots = "•".repeat(letters.length.coerceAtLeast(2))
            return "$state $rto $dots $digits"
        }

        // Fallback for custom formats
        val compact = normalized.replace(" ", "")
        return if (compact.length <= 4) {
            "•".repeat(compact.length)
        } else {
            val head = compact.take(2)
            val tail = compact.takeLast(minOf(4, compact.length - 3))
            val dots = "•".repeat((compact.length - head.length - tail.length).coerceAtLeast(2))
            "$head $dots $tail"
        }
    }

    /** Formats plate according to user's selected PlateDisplayMode. */
    fun formatPlateForDisplay(plate: String, mode: PlateDisplayMode): String {
        val clean = plate.trim().uppercase().replace(Regex("\\s+"), " ")
        return when (mode) {
            PlateDisplayMode.FULL -> clean
            PlateDisplayMode.MASKED -> maskPlate(clean)
            PlateDisplayMode.HIDDEN -> ""
        }
    }

    fun buildTelUrl(phone: String): String {
        val e164 = normalizePhoneToE164(phone) ?: phone.filter { it.isDigit() || it == '+' }
        return "tel:$e164"
    }

    fun buildWhatsAppUrl(phone: String, message: String): String {
        val e164 = normalizePhoneToE164(phone) ?: return ""
        val digits = e164.removePrefix("+")
        val encoded = URLEncoder.encode(message, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
        return "https://wa.me/$digits?text=$encoded"
    }

    /** Cleans base URL and builds privacy-safe public QR link: https://<baseUrl>/s/<stickerId> (NO phone number!). */
    fun buildPublicStickerUrl(baseUrl: String, stickerId: String): String {
        val cleanBase = validateSafeHttpBaseUrl(baseUrl)
        val cleanId = stickerId.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        return "$cleanBase/s/$cleanId"
    }

    fun validateSafeHttpBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ParkPingConstants.DEFAULT_SERVER_BASE_URL
        val withScheme = if (trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
        return withScheme.trimEnd('/')
    }

    /**
     * Builds an Offline vCard 3.0 payload for users who explicitly opt-in to offline QR mode.
     * Escapes vCard special characters properly.
     */
    fun buildVCard30(
        displayName: String,
        phone: String?,
        plateText: String? = null,
        note: String? = null
    ): String {
        fun esc(v: String): String = v
            .replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace(",", "\\,")
            .replace("\n", "\\n")
            .replace("\r", "")

        val sb = StringBuilder()
        sb.appendLine("BEGIN:VCARD")
        sb.appendLine("VERSION:3.0")
        sb.appendLine("FN:${esc(displayName.ifBlank { "ParkPing Vehicle Owner" })}")
        val e164 = phone?.let { normalizePhoneToE164(it) }
        if (!e164.isNullOrBlank()) {
            sb.appendLine("TEL;TYPE=CELL:$e164")
        }
        val combinedNote = buildString {
            if (!plateText.isNullOrBlank()) append("Vehicle: ${plateText.trim()}")
            if (!note.isNullOrBlank()) {
                if (isNotEmpty()) append(" | ")
                append(note.trim())
            }
        }
        if (combinedNote.isNotBlank()) {
            sb.appendLine("NOTE:${esc(combinedNote)}")
        }
        sb.append("END:VCARD")
        return sb.toString()
    }
}
