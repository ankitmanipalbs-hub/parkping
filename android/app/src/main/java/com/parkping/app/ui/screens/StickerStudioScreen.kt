package com.parkping.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parkping.app.data.ParkPingConstants
import com.parkping.app.data.PlateDisplayMode
import com.parkping.app.data.QrDotStyle
import com.parkping.app.data.QrEmblem
import com.parkping.app.data.QrEyeStyle
import com.parkping.app.data.QrPaletteColor
import com.parkping.app.data.StickerPrintLayout
import com.parkping.app.data.StickerStyleConfig
import com.parkping.app.data.StickerTemplate
import com.parkping.app.data.VehicleSticker
import com.parkping.app.data.VehicleType
import com.parkping.app.qr.StickerPdfExporter
import com.parkping.app.qr.StyledQrRenderer
import com.parkping.app.qr.StyledStickerPreview
import com.parkping.app.ui.components.ParkCard
import com.parkping.app.ui.components.SectionHeader
import com.parkping.app.ui.components.vehicleIcon
import com.parkping.app.ui.theme.ParkPingColors

@Composable
fun StickerStudioScreen(
    vehicles: List<VehicleSticker>,
    selectedStickerId: String?,
    baseUrl: String,
    isDemoMode: Boolean = false,
    onSelectSticker: (String) -> Unit,
    onStyleChanged: (String, StickerStyleConfig) -> Unit,
    onVehicleTypeChanged: (VehicleSticker) -> Unit
) {
    val context = LocalContext.current
    val activeVehicle = vehicles.firstOrNull { it.stickerId == selectedStickerId } ?: vehicles.firstOrNull()

    if (activeVehicle == null) {
        Box(
            modifier = Modifier.fillMaxSize().background(ParkPingColors.Canvas),
            contentAlignment = Alignment.Center
        ) {
            Text("Add a vehicle first to design its QR sticker.", color = ParkPingColors.InkMuted)
        }
        return
    }

    var style by remember(activeVehicle.stickerId) { mutableStateOf(activeVehicle.style) }
    var selectedLayout by remember { mutableStateOf(StickerPrintLayout.A4_FOUR_UP) }
    var previewAspect = if (selectedLayout == StickerPrintLayout.DASH_CARD_35X25) 3.5f / 2.5f else 0.72f

    fun updateStyle(next: StickerStyleConfig) {
        style = next
        onStyleChanged(activeVehicle.stickerId, next)
    }

    val currentPayload = StyledQrRenderer.resolveQrPayload(activeVehicle, style, baseUrl)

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
                text = "QR Sticker Studio",
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = ParkPingColors.Ink
            )
            Text(
                text = "Error Correction H • Print-ready 300 DPI PDF & PNG",
                fontSize = 12.sp,
                color = ParkPingColors.InkSubtle
            )
        }

        if (isDemoMode && !style.useOfflineVCard) {
            Surface(
                color = Color(0xFFFFFBEB),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Demo Mode QR: Scanning opens the interactive preview (?demo=1). Turn off Demo Mode in the Tones tab before printing your permanent sticker.",
                    color = Color(0xFF92400E),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // Vehicle switcher
        if (vehicles.size > 1) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                vehicles.forEach { v ->
                    FilterChip(
                        selected = v.stickerId == activeVehicle.stickerId,
                        onClick = { onSelectSticker(v.stickerId) },
                        label = { Text(v.displayName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                        leadingIcon = { Icon(vehicleIcon(v.vehicleType), contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
            }
        }

        // Live WYSIWYG sticker preview
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFFE2E8F0).copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier.padding(18.dp),
                contentAlignment = Alignment.Center
            ) {
                StyledStickerPreview(
                    sticker = activeVehicle,
                    style = style,
                    baseUrl = baseUrl,
                    aspectRatio = previewAspect,
                    modifier = Modifier.fillMaxWidth(if (previewAspect > 1f) 1f else 0.78f)
                )
            }
        }

        // Print Layout & Export Actions
        ParkCard {
            SectionHeader("Export & Print Layout", "300 DPI vector PDF with dashed cut lines & crop marks")
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StickerPrintLayout.entries.forEach { layout ->
                    FilterChip(
                        selected = selectedLayout == layout,
                        onClick = { selectedLayout = layout },
                        label = { Text(layout.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                    )
                }
            }
            Text(selectedLayout.subtitle, fontSize = 11.sp, color = ParkPingColors.InkSubtle)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        StickerPdfExporter.printSticker(context, activeVehicle, style, baseUrl, selectedLayout)
                    },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Print", fontWeight = FontWeight.Bold)
                }
                FilledTonalButton(
                    onClick = {
                        runCatching {
                            val uri = StickerPdfExporter.exportPdf(context, activeVehicle, style, baseUrl, selectedLayout)
                            StickerPdfExporter.shareUri(context, uri, "application/pdf", "Share ParkPing PDF Sticker Sheet")
                        }.onFailure {
                            Toast.makeText(context, "PDF export failed: ${it.message}", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("PDF", fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = {
                        runCatching {
                            StickerPdfExporter.exportPng(
                                context, activeVehicle, style, baseUrl,
                                landscape = selectedLayout == StickerPrintLayout.DASH_CARD_35X25
                            )
                            Toast.makeText(context, "Saved high-res PNG to Pictures/ParkPing", Toast.LENGTH_SHORT).show()
                        }.onFailure {
                            Toast.makeText(context, "PNG save failed: ${it.message}", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save PNG", fontWeight = FontWeight.SemiBold)
                }
                FilledTonalButton(
                    onClick = {
                        runCatching {
                            val uri = StickerPdfExporter.exportPng(
                                context, activeVehicle, style, baseUrl,
                                landscape = selectedLayout == StickerPrintLayout.DASH_CARD_35X25
                            )
                            StickerPdfExporter.shareUri(context, uri, "image/png", "Share ParkPing Sticker")
                        }
                    },
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 6 Modern Templates
        ParkCard {
            SectionHeader("Sticker Template", "6 modern high-visibility windshield designs")
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StickerTemplate.entries.forEach { tmpl ->
                    val selected = style.template == tmpl
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(tmpl.backgroundHex),
                        border = BorderStroke(if (selected) 2.5.dp else 1.dp, if (selected) ParkPingColors.Primary else ParkPingColors.Border),
                        modifier = Modifier
                            .width(106.dp)
                            .clickable { updateStyle(style.copy(template = tmpl)) }
                    ) {
                        Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(18.dp)
                                    .background(Color(tmpl.primaryHex), RoundedCornerShape(6.dp))
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                tmpl.label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(tmpl.textHex)
                            )
                        }
                    }
                }
            }
        }

        // Headline, Vehicle Icon & Plate
        ParkCard {
            SectionHeader("Text, Vehicle Icon & Plate")
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ParkPingConstants.HEADLINE_PRESETS.forEach { preset ->
                    FilterChip(
                        selected = style.headline == preset,
                        onClick = { updateStyle(style.copy(headline = preset)) },
                        label = { Text(preset, fontSize = 11.sp) }
                    )
                }
            }
            OutlinedTextField(
                value = style.headline,
                onValueChange = { updateStyle(style.copy(headline = it)) },
                label = { Text("Custom Headline") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Text("Vehicle Icon", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ParkPingColors.InkMuted)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                VehicleType.entries.forEach { vt ->
                    FilterChip(
                        selected = activeVehicle.vehicleType == vt,
                        onClick = { onVehicleTypeChanged(activeVehicle.copy(vehicleType = vt)) },
                        label = { Text(vt.label, fontSize = 11.sp) },
                        leadingIcon = { Icon(vehicleIcon(vt), contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Plate on Sticker", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ParkPingColors.InkMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlateDisplayMode.entries.forEach { pm ->
                    FilterChip(
                        selected = style.plateDisplayMode == pm,
                        onClick = { updateStyle(style.copy(plateDisplayMode = pm)) },
                        label = { Text(pm.label, fontSize = 12.sp) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Show action row (Callback • Chat • WhatsApp)", fontSize = 13.sp, color = ParkPingColors.Ink)
                Switch(checked = style.showActionRow, onCheckedChange = { updateStyle(style.copy(showActionRow = it)) })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Show community / society footer", fontSize = 13.sp, color = ParkPingColors.Ink)
                Switch(checked = style.showCommunityFooter, onCheckedChange = { updateStyle(style.copy(showCommunityFooter = it)) })
            }
        }

        // QR Code Styling
        ParkCard {
            SectionHeader("QR Code Design", "Strict 4-module white quiet zone for reliable windshield scanning")
            Spacer(Modifier.height(8.dp))
            Text("Dot / Module Style", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ParkPingColors.InkMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QrDotStyle.entries.forEach { ds ->
                    FilterChip(
                        selected = style.qrDotStyle == ds,
                        onClick = { updateStyle(style.copy(qrDotStyle = ds)) },
                        label = { Text(ds.label, fontSize = 12.sp) }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("Corner Finder Eyes", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ParkPingColors.InkMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QrEyeStyle.entries.forEach { es ->
                    FilterChip(
                        selected = style.qrEyeStyle == es,
                        onClick = { updateStyle(style.copy(qrEyeStyle = es)) },
                        label = { Text(es.label, fontSize = 12.sp) }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("High-Contrast Color", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ParkPingColors.InkMuted)
            Row(
                modifier = Modifier.padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                QrPaletteColor.ALL.forEach { c ->
                    val selected = style.qrColorId == c.id
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(c.argb))
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) ParkPingColors.Primary else Color.White,
                                shape = CircleShape
                            )
                            .clickable { updateStyle(style.copy(qrColorId = c.id)) }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("Center Emblem (≤18% safe area)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ParkPingColors.InkMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QrEmblem.entries.forEach { em ->
                    FilterChip(
                        selected = style.qrEmblem == em,
                        onClick = { updateStyle(style.copy(qrEmblem = em)) },
                        label = { Text(em.label, fontSize = 11.sp) }
                    )
                }
            }
        }

        // Offline vCard toggle with explicit privacy warning
        ParkCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text("Offline vCard QR Mode", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ParkPingColors.Ink)
                    Text("Embeds a contact card directly inside the QR without any server.", fontSize = 11.sp, color = ParkPingColors.InkSubtle)
                }
                Switch(
                    checked = style.useOfflineVCard,
                    onCheckedChange = { updateStyle(style.copy(useOfflineVCard = it)) }
                )
            }
            Spacer(Modifier.height(8.dp))
            if (style.useOfflineVCard) {
                Surface(color = ParkPingColors.AmberSoft, shape = RoundedCornerShape(10.dp)) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = Color(0xFFB45309), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Privacy notice: Offline vCard embeds your raw phone number directly in the printed QR code.",
                            color = Color(0xFF78350F),
                            fontSize = 11.sp
                        )
                    }
                }
            } else {
                Surface(color = ParkPingColors.EmeraldSoft, shape = RoundedCornerShape(10.dp)) {
                    Text(
                        "Encoded safely: $currentPayload (no phone number in QR!)",
                        color = Color(0xFF065F46),
                        fontSize = 11.sp,
                        modifier = Modifier.fillMaxWidth().padding(10.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
