package vpn.aceinjector.pro.by.toxicdeemodder.ads

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.nusantara.injector.account.AccountManager
import com.startapp.sdk.adsbase.Ad
import com.startapp.sdk.adsbase.StartAppAd
import com.startapp.sdk.adsbase.StartAppSDK
import com.startapp.sdk.adsbase.adlisteners.AdDisplayListener
import com.startapp.sdk.adsbase.adlisteners.AdEventListener
import com.startapp.sdk.adsbase.adlisteners.VideoListener
import com.unity3d.ads.IUnityAdsInitializationListener
import com.unity3d.ads.IUnityAdsLoadListener
import com.unity3d.ads.IUnityAdsShowListener
import com.unity3d.ads.UnityAds
import com.unity3d.ads.UnityAdsShowOptions
import com.unity3d.ads.metadata.MetaData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicReference

data class AdRuntimeState(
    val initialized: Boolean = false,
    val initializing: Boolean = false,
    val startIoInitialized: Boolean = false,
    val unityFallbackInitialized: Boolean = false,
    val rewardedReady: Boolean = false,
    val rewardedLoading: Boolean = false,
    val rewardedShowing: Boolean = false,
    val rewardedRetryCount: Int = 0,
    val interstitialReady: Boolean = false,
    val interstitialLoading: Boolean = false,
    val interstitialShowing: Boolean = false,
    val interstitialRetryCount: Int = 0,
    val initRetryCount: Int = 0,
    val bannerRefreshTick: Int = 0,
    val activeNetwork: String = "startio",
    val lastMessage: String? = null
)

internal interface NetworkInitCallback {
    fun onInitSuccess()
    fun onInitFailed(errorMessage: String)
}

internal interface NetworkAdCallback {
    fun onAdLoaded()
    fun onAdLoadFailed(errorMessage: String)
    fun onAdDisplayed()
    fun onAdDisplayFailed(errorMessage: String)
    fun onAdClicked()
    fun onAdClosed()
    fun onAdRewarded() = Unit
}

/**
 * Abstraction over Start.io (primary) and standalone Unity Ads (fallback) so init,
 * consent, premium gating, fallback routing, retry caps, cooldowns, and post-connect
 * refresh can be unit-tested deterministically via Robolectric.
 */
internal interface AdsSdkBackend {
    fun applyPrivacyConsent(context: Context, granted: Boolean)

    // Primary: Start.io
    fun initStartIo(context: Context, appId: String, testAds: Boolean, callback: NetworkInitCallback)
    fun loadStartIoInterstitial(context: Context, callback: NetworkAdCallback)
    fun isStartIoInterstitialReady(): Boolean
    fun showStartIoInterstitial(activity: Activity, callback: NetworkAdCallback)
    fun clearStartIoInterstitial()
    fun loadStartIoRewarded(context: Context, callback: NetworkAdCallback)
    fun isStartIoRewardedReady(): Boolean
    fun showStartIoRewarded(activity: Activity, callback: NetworkAdCallback)
    fun clearStartIoRewarded()

    // Fallback: standalone Unity Ads
    fun initUnityFallback(context: Context, gameId: String, testMode: Boolean, callback: NetworkInitCallback)
    fun isUnityFallbackInitialized(): Boolean
    fun loadUnityInterstitial(placementId: String, callback: NetworkAdCallback)
    fun isUnityInterstitialReady(): Boolean
    fun showUnityInterstitial(activity: Activity, placementId: String, callback: NetworkAdCallback)
    fun loadUnityRewarded(placementId: String, callback: NetworkAdCallback)
    fun isUnityRewardedReady(): Boolean
    fun showUnityRewarded(activity: Activity, placementId: String, callback: NetworkAdCallback)

    fun reset() = Unit
}

private object RealStartIoWithUnityFallbackBackend : AdsSdkBackend {
    private var startIoInterstitial: StartAppAd? = null
    private var startIoInterstitialReady: Boolean = false
    private var startIoRewarded: StartAppAd? = null
    private var startIoRewardedReady: Boolean = false
    private var unityInterstitialReady: Boolean = false
    private var unityRewardedReady: Boolean = false

    override fun applyPrivacyConsent(context: Context, granted: Boolean) {
        val appCtx = context.applicationContext
        runCatching {
            StartAppSDK.setUserConsent(appCtx, "pas", System.currentTimeMillis(), granted)
        }.onFailure {
            Log.w("AceAds", "Start.io setUserConsent failed: ${it.message}")
        }
        runCatching {
            val gdpr = MetaData(appCtx)
            gdpr.set("gdpr.consent", granted)
            gdpr.commit()
        }.onFailure { Log.w("AceAds", "Unity GDPR metadata commit failed: ${it.message}") }
        runCatching {
            val privacy = MetaData(appCtx)
            privacy.set("privacy.consent", granted)
            privacy.commit()
        }.onFailure { Log.w("AceAds", "Unity privacy metadata commit failed: ${it.message}") }
    }

    override fun initStartIo(
        context: Context,
        appId: String,
        testAds: Boolean,
        callback: NetworkInitCallback
    ) {
        val appCtx = context.applicationContext
        StartAppSDK.setTestAdsEnabled(testAds)
        // Start.io SDK 6.0.0 removed StartAppAd.disableSplash() and
        // InitParams.setReturnAdsEnabled(); splash is disabled in AndroidManifest
        // via com.startapp.sdk.SPLASH_ENABLED=false. Keep auto interstitials off.
        StartAppAd.disableAutoInterstitial()
        StartAppSDK.initParams(appCtx, appId)
            .setCallback {
                callback.onInitSuccess()
            }
            .init()
    }

    override fun loadStartIoInterstitial(context: Context, callback: NetworkAdCallback) {
        startIoInterstitialReady = false
        val ad = StartAppAd(context.applicationContext)
        startIoInterstitial = ad
        ad.loadAd(object : AdEventListener {
            override fun onReceiveAd(ad: Ad) {
                startIoInterstitialReady = true
                callback.onAdLoaded()
            }

            override fun onFailedToReceiveAd(ad: Ad?) {
                startIoInterstitialReady = false
                startIoInterstitial = null
                callback.onAdLoadFailed(ad?.errorMessage ?: "Start.io interstitial no fill")
            }
        })
    }

