package vpn.aceinjector.pro.by.toxicdeemodder.data.account

import android.content.Context
import com.nusantara.injector.account.AccountManager
import com.nusantara.injector.account.ConnectionTimeManager
import com.nusantara.injector.util.StatsReporter
import org.json.JSONObject
import vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig
import vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AcePreferences
import vpn.aceinjector.pro.by.toxicdeemodder.util.DurationFormatter
import java.io.File

/**
 * One-time first-install free-time gift. Existing v14/v15 users updating to v16
 * are excluded. Guarded by persisted flags so a restart cannot reclaim it.
 */
object WelcomeGift {
    const val KEY_EVALUATED = "welcome_gift_evaluated"
    const val KEY_GRANTED = "welcome_gift_granted"
    const val KEY_MINUTES = "welcome_gift_minutes"
    const val KEY_DIALOG_SEEN = "welcome_gift_dialog_seen"
    const val KEY_FRESH_CANDIDATE = "fresh_install_candidate"
    private const val TIME_PREFS = "ace_connection_time"
    private const val ACCOUNT_PREFS = "ace_account"
    private const val LEGACY_PREFS = "ace_injector_v14_prefs"

    data class InstallSnapshot(
        val v15Keys: Set<String>,
        val v14FileExists: Boolean,
        val v14Keys: Set<String>,
        val timeKeys: Set<String>,
        val accountKeys: Set<String>
    )

    data class GrantResult(
        val granted: Boolean,
        val minutes: Int,
        val showDialog: Boolean
    )

    private val EXISTING_V15_SIGNALS = setOf(
        "onboarded",
        "remaining_free_ms",
        "migrated_from_v14",
        "ssh_host",
        "welcome_popup_seen",
        "app_open_count",
        "walkthrough_seen",
        "ad_consent_decided",
        "stats_opt_in",
        "current_server_id",
        "tunnel_method"
    )

    @JvmStatic
    fun isFreshInstall(snapshot: InstallSnapshot): Boolean {
        if (snapshot.v14Keys.isNotEmpty()) return false
        if (snapshot.v14FileExists && snapshot.v14Keys.isNotEmpty()) return false
        if (snapshot.timeKeys.contains("remaining_ms") || snapshot.timeKeys.contains("session_started_ms")) {
            return false
        }
        if (snapshot.accountKeys.any { it.isNotBlank() }) return false
        if (snapshot.v15Keys.any { it in EXISTING_V15_SIGNALS }) return false
        val leftover = snapshot.v15Keys.filterNot {
            it == KEY_EVALUATED || it == KEY_GRANTED || it == KEY_MINUTES ||
                it == KEY_DIALOG_SEEN || it == KEY_FRESH_CANDIDATE
        }
        return leftover.isEmpty()
    }

    @JvmStatic
    fun snapshot(context: Context): InstallSnapshot {
        val appCtx = context.applicationContext
        val v15 = appCtx.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
        val v14File = File(appCtx.applicationInfo.dataDir, "shared_prefs/$LEGACY_PREFS.xml")
        val v14 = appCtx.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        val time = appCtx.getSharedPreferences(TIME_PREFS, Context.MODE_PRIVATE)
        val account = appCtx.getSharedPreferences(ACCOUNT_PREFS, Context.MODE_PRIVATE)
        return InstallSnapshot(
            v15Keys = v15.all.keys,
            v14FileExists = v14File.exists(),
            v14Keys = v14.all.keys,
            timeKeys = time.all.keys,
            accountKeys = account.all.keys
        )
    }

    /**
     * Capture freshness before migration or other startup writes, then grant
     * after RemoteConfig defaults are available.
     */
    @JvmStatic
    fun captureCandidate(context: Context): Boolean {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_EVALUATED, false)) return false
        if (prefs.contains(KEY_FRESH_CANDIDATE)) return prefs.getBoolean(KEY_FRESH_CANDIDATE, false)
        val fresh = isFreshInstall(snapshot(appCtx))
        prefs.edit().putBoolean(KEY_FRESH_CANDIDATE, fresh).commit()
        return fresh
    }

    @JvmStatic
    fun grantIfEligible(context: Context): GrantResult {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_EVALUATED, false)) {
            return GrantResult(
                granted = prefs.getBoolean(KEY_GRANTED, false),
                minutes = prefs.getInt(KEY_MINUTES, 0),
                showDialog = shouldShowDialog(appCtx)
            )
        }
        val candidate = if (prefs.contains(KEY_FRESH_CANDIDATE)) {
            prefs.getBoolean(KEY_FRESH_CANDIDATE, false)
        } else {
            isFreshInstall(snapshot(appCtx))
        }
        val premium = runCatching { AccountManager.isPremium(appCtx) }.getOrDefault(false)
        val enabled = RemoteConfig.welcomeGiftEnabled()
        val giftMinutes = RemoteConfig.welcomeGiftMinutes()
        val editor = prefs.edit().putBoolean(KEY_EVALUATED, true)
        if (!candidate || premium || !enabled || giftMinutes <= 0) {
            editor.putBoolean(KEY_GRANTED, false).putInt(KEY_MINUTES, 0).commit()
            return GrantResult(granted = false, minutes = 0, showDialog = false)
        }
        val giftMs = giftMinutes * 60L * 1000L
        ConnectionTimeManager.setRemainingMs(appCtx, giftMs)
        editor.putBoolean(KEY_GRANTED, true)
            .putInt(KEY_MINUTES, giftMinutes)
            .putLong("remaining_free_ms", giftMs)
            .commit()
        runCatching {
            StatsReporter.trackEvent(
                "welcome_gift_granted",
                null,
                null,
                JSONObject().put("minutes", giftMinutes)
            )
        }
        return GrantResult(granted = true, minutes = giftMinutes, showDialog = true)
    }

    @JvmStatic
    fun shouldShowDialog(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_GRANTED, false) && !prefs.getBoolean(KEY_DIALOG_SEEN, false)
    }

    @JvmStatic
    fun markDialogSeen(context: Context) {
        context.applicationContext.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DIALOG_SEEN, true)
            .apply()
    }

    @JvmStatic
    fun grantedMinutes(context: Context): Int =
        context.applicationContext.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_MINUTES, RemoteConfig.welcomeGiftMinutes())

    @JvmStatic
    fun dialogMessage(minutes: Int): String {
        val amount = DurationFormatter.formatMinutes(minutes)
        return "🎁 Welcome to ACE Injector! You've received $amount of free time as a gift."
    }
}
