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
 * Inline Unity banner card placed cleanly between content cards.
 * Keeps the BannerView attached and measured at full 320x50dp bounds even while
 * unloaded (using zero reported layout height + clipToBounds) so Unity's WebView
 * finishes rendering without leaving a stuck "Loading ad…" box on screen.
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
    val adState by UnityAdsManager.state.collectAsState()
    var loaded by remember { mutableStateOf(false) }
    val retryCountRef = remember { intArrayOf(0) }
    val loadingRef = remember { booleanArrayOf(false) }
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val maxRetries = 4
    val backoffDelays = remember { longArrayOf(8_000L, 15_000L, 25_000L, 40_000L) }

    val bannerView = remember(activity) {
        runCatching {
            BannerView(
                activity,
                UnityAdsManager.BANNER_PLACEMENT_ID,
                UnityBannerSize(320, 50)
            )
        }.onFailure {
            android.util.Log.w("AceUnityAds", "BannerView creation failed: ${it.message}")
        }.getOrNull()
    } ?: return

    LaunchedEffect(adState.bannerRefreshTick) {
        if (adState.bannerRefreshTick > 0 && !loaded && !loadingRef[0]) {
            retryCountRef[0] = 0
            loadingRef[0] = true
            runCatching { bannerView.load() }.onFailure { loadingRef[0] = false }
        }
    }

    DisposableEffect(bannerView) {
        var disposed = false
        var triggerLoad: (() -> Unit)? = null

        val timeoutRunnable = Runnable {
            if (!disposed && loadingRef[0] && !loaded) {
                loadingRef[0] = false
                android.util.Log.w("AceUnityAds", "Banner load timed out (${retryCountRef[0]}/$maxRetries)")
                if (retryCountRef[0] < maxRetries) {
                    val delay = backoffDelays[retryCountRef[0].coerceAtMost(backoffDelays.lastIndex)]
                    retryCountRef[0] += 1
                    mainHandler.postDelayed({ triggerLoad?.invoke() }, delay)
                }
            }
        }

        val retryRunnable = Runnable {
            if (!disposed) {
                triggerLoad?.invoke()
            }
        }

        triggerLoad = {
            val curState = UnityAdsManager.state.value
            if (!disposed && !loadingRef[0] && !curState.interstitialShowing && !curState.rewardedShowing) {
                loadingRef[0] = true
                mainHandler.removeCallbacks(timeoutRunnable)
                mainHandler.postDelayed(timeoutRunnable, 15_000L)
                android.util.Log.d("AceUnityAds", "Loading banner: ${UnityAdsManager.BANNER_PLACEMENT_ID}")
                runCatching { bannerView.load() }.onFailure {
                    loadingRef[0] = false
                    mainHandler.removeCallbacks(timeoutRunnable)
                    android.util.Log.w("AceUnityAds", "Banner load threw: ${it.message}")
                }
            } else if (!disposed && (curState.interstitialShowing || curState.rewardedShowing)) {
                mainHandler.removeCallbacks(retryRunnable)
                mainHandler.postDelayed(retryRunnable, 5_000L)
            }
        }

        bannerView.listener = object : BannerView.IListener {
            override fun onBannerLoaded(bannerAdView: BannerView) {
                loadingRef[0] = false
                retryCountRef[0] = 0
                mainHandler.removeCallbacks(timeoutRunnable)
                mainHandler.removeCallbacks(retryRunnable)
                android.util.Log.d("AceUnityAds", "Banner loaded: ${bannerAdView.placementId}")
                activity.runOnUiThread {
                    if (!disposed) loaded = true
                }
            }

            override fun onBannerShown(bannerAdView: BannerView) {
                loadingRef[0] = false
                mainHandler.removeCallbacks(timeoutRunnable)
                android.util.Log.d("AceUnityAds", "Banner shown: ${bannerAdView.placementId}")
                activity.runOnUiThread {
                    if (!disposed) loaded = true
                }
            }

            override fun onBannerClick(bannerAdView: BannerView) = Unit

            override fun onBannerFailedToLoad(bannerAdView: BannerView, errorInfo: BannerErrorInfo) {
                loadingRef[0] = false
                mainHandler.removeCallbacks(timeoutRunnable)
                android.util.Log.w(
                    "AceUnityAds",
                    "Banner failed (${errorInfo.errorCode}): ${errorInfo.errorMessage}"
                )
                activity.runOnUiThread {
                    if (!disposed) {
                        loaded = false
                        if (retryCountRef[0] < maxRetries) {
                            val delay = backoffDelays[retryCountRef[0].coerceAtMost(backoffDelays.lastIndex)]
                            retryCountRef[0] += 1
                            mainHandler.removeCallbacks(retryRunnable)
                            mainHandler.postDelayed(retryRunnable, delay)
                        }
                    }
                }
            }

            override fun onBannerLeftApplication(bannerAdView: BannerView) = Unit
        }

        val attachListener = object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: android.view.View) {
                if (!loaded && !loadingRef[0]) {
                    v.post { triggerLoad?.invoke() }
                }
            }

            override fun onViewDetachedFromWindow(v: android.view.View) = Unit
        }
        bannerView.addOnAttachStateChangeListener(attachListener)
        if (bannerView.isAttachedToWindow) {
            bannerView.post { triggerLoad?.invoke() }
        }

        onDispose {
            disposed = true
            bannerView.removeOnAttachStateChangeListener(attachListener)
            mainHandler.removeCallbacks(timeoutRunnable)
            mainHandler.removeCallbacks(retryRunnable)
            runCatching { bannerView.listener = null }
            runCatching { bannerView.destroy() }
        }
    }

    val shape = RoundedCornerShape(14.dp)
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
                    // Stay attached and laid out at 320x50dp so Unity finishes loading,
                    // without reserving blank space or showing a stuck "Loading ad…" card.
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
                        val params = FrameLayout.LayoutParams(
                            bannerWidthPx,
                            bannerHeightPx,
                            Gravity.CENTER
                        )
                        (bannerView.parent as? android.view.ViewGroup)?.removeView(bannerView)
                        addView(bannerView, params)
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