    override fun isStartIoInterstitialReady(): Boolean =
        startIoInterstitial != null && startIoInterstitialReady

    override fun showStartIoInterstitial(activity: Activity, callback: NetworkAdCallback) {
        val ad = startIoInterstitial
        if (ad == null || !startIoInterstitialReady) {
            callback.onAdDisplayFailed("Start.io interstitial not ready")
            return
        }
        startIoInterstitialReady = false
        // Start.io resolves the host Activity from the StartAppAd context.
        // Ads loaded with applicationContext must be rebound before showAd().
        ad.setContext(activity)
        val shown = ad.showAd(object : AdDisplayListener {
            override fun adHidden(ad: Ad?) {
                startIoInterstitial = null
                callback.onAdClosed()
            }

            override fun adDisplayed(ad: Ad?) {
                callback.onAdDisplayed()
            }

            override fun adClicked(ad: Ad?) {
                callback.onAdClicked()
            }

            override fun adNotDisplayed(ad: Ad?) {
                startIoInterstitial = null
                callback.onAdDisplayFailed(ad?.errorMessage ?: "Start.io interstitial not displayed")
            }
        })
        if (!shown) {
            startIoInterstitial = null
            callback.onAdDisplayFailed("Start.io interstitial could not be shown")
        }
    }

    override fun clearStartIoInterstitial() {
        startIoInterstitial = null
        startIoInterstitialReady = false
    }

    override fun loadStartIoRewarded(context: Context, callback: NetworkAdCallback) {
        startIoRewardedReady = false
        val ad = StartAppAd(context.applicationContext)
        startIoRewarded = ad
        ad.loadAd(
            StartAppAd.AdMode.REWARDED_VIDEO,
            object : AdEventListener {
                override fun onReceiveAd(ad: Ad) {
                    startIoRewardedReady = true
                    callback.onAdLoaded()
                }

                override fun onFailedToReceiveAd(ad: Ad?) {
                    startIoRewardedReady = false
                    startIoRewarded = null
                    callback.onAdLoadFailed(ad?.errorMessage ?: "Start.io rewarded video no fill")
                }
            }
        )
    }

    override fun isStartIoRewardedReady(): Boolean =
        startIoRewarded != null && startIoRewardedReady

    override fun showStartIoRewarded(activity: Activity, callback: NetworkAdCallback) {
        val ad = startIoRewarded
        if (ad == null || !startIoRewardedReady) {
            callback.onAdDisplayFailed("Start.io rewarded video not ready")
            return
        }
        startIoRewardedReady = false
        ad.setContext(activity)
        ad.setVideoListener(object : VideoListener {
            override fun onVideoCompleted() {
                callback.onAdRewarded()
            }
        })
        val shown = ad.showAd(object : AdDisplayListener {
            override fun adHidden(ad: Ad?) {
                startIoRewarded = null
                callback.onAdClosed()
            }

            override fun adDisplayed(ad: Ad?) {
                callback.onAdDisplayed()
            }

            override fun adClicked(ad: Ad?) {
                callback.onAdClicked()
            }

            override fun adNotDisplayed(ad: Ad?) {
                startIoRewarded = null
                callback.onAdDisplayFailed(ad?.errorMessage ?: "Start.io rewarded video not displayed")
            }
        })
        if (!shown) {
            startIoRewarded = null
            callback.onAdDisplayFailed("Start.io rewarded video could not be shown")
        }
    }

    override fun clearStartIoRewarded() {
        startIoRewarded = null
        startIoRewardedReady = false
    }

    override fun initUnityFallback(
        context: Context,
        gameId: String,
        testMode: Boolean,
        callback: NetworkInitCallback
    ) {
        UnityAds.initialize(
            context.applicationContext,
            gameId,
            testMode,
            object : IUnityAdsInitializationListener {
                override fun onInitializationComplete() {
                    callback.onInitSuccess()
                }

                override fun onInitializationFailed(
                    error: UnityAds.UnityAdsInitializationError?,
                    message: String?
                ) {
                    callback.onInitFailed(message?.takeIf { it.isNotBlank() } ?: error?.name ?: "Unity fallback init failed")
                }
            }
        )
    }

    override fun isUnityFallbackInitialized(): Boolean =
        runCatching { UnityAds.isInitialized }.getOrDefault(false)

    override fun loadUnityInterstitial(placementId: String, callback: NetworkAdCallback) {
        unityInterstitialReady = false
        UnityAds.load(
            placementId,
            object : IUnityAdsLoadListener {
                override fun onUnityAdsAdLoaded(placementId: String?) {
                    unityInterstitialReady = true
                    callback.onAdLoaded()
                }

                override fun onUnityAdsFailedToLoad(
                    placementId: String?,
                    error: UnityAds.UnityAdsLoadError?,
                    message: String?
                ) {
                    unityInterstitialReady = false
                    callback.onAdLoadFailed(message?.takeIf { it.isNotBlank() } ?: error?.name ?: "Unity interstitial no fill")
                }
            }
        )
    }

    override fun isUnityInterstitialReady(): Boolean = unityInterstitialReady

    override fun showUnityInterstitial(
        activity: Activity,
        placementId: String,
        callback: NetworkAdCallback
    ) {
        if (!unityInterstitialReady) {
            callback.onAdDisplayFailed("Unity interstitial not ready")
            return
        }
        unityInterstitialReady = false
        UnityAds.show(
            activity,
            placementId,
            UnityAdsShowOptions(),
            object : IUnityAdsShowListener {
                override fun onUnityAdsShowFailure(
                    placementId: String?,
                    error: UnityAds.UnityAdsShowError?,
                    message: String?
                ) {
                    callback.onAdDisplayFailed(message?.takeIf { it.isNotBlank() } ?: error?.name ?: "Unity interstitial show failed")
                }

                override fun onUnityAdsShowStart(placementId: String?) {
                    callback.onAdDisplayed()
                }

                override fun onUnityAdsShowClick(placementId: String?) {
                    callback.onAdClicked()
                }

                override fun onUnityAdsShowComplete(
                    placementId: String?,
                    state: UnityAds.UnityAdsShowCompletionState?
                ) {
                    callback.onAdClosed()
                }
            }
        )
    }

