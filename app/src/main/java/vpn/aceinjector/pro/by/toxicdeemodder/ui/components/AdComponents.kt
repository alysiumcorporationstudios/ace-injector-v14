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
import com.nusantara.injector.util.StatsReporter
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
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val unityBannerRef = remember { arrayOfNulls<BannerView>(1) }
    val containerRef = remember { arrayOfNulls<FrameLayout>(1) }
    val startIoAttemptRef = remember { intArrayOf(0) }
    val unityAttemptRef = remember { intArrayOf(0) }
    val startIoLoadStartRef = remember { longArrayOf(0L) }
    val unityLoadStartRef = remember { longArrayOf(0L) }
    val startIoViewSentRef = remember { booleanArrayOf(false) }
    val unityViewSentRef = remember { booleanArrayOf(false) }

    val startIoBanner = remember(activity) {
        runCatching { Banner(activity) }
            .onFailure { android.util.Log.w("ACE_ADS", "Start.io Banner creation failed: ${it.message}") }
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
                                    loadingUnityRef[0] = false
                                    unityRetryCountRef[0] = 0
                                    activity.runOnUiThread {
                                        showingFallback = true
                                        loaded = true
                                        startIoBanner?.visibility = android.view.View.GONE
                                        bv.visibility = android.view.View.VISIBLE
                                    }
                                }

                                override fun onBannerShown(bannerAdView: BannerView) {
                                    loadingUnityRef[0] = false
                                    if (!unityViewSentRef[0]) {
                                        unityViewSentRef[0] = true
                                        runCatching {
                                            StatsReporter.trackAdEvent(
                                                "ad_view",
                                                "unity",
                                                "banner",
                                                UnityAdsManager.PLACEMENT_BANNER,
                                                null
                                            )
                                        }
                                    }
                                    activity.runOnUiThread {
                                        showingFallback = true
                                        loaded = true
                                    }
                                }

                                override fun onBannerClick(bannerAdView: BannerView) {
                                    runCatching {
                                        StatsReporter.trackAdEvent(
                                            "ad_click",
                                            "unity",
                                            "banner",
                                            UnityAdsManager.PLACEMENT_BANNER,
                                            null
                                        )
                                    }
                                }

                                override fun onBannerFailedToLoad(
                                    bannerAdView: BannerView,
                                    errorInfo: BannerErrorInfo
                                ) {
                                    loadingUnityRef[0] = false
                                    val elapsed = (System.currentTimeMillis() - unityLoadStartRef[0]).coerceAtLeast(0L)
                                    val code = errorInfo.errorCode?.name ?: UnityAdsManager.classifyFailureReason(errorInfo.errorMessage)
                                    val msg = errorInfo.errorMessage.orEmpty().take(200)
                                    android.util.Log.w(
                                        "ACE_ADS",
                                        "ad_load_fail [unity/banner/${UnityAdsManager.PLACEMENT_BANNER}] reason=${UnityAdsManager.classifyFailureReason(msg)} code=$code loadMs=$elapsed attempt=${unityAttemptRef[0]} msg=$msg"
                                    )
                                    runCatching {
                                        StatsReporter.trackAdFailure(
                                            "ad_load_fail",
                                            "unity",
                                            "banner",
                                            UnityAdsManager.PLACEMENT_BANNER,
                                            code,
                                            msg,
                                            elapsed,
                                            unityAttemptRef[0].coerceAtLeast(1)
                                        )
                                    }
                                    activity.runOnUiThread {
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
                        loadingUnityRef[0] = true
                        unityViewSentRef[0] = false
                        unityAttemptRef[0]++
                        unityLoadStartRef[0] = System.currentTimeMillis()
                        showingFallback = true
                        startIoBanner?.visibility = android.view.View.GONE
                        existing.visibility = android.view.View.VISIBLE
                        runCatching { existing.load() }.onFailure {
                            loadingUnityRef[0] = false
                            android.util.Log.w("ACE_ADS", "Unity fallback banner load threw: ${it.message}")
                        }
                    }
                }
            }
        }
    }

    val loadStartIoPrimary: () -> Unit = remember(activity, startIoBanner) {
        {
            val curState = UnityAdsManager.state.value
            val isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (isResumed && !curState.interstitialShowing && !curState.rewardedShowing) {
                if (startIoBanner != null && !loadingStartIoRef[0]) {
                    loadingStartIoRef[0] = true
                    startIoViewSentRef[0] = false
                    startIoAttemptRef[0]++
                    startIoLoadStartRef[0] = System.currentTimeMillis()
                    showingFallback = false
                    startIoBanner.visibility = android.view.View.VISIBLE
                    unityBannerRef[0]?.visibility = android.view.View.GONE
                    runCatching { startIoBanner.loadAd() }.onFailure {
                        loadingStartIoRef[0] = false
                        val elapsed = (System.currentTimeMillis() - startIoLoadStartRef[0]).coerceAtLeast(0L)
                        android.util.Log.w("ACE_ADS", "Start.io banner load threw: ${it.message}")
                        runCatching {
                            StatsReporter.trackAdFailure(
                                "ad_load_fail",
                                "startio",
                                "banner",
                                UnityAdsManager.PLACEMENT_BANNER,
                                "sdk",
                                it.message.orEmpty().take(200),
                                elapsed,
                                startIoAttemptRef[0].coerceAtLeast(1)
                            )
                        }
                        loadUnityFallback()
                    }
                } else if (startIoBanner == null) {
                    loadUnityFallback()
                }
            }
        }
    }

    // Trigger a single debounced refresh after VPN connect (POST_CONNECT_REFRESH_DELAY_MS = 2.8s).
    LaunchedEffect(adState.bannerRefreshTick) {
        if (adState.bannerRefreshTick > lastRefreshTickRef[0]) {
            lastRefreshTickRef[0] = adState.bannerRefreshTick
            if (!loaded && !loadingStartIoRef[0] && !loadingUnityRef[0]) {
                loadStartIoPrimary()
            }
        }
    }

    DisposableEffect(startIoBanner, lifecycleOwner) {
        var disposed = false

        val startIoTimeout = Runnable {
            if (!disposed && loadingStartIoRef[0] && !loaded) {
                loadingStartIoRef[0] = false
                val elapsed = (System.currentTimeMillis() - startIoLoadStartRef[0]).coerceAtLeast(0L)
                android.util.Log.w("ACE_ADS", "ad_load_fail [startio/banner/${UnityAdsManager.PLACEMENT_BANNER}] reason=timeout loadMs=$elapsed")
                runCatching {
                    StatsReporter.trackAdFailure(
                        "ad_load_fail",
                        "startio",
                        "banner",
                        UnityAdsManager.PLACEMENT_BANNER,
                        "timeout",
                        "Start.io banner timed out",
                        elapsed,
                        startIoAttemptRef[0].coerceAtLeast(1)
                    )
                    StatsReporter.trackAdEvent(
                        "ad_fallback_used",
                        "unity",
                        "banner",
                        UnityAdsManager.PLACEMENT_BANNER,
                        null
                    )
                }
                loadUnityFallback()
            }
        }

        if (startIoBanner != null) {
            startIoBanner.setBannerListener(object : BannerListener {
                override fun onReceiveAd(view: android.view.View) {
                    loadingStartIoRef[0] = false
                    mainHandler.removeCallbacks(startIoTimeout)
                    android.util.Log.d("ACE_ADS", "Start.io banner received")
                    activity.runOnUiThread {
                        if (!disposed) {
                            showingFallback = false
                            loaded = true
                            startIoBanner.visibility = android.view.View.VISIBLE
                            unityBannerRef[0]?.visibility = android.view.View.GONE
                        }
                    }
                }

                override fun onFailedToReceiveAd(view: android.view.View) {
                    loadingStartIoRef[0] = false
                    mainHandler.removeCallbacks(startIoTimeout)
                    val elapsed = (System.currentTimeMillis() - startIoLoadStartRef[0]).coerceAtLeast(0L)
                    android.util.Log.w("ACE_ADS", "ad_load_fail [startio/banner/${UnityAdsManager.PLACEMENT_BANNER}] reason=no_fill loadMs=$elapsed — falling back to Unity Ads")
                    runCatching {
                        StatsReporter.trackAdFailure(
                            "ad_load_fail",
                            "startio",
                            "banner",
                            UnityAdsManager.PLACEMENT_BANNER,
                            "no_fill",
                            "Start.io banner no fill",
                            elapsed,
                            startIoAttemptRef[0].coerceAtLeast(1)
                        )
                        StatsReporter.trackAdEvent(
                            "ad_fallback_used",
                            "unity",
                            "banner",
                            UnityAdsManager.PLACEMENT_BANNER,
                            null
                        )
                    }
                    activity.runOnUiThread {
                        if (!disposed) {
                            loadUnityFallback()
                        }
                    }
                }

                override fun onImpression(view: android.view.View) {
                    if (!startIoViewSentRef[0]) {
                        startIoViewSentRef[0] = true
                        runCatching {
                            StatsReporter.trackAdEvent(
                                "ad_view",
                                "startio",
                                "banner",
                                UnityAdsManager.PLACEMENT_BANNER,
                                null
                            )
                        }
                    }
                }

                override fun onClick(view: android.view.View) {
                    runCatching {
                        StatsReporter.trackAdEvent(
                            "ad_click",
                            "startio",
                            "banner",
                            UnityAdsManager.PLACEMENT_BANNER,
                            null
                        )
                    }
                }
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
                    if (!loaded && !loadingStartIoRef[0] && !loadingUnityRef[0]) {
                        mainHandler.postDelayed(startIoTimeout, 12_000L)
                        loadStartIoPrimary()
                    }
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    mainHandler.removeCallbacks(startIoTimeout)
                    runCatching { startIoBanner?.hideBanner() }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        // Initial load once attached.
        if (!loaded && !loadingStartIoRef[0]) {
            mainHandler.postDelayed(startIoTimeout, 12_000L)
            loadStartIoPrimary()
        }

        onDispose {
            disposed = true
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            mainHandler.removeCallbacks(startIoTimeout)
            runCatching { startIoBanner?.setBannerListener(null) }
            runCatching { startIoBanner?.hideBanner() }
            unityBannerRef[0]?.let { bv ->
                runCatching { bv.listener = null }
                runCatching { bv.destroy() }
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
    val rewardPlus = vpn.aceinjector.pro.by.toxicdeemodder.util.DurationFormatter.plusMinutes(
        vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.rewardMinutes()
    )
    val rewardCompact = vpn.aceinjector.pro.by.toxicdeemodder.util.DurationFormatter.compactPlus(
        vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.rewardMinutes()
    )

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
                    text = when {
                        onCooldown -> "Next bonus video available in ${cooldownRemainingSec}s"
                        adState.rewardedReady -> "Ad ready — watch before connecting to add $rewardPlus"
                        else -> "Watch an optional video ad to add $rewardPlus"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AceChip(
                label = if (adState.rewardedReady && !onCooldown) "READY" else "FREE",
                color = AceOnGold,
                containerColor = AceGold
            )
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
                    adState.rewardedReady -> {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Time ($rewardCompact)", fontWeight = FontWeight.Bold)
                    }
                    else -> {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("$rewardCompact Ad", fontWeight = FontWeight.Bold)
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
            val rewardPlus = vpn.aceinjector.pro.by.toxicdeemodder.util.DurationFormatter.plusMinutes(
                vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.rewardMinutes()
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "ACE Injector Pro shows ads to support free VPN time and optional $rewardPlus video rewards. ACE Premium stays completely ad-free.",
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

/**
 * Shown when rewarded ads fail to load/show twice in a row or time out after 15 seconds.
 * Allows claiming +30 minutes of free time subject to 2-hour cooldown & 3/day cap.
 */
@Composable
fun AdsUnavailableFallbackDialog(
    canClaim: Boolean,
    claimsRemainingToday: Int,
    cooldownRemainingMs: Long,
    onClaimFreeTime: () -> Unit,
    onDismiss: () -> Unit
) {
    val cooldownMin = ((cooldownRemainingMs + 59_999L) / 60_000L).toInt()
    val fallbackPlus = vpn.aceinjector.pro.by.toxicdeemodder.util.DurationFormatter.plusMinutes(
        vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.fallbackClaimMinutes()
    )
    val fallbackMax = vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.fallbackMaxPerDay()
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.Schedule,
                contentDescription = "Free time fallback",
                tint = AceGold
            )
        },
        title = { Text("Ads unavailable on your network right now") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    UnityAdsManager.MSG_ADS_UNAVAILABLE_TUNNEL,
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = when {
                        canClaim -> "Claim $fallbackPlus free ($claimsRemainingToday of $fallbackMax left today)."
                        claimsRemainingToday <= 0 -> "Daily free-time limit reached ($fallbackMax/day). Try again tomorrow."
                        else -> "Next free-time claim available in ${cooldownMin}m ($claimsRemainingToday left today)."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onClaimFreeTime,
                enabled = canClaim,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AceGold,
                    contentColor = AceOnGold
                ),
                modifier = Modifier.testTag("claim_free_time_button")
            ) {
                Text("Claim free time")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("ads_unavailable_dismiss_button")
            ) {
                Text("Close")
            }
        }
    )
}

/**
 * One-time notice shown after splash & onboarding when anonymous usage stats are ON.
 */
@Composable
fun StatsNoticeDialog(
    onGotIt: () -> Unit,
    onTurnOff: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onGotIt,
        icon = {
            Icon(
                imageVector = Icons.Filled.PrivacyTip,
                contentDescription = "Anonymous usage stats",
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Anonymous usage stats are ON") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "ACE Injector Pro collects anonymous usage and connection stats to improve reliability and fix bugs. You can turn this off anytime in Settings → Notifications & Logs.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Never collected: phone numbers, IMEI, exact location, IP addresses, passwords, tokens, or account emails.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onGotIt,
                modifier = Modifier.testTag("stats_notice_got_it_button")
            ) {
                Text("Got it")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onTurnOff,
                modifier = Modifier.testTag("stats_notice_turn_off_button")
            ) {
                Text("Turn off")
            }
        }
    )
}
