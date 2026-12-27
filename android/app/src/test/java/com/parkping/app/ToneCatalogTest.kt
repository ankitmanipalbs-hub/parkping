package com.parkping.app

import com.parkping.app.data.ToneSettings
import com.parkping.app.data.VibrationPattern
import com.parkping.app.notifications.ToneCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToneCatalogTest {

    @Test
    fun hasFiveDistinctBuiltInCarTones() {
        assertEquals(5, ToneCatalog.BUILT_IN_TONES.size)
        val ids = ToneCatalog.BUILT_IN_TONES.map { it.id }.toSet()
        val rawNames = ToneCatalog.BUILT_IN_TONES.map { it.rawResName }.toSet()
        assertEquals(5, ids.size)
        assertEquals(5, rawNames.size)
        assertTrue(rawNames.contains("tone_car_horn"))
        assertTrue(rawNames.contains("tone_parking_sensor"))
        assertTrue(rawNames.contains("tone_car_lock"))
        assertTrue(rawNames.contains("tone_modern_chime"))
        assertTrue(rawNames.contains("tone_hazard_urgent"))
    }

    @Test
    fun resolvesBuiltInCustomAndUrgentTonesProperly() {
        val defaultSettings = ToneSettings(selectedToneId = "car_lock", urgentToneId = "hazard_urgent")
        assertEquals("car_lock" to null, ToneCatalog.resolveEffectiveSelection(false, defaultSettings))
        assertEquals("hazard_urgent" to null, ToneCatalog.resolveEffectiveSelection(true, defaultSettings))

        val customSettings = ToneSettings(
            selectedToneId = ToneCatalog.CUSTOM_TONE_ID,
            customToneUri = "content://media/external/audio/123"
        )
        assertEquals(
            ToneCatalog.CUSTOM_TONE_ID to "content://media/external/audio/123",
            ToneCatalog.resolveEffectiveSelection(false, customSettings)
        )

        // Fallback when custom URI missing
        val brokenCustom = ToneSettings(selectedToneId = ToneCatalog.CUSTOM_TONE_ID, customToneUri = null)
        assertEquals("car_horn" to null, ToneCatalog.resolveEffectiveSelection(false, brokenCustom))
    }

    @Test
    fun vibrationPatternsAndDurationsAreValid() {
        assertNotNull(ToneCatalog.getVibrationTimings(VibrationPattern.DOUBLE_PULSE))
        assertNotNull(ToneCatalog.getVibrationTimings(VibrationPattern.CONTINUOUS))
        assertNotNull(ToneCatalog.getVibrationTimings(VibrationPattern.GENTLE))
        assertNull(ToneCatalog.getVibrationTimings(VibrationPattern.OFF))

        assertEquals(15, ToneCatalog.normalizeRingDuration(15))
        assertEquals(30, ToneCatalog.normalizeRingDuration(28))
        assertEquals(60, ToneCatalog.normalizeRingDuration(120))
    }
}
