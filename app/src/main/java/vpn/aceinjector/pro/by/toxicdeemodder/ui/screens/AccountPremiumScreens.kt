package vpn.aceinjector.pro.by.toxicdeemodder.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig
import vpn.aceinjector.pro.by.toxicdeemodder.data.core.NetworkInspector
import vpn.aceinjector.pro.by.toxicdeemodder.ui.AceUiState
import vpn.aceinjector.pro.by.toxicdeemodder.ui.AceViewModel
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceChip
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceFeatureIcon
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceHeroCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceInlineBannerCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceScreenHeader
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceSectionLabel
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.PremiumStarBadge
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceGold
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceHeroSub
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceOnGold
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.LocalAceColors
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun openExternalUrl(context: Context, url: String) {
    val uri = Uri.parse(url)
    val launched = runCatching {
        CustomTabsIntent.Builder().build().launchUrl(context, uri)
    }.isSuccess
    if (!launched) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        }
    }
}

private fun buildPolarCheckout(email: String): String {
    val base = BuildConfig.POLAR_CHECKOUT_URL
    return if (email.isBlank()) base else "$base?customer_email=${URLEncoder.encode(email, "UTF-8")}"
}

@Composable
fun AccountScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    onOpenPremium: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val ace = LocalAceColors.current
    var redeemInput by remember { mutableStateOf("") }
    var showDevices by remember { mutableStateOf(false) }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AceScreenHeader(
                title = "Account & Plan",
                subtitle = if (state.account.isAuthenticated) state.account.email else "Guest session",
                onBack = onBack
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    AceHeroCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.Person,
                                    contentDescription = "Account avatar",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    state.account.displayName,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White
                                )
                                Text(
                                    if (state.account.isAuthenticated) state.account.email else "Sign in to sync plan & devices",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AceHeroSub
                                )
                            }
                            if (state.account.isPremium) {
                                PremiumStarBadge()
                            } else {
                                AceChip(
                                    label = "FREE PLAN",
                                    color = Color.White,
                                    containerColor = Color.White.copy(alpha = 0.18f)
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        val expiryText = when {
                            state.account.isPremium && state.account.planExpiresAtMs > 0L ->
                                "Expires " + SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(state.account.planExpiresAtMs))
                            state.account.isPremium -> "Active unlimited subscription"
                            else -> "Free timer: ${NetworkInspector.formatRemainingHours(state.settings.remainingFreeMs)}"
                        }
                        Text(expiryText, style = MaterialTheme.typography.bodyMedium, color = AceHeroSub)
                    }
                }

                if (!state.account.isAuthenticated) {
                    item {
                        AceCard {
                            Text("Sign in with Google", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (state.supabaseConfigured) {
                                    "Opens Google OAuth via Custom Tabs and returns directly to ACE Injector Pro."
                                } else {
                                    "Set SUPABASE_URL and SUPABASE_KEY in AI Studio Secrets to enable cloud sign-in."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    val url = viewModel.googleAuthUrl()
                                    if (url == null) viewModel.emitToast("Supabase credentials not configured")
                                    else openExternalUrl(context, url)
                                },
                                modifier = Modifier.fillMaxWidth().testTag("google_signin_button")
                            ) {
                                Text("Continue with Google")
                            }
                        }
                    }
                }

                item {
                    AceInlineBannerCard(
                        isPremium = state.account.isPremium,
                        adsInitialized = state.adState.initialized
                    )
                }

                item { AceSectionLabel("Subscription & Codes") }
                item {
                    AceCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("ACE Premium", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = onOpenPremium) { Text("View perks") }
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                if (!state.account.isAuthenticated) {
                                    viewModel.emitToast("Sign in first so your payment links to your account")
                                    val url = viewModel.googleAuthUrl()
                                    if (url != null) openExternalUrl(context, url)
                                } else {
                                    openExternalUrl(context, buildPolarCheckout(state.account.email))
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AceGold, contentColor = AceOnGold),
                            modifier = Modifier.fillMaxWidth().testTag("subscribe_polar_button")
                        ) {
                            Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Subscribe to Premium")
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { viewModel.refreshPlan() },
                                modifier = Modifier.weight(1f).testTag("refresh_plan_button")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("I've paid, refresh")
                            }
                            OutlinedButton(
                                onClick = { openExternalUrl(context, BuildConfig.POLAR_PORTAL_URL) },
                                modifier = Modifier.weight(1f).testTag("manage_subscription_button")
                            ) {
                                Text("Manage plan")
                            }
                        }
                    }
                }

                item {
                    AceCard {
                        Text("Redeem premium code", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = redeemInput,
                                onValueChange = { redeemInput = it.uppercase() },
                                label = { Text("Voucher code") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("redeem_code_input")
                            )
                            Button(
                                onClick = {
                                    if (redeemInput.isBlank()) viewModel.emitToast("Enter a code first")
                                    else {
                                        viewModel.redeemCode(redeemInput.trim())
                                        redeemInput = ""
                                    }
                                },
                                modifier = Modifier.testTag("redeem_code_button")
                            ) {
                                Text("Redeem")
                            }
                        }
                    }
                }

                if (state.account.referralCode.isNotBlank() || state.account.isAuthenticated) {
                    item {
                        AceCard {
                            Text("Referrals", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Invited friends: ${state.account.invitedCount}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (state.account.referralCode.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        state.account.referralCode,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    TextButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(state.account.referralCode))
                                            viewModel.emitToast("Referral code copied")
                                        }
                                    ) {
                                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Copy")
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    AceCard(
                        onClick = {
                            viewModel.refreshDevices()
                            showDevices = true
                        },
                        modifier = Modifier.testTag("my_devices_card")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AceFeatureIcon(icon = Icons.Filled.Devices, tint = MaterialTheme.colorScheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("My devices", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${state.devices.size} linked device(s)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                item {
                    val isPremium = remember(state.account) { PremiumEntitlementManager.isPremiumEffective(context) }
                    val alertChecked = isPremium && state.settings.newDeviceAlertEnabled
                    AceCard(
                        modifier = Modifier
                            .testTag("account_new_device_alert_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (!isPremium) {
                                        viewModel.emitToast("New device sign-in alerts require ACE Premium")
                                        onOpenPremium()
                                    } else {
                                        viewModel.setNewDeviceAlertEnabled(!alertChecked)
                                    }
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AceFeatureIcon(
                                icon = Icons.Filled.NotificationsActive,
                                tint = AceGold,
                                showStar = !isPremium
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("Alert new device added", style = MaterialTheme.typography.titleMedium)
                                    if (!isPremium) {
                                        AceChip(label = "PRO", color = AceOnGold, containerColor = AceGold)
                                    }
                                }
                                Text(
                                    "Get a security alert with Remove & Disconnect when a new device signs in.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = alertChecked,
                                enabled = isPremium,
                                onCheckedChange = { checked ->
                                    if (!isPremium) {
                                        viewModel.emitToast("New device sign-in alerts require ACE Premium")
                                        onOpenPremium()
                                    } else {
                                        viewModel.setNewDeviceAlertEnabled(checked)
                                    }
                                },
                                modifier = Modifier.testTag("account_new_device_alert_switch")
                            )
                        }
                    }
                }

                if (state.account.isAuthenticated) {
                    item {
                        OutlinedButton(
                            onClick = { viewModel.logout() },
                            modifier = Modifier.fillMaxWidth().testTag("logout_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = ace.danger)
                            Spacer(Modifier.width(6.dp))
                            Text("Sign out", color = ace.danger)
                        }
                    }
                }
            }
        }
    }

    if (showDevices) {
        var pendingRemove by remember { mutableStateOf<vpn.aceinjector.pro.by.toxicdeemodder.data.model.DeviceInfo?>(null) }
        AlertDialog(
            onDismissRequest = { showDevices = false },
            title = { Text("Linked devices") },
            text = {
                if (state.devices.isEmpty()) {
                    Text(
                        if (state.supabaseConfigured) "No devices registered yet."
                        else "Connect Supabase in Secrets to sync linked devices.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.devices.forEach { d ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(d.name, style = MaterialTheme.typography.titleSmall)
                                        if (d.isCurrent) AceChip(label = "THIS", color = ace.success)
                                    }
                                    val meta = buildString {
                                        if (d.model.isNotBlank()) {
                                            append(d.model)
                                            append(" • ")
                                        }
                                        append(d.lastSeen.ifBlank { "Active" })
                                    }
                                    Text(
                                        meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(
                                    onClick = { pendingRemove = d },
                                    modifier = Modifier.testTag("remove_device_button_${d.id}")
                                ) {
                                    Text("Remove", color = ace.danger)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showDevices = false }) { Text("Close") }
            }
        )

        pendingRemove?.let { dev ->
            AlertDialog(
                onDismissRequest = { pendingRemove = null },
                title = { Text("Remove device?") },
                text = {
                    Text(
                        if (dev.isCurrent) {
                            "Remove \"${dev.name}\" (this device)? This will disconnect your active VPN tunnel and sign you out of this device."
                        } else {
                            "Remove \"${dev.name}\" from your linked devices list? It will be disconnected on its next check-in."
                        }
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.removeDevice(dev.id)
                            pendingRemove = null
                        },
                        modifier = Modifier.testTag("confirm_remove_device_button")
                    ) {
                        Text("Remove")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingRemove = null }) { Text("Cancel") }
                }
            )
        }
    }
}

@Composable
fun PremiumScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val perks = listOf(
        Triple(
            Icons.Filled.Timer,
            "Unlimited Time",
            "Remove the ${vpn.aceinjector.pro.by.toxicdeemodder.util.DurationFormatter.formatMinutes(vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.freeStartMinutes())} free session countdown."
        ),
        Triple(Icons.Filled.Block, "Ad-Free Experience", "No launch or banner interruptions."),
        Triple(Icons.Filled.Tune, "Advanced Settings", "Full SSH, buffer, DNS, and routing controls."),
        Triple(Icons.Filled.AutoAwesome, "ASPIRE AI Assistant", "Unlimited payload and HTTP diagnostics."),
        Triple(Icons.Filled.Bolt, "Instant Premium Servers", "Priority nodes with early access."),
        Triple(Icons.Filled.Replay, "Extra Retries", "Higher auto-reconnect reliability on drops."),
        Triple(Icons.Filled.Lock, "Premium Themes & App Icons", "AMOLED mode, 7 accents, fonts & 4 exclusive launcher icons."),
        Triple(Icons.Filled.NotificationsActive, "New Device Sign-In Alerts", "Instant alert with one-tap Remove & Disconnect."),
        Triple(Icons.Filled.MusicNote, "Custom Notification Sound", "Choose Chime, Drop, or Ping alert tones.")
    )

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AceScreenHeader(
                title = "ACE Premium",
                subtitle = if (state.account.isPremium) "Active on your account" else "Unlock every ACE feature",
                onBack = onBack
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    AceHeroCard {
                        PremiumStarBadge()
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (state.account.isPremium) "You're on ACE Premium" else "Go Unlimited with ACE",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "One plan unlocks unlimited tunnel time, ASPIRE AI, priority servers, and customization.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AceHeroSub
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = {
                                if (!state.account.isAuthenticated) {
                                    viewModel.emitToast("Sign in first so your upgrade attaches to your account")
                                    val url = viewModel.googleAuthUrl()
                                    if (url != null) openExternalUrl(context, url)
                                } else {
                                    openExternalUrl(context, buildPolarCheckout(state.account.email))
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AceGold, contentColor = AceOnGold),
                            modifier = Modifier.fillMaxWidth().testTag("premium_checkout_button")
                        ) {
                            Text("Upgrade via Polar", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                item { AceSectionLabel("Included Perks") }
                perks.forEach { (icon, title, body) ->
                    item {
                        PerkRow(icon = icon, title = title, body = body)
                    }
                }

                item { AceSectionLabel("Direct Purchase Support") }
                item {
                    AceCard {
                        Text("Need manual activation?", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Contact the developer directly on WhatsApp or email to purchase a voucher code.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    openExternalUrl(context, "https://wa.me/27833634491?text=Hi%20I%20would%20like%20to%20buy%20ACE%20Premium")
                                },
                                modifier = Modifier.weight(1f).testTag("premium_whatsapp_button")
                            ) {
                                Text("WhatsApp")
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:realtoxicdeemodder@gmail.com")).apply {
                                            putExtra(Intent.EXTRA_SUBJECT, "ACE Injector Premium")
                                        }
                                        context.startActivity(intent)
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("premium_email_button")
                            ) {
                                Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Email")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PerkRow(icon: ImageVector, title: String, body: String) {
    AceCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AceFeatureIcon(icon = icon, tint = AceGold)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