    override fun loadUnityRewarded(placementId: String, callback: NetworkAdCallback) {
        unityRewardedReady = false
        UnityAds.load(
            placementId,
            object : IUnityAdsLoadListener {
                override fun onUnityAdsAdLoaded(placementId: String?) {
                    unityRewardedReady = true
                    callback.onAdLoaded()
                }

                override fun onUnityAdsFailedToLoad(
                    placementId: String?,
                    error: UnityAds.UnityAdsLoadError?,
                    message: String?
                ) {
                    unityRewardedReady = false
                    callback.onAdLoadFailed(message?.takeIf { it.isNotBlank() } ?: error?.name ?: "Unity rewarded no fill")
                }
            }
        )
    }

    override fun isUnityRewardedReady(): Boolean = unityRewardedReady

    override fun showUnityRewarded(
        activity: Activity,
        placementId: String,
        callback: NetworkAdCallback
    ) {
        if (!unityRewardedReady) {
            callback.onAdDisplayFailed("Unity rewarded not ready")
            return
        }
        unityRewardedReady = false
        UnityAds.show(
            activity,
            placementId,
            UnityAdsShowOptions(),
            object : IUnityAdsShowListener {
                override fun onUnityAdsShowFailure(
                    placementId: String?,
                    error: UnityAds.UnityAdsShowError?,
                    message: String?
                ) {
                    callback.onAdDisplayFailed(message?.takeIf { it.isNotBlank() } ?: error?.name ?: "Unity rewarded show failed")
                }

                override fun onUnityAdsShowStart(placementId: String?) {
                    callback.onAdDisplayed()
                }

                override fun onUnityAdsShowClick(placementId: String?) {
                    callback.onAdClicked()
                }

                override fun onUnityAdsShowComplete(
                    placementId: String?,
                    state: UnityAds.UnityAdsShowCompletionState?
                ) {
                    if (state == UnityAds.UnityAdsShowCompletionState.COMPLETED) {
                        callback.onAdRewarded()
                    }
                    callback.onAdClosed()
                }
            }
        )
    }

    override fun reset() {
        startIoInterstitial = null
        startIoInterstitialReady = false
        startIoRewarded = null
        startIoRewardedReady = false
        unityInterstitialReady = false
        unityRewardedReady = false
    }
}

private data class PendingRewardedRequest(
    val activityRef: WeakReference<Activity>,
    val onRewardEarned: () -> Unit,
    val onAdClosed: () -> Unit,
    val onMessage: (String) -> Unit,
    val requestedAtMs: Long
)

private enum class LoadedSource {
    NONE,
    STARTIO,
    UNITY_FALLBACK
}

/**
 * Primary Start.io Ad Manager with standalone Unity Ads fallback:
 * - Start.io initialized once at startup with return ads disabled, splash disabled,
 *   and test ads tied strictly to BuildConfig.DEBUG
 * - Interstitial: single StartAppAd instance, cleared/replaced after show, 90s cooldown,
 *   at most 1 retry after 30s, foreground-only preload, Unity Ads fallback if Start.io isn't ready
 * - Rewarded Video: Start.io REWARDED_VIDEO with VideoListener granting reward strictly on completion,
 *   Unity Ads fallback on load failure, auto-plays queued request once loaded
 * - Banner: debounced 2.8s post-connect refresh (Start.io primary, Unity Ads fallback in AdComponents)
 * - Premium accounts stay 100% ad-free everywhere
 */
object UnityAdsManager {
    private const val TAG = "AceAds"
    const val STARTIO_APP_ID: String = BuildConfig.STARTIO_APP_ID
    const val UNITY_GAME_ID: String = BuildConfig.UNITY_GAME_ID
    const val UNITY_BANNER_PLACEMENT_ID: String = BuildConfig.UNITY_BANNER_ID
    const val UNITY_INTERSTITIAL_PLACEMENT_ID: String = BuildConfig.UNITY_INTERSTITIAL_ID
    const val UNITY_REWARDED_PLACEMENT_ID: String = BuildConfig.UNITY_REWARDED_ID
    const val UNITY_TEST_MODE: Boolean = BuildConfig.UNITY_TEST_MODE

    internal const val INTERSTITIAL_COOLDOWN_MS = 90_000L
    internal const val INIT_TIMEOUT_MS = 15_000L
    internal const val LOAD_TIMEOUT_MS = 18_000L
    internal const val SHOW_STUCK_TIMEOUT_MS = 90_000L
    internal const val PENDING_REWARD_TTL_MS = 25_000L
    internal const val MAX_AUTO_RETRIES = 1
    internal const val RETRY_DELAY_MS = 30_000L
    internal const val POST_CONNECT_REFRESH_DELAY_MS = 2_800L

    internal var backend: AdsSdkBackend = RealStartIoWithUnityFallbackBackend
    internal var clockMs: () -> Long = { System.currentTimeMillis() }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastInterstitialShownMs: Long = 0L
    private var lastConsentGranted: Boolean = false
    private var lastContextRef: WeakReference<Context>? = null
    private var rewardedLoadStartedMs: Long = 0L
    private var interstitialLoadStartedMs: Long = 0L
    private var initStartedMs: Long = 0L
    private var rewardedShowStartedMs: Long = 0L
    private var interstitialShowStartedMs: Long = 0L
    private var pendingRewarded: PendingRewardedRequest? = null
    private var initAttemptToken: Int = 0
    private var unityInitAttemptToken: Int = 0
    private var rewardedAttemptToken: Int = 0
    private var interstitialAttemptToken: Int = 0
    private var isAppInForeground: Boolean = true
    private var initialInterstitialPreloaded: Boolean = false
    private var initialRewardedPreloaded: Boolean = false
    private var needsInterstitialReload: Boolean = false
    private var rewardEarnedForCurrentShow: Boolean = false
    private var loadedInterstitialSource: LoadedSource = LoadedSource.NONE
    private var loadedRewardedSource: LoadedSource = LoadedSource.NONE
    private var unityFallbackInitStarted: Boolean = false
    private val postConnectRefreshRef = AtomicReference<Runnable?>(null)

    private val _state = MutableStateFlow(AdRuntimeState())
    val state: StateFlow<AdRuntimeState> = _state.asStateFlow()

    private val initTimeoutRunnable = Runnable {
        if (_state.value.initializing && !_state.value.startIoInitialized) {
            Log.w(TAG, "Start.io init timed out after ${INIT_TIMEOUT_MS}ms")
            handleStartIoInitFailure("Start.io initialization timed out") {}
        }
    }

