package vpn.aceinjector.pro.by.toxicdeemodder.data.account

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.nusantara.injector.account.AccountManager
import com.nusantara.injector.account.SupabaseAccountClient
import com.nusantara.injector.util.AppLockManager
import com.nusantara.injector.util.KillSwitchManager
import com.nusantara.injector.util.MonthlyWrapManager
import com.nusantara.injector.util.NetState
import com.nusantara.injector.util.StatsReporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AcePreferences
import vpn.aceinjector.pro.by.toxicdeemodder.util.AppIconHelper
import vpn.aceinjector.pro.by.toxicdeemodder.util.AppIconOption
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

enum class EntitlementReason(val key: String) {
    ACTIVE("active"),
    FREE("free"),
    EXPIRED("expired"),
    CANCELLED("cancelled"),
    SERVER_DISABLED("server_disabled"),
    GRACE_EXCEEDED("grace_exceeded"),
    CLOCK_TAMPER("clock_tamper")
}

data class EntitlementEvaluation(
    val effective: Boolean,
    val reason: EntitlementReason
)

/**
 * Central offline + online Premium entitlement enforcer.
 *
 * Stores local entitlement state in [AcePreferences.PREFS_NAME]
 * (`ace_injector_v15_prefs`) without renaming any existing `ace_account` keys:
 * - `plan_expires_at_ms`
 * - `last_server_verified_ms`
 * - `last_verified_elapsed_ms`
 * - `premium_effective`
 * - `premium_enabled_server`
 * - `premium_saved_settings`
 */
object PremiumEntitlementManager {
    private const val TAG = "ACE_ENTITLEMENT"
    private const val WORK_NAME = "ace_premium_entitlement_check"

    // Keys stored in ace_injector_v15_prefs
    const val KEY_PLAN_EXPIRES_AT_MS = "plan_expires_at_ms"
    const val KEY_LAST_SERVER_VERIFIED_MS = "last_server_verified_ms"
    const val KEY_LAST_VERIFIED_ELAPSED_MS = "last_verified_elapsed_ms"
    const val KEY_LAST_VERIFIED_DEVICE_WALL_MS = "last_verified_device_wall_ms"
    const val KEY_PREMIUM_EFFECTIVE = "premium_effective"
    const val KEY_PREMIUM_ENABLED_SERVER = "premium_enabled_server"
    const val KEY_SAVED_SETTINGS = "premium_saved_settings"
    const val KEY_EXPIRED_NOTICE_PENDING = "premium_expired_notice_pending"
    const val KEY_EXPIRED_REASON = "premium_expired_reason"
    const val KEY_LAST_ONLINE_CHECK_MS = "premium_last_online_check_ms"
    private const val KEY_DOWNGRADED = "premium_downgraded"
    private const val KEY_HAD_EFFECTIVE_PREMIUM = "premium_had_effective"

    const val OFFLINE_GRACE_MS = 7L * 24L * 60L * 60L * 1000L
    const val CLOCK_ROLLBACK_TOLERANCE_MS = 5L * 60L * 1000L
    const val ONLINE_DEBOUNCE_MS = 2L * 60L * 1000L
    const val ONLINE_REFRESH_INTERVAL_MS = 6L * 60L * 60L * 1000L
    const val OFFLINE_CHECK_INTERVAL_MS = 15L * 60L * 1000L

    private const val FREE_DEFAULT_DNS_PRIMARY = "8.8.8.8"
    private const val FREE_DEFAULT_DNS_SECONDARY = "8.8.4.4"
    private const val FREE_DEFAULT_RETRY_COUNT = 3
    private const val FREE_DEFAULT_BUFFER_SEND_KB = 16
    private const val FREE_DEFAULT_BUFFER_RECV_KB = 32

    private val LOCK = Any()
    private val onlineInFlight = AtomicBoolean(false)
    private val tickerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serviceTickerJob: Job? = null

    private val _stateVersion = MutableStateFlow(0)
    val stateVersion: StateFlow<Int> = _stateVersion.asStateFlow()

    @JvmStatic
    var clockWallProvider: () -> Long = { System.currentTimeMillis() }

    @JvmStatic
    var clockElapsedProvider: () -> Long = { SystemClock.elapsedRealtime() }

