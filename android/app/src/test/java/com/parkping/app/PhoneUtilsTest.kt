package com.parkping.app

import com.parkping.app.data.PhoneUtils
import com.parkping.app.data.PlateDisplayMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneUtilsTest {

    @Test
    fun normalizeIndianMobileNumbers() {
        assertEquals("+919876543210", PhoneUtils.normalizePhoneToE164("9876543210"))
        assertEquals("+919876543210", PhoneUtils.normalizePhoneToE164("98765 43210"))
        assertEquals("+919876543210", PhoneUtils.normalizePhoneToE164("09876543210"))
        assertEquals("+919876543210", PhoneUtils.normalizePhoneToE164("+91 98765-43210"))
        assertEquals("+919876543210", PhoneUtils.normalizePhoneToE164("919876543210"))
        assertEquals("+14155552671", PhoneUtils.normalizePhoneToE164("+1 415 555 2671"))
        assertNull(PhoneUtils.normalizePhoneToE164("12345"))
        assertNull(PhoneUtils.normalizePhoneToE164(""))
    }

    @Test
    fun formatIndianPhoneDisplay() {
        assertEquals("+91 98765 43210", PhoneUtils.formatPhoneDisplay("9876543210"))
        assertEquals("+14155552671", PhoneUtils.formatPhoneDisplay("+14155552671"))
    }

    @Test
    fun maskStandardAndBhSeriesPlates() {
        assertEquals("KA 01 •• 1234", PhoneUtils.maskPlate("KA 01 AB 1234"))
        assertEquals("DL 3C •• 9999", PhoneUtils.maskPlate("dl 3c xy 9999"))
        assertEquals("KA 01 •• 1234", PhoneUtils.maskPlate("KA01AB1234"))
        assertEquals("22 BH •••• AA", PhoneUtils.maskPlate("22 BH 1234 AA"))
        assertEquals("24 BH •••• Z", PhoneUtils.maskPlate("24BH9876Z"))
        assertEquals("", PhoneUtils.formatPlateForDisplay("KA 01 AB 1234", PlateDisplayMode.HIDDEN))
        assertEquals("KA 01 AB 1234", PhoneUtils.formatPlateForDisplay("ka 01 ab 1234", PlateDisplayMode.FULL))
    }

    @Test
    fun buildTelAndWhatsAppUrls() {
        assertEquals("tel:+919876543210", PhoneUtils.buildTelUrl("9876543210"))
        val wa = PhoneUtils.buildWhatsAppUrl("9876543210", "Blocking exit please move")
        assertTrue(wa.startsWith("https://wa.me/919876543210?text="))
        assertTrue(wa.contains("Blocking%20exit"))
        assertFalse(wa.contains("+91"))
    }

    @Test
    fun publicStickerUrlNeverContainsPhoneNumber() {
        val url = PhoneUtils.buildPublicStickerUrl("https://parkping.example.workers.dev/", "creta-ev-demo")
        assertEquals("https://parkping.example.workers.dev/s/creta-ev-demo", url)
        assertFalse(url.contains("98765"))
    }

    @Test
    fun buildVCard30EscapesFieldsProperly() {
        val vcard = PhoneUtils.buildVCard30(
            displayName = "Aarav, Sharma",
            phone = "9876543210",
            plateText = "KA 01 AB 1234",
            note = "Call if blocking; thank you!"
        )
        assertTrue(vcard.startsWith("BEGIN:VCARD"))
        assertTrue(vcard.contains("VERSION:3.0"))
        assertTrue(vcard.contains("FN:Aarav\\, Sharma"))
        assertTrue(vcard.contains("TEL;TYPE=CELL:+919876543210"))
        assertTrue(vcard.contains("NOTE:Vehicle: KA 01 AB 1234 | Call if blocking\\; thank you!"))
        assertTrue(vcard.endsWith("END:VCARD"))
    }
}
