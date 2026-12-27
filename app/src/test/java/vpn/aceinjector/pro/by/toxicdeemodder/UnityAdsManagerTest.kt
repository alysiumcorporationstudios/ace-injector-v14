package vpn.aceinjector.pro.by.toxicdeemodder

import android.app.Activity
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import vpn.aceinjector.pro.by.toxicdeemodder.ads.AdsSdkBackend
import vpn.aceinjector.pro.by.toxicdeemodder.ads.NetworkAdCallback
import vpn.aceinjector.pro.by.toxicdeemodder.ads.NetworkInitCallback
import vpn.aceinjector.pro.by.toxicdeemodder.ads.UnityAdsManager
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UnityAdsManagerTest {

    private class FakeStartIoUnityBackend : AdsSdkBackend {
        var lastConsentGranted: Boolean? = null

        var startIoInitCalls = 0
        var lastStartIoAppId: String? = null
        var lastStartIoTestAds: Boolean? = null
        var lastStartIoInitCb: NetworkInitCallback? = null

        var startIoInterstitialLoadCalls = 0
        var startIoInterstitialReady = false
        var startIoInterstitialShowCalls = 0
        var startIoInterstitialClearCalls = 0
        var lastStartIoInterstitialLoadCb: NetworkAdCallback? = null
        var lastStartIoInterstitialShowCb: NetworkAdCallback? = null

        var startIoRewardedLoadCalls = 0
        var startIoRewardedReady = false
        var startIoRewardedShowCalls = 0
        var lastStartIoRewardedLoadCb: NetworkAdCallback? = null
        var lastStartIoRewardedShowCb: NetworkAdCallback? = null

        var unityInitCalls = 0
        var unityInitialized = false
        var lastUnityInitCb: NetworkInitCallback? = null

        var unityInterstitialLoadCalls = 0
        var unityInterstitialReady = false
        var unityInterstitialShowCalls = 0
        var lastUnityInterstitialLoadCb: NetworkAdCallback? = null
        var lastUnityInterstitialShowCb: NetworkAdCallback? = null

        var unityRewardedLoadCalls = 0
        var unityRewardedReady = false
        var unityRewardedShowCalls = 0
        var lastUnityRewardedLoadCb: NetworkAdCallback? = null
        var lastUnityRewardedShowCb: NetworkAdCallback? = null

        override fun applyPrivacyConsent(context: Context, granted: Boolean) {
            lastConsentGranted = granted
        }

        override fun initStartIo(context: Context, appId: String, testAds: Boolean, callback: NetworkInitCallback) {
            startIoInitCalls++
            lastStartIoAppId = appId
            lastStartIoTestAds = testAds
            lastStartIoInitCb = callback
        }

        override fun loadStartIoInterstitial(context: Context, callback: NetworkAdCallback) {
            startIoInterstitialLoadCalls++
            lastStartIoInterstitialLoadCb = callback
        }

        override fun isStartIoInterstitialReady(): Boolean = startIoInterstitialReady

        override fun showStartIoInterstitial(activity: Activity, callback: NetworkAdCallback) {
            startIoInterstitialShowCalls++
            lastStartIoInterstitialShowCb = callback
        }

        override fun clearStartIoInterstitial() {
            startIoInterstitialClearCalls++
            startIoInterstitialReady = false
        }

        override fun loadStartIoRewarded(context: Context, callback: NetworkAdCallback) {
            startIoRewardedLoadCalls++
            lastStartIoRewardedLoadCb = callback
        }

        override fun isStartIoRewardedReady(): Boolean = startIoRewardedReady

        override fun showStartIoRewarded(activity: Activity, callback: NetworkAdCallback) {
            startIoRewardedShowCalls++
            lastStartIoRewardedShowCb = callback
        }

        override fun clearStartIoRewarded() {
            startIoRewardedReady = false
        }

        override fun initUnityFallback(context: Context, gameId: String, testMode: Boolean, callback: NetworkInitCallback) {
            unityInitCalls++
            lastUnityInitCb = callback
        }

        override fun isUnityFallbackInitialized(): Boolean = unityInitialized

        override fun loadUnityInterstitial(placementId: String, callback: NetworkAdCallback) {
            unityInterstitialLoadCalls++
            lastUnityInterstitialLoadCb = callback
        }

        override fun isUnityInterstitialReady(): Boolean = unityInterstitialReady

        override fun showUnityInterstitial(activity: Activity, placementId: String, callback: NetworkAdCallback) {
            unityInterstitialShowCalls++
            lastUnityInterstitialShowCb = callback
        }

        override fun loadUnityRewarded(placementId: String, callback: NetworkAdCallback) {
            unityRewardedLoadCalls++
            lastUnityRewardedLoadCb = callback
        }

        override fun isUnityRewardedReady(): Boolean = unityRewardedReady

        override fun showUnityRewarded(activity: Activity, placementId: String, callback: NetworkAdCallback) {
            unityRewardedShowCalls++
            lastUnityRewardedShowCb = callback
        }
    }

    private lateinit var context: Context
    private lateinit var activity: Activity
    private lateinit var fake: FakeStartIoUnityBackend
    private var nowMs = 1_000_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        fake = FakeStartIoUnityBackend()
        nowMs = 1_000_000L
        UnityAdsManager.resetForTesting(fake)
        UnityAdsManager.clockMs = { nowMs }
    }

    @After
    fun tearDown() {
        UnityAdsManager.resetForTesting(null)
    }

    @Test
    fun `build config carries StartIO primary app id and Unity fallback defaults`() {
        assertEquals("211636576", BuildConfig.STARTIO_APP_ID)
        assertEquals("6143657", BuildConfig.UNITY_GAME_ID)
        assertEquals("Banner_Android", BuildConfig.UNITY_BANNER_ID)
        assertEquals("Interstitial_Android", BuildConfig.UNITY_INTERSTITIAL_ID)
        assertEquals("StateCraft", BuildConfig.UNITY_REWARDED_ID)
        assertTrue(BuildConfig.ASPIRE_AI_URL.isNotBlank())
        assertTrue(BuildConfig.POLAR_CHECKOUT_URL.isNotBlank())
        assertTrue(BuildConfig.POLAR_PORTAL_URL.isNotBlank())
    }

    @Test
    fun `initialize configures StartIO with testAds tied to DEBUG and propagates consent`() {
        UnityAdsManager.initialize(context, consentGranted = true)
        assertEquals(true, fake.lastConsentGranted)
        assertEquals("211636576", fake.lastStartIoAppId)
        assertEquals(BuildConfig.DEBUG, fake.lastStartIoTestAds)
        assertEquals(1, fake.startIoInitCalls)
        assertEquals(0, fake.unityInitCalls)

        fake.lastStartIoInitCb?.onInitSuccess()
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)

        assertTrue(UnityAdsManager.state.value.startIoInitialized)
        assertEquals("startio", UnityAdsManager.state.value.activeNetwork)
        assertEquals(1, fake.startIoInterstitialLoadCalls)
        assertEquals(0, fake.unityInterstitialLoadCalls)

        UnityAdsManager.initialize(context, consentGranted = true)
        assertEquals(1, fake.startIoInitCalls)
    }

    @Test
    fun `interstitial falls back to Unity Ads when StartIO has no fill and caps retry at 1 after 30s`() {
        fake.unityInitialized = true
        UnityAdsManager.initialize(context, consentGranted = true)
        fake.lastStartIoInitCb?.onInitSuccess()
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
        assertEquals(1, fake.startIoInterstitialLoadCalls)

        // Start.io no fill -> falls back to Unity Ads interstitial
        fake.lastStartIoInterstitialLoadCb?.onAdLoadFailed("204 no fill")
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        assertEquals(1, fake.unityInterstitialLoadCalls)

        // Unity fallback also fails -> schedules at most 1 retry after 30s
        fake.lastUnityInterstitialLoadCb?.onAdLoadFailed("no fill")
        shadowOf(Looper.getMainLooper()).idleFor(15_000, TimeUnit.MILLISECONDS)
        assertEquals(1, fake.startIoInterstitialLoadCalls)

        shadowOf(Looper.getMainLooper()).idleFor(16_000, TimeUnit.MILLISECONDS)
        assertEquals(2, fake.startIoInterstitialLoadCalls)

        // Second failure cycle must NOT trigger a 3rd Start.io retry
        fake.lastStartIoInterstitialLoadCb?.onAdLoadFailed("204 no fill")
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        fake.lastUnityInterstitialLoadCb?.onAdLoadFailed("no fill")
        shadowOf(Looper.getMainLooper()).idleFor(90_000, TimeUnit.MILLISECONDS)
        assertEquals(2, fake.startIoInterstitialLoadCalls)
    }

    @Test
    fun `interstitial prefers StartIO, clears instance after show, respects 90s cooldown, and skips premium`() {
        UnityAdsManager.initialize(context, consentGranted = true)
        fake.lastStartIoInitCb?.onInitSuccess()
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)

        fake.startIoInterstitialReady = true
        fake.lastStartIoInterstitialLoadCb?.onAdLoaded()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        // Premium skipped
        UnityAdsManager.showInterstitialIfReady(activity, isPremium = true)
        assertEquals(0, fake.startIoInterstitialShowCalls)

        // Free user sees Start.io primary
        UnityAdsManager.showInterstitialIfReady(activity, isPremium = false)
        assertEquals(1, fake.startIoInterstitialShowCalls)
        assertEquals(0, fake.unityInterstitialShowCalls)

        fake.lastStartIoInterstitialShowCb?.onAdClosed()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        assertTrue(fake.startIoInterstitialClearCalls >= 1)

        // Reload next interstitial
        UnityAdsManager.ensureReady(context, consentGranted = true, isPremium = false, isPostConnect = false)
        fake.startIoInterstitialReady = true
        fake.lastStartIoInterstitialLoadCb?.onAdLoaded()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        // Blocked inside 90s cooldown
        nowMs += 45_000L
        UnityAdsManager.showInterstitialIfReady(activity, isPremium = false)
        assertEquals(1, fake.startIoInterstitialShowCalls)

        // Allowed after 90s cooldown
        nowMs += 50_000L
        UnityAdsManager.showInterstitialIfReady(activity, isPremium = false)
        assertEquals(2, fake.startIoInterstitialShowCalls)
    }

    @Test
    fun `rewarded video grants reward strictly on completion and skips when dismissed early`() {
        UnityAdsManager.initialize(context, consentGranted = true)
        fake.lastStartIoInitCb?.onInitSuccess()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        var rewards = 0
        var closed = 0
        val msgs = mutableListOf<String>()

        // Tapping before loaded queues and auto-plays Start.io REWARDED_VIDEO
        UnityAdsManager.showRewarded(activity, { rewards++ }, { closed++ }, { msgs += it })
        assertEquals(1, fake.startIoRewardedLoadCalls)

        fake.startIoRewardedReady = true
        fake.lastStartIoRewardedLoadCb?.onAdLoaded()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        assertEquals(1, fake.startIoRewardedShowCalls)

        // Dismissed without onAdRewarded -> NO reward
        fake.startIoRewardedReady = false
        fake.lastStartIoRewardedShowCb?.onAdClosed()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        assertEquals(0, rewards)
        assertEquals(1, closed)
        assertTrue(msgs.any { it.contains("skipped", ignoreCase = true) })

        // Now complete the video -> grants reward
        UnityAdsManager.showRewarded(activity, { rewards++ }, { closed++ }, { msgs += it })
        fake.startIoRewardedReady = true
        fake.lastStartIoRewardedLoadCb?.onAdLoaded()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        fake.lastStartIoRewardedShowCb?.onAdRewarded()
        fake.lastStartIoRewardedShowCb?.onAdClosed()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        assertEquals(1, rewards)
        assertEquals(2, closed)
    }

    @Test
    fun `rewarded video falls back to Unity Ads when StartIO fails to load`() {
        fake.unityInitialized = true
        UnityAdsManager.initialize(context, consentGranted = true)
        fake.lastStartIoInitCb?.onInitSuccess()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        var rewarded = false
        UnityAdsManager.showRewarded(activity, { rewarded = true }, {}, {})
        assertEquals(1, fake.startIoRewardedLoadCalls)

        // Start.io fails -> automatically loads Unity Ads fallback rewarded video
        fake.lastStartIoRewardedLoadCb?.onAdLoadFailed("no fill")
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        assertEquals(1, fake.unityRewardedLoadCalls)

        fake.unityRewardedReady = true
        fake.lastUnityRewardedLoadCb?.onAdLoaded()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        assertEquals(1, fake.unityRewardedShowCalls)
        assertEquals("unity_fallback", UnityAdsManager.state.value.activeNetwork)

        fake.lastUnityRewardedShowCb?.onAdRewarded()
        fake.lastUnityRewardedShowCb?.onAdClosed()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        assertTrue(rewarded)
    }
}
