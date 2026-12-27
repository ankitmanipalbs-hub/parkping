package com.parkping.app

import com.parkping.app.data.StickerPrintLayout
import com.parkping.app.qr.StickerPdfExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StickerPdfExporterTest {

    @Test
    fun a4FourUpSheetHas4NonOverlappingSlotsWithCutLinesAndCropMarks() {
        val spec = StickerPdfExporter.computePageLayout(StickerPrintLayout.A4_FOUR_UP, dpi = 300)
        assertEquals(4, spec.slotRects.size)
        assertTrue(spec.drawCutLines)
        assertTrue(spec.drawCropMarks)
        assertTrue(spec.pageWidthPx > 2400)
        assertTrue(spec.pageHeightPx > 3400)

        // All slots fit inside page bounds and don't overlap
        for (i in spec.slotRects.indices) {
            val a = spec.slotRects[i]
            assertTrue(a.left >= 0f && a.top >= 0f)
            assertTrue(a.right <= spec.pageWidthPt && a.bottom <= spec.pageHeightPt)
            for (j in i + 1 until spec.slotRects.size) {
                val b = spec.slotRects[j]
                val overlaps = a.left < b.right && a.right > b.left && a.top < b.bottom && a.bottom > b.top
                assertFalse("Slots $i and $j overlap", overlaps)
            }
        }
    }

    @Test
    fun a4TwoUpHas2LargeStackedSlots() {
        val spec = StickerPdfExporter.computePageLayout(StickerPrintLayout.A4_TWO_UP, dpi = 300)
        assertEquals(2, spec.slotRects.size)
        assertTrue(spec.drawCutLines)
        assertTrue(spec.drawCropMarks)
        assertTrue(spec.slotRects[0].bottom < spec.slotRects[1].top)
    }

    @Test
    fun photo4x6AndDashCardSpecsHaveExactDimensions() {
        val photo = StickerPdfExporter.computePageLayout(StickerPrintLayout.PHOTO_4X6, dpi = 300)
        assertEquals(1, photo.slotRects.size)
        assertEquals(288, photo.pageWidthPt)
        assertEquals(432, photo.pageHeightPt)
        assertEquals(1200, photo.pageWidthPx)
        assertEquals(1800, photo.pageHeightPx)
        assertTrue(photo.drawCropMarks)

        val dash = StickerPdfExporter.computePageLayout(StickerPrintLayout.DASH_CARD_35X25, dpi = 300)
        assertEquals(1, dash.slotRects.size)
        assertEquals(252, dash.pageWidthPt)
        assertEquals(180, dash.pageHeightPt)
        assertEquals(1050, dash.pageWidthPx)
        assertEquals(750, dash.pageHeightPx)
        assertTrue(dash.slotRects[0].width > dash.slotRects[0].height)
    }
}
