package com.parkping.app.notifications

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.parkping.app.R
import com.parkping.app.data.ToneSettings
import com.parkping.app.data.VibrationPattern

data class CarTone(
    val id: String,
    val rawResName: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val isUrgentDefault: Boolean = false
)

object ToneCatalog {
    const val CUSTOM_TONE_ID = "custom_uri"

    val BUILT_IN_TONES: List<CarTone> = listOf(
        CarTone(
            id = "car_horn",
            rawResName = "tone_car_horn",
            title = "Soft Car Horn",
            subtitle = "Friendly double beep like a polite horn tap",
            badge = "Default"
        ),
        CarTone(
            id = "parking_sensor",
            rawResName = "tone_parking_sensor",
            title = "Parking Sensor",
            subtitle = "Accelerating radar beep-beep chime",
            badge = "Distinct"
        ),
        CarTone(
            id = "car_lock",
            rawResName = "tone_car_lock",
            title = "Key Fob Chirp",
            subtitle = "Crisp double lock chirp, hard to miss",
            badge = "Crisp"
        ),
        CarTone(
            id = "modern_chime",
            rawResName = "tone_modern_chime",
            title = "Modern Cabin Chime",
            subtitle = "Warm two-tone EV/luxury cabin chime",
            badge = "Calm"
        ),
        CarTone(
            id = "hazard_urgent",
            rawResName = "tone_hazard_urgent",
            title = "Hazard Urgent",
            subtitle = "Pulsing emergency alert for towing or damage",
            badge = "Urgent",
            isUrgentDefault = true
        )
    )

    val ALLOWED_RING_DURATIONS_SEC = listOf(15, 30, 45, 60)

    fun findById(id: String): CarTone? = BUILT_IN_TONES.firstOrNull { it.id == id }

    fun defaultTone(): CarTone = BUILT_IN_TONES.first()

    fun defaultUrgentTone(): CarTone = BUILT_IN_TONES.first { it.isUrgentDefault }

    /**
     * Resolves which tone ID should play for an alert, allowing custom URIs or a separate
     * urgent tone for Towing / Emergency.
     */
    fun resolveEffectiveSelection(isUrgent: Boolean, settings: ToneSettings): Pair<String, String?> {
        return if (isUrgent) {
            if (settings.urgentToneId == CUSTOM_TONE_ID && !settings.urgentCustomToneUri.isNullOrBlank()) {
                CUSTOM_TONE_ID to settings.urgentCustomToneUri
            } else {
                val tone = findById(settings.urgentToneId) ?: defaultUrgentTone()
                tone.id to null
            }
        } else {
            if (settings.selectedToneId == CUSTOM_TONE_ID && !settings.customToneUri.isNullOrBlank()) {
                CUSTOM_TONE_ID to settings.customToneUri
            } else {
                val tone = findById(settings.selectedToneId) ?: defaultTone()
                tone.id to null
            }
        }
    }

    /** Returns repeating VibrationEffect waveform timings in ms, or null when OFF. */
    fun getVibrationTimings(pattern: VibrationPattern): LongArray? = when (pattern) {
        VibrationPattern.DOUBLE_PULSE -> longArrayOf(0, 220, 140, 220, 700)
        VibrationPattern.CONTINUOUS -> longArrayOf(0, 900, 250)
        VibrationPattern.GENTLE -> longArrayOf(0, 160, 450, 160, 1100)
        VibrationPattern.OFF -> null
    }

    fun normalizeRingDuration(seconds: Int): Int =
        if (seconds in ALLOWED_RING_DURATIONS_SEC) seconds
        else ALLOWED_RING_DURATIONS_SEC.minByOrNull { kotlin.math.abs(it - seconds) } ?: 30

    fun rawResIdForTone(toneId: String): Int = when (toneId) {
        "car_horn" -> R.raw.tone_car_horn
        "parking_sensor" -> R.raw.tone_parking_sensor
        "car_lock" -> R.raw.tone_car_lock
        "modern_chime" -> R.raw.tone_modern_chime
        "hazard_urgent" -> R.raw.tone_hazard_urgent
        else -> R.raw.tone_car_horn
    }

    fun buildRawUri(context: Context, toneId: String): Uri =
        Uri.parse("android.resource://${context.packageName}/${rawResIdForTone(toneId)}")

    fun createSystemRingtonePickerIntent(
        existingUriString: String?,
        title: String = "Choose ParkPing Car Alert Tone"
    ): Intent {
        val existingUri = existingUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
            ?: Settings.System.DEFAULT_RINGTONE_URI
        return Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, title)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE or RingtoneManager.TYPE_ALARM)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existingUri)
        }
    }

    fun takePersistableReadPermission(context: Context, uri: Uri) {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        }
    }

    fun resolveDisplayName(context: Context, uriString: String?): String {
        if (uriString.isNullOrBlank()) return "System Tone"
        return runCatching {
            val uri = Uri.parse(uriString)
            RingtoneManager.getRingtone(context, uri)?.getTitle(context)?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "Custom Audio"
        }.getOrDefault("Custom Audio")
    }

    private var previewPlayer: MediaPlayer? = null
    var currentlyPreviewingKey: String? = null
        private set

    fun stopPreview() {
        runCatching {
            previewPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        }
        previewPlayer = null
        currentlyPreviewingKey = null
    }

    fun previewTone(
        context: Context,
        toneId: String,
        customUriString: String? = null,
        useAlarmStream: Boolean = false,
        onComplete: () -> Unit = {}
    ) {
        stopPreview()
        val key = if (toneId == CUSTOM_TONE_ID && !customUriString.isNullOrBlank()) customUriString else toneId
        currentlyPreviewingKey = key

        val uri = if (toneId == CUSTOM_TONE_ID && !customUriString.isNullOrBlank()) {
            Uri.parse(customUriString)
        } else {
            buildRawUri(context, toneId)
        }

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(if (useAlarmStream) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        runCatching {
            val player = MediaPlayer().apply {
                setAudioAttributes(audioAttrs)
                setDataSource(context, uri)
                isLooping = false
                setOnCompletionListener {
                    stopPreview()
                    onComplete()
                }
                setOnErrorListener { _, _, _ ->
                    stopPreview()
                    onComplete()
                    true
                }
                prepare()
                start()
            }
            previewPlayer = player
        }.onFailure {
            // Fallback to built-in tone if custom URI cannot be read
            if (toneId == CUSTOM_TONE_ID) {
                previewTone(context, defaultTone().id, null, useAlarmStream, onComplete)
            } else {
                stopPreview()
                onComplete()
            }
        }
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun canUseFullScreenIntent(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
            nm?.canUseFullScreenIntent() ?: true
        } else {
            true
        }
    }
}
