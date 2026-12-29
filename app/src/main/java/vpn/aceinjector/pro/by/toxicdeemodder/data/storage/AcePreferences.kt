package vpn.aceinjector.pro.by.toxicdeemodder.data.storage

import android.content.Context
import android.content.SharedPreferences
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.AccountProfile
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ConnectSchedule
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ServerEntry
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ServerUsage
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.TunnelMethod
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.UsageDay
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.V2RayProfile
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AccentOption
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AppFontOption
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.NightModeOption
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AppSettingsSnapshot(
    val onboarded: Boolean = false,
    val tunnelMethod: TunnelMethod = TunnelMethod.SSH_DIRECT,
    val activeServerName: String = "",
    val activeServerId: String = "",
    val activeV2RayId: String = "",
    val sshHost: String = "",
    val sshPort: Int = 22,
    val sshUsername: String = "",
    val sshPassword: String = "",
    val payload: String = "",
    val customPayload: Boolean = false,
    val proxyHost: String = "",
    val proxyPort: Int = 8080,
    val sniHost: String = "",
    val configMessage: String = "",
    val configExpiryMs: Long = 0L,
    val configLocked: Boolean = false,
    val udpgwAddr: String = "127.0.0.1:7300",
    val hy2Endpoint: String = "",
    val slowDnsServer: String = "",
    val slowDnsPubKey: String = "",
    val slowDnsNs: String = "",
    val nightMode: NightModeOption = NightModeOption.SYSTEM,
    val amoled: Boolean = false,
    val accent: AccentOption = AccentOption.DEFAULT,
    val font: AppFontOption = AppFontOption.DEFAULT,
    val notifSound: String = "chime",
    val killSwitch: Boolean = false,
    val autoReconnect: Boolean = false,
    val autoConnectLaunch: Boolean = false,
    val retryCount: Int = 3,
    val hideRecents: Boolean = false,
    val appLockEnabled: Boolean = false,
    val networkAutoPick: Boolean = false,
    val monthlyWrapEnabled: Boolean = false,
    val dataCompression: Boolean = false,
    val autoPing: Boolean = false,
    val pingServer: String = "clients3.google.com",
    val pingIntervalSec: Int = 10,
    val udpForward: Boolean = true,
    val dnsForward: Boolean = true,
    val dnsPrimary: String = "8.8.8.8",
    val dnsSecondary: String = "8.8.4.4",
    val bufferSendKb: Int = 16,
    val bufferRecvKb: Int = 32,
    val speedBoostEnabled: Boolean = false,
    val globalMuxMode: String = "default",
    val splitBypassMode: Boolean = true,
    val splitApps: Set<String> = emptySet(),
    val redactLogs: Boolean = true,
    val hideLogOnStart: Boolean = false,
    val autoClearLogs: Boolean = false,
    val smartDataSaving: Boolean = true,
    val batterySaver: Boolean = false,
    val liveNotifications: Boolean = true,
    val notifChUpdates: Boolean = true,
    val notifChAccount: Boolean = true,
    val notifChServers: Boolean = true,
    val notifChOffers: Boolean = true,
    val dailyAlertMb: Int = 0,
    val monthlyAlertGb: Int = 0,
    val statsOptIn: Boolean = false,
    val favourites: Set<String> = emptySet(),
    val remainingFreeMs: Long = FREE_LIMIT_MS,
    val adConsentDecided: Boolean = false,
    val adConsentGranted: Boolean = false,
    val rewardedCooldownUntilMs: Long = 0L,
    val serverPickerUnlocked: Boolean = false,
    val walkthroughSeen: Boolean = false,
    val selectedAppIcon: String = "default",
    val newDeviceAlertEnabled: Boolean = true,
    val autoUpdate: Boolean = true,
    val gamingMode: Boolean = false
) {
    companion object {
        const val FREE_LIMIT_MS = 30L * 60L * 1000L
        const val REWARD_MS = 60L * 60L * 1000L
        const val AD_COOLDOWN_MS = 30L * 1000L
        const val HOUR_MS = 60L * 60L * 1000L
    }
}

