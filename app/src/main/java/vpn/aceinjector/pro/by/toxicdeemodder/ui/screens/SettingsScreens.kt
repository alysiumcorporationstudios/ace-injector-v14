package vpn.aceinjector.pro.by.toxicdeemodder.ui.screens

import android.content.Intent
import android.provider.Settings
import vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AppSettingsAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DataSaverOn
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import vpn.aceinjector.pro.by.toxicdeemodder.service.NotificationHelper
import vpn.aceinjector.pro.by.toxicdeemodder.ui.AceUiState
import vpn.aceinjector.pro.by.toxicdeemodder.ui.AceViewModel
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceChip
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceFeatureIcon
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceInlineBannerCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceScreenHeader
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceSectionLabel
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AccentOption
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceGold
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceOnGold
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AppFontOption
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.LocalAceColors
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.NightModeOption
import vpn.aceinjector.pro.by.toxicdeemodder.util.AppIconOption

@Composable
fun SettingsScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    onOpenAccount: () -> Unit,
    onOpenPremium: () -> Unit,
    onOpenDnsPresets: () -> Unit,
    onOpenSplitTunnel: () -> Unit,
    onOpenSchedule: () -> Unit,
    onOpenDataAlerts: () -> Unit,
    onOpenAppLock: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val context = LocalContext.current
    val ace = LocalAceColors.current
    val s = state.settings
    val isPremium = remember(state.account) { PremiumEntitlementManager.isPremiumEffective(context) }
    var showSshDialog by remember { mutableStateOf(false) }
    var showResetConfigDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                AceScreenHeader(
                    title = "Settings",
                    subtitle = "Tunnel, features, appearance & privacy"
                )
            }

            item { AceSectionLabel("Plan & Billing") }
            item {
                SettingsNavRow(
                    icon = Icons.Filled.Star,
                    tint = AceGold,
                    title = "ACE Premium",
                    subtitle = if (state.account.isPremium) "Active — thank you for supporting ACE" else "Unlock unlimited time, AI & themes",
                    tag = "settings_premium",
                    onClick = onOpenPremium
                )
            }
            item {
                SettingsNavRow(
                    icon = Icons.Filled.AccountCircle,
                    tint = MaterialTheme.colorScheme.primary,
                    title = "Account & Plan",
                    subtitle = if (state.account.isAuthenticated) state.account.email else "Guest session — sign in with Google",
                    tag = "settings_account",
                    onClick = onOpenAccount
                )
            }

            item { AceSectionLabel("Tunnel & Advanced") }
            item {
                SettingsNavRow(
                    icon = Icons.Filled.Key,
                    tint = MaterialTheme.colorScheme.primary,
                    title = "SSH Credentials",
                    subtitle = when {
                        s.configLocked -> "•••••• (locked)"
                        s.sshHost.isNotBlank() -> "${s.sshHost}:${s.sshPort} (${s.sshUsername})"
                        else -> "Tap to configure host, port, user & password"
                    },
                    tag = "settings_ssh",
                    onClick = {
                        if (s.configLocked) {
                            viewModel.emitToast("SSH credentials are locked for this config.")
                        } else {
                            showSshDialog = true
                        }
                    }
                )
            }
            item {
                SettingsNavRow(
                    icon = Icons.Filled.Dns,
                    tint = MaterialTheme.colorScheme.primary,
                    title = "DNS Presets",
                    subtitle = "${s.dnsPrimary} / ${s.dnsSecondary}",
                    showStar = !isPremium,
                    tag = "settings_dns",
                    onClick = onOpenDnsPresets
                )
            }
            item {
                SettingsNavRow(
                    icon = Icons.Filled.AppSettingsAlt,
                    tint = MaterialTheme.colorScheme.primary,
                    title = "Split Tunneling",
                    subtitle = "${s.splitApps.size} app(s) • ${if (s.splitBypassMode) "Bypass selected" else "Only selected"}",
                    showStar = !isPremium,
                    tag = "settings_split_tunnel",
                    onClick = onOpenSplitTunnel
                )
            }
            item {
                AceCard {
                    SettingsSwitchRow("UDP forwarding", "Route UDP/QUIC traffic for video, calls & uploads", s.udpForward, showProBadge = false) {
                        viewModel.updateBoolPref("udp_forward", it)
                    }
                    SettingsSwitchRow("DNS forwarding", "Forward DNS queries reliably over the tunnel", s.dnsForward, showProBadge = false) {
                        viewModel.updateBoolPref("dns_forward", it)
                    }
                    SettingsSwitchRow("Data compression", "Compress SSH payload stream", isPremium && s.dataCompression, showProBadge = !isPremium, enabled = isPremium) {
                        viewModel.updateBoolPref("data_compression", it)
                    }
                    SettingsSwitchRow("Auto ping keepalive", "Send periodic keepalive to ${s.pingServer}", isPremium && s.autoPing, showProBadge = !isPremium, enabled = isPremium) {
                        viewModel.updateBoolPref("auto_ping", it)
                    }
                }
            }

            item { AceSectionLabel("ACE Features") }
            item {
                AceCard {
                    SettingsSwitchRow("Kill switch", "Block leaks if tunnel drops unexpectedly", isPremium && s.killSwitch, showProBadge = !isPremium, enabled = isPremium) {
                        viewModel.updateBoolPref("kill_switch", it)
                    }
                    SettingsSwitchRow("Auto-reconnect", "Retry connection automatically on drop", isPremium && s.autoReconnect, showProBadge = !isPremium, enabled = isPremium) {
                        viewModel.updateBoolPref("auto_reconnect", it)
                    }
                    SettingsSwitchRow("Auto-connect on launch", "Start last active tunnel when app opens", isPremium && s.autoConnectLaunch, showProBadge = !isPremium, enabled = isPremium) {
                        viewModel.updateBoolPref("auto_connect_launch", it)
                    }
                    SettingsSwitchRow("Network auto-pick", "Suggest servers for current operator", isPremium && s.networkAutoPick, showProBadge = !isPremium, enabled = isPremium) {
                        viewModel.updateBoolPref("network_auto_pick", it)
                    }
                    Spacer(Modifier.height(6.dp))
                    val displayRetry = if (isPremium) s.retryCount else s.retryCount.coerceAtMost(3)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Retry attempts: $displayRetry", style = MaterialTheme.typography.labelLarge)
                        if (!isPremium) {
                            AceChip(label = "MAX 3 FREE", color = AceOnGold, containerColor = AceGold)
                        }
                    }
                    Slider(
                        value = displayRetry.toFloat(),
                        onValueChange = { viewModel.updateIntPref("retry_count", it.toInt()) },
                        valueRange = if (isPremium) 1f..10f else 1f..3f,
                        steps = if (isPremium) 8 else 1
                    )
                }
            }
            item {
                SettingsNavRow(
                    icon = Icons.Filled.Schedule,
                    tint = MaterialTheme.colorScheme.primary,
                    title = "Scheduled Connects",
                    subtitle = "${state.schedules.count { it.enabled }} active schedule(s)",
                    showStar = !isPremium,
                    tag = "settings_schedules",
                    onClick = onOpenSchedule
                )
            }
            item {
                SettingsNavRow(
                    icon = Icons.Filled.DataSaverOn,
                    tint = MaterialTheme.colorScheme.primary,
                    title = "Data Alerts",
                    subtitle = "Daily: ${if (s.dailyAlertMb > 0) "${s.dailyAlertMb} MB" else "Off"} • Monthly: ${if (s.monthlyAlertGb > 0) "${s.monthlyAlertGb} GB" else "Off"}",
                    showStar = !isPremium,
                    tag = "settings_data_alerts",
                    onClick = onOpenDataAlerts
                )
            }
            item {
                SettingsNavRow(
                    icon = Icons.Filled.Lock,
                    tint = MaterialTheme.colorScheme.primary,
                    title = "App Lock & Recents Privacy",
                    subtitle = "Lock: ${if (s.appLockEnabled) "ON" else "OFF"} • Hide recents: ${if (s.hideRecents) "ON" else "OFF"}",
                    showStar = !isPremium,
                    tag = "settings_app_lock",
                    onClick = onOpenAppLock
                )
            }

            item {
                AceInlineBannerCard(
                    isPremium = isPremium,
                    adsInitialized = state.adState.initialized
                )
            }
            item { AceSectionLabel("Performance & Sharing") }
            item {
                AceCard {
                    SettingsSwitchRow(
                        title = "Speed Boost (Turbo Mode)",
                        subtitle = "Block QUIC stalls, tune TCP Fast Open, MTU 1380 & fast buffers. Applies on next connect (or reconnect).",
                        checked = s.speedBoostEnabled,
                        showProBadge = false,
                        tag = "settings_speed_boost_switch"
                    ) {
                        viewModel.setSpeedBoostEnabled(it)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Global MUX Mode", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Override V2Ray multiplexing across tweaks. Applies on next connect (or reconnect).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "default" to "Default",
                            "off" to "Off — Max Speed",
                            "on" to "On — High Latency"
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = s.globalMuxMode.equals(key, ignoreCase = true),
                                onClick = { viewModel.setGlobalMuxMode(key) },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.testTag("settings_mux_mode_$key")
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    val displaySendKb = if (isPremium) s.bufferSendKb else 16
                    val displayRecvKb = if (isPremium) s.bufferRecvKb else 32
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Send buffer: $displaySendKb KB", style = MaterialTheme.typography.labelLarge)
                        if (!isPremium) AceChip(label = "PRO", color = AceOnGold, containerColor = AceGold)
                    }
                    Slider(
                        value = displaySendKb.toFloat(),
                        onValueChange = { viewModel.updateIntPref("buffer_send_kb", it.toInt()) },
                        valueRange = 4f..128f,
                        enabled = isPremium
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Receive buffer: $displayRecvKb KB", style = MaterialTheme.typography.labelLarge)
                        if (!isPremium) AceChip(label = "PRO", color = AceOnGold, containerColor = AceGold)
                    }
                    Slider(
                        value = displayRecvKb.toFloat(),
                        onValueChange = { viewModel.updateIntPref("buffer_recv_kb", it.toInt()) },
                        valueRange = 4f..256f,
                        enabled = isPremium
                    )
                }
            }
            item {
                SettingsNavRow(
                    icon = Icons.Filled.WifiTethering,
                    tint = MaterialTheme.colorScheme.primary,
                    title = "Hotspot & Tethering",
                    subtitle = "Open Android hotspot settings",
                    tag = "settings_tethering",
                    onClick = {
                        val ok = runCatching {
                            context.startActivity(Intent("android.settings.TETHER_SETTINGS"))
                        }.isSuccess
                        if (!ok) {
                            runCatching { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
                        }
                    }
                )
            }

            item { AceSectionLabel("Appearance") }
            item {
                AceCard {
                    Text("Theme mode", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NightModeOption.entries.forEach { mode ->
                            FilterChip(
                                selected = s.nightMode == mode,
                                onClick = { viewModel.setNightMode(mode) },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    SettingsSwitchRow("AMOLED pure black", "True black background in dark mode", isPremium && s.amoled, showProBadge = !isPremium, enabled = isPremium) {
                        viewModel.setAmoled(it)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Accent color", style = MaterialTheme.typography.titleSmall)
                        if (!isPremium) AceChip(label = "PRO", color = AceOnGold, containerColor = AceGold)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val effectiveAccent = if (isPremium) s.accent else AccentOption.DEFAULT
                        AccentOption.entries.forEach { opt ->
                            val selected = effectiveAccent == opt
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(opt.color.copy(alpha = 0.14f))
                                    .clickable { viewModel.setAccent(opt) }
                                    .testTag("accent_swatch_${opt.index}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(opt.color)
                                        .border(
                                            if (selected) 2.5.dp else 1.dp,
                                            if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = "${opt.label} selected",
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("App font", style = MaterialTheme.typography.titleSmall)
                        if (!isPremium) AceChip(label = "PRO", color = AceOnGold, containerColor = AceGold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val effectiveFont = if (isPremium) s.font else AppFontOption.DEFAULT
                        AppFontOption.entries.forEach { f ->
                            FilterChip(
                                selected = effectiveFont == f,
                                onClick = { viewModel.setFont(f) },
                                label = { Text(if (!isPremium && f != AppFontOption.DEFAULT) "${f.label} ★" else f.label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("App icon", style = MaterialTheme.typography.titleSmall)
                        if (!isPremium) AceChip(label = "PRO", color = AceOnGold, containerColor = AceGold)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (isPremium) {
                            "Choose your home screen launcher icon."
                        } else {
                            "Exclusive Premium icons — upgrade to switch your launcher icon."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val effectiveIconId = if (isPremium) s.selectedAppIcon else AppIconOption.DEFAULT.id
                        AppIconOption.entries.forEach { option ->
                            val isSelected = effectiveIconId.equals(option.id, ignoreCase = true)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                        else Color.Transparent
                                    )
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        if (!viewModel.setAppIcon(option) && !isPremium) {
                                            onOpenPremium()
                                        }
                                    }
                                    .padding(vertical = 10.dp, horizontal = 4.dp)
                                    .testTag("app_icon_option_${option.id}"),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier.size(54.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        painter = painterResource(option.previewRes),
                                        contentDescription = option.label,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color(option.backgroundHex))
                                    )
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Filled.Check,
                                                contentDescription = "${option.label} active",
                                                tint = Color.White,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    } else if (!isPremium) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(AceGold),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Filled.Lock,
                                                contentDescription = "Premium icon",
                                                tint = AceOnGold,
                                                modifier = Modifier.size(11.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = option.label.substringBefore(" "),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            item { AceSectionLabel("Notifications & Logs") }
            item {
                AceCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Notification sound (tap to preview)", style = MaterialTheme.typography.titleSmall)
                        if (!isPremium) AceChip(label = "PRO", color = AceOnGold, containerColor = AceGold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val effectiveSound = if (isPremium) s.notifSound else "chime"
                        listOf("chime" to "Chime", "drop" to "Drop", "ping" to "Ping").forEach { (key, label) ->
                            FilterChip(
                                selected = effectiveSound == key,
                                onClick = { viewModel.setNotifSound(key) },
                                label = { Text(if (!isPremium && key != "chime") "$label ★" else label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    SettingsSwitchRow("Live status notification", "Show persistent tunnel notification", s.liveNotifications) {
                        viewModel.updateBoolPref("live_notifications", it)
                    }
                    SettingsSwitchRow("Redact IPs & secrets in logs", "Mask sensitive values in live log output", s.redactLogs) {
                        viewModel.updateBoolPref("redact_logs", it)
                    }
                    SettingsSwitchRow("Auto-clear logs on connect", "Start each session with a clean log", s.autoClearLogs) {
                        viewModel.updateBoolPref("auto_clear_logs", it)
                    }
                    SettingsSwitchRow("Smart data saving", "Throttle background polling on metered data", s.smartDataSaving) {
                        viewModel.updateBoolPref("smart_data_saving", it)
                    }
                    SettingsSwitchRow(
                        title = "Anonymous usage stats",
                        subtitle = "Share anonymous diagnostics to improve connections; turning off clears queued events",
                        checked = state.statsEnabled,
                        showProBadge = false,
                        tag = "settings_anonymous_stats_switch"
                    ) {
                        viewModel.setStatsEnabled(it)
                    }
                    Spacer(Modifier.height(6.dp))
                    SettingsNavRow(
                        icon = Icons.Filled.Info,
                        tint = MaterialTheme.colorScheme.primary,
                        title = "Ad Privacy Preferences",
                        subtitle = if (s.adConsentDecided) {
                            if (s.adConsentGranted) "Personalized ads allowed" else "Contextual (non-personalized) ads"
                        } else {
                            "Choose your ad consent preference"
                        },
                        tag = "settings_ad_privacy",
                        onClick = { viewModel.openAdConsentDialog() }
                    )
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = {
                            NotificationHelper.previewSound(context, s.notifSound)
                            val posted = NotificationHelper.postAlert(
                                context,
                                9901,
                                "ACE Injector Pro test",
                                "Notification sound preview (${s.notifSound})."
                            )
                            viewModel.emitToast(if (posted) "Test notification sent" else "Grant notification permission in system settings")
                        },
                        modifier = Modifier.testTag("send_test_notification_button")
                    ) {
                        Icon(Icons.Filled.Notifications, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Send test notification")
                    }
                }
            }

            item { AceSectionLabel("Updates") }
            item {
                AceCard {
                    SettingsSwitchRow(
                        title = "Auto update",
                        subtitle = "Download new versions in the background and prompt you to install",
                        checked = s.autoUpdate,
                        showProBadge = false,
                        tag = "settings_auto_update_switch"
                    ) {
                        viewModel.setAutoUpdate(it)
                    }
                }
            }
            item {
                SettingsNavRow(
                    icon = Icons.Filled.Refresh,
                    tint = MaterialTheme.colorScheme.primary,
                    title = if (state.versionChecking) "Checking for updates…" else "Check for updates",
                    subtitle = state.versionStatusText ?: "Installed v${vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig.VERSION_NAME}",
                    tag = "settings_check_updates",
                    onClick = { viewModel.checkForAppUpdate(manual = true) }
                )
            }
            item { AceSectionLabel("About & System") }
            item {
                SettingsNavRow(
                    icon = Icons.Filled.Explore,
                    tint = AceGold,
                    title = "Walkthrough Guide",
                    subtitle = "Replay the step-by-step interactive app tour",
                    tag = "settings_replay_walkthrough",
                    onClick = { viewModel.replayWalkthrough() }
                )
            }
            item {
                SettingsNavRow(
                    icon = Icons.Filled.Security,
                    tint = ace.success,
                    title = "About & Security Check",
                    subtitle = "Version info, integrity checks & open-source licenses",
                    tag = "settings_about",
                    onClick = onOpenAbout
                )
            }
            item {
                SettingsNavRow(
                    icon = Icons.Filled.Restore,
                    tint = MaterialTheme.colorScheme.primary,
                    title = "Reset config setup",
                    subtitle = "Clear active server, SSH, SNI, payload & locked config only",
                    tag = "settings_reset_config",
                    onClick = { showResetConfigDialog = true }
                )
            }
            item {
                SettingsNavRow(
                    icon = Icons.Filled.Restore,
                    tint = ace.danger,
                    title = "Reset defaults",
                    subtitle = "Restore tunnel, theme & alert preferences",
                    tag = "settings_reset",
                    onClick = { showResetDialog = true }
                )
            }
        }
    }

    if (showSshDialog) {
        var host by remember { mutableStateOf(s.sshHost) }
        var portText by remember { mutableStateOf(s.sshPort.toString()) }
        var user by remember { mutableStateOf(s.sshUsername) }
        var pass by remember { mutableStateOf(s.sshPassword) }
        AlertDialog(
            onDismissRequest = { showSshDialog = false },
            title = { Text("SSH Credentials") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("SSH Host") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                        label = { Text("Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = user,
                        onValueChange = { user = it },
                        label = { Text("Username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("Password (Keystore encrypted)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateSshCredentials(host, portText.toIntOrNull() ?: 22, user, pass)
                        showSshDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSshDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showResetConfigDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfigDialog = false },
            title = { Text("Reset config setup?") },
            text = { Text("Clears the active tunnel method, server, SSH credentials, payload, SNI, proxy, and locked config message. Your account, theme, and saved V2Ray profiles stay intact.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.resetConfigSetup()
                        showResetConfigDialog = false
                    }
                ) { Text("Clear Config") }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfigDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Reset all settings?") },
            text = { Text("Your saved V2Ray profiles and account session will be kept, while preferences return to defaults.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.resetAllSettings()
                        showResetDialog = false
                    }
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    showStar: Boolean = false,
    tag: String,
    onClick: () -> Unit
) {
    AceCard(onClick = onClick, modifier = Modifier.testTag(tag)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            AceFeatureIcon(icon = icon, tint = tint, showStar = showStar)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    showProBadge: Boolean = false,
    enabled: Boolean = true,
    tag: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (tag != null) it.testTag(tag) else it }
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (showProBadge) {
                    AceChip(label = "PRO", color = AceOnGold, containerColor = AceGold)
                }
            }
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}