    private val rewardedTimeoutRunnable = Runnable {
        if (_state.value.rewardedLoading && !_state.value.rewardedReady) {
            Log.w(TAG, "Rewarded ad load timed out after ${LOAD_TIMEOUT_MS}ms")
            handleRewardedLoadFailure("Video ad took too long to load", fromFallback = false) {}
        }
    }

    private val interstitialTimeoutRunnable = Runnable {
        if (_state.value.interstitialLoading && !_state.value.interstitialReady) {
            Log.w(TAG, "Interstitial ad load timed out after ${LOAD_TIMEOUT_MS}ms")
            handleInterstitialLoadFailure(fromFallback = false)
        }
    }

    private val initRetryRunnable = Runnable {
        val ctx = lastContextRef?.get() ?: return@Runnable
        if (!isPremiumUser(ctx) && !_state.value.startIoInitialized && !_state.value.initializing) {
            initialize(ctx, lastConsentGranted, isRetry = true)
        }
    }

    private val rewardedRetryRunnable = Runnable {
        val ctx = lastContextRef?.get()
        if (ctx != null && isPremiumUser(ctx)) return@Runnable
        if (_state.value.initialized && !_state.value.rewardedReady && !_state.value.rewardedLoading &&
            (isAppInForeground || pendingRewarded != null)
        ) {
            loadRewarded(isRetry = true)
        }
    }

    private val interstitialRetryRunnable = Runnable {
        val ctx = lastContextRef?.get()
        if (ctx != null && isPremiumUser(ctx)) return@Runnable
        if (isAppInForeground && _state.value.initialized &&
            !_state.value.interstitialReady && !_state.value.interstitialLoading
        ) {
            loadInterstitial(isRetry = true)
        }
    }

    private fun isPremiumUser(context: Context?): Boolean {
        if (context == null) return false
        return runCatching { AccountManager.isPremium(context.applicationContext) }.getOrDefault(false)
    }

    fun onAppForegrounded() {
        isAppInForeground = true
    }

    fun onAppBackgrounded() {
        isAppInForeground = false
        mainHandler.removeCallbacks(interstitialRetryRunnable)
    }

    fun applyPrivacyConsent(context: Context, granted: Boolean) {
        lastConsentGranted = granted
        lastContextRef = WeakReference(context.applicationContext)
        backend.applyPrivacyConsent(context.applicationContext, granted)
    }

    /**
     * Called once at app startup (AceApplication.onCreate) so Start.io initializes
     * cleanly before any ad requests, with return ads and splash ads disabled.
     */
    fun initStartIoAtStartup(context: Context) {
        val appCtx = context.applicationContext
        if (isPremiumUser(appCtx)) return
        val consentGranted = runCatching {
            appCtx.getSharedPreferences("ace_injector_v14_prefs", Context.MODE_PRIVATE)
                .getBoolean("ad_consent_granted", false)
        }.getOrDefault(false)
        initialize(appCtx, consentGranted = consentGranted)
    }

    fun initialize(
        context: Context,
        consentGranted: Boolean,
        forceRetry: Boolean = false,
        isRetry: Boolean = false,
        onEvent: (String) -> Unit = {}
    ) {
        val appCtx = context.applicationContext
        if (isPremiumUser(appCtx)) return
        lastContextRef = WeakReference(appCtx)
        lastConsentGranted = consentGranted
        applyPrivacyConsent(appCtx, consentGranted)

        val now = clockMs()
        val current = _state.value

        if (current.startIoInitialized) {
            mainHandler.removeCallbacks(initTimeoutRunnable)
            mainHandler.removeCallbacks(initRetryRunnable)
            if (pendingRewarded != null && !current.rewardedReady && !current.rewardedLoading) {
                loadRewarded(force = forceRetry, onEvent = onEvent)
            }
            return
        }

        if (STARTIO_APP_ID.isBlank()) {
            Log.w(TAG, "STARTIO_APP_ID is blank; initializing Unity Ads fallback")
            ensureUnityFallbackInitialized(appCtx, onEvent)
            return
        }

        val initStuck = current.initializing && (now - initStartedMs >= INIT_TIMEOUT_MS)
        if (current.initializing && !forceRetry && !initStuck) {
            return
        }

        if (!isRetry) {
            _state.update { it.copy(initRetryCount = 0) }
        }

        mainHandler.removeCallbacks(initTimeoutRunnable)
        mainHandler.removeCallbacks(initRetryRunnable)
        val token = ++initAttemptToken
        initStartedMs = now
        _state.update { it.copy(initializing = true, lastMessage = null) }
        mainHandler.postDelayed(initTimeoutRunnable, INIT_TIMEOUT_MS)

        runCatching {
            backend.initStartIo(
                appCtx,
                STARTIO_APP_ID,
                BuildConfig.DEBUG,
                object : NetworkInitCallback {
                    override fun onInitSuccess() {
                        if (token != initAttemptToken) return
                        mainHandler.post {
                            if (token != initAttemptToken) return@post
                            if (isPremiumUser(appCtx)) return@post
                            mainHandler.removeCallbacks(initTimeoutRunnable)
                            mainHandler.removeCallbacks(initRetryRunnable)
                            _state.update {
                                it.copy(
                                    initialized = true,
                                    startIoInitialized = true,
                                    initializing = false,
                                    initRetryCount = 0,
                                    activeNetwork = "startio",
                                    bannerRefreshTick = it.bannerRefreshTick + 1,
                                    lastMessage = null
                                )
                            }
                            onEvent("Ads ready")
                            val latest = _state.value
                            if (pendingRewarded != null && !latest.rewardedReady && !latest.rewardedLoading) {
                                initialRewardedPreloaded = true
                                loadRewarded(onEvent = onEvent)
                            } else if (!initialInterstitialPreloaded) {
                                if (isAppInForeground) {
                                    initialInterstitialPreloaded = true
                                    mainHandler.postDelayed({ loadInterstitial() }, 1_500L)
                                } else {
                                    needsInterstitialReload = true
                                }
                            }
                        }
                    }

                    override fun onInitFailed(errorMessage: String) {
                        if (token != initAttemptToken) return
                        mainHandler.post {
                            if (token != initAttemptToken) return@post
                            handleStartIoInitFailure(errorMessage, onEvent)
                        }
                    }
                }
            )
        }.onFailure { err ->
            if (token == initAttemptToken) {
                handleStartIoInitFailure(err.message ?: "Start.io init exception", onEvent)
            }
        }
    }

