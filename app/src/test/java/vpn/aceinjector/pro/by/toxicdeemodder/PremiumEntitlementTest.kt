package vpn.aceinjector.pro.by.toxicdeemodder

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.nusantara.injector.util.AppLockManager
import com.nusantara.injector.util.KillSwitchManager
import com.nusantara.injector.util.MonthlyWrapManager
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vpn.aceinjector.pro.by.toxicdeemodder.data.account.EntitlementReason
import vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager
import vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AcePreferences
import vpn.aceinjector.pro.by.toxicdeemodder.util.AppIconHelper
import vpn.aceinjector.pro.by.toxicdeemodder.util.AppIconOption

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PremiumEntitlementTest {

    private lateinit var context: Context
    private val baseNowMs = 1_800_000_000_000L
    private val baseElapsedMs = 100_000L
    private val hourMs = 60L * 60L * 1000L
    private val dayMs = 24L * hourMs

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("ace_injector_v14_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("ace_features", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("ace_monthly_wrap", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("ace_account", Context.MODE_PRIVATE).edit().clear().commit()
        PremiumEntitlementManager.clockWallProvider = { baseNowMs }
        PremiumEntitlementManager.clockElapsedProvider = { baseElapsedMs }
    }

    @After
    fun tearDown() {
        PremiumEntitlementManager.clockWallProvider = { System.currentTimeMillis() }
        PremiumEntitlementManager.clockElapsedProvider = { android.os.SystemClock.elapsedRealtime() }
    }

    @Test
    fun evaluateEntitlement_activeFutureAndUnlimited() {
        val future = PremiumEntitlementManager.evaluateEntitlement(
            plan = "premium",
            planExpiresAtMs = baseNowMs + 30L * dayMs,
            lastServerVerifiedMs = baseNowMs,
            lastVerifiedElapsedMs = baseElapsedMs,
            premiumEnabledServer = true,
            nowWallMs = baseNowMs + hourMs,
            nowElapsedMs = baseElapsedMs + hourMs
        )
        assertTrue(future.effective)
        assertEquals(EntitlementReason.ACTIVE, future.reason)

        val unlimited = PremiumEntitlementManager.evaluateEntitlement(
            plan = "premium",
            planExpiresAtMs = 0L,
            lastServerVerifiedMs = baseNowMs,
            lastVerifiedElapsedMs = baseElapsedMs,
            premiumEnabledServer = true,
            nowWallMs = baseNowMs + 2L * dayMs,
            nowElapsedMs = baseElapsedMs + 2L * dayMs
        )
        assertTrue(unlimited.effective)
        assertEquals(EntitlementReason.ACTIVE, unlimited.reason)
    }

    @Test
    fun evaluateEntitlement_expiresByClockAndMonotonicElapsed() {
        val expiredWall = PremiumEntitlementManager.evaluateEntitlement(
            plan = "premium",
            planExpiresAtMs = baseNowMs + 2L * hourMs,
            lastServerVerifiedMs = baseNowMs,
            lastVerifiedElapsedMs = baseElapsedMs,
            premiumEnabledServer = true,
            nowWallMs = baseNowMs + 2L * hourMs + 1L,
            nowElapsedMs = baseElapsedMs + 2L * hourMs + 1L
        )
        assertFalse(expiredWall.effective)
        assertEquals(EntitlementReason.EXPIRED, expiredWall.reason)

        // Wall clock frozen at verification time, but monotonic clock passed expiry.
        val expiredMono = PremiumEntitlementManager.evaluateEntitlement(
            plan = "premium",
            planExpiresAtMs = baseNowMs + 2L * hourMs,
            lastServerVerifiedMs = baseNowMs,
            lastVerifiedElapsedMs = baseElapsedMs,
            premiumEnabledServer = true,
            nowWallMs = baseNowMs,
            nowElapsedMs = baseElapsedMs + 3L * hourMs
        )
        assertFalse(expiredMono.effective)
        assertEquals(EntitlementReason.EXPIRED, expiredMono.reason)
    }

    @Test
    fun evaluateEntitlement_detectsClockRollback() {
        val withinTolerance = PremiumEntitlementManager.evaluateEntitlement(
            plan = "premium",
            planExpiresAtMs = 0L,
            lastServerVerifiedMs = baseNowMs,
            lastVerifiedElapsedMs = baseElapsedMs,
            premiumEnabledServer = true,
            nowWallMs = baseNowMs - (4L * 60L * 1000L),
            nowElapsedMs = baseElapsedMs + 60_000L
        )
        assertTrue(withinTolerance.effective)

        val rolledBack = PremiumEntitlementManager.evaluateEntitlement(
            plan = "premium",
            planExpiresAtMs = 0L,
            lastServerVerifiedMs = baseNowMs,
            lastVerifiedElapsedMs = baseElapsedMs,
            premiumEnabledServer = true,
            nowWallMs = baseNowMs - (6L * 60L * 1000L),
            nowElapsedMs = baseElapsedMs + 60_000L
        )
        assertFalse(rolledBack.effective)
        assertEquals(EntitlementReason.CLOCK_TAMPER, rolledBack.reason)
    }

    @Test
    fun evaluateEntitlement_rebootFallsBackToWallClockOnly() {
        // elapsedRealtime reset below lastVerifiedElapsedMs after reboot.
        val stillValid = PremiumEntitlementManager.evaluateEntitlement(
            plan = "premium",
            planExpiresAtMs = baseNowMs + 5L * dayMs,
            lastServerVerifiedMs = baseNowMs,
            lastVerifiedElapsedMs = 500_000L,
            premiumEnabledServer = true,
            nowWallMs = baseNowMs + dayMs,
            nowElapsedMs = 10_000L
        )
        assertTrue(stillValid.effective)
        assertEquals(EntitlementReason.ACTIVE, stillValid.reason)

        val expiredAfterReboot = PremiumEntitlementManager.evaluateEntitlement(
            plan = "premium",
            planExpiresAtMs = baseNowMs + dayMs,
            lastServerVerifiedMs = baseNowMs,
            lastVerifiedElapsedMs = 500_000L,
            premiumEnabledServer = true,
            nowWallMs = baseNowMs + 2L * dayMs,
            nowElapsedMs = 10_000L
        )
        assertFalse(expiredAfterReboot.effective)
        assertEquals(EntitlementReason.EXPIRED, expiredAfterReboot.reason)
    }

    @Test
    fun evaluateEntitlement_gracePeriodExceeded() {
        val overGrace = PremiumEntitlementManager.evaluateEntitlement(
            plan = "premium",
            planExpiresAtMs = 0L,
            lastServerVerifiedMs = baseNowMs,
            lastVerifiedElapsedMs = baseElapsedMs,
            premiumEnabledServer = true,
            nowWallMs = baseNowMs + PremiumEntitlementManager.OFFLINE_GRACE_MS + 1L,
            nowElapsedMs = baseElapsedMs + PremiumEntitlementManager.OFFLINE_GRACE_MS + 1L
        )
        assertFalse(overGrace.effective)
        assertEquals(EntitlementReason.GRACE_EXCEEDED, overGrace.reason)
    }

    @Test
    fun evaluateEntitlement_serverDisabledAndInvalidSignature() {
        val serverDisabled = PremiumEntitlementManager.evaluateEntitlement(
            plan = "premium",
            planExpiresAtMs = 0L,
            lastServerVerifiedMs = baseNowMs,
            lastVerifiedElapsedMs = baseElapsedMs,
            premiumEnabledServer = false,
            nowWallMs = baseNowMs,
            nowElapsedMs = baseElapsedMs
        )
        assertFalse(serverDisabled.effective)
        assertEquals(EntitlementReason.SERVER_DISABLED, serverDisabled.reason)

        val badSig = PremiumEntitlementManager.evaluateEntitlement(
            plan = "premium",
            planExpiresAtMs = 0L,
            lastServerVerifiedMs = baseNowMs,
            lastVerifiedElapsedMs = baseElapsedMs,
            premiumEnabledServer = true,
            nowWallMs = baseNowMs,
            nowElapsedMs = baseElapsedMs,
            signatureValid = false
        )
        assertFalse(badSig.effective)
        assertEquals(EntitlementReason.CLOCK_TAMPER, badSig.reason)
    }

    @Test
    fun enforceFreeTier_resetsSettingsAndIcon_isIdempotent_andRestoresOnResubscribe() {
        val sp = context.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
        val schedules = JSONArray()
            .put(JSONObject().put("id", "sch-1").put("connectHour", 8).put("connectMin", 0).put("enabled", true))
            .toString()

        sp.edit()
            .putBoolean(PremiumEntitlementManager.KEY_PREMIUM_EFFECTIVE, true)
            .putBoolean("theme_amoled", true)
            .putInt("theme_accent_index", 3)
            .putString("app_font", "jetbrains")
            .putString("selected_app_icon", AppIconOption.GOLD.id)
            .putString("notif_sound", "ping")
            .putBoolean("new_device_alert_enabled", true)
            .putBoolean("split_bypass_mode", false)
            .putStringSet("split_apps", setOf("com.example.one", "com.example.two"))
            .putString("dns_primary", "1.1.1.1")
            .putString("dns_secondary", "1.0.0.1")
            .putBoolean("data_compression", true)
            .putBoolean("auto_ping", true)
            .putBoolean("kill_switch", true)
            .putBoolean("auto_reconnect", true)
            .putBoolean("auto_connect_launch", true)
            .putBoolean("network_auto_pick", true)
            .putBoolean("app_lock", true)
            .putBoolean("hide_recents", true)
            .putBoolean("monthly_wrap_enabled", true)
            .putInt("retry_count", 8)
            .putInt("buffer_send_kb", 64)
            .putInt("buffer_recv_kb", 128)
            .putInt("daily_alert_mb", 512)
            .putInt("monthly_alert_gb", 20)
            .putString("schedules_json", schedules)
            .commit()

        KillSwitchManager.setEnabled(context, true)
        AppLockManager.setEnabled(context, true)
        MonthlyWrapManager.setEnabled(context, true)
        context.getSharedPreferences("ace_monthly_wrap", Context.MODE_PRIVATE)
            .edit().putBoolean("activity_consent", true).commit()
        context.getSharedPreferences("ace_features", Context.MODE_PRIVATE)
            .edit().putBoolean("hide_recents", true).commit()
        AppIconHelper.applyIcon(context, AppIconOption.GOLD)
        context.getSharedPreferences("ace_account", Context.MODE_PRIVATE).edit()
            .putString("plan", "premium")
            .putLong("plan_expires_at", 0L)
            .commit()

        // First downgrade
        PremiumEntitlementManager.enforceFreeTier(context, EntitlementReason.EXPIRED)

        assertFalse(sp.getBoolean(PremiumEntitlementManager.KEY_PREMIUM_EFFECTIVE, true))
        assertFalse(sp.getBoolean("theme_amoled", true))
        assertEquals(0, sp.getInt("theme_accent_index", -1))
        assertEquals("", sp.getString("app_font", "bad"))
        assertEquals(AppIconOption.DEFAULT.id, sp.getString("selected_app_icon", ""))
        assertEquals("chime", sp.getString("notif_sound", ""))
        assertFalse(sp.getBoolean("new_device_alert_enabled", true))
        assertTrue(sp.getBoolean("split_bypass_mode", false))
        assertTrue(sp.getStringSet("split_apps", setOf("x")).isNullOrEmpty())
        assertEquals("8.8.8.8", sp.getString("dns_primary", ""))
        assertEquals("8.8.4.4", sp.getString("dns_secondary", ""))
        assertFalse(sp.getBoolean("data_compression", true))
        assertFalse(sp.getBoolean("auto_ping", true))
        assertFalse(sp.getBoolean("kill_switch", true))
        assertFalse(sp.getBoolean("auto_reconnect", true))
        assertFalse(sp.getBoolean("auto_connect_launch", true))
        assertFalse(sp.getBoolean("network_auto_pick", true))
        assertFalse(sp.getBoolean("app_lock", true))
        assertFalse(sp.getBoolean("hide_recents", true))
        assertFalse(sp.getBoolean("monthly_wrap_enabled", true))
        assertEquals(3, sp.getInt("retry_count", -1))
        assertEquals(16, sp.getInt("buffer_send_kb", -1))
        assertEquals(32, sp.getInt("buffer_recv_kb", -1))
        assertEquals(0, sp.getInt("daily_alert_mb", -1))
        assertEquals(0, sp.getInt("monthly_alert_gb", -1))

        val disabledSchedules = JSONArray(sp.getString("schedules_json", "[]")!!)
        assertEquals(1, disabledSchedules.length())
        assertFalse(disabledSchedules.getJSONObject(0).getBoolean("enabled"))

        // Mirror flags disabled
        assertFalse(context.getSharedPreferences("ace_features", Context.MODE_PRIVATE).getBoolean("hide_recents", true))
        assertFalse(KillSwitchManager.enabled(context))
        assertFalse(AppLockManager.enabled(context))
        assertFalse(MonthlyWrapManager.enabled(context))

        // Launcher icon reset to default alias, others disabled
        val pm = context.packageManager
        val pkg = context.packageName
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            pm.getComponentEnabledSetting(AppIconOption.DEFAULT.componentName(pkg))
        )
        listOf(AppIconOption.GOLD, AppIconOption.CYBER, AppIconOption.CRIMSON).forEach { opt ->
            assertEquals(
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                pm.getComponentEnabledSetting(opt.componentName(pkg))
            )
        }

        // Single expiry notice set
        assertTrue(PremiumEntitlementManager.isExpiredNoticePending(context))
        assertEquals("expired", PremiumEntitlementManager.expiredReason(context))

        val savedSnapshot = sp.getString(PremiumEntitlementManager.KEY_SAVED_SETTINGS, "").orEmpty()
        assertTrue(savedSnapshot.isNotBlank())

        // Calling enforceFreeTier a second time must NOT clobber the saved snapshot.
        PremiumEntitlementManager.enforceFreeTier(context, EntitlementReason.GRACE_EXCEEDED)
        assertEquals(savedSnapshot, sp.getString(PremiumEntitlementManager.KEY_SAVED_SETTINGS, ""))
        assertEquals("expired", PremiumEntitlementManager.expiredReason(context))

        // Re-subscribe restores all settings and icon, then clears snapshot & notice.
        val restored = PremiumEntitlementManager.restorePremiumSettingsIfNeeded(context)
        assertTrue(restored)
        assertTrue(sp.getString(PremiumEntitlementManager.KEY_SAVED_SETTINGS, "").isNullOrBlank())
        assertFalse(PremiumEntitlementManager.isExpiredNoticePending(context))
        assertTrue(sp.getBoolean("theme_amoled", false))
        assertEquals(3, sp.getInt("theme_accent_index", 0))
        assertEquals("jetbrains", sp.getString("app_font", ""))
        assertEquals(AppIconOption.GOLD.id, sp.getString("selected_app_icon", ""))
        assertEquals("ping", sp.getString("notif_sound", ""))
        assertTrue(sp.getBoolean("new_device_alert_enabled", false))
        assertFalse(sp.getBoolean("split_bypass_mode", true))
        assertEquals(setOf("com.example.one", "com.example.two"), sp.getStringSet("split_apps", emptySet()))
        assertEquals("1.1.1.1", sp.getString("dns_primary", ""))
        assertEquals("1.0.0.1", sp.getString("dns_secondary", ""))
        assertTrue(sp.getBoolean("data_compression", false))
        assertTrue(sp.getBoolean("auto_ping", false))
        assertTrue(sp.getBoolean("kill_switch", false))
        assertTrue(sp.getBoolean("auto_reconnect", false))
        assertTrue(sp.getBoolean("auto_connect_launch", false))
        assertTrue(sp.getBoolean("network_auto_pick", false))
        assertTrue(sp.getBoolean("app_lock", false))
        assertTrue(sp.getBoolean("hide_recents", false))
        assertTrue(sp.getBoolean("monthly_wrap_enabled", false))
        assertEquals(8, sp.getInt("retry_count", 0))
        assertEquals(64, sp.getInt("buffer_send_kb", 0))
        assertEquals(128, sp.getInt("buffer_recv_kb", 0))
        assertEquals(512, sp.getInt("daily_alert_mb", 0))
        assertEquals(20, sp.getInt("monthly_alert_gb", 0))
        assertTrue(JSONArray(sp.getString("schedules_json", "[]")!!).getJSONObject(0).getBoolean("enabled"))
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            pm.getComponentEnabledSetting(AppIconOption.GOLD.componentName(pkg))
        )
        assertTrue(KillSwitchManager.enabled(context))
        assertTrue(AppLockManager.enabled(context))
        assertTrue(MonthlyWrapManager.enabled(context))
    }

    @Test
    fun resetDefaults_preservesMigratedFromV14WithoutWritingLegacyFile() {
        val v15 = context.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
        val v14 = context.getSharedPreferences("ace_injector_v14_prefs", Context.MODE_PRIVATE)
        v14.edit().putString("legacy_key", "old_value").commit()
        v15.edit()
            .putBoolean("migrated_from_v14", true)
            .putString("theme_amoled", "ignored")
            .putInt("retry_count", 7)
            .commit()

        AcePreferences(context).resetDefaults()

        assertTrue(v15.getBoolean("migrated_from_v14", false))
        assertFalse(v15.contains("retry_count"))
        assertEquals("old_value", v14.getString("legacy_key", ""))
        assertEquals(1, v14.all.size)
    }

    @Test
    fun parsePremiumEnabledFlag_supportsColumnAndKeyValueFormats() {
        assertFalse(PremiumEntitlementManager.parsePremiumEnabledFlag("""[{"premium_enabled":false}]"""))
        assertTrue(PremiumEntitlementManager.parsePremiumEnabledFlag("""[{"premium_enabled":true}]"""))
        assertFalse(PremiumEntitlementManager.parsePremiumEnabledFlag("""[{"key":"premium_enabled","enabled":false}]"""))
        assertFalse(PremiumEntitlementManager.parsePremiumEnabledFlag("""[{"key":"premium_enabled","value":false}]"""))
        assertTrue(PremiumEntitlementManager.parsePremiumEnabledFlag("""[{"key":"other_flag","enabled":false}]"""))
        assertTrue(PremiumEntitlementManager.parsePremiumEnabledFlag(""))
        assertFalse(PremiumEntitlementManager.parsePremiumEnabledFlag("""[{"name":"premium_enabled","enabled":false}]"""))
        assertTrue(PremiumEntitlementManager.parsePremiumEnabledFlag("""[{"name":"premium_enabled","enabled":true}]"""))
        assertTrue(PremiumEntitlementManager.parsePremiumEnabledFlag("""[{"name":"other_flag","enabled":false}]"""))
    }

    @Test
    fun upgradeWithoutSavedCheckTime_keepsPremiumActiveAndSeedsTimestamp() {
        context.getSharedPreferences("ace_account", Context.MODE_PRIVATE).edit()
            .putString("plan", "premium")
            .putLong("plan_expires_at", 0L)
            .commit()
        val sp = context.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
        sp.edit()
            .putBoolean(PremiumEntitlementManager.KEY_PREMIUM_EFFECTIVE, true)
            .putBoolean("theme_amoled", true)
            .commit()

        val effective = PremiumEntitlementManager.checkAndEnforce(context)
        assertTrue(effective)
        assertTrue(PremiumEntitlementManager.isPremiumEffective(context))
        assertFalse(PremiumEntitlementManager.isExpiredNoticePending(context))
        assertTrue(sp.getLong(PremiumEntitlementManager.KEY_LAST_SERVER_VERIFIED_MS, 0L) > 0L)
        assertTrue(sp.getBoolean("theme_amoled", false))
    }

    @Test
    fun logout_clearsPremiumFlagsWithoutExpiryNotice() {
        val sp = context.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
        sp.edit()
            .putBoolean(PremiumEntitlementManager.KEY_PREMIUM_EFFECTIVE, true)
            .putBoolean("premium_had_effective", true)
            .commit()
        context.getSharedPreferences("ace_account", Context.MODE_PRIVATE).edit()
            .putString("plan", "premium")
            .commit()

        com.nusantara.injector.account.AccountManager.logout(context)

        assertFalse(sp.getBoolean(PremiumEntitlementManager.KEY_PREMIUM_EFFECTIVE, true))
        assertFalse(sp.getBoolean("premium_had_effective", true))
        assertFalse(PremiumEntitlementManager.isExpiredNoticePending(context))
        PremiumEntitlementManager.checkAndEnforce(context)
        assertFalse(PremiumEntitlementManager.isExpiredNoticePending(context))
    }

    @Test
    fun clockTamper_usesDeviceTimeCapturedAtVerification() {
        val serverNow = baseNowMs
        val deviceNow = baseNowMs - (10L * 60L * 1000L)
        val eval = PremiumEntitlementManager.evaluateEntitlement(
            plan = "premium",
            planExpiresAtMs = 0L,
            lastServerVerifiedMs = serverNow,
            lastVerifiedElapsedMs = baseElapsedMs,
            premiumEnabledServer = true,
            nowWallMs = deviceNow,
            nowElapsedMs = baseElapsedMs + 1_000L,
            lastVerifiedDeviceWallMs = deviceNow
        )
        assertTrue(eval.effective)
        assertEquals(EntitlementReason.ACTIVE, eval.reason)
    }

    @Test
    fun downgrade_disablesFeatureSchedulesAndRestoresThem() {
        val featureSchedules = JSONArray()
            .put(JSONObject().put("connect", "08:00").put("enabled", true))
            .toString()
        context.getSharedPreferences("ace_features", Context.MODE_PRIVATE)
            .edit().putString("schedules", featureSchedules).commit()
        val sp = context.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
        sp.edit().putBoolean(PremiumEntitlementManager.KEY_PREMIUM_EFFECTIVE, true).commit()

        PremiumEntitlementManager.enforceFreeTier(context, EntitlementReason.EXPIRED)
        val disabled = JSONArray(
            context.getSharedPreferences("ace_features", Context.MODE_PRIVATE).getString("schedules", "[]")
        )
        assertFalse(disabled.getJSONObject(0).optBoolean("enabled", true))
        val saved = JSONObject(sp.getString(PremiumEntitlementManager.KEY_SAVED_SETTINGS, "")!!)
        assertTrue(saved.optString("feature_schedules").contains("08:00"))

        PremiumEntitlementManager.restorePremiumSettingsIfNeeded(context)
        val restored = JSONArray(
            context.getSharedPreferences("ace_features", Context.MODE_PRIVATE).getString("schedules", "[]")
        )
        assertTrue(restored.getJSONObject(0).optBoolean("enabled", false))
    }
}
