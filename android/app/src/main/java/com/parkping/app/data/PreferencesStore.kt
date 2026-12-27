package com.parkping.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.parkPingDataStore: DataStore<Preferences> by preferencesDataStore(name = "parkping_prefs")

class PreferencesStore(private val context: Context) {
    private object Keys {
        val SELECTED_TONE_ID = stringPreferencesKey("selected_tone_id")
        val CUSTOM_TONE_URI = stringPreferencesKey("custom_tone_uri")
        val URGENT_TONE_ID = stringPreferencesKey("urgent_tone_id")
        val URGENT_CUSTOM_TONE_URI = stringPreferencesKey("urgent_custom_tone_uri")
        val VIBRATION_PATTERN = stringPreferencesKey("vibration_pattern")
        val RING_DURATION_SEC = intPreferencesKey("ring_duration_sec")
        val URGENT_OVERRIDE_ALARM = booleanPreferencesKey("urgent_override_alarm")

        val OWNER_ID = stringPreferencesKey("owner_id")
        val OWNER_TOKEN = stringPreferencesKey("owner_token")
        val OWNER_DISPLAY_NAME = stringPreferencesKey("owner_display_name")
        val RECOVERY_CODE = stringPreferencesKey("recovery_code")
        val SERVER_BASE_URL = stringPreferencesKey("server_base_url")
        val DEMO_MODE = booleanPreferencesKey("demo_mode")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val DEFAULT_SHARE_SETTINGS_JSON = stringPreferencesKey("default_share_settings_json")
    }

    val toneSettingsFlow: Flow<ToneSettings> = context.parkPingDataStore.data.map { prefs ->
        ToneSettings(
            selectedToneId = prefs[Keys.SELECTED_TONE_ID] ?: "car_horn",
            customToneUri = prefs[Keys.CUSTOM_TONE_URI]?.takeIf { it.isNotBlank() },
            urgentToneId = prefs[Keys.URGENT_TONE_ID] ?: "hazard_urgent",
            urgentCustomToneUri = prefs[Keys.URGENT_CUSTOM_TONE_URI]?.takeIf { it.isNotBlank() },
            vibrationPattern = prefs[Keys.VIBRATION_PATTERN]?.let { name ->
                VibrationPattern.entries.firstOrNull { it.name == name }
            } ?: VibrationPattern.DOUBLE_PULSE,
            ringDurationSeconds = prefs[Keys.RING_DURATION_SEC] ?: 30,
            urgentOverrideAlarm = prefs[Keys.URGENT_OVERRIDE_ALARM] ?: true
        )
    }

    val ownerProfileFlow: Flow<OwnerProfile> = context.parkPingDataStore.data.map { prefs ->
        OwnerProfile(
            ownerId = prefs[Keys.OWNER_ID] ?: "",
            ownerToken = prefs[Keys.OWNER_TOKEN] ?: "",
            displayName = prefs[Keys.OWNER_DISPLAY_NAME] ?: "ParkPing Owner",
            recoveryCode = prefs[Keys.RECOVERY_CODE] ?: "",
            serverBaseUrl = prefs[Keys.SERVER_BASE_URL] ?: ParkPingConstants.DEFAULT_SERVER_BASE_URL,
            demoModeEnabled = prefs[Keys.DEMO_MODE] ?: true,
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            defaultShareSettings = prefs[Keys.DEFAULT_SHARE_SETTINGS_JSON]?.let {
                RemoteParkPingRepository.parseShareSettingsJson(it)
            } ?: ShareSettings()
        )
    }

    suspend fun getToneSettings(): ToneSettings = toneSettingsFlow.first()

    suspend fun getOwnerProfile(): OwnerProfile = ownerProfileFlow.first()

    suspend fun updateToneSettings(settings: ToneSettings) {
        context.parkPingDataStore.edit { prefs ->
            prefs[Keys.SELECTED_TONE_ID] = settings.selectedToneId
            if (settings.customToneUri.isNullOrBlank()) {
                prefs.remove(Keys.CUSTOM_TONE_URI)
            } else {
                prefs[Keys.CUSTOM_TONE_URI] = settings.customToneUri
            }
            prefs[Keys.URGENT_TONE_ID] = settings.urgentToneId
            if (settings.urgentCustomToneUri.isNullOrBlank()) {
                prefs.remove(Keys.URGENT_CUSTOM_TONE_URI)
            } else {
                prefs[Keys.URGENT_CUSTOM_TONE_URI] = settings.urgentCustomToneUri
            }
            prefs[Keys.VIBRATION_PATTERN] = settings.vibrationPattern.name
            prefs[Keys.RING_DURATION_SEC] = settings.ringDurationSeconds
            prefs[Keys.URGENT_OVERRIDE_ALARM] = settings.urgentOverrideAlarm
        }
    }

    suspend fun updateOwnerProfile(profile: OwnerProfile) {
        context.parkPingDataStore.edit { prefs ->
            prefs[Keys.OWNER_ID] = profile.ownerId
            prefs[Keys.OWNER_TOKEN] = profile.ownerToken
            prefs[Keys.OWNER_DISPLAY_NAME] = profile.displayName
            prefs[Keys.RECOVERY_CODE] = profile.recoveryCode
            prefs[Keys.SERVER_BASE_URL] = PhoneUtils.validateSafeHttpBaseUrl(profile.serverBaseUrl)
            prefs[Keys.DEMO_MODE] = profile.demoModeEnabled
            prefs[Keys.ONBOARDING_COMPLETED] = profile.onboardingCompleted
            prefs[Keys.DEFAULT_SHARE_SETTINGS_JSON] =
                RemoteParkPingRepository.shareSettingsToJson(profile.defaultShareSettings).toString()
        }
    }

    suspend fun setDefaultShareSettings(settings: ShareSettings) {
        context.parkPingDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_SHARE_SETTINGS_JSON] =
                RemoteParkPingRepository.shareSettingsToJson(settings).toString()
        }
    }

    suspend fun setOnboardingCompleted(
        completed: Boolean,
        demoMode: Boolean? = null,
        shareSettings: ShareSettings? = null
    ) {
        context.parkPingDataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED] = completed
            if (demoMode != null) {
                prefs[Keys.DEMO_MODE] = demoMode
            }
            if (shareSettings != null) {
                prefs[Keys.DEFAULT_SHARE_SETTINGS_JSON] =
                    RemoteParkPingRepository.shareSettingsToJson(shareSettings).toString()
            }
        }
    }

    suspend fun setServerBaseUrl(url: String) {
        context.parkPingDataStore.edit { prefs ->
            prefs[Keys.SERVER_BASE_URL] = PhoneUtils.validateSafeHttpBaseUrl(url)
        }
    }

    suspend fun setDemoMode(enabled: Boolean) {
        context.parkPingDataStore.edit { prefs ->
            prefs[Keys.DEMO_MODE] = enabled
        }
    }
}