    private fun handleStartIoInitFailure(message: String?, onEvent: (String) -> Unit) {
        mainHandler.removeCallbacks(initTimeoutRunnable)
        val detail = message?.takeIf { it.isNotBlank() } ?: "Start.io initialization failed"
        val nextRetry = _state.value.initRetryCount + 1
        _state.update {
            it.copy(
                initializing = false,
                startIoInitialized = false,
                initRetryCount = nextRetry,
                lastMessage = detail
            )
        }
        Log.w(TAG, "Start.io init failed (attempt $nextRetry): $detail")
        lastContextRef?.get()?.let { ensureUnityFallbackInitialized(it, onEvent) }
        if (nextRetry <= MAX_AUTO_RETRIES) {
            mainHandler.removeCallbacks(initRetryRunnable)
            mainHandler.postDelayed(initRetryRunnable, RETRY_DELAY_MS)
        }
    }

    fun ensureUnityFallbackInitialized(context: Context, onEvent: (String) -> Unit = {}) {
        val appCtx = context.applicationContext
        if (isPremiumUser(appCtx)) return
        if (_state.value.unityFallbackInitialized || backend.isUnityFallbackInitialized()) {
            _state.update { it.copy(initialized = true, unityFallbackInitialized = true) }
            return
        }
        if (unityFallbackInitStarted || UNITY_GAME_ID.isBlank()) return
        unityFallbackInitStarted = true
        val token = ++unityInitAttemptToken
        runCatching {
            backend.initUnityFallback(
                appCtx,
                UNITY_GAME_ID,
                UNITY_TEST_MODE,
                object : NetworkInitCallback {
                    override fun onInitSuccess() {
                        if (token != unityInitAttemptToken) return
                        mainHandler.post {
                            if (token != unityInitAttemptToken) return@post
                            if (isPremiumUser(appCtx)) return@post
                            _state.update {
                                it.copy(
                                    initialized = true,
                                    unityFallbackInitialized = true,
                                    activeNetwork = if (it.startIoInitialized) it.activeNetwork else "unity_fallback"
                                )
                            }
                            onEvent("Fallback ads ready")
                            if (pendingRewarded != null && !_state.value.rewardedReady) {
                                loadUnityFallbackRewarded(onEvent)
                            }
                        }
                    }

                    override fun onInitFailed(errorMessage: String) {
                        if (token != unityInitAttemptToken) return
                        mainHandler.post {
                            unityFallbackInitStarted = false
                            Log.w(TAG, "Unity Ads fallback init failed: $errorMessage")
                            pendingRewarded?.let { req ->
                                pendingRewarded = null
                                req.onMessage("No video ad available right now. Please try again shortly.")
                            }
                        }
                    }
                }
            )
        }.onFailure {
            unityFallbackInitStarted = false
            Log.w(TAG, "Unity Ads fallback init threw: ${it.message}")
        }
    }

    fun ensureReady(
        context: Context,
        consentGranted: Boolean,
        isPremium: Boolean,
        isPostConnect: Boolean = false
    ) {
        val appCtx = context.applicationContext
        if (isPremium || isPremiumUser(appCtx)) return
        if (!isPostConnect) {
            isAppInForeground = true
        }
        val now = clockMs()
        val st = _state.value
        if (st.rewardedShowing && now - rewardedShowStartedMs >= SHOW_STUCK_TIMEOUT_MS) {
            _state.update { it.copy(rewardedShowing = false) }
        }
        if (st.interstitialShowing && now - interstitialShowStartedMs >= SHOW_STUCK_TIMEOUT_MS) {
            _state.update { it.copy(interstitialShowing = false) }
        }
        if (!st.initialized && !st.initializing) {
            initialize(appCtx, consentGranted, forceRetry = true)
            return
        }
        if (st.initialized) {
            if (isAppInForeground && needsInterstitialReload &&
                !st.interstitialReady && !st.interstitialLoading
            ) {
                needsInterstitialReload = false
                initialInterstitialPreloaded = true
                _state.update { it.copy(interstitialRetryCount = 0) }
                loadInterstitial(force = true)
            }
            if (isPostConnect) {
                _state.update { it.copy(bannerRefreshTick = it.bannerRefreshTick + 1) }
            }
        }
    }

    /**
     * Schedules a single debounced post-connect ad readiness check & banner refresh
     * (default 2.8s after VPN tunnel connects) while preserving consent and premium gating.
     */
    @JvmStatic
    @JvmOverloads
    fun schedulePostConnectRefresh(
        context: Context,
        delayMs: Long = POST_CONNECT_REFRESH_DELAY_MS
    ) {
        val appCtx = context.applicationContext
        if (isPremiumUser(appCtx)) return

        val consentGranted = runCatching {
            appCtx.getSharedPreferences("ace_injector_v14_prefs", Context.MODE_PRIVATE)
                .getBoolean("ad_consent_granted", false)
        }.getOrDefault(lastConsentGranted)

        val safeDelay = delayMs.coerceAtLeast(0L)
        val runnable = Runnable {
            postConnectRefreshRef.set(null)
            if (!isPremiumUser(appCtx)) {
                ensureReady(appCtx, consentGranted, isPremium = false, isPostConnect = true)
            }
        }
        postConnectRefreshRef.getAndSet(runnable)?.let { mainHandler.removeCallbacks(it) }
        mainHandler.postDelayed(runnable, safeDelay)
    }

