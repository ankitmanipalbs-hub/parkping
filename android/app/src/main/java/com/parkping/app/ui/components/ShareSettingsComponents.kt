package com.parkping.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Emergency
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneCallback
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parkping.app.data.ChannelVisibility
import com.parkping.app.data.EmergencyVisibility
import com.parkping.app.data.PlateDisplayMode
import com.parkping.app.data.ScannerPreviewSnapshot
import com.parkping.app.data.ShareSettings
import com.parkping.app.data.VehicleSticker
import com.parkping.app.ui.theme.ParkPingColors

/**
 * Reusable granular "What Info Is Shared on QR Scan" controls with 1-tap presets:
 * Max Privacy, Balanced Ask-First, and Open Direct.
 */
@Composable
fun ShareSettingsEditor(
    settings: ShareSettings,
    onChange: (ShareSettings) -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Preset pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PresetChip(
                label = "Max Privacy",
                selected = settings == ShareSettings.maxPrivacy(),
                onClick = { onChange(ShareSettings.maxPrivacy()) }
            )
            PresetChip(
                label = "Balanced Ask-First",
                selected = settings == ShareSettings.balancedAskFirst(),
                onClick = { onChange(ShareSettings.balancedAskFirst()) }
            )
            PresetChip(
                label = "Open Direct",
                selected = settings == ShareSettings.openDirect(),
                onClick = { onChange(ShareSettings.openDirect()) }
            )
        }

        ToggleRow(
            title = "Show Owner Name",
            subtitle = "Display your name on the scan page",
            checked = settings.showOwnerName,
            onCheckedChange = { onChange(settings.copy(showOwnerName = it)) }
        )
        ToggleRow(
            title = "Show Vehicle Name",
            subtitle = "e.g., Hyundai Creta EV",
            checked = settings.showVehicleName,
            onCheckedChange = { onChange(settings.copy(showVehicleName = it)) }
        )

        // License plate visibility
        SegmentedRow(
            title = "License Plate",
            options = PlateDisplayMode.entries,
            selected = settings.showPlate,
            label = { it.label.replace(" Plate", "") },
            onSelect = { onChange(settings.copy(showPlate = it)) }
        )

        if (!compact) {
            ToggleRow(
                title = "Show Parking Note",
                subtitle = "Helpful context like \"Back in 5 mins\"",
                checked = settings.showNote,
                onCheckedChange = { onChange(settings.copy(showNote = it)) }
            )
            ToggleRow(
                title = "Show Community / Society Footer",
                subtitle = "e.g., Palm Meadows RWA",
                checked = settings.showCommunityLabel,
                onCheckedChange = { onChange(settings.copy(showCommunityLabel = it)) }
            )
        }

        HorizontalDivider(color = ParkPingColors.Border)

        // Independent contact channel visibility
        SegmentedRow(
            title = "Phone Call Button",
            options = ChannelVisibility.entries,
            selected = settings.showPhoneCall,
            label = { it.label },
            onSelect = { onChange(settings.copy(showPhoneCall = it)) }
        )
        SegmentedRow(
            title = "WhatsApp Button",
            options = ChannelVisibility.entries,
            selected = settings.showWhatsApp,
            label = { it.label },
            onSelect = { onChange(settings.copy(showWhatsApp = it)) }
        )

        ToggleRow(
            title = "Allow Callback Requests",
            subtitle = "Scanner drops +91 number to ring your phone",
            checked = settings.allowCallbackRequest,
            onCheckedChange = { onChange(settings.copy(allowCallbackRequest = it)) }
        )
        ToggleRow(
            title = "Allow Anonymous Live Chat",
            subtitle = "2-way chat without sharing phone numbers",
            checked = settings.allowLiveChat,
            onCheckedChange = { onChange(settings.copy(allowLiveChat = it)) }
        )

        SegmentedRow(
            title = "Emergency Contact",
            options = EmergencyVisibility.entries,
            selected = settings.showEmergencyContact,
            label = { it.label },
            onSelect = { onChange(settings.copy(showEmergencyContact = it)) }
        )

        if (!settings.hasAnyContactMethod()) {
            Surface(
                color = ParkPingColors.RoseSoft,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Tip: Every contact method is currently off. Enable at least Callback, Chat, or Call so people can reach you!",
                    color = ParkPingColors.Rose,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}

@Composable
private fun PresetChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
        leadingIcon = {
            Icon(
                imageVector = if (label.contains("Max")) Icons.Rounded.Lock else Icons.Rounded.Shield,
                contentDescription = null,
                modifier = Modifier.size(15.dp)
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = ParkPingColors.PrimarySoft,
            selectedLabelColor = ParkPingColors.PrimaryDark,
            selectedLeadingIconColor = ParkPingColors.PrimaryDark
        )
    )
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = ParkPingColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = ParkPingColors.InkSubtle, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = ParkPingColors.Primary
            )
        )
    }
}

