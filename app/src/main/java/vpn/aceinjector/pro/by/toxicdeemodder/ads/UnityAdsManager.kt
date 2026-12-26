package vpn.aceinjector.pro.by.toxicdeemodder.ads

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.VisibleForTesting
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

data class AdRuntimeState(
    val initialized: Boolean = false,
    val initializing: Boolean = false,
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
    val lastMessage: String? = null
)

/**
 * Abstraction over the Unity Ads SDK so lifecycle, timeout, retry, cooldown,
 * and pending-show logic can be unit tested deterministically via Robolectric.
 */
internal interface AdsSdkBackend {
    fun isInitialized(): Boolean
    fun applyPrivacyConsent(context: Context, granted: Boolean)
    fun initialize(
        context: Context,
        gameId: String,
        testMode: Boolean,
        listener: IUnityAdsInitializationListener
    )
    fun load(placementId: String, listener: IUnityAdsLoadListener)
    fun show(
        activity: Activity,
        placementId: String,
        options: UnityAdsShowOptions,
        listener: IUnityAdsShowListener
    )
}

private object RealUnityAdsBackend : AdsSdkBackend {
    override fun isInitialized(): Boolean = runCatching { UnityAds.isInitialized }.getOrDefault(false)

    override fun applyPrivacyConsent(context: Context, granted: Boolean) {
        val appCtx = context.applicationContext
        runCatching {
            val gdpr = MetaData(appCtx)
            gdpr.set("gdpr.consent", granted)
            gdpr.commit()
        }.onFailure { Log.w("AceUnityAds", "GDPR metadata commit failed: ${it.message}") }

        runCatching {
            val privacy = MetaData(appCtx)
            privacy.set("privacy.consent", granted)
            privacy.commit()
        }.onFailure { Log.w("AceUnityAds", "Privacy metadata commit failed: ${it.message}") }
    }

    override fun initialize(
        context: Context,
        gameId: String,
        testMode: Boolean,
        listener: IUnityAdsInitializationListener
    ) {
        UnityAds.initialize(context.applicationContext, gameId, testMode, listener)
    }

    override fun load(placementId: String, listener: IUnityAdsLoadListener) {
        UnityAds.load(placementId, listener)
    }

    override fun show(
        activity: Activity,
        placementId: String,
        options: UnityAdsShowOptions,
        listener: IUnityAdsShowListener
    ) {
        UnityAds.show(activity, placementId, options, listener)
    }
}

private data class PendingRewardedRequest(
    val activityRef: WeakReference<Activity>,
    val onRewardEarned: () -> Unit,
    val onAdClosed: () -> Unit,
    val onMessage: (String) -> Unit,
    val requestedAtMs: Long
)

/**
 * Hardened Unity Ads lifecycle manager for ACE Injector Pro:
 * - Watchdog timeouts on init (15s) and ad loads (18s) so ads never hang forever
 * - Automatic exponential backoff retries (5s -> 15s -> 30s)
 * - Auto-recovery on app resume / network reconnection
 * - Stuck "showing" guard (>90s)
 * - Pending rewarded request auto-play once the ad finishes loading
 * - Interstitial cooldown (90s) so users aren't spammed
 */
object UnityAdsManager {
    private const val TAG = "AceUnityAds"
    const val GAME_ID: String = BuildConfig.UNITY_GAME_ID
    const val BANNER_PLACEMENT_ID: String = BuildConfig.UNITY_BANNER_ID
    const val INTERSTITIAL_PLACEMENT_ID: String = BuildConfig.UNITY_INTERSTITIAL_ID
    const val REWARDED_PLACEMENT_ID: String = BuildConfig.UNITY_REWARDED_ID
    const val TEST_MODE: Boolean = BuildConfig.UNITY_TEST_MODE

