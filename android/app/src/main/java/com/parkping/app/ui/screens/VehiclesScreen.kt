package com.parkping.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.parkping.app.data.PhoneUtils
import com.parkping.app.data.StickerStatus
import com.parkping.app.data.VehicleSticker
import com.parkping.app.ui.components.InfoBadge
import com.parkping.app.ui.components.ParkCard
import com.parkping.app.ui.components.PlatePill
import com.parkping.app.ui.components.StatusPill
import com.parkping.app.ui.components.vehicleIcon
import com.parkping.app.ui.theme.ParkPingColors

@Composable
fun VehiclesScreen(
    vehicles: List<VehicleSticker>,
    unreadAlertsCount: Int,
    isDemoMode: Boolean,
    onAddVehicle: () -> Unit,
    onEditVehicle: (String) -> Unit,
    onOpenStudio: (String) -> Unit,
    onToggleStatus: (String, StickerStatus) -> Unit,
    onSimulateRing: (urgent: Boolean) -> Unit,
    onOpenAlerts: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ParkPingColors.Canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "My Vehicles",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = ParkPingColors.Ink
                    )
                    Text(
                        text = if (isDemoMode) "Interactive Demo Mode • Ready to test" else "Connected to ParkPing Worker",
                        fontSize = 12.sp,
                        color = ParkPingColors.InkSubtle
                    )
                }
                Button(
                    onClick = onAddVehicle,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add", fontWeight = FontWeight.Bold)
                }
            }
        }

        if (unreadAlertsCount > 0) {
            item {
                Surface(
                    color = ParkPingColors.AmberSoft,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenAlerts)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = Color(0xFFB45309)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    "$unreadAlertsCount unread vehicle alert${if (unreadAlertsCount > 1) "s" else ""}",
                                    color = Color(0xFF78350F),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    "Tap to view callbacks, chats & call requests",
                                    color = Color(0xFF92400E),
                                    fontSize = 12.sp
                                )
                            }
                        }
                        Text("Open →", color = Color(0xFFB45309), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }

        // Quick Ring Test Card
        item {
            ParkCard(backgroundColor = Color(0xFFEEF2FF)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Try Incoming Ring Alert", fontWeight = FontWeight.Bold, color = Color(0xFF1E1B4B), fontSize = 14.sp)
                        Text("Hear your chosen car tone & test lock-screen controls.", color = Color(0xFF3730A3), fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { onSimulateRing(false) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ring Demo", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { onSimulateRing(true) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ParkPingColors.Rose)
                    ) {
                        Text("Urgent Tow", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (vehicles.isEmpty()) {
            item {
                ParkCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = ParkPingColors.Primary, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("No vehicles yet", fontWeight = FontWeight.Bold, color = ParkPingColors.Ink)
                        Text("Add your car or bike to generate a privacy-first QR sticker.", color = ParkPingColors.InkSubtle, fontSize = 12.sp)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onAddVehicle) { Text("Add First Vehicle") }
                    }
                }
            }
        } else {
            items(vehicles, key = { it.stickerId }) { vehicle ->
                VehicleCard(
                    vehicle = vehicle,
                    onEdit = { onEditVehicle(vehicle.stickerId) },
                    onPrintQr = { onOpenStudio(vehicle.stickerId) },
                    onToggleActive = { active ->
                        onToggleStatus(vehicle.stickerId, if (active) StickerStatus.ACTIVE else StickerStatus.PAUSED)
                    }
                )
            }
        }
    }
}

@Composable
private fun VehicleCard(
    vehicle: VehicleSticker,
    onEdit: () -> Unit,
    onPrintQr: () -> Unit,
    onToggleActive: (Boolean) -> Unit
) {
    val isActive = vehicle.status == StickerStatus.ACTIVE
    ParkCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(ParkPingColors.PrimarySoft, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = vehicleIcon(vehicle.vehicleType),
                    contentDescription = vehicle.vehicleType.label,
                    tint = ParkPingColors.Primary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(vehicle.displayName, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = ParkPingColors.Ink)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlatePill(PhoneUtils.formatPlateForDisplay(vehicle.plateText, vehicle.shareSettings.showPlate).ifBlank { "Plate Hidden" })
                    StatusPill(vehicle.status)
                }
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Rounded.Edit, contentDescription = "Edit", tint = ParkPingColors.InkMuted)
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            InfoBadge(
                label = "Call: ${vehicle.shareSettings.showPhoneCall.label}",
                containerColor = ParkPingColors.SurfaceMuted,
                contentColor = ParkPingColors.InkMuted
            )
            InfoBadge(
                label = "WA: ${vehicle.shareSettings.showWhatsApp.label}",
                containerColor = ParkPingColors.SurfaceMuted,
                contentColor = ParkPingColors.InkMuted
            )
            if (vehicle.shareSettings.allowCallbackRequest) {
                InfoBadge(
                    label = "Callback",
                    containerColor = ParkPingColors.PrimarySoft,
                    contentColor = ParkPingColors.PrimaryDark
                )
            }
        }

        if (vehicle.note.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(vehicle.note, fontSize = 12.sp, color = ParkPingColors.InkSubtle)
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = isActive,
                    onCheckedChange = onToggleActive,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = ParkPingColors.Emerald
                    )
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (isActive) "Sticker Live" else "Paused",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ParkPingColors.InkMuted
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = onEdit,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Privacy", fontSize = 12.sp)
                }
                Button(
                    onClick = onPrintQr,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("QR Studio", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
