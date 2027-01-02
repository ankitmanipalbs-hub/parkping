package com.parkping.app.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.parkping.app.data.OwnerProfile
import com.parkping.app.data.ToneSettings
import com.parkping.app.data.VibrationPattern
import com.parkping.app.notifications.ToneCatalog
import com.parkping.app.ui.components.InfoBadge
import com.parkping.app.ui.components.ParkCard
import com.parkping.app.ui.components.SectionHeader
import com.parkping.app.ui.theme.ParkPingColors

@Composable
fun ToneSettingsScreen(
    toneSettings: ToneSettings,
    ownerProfile: OwnerProfile,
    onUpdateToneSettings: (ToneSettings) -> Unit,
    onUpdateServerUrl: (String) -> Unit,
    onToggleDemoMode: (Boolean) -> Unit,
    onTestIncomingRing: (urgent: Boolean) -> Unit
) {
    val context = LocalContext.current
    var playingKey by remember { mutableStateOf<String?>(null) }
    var serverUrlDraft by remember(ownerProfile.serverBaseUrl) { mutableStateOf(ownerProfile.serverBaseUrl) }

    DisposableEffect(Unit) {
        onDispose { ToneCatalog.stopPreview() }
    }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (uri != null) {
                onUpdateToneSettings(
                    toneSettings.copy(
                        selectedToneId = ToneCatalog.CUSTOM_TONE_ID,
                        customToneUri = uri.toString()
                    )
                )
            }
        }
    }

    val audioFilePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            ToneCatalog.takePersistableReadPermission(context, uri)
            onUpdateToneSettings(
                toneSettings.copy(
                    selectedToneId = ToneCatalog.CUSTOM_TONE_ID,
                    customToneUri = uri.toString()
                )
            )
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* UI refreshes naturally */ }

    val hasNotifPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    } else true
    val canFullScreen = ToneCatalog.canUseFullScreenIntent(context)
    val ignoresBattery = ToneCatalog.isIgnoringBatteryOptimizations(context)

    fun togglePreview(toneId: String, customUri: String? = null, useAlarm: Boolean = false) {
        val key = if (toneId == ToneCatalog.CUSTOM_TONE_ID && !customUri.isNullOrBlank()) customUri else toneId
        if (playingKey == key) {
            ToneCatalog.stopPreview()
            playingKey = null
        } else {
            playingKey = key
            ToneCatalog.previewTone(
                context = context,
                toneId = toneId,
                customUriString = customUri,
                useAlarmStream = useAlarm,
                onComplete = { playingKey = null }
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ParkPingColors.Canvas)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            Text(
                text = "Alert Tones & Settings",
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = ParkPingColors.Ink
            )
            Text(
                text = "Dynamic MediaPlayer ringing — change tones anytime on Android 8+",
                fontSize = 12.sp,
                color = ParkPingColors.InkSubtle
            )
        }

        // Test Incoming Ring buttons
        ParkCard(backgroundColor = Color(0xFFEEF2FF)) {
            SectionHeader("Test Your Incoming Ring", "Launches the lock-screen alert screen & rings your selected tone")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onTestIncomingRing(false) },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Test Ring", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { onTestIncomingRing(true) },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ParkPingColors.Rose)
                ) {
                    Text("Test Urgent", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Built-in 5 Car Alert Tones
        ParkCard {
            SectionHeader("Car Alert Ringtone", "Tap Play to preview • 100% offline synthesized audio")
            Spacer(Modifier.height(8.dp))
            ToneCatalog.BUILT_IN_TONES.forEach { tone ->
                val isSelected = toneSettings.selectedToneId == tone.id
                val isPlaying = playingKey == tone.id
                Surface(
                    color = if (isSelected) ParkPingColors.PrimarySoft else Color.Transparent,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onUpdateToneSettings(toneSettings.copy(selectedToneId = tone.id)) }
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { onUpdateToneSettings(toneSettings.copy(selectedToneId = tone.id)) }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(tone.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ParkPingColors.Ink)
                                Spacer(Modifier.width(6.dp))
                                InfoBadge(
                                    label = tone.badge,
                                    containerColor = if (tone.isUrgentDefault) ParkPingColors.RoseSoft else ParkPingColors.SurfaceMuted,
                                    contentColor = if (tone.isUrgentDefault) ParkPingColors.Rose else ParkPingColors.InkMuted
                                )
                            }
                            Text(tone.subtitle, fontSize = 11.sp, color = ParkPingColors.InkSubtle)
                        }
                        IconButton(onClick = { togglePreview(tone.id) }) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Stop" else "Preview",
                                tint = ParkPingColors.Primary
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            // Custom pickers
            if (!toneSettings.customToneUri.isNullOrBlank()) {
                val customName = remember(toneSettings.customToneUri) {
                    ToneCatalog.resolveDisplayName(context, toneSettings.customToneUri)
                }
                val isCustomSelected = toneSettings.selectedToneId == ToneCatalog.CUSTOM_TONE_ID
                val isCustomPlaying = playingKey == toneSettings.customToneUri
                Surface(
                    color = if (isCustomSelected) ParkPingColors.PrimarySoft else ParkPingColors.SurfaceMuted,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onUpdateToneSettings(toneSettings.copy(selectedToneId = ToneCatalog.CUSTOM_TONE_ID)) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isCustomSelected,
                            onClick = { onUpdateToneSettings(toneSettings.copy(selectedToneId = ToneCatalog.CUSTOM_TONE_ID)) }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Custom: $customName", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ParkPingColors.Ink)
                            Text("Saved custom audio", fontSize = 11.sp, color = ParkPingColors.InkSubtle)
                        }
                        IconButton(onClick = { togglePreview(ToneCatalog.CUSTOM_TONE_ID, toneSettings.customToneUri) }) {
                            Icon(
                                if (isCustomPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = "Preview custom tone",
                                tint = ParkPingColors.Primary
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = {
                        ringtonePickerLauncher.launch(
                            ToneCatalog.createSystemRingtonePickerIntent(toneSettings.customToneUri)
                        )
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.LibraryMusic, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("System Tone", fontSize = 12.sp)
                }
                FilledTonalButton(
                    onClick = { audioFilePickerLauncher.launch(arrayOf("audio/*")) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Pick Audio", fontSize = 12.sp)
                }
            }
        }

        // Urgent Override, Vibration & Duration
        ParkCard {
            SectionHeader("Urgent Alerts, Vibration & Ring Time")
            Spacer(Modifier.height(8.dp))
            Text("Urgent Tone (Towing / Emergency)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ParkPingColors.InkMuted)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ToneCatalog.BUILT_IN_TONES.forEach { t ->
                    FilterChip(
                        selected = toneSettings.urgentToneId == t.id,
                        onClick = { onUpdateToneSettings(toneSettings.copy(urgentToneId = t.id)) },
                        label = { Text(t.title, fontSize = 11.sp) }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Urgent Alarm Override", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = ParkPingColors.Ink)
                    Text("Plays Towing/Emergency on Alarm volume (USAGE_ALARM)", fontSize = 11.sp, color = ParkPingColors.InkSubtle)
                }
                Switch(
                    checked = toneSettings.urgentOverrideAlarm,
                    onCheckedChange = { onUpdateToneSettings(toneSettings.copy(urgentOverrideAlarm = it)) }
                )
            }
            Spacer(Modifier.height(8.dp))
            Text("Vibration Pattern", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ParkPingColors.InkMuted)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                VibrationPattern.entries.forEach { vp ->
                    FilterChip(
                        selected = toneSettings.vibrationPattern == vp,
                        onClick = { onUpdateToneSettings(toneSettings.copy(vibrationPattern = vp)) },
                        label = { Text(vp.label, fontSize = 11.sp) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Auto-Stop Duration", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ParkPingColors.InkMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToneCatalog.ALLOWED_RING_DURATIONS_SEC.forEach { sec ->
                    FilterChip(
                        selected = toneSettings.ringDurationSeconds == sec,
                        onClick = { onUpdateToneSettings(toneSettings.copy(ringDurationSeconds = sec)) },
                        label = { Text("${sec}s", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    )
                }
            }
        }

        // Permission Checklist
        ParkCard {
            SectionHeader("Reliability Checklist", "Helps ParkPing ring reliably even when your phone sleeps")
            Spacer(Modifier.height(8.dp))
            PermissionRow(
                title = "Notifications (Android 13+)",
                granted = hasNotifPermission,
                onAction = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            )
            PermissionRow(
                title = "Full-Screen Incoming Alerts",
                granted = canFullScreen,
                onAction = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                            )
                        }
                    }
                }
            )
            PermissionRow(
                title = "Ignore Battery Optimization",
                granted = ignoresBattery,
                onAction = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    }
                }
            )
        }

        // Server & Recovery Code
        ParkCard {
            SectionHeader("Server & Recovery Code")
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Interactive Demo Mode", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = ParkPingColors.Ink)
                    Text("Keep on to test locally without connecting to parkping.propnexa.site", fontSize = 11.sp, color = ParkPingColors.InkSubtle)
                }
                Switch(checked = ownerProfile.demoModeEnabled, onCheckedChange = onToggleDemoMode)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = serverUrlDraft,
                onValueChange = { serverUrlDraft = it },
                label = { Text("ParkPing Server URL") },
                placeholder = { Text("https://parkping.propnexa.site") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(
                onClick = { onUpdateServerUrl(serverUrlDraft) },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Save Server URL", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            if (ownerProfile.recoveryCode.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Surface(color = ParkPingColors.SurfaceMuted, shape = RoundedCornerShape(10.dp)) {
                    Text(
                        "Recovery Code: ${ownerProfile.recoveryCode}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = ParkPingColors.Ink,
                        modifier = Modifier.fillMaxWidth().padding(10.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "ParkPing v1.0 • Built by Ankit Chauhan",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = ParkPingColors.InkSubtle,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun PermissionRow(title: String, granted: Boolean, onAction: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                contentDescription = null,
                tint = if (granted) ParkPingColors.Emerald else ParkPingColors.Amber,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(title, fontSize = 13.sp, color = ParkPingColors.Ink)
        }
        if (!granted) {
            Text(
                text = "Allow",
                color = ParkPingColors.Primary,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                modifier = Modifier.clickable(onClick = onAction).padding(horizontal = 8.dp, vertical = 4.dp)
            )
        } else {
            Text("Ready", color = Color(0xFF047857), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
