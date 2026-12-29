package vpn.aceinjector.pro.by.toxicdeemodder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig
import vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfigEvaluator
import vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AcePreferences
import vpn.aceinjector.pro.by.toxicdeemodder.update.AppUpdater
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RemoteConfigAndUpdaterTest {

    private lateinit var context: Context

    private val device = RemoteConfigEvaluator.DeviceTarget(
        installId = "install-abc",
        deviceKey = "install-abc",
        countryCode = "ZA",
        countryName = "South Africa",
        carrier = "Vodacom",
        plan = "free",
        versionCode = 20261231,
        nowMs = 1_800_000_000_000L
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        File(context.filesDir, RemoteConfig.CACHE_FILE).delete()
        RemoteConfig.resetForTesting()
        RemoteConfig.loadCacheSync(context)
    }

    @After
    fun tearDown() {
        RemoteConfig.resetForTesting()
    }

    @Test
    fun rolloutBucket_isDeterministicAndHonorsPercentBoundaries() {
        val a = RemoteConfigEvaluator.rolloutBucket("install-abc", "walkthrough_tour")
        val b = RemoteConfigEvaluator.rolloutBucket("install-abc", "walkthrough_tour")
        val otherFlag = RemoteConfigEvaluator.rolloutBucket("install-abc", "remote_config_demo")
        assertEquals(a, b)
        assertTrue(a in 0..99)
        assertNotEquals(a, otherFlag)

        assertFalse(RemoteConfigEvaluator.inRollout("install-abc", "walkthrough_tour", 0))
        assertTrue(RemoteConfigEvaluator.inRollout("install-abc", "walkthrough_tour", 100))
        assertEquals(a < 5, RemoteConfigEvaluator.inRollout("install-abc", "walkthrough_tour", 5))
        assertEquals(a < 20, RemoteConfigEvaluator.inRollout("install-abc", "walkthrough_tour", 20))
        if (a < 5) {
            assertTrue(RemoteConfigEvaluator.inRollout("install-abc", "walkthrough_tour", 20))
        }
    }

    @Test
    fun featureFlagTargeting_respectsKillSwitchAllowBlockAndAudience() {
        val killed = JSONObject()
            .put("key", "demo")
            .put("enabled", false)
            .put("rollout_percent", 100)
        assertFalse(RemoteConfigEvaluator.evaluateFlag(killed, device, true).enabled)

        val allowed = JSONObject()
            .put("key", "demo")
            .put("enabled", true)
            .put("rollout_percent", 0)
            .put("allow_device_keys", org.json.JSONArray().put("install-abc"))
        assertTrue(RemoteConfigEvaluator.evaluateFlag(allowed, device, false).enabled)

        val blocked = JSONObject()
            .put("key", "demo")
            .put("enabled", true)
            .put("rollout_percent", 100)
            .put("block_device_keys", org.json.JSONArray().put("install-abc"))
        assertFalse(RemoteConfigEvaluator.evaluateFlag(blocked, device, true).enabled)

        val countryMiss = JSONObject()
            .put("key", "demo")
            .put("enabled", true)
            .put("rollout_percent", 100)
            .put("countries", org.json.JSONArray().put("US"))
        assertFalse(RemoteConfigEvaluator.evaluateFlag(countryMiss, device, true).enabled)

        val carrierHit = JSONObject()
            .put("key", "demo")
            .put("enabled", true)
            .put("rollout_percent", 100)
            .put("carriers", org.json.JSONArray().put("vodacom"))
            .put("plans", org.json.JSONArray().put("free"))
        assertTrue(RemoteConfigEvaluator.evaluateFlag(carrierHit, device, false).enabled)

        val missing = RemoteConfigEvaluator.evaluateFlag(null, device, true)
        assertTrue(missing.enabled)
        assertFalse(missing.present)
    }

    @Test
    fun remoteConfig_picksHighestPriorityMatchingRow() {
        val low = JSONObject()
            .put("id", 1)
            .put("key", "free_start_minutes")
            .put("value", 10)
            .put("active", true)
            .put("priority", 1)
            .put("rollout_percent", 100)
        val high = JSONObject()
            .put("id", 2)
            .put("key", "free_start_minutes")
            .put("value", 45)
            .put("active", true)
            .put("priority", 9)
            .put("rollout_percent", 100)
            .put("plans", org.json.JSONArray().put("free"))
        val premiumOnly = JSONObject()
            .put("id", 3)
            .put("key", "free_start_minutes")
            .put("value", 90)
            .put("active", true)
            .put("priority", 20)
            .put("rollout_percent", 100)
            .put("plans", org.json.JSONArray().put("premium"))
        val picked = RemoteConfigEvaluator.pickConfigRow(listOf(low, high, premiumOnly), "free_start_minutes", device)
        assertEquals(45, picked!!.optInt("value"))
    }

    @Test
    fun cacheFallback_keepsLastGoodCopyWhenJsonIsBad() {
        val good = """{"flags":[{"key":"remote_config_demo","enabled":true,"rollout_percent":100}],"config":[{"key":"free_start_minutes","value":30,"active":true,"priority":0}]}"""
        assertTrue(RemoteConfig.applyValidatedCache(good, persist = true))
        File(context.filesDir, RemoteConfig.CACHE_FILE).writeText(good)
        assertEquals(1, RemoteConfig.currentFlagsForTesting().size)

        assertFalse(RemoteConfig.applyValidatedCache("{not-json", persist = true))
        assertEquals("remote_config_demo", RemoteConfig.currentFlagsForTesting()[0].optString("key"))

        File(context.filesDir, RemoteConfig.CACHE_FILE).writeText("{broken")
        RemoteConfig.resetForTesting()
        context.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(RemoteConfig.PREFS_CACHE_KEY, good).commit()
        RemoteConfig.loadCacheSync(context)
        assertTrue(RemoteConfig.cacheLoadedForTesting())
        assertEquals("remote_config_demo", RemoteConfig.currentFlagsForTesting()[0].optString("key"))
    }

    @Test
    fun configDefaults_matchCurrentBehaviourWhenNoRowsExist() {
        RemoteConfig.resetForTesting()
        assertEquals(30, RemoteConfig.freeStartMinutes())
        assertEquals(60, RemoteConfig.rewardMinutes())
        assertEquals(30, RemoteConfig.fallbackClaimMinutes())
        assertEquals(2L * 60L * 60L * 1000L, RemoteConfig.fallbackCooldownMs())
        assertEquals(3, RemoteConfig.fallbackMaxPerDay())
        assertTrue(RemoteConfig.startIoEnabled())
        assertTrue(RemoteConfig.unityEnabled())
        assertEquals(listOf("startio", "unity"), RemoteConfig.adNetworkOrder())
        assertFalse(RemoteConfig.maintenance().enabled)
        assertFalse(RemoteConfig.maintenance().blockConnect)
        assertEquals("", RemoteConfig.maintenance().message)
        assertEquals(30L * 60L * 1000L, RemoteConfig.freeStartMs())
        assertEquals(360, RemoteConfig.welcomeGiftMinutes())
        assertTrue(RemoteConfig.welcomeGiftEnabled())
        assertTrue(RemoteConfig.gamingFreeUnlimited())
        assertEquals(10, RemoteConfig.gamingAdCooldownMinutes())
        assertEquals(0, RemoteConfig.gamingAdIntervalMinutes())
        assertTrue(RemoteConfig.gamingModeEnabled())
    }

    @Test
    fun updater_prefersApkUrlAndIgnoresHumanDownloadPages() {
        assertEquals(
            "https://cdn.example.com/ace.apk",
            AppUpdater.resolveApkDownloadUrl("https://cdn.example.com/ace.apk", "https://t.me/AceInjectorVPN")
        )
        assertEquals(
            "https://cdn.example.com/ace-v16.apk",
            AppUpdater.resolveApkDownloadUrl("", "https://cdn.example.com/ace-v16.apk")
        )
        assertEquals("", AppUpdater.resolveApkDownloadUrl("", "https://t.me/AceInjectorVPN"))
        assertEquals("", AppUpdater.resolveApkDownloadUrl("", "https://example.com/android"))
        assertTrue(AppUpdater.looksLikeApkUrl("https://files.example.com/app.apk?token=1"))
        assertFalse(AppUpdater.looksLikeApkUrl("https://t.me/AceInjectorVPN"))
    }

    @Test
    fun updater_versionRolloutAndShaChecks() {
        val installId = "install-abc"
        val bucket = RemoteConfigEvaluator.rolloutBucket(installId, "app_update")

        val newer = AppUpdater.decide(
            currentVersionCode = 20261230,
            remoteVersionCode = 20261231,
            minVersionCode = 0,
            forceUpdate = false,
            rolloutPercent = 100,
            installId = installId
        )
        assertTrue(newer.updateAvailable)
        assertFalse(newer.updateBlocked)

        val skipped = AppUpdater.decide(
            currentVersionCode = 20261230,
            remoteVersionCode = 20261231,
            minVersionCode = 0,
            forceUpdate = false,
            rolloutPercent = 0,
            installId = installId
        )
        assertFalse(skipped.updateAvailable)

        val forced = AppUpdater.decide(
            currentVersionCode = 20261230,
            remoteVersionCode = 20261231,
            minVersionCode = 20261231,
            forceUpdate = true,
            rolloutPercent = 0,
            installId = installId
        )
        assertTrue(forced.updateAvailable)
        assertTrue(forced.updateBlocked)

        val partial = AppUpdater.decide(
            currentVersionCode = 20261230,
            remoteVersionCode = 20261231,
            minVersionCode = 0,
            forceUpdate = false,
            rolloutPercent = (bucket + 1).coerceAtMost(100),
            installId = installId
        )
        assertEquals(bucket < (bucket + 1).coerceAtMost(100), partial.updateAvailable)

        val apk = File(context.cacheDir, "sha-test.apk")
        apk.writeBytes(byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4, 5, 6))
        val sha = AppUpdater.sha256Hex(apk)
        assertTrue(AppUpdater.looksLikeApk(apk))
        assertTrue(AppUpdater.sha256Matches(apk, sha))
        assertTrue(AppUpdater.sha256Matches(apk, sha.uppercase()))
        assertFalse(AppUpdater.sha256Matches(apk, "00"))
        assertTrue(AppUpdater.sizeMatches(apk, apk.length()))
        assertFalse(AppUpdater.sizeMatches(apk, apk.length() + 1))
        assertTrue(AppUpdater.sha256Matches(apk, ""))
        apk.delete()
    }
}