    fun loadInterstitial(force: Boolean = false, isRetry: Boolean = false) {
        val ctx = lastContextRef?.get() ?: return
        if (isPremiumUser(ctx)) return
        val st = _state.value
        if (!isAppInForeground && !force) {
            needsInterstitialReload = true
            return
        }
        val now = clockMs()
        val stuck = st.interstitialLoading && (now - interstitialLoadStartedMs >= LOAD_TIMEOUT_MS)
        if (st.interstitialLoading && !force && !stuck) return

        if (!isRetry) {
            _state.update { it.copy(interstitialRetryCount = 0) }
        }
        mainHandler.removeCallbacks(interstitialTimeoutRunnable)
        mainHandler.removeCallbacks(interstitialRetryRunnable)
        val token = ++interstitialAttemptToken
        interstitialLoadStartedMs = now
        needsInterstitialReload = false
        initialInterstitialPreloaded = true
        loadedInterstitialSource = LoadedSource.NONE
        _state.update { it.copy(interstitialLoading = true, interstitialReady = false) }
        mainHandler.postDelayed(interstitialTimeoutRunnable, LOAD_TIMEOUT_MS)

        if (st.startIoInitialized) {
            runCatching {
                backend.loadStartIoInterstitial(
                    ctx,
                    object : NetworkAdCallback {
                        override fun onAdLoaded() {
                            if (token != interstitialAttemptToken) return
                            mainHandler.post {
                                if (token != interstitialAttemptToken) return@post
                                mainHandler.removeCallbacks(interstitialTimeoutRunnable)
                                mainHandler.removeCallbacks(interstitialRetryRunnable)
                                loadedInterstitialSource = LoadedSource.STARTIO
                                _state.update {
                                    it.copy(
                                        interstitialLoading = false,
                                        interstitialReady = true,
                                        interstitialRetryCount = 0,
                                        activeNetwork = "startio"
                                    )
                                }
                            }
                        }

                        override fun onAdLoadFailed(errorMessage: String) {
                            if (token != interstitialAttemptToken) return
                            mainHandler.post {
                                if (token != interstitialAttemptToken) return@post
                                Log.w(TAG, "Start.io interstitial no fill: $errorMessage — trying Unity fallback")
                                tryUnityFallbackInterstitial(ctx, token)
                            }
                        }

                        override fun onAdDisplayed() = Unit
                        override fun onAdDisplayFailed(errorMessage: String) = Unit
                        override fun onAdClicked() = Unit
                        override fun onAdClosed() = Unit
                    }
                )
            }.onFailure {
                if (token == interstitialAttemptToken) {
                    tryUnityFallbackInterstitial(ctx, token)
                }
            }
        } else {
            tryUnityFallbackInterstitial(ctx, token)
        }
    }

    private fun tryUnityFallbackInterstitial(context: Context, token: Int) {
        if (!_state.value.unityFallbackInitialized && !backend.isUnityFallbackInitialized()) {
            ensureUnityFallbackInitialized(context)
            handleInterstitialLoadFailure(fromFallback = true)
            return
        }
        runCatching {
            backend.loadUnityInterstitial(
                UNITY_INTERSTITIAL_PLACEMENT_ID,
                object : NetworkAdCallback {
                    override fun onAdLoaded() {
                        if (token != interstitialAttemptToken) return
                        mainHandler.post {
                            if (token != interstitialAttemptToken) return@post
                            mainHandler.removeCallbacks(interstitialTimeoutRunnable)
                            mainHandler.removeCallbacks(interstitialRetryRunnable)
                            loadedInterstitialSource = LoadedSource.UNITY_FALLBACK
                            _state.update {
                                it.copy(
                                    interstitialLoading = false,
                                    interstitialReady = true,
                                    interstitialRetryCount = 0,
                                    activeNetwork = "unity_fallback"
                                )
                            }
                        }
                    }

                    override fun onAdLoadFailed(errorMessage: String) {
                        if (token != interstitialAttemptToken) return
                        mainHandler.post {
                            if (token != interstitialAttemptToken) return@post
                            Log.w(TAG, "Unity fallback interstitial failed: $errorMessage")
                            handleInterstitialLoadFailure(fromFallback = true)
                        }
                    }

                    override fun onAdDisplayed() = Unit
                    override fun onAdDisplayFailed(errorMessage: String) = Unit
                    override fun onAdClicked() = Unit
                    override fun onAdClosed() = Unit
                }
            )
        }.onFailure {
            if (token == interstitialAttemptToken) handleInterstitialLoadFailure(fromFallback = true)
        }
    }

    private fun handleInterstitialLoadFailure(fromFallback: Boolean) {
        mainHandler.removeCallbacks(interstitialTimeoutRunnable)
        val nextRetry = _state.value.interstitialRetryCount + 1
        loadedInterstitialSource = LoadedSource.NONE
        _state.update {
            it.copy(
                interstitialLoading = false,
                interstitialReady = false,
                interstitialRetryCount = nextRetry
            )
        }
        if (nextRetry <= MAX_AUTO_RETRIES && isAppInForeground) {
            mainHandler.removeCallbacks(interstitialRetryRunnable)
            mainHandler.postDelayed(interstitialRetryRunnable, RETRY_DELAY_MS)
        } else if (fromFallback || !isAppInForeground) {
            needsInterstitialReload = true
        }
    }

    private fun handleInterstitialFinished(onDone: () -> Unit) {
        loadedInterstitialSource = LoadedSource.NONE
        backend.clearStartIoInterstitial()
        _state.update { it.copy(interstitialShowing = false, interstitialReady = false) }
        needsInterstitialReload = true
        onDone()
    }

    fun showInterstitialIfReady(
        activity: Activity,
        isPremium: Boolean,
        onDone: () -> Unit = {}
    ) {
        if (isPremium || isPremiumUser(activity)) {
            onDone()
            return
        }
        lastContextRef = WeakReference(activity.applicationContext)
        val st = _state.value
        val now = clockMs()
        if (!st.initialized) {
            initialize(activity, lastConsentGranted)
            onDone()
            return
        }
        if (st.interstitialShowing || st.rewardedShowing) {
            onDone()
            return
        }
        if (lastInterstitialShownMs > 0L && now - lastInterstitialShownMs < INTERSTITIAL_COOLDOWN_MS) {
            onDone()
            return
        }

        val startIoReady = backend.isStartIoInterstitialReady()
        val unityReady = backend.isUnityInterstitialReady()
        if (!startIoReady && !unityReady) {
            _state.update { it.copy(interstitialReady = false) }
            loadedInterstitialSource = LoadedSource.NONE
            if (isAppInForeground) {
                loadInterstitial()
            } else {
                needsInterstitialReload = true
            }
            onDone()
            return
        }

        lastInterstitialShownMs = now
        interstitialShowStartedMs = now
        _state.update { it.copy(interstitialShowing = true, interstitialReady = false) }

        val callback = object : NetworkAdCallback {
            override fun onAdLoaded() = Unit
            override fun onAdLoadFailed(errorMessage: String) = Unit

            override fun onAdDisplayed() {
                mainHandler.post { _state.update { it.copy(interstitialShowing = true) } }
            }

            override fun onAdDisplayFailed(errorMessage: String) {
                mainHandler.post { handleInterstitialFinished(onDone) }
            }

            override fun onAdClicked() = Unit

            override fun onAdClosed() {
                mainHandler.post { handleInterstitialFinished(onDone) }
            }
        }

        runCatching {
            if (startIoReady) {
                _state.update { it.copy(activeNetwork = "startio") }
                backend.showStartIoInterstitial(activity, callback)
            } else {
                _state.update { it.copy(activeNetwork = "unity_fallback") }
                backend.showUnityInterstitial(activity, UNITY_INTERSTITIAL_PLACEMENT_ID, callback)
            }
        }.onFailure {
            handleInterstitialFinished(onDone)
        }
    }

