package vpn.aceinjector.pro.by.toxicdeemodder.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.net.Uri
import vpn.aceinjector.pro.by.toxicdeemodder.ads.AdRuntimeState
import vpn.aceinjector.pro.by.toxicdeemodder.ads.UnityAdsManager
import vpn.aceinjector.pro.by.toxicdeemodder.data.core.AceConfigCodec
import vpn.aceinjector.pro.by.toxicdeemodder.data.core.HostProbe
import vpn.aceinjector.pro.by.toxicdeemodder.data.core.NetworkInspector
import vpn.aceinjector.pro.by.toxicdeemodder.data.core.RealEngineBridge
import vpn.aceinjector.pro.by.toxicdeemodder.data.core.V2RayLinkParser
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.ExportConfigOptions
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.AccountProfile
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.Announcement
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ChatMessage
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.CommunityPost
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ConnectSchedule
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ConnectionState
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.DeviceInfo
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.DnsPreset
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.LogEntry
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.LogLevel
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.NotificationItem
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ServerEntry
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ServerUsage
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.TunnelMethod
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.UsageDay
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.V2RayProfile
import vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager
import vpn.aceinjector.pro.by.toxicdeemodder.data.remote.SupabaseClient
import vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AcePreferences
import vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AppSettingsSnapshot
import vpn.aceinjector.pro.by.toxicdeemodder.data.storage.UsageStore
import vpn.aceinjector.pro.by.toxicdeemodder.service.NotificationHelper
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AccentOption
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AppFontOption
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.NightModeOption
import vpn.aceinjector.pro.by.toxicdeemodder.util.AppIconHelper
import vpn.aceinjector.pro.by.toxicdeemodder.util.AppIconOption
import vpn.aceinjector.pro.by.toxicdeemodder.util.DeviceAlertEvaluator
import com.nusantara.injector.account.AccountManager
import com.nusantara.injector.account.ConnectionTimeManager
import com.nusantara.injector.adapter.LogsAdapter
import com.nusantara.injector.util.NotificationPollService
import com.nusantara.injector.util.TrafficMonitor
import com.nusantara.mdevz.logger.ConnectionStatus
import com.nusantara.mdevz.logger.LogItem
import com.nusantara.mdevz.logger.SkStatus
import androidx.work.WorkInfo
import androidx.work.WorkManager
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
    val rewardedCooldownRemainingSec: Int = 0,
    val showSshRequiredDialog: Boolean = false,
    val pendingImportRaw: String? = null,
    val pendingImportError: String? = null,
    val pendingConfigMessage: Pair<String, String>? = null,
    val versionInfo: SupabaseClient.AppVersionInfo? = null,
    val versionChecking: Boolean = false,
    val versionStatusText: String? = null,
    val updateDismissedOptional: Boolean = false,
    val serverPickerUnlocked: Boolean = false,
    val savedOfflineTweaks: List<ServerEntry> = emptyList(),
    val walkthroughReplayTick: Int = 0,
    val activeAnnouncement: Announcement? = null,
    val pendingNewDeviceAlert: DeviceInfo? = null,
    val showDeviceRemovedDialog: Boolean = false,
    val statsEnabled: Boolean = true,
    val showStatsNoticeDialog: Boolean = false,
    val showPremiumExpiredDialog: Boolean = false,
    val premiumExpiredReason: String = "",
    val updateDownloading: Boolean = false,
    val updateProgressPercent: Int = 0,
    val updateDownloadedBytes: Long = 0L,
    val updateTotalBytes: Long = 0L,
    val updateReady: Boolean = false,
    val showInstallPrompt: Boolean = false,
    val showWelcomeGiftDialog: Boolean = false,
    val welcomeGiftMinutes: Int = 0,
    val maintenanceDismissedSignature: String = "",
    val gamingStats: vpn.aceinjector.pro.by.toxicdeemodder.data.gaming.GamingProbeStats =
        vpn.aceinjector.pro.by.toxicdeemodder.data.gaming.GamingProbeStats(),
    val gamingFindingBest: Boolean = false,
    val showWhatsNewDialog: Boolean = false
)

class AceViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = AcePreferences(application)
    private val usageStore = UsageStore(application)
    private val supabase = SupabaseClient(application, prefs)
    private val logSeq = AtomicLong(1L)
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val _state = MutableStateFlow(
        AceUiState(
            settings = prefs.loadSettings(),
            account = supabase.currentAccount(),
            network = NetworkInspector.read(application),
            v2rayProfiles = prefs.loadV2RayProfiles(),
            schedules = prefs.loadSchedules(),
            usageDays = usageStore.loadDays(),
            usageServers = usageStore.loadServers(),
            supabaseConfigured = supabase.isConfigured,
            serverPickerUnlocked = prefs.isServerPickerUnlocked(),
            savedOfflineTweaks = prefs.loadSavedOfflineTweaks(),
            statsEnabled = com.nusantara.injector.util.StatsReporter.isEnabled(application),
            showStatsNoticeDialog = com.nusantara.injector.util.StatsReporter.shouldShowNotice(application)
        )
    )
    val state: StateFlow<AceUiState> = _state.asStateFlow()

    private val _toast = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toast: SharedFlow<String> = _toast.asSharedFlow()

    private val _vpnPermissionRequest = MutableSharedFlow<Intent>(extraBufferCapacity = 2)
    val vpnPermissionRequest: SharedFlow<Intent> = _vpnPermissionRequest.asSharedFlow()

    private val _openRouteRequest = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val openRouteRequest: SharedFlow<String> = _openRouteRequest.asSharedFlow()

    private val _interstitialRequest = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val interstitialRequest: SharedFlow<Unit> = _interstitialRequest.asSharedFlow()

    private var trafficJob: Job? = null
    private var cooldownJob: Job? = null
    private var notifPollJob: Job? = null
    private var warned5 = false
    private var warned2 = false
    private var sessionStartMs = 0L
    private var lastDownBytes = 0L
    private var lastUpBytes = 0L
    private var flushedDownBytes = 0L
    private var flushedUpBytes = 0L
    private var flushedDurMs = 0L
    private var sessionCountedInUsage = false
    private var lastUsageFlushMs = 0L
    private var lastVersionCheckMs = 0L
    private var lastAnnouncementCheckMs = 0L
    private var lastDeviceAlertCheckMs = 0L
    private var gamingProbeJob: Job? = null
    private var lastGamingAdMs: Long = 0L
    private var appInForeground: Boolean = true
    private val viewedPostIds = mutableSetOf<Long>()
    private var cachedAnnouncements: List<Announcement> = emptyList()

    private val coreStateListener = SkStatus.StateListener { _, logMessage, _, level, _ ->
        val mapped = RealEngineBridge.mapStatus(level)
        viewModelScope.launch {
            handleCoreStateChange(mapped, level, logMessage)
        }
    }

    private val coreLogListener = LogsAdapter { item: LogItem ->
        val lvl = RealEngineBridge.mapLogLevel(item.logLevel)
        val msg = runCatching { item.getString(getApplication()) }.getOrNull().orEmpty()
        if (msg.isNotBlank()) {
            addLog(lvl, msg)
        }
    }

    init {
        prefs.migrateFreeLimitIfNeeded()
        prefs.migrateNetworkingDefaultsIfNeeded()
        val giftGranted = vpn.aceinjector.pro.by.toxicdeemodder.data.account.WelcomeGift.shouldShowDialog(application)
        if (giftGranted) {
            _state.update {
                it.copy(
                    showWelcomeGiftDialog = true,
                    welcomeGiftMinutes = vpn.aceinjector.pro.by.toxicdeemodder.data.account.WelcomeGift.grantedMinutes(application)
                )
            }
        }
        _state.update {
            it.copy(
                maintenanceDismissedSignature = prefs.let {
                    application.getSharedPreferences(AcePreferences.PREFS_NAME, android.content.Context.MODE_PRIVATE)
                        .getString("maintenance_dismissed_sig", "").orEmpty()
                }
            )
        }
        observeUpdateWork()
        if (!application.getSharedPreferences(AcePreferences.PREFS_NAME, android.content.Context.MODE_PRIVATE)
                .getBoolean("whats_new_v16_seen", false)
        ) {
            _state.update { it.copy(showWhatsNewDialog = true) }
        }
        startGamingProbeLoop()
        PremiumEntitlementManager.checkAndEnforce(application)
        // Sync free-time balance between ConnectionTimeManager and UI snapshot
        val realRem = ConnectionTimeManager.remaining(application)
        val effectiveRem = if (realRem == Long.MAX_VALUE) {
            _state.value.settings.remainingFreeMs
        } else {
            realRem
        }
        prefs.update { putLong("remaining_free_ms", effectiveRem) }
        _state.update {
            it.copy(
                settings = prefs.loadSettings(),
                account = supabase.currentAccount(),
                showPremiumExpiredDialog = PremiumEntitlementManager.isExpiredNoticePending(application),
                premiumExpiredReason = PremiumEntitlementManager.expiredReason(application)
            )
        }

        // Attach to REAL tunnel state & log callbacks
        SkStatus.addStateListener(coreStateListener)
        SkStatus.addLogListener(coreLogListener)
        if (RealEngineBridge.isTunnelActive()) {
            _state.update { it.copy(connectionState = ConnectionState.CONNECTED) }
            startTrafficMonitorLoop()
        }

        addLog(LogLevel.INFO, "ACE Injector Pro v16 initialized")
        if (!supabase.isConfigured) {
            addLog(LogLevel.WARNING, "Supabase keys not set — online sync disabled")
        }
        val cached = mergeServersWithSaved(prefs.loadOfflineServers(), prefs.loadSavedOfflineTweaks())
        if (cached.isNotEmpty()) {
            _state.update { it.copy(servers = cached, serversOffline = true) }
        }
        refreshUsageData()
        refreshNetwork()

        // Startup server entitlement verification (profiles + app_flags.premium_enabled)
        viewModelScope.launch {
            PremiumEntitlementManager.stateVersion.collect {
                syncPrefsState()
            }
        }
        if (AccountManager.isAuthenticated(application)) {
            viewModelScope.launch {
                supabase.loadProfile()
                syncPrefsState()
            }
        }
        PremiumEntitlementManager.verifyOnlineAsync(application)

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
        startForegroundNotifPolling()
        if (supabase.isConfigured) {
            checkForAppUpdate(manual = false)
            checkAnnouncementsQuietly(force = true)
            if (AccountManager.isAuthenticated(application)) {
                checkDevicesForAlerts(force = true)
            }
        }
    }

    private fun startForegroundNotifPolling() {
        notifPollJob?.cancel()
        notifPollJob = viewModelScope.launch {
            while (true) {
                delay(45_000L)
                if (!_state.value.settings.batterySaver && supabase.isConfigured) {
                    refreshNotificationsQuietly()
                }
            }
        }
    }

    fun onAppResumed() {
        val ctx = getApplication<Application>()
        PremiumEntitlementManager.checkAndEnforce(ctx)
        PremiumEntitlementManager.verifyOnlineIfDue(ctx)
        appInForeground = true
        refreshNetwork()
        syncPrefsState()
        val s = _state.value.settings
        val acct = _state.value.account
        if (s.onboarded && !acct.isPremium && s.adConsentDecided) {
            UnityAdsManager.onAppForegrounded()
            UnityAdsManager.ensureReady(
                context = getApplication(),
                consentGranted = s.adConsentGranted,
                isPremium = false
            )
            if (!RealEngineBridge.isTunnelActive()) {
                UnityAdsManager.precacheRewardedIfReady(getApplication())
            }
        }
        if (supabase.isConfigured) {
            refreshNotificationsQuietly()
            runCatching { NotificationPollService.schedule(getApplication()) }
            val now = System.currentTimeMillis()
            if (now - lastVersionCheckMs > 5 * 60_000L || _state.value.versionInfo?.updateBlocked == true) {
                checkForAppUpdate(manual = false)
            }
            checkAnnouncementsQuietly(force = false)
            if (AccountManager.isAuthenticated(getApplication())) {
                checkDevicesForAlerts(force = false)
            }
        }
        refreshUpdateReadyState()
    }

    fun onAppBackgrounded() {
        appInForeground = false
        UnityAdsManager.onAppBackgrounded()
    }

    fun checkForAppUpdate(manual: Boolean) {
        if (!supabase.isConfigured) {
            if (manual) {
                _state.update { it.copy(versionStatusText = "Supabase backend not configured") }
                emitToast("Supabase backend not configured")
            }
            return
        }
        if (_state.value.versionChecking) return
        lastVersionCheckMs = System.currentTimeMillis()
        viewModelScope.launch {
            _state.update {
                it.copy(
                    versionChecking = true,
                    versionStatusText = if (manual) "Checking for updates…" else it.versionStatusText
                )
            }
            val result = supabase.fetchAppVersion()
            result.onSuccess { info ->
                if (info == null) {
                    _state.update {
                        it.copy(
                            versionChecking = false,
                            versionInfo = null,
                            versionStatusText = "You're on the latest version (${vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig.VERSION_NAME})"
                        )
                    }
                    if (manual) emitToast("No update record found — you're up to date")
                    return@onSuccess
                }
                val statusMsg = when {
                    info.updateBlocked -> "Update required: v${info.latestVersion} (current v${vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig.VERSION_NAME})"
                    info.updateAvailable -> "Update available: v${info.latestVersion}"
                    else -> "Up to date (v${vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig.VERSION_NAME})"
                }
                _state.update {
                    it.copy(
                        versionChecking = false,
                        versionInfo = info,
                        versionStatusText = statusMsg,
                        updateDismissedOptional = if (manual) false else it.updateDismissedOptional
                    )
                }
                if (info.updateAvailable &&
                    _state.value.settings.autoUpdate &&
                    info.resolvedApkUrl.isNotBlank()
                ) {
                    vpn.aceinjector.pro.by.toxicdeemodder.update.AppUpdater.enqueueDownload(
                        context = getApplication(),
                        versionCode = info.versionCode,
                        downloadUrl = info.downloadUrl,
                        sha256 = info.apkSha256,
                        sizeBytes = info.apkSizeBytes,
                        versionName = info.latestVersion,
                        title = info.title,
                        message = info.releaseNotes.ifBlank { info.message },
                        force = info.updateBlocked,
                        apkUrl = info.apkUrl
                    )
                }
                refreshUpdateReadyState()
                if (manual) {
                    emitToast(statusMsg)
                } else if (info.updateBlocked) {
                    addLog(LogLevel.WARNING, "Mandatory update required: v${info.latestVersion}")
                }
            }.onFailure { err ->
                val raw = err.message.orEmpty()
                val missingTable = raw.contains("404") || raw.contains("PGRST205") || raw.contains("app_versions")
                val msg = if (missingTable) {
                    "Version check table not created in Supabase yet"
                } else {
                    "Could not check for updates"
                }
                _state.update {
                    it.copy(
                        versionChecking = false,
                        versionStatusText = if (manual) msg else it.versionStatusText
                    )
                }
                if (manual) emitToast(msg)
            }
        }
    }

    fun dismissOptionalUpdate() {
        _state.update { it.copy(updateDismissedOptional = true) }
    }

    fun installOrStartUpdate() {
        val ctx = getApplication<Application>()
        val updater = vpn.aceinjector.pro.by.toxicdeemodder.update.AppUpdater
        if (updater.isUpdateReady(ctx)) {
            val launched = updater.installReadyApk(ctx)
            if (!launched) {
                emitToast("Allow ACE Injector to install updates, then tap Install again.")
            }
            return
        }
        val info = _state.value.versionInfo
        if (info != null && info.updateAvailable) {
            if (info.resolvedApkUrl.isBlank()) {
                emitToast("Opening the download page…")
                return
            }
            updater.enqueueDownload(
                context = ctx,
                versionCode = info.versionCode,
                downloadUrl = info.downloadUrl,
                sha256 = info.apkSha256,
                sizeBytes = info.apkSizeBytes,
                versionName = info.latestVersion,
                title = info.title,
                message = info.releaseNotes.ifBlank { info.message },
                force = info.updateBlocked,
                apkUrl = info.apkUrl
            )
            emitToast("Downloading update in the background…")
        }
    }

    fun setAutoUpdate(enabled: Boolean) {
        prefs.update { putBoolean(vpn.aceinjector.pro.by.toxicdeemodder.update.AppUpdater.PREF_AUTO_UPDATE, enabled) }
        syncPrefsState()
        if (enabled) {
            val info = _state.value.versionInfo
            if (info != null && info.updateAvailable && info.resolvedApkUrl.isNotBlank()) {
                installOrStartUpdate()
            }
        }
        emitToast(if (enabled) "Auto update is on" else "Auto update is off")
    }

    fun dismissWelcomeGiftDialog() {
        vpn.aceinjector.pro.by.toxicdeemodder.data.account.WelcomeGift.markDialogSeen(getApplication())
        _state.update { it.copy(showWelcomeGiftDialog = false) }
        syncPrefsState()
    }

    fun dismissInstallPrompt() {
        vpn.aceinjector.pro.by.toxicdeemodder.update.AppUpdater.markInstallPromptSeen(getApplication())
        _state.update { it.copy(showInstallPrompt = false) }
    }

    fun dismissMaintenanceNotice(signature: String) {
        getApplication<Application>().getSharedPreferences(AcePreferences.PREFS_NAME, android.content.Context.MODE_PRIVATE)
            .edit()
            .putString("maintenance_dismissed_sig", signature)
            .apply()
        _state.update { it.copy(maintenanceDismissedSignature = signature) }
    }

    private fun observeUpdateWork() {
        viewModelScope.launch {
            WorkManager.getInstance(getApplication())
                .getWorkInfosForUniqueWorkFlow(vpn.aceinjector.pro.by.toxicdeemodder.update.AppUpdater.WORK_NAME)
                .collect { infos ->
                    val info = infos.firstOrNull()
                    val running = info?.state == WorkInfo.State.RUNNING || info?.state == WorkInfo.State.ENQUEUED
                    val progress = info?.progress
                    _state.update {
                        it.copy(
                            updateDownloading = running,
                            updateProgressPercent = progress?.getInt(
                                vpn.aceinjector.pro.by.toxicdeemodder.update.ApkUpdateWorker.KEY_PROGRESS_PERCENT,
                                it.updateProgressPercent
                            ) ?: it.updateProgressPercent,
                            updateDownloadedBytes = progress?.getLong(
                                vpn.aceinjector.pro.by.toxicdeemodder.update.ApkUpdateWorker.KEY_PROGRESS_BYTES,
                                it.updateDownloadedBytes
                            ) ?: it.updateDownloadedBytes,
                            updateTotalBytes = progress?.getLong(
                                vpn.aceinjector.pro.by.toxicdeemodder.update.ApkUpdateWorker.KEY_PROGRESS_TOTAL,
                                it.updateTotalBytes
                            ) ?: it.updateTotalBytes
                        )
                    }
                    if (info?.state == WorkInfo.State.SUCCEEDED) {
                        refreshUpdateReadyState()
                    }
                }
        }
    }

    private fun refreshUpdateReadyState() {
        val ctx = getApplication<Application>()
        val updater = vpn.aceinjector.pro.by.toxicdeemodder.update.AppUpdater
        val ready = updater.isUpdateReady(ctx)
        _state.update {
            it.copy(
                updateReady = ready,
                showInstallPrompt = ready && updater.shouldShowInstallPrompt(ctx),
                updateDownloading = if (ready) false else it.updateDownloading
            )
        }
    }

    fun markWalkthroughSeen() {
        prefs.markWalkthroughSeen()
        _state.update { it.copy(settings = it.settings.copy(walkthroughSeen = true)) }
    }

    fun replayWalkthrough() {
        _state.update { it.copy(walkthroughReplayTick = it.walkthroughReplayTick + 1) }
    }

    private fun refreshNotificationsQuietly() {
        viewModelScope.launch {
            val res = supabase.fetchNotifications()
            if (res.isSuccess) {
                _state.update { it.copy(notifications = res.getOrThrow()) }
            }
        }
    }

    private fun pickNextEligibleAnnouncement(list: List<Announcement>): Announcement? {
        val isPremium = _state.value.account.isPremium
        val dismissed = prefs.dismissedAnnouncementIds()
        val now = System.currentTimeMillis()
        return list.firstOrNull {
            it.isEligible(
                isPremium = isPremium,
                versionCode = vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig.VERSION_CODE,
                dismissedIds = dismissed,
                nowMs = now
            )
        }
    }

    fun checkAnnouncementsQuietly(force: Boolean = false) {
        if (!supabase.isConfigured) return
        val now = System.currentTimeMillis()
        if (!force && now - lastAnnouncementCheckMs < 2 * 60_000L) return
        lastAnnouncementCheckMs = now
        viewModelScope.launch {
            val res = supabase.fetchActiveAnnouncements()
            if (res.isSuccess) {
                cachedAnnouncements = res.getOrThrow()
                val current = _state.value.activeAnnouncement
                if (current == null || current.id.toString() in prefs.dismissedAnnouncementIds()) {
                    _state.update { it.copy(activeAnnouncement = pickNextEligibleAnnouncement(cachedAnnouncements)) }
                }
            }
        }
    }

    fun dismissAnnouncement(announcement: Announcement) {
        prefs.dismissAnnouncement(announcement.id)
        val remaining = cachedAnnouncements.filterNot { it.id == announcement.id }
        cachedAnnouncements = remaining
        _state.update { it.copy(activeAnnouncement = pickNextEligibleAnnouncement(remaining)) }
    }

    override fun onCleared() {
        flushActiveSessionUsage(force = true)
        super.onCleared()
        runCatching { SkStatus.removeStateListener(coreStateListener) }
        runCatching { SkStatus.removeLogListener(coreLogListener) }
    }

    private fun handleCoreStateChange(mapped: ConnectionState, level: ConnectionStatus?, rawMsg: String?) {
        val prev = _state.value.connectionState
        _state.update { it.copy(connectionState = mapped) }

        if (mapped == ConnectionState.CONNECTED && prev != ConnectionState.CONNECTED) {
            sessionStartMs = System.currentTimeMillis()
            lastDownBytes = 0L
            lastUpBytes = 0L
            flushedDownBytes = 0L
            flushedUpBytes = 0L
            flushedDurMs = 0L
            sessionCountedInUsage = false
            lastUsageFlushMs = System.currentTimeMillis()
            TrafficMonitor.beginSession()
            startTrafficMonitorLoop()
            emitToast("Connected (${_state.value.settings.tunnelMethod.shortLabel})")
            if (!_state.value.account.isPremium && _state.value.settings.adConsentDecided) {
                _interstitialRequest.tryEmit(Unit)
            }
        } else if (mapped == ConnectionState.DISCONNECTED && prev != ConnectionState.DISCONNECTED) {
            flushActiveSessionUsage(force = true)
            stopTrafficMonitorLoop()
            TrafficMonitor.endSession()
            val (days, servers) = loadMergedUsage()
            _state.update {
                it.copy(
                    traffic = TrafficState(),
                    usageDays = days,
                    usageServers = servers
                )
            }
        }

        if (level == ConnectionStatus.LEVEL_AUTH_FAILED) {
            addLog(LogLevel.ERROR, rawMsg?.takeIf { it.isNotBlank() } ?: "Authentication failed")
        }
    }

    private fun startTrafficMonitorLoop() {
        trafficJob?.cancel()
        if (sessionStartMs == 0L) sessionStartMs = System.currentTimeMillis()
        if (lastUsageFlushMs == 0L) lastUsageFlushMs = System.currentTimeMillis()
        trafficJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                val now = System.currentTimeMillis()
                val elapsed = (now - sessionStartMs).coerceAtLeast(0L)
                val downNow = RealEngineBridge.readDownTotal().coerceAtLeast(0L)
                val upNow = RealEngineBridge.readUpTotal().coerceAtLeast(0L)
                val downSpeed = (downNow - lastDownBytes).coerceAtLeast(0L)
                val upSpeed = (upNow - lastUpBytes).coerceAtLeast(0L)
                lastDownBytes = downNow
                lastUpBytes = upNow

                val isPrem = _state.value.account.isPremium
                val gamingUnlimited = _state.value.settings.gamingMode &&
                    vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.gamingFreeUnlimited()
                val ctx = getApplication<Application>()
                val remMs = if (isPrem || gamingUnlimited) {
                    _state.value.settings.remainingFreeMs
                } else {
                    val left = ConnectionTimeManager.remaining(ctx).coerceAtLeast(0L)
                    prefs.update { putLong("remaining_free_ms", left) }
                    checkTimeAlerts(left)
                    left
                }

                _state.update { current ->
                    current.copy(
                        settings = current.settings.copy(remainingFreeMs = remMs),
                        traffic = TrafficState(
                            downBytes = downNow,
                            upBytes = upNow,
                            downSpeedBps = downSpeed,
                            upSpeedBps = upSpeed,
                            sessionDurationMs = elapsed
                        )
                    )
                }

                if (now - lastUsageFlushMs >= 10_000L) {
                    flushActiveSessionUsage(force = false)
                }

                if (!isPrem && remMs <= 0L) {
                    stopConnection("Free connection time reached 0")
                    break
                }
            }
        }
    }

    private fun stopTrafficMonitorLoop() {
        trafficJob?.cancel()
        trafficJob = null
        sessionStartMs = 0L
        flushedDownBytes = 0L
        flushedUpBytes = 0L
        flushedDurMs = 0L
        sessionCountedInUsage = false
        lastUsageFlushMs = 0L
    }

    private fun flushActiveSessionUsage(force: Boolean) {
        val st = _state.value
        val cur = st.traffic
        val deltaRx = (cur.downBytes - flushedDownBytes).coerceAtLeast(0L)
        val deltaTx = (cur.upBytes - flushedUpBytes).coerceAtLeast(0L)
        val deltaDur = (cur.sessionDurationMs - flushedDurMs).coerceAtLeast(0L)
        if (!force && deltaRx <= 0L && deltaTx <= 0L && deltaDur < 5_000L) return
        if (deltaRx <= 0L && deltaTx <= 0L && deltaDur <= 0L && sessionCountedInUsage) return

        val serverName = st.settings.activeServerName.ifBlank { st.settings.tunnelMethod.shortLabel }
        val isNewSession = !sessionCountedInUsage
        if (deltaRx > 0L || deltaTx > 0L || deltaDur > 0L) {
            usageStore.recordSession(
                serverName = serverName,
                rxBytes = deltaRx,
                txBytes = deltaTx,
                durationMs = deltaDur,
                newSession = isNewSession
            )
            sessionCountedInUsage = true
            flushedDownBytes = cur.downBytes
            flushedUpBytes = cur.upBytes
            flushedDurMs = cur.sessionDurationMs
            lastUsageFlushMs = System.currentTimeMillis()
        }
    }

    private fun loadMergedUsage(): Pair<List<UsageDay>, List<ServerUsage>> {
        val ctx = getApplication<Application>()
        val daysMap = usageStore.loadDays().associateBy { it.dateKey }.toMutableMap()
        val serversMap = usageStore.loadServers().associateBy { it.serverName }.toMutableMap()

        // Merge legacy/real Java UsageStore (ace_usage.db) populated by UsageRecorder every 30s
        runCatching {
            val jStore = com.nusantara.injector.util.UsageStore.get(ctx)
            val from = com.nusantara.injector.util.UsageStore.dayOffset(-90)
            val to = com.nusantara.injector.util.UsageStore.today()
            jStore.days(from, to).forEach { r ->
                val key = r.day.replace("-", "")
                if (key.length == 8) {
                    val existing = daysMap[key]
                    if (existing == null) {
                        daysMap[key] = UsageDay(
                            dateKey = key,
                            rxBytes = r.rx.coerceAtLeast(0L),
                            txBytes = r.tx.coerceAtLeast(0L),
                            durationMs = r.seconds.coerceAtLeast(0L) * 1000L,
                            sessions = r.connections.coerceAtLeast(0)
                        )
                    } else {
                        daysMap[key] = existing.copy(
                            rxBytes = maxOf(existing.rxBytes, r.rx.coerceAtLeast(0L)),
                            txBytes = maxOf(existing.txBytes, r.tx.coerceAtLeast(0L)),
                            durationMs = maxOf(existing.durationMs, r.seconds.coerceAtLeast(0L) * 1000L),
                            sessions = maxOf(existing.sessions, r.connections.coerceAtLeast(0))
                        )
                    }
                }
            }
            val names = com.nusantara.injector.util.UsageStore.serverNames(ctx).toMutableMap()
            _state.value.servers.forEach { if (it.id.isNotBlank() && it.name.isNotBlank()) names[it.id] = it.name }
            prefs.loadSavedOfflineTweaks().forEach { if (it.id.isNotBlank() && it.name.isNotBlank()) names[it.id] = it.name }
            jStore.topServers(from, to, 20).forEach { r ->
                val label = names[r.serverId]?.takeIf { it.isNotBlank() }
                    ?: r.serverName?.takeIf { it.isNotBlank() }
                    ?: r.serverId.ifBlank { "Tunnel Server" }
                val total = (r.rx + r.tx).coerceAtLeast(0L)
                val existing = serversMap[label]
                if (existing == null) {
                    serversMap[label] = ServerUsage(label, total, 1)
                } else {
                    serversMap[label] = existing.copy(bytes = maxOf(existing.bytes, total))
                }
            }
        }

        return daysMap.values.sortedBy { it.dateKey }.takeLast(90) to
            serversMap.values.sortedByDescending { it.bytes }.take(20)
    }

    fun refreshUsageData() {
        if (_state.value.connectionState == ConnectionState.CONNECTED) {
            flushActiveSessionUsage(force = true)
        }
        val (days, servers) = loadMergedUsage()
        _state.update { it.copy(usageDays = days, usageServers = servers) }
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

    fun requestOpenRoute(route: String) {
        _openRouteRequest.tryEmit(route)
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
        if (!_state.value.adState.initialized && !_state.value.settings.adConsentDecided) {
            _state.update { it.copy(showAdConsentDialog = true) }
            return
        }
        UnityAdsManager.showRewarded(
            activity = activity,
            onRewardEarned = {
                val ctx = getApplication<Application>()
                val rewardMinutes = vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.rewardMinutes()
                ConnectionTimeManager.addMinutes(ctx, rewardMinutes)
                val next = ConnectionTimeManager.remaining(ctx).coerceAtLeast(0L)
                prefs.update { putLong("remaining_free_ms", next) }
                warned5 = false
                warned2 = false
                syncPrefsState()
                val rewardLabel = vpn.aceinjector.pro.by.toxicdeemodder.util.DurationFormatter.plusMinutes(rewardMinutes)
                addLog(LogLevel.SUCCESS, "Rewarded video completed: $rewardLabel added")
                emitToast("$rewardLabel of free VPN time added!")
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

    fun claimFallbackFreeTime() {
        val ctx = getApplication<Application>()
        if (_state.value.account.isPremium) {
            UnityAdsManager.dismissAdsUnavailableDialog()
            return
        }
        if (!UnityAdsManager.canClaimFallbackTime(ctx)) {
            emitToast("Free time claim is on cooldown. Please try again later.")
            return
        }
        val fallbackMinutes = vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.fallbackClaimMinutes()
        ConnectionTimeManager.addMinutes(ctx, fallbackMinutes)
        val next = ConnectionTimeManager.remaining(ctx).coerceAtLeast(0L)
        prefs.update { putLong("remaining_free_ms", next) }
        UnityAdsManager.recordFallbackTimeClaim(ctx)
        com.nusantara.injector.util.StatsReporter.trackFreeTimeClaimed(
            UnityAdsManager.PLACEMENT_REWARDED,
            fallbackMinutes,
            "ads_unavailable"
        )
        warned5 = false
        warned2 = false
        syncPrefsState()
        val fallbackLabel = vpn.aceinjector.pro.by.toxicdeemodder.util.DurationFormatter.plusMinutes(fallbackMinutes)
        addLog(LogLevel.SUCCESS, "Fallback free time claimed: $fallbackLabel added")
        emitToast("$fallbackLabel of free VPN time added!")
    }

    fun dismissAdsUnavailableDialog() {
        UnityAdsManager.dismissAdsUnavailableDialog()
    }

    fun setStatsEnabled(enabled: Boolean) {
        com.nusantara.injector.util.StatsReporter.setEnabled(getApplication(), enabled)
        syncPrefsState()
        emitToast(
            if (enabled) "Anonymous usage stats turned on"
            else "Anonymous usage stats turned off and queue cleared"
        )
    }

    fun markStatsNoticeShown() {
        com.nusantara.injector.util.StatsReporter.markNoticeShown(getApplication())
    }

    fun dismissStatsNotice(turnOff: Boolean) {
        if (turnOff) {
            com.nusantara.injector.util.StatsReporter.setEnabled(getApplication(), false)
            emitToast("Anonymous usage stats turned off")
        } else {
            com.nusantara.injector.util.StatsReporter.markNoticeShown(getApplication())
        }
        _state.update { it.copy(showStatsNoticeDialog = false) }
        syncPrefsState()
    }

    fun emitToast(message: String) {
        _toast.tryEmit(message)
    }

    fun refreshNetwork() {
        val snap = NetworkInspector.read(getApplication())
        _state.update { it.copy(network = snap) }
    }

    fun completeOnboarding(asGuest: Boolean) {
        val ctx = getApplication<Application>()
        AccountManager.setOnboarded(ctx, true)
        if (asGuest) AccountManager.setGuest(ctx)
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
        val ctx = getApplication<Application>()
        val realAccount = supabase.currentAccount()
        val realRem = ConnectionTimeManager.remaining(ctx)
        val loadedSettings = prefs.loadSettings().let { s ->
            if (realRem == Long.MAX_VALUE) s else s.copy(remainingFreeMs = realRem)
        }
        val (days, servers) = loadMergedUsage()
        _state.update {
            it.copy(
                settings = loadedSettings,
                account = realAccount,
                schedules = prefs.loadSchedules(),
                v2rayProfiles = prefs.loadV2RayProfiles(),
                usageDays = days,
                usageServers = servers,
                serverPickerUnlocked = prefs.isServerPickerUnlocked(),
                savedOfflineTweaks = prefs.loadSavedOfflineTweaks(),
                statsEnabled = com.nusantara.injector.util.StatsReporter.isEnabled(ctx),
                showPremiumExpiredDialog = PremiumEntitlementManager.isExpiredNoticePending(ctx),
                premiumExpiredReason = PremiumEntitlementManager.expiredReason(ctx)
            )
        }
    }

    fun dismissPremiumExpiredNotice() {
        PremiumEntitlementManager.clearExpiredNotice(getApplication())
        syncPrefsState()
    }

    private fun activeProfileLocked(): Boolean {
        val st = _state.value
        if (st.settings.configLocked) return true
        if (st.settings.tunnelMethod == TunnelMethod.V2RAY) {
            val active = st.v2rayProfiles.find { it.id == st.settings.activeV2RayId }
            return active?.locked == true
        }
        return false
    }

    private fun currentSensitiveStrings(): List<String> {
        val st = _state.value
        val s = st.settings
        val list = mutableListOf<String>()
        if (s.sshHost.isNotBlank()) list += s.sshHost
        if (s.sshUsername.isNotBlank()) list += s.sshUsername
        if (s.sshPassword.isNotBlank()) list += s.sshPassword
        if (s.sniHost.isNotBlank()) list += s.sniHost
        if (s.proxyHost.isNotBlank()) list += s.proxyHost
        if (s.payload.isNotBlank()) list += s.payload
        if (s.slowDnsNs.isNotBlank()) list += s.slowDnsNs
        if (s.slowDnsServer.isNotBlank()) list += s.slowDnsServer
        if (s.hy2Endpoint.isNotBlank()) list += s.hy2Endpoint
        st.v2rayProfiles.find { it.id == s.activeV2RayId }?.let { vp ->
            if (vp.address.isNotBlank()) list += vp.address
            if (vp.secret.isNotBlank()) list += vp.secret
            if (vp.sni.isNotBlank()) list += vp.sni
            if (vp.wsHost.isNotBlank()) list += vp.wsHost
        }
        return list
    }

    fun addLog(level: LogLevel, rawMessage: String) {
        val locked = activeProfileLocked()
        val msg = if (_state.value.settings.redactLogs || locked) {
            val base = if (locked) currentSensitiveStrings() else emptyList()
            NetworkInspector.redactSecrets(rawMessage, base)
        } else rawMessage
        val entry = LogEntry(
            id = logSeq.getAndIncrement(),
            timestamp = timeFmt.format(Date()),
            level = level,
            message = msg
        )
        _state.update { st ->
            st.copy(logs = (st.logs + entry).takeLast(400))
        }
    }

    fun clearLogs() {
        _state.update { it.copy(logs = emptyList()) }
        addLog(LogLevel.INFO, "Logs cleared")
    }

    // ---- REAL Tunnel lifecycle ----
    fun canConnect(): Boolean {
        val ctx = getApplication<Application>()
        val gamingUnlimited = _state.value.settings.gamingMode &&
            vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.gamingFreeUnlimited()
        return gamingUnlimited || PremiumEntitlementManager.isPremiumEffective(ctx) || ConnectionTimeManager.remaining(ctx) > 0L
    }

    fun startConnection() {
        val st = _state.value
        val ctx = getApplication<Application>()
        if (st.connectionState.isActive) return
        if (st.versionInfo?.updateBlocked == true) {
            emitToast("Please update to v${st.versionInfo.latestVersion} to continue.")
            addLog(LogLevel.ERROR, "Connect blocked: app update required")
            return
        }
        PremiumEntitlementManager.checkAndEnforce(ctx)
        syncPrefsState()
        val maintenance = vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.maintenance()
        if (maintenance.enabled && maintenance.blockConnect) {
            val msg = maintenance.message.ifBlank { "ACE Injector is under maintenance. Please try again later." }
            emitToast(msg)
            addLog(LogLevel.WARNING, "Connect blocked: maintenance")
            return
        }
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
        // Validate required config before requesting VPN permission
        if (st.settings.tunnelMethod == TunnelMethod.V2RAY) {
            val activeProfile = st.v2rayProfiles.find { it.id == st.settings.activeV2RayId }
                ?: st.v2rayProfiles.firstOrNull()
            if (activeProfile == null) {
                emitToast("Select or import a V2Ray profile first.")
                addLog(LogLevel.WARNING, "Connect blocked: no active V2Ray profile")
                return
            }
            if (activeProfile.isExpired) {
                emitToast("Active V2Ray profile has expired.")
                addLog(LogLevel.ERROR, "Connect blocked: V2Ray profile expired")
                return
            }
        } else if (st.settings.tunnelMethod.requiresSsh && !st.settings.configLocked) {
            val missingCreds = st.settings.sshHost.isBlank() ||
                st.settings.sshUsername.isBlank() ||
                st.settings.sshPassword.isBlank()
            if (missingCreds) {
                _state.update { it.copy(showSshRequiredDialog = true) }
                addLog(LogLevel.WARNING, "Connect blocked: SSH credentials required")
                return
            }
        } else if (st.settings.tunnelMethod != TunnelMethod.HYSTERIA2 && st.settings.sshHost.isBlank()) {
            emitToast("Select a server or enter SSH host details first.")
            addLog(LogLevel.WARNING, "Connect blocked: host is empty")
            return
        }

        val vpnIntent = RealEngineBridge.prepareVpn(ctx)
        if (vpnIntent != null) {
            _state.update { it.copy(connectionState = ConnectionState.PREPARING) }
            addLog(LogLevel.INFO, "Requesting Android VPN permission…")
            _vpnPermissionRequest.tryEmit(vpnIntent)
            return
        }
        startConnectionAfterPermission()
    }

    fun onVpnPermissionResult(granted: Boolean) {
        if (granted) {
            startConnectionAfterPermission()
        } else {
            _state.update { it.copy(connectionState = ConnectionState.DISCONNECTED) }
            addLog(LogLevel.WARNING, "VPN permission denied by user")
            emitToast("VPN permission is required to connect")
        }
    }

    private fun startConnectionAfterPermission() {
        val st = _state.value
        val ctx = getApplication<Application>()
        if (st.settings.autoClearLogs) {
            _state.update { it.copy(logs = emptyList()) }
        }
        val activeProfile = if (st.settings.tunnelMethod == TunnelMethod.V2RAY) {
            st.v2rayProfiles.find { it.id == st.settings.activeV2RayId } ?: st.v2rayProfiles.firstOrNull()
        } else null

        _state.update { it.copy(connectionState = ConnectionState.CONNECTING) }
        addLog(LogLevel.INFO, "Starting real ${st.settings.tunnelMethod.title} engine…")

        runCatching {
            RealEngineBridge.startRealTunnel(
                context = ctx,
                settings = st.settings,
                sshPassword = st.settings.sshPassword,
                activeV2RayProfile = activeProfile
            )
        }.onFailure { err ->
            _state.update { it.copy(connectionState = ConnectionState.DISCONNECTED) }
            addLog(LogLevel.ERROR, "Failed to launch tunnel: ${err.message}")
            emitToast(err.message ?: "Failed to start tunnel")
        }
    }

    private fun checkTimeAlerts(remainingMs: Long) {
        val ctx = getApplication<Application>()
        if (remainingMs <= 0L) {
            NotificationHelper.postAlert(ctx, 3001, "Free time finished", "Watch a short video or upgrade to stay connected.")
        } else if (remainingMs <= 1L * 60_000L && !warned2) {
            warned2 = true
            val rewardLabel = vpn.aceinjector.pro.by.toxicdeemodder.util.DurationFormatter.plusMinutes(
                vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.rewardMinutes()
            )
            NotificationHelper.postAlert(ctx, 3002, "1 minute of free time left", "Watch a video for $rewardLabel or upgrade.")
        } else if (remainingMs <= 5L * 60_000L && !warned5) {
            warned5 = true
            NotificationHelper.postAlert(ctx, 3003, "5 minutes of free time left", "ACE Premium removes the free timer.")
        }
    }

    fun stopConnection(reason: String? = null) {
        flushActiveSessionUsage(force = true)
        stopTrafficMonitorLoop()
        val ctx = getApplication<Application>()
        if (_state.value.connectionState == ConnectionState.DISCONNECTED && !RealEngineBridge.isTunnelActive()) return
        _state.update { it.copy(connectionState = ConnectionState.STOPPING) }
        RealEngineBridge.stopRealTunnel(ctx)
        TrafficMonitor.endSession()
        val (days, servers) = loadMergedUsage()
        _state.update {
            it.copy(
                connectionState = ConnectionState.DISCONNECTED,
                traffic = TrafficState(),
                usageDays = days,
                usageServers = servers
            )
        }
        addLog(LogLevel.INFO, reason ?: "Tunnel disconnected")
    }

    fun dismissSshRequiredDialog() {
        _state.update { it.copy(showSshRequiredDialog = false) }
    }

    fun dismissImportPasswordDialog() {
        _state.update { it.copy(pendingImportRaw = null, pendingImportError = null) }
    }

    fun dismissConfigMessageDialog() {
        _state.update { it.copy(pendingConfigMessage = null) }
    }

    // ---- Tunnel & main config edits ----
    fun updateTunnelMethod(method: TunnelMethod) {
        prefs.update { putInt("tunnel_method", method.id) }
        syncPrefsState()
        addLog(LogLevel.INFO, "Tunnel method set to ${method.title}")
        val s = _state.value.settings
        if (method.requiresSsh && !s.configLocked && (s.sshHost.isBlank() || s.sshUsername.isBlank() || s.sshPassword.isBlank())) {
            _state.update { it.copy(showSshRequiredDialog = true) }
        }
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

    // ---- Servers & Offline Tweaks ----
    private fun mergeServersWithSaved(primary: List<ServerEntry>, saved: List<ServerEntry>): List<ServerEntry> {
        if (saved.isEmpty()) return primary
        val map = LinkedHashMap<String, ServerEntry>()
        primary.forEach { map[it.id] = it }
        saved.forEach { if (it.id !in map) map[it.id] = it }
        return map.values.toList()
    }

    fun refreshServers() {
        viewModelScope.launch {
            _state.update { it.copy(serversLoading = true, serversError = null) }
            val saved = prefs.loadSavedOfflineTweaks()
            val result = supabase.fetchServers()
            if (result.isSuccess) {
                val list = mergeServersWithSaved(result.getOrThrow(), saved)
                _state.update {
                    it.copy(
                        servers = list,
                        savedOfflineTweaks = saved,
                        serversOffline = false,
                        serversLoading = false
                    )
                }
                probeServerLatencies(list)
            } else {
                val cached = mergeServersWithSaved(prefs.loadOfflineServers(), saved)
                _state.update {
                    it.copy(
                        servers = cached,
                        savedOfflineTweaks = saved,
                        serversOffline = true,
                        serversLoading = false,
                        serversError = if (cached.isEmpty()) result.exceptionOrNull()?.message ?: "Offline" else null
                    )
                }
            }
        }
    }

    fun unlockServerPickerWithAd(activity: Activity, onUnlocked: () -> Unit) {
        if (_state.value.account.isPremium || prefs.isServerPickerUnlocked()) {
            prefs.setServerPickerUnlocked(true)
            syncPrefsState()
            onUnlocked()
            return
        }
        val remSec = _state.value.rewardedCooldownRemainingSec
        if (remSec > 0) {
            emitToast("Please wait ${remSec}s before watching another ad.")
            return
        }
        if (!_state.value.adState.initialized && !_state.value.settings.adConsentDecided) {
            _state.update { it.copy(showAdConsentDialog = true) }
            return
        }
        UnityAdsManager.showRewarded(
            activity = activity,
            onRewardEarned = {
                prefs.setServerPickerUnlocked(true)
                syncPrefsState()
                addLog(LogLevel.SUCCESS, "Server picker unlocked permanently")
                emitToast("Server picker unlocked!")
                onUnlocked()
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

    fun saveTweakOfflineWithAd(activity: Activity, server: ServerEntry) {
        if (prefs.isTweakSavedOffline(server.id)) {
            emitToast("${server.name} is already saved offline")
            return
        }
        if (_state.value.account.isPremium) {
            prefs.saveOfflineTweak(server)
            syncPrefsState()
            addLog(LogLevel.SUCCESS, "Saved tweak offline: ${server.name}")
            emitToast("Saved for offline use: ${server.name}")
            return
        }
        val remSec = _state.value.rewardedCooldownRemainingSec
        if (remSec > 0) {
            emitToast("Please wait ${remSec}s before watching another ad.")
            return
        }
        if (!_state.value.adState.initialized && !_state.value.settings.adConsentDecided) {
            _state.update { it.copy(showAdConsentDialog = true) }
            return
        }
        UnityAdsManager.showRewarded(
            activity = activity,
            onRewardEarned = {
                prefs.saveOfflineTweak(server)
                syncPrefsState()
                addLog(LogLevel.SUCCESS, "Downloaded tweak for offline use: ${server.name}")
                emitToast("Saved offline: ${server.name}")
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

    fun removeOfflineTweak(serverId: String) {
        prefs.removeOfflineTweak(serverId)
        syncPrefsState()
        emitToast("Removed from offline tweaks")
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

    fun applyServer(server: ServerEntry, activity: Activity? = null): Boolean {
        if (_state.value.connectionState.isActive) {
            emitToast("Disconnect first to change the server")
            return false
        }
        if (server.isPremium && !AccountManager.isPremium(getApplication())) {
            emitToast("Premium server — upgrade to ACE Premium")
            return false
        }
        if (_state.value.settings.gamingMode &&
            !vpn.aceinjector.pro.by.toxicdeemodder.data.gaming.GamingMode.isPlainSshDirect(server)
        ) {
            emitToast("Gaming Mode only supports SSH Direct servers")
            return false
        }
        if (server.isV2Ray && activity != null) {
            prefs.applyServer(server)
            syncPrefsState()
            RealEngineBridge.connectServerV2Ray(activity, server) { kind, message ->
                when (kind) {
                    "guest", "signin" -> {
                        emitToast(message.ifBlank { "Sign in to use this server" })
                        requestOpenRoute("account")
                    }
                    "paywall" -> {
                        emitToast(message.ifBlank { "Premium servers require ACE Premium" })
                        requestOpenRoute("premium")
                    }
                    "error" -> emitToast(message.ifBlank { "Could not connect to server" })
                    "applied" -> {
                        addLog(LogLevel.SUCCESS, message.ifBlank { "Server applied: ${server.name}" })
                        emitToast(message.ifBlank { "Server applied: ${server.name}" })
                    }
                }
            }
            return true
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
            if (!AccountManager.isPremium(getApplication()) && current.size >= 1) {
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
        if (!AccountManager.isPremium(getApplication())) {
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
        if (!AccountManager.isPremium(getApplication())) {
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

    // ---- Community (exact live schema) ----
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
        viewModelScope.launch {
            val res = supabase.voteFeedback(postId, vote)
            if (res.isSuccess) {
                val (up, down, myVote) = res.getOrThrow()
                _state.update { st ->
                    st.copy(
                        communityPosts = st.communityPosts.map { p ->
                            if (p.id == postId) p.copy(
                                helpfulCount = up,
                                notHelpfulCount = down,
                                myVote = myVote
                            ) else p
                        }
                    )
                }
            } else {
                emitToast(res.exceptionOrNull()?.message ?: "Vote failed")
            }
        }
    }

    fun deleteCommunityPost(postId: Long) {
        viewModelScope.launch {
            val res = supabase.deleteFeedback(postId)
            if (res.isSuccess) {
                _state.update { st -> st.copy(communityPosts = st.communityPosts.filterNot { it.id == postId }) }
                emitToast("Post deleted")
            } else {
                emitToast(res.exceptionOrNull()?.message ?: "Could not delete post")
            }
        }
    }

    fun recordCommunityView(postId: Long) {
        if (!supabase.isConfigured) return
        if (!viewedPostIds.add(postId)) return
        viewModelScope.launch {
            val res = supabase.recordCommunityView(postId)
            val total = res.getOrNull() ?: return@launch
            _state.update { st ->
                st.copy(
                    communityPosts = st.communityPosts.map { p ->
                        if (p.id == postId) p.copy(viewsCount = maxOf(p.viewsCount, total)) else p
                    }
                )
            }
        }
    }

    // ---- Account & OAuth ----
    fun googleAuthUrl(): String? = supabase.buildGoogleAuthUrl()

    fun handleOAuthCallback(uri: Uri) {
        viewModelScope.launch {
            val res = supabase.completeOAuthCallback(uri)
            if (res.isSuccess) {
                prefs.clearDeviceBaseline()
                checkDevicesForAlerts(force = true)
            }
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
        viewModelScope.launch {
            prefs.clearDeviceBaseline()
            supabase.logout()
            _state.update { it.copy(devices = emptyList(), pendingNewDeviceAlert = null) }
            syncPrefsState()
            emitToast("Signed out")
        }
    }

    fun refreshDevices() {
        viewModelScope.launch {
            val res = supabase.fetchDevices()
            if (res.isSuccess) {
                val list = res.getOrThrow()
                _state.update { it.copy(devices = list) }
                evaluateDevicesForAlerts(list)
            }
        }
    }

    fun checkDevicesForAlerts(force: Boolean = false) {
        if (!supabase.isConfigured || !AccountManager.isAuthenticated(getApplication())) return
        val now = System.currentTimeMillis()
        if (!force && now - lastDeviceAlertCheckMs < 60_000L) return
        lastDeviceAlertCheckMs = now
        refreshDevices()
    }

    private fun evaluateDevicesForAlerts(devices: List<DeviceInfo>) {
        if (!AccountManager.isAuthenticated(getApplication())) return
        val isPremium = _state.value.account.isPremium
        val alertEnabled = _state.value.settings.newDeviceAlertEnabled
        val evaluation = DeviceAlertEvaluator.evaluate(
            isPremium = isPremium,
            alertEnabled = alertEnabled,
            baselineSeeded = prefs.isDeviceBaselineSeeded(),
            knownDeviceIds = prefs.knownDeviceIds(),
            serverDevices = devices,
            currentDeviceId = supabase.currentDeviceId()
        )
        if (evaluation.shouldPersistBaseline) {
            prefs.saveKnownDeviceIds(evaluation.updatedKnownIds, seeded = true)
        }
        if (evaluation.currentDeviceRevoked) {
            handleRemoteDeviceRevocation()
            return
        }
        if (evaluation.newlyAddedDevice != null && _state.value.pendingNewDeviceAlert == null) {
            _state.update { it.copy(pendingNewDeviceAlert = evaluation.newlyAddedDevice) }
            NotificationHelper.postAlert(
                getApplication(),
                9905,
                "New device sign-in detected",
                "${evaluation.newlyAddedDevice.name.ifBlank { "Another device" }} signed in to your ACE Premium account."
            )
        }
    }

    private fun handleRemoteDeviceRevocation() {
        if (_state.value.connectionState.isActive) {
            stopConnection("Device removed from account")
        }
        viewModelScope.launch {
            prefs.clearDeviceBaseline()
            supabase.logout()
            syncPrefsState()
            _state.update {
                it.copy(
                    devices = emptyList(),
                    pendingNewDeviceAlert = null,
                    showDeviceRemovedDialog = true
                )
            }
        }
    }

    fun dismissDeviceRemovedDialog() {
        _state.update { it.copy(showDeviceRemovedDialog = false) }
    }

    fun keepNewDeviceAlert(device: DeviceInfo) {
        val next = prefs.knownDeviceIds() + device.id
        prefs.saveKnownDeviceIds(next, seeded = true)
        _state.update { it.copy(pendingNewDeviceAlert = null) }
        emitToast("Device marked as trusted")
    }

    fun removeNewDeviceAndDisconnect(device: DeviceInfo) {
        viewModelScope.launch {
            val res = supabase.removeDevice(device.id)
            if (res.isSuccess) {
                if (_state.value.connectionState.isActive) {
                    stopConnection("Disconnected after removing unrecognized device")
                }
                val remaining = _state.value.devices.filterNot { it.id == device.id }
                prefs.saveKnownDeviceIds(
                    prefs.knownDeviceIds() - device.id,
                    seeded = prefs.isDeviceBaselineSeeded()
                )
                _state.update { it.copy(devices = remaining, pendingNewDeviceAlert = null) }
                refreshDevices()
                emitToast("Device removed & tunnel disconnected")
            } else {
                emitToast(res.exceptionOrNull()?.message ?: "Could not remove device")
            }
        }
    }

    fun removeDevice(deviceId: String) {
        val isCurrent = deviceId == supabase.currentDeviceId()
        viewModelScope.launch {
            val res = supabase.removeDevice(deviceId)
            if (res.isSuccess) {
                if (isCurrent) {
                    handleRemoteDeviceRevocation()
                } else {
                    prefs.saveKnownDeviceIds(
                        prefs.knownDeviceIds() - deviceId,
                        seeded = prefs.isDeviceBaselineSeeded()
                    )
                    refreshDevices()
                    emitToast("Device removed")
                }
            } else {
                emitToast(res.exceptionOrNull()?.message ?: "Could not remove device")
            }
        }
    }

    fun setNewDeviceAlertEnabled(enabled: Boolean): Boolean {
        if (!requirePremium("New device sign-in alerts")) return false
        prefs.setNewDeviceAlertEnabled(enabled)
        syncPrefsState()
        emitToast(if (enabled) "New device alerts enabled" else "New device alerts paused")
        return true
    }

    fun setAppIcon(option: AppIconOption): Boolean {
        if (!requirePremium("Custom app icons")) return false
        val ok = AppIconHelper.applyIcon(getApplication(), option)
        if (ok) {
            prefs.setSelectedAppIcon(option.id)
            syncPrefsState()
            emitToast("App icon changed to ${option.label}. Launcher updates shortly.")
        } else {
            emitToast("Could not update launcher icon on this device")
        }
        return ok
    }

    // ---- Appearance & Settings (Premium gates enforced by AccountManager/EntitlementGuard) ----
    private fun requirePremium(featureName: String): Boolean {
        if (PremiumEntitlementManager.isPremiumEffective(getApplication())) return true
        emitToast("$featureName is an ACE Premium feature.")
        return false
    }

    fun setNightMode(option: NightModeOption) {
        prefs.update { putString("mode_night", option.key) }
        syncPrefsState()
        com.nusantara.injector.util.StatsReporter.trackThemeChange(
            option.key,
            _state.value.settings.accent.name.lowercase()
        )
    }

    fun setAmoled(enabled: Boolean) {
        if (enabled && !requirePremium("AMOLED pure black theme")) return
        prefs.update { putBoolean("theme_amoled", enabled) }
        syncPrefsState()
        com.nusantara.injector.util.StatsReporter.trackThemeChange(
            if (enabled) "amoled" else _state.value.settings.nightMode.key,
            _state.value.settings.accent.name.lowercase()
        )
    }

    fun setAccent(option: AccentOption) {
        if (option != AccentOption.DEFAULT && !requirePremium("Custom accent colors")) return
        prefs.update { putInt("theme_accent_index", option.index) }
        syncPrefsState()
        com.nusantara.injector.util.StatsReporter.trackThemeChange(
            _state.value.settings.nightMode.key,
            option.name.lowercase()
        )
    }

    fun setFont(option: AppFontOption) {
        if (option != AppFontOption.DEFAULT && !requirePremium("Custom app fonts")) return
        prefs.update { putString("app_font", option.key) }
        syncPrefsState()
        com.nusantara.injector.util.StatsReporter.trackThemeChange(
            "${_state.value.settings.nightMode.key}:${option.key}",
            _state.value.settings.accent.name.lowercase()
        )
    }

    fun setNotifSound(key: String) {
        if (key != "chime" && !requirePremium("Custom notification sounds")) return
        prefs.update { putString("notif_sound", key) }
        syncPrefsState()
        NotificationHelper.previewSound(getApplication(), key)
    }

    private val premiumBoolKeys = setOf(
        "data_compression", "auto_ping",
        "kill_switch", "auto_reconnect", "auto_connect_launch", "network_auto_pick",
        "app_lock", "hide_recents", "monthly_wrap_enabled"
    )

    fun updateBoolPref(key: String, value: Boolean) {
        if (key in premiumBoolKeys && value && !requirePremium("This advanced setting")) return
        prefs.update { putBoolean(key, value) }
        if (key == com.nusantara.mdevz.config.SettingsConstants.SPEED_BOOST_KEY) {
            com.nusantara.mdevz.config.Settings(getApplication()).setSpeedBoostEnabled(value)
        }
        syncPrefsState()
    }

    fun setSpeedBoostEnabled(enabled: Boolean) {
        prefs.update { putBoolean(com.nusantara.mdevz.config.SettingsConstants.SPEED_BOOST_KEY, enabled) }
        com.nusantara.mdevz.config.Settings(getApplication()).setSpeedBoostEnabled(enabled)
        syncPrefsState()
        emitToast(
            if (enabled) "Speed Boost enabled — applies on next connect"
            else "Speed Boost disabled — applies on next connect"
        )
    }

    fun setGlobalMuxMode(mode: String) {
        val normalized = when (mode.lowercase()) {
            com.nusantara.mdevz.config.SettingsConstants.MUX_MODE_OFF -> com.nusantara.mdevz.config.SettingsConstants.MUX_MODE_OFF
            com.nusantara.mdevz.config.SettingsConstants.MUX_MODE_ON -> com.nusantara.mdevz.config.SettingsConstants.MUX_MODE_ON
            else -> com.nusantara.mdevz.config.SettingsConstants.MUX_MODE_DEFAULT
        }
        prefs.update { putString(com.nusantara.mdevz.config.SettingsConstants.GLOBAL_MUX_MODE_KEY, normalized) }
        com.nusantara.mdevz.config.Settings(getApplication()).setGlobalMuxMode(normalized)
        syncPrefsState()
        emitToast("MUX mode updated — applies on next connect")
    }

    fun updateIntPref(key: String, value: Int) {
        val isPrem = PremiumEntitlementManager.isPremiumEffective(getApplication())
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
        if (key == com.nusantara.mdevz.config.SettingsConstants.GLOBAL_MUX_MODE_KEY) {
            com.nusantara.mdevz.config.Settings(getApplication()).setGlobalMuxMode(value)
        }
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
        runCatching { com.nusantara.injector.util.UsageStore.get(getApplication()).clearAll() }
        syncPrefsState()
        emitToast("Usage history cleared")
    }

    fun exportConfigJson(options: ExportConfigOptions? = null): String =
        if (options == null) {
            prefs.exportConfigJson()
        } else {
            prefs.exportConfigJson(
                methodOverride = options.method,
                nameOverride = options.name,
                lockedOverride = options.locked,
                password = options.password,
                expiresAtMsOverride = options.expiresAtMs,
                messageOverride = options.message
            )
        }

    fun importConfigJson(raw: String, password: String? = null) {
        val (status, applied) = prefs.importConfigWithStatus(raw, password)
        when (status) {
            is AceConfigCodec.DecodeResult.NeedsPassword -> {
                _state.update {
                    it.copy(
                        pendingImportRaw = raw,
                        pendingImportError = if (password != null) "Please enter a password." else null
                    )
                }
            }
            is AceConfigCodec.DecodeResult.Error -> {
                if (_state.value.pendingImportRaw != null) {
                    _state.update { it.copy(pendingImportError = status.message) }
                } else {
                    emitToast(status.message)
                    addLog(LogLevel.ERROR, "Import failed: ${status.message}")
                }
            }
            is AceConfigCodec.DecodeResult.Success -> {
                syncPrefsState()
                val label = applied?.label ?: "configuration"
                val msg = applied?.message.orEmpty()
                _state.update {
                    it.copy(
                        pendingImportRaw = null,
                        pendingImportError = null,
                        pendingConfigMessage = if (msg.isNotBlank()) label to msg else null
                    )
                }
                emitToast("Imported config: $label")
                addLog(LogLevel.SUCCESS, "Imported config: $label${if (applied?.locked == true) " [locked]" else ""}")
            }
        }
    }

    fun submitImportPassword(password: String) {
        val raw = _state.value.pendingImportRaw ?: return
        importConfigJson(raw, password)
    }

    fun maybeShowInterstitial(activity: Activity?) {
        if (activity == null) return
        UnityAdsManager.showInterstitialIfReady(activity, _state.value.account.isPremium)
    }

    fun setGamingMode(enabled: Boolean) {
        if (_state.value.connectionState.isActive) {
            emitToast("Disconnect first to switch modes")
            return
        }
        if (enabled == _state.value.settings.gamingMode) return
        if (enabled) {
            val s = _state.value.settings
            prefs.update {
                putBoolean("gaming_mode", true)
                putString("gaming_prev_server_id", s.activeServerId)
                putString("gaming_prev_server_name", s.activeServerName)
                putInt("gaming_prev_tunnel_method", s.tunnelMethod.id)
                putString("gaming_prev_v2ray_id", s.activeV2RayId)
            }
            val current = _state.value.servers.find { it.id == s.activeServerId }
            if (current != null && !vpn.aceinjector.pro.by.toxicdeemodder.data.gaming.GamingMode.isPlainSshDirect(current)) {
                emitToast("Gaming Mode uses SSH Direct servers only")
            }
            com.nusantara.injector.util.StatsReporter.trackEvent("gaming_mode_on", null, null, null)
        } else {
            val prefsRaw = getApplication<Application>().getSharedPreferences(AcePreferences.PREFS_NAME, android.content.Context.MODE_PRIVATE)
            val prevId = prefsRaw.getString("gaming_prev_server_id", "").orEmpty()
            prefs.update { putBoolean("gaming_mode", false) }
            val previous = (_state.value.servers + _state.value.savedOfflineTweaks).find { it.id == prevId }
            if (previous != null) {
                prefs.applyServer(previous)
            }
            com.nusantara.injector.util.StatsReporter.trackEvent("gaming_mode_off", null, null, null)
        }
        syncPrefsState()
    }

    fun requestGamingConnect(activity: Activity?) {
        val ctx = getApplication<Application>()
        if (_state.value.account.isPremium || activity == null) {
            startConnection()
            return
        }
        val cooldownMs = vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.gamingAdCooldownMinutes() * 60_000L
        val last = ctx.getSharedPreferences(AcePreferences.PREFS_NAME, android.content.Context.MODE_PRIVATE)
            .getLong("gaming_ad_last_shown_ms", 0L)
        val now = System.currentTimeMillis()
        if (cooldownMs > 0L && last > 0L && now - last < cooldownMs) {
            startConnection()
            return
        }
        UnityAdsManager.showInterstitialIfReady(activity, false) {
            ctx.getSharedPreferences(AcePreferences.PREFS_NAME, android.content.Context.MODE_PRIVATE)
                .edit()
                .putLong("gaming_ad_last_shown_ms", System.currentTimeMillis())
                .apply()
            startConnection()
        }
    }

    fun findBestGamingServer() {
        if (_state.value.connectionState.isActive) {
            emitToast("Disconnect first to change the server")
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(gamingFindingBest = true) }
            val candidates = (_state.value.servers + _state.value.savedOfflineTweaks)
                .distinctBy { it.id }
                .filter { vpn.aceinjector.pro.by.toxicdeemodder.data.gaming.GamingMode.isPlainSshDirect(it) && it.host.isNotBlank() }
            if (candidates.isEmpty()) {
                emitToast("No SSH Direct servers available for Gaming Mode")
                _state.update { it.copy(gamingFindingBest = false) }
                return@launch
            }
            val probed = candidates.map { server ->
                val ms = vpn.aceinjector.pro.by.toxicdeemodder.data.core.HostProbe.tcpPing(server.host, server.port)
                server.copy(latencyMs = ms)
            }
            _state.update { st ->
                st.copy(
                    servers = st.servers.map { existing ->
                        probed.find { it.id == existing.id } ?: existing
                    },
                    gamingFindingBest = false
                )
            }
            val best = vpn.aceinjector.pro.by.toxicdeemodder.data.gaming.GamingMode.pickLowestPing(probed)
            if (best == null) {
                emitToast("Could not measure SSH Direct servers")
            } else {
                applyServer(best)
                emitToast("Best server: ${best.name} (${best.latencyMs} ms)")
            }
        }
    }

    fun dismissWhatsNew() {
        getApplication<Application>().getSharedPreferences(AcePreferences.PREFS_NAME, android.content.Context.MODE_PRIVATE)
            .edit()
            .putBoolean("whats_new_v16_seen", true)
            .apply()
        _state.update { it.copy(showWhatsNewDialog = false) }
    }

    private fun startGamingProbeLoop() {
        gamingProbeJob?.cancel()
        gamingProbeJob = viewModelScope.launch {
            val samples = ArrayDeque<Long>()
            var ok = 0
            var fail = 0
            var lastStatsMs = 0L
            while (true) {
                val gaming = _state.value.settings.gamingMode &&
                    vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.gamingModeEnabled()
                if (gaming) {
                    val host = _state.value.settings.sshHost
                    val port = _state.value.settings.sshPort
                    val ping = if (host.isNotBlank()) {
                        vpn.aceinjector.pro.by.toxicdeemodder.data.core.HostProbe.tcpPing(host, port)
                    } else null
                    if (ping != null) {
                        ok++
                        samples.addLast(ping)
                        while (samples.size > 8) samples.removeFirst()
                    } else if (host.isNotBlank()) {
                        fail++
                    }
                    val jitter = vpn.aceinjector.pro.by.toxicdeemodder.data.gaming.GamingMode.jitterFrom(samples.toList())
                    val loss = vpn.aceinjector.pro.by.toxicdeemodder.data.gaming.GamingMode.lossPercent(ok, fail)
                    val quality = vpn.aceinjector.pro.by.toxicdeemodder.data.gaming.GamingMode.qualityLabel(ping ?: samples.lastOrNull(), jitter, loss)
                    _state.update {
                        it.copy(
                            gamingStats = vpn.aceinjector.pro.by.toxicdeemodder.data.gaming.GamingProbeStats(
                                pingMs = ping ?: samples.lastOrNull(),
                                jitterMs = jitter,
                                packetLossPercent = loss,
                                samples = ok + fail,
                                quality = quality
                            )
                        )
                    }
                    val now = System.currentTimeMillis()
                    if (samples.isNotEmpty() && now - lastStatsMs >= 60_000L) {
                        lastStatsMs = now
                        val avg = samples.average().toInt()
                        runCatching {
                            com.nusantara.injector.util.StatsReporter.trackEvent(
                                "gaming_ping_avg",
                                null,
                                avg,
                                org.json.JSONObject().put("avg_ping_ms", avg)
                            )
                        }
                    }
                    maybeShowGamingIntervalAd()
                }
                delay(3000L)
            }
        }
    }

    private fun maybeShowGamingIntervalAd() {
        val intervalMin = vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.gamingAdIntervalMinutes()
        if (intervalMin <= 0) return
        if (!appInForeground) return
        if (!_state.value.connectionState.isActive) return
        if (_state.value.account.isPremium) return
        val now = System.currentTimeMillis()
        if (now - lastGamingAdMs < intervalMin * 60_000L) return
        lastGamingAdMs = now
        _interstitialRequest.tryEmit(Unit)
    }

    fun resetConfigSetup() {
        if (_state.value.connectionState.isActive) {
            stopConnection("Disconnected to reset config setup")
        }
        prefs.resetConfigSetup()
        syncPrefsState()
        addLog(LogLevel.INFO, "Active tunnel configuration reset")
        emitToast("Config setup cleared")
    }

    fun resetAllSettings() {
        if (_state.value.connectionState.isActive) {
            stopConnection("Disconnected to reset settings")
        }
        prefs.resetDefaults()
        syncPrefsState()
        emitToast("Settings restored to defaults")
    }
}