class AcePreferences(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = run {
        migrateFromV14IfNeeded(appContext)
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    companion object {
        const val PREFS_NAME = "ace_injector_v15_prefs"
        private const val LEGACY_PREFS_NAME = "ace_injector_v14_prefs"
        private const val KEY_MIGRATED_FROM_V14 = "migrated_from_v14"
        private val MIGRATION_LOCK = Any()

        /**
         * One-time copy from ace_injector_v14_prefs -> ace_injector_v15_prefs.
         * Skips only when migrated_from_v14 is already true. If the v15 store
         * already has keys, copies only missing keys from v14 without
         * overwriting v15 values or writing to v14, preserving every supported
         * SharedPreferences type.
         */
        @JvmStatic
        fun migrateFromV14IfNeeded(context: Context) {
            synchronized(MIGRATION_LOCK) {
                val appCtx = context.applicationContext
                val v15 = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                if (v15.getBoolean(KEY_MIGRATED_FROM_V14, false)) return
                val legacyFile = File(appCtx.applicationInfo.dataDir, "shared_prefs/$LEGACY_PREFS_NAME.xml")
                if (!legacyFile.exists()) return
                val v14 = appCtx.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
                val all = v14.all
                val editor = v15.edit()
                for ((key, value) in all) {
                    if (v15.contains(key)) continue
                    when (value) {
                        is Boolean -> editor.putBoolean(key, value)
                        is Int -> editor.putInt(key, value)
                        is Long -> editor.putLong(key, value)
                        is Float -> editor.putFloat(key, value)
                        is String -> editor.putString(key, value)
                        is Set<*> -> {
                            @Suppress("UNCHECKED_CAST")
                            val stringSet = value.filterIsInstance<String>().toSet()
                            editor.putStringSet(key, stringSet)
                        }
                    }
                }
                editor.putBoolean(KEY_MIGRATED_FROM_V14, true)
                editor.commit()
            }
        }
    }

    fun loadSettings(): AppSettingsSnapshot = AppSettingsSnapshot(
        onboarded = prefs.getBoolean("onboarded", false),
        tunnelMethod = TunnelMethod.fromId(prefs.getInt("tunnel_method", 0)),
        activeServerName = prefs.getString("current_server_name", "").orEmpty(),
        activeServerId = prefs.getString("current_server_id", "").orEmpty(),
        activeV2RayId = prefs.getString("active_v2ray_id", "").orEmpty(),
        sshHost = prefs.getString("ssh_host", "").orEmpty(),
        sshPort = prefs.getInt("ssh_port", 22),
        sshUsername = prefs.getString("ssh_user", "").orEmpty(),
        sshPassword = prefs.getString("ssh_pass_enc", "")?.takeIf { it.isNotBlank() }?.let { KeystoreCrypto.decrypt(it) }.orEmpty(),
        payload = prefs.getString("payload", "").orEmpty(),
        customPayload = prefs.getBoolean("custom_payload", false),
        proxyHost = prefs.getString("proxy_host", "").orEmpty(),
        proxyPort = prefs.getInt("proxy_port", 8080),
        sniHost = prefs.getString("sni_host", "").orEmpty(),
        configMessage = vpn.aceinjector.pro.by.toxicdeemodder.util.NoteLimits.cap(prefs.getString("config_msg", "").orEmpty()),
        configExpiryMs = prefs.getLong("config_expiry_ms", 0L),
        configLocked = prefs.getBoolean("config_locked", false),
        udpgwAddr = prefs.getString("udpgw_addr", "127.0.0.1:7300").orEmpty(),
        hy2Endpoint = prefs.getString("hy2_endpoint", "").orEmpty(),
        slowDnsServer = prefs.getString("slowdns_server", "").orEmpty(),
        slowDnsPubKey = prefs.getString("slowdns_pubkey", "").orEmpty(),
        slowDnsNs = prefs.getString("slowdns_ns", "").orEmpty(),
        nightMode = NightModeOption.fromKey(prefs.getString("mode_night", "system").orEmpty()),
        amoled = prefs.getBoolean("theme_amoled", false),
        accent = AccentOption.fromIndex(prefs.getInt("theme_accent_index", 0)),
        font = AppFontOption.fromKey(prefs.getString("app_font", "").orEmpty()),
        notifSound = prefs.getString("notif_sound", "chime").orEmpty(),
        killSwitch = prefs.getBoolean("kill_switch", false),
        autoReconnect = prefs.getBoolean("auto_reconnect", false),
        autoConnectLaunch = prefs.getBoolean("auto_connect_launch", false),
        retryCount = prefs.getInt("retry_count", 3),
        hideRecents = prefs.getBoolean("hide_recents", false),
        appLockEnabled = prefs.getBoolean("app_lock", false),
        networkAutoPick = prefs.getBoolean("network_auto_pick", false),
        monthlyWrapEnabled = prefs.getBoolean("monthly_wrap_enabled", false),
        dataCompression = prefs.getBoolean("data_compression", false),
        autoPing = prefs.getBoolean("auto_ping", false),
        pingServer = prefs.getString("ping_server", "clients3.google.com").orEmpty(),
        pingIntervalSec = prefs.getInt("ping_interval", 10),
        udpForward = prefs.getBoolean("udp_forward", true),
        dnsForward = prefs.getBoolean("dns_forward", true),
        dnsPrimary = prefs.getString("dns_primary", "8.8.8.8").orEmpty(),
        dnsSecondary = prefs.getString("dns_secondary", "8.8.4.4").orEmpty(),
        bufferSendKb = prefs.getInt("buffer_send_kb", 16),
        bufferRecvKb = prefs.getInt("buffer_recv_kb", 32),
        speedBoostEnabled = prefs.getBoolean("speed_boost_enabled", false),
        globalMuxMode = prefs.getString("global_mux_mode", "default").orEmpty().ifBlank { "default" },
        splitBypassMode = prefs.getBoolean("split_bypass_mode", true),
        splitApps = prefs.getStringSet("split_apps", emptySet())?.toSet().orEmpty(),
        redactLogs = prefs.getBoolean("redact_logs", true),
        hideLogOnStart = prefs.getBoolean("hide_log", false),
        autoClearLogs = prefs.getBoolean("auto_clear_logs", false),
        smartDataSaving = prefs.getBoolean("smart_data_saving", true),
        batterySaver = prefs.getBoolean("battery_saver", false),
        liveNotifications = prefs.getBoolean("live_notifications", true),
        notifChUpdates = prefs.getBoolean("notif_ch_updates", true),
        notifChAccount = prefs.getBoolean("notif_ch_account", true),
        notifChServers = prefs.getBoolean("notif_ch_servers", true),
        notifChOffers = prefs.getBoolean("notif_ch_offers", true),
        dailyAlertMb = prefs.getInt("daily_alert_mb", 0),
        monthlyAlertGb = prefs.getInt("monthly_alert_gb", 0),
        statsOptIn = prefs.getBoolean("stats_opt_in", false),
        favourites = prefs.getStringSet("fav_servers", emptySet())?.toSet().orEmpty(),
        remainingFreeMs = prefs.getLong("remaining_free_ms", AppSettingsSnapshot.FREE_LIMIT_MS),
        adConsentDecided = prefs.getBoolean("ad_consent_decided", false),
        adConsentGranted = prefs.getBoolean("ad_consent_granted", false),
        rewardedCooldownUntilMs = prefs.getLong("rewarded_cooldown_until_ms", 0L),
        serverPickerUnlocked = prefs.getBoolean("server_picker_unlocked", false),
        walkthroughSeen = prefs.getBoolean("walkthrough_seen", false),
        selectedAppIcon = prefs.getString("selected_app_icon", "default").orEmpty().ifBlank { "default" },
        newDeviceAlertEnabled = prefs.getBoolean("new_device_alert_enabled", true),
        autoUpdate = prefs.getBoolean("auto_update", true),
        gamingMode = prefs.getBoolean("gaming_mode", false)
    )

    fun migrateFreeLimitIfNeeded() {
        if (!prefs.getBoolean("free_limit_30m_migrated", false)) {
            val current = prefs.getLong("remaining_free_ms", AppSettingsSnapshot.FREE_LIMIT_MS)
            val bumped = current.coerceAtLeast(AppSettingsSnapshot.FREE_LIMIT_MS)
            update {
                putLong("remaining_free_ms", bumped)
                putBoolean("free_limit_30m_migrated", true)
            }
        }
    }

    /**
     * One-time v15 migration: previous v14 builds saved udp_forward=false and
     * dns_forward=false by default, which broke streaming/uploads (TikTok, YouTube).
     * Enable both for all users once while keeping them user-toggleable afterward.
     */
    fun migrateNetworkingDefaultsIfNeeded() {
        if (!prefs.getBoolean("v15_dns_udp_default_migrated", false)) {
            update {
                putBoolean("udp_forward", true)
                putBoolean("dns_forward", true)
                putBoolean("v15_dns_udp_default_migrated", true)
            }
        }
    }

    fun update(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(block).apply()
    }

    fun setSshPassword(password: String) {
        val enc = if (password.isBlank()) "" else KeystoreCrypto.encrypt(password)
        prefs.edit().putString("ssh_pass_enc", enc).apply()
    }

    fun applyServer(server: ServerEntry) {
        update {
            putString("current_server_name", server.name)
            putString("current_server_id", server.id)
            putInt("tunnel_method", TunnelMethod.fromServerType(server.tunnelType).id)
            if (!server.isV2Ray) {
                putString("ssh_host", server.host)
                putInt("ssh_port", if (server.port > 0) server.port else 443)
                putString("ssh_user", server.username)
                putString("ssh_pass_enc", if (server.password.isBlank()) "" else KeystoreCrypto.encrypt(server.password))
                putString("payload", server.payload)
                putBoolean("custom_payload", server.payload.isNotBlank())
                putString("sni_host", server.sni)
                putString("proxy_host", server.proxyHost)
                putInt("proxy_port", if (server.proxyPort > 0) server.proxyPort else 8080)
                putBoolean("config_locked", server.locked)
            }
        }
    }

    fun resetConfigSetup() {
        update {
            putInt("tunnel_method", TunnelMethod.SSH_DIRECT.id)
            remove("current_server_name")
            remove("current_server_id")
            remove("active_v2ray_id")
            remove("ssh_host")
            putInt("ssh_port", 22)
            remove("ssh_user")
            remove("ssh_pass_enc")
            remove("payload")
            putBoolean("custom_payload", false)
            remove("proxy_host")
            putInt("proxy_port", 8080)
            remove("sni_host")
            remove("config_msg")
            remove("config_expiry_ms")
            putBoolean("config_locked", false)
            putString("udpgw_addr", "127.0.0.1:7300")
            remove("hy2_endpoint")
            remove("slowdns_server")
            remove("slowdns_pubkey")
            remove("slowdns_ns")
        }
    }

    fun hasSeenWelcomePopup(): Boolean = prefs.getBoolean("welcome_popup_seen", false)
    fun markWelcomePopupSeen() { update { putBoolean("welcome_popup_seen", true) } }

    fun hasSeenWalkthrough(): Boolean = prefs.getBoolean("walkthrough_seen", false)
    fun markWalkthroughSeen() { update { putBoolean("walkthrough_seen", true) } }

    fun incrementAppOpenCount(): Int {
        val next = prefs.getInt("app_open_count", 0) + 1
        update { putInt("app_open_count", next) }
        return next
    }

    fun resetDefaults() {
        val onboarded = prefs.getBoolean("onboarded", true)
        val remaining = prefs.getLong("remaining_free_ms", AppSettingsSnapshot.FREE_LIMIT_MS)
        val consentDecided = prefs.getBoolean("ad_consent_decided", false)
        val consentGranted = prefs.getBoolean("ad_consent_granted", false)
        val cooldown = prefs.getLong("rewarded_cooldown_until_ms", 0L)
        val welcomeSeen = prefs.getBoolean("welcome_popup_seen", false)
        val walkthroughSeen = prefs.getBoolean("walkthrough_seen", false)
        val pickerUnlocked = prefs.getBoolean("server_picker_unlocked", false)
        val savedTweaks = prefs.getString("saved_offline_tweaks_json", "[]") ?: "[]"
        val selectedIcon = prefs.getString("selected_app_icon", "default") ?: "default"
        val dismissedAnns = prefs.getStringSet("dismissed_announcement_ids", emptySet())?.toSet().orEmpty()
        val knownDevs = prefs.getStringSet("known_device_ids", emptySet())?.toSet().orEmpty()
        val devSeeded = prefs.getBoolean("known_devices_seeded", false)
        val migratedFromV14 = prefs.getBoolean("migrated_from_v14", false)
        val giftEvaluated = prefs.getBoolean("welcome_gift_evaluated", false)
        val giftGranted = prefs.getBoolean("welcome_gift_granted", false)
        val giftMinutes = prefs.getInt("welcome_gift_minutes", 0)
        val giftDialogSeen = prefs.getBoolean("welcome_gift_dialog_seen", false)
        val freshCandidate = prefs.getBoolean("fresh_install_candidate", false)
        val editor = prefs.edit().clear()
            .putBoolean("onboarded", onboarded)
            .putLong("remaining_free_ms", remaining)
            .putBoolean("ad_consent_decided", consentDecided)
            .putBoolean("ad_consent_granted", consentGranted)
            .putLong("rewarded_cooldown_until_ms", cooldown)
            .putBoolean("welcome_popup_seen", welcomeSeen)
            .putBoolean("walkthrough_seen", walkthroughSeen)
            .putBoolean("server_picker_unlocked", pickerUnlocked)
            .putString("saved_offline_tweaks_json", savedTweaks)
            .putString("selected_app_icon", selectedIcon)
            .putStringSet("dismissed_announcement_ids", dismissedAnns)
            .putStringSet("known_device_ids", knownDevs)
            .putBoolean("known_devices_seeded", devSeeded)
            .putBoolean("new_device_alert_enabled", true)
            .putBoolean("free_limit_30m_migrated", true)
            .putBoolean("v15_dns_udp_default_migrated", true)
            .putBoolean("welcome_gift_evaluated", giftEvaluated)
            .putBoolean("welcome_gift_granted", giftGranted)
            .putInt("welcome_gift_minutes", giftMinutes)
            .putBoolean("welcome_gift_dialog_seen", giftDialogSeen)
            .putBoolean("fresh_install_candidate", freshCandidate)
            .putBoolean("auto_update", true)
        if (migratedFromV14) {
            editor.putBoolean("migrated_from_v14", true)
        }
        editor.apply()
    }

    // ---- Account & PKCE ----
    fun loadAccount(): AccountProfile = AccountProfile(
        isAuthenticated = !prefs.getString("access_token_enc", "").isNullOrBlank(),
        isGuest = prefs.getBoolean("is_guest", true),
        userId = prefs.getString("user_id", "").orEmpty(),
        email = prefs.getString("user_email", "").orEmpty(),
        displayName = prefs.getString("display_name", "Guest session").orEmpty(),
        username = prefs.getString("public_username", "").orEmpty(),
        plan = prefs.getString("plan", "free").orEmpty(),
        planExpiresAtMs = prefs.getLong("plan_expires_at", 0L),
        referralCode = prefs.getString("referral_code", "").orEmpty(),
        invitedCount = prefs.getInt("invited_count", 0)
    )

    fun saveSession(
        accessToken: String,
        refreshToken: String,
        userId: String,
        email: String,
        displayName: String
    ) {
        update {
            putString("access_token_enc", if (accessToken.isBlank()) "" else KeystoreCrypto.encrypt(accessToken))
            putString("refresh_token_enc", if (refreshToken.isBlank()) "" else KeystoreCrypto.encrypt(refreshToken))
            putString("user_id", userId)
            putString("user_email", email)
            putString("display_name", displayName.ifBlank { email.substringBefore("@").ifBlank { "Account" } })
            putBoolean("is_guest", false)
            putBoolean("onboarded", true)
        }
    }

    fun updatePlan(plan: String, expiresAtMs: Long) {
        update {
            putString("plan", plan)
            putLong("plan_expires_at", expiresAtMs)
        }
    }

    fun accessToken(): String = prefs.getString("access_token_enc", "")
        ?.takeIf { it.isNotBlank() }?.let { KeystoreCrypto.decrypt(it) }.orEmpty()

    fun refreshToken(): String = prefs.getString("refresh_token_enc", "")
        ?.takeIf { it.isNotBlank() }?.let { KeystoreCrypto.decrypt(it) }.orEmpty()

    fun storePkceVerifier(verifier: String) {
        update { putString("pkce_verifier", verifier) }
    }

    fun consumePkceVerifier(): String {
        val v = prefs.getString("pkce_verifier", "").orEmpty()
        update { remove("pkce_verifier") }
        return v
    }

    fun logout() {
        update {
            remove("access_token_enc")
            remove("refresh_token_enc")
            remove("user_id")
            remove("user_email")
            putString("display_name", "Guest session")
            putString("plan", "free")
            putLong("plan_expires_at", 0L)
            putBoolean("is_guest", true)
        }
        vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager
            .clearOnLogoutOrAccountSwitch(appContext)
    }

    // ---- Schedules ----
    fun loadSchedules(): List<ConnectSchedule> {
        val raw = prefs.getString("schedules_json", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { ConnectSchedule.fromJson(it) }
            }
        }.getOrDefault(emptyList())
    }

    fun saveSchedules(list: List<ConnectSchedule>) {
        val arr = JSONArray()
        list.take(5).forEach { arr.put(it.toJson()) }
        update { putString("schedules_json", arr.toString()) }
    }

    // ---- Offline servers cache ----
    private fun serversCacheFile(): File {
        val dir = File(appContext.filesDir, "downloaded_configs")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "servers.json")
    }

    fun saveOfflineServers(servers: List<ServerEntry>): Boolean = runCatching {
        val arr = JSONArray()
        servers.forEach { arr.put(it.toJson()) }
        serversCacheFile().writeText(arr.toString())
        true
    }.getOrDefault(false)

    fun loadOfflineServers(): List<ServerEntry> = runCatching {
        val f = serversCacheFile()
        if (!f.exists()) return emptyList()
        val arr = JSONArray(f.readText())
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { ServerEntry.fromJson(it) } }
    }.getOrDefault(emptyList())

    // ---- One-time ad unlock for server picker & downloaded offline tweaks ----
    fun isServerPickerUnlocked(): Boolean = prefs.getBoolean("server_picker_unlocked", false)

    fun setServerPickerUnlocked(unlocked: Boolean) {
        update { putBoolean("server_picker_unlocked", unlocked) }
    }

    fun loadSavedOfflineTweaks(): List<ServerEntry> = runCatching {
        val raw = prefs.getString("saved_offline_tweaks_json", "[]") ?: "[]"
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { ServerEntry.fromJson(it) } }
    }.getOrDefault(emptyList())

    fun saveOfflineTweak(server: ServerEntry) {
        val current = loadSavedOfflineTweaks().toMutableList()
        val idx = current.indexOfFirst { it.id == server.id }
        if (idx >= 0) current[idx] = server else current.add(0, server)
        val arr = JSONArray()
        current.forEach { arr.put(it.toJson()) }
        update { putString("saved_offline_tweaks_json", arr.toString()) }
    }

    fun removeOfflineTweak(serverId: String) {
        val updated = loadSavedOfflineTweaks().filterNot { it.id == serverId }
        val arr = JSONArray()
        updated.forEach { arr.put(it.toJson()) }
        update { putString("saved_offline_tweaks_json", arr.toString()) }
    }

    fun isTweakSavedOffline(serverId: String): Boolean =
        loadSavedOfflineTweaks().any { it.id == serverId }

    // ---- Encrypted V2Ray Profiles ----
    fun loadV2RayProfiles(): List<V2RayProfile> {
        val enc = prefs.getString("v2ray_profiles_enc", "").orEmpty()
        if (enc.isBlank()) return emptyList()
        val raw = KeystoreCrypto.decrypt(enc) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { V2RayProfile.fromJson(it) } }
        }.getOrDefault(emptyList())
    }

    fun saveV2RayProfiles(profiles: List<V2RayProfile>) {
        val arr = JSONArray()
        profiles.forEach { arr.put(it.toJson()) }
        val enc = KeystoreCrypto.encrypt(arr.toString())
        update { putString("v2ray_profiles_enc", enc) }
    }

    // ---- Read/hidden notifications ----
    fun readNotifIds(): Set<String> = prefs.getStringSet("notif_read_ids", emptySet())?.toSet().orEmpty()
    fun hiddenNotifIds(): Set<String> = prefs.getStringSet("notif_hidden_ids", emptySet())?.toSet().orEmpty()
    fun markNotifRead(id: String) {
        update { putStringSet("notif_read_ids", readNotifIds() + id) }
    }
    fun markAllNotifsRead(ids: Collection<String>) {
        update { putStringSet("notif_read_ids", readNotifIds() + ids) }
    }
    fun hideNotif(id: String) {
        update { putStringSet("notif_hidden_ids", hiddenNotifIds() + id) }
    }
    fun hideAllNotifs(ids: Collection<String>) {
        update { putStringSet("notif_hidden_ids", hiddenNotifIds() + ids) }
    }

    // ---- Announcements ----
    fun dismissedAnnouncementIds(): Set<String> =
        prefs.getStringSet("dismissed_announcement_ids", emptySet())?.toSet().orEmpty()

    fun dismissAnnouncement(id: Long) {
        update { putStringSet("dismissed_announcement_ids", dismissedAnnouncementIds() + id.toString()) }
    }

    // ---- App icon (Premium) ----
    fun selectedAppIcon(): String =
        prefs.getString("selected_app_icon", "default").orEmpty().ifBlank { "default" }

    fun setSelectedAppIcon(id: String) {
        update { putString("selected_app_icon", id) }
    }

    // ---- New device sign-in alert (Premium) ----
    fun isNewDeviceAlertEnabled(): Boolean =
        prefs.getBoolean("new_device_alert_enabled", true)

    fun setNewDeviceAlertEnabled(enabled: Boolean) {
        update { putBoolean("new_device_alert_enabled", enabled) }
    }

    fun isDeviceBaselineSeeded(): Boolean =
        prefs.getBoolean("known_devices_seeded", false)

    fun knownDeviceIds(): Set<String> =
        prefs.getStringSet("known_device_ids", emptySet())?.toSet().orEmpty()

    fun saveKnownDeviceIds(ids: Set<String>, seeded: Boolean = true) {
        update {
            putStringSet("known_device_ids", ids.toSet())
            putBoolean("known_devices_seeded", seeded)
        }
    }

    fun clearDeviceBaseline() {
        update {
            remove("known_device_ids")
            putBoolean("known_devices_seeded", false)
        }
    }

    // ---- Config export/import helper (.acei & JSON) ----
    fun exportConfigJson(
        methodOverride: TunnelMethod? = null,
        nameOverride: String? = null,
        lockedOverride: Boolean? = null,
        password: String = "",
        expiresAtMsOverride: Long? = null,
        messageOverride: String? = null
    ): String {
        val s = loadSettings()
        val method = methodOverride ?: s.tunnelMethod
        val activeV2Ray = if (method == TunnelMethod.V2RAY) {
            s.activeV2RayId.takeIf { it.isNotBlank() }?.let { id ->
                loadV2RayProfiles().find { it.id == id }
            }
        } else null
        return vpn.aceinjector.pro.by.toxicdeemodder.data.core.AceConfigCodec.encodeAcei(
            name = (nameOverride ?: s.activeServerName).ifBlank { method.shortLabel },
            tunnelMethod = method,
            sshHost = s.sshHost,
            sshPort = s.sshPort,
            sshUser = s.sshUsername,
            sshPass = s.sshPassword,
            payload = s.payload,
            customPayload = s.customPayload,
            proxyHost = s.proxyHost,
            proxyPort = s.proxyPort,
            sniHost = s.sniHost,
            udpgwAddr = s.udpgwAddr,
            hy2Endpoint = s.hy2Endpoint,
            slowDnsServer = s.slowDnsServer,
            slowDnsPubKey = s.slowDnsPubKey,
            slowDnsNs = s.slowDnsNs,
            message = messageOverride ?: s.configMessage,
            expiresAtMs = expiresAtMsOverride ?: s.configExpiryMs,
            locked = lockedOverride ?: s.configLocked,
            v2rayProfile = activeV2Ray,
            password = password
        )
    }

    data class AppliedImport(val label: String, val message: String, val locked: Boolean)

    fun importConfigWithStatus(
        raw: String,
        password: String? = null
    ): Pair<vpn.aceinjector.pro.by.toxicdeemodder.data.core.AceConfigCodec.DecodeResult, AppliedImport?> {
        return when (val res = vpn.aceinjector.pro.by.toxicdeemodder.data.core.AceConfigCodec.decodeWithStatus(raw, password)) {
            is vpn.aceinjector.pro.by.toxicdeemodder.data.core.AceConfigCodec.DecodeResult.Success -> {
                val applied = applyDecodedPayload(res.payload, res.message)
                res to applied
            }
            else -> res to null
        }
    }

    fun importConfigJson(raw: String, password: String? = null): Result<String> {
        return vpn.aceinjector.pro.by.toxicdeemodder.data.core.AceConfigCodec.decode(raw, password).map { parsed ->
            applyDecodedPayload(parsed, "").label
        }
    }

    private fun applyDecodedPayload(
        parsed: vpn.aceinjector.pro.by.toxicdeemodder.data.core.AceConfigCodec.ImportPayload,
        message: String
    ): AppliedImport = when (parsed) {
        is vpn.aceinjector.pro.by.toxicdeemodder.data.core.AceConfigCodec.ImportPayload.TunnelConfig -> {
            update {
                putInt("tunnel_method", parsed.tunnelMethod)
                putString("current_server_name", parsed.name)
                remove("active_v2ray_id")
                putString("ssh_host", parsed.sshHost)
                putInt("ssh_port", parsed.sshPort)
                putString("ssh_user", parsed.sshUser)
                putString(
                    "ssh_pass_enc",
                    if (parsed.sshPass.isBlank()) "" else KeystoreCrypto.encrypt(parsed.sshPass)
                )
                putString("payload", parsed.payload)
                putBoolean("custom_payload", parsed.customPayload)
                putString("proxy_host", parsed.proxyHost)
                putInt("proxy_port", parsed.proxyPort)
                putString("sni_host", parsed.sniHost)
                putString("udpgw_addr", parsed.udpgwAddr)
                putString("hy2_endpoint", parsed.hy2Endpoint)
                putString("slowdns_server", parsed.slowDnsServer)
                putString("slowdns_pubkey", parsed.slowDnsPubKey)
                putString("slowdns_ns", parsed.slowDnsNs)
                putString("config_msg", vpn.aceinjector.pro.by.toxicdeemodder.util.NoteLimits.cap(parsed.message))
                putLong("config_expiry_ms", parsed.expiresAtMs)
                putBoolean("config_locked", parsed.locked)
            }
            AppliedImport(
                label = parsed.name,
                message = vpn.aceinjector.pro.by.toxicdeemodder.util.NoteLimits.cap(parsed.message.ifBlank { message }),
                locked = parsed.locked
            )
        }
        is vpn.aceinjector.pro.by.toxicdeemodder.data.core.AceConfigCodec.ImportPayload.V2RayBundle -> {
            val existing = loadV2RayProfiles().toMutableList()
            parsed.profiles.forEach { profile ->
                val idx = existing.indexOfFirst { it.id == profile.id }
                if (idx >= 0) existing[idx] = profile else existing.add(0, profile)
            }
            saveV2RayProfiles(existing)
            val first = parsed.profiles.first()
            update {
                putString("active_v2ray_id", first.id)
                putString("current_server_name", first.name.ifBlank { first.badge })
                putInt("tunnel_method", TunnelMethod.V2RAY.id)
                putString("config_msg", vpn.aceinjector.pro.by.toxicdeemodder.util.NoteLimits.cap(parsed.message))
                putLong("config_expiry_ms", parsed.expiresAtMs)
                putBoolean("config_locked", parsed.locked || first.locked)
            }
            AppliedImport(
                label = if (parsed.profiles.size == 1) {
                    "V2Ray profile: ${first.name.ifBlank { first.badge }}"
                } else {
                    "${parsed.profiles.size} V2Ray profiles"
                },
                message = vpn.aceinjector.pro.by.toxicdeemodder.util.NoteLimits.cap(parsed.message.ifBlank { message }),
                locked = parsed.locked || first.locked
            )
        }
    }
}

class UsageStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ace_usage_store", Context.MODE_PRIVATE)
    private val fmt = SimpleDateFormat("yyyyMMdd", Locale.US)

    fun todayKey(): String = fmt.format(Date())

    fun recordSession(
        serverName: String,
        rxBytes: Long,
        txBytes: Long,
        durationMs: Long,
        newSession: Boolean = true
    ) {
        if (rxBytes <= 0 && txBytes <= 0 && durationMs <= 0 && !newSession) return
        val key = todayKey()
        val days = loadDays().associateBy { it.dateKey }.toMutableMap()
        val prev = days[key] ?: UsageDay(key)
        days[key] = prev.copy(
            rxBytes = prev.rxBytes + rxBytes.coerceAtLeast(0L),
            txBytes = prev.txBytes + txBytes.coerceAtLeast(0L),
            durationMs = prev.durationMs + durationMs.coerceAtLeast(0L),
            sessions = prev.sessions + if (newSession) 1 else 0
        )
        saveDays(days.values.sortedBy { it.dateKey }.takeLast(90))

        if (serverName.isNotBlank()) {
            val servers = loadServers().associateBy { it.serverName }.toMutableMap()
            val prevS = servers[serverName] ?: ServerUsage(serverName)
            servers[serverName] = prevS.copy(
                bytes = prevS.bytes + (rxBytes + txBytes).coerceAtLeast(0L),
                sessions = prevS.sessions + if (newSession) 1 else 0
            )
            saveServers(servers.values.sortedByDescending { it.bytes }.take(20))
        }
    }

    fun loadDays(): List<UsageDay> {
        val raw = prefs.getString("days_json", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                UsageDay(
                    dateKey = o.optString("k"),
                    rxBytes = o.optLong("rx"),
                    txBytes = o.optLong("tx"),
                    durationMs = o.optLong("dur"),
                    sessions = o.optInt("s")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun loadServers(): List<ServerUsage> {
        val raw = prefs.getString("servers_json", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                ServerUsage(
                    serverName = o.optString("n"),
                    bytes = o.optLong("b"),
                    sessions = o.optInt("s")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    private fun saveDays(list: List<UsageDay>) {
        val arr = JSONArray()
        list.forEach { d ->
            arr.put(JSONObject().apply {
                put("k", d.dateKey)
                put("rx", d.rxBytes)
                put("tx", d.txBytes)
                put("dur", d.durationMs)
                put("s", d.sessions)
            })
        }
        prefs.edit().putString("days_json", arr.toString()).apply()
    }

    private fun saveServers(list: List<ServerUsage>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(JSONObject().apply {
                put("n", s.serverName)
                put("b", s.bytes)
                put("s", s.sessions)
            })
        }
        prefs.edit().putString("servers_json", arr.toString()).apply()
    }
}
