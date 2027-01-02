package com.parkping.app

import android.app.Application
import com.parkping.app.data.LocalDemoRepository
import com.parkping.app.data.ParkPingConstants
import com.parkping.app.data.ParkPingRepository
import com.parkping.app.data.PreferencesStore
import com.parkping.app.data.RemoteParkPingRepository
import com.parkping.app.notifications.NotificationChannels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ParkPingApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var preferencesStore: PreferencesStore
        private set

    lateinit var demoRepository: LocalDemoRepository
        private set

    lateinit var remoteRepository: RemoteParkPingRepository
        private set

    private val _isDemoMode = MutableStateFlow(true)
    val isDemoMode = _isDemoMode.asStateFlow()

    val activeRepository: ParkPingRepository
        get() = if (_isDemoMode.value) demoRepository else remoteRepository

    @Volatile
    private var cachedBaseUrl: String = ParkPingConstants.DEFAULT_SERVER_BASE_URL

    @Volatile
    private var cachedToken: String = ""

    fun updateCachedBaseUrl(url: String) {
        cachedBaseUrl = com.parkping.app.data.PhoneUtils.validateSafeHttpBaseUrl(url)
    }

    fun updateCachedAuthState(baseUrl: String, token: String, demoMode: Boolean) {
        cachedBaseUrl = com.parkping.app.data.PhoneUtils.validateSafeHttpBaseUrl(baseUrl)
        cachedToken = token
        _isDemoMode.value = demoMode
    }

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.ensureCreated(this)

        preferencesStore = PreferencesStore(this)
        demoRepository = LocalDemoRepository()
        remoteRepository = RemoteParkPingRepository(
            baseUrlProvider = { cachedBaseUrl },
            tokenProvider = { cachedToken }
        )

        appScope.launch {
            preferencesStore.ownerProfileFlow.collect { profile ->
                cachedBaseUrl = profile.serverBaseUrl
                cachedToken = profile.ownerToken
                _isDemoMode.value = profile.demoModeEnabled
            }
        }
    }
}
