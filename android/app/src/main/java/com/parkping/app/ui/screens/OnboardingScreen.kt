package com.parkping.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parkping.app.data.ShareSettings
import com.parkping.app.ui.components.ParkCard
import com.parkping.app.ui.components.SectionHeader
import com.parkping.app.ui.components.ShareSettingsEditor
import com.parkping.app.ui.theme.ParkPingColors

@Composable
fun OnboardingScreen(
    initialShareSettings: ShareSettings,
    defaultServerUrl: String,
    onContinueDemo: (ownerName: String, shareSettings: ShareSettings) -> Unit,
    onConnectServer: (ownerName: String, serverUrl: String, shareSettings: ShareSettings) -> Unit
) {
    var ownerName by remember { mutableStateOf("") }
    var serverUrl by remember { mutableStateOf(defaultServerUrl) }
    var showServerField by remember { mutableStateOf(false) }
    var shareSettings by remember { mutableStateOf(initialShareSettings) }

    BackHandler(enabled = showServerField) {
        showServerField = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFFEAF2FF), ParkPingColors.Canvas, ParkPingColors.Canvas)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(6.dp))

        // Hero
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .background(ParkPingColors.Primary, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.DirectionsCar,
                    contentDescription = "ParkPing",
                    tint = Color.White,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text("ParkPing", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = ParkPingColors.Ink)
                Text("Free • Privacy-first car QR alerts", fontSize = 13.sp, color = ParkPingColors.InkMuted)
            }
        }

        // Highlights
        ParkCard {
            HighlightRow(
                icon = Icons.Rounded.NotificationsActive,
                title = "Real Ringing Car Alerts",
                desc = "Choose from 5 car tones (horn, radar, key fob) or your own audio — rings full-screen on lock screen."
            )
            Spacer(Modifier.height(12.dp))
            HighlightRow(
                icon = Icons.Rounded.QrCode2,
                title = "Custom Print-Ready QR Studio",
                desc = "6 modern templates, dot & eye styles, center emblem, and 4-up A4 community sheets."
            )
            Spacer(Modifier.height(12.dp))
            HighlightRow(
                icon = Icons.Rounded.Security,
                title = "You Control Every Detail",
                desc = "Public QR never embeds your phone number. Choose exact fields shown to scanners below."
            )
        }

        // Quick Profile + Granular Privacy Setup
        ParkCard {
            SectionHeader(
                title = "Your Privacy Defaults",
                subtitle = "Change anytime per vehicle. Private by default!"
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = ownerName,
                onValueChange = { ownerName = it },
                label = { Text("Your Name (optional)") },
                placeholder = { Text("Shown only if you turn on Show Owner Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            ShareSettingsEditor(
                settings = shareSettings,
                onChange = { shareSettings = it },
                compact = true
            )
        }

        if (showServerField) {
            ParkCard {
                SectionHeader(
                    title = "Connect Live Server",
                    subtitle = "Defaults to parkping.propnexa.site — or explore Demo Mode first."
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("ParkPing Server URL") },
                    placeholder = { Text("https://parkping.propnexa.site") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onConnectServer(ownerName.ifBlank { "ParkPing Owner" }, serverUrl, shareSettings) },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Register & Connect", fontWeight = FontWeight.Bold)
                }
            }
        }

        Button(
            onClick = { onContinueDemo(ownerName.ifBlank { "ParkPing Owner" }, shareSettings) },
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ParkPingColors.Primary)
        ) {
            Text("Start with Interactive Demo", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }

        OutlinedButton(
            onClick = { showServerField = !showServerField },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(
                if (showServerField) "Hide Server Setup" else "I Have a ParkPing Server URL",
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(Modifier.height(4.dp))
        Text(
            text = "Built by Ankit Chauhan",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = ParkPingColors.InkSubtle,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun HighlightRow(icon: ImageVector, title: String, desc: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(ParkPingColors.PrimarySoft, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = ParkPingColors.Primary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ParkPingColors.Ink)
            Text(desc, fontSize = 12.sp, color = ParkPingColors.InkMuted, lineHeight = 17.sp)
        }
    }
}
