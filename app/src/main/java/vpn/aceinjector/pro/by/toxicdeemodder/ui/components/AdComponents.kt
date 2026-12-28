package vpn.aceinjector.pro.by.toxicdeemodder.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Gravity
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import vpn.aceinjector.pro.by.toxicdeemodder.ads.AdRuntimeState
import vpn.aceinjector.pro.by.toxicdeemodder.ads.UnityAdsManager
import vpn.aceinjector.pro.by.toxicdeemodder.data.core.NetworkInspector
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceGold
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceOnGold
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.startapp.sdk.ads.banner.Banner
import com.startapp.sdk.ads.banner.BannerListener
import com.unity3d.services.banners.BannerErrorInfo
import com.unity3d.services.banners.BannerView
import com.unity3d.services.banners.UnityBannerSize

private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/**
 * Inline ad banner card placed cleanly between content cards.
 * Primary: Start.io [Banner] rendered inside Compose [AndroidView] with [BannerListener].
 * Fallback: standalone Unity Ads [BannerView] loaded only if Start.io fails to fill.
 * Keeps zero reported layout height until an ad actually loads, and refreshes once
 * after the debounced 2.8s post-connect trigger without spamming requests.
 */
@Composable
fun AceInlineBannerCard(
    isPremium: Boolean,
    adsInitialized: Boolean,
    modifier: Modifier = Modifier
) {
    if (isPremium || !adsInitialized) return

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() } ?: return
    val lifecycleOwner = LocalLifecycleOwner.current
    val adState by UnityAdsManager.state.collectAsState()
    var loaded by remember { mutableStateOf(false) }
    var showingFallback by remember { mutableStateOf(false) }
    val loadingStartIoRef = remember { booleanArrayOf(false) }
    val loadingUnityRef = remember { booleanArrayOf(false) }
    val unityRetryCountRef = remember { intArrayOf(0) }
    val lastRefreshTickRef = remember { intArrayOf(0) }
    val pendingRefreshRef = remember { booleanArrayOf(false) }
    val unityLoadGeneration = remember { intArrayOf(0) }
    val unityCallbackGeneration = remember { intArrayOf(0) }
    val startIoTimeoutGeneration = remember { intArrayOf(0) }
    val startIoTimeoutRef = remember { arrayOfNulls<Runnable>(1) }
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val unityBannerRef = remember { arrayOfNulls<BannerView>(1) }
    val containerRef = remember { arrayOfNulls<FrameLayout>(1) }

    val startIoBanner = remember(activity) {
        runCatching { Banner(activity) }
            .onFailure { android.util.Log.w("AceAds", "Start.io Banner creation failed: ${it.message}") }
            .getOrNull()
    }

    val bannerWidthPx = remember(activity) {
        android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_DIP,
            320f,
            activity.resources.displayMetrics
        ).toInt()
    }
    val bannerHeightPx = remember(activity) {
        android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_DIP,
            50f,
            activity.resources.displayMetrics
        ).toInt()
    }

    val loadUnityFallback: () -> Unit = remember(activity, bannerWidthPx, bannerHeightPx) {
        {
            if (!loadingUnityRef[0]) {
                val curState = UnityAdsManager.state.value
                if (!curState.interstitialShowing && !curState.rewardedShowing) {
                    if (!curState.unityFallbackInitialized) {
                        UnityAdsManager.ensureUnityFallbackInitialized(activity)
                    }
                    val existing = unityBannerRef[0] ?: runCatching {
                        BannerView(
                            activity,
                            UnityAdsManager.UNITY_BANNER_PLACEMENT_ID,
                            UnityBannerSize(320, 50)
                        ).also { bv ->
                            unityBannerRef[0] = bv
                            bv.listener = object : BannerView.IListener {
                                override fun onBannerLoaded(bannerAdView: BannerView) {
                                    val generation = unityCallbackGeneration[0]
                                    loadingUnityRef[0] = false
                                    unityRetryCountRef[0] = 0
                                    activity.runOnUiThread {
                                        if (generation != unityLoadGeneration[0]) return@runOnUiThread
                                        showingFallback = true
                                        loaded = true
                                        startIoBanner?.visibility = android.view.View.GONE
                                        bv.visibility = android.view.View.VISIBLE
                                    }
                                }

                                override fun onBannerShown(bannerAdView: BannerView) {
                                    val generation = unityCallbackGeneration[0]
                                    loadingUnityRef[0] = false
                                    activity.runOnUiThread {
                                        if (generation != unityLoadGeneration[0]) return@runOnUiThread
                                        showingFallback = true
                                        loaded = true
                                    }
                                }

                                override fun onBannerClick(bannerAdView: BannerView) = Unit

                                override fun onBannerFailedToLoad(
                                    bannerAdView: BannerView,
                                    errorInfo: BannerErrorInfo
                                ) {
                                    val generation = unityCallbackGeneration[0]
                                    loadingUnityRef[0] = false
                                    android.util.Log.w(
                                        "AceAds",
                                        "Unity fallback banner failed (${errorInfo.errorCode}): ${errorInfo.errorMessage}"
                                    )
                                    activity.runOnUiThread {
                                        if (generation != unityLoadGeneration[0]) return@runOnUiThread
                                        if (showingFallback) loaded = false
                                    }
                                }

                                override fun onBannerLeftApplication(bannerAdView: BannerView) = Unit
                            }
                            containerRef[0]?.let { host ->
                                (bv.parent as? android.view.ViewGroup)?.removeView(bv)
                                host.addView(
                                    bv,
                                    FrameLayout.LayoutParams(
                                        bannerWidthPx,
                                        bannerHeightPx,
                                        Gravity.CENTER
                                    )
                                )
                            }
                        }
                    }.getOrNull()

                    if (existing != null) {
                        unityLoadGeneration[0] += 1
                        unityCallbackGeneration[0] = unityLoadGeneration[0]
                        loadingUnityRef[0] = true
                        showingFallback = true
                        startIoBanner?.visibility = android.view.View.GONE
                        existing.visibility = android.view.View.VISIBLE
                        runCatching { existing.load() }.onFailure {
                            loadingUnityRef[0] = false
                            android.util.Log.w("AceAds", "Unity fallback banner load threw: ${it.message}")
                        }
                    }
                }
            }
        }
    }

    val cancelStartIoTimeout: () -> Unit = remember(mainHandler) {
        {
            startIoTimeoutGeneration[0] += 1
            startIoTimeoutRef[0]?.let { mainHandler.removeCallbacks(it) }
            startIoTimeoutRef[0] = null
        }
    }

    val armStartIoTimeout: () -> Unit = remember(mainHandler, activity) {
        {
            cancelStartIoTimeout()
            val generation = startIoTimeoutGeneration[0]
            val timeout = Runnable {
                if (generation != startIoTimeoutGeneration[0]) return@Runnable
                if (loadingStartIoRef[0] && !loaded) {
                    loadingStartIoRef[0] = false
                    android.util.Log.w("AceAds", "Start.io banner timed out — trying Unity Ads fallback")
                    loadUnityFallback()
                }
            }
            startIoTimeoutRef[0] = timeout
            mainHandler.postDelayed(timeout, 12_000L)
        }
    }

    val loadStartIoPrimary: () -> Unit = remember(activity, startIoBanner) {
        {
            val curState = UnityAdsManager.state.value
            val isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (isResumed && !curState.interstitialShowing && !curState.rewardedShowing) {
                if (startIoBanner != null && !loadingStartIoRef[0]) {
                    loadingStartIoRef[0] = true
                    showingFallback = false
                    startIoBanner.visibility = android.view.View.VISIBLE
                    unityBannerRef[0]?.visibility = android.view.View.GONE
                    armStartIoTimeout()
                    runCatching { startIoBanner.loadAd() }.onFailure {
                        loadingStartIoRef[0] = false
                        cancelStartIoTimeout()
                        android.util.Log.w("AceAds", "Start.io banner load threw: ${it.message}")
                        loadUnityFallback()
                    }
                } else if (startIoBanner == null) {
                    loadUnityFallback()
                }
            }
        }
    }

    fun refreshBannerNow() {
        loaded = false
        showingFallback = false
        loadingStartIoRef[0] = false
        loadingUnityRef[0] = false
        unityLoadGeneration[0] += 1
        cancelStartIoTimeout()
        loadStartIoPrimary()
    }

    // Trigger a single debounced refresh after VPN connect (POST_CONNECT_REFRESH_DELAY_MS = 2.8s).
    LaunchedEffect(
        adState.bannerRefreshTick,
        adState.interstitialShowing,
        adState.rewardedShowing
    ) {
        if (adState.bannerRefreshTick > lastRefreshTickRef[0]) {
            lastRefreshTickRef[0] = adState.bannerRefreshTick
            pendingRefreshRef[0] = true
        }
        if (!pendingRefreshRef[0]) return@LaunchedEffect
        if (adState.interstitialShowing || adState.rewardedShowing) return@LaunchedEffect
        pendingRefreshRef[0] = false
        refreshBannerNow()
    }

    DisposableEffect(startIoBanner, lifecycleOwner) {
        var disposed = false

        if (startIoBanner != null) {
            startIoBanner.setBannerListener(object : BannerListener {
                override fun onReceiveAd(view: android.view.View) {
                    loadingStartIoRef[0] = false
                    cancelStartIoTimeout()
                    android.util.Log.d("AceAds", "Start.io banner received")
                    activity.runOnUiThread {
                        if (!disposed) {
                            unityLoadGeneration[0] += 1
                            showingFallback = false
                            loaded = true
                            startIoBanner.visibility = android.view.View.VISIBLE
                            unityBannerRef[0]?.visibility = android.view.View.GONE
                        }
                    }
                }

                override fun onFailedToReceiveAd(view: android.view.View) {
                    loadingStartIoRef[0] = false
                    cancelStartIoTimeout()
                    android.util.Log.w("AceAds", "Start.io banner no fill — falling back to Unity Ads")
                    activity.runOnUiThread {
                        if (!disposed) {
                            loadUnityFallback()
                        }
                    }
                }

                override fun onImpression(view: android.view.View) = Unit
                override fun onClick(view: android.view.View) = Unit
            })
        }

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (showingFallback) {
                        unityBannerRef[0]?.visibility = android.view.View.VISIBLE
                    } else {
                        startIoBanner?.showBanner()
                    }
                    if (pendingRefreshRef[0] &&
                        !UnityAdsManager.state.value.interstitialShowing &&
                        !UnityAdsManager.state.value.rewardedShowing
                    ) {
                        pendingRefreshRef[0] = false
                        refreshBannerNow()
                    } else if (!loaded && !loadingStartIoRef[0] && !loadingUnityRef[0]) {
                        loadStartIoPrimary()
                    }
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    cancelStartIoTimeout()
                    runCatching { startIoBanner?.hideBanner() }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        // Initial load once attached.
        if (!loaded && !loadingStartIoRef[0]) {
            loadStartIoPrimary()
        }

        onDispose {
            disposed = true
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            cancelStartIoTimeout()
            runCatching { startIoBanner?.setBannerListener(null) }
            runCatching { startIoBanner?.hideBanner() }
            startIoBanner?.let { banner ->
                (banner.parent as? android.view.ViewGroup)?.removeView(banner)
            }
            unityBannerRef[0]?.let { bv ->
                runCatching { bv.listener = null }
                runCatching { bv.destroy() }
                (bv.parent as? android.view.ViewGroup)?.removeView(bv)
            }
            unityBannerRef[0] = null
            containerRef[0] = null
        }
    }

    val shape = RoundedCornerShape(14.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                if (loaded) {
                    layout(placeable.width, placeable.height) {
                        placeable.placeRelative(0, 0)
                    }
                } else {
                    // Stay attached at 320x50dp so Start.io/Unity finishes loading
                    // without reserving blank space or showing a stuck "Loading ad…" box.
                    layout(0, 0) {
                        placeable.placeRelative(0, 0)
                    }
                }
            }
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("unity_banner_card"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            AceChip(
                label = "AD",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
            Text(
                text = "Sponsored",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        containerRef[0] = this
                        val params = FrameLayout.LayoutParams(
                            bannerWidthPx,
                            bannerHeightPx,
                            Gravity.CENTER
                        )
                        startIoBanner?.let { banner ->
                            (banner.parent as? android.view.ViewGroup)?.removeView(banner)
                            addView(banner, params)
                        }
                        unityBannerRef[0]?.let { bv ->
                            (bv.parent as? android.view.ViewGroup)?.removeView(bv)
                            addView(bv, params)
                        }
                    }
                },
                modifier = Modifier
                    .width(320.dp)
                    .height(50.dp)
            )
        }
    }
}

