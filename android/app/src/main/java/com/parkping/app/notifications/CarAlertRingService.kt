package com.parkping.app.notifications

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.parkping.app.ParkPingApp
import com.parkping.app.R
import com.parkping.app.data.AlertType
import com.parkping.app.data.IncomingAlertPayload
import com.parkping.app.data.ToneSettings
import com.parkping.app.data.Urgency
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service that rings the user's chosen ParkPing car tone via MediaPlayer + VibrationEffect,
 * completely bypassing Android 8+ immutable notification channel sound restrictions.
 */
class CarAlertRingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var activeSessionId: String? = null

    private val autoStopRunnable = Runnable {
        stopRingingAndFinish()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP, ACTION_MUTE -> {
                stopRingingAndFinish()
                return START_NOT_STICKY
            }
        }

        val payload = readPayload(intent) ?: run {
            stopSelf()
            return START_NOT_STICKY
        }

        activeSessionId = payload.sessionId
        NotificationChannels.ensureCreated(this)

        // Start foreground immediately with silent full-screen notification
        val notification = buildIncomingNotification(payload)
        startForeground(NOTIFICATION_ID, notification)

        // Record in repository and play user's chosen car tone
        val app = application as ParkPingApp
        scope.launch {
            app.activeRepository.recordIncomingAlert(payload)
            val settings = app.preferencesStore.getToneSettings()
            startAudioAndVibration(payload, settings)
            scheduleAutoStop(ToneCatalog.normalizeRingDuration(settings.ringDurationSeconds))
        }

        // Launch full-screen incoming alert UI cleanly if screen is unlocked or allowed
        runCatching {
            val fullScreenIntent = IncomingAlertActivity.createIntent(this, payload).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            startActivity(fullScreenIntent)
        }

        return START_NOT_STICKY
    }

    private fun startAudioAndVibration(payload: IncomingAlertPayload, settings: ToneSettings) {
        stopAudioAndVibration()
        val isUrgent = payload.urgency == Urgency.URGENT
        val (toneId, customUri) = ToneCatalog.resolveEffectiveSelection(isUrgent, settings)
        val useAlarm = isUrgent && settings.urgentOverrideAlarm

        val uri = if (toneId == ToneCatalog.CUSTOM_TONE_ID && !customUri.isNullOrBlank()) {
            Uri.parse(customUri)
        } else {
            ToneCatalog.buildRawUri(this, toneId)
        }

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(if (useAlarm) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        requestAudioFocus(audioAttrs)

        runCatching {
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(audioAttrs)
                setDataSource(this@CarAlertRingService, uri)
                isLooping = true
                setOnErrorListener { _, _, _ ->
                    // Fallback to built-in car horn on decode failure
                    playFallbackTone(audioAttrs)
                    true
                }
                prepare()
                start()
            }
        }.onFailure {
            playFallbackTone(audioAttrs)
        }

        val timings = ToneCatalog.getVibrationTimings(settings.vibrationPattern)
        if (timings != null) {
            vibrator = resolveVibrator()?.also { vib ->
                if (vib.hasVibrator()) {
                    val effect = VibrationEffect.createWaveform(timings, 0)
                    vib.vibrate(effect, audioAttrs)
                }
            }
        }
    }

    private fun playFallbackTone(audioAttrs: AudioAttributes) {
        runCatching {
            mediaPlayer?.release()
            val fallbackUri = ToneCatalog.buildRawUri(this, ToneCatalog.defaultTone().id)
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(audioAttrs)
                setDataSource(this@CarAlertRingService, fallbackUri)
                isLooping = true
                prepare()
                start()
            }
        }
    }

    private fun requestAudioFocus(attrs: AudioAttributes) {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attrs)
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener { /* Keep ringing unless user explicitly dismisses */ }
            .build()
        audioFocusRequest = req
        am.requestAudioFocus(req)
    }

    private fun abandonAudioFocus() {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
        audioFocusRequest = null
    }

    private fun resolveVibrator(): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

    private fun scheduleAutoStop(durationSeconds: Int) {
        handler.removeCallbacks(autoStopRunnable)
        handler.postDelayed(autoStopRunnable, durationSeconds * 1000L)
    }

    private fun stopAudioAndVibration() {
        handler.removeCallbacks(autoStopRunnable)
        runCatching {
            mediaPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        }
        mediaPlayer = null
        runCatching { vibrator?.cancel() }
        vibrator = null
        abandonAudioFocus()
    }

    private fun stopRingingAndFinish() {
        stopAudioAndVibration()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(NOTIFICATION_ID)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildIncomingNotification(payload: IncomingAlertPayload): Notification {
        val fullScreenIntent = IncomingAlertActivity.createIntent(this, payload)
        val fullScreenPi = PendingIntent.getActivity(
            this,
            1001,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissPi = NotificationActionReceiver.createPendingIntent(
            this,
            NotificationActionReceiver.ACTION_DISMISS,
            payload,
            1002
        )
        val coming2mPi = NotificationActionReceiver.createPendingIntent(
            this,
            NotificationActionReceiver.ACTION_COMING_2M,
            payload,
            1003
        )

        val title = if (payload.urgency == Urgency.URGENT) {
            "URGENT: ${payload.reason} • ${payload.vehicleName}"
        } else {
            "${payload.reason} • ${payload.vehicleName}"
        }
        val body = buildString {
            if (payload.plateText.isNotBlank()) append("[${payload.plateText}] ")
            append(payload.messagePreview.ifBlank { "Someone scanned your ParkPing sticker." })
            if (!payload.callbackPhone.isNullOrBlank()) {
                append("\nCallback: ${payload.callbackPhone}")
            }
        }

        val builder = NotificationCompat.Builder(this, NotificationChannels.CHANNEL_URGENT)
            .setSmallIcon(R.drawable.ic_car_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setSilent(true)
            .setContentIntent(fullScreenPi)
            .setFullScreenIntent(fullScreenPi, true)
            .addAction(0, "Dismiss", dismissPi)
            .addAction(0, "Coming in 2m", coming2mPi)

        if (payload.alertType == AlertType.CALL_ACCESS_REQUEST) {
            val approvePi = NotificationActionReceiver.createPendingIntent(
                this,
                NotificationActionReceiver.ACTION_APPROVE_CALL_15M,
                payload,
                1004
            )
            val denyPi = NotificationActionReceiver.createPendingIntent(
                this,
                NotificationActionReceiver.ACTION_DENY_CALL,
                payload,
                1005
            )
            builder.addAction(0, "Approve Call (15m)", approvePi)
            builder.addAction(0, "Decline", denyPi)
        }

        return builder.build()
    }

    override fun onDestroy() {
        stopAudioAndVibration()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val NOTIFICATION_ID = 7001
        const val ACTION_START = "com.parkping.app.action.START_RING"
        const val ACTION_STOP = "com.parkping.app.action.STOP_RING"
        const val ACTION_MUTE = "com.parkping.app.action.MUTE_RING"

        const val EXTRA_ALERT_TYPE = "alertType"
        const val EXTRA_URGENCY = "urgency"
        const val EXTRA_STICKER_ID = "stickerId"
        const val EXTRA_SESSION_ID = "sessionId"
        const val EXTRA_VEHICLE_NAME = "vehicleName"
        const val EXTRA_PLATE_TEXT = "plateText"
        const val EXTRA_REASON = "reason"
        const val EXTRA_MESSAGE_PREVIEW = "messagePreview"
        const val EXTRA_CALLBACK_PHONE = "callbackPhone"
        const val EXTRA_SCANNER_NAME = "scannerName"
        const val EXTRA_IS_TEST = "isTestAlert"

        fun startAlert(context: Context, payload: IncomingAlertPayload) {
            val intent = Intent(context, CarAlertRingService::class.java).apply {
                action = ACTION_START
                putPayloadExtras(this, payload)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopAlert(context: Context) {
            val intent = Intent(context, CarAlertRingService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }

        fun putPayloadExtras(intent: Intent, payload: IncomingAlertPayload) {
            intent.putExtra(EXTRA_ALERT_TYPE, payload.alertType.name)
            intent.putExtra(EXTRA_URGENCY, payload.urgency.name)
            intent.putExtra(EXTRA_STICKER_ID, payload.stickerId)
            intent.putExtra(EXTRA_SESSION_ID, payload.sessionId)
            intent.putExtra(EXTRA_VEHICLE_NAME, payload.vehicleName)
            intent.putExtra(EXTRA_PLATE_TEXT, payload.plateText)
            intent.putExtra(EXTRA_REASON, payload.reason)
            intent.putExtra(EXTRA_MESSAGE_PREVIEW, payload.messagePreview)
            intent.putExtra(EXTRA_CALLBACK_PHONE, payload.callbackPhone)
            intent.putExtra(EXTRA_SCANNER_NAME, payload.scannerName)
            intent.putExtra(EXTRA_IS_TEST, payload.isTestAlert)
        }

        fun readPayload(intent: Intent?): IncomingAlertPayload? {
            if (intent == null) return null
            val sessionId = intent.getStringExtra(EXTRA_SESSION_ID) ?: return null
            val alertType = intent.getStringExtra(EXTRA_ALERT_TYPE)?.let { n ->
                AlertType.entries.firstOrNull { it.name == n }
            } ?: AlertType.CALLBACK_REQUEST
            val urgency = intent.getStringExtra(EXTRA_URGENCY)?.let { n ->
                Urgency.entries.firstOrNull { it.name == n }
            } ?: Urgency.NORMAL
            return IncomingAlertPayload(
                alertType = alertType,
                urgency = urgency,
                stickerId = intent.getStringExtra(EXTRA_STICKER_ID).orEmpty(),
                sessionId = sessionId,
                vehicleName = intent.getStringExtra(EXTRA_VEHICLE_NAME).orEmpty().ifBlank { "My Vehicle" },
                plateText = intent.getStringExtra(EXTRA_PLATE_TEXT).orEmpty(),
                reason = intent.getStringExtra(EXTRA_REASON).orEmpty().ifBlank { "Parking Alert" },
                messagePreview = intent.getStringExtra(EXTRA_MESSAGE_PREVIEW).orEmpty(),
                callbackPhone = intent.getStringExtra(EXTRA_CALLBACK_PHONE)?.takeIf { it.isNotBlank() },
                scannerName = intent.getStringExtra(EXTRA_SCANNER_NAME)?.takeIf { it.isNotBlank() },
                isTestAlert = intent.getBooleanExtra(EXTRA_IS_TEST, false)
            )
        }
    }
}
