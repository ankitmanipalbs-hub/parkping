package com.parkping.app.notifications

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.PhoneCallback
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parkping.app.MainActivity
import com.parkping.app.ParkPingApp
import com.parkping.app.data.AlertType
import com.parkping.app.data.IncomingAlertPayload
import com.parkping.app.data.PhoneUtils
import com.parkping.app.data.Urgency
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Dedicated lock-screen incoming-call style screen shown while the car tone is ringing.
 */
class IncomingAlertActivity : ComponentActivity() {

    private var payload: IncomingAlertPayload? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLockScreenWake()

        val incoming = CarAlertRingService.readPayload(intent)
        if (incoming == null) {
            finish()
            return
        }
        payload = incoming
        render(incoming)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        CarAlertRingService.readPayload(intent)?.let {
            payload = it
            render(it)
        }
    }

    private fun enableLockScreenWake() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            km?.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun render(p: IncomingAlertPayload) {
        setContent {
            IncomingAlertScreen(
                payload = p,
                onCallBack = {
                    stopRing()
                    val tel = p.callbackPhone?.let { PhoneUtils.buildTelUrl(it) } ?: return@IncomingAlertScreen
                    runCatching { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse(tel))) }
                    finish()
                },
                onWhatsApp = {
                    stopRing()
                    val phone = p.callbackPhone ?: return@IncomingAlertScreen
                    val url = PhoneUtils.buildWhatsAppUrl(
                        phone,
                        "Hi, I received your ParkPing alert (${p.reason}) for ${p.vehicleName} ${p.plateText}. Calling/checking right away!"
                    )
                    if (url.isNotBlank()) {
                        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    }
                    finish()
                },
                onOpenChat = {
                    stopRing()
                    val main = Intent(this, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        putExtra(MainActivity.EXTRA_OPEN_SESSION_ID, p.sessionId)
                    }
                    startActivity(main)
                    finish()
                },
                onComingIn2m = {
                    stopRing()
                    val app = application as ParkPingApp
                    CoroutineScope(Dispatchers.IO).launch {
                        app.activeRepository.recordIncomingAlert(p)
                        app.activeRepository.sendReply(p.sessionId, "Coming down in 2 minutes!")
                    }
                    finish()
                },
                onApproveCall15m = {
                    stopRing()
                    val app = application as ParkPingApp
                    CoroutineScope(Dispatchers.IO).launch {
                        app.activeRepository.recordIncomingAlert(p)
                        app.activeRepository.decideCallRequest(p.sessionId, approve = true, durationMinutes = 15)
                        app.activeRepository.sendReply(
                            p.sessionId,
                            "Approved! You can call or WhatsApp me for the next 15 minutes."
                        )
                    }
                    finish()
                },
                onDismiss = {
                    stopRing()
                    finish()
                }
            )
        }
    }

    private fun stopRing() {
        CarAlertRingService.stopAlert(this)
    }

    companion object {
        fun createIntent(context: Context, payload: IncomingAlertPayload): Intent =
            Intent(context, IncomingAlertActivity::class.java).apply {
                CarAlertRingService.putPayloadExtras(this, payload)
            }
    }
}

@Composable
private fun IncomingAlertScreen(
    payload: IncomingAlertPayload,
    onCallBack: () -> Unit,
    onWhatsApp: () -> Unit,
    onOpenChat: () -> Unit,
    onComingIn2m: () -> Unit,
    onApproveCall15m: () -> Unit,
    onDismiss: () -> Unit
) {
    val isUrgent = payload.urgency == Urgency.URGENT
    val accentColor = if (isUrgent) Color(0xFFF43F5E) else Color(0xFF3B82F6)
    val bgBrush = Brush.verticalGradient(
        colors = if (isUrgent) {
            listOf(Color(0xFF1F1020), Color(0xFF0F172A), Color(0xFF090D16))
        } else {
            listOf(Color(0xFF0F1D3A), Color(0xFF0F172A), Color(0xFF090D16))
        }
    )

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.48f,
        animationSpec = infiniteRepeatable(
            animation = tween(1150, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseScale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1150, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseAlpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .padding(horizontal = 22.dp, vertical = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    color = accentColor.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isUrgent) Icons.Rounded.Warning else Icons.Rounded.DirectionsCar,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isUrgent) "URGENT PARKPING ALERT" else "INCOMING PARKPING ALERT",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                    }
                }

                Spacer(Modifier.height(26.dp))

                // Pulsing radar badge
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(132.dp)) {
                    Box(
                        modifier = Modifier
                            .size(106.dp)
                            .scale(pulseScale)
                            .alpha(pulseAlpha)
                            .background(accentColor.copy(alpha = 0.55f), CircleShape)
                    )
                    Box(
                        modifier = Modifier
                            .size(88.dp)
                            .background(accentColor, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DirectionsCar,
                            contentDescription = "Vehicle Alert",
                            tint = Color.White,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                Text(
                    text = payload.vehicleName,
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                if (payload.plateText.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = payload.plateText,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.4.sp
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                // Reason chip
                Surface(
                    color = if (isUrgent) Color(0xFFE11D48) else Color(0xFFF59E0B),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = payload.reason,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                if (payload.messagePreview.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "“${payload.messagePreview}”",
                        color = Color(0xFFE2E8F0),
                        fontSize = 16.sp,
                        lineHeight = 23.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }

                if (!payload.callbackPhone.isNullOrBlank()) {
                    Spacer(Modifier.height(18.dp))
                    Surface(
                        color = Color(0xFF10B981).copy(alpha = 0.16f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFF10B981).copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhoneCallback,
                                contentDescription = null,
                                tint = Color(0xFF34D399),
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = payload.scannerName?.let { "$it left a callback number" }
                                        ?: "Caller left a callback number",
                                    color = Color(0xFFA7F3D0),
                                    fontSize = 12.sp
                                )
                                Text(
                                    text = PhoneUtils.formatPhoneDisplay(payload.callbackPhone),
                                    color = Color.White,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!payload.callbackPhone.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onCallBack,
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                        ) {
                            Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Call Back", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                        Button(
                            onClick = onWhatsApp,
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A))
                        ) {
                            Icon(Icons.Rounded.Chat, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("WhatsApp", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }

                Button(
                    onClick = onComingIn2m,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                ) {
                    Icon(Icons.Rounded.DirectionsRun, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Coming in 2 mins", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }

                if (payload.alertType == AlertType.CALL_ACCESS_REQUEST) {
                    Button(
                        onClick = onApproveCall15m,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4F46E5))
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Approve Call / WhatsApp (15m)", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenChat,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))
                    ) {
                        Icon(Icons.Rounded.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Chat", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFCA5A5)),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF43F5E).copy(alpha = 0.45f))
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Mute / Dismiss", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
