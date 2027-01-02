package com.parkping.app

import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.parkping.app.data.PlateDisplayMode
import com.parkping.app.data.QrEmblem
import com.parkping.app.data.StickerStyleConfig
import com.parkping.app.data.VehicleSticker
import com.parkping.app.qr.StyledQrRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StyledQrRendererTest {

    @Test
    fun matrixUsesLevelHAndStrictQuietZone() {
        val payload = "https://parkping.propnexa.site/s/creta-ev-demo"
        val matrix = StyledQrRenderer.generateMatrix(payload, requestedMarginModules = 1)
        assertEquals(ErrorCorrectionLevel.H, matrix.errorCorrectionLevel)
        assertTrue("Quiet zone must be >= 4 modules", matrix.marginModules >= 4)
        assertTrue("QR data matrix should be >= 21 modules", matrix.dataSize >= 21)
        assertEquals(matrix.dataSize + matrix.marginModules * 2, matrix.totalModulesWithMargin)
    }

    @Test
    fun finderPatternsCorrectlyIdentified() {
        val size = 29
        assertTrue(StyledQrRenderer.isInsideFinderPattern(0, 0, size))
        assertTrue(StyledQrRenderer.isInsideFinderPattern(6, 6, size))
        assertTrue(StyledQrRenderer.isInsideFinderPattern(0, size - 1, size))
        assertTrue(StyledQrRenderer.isInsideFinderPattern(size - 1, 0, size))
        assertFalse(StyledQrRenderer.isInsideFinderPattern(size / 2, size / 2, size))
        assertFalse(StyledQrRenderer.isInsideFinderPattern(size - 1, size - 1, size))
    }

    @Test
    fun centerEmblemNeverExceeds18PercentArea() {
        val sizes = listOf(21, 25, 29, 33, 37, 41)
        for (size in sizes) {
            val box = StyledQrRenderer.computeEmblemBox(size, QrEmblem.CAR)
            assertNotNull(box)
            val ratio = StyledQrRenderer.emblemCoverageRatio(box!!.sideModules.toDouble(), size.toDouble())
            assertTrue("Emblem ratio $ratio exceeds 18% for size $size", ratio <= StyledQrRenderer.MAX_EMBLEM_AREA_RATIO)
        }
        assertNull(StyledQrRenderer.computeEmblemBox(29, QrEmblem.NONE))
    }

    @Test
    fun defaultQrPayloadExcludesRawPhoneNumber() {
        val sticker = VehicleSticker(
            stickerId = "abc-123",
            displayName = "My Car",
            plateText = "KA 01 AB 1234",
            phoneE164 = "+919876543210"
        )
        val defaultPayload = StyledQrRenderer.resolveQrPayload(
            sticker = sticker,
            style = StickerStyleConfig(useOfflineVCard = false),
            baseUrl = "https://parkping.propnexa.site"
        )
        assertEquals("https://parkping.propnexa.site/s/abc-123", defaultPayload)
        assertFalse(defaultPayload.contains("9876543210"))

        val vcardPayload = StyledQrRenderer.resolveQrPayload(
            sticker = sticker,
            style = StickerStyleConfig(useOfflineVCard = true, plateDisplayMode = PlateDisplayMode.MASKED),
            baseUrl = "https://parkping.propnexa.site"
        )
        assertTrue(vcardPayload.startsWith("BEGIN:VCARD"))
        assertTrue(vcardPayload.contains("+919876543210"))

        val demoPayload = StyledQrRenderer.resolveQrPayload(
            sticker = sticker.copy(stickerId = "creta-ev-demo"),
            style = StickerStyleConfig(useOfflineVCard = false),
            baseUrl = "https://parkping.propnexa.site"
        )
        assertEquals("https://parkping.propnexa.site/s/creta-ev-demo?demo=1", demoPayload)
    }
}