    fun loadRewarded(
        force: Boolean = false,
        isRetry: Boolean = false,
        onEvent: (String) -> Unit = {}
    ) {
        val ctx = lastContextRef?.get() ?: return
        if (isPremiumUser(ctx)) return
        val st = _state.value
        val now = clockMs()
        val stuck = st.rewardedLoading && (now - rewardedLoadStartedMs >= LOAD_TIMEOUT_MS)
        if (st.rewardedLoading && !force && !stuck) return

        if (!isRetry) {
            _state.update { it.copy(rewardedRetryCount = 0) }
        }
        mainHandler.removeCallbacks(rewardedTimeoutRunnable)
        mainHandler.removeCallbacks(rewardedRetryRunnable)
        val token = ++rewardedAttemptToken
        rewardedLoadStartedMs = now
        initialRewardedPreloaded = true
        loadedRewardedSource = LoadedSource.NONE
        _state.update { it.copy(rewardedLoading = true, rewardedReady = false) }
        mainHandler.postDelayed(rewardedTimeoutRunnable, LOAD_TIMEOUT_MS)

        if (st.startIoInitialized) {
            runCatching {
                backend.loadStartIoRewarded(
                    ctx,
                    object : NetworkAdCallback {
                        override fun onAdLoaded() {
                            if (token != rewardedAttemptToken) return
                            mainHandler.post {
                                if (token != rewardedAttemptToken) return@post
                                mainHandler.removeCallbacks(rewardedTimeoutRunnable)
                                mainHandler.removeCallbacks(rewardedRetryRunnable)
                                loadedRewardedSource = LoadedSource.STARTIO
                                _state.update {
                                    it.copy(
                                        rewardedLoading = false,
                                        rewardedReady = true,
                                        rewardedRetryCount = 0,
                                        activeNetwork = "startio",
                                        lastMessage = null
                                    )
                                }
                                maybeFulfillPendingRewarded()
                            }
                        }

                        override fun onAdLoadFailed(errorMessage: String) {
                            if (token != rewardedAttemptToken) return
                            mainHandler.post {
                                if (token != rewardedAttemptToken) return@post
                                Log.w(TAG, "Start.io rewarded no fill: $errorMessage — trying Unity fallback")
                                loadUnityFallbackRewarded(onEvent, existingToken = token)
                            }
                        }

                        override fun onAdDisplayed() = Unit
                        override fun onAdDisplayFailed(errorMessage: String) = Unit
                        override fun onAdClicked() = Unit
                        override fun onAdClosed() = Unit
                    }
                )
            }.onFailure {
                if (token == rewardedAttemptToken) {
                    loadUnityFallbackRewarded(onEvent, existingToken = token)
                }
            }
        } else {
            loadUnityFallbackRewarded(onEvent, existingToken = token)
        }
    }

    private fun loadUnityFallbackRewarded(
        onEvent: (String) -> Unit = {},
        existingToken: Int? = null
    ) {
        val ctx = lastContextRef?.get() ?: return
        val token = existingToken ?: ++rewardedAttemptToken
        if (!_state.value.unityFallbackInitialized && !backend.isUnityFallbackInitialized()) {
            ensureUnityFallbackInitialized(ctx, onEvent)
            handleRewardedLoadFailure("Start.io unavailable; preparing fallback ad", fromFallback = true, onEvent = onEvent)
            return
        }
        runCatching {
            backend.loadUnityRewarded(
                UNITY_REWARDED_PLACEMENT_ID,
                object : NetworkAdCallback {
                    override fun onAdLoaded() {
                        if (token != rewardedAttemptToken) return
                        mainHandler.post {
                            if (token != rewardedAttemptToken) return@post
                            mainHandler.removeCallbacks(rewardedTimeoutRunnable)
                            mainHandler.removeCallbacks(rewardedRetryRunnable)
                            loadedRewardedSource = LoadedSource.UNITY_FALLBACK
                            _state.update {
                                it.copy(
                                    rewardedLoading = false,
                                    rewardedReady = true,
                                    rewardedRetryCount = 0,
                                    activeNetwork = "unity_fallback",
                                    lastMessage = null
                                )
                            }
                            maybeFulfillPendingRewarded()
                        }
                    }

                    override fun onAdLoadFailed(errorMessage: String) {
                        if (token != rewardedAttemptToken) return
                        mainHandler.post {
                            if (token != rewardedAttemptToken) return@post
                            Log.w(TAG, "Unity fallback rewarded failed: $errorMessage")
                            handleRewardedLoadFailure(errorMessage, fromFallback = true, onEvent = onEvent)
                        }
                    }

                    override fun onAdDisplayed() = Unit
                    override fun onAdDisplayFailed(errorMessage: String) = Unit
                    override fun onAdClicked() = Unit
                    override fun onAdClosed() = Unit
                }
            )
        }.onFailure { err ->
            if (token == rewardedAttemptToken) {
                handleRewardedLoadFailure(err.message ?: "Video ad unavailable", fromFallback = true, onEvent = onEvent)
            }
        }
    }