/**
 * Optional Unity Rewarded Ad card (placement: StateCraft) replacing the old
 * Supabase-ad flow. Grants +1 hour of free VPN time on COMPLETED video views.
 */
@Composable
fun RewardedBoostCard(
    adState: AdRuntimeState,
    remainingFreeMs: Long,
    cooldownRemainingSec: Int,
    isPremium: Boolean,
    onWatchAd: () -> Unit,
    onUpgrade: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (isPremium) return
    val onCooldown = cooldownRemainingSec > 0

    AceCard(modifier = modifier.testTag("rewarded_boost_card")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.Schedule,
                contentDescription = "Free plan timer",
                tint = AceGold,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Free time: ${NetworkInspector.formatRemainingHours(remainingFreeMs)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (onCooldown) {
                        "Next bonus video available in ${cooldownRemainingSec}s"
                    } else {
                        "Watch an optional video ad to add +30 minutes"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AceChip(label = "FREE", color = AceOnGold, containerColor = AceGold)
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onWatchAd,
                enabled = !adState.rewardedShowing && !onCooldown,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AceGold,
                    contentColor = AceOnGold
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("watch_rewarded_ad_button")
            ) {
                when {
                    adState.rewardedLoading || adState.rewardedShowing -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = AceOnGold
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (adState.rewardedShowing) "Playing…" else "Loading ad…")
                    }
                    onCooldown -> {
                        Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Wait ${cooldownRemainingSec}s", fontWeight = FontWeight.Bold)
                    }
                    else -> {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("+30 Min Ad", fontWeight = FontWeight.Bold)
                    }
                }
            }
            OutlinedButton(
                onClick = onUpgrade,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("go_premium_chip_button")
            ) {
                Text("Go Pro")
            }
        }
    }
}

/**
 * Privacy consent dialog (GDPR / CCPA) shown before initializing ads
 * for free users. Re-openable anytime from Settings.
 */
@Composable
fun AdPrivacyConsentDialog(
    onAcceptPersonalized: () -> Unit,
    onUseContextual: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onUseContextual,
        icon = {
            Icon(
                imageVector = Icons.Filled.PrivacyTip,
                contentDescription = "Ad privacy",
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Ads & Privacy Preferences") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "ACE Injector Pro shows ads to support free VPN time and optional +30 minute video rewards. ACE Premium stays completely ad-free.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Allow personalized ads based on device identifiers, or choose contextual (non-personalized) ads. You can change this choice anytime in Settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onAcceptPersonalized,
                modifier = Modifier.testTag("ad_consent_accept_button")
            ) {
                Text("Allow personalized")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onUseContextual,
                modifier = Modifier.testTag("ad_consent_contextual_button")
            ) {
                Text("Contextual only")
            }
        }
    )
}
