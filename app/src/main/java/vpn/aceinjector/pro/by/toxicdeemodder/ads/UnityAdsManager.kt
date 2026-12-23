package vpn.aceinjector.pro.by.toxicdeemodder.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig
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

data class AdRuntimeState(
    val initialized: Boolean = false,
    val initializing: Boolean = false,
    val rewardedReady: Boolean = false,
    val rewardedLoading: Boolean = false,
    val rewardedShowing: Boolean = false,
    val interstitialReady: Boolean = false,
    val interstitialLoading: Boolean = false,
    val interstitialShowing: Boolean = false,
    val lastMessage: String? = null
)

/**
 * Manages Unity Ads lifecycle, privacy consent metadata (GDPR/CCPA),
 * auto-loaded interstitial ads with cooldown, and the optional rewarded
 * video placement (StateCraft).
 */
object UnityAdsManager {
    private const val TAG = "AceUnityAds"
    const val GAME_ID: String = BuildConfig.UNITY_GAME_ID
    const val BANNER_PLACEMENT_ID: String = BuildConfig.UNITY_BANNER_ID
    const val INTERSTITIAL_PLACEMENT_ID: String = BuildConfig.UNITY_INTERSTITIAL_ID
    const val REWARDED_PLACEMENT_ID: String = BuildConfig.UNITY_REWARDED_ID
    const val TEST_MODE: Boolean = BuildConfig.UNITY_TEST_MODE
    private const val INTERSTITIAL_COOLDOWN_MS = 90_000L

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var lastInterstitialShownMs: Long = 0L

    private val _state = MutableStateFlow(AdRuntimeState())
    val state: StateFlow<AdRuntimeState> = _state.asStateFlow()

    fun applyPrivacyConsent(context: Context, granted: Boolean) {
        val appCtx = context.applicationContext
        runCatching {
            val gdpr = MetaData(appCtx)
            gdpr.set("gdpr.consent", granted)
            gdpr.commit()
        }.onFailure { Log.w(TAG, "GDPR metadata commit failed: ${it.message}") }

        runCatching {
            val privacy = MetaData(appCtx)
            privacy.set("privacy.consent", granted)
            privacy.commit()
        }.onFailure { Log.w(TAG, "Privacy metadata commit failed: ${it.message}") }
    }

    fun initialize(context: Context, consentGranted: Boolean, onEvent: (String) -> Unit = {}) {
        applyPrivacyConsent(context, consentGranted)
        val current = _state.value
        if (current.initialized) {
            if (!current.rewardedReady && !current.rewardedLoading) loadRewarded(onEvent)
            if (!current.interstitialReady && !current.interstitialLoading) loadInterstitial()
            return
        }
        if (current.initializing || UnityAds.isInitialized) {
            if (UnityAds.isInitialized) {
                _state.update { it.copy(initialized = true, initializing = false) }
                mainHandler.postDelayed({ loadRewarded(onEvent) }, 800L)
                mainHandler.postDelayed({ loadInterstitial() }, 2500L)
            }
            return
        }

        _state.update { it.copy(initializing = true, lastMessage = null) }
        UnityAds.initialize(
            context.applicationContext,
            GAME_ID,
            TEST_MODE,
            object : IUnityAdsInitializationListener {
                override fun onInitializationComplete() {
                    _state.update { it.copy(initialized = true, initializing = false, lastMessage = null) }
                    onEvent("Ads ready")
                    // Stagger fullscreen preloads so the inline banner request gets priority first.
                    mainHandler.postDelayed({ loadRewarded(onEvent) }, 800L)
                    mainHandler.postDelayed({ loadInterstitial() }, 2500L)
                }

                override fun onInitializationFailed(
                    error: UnityAds.UnityAdsInitializationError?,
                    message: String?
                ) {
                    val detail = message ?: error?.name ?: "Initialization failed"
                    _state.update {
                        it.copy(initialized = false, initializing = false, lastMessage = detail)
                    }
                    onEvent("Ads unavailable right now")
                }
            }
        )
    }

    fun loadInterstitial() {
        if (!_state.value.initialized && !UnityAds.isInitialized) return
        if (_state.value.interstitialLoading || INTERSTITIAL_PLACEMENT_ID.isBlank()) return
        _state.update { it.copy(interstitialLoading = true, interstitialReady = false) }
        UnityAds.load(
            INTERSTITIAL_PLACEMENT_ID,
            object : IUnityAdsLoadListener {
                override fun onUnityAdsAdLoaded(placementId: String?) {
                    _state.update { it.copy(interstitialLoading = false, interstitialReady = true) }
                }

                override fun onUnityAdsFailedToLoad(
                    placementId: String?,
                    error: UnityAds.UnityAdsLoadError?,
                    message: String?
                ) {
                    _state.update { it.copy(interstitialLoading = false, interstitialReady = false) }
                }
            }
        )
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
        val now = System.currentTimeMillis()
        if (!st.initialized && !UnityAds.isInitialized) {
            onDone()
            return
        }
        if (st.interstitialShowing || st.rewardedShowing) {
            onDone()
            return
        }
        if (now - lastInterstitialShownMs < INTERSTITIAL_COOLDOWN_MS) {
            onDone()
            return
        }
        if (!st.interstitialReady) {
            loadInterstitial()
            onDone()
            return
        }
        lastInterstitialShownMs = now
        _state.update { it.copy(interstitialShowing = true, interstitialReady = false) }
        UnityAds.show(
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
    }

    fun loadRewarded(onEvent: (String) -> Unit = {}) {
        if (!_state.value.initialized && !UnityAds.isInitialized) return
        if (_state.value.rewardedLoading) return
        _state.update { it.copy(rewardedLoading = true, rewardedReady = false) }
        UnityAds.load(
            REWARDED_PLACEMENT_ID,
            object : IUnityAdsLoadListener {
                override fun onUnityAdsAdLoaded(placementId: String?) {
                    _state.update {
                        it.copy(rewardedLoading = false, rewardedReady = true, lastMessage = null)
                    }
                }

                override fun onUnityAdsFailedToLoad(
                    placementId: String?,
                    error: UnityAds.UnityAdsLoadError?,
                    message: String?
                ) {
                    val detail = message ?: error?.name ?: "Ad unavailable"
                    _state.update {
                        it.copy(rewardedLoading = false, rewardedReady = false, lastMessage = detail)
                    }
                    onEvent("Rewarded ad failed to load: $detail")
                }
            }
        )
    }

    fun showRewarded(
        activity: Activity,
        onRewardEarned: () -> Unit,
        onAdClosed: () -> Unit = {},
        onMessage: (String) -> Unit
    ) {
        val st = _state.value
        if (!st.initialized && !UnityAds.isInitialized) {
            onMessage("Ads are still loading. Please try again in a moment.")
            return
        }
        if (st.rewardedShowing) return
        if (!st.rewardedReady) {
            loadRewarded { msg -> onMessage(msg) }
            onMessage("Loading video ad… please tap again in a second.")
            return
        }

        _state.update { it.copy(rewardedShowing = true, rewardedReady = false) }
        UnityAds.show(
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
                    loadRewarded()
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
    }
}