    private fun handleRewardedLoadFailure(
        detail: String,
        fromFallback: Boolean,
        onEvent: (String) -> Unit
    ) {
        mainHandler.removeCallbacks(rewardedTimeoutRunnable)
        val nextRetry = _state.value.rewardedRetryCount + 1
        loadedRewardedSource = LoadedSource.NONE
        _state.update {
            it.copy(
                rewardedLoading = false,
                rewardedReady = false,
                rewardedRetryCount = nextRetry,
                lastMessage = detail
            )
        }
        pendingRewarded?.let { req ->
            pendingRewarded = null
            req.onMessage("No video ad available right now. Please try again shortly.")
        }
        if (nextRetry <= MAX_AUTO_RETRIES && (isAppInForeground || !fromFallback)) {
            mainHandler.removeCallbacks(rewardedRetryRunnable)
            mainHandler.postDelayed(rewardedRetryRunnable, RETRY_DELAY_MS)
        } else {
            onEvent("Video ad unavailable right now")
        }
    }

    private fun maybeFulfillPendingRewarded() {
        val req = pendingRewarded ?: return
        pendingRewarded = null
        val act = req.activityRef.get() ?: return
        if (act.isFinishing || act.isDestroyed) return
        if (clockMs() - req.requestedAtMs > PENDING_REWARD_TTL_MS) return
        showRewarded(act, req.onRewardEarned, req.onAdClosed, req.onMessage)
    }

    fun showRewarded(
        activity: Activity,
        onRewardEarned: () -> Unit,
        onAdClosed: () -> Unit = {},
        onMessage: (String) -> Unit
    ) {
        if (isPremiumUser(activity)) {
            onMessage("Premium accounts are ad-free.")
            return
        }
        lastContextRef = WeakReference(activity.applicationContext)
        val st = _state.value
        val now = clockMs()

        if (st.rewardedShowing) {
            if (now - rewardedShowStartedMs >= SHOW_STUCK_TIMEOUT_MS) {
                _state.update { it.copy(rewardedShowing = false) }
            } else {
                return
            }
        }

        if (!st.initialized) {
            pendingRewarded = PendingRewardedRequest(
                activityRef = WeakReference(activity),
                onRewardEarned = onRewardEarned,
                onAdClosed = onAdClosed,
                onMessage = onMessage,
                requestedAtMs = now
            )
            onMessage("Preparing video ad… it will play automatically when ready.")
            initialize(activity, lastConsentGranted, forceRetry = true)
            return
        }

        val startIoReady = backend.isStartIoRewardedReady()
        val unityReady = backend.isUnityRewardedReady()
        if (!startIoReady && !unityReady) {
            _state.update { it.copy(rewardedReady = false) }
            loadedRewardedSource = LoadedSource.NONE
            pendingRewarded = PendingRewardedRequest(
                activityRef = WeakReference(activity),
                onRewardEarned = onRewardEarned,
                onAdClosed = onAdClosed,
                onMessage = onMessage,
                requestedAtMs = now
            )
            val stuck = st.rewardedLoading && (now - rewardedLoadStartedMs >= LOAD_TIMEOUT_MS)
            if (!st.rewardedLoading || stuck) {
                onMessage("Loading video ad… it will open as soon as it's ready.")
                loadRewarded(force = stuck)
            } else {
                onMessage("Still loading video ad… hang tight.")
            }
            return
        }

        pendingRewarded = null
        rewardedShowStartedMs = now
        rewardEarnedForCurrentShow = false
        _state.update { it.copy(rewardedShowing = true, rewardedReady = false) }

        val callback = object : NetworkAdCallback {
            override fun onAdLoaded() = Unit
            override fun onAdLoadFailed(errorMessage: String) = Unit

            override fun onAdDisplayed() {
                mainHandler.post { _state.update { it.copy(rewardedShowing = true) } }
            }

            override fun onAdDisplayFailed(errorMessage: String) {
                mainHandler.post {
                    loadedRewardedSource = LoadedSource.NONE
                    backend.clearStartIoRewarded()
                    _state.update { it.copy(rewardedShowing = false) }
                    onMessage("Could not play ad right now. Please try again shortly.")
                }
            }

            override fun onAdClicked() = Unit

            override fun onAdRewarded() {
                mainHandler.post {
                    if (!rewardEarnedForCurrentShow) {
                        rewardEarnedForCurrentShow = true
                        onRewardEarned()
                    }
                }
            }

            override fun onAdClosed() {
                mainHandler.post {
                    loadedRewardedSource = LoadedSource.NONE
                    backend.clearStartIoRewarded()
                    _state.update { it.copy(rewardedShowing = false) }
                    onAdClosed()
                    if (!rewardEarnedForCurrentShow) {
                        onMessage("Video skipped — no bonus time added.")
                    }
                }
            }
        }

        runCatching {
            if (startIoReady) {
                _state.update { it.copy(activeNetwork = "startio") }
                backend.showStartIoRewarded(activity, callback)
            } else {
                _state.update { it.copy(activeNetwork = "unity_fallback") }
                backend.showUnityRewarded(activity, UNITY_REWARDED_PLACEMENT_ID, callback)
            }
        }.onFailure {
            loadedRewardedSource = LoadedSource.NONE
            backend.clearStartIoRewarded()
            _state.update { it.copy(rewardedShowing = false) }
            onMessage("Could not play ad right now. Please try again shortly.")
        }
    }

    @VisibleForTesting
    internal fun resetForTesting(testBackend: AdsSdkBackend? = null) {
        mainHandler.removeCallbacksAndMessages(null)
        postConnectRefreshRef.set(null)
        initAttemptToken++
        unityInitAttemptToken++
        rewardedAttemptToken++
        interstitialAttemptToken++
        pendingRewarded = null
        lastInterstitialShownMs = 0L
        rewardedLoadStartedMs = 0L
        interstitialLoadStartedMs = 0L
        initStartedMs = 0L
        rewardedShowStartedMs = 0L
        interstitialShowStartedMs = 0L
        isAppInForeground = true
        initialInterstitialPreloaded = false
        initialRewardedPreloaded = false
        needsInterstitialReload = false
        rewardEarnedForCurrentShow = false
        loadedInterstitialSource = LoadedSource.NONE
        loadedRewardedSource = LoadedSource.NONE
        unityFallbackInitStarted = false
        backend.reset()
        backend = testBackend ?: RealStartIoWithUnityFallbackBackend
        clockMs = { System.currentTimeMillis() }
        _state.value = AdRuntimeState()
    }
}