    internal const val INTERSTITIAL_COOLDOWN_MS = 90_000L
    internal const val INIT_TIMEOUT_MS = 15_000L
    internal const val LOAD_TIMEOUT_MS = 18_000L
    internal const val SHOW_STUCK_TIMEOUT_MS = 90_000L
    internal const val PENDING_REWARD_TTL_MS = 20_000L
    internal const val MAX_AUTO_RETRIES = 4
    internal const val POST_CONNECT_REFRESH_DELAY_MS = 1_500L
    private val BACKOFF_MS = longArrayOf(5_000L, 12_000L, 25_000L, 45_000L)

    internal var backend: AdsSdkBackend = RealUnityAdsBackend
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
    private var rewardedAttemptToken: Int = 0
    private var interstitialAttemptToken: Int = 0
    private val postConnectRefreshRef = java.util.concurrent.atomic.AtomicReference<Runnable?>(null)

    private val _state = MutableStateFlow(AdRuntimeState())
    val state: StateFlow<AdRuntimeState> = _state.asStateFlow()

    private val initTimeoutRunnable = Runnable {
        if (_state.value.initializing && !_state.value.initialized) {
            Log.w(TAG, "Unity Ads init timed out after ${INIT_TIMEOUT_MS}ms")
            handleInitFailure(null, "Ad initialization timed out") {}
        }
    }

    private val rewardedTimeoutRunnable = Runnable {
        if (_state.value.rewardedLoading && !_state.value.rewardedReady) {
            Log.w(TAG, "Rewarded ad load timed out after ${LOAD_TIMEOUT_MS}ms")
            handleRewardedLoadFailure("Video ad took too long to load") {}
        }
    }

    private val interstitialTimeoutRunnable = Runnable {
        if (_state.value.interstitialLoading && !_state.value.interstitialReady) {
            Log.w(TAG, "Interstitial ad load timed out after ${LOAD_TIMEOUT_MS}ms")
            handleInterstitialLoadFailure()
        }
    }

    private val initRetryRunnable = Runnable {
        val ctx = lastContextRef?.get() ?: return@Runnable
        if (!_state.value.initialized && !_state.value.initializing) {
            initialize(ctx, lastConsentGranted)
        }
    }

    private val rewardedRetryRunnable = Runnable {
        if (_state.value.initialized && !_state.value.rewardedReady && !_state.value.rewardedLoading) {
            loadRewarded()
        }
    }

    private val interstitialRetryRunnable = Runnable {
        if (_state.value.initialized && !_state.value.interstitialReady && !_state.value.interstitialLoading) {
            loadInterstitial()
        }
    }

    private fun backoffDelayFor(attempt: Int): Long =
        BACKOFF_MS[attempt.coerceIn(0, BACKOFF_MS.lastIndex)]

    fun applyPrivacyConsent(context: Context, granted: Boolean) {
        lastConsentGranted = granted
        lastContextRef = WeakReference(context.applicationContext)
        backend.applyPrivacyConsent(context, granted)
    }

