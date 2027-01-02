package com.parkping.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneCallback
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parkping.app.data.AlertSession
import com.parkping.app.data.CallRequestState
import com.parkping.app.data.PhoneUtils
import com.parkping.app.data.Urgency
import com.parkping.app.ui.components.InfoBadge
import com.parkping.app.ui.components.ParkCard
import com.parkping.app.ui.theme.ParkPingColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AlertsInboxScreen(
    sessions: List<AlertSession>,
    onOpenSession: (String) -> Unit,
    onSimulateAlert: (urgent: Boolean) -> Unit,
    onRefresh: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val sorted = sessions.sortedByDescending { it.createdAtMs }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ParkPingColors.Canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Alerts Inbox",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = ParkPingColors.Ink
                    )
                    Text(
                        text = "Callbacks, anonymous chats & call requests",
                        fontSize = 12.sp,
                        color = ParkPingColors.InkSubtle
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onRefresh != null) {
                        IconButton(onClick = onRefresh) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh alerts", tint = ParkPingColors.Primary)
                        }
                    }
                    FilledTonalButton(
                        onClick = { onSimulateAlert(false) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Test Ring", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (sorted.isEmpty()) {
            item {
                ParkCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Rounded.Chat, contentDescription = null, tint = ParkPingColors.Primary, modifier = Modifier.size(36.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("All quiet!", fontWeight = FontWeight.Bold, color = ParkPingColors.Ink)
                        Text("Alerts appear here whenever someone scans your sticker.", fontSize = 12.sp, color = ParkPingColors.InkSubtle)
                    }
                }
            }
        } else {
            items(sorted, key = { it.sessionId }) { session ->
                AlertSessionCard(
                    session = session,
                    onClick = { onOpenSession(session.sessionId) },
                    onCallBack = { phone ->
                        val tel = PhoneUtils.buildTelUrl(phone)
                        runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse(tel))) }
                    },
                    onWhatsApp = { phone ->
                        val url = PhoneUtils.buildWhatsAppUrl(
                            phone,
                            "Hi, replying to your ParkPing alert (${session.reason}) for ${session.vehicleName}."
                        )
                        if (url.isNotBlank()) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun AlertSessionCard(
    session: AlertSession,
    onClick: () -> Unit,
    onCallBack: (String) -> Unit,
    onWhatsApp: (String) -> Unit
) {
    val isUrgent = session.urgency == Urgency.URGENT
    val timeText = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(session.createdAtMs))

    ParkCard(
        modifier = Modifier.clickable(onClick = onClick),
        backgroundColor = if (session.unread) Color(0xFFFDFEFF) else ParkPingColors.Surface
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                InfoBadge(
                    label = session.reason,
                    containerColor = if (isUrgent) ParkPingColors.RoseSoft else ParkPingColors.AmberSoft,
                    contentColor = if (isUrgent) ParkPingColors.Rose else Color(0xFFB45309)
                )
                if (session.callRequestState == CallRequestState.PENDING) {
                    InfoBadge(
                        label = "Call Request",
                        containerColor = ParkPingColors.PrimarySoft,
                        contentColor = ParkPingColors.PrimaryDark
                    )
                } else if (session.callRequestState == CallRequestState.APPROVED) {
                    InfoBadge(
                        label = "Call Approved",
                        containerColor = ParkPingColors.EmeraldSoft,
                        contentColor = Color(0xFF047857)
                    )
                }
                if (session.status == "BLOCKED") {
                    InfoBadge(
                        label = "Blocked",
                        containerColor = ParkPingColors.SurfaceMuted,
                        contentColor = ParkPingColors.InkSubtle
                    )
                }
            }
            Text(timeText, fontSize = 11.sp, color = ParkPingColors.InkSubtle)
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = buildString {
                append(session.vehicleName)
                if (session.plateText.isNotBlank()) append(" • ${session.plateText}")
            },
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = ParkPingColors.Ink
        )
        val preview = session.messages.lastOrNull()?.text ?: session.messagePreview
        if (preview.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(preview, fontSize = 13.sp, color = ParkPingColors.InkMuted, maxLines = 2)
        }

        if (!session.callbackPhone.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Surface(
                color = ParkPingColors.EmeraldSoft,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.PhoneCallback,
                        contentDescription = null,
                        tint = Color(0xFF047857),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = buildString {
                            if (!session.scannerName.isNullOrBlank()) append("${session.scannerName}: ")
                            append(PhoneUtils.formatPhoneDisplay(session.callbackPhone))
                        },
                        color = Color(0xFF065F46),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onCallBack(session.callbackPhone) },
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ParkPingColors.Primary)
                ) {
                    Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Call Back", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { onWhatsApp(session.callbackPhone) },
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ParkPingColors.WhatsApp)
                ) {
                    Icon(Icons.Rounded.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("WhatsApp", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
