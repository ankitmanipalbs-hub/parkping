package com.parkping.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object ParkPingColors {
    val Canvas = Color(0xFFF6F8FB)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceMuted = Color(0xFFF1F5F9)
    val Border = Color(0xFFE6ECF5)
    val Primary = Color(0xFF2563EB)
    val PrimaryDark = Color(0xFF1D4ED8)
    val PrimarySoft = Color(0xFFEFF6FF)
    val Indigo = Color(0xFF4F46E5)
    val Emerald = Color(0xFF10B981)
    val EmeraldSoft = Color(0xFFECFDF5)
    val WhatsApp = Color(0xFF16A34A)
    val Amber = Color(0xFFF59E0B)
    val AmberSoft = Color(0xFFFFFBEB)
    val Rose = Color(0xFFE11D48)
    val RoseSoft = Color(0xFFFFF1F2)
    val Ink = Color(0xFF0F172A)
    val InkMuted = Color(0xFF475569)
    val InkSubtle = Color(0xFF64748B)
}

private val LightColorScheme = lightColorScheme(
    primary = ParkPingColors.Primary,
    onPrimary = Color.White,
    primaryContainer = ParkPingColors.PrimarySoft,
    onPrimaryContainer = ParkPingColors.PrimaryDark,
    secondary = ParkPingColors.Emerald,
    onSecondary = Color.White,
    secondaryContainer = ParkPingColors.EmeraldSoft,
    onSecondaryContainer = Color(0xFF065F46),
    tertiary = ParkPingColors.Indigo,
    background = ParkPingColors.Canvas,
    onBackground = ParkPingColors.Ink,
    surface = ParkPingColors.Surface,
    onSurface = ParkPingColors.Ink,
    surfaceVariant = ParkPingColors.SurfaceMuted,
    onSurfaceVariant = ParkPingColors.InkMuted,
    outline = ParkPingColors.Border,
    error = ParkPingColors.Rose,
    errorContainer = ParkPingColors.RoseSoft
)

@Composable
fun ParkPingTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        content = content
    )
}