@Composable
private fun <T> SegmentedRow(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = ParkPingColors.Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { option ->
                val isSelected = option == selected
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelect(option) },
                    label = { Text(label(option), fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ParkPingColors.Primary,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }
    }
}

/**
 * Live "What Scanners See" mini preview card reflecting every ShareSettings toggle in real time!
 */
@Composable
fun WhatScannersSeeCard(
    vehicle: VehicleSticker,
    defaultOwnerName: String = "",
    modifier: Modifier = Modifier
) {
    val preview = ScannerPreviewSnapshot.fromVehicle(vehicle, defaultOwnerName)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFFF6F8FB),
        border = BorderStroke(1.dp, Color(0xFFD5DFEF))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Visibility,
                    contentDescription = null,
                    tint = ParkPingColors.Primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "LIVE PREVIEW • WHAT SCANNERS SEE",
                    color = ParkPingColors.PrimaryDark,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp
                )
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.White,
                border = BorderStroke(1.dp, ParkPingColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preview.vehicleDisplayName ?: "Parked Vehicle",
                                color = ParkPingColors.Ink,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            preview.ownerDisplayName?.let { owner ->
                                Text(
                                    text = "Owner: $owner",
                                    color = ParkPingColors.InkMuted,
                                    fontSize = 12.sp
                                )
                            }
                        }
                        StatusPill(vehicle.status)
                    }

                    preview.plateText?.let { plate ->
                        PlatePill(plate)
                    }

                    preview.note?.let { note ->
                        Text(
                            text = note,
                            color = ParkPingColors.InkMuted,
                            fontSize = 12.sp
                        )
                    }

                    // Tabs preview
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (preview.showCallbackTab) {
                            MiniActionChip(Icons.Rounded.PhoneCallback, "Callback", ParkPingColors.PrimarySoft, ParkPingColors.PrimaryDark)
                        }
                        if (preview.showChatTab) {
                            MiniActionChip(Icons.Rounded.Chat, "Live Chat", ParkPingColors.EmeraldSoft, Color(0xFF047857))
                        }
                    }

                    // Direct / Ask First Call & WhatsApp chips
                    if (preview.phoneCallMode != ChannelVisibility.HIDDEN || preview.whatsAppMode != ChannelVisibility.HIDDEN) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (preview.phoneCallMode != ChannelVisibility.HIDDEN) {
                                val text = if (preview.phoneCallMode == ChannelVisibility.DIRECT) "Direct Call" else "Ask to Call"
                                MiniActionChip(Icons.Rounded.Call, text, Color(0xFFEEF2FF), ParkPingColors.Indigo)
                            }
                            if (preview.whatsAppMode != ChannelVisibility.HIDDEN) {
                                val text = if (preview.whatsAppMode == ChannelVisibility.DIRECT) "Direct WhatsApp" else "Ask WhatsApp"
                                MiniActionChip(Icons.Rounded.Chat, text, ParkPingColors.EmeraldSoft, ParkPingColors.WhatsApp)
                            }
                        }
                    } else {
                        Text(
                            text = "Phone & WhatsApp numbers stay 100% hidden.",
                            color = ParkPingColors.InkSubtle,
                            fontSize = 11.sp
                        )
                    }

                    if (preview.showEmergencyPill && !preview.emergencyPhoneDisplay.isNullOrBlank()) {
                        Surface(
                            color = ParkPingColors.RoseSoft,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Emergency,
                                    contentDescription = null,
                                    tint = ParkPingColors.Rose,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Emergency: ${preview.emergencyPhoneDisplay}",
                                    color = ParkPingColors.Rose,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    preview.communityLabel?.let { community ->
                        Spacer(Modifier.height(2.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ParkPingColors.SurfaceMuted, RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(community, color = ParkPingColors.InkSubtle, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    bg: Color,
    fg: Color
) {
    Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
