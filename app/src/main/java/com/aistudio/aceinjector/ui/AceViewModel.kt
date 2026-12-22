package com.aistudio.aceinjector.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.TrafficStats
import android.net.Uri
import android.os.Process
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aistudio.aceinjector.ads.AdRuntimeState
import com.aistudio.aceinjector.ads.UnityAdsManager
import com.aistudio.aceinjector.data.core.HostProbe
import com.aistudio.aceinjector.data.core.NetworkInspector
import com.aistudio.aceinjector.data.core.V2RayLinkParser
import com.aistudio.aceinjector.data.model.AccountProfile
import com.aistudio.aceinjector.data.model.ChatMessage
import com.aistudio.aceinjector.data.model.CommunityPost
import com.aistudio.aceinjector.data.model.ConnectSchedule
import com.aistudio.aceinjector.data.model.ConnectionState
import com.aistudio.aceinjector.data.model.DeviceInfo
import com.aistudio.aceinjector.data.model.DnsPreset
import com.aistudio.aceinjector.data.model.LogEntry
import com.aistudio.aceinjector.data.model.LogLevel
import com.aistudio.aceinjector.data.model.NotificationItem
import com.aistudio.aceinjector.data.model.ServerEntry
import com.aistudio.aceinjector.data.model.ServerUsage
import com.aistudio.aceinjector.data.model.TunnelMethod
import com.aistudio.aceinjector.data.model.UsageDay
import com.aistudio.aceinjector.data.model.V2RayProfile
import com.aistudio.aceinjector.data.remote.SupabaseClient
import com.aistudio.aceinjector.data.storage.AcePreferences
import com.aistudio.aceinjector.data.storage.AppSettingsSnapshot
import com.aistudio.aceinjector.data.storage.UsageStore
import com.aistudio.aceinjector.service.AceVpnService
import com.aistudio.aceinjector.service.NotificationHelper
import com.aistudio.aceinjector.ui.theme.AccentOption
import com.aistudio.aceinjector.ui.theme.AppFontOption
import com.aistudio.aceinjector.ui.theme.NightModeOption
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class TrafficState(
    val downBytes: Long = 0L,
    val upBytes: Long = 0L,
    val downSpeedBps: Long = 0L,
    val upSpeedBps: Long = 0L,
    val sessionDurationMs: Long = 0L
)

data class AceUiState(
    val settings: AppSettingsSnapshot = AppSettingsSnapshot(),
    val account: AccountProfile = AccountProfile(),
    val network: NetworkInspector.Snapshot = NetworkInspector.Snapshot("Checking…", "—", "Checking", false, false),
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val traffic: TrafficState = TrafficState(),
    val logs: List<LogEntry> = emptyList(),
    val servers: List<ServerEntry> = emptyList(),
    val serversOffline: Boolean = false,
    val serversLoading: Boolean = false,
    val serversError: String? = null,
    val v2rayProfiles: List<V2RayProfile> = emptyList(),
    val dnsPresets: List<DnsPreset> = emptyList(),
    val dnsLoading: Boolean = false,
    val notifications: List<NotificationItem> = emptyList(),
    val notifsLoading: Boolean = false,
    val communityPosts: List<CommunityPost> = emptyList(),
    val communityLoading: Boolean = false,
    val communityCategory: String = "",
    val devices: List<DeviceInfo> = emptyList(),
    val schedules: List<ConnectSchedule> = emptyList(),
    val usageDays: List<UsageDay> = emptyList(),
    val usageServers: List<ServerUsage> = emptyList(),
    val hostResult: HostProbe.Result? = null,
    val hostChecking: Boolean = false,
    val chatMessages: List<ChatMessage> = emptyList(),
    val chatStreaming: Boolean = false,
    val supabaseConfigured: Boolean = false,
    val adState: AdRuntimeState = AdRuntimeState(),
    val showAdConsentDialog: Boolean = false,
    val rewardedCooldownRemainingSec: Int = 0
)

class AceViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = AcePreferences(application)
    private val usageStore = UsageStore(application)
    private val supabase = SupabaseClient(prefs)
    private val logSeq = AtomicLong(1L)
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val _state = MutableStateFlow(
        AceUiState(
            settings = prefs.loadSettings(),
            account = prefs.loadAccount(),
            network = NetworkInspector.read(application),
            v2rayProfiles = prefs.loadV2RayProfiles(),
            schedules = prefs.loadSchedules(),
            usageDays = usageStore.loadDays(),
            usageServers = usageStore.loadServers(),
            supabaseConfigured = supabase.isConfigured
        )
    )
    val state: StateFlow<AceUiState> = _state.asStateFlow()

    private val _toast = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toast: SharedFlow<String> = _toast.asSharedFlow()

    private var sessionJob: Job? = null
    private var cooldownJob: Job? = null
    private var warned5 = false
    private var warned2 = false
    private var sessionStartMs = 0L
    private var sessionRxBase = 0L
    private var sessionTxBase = 0L

    init {
        prefs.migrateFreeLimitIfNeeded()
        _state.update { it.copy(settings = prefs.loadSettings()) }
        addLog(LogLevel.INFO, "ACE Injector v14 initialized")
        if (!supabase.isConfigured) {
            addLog(LogLevel.WARNING, "Supabase keys not set in Secrets — online sync disabled")
        }
        val cached = prefs.loadOfflineServers()
        if (cached.isNotEmpty()) {
            _state.update { it.copy(servers = cached, serversOffline = true) }
        }
        refreshNetwork()
        viewModelScope.launch {
            UnityAdsManager.state.collect { ads ->
                _state.update { it.copy(adState = ads) }
            }
        }
        val initialSettings = _state.value.settings
        val initialAccount = _state.value.account
        if (initialSettings.onboarded && !initialAccount.isPremium) {
            if (initialSettings.adConsentDecided) {
                UnityAdsManager.initialize(getApplication(), initialSettings.adConsentGranted) { msg ->
                    addLog(LogLevel.INFO, msg)
                }
            } else {
                _state.update { it.copy(showAdConsentDialog = true) }
            }
        }
        startCooldownTickerIfNeeded()
    }

    private fun startCooldownTickerIfNeeded() {
        cooldownJob?.cancel()
        val until = prefs.loadSettings().rewardedCooldownUntilMs
        if (until <= System.currentTimeMillis()) {
            _state.update { it.copy(rewardedCooldownRemainingSec = 0) }
            return
        }
        cooldownJob = viewModelScope.launch {
            while (true) {
                val remMs = until - System.currentTimeMillis()
                if (remMs <= 0L) {
                    _state.update { it.copy(rewardedCooldownRemainingSec = 0) }
                    break
                }
                val remSec = ((remMs + 999L) / 1000L).toInt()
                _state.update { it.copy(rewardedCooldownRemainingSec = remSec) }
                delay(500L)
            }
        }
    }

    private fun triggerRewardedCooldown() {
        val until = System.currentTimeMillis() + AppSettingsSnapshot.AD_COOLDOWN_MS
        prefs.update { putLong("rewarded_cooldown_until_ms", until) }
        syncPrefsState()
        startCooldownTickerIfNeeded()
    }

    fun openAdConsentDialog() {
        _state.update { it.copy(showAdConsentDialog = true) }
    }

    fun saveAdConsent(granted: Boolean) {
        prefs.update {
            putBoolean("ad_consent_decided", true)
            putBoolean("ad_consent_granted", granted)
        }
        _state.update { it.copy(showAdConsentDialog = false) }
        syncPrefsState()
        UnityAdsManager.initialize(getApplication(), granted) { msg ->
            addLog(LogLevel.INFO, msg)
        }
        emitToast(if (granted) "Personalized ads enabled" else "Contextual ads enabled")
    }

    fun showRewardedAd(activity: Activity) {
        if (_state.value.account.isPremium) {
            emitToast("ACE Premium already includes unlimited time.")
            return
        }
        val remSec = _state.value.rewardedCooldownRemainingSec
        if (remSec > 0) {
            emitToast("Please wait ${remSec}s before watching another ad.")
            return
        }
        if (!_state.value.adState.initialized) {
            if (!_state.value.settings.adConsentDecided) {
                _state.update { it.copy(showAdConsentDialog = true) }
                return
            }
            UnityAdsManager.initialize(getApplication(), _state.value.settings.adConsentGranted) { msg ->
                addLog(LogLevel.INFO, msg)
            }
        }
        UnityAdsManager.showRewarded(
            activity = activity,
            onRewardEarned = {
                val next = _state.value.settings.remainingFreeMs + AppSettingsSnapshot.REWARD_MS
                prefs.update { putLong("remaining_free_ms", next) }
                warned5 = false
                warned2 = false
                syncPrefsState()
                addLog(LogLevel.SUCCESS, "Rewarded video completed: +30 minutes added")
                emitToast("+30 minutes of free VPN time added!")
            },
            onAdClosed = {
                triggerRewardedCooldown()
            },
            onMessage = { msg ->
                addLog(LogLevel.INFO, msg)
                emitToast(msg)
            }
        )
    }

    fun emitToast(message: String) {
        _toast.tryEmit(message)
    }

    fun refreshNetwork() {
        val snap = NetworkInspector.read(getApplication())
        _state.update { it.copy(network = snap) }
    }

    fun completeOnboarding(asGuest: Boolean) {
        prefs.update {
            putBoolean("onboarded", true)
            if (asGuest) putBoolean("is_guest", true)
        }
        syncPrefsState()
        if (!_state.value.account.isPremium && !_state.value.settings.adConsentDecided) {
            _state.update { it.copy(showAdConsentDialog = true) }
        }
    }

    fun syncPrefsState() {
        _state.update {
            it.copy(
                settings = prefs.loadSettings(),
                account = prefs.loadAccount(),
                schedules = prefs.loadSchedules(),
                v2rayProfiles = prefs.loadV2RayProfiles(),
                usageDays = usageStore.loadDays(),
                usageServers = usageStore.loadServers()
            )
        }
    }

    fun addLog(level: LogLevel, rawMessage: String) {
        val msg = if (_state.value.settings.redactLogs) {
            NetworkInspector.redactSecrets(rawMessage)
        } else rawMessage
        val entry = LogEntry(
            id = logSeq.getAndIncrement(),
            timestamp = timeFmt.format(Date()),
            level = level,
            message = msg
        )
        _state.update { st ->
            st.copy(logs = (st.logs + entry).takeLast(300))
        }
    }

    fun clearLogs() {
        _state.update { it.copy(logs = emptyList()) }
        addLog(LogLevel.INFO, "Logs cleared")
    }

    // ---- Tunnel lifecycle (clean state machine + TrafficStats + free timer) ----
    fun canConnect(): Boolean {
        val st = _state.value
        return st.account.isPremium || st.settings.remainingFreeMs > 0L
    }

    fun startConnection() {
        val st = _state.value
        if (st.connectionState.isActive) return
        if (!canConnect()) {
            emitToast("Free connection time finished. Go unlimited with ACE Premium.")
            addLog(LogLevel.WARNING, "Connect blocked: free time limit reached")
            return
        }
        val exp = st.settings.configExpiryMs
        if (exp > 0L && exp <= System.currentTimeMillis()) {
            emitToast("Active config has expired.")
            addLog(LogLevel.ERROR, "Connect blocked: config expired")
            return
        }
        if (st.settings.autoClearLogs) {
            _state.update { it.copy(logs = emptyList()) }
        }
        addLog(LogLevel.INFO, "Starting ${st.settings.tunnelMethod.title} tunnel…")
        _state.update { it.copy(connectionState = ConnectionState.CONNECTING) }
        sessionJob?.cancel()
        sessionJob = viewModelScope.launch {
            delay(550)
            _state.update { it.copy(connectionState = ConnectionState.AUTHENTICATING) }
            addLog(
                LogLevel.INFO,
                "Active target: ${st.settings.activeServerName.ifBlank { st.settings.sshHost.ifBlank { "Manual config" } }}"
            )
            delay(650)
            val uid = Process.myUid()
            sessionStartMs = System.currentTimeMillis()
            sessionRxBase = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
            sessionTxBase = TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
            var lastRx = sessionRxBase
            var lastTx = sessionTxBase
            _state.update {
                it.copy(
                    connectionState = ConnectionState.CONNECTED,
                    traffic = TrafficState()
                )
            }
            addLog(LogLevel.SUCCESS, "Session active (${st.settings.tunnelMethod.title})")
            emitToast("Session started (${st.settings.tunnelMethod.shortLabel})")

            while (true) {
                delay(1000)
                val now = System.currentTimeMillis()
                val elapsed = now - sessionStartMs
                val rxNow = TrafficStats.getUidRxBytes(uid).coerceAtLeast(sessionRxBase)
                val txNow = TrafficStats.getUidTxBytes(uid).coerceAtLeast(sessionTxBase)
                val rxDelta = (rxNow - lastRx).coerceAtLeast(0L)
                val txDelta = (txNow - lastTx).coerceAtLeast(0L)
                lastRx = rxNow
                lastTx = txNow

                val isPrem = _state.value.account.isPremium
                var remaining = _state.value.settings.remainingFreeMs
                if (!isPrem) {
                    remaining = (remaining - 1000L).coerceAtLeast(0L)
                    prefs.update { putLong("remaining_free_ms", remaining) }
                    checkTimeAlerts(remaining)
                }

                _state.update { current ->
                    current.copy(
                        settings = current.settings.copy(remainingFreeMs = remaining),
                        traffic = TrafficState(
                            downBytes = rxNow - sessionRxBase,
                            upBytes = txNow - sessionTxBase,
                            downSpeedBps = rxDelta,
                            upSpeedBps = txDelta,
                            sessionDurationMs = elapsed
                        )
                    )
                }
                if (!isPrem && remaining <= 0L) {
                    stopConnection("Free connection time reached 0")
                    break
                }
            }
        }
    }

    private fun checkTimeAlerts(remainingMs: Long) {
        val ctx = getApplication<Application>()
        if (remainingMs <= 0L) {
            NotificationHelper.postAlert(ctx, 3001, "Free time finished", "Watch a short video or upgrade to stay connected.")
        } else if (remainingMs <= 2L * 60_000L && !warned2) {
            warned2 = true
            NotificationHelper.postAlert(ctx, 3002, "2 minutes of free time left", "Watch a video for +30 minutes or upgrade.")
        } else if (remainingMs <= 5L * 60_000L && !warned5) {
            warned5 = true
            NotificationHelper.postAlert(ctx, 3003, "5 minutes of free time left", "ACE Premium removes the free timer.")
        }
    }

    fun stopConnection(reason: String? = null) {
        sessionJob?.cancel()
        sessionJob = null
        val prevTraffic = _state.value.traffic
        val serverName = _state.value.settings.activeServerName
        if (_state.value.connectionState == ConnectionState.DISCONNECTED) return
        _state.update { it.copy(connectionState = ConnectionState.STOPPING) }
        runCatching {
            val stopIntent = Intent(getApplication(), AceVpnService::class.java).apply {
                action = AceVpnService.ACTION_STOP
            }
            getApplication<Application>().stopService(stopIntent)
        }
        usageStore.recordSession(
            serverName = serverName.ifBlank { _state.value.settings.tunnelMethod.shortLabel },
            rxBytes = prevTraffic.downBytes,
            txBytes = prevTraffic.upBytes,
            durationMs = prevTraffic.sessionDurationMs
        )
        _state.update {
            it.copy(
                connectionState = ConnectionState.DISCONNECTED,
                traffic = TrafficState(),
                usageDays = usageStore.loadDays(),
                usageServers = usageStore.loadServers()
            )
        }
        addLog(LogLevel.INFO, reason ?: "Tunnel disconnected")
    }

    // ---- Tunnel & main config edits ----
    fun updateTunnelMethod(method: TunnelMethod) {
        prefs.update { putInt("tunnel_method", method.id) }
        syncPrefsState()
        addLog(LogLevel.INFO, "Tunnel method set to ${method.title}")
    }

    fun updatePayload(payload: String) {
        prefs.update { putString("payload", payload) }
        syncPrefsState()
    }

    fun setCustomPayload(enabled: Boolean) {
        prefs.update { putBoolean("custom_payload", enabled) }
        syncPrefsState()
    }

    fun updateProxy(host: String, port: Int) {
        prefs.update {
            putString("proxy_host", host.trim())
            putInt("proxy_port", port.coerceIn(1, 65535))
        }
        syncPrefsState()
    }

    fun updateSni(sni: String) {
        prefs.update { putString("sni_host", sni.trim()) }
        syncPrefsState()
    }

    fun updateSshCredentials(host: String, port: Int, user: String, pass: String) {
        prefs.update {
            putString("ssh_host", host.trim())
            putInt("ssh_port", port.coerceIn(1, 65535))
            putString("ssh_user", user.trim())
        }
        prefs.setSshPassword(pass)
        syncPrefsState()
    }

    fun updateExtraMethodParams(udpgw: String, hy2: String, dnsSrv: String, dnsPub: String, dnsNs: String) {
        prefs.update {
            putString("udpgw_addr", udpgw.trim())
            putString("hy2_endpoint", hy2.trim())
            putString("slowdns_server", dnsSrv.trim())
            putString("slowdns_pubkey", dnsPub.trim())
            putString("slowdns_ns", dnsNs.trim())
        }
        syncPrefsState()
    }

    // ---- Servers ----
    fun refreshServers() {
        viewModelScope.launch {
            _state.update { it.copy(serversLoading = true, serversError = null) }
            val result = supabase.fetchServers()
            if (result.isSuccess) {
                val list = result.getOrThrow()
                _state.update { it.copy(servers = list, serversOffline = false, serversLoading = false) }
                probeServerLatencies(list)
            } else {
                val cached = prefs.loadOfflineServers()
                _state.update {
                    it.copy(
                        servers = cached,
                        serversOffline = true,
                        serversLoading = false,
                        serversError = if (cached.isEmpty()) result.exceptionOrNull()?.message ?: "Offline" else null
                    )
                }
            }
        }
    }

    private fun probeServerLatencies(list: List<ServerEntry>) {
        viewModelScope.launch {
            list.filter { !it.isV2Ray && it.status != "maintenance" && it.host.isNotBlank() }.forEach { s ->
                val ms = HostProbe.tcpPing(s.host, s.port)
                _state.update { st ->
                    st.copy(servers = st.servers.map { if (it.id == s.id) it.copy(latencyMs = ms) else it })
                }
            }
        }
    }

    fun applyServer(server: ServerEntry): Boolean {
        if (_state.value.connectionState.isActive) {
            emitToast("Disconnect first to change the server")
            return false
        }
        if (server.isPremium && !_state.value.account.isPremium) {
            emitToast("Premium server — upgrade to ACE Premium")
            return false
        }
        prefs.applyServer(server)
        syncPrefsState()
        addLog(LogLevel.SUCCESS, "Applied server: ${server.name}")
        emitToast("Server applied: ${server.name}")
        return true
    }

    fun toggleFavourite(serverId: String) {
        val current = _state.value.settings.favourites.toMutableSet()
        if (serverId in current) {
            current.remove(serverId)
            emitToast("Removed from favourites")
        } else {
            if (!_state.value.account.isPremium && current.size >= 1) {
                emitToast("Free plan keeps 1 favourite — Premium unlocks unlimited")
                return
            }
            current.add(serverId)
            emitToast("Added to favourites")
        }
        prefs.update { putStringSet("fav_servers", current) }
        syncPrefsState()
    }

    // ---- V2Ray Profiles ----
    fun saveV2RayProfile(profile: V2RayProfile) {
        val normalized = if (profile.locked) profile else profile.copy(
            configJson = profile.configJson.ifBlank { V2RayLinkParser.buildConfigJson(profile) }
        )
        val current = prefs.loadV2RayProfiles().toMutableList()
        val idx = current.indexOfFirst { it.id == normalized.id }
        if (idx >= 0) current[idx] = normalized else current.add(0, normalized)
        prefs.saveV2RayProfiles(current)
        syncPrefsState()
        emitToast("Profile saved: ${normalized.name.ifBlank { normalized.badge }}")
    }

    fun deleteV2RayProfile(id: String) {
        val updated = prefs.loadV2RayProfiles().filterNot { it.id == id }
        prefs.saveV2RayProfiles(updated)
        if (_state.value.settings.activeV2RayId == id) {
            prefs.update { remove("active_v2ray_id") }
        }
        syncPrefsState()
        emitToast("Profile deleted")
    }

    fun selectV2RayProfile(profile: V2RayProfile) {
        prefs.update {
            putString("active_v2ray_id", profile.id)
            putString("current_server_name", profile.name.ifBlank { profile.badge })
            putInt("tunnel_method", TunnelMethod.V2RAY.id)
        }
        syncPrefsState()
        addLog(LogLevel.INFO, "Selected V2Ray profile: ${profile.name}")
        emitToast("Selected ${profile.name.ifBlank { profile.badge }}")
    }

    fun importV2RayText(rawText: String): String {
        val trimmed = rawText.trim()
        if (trimmed.startsWith("{")) {
            val res = prefs.importConfigJson(trimmed)
            syncPrefsState()
            return res.fold({ "Imported $it" }, { it.message ?: "Invalid JSON config" })
        }
        val links = V2RayLinkParser.linksFromSubscription(trimmed)
        if (links.isEmpty()) {
            return runCatching {
                val p = V2RayLinkParser.parse(trimmed)
                saveV2RayProfile(p)
                "Imported 1 profile (${p.badge})"
            }.getOrElse { it.message ?: "No valid share links found" }
        }
        var ok = 0
        links.forEach { link ->
            runCatching { V2RayLinkParser.parse(link) }.onSuccess {
                saveV2RayProfile(it)
                ok++
            }
        }
        return if (ok > 0) "Imported $ok profile(s)" else "Failed to parse share links"
    }

    // ---- Host Checker ----
    fun runHostCheck(host: String, method: String, proxyText: String, direct: Boolean) {
        if (host.isBlank()) {
            emitToast("Enter a host or URL first")
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(hostChecking = true) }
            val result = HostProbe.checkHttp(host, method, proxyText, direct)
            _state.update { it.copy(hostResult = result, hostChecking = false) }
        }
    }

    // ---- ASPIRE AI (Premium feature) ----
    fun sendChat(prompt: String) {
        if (!_state.value.account.isPremium) {
            emitToast("ASPIRE AI requires ACE Premium.")
            return
        }
        val trimmed = prompt.trim()
        if (trimmed.isBlank() || _state.value.chatStreaming) return
        val userMsg = ChatMessage(isUser = true, text = trimmed)
        val assistantMsg = ChatMessage(isUser = false, text = "Thinking…")
        _state.update {
            it.copy(
                chatMessages = it.chatMessages + userMsg + assistantMsg,
                chatStreaming = true
            )
        }
        viewModelScope.launch {
            val res = supabase.streamAspireAi(trimmed) { partial ->
                _state.update { st ->
                    val updated = st.chatMessages.map { m ->
                        if (m.id == assistantMsg.id) m.copy(text = partial) else m
                    }
                    st.copy(chatMessages = updated)
                }
            }
            if (res.isFailure) {
                val err = res.exceptionOrNull()?.message ?: "Could not reach ASPIRE AI"
                _state.update { st ->
                    st.copy(
                        chatMessages = st.chatMessages.map { m ->
                            if (m.id == assistantMsg.id) m.copy(text = "Error: $err") else m
                        },
                        chatStreaming = false
                    )
                }
            } else {
                _state.update { it.copy(chatStreaming = false) }
            }
        }
    }

    // ---- DNS Presets ----
    fun refreshDnsPresets() {
        viewModelScope.launch {
            _state.update { it.copy(dnsLoading = true) }
            val res = supabase.fetchDnsPresets()
            _state.update {
                it.copy(
                    dnsPresets = res.getOrDefault(emptyList()),
                    dnsLoading = false
                )
            }
        }
    }

    fun applyDns(primary: String, secondary: String) {
        if (!_state.value.account.isPremium) {
            emitToast("Custom DNS presets require ACE Premium.")
            return
        }
        prefs.update {
            putString("dns_primary", primary.trim())
            putString("dns_secondary", secondary.trim())
        }
        syncPrefsState()
        emitToast("DNS applied — reconnect to activate")
    }

    // ---- Notifications ----
    fun refreshNotifications() {
        viewModelScope.launch {
            _state.update { it.copy(notifsLoading = true) }
            val res = supabase.fetchNotifications()
            _state.update {
                it.copy(
                    notifications = res.getOrDefault(emptyList()),
                    notifsLoading = false
                )
            }
        }
    }

    fun markNotifRead(id: String) {
        prefs.markNotifRead(id)
        _state.update { st ->
            st.copy(notifications = st.notifications.map { if (it.id == id) it.copy(isRead = true) else it })
        }
    }

    fun markAllNotifsRead() {
        val ids = _state.value.notifications.map { it.id }
        prefs.markAllNotifsRead(ids)
        _state.update { st ->
            st.copy(notifications = st.notifications.map { it.copy(isRead = true) })
        }
        emitToast("All caught up")
    }

    fun hideNotif(id: String) {
        prefs.hideNotif(id)
        _state.update { st -> st.copy(notifications = st.notifications.filterNot { it.id == id }) }
    }

    fun clearAllNotifs() {
        prefs.hideAllNotifs(_state.value.notifications.map { it.id })
        _state.update { it.copy(notifications = emptyList()) }
    }

    // ---- Community ----
    fun refreshCommunity(category: String = _state.value.communityCategory) {
        viewModelScope.launch {
            _state.update { it.copy(communityLoading = true, communityCategory = category) }
            val res = supabase.fetchCommunityFeed(category.takeIf { it.isNotBlank() })
            _state.update {
                it.copy(
                    communityPosts = res.getOrDefault(emptyList()),
                    communityLoading = false
                )
            }
        }
    }

    fun postCommunity(category: String, message: String) {
        viewModelScope.launch {
            val res = supabase.postCommunityFeedback(category, message)
            if (res.isSuccess) {
                emitToast("Posted — thanks for helping ACE improve")
                refreshCommunity()
            } else {
                emitToast(res.exceptionOrNull()?.message ?: "Could not post")
            }
        }
    }

    fun voteCommunity(postId: Long, vote: Int) {
        _state.update { st ->
            st.copy(
                communityPosts = st.communityPosts.map { p ->
                    if (p.id != postId) p else {
                        val deltaHelp = (if (vote == 1) 1 else 0) - (if (p.myVote == 1) 1 else 0)
                        val deltaNot = (if (vote == -1) 1 else 0) - (if (p.myVote == -1) 1 else 0)
                        p.copy(
                            myVote = if (p.myVote == vote) 0 else vote,
                            helpfulCount = (p.helpfulCount + deltaHelp).coerceAtLeast(0),
                            notHelpfulCount = (p.notHelpfulCount + deltaNot).coerceAtLeast(0)
                        )
                    }
                }
            )
        }
        viewModelScope.launch {
            supabase.voteFeedback(postId, vote)
        }
    }

    // ---- Account & OAuth ----
    fun googleAuthUrl(): String? = supabase.buildGoogleAuthUrl()

    fun handleOAuthCallback(uri: Uri) {
        viewModelScope.launch {
            val res = supabase.completeOAuthCallback(uri)
            syncPrefsState()
            emitToast(res.getOrElse { it.message ?: "Sign-in failed" })
        }
    }

    fun refreshPlan() {
        viewModelScope.launch {
            val res = supabase.refreshPlan()
            syncPrefsState()
            if (res.isSuccess) {
                val (plan, _) = res.getOrThrow()
                emitToast(if (plan == "premium") "Premium activated" else "Plan up to date")
            } else {
                emitToast(res.exceptionOrNull()?.message ?: "Couldn't check your plan")
            }
        }
    }

    fun redeemCode(code: String) {
        viewModelScope.launch {
            val res = supabase.redeemCode(code)
            syncPrefsState()
            emitToast(res.getOrElse { it.message ?: "Redeem failed" })
        }
    }

    fun logout() {
        prefs.logout()
        syncPrefsState()
        emitToast("Signed out")
    }

    fun refreshDevices() {
        viewModelScope.launch {
            val res = supabase.fetchDevices()
            if (res.isSuccess) {
                _state.update { it.copy(devices = res.getOrThrow()) }
            }
        }
    }

    // ---- Appearance & Settings (Premium gates enforced) ----
    private fun requirePremium(featureName: String): Boolean {
        if (_state.value.account.isPremium) return true
        emitToast("$featureName is an ACE Premium feature.")
        return false
    }

    fun setNightMode(option: NightModeOption) {
        prefs.update { putString("mode_night", option.key) }
        syncPrefsState()
    }

    fun setAmoled(enabled: Boolean) {
        if (enabled && !requirePremium("AMOLED pure black theme")) return
        prefs.update { putBoolean("theme_amoled", enabled) }
        syncPrefsState()
    }

    fun setAccent(option: AccentOption) {
        if (option != AccentOption.DEFAULT && !requirePremium("Custom accent colors")) return
        prefs.update { putInt("theme_accent_index", option.index) }
        syncPrefsState()
    }

    fun setFont(option: AppFontOption) {
        if (option != AppFontOption.DEFAULT && !requirePremium("Custom app fonts")) return
        prefs.update { putString("app_font", option.key) }
        syncPrefsState()
    }

    fun setNotifSound(key: String) {
        if (key != "chime" && !requirePremium("Custom notification sounds")) return
        prefs.update { putString("notif_sound", key) }
        syncPrefsState()
        NotificationHelper.previewSound(getApplication(), key)
    }

    private val premiumBoolKeys = setOf(
        "udp_forward", "dns_forward", "data_compression", "auto_ping",
        "kill_switch", "auto_reconnect", "auto_connect_launch", "network_auto_pick",
        "app_lock", "hide_recents"
    )

    fun updateBoolPref(key: String, value: Boolean) {
        if (key in premiumBoolKeys && value && !requirePremium("This advanced setting")) return
        prefs.update { putBoolean(key, value) }
        syncPrefsState()
    }

    fun updateIntPref(key: String, value: Int) {
        val isPrem = _state.value.account.isPremium
        if (key == "retry_count" && value > 3 && !isPrem) {
            emitToast("Free plan supports up to 3 retries — upgrade for up to 10.")
            prefs.update { putInt(key, 3) }
            syncPrefsState()
            return
        }
        if (key in setOf("buffer_send_kb", "buffer_recv_kb", "daily_alert_mb", "monthly_alert_gb") && !requirePremium("Advanced tuning & alerts")) {
            return
        }
        prefs.update { putInt(key, value) }
        syncPrefsState()
    }

    fun updateStringPref(key: String, value: String) {
        prefs.update { putString(key, value) }
        syncPrefsState()
    }

    fun updateSplitTunnel(bypass: Boolean, packages: Set<String>) {
        if (!requirePremium("Split tunneling")) return
        prefs.update {
            putBoolean("split_bypass_mode", bypass)
            putStringSet("split_apps", packages)
        }
        syncPrefsState()
        emitToast("Split tunneling saved — reconnect to apply")
    }

    fun addSchedule(schedule: ConnectSchedule) {
        if (!requirePremium("Scheduled connects")) return
        val list = prefs.loadSchedules().toMutableList()
        if (list.size >= 5) {
            emitToast("You can store up to 5 schedules")
            return
        }
        list.add(schedule)
        prefs.saveSchedules(list)
        syncPrefsState()
        emitToast("Schedule saved")
    }

    fun toggleSchedule(id: String, enabled: Boolean) {
        if (enabled && !requirePremium("Scheduled connects")) return
        val list = prefs.loadSchedules().map { if (it.id == id) it.copy(enabled = enabled) else it }
        prefs.saveSchedules(list)
        syncPrefsState()
    }

    fun deleteSchedule(id: String) {
        prefs.saveSchedules(prefs.loadSchedules().filterNot { it.id == id })
        syncPrefsState()
        emitToast("Schedule removed")
    }

    fun clearUsageHistory() {
        usageStore.clearAll()
        syncPrefsState()
        emitToast("Usage history cleared")
    }

    fun exportConfigJson(): String = prefs.exportConfigJson()

    fun importConfigJson(raw: String) {
        val res = prefs.importConfigJson(raw)
        syncPrefsState()
        emitToast(res.fold({ "Imported config: $it" }, { it.message ?: "Invalid config file" }))
    }

    fun resetAllSettings() {
        prefs.resetDefaults()
        syncPrefsState()
        emitToast("Settings restored to defaults")
    }
}
