package com.parkping.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parkping.app.data.PhoneUtils
import com.parkping.app.data.ShareSettings
import com.parkping.app.data.StickerStatus
import com.parkping.app.data.VehicleSticker
import com.parkping.app.data.VehicleType
import com.parkping.app.ui.components.ParkCard
import com.parkping.app.ui.components.SectionHeader
import com.parkping.app.ui.components.ShareSettingsEditor
import com.parkping.app.ui.components.WhatScannersSeeCard
import com.parkping.app.ui.components.vehicleIcon
import com.parkping.app.ui.theme.ParkPingColors

@Composable
fun EditVehicleScreen(
    existing: VehicleSticker?,
    defaultShareSettings: ShareSettings,
    defaultOwnerName: String,
    onBack: () -> Unit,
    onSave: (VehicleSticker) -> Unit,
    onDelete: ((String) -> Unit)? = null
) {
    var displayName by remember { mutableStateOf(existing?.displayName ?: "") }
    var plateText by remember { mutableStateOf(existing?.plateText ?: "") }
    var vehicleType by remember { mutableStateOf(existing?.vehicleType ?: VehicleType.SUV) }
    var ownerName by remember { mutableStateOf(existing?.ownerDisplayName ?: defaultOwnerName) }
    var phone by remember { mutableStateOf(existing?.phoneE164 ?: "") }
    var whatsapp by remember { mutableStateOf(existing?.whatsappE164 ?: "") }
    var emergencyPhone by remember { mutableStateOf(existing?.emergencyPhoneE164 ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var community by remember { mutableStateOf(existing?.communityLabel ?: "") }
    var status by remember { mutableStateOf(existing?.status ?: StickerStatus.ACTIVE) }
    var shareSettings by remember { mutableStateOf(existing?.shareSettings ?: defaultShareSettings) }

    val liveDraft = VehicleSticker(
        stickerId = existing?.stickerId.orEmpty(),
        displayName = displayName.ifBlank { "My Vehicle" },
        plateText = plateText,
        showPlate = shareSettings.showPlate != com.parkping.app.data.PlateDisplayMode.HIDDEN,
        vehicleType = vehicleType,
        note = note,
        communityLabel = community,
        contactMode = shareSettings.toLegacyContactMode(),
        status = status,
        phoneE164 = PhoneUtils.normalizePhoneToE164(phone) ?: phone.takeIf { it.isNotBlank() },
        whatsappE164 = PhoneUtils.normalizePhoneToE164(whatsapp.ifBlank { phone })
            ?: whatsapp.ifBlank { phone }.takeIf { it.isNotBlank() },
        ownerDisplayName = ownerName.takeIf { it.isNotBlank() },
        emergencyPhoneE164 = PhoneUtils.normalizePhoneToE164(emergencyPhone)
            ?: emergencyPhone.takeIf { it.isNotBlank() },
        shareSettings = shareSettings,
        style = existing?.style ?: com.parkping.app.data.StickerStyleConfig()
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ParkPingColors.Canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = if (existing == null) "Add Vehicle" else "Edit Vehicle & Privacy",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = ParkPingColors.Ink
                )
            }
            if (existing != null && onDelete != null) {
                IconButton(onClick = { onDelete(existing.stickerId) }) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = ParkPingColors.Rose)
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Vehicle basics
            ParkCard {
                SectionHeader("Vehicle Details")
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Vehicle Name") },
                    placeholder = { Text("e.g., Hyundai Creta EV") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = plateText,
                    onValueChange = { plateText = it.uppercase() },
                    label = { Text("License Plate (supports BH-series)") },
                    placeholder = { Text("KA 01 AB 1234 or 22 BH 4821 AB") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Text("Vehicle Type", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ParkPingColors.InkMuted)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VehicleType.entries.forEach { t ->
                        FilterChip(
                            selected = vehicleType == t,
                            onClick = { vehicleType = t },
                            label = { Text(t.label, fontSize = 12.sp) },
                            leadingIcon = { Icon(vehicleIcon(t), contentDescription = null) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Sticker Status", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ParkPingColors.InkMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StickerStatus.entries.forEach { s ->
                        FilterChip(
                            selected = status == s,
                            onClick = { status = s },
                            label = { Text(s.label, fontSize = 12.sp) }
                        )
                    }
                }
            }

            // Contact details (stored securely, never in public QR!)
            ParkCard {
                SectionHeader(
                    "Owner & Contact Details",
                    "Stored privately. Shown to scanners ONLY if enabled below."
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = ownerName,
                    onValueChange = { ownerName = it },
                    label = { Text("Owner Display Name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Mobile Number (+91 default)") },
                    placeholder = { Text("9876543210") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = whatsapp,
                    onValueChange = { whatsapp = it },
                    label = { Text("WhatsApp Number (defaults to mobile)") },
                    placeholder = { Text("9876543210") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = emergencyPhone,
                    onValueChange = { emergencyPhone = it },
                    label = { Text("Emergency Contact Number (optional)") },
                    placeholder = { Text("Family / Security desk number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Parking Note (optional)") },
                    placeholder = { Text("e.g., Parked near Gate 2, back in 2 mins") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = community,
                    onValueChange = { community = it },
                    label = { Text("Community / Society Footer (optional)") },
                    placeholder = { Text("e.g., Palm Meadows RWA") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Granular per-vehicle ShareSettings controls
            ParkCard {
                SectionHeader(
                    "What Info Is Shared on QR Scan",
                    "Every toggle works independently. Default is privacy-first."
                )
                Spacer(Modifier.height(10.dp))
                ShareSettingsEditor(
                    settings = shareSettings,
                    onChange = { shareSettings = it }
                )
            }

            // Live "What Scanners See" mini preview card
            WhatScannersSeeCard(
                vehicle = liveDraft,
                defaultOwnerName = defaultOwnerName
            )

            Button(
                onClick = { onSave(liveDraft) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text("Save Vehicle & Privacy Settings", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
