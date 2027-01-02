package com.parkping.app

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.parkping.app.data.OwnerProfile
import com.parkping.app.data.RemoteParkPingRepository
import com.parkping.app.data.ToneSettings
import com.parkping.app.notifications.CarAlertRingService
import com.parkping.app.ui.screens.AlertChatScreen
import com.parkping.app.ui.screens.AlertsInboxScreen
import com.parkping.app.ui.screens.EditVehicleScreen
import com.parkping.app.ui.screens.OnboardingScreen
import com.parkping.app.ui.screens.StickerStudioScreen
import com.parkping.app.ui.screens.ToneSettingsScreen
import com.parkping.app.ui.screens.VehiclesScreen
import com.parkping.app.ui.theme.ParkPingTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private enum class AppTab(val label: String, val icon: ImageVector) {
    VEHICLES("Vehicles", Icons.Rounded.DirectionsCar),
    ALERTS("Alerts", Icons.Rounded.Notifications),
    STUDIO("QR Studio", Icons.Rounded.QrCode2),
    SETTINGS("Tones", Icons.Rounded.Tune)
}

class MainActivity : ComponentActivity() {
    private val pendingSessionId = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        pendingSessionId.value = intent?.getStringExtra(EXTRA_OPEN_SESSION_ID)

        setContent {
            ParkPingTheme {
                val targetSessionId by pendingSessionId.collectAsState()
                ParkPingRoot(
                    app = application as ParkPingApp,
                    initialSessionId = targetSessionId,
                    onSessionIntentConsumed = { pendingSessionId.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val sid = intent.getStringExtra(EXTRA_OPEN_SESSION_ID)
        if (!sid.isNullOrBlank()) {
            pendingSessionId.value = sid
        }
    }

    companion object {
        const val EXTRA_OPEN_SESSION_ID = "open_session_id"
    }
}

@Composable
private fun ParkPingRoot(
    app: ParkPingApp,
    initialSessionId: String?,
    onSessionIntentConsumed: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val profile by app.preferencesStore.ownerProfileFlow.collectAsStateWithLifecycle(initialValue = OwnerProfile())
    val toneSettings by app.preferencesStore.toneSettingsFlow.collectAsStateWithLifecycle(initialValue = ToneSettings())
    val isDemoMode by app.isDemoMode.collectAsState()
    val repo = app.activeRepository
    val vehicles by repo.vehicles.collectAsState()
    val sessions by repo.sessions.collectAsState()

    var currentTab by remember { mutableStateOf(AppTab.VEHICLES) }
    var editingVehicleId by remember { mutableStateOf<String?>(null) }
    var creatingVehicle by remember { mutableStateOf(false) }
    var openSessionId by remember { mutableStateOf<String?>(initialSessionId) }
    var studioStickerId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(initialSessionId) {
        if (!initialSessionId.isNullOrBlank()) {
            currentTab = AppTab.ALERTS
            openSessionId = initialSessionId
            onSessionIntentConsumed()
        }
    }

    fun triggerIncomingRing(urgent: Boolean) {
        val payload = app.demoRepository.buildDemoIncomingPayload(urgent = urgent)
        CarAlertRingService.startAlert(app, payload)
    }

    suspend fun connectToLiveServer(
        name: String,
        serverUrl: String,
        shareSettings: com.parkping.app.data.ShareSettings,
        markOnboardingDone: Boolean,
        showToastOnSuccess: Boolean = true
    ): Boolean {
        app.updateCachedBaseUrl(serverUrl)
        app.preferencesStore.setServerBaseUrl(serverUrl)
        val res = app.remoteRepository.registerOwner(name.ifBlank { "ParkPing Owner" })
        return res.fold(
            onSuccess = { created ->
                val updated = created.copy(
                    defaultShareSettings = shareSettings,
                    onboardingCompleted = markOnboardingDone || profile.onboardingCompleted
                )
                app.updateCachedAuthState(updated.serverBaseUrl, updated.ownerToken, false)
                app.preferencesStore.updateOwnerProfile(updated)
                app.remoteRepository.refresh()
                if (showToastOnSuccess) {
                    Toast.makeText(app, "Connected to ${updated.serverBaseUrl}!", Toast.LENGTH_SHORT).show()
                }
                true
            },
            onFailure = { err ->
                Toast.makeText(app, "Could not connect: ${err.message}", Toast.LENGTH_LONG).show()
                false
            }
        )
    }

    var autoRegisterAttemptedKey by remember { mutableStateOf<String?>(null) }

    // Automatically register (if missing/expired token) & poll live alerts every 5s when
    // connected to parkping.propnexa.site so callbacks and chats arrive even without FCM.
    LaunchedEffect(profile.onboardingCompleted, isDemoMode, profile.ownerToken, profile.serverBaseUrl) {
        if (profile.onboardingCompleted && !isDemoMode) {
            app.updateCachedAuthState(profile.serverBaseUrl, profile.ownerToken, false)
            val attemptKey = "${profile.serverBaseUrl}|${profile.ownerToken}"
            suspend fun tryAutoRegister(): Boolean {
                if (autoRegisterAttemptedKey == attemptKey) return false
                autoRegisterAttemptedKey = attemptKey
                return connectToLiveServer(
                    name = profile.displayName,
                    serverUrl = profile.serverBaseUrl,
                    shareSettings = profile.defaultShareSettings,
                    markOnboardingDone = true,
                    showToastOnSuccess = false
                )
            }
            if (profile.ownerToken.isBlank()) {
                tryAutoRegister()
                return@LaunchedEffect
            }
            val initial = app.remoteRepository.refresh()
            if (initial.exceptionOrNull() is RemoteParkPingRepository.UnauthorizedException) {
                tryAutoRegister()
                return@LaunchedEffect
            }
            autoRegisterAttemptedKey = null
            while (isActive) {
                delay(5_000L)
                val poll = app.remoteRepository.refresh()
                if (poll.exceptionOrNull() is RemoteParkPingRepository.UnauthorizedException) {
                    tryAutoRegister()
                    return@LaunchedEffect
                }
            }
        }
    }

    if (!profile.onboardingCompleted) {
        OnboardingScreen(
            initialShareSettings = profile.defaultShareSettings,
            defaultServerUrl = profile.serverBaseUrl,
            onContinueDemo = { name, shareSettings ->
                scope.launch {
                    app.preferencesStore.updateOwnerProfile(
                        profile.copy(
                            displayName = name,
                            demoModeEnabled = true,
                            onboardingCompleted = true,
                            defaultShareSettings = shareSettings
                        )
                    )
                }
            },
            onConnectServer = { name, serverUrl, shareSettings ->
                scope.launch {
                    connectToLiveServer(name, serverUrl, shareSettings, markOnboardingDone = true)
                }
            }
        )
        return
    }

    // Full-screen overlay editors with system Back button / gesture support
    if (creatingVehicle || editingVehicleId != null) {
        val closeEditor = {
            creatingVehicle = false
            editingVehicleId = null
        }
        BackHandler(onBack = closeEditor)

        val existing = vehicles.firstOrNull { it.stickerId == editingVehicleId }
        EditVehicleScreen(
            existing = existing,
            defaultShareSettings = profile.defaultShareSettings,
            defaultOwnerName = profile.displayName,
            onBack = closeEditor,
            onSave = { updated ->
                scope.launch {
                    var result = repo.saveVehicle(updated)
                    // Self-heal missing or expired owner Bearer token in Live Mode
                    if (!isDemoMode && result.exceptionOrNull() is RemoteParkPingRepository.UnauthorizedException) {
                        val reconnected = connectToLiveServer(
                            name = updated.ownerDisplayName?.takeIf { it.isNotBlank() } ?: profile.displayName,
                            serverUrl = profile.serverBaseUrl,
                            shareSettings = profile.defaultShareSettings,
                            markOnboardingDone = true,
                            showToastOnSuccess = false
                        )
                        if (reconnected) {
                            result = app.remoteRepository.saveVehicle(updated)
                        }
                    }
                    result.onSuccess {
                        closeEditor()
                        Toast.makeText(app, "Saved ${updated.displayName}", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(app, "Save failed: ${err.message}", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDelete = existing?.let {
                { id ->
                    scope.launch {
                        repo.deleteVehicle(id)
                        editingVehicleId = null
                    }
                }
            }
        )
        return
    }

    val activeSession = openSessionId?.let { id -> sessions.firstOrNull { it.sessionId == id } }
    if (activeSession != null) {
        BackHandler { openSessionId = null }
        AlertChatScreen(
            session = activeSession,
            onBack = { openSessionId = null },
            onMarkRead = { scope.launch { repo.markSessionRead(activeSession.sessionId) } },
            onSendReply = { text -> scope.launch { repo.sendReply(activeSession.sessionId, text) } },
            onApproveCall = {
                scope.launch {
                    repo.decideCallRequest(activeSession.sessionId, approve = true, durationMinutes = 15)
                    repo.sendReply(activeSession.sessionId, "Approved! You can call or WhatsApp me for the next 15 minutes.")
                }
            },
            onDenyCall = {
                scope.launch {
                    repo.decideCallRequest(activeSession.sessionId, approve = false)
                    repo.sendReply(activeSession.sessionId, "Please use chat or leave a callback number here.")
                }
            },
            onBlock = {
                scope.launch {
                    repo.blockSession(activeSession.sessionId)
                    Toast.makeText(app, "Session blocked", Toast.LENGTH_SHORT).show()
                }
            }
        )
        return
    }

    // Pressing Back on a secondary tab returns to Vehicles instead of closing the app
    BackHandler(enabled = currentTab != AppTab.VEHICLES) {
        currentTab = AppTab.VEHICLES
    }

    val unreadCount = sessions.count { it.unread }

    Scaffold(
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                AppTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = { currentTab = tab },
                        icon = {
                            if (tab == AppTab.ALERTS && unreadCount > 0) {
                                BadgedBox(badge = { Badge { Text("$unreadCount") } }) {
                                    Icon(tab.icon, contentDescription = tab.label)
                                }
                            } else {
                                Icon(tab.icon, contentDescription = tab.label)
                            }
                        },
                        label = { Text(tab.label, fontSize = 11.sp) }
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (currentTab) {
                AppTab.VEHICLES -> VehiclesScreen(
                    vehicles = vehicles,
                    unreadAlertsCount = unreadCount,
                    isDemoMode = isDemoMode,
                    onAddVehicle = { creatingVehicle = true },
                    onEditVehicle = { editingVehicleId = it },
                    onOpenStudio = { id ->
                        studioStickerId = id
                        currentTab = AppTab.STUDIO
                    },
                    onToggleStatus = { id, status -> scope.launch { repo.setVehicleStatus(id, status) } },
                    onSimulateRing = { urgent -> triggerIncomingRing(urgent) },
                    onOpenAlerts = { currentTab = AppTab.ALERTS }
                )
                AppTab.ALERTS -> AlertsInboxScreen(
                    sessions = sessions,
                    onOpenSession = { openSessionId = it },
                    onSimulateAlert = { urgent -> triggerIncomingRing(urgent) },
                    onRefresh = {
                        scope.launch {
                            repo.refresh().onFailure { err ->
                                Toast.makeText(app, "Refresh failed: ${err.message}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                )
                AppTab.STUDIO -> StickerStudioScreen(
                    vehicles = vehicles,
                    selectedStickerId = studioStickerId,
                    baseUrl = profile.serverBaseUrl,
                    isDemoMode = isDemoMode,
                    onSelectSticker = { studioStickerId = it },
                    onStyleChanged = { id, style -> scope.launch { repo.updateStickerStyle(id, style) } },
                    onVehicleTypeChanged = { updated -> scope.launch { repo.saveVehicle(updated) } }
                )
                AppTab.SETTINGS -> ToneSettingsScreen(
                    toneSettings = toneSettings,
                    ownerProfile = profile,
                    onUpdateToneSettings = { next -> scope.launch { app.preferencesStore.updateToneSettings(next) } },
                    onUpdateServerUrl = { url ->
                        scope.launch {
                            app.updateCachedBaseUrl(url)
                            app.preferencesStore.setServerBaseUrl(url)
                            if (!profile.demoModeEnabled && profile.ownerToken.isNotBlank()) {
                                app.remoteRepository.refresh()
                            }
                            Toast.makeText(app, "Server URL saved", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onToggleDemoMode = { enableDemo ->
                        scope.launch {
                            if (enableDemo) {
                                app.updateCachedAuthState(profile.serverBaseUrl, profile.ownerToken, true)
                                app.preferencesStore.setDemoMode(true)
                                Toast.makeText(app, "Switched to Interactive Demo Mode", Toast.LENGTH_SHORT).show()
                            } else if (profile.ownerToken.isBlank()) {
                                connectToLiveServer(
                                    name = profile.displayName,
                                    serverUrl = profile.serverBaseUrl,
                                    shareSettings = profile.defaultShareSettings,
                                    markOnboardingDone = true
                                )
                            } else {
                                app.updateCachedAuthState(profile.serverBaseUrl, profile.ownerToken, false)
                                app.preferencesStore.setDemoMode(false)
                                app.remoteRepository.refresh().onSuccess {
                                    Toast.makeText(app, "Live Mode active!", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(app, "Live sync failed: ${err.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    },
                    onTestIncomingRing = { urgent -> triggerIncomingRing(urgent) }
                )
            }
        }
    }
}
