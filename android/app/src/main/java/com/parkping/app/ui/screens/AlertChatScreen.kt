package com.parkping.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.parkping.app.data.AlertSession
import com.parkping.app.data.CallRequestState
import com.parkping.app.data.ParkPingConstants
import com.parkping.app.data.PhoneUtils
import com.parkping.app.ui.theme.ParkPingColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AlertChatScreen(
    session: AlertSession,
    onBack: () -> Unit,
    onMarkRead: () -> Unit,
    onSendReply: (String) -> Unit,
    onApproveCall: () -> Unit,
    onDenyCall: () -> Unit,
    onBlock: () -> Unit
) {
    val context = LocalContext.current
    var draft by remember { mutableStateOf("") }

    LaunchedEffect(session.sessionId) {
        onMarkRead()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ParkPingColors.Canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Header
        Surface(color = Color.White, shadowElevation = 1.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Column {
                        Text(
                            text = "${session.vehicleName} • ${session.reason}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = ParkPingColors.Ink
                        )
                        Text(
                            text = buildString {
                                append(session.scannerName ?: "Anonymous Scanner")
                                if (session.plateText.isNotBlank()) append(" • ${session.plateText}")
                            },
                            fontSize = 12.sp,
                            color = ParkPingColors.InkSubtle
                        )
                    }
                }
                if (session.status != "BLOCKED") {
                    IconButton(onClick = onBlock) {
                        Icon(Icons.Rounded.Block, contentDescription = "Block session", tint = ParkPingColors.Rose)
                    }
                }
            }
        }

        // Prominent callback shortcut bar if scanner dropped their number
        if (!session.callbackPhone.isNullOrBlank()) {
            Surface(color = ParkPingColors.EmeraldSoft) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Callback requested", fontSize = 11.sp, color = Color(0xFF047857))
                        Text(
                            PhoneUtils.formatPhoneDisplay(session.callbackPhone),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF064E3B)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val tel = PhoneUtils.buildTelUrl(session.callbackPhone)
                                runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse(tel))) }
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ParkPingColors.Primary)
                        ) {
                            Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Call", fontSize = 12.sp)
                        }
                        Button(
                            onClick = {
                                val url = PhoneUtils.buildWhatsAppUrl(
                                    session.callbackPhone,
                                    "Hi! Replying to your ParkPing alert (${session.reason})."
                                )
                                if (url.isNotBlank()) {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ParkPingColors.WhatsApp)
                        ) {
                            Icon(Icons.Rounded.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("WA", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Approve / Decline Call Request bar
        when (session.callRequestState) {
            CallRequestState.PENDING -> {
                Surface(color = ParkPingColors.PrimarySoft) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                        Text(
                            "Scanner requested direct Call / WhatsApp access",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = ParkPingColors.PrimaryDark
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onApproveCall,
                                modifier = Modifier.weight(1f).height(44.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ParkPingColors.Emerald)
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Approve (15m)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = onDenyCall,
                                modifier = Modifier.weight(1f).height(44.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Decline", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            CallRequestState.APPROVED -> {
                Surface(color = Color(0xFFECFDF5)) {
                    val expiryText = session.grantExpiresAtMs?.let {
                        val mins = ((it - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0L)
                        "Call/WhatsApp approved (~${mins}m remaining)"
                    } ?: "Call/WhatsApp access approved"
                    Text(
                        text = expiryText,
                        color = Color(0xFF065F46),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
            CallRequestState.DENIED -> {
                Surface(color = ParkPingColors.SurfaceMuted) {
                    Text(
                        text = "Direct call request declined — chat stays private.",
                        color = ParkPingColors.InkMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
            CallRequestState.NONE -> Unit
        }

        // Messages list
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(session.messages, key = { it.id }) { msg ->
                val isOwner = msg.sender.equals("OWNER", ignoreCase = true)
                val time = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(msg.timestampMs))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isOwner) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        color = if (isOwner) ParkPingColors.Primary else Color.White,
                        shape = RoundedCornerShape(
                            topStart = 16.dp,
                            topEnd = 16.dp,
                            bottomStart = if (isOwner) 16.dp else 4.dp,
                            bottomEnd = if (isOwner) 4.dp else 16.dp
                        ),
                        shadowElevation = 0.5.dp,
                        modifier = Modifier.widthIn(max = 280.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                            Text(
                                text = msg.text,
                                color = if (isOwner) Color.White else ParkPingColors.Ink,
                                fontSize = 14.sp
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = time,
                                color = if (isOwner) Color.White.copy(alpha = 0.72f) else ParkPingColors.InkSubtle,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }

        if (session.status != "BLOCKED") {
            // Quick reply chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ParkPingConstants.OWNER_QUICK_REPLIES.forEach { reply ->
                    SuggestionChip(
                        onClick = { onSendReply(reply) },
                        label = { Text(reply, fontSize = 12.sp) }
                    )
                }
            }

            // Composer
            Surface(color = Color.White, shadowElevation = 2.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text("Reply anonymously…") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .background(ParkPingColors.Primary, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        IconButton(
                            onClick = {
                                if (draft.isNotBlank()) {
                                    onSendReply(draft.trim())
                                    draft = ""
                                }
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}