    private fun v15Prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)

    private fun featuresPrefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences("ace_features", Context.MODE_PRIVATE)

    private fun bumpStateVersion() {
        _stateVersion.update { it + 1 }
    }

    /**
     * Pure offline entitlement evaluation function (unit-testable).
     */
    @JvmStatic
    fun evaluateEntitlement(
        plan: String,
        planExpiresAtMs: Long,
        lastServerVerifiedMs: Long,
        lastVerifiedElapsedMs: Long,
        premiumEnabledServer: Boolean,
        nowWallMs: Long,
        nowElapsedMs: Long,
        signatureValid: Boolean = true,
        lastVerifiedDeviceWallMs: Long = lastServerVerifiedMs
    ): EntitlementEvaluation {
        if (!premiumEnabledServer) {
            return EntitlementEvaluation(false, EntitlementReason.SERVER_DISABLED)
        }
        if (!plan.equals("premium", ignoreCase = true)) {
            return EntitlementEvaluation(false, EntitlementReason.FREE)
        }
        if (!signatureValid) {
            return EntitlementEvaluation(false, EntitlementReason.CLOCK_TAMPER)
        }
        // Missing check time is an upgrade/legacy case: stay active unless expiry passed.
        // The 7-day offline grace only applies after a real verification timestamp exists.
        if (lastServerVerifiedMs <= 0L) {
            if (planExpiresAtMs != 0L && planExpiresAtMs <= nowWallMs) {
                return EntitlementEvaluation(false, EntitlementReason.EXPIRED)
            }
            return EntitlementEvaluation(true, EntitlementReason.ACTIVE)
        }
        val deviceAnchorMs = if (lastVerifiedDeviceWallMs > 0L) lastVerifiedDeviceWallMs else lastServerVerifiedMs
        if (nowWallMs < deviceAnchorMs - CLOCK_ROLLBACK_TOLERANCE_MS) {
            return EntitlementEvaluation(false, EntitlementReason.CLOCK_TAMPER)
        }

        val wallAge = nowWallMs - lastServerVerifiedMs
        val hasValidElapsed = lastVerifiedElapsedMs >= 0L && nowElapsedMs >= lastVerifiedElapsedMs

        if (hasValidElapsed) {
            // No reboot since last verification: enforce both monotonic & wall clocks.
            val elapsedAge = nowElapsedMs - lastVerifiedElapsedMs
            val effectiveNow = maxOf(nowWallMs, lastServerVerifiedMs + elapsedAge)
            if (planExpiresAtMs != 0L && planExpiresAtMs <= effectiveNow) {
                return EntitlementEvaluation(false, EntitlementReason.EXPIRED)
            }
            val age = maxOf(wallAge, elapsedAge)
            if (age > OFFLINE_GRACE_MS) {
                return EntitlementEvaluation(false, EntitlementReason.GRACE_EXCEEDED)
            }
        } else {
            // Device rebooted (elapsedRealtime < last_verified_elapsed_ms): fall back to wall-clock only.
            if (planExpiresAtMs != 0L && planExpiresAtMs <= nowWallMs) {
                return EntitlementEvaluation(false, EntitlementReason.EXPIRED)
            }
            if (wallAge > OFFLINE_GRACE_MS) {
                return EntitlementEvaluation(false, EntitlementReason.GRACE_EXCEEDED)
            }
        }

        return EntitlementEvaluation(true, EntitlementReason.ACTIVE)
    }

    /**
     * Evaluates the current persisted entitlement state without any network call.
     */
    @JvmStatic
    @JvmOverloads
    fun evaluate(
        context: Context,
        nowWallMs: Long = clockWallProvider(),
        nowElapsedMs: Long = clockElapsedProvider()
    ): EntitlementEvaluation {
        val appCtx = context.applicationContext
        val sp = v15Prefs(appCtx)
        val plan = AccountManager.rawPlan(appCtx)
        val rawExpiry = AccountManager.rawExpiry(appCtx)
        val expiry = if (sp.contains(KEY_PLAN_EXPIRES_AT_MS)) {
            sp.getLong(KEY_PLAN_EXPIRES_AT_MS, rawExpiry)
        } else {
            rawExpiry
        }
        val premiumEnabled = sp.getBoolean(KEY_PREMIUM_ENABLED_SERVER, true)
        var verifiedWall = sp.getLong(KEY_LAST_SERVER_VERIFIED_MS, 0L)
        var verifiedEl = sp.getLong(KEY_LAST_VERIFIED_ELAPSED_MS, -1L)
        var verifiedDeviceWall = sp.getLong(KEY_LAST_VERIFIED_DEVICE_WALL_MS, 0L)

        // Upgrade path: keep a valid Premium user active when no v15 check time was saved.
        if (verifiedWall <= 0L && plan.equals("premium", ignoreCase = true)) {
            val legacyAt = AccountManager.verifiedAt(appCtx)
            if (legacyAt > 0L) {
                verifiedWall = legacyAt
                verifiedEl = AccountManager.verifiedElapsed(appCtx)
                verifiedDeviceWall = legacyAt
                sp.edit()
                    .putLong(KEY_PLAN_EXPIRES_AT_MS, expiry)
                    .putLong(KEY_LAST_SERVER_VERIFIED_MS, verifiedWall)
                    .putLong(KEY_LAST_VERIFIED_ELAPSED_MS, verifiedEl)
                    .putLong(KEY_LAST_VERIFIED_DEVICE_WALL_MS, verifiedDeviceWall)
                    .apply()
            } else {
                verifiedWall = nowWallMs
                verifiedEl = nowElapsedMs
                verifiedDeviceWall = nowWallMs
                sp.edit()
                    .putLong(KEY_PLAN_EXPIRES_AT_MS, expiry)
                    .putLong(KEY_LAST_SERVER_VERIFIED_MS, verifiedWall)
                    .putLong(KEY_LAST_VERIFIED_ELAPSED_MS, verifiedEl)
                    .putLong(KEY_LAST_VERIFIED_DEVICE_WALL_MS, verifiedDeviceWall)
                    .apply()
            }
        }

        val sigValid = AccountManager.hasValidEntitlementSignature(appCtx)
        return evaluateEntitlement(
            plan = plan,
            planExpiresAtMs = expiry,
            lastServerVerifiedMs = verifiedWall,
            lastVerifiedElapsedMs = verifiedEl,
            premiumEnabledServer = premiumEnabled,
            nowWallMs = nowWallMs,
            nowElapsedMs = nowElapsedMs,
            signatureValid = sigValid,
            lastVerifiedDeviceWallMs = verifiedDeviceWall
        )
    }

    /**
     * Authoritative offline entitlement check. No network required.
     */
    @JvmStatic
    @JvmOverloads
    fun isPremiumEffective(
        context: Context,
        nowWallMs: Long = clockWallProvider(),
        nowElapsedMs: Long = clockElapsedProvider()
    ): Boolean {
        val appCtx = context.applicationContext
        val eval = evaluate(appCtx, nowWallMs, nowElapsedMs)
        val sp = v15Prefs(appCtx)
        if (sp.getBoolean(KEY_PREMIUM_EFFECTIVE, false) != eval.effective) {
            sp.edit().putBoolean(KEY_PREMIUM_EFFECTIVE, eval.effective).apply()
        }
        return eval.effective
    }

    /**
     * Records server-verified plan & flag state into `ace_injector_v15_prefs`, then
     * enforces downgrade or restores saved Premium settings immediately.
     */
    @JvmStatic
    @JvmOverloads
    fun recordServerEntitlement(
        context: Context,
        plan: String,
        expiresAtMs: Long,
        serverNowMs: Long = clockWallProvider(),
        premiumEnabled: Boolean? = null,
        nowElapsedMs: Long = clockElapsedProvider()
    ): Boolean {
        val appCtx = context.applicationContext
        val sp = v15Prefs(appCtx)
        val normalizedPlan = plan.ifBlank { "free" }.lowercase()
        val effectiveFlag = premiumEnabled ?: sp.getBoolean(KEY_PREMIUM_ENABLED_SERVER, true)
        val prevEffective = sp.getBoolean(KEY_PREMIUM_EFFECTIVE, false) || sp.getBoolean(KEY_HAD_EFFECTIVE_PREMIUM, false)

        val deviceWallMs = clockWallProvider()
        val effectiveNow = evaluateEntitlement(
            plan = normalizedPlan,
            planExpiresAtMs = expiresAtMs,
            lastServerVerifiedMs = serverNowMs,
            lastVerifiedElapsedMs = nowElapsedMs,
            premiumEnabledServer = effectiveFlag,
            nowWallMs = deviceWallMs,
            nowElapsedMs = nowElapsedMs,
            signatureValid = true,
            lastVerifiedDeviceWallMs = deviceWallMs
        )

        synchronized(LOCK) {
            val editor = sp.edit()
                .putLong(KEY_PLAN_EXPIRES_AT_MS, expiresAtMs)
                .putLong(KEY_LAST_SERVER_VERIFIED_MS, serverNowMs)
                .putLong(KEY_LAST_VERIFIED_ELAPSED_MS, nowElapsedMs)
                .putLong(KEY_LAST_VERIFIED_DEVICE_WALL_MS, deviceWallMs)
                .putBoolean(KEY_PREMIUM_ENABLED_SERVER, effectiveFlag)
                .putBoolean(KEY_PREMIUM_EFFECTIVE, effectiveNow.effective)
                .putLong(KEY_LAST_ONLINE_CHECK_MS, clockWallProvider())
            if (effectiveNow.effective) {
                editor.putBoolean(KEY_HAD_EFFECTIVE_PREMIUM, true)
            }
            editor.commit()
        }

        if (effectiveNow.effective) {
            restorePremiumSettingsIfNeeded(appCtx)
        } else {
            val reason = when {
                !effectiveFlag -> EntitlementReason.SERVER_DISABLED
                effectiveNow.reason == EntitlementReason.EXPIRED -> EntitlementReason.EXPIRED
                prevEffective && !normalizedPlan.equals("premium", ignoreCase = true) -> EntitlementReason.CANCELLED
                else -> effectiveNow.reason
            }
            if (prevEffective || sp.getBoolean(KEY_HAD_EFFECTIVE_PREMIUM, false) || !sp.getString(KEY_SAVED_SETTINGS, "").isNullOrBlank()) {
                enforceFreeTier(appCtx, reason)
            }
        }
        bumpStateVersion()
        return effectiveNow.effective
    }

    /**
     * Runs the offline entitlement check and triggers downgrade or restore as needed.
     * Safe to call on app start, onResume, before VPN connect, on SSH_CONECTADO, and every 15 min.
     */
    @JvmStatic
    @JvmOverloads
    fun checkAndEnforce(
        context: Context,
        nowWallMs: Long = clockWallProvider(),
        nowElapsedMs: Long = clockElapsedProvider()
    ): Boolean {
        val appCtx = context.applicationContext
        val sp = v15Prefs(appCtx)
        val eval = evaluate(appCtx, nowWallMs, nowElapsedMs)
        val prevEffective = sp.getBoolean(KEY_PREMIUM_EFFECTIVE, false)
        val hadEffective = sp.getBoolean(KEY_HAD_EFFECTIVE_PREMIUM, false)

        if (eval.effective) {
            sp.edit()
                .putBoolean(KEY_PREMIUM_EFFECTIVE, true)
                .putBoolean(KEY_HAD_EFFECTIVE_PREMIUM, true)
                .apply()
            restorePremiumSettingsIfNeeded(appCtx)
            return true
        }

        sp.edit().putBoolean(KEY_PREMIUM_EFFECTIVE, false).apply()

        val rawPlan = AccountManager.rawPlan(appCtx)
        val shouldDowngrade = prevEffective ||
            hadEffective ||
            rawPlan.equals("premium", ignoreCase = true) ||
            !sp.getBoolean(KEY_PREMIUM_ENABLED_SERVER, true) ||
            !sp.getString(KEY_SAVED_SETTINGS, "").isNullOrBlank()

        if (shouldDowngrade) {
            val reason = when {
                eval.reason == EntitlementReason.FREE && (prevEffective || hadEffective) ->
                    EntitlementReason.CANCELLED
                eval.reason == EntitlementReason.FREE -> EntitlementReason.CANCELLED
                else -> eval.reason
            }
            enforceFreeTier(appCtx, reason)
        }
        return false
    }

    /**
     * Central idempotent downgrade function.
     * - Saves the user's current Premium-only settings to `premium_saved_settings` (JSON)
     *   if not already saved.
     * - Resets every Premium-gated setting to its free default WITHOUT killing any active VPN session.
     * - Switches launcher icon back to the default `ic_launcher` activity-alias (`DONT_KILL_APP`).
     * - Re-enables ads and the free 30-minute timer (by setting `premium_effective = false`).
     * - Flags a single expiry notice and sends `premium_expired` stats event on transition.
     */
    @JvmStatic
    fun enforceFreeTier(context: Context, reason: EntitlementReason = EntitlementReason.EXPIRED) {
        val appCtx = context.applicationContext
        var shouldTrackExpiredEvent = false

        synchronized(LOCK) {
            val sp = v15Prefs(appCtx)
            val alreadyDowngraded = sp.getBoolean(KEY_DOWNGRADED, false)
            val existingSnapshot = sp.getString(KEY_SAVED_SETTINGS, "").orEmpty()

            val editor = sp.edit()
            if (existingSnapshot.isBlank()) {
                val snapshotJson = capturePremiumSettingsJson(appCtx, sp).toString()
                editor.putString(KEY_SAVED_SETTINGS, snapshotJson)
            }

            // Reset every Premium-gated setting to its free default.
            // Note: Do NOT kill an active VPN session — routing/split/DNS changes apply on next reconnect.
            editor.putBoolean(KEY_PREMIUM_EFFECTIVE, false)
            editor.putBoolean("theme_amoled", false)
            editor.putInt("theme_accent_index", 0)
            editor.putString("app_font", "")
            editor.putString("selected_app_icon", AppIconOption.DEFAULT.id)
            editor.putString("notif_sound", "chime")
            editor.putBoolean("new_device_alert_enabled", false)
            editor.putBoolean("split_bypass_mode", true)
            editor.putStringSet("split_apps", emptySet())
            editor.putString("dns_primary", FREE_DEFAULT_DNS_PRIMARY)
            editor.putString("dns_secondary", FREE_DEFAULT_DNS_SECONDARY)
            editor.putBoolean("data_compression", false)
            editor.putBoolean("auto_ping", false)
            editor.putBoolean("kill_switch", false)
            editor.putBoolean("auto_reconnect", false)
            editor.putBoolean("auto_connect_launch", false)
            editor.putBoolean("network_auto_pick", false)
            editor.putBoolean("app_lock", false)
            editor.putBoolean("hide_recents", false)
            editor.putBoolean("monthly_wrap_enabled", false)
            editor.putInt("retry_count", sp.getInt("retry_count", FREE_DEFAULT_RETRY_COUNT).coerceAtMost(FREE_DEFAULT_RETRY_COUNT))
            editor.putInt("buffer_send_kb", FREE_DEFAULT_BUFFER_SEND_KB)
            editor.putInt("buffer_recv_kb", FREE_DEFAULT_BUFFER_RECV_KB)
            editor.putInt("daily_alert_mb", 0)
            editor.putInt("monthly_alert_gb", 0)

            // Pause all scheduled connects without deleting user schedules.
            val schedulesRaw = sp.getString("schedules_json", "[]") ?: "[]"
            val disabledSchedules = disableAllSchedulesJson(schedulesRaw)
            if (disabledSchedules != null) {
                editor.putString("schedules_json", disabledSchedules)
            }

            if (!alreadyDowngraded) {
                editor.putBoolean(KEY_DOWNGRADED, true)
                editor.putBoolean(KEY_EXPIRED_NOTICE_PENDING, true)
                editor.putString(KEY_EXPIRED_REASON, reason.key)
                shouldTrackExpiredEvent = true
            }
            editor.commit()
        }

        // Disable mirror flags in legacy Java feature stores.
        runCatching { KillSwitchManager.setEnabled(appCtx, false) }
        runCatching { AppLockManager.setEnabled(appCtx, false) }
        runCatching { MonthlyWrapManager.setEnabled(appCtx, false) }
        runCatching { featuresPrefs(appCtx).edit().putBoolean("hide_recents", false).apply() }
        runCatching { com.nusantara.injector.util.ScheduleManager.disableAllAndCancel(appCtx) }

        // Revert launcher icon alias to default without killing the app.
        runCatching { AppIconHelper.applyIcon(appCtx, AppIconOption.DEFAULT) }

        if (shouldTrackExpiredEvent) {
            Log.i(TAG, "Downgraded to free tier (reason=${reason.key})")
            runCatching {
                val props = JSONObject().put("reason", reason.key)
                StatsReporter.trackEvent("premium_expired", null, null, props)
            }
        }

        bumpStateVersion()
    }

    /**
     * Restores previously saved Premium-only settings (including launcher icon)
     * when Premium becomes effective again, then clears `premium_saved_settings`.
     */
    @JvmStatic
    fun restorePremiumSettingsIfNeeded(context: Context): Boolean {
        val appCtx = context.applicationContext
        var restoredIcon: AppIconOption? = null
        var restoredKillSwitch: Boolean? = null
        var restoredAppLock: Boolean? = null
        var restoredHideRecents: Boolean? = null
        var restoredMonthlyWrap: Boolean? = null
        var restoredFeatureSchedules: String? = null
        var didRestore = false

        synchronized(LOCK) {
            val sp = v15Prefs(appCtx)
            val savedRaw = sp.getString(KEY_SAVED_SETTINGS, "").orEmpty()
            val editor = sp.edit()
                .putBoolean(KEY_DOWNGRADED, false)
                .putBoolean(KEY_EXPIRED_NOTICE_PENDING, false)
                .remove(KEY_EXPIRED_REASON)

            if (savedRaw.isNotBlank()) {
                val json = runCatching { JSONObject(savedRaw) }.getOrNull()
                if (json != null) {
                    if (json.has("theme_amoled")) editor.putBoolean("theme_amoled", json.optBoolean("theme_amoled", false))
                    if (json.has("theme_accent_index")) editor.putInt("theme_accent_index", json.optInt("theme_accent_index", 0))
                    if (json.has("app_font")) editor.putString("app_font", json.optString("app_font", ""))
                    if (json.has("selected_app_icon")) {
                        val iconId = json.optString("selected_app_icon", AppIconOption.DEFAULT.id)
                            .ifBlank { AppIconOption.DEFAULT.id }
                        editor.putString("selected_app_icon", iconId)
                        restoredIcon = AppIconOption.fromId(iconId)
                    }
                    if (json.has("notif_sound")) editor.putString("notif_sound", json.optString("notif_sound", "chime"))
                    if (json.has("new_device_alert_enabled")) {
                        editor.putBoolean("new_device_alert_enabled", json.optBoolean("new_device_alert_enabled", true))
                    }
                    if (json.has("split_bypass_mode")) {
                        editor.putBoolean("split_bypass_mode", json.optBoolean("split_bypass_mode", true))
                    }
                    if (json.has("split_apps")) {
                        val arr = json.optJSONArray("split_apps")
                        val set = mutableSetOf<String>()
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val pkg = arr.optString(i, "")
                                if (pkg.isNotBlank()) set.add(pkg)
                            }
                        }
                        editor.putStringSet("split_apps", set)
                    }
                    if (json.has("dns_primary")) editor.putString("dns_primary", json.optString("dns_primary", FREE_DEFAULT_DNS_PRIMARY))
                    if (json.has("dns_secondary")) editor.putString("dns_secondary", json.optString("dns_secondary", FREE_DEFAULT_DNS_SECONDARY))
                    if (json.has("data_compression")) editor.putBoolean("data_compression", json.optBoolean("data_compression", false))
                    if (json.has("auto_ping")) editor.putBoolean("auto_ping", json.optBoolean("auto_ping", false))
                    if (json.has("kill_switch")) {
                        val ks = json.optBoolean("kill_switch", false)
                        editor.putBoolean("kill_switch", ks)
                        restoredKillSwitch = ks
                    }
                    if (json.has("auto_reconnect")) editor.putBoolean("auto_reconnect", json.optBoolean("auto_reconnect", false))
                    if (json.has("auto_connect_launch")) editor.putBoolean("auto_connect_launch", json.optBoolean("auto_connect_launch", false))
                    if (json.has("network_auto_pick")) editor.putBoolean("network_auto_pick", json.optBoolean("network_auto_pick", false))
                    if (json.has("app_lock")) {
                        val al = json.optBoolean("app_lock", false)
                        editor.putBoolean("app_lock", al)
                        restoredAppLock = al
                    }
                    if (json.has("hide_recents")) {
                        val hr = json.optBoolean("hide_recents", false)
                        editor.putBoolean("hide_recents", hr)
                        restoredHideRecents = hr
                    }
                    if (json.has("monthly_wrap_enabled")) {
                        val mw = json.optBoolean("monthly_wrap_enabled", false)
                        editor.putBoolean("monthly_wrap_enabled", mw)
                        restoredMonthlyWrap = mw
                    }
                    if (json.has("retry_count")) editor.putInt("retry_count", json.optInt("retry_count", FREE_DEFAULT_RETRY_COUNT))
                    if (json.has("buffer_send_kb")) editor.putInt("buffer_send_kb", json.optInt("buffer_send_kb", FREE_DEFAULT_BUFFER_SEND_KB))
                    if (json.has("buffer_recv_kb")) editor.putInt("buffer_recv_kb", json.optInt("buffer_recv_kb", FREE_DEFAULT_BUFFER_RECV_KB))
                    if (json.has("daily_alert_mb")) editor.putInt("daily_alert_mb", json.optInt("daily_alert_mb", 0))
                    if (json.has("monthly_alert_gb")) editor.putInt("monthly_alert_gb", json.optInt("monthly_alert_gb", 0))
                    if (json.has("schedules_json")) {
                        editor.putString("schedules_json", json.optString("schedules_json", "[]"))
                    }
                    didRestore = true
                    restoredFeatureSchedules = json.optString("feature_schedules", "")
                }
                editor.remove(KEY_SAVED_SETTINGS)
            }
            editor.commit()
        }

        restoredKillSwitch?.let { ks -> runCatching { KillSwitchManager.setEnabled(appCtx, ks) } }
        restoredAppLock?.let { al -> runCatching { AppLockManager.setEnabled(appCtx, al) } }
        restoredMonthlyWrap?.let { mw -> runCatching { MonthlyWrapManager.setEnabled(appCtx, mw) } }
        restoredHideRecents?.let { hr ->
            runCatching { featuresPrefs(appCtx).edit().putBoolean("hide_recents", hr).apply() }
        }
        restoredIcon?.let { icon ->
            runCatching { AppIconHelper.applyIcon(appCtx, icon) }
        }
        restoredFeatureSchedules?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching {
                val arr = org.json.JSONArray(raw)
                com.nusantara.injector.util.ScheduleManager.save(appCtx, arr)
            }
        }

        if (didRestore) {
            Log.i(TAG, "Restored saved Premium settings")
            bumpStateVersion()
        }
        return didRestore
    }

    private fun capturePremiumSettingsJson(context: Context, sp: SharedPreferences): JSONObject = JSONObject().apply {
        put("theme_amoled", sp.getBoolean("theme_amoled", false))
        put("theme_accent_index", sp.getInt("theme_accent_index", 0))
        put("app_font", sp.getString("app_font", "").orEmpty())
        put("selected_app_icon", sp.getString("selected_app_icon", AppIconOption.DEFAULT.id).orEmpty())
        put("notif_sound", sp.getString("notif_sound", "chime").orEmpty())
        put("new_device_alert_enabled", sp.getBoolean("new_device_alert_enabled", true))
        put("split_bypass_mode", sp.getBoolean("split_bypass_mode", true))
        val splitArr = JSONArray()
        sp.getStringSet("split_apps", emptySet())?.forEach { splitArr.put(it) }
        put("split_apps", splitArr)
        put("dns_primary", sp.getString("dns_primary", FREE_DEFAULT_DNS_PRIMARY).orEmpty())
        put("dns_secondary", sp.getString("dns_secondary", FREE_DEFAULT_DNS_SECONDARY).orEmpty())
        put("data_compression", sp.getBoolean("data_compression", false))
        put("auto_ping", sp.getBoolean("auto_ping", false))
        put("kill_switch", sp.getBoolean("kill_switch", false))
        put("auto_reconnect", sp.getBoolean("auto_reconnect", false))
        put("auto_connect_launch", sp.getBoolean("auto_connect_launch", false))
        put("network_auto_pick", sp.getBoolean("network_auto_pick", false))
        put("app_lock", sp.getBoolean("app_lock", false))
        put("hide_recents", sp.getBoolean("hide_recents", false))
        put("monthly_wrap_enabled", sp.getBoolean("monthly_wrap_enabled", false))
        put("retry_count", sp.getInt("retry_count", FREE_DEFAULT_RETRY_COUNT))
        put("buffer_send_kb", sp.getInt("buffer_send_kb", FREE_DEFAULT_BUFFER_SEND_KB))
        put("buffer_recv_kb", sp.getInt("buffer_recv_kb", FREE_DEFAULT_BUFFER_RECV_KB))
        put("daily_alert_mb", sp.getInt("daily_alert_mb", 0))
        put("monthly_alert_gb", sp.getInt("monthly_alert_gb", 0))
        put("schedules_json", sp.getString("schedules_json", "[]") ?: "[]")
        put(
            "feature_schedules",
            runCatching { com.nusantara.injector.util.ScheduleManager.load(context).toString() }.getOrDefault("[]")
        )
    }

    private fun disableAllSchedulesJson(raw: String): String? = runCatching {
        val arr = JSONArray(raw)
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.put("enabled", false)
        }
        arr.toString()
    }.getOrNull()

    fun isExpiredNoticePending(context: Context): Boolean =
        v15Prefs(context).getBoolean(KEY_EXPIRED_NOTICE_PENDING, false)

    fun expiredReason(context: Context): String =
        v15Prefs(context).getString(KEY_EXPIRED_REASON, EntitlementReason.EXPIRED.key).orEmpty()

    fun clearExpiredNotice(context: Context) {
        v15Prefs(context).edit()
            .putBoolean(KEY_EXPIRED_NOTICE_PENDING, false)
            .apply()
        bumpStateVersion()
    }

    /**
     * Checks if 6 hours have elapsed since the last online verification and triggers one if online.
     */
    @JvmStatic
    fun verifyOnlineIfDue(context: Context) {
        val appCtx = context.applicationContext
        val last = v15Prefs(appCtx).getLong(KEY_LAST_ONLINE_CHECK_MS, 0L)
        if (clockWallProvider() - last >= ONLINE_REFRESH_INTERVAL_MS && NetState.isOnline(appCtx)) {
            verifyOnlineAsync(appCtx, force = false, ignoreConnectivityCheck = false)
        }
    }

    /**
     * Refreshes `app_flags` (`premium_enabled`) and `profiles` (`plan`, `plan_expires_at`)
     * from Supabase. Debounced to at most once per 2 minutes unless [force] is true.
     * Network failures never downgrade by themselves; only the offline rules do.
     */
    @JvmStatic
    @JvmOverloads
    fun verifyOnlineAsync(
        context: Context,
        force: Boolean = false,
        ignoreConnectivityCheck: Boolean = false,
        onComplete: ((Boolean, String?) -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        if (!ignoreConnectivityCheck && !NetState.isOnline(appCtx)) {
            onComplete?.invoke(false, "Offline")
            return
        }
        val lastCheck = v15Prefs(appCtx).getLong(KEY_LAST_ONLINE_CHECK_MS, 0L)
        val now = clockWallProvider()
        if (!force && lastCheck > 0L && now - lastCheck in 0L until ONLINE_DEBOUNCE_MS) {
            onComplete?.invoke(false, "Debounced")
            return
        }
        if (!onlineInFlight.compareAndSet(false, true)) {
            onComplete?.invoke(false, "In flight")
            return
        }
        Thread({
            try {
                val (ok, msg) = verifyOnlineBlocking(appCtx)
                onComplete?.invoke(ok, msg)
            } finally {
                onlineInFlight.set(false)
            }
        }, "ace-entitlement-verify").start()
    }

    /**
     * Blocking online verification (called by WorkManager worker or background thread).
     * Returns `(success, message)`. Never downgrades on network failure.
     */
    fun verifyOnlineBlocking(context: Context): Pair<Boolean, String> {
        val appCtx = context.applicationContext
        val baseUrl = StatsReporter.SUPABASE_URL.trimEnd('/')
        val apiKey = StatsReporter.SUPABASE_KEY
        if (!baseUrl.startsWith("https://") || apiKey.isBlank()) {
            return false to "Supabase not configured"
        }

        val nowElapsed = clockElapsedProvider()
        var serverNowMs = clockWallProvider()
        var premiumEnabled: Boolean? = null
        var anyNetworkSuccess = false

        // 1. Check server-side feature flag: app_flags.premium_enabled
        runCatching {
            val token = if (AccountManager.isAuthenticated(appCtx)) {
                SupabaseAccountClient.ensureFreshSession(appCtx)
                AccountManager.accessToken(appCtx)
            } else {
                apiKey
            }
            val (code, body, dateMs) = httpGet("$baseUrl/rest/v1/app_flags?select=*&limit=5", apiKey, token)
            if (dateMs > 0L) serverNowMs = dateMs
            if (code in 200..299) {
                anyNetworkSuccess = true
                premiumEnabled = parsePremiumEnabledFlag(body)
            } else if (code == 404) {
                // Table not provisioned yet — fail open so existing projects keep working.
                premiumEnabled = true
            }
        }.onFailure { err ->
            Log.w(TAG, "app_flags check failed (keeping current state): ${err.message}")
        }

        // 2. If signed in, fetch latest profiles plan & expiry
        var plan = AccountManager.rawPlan(appCtx)
        var expiry = AccountManager.rawExpiry(appCtx)
        var profileFetched = false
        if (AccountManager.isAuthenticated(appCtx)) {
            runCatching {
                SupabaseAccountClient.ensureFreshSession(appCtx)
                val token = AccountManager.accessToken(appCtx)
                val userId = URLEncoder.encode(AccountManager.userId(appCtx), "UTF-8")
                val url = "$baseUrl/rest/v1/profiles?id=eq.$userId&select=plan,plan_expires_at,display_name,premium_since,referral_code,created_at"
                val (code, body, dateMs) = httpGet(url, apiKey, token)
                if (dateMs > 0L) serverNowMs = dateMs
                if (code in 200..299) {
                    anyNetworkSuccess = true
                    profileFetched = true
                    val rows = JSONArray(body)
                    if (rows.length() > 0) {
                        val row = rows.getJSONObject(0)
                        plan = row.optString("plan", "free").ifBlank { "free" }
                        val expiryText = row.optString("plan_expires_at", "")
                        expiry = if (expiryText.isNotEmpty() && expiryText != "null") {
                            SupabaseAccountClient.parseTimestampPublic(expiryText)
                        } else {
                            0L
                        }
                        val name = row.optString("display_name", "")
                        if (name.isNotBlank()) AccountManager.setDisplayName(appCtx, name)
                        AccountManager.setProfileExtras(
                            appCtx,
                            SupabaseAccountClient.parseTimestampPublic(row.optString("premium_since", "")),
                            row.optString("referral_code", ""),
                            SupabaseAccountClient.parseTimestampPublic(row.optString("created_at", "")),
                            name
                        )
                    }
                }
            }.onFailure { err ->
                Log.w(TAG, "profiles entitlement check failed (keeping current state): ${err.message}")
            }
        }

        if (!anyNetworkSuccess) {
            return false to "Network unavailable"
        }

        if (profileFetched) {
            AccountManager.setEntitlementFromServer(appCtx, plan, expiry, serverNowMs, premiumEnabled ?: true)
        } else {
            val sp = v15Prefs(appCtx)
            val resolvedFlag = premiumEnabled ?: sp.getBoolean(KEY_PREMIUM_ENABLED_SERVER, true)
            recordServerEntitlement(
                context = appCtx,
                plan = plan,
                expiresAtMs = expiry,
                serverNowMs = serverNowMs,
                premiumEnabled = resolvedFlag,
                nowElapsedMs = nowElapsed
            )
        }
        return true to "Verified"
    }

    internal fun parsePremiumEnabledFlag(body: String): Boolean {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return true
        val arr = runCatching { JSONArray(trimmed) }.getOrNull() ?: return true
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            if (row.has("premium_enabled")) {
                return row.optBoolean("premium_enabled", true)
            }
            val name = row.optString("name", "")
            if (name.equals("premium_enabled", ignoreCase = true)) {
                return row.optBoolean("enabled", row.optBoolean("value", true))
            }
            val key = row.optString("key", row.optString("flag_key", ""))
            if (key.equals("premium_enabled", ignoreCase = true)) {
                return row.optBoolean("enabled", row.optBoolean("value", true))
            }
        }
        return true
    }

    private fun httpGet(url: String, apiKey: String, bearer: String): Triple<Int, String, Long> {
        val conn = (URL(url).openConnection() as HttpURLConnection)
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 12_000
            conn.readTimeout = 12_000
            conn.setRequestProperty("apikey", apiKey)
            conn.setRequestProperty("Authorization", "Bearer ${bearer.ifBlank { apiKey }}")
            conn.setRequestProperty("Accept", "application/json")
            val code = conn.responseCode
            val stream: InputStream? = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it, StandardCharsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            val serverDate = conn.date.takeIf { it > 0L } ?: 0L
            Triple(code, body, serverDate)
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Schedules the 15-minute WorkManager periodic check (no exact alarms).
     */
    @JvmStatic
    fun schedulePeriodicWork(context: Context) {
        val appCtx = context.applicationContext
        runCatching {
            val request = PeriodicWorkRequestBuilder<EntitlementCheckWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().build())
                .build()
            WorkManager.getInstance(appCtx).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }.onFailure { err ->
            Log.w(TAG, "Could not schedule EntitlementCheckWorker: ${err.message}")
        }
    }

    /**
     * Starts a 15-minute coroutine ticker while the VPN foreground service is running.
     */
    @JvmStatic
    fun startServiceTicker(context: Context) {
        val appCtx = context.applicationContext
        if (serviceTickerJob?.isActive == true) return
        serviceTickerJob = tickerScope.launch {
            while (true) {
                delay(OFFLINE_CHECK_INTERVAL_MS)
                runCatching { checkAndEnforce(appCtx) }
                runCatching { verifyOnlineIfDue(appCtx) }
                runCatching {
                    vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.refreshIfDue(appCtx)
                }
            }
        }
    }

    @JvmStatic
    fun stopServiceTicker() {
        serviceTickerJob?.cancel()
        serviceTickerJob = null
    }

    /**
     * Clears local Premium session flags after logout or account switch without
     * showing the expiry notice or sending premium_expired.
     */
    @JvmStatic
    fun clearOnLogoutOrAccountSwitch(context: Context) {
        val appCtx = context.applicationContext
        synchronized(LOCK) {
            v15Prefs(appCtx).edit()
                .putBoolean(KEY_PREMIUM_EFFECTIVE, false)
                .putBoolean(KEY_HAD_EFFECTIVE_PREMIUM, false)
                .putBoolean(KEY_DOWNGRADED, false)
                .putBoolean(KEY_EXPIRED_NOTICE_PENDING, false)
                .remove(KEY_EXPIRED_REASON)
                .remove(KEY_LAST_SERVER_VERIFIED_MS)
                .remove(KEY_LAST_VERIFIED_ELAPSED_MS)
                .remove(KEY_LAST_VERIFIED_DEVICE_WALL_MS)
                .remove(KEY_PLAN_EXPIRES_AT_MS)
                .apply()
        }
        bumpStateVersion()
    }
}
