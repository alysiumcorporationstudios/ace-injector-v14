package vpn.aceinjector.pro.by.toxicdeemodder

import android.app.Activity
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.unity3d.ads.IUnityAdsInitializationListener
import com.unity3d.ads.IUnityAdsLoadListener
import com.unity3d.ads.IUnityAdsShowListener
import com.unity3d.ads.UnityAds
import com.unity3d.ads.UnityAdsShowOptions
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
import vpn.aceinjector.pro.by.toxicdeemodder.ads.UnityAdsManager
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UnityAdsManagerTest {

    private class FakeAdsBackend : AdsSdkBackend {
        var sdkInitialized = false
        var initCalls = 0
        var lastConsentGranted: Boolean? = null
        var lastInitListener: IUnityAdsInitializationListener? = null
        val loadListeners = mutableMapOf<String, IUnityAdsLoadListener>()
        val loadCalls = mutableMapOf<String, Int>()
        var lastShowPlacement: String? = null
        var lastShowListener: IUnityAdsShowListener? = null
        var showCalls = 0

        override fun isInitialized(): Boolean = sdkInitialized

        override fun applyPrivacyConsent(context: Context, granted: Boolean) {
            lastConsentGranted = granted
        }

        override fun initialize(
            context: Context,
            gameId: String,
            testMode: Boolean,
            listener: IUnityAdsInitializationListener
        ) {
            initCalls++
            lastInitListener = listener
        }

        override fun load(placementId: String, listener: IUnityAdsLoadListener) {
            loadCalls[placementId] = (loadCalls[placementId] ?: 0) + 1
            loadListeners[placementId] = listener
        }

        override fun show(
            activity: Activity,
            placementId: String,
            options: UnityAdsShowOptions,
            listener: IUnityAdsShowListener
        ) {
            showCalls++
            lastShowPlacement = placementId
            lastShowListener = listener
        }
    }

    private lateinit var context: Context
    private lateinit var activity: Activity
    private lateinit var fake: FakeAdsBackend
    private var nowMs = 1_000_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        fake = FakeAdsBackend()
        nowMs = 1_000_000L
        UnityAdsManager.resetForTesting(fake)
        UnityAdsManager.clockMs = { nowMs }
    }

    @After
    fun tearDown() {
        UnityAdsManager.resetForTesting(null)
    }

    @Test
    fun `initialize succeeds and preloads rewarded and interstitial`() {
        UnityAdsManager.initialize(context, consentGranted = true)
        assertEquals(true, fake.lastConsentGranted)
        assertTrue(UnityAdsManager.state.value.initializing)
        assertFalse(UnityAdsManager.state.value.initialized)

        fake.sdkInitialized = true
        fake.lastInitListener?.onInitializationComplete()
        assertTrue(UnityAdsManager.state.value.initialized)
        assertFalse(UnityAdsManager.state.value.initializing)

        shadowOf(Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS)
        assertEquals(1, fake.loadCalls[UnityAdsManager.REWARDED_PLACEMENT_ID])
        assertEquals(1, fake.loadCalls[UnityAdsManager.INTERSTITIAL_PLACEMENT_ID])
    }

    @Test
    fun `init watchdog recovers from hanging SDK initialization and retries`() {
        UnityAdsManager.initialize(context, consentGranted = false)
        assertEquals(1, fake.initCalls)
        assertTrue(UnityAdsManager.state.value.initializing)

        // Advance past INIT_TIMEOUT_MS (15s) without callback
        shadowOf(Looper.getMainLooper()).idleFor(UnityAdsManager.INIT_TIMEOUT_MS + 100L, TimeUnit.MILLISECONDS)
        assertFalse(UnityAdsManager.state.value.initializing)
        assertEquals(1, UnityAdsManager.state.value.initRetryCount)

        // Advance past first retry backoff (5s)
        shadowOf(Looper.getMainLooper()).idleFor(5_100L, TimeUnit.MILLISECONDS)
        assertEquals(2, fake.initCalls)
    }

    @Test
    fun `rewarded load timeout clears loading flag and auto-retries`() {
        UnityAdsManager.initialize(context, consentGranted = true)
        fake.sdkInitialized = true
        fake.lastInitListener?.onInitializationComplete()
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)

        assertTrue(UnityAdsManager.state.value.rewardedLoading)
        assertEquals(1, fake.loadCalls[UnityAdsManager.REWARDED_PLACEMENT_ID])

        // Advance past LOAD_TIMEOUT_MS (18s) with no callback
        shadowOf(Looper.getMainLooper()).idleFor(UnityAdsManager.LOAD_TIMEOUT_MS + 100L, TimeUnit.MILLISECONDS)
        assertFalse(UnityAdsManager.state.value.rewardedLoading)
        assertEquals(1, UnityAdsManager.state.value.rewardedRetryCount)

        // Advance past backoff (5s) -> automatic retry fires
        shadowOf(Looper.getMainLooper()).idleFor(5_100L, TimeUnit.MILLISECONDS)
        assertEquals(2, fake.loadCalls[UnityAdsManager.REWARDED_PLACEMENT_ID])
    }

    @Test
    fun `tapping rewarded before init queues and auto-plays once loaded`() {
        var rewarded = false
        var closed = false
        val messages = mutableListOf<String>()

        UnityAdsManager.showRewarded(
            activity = activity,
            onRewardEarned = { rewarded = true },
            onAdClosed = { closed = true },
            onMessage = { messages += it }
        )

        assertEquals(1, fake.initCalls)
        assertTrue(messages.any { it.contains("Preparing video ad", ignoreCase = true) })

        fake.sdkInitialized = true
        fake.lastInitListener?.onInitializationComplete()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        // Rewarded ad load fires immediately because user is waiting
        assertEquals(1, fake.loadCalls[UnityAdsManager.REWARDED_PLACEMENT_ID])
        fake.loadListeners[UnityAdsManager.REWARDED_PLACEMENT_ID]
            ?.onUnityAdsAdLoaded(UnityAdsManager.REWARDED_PLACEMENT_ID)

        // Ad auto-plays immediately!
        assertEquals(1, fake.showCalls)
        assertEquals(UnityAdsManager.REWARDED_PLACEMENT_ID, fake.lastShowPlacement)
        assertTrue(UnityAdsManager.state.value.rewardedShowing)

        fake.lastShowListener?.onUnityAdsShowComplete(
            UnityAdsManager.REWARDED_PLACEMENT_ID,
            UnityAds.UnityAdsShowCompletionState.COMPLETED
        )
        assertTrue(rewarded)
        assertTrue(closed)
        assertFalse(UnityAdsManager.state.value.rewardedShowing)
    }

    @Test
    fun `skipped rewarded video does not grant bonus time`() {
        UnityAdsManager.initialize(context, consentGranted = true)
        fake.sdkInitialized = true
        fake.lastInitListener?.onInitializationComplete()
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        fake.loadListeners[UnityAdsManager.REWARDED_PLACEMENT_ID]
            ?.onUnityAdsAdLoaded(UnityAdsManager.REWARDED_PLACEMENT_ID)

        var rewarded = false
        var closed = false
        val messages = mutableListOf<String>()

        UnityAdsManager.showRewarded(
            activity = activity,
            onRewardEarned = { rewarded = true },
            onAdClosed = { closed = true },
            onMessage = { messages += it }
        )
        fake.lastShowListener?.onUnityAdsShowComplete(
            UnityAdsManager.REWARDED_PLACEMENT_ID,
            UnityAds.UnityAdsShowCompletionState.SKIPPED
        )

        assertFalse(rewarded)
        assertTrue(closed)
        assertTrue(messages.any { it.contains("skipped", ignoreCase = true) })
    }

    @Test
    fun `interstitial respects cooldown and skips for premium`() {
        UnityAdsManager.initialize(context, consentGranted = true)
        fake.sdkInitialized = true
        fake.lastInitListener?.onInitializationComplete()
        shadowOf(Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS)
        fake.loadListeners[UnityAdsManager.INTERSTITIAL_PLACEMENT_ID]
            ?.onUnityAdsAdLoaded(UnityAdsManager.INTERSTITIAL_PLACEMENT_ID)

        // Premium never sees interstitial
        UnityAdsManager.showInterstitialIfReady(activity, isPremium = true)
        assertEquals(0, fake.showCalls)

        // First free interstitial shows
        UnityAdsManager.showInterstitialIfReady(activity, isPremium = false)
        assertEquals(1, fake.showCalls)
        fake.lastShowListener?.onUnityAdsShowComplete(
            UnityAdsManager.INTERSTITIAL_PLACEMENT_ID,
            UnityAds.UnityAdsShowCompletionState.COMPLETED
        )
        fake.loadListeners[UnityAdsManager.INTERSTITIAL_PLACEMENT_ID]
            ?.onUnityAdsAdLoaded(UnityAdsManager.INTERSTITIAL_PLACEMENT_ID)

        // Inside 90s cooldown -> blocked
        nowMs += 30_000L
        UnityAdsManager.showInterstitialIfReady(activity, isPremium = false)
        assertEquals(1, fake.showCalls)

        // Past 90s cooldown -> allowed again
        nowMs += 65_000L
        UnityAdsManager.showInterstitialIfReady(activity, isPremium = false)
        assertEquals(2, fake.showCalls)
    }

    @Test
    fun `ensureReady clears stuck showing flag and triggers banner refresh`() {
        UnityAdsManager.initialize(context, consentGranted = true)
        fake.sdkInitialized = true
        fake.lastInitListener?.onInitializationComplete()
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        fake.loadListeners[UnityAdsManager.REWARDED_PLACEMENT_ID]
            ?.onUnityAdsAdLoaded(UnityAdsManager.REWARDED_PLACEMENT_ID)

        UnityAdsManager.showRewarded(activity, {}, {}, {})
        assertTrue(UnityAdsManager.state.value.rewardedShowing)

        val beforeTick = UnityAdsManager.state.value.bannerRefreshTick
        nowMs += UnityAdsManager.SHOW_STUCK_TIMEOUT_MS + 1_000L
        UnityAdsManager.ensureReady(context, consentGranted = true, isPremium = false)

        assertFalse(UnityAdsManager.state.value.rewardedShowing)
        assertEquals(beforeTick + 1, UnityAdsManager.state.value.bannerRefreshTick)
    }
}