    fun initialize(
        context: Context,
        consentGranted: Boolean,
        forceRetry: Boolean = false,
        onEvent: (String) -> Unit = {}
    ) {
        val appCtx = context.applicationContext
        lastContextRef = WeakReference(appCtx)
        lastConsentGranted = consentGranted
        applyPrivacyConsent(appCtx, consentGranted)

        val now = clockMs()
        val current = _state.value

        // If already initialized on the SDK side, sync immediately and preload.
        if (current.initialized || backend.isInitialized()) {
            mainHandler.removeCallbacks(initTimeoutRunnable)
            mainHandler.removeCallbacks(initRetryRunnable)
            if (!current.initialized) {
                _state.update { it.copy(initialized = true, initializing = false, initRetryCount = 0, lastMessage = null) }
            }
            if (!current.rewardedReady && (!current.rewardedLoading || forceRetry)) {
                loadRewarded(force = forceRetry, onEvent = onEvent)
            }
            if (!current.interstitialReady && (!current.interstitialLoading || forceRetry)) {
                loadInterstitial(force = forceRetry)
            }
            return
        }

        // Recover if an earlier init attempt hung past the watchdog window.
        val initStuck = current.initializing && (now - initStartedMs >= INIT_TIMEOUT_MS)
        if (current.initializing && !forceRetry && !initStuck) {
            return
        }

        mainHandler.removeCallbacks(initTimeoutRunnable)
        mainHandler.removeCallbacks(initRetryRunnable)
        val token = ++initAttemptToken
        initStartedMs = now
        _state.update { it.copy(initializing = true, lastMessage = null) }
        mainHandler.postDelayed(initTimeoutRunnable, INIT_TIMEOUT_MS)

        runCatching {
            backend.initialize(
                appCtx,
                GAME_ID,
                TEST_MODE,
                object : IUnityAdsInitializationListener {
                    override fun onInitializationComplete() {
                        if (token != initAttemptToken) return
                        mainHandler.removeCallbacks(initTimeoutRunnable)
                        mainHandler.removeCallbacks(initRetryRunnable)
                        _state.update {
                            it.copy(
                                initialized = true,
                                initializing = false,
                                initRetryCount = 0,
                                bannerRefreshTick = it.bannerRefreshTick + 1,
                                lastMessage = null
                            )
                        }
                        onEvent("Ads ready")
                        // Preload rewarded promptly if a user is already waiting, otherwise stagger for banners.
                        val rewardedDelay = if (pendingRewarded != null) 0L else 500L
                        mainHandler.postDelayed({ loadRewarded(onEvent = onEvent) }, rewardedDelay)
                        mainHandler.postDelayed({ loadInterstitial() }, 2000L)
                    }

                    override fun onInitializationFailed(
                        error: UnityAds.UnityAdsInitializationError?,
                        message: String?
                    ) {
                        if (token != initAttemptToken) return
                        handleInitFailure(error, message, onEvent)
                    }
                }
            )
        }.onFailure { err ->
            if (token == initAttemptToken) {
                handleInitFailure(null, err.message ?: "Initialization exception", onEvent)
            }
        }
    }

    private fun handleInitFailure(
        error: UnityAds.UnityAdsInitializationError?,
        message: String?,
        onEvent: (String) -> Unit
    ) {
        mainHandler.removeCallbacks(initTimeoutRunnable)
        val detail = message?.takeIf { it.isNotBlank() } ?: error?.name ?: "Initialization failed"
        val nextRetry = _state.value.initRetryCount + 1
        _state.update {
            it.copy(
                initialized = false,
                initializing = false,
                initRetryCount = nextRetry,
                lastMessage = detail
            )
        }
        Log.w(TAG, "Ads init failed (attempt $nextRetry): $detail")
        pendingRewarded?.let { req ->
            pendingRewarded = null
            req.onMessage("Ads are temporarily unavailable. Please check your connection and try again.")
        }
        if (nextRetry <= MAX_AUTO_RETRIES) {
            val delay = backoffDelayFor(nextRetry - 1)
            mainHandler.removeCallbacks(initRetryRunnable)
            mainHandler.postDelayed(initRetryRunnable, delay)
        } else {
            onEvent("Ads unavailable right now")
        }
    }

    /**
     * Called on app resume or network reconnect to recover stalled ads,
     * clear stuck "showing" states, and nudge banner reload if needed.
     */
    fun ensureReady(
        context: Context,
        consentGranted: Boolean,
        isPremium: Boolean
    ) {
        if (isPremium) return
        val now = clockMs()
        val st = _state.value
        if (st.rewardedShowing && now - rewardedShowStartedMs >= SHOW_STUCK_TIMEOUT_MS) {
            _state.update { it.copy(rewardedShowing = false) }
        }
        if (st.interstitialShowing && now - interstitialShowStartedMs >= SHOW_STUCK_TIMEOUT_MS) {
            _state.update { it.copy(interstitialShowing = false) }
        }
        if (!st.initialized && !st.initializing) {
            _state.update { it.copy(initRetryCount = 0) }
            initialize(context, consentGranted, forceRetry = true)
            return
        }
        if (st.initialized) {
            if (!st.rewardedReady && (!st.rewardedLoading || now - rewardedLoadStartedMs >= LOAD_TIMEOUT_MS)) {
                _state.update { it.copy(rewardedRetryCount = 0) }
                loadRewarded(force = true)
            }
            if (!st.interstitialReady && (!st.interstitialLoading || now - interstitialLoadStartedMs >= LOAD_TIMEOUT_MS)) {
                _state.update { it.copy(interstitialRetryCount = 0) }
                loadInterstitial(force = true)
            }
            _state.update { it.copy(bannerRefreshTick = it.bannerRefreshTick + 1) }
        }
    }

