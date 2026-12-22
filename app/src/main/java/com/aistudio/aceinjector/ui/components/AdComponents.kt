package com.aistudio.aceinjector.ui.components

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.aistudio.aceinjector.ads.AdRuntimeState
import com.aistudio.aceinjector.ads.UnityAdsManager
import com.aistudio.aceinjector.data.core.NetworkInspector
import com.aistudio.aceinjector.ui.theme.AceGold
import com.aistudio.aceinjector.ui.theme.AceOnGold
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
 * Collapses gracefully when the user is on ACE Premium, ads are not initialized,
 * or the banner placement fails to load.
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
    var loaded by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    val bannerView = remember(activity) {
        runCatching {
            BannerView(
                activity,
                UnityAdsManager.BANNER_PLACEMENT_ID,
                UnityBannerSize(320, 50)
            ).apply {
                listener = object : BannerView.IListener {
                    override fun onBannerLoaded(bannerAdView: BannerView) {
                        activity.runOnUiThread {
                            loaded = true
                            failed = false
                        }
                    }

                    override fun onBannerShown(bannerAdView: BannerView) {
                        activity.runOnUiThread {
                            loaded = true
                        }
                    }

                    override fun onBannerClick(bannerAdView: BannerView) = Unit

                    override fun onBannerFailedToLoad(bannerAdView: BannerView, errorInfo: BannerErrorInfo) {
                        activity.runOnUiThread {
                            failed = true
                            loaded = false
                        }
                    }

                    override fun onBannerLeftApplication(bannerAdView: BannerView) = Unit
                }
            }
        }.getOrNull()
    } ?: return

    DisposableEffect(bannerView) {
        runCatching { bannerView.load() }
        onDispose {
            runCatching { bannerView.destroy() }
        }
    }

    val shape = RoundedCornerShape(14.dp)
    AnimatedVisibility(
        visible = loaded && !failed,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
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
                    .height(52.dp),
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            val params = FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.WRAP_CONTENT,
                                FrameLayout.LayoutParams.WRAP_CONTENT,
                                Gravity.CENTER
                            )
                            (bannerView.parent as? FrameLayout)?.removeView(bannerView)
                            addView(bannerView, params)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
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
                    "ACE Injector shows ads to support free VPN time and optional +30 minute video rewards. ACE Premium stays completely ad-free.",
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