    /**
     * Schedules a post-connect Unity Ads readiness check and banner refresh on the main thread
     * after routes have settled. Respects premium ad-free state and saved privacy consent.
     */
    @JvmStatic
    fun schedulePostConnectRefresh(
        context: Context,
        delayMs: Long = POST_CONNECT_REFRESH_DELAY_MS
    ) {
        val appCtx = context.applicationContext
        val isPremium = runCatching {
            com.nusantara.injector.account.AccountManager.isPremium(appCtx)
        }.getOrDefault(false)
        if (isPremium) return

        val safeDelay = delayMs.coerceAtLeast(0L)
        val runnable = Runnable {
            postConnectRefreshRef.set(null)
            val stillPremium = runCatching {
                com.nusantara.injector.account.AccountManager.isPremium(appCtx)
            }.getOrDefault(false)
            if (!stillPremium) {
                val consentGranted = runCatching {
                    appCtx.getSharedPreferences("ace_injector_v14_prefs", Context.MODE_PRIVATE)
                        .getBoolean("ad_consent_granted", lastConsentGranted)
                }.getOrDefault(lastConsentGranted)
                ensureReady(appCtx, consentGranted, isPremium = false)
            }
        }
        postConnectRefreshRef.getAndSet(runnable)?.let { mainHandler.removeCallbacks(it) }
        mainHandler.postDelayed(runnable, safeDelay)
    }

    fun loadInterstitial(force: Boolean = false) {
        val st = _state.value
        if (!st.initialized && !backend.isInitialized()) return
        if (INTERSTITIAL_PLACEMENT_ID.isBlank()) return
        val now = clockMs()
        val stuck = st.interstitialLoading && (now - interstitialLoadStartedMs >= LOAD_TIMEOUT_MS)
        if (st.interstitialLoading && !force && !stuck) return

        mainHandler.removeCallbacks(interstitialTimeoutRunnable)
        mainHandler.removeCallbacks(interstitialRetryRunnable)
        val token = ++interstitialAttemptToken
        interstitialLoadStartedMs = now
        _state.update { it.copy(interstitialLoading = true, interstitialReady = false) }
        mainHandler.postDelayed(interstitialTimeoutRunnable, LOAD_TIMEOUT_MS)

        runCatching {
            backend.load(
                INTERSTITIAL_PLACEMENT_ID,
                object : IUnityAdsLoadListener {
                    override fun onUnityAdsAdLoaded(placementId: String?) {
                        if (token != interstitialAttemptToken) return
                        mainHandler.removeCallbacks(interstitialTimeoutRunnable)
                        mainHandler.removeCallbacks(interstitialRetryRunnable)
                        _state.update {
                            it.copy(
                                interstitialLoading = false,
                                interstitialReady = true,
                                interstitialRetryCount = 0
                            )
                        }
                    }

                    override fun onUnityAdsFailedToLoad(
                        placementId: String?,
                        error: UnityAds.UnityAdsLoadError?,
                        message: String?
                    ) {
                        if (token != interstitialAttemptToken) return
                        Log.w(TAG, "Interstitial failed to load ($error): $message")
                        handleInterstitialLoadFailure()
                    }
                }
            )
        }.onFailure {
            if (token == interstitialAttemptToken) handleInterstitialLoadFailure()
        }
    }

    private fun handleInterstitialLoadFailure() {
        mainHandler.removeCallbacks(interstitialTimeoutRunnable)
        val nextRetry = _state.value.interstitialRetryCount + 1
        _state.update {
            it.copy(
                interstitialLoading = false,
                interstitialReady = false,
                interstitialRetryCount = nextRetry
            )
        }
        if (nextRetry <= MAX_AUTO_RETRIES) {
            mainHandler.removeCallbacks(interstitialRetryRunnable)
            mainHandler.postDelayed(interstitialRetryRunnable, backoffDelayFor(nextRetry - 1))
        }
    }

    fun showInterstitialIfReady(
        activity: Activity,
        isPremium: Boolean,
        onDone: () -> Unit = {}
    ) {
        if (isPremium) {
            onDone()
            return
        }
        val st = _state.value
        val now = clockMs()
        if (!st.initialized && !backend.isInitialized()) {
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
        if (!st.interstitialReady) {
            loadInterstitial()
            onDone()
            return
        }
        lastInterstitialShownMs = now
        interstitialShowStartedMs = now
        _state.update { it.copy(interstitialShowing = true, interstitialReady = false) }
        runCatching {
            backend.show(
                activity,
                INTERSTITIAL_PLACEMENT_ID,
                UnityAdsShowOptions(),
                object : IUnityAdsShowListener {
                    override fun onUnityAdsShowFailure(
                        placementId: String?,
                        error: UnityAds.UnityAdsShowError?,
                        message: String?
                    ) {
                        _state.update { it.copy(interstitialShowing = false) }
                        loadInterstitial()
                        onDone()
                    }

                    override fun onUnityAdsShowStart(placementId: String?) {
                        _state.update { it.copy(interstitialShowing = true) }
                    }

                    override fun onUnityAdsShowClick(placementId: String?) = Unit

                    override fun onUnityAdsShowComplete(
                        placementId: String?,
                        state: UnityAds.UnityAdsShowCompletionState?
                    ) {
                        _state.update { it.copy(interstitialShowing = false) }
                        loadInterstitial()
                        onDone()
                    }
                }
            )
        }.onFailure {
            _state.update { it.copy(interstitialShowing = false) }
            loadInterstitial()
            onDone()
        }
    }

    fun loadRewarded(force: Boolean = false, onEvent: (String) -> Unit = {}) {
        val st = _state.value
        if (!st.initialized && !backend.isInitialized()) return
        if (REWARDED_PLACEMENT_ID.isBlank()) return
        val now = clockMs()
        val stuck = st.rewardedLoading && (now - rewardedLoadStartedMs >= LOAD_TIMEOUT_MS)
        if (st.rewardedLoading && !force && !stuck) return

        mainHandler.removeCallbacks(rewardedTimeoutRunnable)
        mainHandler.removeCallbacks(rewardedRetryRunnable)
        val token = ++rewardedAttemptToken
        rewardedLoadStartedMs = now
        _state.update { it.copy(rewardedLoading = true, rewardedReady = false) }
        mainHandler.postDelayed(rewardedTimeoutRunnable, LOAD_TIMEOUT_MS)

        runCatching {
            backend.load(
                REWARDED_PLACEMENT_ID,
                object : IUnityAdsLoadListener {
                    override fun onUnityAdsAdLoaded(placementId: String?) {
                        if (token != rewardedAttemptToken) return
                        mainHandler.removeCallbacks(rewardedTimeoutRunnable)
                        mainHandler.removeCallbacks(rewardedRetryRunnable)
                        _state.update {
                            it.copy(
                                rewardedLoading = false,
                                rewardedReady = true,
                                rewardedRetryCount = 0,
                                lastMessage = null
                            )
                        }
                        maybeFulfillPendingRewarded()
                    }

                    override fun onUnityAdsFailedToLoad(
                        placementId: String?,
                        error: UnityAds.UnityAdsLoadError?,
                        message: String?
                    ) {
                        if (token != rewardedAttemptToken) return
                        val detail = message?.takeIf { it.isNotBlank() } ?: error?.name ?: "Ad unavailable"
                        Log.w(TAG, "Rewarded failed to load ($error): $detail")
                        handleRewardedLoadFailure(detail, onEvent)
                    }
                }
            )
        }.onFailure { err ->
            if (token == rewardedAttemptToken) {
                handleRewardedLoadFailure(err.message ?: "Ad unavailable", onEvent)
            }
        }
    }

    private fun handleRewardedLoadFailure(detail: String, onEvent: (String) -> Unit) {
        mainHandler.removeCallbacks(rewardedTimeoutRunnable)
        val nextRetry = _state.value.rewardedRetryCount + 1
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
            req.onMessage("No video ad available right now ($detail). Retrying automatically — try again shortly.")
        }
        if (nextRetry <= MAX_AUTO_RETRIES) {
            mainHandler.removeCallbacks(rewardedRetryRunnable)
            mainHandler.postDelayed(rewardedRetryRunnable, backoffDelayFor(nextRetry - 1))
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
        val st = _state.value
        val now = clockMs()

        // Guard stuck showing flag from interrupted ad activities.
        if (st.rewardedShowing) {
            if (now - rewardedShowStartedMs >= SHOW_STUCK_TIMEOUT_MS) {
                _state.update { it.copy(rewardedShowing = false) }
            } else {
                return
            }
        }

        // If ads aren't initialized yet, queue this request and trigger immediate init!
        if (!st.initialized && !backend.isInitialized()) {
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

        // If not ready yet, queue auto-play and start/recover loading immediately.
        if (!st.rewardedReady) {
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
        _state.update { it.copy(rewardedShowing = true, rewardedReady = false) }
        runCatching {
            backend.show(
                activity,
                REWARDED_PLACEMENT_ID,
                UnityAdsShowOptions(),
                object : IUnityAdsShowListener {
                    override fun onUnityAdsShowFailure(
                        placementId: String?,
                        error: UnityAds.UnityAdsShowError?,
                        message: String?
                    ) {
                        _state.update { it.copy(rewardedShowing = false) }
                        onMessage("Could not play ad right now. Please try again shortly.")
                        loadRewarded(force = true)
                    }

                    override fun onUnityAdsShowStart(placementId: String?) {
                        _state.update { it.copy(rewardedShowing = true) }
                    }

                    override fun onUnityAdsShowClick(placementId: String?) = Unit

                    override fun onUnityAdsShowComplete(
                        placementId: String?,
                        state: UnityAds.UnityAdsShowCompletionState?
                    ) {
                        _state.update { it.copy(rewardedShowing = false) }
                        onAdClosed()
                        if (state == UnityAds.UnityAdsShowCompletionState.COMPLETED) {
                            onRewardEarned()
                        } else {
                            onMessage("Video skipped — no bonus time added.")
                        }
                        loadRewarded()
                    }
                }
            )
        }.onFailure {
            _state.update { it.copy(rewardedShowing = false) }
            onMessage("Could not play ad right now. Please try again shortly.")
            loadRewarded(force = true)
        }
    }

    @VisibleForTesting
    internal fun resetForTesting(testBackend: AdsSdkBackend? = null) {
        mainHandler.removeCallbacksAndMessages(null)
        postConnectRefreshRef.set(null)
        initAttemptToken++
        rewardedAttemptToken++
        interstitialAttemptToken++
        pendingRewarded = null
        lastInterstitialShownMs = 0L
        rewardedLoadStartedMs = 0L
        interstitialLoadStartedMs = 0L
        initStartedMs = 0L
        rewardedShowStartedMs = 0L
        interstitialShowStartedMs = 0L
        backend = testBackend ?: RealUnityAdsBackend
        clockMs = { System.currentTimeMillis() }
        _state.value = AdRuntimeState()
    }
}
